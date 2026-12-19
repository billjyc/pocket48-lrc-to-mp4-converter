package com.pockt48.lrc_to_cc_video.data.export

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.pockt48.lrc_to_cc_video.data.export.engine.ExportEngine
import com.pockt48.lrc_to_cc_video.data.export.engine.LegacyExportEngine
import com.pockt48.lrc_to_cc_video.data.export.engine.Media3ExportEngine
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.settings.ExportEngineSwitch
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportBackground
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.policy.ExportAuthorization
import com.pockt48.lrc_to_cc_video.domain.policy.ExportAuthorizationEvaluator
import com.pockt48.lrc_to_cc_video.domain.policy.ExportExecutionBinding
import com.pockt48.lrc_to_cc_video.domain.policy.ExportWarningAuthority
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.repository.VideoLease
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Singleton
internal class ExportCoordinator @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val journal: ExportJournal,
    private val gallery: GalleryPublisher,
    private val works: MediaStoreVideos,
    private val images: BackgroundImageFiles,
    private val engines: ExportEngineSwitch,
    private val legacyEngine: LegacyExportEngine,
    private val media3Engine: Media3ExportEngine,
    private val assets: VideoAssets,
    private val environmentCollector: DeviceEnvironmentCollector,
    private val declarationQuery: DeclarationCapabilityQuery,
    private val capabilityCoordinator: CapabilityQueryCoordinator,
    private val warningAuthority: ExportWarningAuthority,
    private val artifactVerifier: ExportArtifactVerifier,
) {
    private val gateScope = Any()
    private val exportGate = ExportAuthorizationEvaluator(
        coordinator = capabilityCoordinator,
        environmentCollector = environmentCollector,
        declarationQuery = declarationQuery,
        scope = gateScope,
    )
    private val mutex = Mutex()
    private val status = MutableStateFlow<ExportState>(ExportState.Idle)
    val state = status.asStateFlow()
    @Volatile private var work: Work? = null
    @Volatile private var restored = false

    private data class Work(
        val id: String,
        val plan: ExportPlan,
        val engine: ExportEngine,
        val lease: VideoLease? = null,
        val encoderControl: ExportEncoderControl,
    )

    suspend fun restore() {
        if (restored) return
        mutex.withLock {
            if (restored) return@withLock
            val previous = withContext(Dispatchers.IO) {
                images.prepareDrafts()
                if (work == null) images.sweep("task-", emptySet())
                val record = journal.read() ?: return@withContext ExportState.Idle
                deleteTemporaryFile(record.id)
                if (record.status != "active") return@withContext record.terminalState()
                val recovered = if (record.bytes > 0) gallery.recover(record) else ExportState.Interrupted(record.id)
                saveTerminal(record.id, recovered)
                recovered
            }
            status.update { previous }
            restored = true
        }
    }

    suspend fun submit(plan: ExportPlan, startService: (String) -> Unit) {
        // 实际执行前独立校验：帧率授权边界 + 冻结 FPS 集合 + 最新设备环境/Registry 下的策略决议。
        // 门禁拒绝时不恢复/写入日志、不申请素材租约、不启动前台服务、不创建任务。
        if (!plan.frameRateAuthorized) {
            throw IllegalStateException("项目保存的输出帧率无效，请重新选择帧率后再导出")
        }
        if (plan.frameRateFps !in OutputPresets.FRAME_RATES) {
            throw IllegalStateException("输出帧率无效，请重新选择帧率后再导出")
        }
        val spec = OutputSpec(plan.style.size.width, plan.style.size.height, plan.frameRateFps)
        val authorization = exportGate.authorize(spec, plan.mode)
        val authorized = when (authorization) {
            is ExportAuthorization.Authorized -> authorization
            is ExportAuthorization.Denied -> throw IllegalStateException(authorization.message)
        }
        val resolution = authorized.resolution
        // 警告确认不应由调用方布尔值决定：AllowWithWarning 必须持有与计划内容及最新授权上下文绑定的确认令牌。
        val binding = if (authorized.warningRequired) {
            ExportExecutionBinding.of(plan, authorized.authorizationContext)
        } else {
            null
        }
        if (binding != null && !warningAuthority.matches(plan.warningConfirmationToken, binding)) {
            throw IllegalStateException("当前规格需要确认导出警告，请重新确认后再导出")
        }
        // 路径 A（Allow）的已验证编码器身份来自 Matched 记录；路径 B（AllowWithWarning）只记录、不核验。
        val expectedCodecName = (authorized.authorizationContext.verifiedMatch as? VerifiedMatchResult.Matched)
            ?.record?.encoder?.codecName
        if (!authorized.warningRequired && expectedCodecName == null) {
            throw IllegalStateException("已验证导出缺少编码器记录，暂不可导出")
        }
        restore()
        val picture = plan.style.customBackground
        var lease: VideoLease? = null
        var leaseTransferred = false
        try {
            // 合成要先锁定素材：解析访问有效性并占住私有副本，避免运行中被清理或替换。
            // 在 NonCancellable 上下文内完成“获取 → 写入持有变量”，避免 IO 返回瞬间取消导致租约丢失所有权。
            withContext(NonCancellable) {
                lease = acquireLease(plan)
            }
            mutex.withLock {
                if (work != null) return@withLock
                var accepted = false
                var previousJournal: ExportJournal.Record? = null
                var journalWritten = false
                var imageId: String? = null
                try {
                    // 初步快速校验；最终原子校验放在全部挂起准备工作完成后、发布任务/启动服务前。
                    if (!capabilityCoordinator.isCurrent(resolution.token)) {
                        throw IllegalStateException("设备能力策略已过期，请重试")
                    }
                    if (binding != null) {
                        val confirmation = plan.warningConfirmationToken
                        if (!warningAuthority.matches(confirmation, binding)) {
                            throw IllegalStateException("警告确认已失效，请重新确认后再导出")
                        }
                    }
                    val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(Date())
                    val token = UUID.randomUUID().toString()
                    val id = "$timestamp-$token"
                    val defaultName = "幕刻_${timestamp.replace('-', '_')}_${token.take(8)}.mp4"
                    // 显式命名（AI 高光片段）必须避免覆盖已有文件；冲突时追加序号。
                    val filename = plan.outputName?.let { desired ->
                        withContext(Dispatchers.IO) { gallery.resolveUniqueName(desired, plan.outputFolder) }
                    } ?: defaultName
                    val kind = engines.read()
                    val record = ExportJournal.Record(id, outputName = filename, background = ExportBackground.from(plan.style),
                        folder = plan.outputFolder, engine = kind, mode = plan.mode, audio = plan.audio)
                    imageId = "task-$id"
                    val snapshot = if (picture == null) plan else {
                        val image = images.copy(picture.image, imageId)
                        plan.copy(style = plan.style.copy(customBackground = picture.copy(image = image)))
                    }
                    previousJournal = withContext(Dispatchers.IO) { journal.read() }
                    withContext(NonCancellable) {
                        withContext(Dispatchers.IO) { journal.write(record) }
                    }
                    journalWritten = true
                    // 全部可能挂起的准备工作完成后，原子地重新校验能力令牌并消费警告确认令牌（中间无挂起点）。
                    if (!capabilityCoordinator.isCurrent(resolution.token)) {
                        throw IllegalStateException("设备能力策略已过期，请重试")
                    }
                    if (binding != null) {
                        val confirmation = plan.warningConfirmationToken
                        if (!warningAuthority.consume(confirmation, binding)) {
                            throw IllegalStateException("警告确认已失效，请重新确认后再导出")
                        }
                    }
                    if (!capabilityCoordinator.isCurrent(resolution.token)) {
                        throw IllegalStateException("设备能力策略已过期，请重试")
                    }
                    currentCoroutineContext().ensureActive()
                    work = Work(
                        id,
                        snapshot,
                        engineFor(kind, plan),
                        lease,
                        ExportEncoderControl(taskId = id, expectedCodecName = expectedCodecName),
                    )
                    accepted = true
                    leaseTransferred = true
                    status.update {
                        ExportState.Working(id, stage = ExportStage.Preparing, size = plan.style.size, durationMs = plan.durationMs,
                            frameRateFps = plan.frameRateFps, templateName = picture?.let { it.name ?: "自定义背景" },
                            projectName = plan.projectName, clip = plan.clip.takeUnless { plan.fullProject })
                    }
                    try {
                        startService(id)
                    } catch (error: Exception) {
                        Log.e(TAG, "Could not start export $id", error)
                        finishLocked(id, ExportState.Failed(id, "无法启动后台生成：${error.localizedMessage.orEmpty()}"))
                    }
                } finally {
                    if (!accepted) {
                        // 回滚与新任务接受共享同一导出互斥：失败任务 A 的回滚不会覆盖/删除之后任务 B 的 Journal。
                        withContext(NonCancellable) {
                            if (journalWritten) {
                                val previous = previousJournal
                                withContext(Dispatchers.IO) {
                                    if (previous == null) journal.clear() else journal.write(previous)
                                }
                            }
                            if (picture != null && imageId != null) {
                                val cleanupId = imageId
                                withContext(Dispatchers.IO) { images.delete(cleanupId) }
                            }
                        }
                    }
                }
            }
        } finally {
            if (!leaseTransferred) {
                val ownedLease = lease
                if (ownedLease != null) {
                    withContext(NonCancellable) { ownedLease.release() }
                }
            }
        }
    }

    /**
     * 取得素材租约。[ExportMode.Composition] 缺少可用素材时直接拒绝提交，
     * 交给调用方提示重新导入；纯弹幕不读素材，不需要租约。
     */
    private suspend fun acquireLease(plan: ExportPlan): VideoLease? {
        if (!plan.composition) return null
        val asset = plan.video ?: throw IllegalStateException("缺少可用的视频素材，无法导出完整合成")
        val lease = withContext(NonCancellable + Dispatchers.IO) { assets.lease(asset.id) }
            ?: throw IllegalStateException("视频素材已从素材库移除，请重新导入后再导出")
        if (!lease.available) {
            withContext(NonCancellable) { lease.release() }
            throw IllegalStateException("视频素材已失效，请重新导入后再导出")
        }
        return lease
    }

    fun hasWork(id: String) = work?.id == id

    fun markCancelling(id: String) {
        status.update { state ->
            if (state is ExportState.Working && state.id == id) state.copy(cancelling = true) else state
        }
    }

    suspend fun encodeAndPublish(id: String, job: Job, onProgress: (Int) -> Unit): ExportState.Saved {
        val active = checkNotNull(work?.takeIf { it.id == id }) { "找不到导出任务" }
        val file = temporaryFile(id)
        val startedAtMs = SystemClock.elapsedRealtime()
        val encodingLogged = AtomicBoolean(false)
        fun logStage(stage: ExportStage) =
            Log.i(TAG, "stage=$stage task=$id atMs=${SystemClock.elapsedRealtime() - startedAtMs}")
        try {
            job.ensureActive()
            status.update {
                if (it is ExportState.Working && it.id == id) {
                    it.copy(startedAtMs = startedAtMs, stage = ExportStage.Initializing)
                } else {
                    it
                }
            }
            logStage(ExportStage.Initializing)
            val capture = active.engine.encode(
                file,
                active.plan,
                images,
                active.encoderControl,
            ) { progress ->
                if (encodingLogged.compareAndSet(false, true)) logStage(ExportStage.Encoding)
                updateProgress(id, progress, ExportStage.Encoding)
                onProgress(progress)
            }
            job.ensureActive()
            logStage(ExportStage.Finalizing)
            updateProgress(id, 99, ExportStage.Finalizing)
            // 路径 A（Allow）核验实际编码器身份；路径 B（AllowWithWarning）只受控记录实际编码器，不认定 VERIFIED。
            val encoderPath = if (active.encoderControl.expectedCodecName != null) "A" else "B"
            Log.i(
                TAG,
                "encoderCapture task=$id path=$encoderPath requested=${capture.requestedCodecName} " +
                    "actualVideo=${capture.capturedVideoCodecName} actualAudio=${capture.capturedAudioCodecName} " +
                    "source=${capture.captureSource}",
            )
            // B-04 发布前门禁：编码器身份核验（路径 A）+ 产物验证（容器/音轨/帧率统计/FFmpeg 完整解码）。
            // 任一不通过即 Fail Closed，不写 bytes、不发布相册，最终由 finally 清理临时文件。
            val encoderFailures = ExportEncoderVerification.verify(active.encoderControl, capture)
            if (encoderFailures.isNotEmpty()) {
                throw IllegalStateException("编码器身份验证失败：${encoderFailures.joinToString("；")}")
            }
            val spec = OutputSpec(active.plan.style.size.width, active.plan.style.size.height, active.plan.frameRateFps)
            val verification = artifactVerifier.verify(file, active.plan, spec)
            val stats = verification.ptsStats
            Log.i(
                TAG,
                "artifactVerification task=$id passed=${verification.passed} containerPassed=${verification.containerPassed} " +
                    "decodePassed=${verification.decodePassed} timedOut=${verification.timedOut} " +
                    "expectedFrames=${stats?.expectedFrameCount} actualFrames=${stats?.actualFrameCount} " +
                    "missingFrames=${stats?.missingFrameCount} extraFrames=${stats?.extraFrameCount} " +
                    "firstPtsUs=${stats?.firstPtsUs} lastPtsUs=${stats?.lastPtsUs} " +
                    "averageFps=${stats?.averageFps} targetDurationUs=${stats?.targetDurationUs} " +
                    "actualDurationUs=${stats?.actualDurationUs} durationDeltaUs=${stats?.durationDeltaUs} " +
                    "frameRateTolerancePolicy=${verification.frameRateTolerancePolicy} failures=${verification.failures}",
            )
            if (!verification.passed) {
                throw IllegalStateException("产物验证失败：${verification.failures.joinToString("；")}")
            }
            job.ensureActive()
            val record = checkNotNull(journal.read()?.takeIf { it.id == id }).copy(bytes = file.length())
            journal.write(record)
            return try {
                updateProgress(id, 99, ExportStage.Saving)
                logStage(ExportStage.Saving)
                gallery.publish(file, record, job) { uri ->
                    journal.write(record.copy(uri = uri.toString()))
                }.also {
                    Log.i(TAG, "stage=Done task=$id atMs=${SystemClock.elapsedRealtime() - startedAtMs}")
                }
            } catch (error: IOException) {
                throw IllegalStateException("无法写入相册，请检查保存目录是否可用后重试", error)
            } catch (error: SecurityException) {
                throw IllegalStateException("没有权限保存到相册，请检查系统权限后重试", error)
            }
        } finally {
            deleteTemporaryFile(id)
        }
    }

    suspend fun complete(id: String, result: ExportState) = mutex.withLock {
        if (hasWork(id)) finishLocked(id, result)
    }

    private suspend fun finishLocked(id: String, result: ExportState) {
        var terminal = result
        try {
            withContext(Dispatchers.IO) {
                work?.plan?.style?.customBackground?.image?.id?.let(images::delete)
                val record = journal.read()?.takeIf { it.id == id && it.bytes > 0 }
                if (result !is ExportState.Saved && record != null) {
                    val recovered = gallery.recover(record)
                    if (recovered is ExportState.Saved) terminal = recovered
                }
                saveTerminal(id, terminal)
                (terminal as? ExportState.Saved)?.let { saved ->
                    try {
                        works.rememberPublished(saved)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w(TAG, "Could not index background mode for the published work", error)
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            restored = false
            Log.e(TAG, "Could not reconcile terminal state for $id", error)
        }
        val lease = work?.lease
        work = null
        lease?.release()
        status.update { terminal }
    }

    /** 阶段只前进不后退；进度与阶段都按「已到达的最远处」对外呈现。 */
    private fun updateProgress(id: String, progress: Int, stage: ExportStage = ExportStage.Encoding) {
        status.update { state ->
            if (state is ExportState.Working && state.id == id && !state.cancelling) {
                state.copy(
                    progress = maxOf(state.progress, progress),
                    stage = if (stage.ordinal > state.stage.ordinal) stage else state.stage,
                )
            } else {
                state
            }
        }
    }

    private fun saveTerminal(id: String, result: ExportState) {
        val previous = journal.read()?.takeIf { it.id == id }
        val engine = previous?.engine ?: ExportEngineKind.Legacy
        val mode = previous?.mode ?: ExportMode.PureDanmu
        val audio = previous?.audio ?: ExportAudioTrack.PureDanmu
        val record = when (result) {
            is ExportState.Saved -> ExportJournal.Record(id, "saved", uri = result.uri, outputName = result.filename,
                background = result.background, engine = engine, mode = mode, audio = result.audio)
            is ExportState.Failed -> ExportJournal.Record(id, "failed", message = result.message, engine = engine, mode = mode,
                audio = audio, failure = result.kind)
            is ExportState.Cancelled -> ExportJournal.Record(id, "cancelled", engine = engine, mode = mode, audio = audio)
            is ExportState.Interrupted -> ExportJournal.Record(id, "interrupted", engine = engine, mode = mode, audio = audio)
            else -> error("Export $id has not reached a terminal state")
        }
        journal.write(record)
    }

    /** 合成只有 Media3 实现，Legacy 引擎没有该路径，因此不受引擎开关影响。 */
    private fun engineFor(kind: ExportEngineKind, plan: ExportPlan): ExportEngine =
        if (plan.composition) {
            media3Engine
        } else {
            when (kind) {
                ExportEngineKind.Legacy -> legacyEngine
                ExportEngineKind.Media3 -> media3Engine
            }
        }

    private fun temporaryFile(id: String) = File(context.cacheDir, "comments-$id.mp4")

    private fun deleteTemporaryFile(id: String) {
        val file = temporaryFile(id)
        if (file.exists() && !file.delete()) Log.w(TAG, "Could not delete temporary output for $id")
    }

    private companion object {
        const val TAG = "ExportCoordinator"
    }
}
