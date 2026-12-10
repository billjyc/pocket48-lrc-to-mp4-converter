package com.pockt48.lrc_to_cc_video.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.pockt48.lrc_to_cc_video.MainActivity
import org.junit.Rule
import org.junit.Test

class ImportScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun pastingAnInvalidLinkDisplaysAnErrorOnTheForm() {
        val invalidLink = "lrc-without-a-web-address"
        val clipboard = compose.activity.getSystemService(ClipboardManager::class.java)
        val previous = compose.runOnIdle { clipboard.primaryClip }
        compose.runOnIdle { clipboard.setPrimaryClip(ClipData.newPlainText("LRC test", invalidLink)) }
        try {
            compose.onNodeWithText("粘贴链接").performClick()
            compose.onNodeWithText("粘贴").performClick()
            compose.onNodeWithText(invalidLink).assertExists()
            compose.onNodeWithText("读取链接").assertIsEnabled().performClick()
            val replace = compose.onAllNodesWithText("继续导入")
            if (replace.fetchSemanticsNodes().isNotEmpty()) compose.onNodeWithText("继续导入").performClick()
            val message = "请输入完整的 HTTP 或 HTTPS 文件链接"
            compose.waitUntil(5_000) { compose.onAllNodesWithText(message).fetchSemanticsNodes().size == 1 }
            compose.onNodeWithText(message).assertExists()
        } finally {
            compose.runOnIdle {
                if (previous == null) clipboard.clearPrimaryClip() else clipboard.setPrimaryClip(previous)
            }
        }
    }
}
