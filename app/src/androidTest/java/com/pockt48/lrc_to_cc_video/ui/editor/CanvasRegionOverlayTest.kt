package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.videoContentBounds
import com.pockt48.lrc_to_cc_video.domain.model.videoRegionBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CanvasRegionOverlayTest {
    @get:Rule
    val compose = createComposeRule()

    private val output = VideoSize.LANDSCAPE_MEDIUM
    private val portrait = OutputSpecOverlayFixtures.availableVideo().metadata.copy(
        displayWidth = 720, displayHeight = 1280, rotationDegrees = 90,
    )
    private var style by mutableStateOf(VideoStyle(size = output))
    private var drag by mutableStateOf<VideoStyle?>(null)
    private val previews = mutableListOf<VideoStyle>()
    private val commits = mutableListOf<VideoStyle>()

    // 直接核对渲染矩形。选框函数对完全移出画布的历史区域有回退，不能用来判断视频是否可见。
    private fun content(value: VideoStyle) = videoContentBounds(
        videoRegionBounds(value.videoRegion, output.width, output.height),
        portrait.displayWidth, portrait.displayHeight, value.videoFitMode,
    )

    private fun show(mode: VideoFitMode = VideoFitMode.Fit) {
        style = style.copy(videoFitMode = mode)
        compose.setContent {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                // 两侧预留触摸空间，允许在屏幕内把手指拖过画布边界。
                Box(Modifier.fillMaxWidth(.6f).aspectRatio(output.ratio).background(Color.Black)) {
                    CanvasRegionOverlay(
                        base = style,
                        preview = drag ?: style,
                        video = true,
                        metadata = portrait,
                        onDrag = {
                            drag = it
                            if (it != null) previews += it
                        },
                        commit = {
                            style = it
                            commits += it
                        },
                    )
                }
            }
        }
    }

    @Test
    fun fitIgnoresDragsStartingInEitherSideMarginEvenWhenCrossingTheVideo() {
        show()
        val canvas = compose.onNodeWithTag("canvas_region")
        for (x in listOf(.12f, .88f)) {
            canvas.performTouchInput {
                down(Offset(width * x, center.y))
                moveTo(center)
                up()
            }
        }
        compose.runOnIdle {
            assertTrue("从 Fit 留白起拖不应触发临时预览", previews.isEmpty())
            assertTrue("从 Fit 留白起拖不应写入布局", commits.isEmpty())
        }
    }

    @Test
    fun fitKeepsTheVideoReachableAtTheLimitAndIgnoresTheRemainingBlankArea() {
        show()
        val canvas = compose.onNodeWithTag("canvas_region")
        canvas.performTouchInput {
            down(center)
            moveTo(center + Offset(width * .75f, 0f))
            up()
        }
        compose.runOnIdle {
            val video = content(commits.single())
            assertEquals("极限平移须保留视频本身的可抓取边缘",
                output.width * NormalizedRect.MIN_VISIBLE, output.width - video.left, 1f)
        }
        canvas.performTouchInput {
            down(Offset(width * .75f, center.y))
            moveTo(center)
            up()
        }
        compose.runOnIdle { assertEquals("越界后留白也不能拖动", 1, commits.size) }
        canvas.performTouchInput {
            down(Offset(width * .96f, center.y))
            moveTo(center)
            up()
        }
        compose.runOnIdle {
            assertEquals(2, commits.size)
            assertTrue("应能从可见边缘拖回视频", content(commits.last()).right <= output.width)
        }
    }

    @Test
    fun fitCornerScalesTheLayoutAroundTheOppositeVideoCorner() {
        show()
        val initial = content(style)
        compose.onNodeWithTag("canvas_region").performTouchInput {
            val corner = Offset(width * initial.right / output.width, height * .99f)
            down(corner)
            moveTo(corner - Offset(width * initial.width / output.width / 2f, height * .5f))
            up()
        }
        compose.runOnIdle {
            val saved = commits.single()
            assertEquals("保留切换到 Crop 所需的原布局宽高比", .5f, saved.videoRegion.width, .01f)
            assertEquals(.5f, saved.videoRegion.height, .01f)
            assertEquals(initial.left, content(saved).left, 1f)
            assertEquals(initial.top, content(saved).top, 1f)
        }
    }

    @Test
    fun fitSnapsAndDrawsTheVideoOutlineDuringPreviewThenCommitsOnlyOnRelease() {
        show()
        val canvas = compose.onNodeWithTag("canvas_region")
        canvas.performTouchInput {
            down(center)
            moveTo(center + Offset(width * .15f, 0f))
        }
        compose.waitForIdle()
        canvas.performTouchInput { moveTo(center + Offset(width * .335f, 0f)) }
        val video = compose.runOnIdle {
            assertTrue(commits.isEmpty())
            content(checkNotNull(drag)).also {
                assertEquals("右侧应按视频边缘吸附", output.width.toFloat(), it.right, 1f)
            }
        }
        val pixels = canvas.captureToImage().toPixelMap()
        val leftPx = (video.left * pixels.width / output.width).toInt()
        assertTrue("拖动中的选框左边应与视频对齐",
            (leftPx - 1..leftPx + 1).any { pixels[it, pixels.height / 2].green > .5f })
        canvas.performTouchInput { up() }
        compose.runOnIdle {
            assertNull(drag)
            assertEquals(previews.last(), commits.single())
        }
    }

    @Test
    fun cropStillAcceptsDragsAcrossTheFullLayoutWidth() {
        show(VideoFitMode.Crop)
        compose.onNodeWithTag("canvas_region").performTouchInput {
            down(Offset(width * .12f, center.y))
            moveTo(Offset(width * .32f, center.y))
            up()
        }
        compose.runOnIdle {
            val saved = commits.single()
            assertEquals(VideoFitMode.Crop, saved.videoFitMode)
            assertEquals(.2f, saved.videoRegion.left, .001f)
            assertEquals(1f, saved.videoRegion.width, .001f)
            assertEquals(1f, saved.videoRegion.height, .001f)
        }
    }
}
