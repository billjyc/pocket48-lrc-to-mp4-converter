package com.pockt48.lrc_to_cc_video.ui.editor

import com.pockt48.lrc_to_cc_video.R
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicy
import com.pockt48.lrc_to_cc_video.domain.model.ExportPolicyResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.VideoAspect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.ui.ai.AiJobUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiSourceUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class EditorWorkspaceScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private fun showWorkspace(
        editor: androidx.compose.runtime.MutableState<EditorUiState>,
        playback: EditorPlayback,
        onTemplate: (TemplateEditorAction) -> Unit = {},
        onAction: (EditorUiEvent) -> Unit = {},
        onSaveDefaults: (() -> Unit)? = null,
        outputChoices: WorkspaceOutput = WorkspaceOutput(null, VideoSize.MEDIUM, emptyList(), setOf(VideoSize.MEDIUM)),
        onAnalyze: (() -> Unit)? = null,
        aiNeedsReplayDownload: Boolean = false,
        aiState: com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState? = null,
        onOpenAiWorkspace: (() -> Unit)? = null,
        onOpenAiLogin: (() -> Unit)? = null,
        onOpenAiSettings: (() -> Unit)? = null,
        window: @Composable (@Composable () -> Unit) -> Unit = { it() },
        onGenerate: () -> Unit,
    ) {
        compose.setContent {
            val handle: (EditorUiEvent) -> Unit = { event ->
                onAction(event)
                val old = editor.value
                when (event) {
                    is EditorUiEvent.PickPanel -> editor.value = old.copy(panel = event.panel)
                    is EditorUiEvent.PickCanvasTab -> editor.value = old.copy(canvasTab = event.tab)
                    EditorUiEvent.CancelTrial -> editor.value = old.copy(trial = null)
                    EditorUiEvent.ConfirmTrial -> editor.value = old.copy(style = old.previewStyle, trial = null)
                    is EditorUiEvent.TextStyleChanged -> editor.value = old.copy(style = old.style.copy(text = event.value))
                    is EditorUiEvent.StyleChanged -> editor.value = old.copy(style = event.value)
                    is EditorUiEvent.ExportRangeChanged -> editor.value = old.copy(exportRange = event.value)
                    is EditorUiEvent.DurationChanged -> editor.value = old.copy(durationInput = event.input)
                    is EditorUiEvent.OffsetChanged -> editor.value = old.copy(
                        style = old.style.copy(offsetMs = (event.input.toDoubleOrNull()?.times(1_000) ?: 0.0).toInt()),
                        offsetInput = event.input,
                    )
                    else -> Unit
                }
            }
            window {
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
                    onEvent = handle,
                    templatePanel = { TemplatePanel(editor.value, emptyList(), { _, _ -> error("empty") }, handle) },
                    canvasPanel = { CanvasPanel(editor.value, pickImage = {}, event = handle) },
                    canvasOverlay = if (editor.value.canvasTab == CanvasTab.Danmu) {
                        { _, _ ->
                            CanvasRegionOverlay(
                                editor.value.style, editor.value.previewStyle, false,
                                onDrag = { editor.value = editor.value.copy(dragStyle = it) },
                                commit = { handle(EditorUiEvent.StyleChanged(it)) },
                            )
                        }
                    } else null,
                    onBack = {},
                    onTemplate = onTemplate,
                    onLibrary = {},
                    loadImage = { _, _ -> error("Unexpected image request") },
                    loadVideoThumbnail = { _, _ -> null },
                    outputChoices = outputChoices,
                    onOutputRequest = {},
                    onGenerate = onGenerate,
                    onFullscreen = {},
                    onSaveDefaults = onSaveDefaults,
                    onAnalyze = onAnalyze,
                    aiNeedsReplayDownload = aiNeedsReplayDownload,
                    aiState = aiState,
                    onOpenAiWorkspace = onOpenAiWorkspace,
                    onOpenAiLogin = onOpenAiLogin,
                    onOpenAiSettings = onOpenAiSettings,
                )
            }
        }
    }

    /** 底部工具条带 navigationBarsPadding，不同设备导航栏高度可能为 0 或非 0。 */
    private fun navigationBarsBottomInsetPx(): Int {
        var inset = 0
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(Stage.RESUMED).firstOrNull() ?: return@runOnMainSync
            inset = ViewCompat.getRootWindowInsets(activity.window.decorView)
                ?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
        }
        return inset
    }

    private fun initialState() = listOf(Comment(1_000, "甲", "演示")).let { timeline ->
        EditorUiState(
            ready = true,
            projectId = "workspace-test",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(durationMs = 10_000),
            exportRange = ExportRange(startUs = 1_000_000L, endUs = 8_000_000L),
            // UI 回归夹具：显式提供与当前规格/模式一致且已解析的 Allow 策略。
            capability = EditorCapabilityState(
                projectId = "workspace-test",
                request = EditorCapabilityRequest(
                    "workspace-test", 1L, OutputSpec(1280, 480, 30), ExportMode.PureDanmu,
                ),
                spec = OutputSpec(1280, 480, 30),
                policy = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
            ),
        )
    }

    @Test
    fun stableMonitorAcrossPanelsAndOutputShapes() {
        val editor = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_234_000L))
        showWorkspace(editor, playback) {}
        val monitor = compose.onNodeWithTag("workspace.preview")
        val before = monitor.fetchSemanticsNode().boundsInRoot
        val controls = compose.onNodeWithTag("editor-parameters")
        val tools = controls.fetchSemanticsNode().boundsInRoot
        assertTrue(before.height > 0f)
        listOf("video", "ai", "template", "style", "canvas", "clips").forEach { key ->
            compose.onNodeWithTag("workspace.panel.$key").assertIsDisplayed().assertHeightIsAtLeast(48.dp).performClick()
            compose.mainClock.autoAdvance = false
            try {
                repeat(4) {
                    compose.mainClock.advanceTimeByFrame()
                    assertEquals(before, monitor.fetchSemanticsNode().boundsInRoot)
                    assertEquals(tools, controls.fetchSemanticsNode().boundsInRoot)
                }
            } finally {
                compose.mainClock.autoAdvance = true
            }
            compose.onNodeWithTag("workspace.timeline").assertIsDisplayed()
        }
        listOf(VideoSize.PORTRAIT_MEDIUM, VideoSize.SQUARE_SMALL, VideoSize.LANDSCAPE_LARGE).forEach { size ->
            compose.runOnIdle { editor.value = editor.value.copy(style = editor.value.style.copy(size = size)) }
            assertEquals(before, monitor.fetchSemanticsNode().boundsInRoot)
        }
        compose.runOnIdle { assertEquals(1_234_000L, playback.timeUs()) }
    }

    @Test
    fun sizeOnlyHasSliderAndFormatDoesNotChangeColor() {
        val editor = mutableStateOf(initialState())
        showWorkspace(editor, EditorPlayback(mutableLongStateOf(0L))) {}
        compose.onNodeWithTag("editor-secondary-tab-字号").performClick()
        compose.onNodeWithTag("style-size-slider").assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(40f) }
        compose.onNodeWithText("40 px").assertIsDisplayed()
        compose.onNodeWithText("字体").assertDoesNotExist()
        compose.onNodeWithText("标准").assertDoesNotExist()
        compose.onNodeWithTag("style-line-height-warning").assertIsDisplayed()
        val before = editor.value.style.text
        compose.onNodeWithTag("editor-secondary-tab-格式").performScrollTo().performClick()
        compose.onNodeWithTag("editor-target-Message").performClick()
        compose.onNodeWithTag("editor-format-Bold").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(before.copy(messageFormat = before.messageFormat.copy(bold = !before.messageFormat.bold)), editor.value.style.text)
        }
        compose.onNodeWithTag("editor-secondary-tab-颜色").performScrollTo().performClick()
        compose.onNodeWithTag("editor-format-Bold").assertDoesNotExist()
    }

    @Test
    fun ux04TimePanelSetsRangeFromPlayheadSelectsAllAndResetsOffset() {
        val editor = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        showWorkspace(editor, playback) {}
        compose.onNodeWithTag("workspace.panel.clips").performClick()
        compose.onNodeWithTag("editor-secondary-tab-导出范围").performScrollTo().performClick()
        compose.onNodeWithText("将当前位置设为起点").performScrollTo().performClick()
        compose.runOnIdle {
            // 当前位置按毫秒向下取整，终点保持不变。
            assertEquals(ExportRange(startUs = 2_345_000L, endUs = 8_000_000L), editor.value.exportRange)
        }
        compose.runOnIdle { playback.seek(6_789_012L) }
        compose.onNodeWithText("将当前位置设为终点").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(6_789_000L, editor.value.exportRange.endUs) }
        compose.onNodeWithText("选择全部").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(ExportRange(), editor.value.exportRange) }
        compose.onNodeWithTag("editor-secondary-tab-时间同步").performScrollTo().performClick()
        compose.onNodeWithTag("offset-reset").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("+1s").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1_000, editor.value.style.offsetMs) }
        compose.onNodeWithTag("offset-reset").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(0, editor.value.style.offsetMs)
            assertEquals(ExportRange(), editor.value.exportRange)
        }
    }
    @Test
    fun ux04StylePresetAndRatioChangesDoNotTouchUnrelatedFields() {
        val editor = mutableStateOf(initialState().let {
            it.copy(style = it.style.copy(offsetMs = 1_500, solidRegion = NormalizedRect(0.1f, 0.2f, 0.9f, 0.8f)))
        })
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val supported = VideoSize.entries.toSet()
        val events = mutableListOf<EditorUiEvent>()
        showWorkspace(editor, playback, onAction = { events += it },
            outputChoices = WorkspaceOutput(null, VideoSize.MEDIUM, emptyList(), supported)) {}
        val before = editor.value.style
        val range = editor.value.exportRange
        // 样式预设：只替换文字配色。
        compose.onNodeWithText("暖金奶油").performScrollTo().performClick()
        compose.runOnIdle {
            val after = editor.value.style
            assertEquals(before.copy(text = after.text), after)
            assertEquals(before.text.copy(nicknameColor = after.text.nicknameColor, messageColor = after.text.messageColor), after.text)
            assertEquals(range, editor.value.exportRange)
        }
        val afterPreset = editor.value.style
        compose.onNodeWithTag("workspace.panel.canvas").performClick()
        compose.onNodeWithTag("editor-tool-bar").assertIsDisplayed()
        compose.onNodeWithText("比例").performClick()
        compose.onNodeWithText("16:9").assertIsDisplayed()
        val canvasNode = compose.onNodeWithContentDescription("弹幕视频输出区域")
        val monitorBefore = compose.onNodeWithTag("editor-fixed-monitor").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText("9:16").performClick()
        compose.runOnIdle {
            assertEquals(EditorUiEvent.PreviewRatio(VideoAspect.Portrait), events.last())
            val trial = TemplateTrial(
                "workspace-test", 1, null, 30, ExportMode.PureDanmu, afterPreset,
                style = afterPreset.copy(size = VideoFrameSize.Custom(480, 854)), loading = false,
            )
            editor.value = editor.value.copy(trial = trial)
        }
        compose.onNodeWithTag("workspace.export").assertIsNotEnabled()
        // 未确认的选择立即反映在预览内容比例上，但预览画布尺寸与项目输出规格保持不变。
        val previewRatio = canvasNode.fetchSemanticsNode().boundsInRoot.let { it.width / it.height }
        assertTrue("选择比例后预览应立即显示新比例：$previewRatio", previewRatio in 0.5f..0.62f)
        val monitorAfter = compose.onNodeWithTag("editor-fixed-monitor").fetchSemanticsNode().boundsInRoot
        assertEquals("切换未确认比例时预览区域高度保持不变", monitorBefore.height, monitorAfter.height, 0.5f)
        compose.runOnIdle { assertEquals(afterPreset.size, editor.value.style.size) }
        compose.onNodeWithText("应用").performClick()
        compose.runOnIdle {
            val after = editor.value.style
            assertEquals(VideoFrameSize.Custom(480, 854), after.size)
            assertEquals(EditorUiEvent.ConfirmTrial, events.last())
            assertNotEquals(afterPreset.size, after.size)
            assertEquals(afterPreset.copy(size = after.size), after)
            assertEquals(1_500, after.offsetMs)
            assertEquals(range, editor.value.exportRange)
            assertEquals(Panel.Canvas, editor.value.panel)
        }
        compose.onNodeWithTag("editor-tool-bar").assertIsDisplayed()
    }
    @Test
    fun sixToolsRememberTabsAndPreservePlayback() {
        val editor = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        var starts = 0
        showWorkspace(editor, playback) { starts++ }

        compose.runOnIdle { playback.toggle(editor.value.durationUs) }
        assertEquals(true, playback.playing)
        val monitorHeight = compose.onNodeWithTag("editor-fixed-monitor").fetchSemanticsNode().boundsInRoot.height

        // 底部固定六个功能入口；独立导出 Tab 已移除。
        val panelTags = listOf("video", "ai", "template", "style", "canvas", "clips")
        panelTags.forEach {
            compose.onNodeWithTag("workspace.panel.$it").assertExists()
            compose.onNodeWithTag("workspace.panel.$it").assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithTag("editor-tool-Output").assertDoesNotExist()
        compose.onNodeWithTag("workspace.preview").assertExists()
        compose.onNodeWithTag("workspace.timeline").assertExists()
        compose.onNodeWithContentDescription("导出设置").assertDoesNotExist()

        // 顶栏提供真实输出规格入口与品牌导出按钮，底部固定导出 CTA 已迁移。
        compose.onNodeWithTag("editor-output-spec").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("1280×480").assertIsDisplayed()
        compose.onNodeWithTag("workspace.export").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("导出").assertIsDisplayed()
        assertEquals(1, compose.onAllNodesWithContentDescription("导出弹幕视频").fetchSemanticsNodes().size)
        // 底部工具条紧贴面板内容，仅含 divider 与六个一级工具，不再保留 CTA 占位。
        val rootHeight = compose.onRoot().fetchSemanticsNode().boundsInRoot.height
        val parametersBottom = compose.onNodeWithTag("editor-parameters").fetchSemanticsNode().boundsInRoot.bottom
        val toolBarNode = compose.onNodeWithTag("editor-tool-bar").fetchSemanticsNode().boundsInRoot
        val toolHeight = compose.onNodeWithTag("workspace.panel.style").fetchSemanticsNode().boundsInRoot.height
        assertEquals(rootHeight, toolBarNode.bottom + navigationBarsBottomInsetPx(), 1f)
        assertEquals(parametersBottom, toolBarNode.top, 2f)
        assertTrue(toolBarNode.height <= toolHeight + 4 * compose.density.density)

        compose.onNodeWithText("配色").assertIsDisplayed()
        compose.onNodeWithText("暖金奶油").performClick()
        compose.onNodeWithTag("editor-secondary-tab-字号").performClick()
        compose.onNodeWithTag("style-size-slider").assertIsDisplayed()
        compose.onNodeWithText("暖金奶油").assertDoesNotExist()
        compose.onNodeWithTag("editor-secondary-tab-颜色").performClick()
        compose.onNodeWithTag("editor-target-Nickname").assertIsDisplayed()
        compose.onNodeWithTag("style-size-slider").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0xffffd477.toInt(), editor.value.style.nickname)
            assertEquals(0xfffff3de.toInt(), editor.value.style.bodyColor)
            assertEquals(1_700_000L, playback.timeUs())
            assertTrue(playback.playing)
            assertEquals(ExportRange(startUs = 1_000_000L, endUs = 8_000_000L), editor.value.exportRange)
        }
        compose.onNodeWithTag("editor-secondary-tab-排版").performScrollTo().performClick()
        compose.onNodeWithTag("style-rows-slider").assertIsDisplayed()
        compose.onNodeWithTag("style-row-height-slider").assertIsDisplayed()
        compose.onNodeWithTag("editor-secondary-tab-滚动").performScrollTo().performClick()
        compose.onNodeWithText("250 ms").assertIsDisplayed()
        compose.onNodeWithTag("style-rows-slider").assertDoesNotExist()

        // 视频：保持单一内容，不显示二级 Tab。
        compose.onNodeWithTag("workspace.panel.video").performClick()
        compose.onNodeWithTag("editor-secondary-tabs").assertDoesNotExist()
        compose.onNodeWithText("还没有原片").assertIsDisplayed()

        compose.onNodeWithTag("workspace.panel.style").performClick()
        compose.onNodeWithText("250 ms").assertIsDisplayed()
        compose.onNodeWithTag("workspace.panel.canvas").performClick()
        compose.onNodeWithText("绿色").assertIsDisplayed()
        compose.onNodeWithText("选择图片").assertIsDisplayed()
        compose.onNodeWithText("弹幕布局").performScrollTo().performClick()
        compose.onNodeWithText("居中").performClick()
        val beforeDrag = editor.value.style.solidRegion
        compose.onNodeWithTag("canvas_region").performTouchInput {
            swipe(center, center + Offset(width * .08f, 0f))
        }
        compose.runOnIdle { assertNotEquals(beforeDrag, editor.value.style.solidRegion) }
        compose.onNodeWithTag("workspace.panel.clips").performClick()
        compose.onNodeWithTag("canvas_region").assertDoesNotExist()
        compose.onNodeWithTag("workspace.panel.style").performClick()
        compose.onNodeWithText("250 ms").assertIsDisplayed()
        compose.onNodeWithTag("workspace.panel.template").performClick()
        compose.onNodeWithTag("template-panel").assertIsDisplayed()

        compose.runOnIdle {
            assertEquals(1_700_000L, playback.timeUs())
            assertTrue(playback.playing)
            assertEquals(ExportRange(startUs = 1_000_000L, endUs = 8_000_000L), editor.value.exportRange)
            assertNotEquals(NormalizedRect.Full, editor.value.style.solidRegion)
        }
        assertEquals(monitorHeight, compose.onNodeWithTag("editor-fixed-monitor").fetchSemanticsNode().boundsInRoot.height, 0.5f)

        compose.onNodeWithContentDescription("调整参数面板高度").assertDoesNotExist()
        compose.onNodeWithTag("editor-parameters").assertIsDisplayed()
        compose.onNodeWithTag("workspace.export").performClick()
        compose.runOnIdle { assertEquals(1, starts) }
        compose.onNodeWithTag("workspace.panel.canvas").performClick()
        compose.onNodeWithText("比例").performScrollTo().performClick()
        compose.onNodeWithTag("editor-tool-bar").assertIsDisplayed()
        compose.onNodeWithText("16:9").assertIsDisplayed()
        listOf("9:16", "1:1", "4:3", "3:4").forEach {
            compose.onNodeWithText(it).assertExists()
        }
        compose.onNodeWithText("8:3").assertDoesNotExist()
        compose.onNodeWithText("自定义宽高", substring = true).assertDoesNotExist()
    }

    @Test
    fun presetAndTextTargetCardsKeepEqualHeightWithoutLayoutShift() {
        val editor = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback) {}

        val presetTags = listOf("Gold", "Peach", "Champagne", "Pink", "Mint", "Forest").map { "editor-preset-$it" }
        fun heights(tags: List<String>) = tags.associateWith {
            compose.onNodeWithTag(it).fetchSemanticsNode().size.height.toFloat()
        }
        val before = heights(presetTags)
        assertEquals(1, before.values.map { it.toInt() }.distinct().size)
        assertTrue(before.values.first() >= 48f)

        compose.onNodeWithTag("editor-preset-Forest").performScrollTo().performClick()
        compose.waitForIdle()
        val after = heights(presetTags)
        presetTags.forEach { assertEquals(before.getValue(it), after.getValue(it), 0.5f) }

        compose.onNodeWithTag("editor-secondary-tab-颜色").performClick()
        val targetTags = listOf("editor-target-Nickname", "editor-target-Message")
        val targetBefore = heights(targetTags)
        assertEquals(targetBefore.getValue(targetTags[0]), targetBefore.getValue(targetTags[1]), 0.5f)

        // 昵称与正文卡片高度一致，切换编辑对象不引起布局跳动。
        compose.onNodeWithTag("editor-target-Nickname").performClick()
        compose.waitForIdle()
        val targetAfter = heights(targetTags)
        targetTags.forEach { assertEquals(targetBefore.getValue(it), targetAfter.getValue(it), 0.5f) }

        // 昵称斜体不影响正文格式，两份状态保持独立。
        compose.onNodeWithTag("editor-secondary-tab-格式").performScrollTo().performClick()
        compose.onNodeWithTag("editor-format-Italic").performClick()
        compose.runOnIdle {
            assertTrue(editor.value.style.text.nicknameFormat.italic)
            assertNotEquals(true, editor.value.style.text.messageFormat.italic)
        }
    }

    @Test
    fun shortWindowRetainsPreviewTransportTimelineAndLayoutSliders() {
        val editor = mutableStateOf(initialState().let { it.copy(style = it.style.copy(row = 100)) })
        var size by mutableStateOf(360 to 400)
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback, window = { content ->
            BoxWithConstraints(Modifier.fillMaxSize().consumeWindowInsets(WindowInsets.systemBars)) {
                val (width, height) = size
                val scale = minOf(maxWidth.value / width, maxHeight.value / height, 1f)
                val density = LocalDensity.current.density * scale
                CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 2f)) {
                    Box(Modifier.requiredSize(width.dp, height.dp)) { content() }
                }
            }
        }) {}
        compose.onNodeWithTag("editor-secondary-tab-排版").performScrollTo().performClick()
        for (target in listOf(360 to 400, 500 to 350, 320 to 568)) {
            compose.runOnIdle { size = target }
            val bar = compose.onNodeWithTag("editor-tool-bar").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val px = bar.width / target.first
            fun bounds(tag: String) = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val preview = bounds("workspace.preview")
            val timeline = bounds("workspace.timeline")
            val tools = bounds("editor-parameters")
            assertTrue("$target preview $preview", preview.height >= 48 * px - 1)
            assertTrue("$target transport", timeline.top - preview.bottom >= 48 * px - 1)
            assertTrue("$target timeline $timeline", timeline.height >= 70 * px - 1 && timeline.bottom <= bar.top)
            assertTrue("$target controls overlap", timeline.right <= tools.left || timeline.bottom <= tools.top)
            for (slider in listOf("style-rows-slider", "style-row-height-slider")) {
                val control = bounds(slider)
                assertTrue("$target $slider $control", control.width >= 48 * px - 1 && control.height >= 48 * px - 1)
            }
            compose.onNodeWithText("100 px").assertIsDisplayed()
        }
    }

    @Test
    fun secondaryTabsStayReachableAt360And390DpWithLargeFont() {
        val editor = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(0L))
        var width by mutableStateOf(360.dp)
        compose.setContent {
            val density = LocalDensity.current
            val screenWidthDp = LocalConfiguration.current.screenWidthDp.toFloat()
            val widthScale = width.value / screenWidthDp
            CompositionLocalProvider(
                LocalDensity provides Density(density.density * widthScale, fontScale = 1.6f),
            ) {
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
                        onEvent = { event ->
                            if (event is EditorUiEvent.PickPanel) {
                                editor.value = editor.value.copy(panel = event.panel)
                            }
                        },
                        onBack = {},
                        onTemplate = {},
                        onLibrary = {},
                        loadImage = { _, _ -> error("Unexpected image request") },
                        loadVideoThumbnail = { _, _ -> null },
                        outputChoices = WorkspaceOutput(null, VideoSize.MEDIUM, emptyList(), setOf(VideoSize.MEDIUM)),
                        onOutputRequest = {},
                        onGenerate = {},
                        onFullscreen = {},
                    )
                }
            }
        }

        listOf(360.dp, 390.dp).forEach { target ->
            compose.runOnIdle { width = target }
            compose.waitForIdle()
            listOf("video", "ai", "template", "style", "canvas", "clips").forEach {
                compose.onNodeWithTag("workspace.panel.$it").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            }

            // 大字体窄屏下顶栏返回、输出规格与导出入口均完整可达且互不重叠。
            fun assertTopBarReachable() {
                val rootWidth = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
                val back = compose.onNodeWithContentDescription("返回").fetchSemanticsNode().boundsInRoot
                val spec = compose.onNodeWithTag("editor-output-spec").assertIsDisplayed()
                    .assertHeightIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
                val export = compose.onNodeWithTag("workspace.export").assertIsDisplayed()
                    .assertHeightIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
                assertTrue(back.left >= 0f && back.right <= spec.left + 1f)
                assertTrue(spec.left >= 0f && spec.right <= export.left + 1f)
                assertTrue(export.left >= 0f && export.right <= rootWidth + 1f)
            }
            assertTopBarReachable()

            compose.onNodeWithTag("workspace.panel.style").performClick()
            compose.onNodeWithTag("editor-secondary-tab-配色").performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            compose.onNodeWithTag("editor-secondary-tab-颜色").performScrollTo().performClick()
            compose.onNodeWithTag("editor-target-Nickname").assertIsDisplayed()
            compose.onNodeWithTag("editor-target-Message").assertIsDisplayed()
            compose.onNodeWithTag("editor-fixed-monitor").assertIsDisplayed()
            compose.onNodeWithTag("workspace.panel.canvas").performClick()
            assertEquals(Panel.Canvas, editor.value.panel)
            compose.onNodeWithTag("workspace.panel.clips").performClick()
            compose.onNodeWithTag("editor-secondary-tab-时间同步").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()

            // 长项目名称与较大的自定义尺寸文案不会挤压顶栏控件。
            compose.runOnIdle {
                val spec = OutputSpec(1920, 1440, 30)
                editor.value = editor.value.copy(
                    sourceName = "这是一个非常非常长的直播回放项目名称用于验证顶栏省略显示效果",
                    style = editor.value.style.copy(size = VideoFrameSize.Custom(1920, 1440)),
                    capability = EditorCapabilityState(
                        projectId = "workspace-test",
                        request = EditorCapabilityRequest("workspace-test", 2L, spec, ExportMode.PureDanmu),
                        spec = spec,
                        policy = ExportPolicyResolution.Resolved(ExportPolicy.Allow),
                    ),
                )
            }
            compose.waitForIdle()
            compose.onNodeWithText("1920×1440").assertIsDisplayed()
            compose.onNodeWithTag("workspace.export").assertIsEnabled()
            assertTopBarReachable()
        }
    }

    @Test
    fun topOutputSpecReadsRealProjectStateAndOpensOutputOverlayWithoutSideEffects() {
        val editor = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(editor, playback) {}

        // 默认 1280×480 读取真实项目状态，不硬编码为 1080p。
        compose.onNodeWithTag("editor-output-spec").assertIsDisplayed().assertTextEquals("1280×480")
        compose.onNodeWithText("1080p").assertDoesNotExist()

        compose.runOnIdle { playback.toggle(editor.value.durationUs) }
        val beforeStyle = editor.value.style
        // 点击顶栏输出规格入口打开覆盖式浮层，不挤压预览、不修改项目配置。
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("output-spec-overlay").assertExists()
        compose.onNodeWithTag("output-spec-summary-value").assertTextEquals("1280×480 · 30 fps")
        compose.onNodeWithText("画面比例").assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(playback.playing)
            assertEquals(1_700_000L, playback.timeUs())
            assertEquals(beforeStyle, editor.value.style)
        }
        // 再次点击顶栏入口收起浮层，仍无配置副作用。
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("output-spec-overlay").assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(playback.playing)
            assertEquals(1_700_000L, playback.timeUs())
            assertEquals(beforeStyle, editor.value.style)
        }

        // 标准 16:9 大尺寸显示 1080p 简称。
        compose.runOnIdle {
            editor.value = editor.value.copy(style = editor.value.style.copy(size = VideoSize.LANDSCAPE_LARGE))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("editor-output-spec").assertTextEquals("1080p")

        // 自定义尺寸按真实宽高显示，不得误标为标准 1080p。
        compose.runOnIdle {
            editor.value = editor.value.copy(
                style = editor.value.style.copy(size = VideoFrameSize.Custom(1600, 900)),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("editor-output-spec").assertTextEquals("1600×900")

        val before = compose.onNodeWithTag("editor-parameters").fetchSemanticsNode().boundsInRoot
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("output-spec-overlay").assertExists()
        assertEquals(before, compose.onNodeWithTag("editor-parameters").fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle {
            assertTrue(playback.playing)
            assertEquals(1_700_000L, playback.timeUs())
        }
    }

    @Test
    fun stylePanelOnlyOffersDefaultsAndProjectMenuOwnsReset() {
        val editor = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(0L))
        var savedDefaults = 0
        showWorkspace(editor, playback, onGenerate = {}, onSaveDefaults = { savedDefaults++ })

        compose.onNodeWithText("项目与模板").assertDoesNotExist()
        compose.onNodeWithText("保存当前配置为模板").assertDoesNotExist()
        compose.onNodeWithText("应用默认样式").assertIsDisplayed()
        compose.onNodeWithText("恢复导入时的项目设置").assertDoesNotExist()
        compose.onNodeWithText("设为默认样式").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, savedDefaults) }

        // 恢复项目设置仍走原有确认弹窗，可取消返回。
        compose.onNodeWithTag("workspace.project.menu").performClick()
        compose.onNodeWithText("恢复导入时的项目设置").performClick()
        compose.onNodeWithText(
            "恢复本项目的默认样式、布局、背景、时间和输出尺寸？已导入留言与已保存模板会保留。",
        ).assertIsDisplayed()
        val cancel = InstrumentationRegistry.getInstrumentation().targetContext.getString(android.R.string.cancel)
        compose.onNodeWithText(cancel).performClick()
        compose.onNodeWithText("恢复本项目的默认样式、布局、背景、时间和输出尺寸？已导入留言与已保存模板会保留。")
            .assertDoesNotExist()
    }

    @Test
    fun aiPanelUnavailableWithoutTaskOffersReachableServiceSettingsWithoutStartingAnalysis() {
        val editor = mutableStateOf(initialState().copy(panel = Panel.Ai, video = AiTestStates.asset))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val unavailable = AiWorkspaceUiState(
            screen = null,
            projectId = editor.value.projectId,
            projectScope = AiTestStates.demoScope,
            session = AiSessionState.Active(AiTestStates.demoScope, 1_900_000_000_000L),
            capabilities = AiCapabilitiesState(AiTestStates.capabilities.copy(analysisEnabled = false)),
            serviceEnabled = true,
            source = AiSourceUi(asset = AiTestStates.asset),
            job = AiJobUi(),
        )
        var workspaceClicks = 0
        var settingsClicks = 0
        var startClicks = 0
        showWorkspace(
            editor,
            playback,
            onGenerate = {},
            onAnalyze = { startClicks++ },
            aiState = unavailable,
            onOpenAiWorkspace = { workspaceClicks++ },
            onOpenAiSettings = { settingsClicks++ },
        )
        compose.onNodeWithTag("ai-panel-unavailable").assertIsDisplayed()
        compose.onNodeWithText("查看 AI 服务设置").assertIsDisplayed().performClick()
        assertEquals(1, settingsClicks)
        assertEquals(0, workspaceClicks)
        assertEquals(0, startClicks)
    }

    @Test
    fun aiPanelHistoricalResultStaysReachableWhenServiceCannotAnalyze() {
        val editor = mutableStateOf(initialState().copy(panel = Panel.Ai, video = AiTestStates.asset))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val historical = AiTestStates.resultsState().copy(
            projectId = editor.value.projectId,
            projectScope = AiTestStates.demoScope,
            capabilities = AiCapabilitiesState(AiTestStates.capabilities.copy(analysisEnabled = false)),
        )
        var workspaceClicks = 0
        var settingsClicks = 0
        var startClicks = 0
        showWorkspace(
            editor,
            playback,
            onGenerate = {},
            onAnalyze = { startClicks++ },
            aiState = historical,
            onOpenAiWorkspace = { workspaceClicks++ },
            onOpenAiSettings = { settingsClicks++ },
        )
        compose.onNodeWithTag("ai-panel-result").assertIsDisplayed()
        compose.onNodeWithText("直播总结").performClick()
        assertEquals(1, workspaceClicks)
        assertEquals(0, settingsClicks)
        assertEquals(0, startClicks)
    }

    @Test
    fun aiPanelRequiresExplicitDownloadConfirmBeforeStartingAnalysis() {
        val editor = mutableStateOf(initialState().copy(replayDownloadable = true, currentSource = com.pockt48.lrc_to_cc_video.domain.repository.CommentSource.Link("https://h5.48.cn/?id=123")))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        var analyzes = 0
        showWorkspace(
            editor,
            playback,
            onGenerate = {},
            onAnalyze = { analyzes++ },
            aiNeedsReplayDownload = true,
            aiState = com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates.baseState(loggedIn = true).copy(
                screen = null,
                job = com.pockt48.lrc_to_cc_video.ui.ai.AiJobUi(),
            ),
        )
        compose.onNodeWithTag("workspace.panel.ai").performClick()
        compose.onNodeWithTag("ai-panel-need-video").assertIsDisplayed()
        compose.onNodeWithText("下载回放并继续 AI 分析").performClick()
        compose.runOnIdle { assertEquals(0, analyzes) }
        compose.onNodeWithText("下载回放并开始 AI 分析").assertIsDisplayed()
        val cancel = InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.workspace_ai_download_cancel)
        compose.onNodeWithText(cancel).performClick()
        compose.runOnIdle { assertEquals(0, analyzes) }

        compose.onNodeWithText("下载回放并继续 AI 分析").performClick()
        compose.onNodeWithText("开始下载").performClick()
        compose.runOnIdle { assertEquals(1, analyzes) }
    }

    @Test
    fun topExportButtonFollowsExportAvailability() {
        val editor = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(0L))
        var starts = 0
        showWorkspace(editor, playback) { starts++ }

        compose.onNodeWithTag("workspace.export").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(1, starts) }

        // 导出进行中视为不可导出，顶栏按钮禁用，避免重复创建任务。
        compose.runOnIdle { editor.value = editor.value.copy(submitting = true) }
        compose.waitForIdle()
        compose.onNodeWithTag("workspace.export").assertIsNotEnabled()

        // 项目未就绪同样不可导出。
        compose.runOnIdle { editor.value = editor.value.copy(submitting = false, ready = false) }
        compose.waitForIdle()
        compose.onNodeWithTag("workspace.export").assertIsNotEnabled()
    }
}
