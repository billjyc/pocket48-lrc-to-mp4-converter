package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.pockt48.lrc_to_cc_video.MainActivity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AiHomeIntegrationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun clickAction(text: String) {
        compose.onNode(hasText(text) and hasClickAction()).performClick()
        compose.waitForIdle()
    }

    private fun clickScrollableAction(text: String) {
        compose.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test
    fun homeShowsOneCreationEntryAlongsideTasksAndTemplates() {
        compose.onNodeWithText("AI 直播创作").assertDoesNotExist()
        compose.onNodeWithText("导入本地视频").assertDoesNotExist()
        compose.onNodeWithText("开始创作").assertExists()
        compose.onNodeWithText("分析任务").performScrollTo().assertExists()
        compose.onNodeWithText("我的模板").performScrollTo().assertExists()
        // 保留三个一级导航，不新增第四个 AI Tab。
        compose.onNodeWithText("创作").assertExists()
        compose.onNodeWithText("作品").assertExists()
        compose.onNodeWithText("设置").assertExists()
        compose.onNodeWithText("AI").assertDoesNotExist()
    }

    @Test
    fun creationSheetOffersBothSourcesWithoutASeparateModeChoice() {
        clickScrollableAction("开始创作")
        compose.onNodeWithText("直播链接或 ID").assertExists()
        compose.onNodeWithText("进入编辑器").assertExists()
        compose.onNodeWithText("导入本地视频").assertExists()
        compose.onNodeWithText("选择本地 LRC").assertDoesNotExist()
    }

    @Test
    fun loginPageOpensFromHomeTaskCardAndSystemBackReturnsHome() {
        clickScrollableAction("登录")
        compose.onNodeWithText("登录分析服务").assertExists()
        compose.onNodeWithText("暂不登录，继续普通创作").assertExists()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("开始创作").assertExists()
        compose.onNodeWithText("登录分析服务").assertDoesNotExist()
    }

    @Test
    fun aiSettingsSectionIsReachedFromExistingSettingsAndDoesNotReplaceOtherGroups() {
        clickAction("设置")
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("AI 服务").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("AI 服务").performScrollTo().assertExists()
        compose.onNodeWithText("外观").assertExists()
        clickScrollableAction("AI 服务地址与账号")
        compose.onNodeWithText("服务与账号").assertExists()
        compose.onNodeWithText("隐私与缓存").assertExists()
        compose.onNodeWithText("未登录").assertExists()
        compose.onNodeWithText("OSS 长期密钥和 AI API Key 由服务器管理，不在客户端输入或保存。").assertExists()
        assertTrue(compose.onAllNodesWithText("外观").fetchSemanticsNodes().isEmpty())
    }
}
