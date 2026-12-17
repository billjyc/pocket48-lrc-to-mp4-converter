package com.pockt48.lrc_to_cc_video.data.ai.upload

import com.pockt48.lrc_to_cc_video.data.ai.audio.AiAudioDigester
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiOssClient
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiOssPutOutcome
import com.pockt48.lrc_to_cc_video.domain.ai.AiAudioProfileRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAccountScope
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudio
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioDeclare
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionErrorCode
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioExtractionException
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCallResult
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateJobRequest
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCreateOptions
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiFailure
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiServiceAddress
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSource
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskAudio
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskError
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskPhase
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskRecord
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskStart
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadGrant
import com.pockt48.lrc_to_cc_video.domain.ai.model.microsecondsToMilliseconds
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioExtractor
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioUploads
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiRepository
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 本地音频提取 → 摘要 → 上传授权 → OSS 直传 → complete 核验 → 幂等创建分析任务。
 *
 * 任务由应用级 [taskScope] 持有，页面退出不会取消；恢复信息持久化到 [taskStore]，
 * 重启后通过 [restore] 还原为可恢复任务，再由 [resume] 使用同一幂等操作标识继续。
 */
internal class AiAudioUploadCoordinator(
    private val assets: VideoAssets,
    private val extractor: AiAudioExtractor,
    private val digester: AiAudioDigester,
    private val repository: AiRepository,
    private val ossClient: AiOssClient,
    private val taskStore: AiUploadTaskStore,
    private val files: AiUploadFiles,
    private val taskScope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val taskIdGenerator: () -> String = { UUID.randomUUID().toString() },
) : AiAudioUploads {
    private val _states = MutableStateFlow<Map<String, AiUploadTaskState>>(emptyMap())
    override val states: StateFlow<Map<String, AiUploadTaskState>> = _states

    private val flows = HashMap<String, MutableStateFlow<AiUploadTaskState?>>()
    private val activeJobs = HashMap<String, Job>()
    private val cancelRequested = HashSet<String>()
    private val metaLock = Any()

    private sealed interface VerifyOutcome {
        data class Success(val record: AiUploadTaskRecord) : VerifyOutcome
        data class Failure(
            val record: AiUploadTaskRecord,
            val error: AiUploadTaskError,
            val uploadMissing: Boolean = false,
        ) : VerifyOutcome
    }

    private sealed interface UploadOutcome {
        data class Verified(val record: AiUploadTaskRecord) : UploadOutcome
        data class Failure(
            val record: AiUploadTaskRecord,
            val stage: AiAudioUploadStage,
            val error: AiUploadTaskError,
        ) : UploadOutcome
    }

    override fun observe(taskId: String): StateFlow<AiUploadTaskState?> = synchronized(metaLock) {
        flows.getOrPut(taskId) { MutableStateFlow(_states.value[taskId]) }
    }

    override suspend fun submit(request: AiAudioUploadRequest): AiUploadTaskStart {
        val scope = activeScope()
            ?: return AiUploadTaskStart.Rejected(
                AiUploadTaskError("authentication_required", "请先登录 AI 服务", retryable = true),
            )
        validateRequest(request)?.let { return AiUploadTaskStart.Rejected(it) }
        val capabilities = repository.capabilities.value
        val gate = capabilities.gate
        if (!gate.canUpload) {
            return AiUploadTaskStart.Rejected(
                AiUploadTaskError("capability_disabled", "当前服务未开启音频上传", retryable = false),
            )
        }
        if (!gate.canAnalyze) {
            return AiUploadTaskStart.Rejected(
                AiUploadTaskError("capability_disabled", "当前服务未开启 AI 分析", retryable = false),
            )
        }
        if (request.options.highlights && !gate.canRequestHighlights) {
            return AiUploadTaskStart.Rejected(
                AiUploadTaskError("capability_disabled", "当前服务不支持高光分析", retryable = false),
            )
        }
        val danmaku = request.danmaku
        if (danmaku is AiDanmaku.Inline) {
            if (!gate.canSubmitInlineDanmaku) {
                return AiUploadTaskStart.Rejected(
                    AiUploadTaskError("capability_disabled", "当前服务不支持提交弹幕", retryable = false),
                )
            }
            val maxInlineItems = capabilities.capabilities?.maxInlineItems ?: 0
            if (danmaku.items.size > maxInlineItems) {
                return AiUploadTaskStart.Rejected(
                    AiUploadTaskError("invalid_request", "弹幕条目超过服务端上限", retryable = false),
                )
            }
        }
        val asset = try {
            assets.verify(request.assetId)
        } catch (error: Exception) {
            null
        }
        if (asset == null || !asset.available) {
            return AiUploadTaskStart.Rejected(
                AiUploadTaskError("source_unavailable", "原片不可用，请重新关联素材", retryable = false),
            )
        }
        val sourceDurationMs = microsecondsToMilliseconds(asset.metadata.durationUs)
        if (sourceDurationMs <= 0 || sourceDurationMs > MAX_SOURCE_DURATION_MS) {
            return AiUploadTaskStart.Rejected(
                AiUploadTaskError("source_unavailable", "原片时长无效或超过分析上限", retryable = false),
            )
        }
        val existing = try {
            taskStore.list(scope)
        } catch (error: IOException) {
            return AiUploadTaskStart.Rejected(
                AiUploadTaskError("local_io", "读取本地任务记录失败", retryable = true),
            )
        }.firstOrNull { record ->
            record.assetId == request.assetId &&
                record.sourceFingerprint == asset.fingerprint &&
                record.request == request &&
                record.phase != AiUploadTaskPhase.Cancelled &&
                !(record.phase == AiUploadTaskPhase.Failed && !record.errorRetryable)
        }
        if (existing != null) {
            val active = synchronized(metaLock) { activeJobs[existing.taskId]?.isActive == true }
            val state = if (active) {
                _states.value[existing.taskId] ?: AiUploadTaskState.Working(
                    existing.taskId,
                    suggestedStage(existing),
                )
            } else {
                stateForRecord(scope, existing).also(::publish)
            }
            return AiUploadTaskStart.Started(existing.taskId, state)
        }

        val taskId = taskIdGenerator()
        val record = AiUploadTaskRecord(
            taskId = taskId,
            assetId = request.assetId,
            sourceId = asset.id,
            sourceFingerprint = asset.fingerprint,
            sourceDurationMs = sourceDurationMs,
            sourceUri = sourceUri(asset.access),
            request = request,
            phase = AiUploadTaskPhase.Extracting,
            updatedAtMs = clock(),
        )
        if (!persist(scope, record)) {
            return AiUploadTaskStart.Rejected(
                AiUploadTaskError("local_io", "无法保存本地任务记录", retryable = true),
            )
        }
        val state = AiUploadTaskState.Working(taskId, AiAudioUploadStage.Extracting)
        publish(state)
        launchTask(scope, taskId)
        return AiUploadTaskStart.Started(taskId, state)
    }

    override suspend fun restore(): List<AiUploadTaskState> {
        val scope = repository.session.value.scopeOrNull ?: return emptyList()
        val records = try {
            taskStore.list(scope)
        } catch (error: IOException) {
            return emptyList()
        }.sortedBy { it.updatedAtMs }
        val restored = mutableListOf<AiUploadTaskState>()
        for (record in records) {
            val active = synchronized(metaLock) { activeJobs[record.taskId]?.isActive == true }
            if (active) {
                _states.value[record.taskId]?.let { restored += it }
                continue
            }
            val state = stateForRecord(scope, record)
            publish(state)
            restored += state
        }
        return restored
    }

    override suspend fun resume(taskId: String): Boolean {
        val scope = activeScope() ?: return false
        val record = try {
            taskStore.load(scope, taskId)
        } catch (error: IOException) {
            null
        } ?: return false
        if (record.phase == AiUploadTaskPhase.Completed || record.phase == AiUploadTaskPhase.Cancelled) return false
        if (record.phase == AiUploadTaskPhase.Failed && !record.errorRetryable) return false
        val alreadyActive = synchronized(metaLock) { activeJobs[taskId]?.isActive == true }
        if (alreadyActive) return true
        val resumed = record.copy(
            phase = resumptionPhase(record),
            errorCode = null,
            errorMessage = null,
            errorRetryable = false,
            errorRequestId = null,
            updatedAtMs = clock(),
        )
        if (!persist(scope, resumed)) return false
        val state = AiUploadTaskState.Working(taskId, suggestedStage(resumed))
        publish(state)
        launchTask(scope, taskId)
        return true
    }

    override suspend fun cancel(taskId: String) {
        val job = synchronized(metaLock) {
            cancelRequested.add(taskId)
            activeJobs[taskId]
        }
        if (job != null && job.isActive) {
            job.cancel(CancellationException("用户取消上传任务"))
            job.join()
            val stillPending = synchronized(metaLock) { cancelRequested.remove(taskId) }
            if (stillPending) {
                val scope = activeScope() ?: repository.session.value.scopeOrNull ?: return
                finalizeCancelWithoutJob(scope, taskId)
            }
            return
        }
        val scope = activeScope() ?: repository.session.value.scopeOrNull
        if (scope == null) {
            synchronized(metaLock) { cancelRequested.remove(taskId) }
            return
        }
        val record = try {
            taskStore.load(scope, taskId)
        } catch (error: IOException) {
            null
        }
        if (record == null) {
            synchronized(metaLock) { cancelRequested.remove(taskId) }
            return
        }
        if (record.phase == AiUploadTaskPhase.Completed || record.phase == AiUploadTaskPhase.Cancelled) {
            synchronized(metaLock) { cancelRequested.remove(taskId) }
            return
        }
        finalizeCancelWithoutJob(scope, taskId, record)
        synchronized(metaLock) { cancelRequested.remove(taskId) }
    }

    private suspend fun finalizeCancelWithoutJob(
        scope: AiAccountScope,
        taskId: String,
        existing: AiUploadTaskRecord? = null,
    ) {
        val record = existing ?: try {
            taskStore.load(scope, taskId)
        } catch (error: IOException) {
            null
        } ?: return
        val cancelled = record.copy(phase = AiUploadTaskPhase.Cancelled, updatedAtMs = clock())
        persist(scope, cancelled)
        withContext(NonCancellable) {
            runCatching { files.deleteTaskFiles(scope, taskId) }
        }
        publish(AiUploadTaskState.Cancelled(taskId))
    }

    private fun launchTask(scope: AiAccountScope, taskId: String) {
        val job = taskScope.launch(start = CoroutineStart.LAZY) {
            val self = coroutineContext[Job]
            try {
                runTask(scope, taskId)
            } finally {
                synchronized(metaLock) {
                    if (activeJobs[taskId] === self) activeJobs.remove(taskId)
                }
            }
        }
        synchronized(metaLock) {
            activeJobs[taskId] = job
        }
        job.start()
    }

    private suspend fun runTask(scope: AiAccountScope, taskId: String) {
        var record = try {
            taskStore.load(scope, taskId)
        } catch (error: IOException) {
            null
        } ?: return
        var sentCreate = false
        try {
            val session = repository.session.value
            if (session !is AiSessionState.Active || session.scope != scope) {
                return failTask(
                    scope, taskId, record, suggestedStage(record),
                    AiUploadTaskError("authentication_required", "登录状态已失效，请重新登录后恢复任务", true),
                    deleteFiles = false,
                )
            }
            val capabilityState = repository.capabilities.value
            val gate = capabilityState.gate
            if (!gate.canUpload || !gate.canAnalyze) {
                return failTask(
                    scope, taskId, record, suggestedStage(record),
                    AiUploadTaskError("capability_disabled", "当前服务未开启音频上传或分析", false),
                    deleteFiles = false,
                )
            }
            if (record.request.options.highlights && !gate.canRequestHighlights) {
                return failTask(
                    scope, taskId, record, suggestedStage(record),
                    AiUploadTaskError("capability_disabled", "当前服务不支持高光分析", false),
                    deleteFiles = false,
                )
            }
            if (record.request.danmaku is AiDanmaku.Inline && !gate.canSubmitInlineDanmaku) {
                return failTask(
                    scope, taskId, record, suggestedStage(record),
                    AiUploadTaskError("capability_disabled", "当前服务不支持提交弹幕", false),
                    deleteFiles = false,
                )
            }

            val audioFile = files.audioFile(scope, taskId, record.sourceFingerprint)
            val audioMeta = record.audio
            val cacheUsable = audioMeta != null &&
                audioFile.isFile &&
                audioFile.length() == audioMeta.declare.sizeBytes
            if (!cacheUsable) {
                publish(AiUploadTaskState.Working(taskId, AiAudioUploadStage.Extracting))
                record = record.copy(phase = AiUploadTaskPhase.Extracting, audio = null, updatedAtMs = clock())
                if (!persist(scope, record)) {
                    return failTask(
                        scope, taskId, record, AiAudioUploadStage.Extracting,
                        AiUploadTaskError("local_io", "无法保存任务记录", true),
                        deleteFiles = false,
                    )
                }
                val lease = try {
                    assets.lease(record.assetId)
                } catch (error: Exception) {
                    null
                }
                if (lease == null || !lease.available) {
                    lease?.release()
                    return failTask(
                        scope, taskId, record, AiAudioUploadStage.Extracting,
                        AiUploadTaskError("source_unavailable", "原片不可用，请重新关联素材", false),
                        deleteFiles = true,
                    )
                }
                val extractedMeta: AiUploadTaskAudio
                try {
                    if (lease.asset.fingerprint != record.sourceFingerprint) {
                        return failTask(
                            scope, taskId, record, AiAudioUploadStage.Extracting,
                            AiUploadTaskError("source_changed", "原片内容已变化，请重新创建分析任务", false),
                            deleteFiles = true,
                        )
                    }
                    audioFile.parentFile?.mkdirs()
                    val extracted = try {
                        extractor.extract(lease.asset, audioFile) { progress ->
                            publish(
                                AiUploadTaskState.Working(
                                    taskId,
                                    AiAudioUploadStage.Extracting,
                                    progress.processedBytes,
                                    progress.totalBytes,
                                ),
                            )
                        }
                    } catch (error: AiAudioExtractionException) {
                        val mapped = extractionError(error)
                        return failTask(
                            scope, taskId, record, AiAudioUploadStage.Extracting,
                            mapped,
                            deleteFiles = !mapped.retryable,
                        )
                    }
                    if (extracted.outputBytes <= 0) {
                        return failTask(
                            scope, taskId, record, AiAudioUploadStage.Extracting,
                            AiUploadTaskError("local_io", "音频提取结果为空", true),
                            deleteFiles = true,
                        )
                    }
                    publish(AiUploadTaskState.Working(taskId, AiAudioUploadStage.Hashing))
                    val digests = try {
                        digester.digest(audioFile)
                    } catch (error: IOException) {
                        return failTask(
                            scope, taskId, record, AiAudioUploadStage.Hashing,
                            AiUploadTaskError("local_io", "计算音频摘要失败", true),
                            deleteFiles = false,
                        )
                    }
                    if (digests.sizeBytes != extracted.outputBytes) {
                        return failTask(
                            scope, taskId, record, AiAudioUploadStage.Hashing,
                            AiUploadTaskError("local_io", "音频文件大小与提取结果不一致", true),
                            deleteFiles = true,
                        )
                    }
                    val declare = AiAudioDeclare(
                        format = extracted.format,
                        mime = extracted.mime,
                        codec = extracted.codec,
                        sampleRateHz = extracted.sampleRateHz,
                        channels = extracted.channelCount,
                        sizeBytes = digests.sizeBytes,
                        durationMs = extracted.durationMs,
                        audioSha256 = digests.sha256,
                        contentMd5 = digests.contentMd5,
                    )
                    extractedMeta = AiUploadTaskAudio(declare, extracted.audioOffsetMs)
                } finally {
                    lease.release()
                }
                record = record.copy(phase = AiUploadTaskPhase.Extracted, audio = extractedMeta, updatedAtMs = clock())
                if (!persist(scope, record)) {
                    return failTask(
                        scope, taskId, record, AiAudioUploadStage.Hashing,
                        AiUploadTaskError("local_io", "无法保存提取结果", true),
                        deleteFiles = false,
                    )
                }
            }

            val taskAudio = record.audio ?: return failTask(
                scope, taskId, record, AiAudioUploadStage.Hashing,
                AiUploadTaskError("local_io", "音频信息缺失", true),
                deleteFiles = false,
            )
            val declare = taskAudio.declare
            val latestCaps = repository.capabilities.value.capabilities
            if (!AiAudioProfileRules.supports(latestCaps, declare)) {
                val message = AiAudioProfileRules.rejectionMessage(latestCaps, declare) ?: "当前服务不支持该音频规格"
                return failTask(
                    scope, taskId, record, AiAudioUploadStage.Declaring,
                    AiUploadTaskError("unsupported_audio_profile", message, false),
                    deleteFiles = true,
                )
            }

            if (!record.verified) {
                var existingUploadId = record.uploadId
                if (existingUploadId != null && record.uploadAttempted) {
                    when (val verified = verifyUpload(scope, taskId, record, existingUploadId, declare.sizeBytes)) {
                        is VerifyOutcome.Success -> record = verified.record
                        is VerifyOutcome.Failure -> {
                            record = verified.record
                            if (!verified.uploadMissing) {
                                return failTask(
                                    scope, taskId, record, AiAudioUploadStage.Verifying,
                                    verified.error,
                                    deleteFiles = !verified.error.retryable && !isUploadExpiredCode(verified.error.code),
                                )
                            }
                        }
                    }
                }
                if (!record.verified) {
                    publish(AiUploadTaskState.Working(taskId, AiAudioUploadStage.Declaring))
                    record = record.copy(phase = AiUploadTaskPhase.Declaring, updatedAtMs = clock())
                    if (!persist(scope, record)) {
                        return failTask(
                            scope, taskId, record, AiAudioUploadStage.Declaring,
                            AiUploadTaskError("local_io", "无法保存任务记录", true),
                            deleteFiles = false,
                        )
                    }
                    val declareOpId = uploadDeclareOperationId(taskId, record.declareAttempt)
                    sessionError(scope)?.let { error ->
                        return failTask(
                            scope, taskId, record, AiAudioUploadStage.Declaring, error,
                            deleteFiles = false,
                        )
                    }
                    val grant = when (val grantResult = repository.declareAudioUpload(declareOpId, declare)) {
                        is AiCallResult.Failure -> {
                            val mapped = mapFailure(grantResult.failure)
                            if (isUploadExpiredCode(mapped.code)) {
                                val reset = record.copy(
                                    declareAttempt = record.declareAttempt + 1,
                                    uploadId = null,
                                    uploadAttempted = false,
                                    verified = false,
                                    bindUntilMs = null,
                                )
                                return failTask(
                                    scope, taskId, reset, AiAudioUploadStage.Declaring,
                                    AiUploadTaskError("upload_expired", "上传授权已过期，请重试", true, mapped.requestId),
                                    deleteFiles = false,
                                )
                            }
                            return failTask(
                                scope, taskId, record, AiAudioUploadStage.Declaring,
                                mapped,
                                deleteFiles = !mapped.retryable,
                            )
                        }
                        is AiCallResult.Success -> grantResult.value
                    }
                    if (grant.sizeBytes != declare.sizeBytes) {
                        return failTask(
                            scope, taskId, record, AiAudioUploadStage.Declaring,
                            AiUploadTaskError("grant_mismatch", "上传授权与音频大小不一致", false),
                            deleteFiles = true,
                        )
                    }
                    if (clock() >= grant.expiresAtMs) {
                        val reset = record.copy(
                            declareAttempt = record.declareAttempt + 1,
                            uploadId = null,
                            uploadAttempted = false,
                            verified = false,
                            bindUntilMs = null,
                        )
                        return failTask(
                            scope, taskId, reset, AiAudioUploadStage.Declaring,
                            AiUploadTaskError("upload_expired", "上传授权已过期，请重试", true),
                            deleteFiles = false,
                        )
                    }
                    record = record.copy(
                        phase = AiUploadTaskPhase.Uploading,
                        uploadId = grant.uploadId,
                        uploadAttempted = false,
                        verified = false,
                        bindUntilMs = null,
                        updatedAtMs = clock(),
                    )
                    if (!persist(scope, record)) {
                        return failTask(
                            scope, taskId, record, AiAudioUploadStage.Uploading,
                            AiUploadTaskError("local_io", "无法保存任务记录", true),
                            deleteFiles = false,
                        )
                    }
                    when (val uploaded = uploadAudio(scope, taskId, record, grant, audioFile, declare.sizeBytes)) {
                        is UploadOutcome.Verified -> record = uploaded.record
                        is UploadOutcome.Failure -> {
                            record = uploaded.record
                            return failTask(
                                scope, taskId, record, uploaded.stage, uploaded.error,
                                deleteFiles = !uploaded.error.retryable && !isUploadExpiredCode(uploaded.error.code),
                            )
                        }
                    }
                }
            }

            if (record.jobId == null) {
                val createRequest = buildCreateRequest(record)
                if (createRequest == null) {
                    return failTask(
                        scope, taskId, record, AiAudioUploadStage.CreatingJob,
                        AiUploadTaskError("local_io", "任务请求数据不完整", true),
                        deleteFiles = false,
                    )
                }
                publish(AiUploadTaskState.Working(taskId, AiAudioUploadStage.CreatingJob))
                record = record.copy(phase = AiUploadTaskPhase.CreatingJob, updatedAtMs = clock())
                if (!persist(scope, record)) {
                    return failTask(
                        scope, taskId, record, AiAudioUploadStage.CreatingJob,
                        AiUploadTaskError("local_io", "无法保存任务记录", true),
                        deleteFiles = false,
                    )
                }
                sessionError(scope)?.let { error ->
                    return failTask(
                        scope, taskId, record, AiAudioUploadStage.CreatingJob, error,
                        deleteFiles = false,
                    )
                }
                sentCreate = true
                when (val createResult = repository.createJob(createOperationId(taskId), createRequest)) {
                    is AiCallResult.Failure -> {
                        val mapped = mapFailure(createResult.failure)
                        return failTask(
                            scope, taskId, record, AiAudioUploadStage.CreatingJob,
                            mapped,
                            deleteFiles = !mapped.retryable,
                        )
                    }
                    is AiCallResult.Success -> {
                        val jobId = createResult.value.jobId
                        record = record.copy(
                            phase = AiUploadTaskPhase.Completed,
                            jobId = jobId,
                            errorCode = null,
                            errorMessage = null,
                            errorRetryable = false,
                            errorRequestId = null,
                            updatedAtMs = clock(),
                        )
                        if (!persist(scope, record)) {
                            return failTask(
                                scope, taskId, record, AiAudioUploadStage.CreatingJob,
                                AiUploadTaskError("local_io", "任务状态保存失败", true),
                                deleteFiles = false,
                            )
                        }
                        withContext(NonCancellable) {
                            runCatching { files.deleteTaskFiles(scope, taskId) }
                        }
                        publish(AiUploadTaskState.Completed(taskId, jobId))
                    }
                }
            } else {
                record = record.copy(phase = AiUploadTaskPhase.Completed, updatedAtMs = clock())
                persist(scope, record)
                withContext(NonCancellable) {
                    runCatching { files.deleteTaskFiles(scope, taskId) }
                }
                publish(AiUploadTaskState.Completed(taskId, record.jobId!!))
            }
        } catch (cancelled: CancellationException) {
            val userCancel = synchronized(metaLock) { cancelRequested.remove(taskId) }
            if (userCancel) {
                if (sentCreate) {
                    // 远端创建请求结果未知：不得显示已取消，保留记录供同键恢复核验。
                    val interrupted = record.copy(
                        phase = AiUploadTaskPhase.Interrupted,
                        updatedAtMs = clock(),
                    )
                    withContext(NonCancellable) {
                        runCatching { persist(scope, interrupted) }
                        runCatching { files.deleteTaskFiles(scope, taskId) }
                    }
                    publish(AiUploadTaskState.Interrupted(taskId, AiAudioUploadStage.CreatingJob, recoverable = true))
                } else {
                    withContext(NonCancellable) {
                        val cancelledRecord = record.copy(
                            phase = AiUploadTaskPhase.Cancelled,
                            updatedAtMs = clock(),
                        )
                        runCatching { persist(scope, cancelledRecord) }
                        runCatching { files.deleteTaskFiles(scope, taskId) }
                    }
                    publish(AiUploadTaskState.Cancelled(taskId))
                }
                throw cancelled
            }
            throw cancelled
        } catch (error: Exception) {
            failTask(
                scope, taskId, record, suggestedStage(record),
                AiUploadTaskError("local_io", error.message ?: "上传任务异常", true),
                deleteFiles = false,
            )
        }
    }

    private suspend fun uploadAudio(
        scope: AiAccountScope,
        taskId: String,
        initialRecord: AiUploadTaskRecord,
        grant: AiUploadGrant,
        audioFile: File,
        expectedSize: Long,
    ): UploadOutcome {
        var record = initialRecord
        var putAttempts = 0
        while (putAttempts < MAX_UPLOAD_PUT_ATTEMPTS) {
            coroutineContext.ensureActive()
            sessionError(scope)?.let { error ->
                return UploadOutcome.Failure(record, AiAudioUploadStage.Uploading, error)
            }
            if (clock() >= grant.expiresAtMs) {
                val reset = expireUpload(record)
                return UploadOutcome.Failure(
                    reset,
                    AiAudioUploadStage.Declaring,
                    AiUploadTaskError("upload_expired", "上传授权已过期，请重试", true),
                )
            }
            putAttempts++
            record = record.copy(
                phase = AiUploadTaskPhase.Uploading,
                uploadId = grant.uploadId,
                uploadAttempted = true,
                updatedAtMs = clock(),
            )
            if (!persist(scope, record)) {
                return UploadOutcome.Failure(
                    record,
                    AiAudioUploadStage.Uploading,
                    AiUploadTaskError("local_io", "无法保存任务记录", true),
                )
            }
            publish(AiUploadTaskState.Working(taskId, AiAudioUploadStage.Uploading, 0L, grant.sizeBytes))
            val outcome = ossClient.put(grant, audioFile) { uploadedBytes ->
                publish(
                    AiUploadTaskState.Working(
                        taskId,
                        AiAudioUploadStage.Uploading,
                        uploadedBytes.coerceIn(0L, grant.sizeBytes),
                        grant.sizeBytes,
                    ),
                )
            }
            when (outcome) {
                AiOssPutOutcome.Uploaded -> {
                    return uploadOutcomeFromVerify(
                        verifyUpload(scope, taskId, record, grant.uploadId, expectedSize),
                    )
                }
                AiOssPutOutcome.ObjectExists -> {
                    // 不覆盖已有对象，只能通过 complete 核验。
                    return uploadOutcomeFromVerify(
                        verifyUpload(scope, taskId, record, grant.uploadId, expectedSize),
                    )
                }
                is AiOssPutOutcome.Failed -> {
                    if (!outcome.retryable) {
                        return UploadOutcome.Failure(
                            record,
                            AiAudioUploadStage.Uploading,
                            AiUploadTaskError("oss_upload_failed", outcome.message, false),
                        )
                    }
                    val verified = verifyUpload(scope, taskId, record, grant.uploadId, expectedSize)
                    when (verified) {
                        is VerifyOutcome.Success -> return UploadOutcome.Verified(verified.record)
                        is VerifyOutcome.Failure -> {
                            record = verified.record
                            if (
                                verified.uploadMissing &&
                                putAttempts < MAX_UPLOAD_PUT_ATTEMPTS &&
                                clock() < grant.expiresAtMs
                            ) {
                                continue
                            }
                            return UploadOutcome.Failure(
                                record,
                                AiAudioUploadStage.Verifying,
                                verified.error,
                            )
                        }
                    }
                }
            }
        }
        return UploadOutcome.Failure(
            record,
            AiAudioUploadStage.Uploading,
            AiUploadTaskError("oss_upload_failed", "OSS 上传失败，请重试", true),
        )
    }

    private fun uploadOutcomeFromVerify(verified: VerifyOutcome): UploadOutcome = when (verified) {
        is VerifyOutcome.Success -> UploadOutcome.Verified(verified.record)
        is VerifyOutcome.Failure -> UploadOutcome.Failure(
            verified.record,
            AiAudioUploadStage.Verifying,
            verified.error,
        )
    }

    private suspend fun verifyUpload(
        scope: AiAccountScope,
        taskId: String,
        record: AiUploadTaskRecord,
        uploadId: String,
        expectedSize: Long,
    ): VerifyOutcome {
        sessionError(scope)?.let { error ->
            return VerifyOutcome.Failure(record, error)
        }
        publish(AiUploadTaskState.Working(taskId, AiAudioUploadStage.Verifying))
        return when (val result = repository.completeAudioUpload(uploadId)) {
            is AiCallResult.Failure -> {
                val failure = result.failure
                val mapped = mapFailure(failure)
                if (isUploadExpiredCode(mapped.code)) {
                    val reset = expireUpload(record)
                    return VerifyOutcome.Failure(
                        reset,
                        AiUploadTaskError("upload_expired", "上传授权已过期，请重试", true, mapped.requestId),
                    )
                }
                VerifyOutcome.Failure(
                    record = record,
                    error = mapped,
                    uploadMissing = isUploadMissing(failure),
                )
            }
            is AiCallResult.Success -> {
                val verified = result.value
                if (verified.uploadId != uploadId) {
                    return VerifyOutcome.Failure(
                        record,
                        AiUploadTaskError("invalid_response", "核验响应与上传 ID 不一致", false),
                    )
                }
                if (verified.sizeBytes != expectedSize) {
                    return VerifyOutcome.Failure(
                        record,
                        AiUploadTaskError("verify_size_mismatch", "服务端核验的音频大小不一致", false),
                    )
                }
                if (verified.bindUntilMs != null && clock() >= verified.bindUntilMs) {
                    val reset = expireUpload(record)
                    return VerifyOutcome.Failure(
                        reset,
                        AiUploadTaskError("upload_bind_expired", "上传对象绑定已过期，请重新上传", true),
                    )
                }
                val updated = record.copy(
                    phase = AiUploadTaskPhase.Verified,
                    uploadId = uploadId,
                    uploadAttempted = true,
                    verified = true,
                    bindUntilMs = verified.bindUntilMs,
                    updatedAtMs = clock(),
                )
                if (!persist(scope, updated)) {
                    return VerifyOutcome.Failure(
                        updated,
                        AiUploadTaskError("local_io", "无法保存核验状态", true),
                    )
                }
                VerifyOutcome.Success(updated)
            }
        }
    }

    private suspend fun failTask(
        scope: AiAccountScope,
        taskId: String,
        record: AiUploadTaskRecord,
        stage: AiAudioUploadStage,
        error: AiUploadTaskError,
        deleteFiles: Boolean,
    ) {
        val updated = record.copy(
            phase = AiUploadTaskPhase.Failed,
            errorCode = error.code,
            errorMessage = error.message,
            errorRetryable = error.retryable,
            errorRequestId = error.requestId,
            updatedAtMs = clock(),
        )
        try {
            taskStore.save(scope, updated)
        } catch (_: IOException) {
            // 本地磁盘不可写时仍发布明确失败状态；恢复由下次启动的持久记录负责。
        }
        if (deleteFiles || !error.retryable) {
            withContext(NonCancellable) {
                runCatching { files.deleteTaskFiles(scope, taskId) }
            }
        }
        publish(AiUploadTaskState.Failed(taskId, error, error.retryable, stage))
    }

    private suspend fun stateForRecord(scope: AiAccountScope, record: AiUploadTaskRecord): AiUploadTaskState {
        val stage = suggestedStage(record)
        return when (record.phase) {
            AiUploadTaskPhase.Completed -> record.jobId?.let { AiUploadTaskState.Completed(record.taskId, it) }
                ?: AiUploadTaskState.Interrupted(record.taskId, stage, recoverable = true)
            AiUploadTaskPhase.Cancelled -> AiUploadTaskState.Cancelled(record.taskId)
            AiUploadTaskPhase.Failed -> AiUploadTaskState.Failed(
                taskId = record.taskId,
                error = AiUploadTaskError(
                    code = record.errorCode ?: "local_io",
                    message = record.errorMessage ?: "任务失败",
                    retryable = record.errorRetryable,
                    requestId = record.errorRequestId,
                ),
                retryable = record.errorRetryable,
                stage = stage,
            )
            else -> AiUploadTaskState.Interrupted(
                taskId = record.taskId,
                stage = stage,
                recoverable = isRecoverable(scope, record),
            )
        }
    }

    private suspend fun isRecoverable(scope: AiAccountScope, record: AiUploadTaskRecord): Boolean {
        if (record.verified || record.uploadId != null || record.jobId != null) return true
        if (record.audio != null && files.audioFile(scope, record.taskId, record.sourceFingerprint).isFile) return true
        return try {
            assets.verify(record.assetId)?.available == true
        } catch (error: Exception) {
            false
        }
    }

    private fun suggestedStage(record: AiUploadTaskRecord): AiAudioUploadStage = when {
        record.jobId != null -> AiAudioUploadStage.CreatingJob
        record.verified -> AiAudioUploadStage.CreatingJob
        record.uploadId != null || record.uploadAttempted -> AiAudioUploadStage.Uploading
        record.audio != null -> AiAudioUploadStage.Declaring
        else -> AiAudioUploadStage.Extracting
    }

    private fun resumptionPhase(record: AiUploadTaskRecord): AiUploadTaskPhase = when {
        record.verified -> AiUploadTaskPhase.CreatingJob
        record.audio == null -> AiUploadTaskPhase.Extracting
        record.uploadId != null -> AiUploadTaskPhase.Uploading
        else -> AiUploadTaskPhase.Declaring
    }

    private fun buildCreateRequest(record: AiUploadTaskRecord): AiCreateJobRequest? {
        val audio = record.audio ?: return null
        val uploadId = record.uploadId ?: return null
        if (!record.verified) return null
        val danmaku = record.request.danmaku
        if (danmaku is AiDanmaku.Reuse) return null
        val declare = audio.declare
        return AiCreateJobRequest(
            schemaVersion = 1,
            uploadId = uploadId,
            source = AiSource(
                sourceId = record.sourceId,
                sourceFingerprint = record.sourceFingerprint,
                durationMs = record.sourceDurationMs,
            ),
            audio = AiAudio(
                audioSha256 = declare.audioSha256,
                durationMs = declare.durationMs,
                audioOffsetMs = audio.audioOffsetMs,
                format = declare.format,
            ),
            danmaku = danmaku,
            options = AiCreateOptions(
                language = record.request.options.language,
                highlights = record.request.options.highlights,
            ),
        )
    }

    private fun validateRequest(request: AiAudioUploadRequest): AiUploadTaskError? {
        if (request.assetId.isBlank()) {
            return AiUploadTaskError("invalid_request", "缺少本地视频素材", false)
        }
        if (request.options.language != "zh") {
            return AiUploadTaskError("invalid_request", "分析语言必须为中文", false)
        }
        return when (val danmaku = request.danmaku) {
            AiDanmaku.Reuse -> AiUploadTaskError("invalid_request", "上传任务不支持 reuse 弹幕模式", false)
            AiDanmaku.None -> null
            is AiDanmaku.Inline -> {
                if (danmaku.offsetMs !in -MAX_SOURCE_DURATION_MS..MAX_SOURCE_DURATION_MS) {
                    return AiUploadTaskError("invalid_request", "弹幕时间偏移超出范围", false)
                }
                val ids = HashSet<String>()
                for (item in danmaku.items) {
                    if (item.id.isEmpty() || item.id.length > 128) {
                        return AiUploadTaskError("invalid_request", "弹幕 ID 非法", false)
                    }
                    if (!ids.add(item.id)) {
                        return AiUploadTaskError("invalid_request", "弹幕 ID 重复", false)
                    }
                    if (item.timeMs < 0) {
                        return AiUploadTaskError("invalid_request", "弹幕时间不能为负", false)
                    }
                    if (item.nickname.length > 64) {
                        return AiUploadTaskError("invalid_request", "弹幕昵称过长", false)
                    }
                    if (item.text.isEmpty() || item.text.length > 512) {
                        return AiUploadTaskError("invalid_request", "弹幕正文长度非法", false)
                    }
                }
                null
            }
        }
    }

    private fun expireUpload(record: AiUploadTaskRecord): AiUploadTaskRecord = record.copy(
        declareAttempt = record.declareAttempt + 1,
        uploadId = null,
        uploadAttempted = false,
        verified = false,
        bindUntilMs = null,
    )

    private fun extractionError(error: AiAudioExtractionException): AiUploadTaskError {
        val retryable = error.code == AiAudioExtractionErrorCode.InsufficientStorage ||
            error.code == AiAudioExtractionErrorCode.IoFailure
        return AiUploadTaskError(
            code = error.code.wireCode,
            message = error.message ?: "音频处理失败",
            retryable = retryable,
        )
    }

    private fun mapFailure(failure: AiFailure): AiUploadTaskError = when (failure) {
        is AiFailure.Api -> AiUploadTaskError(
            code = failure.error.code,
            message = failure.error.message,
            retryable = failure.error.retryable,
            requestId = failure.error.requestId,
        )
        is AiFailure.Network -> AiUploadTaskError("network", failure.message, true)
        is AiFailure.InvalidResponse -> AiUploadTaskError("invalid_response", failure.message, true)
        is AiFailure.InvalidRequest -> AiUploadTaskError("invalid_request", failure.message, false)
        AiFailure.NotAuthenticated -> AiUploadTaskError("authentication_required", "请重新登录后恢复任务", true)
        is AiFailure.CapabilityDisabled -> AiUploadTaskError("capability_disabled", "当前服务不支持该操作", false)
        AiFailure.SessionChanged -> AiUploadTaskError("session_changed", "账号或登录状态已变化，请使用当前账号恢复任务", true)
        is AiFailure.LocalStorage -> AiUploadTaskError("local_storage", failure.message, true)
    }

    private fun isUploadMissing(failure: AiFailure): Boolean {
        val api = failure as? AiFailure.Api ?: return false
        return api.error.code == "upload_missing" || api.error.code == "upload_not_ready"
    }

    private fun isUploadExpiredCode(code: String): Boolean =
        code == "upload_expired" || code == "reupload_required"

    private fun uploadDeclareOperationId(taskId: String, attempt: Int): String =
        "upload-declare:$taskId:$attempt"

    private fun createOperationId(taskId: String): String = "create-job:$taskId"

    private fun sourceUri(access: VideoAssetAccess): String? = when (access) {
        is VideoAssetAccess.Uri -> access.uri
        is VideoAssetAccess.File -> access.path
        VideoAssetAccess.Unavailable -> null
    }

    private suspend fun persist(scope: AiAccountScope, record: AiUploadTaskRecord): Boolean = try {
        taskStore.save(scope, record)
        true
    } catch (error: IOException) {
        false
    }

    private fun activeScope(): AiAccountScope? =
        (repository.session.value as? AiSessionState.Active)?.scope

    private fun sessionError(scope: AiAccountScope): AiUploadTaskError? {
        val session = repository.session.value
        return if (session is AiSessionState.Active && session.scope == scope) {
            null
        } else {
            AiUploadTaskError(
                "session_changed",
                "账号或登录状态已变化，请使用原账号重新登录后恢复任务",
                retryable = true,
            )
        }
    }

    private fun publish(state: AiUploadTaskState) {
        _states.update { it + (state.taskId to state) }
        val flow = synchronized(metaLock) {
            flows.getOrPut(state.taskId) { MutableStateFlow(null) }
        }
        flow.value = state
    }

    private companion object {
        const val MAX_SOURCE_DURATION_MS = 18_000_000L
        const val MAX_UPLOAD_PUT_ATTEMPTS = 2
    }
}
