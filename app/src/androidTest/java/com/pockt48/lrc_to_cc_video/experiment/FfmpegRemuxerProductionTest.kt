package com.pockt48.lrc_to_cc_video.experiment

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.data.replay.Mp4Probe
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegRemuxCommand
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegRemuxer
import com.pockt48.lrc_to_cc_video.domain.model.RemuxException
import com.pockt48.lrc_to_cc_video.domain.model.RemuxProgress
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 10.2 生产 remux 专项验收：直接驱动生产实现 [FfmpegRemuxer]（`implementation` 依赖），
 * 不走实验类。
 *
 * 运行方式（真机）：
 * ```
 * ./gradlew :app:assembleDebugAndroidTest
 * adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
 * adb shell am instrument -w -r \
 *   -e sample /data/local/tmp/joined.ts \
 *   -e class com.pockt48.lrc_to_cc_video.experiment.FfmpegRemuxerProductionTest#remuxesSampleThreeTimesAndReportsMedian \
 *   com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
 * ```
 */
@RunWith(AndroidJUnit4::class)
class FfmpegRemuxerProductionTest {

    private fun remuxer() = FfmpegRemuxer(FfmpegEngine(), Mp4Probe())

    @Test
    fun remuxesSampleThreeTimesAndReportsMedian(): Unit = runBlocking {
        val input = RemuxTestSupport.sampleFile()
        assumeTrue("缺少样本 ${input.path}", input.isFile && input.length() > 0L)

        val inputVideo = RemuxTestSupport.readTrack(input, "video/")
        val inputAudio = RemuxTestSupport.readTrack(input, "audio/")
        assertNotNull("样本缺少视频轨", inputVideo)
        println(
            "输入：${input.name} ${input.length()} 字节，" +
                "视频=${inputVideo!!.summary}，音频=${inputAudio?.summary}",
        )

        val runs = mutableListOf<RemuxTestSupport.RunMetrics>()
        repeat(RUNS) { index ->
            val target = RemuxTestSupport.outputFile("${input.nameWithoutExtension}-run$index.mp4")
            target.delete()
            val fractions = mutableListOf<Float>()
            var sawVerifying = false
            val before = RemuxTestSupport.snapshot()

            val startedAt = System.nanoTime()
            val result = remuxer().remux(input, target) { progress ->
                when (progress) {
                    is RemuxProgress.Remuxing -> fractions.add(progress.fraction)
                    RemuxProgress.Verifying -> sawVerifying = true
                    RemuxProgress.Probing -> Unit
                }
            }
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000

            val metrics = RemuxTestSupport.measure(
                before = before,
                elapsedMs = elapsedMs,
                outputBytes = result.outputBytes,
                progressFractions = fractions,
                sawVerifying = sawVerifying,
            )
            runs.add(metrics)
            println(
                "run${index + 1}: 耗时=${metrics.elapsedMs}ms " +
                    "倍率=${speedup(result.durationUs, metrics.elapsedMs)} " +
                    "CPU=${"%.0f".format(metrics.cpuPercent)}% " +
                    "峰值RSS增量=${"%.1f".format(metrics.peakRssDeltaMb)}MB " +
                    "热状态=${RemuxTestSupport.thermalLabel(metrics.thermalStatusAfter)} " +
                    "输出=${metrics.outputBytes} 字节 " +
                    "时长=${result.durationUs / 1000}ms " +
                    "进度回调=${metrics.progressCallbacks} 单调=${metrics.monotonic} " +
                    "轨道=${result.tracks.joinToString { "${it.mime}:${it.sampleCount}" }}",
            )

            assertTrue("未生成输出文件", target.isFile && target.length() > 0L)
            assertTrue("进度不单调", metrics.monotonic)
            assertTrue("没有进入校验阶段", metrics.sawVerifying)

            val outVideo = RemuxTestSupport.readTrack(target, "video/")
            val outAudio = RemuxTestSupport.readTrack(target, "audio/")
            assertNotNull("输出缺少视频轨", outVideo)
            assertEquals("视频编码必须保持不变", inputVideo.mime, outVideo!!.mime)
            // MediaExtractor 读 MPEG-TS 与读 MP4 的视频帧数存在 ±1 的口径差异（实测 520 vs 521，
            // 首尾边界帧归属不同），因此允许 1 帧误差；丢帧会在 Mp4Probe 里与 FFmpeg 自报帧数交叉校验。
            val frameDelta = kotlin.math.abs(outVideo.sampleCount - inputVideo.sampleCount)
            assertTrue(
                "视频帧数差异 $frameDelta 超过 1 帧（源 ${inputVideo.sampleCount}，输出 ${outVideo.sampleCount}）",
                frameDelta <= 1,
            )
            if (inputAudio == null) {
                assertNull("源无音轨时输出不得凭空出现音轨", outAudio)
            } else {
                assertNotNull("输出缺少音轨", outAudio)
                assertEquals("音频编码必须保持不变", inputAudio.mime, outAudio!!.mime)
                // 口径差异：MediaExtractor 读 MPEG-TS 的 AAC 会把多个 frame 合并成一个 sample
                // （实测 18,169 帧 → 7,794 samples），而 MP4 中每个 AAC frame 独立成 sample。
                // 因此输出 sample 数应不少于源，不应相等。
                assertTrue(
                    "输出音频 sample 数少于源（${outAudio.sampleCount} < ${inputAudio.sampleCount}），疑似丢帧",
                    outAudio.sampleCount >= inputAudio.sampleCount,
                )
            }
            val driftMs = (outVideo.durationUs - inputVideo.durationUs) / 1000
            // MPEG-TS 的 KEY_DURATION 只是估算：样本 B（423s）少算约 3.8s 内容空洞，样本 A
            // 30 分钟段反而多算约 9.6s（0.53%）。输出 MP4 的时长与播放列表 ΣEXTINF 一致
            // （30 分钟样本 1802.3s），因此这里只做 ±1% 或 5s 的量级校验；
            // 严格的时长正确性由 Mp4Probe 用 FFmpeg 自报媒体时长（±3s）交叉校验。
            val toleranceMs = maxOf(MAX_DURATION_DRIFT_MS, inputVideo.durationUs / 1000 / 100)
            assertTrue(
                "时长异常：源 ${inputVideo.durationUs / 1000}ms（TS 估算），输出 ${outVideo.durationUs / 1000}ms，" +
                    "偏差 ${driftMs}ms 超过 $toleranceMs ms",
                kotlin.math.abs(driftMs) <= toleranceMs,
            )
            target.delete()
        }

        val medianMs = RemuxTestSupport.medianOf(runs.map { it.elapsedMs })
        println(
            "汇总：${input.name} 中位耗时 ${medianMs}ms，" +
                "倍率 ${speedup(inputVideo.durationUs, medianMs)}，" +
                "中位CPU ${"%.0f".format(runs.map { it.cpuPercent }.sorted()[runs.size / 2])}%，" +
                "峰值RSS增量 ${"%.1f".format(runs.maxOf { it.peakRssDeltaMb })}MB",
        )
    }

    /**
     * 取消必须真的打断 Native FFmpeg，而不是只让协程返回。
     * 断言：取消后 Native session 在超时内结束，且输出文件不再增长。
     */
    @Test
    fun cancelStopsNativeFfmpeg(): Unit = runBlocking {
        val input = RemuxTestSupport.sampleFile()
        assumeTrue("缺少样本 ${input.path}", input.isFile && input.length() > 0L)
        val output = RemuxTestSupport.outputFile("cancel-native.mp4.partial").also { it.delete() }

        val report = AtomicReference<FfmpegEngine.CancellationReport?>()
        val reached = CompletableDeferred<Unit>()
        val firstProgress = CompletableDeferred<Long>()
        val engine = FfmpegEngine()

        val job = launch(Dispatchers.IO) {
            try {
                engine.execute(
                    arguments = FfmpegRemuxCommand.build(input, output),
                    onProgress = { if (!firstProgress.isCompleted) firstProgress.complete(it) },
                    onCancelled = { report.set(it) },
                )
            } catch (cancel: CancellationException) {
                reached.complete(Unit)
                throw cancel
            }
        }
        val first = withTimeoutOrNull(FIRST_PROGRESS_TIMEOUT_MS) { firstProgress.await() }
        assumeTrue("样本在首次进度回调前就已完成，无法验证运行中取消", first != null && !job.isCompleted)
        val sizeAtCancel = if (output.isFile) output.length() else 0L
        job.cancel()
        job.join()

        val cancellation = report.get()
        println(
            "取消诊断：native退出=${cancellation?.terminated} " +
                "退出耗时=${cancellation?.terminationLatencyMs}ms " +
                "returnCode=${cancellation?.returnCodeValue} 取消时输出=${sizeAtCancel} 字节",
        )
        assertTrue("取消回调未触发", cancellation != null)
        assertTrue("Native FFmpeg 没有在超时内退出", cancellation!!.terminated)
        assertTrue(
            "取消后 Native 未返回取消码：${cancellation.returnCodeValue}",
            cancellation.returnCodeValue == CANCEL_RETURN_CODE,
        )

        // 取消信号发出到 native 真正退出之间，FFmpeg 会冲刷已解码的缓冲并写盘（实测 +568KB），
        // 这属于正常关闭过程。判定「Native 真的停了」必须用**退出之后**的大小做基线。
        val sizeAfterExit = if (output.isFile) output.length() else 0L
        delay(NATIVE_SETTLE_MS)
        val sizeAfterSettle = if (output.isFile) output.length() else 0L
        println("取消后：退出时输出=${sizeAfterExit} 字节，${NATIVE_SETTLE_MS}ms 后=${sizeAfterSettle} 字节")
        assertEquals("取消并退出后输出仍在增长，Native 未真正停止", sizeAfterExit, sizeAfterSettle)
        output.delete()
        assertTrue(reached.isCompleted)
    }

    @Test
    fun cancelLeavesNoPartialOrTarget(): Unit = runBlocking {
        val input = RemuxTestSupport.sampleFile()
        assumeTrue("缺少样本 ${input.path}", input.isFile && input.length() > 0L)
        val target = RemuxTestSupport.outputFile("cancel-remux.mp4").also { it.delete() }
        val partial = File(target.parentFile, "${target.name}.partial").also { it.delete() }

        var failure: Throwable? = null
        val started = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.IO) {
            try {
                remuxer().remux(input, target) { progress ->
                    if (progress is RemuxProgress.Remuxing && !started.isCompleted) started.complete(Unit)
                }
            } catch (error: Throwable) {
                failure = error
            }
        }
        val progressed = withTimeoutOrNull(FIRST_PROGRESS_TIMEOUT_MS) { started.await() }
        assumeTrue("样本在首次进度前就已完成，无法验证运行中取消", progressed != null && !job.isCompleted)
        job.cancel()
        job.join()

        println("取消后：partial=${partial.exists()} target=${target.exists()} 异常=${failure?.javaClass?.simpleName}")
        assertTrue("取消应向上传播 CancellationException", failure is CancellationException)
        assertFalse("取消后不得留下 partial", partial.exists())
        assertFalse("取消后不得发布 target", target.exists())
    }

    @Test
    fun corruptedSourceIsRejectedWithoutOutput(): Unit = runBlocking {
        val broken = RemuxTestSupport.outputFile("corrupted.ts").also {
            it.writeBytes(ByteArray(2 * 1024 * 1024) { index -> (index % 251).toByte() })
        }
        val target = RemuxTestSupport.outputFile("corrupted.mp4").also { it.delete() }

        val error = runCatching { remuxer().remux(broken, target) }.exceptionOrNull()
        println("损坏源结果：${error?.javaClass?.simpleName}: ${error?.message}")
        assertTrue("损坏源必须被拒绝", error is RemuxException)
        assertFalse("损坏源不得产生输出", target.exists())
        broken.delete()
    }

    /**
     * 截断的 TS：无论 FFmpeg 是否报错，都不能发布「看起来完整」的 MP4。
     * 若最终发布了文件，则必须能通过独立校验。
     */
    @Test
    fun truncatedSourceNeverPublishesInvalidMp4(): Unit = runBlocking {
        val source = RemuxTestSupport.sampleFile()
        assumeTrue("缺少样本 ${source.path}", source.isFile && source.length() > 0L)
        val truncated = RemuxTestSupport.outputFile("truncated.ts")
        source.inputStream().use { input ->
            truncated.outputStream().use { output ->
                val limit = source.length() / 3
                val buffer = ByteArray(64 * 1024)
                var copied = 0L
                while (copied < limit) {
                    val read = input.read(buffer, 0, minOf(buffer.size.toLong(), limit - copied).toInt())
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    copied += read
                }
            }
        }
        val target = RemuxTestSupport.outputFile("truncated.mp4").also { it.delete() }

        val error = runCatching { remuxer().remux(truncated, target) }.exceptionOrNull()
        println("截断源结果：${error?.javaClass?.simpleName}: ${error?.message}；target=${target.length()} 字节")
        if (target.exists()) {
            val outVideo = RemuxTestSupport.readTrack(target, "video/")
            assertNotNull("已发布的输出必须可被 MediaExtractor 打开", outVideo)
            assertTrue("已发布的输出必须有视频 sample", (outVideo?.sampleCount ?: 0) > 0)
            assertTrue("已发布的输出时长必须为正", (outVideo?.durationUs ?: 0L) > 0L)
        } else {
            assertTrue("失败必须抛出 RemuxException", error is RemuxException)
        }
        val partial = File(target.parentFile, "${target.name}.partial")
        assertFalse("失败后不得残留 partial", partial.exists())
        truncated.delete()
        target.delete()
    }

    /** 无音轨回放：`-map 0:a:0?` 不能因为缺音轨而失败。 */
    @Test
    fun sourceWithoutAudioTrackProducesVideoOnlyMp4(): Unit = runBlocking {
        val source = RemuxTestSupport.sampleFile()
        assumeTrue("缺少样本 ${source.path}", source.isFile && source.length() > 0L)
        val videoOnly = RemuxTestSupport.outputFile("video-only.ts").also { it.delete() }

        val buildOutcome = FfmpegEngine().execute(
            arguments = listOf(
                "-hide_banner", "-y",
                "-i", source.absolutePath,
                "-map", "0:v:0",
                "-c", "copy",
                "-f", "mpegts",
                videoOnly.absolutePath,
            ),
        )
        assumeTrue("无法生成无音轨样本", buildOutcome.succeeded && videoOnly.length() > 0L)

        val target = RemuxTestSupport.outputFile("video-only.mp4").also { it.delete() }
        val result = remuxer().remux(videoOnly, target)
        val outVideo = RemuxTestSupport.readTrack(target, "video/")
        val outAudio = RemuxTestSupport.readTrack(target, "audio/")
        println("无音轨结果：轨道=${result.tracks.joinToString { it.mime }} 输出=${target.length()} 字节")
        assertNotNull("输出缺少视频轨", outVideo)
        assertNull("输出不得凭空出现音轨", outAudio)
        target.delete()
        videoOnly.delete()
    }

    /** 连续多个任务：同一引擎实例连续执行不得互相污染。 */
    @Test
    fun sequentialRemuxesBothSucceed(): Unit = runBlocking {
        val source = RemuxTestSupport.sampleFile()
        assumeTrue("缺少样本 ${source.path}", source.isFile && source.length() > 0L)
        val engine = FfmpegEngine()
        val first = RemuxTestSupport.outputFile("sequential-1.mp4").also { it.delete() }
        val second = RemuxTestSupport.outputFile("sequential-2.mp4").also { it.delete() }

        val firstResult = FfmpegRemuxer(engine, Mp4Probe()).remux(source, first)
        val secondResult = FfmpegRemuxer(engine, Mp4Probe()).remux(source, second)
        println(
            "连续任务：1=${firstResult.outputBytes} 字节 ${firstResult.elapsedMs}ms，" +
                "2=${secondResult.outputBytes} 字节 ${secondResult.elapsedMs}ms",
        )
        assertTrue(firstResult.outputBytes > 0L)
        assertEquals(firstResult.outputBytes, secondResult.outputBytes)
        first.delete()
        second.delete()
    }

    /** 进程被杀会留下 partial；新任务必须清掉旧 partial 再开始。 */
    @Test
    fun stalePartialIsCleanedBeforeRemux(): Unit = runBlocking {
        val source = RemuxTestSupport.sampleFile()
        assumeTrue("缺少样本 ${source.path}", source.isFile && source.length() > 0L)
        val target = RemuxTestSupport.outputFile("stale-partial.mp4").also { it.delete() }
        val partial = File(target.parentFile, "${target.name}.partial")
            .also { it.writeBytes(ByteArray(4096)) }

        val result = remuxer().remux(source, target)
        println("旧 partial 清理：输出=${result.outputBytes} 字节，partial=${partial.exists()}")
        assertTrue(result.outputBytes > 0L)
        assertFalse("旧 partial 必须被清理", partial.exists())
        target.delete()
    }

    private fun speedup(durationUs: Long, elapsedMs: Long): String {
        if (elapsedMs <= 0L) return "n/a"
        val ratio = (durationUs / 1000.0) / elapsedMs
        return "${"%.0f".format(ratio)}x"
    }

    private companion object {
        const val RUNS = 3
        const val FIRST_PROGRESS_TIMEOUT_MS = 10_000L
        const val NATIVE_SETTLE_MS = 2_000L
        const val CANCEL_RETURN_CODE = 255
        const val MAX_DURATION_DRIFT_MS = 5_000L
    }
}
