package com.pockt48.lrc_to_cc_video.data.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** B-04 纯判定逻辑：编码器身份核验与 FFmpeg 解码通过判定（Issue #12），不依赖 Android/设备。 */
class ExportVerificationTest {

    @Test
    fun pathARequiresCapturedEncoderMatchingExpected() {
        val control = ExportEncoderControl(taskId = "task-1", expectedCodecName = "OMX.hisi.video.encoder.avc")

        val match = ExportEncoderCapture(
            taskId = "task-1",
            requestedCodecName = "OMX.hisi.video.encoder.avc",
            capturedVideoCodecName = "OMX.hisi.video.encoder.avc",
            capturedAudioCodecName = null,
            captureSource = "test",
        )
        assertTrue(ExportEncoderVerification.verify(control, match).isEmpty())

        val mismatch = match.copy(capturedVideoCodecName = "c2.android.avc.encoder")
        assertTrue(
            ExportEncoderVerification.verify(control, mismatch)
                .any { it.startsWith("actual-encoder-differs-from-expected") },
        )

        val missing = match.copy(capturedVideoCodecName = null)
        assertTrue(ExportEncoderVerification.verify(control, missing).contains("actual-encoder-not-captured"))

        val wrongTask = match.copy(taskId = "task-2")
        assertTrue(
            ExportEncoderVerification.verify(control, wrongTask)
                .any { it.startsWith("encoder-capture-task-id-mismatch") },
        )
    }

    @Test
    fun pathBOnlyRecordsAndDoesNotFailOnMissingCapture() {
        val control = ExportEncoderControl(taskId = "task-1", expectedCodecName = null)
        val noCapture = ExportEncoderCapture(
            taskId = "task-1",
            requestedCodecName = null,
            capturedVideoCodecName = null,
            capturedAudioCodecName = null,
            captureSource = "legacy",
        )
        assertTrue("路径 B 只记录，不因未捕获而失败", ExportEncoderVerification.verify(control, noCapture).isEmpty())

        val captured = noCapture.copy(capturedVideoCodecName = "OMX.hisi.video.encoder.avc")
        assertTrue(ExportEncoderVerification.verify(control, captured).isEmpty())
    }

    @Test
    fun decodePassedRequiresSuccessNoCancellationAndNoErrorLogs() {
        // Issue #12：退出码为 0 但仍出现解码错误日志时必须判失败。
        assertTrue(ExportDecodeEvaluator.passed(succeeded = true, cancelled = false, errorLogs = emptyList()))
        assertFalse(
            "退出码成功但存在解码错误日志，不得放行",
            ExportDecodeEvaluator.passed(succeeded = true, cancelled = false, errorLogs = listOf("error while decoding")),
        )
        assertFalse(ExportDecodeEvaluator.passed(succeeded = false, cancelled = false, errorLogs = emptyList()))
        assertFalse(ExportDecodeEvaluator.passed(succeeded = true, cancelled = true, errorLogs = emptyList()))
        assertFalse(
            ExportDecodeEvaluator.passed(succeeded = false, cancelled = true, errorLogs = listOf("error")),
        )
    }

    @Test
    fun ptsInspectorDetectsDuplicateAndNonMonotonicTimestamps() {
        val stats = ExportArtifactVerifier.PtsInspector.inspect(listOf(0, 33_333, 33_333, 66_666, 40_000))
        assertEquals(5, stats.sampleCount)
        assertEquals(1, stats.duplicateTimestampCount)
        assertEquals(1, stats.nonMonotonicCount)

        val clean = ExportArtifactVerifier.PtsInspector.inspect(listOf(0, 33_333, 66_666, 100_000))
        assertEquals(0, clean.duplicateTimestampCount)
        assertEquals(0, clean.nonMonotonicCount)
    }
}
