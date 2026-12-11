package com.pockt48.lrc_to_cc_video.data.export.engine

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.util.Size
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.domain.model.BackgroundImage
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.CustomBackground
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.TextFormat
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 9.2 生产引擎双实现回归。
 *
 * 通过 [ExportEngine] 接缝直接驱动 `LegacyExportEngine` 与 `Media3ExportEngine`，
 * 校验两者在相同 [ExportPlan] 下的分辨率、帧率、时长、轨道、画面布局与进度契约。
 * 只读生产代码，不修改任何状态。
 */
@OptIn(markerClass = [UnstableApi::class])
@LargeTest
@RunWith(AndroidJUnit4::class)
class ExportEngineParityTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val legacy = LegacyExportEngine()
    private val media3 = Media3ExportEngine(context)
    private val images by lazy { BackgroundImageFiles(context) }

    @Test
    fun legacyEngineStillProducesValidVideo() {
        val plan = plan(durationMs = 8_000)
        val output = cacheFile("legacy")
        try {
            runBlocking { legacy.encode(output, plan, null) {} }
            assertVideoContract(output, plan, "旧引擎")
        } finally {
            output.delete()
        }
    }

    @Test
    fun media3EngineMatchesLegacyAcrossSizes() {
        for (size in listOf(VideoSize.MEDIUM, VideoSize.LANDSCAPE_MEDIUM, VideoSize.LANDSCAPE_LARGE)) {
            val plan = plan(durationMs = 8_000, size = size)
            val baseline = cacheFile("baseline")
            val candidate = cacheFile("media3")
            try {
                runBlocking { legacy.encode(baseline, plan, null) {} }
                runBlocking { media3.encode(candidate, plan, null) {} }
                assertVideoContract(baseline, plan, "旧引擎$size")
                assertVideoContract(candidate, plan, "Media3$size")

                val frameA = frameAt(baseline, 3_000_000)
                val frameB = frameAt(candidate, 3_000_000)
                try {
                    assertEquals("输出宽不一致 $size", frameA.width, frameB.width)
                    assertEquals("输出高不一致 $size", frameA.height, frameB.height)
                    val boxA = textBox(frameA, plan.style.background)
                    val boxB = textBox(frameB, plan.style.background)
                    assertNotNull("旧引擎在 $size 未绘制弹幕", boxA)
                    assertNotNull("Media3 在 $size 未绘制弹幕", boxB)
                    val drift = maxOf(
                        abs(boxA!!.left - boxB!!.left), abs(boxA.top - boxB.top),
                        abs(boxA.right - boxB.right), abs(boxA.bottom - boxB.bottom),
                    )
                    assertTrue("$size 文字区域偏移 ${drift}px 超过 4px：$boxA vs $boxB", drift <= 4)
                    val diff = meanAbsDiff(frameA, frameB)
                    assertTrue("$size 平均像素差 $diff 过高", diff < 12.0)
                    println(
                        "parity size=$size drift=${drift}px meanDiff=$diff " +
                            "baseline=${baseline.length()} media3=${candidate.length()} " +
                            "ratio=${"%.3f".format(candidate.length().toDouble() / baseline.length())}",
                    )
                } finally {
                    frameA.recycle()
                    frameB.recycle()
                }
            } finally {
                baseline.delete()
                candidate.delete()
            }
        }
    }

    @Test
    fun media3EngineHonoursNonZeroStartOffset() {
        val plan = plan(durationMs = 8_000, startUs = 120_000_000)
        val output = cacheFile("offset")
        try {
            runBlocking { media3.encode(output, plan, null) {} }
            assertVideoContract(output, plan, "Media3 非零起点")
            val frame = frameAt(output, 500_000)
            try {
                // 起点 120s 后仍应命中时间轴上的弹幕；若偏移被重复应用则画面只剩背景色。
                assertNotNull("非零起点未绘制弹幕，时间映射可能重复应用偏移", textBox(frame, plan.style.background))
            } finally {
                frame.recycle()
            }
            println("media3 offset startUs=${plan.clip.startUs} durationUs=${durationUsOf(output)}")
        } finally {
            output.delete()
        }
    }

    @Test
    fun media3EngineRendersCustomBackgroundInsideRegion() {
        val size = VideoSize.LANDSCAPE_MEDIUM
        val imageColor = 0xFF123456.toInt()
        val image = backgroundImage(size, imageColor)
        val region = NormalizedRect(0.1f, 0.2f, 0.9f, 0.8f)
        val style = VideoStyle(
            size = size,
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xffffffff.toInt()),
            customBackground = CustomBackground(image, region, "回归背景"),
        )
        val plan = ExportPlan(timeline(8_000), style, ExportClip(0, 8_000_000, true, VideoStyle.FPS))
        val output = cacheFile("custom-bg")
        try {
            runBlocking { media3.encode(output, plan, images) {} }
            assertVideoContract(output, plan, "Media3 自定义背景")
            val frame = frameAt(output, 3_000_000)
            try {
                val bounds = style.commentBounds
                assertTrue("区域投影为空：$bounds", bounds.width > 0 && bounds.height > 0)
                assertTrue(
                    "区域外背景色被改动：${Integer.toHexString(frame.getPixel(4, 4))}",
                    colorDistance(frame.getPixel(4, 4), imageColor) <= 24,
                )
                assertNotNull("区域内未绘制弹幕", textBoxIn(frame, imageColor, bounds.left, bounds.top, bounds.right, bounds.bottom))
            } finally {
                frame.recycle()
            }
            println("media3 custom background bounds=${style.commentBounds}")
        } finally {
            output.delete()
            images.delete(image.id)
        }
    }

    @Test
    fun media3EngineProgressIsMonotonicAndBounded() {
        val plan = plan(durationMs = 20_000)
        val output = cacheFile("progress")
        val reports = mutableListOf<Int>()
        try {
            runBlocking { media3.encode(output, plan, null) { reports.add(it) } }
            assertVideoContract(output, plan, "Media3 进度")
            assertTrue("未上报进度", reports.isNotEmpty())
            assertTrue("进度越界：$reports", reports.all { it in 0..100 })
            assertTrue("进度非单调：$reports", reports.zipWithNext().all { (a, b) -> b >= a })
            println("media3 progress reports=${reports.size} max=${reports.max()} values=$reports")
        } finally {
            output.delete()
        }
    }

    @Test
    fun media3EngineCancelLeavesNoOutput() {
        val plan = plan(durationMs = 60_000, size = VideoSize.LANDSCAPE_LARGE)
        val output = cacheFile("cancel")
        try {
            runBlocking {
                val job = launch { media3.encode(output, plan, null) {} }
                delay(3_000)
                job.cancel()
                job.join()
                assertTrue("取消后任务仍存活", job.isCancelled)
            }
            val trace = mutableListOf<String>()
            repeat(25) { step ->
                trace.add("t=${step * 200}ms size=${if (output.exists()) output.length() else -1}")
                if (step < 24) Thread.sleep(200)
            }
            println("media3 cancel trace=$trace")
            assertFalse("取消后 5 秒内仍残留输出文件：${output.length()} 字节", output.exists())
            val leftovers = context.cacheDir.listFiles()
                ?.filter { it.name.startsWith(output.nameWithoutExtension) && it.length() > 0 }
                .orEmpty()
            assertTrue("取消后残留缓存文件：$leftovers", leftovers.isEmpty())
            println("media3 cancel: outputExists=${output.exists()}")
        } finally {
            output.delete()
        }
    }

    /** 30 分钟长片稳定性；只在显式执行本方法时运行。 */
    @Test
    fun bothEnginesAgreeOnFontFamilyAndTextFormats() {
        for (font in CommentFont.entries) {
            for (format in listOf(TextFormat(), TextFormat(bold = true, italic = true, underline = true))) {
                val style = VideoStyle(
                    size = VideoSize.MEDIUM,
                    background = 0xff00ff00.toInt(),
                    text = DanmuTextStyle(
                        fontSizePx = 34,
                        family = font,
                        nicknameColor = 0xffffffff.toInt(),
                        messageColor = 0xff000000.toInt(),
                        nicknameFormat = format,
                        messageFormat = format,
                    ),
                    solidRegion = NormalizedRect(0.05f, 0.1f, 0.95f, 0.9f),
                )
                val plan = ExportPlan(timeline(6_000), style, ExportClip(0, 6_000_000, true, VideoStyle.FPS))
                val baseline = cacheFile("font")
                val candidate = cacheFile("font")
                try {
                    runBlocking { legacy.encode(baseline, plan, null) {} }
                    runBlocking { media3.encode(candidate, plan, null) {} }
                    val frameA = frameAt(baseline, 2_000_000)
                    val frameB = frameAt(candidate, 2_000_000)
                    try {
                        val boxA = textBox(frameA, style.background)
                        val boxB = textBox(frameB, style.background)
                        assertNotNull("$font/$format 旧引擎未绘制弹幕", boxA)
                        assertNotNull("$font/$format Media3 未绘制弹幕", boxB)
                        val drift = maxOf(
                            abs(boxA!!.left - boxB!!.left), abs(boxA.top - boxB.top),
                            abs(boxA.right - boxB.right), abs(boxA.bottom - boxB.bottom),
                        )
                        assertTrue("$font/$format 文字区域偏移 ${drift}px 超过 4px：$boxA vs $boxB", drift <= 4)
                        val diff = meanAbsDiff(frameA, frameB)
                        assertTrue("$font/$format 平均像素差 $diff 过高", diff < 12.0)
                        println("font parity family=$font format=$format drift=${drift}px meanDiff=$diff")
                    } finally {
                        frameA.recycle()
                        frameB.recycle()
                    }
                } finally {
                    baseline.delete()
                    candidate.delete()
                }
            }
        }
    }

    @Test
    fun bothEnginesAgreeOnCustomBackgroundWithOffset() {
        val size = VideoSize.LANDSCAPE_LARGE
        val imageColor = 0xFF3355AA.toInt()
        val image = backgroundImage(size, imageColor)
        val region = NormalizedRect(0.12f, 0.18f, 0.88f, 0.82f)
        val style = VideoStyle(
            size = size,
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xffffffff.toInt()),
            customBackground = CustomBackground(image, region, "模板草稿"),
        )
        val plan = ExportPlan(
            timeline(38_000),
            style,
            ExportClip(30_000_000, 38_000_000, true, VideoStyle.FPS),
        )
        val baseline = cacheFile("tpl")
        val candidate = cacheFile("tpl")
        try {
            runBlocking { legacy.encode(baseline, plan, images) {} }
            runBlocking { media3.encode(candidate, plan, images) {} }
            assertVideoContract(baseline, plan, "旧引擎模板草稿")
            assertVideoContract(candidate, plan, "Media3 模板草稿")
            val frameA = frameAt(baseline, 2_000_000)
            val frameB = frameAt(candidate, 2_000_000)
            try {
                assertTrue(
                    "旧引擎区域外背景被改动",
                    colorDistance(frameA.getPixel(4, 4), imageColor) <= 24,
                )
                assertTrue(
                    "Media3 区域外背景被改动",
                    colorDistance(frameB.getPixel(4, 4), imageColor) <= 24,
                )
                assertNotNull("旧引擎区域内未绘制弹幕", textBox(frameA, imageColor))
                assertNotNull("Media3 区域内未绘制弹幕", textBox(frameB, imageColor))
                val diff = meanAbsDiff(frameA, frameB)
                assertTrue("模板草稿平均像素差 $diff 过高", diff < 12.0)
                println("template parity size=$size offset=30s meanDiff=$diff")
            } finally {
                frameA.recycle()
                frameB.recycle()
            }
        } finally {
            baseline.delete()
            candidate.delete()
            images.delete(image.id)
        }
    }

    @Test
    fun media3EngineHandlesOneAndFiveMinuteRanges() {
        for (minutes in listOf(1, 5)) {
            val plan = plan(durationMs = minutes * 60_000)
            val output = cacheFile("range")
            val startedAt = System.currentTimeMillis()
            try {
                runBlocking { media3.encode(output, plan, null) {} }
                assertVideoContract(output, plan, "Media3 ${minutes}min")
                println(
                    "media3 range minutes=$minutes elapsedMs=${System.currentTimeMillis() - startedAt} " +
                        "bytes=${output.length()}",
                )
            } finally {
                output.delete()
            }
        }
    }

    @Test
    fun media3EngineSurvivesThirtyMinutes() {
        val plan = plan(durationMs = 30 * 60_000)
        val output = cacheFile("long")
        val startedAt = System.currentTimeMillis()
        try {
            runBlocking { media3.encode(output, plan, null) {} }
            assertVideoContract(output, plan, "Media3 30 分钟")
            val elapsedMs = System.currentTimeMillis() - startedAt
            println(
                "media3 30min: elapsedMs=$elapsedMs bytes=${output.length()} " +
                    "peakHeapKb=${Runtime.getRuntime().totalMemory() / 1024}",
            )
        } finally {
            output.delete()
        }
    }

    private fun plan(durationMs: Int, size: VideoSize = VideoSize.MEDIUM, startUs: Long = 0) = ExportPlan(
        timeline(startUs + durationMs.toLong()),
        VideoStyle(
            size = size,
            background = 0xff00ff00.toInt(),
            text = DanmuTextStyle(nicknameColor = 0xffffffff.toInt(), messageColor = 0xff000000.toInt()),
            solidRegion = NormalizedRect(0.05f, 0.1f, 0.95f, 0.9f),
        ),
        ExportClip(startUs, startUs + durationMs * 1_000L, true, VideoStyle.FPS),
    )

    private fun timeline(durationMs: Long): List<Comment> = List((durationMs / 2_000).toInt()) { index ->
        Comment(index * 2_000L + 400, "观众 ${index % 7}", "回归样例 Clip $index · 中英混排 Aa 测试")
    }

    private fun assertVideoContract(file: File, plan: ExportPlan, label: String) {
        assertTrue("$label 未生成输出", file.isFile && file.length() > 0)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            val width = retriever.intValue(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val height = retriever.intValue(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val rotation = retriever.intValue(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            val expected = if (rotation % 180 == 0) {
                Size(plan.style.size.width, plan.style.size.height)
            } else {
                Size(plan.style.size.height, plan.style.size.width)
            }
            assertEquals("$label 宽度不符", expected.width, width)
            assertEquals("$label 高度不符", expected.height, height)
            assertEquals("$label 旋转角应为 0", 0, rotation)
            val actualUs = durationUsOf(file)
            val frameDurationUs = 1_000_000L / plan.frameRateFps
            assertTrue(
                "$label 时长 ${actualUs}us 与期望 ${plan.clip.durationUs}us 偏差超过 1 帧",
                abs(actualUs - plan.clip.durationUs) <= frameDurationUs + 1,
            )
        } finally {
            retriever.release()
        }
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            val video = (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
            val videoTrack = video.firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
            assertNotNull("$label 缺少视频轨道", videoTrack)
            assertEquals("$label 视频编码应为 H.264", MediaFormat.MIMETYPE_VIDEO_AVC, videoTrack!!.getString(MediaFormat.KEY_MIME))
            assertTrue(
                "$label 不应包含音轨",
                video.none { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true },
            )
        } finally {
            extractor.release()
        }
    }

    private fun durationUsOf(file: File): Long {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            return retriever.intValue(MediaMetadataRetriever.METADATA_KEY_DURATION).toLong() * 1_000
        } finally {
            retriever.release()
        }
    }

    private fun backgroundImage(size: VideoSize, color: Int): BackgroundImage {
        val directory = File(context.noBackupFilesDir, "background-images")
        check(directory.isDirectory || directory.mkdirs() || directory.isDirectory) { "无法创建背景图片目录" }
        val id = "draft-${UUID.randomUUID()}"
        val file = File(directory, id)
        val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(color)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
        return BackgroundImage(id, size.width, size.height)
    }

    private fun cacheFile(prefix: String) = File(context.cacheDir, "parity-$prefix-${System.nanoTime()}.mp4")

    private fun MediaMetadataRetriever.intValue(key: Int): Int = extractMetadata(key)?.toIntOrNull() ?: -1

    private fun frameAt(file: File, timeUs: Long): Bitmap {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            return checkNotNull(retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST))
        } finally {
            retriever.release()
        }
    }

    private fun colorDistance(a: Int, b: Int): Int = maxOf(
        abs(Color.red(a) - Color.red(b)),
        abs(Color.green(a) - Color.green(b)),
        abs(Color.blue(a) - Color.blue(b)),
    )

    private data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int)

    private fun textBox(frame: Bitmap, background: Int): Box? =
        textBoxIn(frame, background, 0, 0, frame.width, frame.height)

    private fun textBoxIn(frame: Bitmap, background: Int, left: Int, top: Int, right: Int, bottom: Int): Box? {
        val width = frame.width
        val pixels = IntArray(width * frame.height)
        frame.getPixels(pixels, 0, width, 0, 0, width, frame.height)
        var minX = width
        var minY = frame.height
        var maxX = -1
        var maxY = -1
        for (y in top.coerceAtLeast(0) until bottom.coerceAtMost(frame.height)) {
            for (x in left.coerceAtLeast(0) until right.coerceAtMost(width)) {
                if (colorDistance(pixels[y * width + x], background) <= 24) continue
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        return if (maxX < 0) null else Box(minX, minY, maxX, maxY)
    }

    private fun meanAbsDiff(a: Bitmap, b: Bitmap): Double {
        val width = a.width
        val height = a.height
        val pixelsA = IntArray(width * height)
        val pixelsB = IntArray(width * height)
        a.getPixels(pixelsA, 0, width, 0, 0, width, height)
        b.getPixels(pixelsB, 0, width, 0, 0, width, height)
        var sum = 0.0
        for (index in pixelsA.indices) {
            sum += abs(Color.red(pixelsA[index]) - Color.red(pixelsB[index]))
            sum += abs(Color.green(pixelsA[index]) - Color.green(pixelsB[index]))
            sum += abs(Color.blue(pixelsA[index]) - Color.blue(pixelsB[index]))
        }
        return sum / (pixelsA.size * 3.0)
    }
}
