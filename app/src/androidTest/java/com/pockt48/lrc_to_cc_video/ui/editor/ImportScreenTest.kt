package com.pockt48.lrc_to_cc_video.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.pockt48.lrc_to_cc_video.MainActivity
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftStore
import com.pockt48.lrc_to_cc_video.data.settings.RecentImportStore
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import java.net.ServerSocket
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ImportScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun creationUsesOnlyLinksAndTemplatesAreReachedFromHome() {
        compose.onNodeWithText("本地文件").assertDoesNotExist()
        compose.onNodeWithText("我的模板").assertExists()
        compose.onNodeWithText("设置").performClick()
        compose.onNodeWithText("创作偏好").assertExists()
        compose.onNodeWithText("我的模板").assertDoesNotExist()
        compose.onNodeWithText("创作").performClick()
        compose.onNodeWithText("导入直播链接").performScrollTo().performClick()
        compose.onNodeWithText("读取链接").assertExists()
        compose.onNodeWithText("选择本地 LRC").assertDoesNotExist()
    }

    @Test
    fun recentProjectMenuRenamesAndDeletesTheSelectedRow() {
        ServerSocket(0).use { server ->
            val requests = FutureTask {
                repeat(2) {
                    server.accept().use { socket ->
                        val reader = socket.getInputStream().bufferedReader()
                        while (!reader.readLine().isNullOrEmpty()) Unit
                        val body = "[00:01.000]Viewer\tReady".toByteArray()
                        val output = socket.getOutputStream()
                        output.write("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                        output.write(body)
                    }
                }
            }
            thread(isDaemon = true) { requests.run() }
            val address = "http://127.0.0.1:${server.localPort}"
            importLink("$address/first.lrc")
            val recentHeading = compose.onNodeWithText("最近项目").fetchSemanticsNode().boundsInRoot
            val templatesHeading = compose.onNodeWithText("我的模板").fetchSemanticsNode().boundsInRoot
            assertTrue(recentHeading.top < templatesHeading.top)
            compose.onNodeWithText("继续创作").assertDoesNotExist()
            compose.onNodeWithText("当前项目").assertDoesNotExist()
            compose.onAllNodesWithText("直播回放")[0].performScrollTo().performClick()
            compose.onNodeWithContentDescription("返回").performClick()

            compose.onNodeWithContentDescription("「直播回放」的项目操作").performScrollTo().performClick()
            compose.onNode(hasText("重命名") and hasAnyAncestor(isPopup())).performClick()
            submitName("第一场直播")
            compose.waitUntil(10_000) { compose.onAllNodesWithText("第一场直播").fetchSemanticsNodes().size == 1 }

            importLink("$address/second.lrc")
            compose.onNodeWithContentDescription("「第一场直播」的项目操作").performScrollTo().performClick()
            compose.onNode(hasText("重命名") and hasAnyAncestor(isPopup())).performClick()
            submitName("第一场回放")
            compose.waitUntil(10_000) { compose.onAllNodesWithText("第一场回放").fetchSemanticsNodes().size == 1 }
            compose.onNodeWithContentDescription("「第一场回放」的项目操作").performScrollTo().performClick()
            compose.onNodeWithText("删除").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("第一场回放").fetchSemanticsNodes().isEmpty() }
            val entries = runBlocking { RecentImportStore(compose.activity.applicationContext).list() }
            assertFalse(entries.any { it.source == CommentSource.Link("$address/first.lrc") })
            assertTrue(entries.any { it.source == CommentSource.Link("$address/second.lrc") })

            val currentMenu = compose.onNodeWithContentDescription("「直播回放」的项目操作")
            currentMenu.performScrollTo().performClick()
            compose.onNodeWithText("删除").performClick()
            compose.onNodeWithText("删除「直播回放」？").assertExists()
            compose.onNodeWithText("取消").performClick()
            currentMenu.assertExists()

            currentMenu.performClick()
            compose.onNodeWithText("删除").performClick()
            compose.onNodeWithText("删除").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithContentDescription("「直播回放」的项目操作").fetchSemanticsNodes().isEmpty()
            }
            val context = compose.activity.applicationContext
            runBlocking {
                assertFalse(RecentImportStore(context).list().any {
                    it.source == CommentSource.Link("$address/second.lrc")
                })
                assertNull(ProjectDraftStore(context, BackgroundImageFiles(context), Dispatchers.Default).restore())
            }
            requests.get(1, TimeUnit.SECONDS)
        }
    }

    private fun importLink(address: String) {
        compose.onNodeWithText("导入直播链接").performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement(address)
        compose.onNodeWithText("读取链接").performClick()
        compose.onNodeWithText("替换当前项目？").assertDoesNotExist()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithContentDescription("返回").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("返回").performClick()
    }

    private fun submitName(name: String) {
        compose.onNode(hasSetTextAction()).performTextReplacement(name)
        compose.onNodeWithText("完成").performClick()
    }

    @Test
    fun pastingAnInvalidLinkDisplaysAnErrorOnTheForm() {
        val invalidLink = "lrc-without-a-web-address"
        val clipboard = compose.activity.getSystemService(ClipboardManager::class.java)
        val previous = compose.runOnIdle { clipboard.primaryClip }
        compose.runOnIdle { clipboard.setPrimaryClip(ClipData.newPlainText("LRC test", invalidLink)) }
        try {
            compose.onNodeWithText("导入直播链接").performClick()
            compose.onNodeWithText("粘贴").performClick()
            compose.onNodeWithText(invalidLink).assertExists()
            compose.onNodeWithText("读取链接").assertIsEnabled().performClick()
            compose.onNodeWithText("替换当前项目？").assertDoesNotExist()
            val message = "请输入完整的直播分享链接或 LRC 文件链接"
            compose.waitUntil(5_000) { compose.onAllNodesWithText(message).fetchSemanticsNodes().size == 1 }
            compose.onNodeWithText(message).assertExists()
        } finally {
            compose.runOnIdle {
                if (previous == null) clipboard.clearPrimaryClip() else clipboard.setPrimaryClip(previous)
            }
        }
    }
}
