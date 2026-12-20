package com.pockt48.lrc_to_cc_video.data.export

import android.net.Uri
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 10.5 真实进程强杀恢复验收（必须使用 adb 分两阶段执行）：
 *   phase1: 提交 120 秒真实 Media3 导出，等待编码进行中后 `Process.killProcess` 终止整个应用进程；
 *   phase2: 全新进程调用生产 `ExportRepository.restore()`，断言活跃任务被标记为 Interrupted、
 *           不发布半成品，并且可继续提交新的导出。
 * 普通 connectedDebugAndroidTest 因未传 `phase105KillPhase` 会自动跳过。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class Phase105ExportKillRecoveryDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val args get() = InstrumentationRegistry.getArguments()
    private val entry by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, DebugExportEntryPoint::class.java)
    }
    private val handoff get() = File(context.filesDir, "phase105-export-kill-handoff.txt")

    private fun longPlan(): ExportPlan {
        val timeline = List(60) { index ->
            Comment(index * 2_000L + 300, "观众 ${index % 5}", "强杀恢复验证 Clip $index")
        }
        val style = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            background = 0xff00ff00.toInt(),
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
        )
        return ExportPlan(timeline, style, ExportClip(0, 120_000_000, true, VideoStyle.FPS))
    }

    private fun shortPlan(): ExportPlan {
        val timeline = List(2) { index ->
            Comment(index * 1_000L + 200, "观众", "强杀后重新导出 $index")
        }
        val style = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            background = 0xff00ff00.toInt(),
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
        )
        return ExportPlan(timeline, style, ExportClip(0, 3_000_000, true, VideoStyle.FPS))
    }

    @Test
    fun phase1SubmitLongExportAndKillProcess(): Unit = runBlocking {
        assumeTrue("仅在显式指定 phase105KillPhase=1 时执行", args.getString("phase105KillPhase") == "1")
        runCatching {
            instrumentation.uiAutomation
                .grantRuntimePermission(context.packageName, "android.permission.POST_NOTIFICATIONS")
        }
        val repository = entry.exportRepository()
        runBlocking {
            entry.engineSwitch().write(ExportEngineKind.Media3)
            repository.restore()
        }
        check(repository.state.value !is ExportState.Working) {
            "存在未结束的旧导出，无法开始强杀测试：${repository.state.value}"
        }
        runBlocking { repository.submit(longPlan()) }
        val deadline = SystemClock.uptimeMillis() + 60_000L
        var working: ExportState.Working? = null
        while (SystemClock.uptimeMillis() < deadline) {
            val state = repository.state.value
            if (state is ExportState.Working && state.stage == ExportStage.Encoding && state.progress >= 3) {
                working = state
                break
            }
            SystemClock.sleep(100)
        }
        val observed = checkNotNull(working) { "导出未进入编码中：${repository.state.value}" }
        handoff.writeText(observed.id)
        println("PHASE105_KILL_READY id=${observed.id} progress=${observed.progress} stage=${observed.stage}")
        if (args.getString("phase105KillMode") == "reboot") {
            // 等待外部 adb reboot 在编码中途重启设备。
            SystemClock.sleep(600_000)
            error("设备未在预期时间内重启")
        }
        android.os.Process.killProcess(android.os.Process.myPid())
        Thread.sleep(5_000)
        error("进程未被杀死")
    }

    @Test
    fun phase2RestoreMarksInterruptedAndAllowsNewExport(): Unit = runBlocking {
        assumeTrue("仅在显式指定 phase105KillPhase=2 时执行", args.getString("phase105KillPhase") == "2")
        assertTrue("缺少阶段 1 交接文件", handoff.isFile)
        val killedId = handoff.readText().trim()
        val evidence = File(context.getExternalFilesDir(null), "phase105-acceptance").apply { mkdirs() }
        val repository = entry.exportRepository()
        var savedUri: String? = null
        try {
            runBlocking { repository.restore() }
            val restored = repository.state.value
            assertTrue("强杀后恢复应为 Interrupted，实际 $restored", restored is ExportState.Interrupted)
            assertEquals(killedId, (restored as ExportState.Interrupted).id)

            // 恢复后再次 restore 保持幂等，不发布半成品、不重新启动编码。
            runBlocking { repository.restore() }
            assertEquals(restored, repository.state.value)

            // 同一进程随后可以正常提交新导出，证明状态未永久卡住。
            runBlocking {
                entry.engineSwitch().write(ExportEngineKind.Media3)
                repository.submit(shortPlan())
            }
            val deadline = SystemClock.uptimeMillis() + 60_000L
            var terminal: ExportState? = null
            while (SystemClock.uptimeMillis() < deadline) {
                val state = repository.state.value
                if (state is ExportState.Saved || state is ExportState.Failed || state is ExportState.Cancelled || state is ExportState.Interrupted) {
                    terminal = state
                    break
                }
                SystemClock.sleep(100)
            }
            assertTrue("强杀恢复后的新导出未成功：$terminal", terminal is ExportState.Saved)
            savedUri = (terminal as ExportState.Saved).uri
            val readable = context.contentResolver.openInputStream(Uri.parse(savedUri))?.use { it.read() != -1 } ?: false
            assertTrue("恢复后的新产物应可从相册读取", readable)
            File(evidence, "process-kill-recovery.txt").writeText(
                "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
                    "killedTaskId=$killedId restoredState=$restored\n" +
                    "subsequentExport=$terminal uriReadable=$readable",
            )
        } finally {
            savedUri?.let { uri ->
                runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) }
            }
            handoff.delete()
        }
    }
}
