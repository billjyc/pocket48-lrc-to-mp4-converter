package com.pockt48.lrc_to_cc_video.data.export

import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportStallDetectorTest {
    private var now = 1_000_000L

    private fun detector(
        thresholdMs: Long = ExportStallDetector.DEFAULT_STALL_THRESHOLD_MS,
        durationUs: Long = 30_000_000L,
        frameRateFps: Int = 30,
    ) = ExportStallDetector(
        taskId = "task-1",
        durationUs = durationUs,
        frameRateFps = frameRateFps,
        stallThresholdMs = thresholdMs,
        clock = { now },
    )

    @Test
    fun slowButProgressingExportIsNeverClassifiedAsStalled() {
        val detector = detector()
        detector.onStage(ExportStage.Encoding)
        // 模拟真实运行：WATCHDOG 每 10 秒执行一次心跳，进度每 120 秒前进 10%。
        var diagnostics = detector.snapshot()
        repeat(36) { step ->
            now += ExportStallConfig.DEFAULT_HEARTBEAT_INTERVAL_MS
            if (step % 12 == 11) detector.onProgress((step / 12 + 1) * 10)
            diagnostics = detector.heartbeat(outputBytes = 1_000_000L + step * 1_000L)
            assertFalse("进度持续推进且心跳正常的长导出不得误判卡死", diagnostics.stalled)
        }
        assertEquals(30, diagnostics.progressPercent)
        assertTrue(diagnostics.sinceLastProgressMs < ExportStallDetector.DEFAULT_STALL_THRESHOLD_MS)
        assertTrue(diagnostics.sinceLastHeartbeatMs < ExportStallDetector.DEFAULT_STALL_THRESHOLD_MS)
    }

    @Test
    fun outputFileGrowthKeepsTaskAliveWithoutProgressUpdates() {
        val detector = detector()
        detector.onProgress(35)
        var diagnostics = detector.snapshot()
        // 编码器不回调进度但文件持续写出，按 10 秒心跳观察 600 秒，不得判死。
        repeat(60) { step ->
            now += ExportStallConfig.DEFAULT_HEARTBEAT_INTERVAL_MS
            diagnostics = detector.heartbeat(outputBytes = (step + 1) * 1_000_000L)
            assertFalse("编码仍在写出字节时不应判死", diagnostics.stalled)
        }
        assertEquals(35, diagnostics.progressPercent)
        assertEquals(1_000_000L, diagnostics.outputByteDelta)
        assertEquals(60_000_000L, diagnostics.outputBytes)
    }

    @Test
    fun noProgressAndNoOutputGrowthBeyondThresholdIsStalledWithDiagnostics() {
        val detector = detector(durationUs = 240_000_000L, frameRateFps = 30)
        detector.onProgress(25)
        now += 5_000
        detector.heartbeat(outputBytes = 4_096L)
        detector.onError(IllegalStateException("codec wait"))
        now += ExportStallDetector.DEFAULT_STALL_THRESHOLD_MS + 1L
        val diagnostics = detector.heartbeat(outputBytes = 4_096L)
        assertTrue(diagnostics.stalled)
        assertEquals("task-1", diagnostics.taskId)
        assertEquals(ExportStage.Preparing, diagnostics.stage)
        assertEquals(25, diagnostics.progressPercent)
        assertEquals(4_096L, diagnostics.outputBytes)
        assertEquals(0L, diagnostics.outputByteDelta)
        assertEquals(1_800L, diagnostics.estimatedProcessedFrames)
        assertEquals(60_000L, diagnostics.estimatedAudioProgressMs)
        assertEquals("IllegalStateException", diagnostics.lastErrorType)
        assertTrue(diagnostics.sinceLastProgressMs >= ExportStallDetector.DEFAULT_STALL_THRESHOLD_MS)
        assertTrue(diagnostics.sinceLastOutputMs >= ExportStallDetector.DEFAULT_STALL_THRESHOLD_MS)
        assertTrue(diagnostics.logLine().contains("stalled=true"))
        assertFalse("诊断日志不得包含用户文案或文件路径", diagnostics.logLine().contains("/"))
    }

    @Test
    fun stageChangeResetsInactivityWindow() {
        val detector = detector(thresholdMs = 10_000L)
        detector.onProgress(10)
        now += 4_000
        assertFalse(detector.heartbeat(outputBytes = 0L).stalled)
        now += 4_000
        detector.onStage(ExportStage.Finalizing)
        now += 4_000
        val diagnostics = detector.heartbeat(outputBytes = 0L)
        assertFalse(diagnostics.stalled)
        assertEquals(ExportStage.Finalizing, diagnostics.stage)
        assertTrue(diagnostics.sinceLastProgressMs < 10_000L)
    }

    @Test
    fun progressOnlyMovesForwardAndIsClamped() {
        val detector = detector()
        detector.onProgress(50)
        now += 1_000
        detector.onProgress(40)
        detector.onProgress(150)
        val snapshot = detector.snapshot()
        assertEquals(100, snapshot.progressPercent)
    }

    @Test
    fun longHeartbeatGapDetectsProcessFreezeEvenIfProgressResumesFirst() {
        val detector = detector()
        detector.onProgress(5)
        now += 10_000
        detector.heartbeat(outputBytes = 1_000L) // 第一次正常心跳
        now += ExportStallDetector.DEFAULT_STALL_THRESHOLD_MS + 5_000L
        // 模拟 HarmonyOS 解冻瞬间编码器先回调一次进度，随后心跳才被调度。
        detector.onProgress(12)
        val diagnostics = detector.heartbeat(outputBytes = 9_000_000L)
        assertTrue("心跳间隔超过阈值说明进程曾被冻结，不得当作正常推进", diagnostics.stalled)
        assertTrue(diagnostics.sinceLastHeartbeatMs >= ExportStallDetector.DEFAULT_STALL_THRESHOLD_MS)
        assertEquals(12, diagnostics.progressPercent)
    }

    @Test
    fun verificationActivityKeepsSlowFinalizingAliveButDetectsTrueHang() {
        val detector = detector(thresholdMs = 10_000L)
        detector.onStage(ExportStage.Encoding)
        detector.onProgress(99)
        detector.onStage(ExportStage.Finalizing)
        // 慢速设备上 30 分钟长视频全量解码校验可持续超过阈值：FFmpeg/扫描进度回调应刷新活跃时间。
        var last = detector.snapshot()
        repeat(8) { step ->
            now += 4_000
            detector.onActivity()
            last = detector.heartbeat(outputBytes = 1_000_000L)
            assertFalse("第 ${step + 1} 次校验进展回调后不应误判卡死", last.stalled)
        }
        assertEquals(ExportStage.Finalizing, last.stage)
        assertEquals(99, last.progressPercent)
        assertTrue(last.sinceLastProgressMs < 10_000L)
        // 校验真正失去进展（无回调、无进度、无输出增长）超过阈值时仍必须判定卡死。
        now += 10_001
        val stalled = detector.heartbeat(outputBytes = 1_000_000L)
        assertTrue("校验真正卡住时必须判定卡死", stalled.stalled)
        assertEquals(ExportStage.Finalizing, stalled.stage)
    }

    @Test
    fun stallExceptionMessageIsActionableAndProductionThresholdIsLong() {
        val diagnostics = ExportDiagnostics(
            taskId = "task-2",
            stage = ExportStage.Encoding,
            progressPercent = 42,
            elapsedMs = 200_000L,
            sinceLastProgressMs = 190_000L,
            sinceLastOutputMs = 190_000L,
            sinceLastHeartbeatMs = 10_000L,
            outputBytes = 100L,
            outputByteDelta = 0L,
            estimatedProcessedFrames = 420L,
            estimatedAudioProgressMs = 12_000L,
            lastErrorType = null,
            stalled = true,
        )
        val message = ExportStalledException(diagnostics).message.orEmpty()
        assertTrue(message.contains("Encoding"))
        assertTrue(message.contains("42%"))
        assertTrue(message.contains("重试"))
        assertTrue(
            "默认卡死阈值必须足够长，避免误杀长视频任务",
            ExportStallDetector.DEFAULT_STALL_THRESHOLD_MS >= 180_000L,
        )
    }
}
