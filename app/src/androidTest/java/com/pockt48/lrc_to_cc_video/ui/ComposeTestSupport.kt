package com.pockt48.lrc_to_cc_video.ui

import android.app.Activity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.toSize
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * 将非懒加载纵向滚动容器滚动到目标节点完整位于容器视口内，并交由最近的嵌套滚动父节点对齐另一轴。
 *
 * `performScrollTo()` 只驱动目标节点最近的滚动父节点。当目标位于嵌套滚动容器内
 * （例如 `editor-parameters` 纵向面板中的横向二级 Tab）时，外层纵向容器不会滚动，
 * 在小屏或非 edge-to-edge 设备上目标会停留在完全裁剪状态。本方法使用语义 `ScrollBy`
 * 驱动外层容器，再通过 `performScrollTo()` 对齐嵌套滚动轴。
 *
 * 仅适用于目标节点已在语义树中的普通滚动容器；懒加载列表请使用 [scrollLazyListToNode]。
 */
fun ComposeTestRule.scrollContainerToNode(
    containerTag: String,
    target: SemanticsMatcher,
    maxSteps: Int = 6,
) {
    val container = onNodeWithTag(containerTag)
    var lastViewport = Rect.Zero
    var lastTarget = Rect.Zero
    repeat(maxSteps) { step ->
        waitForIdle()
        val containerNode = container.fetchSemanticsNode()
        lastViewport = containerNode.boundsInRoot
        val axis = containerNode.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
            ?: throw AssertionError("scrollContainerToNode: 容器 $containerTag 没有纵向滚动语义")
        val targetNode = onNode(target).fetchSemanticsNode(
            "scrollContainerToNode: 语义树中不存在目标节点 $target",
        )
        lastTarget = Rect(targetNode.positionInRoot, targetNode.size.toSize())
        val margin = minOf(24f, lastViewport.height / 8f)
        val dy = when {
            lastTarget.top < lastViewport.top + margin ->
                lastTarget.top - (lastViewport.top + margin)
            lastTarget.bottom > lastViewport.bottom - margin ->
                lastTarget.bottom - (lastViewport.bottom - margin)
            else -> 0f
        }
        if (dy == 0f) {
            // 外层纵向已对齐；若目标位于嵌套横向滚动容器内，由最近的滚动父节点完成对齐。
            onNode(target).performScrollTo()
            waitForIdle()
            val aligned = onNode(target).fetchSemanticsNode()
            val alignedRect = Rect(aligned.positionInRoot, aligned.size.toSize())
            val viewport = container.fetchSemanticsNode().boundsInRoot
            if (alignedRect.left < viewport.left || alignedRect.right > viewport.right ||
                alignedRect.top < viewport.top || alignedRect.bottom > viewport.bottom
            ) {
                throw AssertionError(
                    "scrollContainerToNode: 未能将 $target 完整滚入 $containerTag；" +
                        "viewport=$viewport target=$alignedRect",
                )
            }
            return
        }
        val before = axis.value()
        container.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, dy) }
        waitForIdle()
        val after = container.fetchSemanticsNode()
            .config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.value?.invoke()
        if (before == after) {
            throw AssertionError(
                "scrollContainerToNode: $containerTag 无法继续滚动（offset=$before）；" +
                    "viewport=$lastViewport target=$lastTarget step=${step + 1}",
            )
        }
    }
    throw AssertionError(
        "scrollContainerToNode: $maxSteps 步内未将 $target 滚入 $containerTag；" +
            "viewport=$lastViewport target=$lastTarget",
    )
}

/** 在懒加载列表中滚动到目标语义节点，确保尚未组合的条目进入组合后再断言。 */
fun ComposeTestRule.scrollLazyListToNode(
    listTag: String,
    target: SemanticsMatcher,
) {
    try {
        onNodeWithTag(listTag).performScrollToNode(target)
    } catch (e: AssertionError) {
        throw AssertionError("scrollLazyListToNode: 在懒加载列表 $listTag 中未找到目标 $target", e)
    }
    waitForIdle()
}

/** 在限定时间内等待目标节点进入可显示状态（裁剪后宽高均大于 0），超时后带诊断信息失败。 */
fun ComposeTestRule.waitUntilNodeDisplayed(
    target: SemanticsMatcher,
    timeoutMillis: Long = 5_000,
) {
    try {
        waitUntil(timeoutMillis) {
            onAllNodes(target).fetchSemanticsNodes(atLeastOneRootRequired = false).any { node ->
                node.boundsInRoot.width > 0f && node.boundsInRoot.height > 0f
            }
        }
    } catch (e: ComposeTimeoutException) {
        val observed = onAllNodes(target).fetchSemanticsNodes(atLeastOneRootRequired = false)
            .joinToString { "bounds=${it.boundsInRoot} size=${it.size}" }
            .ifEmpty { "语义树中不存在该节点" }
        throw AssertionError(
            "waitUntilNodeDisplayed: ${timeoutMillis}ms 内节点未显示 $target；observed=$observed",
            e,
        )
    }
}

/** 在限定时间内等待目标节点获得焦点，用于确认面板切换/全屏返回后的焦点恢复已执行。 */
fun ComposeTestRule.waitUntilNodeFocused(
    target: SemanticsMatcher,
    timeoutMillis: Long = 5_000,
) {
    try {
        waitUntil(timeoutMillis) {
            onAllNodes(target and isFocused())
                .fetchSemanticsNodes(atLeastOneRootRequired = false)
                .isNotEmpty()
        }
    } catch (e: ComposeTimeoutException) {
        val observed = onAllNodes(target).fetchSemanticsNodes(atLeastOneRootRequired = false)
            .joinToString { "focused=${it.config.getOrNull(SemanticsProperties.Focused)} bounds=${it.boundsInRoot}" }
            .ifEmpty { "语义树中不存在该节点" }
        throw AssertionError(
            "waitUntilNodeFocused: ${timeoutMillis}ms 内节点未获得焦点 $target；observed=$observed",
            e,
        )
    }
}

/**
 * 等待焦点恢复可能触发的软键盘完成显示后将其收起，避免 IME 动画与 inset 变化导致布局处于中间态。
 * 当前设备或场景不弹出软键盘（如硬件键盘）时在等待窗口后直接返回。
 */
fun ComposeTestRule.dismissSoftKeyboardIfShown(
    activity: Activity,
    appearTimeoutMillis: Long = 3_500,
    hideTimeoutMillis: Long = 3_000,
) {
    val decorView = activity.window.decorView
    fun isImeVisible(): Boolean = runOnUiThread {
        ViewCompat.getRootWindowInsets(decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true
    }
    if (!isImeVisible()) {
        try {
            waitUntil(appearTimeoutMillis) { isImeVisible() }
        } catch (_: ComposeTimeoutException) {
            // 未弹出软键盘（例如设备使用硬件键盘）时无需收起。
            waitForIdle()
            return
        }
    }
    repeat(3) {
        if (!isImeVisible()) {
            waitForIdle()
            return
        }
        runOnUiThread {
            WindowCompat.getInsetsController(activity.window, decorView).hide(WindowInsetsCompat.Type.ime())
        }
        try {
            waitUntil(hideTimeoutMillis) { !isImeVisible() }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("dismissSoftKeyboardIfShown: 软键盘未在 ${hideTimeoutMillis}ms 内收起", e)
        }
    }
    waitForIdle()
    if (isImeVisible()) {
        throw AssertionError("dismissSoftKeyboardIfShown: 软键盘仍然可见")
    }
}
