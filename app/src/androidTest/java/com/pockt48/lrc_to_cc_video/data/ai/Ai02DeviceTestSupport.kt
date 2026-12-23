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

    fun resetCounters() {
        statusCalls = 0
        resultCalls = 0
        createCalls = 0
        retryCalls = 0
        cancelCalls = 0
        reanalyzeCalls = 0
        capabilitiesCalls = 0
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
