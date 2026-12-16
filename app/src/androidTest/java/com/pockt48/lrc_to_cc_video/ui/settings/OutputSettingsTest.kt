package com.pockt48.lrc_to_cc_video.ui.settings

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.pockt48.lrc_to_cc_video.MainActivity
import java.util.UUID
import org.junit.Rule
import org.junit.Test

class OutputSettingsTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun canEditExportDefaultsAndSaveAValidatedFolder() {
        compose.onNodeWithText("设置").performClick()
        compose.onNodeWithText("默认导出设置").performScrollTo().performClick()
        compose.onNodeWithText("输出帧率").assertDoesNotExist()
        compose.onNodeWithText("24 FPS").assertDoesNotExist()
        select("8:3")
        select("960×360")
        compose.onNodeWithContentDescription("返回").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("960×360").fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNodeWithText("存储管理").performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("../other")
        compose.onNodeWithText("保存文件夹").assertIsNotEnabled()
        val folder = "幕刻回放测试-${UUID.randomUUID().toString().take(8)}"
        compose.onNode(hasSetTextAction()).performTextReplacement(folder)
        select("保存文件夹")
        compose.onNodeWithContentDescription("返回").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("相册 · Movies/$folder").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("存储管理").performScrollTo().performClick()
        compose.onNodeWithText(folder).assertExists()
    }

    private fun select(label: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(label).fetchSemanticsNodes().any { !it.config.contains(SemanticsProperties.Disabled) }
        }
        compose.onNodeWithText(label).performScrollTo().performClick()
    }
}
