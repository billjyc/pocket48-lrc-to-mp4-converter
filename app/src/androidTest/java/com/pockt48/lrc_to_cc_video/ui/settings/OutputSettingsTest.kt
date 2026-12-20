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
    fun canEditDefaultPictureViaExportEntryAndSaveAValidatedFolder() {
        compose.onNodeWithText("设置").performClick()
        compose.onNodeWithText("默认导出设置").performScrollTo().performClick()
        compose.onNodeWithText("输出帧率").assertDoesNotExist()
        compose.onNodeWithText("24 FPS").assertDoesNotExist()
        // UX-06：默认导出设置只读展示摘要，不出现可编辑的比例/分辨率选项。
        compose.onNodeWithText("当前默认画面").assertExists()
        compose.onNodeWithText("8:3").assertDoesNotExist()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("前往默认画面设置").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("前往默认画面设置").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("默认画面").fetchSemanticsNodes().isNotEmpty()
        }
        select("8:3")
        select("960×360")
        compose.onNodeWithText("当前生效尺寸：960×360").performScrollTo().assertExists()
        // 保存按钮位于固定底栏，不在滚动容器内。
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("保存新项目默认样式").fetchSemanticsNodes()
                .any { !it.config.contains(SemanticsProperties.Disabled) }
        }
        compose.onNodeWithText("保存新项目默认样式").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("设置已保存。").fetchSemanticsNodes().isNotEmpty()
        }
        // 从默认画面返回后回到默认导出设置，摘要立即显示已保存新规格。
        compose.onNodeWithContentDescription("返回").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("960×360").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("8:3").performScrollTo().assertExists()
        compose.onNodeWithContentDescription("返回").performClick()
        // 首页只保留「默认画面」一行分辨率摘要；默认导出设置行仅说明格式与音轨。
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("960×360", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("MP4 · H.264 · 无音频").assertExists()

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
