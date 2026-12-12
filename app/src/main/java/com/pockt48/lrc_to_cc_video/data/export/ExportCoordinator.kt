package com.pockt48.lrc_to_cc_video.data.export

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.pockt48.lrc_to_cc_video.data.export.engine.ExportEngine
import com.pockt48.lrc_to_cc_video.data.export.engine.LegacyExportEngine
import com.pockt48.lrc_to_cc_video.data.export.engine.Media3ExportEngine
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.settings.ExportEngineSwitch
import com.pockt48.lrc_to_cc_video.domain.model.ExportBackground
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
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
) {
    private val mutex = Mutex()
    private val status = MutableStateFlow<ExportState>(ExportState.Idle)
    val state = status.asStateFlow()
    private var restored = false
    @Volatile private var work: Work? = null

    private data class Work(val id: String, val plan: ExportPlan, val engine: ExportEngine)

    suspend fun restore() = mutex.withLock {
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

    suspend fun submit(plan: ExportPlan, startService: (String) -> Unit) {
        restore()
        mutex.withLock {
            if (work != null) return@withLock
            val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(Date())
            val token = UUID.randomUUID().toString()
            val id = "$timestamp-$token"
            val picture = plan.style.customBackground
            val filename = "幕刻_${timestamp.replace('-', '_')}_${token.take(8)}.mp4"
            val kind = engines.read()
            val record = ExportJournal.Record(id, outputName = filename, background = ExportBackground.from(plan.style),
                folder = plan.outputFolder, engine = kind, mode = plan.mode)
            val imageId = "task-$id"
            var accepted = false
            try {
                val snapshot = if (picture == null) plan else {
                    val image = images.copy(picture.image, imageId)
                    plan.copy(style = plan.style.copy(customBackground = picture.copy(image = image)))
                }
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    withContext(Dispatchers.IO) { journal.write(record) }
                    work = Work(id, snapshot, engineFor(kind))
                    accepted = true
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
                }
            } finally {
                if (!accepted && picture != null) withContext(NonCancellable + Dispatchers.IO) { images.delete(imageId) }
            }
        }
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
        try {
            job.ensureActive()
            status.update {
                if (it is ExportState.Working && it.id == id) {
                    it.copy(startedAtMs = SystemClock.elapsedRealtime(), stage = ExportStage.Initializing)
                } else {
                    it
                }
            }
            active.engine.encode(file, active.plan, images) { progress ->
                updateProgress(id, progress, ExportStage.Encoding)
                onProgress(progress)
            }
            job.ensureActive()
            updateProgress(id, 99, ExportStage.Finalizing)
            val record = checkNotNull(journal.read()?.takeIf { it.id == id }).copy(bytes = file.length())
            journal.write(record)
            return try {
                updateProgress(id, 99, ExportStage.Saving)
                gallery.publish(file, record, job) { uri ->
                    journal.write(record.copy(uri = uri.toString()))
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
        work = null
        status.update { terminal }
    }

    private fun updateProgress(id: String, progress: Int, stage: ExportStage = ExportStage.Encoding) {
        status.update { state ->
            if (state is ExportState.Working && state.id == id && !state.cancelling) {
                state.copy(progress = maxOf(state.progress, progress), stage = stage)
            } else {
                state
            }
        }
    }

    private fun saveTerminal(id: String, result: ExportState) {
        val previous = journal.read()?.takeIf { it.id == id }
        val engine = previous?.engine ?: ExportEngineKind.Legacy
        val mode = previous?.mode ?: ExportMode.PureDanmu
        val record = when (result) {
            is ExportState.Saved -> ExportJournal.Record(id, "saved", uri = result.uri, outputName = result.filename,
                background = result.background, engine = engine, mode = mode)
            is ExportState.Failed -> ExportJournal.Record(id, "failed", message = result.message, engine = engine, mode = mode)
            is ExportState.Cancelled -> ExportJournal.Record(id, "cancelled", engine = engine, mode = mode)
            is ExportState.Interrupted -> ExportJournal.Record(id, "interrupted", engine = engine, mode = mode)
            else -> error("Export $id has not reached a terminal state")
        }
        journal.write(record)
    }

    private fun engineFor(kind: ExportEngineKind): ExportEngine = when (kind) {
        ExportEngineKind.Legacy -> legacyEngine
        ExportEngineKind.Media3 -> media3Engine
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
