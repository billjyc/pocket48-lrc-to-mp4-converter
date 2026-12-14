package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 真机多点触控走查：覆盖报告里标注「仅有 JVM 几何测试」的手势路径。
 *
 * 画布尺寸由真机屏幕决定，因此所有触点都按画布比例计算，断言使用归一化坐标。
 */
class VideoRegionGestureTest {
    @get:Rule
    val compose = createComposeRule()

    private val tag = "video-region-editor"

    /** 与生产调用一致：手势预览不落盘，松手提交一次后回写区域。 */
    private class Host(initial: NormalizedRect = NormalizedRect(.2f, .2f, .8f, .8f)) {
        var selected by mutableStateOf(true)
        var region by mutableStateOf(initial)
        val previews = mutableListOf<NormalizedRect>()
        val commits = mutableListOf<NormalizedRect>()
    }

    private fun show(host: Host) {
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                VideoRegionEditorOverlay(
                    region = host.region,
                    selected = host.selected,
                    canvasWidth = 400.dp,
                    outputSize = VideoSize.LANDSCAPE_MEDIUM,
                    onSelectionChange = { host.selected = it },
                    onRegionPreview = { host.previews += it },
                    onRegionCommit = {
                        host.commits += it
                        host.region = it
                    },
                    modifier = Modifier.fillMaxSize().testTag(tag),
                )
            }
        }
    }

    @Test
    fun draggingInsideTheRegionPansWithoutChangingItsSize() {
        val host = Host()
        show(host)

        compose.onNodeWithTag(tag).performTouchInput {
            val start = center
            down(start)
            moveTo(start + Offset(width * .1f, 0f))
            up()
        }

        compose.runOnIdle {
            val committed = host.commits.single()
            assertTrue("拖动未产生预览", host.previews.isNotEmpty())
            assertEquals(.6f, committed.width, .01f)
            assertEquals(.6f, committed.height, .01f)
            assertEquals(.3f, committed.left, .01f)
            assertEquals(.2f, committed.top, .01f)
        }
    }

    @Test
    fun pinchingOutwardsScalesUpAroundTheGestureCentroid() {
        val host = Host()
        show(host)

        compose.onNodeWithTag(tag).performTouchInput {
            val middle = center
            down(0, middle + Offset(-40f, 0f))
            down(1, middle + Offset(40f, 0f))
            moveTo(0, middle + Offset(-80f, 0f))
            moveTo(1, middle + Offset(80f, 0f))
            up(0)
            up(1)
        }

        compose.runOnIdle {
            val committed = host.commits.single()
            assertTrue("双指外扩未放大：$committed", committed.width > .62f)
            assertEquals(
                "缩放中心必须保持在画布中心",
                .5f,
                (committed.left + committed.right) / 2f,
                .01f,
            )
            assertEquals(
                "提交必须等于松手前最后一次预览",
                host.previews.last(),
                committed,
            )
        }
    }

    @Test
    fun pinchingInwardsScalesDownAndKeepsTheCentroid() {
        val host = Host()
        show(host)

        compose.onNodeWithTag(tag).performTouchInput {
            val middle = center
            down(0, middle + Offset(-120f, 0f))
            down(1, middle + Offset(120f, 0f))
            moveTo(0, middle + Offset(-40f, 0f))
            moveTo(1, middle + Offset(40f, 0f))
            up(0)
            up(1)
        }

        compose.runOnIdle {
            val committed = host.commits.single()
            assertTrue("双指内收未缩小：$committed", committed.width < .58f)
            assertEquals(.5f, (committed.left + committed.right) / 2f, .01f)
            assertTrue("缩小后不得低于最小边长", committed.width >= NormalizedRect.MIN_SIDE)
        }
    }

    @Test
    fun draggingTheBottomRightHandleResizesFromTheOppositeCorner() {
        val host = Host()
        show(host)

        compose.onNodeWithTag(tag).performTouchInput {
            val handle = Offset(width * .8f, height * .8f)
            down(handle)
            moveTo(handle + Offset(width * .1f, height * .1f))
            up()
        }

        compose.runOnIdle {
            val committed = host.commits.single()
            assertEquals("左上角必须保持不动", .2f, committed.left, .01f)
            assertEquals("左上角必须保持不动", .2f, committed.top, .01f)
            assertTrue("右下角未跟随手柄：$committed", committed.right > .82f)
            assertTrue("右下角未跟随手柄：$committed", committed.bottom > .82f)
            assertEquals(
                "边角调整必须等比",
                committed.width,
                committed.height,
                .01f,
            )
        }
    }

    @Test
    fun switchingFromOneFingerToTwoFingersStopsPanning() {
        val host = Host()
        show(host)

        compose.onNodeWithTag(tag).performTouchInput {
            val middle = center
            down(0, middle)
            moveTo(0, middle + Offset(width * .05f, 0f))
            // 第二指加入后进入缩放，此后单指移动不得再平移区域。
            down(1, middle + Offset(-60f, 0f))
            moveTo(1, middle + Offset(-140f, 0f))
            moveTo(0, middle + Offset(width * .3f, 0f))
            up(1)
            moveTo(0, middle + Offset(width * .4f, 0f))
            up(0)
        }

        compose.runOnIdle {
            val committed = host.commits.single()
            assertTrue("双指后区域未缩放：$committed", committed.width >= .6f)
            assertTrue(
                "第二指加入后的单指移动仍平移了区域：$committed",
                committed.left < .45f,
            )
        }
    }

    @Test
    fun cancellingAGestureKeepsASingleConsistentCommit() {
        val host = Host()
        show(host)

        compose.onNodeWithTag(tag).performTouchInput {
            down(center)
            moveTo(center + Offset(width * .08f, 0f))
            cancel()
        }

        compose.runOnIdle {
            assertEquals("取消动作只能提交一次", 1, host.commits.size)
            assertEquals(
                "取消后必须提交最后一次预览，避免预览与已保存区域不一致",
                host.previews.last(),
                host.commits.single(),
            )
            assertEquals("取消后不得残留临时区域", host.commits.single(), host.region)
        }
    }

    @Test
    fun draggingNearTheCanvasEdgeSnapsToTheBorder() {
        val host = Host(NormalizedRect(.2f, .2f, .8f, .8f))
        show(host)

        compose.onNodeWithTag(tag).performTouchInput {
            val start = center
            down(start)
            // 右边缘被拖到 0.99（吸附阈值 0.02 内），松手应吸到画布右边。
            moveTo(start + Offset(width * .19f, 0f))
            up()
        }

        compose.runOnIdle {
            val committed = host.commits.single()
            assertEquals("右边缘应吸附到画布边界", 1f, committed.right, .001f)
            assertEquals("吸附只移动边缘，不改变尺寸", .6f, committed.width, .001f)
        }
    }

    @Test
    fun draggingBeyondTheCanvasKeepsAReachableEdgeAndClampsToIt() {
        val host = Host(NormalizedRect(.2f, .2f, .8f, .8f))
        show(host)

        compose.onNodeWithTag(tag).performTouchInput {
            val start = center
            down(start)
            moveTo(start + Offset(width * .9f, 0f))
            up()
        }

        compose.runOnIdle {
            val committed = host.commits.single()
            assertEquals("越界后必须保留 8% 可触达边缘", .08f, 1f - committed.left, .01f)
            assertEquals("尺寸在平移中不变", .6f, committed.width, .01f)
        }
    }

    /** 复刻 EditorWorkspaceScreen 的装配：预览直接回写 region，供实时预览使用。 */
    private fun showWithLivePreview(host: Host) {
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                VideoRegionEditorOverlay(
                    region = host.region,
                    selected = host.selected,
                    canvasWidth = 400.dp,
                    outputSize = VideoSize.LANDSCAPE_MEDIUM,
                    onSelectionChange = { host.selected = it },
                    onRegionPreview = {
                        host.previews += it
                        host.region = it
                    },
                    onRegionCommit = {
                        host.commits += it
                        host.region = it
                    },
                    modifier = Modifier.fillMaxSize().testTag(tag),
                )
            }
        }
    }

    @Test
    fun panIsNotAmplifiedByTheNumberOfMoveEvents() {
        val host = Host()
        showWithLivePreview(host)
        val node = compose.onNodeWithTag(tag)
        // 逐帧派发 MOVE：每帧之间强制重组，复刻真机触摸事件的节奏。
        node.performTouchInput { down(center) }
        compose.waitForIdle()
        node.performTouchInput { moveTo(center + Offset(width * .05f, 0f)) }
        compose.waitForIdle()
        node.performTouchInput { moveTo(center + Offset(width * .1f, 0f)) }
        compose.waitForIdle()
        node.performTouchInput { up() }
        compose.waitForIdle()

        compose.runOnIdle {
            val committed = host.commits.single()
            assertEquals("平移应等于手指位移，不得随 MOVE 事件数累积", .3f, committed.left, .02f)
            assertEquals("平移不改变尺寸", .6f, committed.width, .02f)
        }
    }
}
