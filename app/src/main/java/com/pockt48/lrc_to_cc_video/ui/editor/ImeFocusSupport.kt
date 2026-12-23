package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity

/**
 * 输入框获得焦点或软键盘可见状态变化后，把节点滚动到父级滚动容器的可视区域。
 *
 * 工作台参数面板与输出规格浮层在键盘弹出时会收缩可用高度；仅依赖滚动位置恢复可能让
 * 当前输入框被裁剪。通过 `BringIntoViewRequester` 在布局稳定后的下一帧请求滚动，
 * 保证输入框与错误提示可见，同时不改变焦点和输入状态。
 */
@Composable
internal fun rememberImeAwareBringIntoView(focused: Boolean): BringIntoViewRequester {
    val requester = remember { BringIntoViewRequester() }
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var wasFocused by remember { mutableStateOf(false) }
    var wasImeVisible by remember { mutableStateOf(imeVisible) }
    LaunchedEffect(focused, imeVisible) {
        val newlyFocused = focused && !wasFocused
        val imeJustShown = imeVisible && !wasImeVisible
        wasFocused = focused
        wasImeVisible = imeVisible
        // 仅在首次/重新聚焦或键盘刚弹出时请求滚动；收起键盘恢复布局时不追加滚动，
        // 保持用户/必要滚动后的位置由 ScrollState 合法 clamp 恢复。
        if (focused && (newlyFocused || imeJustShown)) {
            // 等待本轮 IME/尺寸约束引起的布局完成后再请求滚动。
            withFrameNanos { }
            requester.bringIntoView()
        }
    }
    return requester
}
