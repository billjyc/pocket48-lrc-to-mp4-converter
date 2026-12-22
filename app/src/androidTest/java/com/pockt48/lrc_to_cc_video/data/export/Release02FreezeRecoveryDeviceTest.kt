package com.pockt48.lrc_to_cc_video.data.export

import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportFailureKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * #129 HarmonyOS 熄屏冻结恢复专项（需外部脚本配合）：
 * 1. 启动 30 分钟 720p 导出并熄屏；HarmonyOS 会 FREEZE 进程并强制释放 PARTIAL_WAKE_LOCK；
 * 2. 外部脚本保持熄屏约 5 分钟（超过 180 秒卡死阈值）后唤醒并拉起 MainActivity 解除冻结；
 * 3. 测试断言任务不会永久停在处理中：卡死检测归类为可重试 Timeout 失败、临时文件清理、无半成品发布；
 * 4. 随后用短导出验证重试成功，证明状态机未卡死。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class Release02FreezeRecoveryDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val args get() = InstrumentationRegistry.getArguments()
    private val entry by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, DebugExportEntryPoint::class.java)
    }
    private val evidence = File(context.getExternalFilesDir(null), "release-02-evidence").apply { mkdirs() }

    @Test
    fun frozenScreenOffExportFailsSafelyAndAllowsRetry() = runBlocking {
        assumeTrue(
            "仅在外部脚本显式传入 -e release02FreezeMode=run 时执行",
            args.getString("release02FreezeMode") == "run",
        )
        ExportStallConfig.reset()
        runCatching {
            instrumentation.uiAutomation
                .grantRuntimePermission(context.packageName, "android.permission.POST_NOTIFICATIONS")
        }
        val exports = entry.exportRepository()
        entry.engineSwitch().write(com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind.Media3)
        exports.restore()
        check(exports.state.value !is ExportState.Working) { "存在未结束旧导出：${exports.state.value}" }
        val journal = ExportJournal(context)
        instrumentation.uiAutomation.executeShellCommand("input keyevent 224").close()
        instrumentation.uiAutomation.executeShellCommand("wm dismiss-keyguard").close()
        shell("am start -n ${context.packageName}/com.pockt48.lrc_to_cc_video.MainActivity")
        awaitForegroundHostReady()

        val longPlan = pureDanmuPlan(durationMs = 1_800_000L, comments = 300)
        val startAt = SystemClock.elapsedRealtime()
        exports.submit(longPlan)
        // D3 前台契约：测试绕过 UI 直接提交时模拟进度页已可见，编码才会真正开始。
        entry.exportForegroundSession().setProgressUiReady(true)
        val working = awaitWorking(exports)
        val taskId = working.id
        awaitProgress(exports, 2)
        val beforeOff = exports.state.value
        File(context.filesDir, "release02-freeze-handoff.txt").writeText(taskId)

        val offAt = SystemClock.elapsedRealtime()
        instrumentation.uiAutomation.executeShellCommand("input keyevent 26").close()
        // 熄屏/锁屏触发 D3 前台资格撤销：HarmonyOS 会冻结进程，外部脚本唤醒并拉起 MainActivity 后安全中断。
        val terminal = awaitTerminal(exports, timeoutMs = 900_000L)
        val resumedElapsed = SystemClock.elapsedRealtime() - offAt
        val diagnostics = ExportDiagnosticsStore(context).read()
        val power = shell("dumpsys power")
        // dumpsys power 末尾的历史日志会保留已释放锁的 ACQ/REL 记录，只检查
        // 「Wake Locks: ... Suspend Blockers」之间的活跃锁列表，避免把历史误判为仍持有。
        val activeSection = power.substringAfter("Wake Locks:", "")
            .substringBefore("Suspend Blockers:")
        val wakeLockStillHeld = activeSection.contains("${ExportWakeLock.TAG_PREFIX}:$taskId")
        val tempExists = File(context.cacheDir, "comments-$taskId.mp4").exists()
        val journalRecord = journal.read()?.takeIf { it.id == taskId }
        val journalStatus = journalRecord?.status
        val publishedCount = journalRecord?.outputName?.let { name ->
            context.contentResolver.query(
                android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                arrayOf(android.provider.MediaStore.Video.Media._ID),
                "${android.provider.MediaStore.Video.Media.DISPLAY_NAME} = ?",
                arrayOf(name),
                null,
            )?.use { it.count } ?: 0
        } ?: 0
        var retryUri: String? = null
        val retryPlan = pureDanmuPlan(durationMs = 3_000L, comments = 2)
        try {
            assertTrue("熄屏撤销前台资格后必须安全中断，实际=$terminal", terminal is ExportState.Interrupted)
            assertEquals("系统撤销应记录为 interrupted", "interrupted", journalStatus)
            assertEquals("中断不得发布半成品", 0, publishedCount)
            assertFalse("中断后应清理临时文件", tempExists)
            assertFalse("WakeLock 应在终态释放", wakeLockStillHeld)

            // D3 策略下熄屏即安全中断，外部脚本保持熄屏 300 秒后才唤醒并拉起主界面；
            // 需等待宿主重新进入交互前台后再按原参数手动重试。
            awaitForegroundHostReady(timeoutMs = 420_000L)
            exports.submit(retryPlan)
            entry.exportForegroundSession().setProgressUiReady(true)
            val retryTerminal = awaitTerminal(exports, timeoutMs = 120_000L)
            assertTrue("重试应成功：$retryTerminal", retryTerminal is ExportState.Saved)
            retryUri = (retryTerminal as ExportState.Saved).uri
            val readable = context.contentResolver.openInputStream(Uri.parse(retryUri))?.use { it.read() != -1 } ?: false
            assertTrue("重试产物应可读取", readable)
            val report = buildString {
                appendLine("device=model=${Build.MODEL} brand=${Build.BRAND} sdk=${Build.VERSION.SDK_INT}")
                appendLine("test=frozenScreenOffExportFailsSafelyAndAllowsRetry")
                appendLine("policy=D3 foreground export; screen off revokes foreground eligibility and interrupts safely")
                appendLine("taskId=$taskId beforeOff=$beforeOff")
                appendLine("freezeWindowMs=$resumedElapsed")
                appendLine("terminal=$terminal journalStatus=$journalStatus tempExists=$tempExists wakeLockStillHeld=$wakeLockStillHeld publishedCount=$publishedCount")
                appendLine("diagnostics=${diagnostics?.logLine()}")
                appendLine("retryPlan=frames=${retryPlan.frameCount} retrySaved=$retryTerminal readable=$readable")
            }
            File(evidence, "freeze-recovery.txt").writeText(report)
            println("RELEASE02_FREEZE_RECOVERY_OK ${report.replace('\n', ' ')}")
        } finally {
            retryUri?.let { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
            File(context.filesDir, "release02-freeze-handoff.txt").delete()
            instrumentation.uiAutomation.executeShellCommand("input keyevent 224").close()
            instrumentation.uiAutomation.executeShellCommand("wm dismiss-keyguard").close()
            ExportStallConfig.reset()
        }
    }

    /**
     * 真正的进程冻结超时（#129 卡死检测）：应用仍处于交互前台，进程被外部冻结超过 180 秒阈值后恢复；
     * 此时没有前台撤销原因，应按真正冻结归类为可重试 Timeout，清理临时文件、不发布半成品、重试成功。
     * 由外部脚本 `run_stop_freeze_recovery.sh` 通过 run-as kill -STOP/-CONT 编排。
     */
    @Test
    fun frozenProcessWhileForegroundTimesOutSafelyAndAllowsRetry() = runBlocking {
        assumeTrue(
            "仅在外部脚本显式传入 -e release02FreezeMode=stop 时执行",
            args.getString("release02FreezeMode") == "stop",
        )
        ExportStallConfig.reset()
        runCatching {
            instrumentation.uiAutomation
                .grantRuntimePermission(context.packageName, "android.permission.POST_NOTIFICATIONS")
        }
        val exports = entry.exportRepository()
        entry.engineSwitch().write(com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind.Media3)
        exports.restore()
        check(exports.state.value !is ExportState.Working) { "存在未结束旧导出：${exports.state.value}" }
        val journal = ExportJournal(context)
        instrumentation.uiAutomation.executeShellCommand("input keyevent 224").close()
        instrumentation.uiAutomation.executeShellCommand("wm dismiss-keyguard").close()
        shell("am start -n ${context.packageName}/com.pockt48.lrc_to_cc_video.MainActivity")
        awaitForegroundHostReady()

        val longPlan = pureDanmuPlan(durationMs = 180_000L, comments = 120)
        exports.submit(longPlan)
        entry.exportForegroundSession().setProgressUiReady(true)
        val working = awaitWorking(exports)
        val taskId = working.id
        awaitProgress(exports, 2)
        val beforeFreeze = exports.state.value
        File(context.filesDir, "release02-stop-handoff.txt").writeText("$taskId ${android.os.Process.myPid()}")
        // 此后主线程/IO 线程被外部脚本 SIGSTOP 冻结 ≥阈值；恢复（SIGCONT）后 watchdog 检测心跳间隔超阈值。
        val terminal = awaitTerminal(exports, timeoutMs = 900_000L)
        val diagnostics = ExportDiagnosticsStore(context).read()
        val power = shell("dumpsys power")
        val activeSection = power.substringAfter("Wake Locks:", "")
            .substringBefore("Suspend Blockers:")
        val wakeLockStillHeld = activeSection.contains("${ExportWakeLock.TAG_PREFIX}:$taskId")
        val tempExists = File(context.cacheDir, "comments-$taskId.mp4").exists()
        val journalRecord = journal.read()?.takeIf { it.id == taskId }
        val journalStatus = journalRecord?.status
        val publishedCount = journalRecord?.outputName?.let { name ->
            context.contentResolver.query(
                android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                arrayOf(android.provider.MediaStore.Video.Media._ID),
                "${android.provider.MediaStore.Video.Media.DISPLAY_NAME} = ?",
                arrayOf(name),
                null,
            )?.use { it.count } ?: 0
        } ?: 0
        var retryUri: String? = null
        val retryPlan = pureDanmuPlan(durationMs = 3_000L, comments = 2)
        try {
            assertTrue("真正冻结超时应归类为可重试 Timeout 失败：$terminal", terminal is ExportState.Failed)
            val failed = terminal as ExportState.Failed
            assertEquals("冻结超时应归类为可重试 Timeout", ExportFailureKind.Timeout, failed.kind)
            assertTrue("失败原因应明确可操作：${failed.message}", failed.message.contains("无进度") || failed.message.contains("重试"))
            assertEquals("冻结超时日志状态应为 failed", "failed", journalStatus)
            assertEquals("冻结超时不得发布半成品", 0, publishedCount)
            assertFalse("冻结超时后应清理临时文件", tempExists)
            assertFalse("冻结超时后 WakeLock 应释放", wakeLockStillHeld)

            awaitForegroundHostReady()
            exports.submit(retryPlan)
            entry.exportForegroundSession().setProgressUiReady(true)
            val retryTerminal = awaitTerminal(exports, timeoutMs = 120_000L)
            assertTrue("冻结超时后重试应成功：$retryTerminal", retryTerminal is ExportState.Saved)
            retryUri = (retryTerminal as ExportState.Saved).uri
            val readable = context.contentResolver.openInputStream(Uri.parse(retryUri))?.use { it.read() != -1 } ?: false
            assertTrue("重试产物应可读取", readable)
            val report = buildString {
                appendLine("device=model=${Build.MODEL} brand=${Build.BRAND} sdk=${Build.VERSION.SDK_INT}")
                appendLine("test=frozenProcessWhileForegroundTimesOutSafelyAndAllowsRetry")
                appendLine("policy=true process freeze beyond 180s threshold without foreground revocation -> retryable Timeout")
                appendLine("taskId=$taskId beforeFreeze=$beforeFreeze")
                appendLine("terminal=$failed journalStatus=$journalStatus tempExists=$tempExists wakeLockStillHeld=$wakeLockStillHeld publishedCount=$publishedCount")
                appendLine("diagnostics=${diagnostics?.logLine()}")
                appendLine("retryPlan=frames=${retryPlan.frameCount} retrySaved=$retryTerminal readable=$readable")
            }
            File(evidence, "true-freeze-timeout.txt").writeText(report)
            println("RELEASE02_TRUE_FREEZE_TIMEOUT_OK ${report.replace('\n', ' ')}")
        } finally {
            retryUri?.let { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
            File(context.filesDir, "release02-stop-handoff.txt").delete()
            instrumentation.uiAutomation.executeShellCommand("input keyevent 224").close()
            instrumentation.uiAutomation.executeShellCommand("wm dismiss-keyguard").close()
            ExportStallConfig.reset()
        }
    }

    private fun awaitForegroundHostReady(timeoutMs: Long = 15_000L) {
        val session = entry.exportForegroundSession()
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val host = session.host.value
            if (host.attached && host.interactiveForeground) return
            Thread.sleep(100)
        }
        error("主界面未进入交互前台：${session.host.value}")
    }

    private fun pureDanmuPlan(durationMs: Long, comments: Int): ExportPlan {
        val timeline = List(comments) { index ->
            val timeMs = if (comments <= 1) 200L else (durationMs * index / comments).coerceAtMost(durationMs - 500L)
            Comment(timeMs, "观众${index % 7}", "冻结恢复验证弹幕 $index")
        }
        val style = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            background = 0xff00ff00.toInt(),
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
            durationMs = durationMs.toInt(),
        )
        return ExportPlan(
            timeline = timeline,
            style = style,
            clip = ExportClip(0, durationMs * 1_000L, true, 30),
            projectName = "RELEASE02-freeze-recovery",
        )
    }

    private suspend fun awaitWorking(exports: com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository): ExportState.Working {
        val deadline = SystemClock.elapsedRealtime() + 60_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            (exports.state.value as? ExportState.Working)?.let { return it }
            Thread.sleep(100)
        }
        error("导出未进入运行状态：${exports.state.value}")
    }

    private suspend fun awaitProgress(exports: com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository, target: Int) {
        val deadline = SystemClock.elapsedRealtime() + 60_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            val state = exports.state.value
            if (state is ExportState.Working && state.progress >= target) return
            if (state is ExportState.Saved) return
            Thread.sleep(100)
        }
    }

    private suspend fun awaitTerminal(
        exports: com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository,
        timeoutMs: Long,
    ): ExportState {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val state = exports.state.value
            if (state is ExportState.Saved || state is ExportState.Failed ||
                state is ExportState.Cancelled || state is ExportState.Interrupted
            ) {
                return state
            }
            Thread.sleep(200)
        }
        error("恢复后未在 ${timeoutMs}ms 内进入终态：${exports.state.value}")
    }

    private fun shell(command: String): String {
        val pfd: ParcelFileDescriptor = instrumentation.uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().toString(Charsets.UTF_8) }
    }
}
