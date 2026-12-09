package com.pockt48.lrc_to_cc_video.data.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize

internal class BackgroundComposition(background: CustomBackground, size: VideoFrameSize) {
    private val fit = background.image.fit(size)
    private val destination = RectF(fit.left, fit.top, fit.right, fit.bottom)
    private val filter = Paint(Paint.FILTER_BITMAP_FLAG)
    val region = fit.project(background.region)

    fun drawBackground(canvas: Canvas, image: Bitmap) {
        canvas.drawColor(Color.BLACK)
        canvas.drawBitmap(image, null, destination, filter)
    }
}
