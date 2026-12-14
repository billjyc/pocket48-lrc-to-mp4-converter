package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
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
        onGenerate: () -> Unit,
    ) {
        compose.setContent {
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
                    val old = editor.value
                    when (event) {
                        is EditorUiEvent.TextStyleChanged -> editor.value = old.copy(style = old.style.copy(text = event.value))
                        is EditorUiEvent.StyleChanged -> editor.value = old.copy(style = event.value)
                        is EditorUiEvent.ExportRangeChanged -> editor.value = old.copy(exportRange = event.value)
                        else -> Unit
                    }
                },
                onBack = {},
                onTemplate = {},
                onLibrary = {},
                loadImage = { _, _ -> error("Unexpected image request") },
                loadVideoThumbnail = { _, _ -> null },
                outputChoices = WorkspaceOutput(null, VideoSize.MEDIUM, emptyList(), setOf(VideoSize.MEDIUM)),
                onOutputRequest = {},
                onGenerate = onGenerate,
                onFullscreen = {},
            )
        }
    }

    private fun initialState() = listOf(Comment(1_000, "甲", "演示")).let { timeline ->
        EditorUiState(
            ready = true,
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(durationMs = 10_000),
            exportRange = ExportRange(startUs = 1_000_000L, endUs = 8_000_000L),
        )
    }

    @Test
    fun fourToolsOwnContentRememberTabsAndPreservePlayback() {
        val editor = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        var starts = 0
        showWorkspace(editor, playback) { starts++ }

        compose.runOnIdle { playback.toggle(editor.value.durationUs) }
        assertEquals(true, playback.playing)
        val monitorHeight = compose.onNodeWithTag("editor-fixed-monitor").fetchSemanticsNode().boundsInRoot.height

        // 一级工具只剩样式、视频、画面、时间，独立导出 Tab 已移除。
        listOf("Style", "Video", "Canvas", "Time").forEach {
            compose.onNodeWithTag("editor-tool-$it").assertExists()
            compose.onNodeWithTag("editor-tool-$it").assertHeightIsAtLeast(48.dp)
        }
        compose.onNodeWithTag("editor-tool-Output").assertDoesNotExist()
        compose.onNodeWithContentDescription("导出设置").assertDoesNotExist()
        compose.onNodeWithText("导出").assertDoesNotExist()

        // 样式：预设 → 字体 → 颜色，内容归属清晰。
        compose.onNodeWithText("配色预设").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("暖金奶油").performScrollTo().performClick()
        compose.onNodeWithTag("editor-secondary-tab-字体").performClick()
        compose.onNodeWithText("文字大小与字体").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("配色预设").assertDoesNotExist()
        compose.onNodeWithTag("editor-secondary-tab-颜色").performClick()
        compose.onNodeWithText("颜色与文字格式").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("文字大小与字体").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0xffffd477.toInt(), editor.value.style.nickname)
            assertEquals(0xfffff3de.toInt(), editor.value.style.bodyColor)
            assertEquals(1_700_000L, playback.timeUs())
            assertTrue(playback.playing)
            assertEquals(ExportRange(startUs = 1_000_000L, endUs = 8_000_000L), editor.value.exportRange)
        }

        // 视频：保持单一内容，不显示二级 Tab。
        compose.onNodeWithTag("editor-tool-Video").performClick()
        compose.onNodeWithTag("editor-secondary-tabs").assertDoesNotExist()

        // 切回样式，记忆上次选中的“颜色”Tab。
        compose.onNodeWithTag("editor-tool-Style").performClick()
        compose.onNodeWithText("颜色与文字格式").performScrollTo().assertIsDisplayed()

        // 画面：背景 / 比例 / 弹幕布局。
        compose.onNodeWithTag("editor-tool-Canvas").performClick()
        compose.onNodeWithText("纯色").performScrollTo().assertExists()
        compose.onNodeWithText("图片").assertExists()
        compose.onNodeWithText("弹幕展示区域").assertDoesNotExist()
        compose.onNodeWithTag("editor-secondary-tab-比例").performClick()
        compose.onNodeWithText("画面比例").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("弹幕展示区域").assertDoesNotExist()
        compose.onNodeWithTag("editor-secondary-tab-弹幕布局").performClick()
        compose.onNodeWithText("弹幕展示区域").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("最大可见条数").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("画面比例").assertDoesNotExist()

        compose.runOnIdle {
            assertEquals(1_700_000L, playback.timeUs())
            assertTrue(playback.playing)
        }

        compose.onNodeWithText("弹幕展示区域").performScrollTo().performClick()
        compose.onNodeWithContentDescription("纯色画面与弹幕选区", substring = true).performTouchInput {
            swipe(center + Offset(-width * .22f, -width * .10f), center + Offset(width * .22f, width * .10f))
        }
        compose.onNodeWithText("应用").performClick()
        compose.runOnIdle {
            assertNotEquals(NormalizedRect.Full, editor.value.style.solidRegion)
            // 进入选区编辑按既有行为暂停播放；恢复播放后继续验证 Tab 切换不重置播放状态。
            playback.toggle(editor.value.durationUs)
        }

        // 切回首画面工具时仍记忆“弹幕布局”。
        compose.onNodeWithTag("editor-tool-Time").performClick()
        compose.onAllNodesWithText("导出区间")[0].assertExists()
        compose.onNodeWithTag("editor-tool-Canvas").performClick()
        compose.onNodeWithText("最大可见条数").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("editor-tool-Time").performClick()

        // 时间：导出区间 / 时间同步，区间只保留一套控件。
        assertEquals(2, compose.onAllNodesWithText("导出区间").fetchSemanticsNodes().size)
        compose.onNodeWithText("起点").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("时间偏移", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("editor-secondary-tab-时间同步").performClick()
        compose.onNodeWithText("时间偏移", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("起点").assertDoesNotExist()

        compose.runOnIdle {
            assertEquals(1_700_000L, playback.timeUs())
            assertTrue(playback.playing)
            assertEquals(ExportRange(startUs = 1_000_000L, endUs = 8_000_000L), editor.value.exportRange)
            assertNotEquals(NormalizedRect.Full, editor.value.style.solidRegion)
        }
        assertEquals(monitorHeight, compose.onNodeWithTag("editor-fixed-monitor").fetchSemanticsNode().boundsInRoot.height, 0.5f)

        // 面板高度调整与折叠手柄保持可用。
        compose.onNodeWithContentDescription("调整参数面板高度").performClick().performClick()
        compose.onNodeWithTag("editor-parameters").assertDoesNotExist()
        compose.onNodeWithTag("editor-fixed-monitor").assertIsDisplayed()
        compose.onNodeWithTag("editor-tool-Style").performClick()
        compose.onNodeWithText("颜色与文字格式").performScrollTo().assertIsDisplayed()

        // 底部导出主按钮仍可触发导出。
        compose.onNodeWithContentDescription("导出弹幕视频").performClick()
        compose.runOnIdle { assertEquals(1, starts) }
    }

    @Test
    fun presetAndTextTargetCardsKeepEqualHeightWithoutLayoutShift() {
        val editor = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback) {}

        val presetTags = listOf("Gold", "Peach", "Champagne", "Pink", "Mint", "Forest").map { "editor-preset-$it" }
        fun heights(tags: List<String>) = tags.associateWith {
            compose.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot.height
        }
        val before = heights(presetTags)
        assertEquals(1, before.values.map { it.toInt() }.distinct().size)
        assertTrue(before.values.first() >= 48f)

        compose.onNodeWithTag("editor-preset-Forest").performScrollTo().performClick()
        compose.waitForIdle()
        val after = heights(presetTags)
        presetTags.forEach { assertEquals(before.getValue(it), after.getValue(it), 0.5f) }

        compose.onNodeWithTag("editor-secondary-tab-颜色").performScrollTo().performClick()
        val targetTags = listOf("editor-target-Nickname", "editor-target-Message")
        val targetBefore = heights(targetTags)
        assertEquals(targetBefore.getValue(targetTags[0]), targetBefore.getValue(targetTags[1]), 0.5f)

        // 昵称与正文卡片高度一致，切换编辑对象不引起布局跳动。
        compose.onNodeWithTag("editor-target-Nickname").performClick()
        compose.waitForIdle()
        val targetAfter = heights(targetTags)
        targetTags.forEach { assertEquals(targetBefore.getValue(it), targetAfter.getValue(it), 0.5f) }

        // 昵称斜体不影响正文格式，两份状态保持独立。
        compose.onNodeWithTag("editor-format-Italic").performScrollTo().performClick()
        compose.runOnIdle {
            assertTrue(editor.value.style.text.nicknameFormat.italic)
            assertNotEquals(true, editor.value.style.text.messageFormat.italic)
        }
    }

    @Test
    fun secondaryTabsStayReachableAt360And390DpWithLargeFont() {
        val editor = mutableStateOf(initialState())
        val playback = EditorPlayback(mutableLongStateOf(0L))
        var width by mutableStateOf(360.dp)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.6f)) {
                Box(Modifier.requiredWidth(width).fillMaxHeight()) {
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
                        onEvent = {},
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
            listOf("Style", "Video", "Canvas", "Time").forEach {
                compose.onNodeWithTag("editor-tool-$it").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            }

            // 样式二级 Tab 与内容均可触达，内容区独立滚动。
            compose.onNodeWithTag("editor-tool-Style").performClick()
            compose.onNodeWithTag("editor-secondary-tab-预设").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            compose.onNodeWithTag("editor-secondary-tab-颜色").performScrollTo().performClick()
            compose.onNodeWithText("颜色与文字格式").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("正在编辑", substring = true).performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("editor-fixed-monitor").assertIsDisplayed()

            // 画面二级 Tab 全部可触达。
            compose.onNodeWithTag("editor-tool-Canvas").performClick()
            compose.onNodeWithTag("editor-secondary-tab-背景").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            compose.onNodeWithTag("editor-secondary-tab-比例").performScrollTo().performClick()
            compose.onNodeWithText("画面比例").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("editor-secondary-tab-弹幕布局").performScrollTo().performClick()
            compose.onNodeWithText("弹幕展示区域").performScrollTo().assertIsDisplayed()

            // 时间二级 Tab 全部可触达。
            compose.onNodeWithTag("editor-tool-Time").performClick()
            compose.onNodeWithTag("editor-secondary-tab-导出区间").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            compose.onNodeWithTag("editor-secondary-tab-时间同步").performScrollTo().performClick()
            compose.onNodeWithText("时间偏移", substring = true).performScrollTo().assertIsDisplayed()
        }
    }
}
