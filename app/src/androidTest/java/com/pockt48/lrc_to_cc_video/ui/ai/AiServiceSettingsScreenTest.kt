package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Rule
import org.junit.Test

/** Issue #120：设置页服务能力摘要必须与 capabilities 实际开放能力一致。 */
class AiServiceSettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(features: List<String>) {
        val state = AiWorkspaceUiState(
            session = AiSessionState.Active(AiTestStates.demoScope, 1_800_000_000_000L),
            capabilities = AiCapabilitiesState(AiTestStates.capabilities.copy(features = features)),
            login = AiLoginUi(serverInput = AiTestStates.server.baseUrl, username = "demo"),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiServiceSettingsSection(state = state, onEvent = {})
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun reanalysisClosedDoesNotShowReanalysisAvailable() {
        show(listOf("inline_danmaku", "highlights"))
        compose.onNodeWithText("服务能力：上传、分析、高光可用（重新推荐未开放）").assertExists()
    }

    @Test
    fun allCapabilitiesShowsReanalysisAvailable() {
        show(listOf("inline_danmaku", "highlights", "highlight_reanalysis", "highlight_review_budget"))
        compose.onNodeWithText("服务能力：上传、分析、高光与重新推荐可用").assertExists()
    }
}
