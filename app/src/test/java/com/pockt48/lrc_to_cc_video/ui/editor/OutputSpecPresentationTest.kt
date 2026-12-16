package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityState
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputPresets
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** B-03 输出规格展示：只翻译真实领域状态，不维护第二套能力/策略判定。 */
class OutputSpecPresentationTest {

    private val fingerprint = DeviceEnvironmentFingerprint("fp", emptyList(), "1.11.1", 1)

    private fun capability(
        spec: OutputSpec = OutputSpec(1280, 720, 30),
        state: CapabilityState? = CapabilityState.Unverified,
        declaration: CapabilityQueryResult = CapabilityQueryResult.Supported(emptyList()),
        verifiedMatch: VerifiedMatchResult = VerifiedMatchResult.NotMatched,
        policy: ExportPolicyResolution? = ExportPolicyResolution.Resolved(ExportPolicy.Block),
        loading: Boolean = false,
        error: String? = null,
        requestSpec: OutputSpec? = spec,
    ) = EditorCapabilityState(
        projectId = "project",
        request = requestSpec?.let { EditorCapabilityRequest("project", 1L, it, ExportMode.PureDanmu) },
        spec = spec,
        environment = EnvironmentResolution.Ready(fingerprint),
        declaration = declaration,
        verifiedMatch = verifiedMatch,
        capabilityState = state,
        policy = policy,
        loading = loading,
        error = error,
    )

    private fun editorState(
        capability: EditorCapabilityState,
        size: VideoFrameSize = VideoSize.LANDSCAPE_MEDIUM,
        frameRateFps: Int? = 30,
    ) = EditorUiState(
        ready = true,
        projectId = "project",
        style = VideoStyle(size = size),
        frameRateFps = frameRateFps,
        exportMode = ExportMode.PureDanmu,
        capability = capability,
    )

    @Test
    fun standardResolutionMappingPreserves480pAsCustomWithoutClaimingOtherDimensions() {
        assertEquals(OutputPresets.RESOLUTIONS.map { it.label }, listOf("480p", "720p", "1080p"))
        assertEquals(VideoFrameSize.Custom(854, 480), standardResolutionSize(0))
        assertEquals(VideoSize.LANDSCAPE_MEDIUM, standardResolutionSize(1))
        assertEquals(VideoSize.LANDSCAPE_LARGE, standardResolutionSize(2))
        assertEquals(0, standardResolutionIndex(VideoFrameSize.Custom(854, 480)))
        assertEquals(1, standardResolutionIndex(VideoSize.LANDSCAPE_MEDIUM))
        assertEquals(2, standardResolutionIndex(VideoSize.LANDSCAPE_LARGE))
        assertNull(standardResolutionIndex(VideoSize.MEDIUM))
        assertNull(standardResolutionIndex(VideoFrameSize.Custom(1600, 900)))
        assertNull("自定义 1920×1080 不得被误认成标准 1080p", standardResolutionIndex(VideoFrameSize.Custom(1920, 1080)))
        assertEquals("854×480 · 30 fps", outputSpecSummary(VideoFrameSize.Custom(854, 480), 30))
        assertEquals("1600×900 · 50 fps", outputSpecSummary(VideoFrameSize.Custom(1600, 900), 50))
    }

    @Test
    fun aspectRatioConfirmationOnlyAppliesWhenProportionActuallyChanges() {
        assertFalse(requiresAspectRatioConfirmation(VideoSize.LANDSCAPE_MEDIUM, VideoSize.LANDSCAPE_LARGE))
        assertFalse(requiresAspectRatioConfirmation(VideoFrameSize.Custom(854, 480), VideoSize.LANDSCAPE_MEDIUM))
        assertFalse(requiresAspectRatioConfirmation(VideoFrameSize.Custom(1600, 900), VideoSize.LANDSCAPE_LARGE))
        assertFalse(requiresAspectRatioConfirmation(VideoSize.MEDIUM, VideoSize.LARGE))
        assertTrue(requiresAspectRatioConfirmation(VideoSize.MEDIUM, VideoSize.LANDSCAPE_MEDIUM))
        assertTrue(requiresAspectRatioConfirmation(VideoSize.MEDIUM, VideoSize.LANDSCAPE_LARGE))
        assertTrue(requiresAspectRatioConfirmation(VideoSize.PORTRAIT_LARGE, VideoSize.LANDSCAPE_LARGE))
        assertTrue(requiresAspectRatioConfirmation(VideoFrameSize.Custom(1600, 1200), VideoSize.LANDSCAPE_LARGE))
        assertFalse(requiresAspectRatioConfirmation(VideoSize.MEDIUM, VideoSize.MEDIUM))
    }

    @Test
    fun frameRateGateDisables24And25UnlessCurrentSpecIsVerifiedAndAllowed() {
        val unverified = capability()
        val defaultState = editorState(unverified)
        assertFalse(outputFrameRateOptionEnabled(defaultState, 24))
        assertFalse(outputFrameRateOptionEnabled(defaultState, 25))
        assertTrue(outputFrameRateOptionEnabled(defaultState, 30))
        assertTrue(outputFrameRateOptionEnabled(defaultState, 50))
        assertTrue(outputFrameRateOptionEnabled(defaultState, 60))
        assertFalse(outputFrameRateOptionEnabled(defaultState, 29))

        val loading = editorState(capability(loading = true, state = null, policy = null))
        assertFalse(outputFrameRateOptionEnabled(loading, 24))

        val queryFailed = editorState(
            capability(
                state = CapabilityState.QueryFailed,
                declaration = CapabilityQueryResult.QueryFailed,
                policy = ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
            ),
        )
        assertFalse(outputFrameRateOptionEnabled(queryFailed, 24))

        val verified24 = editorState(
            capability(
                spec = OutputSpec(1280, 720, 24),
                state = CapabilityState.Available,
                verifiedMatch = VerifiedMatchResult.Matched(fixtureRecord(OutputSpec(1280, 720, 24))),
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
            ),
            frameRateFps = 24,
        )
        assertTrue(outputFrameRateOptionEnabled(verified24, 24))
        assertFalse("未验证的 25 FPS 不可因 24 FPS 已验证而开放", outputFrameRateOptionEnabled(verified24, 25))
        assertTrue(outputFrameRateOptionEnabled(verified24, 30))

        val verified25 = editorState(
            capability(
                spec = OutputSpec(1280, 720, 25),
                state = CapabilityState.Available,
                verifiedMatch = VerifiedMatchResult.Matched(fixtureRecord(OutputSpec(1280, 720, 25))),
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
            ),
            frameRateFps = 25,
        )
        assertFalse(outputFrameRateOptionEnabled(verified25, 24))
        assertTrue(outputFrameRateOptionEnabled(verified25, 25))

        val pending24 = editorState(
            capability(
                spec = OutputSpec(1280, 720, 24),
                state = CapabilityState.QueryFailed,
                declaration = CapabilityQueryResult.QueryFailed,
                verifiedMatch = VerifiedMatchResult.Matched(fixtureRecord(OutputSpec(1280, 720, 24))),
                policy = ExportPolicyResolution.PendingDecision("query-failed-matched", "pending"),
            ),
            frameRateFps = 24,
        )
        assertFalse(outputFrameRateOptionEnabled(pending24, 24))

        val staleVerified = editorState(
            capability(
                spec = OutputSpec(1280, 720, 24),
                state = CapabilityState.Available,
                verifiedMatch = VerifiedMatchResult.Matched(fixtureRecord(OutputSpec(1280, 720, 24))),
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
                requestSpec = OutputSpec(1920, 1080, 24),
            ),
            frameRateFps = 24,
        )
        assertFalse("旧请求能力结果不得开放 24 FPS", outputFrameRateOptionEnabled(staleVerified, 24))
    }

    @Test
    fun capabilityStateLabelsCoverFiveStatesAndLifecycleWithoutCollapsingIntoPolicy() {
        fun labelFor(
            state: CapabilityState?,
            declaration: CapabilityQueryResult = CapabilityQueryResult.NotQueried,
            policy: ExportPolicyResolution? = ExportPolicyResolution.Resolved(ExportPolicy.Block),
            loading: Boolean = false,
            error: String? = null,
            requestSpec: OutputSpec? = OutputSpec(1280, 720, 30),
        ) = outputCapabilityStateLabelOf(
            editorState(
                capability(
                    state = state,
                    declaration = declaration,
                    policy = policy,
                    loading = loading,
                    error = error,
                    requestSpec = requestSpec,
                ),
            ),
        )

        assertEquals(R.string.output_capability_state_available, labelFor(CapabilityState.Available))
        assertEquals(R.string.output_capability_state_unverified, labelFor(CapabilityState.Unverified))
        assertEquals(R.string.output_capability_state_unsupported, labelFor(CapabilityState.Unsupported))
        assertEquals(R.string.output_capability_state_not_queried, labelFor(CapabilityState.NotQueried))
        assertEquals(R.string.output_capability_state_query_failed, labelFor(CapabilityState.QueryFailed))
        assertEquals(R.string.output_capability_state_loading, labelFor(CapabilityState.Available, loading = true))
        assertEquals(R.string.output_capability_state_error, labelFor(CapabilityState.Available, error = "boom"))
        assertEquals(R.string.output_capability_state_loading, labelFor(CapabilityState.Available, requestSpec = null))
        assertEquals(
            R.string.output_capability_state_pending_decision,
            labelFor(null, policy = ExportPolicyResolution.PendingDecision("id", "reason")),
        )
        assertEquals(
            R.string.output_capability_state_loading,
            labelFor(null, policy = ExportPolicyResolution.Resolved(ExportPolicy.ResolveThenDecide)),
        )
    }

    @Test
    fun capabilityNoticeIsBoundToCurrentSpecAndPreservesFiveStateSemantics() {
        val verified = EditorCapabilityState(
            projectId = "project",
            request = EditorCapabilityRequest("project", 1L, OutputSpec(1280, 720, 30), ExportMode.PureDanmu),
            spec = OutputSpec(1280, 720, 30),
            environment = EnvironmentResolution.Ready(fingerprint),
            declaration = CapabilityQueryResult.Supported(emptyList()),
            verifiedMatch = VerifiedMatchResult.Matched(fixtureRecord(OutputSpec(1280, 720, 30))),
            capabilityState = CapabilityState.Available,
            policy = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
        )
        val verifiedState = editorState(verified)
        assertEquals(R.string.capability_status_verified_available, outputCapabilityNoticeOf(verifiedState).text)

        // 请求规格与当前项目规格不一致时，旧 VERIFIED 结果不得继续展示为已验证。
        val staleState = editorState(verified, size = VideoSize.LANDSCAPE_LARGE)
        assertEquals(R.string.capability_status_checking, outputCapabilityNoticeOf(staleState).text)
        assertEquals(R.string.output_capability_state_loading, outputCapabilityStateLabelOf(staleState))

        assertEquals(
            R.string.capability_status_unverified_block,
            outputCapabilityNoticeOf(editorState(capability())).text,
        )
        assertEquals(
            R.string.capability_status_unverified_warning,
            outputCapabilityNoticeOf(
                editorState(capability(policy = ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning))),
            ).text,
        )
        assertEquals(
            R.string.capability_status_query_failed_warning,
            outputCapabilityNoticeOf(
                editorState(
                    capability(
                        state = CapabilityState.QueryFailed,
                        declaration = CapabilityQueryResult.QueryFailed,
                        policy = ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
                    ),
                ),
            ).text,
        )
        assertEquals(
            R.string.capability_status_unsupported,
            outputCapabilityNoticeOf(
                editorState(
                    capability(
                        state = CapabilityState.Unsupported,
                        declaration = CapabilityQueryResult.Unsupported,
                    ),
                ),
            ).text,
        )
        assertEquals(
            R.string.capability_status_pending_decision,
            outputCapabilityNoticeOf(
                editorState(
                    capability(
                        state = null,
                        policy = ExportPolicyResolution.PendingDecision("id", "reason"),
                    ),
                ),
            ).text,
        )
    }

    private fun fixtureRecord(spec: OutputSpec) = com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord(
        device = com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity("HUAWEI", "NOH-AN00", 31),
        environment = fingerprint,
        encoder = com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity("c", true),
        spec = spec,
        mode = ExportMode.PureDanmu,
        evidenceRef = "fixture",
        verifiedAtUtc = "2026-12-15T00:00:00Z",
    )
}
