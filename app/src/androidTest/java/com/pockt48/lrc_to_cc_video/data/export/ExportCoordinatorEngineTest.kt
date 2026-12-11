package com.pockt48.lrc_to_cc_video.data.export

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.engine.LegacyExportEngine
import com.pockt48.lrc_to_cc_video.data.export.engine.Media3ExportEngine
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 9.2 生产路径端到端回归。
 *
 * 完全走真实链路：`ExportRepository.submit()` → `startForegroundService` →
 * `ExportService.onStartCommand` → `ExportCoordinator.encodeAndPublish` → 相册发布 → 终态。
 * 另外校验提交时固定的引擎快照在运行中切换开关后仍然生效。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class ExportCoordinatorEngineTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val journal = ExportJournal(context)
    private val journalFile = File(context.noBackupFilesDir, "last_export.json")
    private val entry by lazy {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            DebugExportEntryPoint::class.java,
        )
    }
    private val repository by lazy { entry.exportRepository() }
    private val switch by lazy { entry.engineSwitch() }

    private var journalBackup: ByteArray? = null
    private var previousEngine: ExportEngineKind? = null
    private var published: Uri? = null

    @Before
    fun keepExistingState() {
        journalBackup = if (journalFile.exists()) journalFile.readBytes() else null
        previousEngine = runBlocking { switch.read() }
    }

    @After
    fun restoreState() {
        published?.let { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
        val saved = journalBackup
        if (saved != null) journalFile.writeBytes(saved) else journalFile.delete()
        previousEngine?.let { runBlocking { switch.write(it) } }
    }

    @Test
    fun media3EngineCompletesFullExportWithSnapshot() {
        runBlocking {
            switch.write(ExportEngineKind.Media3)
            repository.submit(plan())
            // 快照在提交时已固定，运行中改开关不应影响本任务。
            switch.write(ExportEngineKind.Legacy)
        }

        val state = awaitTerminal()
        assertTrue("导出未成功：$state", state is ExportState.Saved)
        val saved = state as ExportState.Saved
        published = Uri.parse(saved.uri)
        assertTrue("相册记录不可读", context.contentResolver.openInputStream(published!!) != null)
        assertEquals("保存的引擎记录不符", ExportEngineKind.Media3, journal.read()?.engine)
        println("service media3 saved uri=${saved.uri} engine=${journal.read()?.engine}")
    }

    @Test
    fun legacyEngineCompletesFullExport() {
        runBlocking {
            switch.write(ExportEngineKind.Legacy)
            repository.submit(plan())
        }

        val state = awaitTerminal()
        assertTrue("旧引擎导出未成功：$state", state is ExportState.Saved)
        published = Uri.parse((state as ExportState.Saved).uri)
        assertEquals("保存的引擎记录不符", ExportEngineKind.Legacy, journal.read()?.engine)
        println("service legacy saved uri=${state.uri} engine=${journal.read()?.engine}")
    }

    @Test
    fun restoreMarksActiveRecordAsInterrupted() {
        journal.write(ExportJournal.Record("restore-probe", "active", bytes = 0))
        val coordinator = ExportCoordinator(
            context,
            journal,
            GalleryPublisher(context),
            MediaStoreVideos(context),
            BackgroundImageFiles(context),
            switch,
            LegacyExportEngine(),
            Media3ExportEngine(context),
        )
        runBlocking { coordinator.restore() }
        val state = coordinator.state.value
        assertTrue("未标记为中断：$state", state is ExportState.Interrupted)
        assertEquals("中断状态的任务 ID 不符", "restore-probe", (state as ExportState.Interrupted).id)
        println("coordinator restore state=$state")
    }

    private fun awaitTerminal(timeoutMs: Long = SERVICE_TIMEOUT_MS): ExportState {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val state = repository.state.value
            if (state.isTerminal()) return state
            Thread.sleep(POLL_INTERVAL_MS)
        }
        throw AssertionError("导出未在 ${timeoutMs}ms 内结束，当前状态 ${repository.state.value}")
    }

    private fun ExportState.isTerminal() = when (this) {
        is ExportState.Saved, is ExportState.Failed, is ExportState.Cancelled, is ExportState.Interrupted -> true
        else -> false
    }

    private fun plan(): ExportPlan {
        val timeline = List(3) { index ->
            Comment(index * 2_000L + 300, "观众 $index", "生产路径回归 Clip $index")
        }
        val style = VideoStyle(
            size = VideoSize.MEDIUM,
            background = 0xff00ff00.toInt(),
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
            durationMs = 6_000,
        )
        return ExportPlan(timeline, style, ExportClip(0, 6_000_000, true, VideoStyle.FPS))
    }

    private companion object {
        const val SERVICE_TIMEOUT_MS = 180_000L
        const val POLL_INTERVAL_MS = 200L
    }
}
