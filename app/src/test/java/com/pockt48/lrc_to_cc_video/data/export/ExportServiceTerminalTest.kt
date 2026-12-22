package com.pockt48.lrc_to_cc_video.data.export

import com.pockt48.lrc_to_cc_video.domain.model.ExportFailureKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导出取消/系统中断/冻结超时的终态归类回归（合并 D3 前台会话与 RELEASE-02 卡死检测后的语义）：
 * - 用户取消 -> Cancelled，系统撤销 -> Interrupted；
 * - 真正冻结超时 -> 可重试 Timeout；
 * - FGS onTimeout 必须归类为可重试 Timeout（不被 ProcessInterrupted 覆盖成 Interrupted）。
 */
class ExportServiceTerminalTest {
    private fun stalled() = ExportStalledException(
        ExportDiagnostics(
            taskId = "task-1",
            stage = ExportStage.Encoding,
            progressPercent = 12,
            elapsedMs = 200_000L,
            sinceLastProgressMs = 190_000L,
            sinceLastOutputMs = 190_000L,
            sinceLastHeartbeatMs = 10_000L,
            outputBytes = 1_000L,
            outputByteDelta = 0L,
            estimatedProcessedFrames = 100L,
            estimatedAudioProgressMs = 2_000L,
            lastErrorType = null,
            stalled = true,
        ),
    )

    @Test
    fun userCancellationIsRecordedAsCancelled() {
        val result = classifyExportCancellation(
            taskId = "task-1",
            stopReason = ExportStopReason.UserCancelled,
            stalled = null,
            foregroundInterrupted = false,
        )
        assertEquals(ExportState.Cancelled("task-1"), result)
    }

    @Test
    fun systemRevocationStaysInterruptedEvenWhenFreezeStallIsAlsoDetected() {
        for (reason in listOf(
            ExportStopReason.LeftForeground,
            ExportStopReason.ScreenLocked,
            ExportStopReason.ProcessInterrupted,
        )) {
            assertEquals(
                "系统撤销原因 $reason 必须保持 Interrupted（不被解冻瞬间的卡死检测改写）",
                ExportState.Interrupted("task-1"),
                classifyExportCancellation("task-1", reason, stalled(), false),
            )
        }
    }

    @Test
    fun trueFreezeWithoutRevocationBecomesRetryableTimeout() {
        val result = classifyExportCancellation(
            taskId = "task-1",
            stopReason = null,
            stalled = stalled(),
            foregroundInterrupted = false,
        )
        assertTrue("真正冻结超时应归类为 Failed(Timeout)，实际=$result", result is ExportState.Failed)
        val failed = result as ExportState.Failed
        assertEquals(ExportFailureKind.Timeout, failed.kind)
        assertTrue("冻结超时必须是可重试失败", failed.kind.retryable)
        assertTrue("冻结超时提示应可操作：${failed.message}", failed.message.contains("60") || failed.message.contains("重试"))
    }

    @Test
    fun foregroundInterruptionWithoutStopReasonIsInterrupted() {
        assertEquals(
            ExportState.Interrupted("task-1"),
            classifyExportCancellation("task-1", null, null, foregroundInterrupted = true),
        )
    }

    @Test
    fun unrelatedCancellationMustStillPropagate() {
        assertNull(classifyExportCancellation("task-1", null, null, foregroundInterrupted = false))
    }

    @Test
    fun fgsTimeoutConvertsCancelledOrInterruptedResultToRetryableTimeout() {
        val fromCancelled = resolveExportServiceTerminal(
            taskId = "task-1",
            result = ExportState.Cancelled("task-1"),
            timedOutId = "task-1",
        )
        val fromInterrupted = resolveExportServiceTerminal(
            taskId = "task-1",
            result = ExportState.Interrupted("task-1"),
            timedOutId = "task-1",
        )
        for (terminal in listOf(fromCancelled, fromInterrupted)) {
            assertTrue("FGS onTimeout 应归类为 Failed(Timeout)，实际=$terminal", terminal is ExportState.Failed)
            assertEquals(ExportFailureKind.Timeout, (terminal as ExportState.Failed).kind)
            assertTrue(terminal.kind.retryable)
        }
        // 非超时任务或超时 ID 不匹配时保持原终态。
        assertEquals(
            ExportState.Interrupted("task-1"),
            resolveExportServiceTerminal("task-1", ExportState.Interrupted("task-1"), timedOutId = "other"),
        )
        assertEquals(
            ExportState.Saved("task-1", "content://saved/1", "out.mp4"),
            resolveExportServiceTerminal(
                "task-1",
                ExportState.Saved("task-1", "content://saved/1", "out.mp4"),
                timedOutId = "task-1",
            ),
        )
    }
}
