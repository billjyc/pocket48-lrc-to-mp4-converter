package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityState
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VerifiedMatchResult
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * UX-03-03-B-03 UI 状态与交互测试：独立夹具覆盖五态、Loading/Pending、24/25 FPS 可选、
 * 比例二次确认、取消/关闭零副作用、规格精确匹配及 UI 与能力状态绑定。
 */
class OutputSpecOverlayTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<EditorUiEvent>()

    private fun applyEvent(editor: MutableState<EditorUiState>, event: EditorUiEvent) {
        events += event
        val old = editor.value
        when (event) {
            is EditorUiEvent.StyleChanged -> {
                val updated = old.copy(style = event.value)
                editor.value = updated.withLoadingCapabilityFor(updated.outputSpec)
            }
            is EditorUiEvent.FrameRateChanged -> {
                val updated = old.copy(frameRateFps = event.frameRateFps)
                editor.value = updated.withLoadingCapabilityFor(updated.outputSpec)
            }
            is EditorUiEvent.ExportModeChanged -> {
                val updated = old.copy(exportMode = event.mode)
                editor.value = updated.withLoadingCapabilityFor(updated.outputSpec)
            }
            else -> Unit
        }
    }

    private fun EditorUiState.withLoadingCapabilityFor(spec: OutputSpec) = copy(
        capability = EditorCapabilityState(
            projectId = projectId,
            request = capability.request?.copy(spec = spec, mode = effectiveExportMode),
            spec = spec,
            loading = true,
        ),
    )

    private fun showWorkspace(
        editor: MutableState<EditorUiState>,
        playback: EditorPlayback = EditorPlayback(mutableLongStateOf(1_700_000L)),
        onGenerate: () -> Unit = {},
        width: Dp? = null,
        fontScale: Float = 1f,
        darkTheme: Boolean = true,
    ) {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = darkTheme) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    Box(
                        if (width != null) Modifier.requiredWidth(width).fillMaxHeight()
                        else Modifier.fillMaxSize(),
                    ) {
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
                            onEvent = { applyEvent(editor, it) },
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
                            onGenerate = onGenerate,
                            onFullscreen = {},
                        )
                    }
                }
            }
        }
    }

    private fun openOverlay() {
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("output-spec-overlay").assertExists()
    }

    @Test
    fun topSpecEntryOpensAndClosesOverlayWithoutProjectSideEffects() {
        val initial = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM,
            frameRateFps = 30,
        )
        val editor = mutableStateOf(initial)
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(editor, playback)
        val beforeStyle = editor.value.style

        compose.runOnIdle { playback.toggle(editor.value.durationUs) }
        assertTrue(playback.playing)

        openOverlay()
        compose.onNodeWithTag("output-spec-summary-value").assertTextEquals("1280×720 · 30 fps")
        compose.runOnIdle {
            assertTrue(playback.playing)
            assertEquals(1_700_000L, playback.timeUs())
            assertEquals(beforeStyle, editor.value.style)
            assertTrue(events.isEmpty())
        }

        // 遮罩外部点击只关闭浮层，不穿透触发编辑。
        compose.onNodeWithTag("output-spec-scrim").performTouchInput {
            click(Offset(8f, height - 8f))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("output-spec-overlay").assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(playback.playing)
            assertEquals(1_700_000L, playback.timeUs())
            assertEquals(beforeStyle, editor.value.style)
        }

        // 再次点击顶栏入口收起。
        openOverlay()
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("output-spec-overlay").assertDoesNotExist()

        // 系统返回关闭浮层。
        openOverlay()
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithTag("output-spec-overlay").assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(playback.playing)
            assertEquals(1_700_000L, playback.timeUs())
            assertEquals(beforeStyle, editor.value.style)
            assertTrue(events.isEmpty())
        }
    }

    @Test
    fun aspectChangeRequiresConfirmationAndCancelLeavesConfigurationUntouched() {
        val initial = OutputSpecOverlayFixtures.state(
            size = VideoSize.MEDIUM, // 1280×480, 8:3
            frameRateFps = 30,
        )
        val editor = mutableStateOf(initial)
        showWorkspace(editor)
        openOverlay()
        compose.onNodeWithTag("output-spec-summary-value").assertTextEquals("1280×480 · 30 fps")

        // 8:3 → 16:9 需要警示与二次确认，确认前不产生事件或配置变化。
        compose.onNodeWithTag("output-resolution-720p").performScrollTo().performClick()
        compose.onNodeWithTag("output-aspect-dialog").assertExists()
        compose.onNodeWithText("更改画面比例？").assertExists()
        compose.runOnIdle {
            assertTrue(events.isEmpty())
            assertEquals(VideoSize.MEDIUM, editor.value.style.size)
            assertEquals(30, editor.value.effectiveFrameRateFps)
        }

        // 取消完全不变，浮层保持打开。
        compose.onNodeWithTag("output-aspect-cancel").performClick()
        compose.onNodeWithTag("output-aspect-dialog").assertDoesNotExist()
        compose.onNodeWithTag("output-spec-overlay").assertExists()
        compose.onNodeWithTag("output-spec-summary-value").assertTextEquals("1280×480 · 30 fps")
        compose.runOnIdle {
            assertTrue(events.isEmpty())
            assertEquals(initial.style, editor.value.style)
        }

        // 确认后才提交一次尺寸修改。
        compose.onNodeWithTag("output-resolution-720p").performClick()
        compose.onNodeWithTag("output-aspect-confirm").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("output-spec-summary-value").assertTextEquals("1280×720 · 30 fps")
        compose.runOnIdle {
            assertEquals(1, events.size)
            val change = events.single() as EditorUiEvent.StyleChanged
            assertEquals(VideoSize.LANDSCAPE_MEDIUM, change.value.size)
            assertEquals(VideoSize.LANDSCAPE_MEDIUM, editor.value.style.size)
        }

        // 同为 16:9 的 1080p / 480p 不触发二次确认，并精确映射到 1920×1080 与 Custom(854,480)。
        compose.onNodeWithTag("output-resolution-1080p").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("output-spec-summary-value").assertTextEquals("1920×1080 · 30 fps")
        compose.onNodeWithTag("output-resolution-480p").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("output-spec-summary-value").assertTextEquals("854×480 · 30 fps")
        compose.runOnIdle {
            assertEquals(3, events.size)
            assertEquals(
                VideoFrameSize.Custom(854, 480),
                (events.last() as EditorUiEvent.StyleChanged).value.size,
            )
            assertEquals(VideoFrameSize.Custom(854, 480), editor.value.style.size)
            assertEquals(OutputSpec(854, 480, 30), editor.value.outputSpec)
        }
        compose.onNodeWithTag("output-spec-overlay").assertExists()
        compose.onNodeWithTag("editor-output-spec").assertTextEquals("480p")
    }

    @Test
    fun exportModeAndKeepAudioRemainAvailableInOverlay() {
        val initial = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM,
            frameRateFps = 30,
            mode = ExportMode.Composition,
            video = OutputSpecOverlayFixtures.availableVideo(hasAudio = true),
        )
        val editor = mutableStateOf(initial)
        showWorkspace(editor)
        openOverlay()

        compose.onNodeWithText("完整合成").assertExists()
        compose.onNodeWithText("纯弹幕").assertExists()
        compose.onNodeWithText("保留原声").assertExists()

        compose.onNodeWithText("纯弹幕").performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(ExportMode.PureDanmu, editor.value.effectiveExportMode)
            assertEquals(1, events.size)
            assertEquals(
                ExportMode.PureDanmu,
                (events.single() as EditorUiEvent.ExportModeChanged).mode,
            )
        }
        compose.onNodeWithText("完整合成").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("保留原声").performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(ExportMode.Composition, editor.value.effectiveExportMode)
            assertTrue((events.last() as EditorUiEvent.StyleChanged).value.videoKeepAudio.not())
            assertEquals(false, editor.value.style.videoKeepAudio)
        }
    }

    @Test
    fun fpsSelectionUpdatesExactProjectFrameRateAndAllows24And25() {
        val initial = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM,
            frameRateFps = 30,
        )
        val editor = mutableStateOf(initial)
        showWorkspace(editor)
        openOverlay()

        compose.onNodeWithTag("output-fps-24").assertIsEnabled()
        compose.onNodeWithTag("output-fps-25").assertIsEnabled()
        compose.onNodeWithTag("output-fps-30").assertIsEnabled().assertIsSelected()
        compose.onNodeWithTag("output-fps-gate-reason").assertDoesNotExist()

        compose.onNodeWithTag("output-fps-50").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("output-spec-summary-value").assertTextEquals("1280×720 · 50 fps")
        compose.runOnIdle {
            assertEquals(1, events.size)
            val change = events.single() as EditorUiEvent.FrameRateChanged
            assertEquals(50, change.frameRateFps)
            assertEquals(50, editor.value.frameRateFps)
            assertEquals(50, editor.value.effectiveFrameRateFps)
            assertEquals(OutputSpec(1280, 720, 50), editor.value.outputSpec)
        }
        compose.onNodeWithTag("output-capability-notice").assertDoesNotExist()
        compose.onNodeWithTag("output-fps-24").assertIsEnabled()
        compose.onNodeWithTag("output-fps-25").assertIsEnabled()
    }

    @Test
    fun projectSwitchResetsOverlayTransientStateAndReadsNewProjectFps() {
        val first = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM,
            frameRateFps = 30,
        )
        val editor = mutableStateOf(first)
        showWorkspace(editor)
        openOverlay()
        compose.onNodeWithText("高级设置").performClick()
        compose.onNodeWithTag("output-custom-width").assertExists()

        // 模拟项目切换：浮层临时展开态与输入必须重置，并读取新项目实际 FPS。
        compose.runOnIdle {
            editor.value = OutputSpecOverlayFixtures.state(
                size = VideoSize.LANDSCAPE_MEDIUM,
                frameRateFps = 60,
            ).copy(projectId = "another-project")
        }
        compose.waitForIdle()

        compose.onNodeWithTag("output-custom-width").assertDoesNotExist()
        compose.onNodeWithTag("output-spec-summary-value").assertTextEquals("1280×720 · 60 fps")
        compose.onNodeWithTag("output-fps-60").assertIsEnabled().assertIsSelected()
        compose.onNodeWithTag("output-fps-30").assertIsNotSelected()
    }

    @Test
    fun verified24FpsDoesNotRestrictOtherOptions() {
        val spec = OutputSpec(1280, 720, 24)
        val initial = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM,
            frameRateFps = 24,
            capability = OutputSpecOverlayFixtures.capability(
                spec = spec,
                state = CapabilityState.Available,
                declaration = CapabilityQueryResult.Supported(listOf(OutputSpecOverlayFixtures.encoder)),
                verifiedMatch = OutputSpecOverlayFixtures.verifiedMatch(spec),
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
            ),
        )
        val editor = mutableStateOf(initial)
        showWorkspace(editor)
        openOverlay()

        compose.onNodeWithTag("output-capability-state").assertDoesNotExist()
        compose.onNodeWithTag("output-capability-notice").assertDoesNotExist()
        compose.onNodeWithTag("output-spec-summary-value").assertTextEquals("1280×720 · 24 fps")
        compose.onNodeWithTag("output-fps-24").assertIsEnabled().assertIsSelected()
        compose.onNodeWithTag("output-fps-25").assertIsEnabled()
        compose.onNodeWithTag("workspace.export").assertIsEnabled()
    }

    @Test
    fun diagnosticStatesNeverDisplayDeviceGates() {
        val spec = OutputSpec(1280, 720, 30)
        val supported = CapabilityQueryResult.Supported(listOf(OutputSpecOverlayFixtures.encoder))
        val editor = mutableStateOf(OutputSpecOverlayFixtures.state(size = VideoSize.LANDSCAPE_MEDIUM, frameRateFps = 30))
        showWorkspace(editor)
        openOverlay()

        fun setCapability(capability: EditorCapabilityState) {
            compose.runOnIdle {
                editor.value = editor.value.copy(capability = capability)
            }
            compose.waitForIdle()
        }

        setCapability(
            OutputSpecOverlayFixtures.capability(
                spec = spec,
                state = CapabilityState.Available,
                declaration = supported,
                verifiedMatch = OutputSpecOverlayFixtures.verifiedMatch(spec),
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
            ),
        )
        compose.onNodeWithTag("output-capability-state").assertDoesNotExist()
        compose.onNodeWithTag("output-capability-notice").assertDoesNotExist()

        setCapability(
            OutputSpecOverlayFixtures.capability(
                spec = spec,
                state = CapabilityState.Unverified,
                declaration = supported,
                verifiedMatch = VerifiedMatchResult.NotMatched,
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Block),
            ),
        )
        compose.onNodeWithTag("output-capability-state").assertDoesNotExist()
        compose.onNodeWithTag("output-capability-notice").assertDoesNotExist()

        setCapability(
            OutputSpecOverlayFixtures.capability(
                spec = spec,
                state = CapabilityState.Unsupported,
                declaration = CapabilityQueryResult.Unsupported,
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Block),
            ),
        )
        compose.onNodeWithTag("output-capability-state").assertDoesNotExist()
        compose.onNodeWithTag("output-capability-notice").assertDoesNotExist()

        setCapability(
            OutputSpecOverlayFixtures.capability(
                spec = spec,
                state = CapabilityState.NotQueried,
                declaration = CapabilityQueryResult.NotQueried,
                policy = ExportPolicyResolution.Resolved(ExportPolicy.ResolveThenDecide),
            ),
        )
        compose.onNodeWithTag("output-capability-state").assertDoesNotExist()
        compose.onNodeWithTag("output-capability-notice").assertDoesNotExist()
        compose.onNodeWithTag("output-capability-progress").assertDoesNotExist()

        setCapability(
            OutputSpecOverlayFixtures.capability(
                spec = spec,
                state = CapabilityState.QueryFailed,
                declaration = CapabilityQueryResult.QueryFailed,
                verifiedMatch = VerifiedMatchResult.NotMatched,
                policy = ExportPolicyResolution.Resolved(ExportPolicy.AllowWithWarning),
            ),
        )
        compose.onNodeWithTag("output-capability-state").assertDoesNotExist()
        compose.onNodeWithTag("output-capability-notice").assertDoesNotExist()

        setCapability(
            OutputSpecOverlayFixtures.capability(
                spec = spec,
                state = null,
                declaration = CapabilityQueryResult.NotQueried,
                policy = null,
                loading = true,
            ),
        )
        compose.onNodeWithTag("output-capability-state").assertDoesNotExist()
        compose.onNodeWithTag("output-capability-notice").assertDoesNotExist()
        compose.onNodeWithTag("output-capability-progress").assertDoesNotExist()

        setCapability(
            OutputSpecOverlayFixtures.capability(
                spec = spec,
                state = null,
                declaration = CapabilityQueryResult.QueryFailed,
                policy = ExportPolicyResolution.PendingDecision("ambiguous-encoder-match", "pending"),
            ),
        )
        compose.onNodeWithTag("output-capability-state").assertDoesNotExist()
        compose.onNodeWithTag("output-capability-notice").assertDoesNotExist()

        // 旧诊断结果不影响当前规格的导出。
        setCapability(
            OutputSpecOverlayFixtures.capability(
                spec = spec,
                state = CapabilityState.Available,
                declaration = supported,
                verifiedMatch = OutputSpecOverlayFixtures.verifiedMatch(spec),
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
                requestSpec = OutputSpec(1920, 1080, 30),
            ),
        )
        compose.onNodeWithTag("output-capability-state").assertDoesNotExist()
        compose.onNodeWithTag("output-capability-notice").assertDoesNotExist()
        compose.onNodeWithTag("workspace.export").assertIsEnabled()
    }

    @Test
    fun customDimensionsRequireAspectConfirmationAndCancelHasNoSideEffects() {
        val initial = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM,
            frameRateFps = 30,
        )
        val editor = mutableStateOf(initial)
        showWorkspace(editor)
        openOverlay()

        compose.onNodeWithText("高级设置").performScrollTo().performClick()
        compose.onNodeWithTag("output-custom-width").performScrollTo().performTextReplacement("1600")
        compose.onNodeWithTag("output-custom-height").performScrollTo().performTextReplacement("1200")
        compose.onNodeWithTag("output-custom-apply").performScrollTo().performClick()
        compose.onNodeWithTag("output-aspect-dialog").assertExists()
        compose.runOnIdle {
            assertTrue(events.isEmpty())
            assertEquals(initial.style, editor.value.style)
        }
        compose.onNodeWithTag("output-aspect-cancel").performClick()
        compose.onNodeWithTag("output-aspect-dialog").assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(events.isEmpty())
            assertEquals(initial.style, editor.value.style)
        }

        compose.onNodeWithTag("output-custom-apply").performScrollTo().performClick()
        compose.onNodeWithTag("output-aspect-confirm").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("output-spec-summary-value").assertTextEquals("1600×1200 · 30 fps")
        compose.runOnIdle {
            assertEquals(1, events.size)
            assertEquals(
                VideoFrameSize.Custom(1600, 1200),
                (events.single() as EditorUiEvent.StyleChanged).value.size,
            )
            assertEquals(VideoFrameSize.Custom(1600, 1200), editor.value.style.size)
        }
    }

    @Test
    fun fpsSliderIgnoresDisabledSlotsAndCommitsEnabledReleaseOnce() {
        val committed = mutableListOf<Int>()
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                DiscreteSpecSlider(
                    labels = listOf("24", "25", "30", "50", "60"),
                    selectedIndex = 4,
                    enabledAt = { it >= 2 },
                    description = "测试帧率滑条",
                    tagPrefix = "test-fps",
                    onCommit = { committed += it },
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithTag("test-fps-slider").performTouchInput {
            // 5 档等宽槽位：24=0.1w、25=0.3w、30=0.5w、50=0.7w、60=0.9w。
            click(Offset(width * 0.1f, center.y))
            click(Offset(width * 0.3f, center.y))
        }
        compose.waitForIdle()
        assertTrue("点击 24/25 禁用轨位不得提交帧率：$committed", committed.isEmpty())

        compose.onNodeWithTag("test-fps-slider").performTouchInput {
            click(Offset(width * 0.5f, center.y))
        }
        compose.waitForIdle()
        assertEquals(listOf(2), committed)
    }

    @Test
    fun fpsSliderDragCancelAndVerticalPreemptionDoNotCommit() {
        val committed = mutableListOf<Int>()
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                DiscreteSpecSlider(
                    labels = listOf("24", "25", "30", "50", "60"),
                    selectedIndex = 4,
                    enabledAt = { it >= 2 },
                    description = "测试帧率滑条",
                    tagPrefix = "test-fps",
                    onCommit = { committed += it },
                )
            }
        }
        compose.waitForIdle()

        // 从 60 拖到禁用档 25 后松手：不提交。
        compose.onNodeWithTag("test-fps-slider").performTouchInput {
            down(Offset(width * 0.9f, center.y))
            moveTo(Offset(width * 0.3f, center.y))
            up()
        }
        compose.waitForIdle()
        assertTrue("松手在禁用档不得提交：$committed", committed.isEmpty())

        // 手势被取消：不提交。
        compose.onNodeWithTag("test-fps-slider").performTouchInput {
            down(Offset(width * 0.9f, center.y))
            moveTo(Offset(width * 0.7f, center.y))
            cancel()
        }
        compose.waitForIdle()
        assertTrue("取消手势不得提交：$committed", committed.isEmpty())

        // 垂直滚动抢占：即便起点在可用档也不提交。
        compose.onNodeWithTag("test-fps-slider").performTouchInput {
            down(Offset(width * 0.9f, center.y))
            moveTo(Offset(width * 0.9f, center.y - 120f))
            up()
        }
        compose.waitForIdle()
        assertTrue("垂直滚动抢占不得提交：$committed", committed.isEmpty())

        // 正常拖到 50 档松手：仅提交一次。
        compose.onNodeWithTag("test-fps-slider").performTouchInput {
            down(Offset(width * 0.9f, center.y))
            moveTo(Offset(width * 0.7f, center.y))
            up()
        }
        compose.waitForIdle()
        assertEquals(listOf(3), committed)
    }

    @Test
    fun fpsSliderAllowsCurrentEnabled24And25InProductionOverlay() {
        val initial = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM,
            frameRateFps = 60,
        )
        val editor = mutableStateOf(initial)
        showWorkspace(editor)
        openOverlay()

        compose.onNodeWithTag("output-fps-slider").performTouchInput {
            click(Offset(width * 0.1f, center.y))
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(1, events.size)
            assertEquals(24, (events.single() as EditorUiEvent.FrameRateChanged).frameRateFps)
            assertEquals(24, editor.value.frameRateFps)
        }
    }

    @Test
    fun resolutionSliderDragCommitsOnceOnRelease() {
        val initial = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM, // 720p i.e. index 1
            frameRateFps = 30,
        )
        val editor = mutableStateOf(initial)
        showWorkspace(editor)
        openOverlay()

        compose.onNodeWithTag("output-resolution-slider").performTouchInput {
            swipe(start = center, end = Offset(width - 1f, center.y), durationMillis = 200)
        }
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(1, events.size)
            assertEquals(
                VideoSize.LANDSCAPE_LARGE,
                (events.single() as EditorUiEvent.StyleChanged).value.size,
            )
            assertEquals(VideoSize.LANDSCAPE_LARGE, editor.value.style.size)
        }
    }

    @Test
    fun overlayRemainsUsableAt360DpLargeFontInLightTheme() {
        val initial = OutputSpecOverlayFixtures.state(
            size = VideoSize.LANDSCAPE_MEDIUM,
            frameRateFps = 30,
        )
        val editor = mutableStateOf(initial)
        showWorkspace(editor, width = 360.dp, fontScale = 1.5f, darkTheme = false)
        openOverlay()

        compose.onNodeWithTag("output-resolution-720p").performScrollTo().assertExists()
        compose.onNodeWithTag("output-fps-30").performScrollTo().assertExists()
        compose.onNodeWithTag("output-spec-summary-value").performScrollTo()
            .assertTextEquals("1280×720 · 30 fps")
        compose.onNodeWithText("能力状态：未验证").assertDoesNotExist()
        compose.onNodeWithTag("output-resolution-1080p").performScrollTo().performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertEquals(1, events.size)
            assertEquals(
                VideoSize.LANDSCAPE_LARGE,
                (events.single() as EditorUiEvent.StyleChanged).value.size,
            )
        }
    }
}
