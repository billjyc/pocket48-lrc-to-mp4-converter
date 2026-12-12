package com.pockt48.lrc_to_cc_video.experiment

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.replay.NativeMp4Remuxer
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 10.2 三路线对比之「MediaExtractor + MediaMuxer」路线：验证 [NativeMp4Remuxer]
 * 对真实回放拼接 TS 的无重编码 remux。
 */
@RunWith(AndroidJUnit4::class)
class NativeMp4RemuxerTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val sampleName: String
        get() = InstrumentationRegistry.getArguments()
            .getString("sample")
            ?.takeIf { it.isNotBlank() }
            ?: "smoke/joined.ts"

    /** 样本既可以是 cacheDir 相对路径，也可以是 `/data/local/tmp/…` 绝对路径（adb push 样本）。 */
    private val inputFile: File
        get() {
            val name = sampleName
            return if (name.startsWith("/")) File(name) else File(context.cacheDir, name)
        }

    @Test
    fun nativeRemuxProducesValidMp4() = runBlocking {
        val input = inputFile
        assumeTrue("缺少样本 $sampleName", input.isFile && input.length() > 0)

        val inputVideo = readTrack(input, "video/")
        val inputAudio = readTrack(input, "audio/")
        assertNotNull("样本缺少视频轨", inputVideo)
        println("Native 输入: ${input.length()} 字节, 视频=${inputVideo!!.summary}, 音频=${inputAudio?.summary}")

        val output = File(context.cacheDir, "smoke/native-remux.mp4").also { it.delete() }
        val startedAt = System.nanoTime()
        val result = NativeMp4Remuxer().remux(input, output, onProgress = {})
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000

        assertTrue("未生成输出文件", output.isFile && output.length() > 0)
        val outVideo = readTrack(output, "video/")
        val outAudio = readTrack(output, "audio/")
        assertNotNull("输出缺少视频轨", outVideo)
        println(
            "Native 输出: ${output.length()} 字节, 视频=${outVideo!!.summary}, 音频=${outAudio?.summary}, " +
                "耗时=${elapsedMs}ms, 结果=${result}",
        )

        // 帧数口径：TS 源经 MediaExtractor 与 FFmpeg 读出的 sample/frame 数不同（TS AAC 会被 MediaExtractor
        // 合并多个 frame）。remux 是否丢帧由 NativeMp4Remuxer 内部 verify（probe 与输出 sample 数一致）保证；
        // 此处仅打印源/输出帧数对比，以时长与音画同步为正确性判据。
        println(
            "帧数对比: 视频 ${inputVideo.sampleCount}→${outVideo.sampleCount}, " +
                "音频 ${inputAudio?.sampleCount}→${outAudio?.sampleCount}",
        )
        val driftMs = kotlin.math.abs(outVideo.durationUs - inputVideo.durationUs) / 1_000
        // 源 TS 经 MediaExtractor 读出的 KEY_DURATION 不含内容空洞（样本 B 约 4s 空洞），
        // 而输出 MP4 按墙钟保留空洞，故允许 ≤5s 漂移。
        assertTrue("时长漂移 ${driftMs}ms 超过 5s", driftMs <= 5_000)
        println(
            "结论B：MediaExtractor+MediaMuxer remux 通过，耗时 ${elapsedMs}ms，" +
                "轨道 ${result.tracks.joinToString { "${it.mime}:${it.sampleCount}" }}",
        )
    }

    private data class TrackSummary(
        val mime: String?,
        val width: Int,
        val height: Int,
        val sampleCount: Int,
        val durationUs: Long,
    ) {
        val summary: String
            get() = "$mime ${width}x$height samples=$sampleCount dur=${durationUs / 1_000}ms"
    }

    private fun readTrack(file: File, prefix: String): TrackSummary? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith(prefix)) continue
                extractor.selectTrack(i)
                var samples = 0
                val buffer = java.nio.ByteBuffer.allocateDirect(1 shl 20)
                while (true) {
                    buffer.clear()
                    val size = extractor.readSampleData(buffer, 0)
                    if (size < 0) break
                    if (size > 0) samples++
                    extractor.advance()
                }
                return TrackSummary(
                    mime = mime,
                    width = format.getInteger(MediaFormat.KEY_WIDTH, 0),
                    height = format.getInteger(MediaFormat.KEY_HEIGHT, 0),
                    sampleCount = samples,
                    durationUs = format.getLong(MediaFormat.KEY_DURATION, 0L),
                )
            }
            return null
        } finally {
            extractor.release()
        }
    }
}
