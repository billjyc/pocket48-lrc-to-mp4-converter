package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityState
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess

/**
 * B-03 独立 UI 测试夹具：只在测试源码中构造五态/待决/Loading 等状态，
 * 不写入正式 VerifiedOutputRegistry，也不让生产 UI/导出放行。
 */
internal object OutputSpecOverlayFixtures {
    const val PROJECT_ID = "b03-ui-project"

    val device = DeviceIdentity("HUAWEI", "NOH-AN00", 31)
    val encoder = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
    val fingerprint = DeviceEnvironmentFingerprint(
        buildFingerprint = "fixture-fingerprint",
        avcEncoders = listOf(encoder),
        media3Version = "1.11.1",
        pipelineVersion = 1,
    )

    fun verifiedMatch(spec: OutputSpec, mode: ExportMode = ExportMode.PureDanmu) =
        VerifiedMatchResult.Matched(
            VerifiedOutputRecord(
                device = device,
                environment = fingerprint,
                encoder = encoder,
                spec = spec,
                mode = mode,
                evidenceRef = "b03-fixture-${spec.width}x${spec.height}-${spec.fps}-${mode.name}",
                verifiedAtUtc = "2026-12-16T00:00:00Z",
            ),
        )

    fun capability(
        spec: OutputSpec,
        state: CapabilityState? = CapabilityState.Unverified,
        declaration: CapabilityQueryResult = CapabilityQueryResult.Supported(listOf(encoder)),
        verifiedMatch: VerifiedMatchResult = VerifiedMatchResult.NotMatched,
        policy: ExportPolicyResolution? = ExportPolicyResolution.Resolved(ExportPolicy.Block),
        loading: Boolean = false,
        error: String? = null,
        requestSpec: OutputSpec? = spec,
        mode: ExportMode = ExportMode.PureDanmu,
        requestMode: ExportMode = mode,
    ) = EditorCapabilityState(
        projectId = PROJECT_ID,
        request = requestSpec?.let { EditorCapabilityRequest(PROJECT_ID, 1L, it, requestMode) },
        spec = spec,
        environment = EnvironmentResolution.Ready(fingerprint),
        declaration = declaration,
        verifiedMatch = verifiedMatch,
        capabilityState = state,
        policy = policy,
        loading = loading,
        error = error,
    )

    fun timeline() = listOf(Comment(1_000, "甲", "演示"))

    fun state(
        size: VideoFrameSize = VideoSize.LANDSCAPE_MEDIUM,
        frameRateFps: Int? = 30,
        capability: EditorCapabilityState? = null,
        mode: ExportMode = ExportMode.PureDanmu,
        video: VideoAsset? = null,
        ready: Boolean = true,
    ): EditorUiState {
        val effectiveFps = frameRateFps ?: 30
        val spec = OutputSpec(size.width, size.height, effectiveFps)
        val timeline = timeline()
        return EditorUiState(
            ready = ready,
            projectId = PROJECT_ID,
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            sourceName = "B03 输出规格夹具",
            style = VideoStyle(size = size, durationMs = 10_000),
            exportRange = ExportRange(startUs = 1_000_000L, endUs = 8_000_000L),
            frameRateFps = frameRateFps,
            exportMode = mode,
            video = video,
            capability = capability ?: capability(spec = spec, mode = mode),
        )
    }

    fun availableVideo(hasAudio: Boolean = true) = VideoAsset(
        id = "fixture-video",
        fingerprint = "fixture-video-fp",
        access = VideoAssetAccess.File("/data/user/0/test/files/fixture-video.mp4"),
        metadata = VideoMetadata(
            displayName = "fixture-video.mp4",
            durationUs = 10_000_000L,
            rotationDegrees = 0,
            displayWidth = 1280,
            displayHeight = 720,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = "video/avc",
            audioMime = if (hasAudio) "audio/mp4a-latm" else null,
            hasAudio = hasAudio,
            sizeBytes = 1_024L,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )
}
