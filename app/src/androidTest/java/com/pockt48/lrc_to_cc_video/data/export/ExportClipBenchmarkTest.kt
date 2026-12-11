package com.pockt48.lrc_to_cc_video.data.export

import android.media.MediaExtractor
import android.os.Bundle
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
class ExportClipBenchmarkTest {
    @Test
    fun measuresASelectedRangeOnTheSameSixMinuteTimeline() = runBlocking {
        val arguments = InstrumentationRegistry.getArguments()
        val mode = arguments.getString("phase9Range")
        assumeTrue(mode != null)
        val range = when (mode) {
            "full" -> ExportRange()
            "early" -> ExportRange(15_000_000, 75_000_000)
            "late" -> ExportRange(285_000_000, 345_000_000)
            "five" -> ExportRange(45_000_000, 345_000_000)
            "long" -> ExportRange()
            else -> error("Unknown benchmark range: $mode")
        }
        val expectedFrames = when (mode) {
            "full" -> 10_800L
            "five" -> 9_000L
            "long" -> 54_000L
            else -> 1_800L
        }
        val minutes = if (mode == "long") 30 else 6
        val timeline = List(minutes * 30) { index ->
            Comment(index * 2_000L + 400, "观众 ${index % 9}", "直播片段测试 · Clip export ${index % 7} 🍋")
        }
        val style = VideoStyle(
            size = benchmarkSize(arguments.getString("phase9Size")), durationMs = minutes * 60_000,
        )
        val plan = PrepareExportUseCase()(timeline, style, range)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val file = File.createTempFile("phase9-benchmark-", ".mp4", instrumentation.targetContext.cacheDir)
        try {
            val started = SystemClock.elapsedRealtime()
            var firstOutputMs: Long? = null
            Mp4Exporter.encode(file, plan) {
                if (firstOutputMs == null) firstOutputMs = SystemClock.elapsedRealtime() - started
            }
            val elapsedMs = SystemClock.elapsedRealtime() - started
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.path)
                extractor.selectTrack(0)
                assertEquals(0L, extractor.sampleTime)
                var frameCount = 0L
                while (extractor.sampleTime >= 0L) {
                    frameCount++
                    extractor.advance()
                }
                assertEquals(expectedFrames, frameCount)
                instrumentation.sendStatus(0, Bundle().apply {
                    putString("phase9Benchmark", "$mode,$elapsedMs,$firstOutputMs,$frameCount,${file.length()}")
                })
            } finally {
                extractor.release()
            }
        } finally {
            file.delete()
        }
    }

    private fun benchmarkSize(name: String?): VideoSize = when (name) {
        null -> VideoSize.SMALL
        "1280x480" -> VideoSize.MEDIUM
        "1280x720" -> VideoSize.LANDSCAPE_MEDIUM
        "1920x1080" -> VideoSize.LANDSCAPE_LARGE
        else -> error("Unknown benchmark size: $name")
    }
}
