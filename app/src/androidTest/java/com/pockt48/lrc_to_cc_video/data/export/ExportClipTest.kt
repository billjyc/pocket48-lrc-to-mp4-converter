package com.pockt48.lrc_to_cc_video.data.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.job
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ExportClipTest {
    @Test
    fun solidExportKeepsCommentsInsideTheSelectedArea() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val style = VideoStyle(
            size = VideoSize.SMALL, durationMs = 1_000, background = Color.rgb(18, 24, 31),
            solidRegion = NormalizedRect(.5f, .4f, .9f, .9f),
        )
        val plan = PrepareExportUseCase()(
            listOf(Comment(100, "观众", "区域测试")), style, ExportRange(600_000, 900_000),
        )
        val file = File.createTempFile("solid-region-", ".mp4", context.cacheDir)
        val retriever = MediaMetadataRetriever()
        try {
            Mp4Exporter.encode(file, plan) {}
            retriever.setDataSource(file.path)
            val frame = checkNotNull(retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC))
            try {
                val region = style.commentBounds
                val mask = brightMask(frame)
                val bright = mask.indices.filter { mask[it] }
                assertTrue("Expected readable text, got ${bright.size} bright pixels", bright.size > 30)
                val horizontal = bright.minOf { it % frame.width }..bright.maxOf { it % frame.width }
                val vertical = bright.minOf { it / frame.width }..bright.maxOf { it / frame.width }
                assertTrue("Frame ${frame.width}×${frame.height}: text x=$horizontal y=$vertical, expected $region",
                    horizontal.first >= region.left && horizontal.last < region.right &&
                        vertical.first >= region.top && vertical.last < region.bottom)
            } finally {
                frame.recycle()
            }
        } finally {
            retriever.release()
            file.delete()
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun configuredFrameRateAndFolderReachThePublishedVideo() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val token = UUID.randomUUID().toString().take(8)
        val output = OutputPreferences(frameRateFps = 24, folder = "幕刻测试-$token")
        val plan = PrepareExportUseCase()(
            listOf(Comment(100, "观众", "测试")),
            VideoStyle(size = VideoSize.SMALL, durationMs = 1_000),
            output = output,
        )
        val file = File.createTempFile("output-preferences-", ".mp4", context.cacheDir)
        val gallery = MediaStoreVideos(context)
        var inserted: Uri? = null
        try {
            Mp4Exporter.encode(file, plan) {}
            val publisher = GalleryPublisher(context)
            val record = ExportJournal.Record(
                id = token, bytes = file.length(), outputName = "幕刻_20261211_100000_000_$token.mp4",
                folder = plan.outputFolder,
            )
            val saved = publisher.publish(file, record, coroutineContext.job) { inserted = it }
            assertEquals(saved, publisher.recover(record) as ExportState.Saved)
            val work = gallery.list().single { it.uri == saved.uri }
            assertTrue(work.folder.endsWith("Movies/${output.folder}"))
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, checkNotNull(inserted), null)
                assertEquals(1, extractor.trackCount)
                extractor.selectTrack(0)
                var frames = 0L
                while (extractor.sampleTime >= 0L) {
                    assertTrue(abs(extractor.sampleTime - plan.presentationTimeUs(frames++)) <= 12L)
                    extractor.advance()
                }
                assertEquals(24L, frames)
            } finally {
                extractor.release()
            }
        } finally {
            inserted?.let { uri ->
                if (!gallery.delete(uri.toString())) {
                    context.contentResolver.delete(uri, null, null)
                }
            }
            file.delete()
        }
    }

    @Test
    fun clipRestoresTheProjectFrameAndKeepsMuxedTimestampsRelative() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val style = VideoStyle(size = VideoSize.SMALL, durationMs = 4_000, background = Color.rgb(22, 23, 24))
        val timeline = listOf(
            Comment(100, "甲", "起点之前仍可见"),
            Comment(250, "乙", "第二条旧留言"),
            Comment(900, "丙", "片段里的留言"),
            Comment(1_651, "丁", "终点的留言"),
        )
        val startUs = 650_000L
        val range = ExportRange(startUs, 1_651_000L)
        val fullCanvas = Bitmap.createBitmap(style.size.width, style.size.height, Bitmap.Config.ARGB_8888)
        val fullRenderer = CommentRenderer(timeline, style)
        fullRenderer.draw(Canvas(fullCanvas), startUs)
        val original = brightMask(fullCanvas)
        fullCanvas.recycle()
        assertTrue(original.count { it } > 400)

        for (keepContext in listOf(true, false)) {
            val plan = PrepareExportUseCase()(timeline, style, range.copy(keepContext = keepContext))
            val file = File.createTempFile("phase9-segment-", ".mp4", context.cacheDir)
            try {
                Mp4Exporter.encode(file, plan) {}
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(file.path)
                    assertEquals(1, extractor.trackCount)
                    val track = extractor.getTrackFormat(0)
                    assertEquals(MediaFormat.MIMETYPE_VIDEO_AVC, track.getString(MediaFormat.KEY_MIME))
                    val muxedDurationUs = track.getLong(MediaFormat.KEY_DURATION)
                    assertTrue("Media metadata may round by a muxer timebase tick",
                        abs(plan.presentationEndUs - muxedDurationUs) <= 1_000L)
                    extractor.selectTrack(0)
                    var frame = 0L
                    while (extractor.sampleTime >= 0) {
                        assertTrue(abs(extractor.sampleTime - plan.presentationTimeUs(frame++)) <= 12L)
                        extractor.advance()
                    }
                    assertEquals(31L, frame)
                } finally {
                    extractor.release()
                }
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.path)
                    val first = checkNotNull(retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST))
                    val last = checkNotNull(retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST))
                    try {
                        val actual = brightMask(first)
                        if (keepContext) {
                            val shared = actual.indices.count { actual[it] && original[it] }
                            assertTrue("The clip should show the full project's first-frame text",
                                shared.toDouble() / original.count { it } >= .82)
                        } else {
                            assertEquals(0, actual.count { it })
                        }
                        assertTrue("The later comment should be visible before the endpoint", brightMask(last).any { it })
                    } finally {
                        first.recycle()
                        last.recycle()
                    }
                } finally {
                    retriever.release()
                }
            } finally {
                file.delete()
            }
        }
    }

    private fun brightMask(bitmap: Bitmap): BooleanArray {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return BooleanArray(pixels.size) { Color.red(pixels[it]) > 145 && Color.green(pixels[it]) > 145 }
    }
}
