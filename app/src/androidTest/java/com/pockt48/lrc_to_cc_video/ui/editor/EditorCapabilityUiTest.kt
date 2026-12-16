package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityState
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Rule
import org.junit.Test

/** B-02-B UI 接线：能力/策略状态展示与顶栏导出按钮状态；不改变既有视觉结构。 */
class EditorCapabilityUiTest {

    @get:Rule
    val compose = createComposeRule()

    private fun workspaceState(size: VideoSize, capability: EditorCapabilityState): EditorUiState {
        val timeline = listOf(Comment(1_000, "甲", "演示"))
        return EditorUiState(
            ready = true,
            projectId = "ui-test-project",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(size = size, durationMs = 10_000),
            exportRange = ExportRange(startUs = 1_000_000L, endUs = 8_000_000L),
            capability = capability,
        )
    }

    private fun show(editor: MutableState<EditorUiState>) {
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                EditorWorkspaceScreen(
                    state = editor.value,
                    createPreview = { _, _ ->
                        PreviewPainter {
                            object : PreviewFrame {
                                override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
                            }
                        }
                    },
                    playback = playback,
                    onEvent = {},
                    onBack = {},
                    onTemplate = {},
                    onLibrary = {},
                    loadImage = { _, _ -> error("Unexpected image request") },
                    loadVideoThumbnail = { _, _ -> null },
                    outputChoices = WorkspaceOutput(
                        null,
                        editor.value.style.size,
                        emptyList(),
                        setOf(editor.value.style.size),
                    ),
                    onOutputRequest = {},
                    onGenerate = {},
                    onFullscreen = {},
                )
            }
        }
    }

    private fun capability(
        spec: OutputSpec,
        declaration: CapabilityQueryResult,
        verifiedMatch: VerifiedMatchResult,
        capabilityState: CapabilityState,
        policy: ExportPolicyResolution,
    ) = EditorCapabilityState(
        projectId = "ui-test-project",
        request = EditorCapabilityRequest("ui-test-project", 1L, spec, ExportMode.PureDanmu),
        spec = spec,
        environment = EnvironmentResolution.Ready(
            DeviceEnvironmentFingerprint("fingerprint", emptyList(), "1.11.1", 1),
        ),
        declaration = declaration,
        verifiedMatch = verifiedMatch,
        capabilityState = capabilityState,
        policy = policy,
    )

    @Test
    fun capabilityNoticeAndExportButtonReflectPolicyWithoutMislabeling() {
        val spec = OutputSpec(1280, 720, 30)
        val unverifiedBlock = capability(
            spec = spec,
            declaration = CapabilityQueryResult.Supported(emptyList()),
            verifiedMatch = VerifiedMatchResult.NotMatched,
            capabilityState = CapabilityState.Unverified,
            policy = ExportPolicyResolution.Resolved(ExportPolicy.Block),
        )
        val editor = mutableStateOf(workspaceState(VideoSize.LANDSCAPE_MEDIUM, unverifiedBlock))
        show(editor)

        compose.onNodeWithTag("editor-capability-status").performScrollTo()
            .assertExists()
        compose.onNodeWithText("当前规格尚未通过设备验证。").assertExists()
        compose.onNodeWithText("设备明确不支持当前规格。").assertDoesNotExist()
        compose.onNodeWithTag("editor-top-export").assertIsNotEnabled()

        compose.runOnIdle {
            editor.value = editor.value.copy(
                capability = capability(
                    spec = spec,
                    declaration = CapabilityQueryResult.Supported(emptyList()),
                    verifiedMatch = VerifiedMatchResult.NotMatched,
                    capabilityState = CapabilityState.Unverified,
                    policy = ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
                ),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("当前规格尚未通过设备验证，可尝试导出。").assertExists()
        compose.onNodeWithTag("editor-top-export").assertIsEnabled()

        compose.runOnIdle {
            editor.value = editor.value.copy(
                capability = capability(
                    spec = spec,
                    declaration = CapabilityQueryResult.QueryFailed,
                    verifiedMatch = VerifiedMatchResult.NotMatched,
                    capabilityState = CapabilityState.QueryFailed,
                    policy = ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
                ),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("设备能力查询失败，可尝试导出。").assertExists()
        compose.onNodeWithText("设备明确不支持当前规格。").assertDoesNotExist()
        compose.onNodeWithTag("editor-top-export").assertIsEnabled()

        compose.runOnIdle {
            editor.value = editor.value.copy(
                capability = capability(
                    spec = spec,
                    declaration = CapabilityQueryResult.Unsupported,
                    verifiedMatch = VerifiedMatchResult.NotMatched,
                    capabilityState = CapabilityState.Unsupported,
                    policy = ExportPolicyResolution.Resolved(ExportPolicy.Block),
                ),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("设备明确不支持当前规格。").assertExists()
        compose.onNodeWithTag("editor-top-export").assertIsNotEnabled()
    }

    @Test
    fun outputSpecSwitchUpdatesLabelAndCapabilityNotice() {
        val customSpec = OutputSpec(1280, 480, 30)
        val warning = capability(
            spec = customSpec,
            declaration = CapabilityQueryResult.Supported(emptyList()),
            verifiedMatch = VerifiedMatchResult.NotMatched,
            capabilityState = CapabilityState.Unverified,
            policy = ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
        )
        val editor = mutableStateOf(workspaceState(VideoSize.MEDIUM, warning))
        show(editor)

        compose.onNodeWithText("1280×480").assertExists()
        compose.onNodeWithText("当前规格尚未通过设备验证，可尝试导出。").assertExists()

        val standardSpec = OutputSpec(1920, 1080, 30)
        compose.runOnIdle {
            editor.value = workspaceState(
                VideoSize.LANDSCAPE_LARGE,
                capability(
                    spec = standardSpec,
                    declaration = CapabilityQueryResult.Supported(emptyList()),
                    verifiedMatch = VerifiedMatchResult.NotMatched,
                    capabilityState = CapabilityState.Unverified,
                    policy = ExportPolicyResolution.Resolved(ExportPolicy.Block),
                ),
            )
        }
        compose.waitForIdle()

        compose.onNodeWithText("1080p").assertExists()
        compose.onNodeWithText("当前规格尚未通过设备验证，可尝试导出。").assertDoesNotExist()
        compose.onNodeWithText("当前规格尚未通过设备验证。").assertExists()
        compose.onNodeWithTag("editor-top-export").assertIsNotEnabled()
    }
}
