package com.pockt48.lrc_to_cc_video.experiment

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper


import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 10.2 U4 冒烟：验证真实回放样本能否被 Media3 Transformer 直接处理。
 *
 * 两条独立结论：
 * 1. 拼接后的 MPEG-TS 能否**无损 transmux**（copy）为标准 MP4，且保留原始 PTS 空洞；
 * 2. Transformer 能否**直接吃 m3u8 URI**（A1 路线），即是否需要先下载拼接。
 *
 * 输入文件由 `adb` 推到 `cacheDir/smoke/joined.ts`，不在测试内下载，避免把网络波动混进结论。
 */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class TransformerReplaySmokeTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** 样本名由 `-e sample xxx.ts` 指定，默认全量拼接文件。 */
    private val sampleName: String
        get() = InstrumentationRegistry.getArguments()
            .getString("sample")
            ?.takeIf { it.isNotBlank() }
            ?: SAMPLE_TS

    @Test
    fun concatenatedTsTransmuxesAndKeepsPtsGap() {
        val input = File(context.cacheDir, sampleName)
        assumeTrue("缺少样本 $sampleName（需先 adb 推送到 cacheDir/smoke/）", input.isFile && input.length() > 0)

        val inputVideo = readTrack(input, "video/")
        val inputAudio = readTrack(input, "audio/")
        assertNotNull("样本缺少视频轨", inputVideo)
        assertNotNull("样本缺少音频轨", inputAudio)
        println("冒烟输入: ${input.length()} 字节, 视频=${inputVideo!!.summary}, 音频=${inputAudio!!.summary}")

        val output = File(context.cacheDir, "smoke/transmux.mp4").also { it.delete() }
        val startedAt = System.nanoTime()
        runTransformer(
            mediaItem = MediaItem.fromUri(Uri.fromFile(input)),
            output = output,
            timeoutSeconds = 600,
        )
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000

        assertTrue("未生成输出文件", output.isFile && output.length() > 0)
        val outVideo = readTrack(output, "video/")
        val outAudio = readTrack(output, "audio/")
        assertNotNull("输出缺少视频轨", outVideo)
        assertNotNull("输出缺少音频轨", outAudio)
        println(
            "冒烟输出: ${output.length()} 字节, 视频=${outVideo!!.summary}, " +
                "音频=${outAudio!!.summary}, 耗时=${elapsedMs}ms",
        )

        assertEquals("视频编码应为 H.264", MimeTypes.VIDEO_H264, outVideo.mime)
        assertEquals("音频编码应为 AAC", MimeTypes.AUDIO_AAC, outAudio!!.mime)
        assertEquals("分辨率应与源一致", inputVideo.width to inputVideo.height, outVideo.width to outVideo.height)
        assertEquals("帧数应逐帧一致（copy 不增删帧）", inputVideo.sampleCount, outVideo.sampleCount)
        assertEquals("音频帧数应一致", inputAudio.sampleCount, outAudio.sampleCount)
        assertTrue("时间戳应单调不减", outVideo.monotonic && outAudio.monotonic)

        val durationDriftMs = kotlin.math.abs(outVideo.durationUs - inputVideo.durationUs) / 1_000
        assertTrue("时长漂移 ${durationDriftMs}ms 超过 1s", durationDriftMs <= 1_000)
        assertEquals(
            "输出时长应保留源 PTS 空洞（约 ${inputVideo.durationUs / 1_000}ms），不得压实",
            inputVideo.durationUs / 1_000_000,
            outVideo.durationUs / 1_000_000,
        )

        val sizeDrift = kotlin.math.abs(outVideo.totalSampleBytes - inputVideo.totalSampleBytes).toDouble() /
            inputVideo.totalSampleBytes
        assertTrue("视频样本总字节漂移 ${"%.3f".format(sizeDrift)}，疑似发生重编码", sizeDrift <= 0.01)
        assertTrue(
            "耗时 ${elapsedMs}ms 接近实时时长，疑似走了重编码而非 transmux",
            elapsedMs < inputVideo.durationUs / 1_000,
        )
        println("结论A：拼接 TS → MP4 transmux 通过，字节漂移 ${"%.4f".format(sizeDrift)}，无重编码迹象")
    }

    @Test
    fun hlsUriDirectInputIsSupported() {
        // 当前依赖树不含 media3-exoplayer-hls；缺模块时失败原因不是「Transformer 不支持 HLS」，
        // 必须先排除，否则结论会被误读。
        val hlsModulePresent = runCatching {
            Class.forName("androidx.media3.exoplayer.hls.HlsMediaSource")
        }.isSuccess
        assumeTrue(
            "未引入 media3-exoplayer-hls，无法判定 A1 路线（直连 m3u8），本次跳过",
            hlsModulePresent,
        )
        val output = File(context.cacheDir, "smoke/hls-direct.mp4").also { it.delete() }
        val item = MediaItem.fromUri(SAMPLE_M3U8)
        val edited = EditedMediaItem.Builder(item)
            .setDurationUs(15_000_000)
            .build()
        val outcome = runCatching {
            runTransformer(mediaItem = item, edited = edited, output = output, timeoutSeconds = 300)
        }
        outcome.fold(
            onSuccess = {
                val video = readTrack(output, "video/")
                assertNotNull("HLS 直连输出缺少视频轨", video)
                println("结论B：m3u8 可直接作为 Transformer 输入，输出=${output.length()} 字节, 视频=${video!!.summary}")
            },
            onFailure = { error ->
                println("结论B：m3u8 直连输入不可用 → ${error::class.java.simpleName}: ${error.message}")
            },
        )
    }

    private fun runTransformer(
        mediaItem: MediaItem,
        edited: EditedMediaItem = EditedMediaItem.Builder(mediaItem).build(),
        output: File,
        timeoutSeconds: Long,
    ) {
        val latch = CountDownLatch(1)
        var failure: Throwable? = null
        val lastProgressMs = AtomicLong(-1)
        val mainHandler = Handler(Looper.getMainLooper())
        val polling = java.util.concurrent.atomic.AtomicBoolean(true)
        val applicationThread = { runnable: Runnable -> mainHandler.post(runnable) }
        val transformer = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .addListener(
                object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        latch.countDown()
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        failure = exportException
                        latch.countDown()
                    }
                },
            )
            .build()
        output.parentFile?.mkdirs()
        // Transformer 必须在应用线程（主线程）创建并操作，否则 getProgress 会抛 wrong thread。
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            transformer.start(edited, output.path)
            val poller = object : Runnable {
                override fun run() {
                    val snapshot = ProgressHolder()
                    if (transformer.getProgress(snapshot) == Transformer.PROGRESS_STATE_AVAILABLE) {
                        lastProgressMs.set(snapshot.progress / 1_000L)
                    }
                    println("进度 ${lastProgressMs.get()}ms")
                    if (polling.get()) mainHandler.postDelayed(this, 1_000)
                }
            }
            applicationThread(poller)
        }
        val deadline = System.currentTimeMillis() + timeoutSeconds * 1_000
        var lastSeen = -1L
        var stallSince = System.currentTimeMillis()
        while (!latch.await(1, TimeUnit.SECONDS)) {
            val now = lastProgressMs.get()
            if (now != lastSeen) {
                lastSeen = now
                stallSince = System.currentTimeMillis()
            }
            if (System.currentTimeMillis() - stallSince > 20_000) {
                // 不调用 Thread.getAllStackTraces()：主线程阻塞在 native 调用时会连转储一起挂住。
                println("!!! 进度停滞在 ${now}ms 超过 20s，输出=${output.length()} 字节，判定卡死")
                break
            }
            if (System.currentTimeMillis() > deadline) break
        }
        polling.set(false)
        mainHandler.removeCallbacksAndMessages(null)
        assertNull("Transformer 卡在 ${lastProgressMs.get()}ms 未完成", failure)
        if (!latch.await(1, TimeUnit.SECONDS)) {
            runCatching {
                InstrumentationRegistry.getInstrumentation().runOnMainSync { transformer.cancel() }
            }
            throw AssertionError("Transformer 未完成，最后进度 ${lastSeen}ms")
        }
        failure?.let { throw it }
    }

    private data class TrackInfo(
        val mime: String?,
        val width: Int,
        val height: Int,
        val sampleCount: Int,
        val durationUs: Long,
        val totalSampleBytes: Long,
        val monotonic: Boolean,
    ) {
        val summary: String
            get() = "$mime ${width}x$height samples=$sampleCount dur=${durationUs / 1_000}ms bytes=$totalSampleBytes"
    }

    private fun readTrack(file: File, prefix: String): TrackInfo? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith(prefix)) continue
                extractor.selectTrack(i)
                var samples = 0
                var bytes = 0L
                var lastPts = -1L
                var monotonic = true
                while (true) {
                    val size = extractor.getSampleSize()
                    if (size < 0) break
                    val time = extractor.getSampleTime()
                    if (time < 0) break
                    if (time < lastPts) monotonic = false
                    lastPts = time
                    bytes += size
                    samples++
                    if (!extractor.advance()) break
                }
                return TrackInfo(
                    mime = mime,
                    width = format.getInteger(MediaFormat.KEY_WIDTH, 0),
                    height = format.getInteger(MediaFormat.KEY_HEIGHT, 0),
                    sampleCount = samples,
                    durationUs = format.getLong(MediaFormat.KEY_DURATION, 0L),
                    totalSampleBytes = bytes,
                    monotonic = monotonic,
                )
            }
            return null
        } finally {
            extractor.release()
        }
    }

    private companion object {
        const val SAMPLE_TS = "smoke/joined.ts"
        const val SAMPLE_M3U8 =
            "https://idol-vod.48.cn/173539398/20261211/cy/1337961670523031552-7kvhvmt2oyn0sdgk7jhd.m3u8"
    }
}
