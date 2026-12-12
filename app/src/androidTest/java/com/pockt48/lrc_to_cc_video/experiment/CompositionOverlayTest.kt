package com.pockt48.lrc_to_cc_video.experiment

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.CommentRenderer
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Compare decoded text masks with the preview path using source time and unshifted rows. */
class CompositionOverlayTest {
    @Test
    fun matchesHistoricalRowsAndAnimation() {
        val args = InstrumentationRegistry.getArguments()
        val id = args.getString("compare104")
        assumeTrue(id != null)
        require(id!!.matches(Regex("[a-zA-Z0-9_]+")))
        val startUs = args.getString("startUs", "1012345").toLong()
        val offsetUs = args.getString("offsetMs", "250").toLong() * 1000
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val input = File(context.filesDir, "g104/$id-result.mp4")
        val rows = List(900) { Comment(it * 500L, "幕刻", "留言 $it") }
        val renderer = CommentRenderer(rows, VideoStyle(), 640, 720)
        val expected = Bitmap.createBitmap(640, 720, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(expected)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(input.path)
            val indices = if (args.getString("gap") == "yes") {
                listOf(0, 66, 75, 84, 100, 165, 210, 270)
            } else {
                listOf(0, 7, 9, 11, 15, 22, 45, 89)
            }
            for (index in indices) {
                val ptsUs = index * 1_000_000L / 30
                val sourceUs = startUs + ptsUs - offsetUs
                renderer.drawPrepared(canvas, renderer.prepare(sourceUs), Color.BLUE)
                val frame = checkNotNull(retriever.getFrameAtTime(ptsUs, MediaMetadataRetriever.OPTION_CLOSEST))
                try {
                    val score = maskOverlap(expected, frame)
                    Log.i("Gate104", "$id frame=$index overlap=$score")
                    check(score >= .80) { "$id frame=$index overlap=$score" }
                } finally {
                    frame.recycle()
                }
            }
        } finally {
            retriever.release()
            expected.recycle()
        }
    }

    private fun maskOverlap(expected: Bitmap, decoded: Bitmap): Double {
        val a = IntArray(640 * 720)
        val b = IntArray(a.size)
        expected.getPixels(a, 0, 640, 0, 0, 640, 720)
        decoded.getPixels(b, 0, 640, 640, 0, 640, 720)
        fun text(pixel: Int) = maxOf(Color.red(pixel), Color.green(pixel)) > 100
        var union = 0
        var intersection = 0
        for (i in a.indices) {
            if (text(a[i]) || text(b[i])) union++
            if (text(a[i]) && text(b[i])) intersection++
        }
        check(union > 0)
        return intersection.toDouble() / union
    }
}
