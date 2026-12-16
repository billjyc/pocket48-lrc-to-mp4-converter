package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityState
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** UI 状态展示映射：不新增领域判断，只翻译策略与能力状态。 */
class CapabilityPresentationTest {

    private val spec = OutputSpec(1280, 720, 30)

    @Test
    fun supportedWithoutVerifiedMatchIsNeverPresentedAsVerified() {
        val state = EditorCapabilityState(
            spec = spec,
            environment = EnvironmentResolution.Ready(
                com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint(
                    "fingerprint", emptyList(), "1.11.1", 1,
                ),
            ),
            declaration = CapabilityQueryResult.Supported(emptyList()),
            verifiedMatch = VerifiedMatchResult.NotMatched,
            capabilityState = CapabilityState.Unverified,
            policy = ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
        )

        val notice = capabilityNoticeOf(state)
        assertEquals(R.string.capability_status_unverified_warning, notice?.text)
        assertNotEquals(R.string.capability_status_verified_available, notice?.text)
    }

    @Test
    fun verifiedMatchAvailableAllowIsPresentedAsVerified() {
        val state = EditorCapabilityState(
            spec = spec,
            declaration = CapabilityQueryResult.Supported(emptyList()),
            verifiedMatch = VerifiedMatchResult.Matched(
                com.pockt48.lrc_to_cc_video.domain.model.VerifiedOutputRecord(
                    device = com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity("HUAWEI", "NOH-AN00", 31),
                    environment = com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint(
                        "fingerprint", emptyList(), "1.11.1", 1,
                    ),
                    encoder = com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity("c", true),
                    spec = spec,
                    mode = com.pockt48.lrc_to_cc_video.domain.model.ExportMode.PureDanmu,
                    evidenceRef = "e",
                    verifiedAtUtc = "2026-12-15T00:00:00Z",
                ),
            ),
            capabilityState = CapabilityState.Available,
            policy = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
        )

        assertEquals(R.string.capability_status_verified_available, capabilityNoticeOf(state)?.text)
        assertTrue(editorCapabilityPermitsExport(state))
    }

    @Test
    fun queryFailedIsNeverPresentedAsUnsupported() {
        val state = EditorCapabilityState(
            spec = spec,
            declaration = CapabilityQueryResult.QueryFailed,
            capabilityState = CapabilityState.QueryFailed,
            policy = ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
        )

        val notice = capabilityNoticeOf(state)
        assertEquals(R.string.capability_status_query_failed_warning, notice?.text)
        assertNotEquals(R.string.capability_status_unsupported, notice?.text)
        assertTrue(editorCapabilityPermitsExport(state))
    }

    @Test
    fun emptyRegistryStandardBlockIsUnverifiedNotUnsupported() {
        val state = EditorCapabilityState(
            spec = spec,
            environment = EnvironmentResolution.Ready(
                com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint(
                    "fingerprint", emptyList(), "1.11.1", 1,
                ),
            ),
            declaration = CapabilityQueryResult.Supported(emptyList()),
            verifiedMatch = VerifiedMatchResult.NotMatched,
            capabilityState = CapabilityState.Unverified,
            policy = ExportPolicyResolution.Resolved(ExportPolicy.Block),
        )

        val notice = capabilityNoticeOf(state)
        assertEquals(R.string.capability_status_unverified_block, notice?.text)
        assertNotEquals(R.string.capability_status_unsupported, notice?.text)
        assertFalse(editorCapabilityPermitsExport(state))
    }

    @Test
    fun unsupportedDeclarationShowsUnsupportedAndBlocks() {
        val state = EditorCapabilityState(
            spec = spec,
            declaration = CapabilityQueryResult.Unsupported,
            capabilityState = CapabilityState.Unsupported,
            policy = ExportPolicyResolution.Resolved(ExportPolicy.Block),
        )

        assertEquals(R.string.capability_status_unsupported, capabilityNoticeOf(state)?.text)
        assertFalse(editorCapabilityPermitsExport(state))
    }

    @Test
    fun incompleteEnvironmentBlockAndFpsGateHaveDistinctNotices() {
        val incomplete = EditorCapabilityState(
            spec = spec,
            environment = EnvironmentResolution.Incomplete,
            declaration = CapabilityQueryResult.NotQueried,
            capabilityState = CapabilityState.NotQueried,
            policy = ExportPolicyResolution.Resolved(ExportPolicy.Block),
        )
        assertEquals(R.string.capability_status_environment_incomplete, capabilityNoticeOf(incomplete)?.text)
        assertNotEquals(R.string.capability_status_unsupported, capabilityNoticeOf(incomplete)?.text)

        val fpsGate = EditorCapabilityState(
            spec = spec.copy(fps = 24),
            environment = EnvironmentResolution.Ready(
                com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint(
                    "fingerprint", emptyList(), "1.11.1", 1,
                ),
            ),
            declaration = CapabilityQueryResult.Supported(emptyList()),
            verifiedMatch = VerifiedMatchResult.NotMatched,
            policy = ExportPolicyResolution.Resolved(ExportPolicy.Block),
        )
        assertEquals(R.string.capability_status_fps_gate, capabilityNoticeOf(fpsGate)?.text)
        assertNotEquals(R.string.capability_status_unsupported, capabilityNoticeOf(fpsGate)?.text)
    }

    @Test
    fun pendingDecisionAndResolveThenDecideAreNotExecutable() {
        val pending = EditorCapabilityState(
            spec = spec,
            policy = ExportPolicyResolution.PendingDecision("ambiguous-encoder-match", "reason"),
        )
        assertEquals(R.string.capability_status_pending_decision, capabilityNoticeOf(pending)?.text)
        assertFalse(editorCapabilityPermitsExport(pending))

        val resolveThenDecide = EditorCapabilityState(
            spec = spec,
            policy = ExportPolicyResolution.Resolved(ExportPolicy.ResolveThenDecide),
        )
        assertEquals(R.string.capability_status_resolve_then_decide, capabilityNoticeOf(resolveThenDecide)?.text)
        assertFalse(editorCapabilityPermitsExport(resolveThenDecide))
    }

    @Test
    fun loadingAndErrorStatesDisableExport() {
        val loading = EditorCapabilityState(spec = spec, loading = true)
        assertEquals(R.string.capability_status_checking, capabilityNoticeOf(loading)?.text)
        assertFalse(editorCapabilityPermitsExport(loading))

        val error = EditorCapabilityState(spec = spec, error = "无法读取设备能力信息")
        assertEquals(R.string.capability_status_environment_error, capabilityNoticeOf(error)?.text)
        assertFalse(editorCapabilityPermitsExport(error))
    }

    @Test
    fun allowWithWarningPermitsExport() {
        val warning = EditorCapabilityState(
            spec = spec,
            policy = ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
        )
        assertTrue(editorCapabilityPermitsExport(warning))
    }

    @Test
    fun unresolvedWithoutValidPolicyDoesNotPermitExport() {
        val unresolved = EditorCapabilityState(spec = spec)
        assertEquals(null, capabilityNoticeOf(unresolved))
        assertFalse(editorCapabilityPermitsExport(unresolved))
        assertFalse(editorCapabilityPermitsExport(EditorCapabilityState()))
    }
}
