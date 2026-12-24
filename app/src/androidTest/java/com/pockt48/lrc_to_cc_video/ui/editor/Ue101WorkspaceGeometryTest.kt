package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Ue101WorkspaceGeometryTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun compact() = verify(320, 568, 1f)
    @Test fun compactLargeType() = verify(320, 568, 1.3f)
    @Test fun medium() = verify(360, 640, 1f)
    @Test fun extraLargeType() = verify(360, 640, 2f)
    @Test fun wide() = verify(800, 480, 1f)

    private fun verify(width: Int, height: Int, fontScale: Float) {
        val comments = listOf(Comment(1000, "观众", "测试"))
        val state = mutableStateOf(EditorUiState(
            projectId = "local", ready = true, document = LrcDocument(comments, emptyList()),
            timeline = comments, style = VideoStyle(size = VideoSize.LANDSCAPE_LARGE),
        ))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val change: (EditorUiEvent) -> Unit = { event ->
            if (event is EditorUiEvent.PickPanel) state.value = state.value.copy(panel = event.panel, trial = null)
        }
        compose.setContent {
            val density = minOf(LocalDensity.current.density, 960f / width, 1750f / height)
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
                LrcToCcVideoTheme(darkTheme = true) {
                    Box(Modifier.requiredSize(width.dp, height.dp)) {
                        val ui = state.value
                        EditorWorkspaceScreen(
                            state = ui,
                            createPreview = { _, _ -> PreviewPainter { object : PreviewFrame {
                                override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
                            } } },
                            playback = playback,
                            onEvent = change,
                            onBack = {},
                            loadVideoThumbnail = { _, _ -> null },
                            outputChoices = null, onOutputRequest = {}, onFullscreen = {},
                            templatePanel = { TemplatePanel(ui, emptyList(), { _, _ -> error("image") }, change) },
                            canvasPanel = { CanvasPanel(ui, {}, change) },
                        )
                    }
                }
            }
        }
        fun bounds(tag: String) = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val preview = bounds("workspace.preview")
        val timeline = bounds("workspace.timeline")
        val tools = bounds("editor-parameters")
        assertTrue(preview.height > 0)
        assertTrue(preview.bottom <= timeline.top)
        fun unchanged() {
            assertEquals(preview, bounds("workspace.preview"))
            assertEquals(timeline, bounds("workspace.timeline"))
            assertEquals(tools, bounds("editor-parameters"))
        }
        for (panel in Panel.entries) {
            compose.onNodeWithTag("workspace.panel.${panel.name.lowercase()}").assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(panel, state.value.panel) }
            unchanged()
            when (panel) {
                Panel.Template -> {
                    bounds("template-new")
                    compose.runOnIdle {
                        val base = state.value
                        state.value = base.copy(trial = TemplateTrial(
                            "local", 1, "test", 30, base.effectiveExportMode, base.style,
                            style = base.style.copy(size = VideoSize.PORTRAIT_LARGE), loading = false,
                        ))
                    }
                    bounds("template-apply")
                    unchanged()
                }
                Panel.Style -> for (tab in StyleTab.entries) {
                    val label = compose.activity.getString(tab.label)
                    compose.onNodeWithTag("editor-secondary-tab-$label").performScrollTo().performClick()
                    unchanged()
                }
                Panel.Canvas -> for (tab in CanvasTab.entries) {
                    compose.runOnIdle { state.value = state.value.copy(canvasTab = tab) }
                    unchanged()
                }
                else -> Unit
            }
        }
    }
}
