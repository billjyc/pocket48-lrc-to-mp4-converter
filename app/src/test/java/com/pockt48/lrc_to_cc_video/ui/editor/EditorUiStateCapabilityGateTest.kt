package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 顶栏导出状态与业务门禁一致性：快照匹配、帧率授权边界与警告/等待生命周期。 */
class EditorUiStateCapabilityGateTest {

    private val spec = OutputSpec(1280, 480, 30)

    private fun capability(
        spec: OutputSpec = this.spec,
        mode: ExportMode = ExportMode.PureDanmu,
        policy: ExportPolicyResolution = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
    ) = EditorCapabilityState(
        projectId = "project-1",
        request = EditorCapabilityRequest("project-1", 1L, spec, mode),
        spec = spec,
        policy = policy,
    )

    private fun state(
        capability: EditorCapabilityState = capability(),
        projectId: String = "project-1",
        style: VideoStyle = VideoStyle(size = VideoSize.MEDIUM),
        frameRateFps: Int? = null,
        frameRateInvalidType: Boolean = false,
        mode: ExportMode = ExportMode.PureDanmu,
    ) = EditorUiState(
        projectId = projectId,
        style = style,
        frameRateFps = frameRateFps,
        frameRateInvalidType = frameRateInvalidType,
        exportMode = mode,
        capability = capability,
    )

    @Test
    fun capabilityOnlyPermitsExportWhenRequestMatchesCurrentProjectSpecAndMode() {
        assertTrue(state().capabilityPermitsExport)
        assertFalse(state(projectId = "project-2").capabilityPermitsExport)
        assertFalse(
            state(style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM)).capabilityPermitsExport,
        )
        assertFalse(
            state(
                capability = capability(mode = ExportMode.Composition),
                mode = ExportMode.PureDanmu,
            ).capabilityPermitsExport,
        )
    }

    @Test
    fun capabilityWithoutRequestContextOrWithBlockPolicyDoesNotPermitExport() {
        val noRequest = EditorCapabilityState(
            spec = spec,
            policy = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
        )
        assertFalse(state(capability = noRequest).capabilityPermitsExport)
        assertFalse(
            state(
                capability = capability(policy = ExportPolicyResolution.Resolved(ExportPolicy.Block)),
            ).capabilityPermitsExport,
        )
        assertTrue(
            state(
                capability = capability(
                    policy = ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
                ),
            ).capabilityPermitsExport,
        )
    }

    @Test
    fun illegalStoredFrameRateNeverAuthorizesExportEvenWithAllowPolicy() {
        assertFalse(state(frameRateFps = 29).capabilityPermitsExport)
        assertFalse(state(frameRateFps = 0).capabilityPermitsExport)
        assertFalse(state(frameRateFps = -1).capabilityPermitsExport)
        assertFalse(state(frameRateFps = null, frameRateInvalidType = true).capabilityPermitsExport)
        assertTrue(state(frameRateFps = null).capabilityPermitsExport)
        assertTrue(state(frameRateFps = 30).capabilityPermitsExport)
    }

    @Test
    fun pendingWarningAndPermissionStatesCountAsExportInProgress() {
        assertTrue(EditorUiState(pendingExportWarning = true).exportInProgress)
        assertTrue(EditorUiState(awaitingPermission = true).exportInProgress)
        assertTrue(EditorUiState(submitting = true).exportInProgress)
    }
}
