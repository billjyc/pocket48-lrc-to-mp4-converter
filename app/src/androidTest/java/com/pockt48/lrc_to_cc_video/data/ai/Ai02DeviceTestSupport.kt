package com.pockt48.lrc_to_cc_video.data.ai

import android.graphics.Bitmap
import com.pockt48.lrc_to_cc_video.data.ai.auth.AiCredentialCipher
import com.pockt48.lrc_to_cc_video.data.ai.fake.Phase11Examples
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiMobileApi
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiOperationJournal
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiSnapshotStore
import com.pockt48.lrc_to_cc_video.data.ai.auth.AiCredentialFileStore
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccessToken
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAnalysisResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioDeclare
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilities
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudHighlightReview
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewBatchUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCloudReviewUpdate
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateJobRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorCodes
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookup
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLiveLookupStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiLoginRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReanalysisRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiVerifiedUpload
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * AI-02 真机验收共用：脚本化网络边界（不访问真实服务、不产生费用）、
 * 生产 [DefaultAiRepository] 所需的真实文件存储装配与证据输出。
 */
internal class DeviceScriptedAiMobileApi(
    private val examples: Phase11Examples,
    private val now: () -> Long = System::currentTimeMillis,
) : AiMobileApi {
    var offline: Boolean = false
    var capabilities: AiCapabilities = examples.capabilities
    val passwords: MutableMap<String, String> = mutableMapOf("alice" to "secret", "bob" to "secret")
    val jobOwner: MutableMap<String, String> = mutableMapOf()
    val statusByJob: MutableMap<String, AiJobStatus> = mutableMapOf()
    val resultByJob: MutableMap<String, AiAnalysisResult> = mutableMapOf()
    private val tokenToAccount = mutableMapOf<String, String>()
    private val revokedTokens = mutableSetOf<String>()

    var statusCalls = 0
        private set
    var resultCalls = 0
        private set
    var createCalls = 0
        private set
    var retryCalls = 0
        private set
    var cancelCalls = 0
        private set
    var reanalyzeCalls = 0
        private set
    var capabilitiesCalls = 0
        private set
    val reanalysisRequests = mutableListOf<AiReanalysisRequest>()
    val liveJobs: MutableMap<String, String> = mutableMapOf()
    var lookupByLiveCalls = 0
        private set
    var highlightReviewsCalls = 0
        private set
    var updateHighlightReviewCalls = 0
        private set
    private val cloudReviews = mutableMapOf<String, MutableMap<String, AiCloudHighlightReview>>()
    private val reviewRequestResults = mutableMapOf<String, Pair<AiCloudReviewUpdate, AiCloudHighlightReview>>()

    fun resetCounters() {
        statusCalls = 0
        resultCalls = 0
        createCalls = 0
        retryCalls = 0
        cancelCalls = 0
        reanalyzeCalls = 0
        capabilitiesCalls = 0
        highlightReviewsCalls = 0
        updateHighlightReviewCalls = 0
        reanalysisRequests.clear()
    }

    private fun offlineFailure(): AiCallResult.Failure = AiCallResult.Failure(AiFailure.Network("模拟断网"))

    private fun error(code: String, message: String, retryable: Boolean): AiErrorInfo =
        AiErrorInfo(code = code, message = message, retryable = retryable, requestId = "device_req")

    /** 模拟服务端在进程重启后仍接受此前签发的持久令牌（除非本实例内已显式注销）。 */
    private fun accountFor(token: String): String? {
        if (token in revokedTokens) return null
        tokenToAccount[token]?.let { return it }
        val restored = token.removePrefix("token-")
        return restored.takeIf { token.startsWith("token-") && it in passwords }
    }

    override suspend fun login(server: AiServiceAddress, request: AiLoginRequest): AiCallResult<AiAccessToken> {
        if (offline) return offlineFailure()
        val account = request.username.trim().lowercase()
        if (passwords[account] != request.password) {
            return AiCallResult.Failure(
                AiFailure.Api(401, error(AiErrorCodes.InvalidCredentials, "用户名或密码错误", retryable = false)),
            )
        }
        val token = "token-$account"
        revokedTokens.remove(token)
        tokenToAccount[token] = account
        return AiCallResult.Success(AiAccessToken(token, "Bearer", now() + 24L * 60 * 60 * 1000))
    }

    override suspend fun logout(server: AiServiceAddress, accessToken: String): AiCallResult<Unit> {
        if (offline) return AiCallResult.Failure(AiFailure.Network("模拟断网"))
        tokenToAccount.remove(accessToken)
        revokedTokens += accessToken
        return AiCallResult.Success(Unit)
    }

    override suspend fun capabilities(server: AiServiceAddress, accessToken: String): AiCallResult<AiCapabilities> {
        capabilitiesCalls++
        if (offline) return offlineFailure()
        return AiCallResult.Success(capabilities)
    }

    override suspend fun declareAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        idempotencyKey: String,
        declare: AiAudioDeclare,
    ): AiCallResult<AiUploadGrant> = if (offline) offlineFailure() else AiCallResult.Success(examples.grant)

    override suspend fun completeAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        uploadId: String,
    ): AiCallResult<AiVerifiedUpload> = if (offline) offlineFailure() else AiCallResult.Success(examples.verified)

    override suspend fun discardAudioUpload(
        server: AiServiceAddress,
        accessToken: String,
        uploadId: String,
    ): AiCallResult<Unit> = if (offline) offlineFailure() else AiCallResult.Success(Unit)

    override suspend fun createAnalysisJob(
        server: AiServiceAddress,
        accessToken: String,
        idempotencyKey: String,
        request: AiCreateJobRequest,
    ): AiCallResult<AiJobStatus> {
        createCalls++
        if (offline) return offlineFailure()
        return AiCallResult.Success(examples.status)
    }

    override suspend fun jobStatus(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiJobStatus> {
        statusCalls++
        if (offline) return offlineFailure()
        val account = accountFor(accessToken)
            ?: return AiCallResult.Failure(
                AiFailure.Api(401, error(AiErrorCodes.AuthenticationRequired, "登录已失效", retryable = false)),
            )
        val owner = jobOwner[jobId]
        if (owner != null && owner != account) {
            return AiCallResult.Failure(AiFailure.Api(404, error("not_found", "任务不存在", retryable = false)))
        }
        val status = statusByJob[jobId]
            ?: return AiCallResult.Failure(AiFailure.Api(404, error("not_found", "任务不存在", retryable = false)))
        return AiCallResult.Success(status)
    }

    override suspend fun jobResult(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiAnalysisResult> {
        resultCalls++
        if (offline) return offlineFailure()
        val account = accountFor(accessToken)
            ?: return AiCallResult.Failure(
                AiFailure.Api(401, error(AiErrorCodes.AuthenticationRequired, "登录已失效", retryable = false)),
            )
        val owner = jobOwner[jobId]
        if (owner != null && owner != account) {
            return AiCallResult.Failure(AiFailure.Api(404, error("not_found", "任务不存在", retryable = false)))
        }
        val result = resultByJob[jobId]
            ?: return AiCallResult.Failure(AiFailure.Api(404, error("not_found", "任务不存在", retryable = false)))
        return AiCallResult.Success(result)
    }

    override suspend fun lookupAnalysisByLive(
        server: AiServiceAddress,
        accessToken: String,
        liveId: String,
    ): AiCallResult<AiLiveLookup> {
        lookupByLiveCalls++
        if (offline) return offlineFailure()
        val account = accountFor(accessToken)
            ?: return AiCallResult.Failure(
                AiFailure.Api(401, error(AiErrorCodes.AuthenticationRequired, "登录已失效", retryable = false)),
            )
        val jobId = liveJobs["$account:$liveId"]
            ?: return AiCallResult.Success(
                AiLiveLookup(liveId = liveId, status = AiLiveLookupStatus.NotFound),
            )
        val owner = jobOwner[jobId]
        if (owner != null && owner != account) {
            return AiCallResult.Success(AiLiveLookup(liveId = liveId, status = AiLiveLookupStatus.NotFound))
        }
        val status = statusByJob[jobId]
            ?: return AiCallResult.Success(AiLiveLookup(liveId = liveId, status = AiLiveLookupStatus.NotFound))
        val result = resultByJob[jobId]
        val lookupStatus = when (status.status) {
            AiJobState.Completed -> AiLiveLookupStatus.Completed
            AiJobState.PartialFailed -> AiLiveLookupStatus.PartialFailed
            AiJobState.Failed -> AiLiveLookupStatus.Failed
            AiJobState.Cancelled -> AiLiveLookupStatus.Cancelled
            else -> AiLiveLookupStatus.Pending
        }
        return AiCallResult.Success(
            AiLiveLookup(
                liveId = liveId,
                status = lookupStatus,
                jobId = jobId,
                jobStatus = status.status,
                revision = status.revision,
                resultVersion = status.resultVersion,
                modules = status.modules,
                warnings = status.warnings,
                error = status.error,
                result = result,
            ),
        )
    }

    override suspend fun retryJob(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
    ): AiCallResult<AiJobStatus> {
        retryCalls++
        if (offline) return offlineFailure()
        return statusByJob[jobId]?.let { AiCallResult.Success(it) }
            ?: AiCallResult.Failure(AiFailure.Api(404, error("not_found", "任务不存在", retryable = false)))
    }

    override suspend fun cancelJob(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
    ): AiCallResult<AiJobStatus> {
        cancelCalls++
        if (offline) return offlineFailure()
        return statusByJob[jobId]?.let { AiCallResult.Success(it) }
            ?: AiCallResult.Failure(AiFailure.Api(404, error("not_found", "任务不存在", retryable = false)))
    }

    override suspend fun reanalyzeHighlights(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
        request: AiReanalysisRequest,
    ): AiCallResult<AiJobStatus> {
        reanalyzeCalls++
        reanalysisRequests += request
        if (offline) return offlineFailure()
        return statusByJob[jobId]?.let { AiCallResult.Success(it) }
            ?: AiCallResult.Failure(AiFailure.Api(404, error("not_found", "任务不存在", retryable = false)))
    }

    override suspend fun highlightReviews(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
    ): AiCallResult<AiCloudReviewSnapshot> {
        highlightReviewsCalls++
        if (offline) return offlineFailure()
        val account = accountFor(accessToken)
            ?: return AiCallResult.Failure(
                AiFailure.Api(401, error(AiErrorCodes.AuthenticationRequired, "登录已失效", retryable = false)),
            )
        val owner = jobOwner[jobId]
        if (owner != null && owner != account) {
            return AiCallResult.Failure(AiFailure.Api(404, error("not_found", "任务不存在", retryable = false)))
        }
        val status = statusByJob[jobId]
            ?: return AiCallResult.Failure(AiFailure.Api(404, error("not_found", "任务不存在", retryable = false)))
        val reviews = cloudReviews["$account:$jobId"]?.values?.toList().orEmpty()
        return AiCallResult.Success(
            AiCloudReviewSnapshot(
                jobId = jobId,
                resultVersion = status.resultVersion,
                reviews = reviews,
            ),
        )
    }

    override suspend fun updateHighlightReview(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        highlightId: String,
        idempotencyKey: String,
        request: AiCloudReviewUpdate,
    ): AiCallResult<AiCloudHighlightReview> {
        updateHighlightReviewCalls++
        if (offline) return offlineFailure()
        val account = accountFor(accessToken)
            ?: return AiCallResult.Failure(
                AiFailure.Api(401, error(AiErrorCodes.AuthenticationRequired, "登录已失效", retryable = false)),
            )
        val owner = jobOwner[jobId]
        if (owner != null && owner != account) {
            return AiCallResult.Failure(AiFailure.Api(404, error("not_found", "任务不存在", retryable = false)))
        }
        val status = statusByJob[jobId]
            ?: return AiCallResult.Failure(AiFailure.Api(404, error("not_found", "任务不存在", retryable = false)))
        val result = resultByJob[jobId]
            ?: return AiCallResult.Failure(AiFailure.Api(409, error("result_not_ready", "结果尚未发布", retryable = false)))
        val requestKey = "$account:$jobId:$highlightId:$idempotencyKey"
        reviewRequestResults[requestKey]?.let { (previousRequest, previousResult) ->
            return if (previousRequest == request) {
                AiCallResult.Success(previousResult)
            } else {
                AiCallResult.Failure(AiFailure.Api(409, error("idempotency_conflict", "请求内容已改变", retryable = false)))
            }
        }
        if (request.baseResultVersion != status.resultVersion) {
            return AiCallResult.Failure(
                AiFailure.Api(409, error("result_version_conflict", "分析结果已更新", retryable = false)),
            )
        }
        if (result.highlights.none { it.id == highlightId }) {
            return AiCallResult.Failure(
                AiFailure.Api(409, error("highlight_not_found", "当前结果中不存在该高光", retryable = false)),
            )
        }
        request.edited?.let { range ->
            if (!com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightReviewRules.isValidRange(range, result.durationMs)) {
                return AiCallResult.Failure(
                    AiFailure.Api(422, error("invalid_range", "时间范围无效", retryable = false)),
                )
            }
        }
        val byJob = cloudReviews.getOrPut("$account:$jobId") { mutableMapOf() }
        val existing = byJob[highlightId]
        val expected = existing?.reviewVersion ?: 0L
        if (request.expectedReviewVersion != expected) {
            return AiCallResult.Failure(
                AiFailure.Api(409, error("review_conflict", "审核记录已在其他设备更新", retryable = false)),
            )
        }
        val updated = AiCloudHighlightReview(
            highlightId = highlightId,
            status = request.status,
            edited = request.edited,
            baseResultVersion = request.baseResultVersion,
            resultVersion = status.resultVersion,
            reviewVersion = expected + 1,
            updatedAtMs = now(),
        )
        byJob[highlightId] = updated
        reviewRequestResults[requestKey] = request to updated
        return AiCallResult.Success(updated)
    }

    override suspend fun updateHighlightReviews(
        server: AiServiceAddress,
        accessToken: String,
        jobId: String,
        idempotencyKey: String,
        request: AiCloudReviewBatchUpdate,
    ): AiCallResult<AiCloudReviewSnapshot> {
        updateHighlightReviewCalls++
        if (offline) return offlineFailure()
        val expectedReviews = mutableMapOf<String, AiCloudHighlightReview>()
        for (item in request.reviews) {
            val single = updateHighlightReview(
                server = server,
                accessToken = accessToken,
                jobId = jobId,
                highlightId = item.highlightId,
                idempotencyKey = "$idempotencyKey:${item.highlightId}",
                request = AiCloudReviewUpdate(
                    expectedReviewVersion = item.expectedReviewVersion,
                    baseResultVersion = request.baseResultVersion,
                    status = item.status,
                    edited = item.edited,
                ),
            )
            when (single) {
                is AiCallResult.Failure -> return single
                is AiCallResult.Success -> expectedReviews[item.highlightId] = single.value
            }
        }
        val account = accountFor(accessToken).orEmpty()
        val all = cloudReviews["$account:$jobId"]?.values?.toList().orEmpty()
        return AiCallResult.Success(
            AiCloudReviewSnapshot(
                jobId = jobId,
                resultVersion = request.baseResultVersion,
                reviews = all,
            ),
        )
    }
}

internal object DeviceTestCipher : AiCredentialCipher {
    private const val MASK = 0x5A

    override fun encrypt(plaintext: ByteArray): ByteArray =
        ByteArray(plaintext.size) { (plaintext[it].toInt() xor MASK).toByte() }

    override fun decrypt(blob: ByteArray): ByteArray =
        ByteArray(blob.size) { (blob[it].toInt() xor MASK).toByte() }
}

internal data class Ai02RepositoryFiles(
    val root: File,
    val credentialsFile: File = File(root, "credentials.bin"),
    val snapshotsRoot: File = File(root, "snapshots"),
    val journalRoot: File = File(root, "operations"),
) {
    fun repository(
        api: AiMobileApi,
        io: CoroutineDispatcher = Dispatchers.IO,
        now: () -> Long = System::currentTimeMillis,
    ): DefaultAiRepository = DefaultAiRepository(
        api = api,
        credentials = AiCredentialFileStore(credentialsFile, DeviceTestCipher, io),
        snapshots = FileAiSnapshotStore(snapshotsRoot, io),
        journal = FileAiOperationJournal(journalRoot, io),
        clock = now,
    )

    companion object {
        fun create(root: File): Ai02RepositoryFiles =
            Ai02RepositoryFiles(root).also { it.root.mkdirs() }
    }
}

internal fun loadDeviceAiExamples(context: android.content.Context): Phase11Examples =
    context.assets.open("phase11-examples.json").bufferedReader(Charsets.UTF_8).use { input ->
        Phase11Examples.parse(input.readText())
    }

internal fun saveDeviceScreenshot(bitmap: Bitmap, file: File) {
    file.parentFile?.mkdirs()
    FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
}
