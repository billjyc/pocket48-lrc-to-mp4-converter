package com.pockt48.lrc_to_cc_video.data.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.graphics.withSave
import com.pockt48.lrc_to_cc_video.domain.model.SpeechCue
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle

/** Preview prepares the same immutable layouts off the UI thread as the Media3 overlay. */
internal class SpeechRenderer(private val style: VideoStyle) {
    private val track = requireNotNull(style.speech)
    private var lastCue: SpeechCue? = null
    private var lastFrame: Frame? = null

    class Frame(
        private val outline: StaticLayout,
        private val fill: StaticLayout,
        private val left: Float,
        private val top: Float,
    ) {
        fun draw(canvas: Canvas) {
            canvas.withSave {
                translate(left, top)
                outline.draw(this)
                fill.draw(this)
            }
        }
    }

    fun prepare(sourceUs: Long): Frame? {
        val cue = track.at(sourceUs) ?: return null
        if (lastCue === cue) return lastFrame
        val sw = style.size.width.toFloat()
        val sh = style.size.height.toFloat()
        val region = style.videoRegion
        val left = maxOf(0f, region.left) * sw
        val right = minOf(1f, region.right) * sw
        val top = maxOf(0f, region.top) * sh
        val bottom = minOf(1f, region.bottom) * sh
        val width = ((right - left) * 0.92f).toInt().coerceAtLeast(1)
        val height = bottom - top
        var size = minOf(width / 12f, height * 0.058f).coerceAtLeast(1f)
        fun layout(stroke: Boolean): StaticLayout {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.DEFAULT_BOLD
                textSize = size
                color = if (stroke) Color.BLACK else Color.WHITE
                if (stroke) {
                    this.style = Paint.Style.STROKE
                    strokeWidth = size * 0.12f
                    strokeJoin = Paint.Join.ROUND
                }
            }
            return StaticLayout.Builder.obtain(cue.text, 0, cue.text.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setBreakStrategy(LineBreaker.BREAK_STRATEGY_BALANCED)
                    }
                }
                .build()
        }
        var fill = layout(false)
        val minimum = size * 0.65f
        while (size > minimum && (fill.lineCount > 2 || fill.height > height * 0.35f)) {
            size *= 0.9f
            fill = layout(false)
        }
        val comments = style.commentBounds
        val baseline = bottom - height * 0.07f
        val avoidComments = comments.top > top + height * 0.55f &&
            comments.left < right && comments.left + comments.width > left &&
            comments.top + comments.height > baseline - fill.height
        val end = if (avoidComments) minOf(baseline, comments.top - size * 0.35f) else baseline
        val frame = Frame(layout(true), fill, (left + right - width) / 2, maxOf(top, end - fill.height))
        lastCue = cue
        lastFrame = frame
        return frame
    }
}
