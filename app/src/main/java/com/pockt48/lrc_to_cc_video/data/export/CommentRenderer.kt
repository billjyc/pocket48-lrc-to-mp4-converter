package com.pockt48.lrc_to_cc_video.data.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.icu.text.BreakIterator
import android.text.Layout
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.util.LruCache
import androidx.core.graphics.withClip
import java.util.Locale
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import kotlin.math.max
import kotlin.math.roundToInt

internal class CommentRenderer(
    private val comments: List<Comment>,
    private val style: VideoStyle,
    private val width: Int = style.size.width,
    private val height: Int = style.size.height,
) {
    private val inset = (18 * style.scale).roundToInt().coerceAtMost((width - 1) / 2)
    private val verticalPadding = (6 * style.scale).roundToInt()
    private var textStyle = style.text
    private var paint = textPaint(textStyle)
    private val maxTextHeight = height - inset - 2 * verticalPadding
    private var maxLines = lineLimit()
    private var visibleRows = rowLimit()
    private var timeline = RenderTimeline(comments, visibleRows.coerceAtLeast(1), style.animationMs * 1_000L)

    // Changes and measure operations run on the preview preparation coroutine.
    // Already emitted frames retain the paint and layouts from their own style.
    fun updateText(newText: DanmuTextStyle): Boolean {
        if (newText == textStyle) return false
        textStyle = newText
        paint = textPaint(newText)
        maxLines = lineLimit()
        val rows = rowLimit()
        if (rows != visibleRows) {
            visibleRows = rows
            timeline = RenderTimeline(comments, rows.coerceAtLeast(1), style.animationMs * 1_000L)
        }
        layouts.evictAll()
        return true
    }

    private fun textPaint(text: DanmuTextStyle) = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        color = text.messageColor
        typeface = when (text.family) {
            CommentFont.SansSerif -> Typeface.DEFAULT
            CommentFont.Serif -> Typeface.SERIF
            CommentFont.Monospace -> Typeface.MONOSPACE
        }
        textSize = text.fontSizePx * this@CommentRenderer.style.scale
    }

    private fun lineLimit() = (maxTextHeight / paint.fontSpacing).toInt().coerceAtLeast(1)

    private fun rowLimit(): Int {
        if (style.customBackground == null) return style.visible
        val minimumRow = max(style.row * style.scale, paint.fontSpacing + 2 * verticalPadding)
        return ((height - inset) / minimumRow).toInt().coerceIn(0, style.visible)
    }
    private val clusters by lazy(LazyThreadSafetyMode.NONE) { BreakIterator.getCharacterInstance(Locale.ROOT) }
    private val layouts = LruCache<Int, StaticLayout>(64)

    fun needsRedraw(previousUs: Long, currentUs: Long): Boolean = timeline.needsRedraw(previousUs, currentUs)

    data class PlacedRow(val layout: StaticLayout, val top: Float, val bottom: Float, val departure: Float)

    fun prepare(timeUs: Long): List<PlacedRow> = buildList {
        forEachPlacement(timeUs) { layout, top, bottom, departure ->
            add(PlacedRow(layout, top, bottom, departure))
        }
    }

    fun drawPrepared(canvas: Canvas, rows: List<PlacedRow>, background: Int) {
        if (background != TRANSPARENT) canvas.drawColor(background)
        canvas.withClip(inset.toFloat(), 0f, (width - inset).toFloat(), (height - inset).toFloat()) {
            for (row in rows) drawRow(this, row.layout, row.top, row.bottom, row.departure)
        }
    }

    fun draw(canvas: Canvas, timeUs: Long, background: Int = style.background) {
        if (background != TRANSPARENT) canvas.drawColor(background)
        canvas.withClip(inset.toFloat(), 0f, (width - inset).toFloat(), (height - inset).toFloat()) {
            forEachPlacement(timeUs) { layout, top, bottom, departure ->
                drawRow(this, layout, top, bottom, departure)
            }
        }
    }

    private inline fun forEachPlacement(timeUs: Long, place: (StaticLayout, Float, Float, Float) -> Unit) {
        if (visibleRows == 0 || width - 2 * inset <= 0) return
        val window = timeline.window(timeUs) ?: return
        val bottom = (height - inset).toFloat()
        var rowBottom = bottom
        for (index in window.enteringFrom..window.latestRow) {
            rowBottom += rowHeight(layout(index)) * (1 - timeline.progress(index, timeUs))
        }
        var placed = 0
        window.forEachRow { index ->
            if (style.customBackground != null && placed >= visibleRows) return@forEachRow
            if (rowBottom <= 0) return@forEachRow
            val layout = layout(index)
            val top = rowBottom - rowHeight(layout)
            if (top < bottom) {
                val replacement = index + visibleRows
                val departure = if (replacement <= window.latestRow) timeline.progress(replacement, timeUs) else 0f
                place(layout, top, rowBottom, departure)
                placed++
            }
            rowBottom = top
        }
    }

    private fun drawRow(canvas: Canvas, layout: StaticLayout, top: Float, bottom: Float, departure: Float) {
        val rowHeight = bottom - top
        canvas.withClip(inset.toFloat(), top + rowHeight * departure, (width - inset).toFloat(), bottom) {
            translate(inset.toFloat(), top + (rowHeight - layout.height) / 2)
            layout.draw(this)
        }
    }

    private fun rowHeight(layout: StaticLayout): Float =
        max(style.row * style.scale, (layout.height + 2 * verticalPadding).toFloat())

    private fun layout(index: Int): StaticLayout = layouts[index] ?: buildLayout(index).also { layouts.put(index, it) }

    private fun buildLayout(index: Int): StaticLayout {
        val (_, nickname, message) = comments[index]
        val name = prefix(nickname, MAX_LAYOUT_CHARS - 3)
        val body = prefix(message, MAX_LAYOUT_CHARS - name.length - 3)
        val text = SpannableString(buildString {
            if (name.isNotEmpty()) {
                append(name)
                if (name.length < nickname.length) append('…')
                append("：  ")
            }
            append(body)
            if (body.length < message.length) append('…')
        })
        if (name.isNotEmpty()) {
            val nameSpanEnd = name.length + if (name.length < nickname.length) 2 else 1
            text.setSpan(ForegroundColorSpan(textStyle.nicknameColor), 0, nameSpanEnd, 0)
            text.applyFormat(textStyle.nicknameFormat, 0, nameSpanEnd)
        }
        val bodyStart = if (name.isEmpty()) 0 else name.length + (if (name.length < nickname.length) 4 else 3)
        text.applyFormat(textStyle.messageFormat, bodyStart, text.length)
        val layout = measure(text, maxLines)
        if (layout.height <= maxTextHeight || layout.lineCount == 1) return layout
        val fitting = (0 until layout.lineCount).count { layout.getLineBottom(it) <= maxTextHeight }
        return measure(text, fitting.coerceAtLeast(1))
    }

    private fun SpannableString.applyFormat(format: TextFormat, start: Int, end: Int) {
        if (start >= end) return
        val typefaceStyle = (if (format.bold) Typeface.BOLD else Typeface.NORMAL) or
            (if (format.italic) Typeface.ITALIC else Typeface.NORMAL)
        if (typefaceStyle != Typeface.NORMAL) setSpan(StyleSpan(typefaceStyle), start, end, 0)
        if (format.underline) setSpan(UnderlineSpan(), start, end, 0)
    }

    private fun measure(text: CharSequence, lines: Int): StaticLayout =
        // Each layout owns its paint. Preview construction and drawing use separate threads.
        StaticLayout.Builder.obtain(text, 0, text.length, TextPaint(paint), width - 2 * inset)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.LTR)
            .setIncludePad(false)
            .setUseLineSpacingFromFallbacks(true)
            .setMaxLines(lines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

    private fun prefix(text: String, limit: Int): String {
        if (text.length <= limit) return text
        clusters.setText(text)
        return text.substring(0, clusters.preceding(limit + 1).coerceAtLeast(0))
    }

    companion object {
        private const val MAX_LAYOUT_CHARS = 4_096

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
