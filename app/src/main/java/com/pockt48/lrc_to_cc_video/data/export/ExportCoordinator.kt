package com.pockt48.lrc_to_cc_video.data.export

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.pockt48.lrc_to_cc_video.data.export.engine.ExportEngine
import com.pockt48.lrc_to_cc_video.data.export.engine.LegacyExportEngine
import com.pockt48.lrc_to_cc_video.data.export.engine.Media3ExportEngine
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.settings.ExportEngineSwitch
import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportBackground
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ExportTaskReconciliation
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
    private val artifactVerifier: ExportArtifactVerifier,
    private val foreground: ExportForegroundSession = ExportForegroundSession(),
) {
    private val mutex = Mutex()
    private val status = MutableStateFlow<ExportState>(ExportState.Idle)
    val state = status.asStateFlow()
    @Volatile private var work: Work? = null
    @Volatile private var restored = false
    @Volatile private var stalled: Pair<String, ExportStalledException>? = null
    private val diagnosticsStore by lazy { ExportDiagnosticsStore(context) }

    private data class Work(
        val id: String,
        val plan: ExportPlan,
        val engine: ExportEngine,
        val lease: VideoLease? = null,
        val encoderControl: ExportEncoderControl,
        val foregroundRunId: String? = null,
        val ownsForegroundRun: Boolean = false,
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
        if (!plan.frameRateAuthorized) {
            throw IllegalStateException("项目保存的输出帧率无效，请重新选择帧率后再导出")
        }
        if (plan.frameRateFps !in OutputPresets.FRAME_RATES) {
            throw IllegalStateException("输出帧率无效，请重新选择帧率后再导出")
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
                // 运行身份在互斥区内申请/释放，保证并发回滚任务完成后下一任务能按序获得同一入口。
                val requestedRun = plan.foregroundRunId
                val (runId, ownsRun) = if (requestedRun != null) {
                    // 真实宿主接入后必须绑定到仍有效的前台运行；未接入宿主的旧测试/工具实例保持兼容。
                    if (foreground.isHostAttached() && !foreground.isRunActive(requestedRun)) {
                        throw IllegalStateException("导出运行已中断，请重新开始导出")
                    }
                    requestedRun to false
                } else {
                    when (val started = foreground.beginRun(ExportRunKind.Single, ownerId = plan.projectId ?: plan.requestId)) {
                        is ExportRunStart.Started -> started.runId to true
                        is ExportRunStart.Denied -> {
                            if (started.reason == ExportStartDenial.Busy) return@withLock
                            throw IllegalStateException(ExportForegroundSession.denialMessage(started.reason))
                        }
                    }
                }
                var accepted = false
                var previousJournal: ExportJournal.Record? = null
                var journalWritten = false
                var imageId: String? = null
                try {
                    val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(Date())
                    val token = UUID.randomUUID().toString()
                    val requestedId = plan.requestId
                    val id = requestedId ?: "$timestamp-$token"
                    if (requestedId != null) {
                        require(requestedId.matches(TASK_ID_PATTERN)) { "导出任务标识格式无效" }
                    }
                    val defaultName = "幕刻_${timestamp.replace('-', '_')}_${token.take(8)}.mp4"
                    // 显式命名（AI 高光片段）必须避免覆盖已有文件；冲突时追加序号。
                    val filename = plan.outputName?.let { desired ->
                        withContext(Dispatchers.IO) { gallery.resolveUniqueName(desired, plan.outputFolder) }
                    } ?: defaultName
                    val kind = engines.read()
                    val record = ExportJournal.Record(
                        id = id,
                        outputName = filename,
                        background = ExportBackground.from(plan.style),
                        folder = plan.outputFolder,
                        engine = kind,
                        mode = plan.mode,
                        audio = plan.audio,
                        batchId = plan.batchId,
                        itemId = plan.itemId,
                        projectId = plan.projectId,
                        source = plan.source,
                    )
                    imageId = "task-$id"
                    val baseSnapshot = if (picture == null) plan else {
                        val image = images.copy(picture.image, imageId)
                        plan.copy(style = plan.style.copy(customBackground = picture.copy(image = image)))
                    }
                    val snapshot = baseSnapshot.copy(foregroundRunId = runId)
                    previousJournal = withContext(Dispatchers.IO) { journal.read() }
                    withContext(NonCancellable) {
                        withContext(Dispatchers.IO) { journal.write(record) }
                    }
                    journalWritten = true
                    currentCoroutineContext().ensureActive()
                    val foregroundGate = object : ExportForegroundGate {
                        override suspend fun awaitAdmission(): Boolean = foreground.awaitAdmission(runId)
                    }
                    work = Work(
                        id,
                        snapshot,
                        engineFor(kind, plan),
                        lease,
                        ExportEncoderControl(
                            taskId = id,
                            expectedCodecName = null,
                            foregroundGate = foregroundGate,
                        ),
                        foregroundRunId = runId,
                        ownsForegroundRun = ownsRun,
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
                            val failedId = runCatching { plan.requestId }.getOrNull()
                            if (failedId != null) {
                                withContext(Dispatchers.IO) { journal.clearTask(failedId) }
                            }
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
                            if (ownsRun) foreground.finishRun(runId)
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

    /** 返回任务绑定的前台运行身份；未绑定（旧任务/恢复记录）返回 null。 */
    fun foregroundRunId(id: String): String? = work?.takeIf { it.id == id }?.foregroundRunId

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

    /** 取出并清除指定任务因长时间无进度被安全中止的原因，供服务归类为可重试超时失败。 */
    fun consumeStalled(id: String): ExportStalledException? {
        val current = stalled?.takeIf { it.first == id } ?: return null
        stalled = null
        return current.second
    }

    fun markCancelling(id: String) {
        status.update { state ->
            if (state is ExportState.Working && state.id == id) state.copy(cancelling = true) else state
        }
    }

    suspend fun encodeAndPublish(id: String, job: Job, onProgress: (Int) -> Unit): ExportState.Saved {
        val active = checkNotNull(work?.takeIf { it.id == id }) { "找不到导出任务" }
        val file = temporaryFile(id)
        val detector = ExportStallDetector(
            taskId = id,
            durationUs = active.plan.clip.durationUs,
            frameRateFps = active.plan.frameRateFps,
            stallThresholdMs = ExportStallConfig.stallThresholdMs.coerceAtLeast(1L),
            clock = { SystemClock.elapsedRealtime() },
        )
        val heartbeatIntervalMs = ExportStallConfig.heartbeatIntervalMs.coerceAtLeast(50L)
        val runId = active.foregroundRunId
        try {
            return coroutineScope {
                val watchdog = launch(Dispatchers.IO) {
                    while (isActive) {
                        delay(heartbeatIntervalMs)
                        if (runId != null && foreground.isTemporarilySuspended(runId)) {
                            // 临时失焦（取消确认框/权限弹窗/分屏失焦/旋转）期间编码被准入闸门挂起等待，
                            // 等待时间不得计为卡死；系统撤销由停止原因驱动，不属于此分支。
                            detector.onActivity()
                        }
                        val diagnostics = detector.heartbeat(file.length())
                        Log.i(TAG, "diagnostics ${diagnostics.logLine()}")
                        diagnosticsStore.write(diagnostics)
                        if (diagnostics.stalled) {
                            Log.e(TAG, "exportStalled ${diagnostics.logLine()}")
                            // 以带原因的任务取消安全中止编码/发布，避免界面永久停留在处理中，
                            // 并阻止相册发布阶段继续写出未完成结果；Service 会识别原因并归类为 Timeout 失败。
                            val failure = ExportStalledException(diagnostics)
                            stalled = id to failure
                            job.cancel(failure)
                            break
                        }
                    }
                }
                try {
                    encodeAndPublishWatched(active, file, id, job, detector, onProgress)
                } finally {
                    watchdog.cancel()
                }
            }
        } catch (error: Throwable) {
            if (error !is CancellationException) {
                detector.onError(error)
                val diagnostics = detector.heartbeat(if (file.exists()) file.length() else 0L)
                Log.e(TAG, "exportFailureDiagnostics ${diagnostics.logLine()}", error)
                withContext(NonCancellable + Dispatchers.IO) { diagnosticsStore.write(diagnostics) }
            }
            throw error
        }
    }

    private suspend fun encodeAndPublishWatched(
        active: Work,
        file: File,
        id: String,
        job: Job,
        detector: ExportStallDetector,
        onProgress: (Int) -> Unit,
    ): ExportState.Saved {
        val startedAtMs = SystemClock.elapsedRealtime()
        val encodingLogged = AtomicBoolean(false)
        fun logStage(stage: ExportStage) =
            Log.i(TAG, "stage=$stage task=$id atMs=${SystemClock.elapsedRealtime() - startedAtMs}")
        try {
            job.ensureActive()
            detector.onStage(ExportStage.Initializing)
            status.update {
                if (it is ExportState.Working && it.id == id) {
                    it.copy(startedAtMs = startedAtMs, stage = ExportStage.Initializing)
                } else {
                    it
                }
            }
            logStage(ExportStage.Initializing)
            val runId = active.foregroundRunId
            // P2-01：编码期间并发监听系统撤销（后台/锁屏/进程中断），不再仅依赖进度回调或发布前检查。
            val capture = coroutineScope {
                val scopeJob = coroutineContext[Job]
                val stopWatcher = if (runId == null) null else launch {
                    foreground.stopReason.collect { stop ->
                        if (stop != null && stop.first == runId && stop.second != ExportStopReason.UserCancelled) {
                            Log.i(TAG, "Export $id interrupted by ${stop.second}")
                            scopeJob?.cancel(ExportForegroundInterruptedException())
                        }
                    }
                }
                try {
                    if (runId != null && !foreground.awaitAdmission(runId)) {
                        throw ExportForegroundInterruptedException()
                    }
                    job.ensureActive()
                    active.engine.encode(
                        file,
                        active.plan,
                        images,
                        active.encoderControl,
                    ) { progress ->
                        if (encodingLogged.compareAndSet(false, true)) {
                            detector.onStage(ExportStage.Encoding)
                            logStage(ExportStage.Encoding)
                        }
                        detector.onProgress(progress)
                        updateProgress(id, progress, ExportStage.Encoding)
                        onProgress(progress)
                    }
                } finally {
                    stopWatcher?.cancel()
                }
            }
            job.ensureActive()
            // 编码完成进入验证/发布前：临时失焦等待恢复；系统撤销立即中断。
            if (runId != null && !foreground.awaitAdmission(runId)) {
                throw ExportForegroundInterruptedException()
            }
            detector.onStage(ExportStage.Finalizing)
            logStage(ExportStage.Finalizing)
            updateProgress(id, 99, ExportStage.Finalizing)
            Log.i(
                TAG,
                "encoderCapture task=$id requested=${capture.requestedCodecName} " +
                    "actualVideo=${capture.capturedVideoCodecName} actualAudio=${capture.capturedAudioCodecName} " +
                    "source=${capture.captureSource}",
            )
            val spec = OutputSpec(active.plan.style.size.width, active.plan.style.size.height, active.plan.frameRateFps)
            // Finalizing 阶段会对成片做容器全 sample 扫描与完整解码，长视频在慢速设备上可能超过
            // 180 秒；将校验内部的真实进展回传给卡死检测器，避免把正常校验误判为卡死。
            val verification = artifactVerifier.verify(file, active.plan, spec) {
                detector.onActivity()
            }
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
            // 发布提交点前再次校验交互前台准入：切后台/锁屏撤销运行后不得继续发布；
            // 若已跨过发布提交点则交由 finishLocked/recover 对账，绝不重复发布。
            if (runId != null && !foreground.awaitAdmission(runId)) {
                throw ExportForegroundInterruptedException()
            }
            val record = checkNotNull(journal.read()?.takeIf { it.id == id }).copy(bytes = file.length())
            journal.write(record)
            return try {
                detector.onStage(ExportStage.Saving)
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
        val finishedRun = work?.takeIf { it.ownsForegroundRun }?.foregroundRunId
        work = null
        if (stalled?.first == id) stalled = null
        lease?.release()
        if (finishedRun != null) foreground.finishRun(finishedRun)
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
        val previous = journal.readTask(id) ?: journal.read()?.takeIf { it.id == id }
        val engine = previous?.engine ?: ExportEngineKind.Legacy
        val mode = previous?.mode ?: ExportMode.PureDanmu
        val audio = previous?.audio ?: ExportAudioTrack.PureDanmu
        val folder = previous?.folder ?: OutputPreferences.DefaultFolder
        val outputName = previous?.outputName
        val batchId = previous?.batchId
        val itemId = previous?.itemId
        val projectId = previous?.projectId
        val source = previous?.source ?: com.pockt48.lrc_to_cc_video.domain.model.ExportSource.Single
        val record = when (result) {
            is ExportState.Saved -> ExportJournal.Record(
                id, "saved", uri = result.uri, outputName = result.filename,
                background = result.background ?: previous?.background, folder = folder,
                engine = engine, mode = mode, audio = result.audio,
                batchId = batchId, itemId = itemId, projectId = projectId, source = source,
            )
            is ExportState.Failed -> ExportJournal.Record(
                id, "failed", message = result.message, outputName = outputName, background = previous?.background,
                folder = folder, engine = engine, mode = mode, audio = audio, failure = result.kind,
                batchId = batchId, itemId = itemId, projectId = projectId, source = source,
            )
            is ExportState.Cancelled -> ExportJournal.Record(
                id, "cancelled", outputName = outputName, background = previous?.background,
                folder = folder, engine = engine, mode = mode, audio = audio,
                batchId = batchId, itemId = itemId, projectId = projectId, source = source,
            )
            is ExportState.Interrupted -> ExportJournal.Record(
                id, "interrupted", outputName = outputName, background = previous?.background,
                folder = folder, engine = engine, mode = mode, audio = audio,
                batchId = batchId, itemId = itemId, projectId = projectId, source = source,
            )
            else -> error("Export $id has not reached a terminal state")
        }
        journal.write(record)
    }

    /** 兼容入口：无法确认时返回 null；需要区分确定未发布与状态未知时使用 [reconcileTaskStatus]。 */
    suspend fun reconcileTask(taskId: String): ExportState? = when (val result = reconcileTaskStatus(taskId)) {
        is ExportTaskReconciliation.Published -> result.state
        is ExportTaskReconciliation.NotPublished -> result.state
        ExportTaskReconciliation.Unknown -> null
    }

    /**
     * 按任务 ID 核对持久化记录与相册发布结果；不依赖全局最新状态。
     * 读取异常、记录缺失/损坏、状态无法识别或终态写入失败均返回 [ExportTaskReconciliation.Unknown]，
     * 绝不作为确定未发布处理；确认未发布时才返回 [ExportTaskReconciliation.NotPublished]。
     */
    suspend fun reconcileTaskStatus(taskId: String): ExportTaskReconciliation = withContext(Dispatchers.IO) {
        val record = try {
            journal.readTask(taskId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "Could not read task journal for $taskId", error)
            return@withContext ExportTaskReconciliation.Unknown
        } ?: return@withContext ExportTaskReconciliation.Unknown
        if (record.id != taskId) return@withContext ExportTaskReconciliation.Unknown
        when (record.status) {
            "saved" -> (record.terminalState() as? ExportState.Saved)
                ?.let { ExportTaskReconciliation.Published(it) }
                ?: ExportTaskReconciliation.Unknown
            "failed" -> ExportTaskReconciliation.NotPublished(record.terminalState())
            "cancelled" -> ExportTaskReconciliation.NotPublished(ExportState.Cancelled(taskId))
            "interrupted" -> ExportTaskReconciliation.NotPublished(ExportState.Interrupted(taskId))
            "active" -> {
                val recovered = if (record.bytes > 0) {
                    gallery.checkPublished(record) ?: return@withContext ExportTaskReconciliation.Unknown
                } else {
                    ExportState.Interrupted(taskId)
                }
                val persisted = try {
                    when (recovered) {
                        is ExportState.Saved -> journal.writeTask(
                            record.copy(
                                status = "saved",
                                uri = recovered.uri,
                                outputName = recovered.filename,
                                background = recovered.background,
                                audio = recovered.audio,
                            ),
                        )
                        is ExportState.Interrupted -> journal.writeTask(record.copy(status = "interrupted"))
                        else -> Unit
                    }
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Log.w(TAG, "Could not persist reconciled task journal for $taskId", error)
                    false
                }
                if (!persisted) return@withContext ExportTaskReconciliation.Unknown
                when (recovered) {
                    is ExportState.Saved -> ExportTaskReconciliation.Published(recovered)
                    is ExportState.Interrupted -> ExportTaskReconciliation.NotPublished(recovered)
                    else -> ExportTaskReconciliation.Unknown
                }
            }
            else -> ExportTaskReconciliation.Unknown
        }
    }

    suspend fun clearTaskRecord(taskId: String) {
        withContext(Dispatchers.IO) { journal.clearTask(taskId) }
    }

    /** 合成与合并导出只有 Media3 实现，Legacy 引擎没有该路径，因此不受引擎开关影响。 */
    private fun engineFor(kind: ExportEngineKind, plan: ExportPlan): ExportEngine =
        if (plan.composition || plan.concatenated) {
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
        val TASK_ID_PATTERN = Regex("[A-Za-z0-9._-]{1,96}")
    }
}
