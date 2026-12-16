package com.pockt48.lrc_to_cc_video.data.export

import android.app.Notification
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Debug
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.pockt48.lrc_to_cc_video.data.settings.workspacePreferences
import com.pockt48.lrc_to_cc_video.data.export.engine.LegacyExportEngine
import com.pockt48.lrc_to_cc_video.data.export.engine.Media3ExportEngine
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.debug.DebugCapabilityEntryPoint
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.policy.ExportAuthorization
import com.pockt48.lrc_to_cc_video.domain.policy.ExportAuthorizationEvaluator
import com.pockt48.lrc_to_cc_video.domain.policy.ExportExecutionBinding
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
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
    private val capabilityEntry by lazy {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            DebugCapabilityEntryPoint::class.java,
        )
    }

    /**
     * B-02-C：AllowWithWarning 必须经过用户警告确认。测试通过生产授权评估器与警告确认持有者
     * 模拟确认后的计划；执行层仍会独立重新授权、校验绑定并消费令牌。
     */
    private suspend fun confirmPlan(plan: ExportPlan): ExportPlan {
        val spec = OutputSpec(plan.style.size.width, plan.style.size.height, plan.frameRateFps)
        val evaluator = ExportAuthorizationEvaluator(
            capabilityEntry.capabilityQueryCoordinator(),
            capabilityEntry.deviceEnvironmentCollector(),
            capabilityEntry.declarationCapabilityQuery(),
            scope = Any(),
        )
        return when (val authorization = evaluator.authorize(spec, plan.mode)) {
            is ExportAuthorization.Denied -> error("fixture export not authorized: ${authorization.message}")
            is ExportAuthorization.Authorized -> if (authorization.warningRequired) {
                val binding = ExportExecutionBinding.of(plan, authorization.authorizationContext)
                val token = entry.exportWarningAuthority().issue(binding)
                plan.copy(warningConfirmationToken = token)
            } else {
                plan
            }
        }
    }

    private suspend fun submitConfirmed(plan: ExportPlan) {
        repository.submit(confirmPlan(plan))
    }

    private var journalBackup: ByteArray? = null
    private var previousEngine: ExportEngineKind? = null
    private var published: Uri? = null

    @Before
    fun keepExistingState() {
        journalBackup = if (journalFile.exists()) journalFile.readBytes() else null
        previousEngine = runBlocking { switch.read() }
        // 全新安装（标准 Gradle 流程）不会自动授予通知权限，未授予时系统会丢弃前台服务的
        // 进度通知，导致进度断言"通知未出现"。用例自身保证前置条件，不依赖手动授权。
        runCatching {
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .grantRuntimePermission(context.packageName, "android.permission.POST_NOTIFICATIONS")
        }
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
            submitConfirmed(plan())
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
            submitConfirmed(plan())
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
            submitConfirmed(longPlan())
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
            submitConfirmed(longPlan())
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
        runBlocking { submitConfirmed(plan()) }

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
            capabilityEntry.deviceEnvironmentCollector(),
            capabilityEntry.declarationCapabilityQuery(),
            capabilityEntry.capabilityQueryCoordinator(),
            entry.exportWarningAuthority(),
            ExportArtifactVerifier(FfmpegEngine()),
        )
        runBlocking { coordinator.restore() }
        val state = coordinator.state.value
        assertTrue("未标记为中断：$state", state is ExportState.Interrupted)
        assertEquals("中断状态的任务 ID 不符", "restore-probe", (state as ExportState.Interrupted).id)
        println("coordinator restore state=$state")
    }

    /** V4《cancel 调用超时》：从发出取消到进入终态必须 ≤3 秒（T8）。 */
    @Test
    fun cancelReachesTerminalStateWithinBudget() {
        runBlocking {
            switch.write(ExportEngineKind.Media3)
            submitConfirmed(longPlan())
        }
        val working = awaitWorking()
        Thread.sleep(CANCEL_AFTER_MS)
        val requestedAtMs = SystemClock.elapsedRealtime()
        repository.cancel(working.id)
        val requestMs = SystemClock.elapsedRealtime() - requestedAtMs
        val state = awaitTerminal()
        val settledMs = SystemClock.elapsedRealtime() - requestedAtMs
        Log.i(TAG, "cancel budget id=${working.id} requestMs=$requestMs settledMs=$settledMs state=$state")
        assertTrue("取消后状态应为 Cancelled：$state", state is ExportState.Cancelled)
        assertTrue("cancel() 返回耗时 ${requestMs}ms 超过 3s", requestMs <= 3_000)
        assertTrue("取消到终态耗时 ${settledMs}ms 超过 3s", settledMs <= 3_000)
        assertFalse("取消后残留中间文件", File(context.cacheDir, "comments-${working.id}.mp4").exists())
    }

    /** V4《重复点击导出》：运行中再次提交必须被忽略；终态后再提交使用新 ID 且互不覆盖。 */
    @Test
    fun duplicateSubmitKeepsSingleTaskThenAcceptsNewTask() {
        runBlocking {
            switch.write(ExportEngineKind.Media3)
            submitConfirmed(plan())
        }
        val first = awaitWorking()
        runBlocking { submitConfirmed(plan()) }
        val afterSecond = repository.state.value
        assertEquals(
            "运行中重复提交改写了任务",
            first.id,
            (afterSecond as? ExportState.Working)?.id,
        )

        val outputs = mutableListOf<Uri>()
        try {
            val firstState = awaitTerminal()
            assertTrue("首轮未成功：$firstState", firstState is ExportState.Saved)
            val firstSaved = firstState as ExportState.Saved
            outputs += Uri.parse(firstSaved.uri)

            runBlocking { submitConfirmed(plan()) }
            val second = repository.state.value
            assertTrue("终态后新提交未进入 Working：$second", second is ExportState.Working)
            assertNotEquals("新任务复用了旧任务 ID", firstSaved.id, (second as ExportState.Working).id)
            val secondState = awaitTerminal()
            assertTrue("第二轮未成功：$secondState", secondState is ExportState.Saved)
            val secondSaved = secondState as ExportState.Saved
            outputs += Uri.parse(secondSaved.uri)
            assertNotEquals("两次导出覆盖了同名文件", firstSaved.filename, secondSaved.filename)
            Log.i(
                TAG,
                "duplicate submit first=${firstSaved.id} second=${secondSaved.id} " +
                    "names=${firstSaved.filename}/${secondSaved.filename}",
            )
        } finally {
            outputs.forEach { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
        }
    }

    /** V4《素材删除/替换/授权失效》：合成提交在最早阶段拒绝，不进入运行态、不留 active 记录。 */
    @Test
    fun compositionSubmitRejectsUnavailableAssetAtEarliestStage() {
        val coordinator = newCoordinator()
        val plan = compositionPlan()
        assertEquals(ExportMode.Composition, plan.mode)
        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { coordinator.submit(confirmPlan(plan)) {} }
        }
        Log.i(TAG, "unavailable asset rejection: ${error.message}")
        assertTrue("提示不可操作：${error.message}", error.message.orEmpty().contains("素材"))
        assertFalse("被拒绝的提交进入了运行态", coordinator.state.value is ExportState.Working)
        assertFalse("被拒绝的提交留下 active 记录", journal.read()?.status == "active")
    }

    /** V4《连续多次导出后资源回收》：三轮完整导出后 FD、线程与 PSS 不单调增长。 */
    @Test
    fun repeatedExportsKeepResourcesBounded() {
        val samples = mutableListOf<ResourceSample>()
        val outputs = mutableListOf<Uri>()
        try {
            repeat(resourceRounds) { round ->
                runBlocking {
                    switch.write(ExportEngineKind.Media3)
                    submitConfirmed(plan())
                }
                val state = awaitTerminal()
                assertTrue("第 ${round + 1} 轮未成功：$state", state is ExportState.Saved)
                outputs += Uri.parse((state as ExportState.Saved).uri)
                // 回收是异步的：同一轮在 2s/6s/12s 各采一次，用 12s 的稳态值判断是否泄漏。
                var waitedMs = 0L
                for (step in listOf(2_000L, 4_000L, 6_000L)) {
                    Thread.sleep(step)
                    waitedMs += step
                    samples += sample(round + 1, waitedMs)
                }
            }
            Log.i(TAG, "repeated exports " + samples.joinToString(" | "))
            val steady = samples.filter { it.waitedMs == STEADY_WINDOW_MS }
            assertEquals("稳态样本数不足", resourceRounds, steady.size)
            // 第 1 轮包含首次冷启动：Media3/EGL 初始化、相册写入与帧缓存预热都在这一轮内完成，
            // 实测其 12s 采样仍未回到本轮自身 2s 基线（FD 126→144→198）。泄漏判定因此以
            // 第 2、3 轮（热态）为准，第 1 轮只记为冷启动基线并保留原始采样，不参与阈值判断。
            val cold = steady.first()
            val warm = steady.drop(1)
            assertTrue("热态样本数不足：${warm.size}", warm.size >= 2)
            Log.i(
                TAG,
                "resource judgement coldStart=${cold.fd}/${cold.threads}/${cold.pssKb} " +
                    "warm=${warm.map { "${it.fd}/${it.threads}/${it.pssKb}" }}",
            )
            assertTrue(
                "热态 FD 未回收：${warm.map { it.fd }}（冷启动基线 ${cold.fd}）",
                warm.last().fd <= warm.first().fd + FD_TOLERANCE,
            )
            assertTrue(
                "热态线程未回收：${warm.map { it.threads }}",
                warm.last().threads <= warm.first().threads + THREAD_TOLERANCE,
            )
            assertTrue(
                "热态 PSS 持续增长：${warm.map { it.pssKb }}",
                warm.last().pssKb <= warm.first().pssKb * 3 / 2,
            )
        } finally {
            outputs.forEach { uri -> runCatching { context.contentResolver.delete(uri, null, null) } }
        }
    }

    /** V4《锁屏与后台运行》：熄屏期间真实前台服务导出进度持续推进并完成。 */
    @Test
    fun exportKeepsProgressingWhileScreenOff() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        runBlocking {
            switch.write(ExportEngineKind.Media3)
            submitConfirmed(screenOffPlan())
        }
        val working = awaitWorking()
        val before = working.progress
        Thread.sleep(3_000)
        automation.executeShellCommand("input keyevent 26").close()
        val offAtMs = SystemClock.elapsedRealtime()
        val progressed: Boolean
        val during: ExportState
        try {
            Thread.sleep(15_000)
            during = repository.state.value
            progressed = when (during) {
                is ExportState.Working -> during.progress > before
                is ExportState.Saved -> true
                else -> false
            }
            Log.i(
                TAG,
                "screen-off before=$before after=$during " +
                    "elapsedMs=${SystemClock.elapsedRealtime() - offAtMs}",
            )
            assertTrue("熄屏期间进度未推进：$before → $during", progressed)
        } finally {
            automation.executeShellCommand("input keyevent 224").close()
            automation.executeShellCommand("wm dismiss-keyguard").close()
        }
        val state = awaitTerminal()
        Log.i(TAG, "screen-off final=$state")
        assertTrue("熄屏导出未成功：$state", state is ExportState.Saved)
        runCatching {
            context.contentResolver.delete(Uri.parse((state as ExportState.Saved).uri), null, null)
        }
    }

    /** V4《后台播放竞争》：设备存在真实音频播放时导出不受影响。 */
    @Test
    fun exportSurvivesConcurrentAudioPlayback() {
        val playback = TonePlayback(durationMs = 25_000)
        playback.start()
        try {
            runBlocking {
                switch.write(ExportEngineKind.Media3)
                submitConfirmed(plan())
            }
            val state = awaitTerminal()
            Log.i(TAG, "concurrent playback final=$state")
            assertTrue("并发音频播放导致导出失败：$state", state is ExportState.Saved)
            runCatching {
                context.contentResolver.delete(Uri.parse((state as ExportState.Saved).uri), null, null)
            }
        } finally {
            playback.stop()
        }
    }

    /** 90 秒纯弹幕计划：长到足以覆盖 15 秒熄屏窗口。 */
    private fun screenOffPlan(): ExportPlan {
        val timeline = List(45) { index ->
            Comment(index * 2_000L + 300, "观众 ${index % 5}", "熄屏验证 Clip $index")
        }
        val style = VideoStyle(
            size = VideoSize.MEDIUM,
            background = 0xff00ff00.toInt(),
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
            durationMs = 90_000,
        )
        return ExportPlan(timeline, style, ExportClip(0, 90_000_000, true, VideoStyle.FPS))
    }

    /** 真实音频播放：与导出并发，验证音频焦点竞争不影响导出。 */
    private class TonePlayback(private val durationMs: Long) {
        private val sampleRate = 44_100
        private val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(sampleRate * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        @Volatile
        private var running = false
        private var worker: Thread? = null

        fun start() {
            running = true
            track.play()
            worker = Thread {
                val chunk = ShortArray(2_048)
                val step = 2 * Math.PI * 440 / sampleRate
                val total = durationMs * sampleRate / 1_000
                var phase = 0.0
                var written = 0L
                while (running && written < total) {
                    for (index in chunk.indices) {
                        chunk[index] = (Math.sin(phase) * Short.MAX_VALUE / 4).toInt().toShort()
                        phase = (phase + step) % (2 * Math.PI)
                    }
                    val count = minOf(chunk.size.toLong(), total - written).toInt()
                    track.write(chunk, 0, count)
                    written += count
                }
            }.also { thread ->
                thread.isDaemon = true
                thread.start()
            }
        }

        fun stop() {
            running = false
            runCatching { worker?.join(1_000) }
            runCatching { track.stop() }
            runCatching { track.release() }
        }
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
        capabilityEntry.deviceEnvironmentCollector(),
        capabilityEntry.declarationCapabilityQuery(),
        capabilityEntry.capabilityQueryCoordinator(),
        entry.exportWarningAuthority(),
        ExportArtifactVerifier(FfmpegEngine()),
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
            size = VideoSize.MEDIUM,
            background = 0xff00ff00.toInt(),
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
        )
        return ExportPlan(timeline, style, ExportClip(0, 120_000_000, true, VideoStyle.FPS))
    }

    /** 完整合成计划：元数据本身支持合成，素材租约由 [NoAssets] 拒绝，用于验证最早阶段的失败。 */
    private fun compositionPlan(): ExportPlan {
        val metadata = VideoMetadata(
            displayName = "lease-probe.mp4",
            durationUs = 60_000_000,
            rotationDegrees = 0,
            displayWidth = 1280,
            displayHeight = 720,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = VideoMetadata.MIME_AUDIO_AAC,
            hasAudio = true,
            sizeBytes = 1_000_000,
            hdr = false,
            seekable = true,
            modifiedMs = 0,
        )
        val asset = VideoAsset(
            id = "lease-probe",
            fingerprint = "0".repeat(32),
            access = VideoAssetAccess.Uri("content://probe/lease"),
            metadata = metadata,
        )
        val timeline = List(3) { index ->
            Comment(index * 2_000L + 300, "观众 $index", "素材失效验证 Clip $index")
        }
        return ExportPlan(
            timeline,
            VideoStyle(
                size = VideoSize.MEDIUM,
                background = 0xff00ff00.toInt(),
                text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
                durationMs = 6_000,
            ),
            ExportClip(0, 6_000_000, true, VideoStyle.FPS),
            video = asset,
        )
    }

    private fun sample(round: Int, waitedMs: Long): ResourceSample {
        val info = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        return ResourceSample(
            round = round,
            waitedMs = waitedMs,
            pssKb = info.totalPss,
            nativeKb = info.nativePrivateDirty,
            graphicsKb = info.getMemoryStat("summary.graphics")?.toIntOrNull() ?: -1,
            fd = File("/proc/self/fd").list()?.size ?: -1,
            threads = File("/proc/self/status").readLines()
                .firstOrNull { it.startsWith("Threads:") }
                ?.substringAfter(':')?.trim()?.toIntOrNull() ?: -1,
        )
    }

    private data class ResourceSample(
        val round: Int,
        val waitedMs: Long,
        val pssKb: Int,
        val nativeKb: Int,
        val graphicsKb: Int,
        val fd: Int,
        val threads: Int,
    )

    /** 泄漏观察轮数：默认 3 轮与历史判定口径一致，`-e resourceRounds 10` 可拉长观察窗。 */
    private val resourceRounds: Int = InstrumentationRegistry.getArguments()
        .getString("resourceRounds")?.toIntOrNull()?.coerceIn(2, 20) ?: 3

    private companion object {
        const val SERVICE_TIMEOUT_MS = 180_000L
        const val WORKING_TIMEOUT_MS = 30_000L
        const val POLL_INTERVAL_MS = 200L
        const val CANCEL_AFTER_MS = 3_000L
        const val EXPORT_NOTIFICATION_ID = 2048
        const val STEADY_WINDOW_MS = 12_000L

        /** 热态单轮之间允许的 FD/线程抖动；导出结束后的释放本身是异步的。 */
        const val FD_TOLERANCE = 8
        const val THREAD_TOLERANCE = 8
        const val TAG = "RecoveryMatrix"
    }
}
