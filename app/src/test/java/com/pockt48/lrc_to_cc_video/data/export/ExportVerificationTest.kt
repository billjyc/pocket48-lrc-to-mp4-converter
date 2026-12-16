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

    @Test
    fun ptsInspectorReportsFrameRateIntervalAndDurationObservationsWithPolicyPending() {
        // 30 FPS、2 秒实际导出（60 帧），对照 4 秒目标（120 帧）。
        val pts = List(60) { index -> index * 1_000_000L / 30 }
        val stats = ExportArtifactVerifier.PtsInspector.inspect(
            ptsUs = pts,
            expectedFrameCount = 120,
            targetDurationUs = 4_000_000L,
            actualDurationUs = 2_000_000L,
        )
        assertEquals(60, stats.sampleCount)
        assertEquals(0L, stats.firstPtsUs)
        assertEquals(pts.last(), stats.lastPtsUs)
        assertEquals(pts.last(), stats.spanUs)
        assertEquals(30.0, stats.averageFps!!, 0.05)
        assertTrue(stats.minIntervalUs!! in 33_333L..33_334L)
        assertTrue(stats.maxIntervalUs!! in 33_333L..33_334L)
        assertEquals(
            "PTS 间隔分布应覆盖全部帧间隔",
            pts.size - 1,
            stats.intervalDistributionUs.values.sum(),
        )
        assertTrue(stats.intervalDistributionUs.keys.all { it in 33_333L..33_334L })
        assertEquals(120L, stats.expectedFrameCount)
        assertEquals(60L, stats.actualFrameCount)
        assertEquals(60L, stats.missingFrameCount)
        assertEquals(0L, stats.extraFrameCount)
        assertEquals(4_000_000L, stats.targetDurationUs)
        assertEquals(2_000_000L, stats.actualDurationUs)
        assertEquals(-2_000_000L, stats.durationDeltaUs)
        assertEquals("PENDING", stats.frameRateTolerancePolicy)
        assertTrue(stats.strictlyIncreasing)
    }

    @Test
    fun ptsInspectorReportsExtraFramesAndEmptySamplesWithoutInventingThresholds() {
        val long = ExportArtifactVerifier.PtsInspector.inspect(
            ptsUs = listOf(0L, 33_333L, 66_666L, 100_000L),
            expectedFrameCount = 2,
            targetDurationUs = 100_000L,
            actualDurationUs = 200_000L,
        )
        assertEquals(4L, long.actualFrameCount)
        assertEquals(0L, long.missingFrameCount)
        assertEquals(2L, long.extraFrameCount)
        assertEquals(100_000L, long.durationDeltaUs)
        assertEquals("PENDING", long.frameRateTolerancePolicy)

        val empty = ExportArtifactVerifier.PtsInspector.inspect(
            ptsUs = emptyList(),
            expectedFrameCount = 60,
            targetDurationUs = 2_000_000L,
            actualDurationUs = null,
        )
        assertEquals(0L, empty.actualFrameCount)
        assertEquals(60L, empty.missingFrameCount)
        assertEquals(0L, empty.extraFrameCount)
        assertEquals(null, empty.averageFps)
        assertEquals("PENDING", empty.frameRateTolerancePolicy)
    }
}
