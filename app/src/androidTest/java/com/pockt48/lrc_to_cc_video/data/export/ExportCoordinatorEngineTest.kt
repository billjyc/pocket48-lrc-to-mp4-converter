package com.pockt48.lrc_to_cc_video.data.export

import android.app.Notification
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.pockt48.lrc_to_cc_video.data.settings.workspacePreferences
import com.pockt48.lrc_to_cc_video.data.export.engine.LegacyExportEngine
import com.pockt48.lrc_to_cc_video.data.export.engine.Media3ExportEngine
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun cancelsRunningExportAndLeavesNoResidue() {
        runBlocking {
            switch.write(ExportEngineKind.Media3)
            repository.submit(longPlan())
        }
        val working = awaitWorking()
        Thread.sleep(CANCEL_AFTER_MS)
        // 与通知栏「取消」按钮走同一条路径：startService(cancelIntent)
        repository.cancel(working.id)

        val state = awaitTerminal()
        assertTrue("取消后状态应为 Cancelled：$state", state is ExportState.Cancelled)
        assertEquals("日志状态不符", "cancelled", journal.read()?.status)
        val intermediate = File(context.cacheDir, "comments-${working.id}.mp4")
        assertFalse("取消后残留中间文件：${intermediate.length()} 字节", intermediate.exists())
        val name = journal.read()?.outputName
        val published = if (name == null) 0 else context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.Video.Media._ID),
            "${MediaStore.Video.Media.DISPLAY_NAME} = ?",
            arrayOf(name),
            null,
        )?.use { it.count } ?: 0
        assertEquals("取消后仍写入相册", 0, published)
        println("service cancel state=$state residue=${intermediate.exists()} published=$published")
    }

    @Test
    fun notificationReportsRealProgressDuringExport() {
        val manager = context.getSystemService(NotificationManager::class.java)
        runBlocking {
            switch.write(ExportEngineKind.Media3)
            repository.submit(longPlan())
        }
        awaitWorking()
        val samples = mutableListOf<Int>()
        repeat(4) {
            Thread.sleep(2_000)
            manager.activeNotifications
                .firstOrNull { it.id == EXPORT_NOTIFICATION_ID }
                ?.let { samples += it.notification.extras.getInt(Notification.EXTRA_PROGRESS, -1) }
        }
        println("notification progress samples=$samples")
        assertTrue("通知未出现：$samples", samples.isNotEmpty())
        assertTrue("通知进度未反映真实编码进度：$samples", samples.any { it in 1..99 })
        assertTrue("通知进度应单调不减：$samples", samples == samples.sorted())
        repository.cancel(repository.state.value.let { (it as? ExportState.Working)?.id.orEmpty() })
        awaitTerminal()
    }

    /**
     * 等价覆盖「编码完成但写入相册途中被系统杀死」：此时相册里会留下一行 `IS_PENDING=1`
     * 的不可见记录，重启后必须由 [ExportCoordinator.restore] 清理掉，否则会长期占用空间。
     */
    @Test
    fun restoreDeletesPendingGalleryRecordLeftByKilledProcess() {
        val name = "幕刻_recover_probe_${System.currentTimeMillis()}.mp4"
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(
                MediaStore.Video.Media.RELATIVE_PATH,
                "${Environment.DIRECTORY_MOVIES}/${OutputPreferences.DefaultFolder}/",
            )
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = checkNotNull(
            context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values),
        )
        context.contentResolver.openOutputStream(uri)?.use { it.write(ByteArray(4096)) }
        journal.write(
            ExportJournal.Record("pending-probe", "active", outputName = name, bytes = 4096),
        )

        val coordinator = newCoordinator()
        runBlocking { coordinator.restore() }

        val state = coordinator.state.value
        assertTrue("应标记为中断：$state", state is ExportState.Interrupted)
        val remaining = context.contentResolver.query(uri, arrayOf(MediaStore.Video.Media._ID), null, null, null)
        val remainingCount = remaining?.use { it.count } ?: 0
        assertEquals("残留的未完成相册记录未被清理", 0, remainingCount)
        println("restore pending record state=$state remaining=$remainingCount")
    }

    @Test
    fun defaultSubmissionUsesMedia3WithoutStoredPreference() {
        val key = stringPreferencesKey("export_engine")
        runBlocking { context.workspacePreferences.edit { it.remove(key) } }
        runBlocking { repository.submit(plan()) }

        val state = awaitTerminal()
        assertTrue("默认引擎导出未成功：$state", state is ExportState.Saved)
        published = Uri.parse((state as ExportState.Saved).uri)
        assertEquals("默认提交未使用 Media3", ExportEngineKind.Media3, journal.read()?.engine)
        println("default submission engine=${journal.read()?.engine} state=$state")
    }

    @Test
    fun engineSwitchDefaultsToMedia3WhenUnset() {
        val key = stringPreferencesKey("export_engine")
        runBlocking { context.workspacePreferences.edit { it.remove(key) } }
        assertEquals("未设置时应默认 Media3", ExportEngineKind.Media3, runBlocking { switch.read() })
        runBlocking { context.workspacePreferences.edit { it[key] = "unknown-engine" } }
        assertEquals("无法识别的值应回落到默认引擎", ExportEngineKind.Media3, runBlocking { switch.read() })
        runBlocking { context.workspacePreferences.edit { it[key] = ExportEngineKind.Legacy.name } }
        assertEquals("显式设置应被尊重", ExportEngineKind.Legacy, runBlocking { switch.read() })
        runBlocking { context.workspacePreferences.edit { it.remove(key) } }
        println("engine switch default verified")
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
            NoAssets,
        )
        runBlocking { coordinator.restore() }
        val state = coordinator.state.value
        assertTrue("未标记为中断：$state", state is ExportState.Interrupted)
        assertEquals("中断状态的任务 ID 不符", "restore-probe", (state as ExportState.Interrupted).id)
        println("coordinator restore state=$state")
    }

    private fun awaitWorking(): ExportState.Working {
        val deadline = SystemClock.elapsedRealtime() + WORKING_TIMEOUT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            (repository.state.value as? ExportState.Working)?.let { return it }
            Thread.sleep(POLL_INTERVAL_MS)
        }
        throw AssertionError("导出未进入运行状态，当前 ${repository.state.value}")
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

    private fun newCoordinator() = ExportCoordinator(
        context,
        journal,
        GalleryPublisher(context),
        MediaStoreVideos(context),
        BackgroundImageFiles(context),
        switch,
        LegacyExportEngine(),
        Media3ExportEngine(context),
        NoAssets,
    )

    /** 这些用例只导出纯弹幕，不读素材，因此素材仓库一律拒绝。 */
    private object NoAssets : VideoAssets {
        override suspend fun import(uri: String, onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit) =
            error("用例未启用视频导入")

        override suspend fun reauthorize(
            id: String,
            uri: String,
            onProgress: (com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress) -> Unit,
        ) = error("用例未启用视频导入")

        override suspend fun verify(id: String) = null

        override suspend fun remove(id: String) = Unit

        override suspend fun adopt(file: File, displayName: String, sourceId: String) = error("用例未启用回放下载")

        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null

        override suspend fun lease(id: String) = null
    }

    private fun longPlan(): ExportPlan {
        val timeline = List(60) { index ->
            Comment(index * 2_000L + 300, "观众 ${index % 5}", "取消验证 Clip $index")
        }
        val style = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            background = 0xff00ff00.toInt(),
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
        )
        return ExportPlan(timeline, style, ExportClip(0, 120_000_000, true, VideoStyle.FPS))
    }

    private companion object {
        const val SERVICE_TIMEOUT_MS = 180_000L
        const val WORKING_TIMEOUT_MS = 30_000L
        const val POLL_INTERVAL_MS = 200L
        const val CANCEL_AFTER_MS = 3_000L
        const val EXPORT_NOTIFICATION_ID = 2048
    }
}
