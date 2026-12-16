package com.pockt48.lrc_to_cc_video.debug.bootstrap

import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BootstrapEligibilityTest {

    private val requested = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
    private val actual = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)

    private fun validInput() = BootstrapEligibilityInput(
        environmentReady = true,
        declarationSupported = true,
        taskId = "bootstrap-task-1",
        requestedEncoder = requested,
        actualEncoder = actual,
        capturedVideoCodecName = actual.codecName,
        captureTaskId = "bootstrap-task-1",
        encodeSucceeded = true,
        outputProduced = true,
        containerPassed = true,
        ptsPassed = true,
        audioTrackMatchesPlan = true,
        ffmpegDecodePassed = true,
        tempCleanupSucceeded = true,
    )

    @Test
    fun allChecksPassingOnlyYieldsPendingHumanReviewCandidateNotVerified() {
        val eligibility = BootstrapEligibilityEvaluator.evaluate(validInput())
        assertTrue(eligibility.eligibleForVerifiedReview)
        assertTrue(eligibility.reasons.isEmpty())

        val record = candidateRecord(
            status = BootstrapStatus.PENDING_HUMAN_REVIEW,
            eligibilityReasons = eligibility.reasons,
        )
        assertTrue(record.eligibleForVerifiedReview)
        val json = record.toJson()
        assertFalse("Bootstrap 绝不能写入 verified=true", json.getBoolean("verified"))
        assertTrue("verified 编码器必须保持 null", json.getJSONObject("encoderIdentity").isNull("verified"))
        assertFalse(json.getJSONObject("humanReview").getBoolean("reviewed"))
        assertEquals("PENDING_HUMAN_REVIEW", json.getJSONObject("humanReview").getString("status"))
        assertEquals(requested.codecName, json.getJSONObject("encoderIdentity").getJSONObject("requested").getString("codecName"))
        assertEquals(actual.codecName, json.getJSONObject("encoderIdentity").getJSONObject("actual").getString("codecName"))

        val failedRecord = candidateRecord(
            status = BootstrapStatus.NOT_ELIGIBLE,
            eligibilityReasons = listOf("pts-verification-failed"),
        )
        assertFalse(failedRecord.eligibleForVerifiedReview)
        val failedJson = failedRecord.toJson()
        assertEquals("NOT_ELIGIBLE", failedJson.getJSONObject("humanReview").getString("status"))
        assertFalse(failedJson.getBoolean("verified"))
        assertTrue(failedJson.getJSONObject("encoderIdentity").isNull("verified"))
    }

    @Test
    fun actualEncoderDifferentFromRequestedIsNotEligible() {
        val eligibility = BootstrapEligibilityEvaluator.evaluate(
            validInput().copy(
                actualEncoder = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false),
                capturedVideoCodecName = "c2.android.avc.encoder",
            ),
        )
        assertFalse(eligibility.eligibleForVerifiedReview)
        assertTrue("actual-encoder-differs-from-requested" in eligibility.reasons)
    }

    @Test
    fun missingCaptureTaskIdMismatchOrUnresolvedIdentityIsNotEligible() {
        val notCaptured = BootstrapEligibilityEvaluator.evaluate(
            validInput().copy(actualEncoder = null, capturedVideoCodecName = null, captureTaskId = null),
        )
        assertFalse(notCaptured.eligibleForVerifiedReview)
        assertTrue("actual-encoder-not-captured" in notCaptured.reasons)
        assertTrue("encoder-capture-task-id-mismatch" in notCaptured.reasons)

        val unresolved = BootstrapEligibilityEvaluator.evaluate(
            validInput().copy(actualEncoder = null, capturedVideoCodecName = "some.unknown.codec"),
        )
        assertFalse(unresolved.eligibleForVerifiedReview)
        assertTrue("actual-encoder-unresolved" in unresolved.reasons)

        val otherTask = BootstrapEligibilityEvaluator.evaluate(
            validInput().copy(captureTaskId = "bootstrap-task-2"),
        )
        assertFalse(otherTask.eligibleForVerifiedReview)
        assertTrue("encoder-capture-task-id-mismatch" in otherTask.reasons)
    }

    @Test
    fun failedOrIncompleteVerificationBlocksEligibility() {
        val eligibility = BootstrapEligibilityEvaluator.evaluate(
            validInput().copy(
                encodeSucceeded = false,
                outputProduced = false,
                containerPassed = false,
                ptsPassed = false,
                audioTrackMatchesPlan = false,
                ffmpegDecodePassed = false,
                tempCleanupSucceeded = false,
            ),
        )
        assertFalse(eligibility.eligibleForVerifiedReview)
        assertTrue("encode-failed" in eligibility.reasons)
        assertTrue("output-missing-or-empty" in eligibility.reasons)
        assertTrue("container-verification-failed" in eligibility.reasons)
        assertTrue("pts-verification-failed" in eligibility.reasons)
        assertTrue("audio-track-mismatch" in eligibility.reasons)
        assertTrue("ffmpeg-decode-failed" in eligibility.reasons)
        assertTrue("temp-cleanup-failed" in eligibility.reasons)
    }

    @Test
    fun cancelledAndTimedOutAreNeverEligible() {
        val cancelled = BootstrapEligibilityEvaluator.evaluate(validInput().copy(cancelled = true))
        assertFalse(cancelled.eligibleForVerifiedReview)
        assertTrue("cancelled" in cancelled.reasons)

        val timedOut = BootstrapEligibilityEvaluator.evaluate(validInput().copy(timedOut = true))
        assertFalse(timedOut.eligibleForVerifiedReview)
        assertTrue("timed-out" in timedOut.reasons)
    }

    @Test
    fun environmentNotReadyOrUnsupportedDeclarationBlocksEligibility() {
        val environment = BootstrapEligibilityEvaluator.evaluate(validInput().copy(environmentReady = false))
        assertFalse(environment.eligibleForVerifiedReview)
        assertTrue("environment-not-ready" in environment.reasons)

        val unsupported = BootstrapEligibilityEvaluator.evaluate(validInput().copy(declarationSupported = false))
        assertFalse(unsupported.eligibleForVerifiedReview)
        assertTrue("declaration-not-supported" in unsupported.reasons)
    }

    @Test
    fun encoderSelectionIsDeterministicRegardlessOfInputOrder() {
        val softwareA = EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false)
        val softwareB = EncoderIdentity("OMX.google.h264.encoder", hardwareAccelerated = false)
        val hardware = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)

        val first = selectBootstrapEncoder(listOf(softwareA, hardware, softwareB), requestedCodecName = null)
        val reversed = selectBootstrapEncoder(listOf(softwareB, hardware, softwareA), requestedCodecName = null)
        assertEquals(hardware, first.encoder)
        assertEquals(BootstrapEncoderSelectionReason.DETERMINISTIC_DEFAULT, first.reason)
        assertEquals(first, reversed)

        val explicit = selectBootstrapEncoder(listOf(softwareA, hardware), "c2.android.avc.encoder")
        assertEquals(softwareA, explicit.encoder)
        assertEquals(BootstrapEncoderSelectionReason.EXPLICIT, explicit.reason)

        val unknown = selectBootstrapEncoder(listOf(softwareA, hardware), "missing.codec")
        assertNull(unknown.encoder)
        assertEquals(BootstrapEncoderSelectionReason.REQUESTED_NOT_IN_CANDIDATES, unknown.reason)

        val empty = selectBootstrapEncoder(emptyList(), requestedCodecName = null)
        assertNull(empty.encoder)
        assertEquals(BootstrapEncoderSelectionReason.NO_CANDIDATE, empty.reason)
    }

    @Test
    fun actualEncoderResolutionMatchesCapturedNameOnly() {
        val candidates = listOf(
            EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true),
            EncoderIdentity("c2.android.avc.encoder", hardwareAccelerated = false),
        )
        assertEquals(candidates[0], resolveBootstrapActualEncoder("OMX.hisi.video.encoder.avc", candidates))
        assertNull(resolveBootstrapActualEncoder("other.codec", candidates))
        assertNull(resolveBootstrapActualEncoder(null, candidates))
    }

    @Test
    fun expectedAudioTrackFollowsExportPlan() {
        val pure = plan(mode = ExportMode.PureDanmu)
        assertEquals(BootstrapExpectedAudio.NONE, expectedBootstrapAudio(pure))

        val compositionKeep = plan(mode = ExportMode.Composition, keepAudio = true)
        assertEquals(BootstrapExpectedAudio.AAC, expectedBootstrapAudio(compositionKeep))

        val compositionMute = plan(mode = ExportMode.Composition, keepAudio = false)
        assertEquals(BootstrapExpectedAudio.NONE, expectedBootstrapAudio(compositionMute))
    }

    private fun plan(mode: ExportMode, keepAudio: Boolean = true): ExportPlan {
        val metadata = VideoMetadata(
            displayName = "fixture.mp4",
            durationUs = 2_000_000,
            rotationDegrees = 0,
            displayWidth = 320,
            displayHeight = 240,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = VideoMetadata.MIME_AUDIO_AAC,
            hasAudio = true,
            sizeBytes = 32_663,
            hdr = false,
            seekable = true,
            modifiedMs = 0,
        )
        val asset = VideoAsset(
            id = "fixture",
            fingerprint = "f".repeat(32),
            access = VideoAssetAccess.File("/tmp/fixture.mp4"),
            metadata = metadata,
        )
        val style = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            background = VideoStyle.GREEN,
            text = DanmuTextStyle(),
            durationMs = 1_500,
            videoKeepAudio = keepAudio,
        )
        return ExportPlan(
            timeline = listOf(Comment(100, "观众", "样本")),
            style = style,
            clip = ExportClip(0, 1_500_000, true, 30),
            video = asset.takeIf { mode == ExportMode.Composition },
            mode = mode,
        )
    }

    private fun candidateRecord(
        status: BootstrapStatus,
        eligibilityReasons: List<String>,
    ) = BootstrapCandidateRecord(
        taskId = "bootstrap-task-1",
        generatedAtUtc = "2026-12-16T00:00:00Z",
        status = status,
        eligibilityReasons = eligibilityReasons,
        build = BootstrapBuildInfo("531f620", true, null, "1.0", 1),
        device = DeviceIdentity("HUAWEI", "NOH-AN00", 31),
        environmentResolution = "Ready",
        environmentFingerprint = null,
        media3Version = "1.11.1",
        pipelineVersion = 1,
        spec = OutputSpec(1280, 720, 30),
        mode = ExportMode.PureDanmu,
        fixture = BootstrapFixtureSummary("puredanmu-fixed-timeline-v1", 1_500_000, 45, null, null, null, 3),
        declarationQuery = "Supported(encoders=[OMX.hisi.video.encoder.avc:true])",
        candidateEncoders = listOf(requested),
        requestedEncoderName = null,
        requestedEncoder = requested,
        requestedSelectionReason = "DETERMINISTIC_DEFAULT",
        actualEncoder = actual,
        actualCapture = BootstrapEncoderCapture(
            taskId = "bootstrap-task-1",
            requestedCodecName = requested.codecName,
            capturedVideoCodecName = actual.codecName,
            capturedAudioCodecName = null,
            captureSource = "test",
        ),
        failureStage = null,
        failures = emptyList(),
        encode = null,
        artifact = null,
        decode = null,
        ffmpegEnvironment = null,
        tempCleanup = BootstrapTempCleanup("/tmp/work", deleted = true, leftovers = emptyList()),
        notes = emptyList(),
    )
}
