package com.pockt48.lrc_to_cc_video.data.replay

import android.util.Log
import com.pockt48.lrc_to_cc_video.data.replay.hls.HlsMediaPlaylist
import com.pockt48.lrc_to_cc_video.data.replay.hls.ReplaySegmentDownloader
import com.pockt48.lrc_to_cc_video.data.replay.hls.SegmentProgressTracker
import com.pockt48.lrc_to_cc_video.data.replay.hls.fetchText
import com.pockt48.lrc_to_cc_video.domain.model.RemuxProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadException
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.ReplayPlaylist
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayRemuxer
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 回放下载任务的状态机：解析播放列表 → 下载分片 → 拼接 → remux → 校验 → 登记素材。
 *
 * 与导出链路同构的约束：
 * - 单任务互斥（[Mutex]），重复提交被显式拒绝，不做静默排队。
 * - 任务 ID 由 `liveId` 派生（`replay-<liveId>`），因此「重新下载同一场回放」天然复用已有分片目录，
 *   断点续传不需要额外的续传参数。
 * - 进度单调递增；`totalBytes` 未知时为 null，UI 显示不确定进度。
 * - 成功后才删除工作目录；失败/取消只删派生产物，保留分片以便重试。
 * - 终态写入 journal，进程重启后由 [restore] 还原为 [ReplayDownloadState.Interrupted]。
 */
@Singleton
internal class ReplayDownloadCoordinator @Inject constructor(
    private val journal: ReplayDownloadRecordStore,
    private val files: ReplayDownloadWorkspace,
    private val remuxer: ReplayRemuxer,
    private val assets: VideoAssets,
    @param:Named("download") private val client: OkHttpClient,
    /** 默认仅登记私有素材供 JVM/设备夹具使用；生产由 Hilt 绑定 [PublicStorageReplayPublisher]。 */
    private val publisher: ReplayDownloadPublisher = ReplayDownloadPublisher { file, displayName, sourceId ->
        assets.adopt(file, displayName, sourceId)
    },
) {
    private val mutex = Mutex()
    private val proofMutex = Mutex()
    private val _state = MutableStateFlow<ReplayDownloadState>(ReplayDownloadState.Idle)
    val state: StateFlow<ReplayDownloadState> = _state.asStateFlow()

    @Volatile private var activeId: String? = null
    @Volatile private var activeAttempt: Long = 0L
    private val attemptCounter = AtomicLong(0L)
    private var restored = false

    /** 一次提交对应的内部运行身份：同一 liveId 连续重试时用于隔离旧的启动失败回调。 */
    private data class Started(val id: String, val attempt: Long)

    /**
     * 进程重启时保留失败/取消任务的分片目录，便于用户重试时复用仍有效的分片；
     * 成功任务与孤儿目录仍被回收。派生的大体积中间产物始终清理。
     */
    private fun retainedTaskIdOnRestore(record: ReplayDownloadJournal.Record): String? =
        record.id.takeIf {
            record.status == ReplayDownloadJournal.FAILED || record.status == ReplayDownloadJournal.CANCELLED
        }

    fun taskId(liveId: String): String = "replay-$liveId"

    /** 进程重启后还原上次任务。只做一次。 */
    suspend fun restore() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (restored) return@withLock
            restored = true
            val record = journal.read()
            record?.terminalState()?.let { terminal ->
                val keep = retainedTaskIdOnRestore(record)
                if (keep != null) files.deleteDerived(keep)
                files.pruneExcept(keep)
                _state.value = terminal
                return@withLock
            }
            if (record == null) {
                files.pruneExcept(null)
                return@withLock
            }
            files.deleteDerived(record.id)
            val segments = files.segmentsDirectory(record.id)
                .listFiles { file -> file.name.endsWith(".ts") }?.size ?: 0
            if (segments == 0) {
                files.deleteTask(record.id)
                files.pruneExcept(null)
                _state.value = ReplayDownloadState.Idle
            } else {
                files.pruneExcept(record.id)
                _state.value = ReplayDownloadState.Interrupted(record.id, resumable = true)
            }
        }
    }

    /**
     * 丢弃任务的分片缓存与 journal。仅对非进行中任务生效；进行中任务由取消链路负责。
     * 所有文件操作 best-effort，失败只留日志，不抛出普通异常。
     */
    suspend fun discard(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (activeId == id) return@withLock
            files.deleteTask(id)
            if (journal.read()?.id == id) journal.clear()
            if (idOf(_state.value) == id) _state.value = ReplayDownloadState.Idle
        }
    }

    private fun idOf(state: ReplayDownloadState): String? = when (state) {
        ReplayDownloadState.Idle -> null
        is ReplayDownloadState.Working -> state.id
        is ReplayDownloadState.Saved -> state.id
        is ReplayDownloadState.Failed -> state.id
        is ReplayDownloadState.Cancelled -> state.id
        is ReplayDownloadState.Interrupted -> state.id
    }

    /**
     * 提交下载任务。调用方负责启动前台服务（[startService]）。
     *
     * 同一 `liveId` 的任务 ID 固定，因此重复提交等价于「从已有分片继续」，不会重新下载。
     *
     * @throws ReplayDownloadException 已有任务在跑。
     */
    suspend fun submit(source: ReplayMediaSource, startService: (String) -> Unit) =
        submitInternal(source, startService, allowUnverifiedRedownload = false)

    /** 用户显式“重新下载”：跳过续传前置硬门禁，由下载器按当前播放列表逐片校验复用/重下。 */
    suspend fun redownload(source: ReplayMediaSource, startService: (String) -> Unit) =
        submitInternal(source, startService, allowUnverifiedRedownload = true)

    private suspend fun submitInternal(
        source: ReplayMediaSource,
        startService: (String) -> Unit,
        allowUnverifiedRedownload: Boolean,
    ) = withContext(NonCancellable) {
        restore()
        val id = taskId(source.liveId)
        val started = withContext(Dispatchers.IO) {
            mutex.withLock {
                val current = _state.value
                if (current is ReplayDownloadState.Working) {
                    // 同一回放的在途请求直接合并：复用已有任务与服务，不重复下载。
                    if (current.id == id && !current.cancelling) return@withLock null
                    throw ReplayDownloadException("已有回放正在下载，请先取消或等待完成")
                }
                if (current is ReplayDownloadState.Saved && current.id == id && current.assetId.isNotBlank()) {
                    // 另一入口在本次提交前已完成同一场回放：素材仍有效时直接复用，不重复下载与登记。
                    val leftoverValid = try {
                        assets.verify(current.assetId)?.available == true
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Log.w(TAG, "Could not verify saved replay asset before merging submit", error)
                        false
                    }
                    if (leftoverValid) return@withLock null
                }
                if (current is ReplayDownloadState.Interrupted && current.id == id && !allowUnverifiedRedownload) {
                    // 实际执行续传前再次校验权威记录与分片证据；校验失败时保留原文件，要求重新解析/下载。
                    val check = checkResumable(id, source.liveId)
                    if (!check.resumable) {
                        throw ReplayDownloadException("分片完整性校验未通过，请重新解析并下载")
                    }
                }
                val existingRecord = journal.read()?.takeIf { it.id == id && it.liveId == source.liveId }
                journal.write(
                    ReplayDownloadJournal.Record(
                        id = id,
                        liveId = source.liveId,
                        playlistUrl = source.playlistUrl,
                        title = source.title,
                        streamerName = source.streamerName,
                        startedAtMs = source.startedAtMs,
                        downloadedBytes = existingRecord?.downloadedBytes ?: 0L,
                        segmentCount = existingRecord?.segmentCount ?: 0,
                        completedSegments = existingRecord?.completedSegments ?: 0,
                        segmentManifest = existingRecord?.segmentManifest.orEmpty(),
                        status = ReplayDownloadJournal.ACTIVE,
                    ),
                )
                val attempt = attemptCounter.incrementAndGet()
                activeAttempt = attempt
                activeId = id
                _state.value = ReplayDownloadState.Working(
                    id,
                    source,
                    ReplayDownloadProgress(ReplayDownloadStage.Preparing),
                )
                Started(id, attempt)
            }
        }
        if (started != null) {
            try {
                withContext(Dispatchers.Main.immediate) { startService(started.id) }
            } catch (cancelled: CancellationException) {
                // 启动过程被取消同样不能把任务留在 Working：先回滚本次尝试，再继续传播取消。
                failStartedTask(started, "下载服务启动被取消，请重试")
                throw cancelled
            } catch (error: Exception) {
                val message = serviceStartFailureMessage(error)
                Log.w(TAG, "Could not start replay download service for ${started.id}", error)
                failStartedTask(started, message)
                throw ReplayDownloadException(message, error)
            }
        }
    }

    /**
     * 前台服务启动失败后的状态回滚：仅在本次尝试仍是当前运行身份时生效，
     * 避免旧尝试的迟到失败覆盖新任务或已保存/已取消终态。
     * 保留已下载的有效分片与可信 manifest，只清理本次失败产生的派生大文件。
     */
    private suspend fun failStartedTask(started: Started, message: String) = withContext(NonCancellable) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                if (activeAttempt != started.attempt) return@withLock
                val current = _state.value
                if (current !is ReplayDownloadState.Working || current.id != started.id) return@withLock
                if (activeId == started.id) activeId = null
                files.deleteDerived(started.id)
                val terminal = if (current.cancelling) {
                    ReplayDownloadState.Cancelled(started.id)
                } else {
                    ReplayDownloadState.Failed(started.id, message)
                }
                _state.value = terminal
                saveRecord(started.id, terminal)
            }
        }
    }

    private fun serviceStartFailureMessage(error: Exception): String = when {
        // 通过类名判断避免在 minSdk 28 下直接引用 API 31 类型；运行时仍是系统真实异常实例。
        error.javaClass.name == FOREGROUND_SERVICE_START_NOT_ALLOWED ->
            "系统限制在后台启动下载服务，请将应用切回前台后重试"
        error is IllegalStateException -> "下载服务暂时无法启动，请重试"
        error is SecurityException -> "缺少启动下载服务的权限，请检查系统设置后重试"
        else -> "无法启动下载服务，请重试"
    }

    fun hasWork(id: String): Boolean = activeId == id

    /** 服务/取消 Intent 携带运行身份时，只有身份仍匹配才视为当前有效任务。 */
    fun hasWork(id: String, attempt: Long?): Boolean =
        activeId == id && (attempt == null || activeAttempt == attempt)

    /** 当前运行身份，供启动前台服务时写入 Intent，防止旧请求误取消或覆盖新任务。 */
    fun activeAttemptFor(id: String): Long? = if (activeId == id) activeAttempt else null

    /**
     * D3-06 断点续传前置校验：当前状态必须为可续中断、journal 来源与当前回放一致、
     * 分片目录结构有效且每个分片均有权威长度与 SHA-256 证据匹配。
     * 仅校验本地权威记录与分片，不触发网络解析或下载。
     */
    suspend fun checkResumable(
        id: String,
        expectedLiveId: String? = null,
    ): com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeCheck = withContext(Dispatchers.IO) {
        val current = _state.value as? ReplayDownloadState.Interrupted
        val record = journal.read()
        val proofs = ReplaySegmentManifest.decode(record?.segmentManifest)
        val inspection = files.inspectSegments(
            taskId = id,
            expectedSegmentCount = record?.segmentCount,
            proofs = proofs,
        )
        val evidence = com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeEvidence(
            interruptedId = current?.id,
            interruptedResumable = current?.resumable == true,
            journalId = record?.id,
            journalLiveId = record?.liveId,
            journalHasSource = record?.source() != null,
            expectedLiveId = expectedLiveId,
            segmentsStructureValid = inspection.structureValid,
            segmentsIntegrityConfirmed = inspection.integrityConfirmed,
            segmentCount = inspection.segmentCount,
            journalSegmentCount = record?.segmentCount ?: 0,
            segmentFailureReason = inspection.reason,
        )
        com.pockt48.lrc_to_cc_video.domain.model.ReplayResumeRules.evaluate(id, evidence)
    }

    /**
     * 由服务在任务协程收尾时调用，用于写入终态（含服务侧的超时改写）。
     * 携带 [attempt] 时仅对当前运行身份生效，防止旧服务的迟到终态污染新任务。
     */
    suspend fun complete(
        id: String,
        state: ReplayDownloadState,
        attempt: Long? = null,
    ) = finish(id, state, expectedAttempt = attempt)

    fun markCancelling(id: String) {
        val current = _state.value
        if (current is ReplayDownloadState.Working && current.id == id && !current.cancelling) {
            _state.value = current.copy(cancelling = true)
        }
    }

    /** 由前台服务在 IO 线程调用，串行跑完整个链路并返回终态。 */
    suspend fun execute(
        id: String,
        onProgress: (ReplayDownloadProgress) -> Unit = {},
    ): ReplayDownloadState {
        val record = journal.read()?.takeIf { it.id == id }
            ?: return finish(id, ReplayDownloadState.Failed(id, "下载任务信息已丢失，请重新下载"))
        val source = record.source()
            ?: return finish(id, ReplayDownloadState.Failed(id, "下载任务信息不完整，请重新下载"))
        return try {
            val asset = runPipeline(id, source, onProgress)
            files.deleteTask(id)
            finish(
                id,
                ReplayDownloadState.Saved(id, asset.id, asset.metadata.displayName, asset.metadata.sizeBytes),
            )
        } catch (cancelled: CancellationException) {
            files.deleteDerived(id)
            finish(id, ReplayDownloadState.Cancelled(id), save = true)
            throw cancelled
        } catch (error: Exception) {
            Log.w(TAG, "回放下载失败：${error.message}", error)
            files.deleteDerived(id)
            finish(id, ReplayDownloadState.Failed(id, error.message ?: "下载失败，请重试"))
        }
    }

    private suspend fun runPipeline(
        id: String,
        source: ReplayMediaSource,
        onProgress: (ReplayDownloadProgress) -> Unit,
    ) = withContext(Dispatchers.IO) {
        publish(id, ReplayDownloadProgress(ReplayDownloadStage.Preparing), onProgress)
        files.ensureMinimumFreeSpace()
        val playlist = loadPlaylist(source)
        val playlistIndexes = playlist.segments.map { it.index }.toSet()
        journal.read()?.takeIf { it.id == id }?.let { record ->
            // 权威记录保存本次播放列表分片总数；播放列表变化时剔除不再存在的分片证明，避免沿用过期身份。
            val rawProofs = ReplaySegmentManifest.decode(record.segmentManifest)
            val currentProofs = rawProofs.filterKeys { it in playlistIndexes }
            journal.write(
                record.copy(
                    segmentCount = playlist.segments.size,
                    completedSegments = currentProofs.size,
                    downloadedBytes = currentProofs.values.sumOf { it.bytes },
                    segmentManifest = ReplaySegmentManifest.encode(currentProofs),
                    status = ReplayDownloadJournal.ACTIVE,
                    message = "",
                ),
            )
        }
        val tracker = SegmentProgressTracker(playlist.totalDurationMs)
        val downloader = ReplaySegmentDownloader(client, files.segmentsDirectory(id))
        val existingProofs = ReplaySegmentManifest.decode(journal.read()?.segmentManifest)

        val throttle = ProgressThrottle()
        val segments = downloader.download(
            playlist = playlist,
            tracker = tracker,
            onProgress = { snapshot ->
                if (throttle.shouldEmit()) {
                    publish(
                        id,
                        ReplayDownloadProgress(
                            stage = ReplayDownloadStage.Downloading,
                            downloadedBytes = snapshot.downloadedBytes,
                            totalBytes = snapshot.totalBytes,
                            totalBytesEstimated = snapshot.totalBytes != null,
                            completedSegments = snapshot.completedSegments,
                            segmentCount = playlist.segments.size,
                        ),
                        onProgress,
                    )
                }
            },
            onSegmentReady = { segment, file ->
                recordSegmentProof(id, playlist.segments.size, segment, file)
            },
            reusableExisting = { segment, file ->
                ReplaySegmentReuse.canReuse(file, segment, existingProofs[segment.index])
            },
        )
        val finalSnapshot = tracker.snapshot()
        fun stageProgress(stage: ReplayDownloadStage) = ReplayDownloadProgress(
            stage = stage,
            downloadedBytes = finalSnapshot.downloadedBytes,
            totalBytes = finalSnapshot.totalBytes,
            totalBytesEstimated = finalSnapshot.totalBytes != null,
            completedSegments = playlist.segments.size,
            segmentCount = playlist.segments.size,
        )
        publish(
            id,
            ReplayDownloadProgress(
                stage = ReplayDownloadStage.Downloading,
                downloadedBytes = finalSnapshot.downloadedBytes,
                totalBytes = finalSnapshot.totalBytes,
                totalBytesEstimated = finalSnapshot.totalBytes != null,
                completedSegments = playlist.segments.size,
                segmentCount = playlist.segments.size,
            ),
            onProgress,
        )

        publish(id, stageProgress(ReplayDownloadStage.Assembling), onProgress)
        files.ensureSpaceForJoin(segments.sumOf { it.length() })
        val joined = files.join(id, segments)

        val output = files.outputFile(id)
        val remuxed = remuxer.remux(joined, output) { progress ->
            val stage = when (progress) {
                is RemuxProgress.Verifying -> ReplayDownloadStage.Verifying
                else -> ReplayDownloadStage.Remuxing
            }
            val processed = (progress as? RemuxProgress.Remuxing)?.processedDurationUs ?: 0L
            val total = playlist.totalDurationMs * 1_000L
            publish(
                id,
                ReplayDownloadProgress(
                    stage = stage,
                    downloadedBytes = finalSnapshot.downloadedBytes,
                    totalBytes = finalSnapshot.totalBytes,
                    totalBytesEstimated = finalSnapshot.totalBytes != null,
                    completedSegments = playlist.segments.size,
                    segmentCount = playlist.segments.size,
                    processedMediaUs = processed,
                    totalMediaUs = total,
                ),
                onProgress,
            )
        }

        publish(id, stageProgress(ReplayDownloadStage.Publishing), onProgress)
        // 拼接产物在 remux 校验通过后即无用，提前释放 GB 级空间。
        joined.delete()
        val asset = publisher.publish(
            file = remuxed.output,
            displayName = source.displayName,
            sourceId = "replay:${source.liveId}",
        )
        journal.write(
            ReplayDownloadJournal.Record(
                id = id,
                liveId = source.liveId,
                playlistUrl = source.playlistUrl,
                title = source.title,
                streamerName = source.streamerName,
                startedAtMs = source.startedAtMs,
                downloadedBytes = finalSnapshot.downloadedBytes,
                segmentCount = playlist.segments.size,
                completedSegments = playlist.segments.size,
                assetId = asset.id,
                status = ReplayDownloadJournal.SAVED,
            ),
        )
        asset
    }

    private suspend fun loadPlaylist(source: ReplayMediaSource): ReplayPlaylist {
        val text = client.fetchText(
            Request.Builder().url(source.playlistUrl).build(),
            maxBytes = MAX_PLAYLIST_BYTES,
        )
        return HlsMediaPlaylist.parse(text, source.playlistUrl)
    }

    /**
     * 分片原子改名为 .ts 后立即持久化其来源身份、长度与 SHA-256 完成证据。
     * 并发分片完成时通过 [proofMutex] 串行读改写 journal，合并保留其他分片证明。
     */
    internal suspend fun recordSegmentProof(
        id: String,
        segmentCount: Int,
        segment: com.pockt48.lrc_to_cc_video.domain.model.ReplaySegment,
        file: File,
    ) {
        val proof = ReplaySegmentManifest.proofFor(file, segment) ?: return
        proofMutex.withLock {
            val latest = journal.read()?.takeIf { it.id == id } ?: return@withLock
            val proofs = ReplaySegmentManifest.decode(latest.segmentManifest).toMutableMap()
            proofs[segment.index] = proof
            journal.write(
                latest.copy(
                    segmentCount = maxOf(latest.segmentCount, segmentCount),
                    completedSegments = proofs.size,
                    downloadedBytes = proofs.values.sumOf { it.bytes },
                    segmentManifest = ReplaySegmentManifest.encode(proofs),
                    status = ReplayDownloadJournal.ACTIVE,
                ),
            )
        }
    }

    private fun publish(
        id: String,
        progress: ReplayDownloadProgress,
        onProgress: (ReplayDownloadProgress) -> Unit,
    ) {
        val current = _state.value
        if (current is ReplayDownloadState.Working && current.id == id) {
            _state.value = current.copy(progress = progress)
        }
        onProgress(progress)
    }

    private suspend fun finish(
        id: String,
        state: ReplayDownloadState,
        save: Boolean = true,
        expectedAttempt: Long? = null,
    ): ReplayDownloadState = withContext(NonCancellable) {
        mutex.withLock {
            if (expectedAttempt != null && (activeId != id || activeAttempt != expectedAttempt)) {
                return@withLock
            }
            if (activeId == id) activeId = null
            _state.value = state
            if (save) saveRecord(id, state)
        }
        state
    }

    private fun saveRecord(id: String, state: ReplayDownloadState) {
        val record = journal.read()?.takeIf { it.id == id } ?: return
        journal.write(
            when (state) {
                is ReplayDownloadState.Saved -> record.copy(
                    status = ReplayDownloadJournal.SAVED,
                    assetId = state.assetId,
                    message = "",
                )
                is ReplayDownloadState.Failed -> record.copy(
                    status = ReplayDownloadJournal.FAILED,
                    message = state.message,
                )
                is ReplayDownloadState.Cancelled -> record.copy(status = ReplayDownloadJournal.CANCELLED)
                else -> record
            },
        )
    }

    /** 进度回调可能来自多个下载协程，节流到固定间隔，避免通知栏与状态流被刷爆。 */
    private class ProgressThrottle(private val intervalMs: Long = 200L) {
        private val lastEmit = AtomicLong(0L)

        fun shouldEmit(): Boolean {
            val now = System.currentTimeMillis()
            val previous = lastEmit.get()
            if (now - previous < intervalMs) return false
            return lastEmit.compareAndSet(previous, now)
        }
    }

    private companion object {
        const val TAG = "ReplayDownload"
        const val MAX_PLAYLIST_BYTES = 512L * 1024
        const val FOREGROUND_SERVICE_START_NOT_ALLOWED =
            "android.app.ForegroundServiceStartNotAllowedException"
    }
}
