package com.pockt48.lrc_to_cc_video.data.export.engine

import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Final Gate 媒体回归：本轮只改了 [CompositionPlan] 的构图口径（引擎与时间语义未动），
 * 这里用带 AAC 音轨的 30 秒真实素材跑生产引擎，验证非零起点、原声直通与较长合成不受影响。
 *
 * 夹具 `assets/video/drift_30s.mp4`（640×360、30s、AAC、30fps）在仓库内，无外部依赖。
 */
@UnstableApi
class CompositionMediaRegressionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val dir = File(context.filesDir, "ux02-media-regression")

    private val drift = VideoMetadata(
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

    /** 非零起点 + 原声直通：5s→8s，成片应约 3s，且保留音轨、音视频时长对齐。 */
    @Test
    fun nonZeroStartKeepsAudioAndAlignsTracks() {
        val output = File(dir, "nonzero.mp4")
        try {
            runBlocking {
                Media3ExportEngine(context).encodeComposition(
                    file = output,
                    plan = plan(clip = ExportClip(5_000_000, 8_000_000, keepContext = false)),
                    video = CompositionVideo(Uri.fromFile(asset()), drift),
                    images = null,
                ) {}
            }
            assertTrue("产物为空：${output.path}", output.isFile && output.length() > 0)
            val probe = probe(output)
            assertTrue("缺少视频轨", probe.hasVideo)
            assertTrue("缺少原声音轨（keepAudio=true 应直通 AAC）", probe.hasAudio)
            // 音视频轨道时长都应收敛到 clip 的 3 秒，允许直通 PTS 与封装取整的少量误差。
            assertDurationNear(3_000_000L, probe.videoDurationUs, 250_000L)
            assertDurationNear(3_000_000L, probe.audioDurationUs, 250_000L)
            File(dir, "nonzero.txt").writeText(probe.toString())
        } finally {
            output.delete()
        }
    }

    /** 较长合成（30s 全范围 + 原声）：验证编码循环、排空与封装在长输入下稳定完成。 */
    @Test
    fun thirtySecondCompositionCompletesWithAudio() {
        val output = File(dir, "full-30s.mp4")
        try {
            runBlocking {
                Media3ExportEngine(context).encodeComposition(
                    file = output,
                    plan = plan(clip = ExportClip(0, 30_000_000, keepContext = false)),
                    video = CompositionVideo(Uri.fromFile(asset()), drift),
                    images = null,
                ) {}
            }
            assertTrue("产物为空：${output.path}", output.isFile && output.length() > 0)
            val probe = probe(output)
            assertTrue("缺少视频轨", probe.hasVideo)
            assertTrue("缺少原声音轨", probe.hasAudio)
            assertDurationNear(30_000_000L, probe.videoDurationUs, 250_000L)
            assertDurationNear(30_000_000L, probe.audioDurationUs, 500_000L)
            File(dir, "full-30s.txt").writeText(probe.toString())
        } finally {
            output.delete()
        }
    }

    private fun plan(clip: ExportClip) = ExportPlan(
        timeline = emptyList(),
        style = VideoStyle(
            size = VideoSize.LANDSCAPE_MEDIUM,
            background = VideoStyle.BLUE,
            videoRegion = NormalizedRect.Full,
            videoFitMode = VideoFitMode.Fit,
            videoKeepAudio = true,
        ),
        clip = clip,
    )

    private fun asset(): File {
        dir.mkdirs()
        val file = File(dir, drift.displayName)
        if (!file.exists()) {
            instrumentation.context.assets.open("video/${drift.displayName}").use { stream ->
                file.outputStream().use { stream.copyTo(it) }
            }
        }
        return file
    }

    private data class TrackProbe(
        val hasVideo: Boolean,
        val hasAudio: Boolean,
        val videoDurationUs: Long,
        val audioDurationUs: Long,
    ) {
        override fun toString() =
            "video=$hasVideo audio=$hasAudio videoDurationUs=$videoDurationUs audioDurationUs=$audioDurationUs"
    }

    private fun probe(file: File): TrackProbe {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            var hasVideo = false
            var hasAudio = false
            var videoDurationUs = -1L
            var audioDurationUs = -1L
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME)
                when {
                    mime?.startsWith("video/") == true -> {
                        hasVideo = true
                        videoDurationUs = format.optionalLong(MediaFormat.KEY_DURATION)
                    }
                    mime?.startsWith("audio/") == true -> {
                        hasAudio = true
                        audioDurationUs = format.optionalLong(MediaFormat.KEY_DURATION)
                    }
                }
            }
            return TrackProbe(hasVideo, hasAudio, videoDurationUs, audioDurationUs)
        } finally {
            extractor.release()
        }
    }

    private fun MediaFormat.optionalLong(key: String) = if (containsKey(key)) getLong(key) else -1L

    private fun assertDurationNear(expected: Long, actual: Long, tolerance: Long) {
        assertTrue("时长超出容差：expected=$expected actual=$actual tolerance=$tolerance", abs(actual - expected) <= tolerance)
    }
}
