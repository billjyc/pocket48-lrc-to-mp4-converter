package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.model.CustomVideoTemplate
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TemplatePanelTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun trialBlocksSavingAndAllowsSwitchingCancelAndExplicitSizeSelection() {
        val base = EditorUiState(projectId = "p")
        val trial = TemplateTrial("p", 1, "a", 30, base.effectiveExportMode, base.style)
        val state = mutableStateOf(base.copy(trial = trial))
        val entries = listOf("a", "b").map { CustomVideoTemplate(it, it, VideoStyle(), 0L, 1L) }
        val events = mutableListOf<EditorUiEvent>()
        compose.setContent {
            Box(Modifier.requiredSize(320.dp, 200.dp)) {
                TemplatePanel(state.value, entries, { _, _ -> error("纯色无需图片") }) { events += it }
            }
        }
        compose.onNodeWithTag("template-new").assertDoesNotExist()
        compose.onNodeWithTag("template-overwrite").assertDoesNotExist()
        compose.onNodeWithTag("template-apply").assertIsNotEnabled()
        compose.onNodeWithTag("template-card-b").performClick()
        val size = VideoSize.PORTRAIT_MEDIUM
        compose.runOnIdle {
            assertEquals(EditorUiEvent.PreviewTemplate("b"), events.last())
            state.value = base.copy(trial = trial.copy(id = "b", loading = false, options = listOf(size)))
        }
        compose.onNodeWithTag("template-apply").assertIsNotEnabled()
        compose.onNodeWithText(size.toString()).assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(EditorUiEvent.SelectTrialSize(size), events.last())
            state.value = base.copy(trial = trial.copy(loading = false, description = "16:9 → 9:16",
                style = base.style.copy(size = size)))
        }
        compose.onNodeWithText("16:9 → 9:16").assertIsDisplayed()
        compose.onNodeWithTag("template-apply").performClick()
        compose.runOnIdle {
            assertEquals(EditorUiEvent.ConfirmTrial, events.last())
            state.value = base.copy(trial = trial.copy(loading = false, error = "无法读取模板"))
        }
        compose.onNodeWithText("无法读取模板").assertIsDisplayed()
        compose.onNodeWithTag("template-apply").assertIsNotEnabled()
        compose.onNodeWithTag("template-cancel").performClick()
        compose.runOnIdle { assertEquals(EditorUiEvent.CancelTrial, events.last()) }
    }

    @Test
    fun emptyLibraryCanSaveAndSameNameOverwriteRequiresExplicitIdAndConfirmation() {
        val templates = mutableStateOf(emptyList<CustomVideoTemplate>())
        val events = mutableListOf<EditorUiEvent>()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.3f)) {
                Box(Modifier.requiredSize(320.dp, 152.dp)) {
                    TemplatePanel(EditorUiState(), templates.value, { _, _ -> error("纯色无需图片") }) {
                        events += it
                    }
                }
            }
        }
        compose.onNodeWithTag("template-new").assertIsDisplayed().performClick()
        compose.onNodeWithText("完成").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("同名")
        compose.onNodeWithText("完成").performClick()
        compose.runOnIdle {
            assertEquals(listOf(EditorUiEvent.SaveVisualTemplate(null, "同名")), events)
            events.clear()
            templates.value = listOf("a", "b").map { CustomVideoTemplate(it, "同名", VideoStyle(), 0L, 1L) }
        }
        compose.onNodeWithTag("template-overwrite").performClick()
        compose.onNodeWithTag("template-card-b").performClick()
        compose.onNodeWithTag("template-overwrite-cancel").performClick()
        compose.runOnIdle { assertTrue(events.isEmpty()) }
        compose.onNodeWithTag("template-card-b").performClick()
        compose.onNodeWithTag("template-overwrite-confirm").performClick()
        compose.runOnIdle { assertEquals(listOf(EditorUiEvent.SaveVisualTemplate("b", "同名")), events) }
        compose.onNodeWithTag("template-card-a").performClick()
        compose.runOnIdle { assertEquals(EditorUiEvent.PreviewTemplate("a"), events.last()) }
    }
}
