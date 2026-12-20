package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.pockt48.lrc_to_cc_video.MainActivity
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftStore
import java.net.ServerSocket
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 屏幕阅读器（TalkBack）走查的自动化部分：合并后的语义树是读屏软件的朗读来源，
 * 因此断言每个可点击节点都有可朗读文本，并打印实际朗读内容供人工核对。
 */
class ImportScreenAccessibilityTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun everyClickableNodeOnHomeHasASpokenLabel() {
        importLink()
        val nodes = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        val labels = nodes.map { node ->
            val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
            val description = node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ").orEmpty()
            (text.ifBlank { description }) to node.size
        }
        labels.forEach { (label, size) -> println("A11Y clickable: '$label' ${size.width}x${size.height}px") }
        val metrics = compose.activity.resources.displayMetrics
        println("A11Y density=${metrics.density} width=${metrics.widthPixels} height=${metrics.heightPixels}")
        val unlabeled = labels.filter { it.first.isBlank() }
        assertTrue("存在无可朗读文本的可点击节点：$unlabeled", unlabeled.isEmpty())
    }

    @Test
    fun recentProjectRowSpeaksItsNameAndEditMetaAsOneItem() {
        importLink()
        val row = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.Text)
                ?.joinToString(" ") { it.text }
                ?.contains("直播回放") == true
        }
        assertTrue("最近项目行未合并为一整行可点击项", row != null)
        val spoken = row!!.config[SemanticsProperties.Text].joinToString(" ") { it.text }
        println("A11Y recent row: '$spoken'")
        assertTrue("朗读内容缺少项目名：$spoken", spoken.contains("直播回放"))
        // 从真实活跃项目状态读取比例，不依赖可能被用户自定义的全局默认设置。
        val context = compose.activity.applicationContext
        val draft = runBlocking(Dispatchers.IO) {
            ProjectDraftStore(context, BackgroundImageFiles(context), Dispatchers.Default).restore()
        }
        val expectedAspect = checkNotNull(draft?.style?.size?.aspectLabel) { "测试项目缺少真实画面比例" }
        assertTrue("测试项目比例格式异常：$expectedAspect", Regex("\\d+:\\d+").matches(expectedAspect))
        assertTrue("朗读内容缺少项目比例 $expectedAspect：$spoken", spoken.endsWith("· $expectedAspect"))
        assertTrue("朗读内容缺少编辑时间：$spoken", spoken.contains("今天"))
    }

    @Test
    fun importSheetKeepsPrimaryActionInsideTheWindow() {
        compose.onNode(hasText("开始创作") and hasClickAction()).performScrollTo().performClick()
        // 弹层在独立窗口里，用语义根节点取窗口底部，避免依赖 activity 的可用高度。
        val windowBottom = compose.onAllNodes(isRoot()).fetchSemanticsNodes().maxOf { it.boundsInRoot.bottom }
        val action = compose.onNode(hasText("进入编辑器") and hasClickAction()).fetchSemanticsNode().boundsInRoot
        println("A11Y sheet windowBottom=$windowBottom action=$action")
        assertTrue("「进入编辑器」超出窗口底部：$action > $windowBottom", action.bottom <= windowBottom)
        assertTrue("「进入编辑器」下方缺少安全间距：$action", windowBottom - action.bottom >= 8f)
    }

    private fun importLink() {
        ServerSocket(0).use { server ->
            val request = FutureTask {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader()
                    while (!reader.readLine().isNullOrEmpty()) Unit
                    val body = "[00:01.000]Viewer\tReady".toByteArray()
                    val output = socket.getOutputStream()
                    output.write("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    output.write(body)
                }
            }
            thread(isDaemon = true) { request.run() }
            val address = "http://127.0.0.1:${server.localPort}/lrc"
            compose.onNode(hasText("开始创作") and hasClickAction()).performScrollTo().performClick()
            compose.onNode(hasSetTextAction()).performTextReplacement(address)
            compose.onNode(hasText("进入编辑器") and hasClickAction()).performClick()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithContentDescription("返回").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithContentDescription("返回").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesWithContentDescription("「直播回放」的项目操作").fetchSemanticsNodes().isNotEmpty()
            }
            request.get(5, TimeUnit.SECONDS)
        }
    }
}
