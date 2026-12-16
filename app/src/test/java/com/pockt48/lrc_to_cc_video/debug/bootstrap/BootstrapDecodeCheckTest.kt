package com.pockt48.lrc_to_cc_video.debug.bootstrap

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Issue #12 同源风险核对：Bootstrap 完整解码也不得仅凭退出码放行。 */
class BootstrapDecodeCheckTest {

    private fun check(
        succeeded: Boolean = true,
        timedOut: Boolean = false,
        cancelled: Boolean = false,
        returnCode: Int? = 0,
        tailLogs: List<String> = emptyList(),
    ) = BootstrapDecodeCheck(
        command = listOf("-v", "error", "-xerror", "-i", "artifact.mp4", "-f", "null", "-"),
        decodeMode = "full-decode-to-null",
        streamCopy = false,
        succeeded = succeeded,
        timedOut = timedOut,
        cancelled = cancelled,
        returnCode = returnCode,
        elapsedMs = 100L,
        reportedVideoFrames = 45,
        reportedMediaDurationUs = 1_500_000L,
        cancellationTerminated = null,
        cancellationLatencyMs = null,
        tailLogs = tailLogs,
        error = null,
    )

    @Test
    fun cleanFullDecodePassesOnlyWithZeroExitAndNoErrorLogs() {
        assertTrue(check().passed)
        assertFalse("退出码为 0 但存在错误级日志时必须失败", check(tailLogs = listOf("decode error")).passed)
        assertFalse(check(succeeded = false).passed)
        assertFalse(check(returnCode = 1).passed)
        assertFalse("超时必须失败", check(timedOut = true).passed)
        assertFalse("取消必须失败", check(cancelled = true).passed)
    }
}
