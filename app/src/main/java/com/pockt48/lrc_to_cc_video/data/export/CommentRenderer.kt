package com.pockt48.lrc_to_cc_video.data.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.util.LruCache
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import kotlin.math.max
import kotlin.math.roundToInt

internal class CommentRenderer(
    private val comments: List<Comment>,
    private val style: VideoStyle,
) {
    private val width = style.size.width
    private val height = style.size.height
    private val inset = (18 * style.scale).roundToInt()
    private val verticalPadding = (6 * style.scale).roundToInt()
    private val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xffe4e9e1.toInt()
        textSize = this@CommentRenderer.style.font * this@CommentRenderer.style.scale
    }
    private val lineHeight = paint.fontSpacing
    private val maxLines = ((height - inset - 2 * verticalPadding) / lineHeight).toInt()
    private val layouts = LruCache<Int, StaticLayout>(64)

    fun needsRedraw(previousUs: Long, currentUs: Long): Boolean {
        if (previousUs < 0) return true
        val latest = lastIndexAt(currentUs)
        return latest >= 0 && (
            comments[latest].timeMs * 1000 > previousUs ||
                previousUs < (comments[latest].timeMs + style.animationMs) * 1000
            )
    }

    fun draw(canvas: Canvas, timeUs: Long, background: Int = style.background) {
        canvas.drawColor(background)
        val latest = lastIndexAt(timeUs)
        if (latest < 0) return

        val settled = lastIndexAt(timeUs - style.animationMs * 1000L)
        val first = max(0, settled - style.visible + 1)
        val bottom = (height - inset).toFloat()
        var rowBottom = bottom
        // Unfinished entries add only their own easing displacement to the scroll.
        for (index in settled + 1..latest) {
            rowBottom += rowHeight(layout(index)) * (1 - progress(index, timeUs))
        }

        canvas.save()
        canvas.clipRect(inset.toFloat(), 0f, (width - inset).toFloat(), bottom)
        for (index in latest downTo first) {
            val layout = layout(index)
            val rowHeight = rowHeight(layout)
            val top = rowBottom - rowHeight
            if (rowBottom <= 0) break
            if (top < bottom) {
                val replacement = index + style.visible
                val departure = if (replacement <= latest) progress(replacement, timeUs) else 0f
                canvas.save()
                canvas.clipRect(inset.toFloat(), top + rowHeight * departure, (width - inset).toFloat(), rowBottom)
                canvas.translate(inset.toFloat(), top + (rowHeight - layout.height) / 2)
                layout.draw(canvas)
                canvas.restore()
            }
            rowBottom = top
        }
        canvas.restore()
    }

    private fun lastIndexAt(timeUs: Long): Int {
        var low = 0
        var high = comments.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (comments[mid].timeMs * 1000 <= timeUs) low = mid + 1 else high = mid
        }
        return low - 1
    }

    private fun progress(index: Int, timeUs: Long): Float {
        val fraction = ((timeUs - comments[index].timeMs * 1000) / (style.animationMs * 1000f))
            .coerceIn(0f, 1f)
        return fraction * fraction * (3 - 2 * fraction)
    }

    private fun rowHeight(layout: StaticLayout): Float =
        max(style.row * style.scale, (layout.height + 2 * verticalPadding).toFloat())

    private fun layout(index: Int): StaticLayout = layouts[index] ?: run {
        val (_, name, message) = comments[index]
        val text = SpannableString(if (name.isEmpty()) message else "$name：  $message")
        if (name.isNotEmpty()) {
            text.setSpan(ForegroundColorSpan(style.nickname), 0, name.length + 1, 0)
            text.setSpan(StyleSpan(Typeface.BOLD), 0, name.length + 1, 0)
        }
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width - 2 * inset)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(android.text.TextDirectionHeuristics.LTR)
            .setIncludePad(false)
            .setMaxLines(maxLines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build().also { layouts.put(index, it) }
    }

    companion object {
        fun drawMockBackground(canvas: Canvas, width: Int, height: Int) {
            val brush = android.graphics.Paint()
            brush.shader = android.graphics.LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                0xff233c35.toInt(), 0xff102522.toInt(), android.graphics.Shader.TileMode.CLAMP,
            )
            canvas.drawPaint(brush)
        }

        const val TRANSPARENT = Color.TRANSPARENT
    }
}
