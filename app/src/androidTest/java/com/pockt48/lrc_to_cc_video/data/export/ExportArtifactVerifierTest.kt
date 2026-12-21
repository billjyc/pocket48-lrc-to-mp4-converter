package com.pockt48.lrc_to_cc_video.data.export

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.engine.CompositionVideo
import com.pockt48.lrc_to_cc_video.data.export.engine.LegacyExportEngine
import com.pockt48.lrc_to_cc_video.data.export.engine.Media3ExportEngine
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * B-04 集中修复 #18/#12 真机验证：
 *
 * - 正常产物通过完整容器 + FFmpeg 完整解码验证，并产出平均 FPS、PTS 间隔分布、
 *   预期/实际/缺帧、首尾 PTS、目标/实际时长的结构化统计（CFR/VFR 与容差保持 PENDING）；
 * - 明显错规格、错时长（短/长）、错帧率、重复/非单调 PTS 仅按已冻结确定性不变量 Fail Closed；
 * - 容器可读但媒体流损坏时，必须分别断言 containerPassed=true、decodePassed=false、最终不通过；
 * - 解码超时与取消均 Fail Closed（取消继续传播 CancellationException）。
 */
@RunWith(AndroidJUnit4::class)
class ExportArtifactVerifierTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val testContext = InstrumentationRegistry.getInstrumentation().context
    private val ffmpeg = FfmpegEngine()
    private val verifier = ExportArtifactVerifier(ffmpeg)
    private val legacy = LegacyExportEngine()

    private val spec = OutputSpec(1280, 480, 30)

    private fun plan(durationMs: Long = 2_000, fps: Int = 30) = ExportPlan(
        timeline = listOf(Comment(0, "观众", "验证")),
        style = VideoStyle(size = VideoSize.MEDIUM, durationMs = durationMs.toInt()),
        clip = ExportClip(0, durationMs * 1_000, true, fps),
    )

    private fun cacheFile(prefix: String) = File(context.cacheDir, "$prefix-${UUID.randomUUID()}.mp4")

    private suspend fun exportLegacy(file: File, plan: ExportPlan) {
        legacy.encode(file, plan, null) {}
    }

    @Test
    fun cleanArtifactPassesFullVerificationWithStructuredStats() = runBlocking {
        val file = cacheFile("clean")
        val plan = plan()
        try {
            exportLegacy(file, plan)
            val result = verifier.verify(file, plan, spec)
            assertTrue("正常产物应通过容器验证：${result.failures}", result.containerPassed)
            assertTrue("正常产物应通过完整解码验证：${result.failures}", result.decodePassed)
            assertTrue("正常产物应通过全部验证：${result.failures}", result.passed)
            assertTrue("正常产物解码不应产生错误级日志：${result.decodeErrorLogs}", result.decodeErrorLogs.isEmpty())
            assertEquals(0, result.returnCode)
            assertEquals(FRAME_RATE_TOLERANCE_POLICY, result.frameRateTolerancePolicy)

            val stats = result.ptsStats
            assertNotNull("缺少 PTS/帧率统计", stats)
            stats!!
            assertEquals(plan.frameCount, stats.expectedFrameCount)
            assertEquals(plan.frameCount, stats.actualFrameCount)
            assertEquals(0L, stats.missingFrameCount)
            assertEquals(0L, stats.extraFrameCount)
            assertEquals(0L, stats.firstPtsUs)
            assertEquals(plan.clip.outputPtsUs(plan.frameCount - 1), stats.lastPtsUs)
            assertEquals(plan.clip.durationUs, stats.targetDurationUs)
            assertEquals(plan.clip.durationUs, stats.actualDurationUs)
            assertEquals(0L, stats.durationDeltaUs)
            assertNotNull("应计算平均帧率", stats.averageFps)
            assertEquals(30.0, stats.averageFps!!, 0.05)
            assertTrue("应统计 PTS 间隔分布", stats.intervalDistributionUs.isNotEmpty())
            assertTrue(stats.minIntervalUs!! in 33_333L..33_334L)
            assertTrue(stats.maxIntervalUs!! in 33_333L..33_334L)
            assertEquals(0, stats.duplicateTimestampCount)
            assertEquals(0, stats.nonMonotonicCount)
            assertTrue(stats.strictlyIncreasing)
            assertEquals("PENDING", stats.frameRateTolerancePolicy)
        } finally {
            file.delete()
        }
    }

    @Test
    fun wrongSpecArtifactFailsDeterministically() = runBlocking {
        val file = cacheFile("wrong-spec")
        val plan = plan()
        try {
            exportLegacy(file, plan)
            val result = verifier.verify(file, plan, OutputSpec(1280, 720, 30))
            assertFalse("明显错规格不得通过容器验证：${result.failures}", result.containerPassed)
            assertTrue(
                "应明确报告高度不匹配：${result.failures}",
                result.failures.any { it.startsWith("video-height-mismatch") },
            )
            assertFalse("明显错规格最终不得通过", result.passed)
        } finally {
            file.delete()
        }
    }

    @Test
    fun shortLongAndWrongFpsArtifactsFailFrameCountInvariantAndRecordObservations() = runBlocking {
        val file = cacheFile("frame-count")
        val actualPlan = plan(durationMs = 2_000, fps = 30)
        try {
            exportLegacy(file, actualPlan)

            val shortResult = verifier.verify(file, plan(durationMs = 4_000, fps = 30), spec)
            assertFalse("明显偏短产物不得通过：${shortResult.failures}", shortResult.containerPassed)
            assertTrue(
                "应报告缺帧：${shortResult.failures}",
                shortResult.failures.any { it.startsWith("video-frame-count-mismatch") && it.contains("missing=60") },
            )
            val shortStats = checkNotNull(shortResult.ptsStats)
            assertEquals(120L, shortStats.expectedFrameCount)
            assertEquals(60L, shortStats.actualFrameCount)
            assertEquals(60L, shortStats.missingFrameCount)
            assertEquals(0L, shortStats.extraFrameCount)
            assertEquals(4_000_000L, shortStats.targetDurationUs)
            assertEquals(2_000_000L, shortStats.actualDurationUs)
            assertEquals(-2_000_000L, shortStats.durationDeltaUs)
            assertEquals("PENDING", shortStats.frameRateTolerancePolicy)
            assertFalse("短产物最终不得通过", shortResult.passed)

            val longResult = verifier.verify(file, plan(durationMs = 1_000, fps = 30), spec)
            assertFalse("明显偏长产物不得通过：${longResult.failures}", longResult.containerPassed)
            assertTrue(
                "应报告多帧：${longResult.failures}",
                longResult.failures.any { it.startsWith("video-frame-count-mismatch") && it.contains("extra=30") },
            )
            val longStats = checkNotNull(longResult.ptsStats)
            assertEquals(30L, longStats.expectedFrameCount)
            assertEquals(60L, longStats.actualFrameCount)
            assertEquals(0L, longStats.missingFrameCount)
            assertEquals(30L, longStats.extraFrameCount)
            assertEquals(1_000_000L, longStats.targetDurationUs)
            assertEquals(2_000_000L, longStats.actualDurationUs)
            assertEquals(1_000_000L, longStats.durationDeltaUs)

            val wrongFpsResult = verifier.verify(file, plan(durationMs = 2_000, fps = 60), spec)
            assertFalse("明显错帧率产物不得通过：${wrongFpsResult.failures}", wrongFpsResult.containerPassed)
            assertTrue(
                "应报告预期帧数不符：${wrongFpsResult.failures}",
                wrongFpsResult.failures.any { it.startsWith("video-frame-count-mismatch") && it.contains("missing=60") },
            )
            val wrongFpsStats = checkNotNull(wrongFpsResult.ptsStats)
            assertEquals(120L, wrongFpsStats.expectedFrameCount)
            assertEquals(60L, wrongFpsStats.actualFrameCount)
            assertEquals("平均帧率应如实记录为实际输出值", 30.0, wrongFpsStats.averageFps!!, 0.05)
            assertEquals("帧率容差语义保持 PENDING", "PENDING", wrongFpsStats.frameRateTolerancePolicy)
        } finally {
            file.delete()
        }
    }

    @Test
    fun media3PortraitOutputWithRotationMetadataPassesDisplaySizeVerification() = runBlocking {
        val file = cacheFile("media3-portrait")
        val plan = ExportPlan(
            timeline = listOf(Comment(0, "观众", "竖屏旋转元数据验证")),
            style = VideoStyle(size = VideoSize.PORTRAIT_MEDIUM, durationMs = 1_000),
            clip = ExportClip(0, 1_000_000, true, 30),
        )
        try {
            Media3ExportEngine(context).encode(file, plan, null) {}
            val portraitSpec = OutputSpec(720, 1280, 30)
            val result = verifier.verify(file, plan, portraitSpec)
            assertTrue("竖屏 Media3 产物应按显示尺寸通过容器验证：${result.failures}", result.containerPassed)
            assertTrue("竖屏产物应完整解码通过：${result.failures}", result.decodePassed)
            val container = verifier.inspectContainer(file, plan, portraitSpec)
            assertEquals(720, container.displayWidthPx)
            assertEquals(1280, container.displayHeightPx)
            assertEquals(container.rotationDegrees % 90, 0)
            assertTrue(
                "coded 尺寸可能是 1280×720 + rotation=90 或 720×1280",
                (container.codedWidthPx == 720 && container.codedHeightPx == 1280 && container.rotationDegrees == 0) ||
                    (container.codedWidthPx == 1280 && container.codedHeightPx == 720 && container.rotationDegrees % 180 == 90),
            )
        } finally {
            file.delete()
        }
    }

    @Test
    fun unreadableCorruptContainerFailsClosed() = runBlocking {
        val corrupt = cacheFile("corrupt")
        try {
            corrupt.writeBytes(ByteArray(64 * 1024) { index -> (index * 31).toByte() })
            val result = verifier.verify(corrupt, plan(), spec)
            assertFalse("损坏产物不得通过容器验证：${result.failures}", result.containerPassed)
            assertFalse("损坏产物不得通过完整解码验证：${result.failures}", result.decodePassed)
            assertFalse(result.passed)
        } finally {
            corrupt.delete()
        }
    }

    @Test
    fun containerReadableButStreamCorruptFailsDecodeAsSeparateAssertion() = runBlocking {
        // Issue #12：完全保留 moov/容器元数据，只破坏 mdat 媒体负载，制造「容器可读、媒体流损坏」夹具。
        val clean = cacheFile("clean-for-corrupt")
        val corrupted = cacheFile("stream-corrupt")
        val plan = plan()
        try {
            exportLegacy(clean, plan)
            writeContainerReadableStreamCorruptArtifact(clean, corrupted, plan)
            val result = verifier.verify(corrupted, plan, spec)
            assertTrue("容器必须仍可读取并通过确定性检查：${result.failures}", result.containerPassed)
            assertFalse("媒体流损坏必须导致解码失败：${result.decodeErrorLogs}", result.decodePassed)
            assertFalse("最终产物不得通过验证", result.passed)
            assertFalse("不得计为超时", result.timedOut)
            assertTrue(
                "解码失败应来自 FFmpeg 错误或退出码：${result.failures}",
                result.failures.any { it.startsWith("ffmpeg-decode-") },
            )
            val stats = checkNotNull(result.ptsStats)
            assertEquals(plan.frameCount, stats.actualFrameCount)
            assertEquals(0, stats.duplicateTimestampCount)
            assertEquals(0, stats.nonMonotonicCount)
        } finally {
            clean.delete()
            corrupted.delete()
        }
    }

    @Test
    fun decodeTimeoutFailsClosed() = runBlocking {
        val file = cacheFile("timeout")
        val plan = plan()
        try {
            exportLegacy(file, plan)
            val result = verifier.verify(file, plan, spec, decodeTimeoutMs = 1)
            assertTrue("容器本身仍可读：${result.failures}", result.containerPassed)
            assertFalse("超时必须判解码失败", result.decodePassed)
            assertTrue("应标记 timedOut", result.timedOut)
            assertFalse(result.passed)
            assertTrue("应记录超时原因：${result.failures}", result.failures.contains("ffmpeg-decode-timeout"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun decodeCancellationPropagatesAndLeavesNoArtifact() = runBlocking {
        val fixture = cacheFile("cancel")
        try {
            testContext.assets.open("noaudio_10s.mp4").use { input ->
                fixture.outputStream().use { input.copyTo(it) }
            }
            val job = async(Dispatchers.Default) {
                verifier.verify(fixture, plan(), OutputSpec(640, 360, 30))
            }
            delay(20)
            job.cancel()
            val outcome = runCatching { job.await() }
            assertTrue("取消必须继续传播而非被吞掉", outcome.isFailure)
            assertTrue("协程应处于取消状态", job.isCancelled)
        } finally {
            fixture.delete()
        }
        assertFalse("取消后测试临时文件应已清理", fixture.exists())
    }

    @Test
    fun compositionArtifactPassesFullVerification() = runBlocking {
        val input = File(context.cacheDir, "drift-${UUID.randomUUID()}.mp4")
        val output = cacheFile("composition")
        val metadata = VideoMetadata(
            displayName = "drift_30s.mp4",
            durationUs = 30_000_000L,
            rotationDegrees = 0,
            displayWidth = 640,
            displayHeight = 360,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = VideoMetadata.MIME_VIDEO_AVC,
            audioMime = VideoMetadata.MIME_AUDIO_AAC,
            hasAudio = true,
            sizeBytes = 0L,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        )
        val plan = ExportPlan(
            timeline = emptyList(),
            style = VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                background = VideoStyle.BLUE,
                videoRegion = NormalizedRect.Full,
                videoFitMode = VideoFitMode.Fit,
                videoKeepAudio = false,
            ),
            clip = ExportClip(0, 2_000_000, keepContext = false),
        )
        try {
            testContext.assets.open("video/drift_30s.mp4").use { stream ->
                input.outputStream().use { stream.copyTo(it) }
            }
            Media3ExportEngine(context).encodeComposition(
                file = output,
                plan = plan,
                video = CompositionVideo(Uri.fromFile(input), metadata),
                images = null,
            ) {}
            var activityReports = 0
            val result = verifier.verify(output, plan, OutputSpec(1280, 720, 30)) { activityReports++ }
            assertTrue("合成产物应通过完整验证：${result.failures}", result.passed)
            assertTrue("产物校验应持续回传进展，避免长视频 Finalizing 被误判卡死", activityReports > 0)
            val stats = checkNotNull(result.ptsStats)
            assertEquals(plan.frameCount, stats.expectedFrameCount)
            assertEquals("合成产物实际帧数应与计划一致", plan.frameCount, stats.actualFrameCount)
            assertEquals(0L, stats.missingFrameCount)
            assertEquals(0L, stats.extraFrameCount)
        } finally {
            input.delete()
            output.delete()
        }
    }

    /**
     * 用 MediaMuxer 重建容器：保留可读的 AVC 配置、宽高、帧数与时间戳（含 EOS 时长），
     * 但所有视频 sample 负载替换为确定性损坏字节，得到「容器可读取但媒体流解码错误」的夹具。
     */
    private fun writeContainerReadableStreamCorruptArtifact(source: File, target: File, plan: ExportPlan) {
        val extractor = MediaExtractor()
        val muxer = MediaMuxer(target.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            extractor.setDataSource(source.absolutePath)
            val track = (0 until extractor.trackCount).first { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME) ==
                    MediaFormat.MIMETYPE_VIDEO_AVC
            }
            val format = extractor.getTrackFormat(track)
            val outFormat = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC,
                format.getInteger(MediaFormat.KEY_WIDTH),
                format.getInteger(MediaFormat.KEY_HEIGHT),
            ).apply {
                for (key in listOf("csd-0", "csd-1")) {
                    if (format.containsKey(key)) setByteBuffer(key, format.getByteBuffer(key))
                }
            }
            val outTrack = muxer.addTrack(outFormat)
            muxer.start()
            val info = MediaCodec.BufferInfo()
            val garbage = ByteArray(GARBAGE_SAMPLE_BYTES) { index ->
                if (index % 2 == 0) 0xA5.toByte() else 0x5A.toByte()
            }
            for (index in 0 until plan.frameCount.toInt()) {
                val buffer = ByteBuffer.allocateDirect(GARBAGE_SAMPLE_BYTES).apply {
                    put(garbage)
                    flip()
                }
                info.set(
                    0,
                    GARBAGE_SAMPLE_BYTES,
                    plan.presentationTimeUs(index.toLong()),
                    if (index == 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0,
                )
                muxer.writeSampleData(outTrack, buffer, info)
            }
            info.set(0, 0, plan.presentationEndUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            muxer.writeSampleData(outTrack, ByteBuffer.allocateDirect(0), info)
            muxer.stop()
        } finally {
            runCatching { muxer.release() }
            extractor.release()
        }
    }

    private companion object {
        const val GARBAGE_SAMPLE_BYTES = 128
    }
}
