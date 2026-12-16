package com.pockt48.lrc_to_cc_video.debug.bootstrap

import android.media.MediaExtractor
import android.media.MediaFormat
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import java.io.File

/**
 * Bootstrap 固定、可重复的短测试样本。
 *
 * - PureDanmu：固定弹幕时间线与样式，不依赖任意外部素材。
 * - Composition：使用测试 APK 内置的 `video/sample_h264_aac.mp4`（320×240、30fps、2s、H.264/AAC）。
 * - 两种模式统一裁剪为 [DEFAULT_CLIP_DURATION_US] 的短片段，便于重复验证与证据归档。
 */
internal object BootstrapTestSamples {
    const val FIXTURE_ASSET = "video/sample_h264_aac.mp4"
    const val FIXTURE_SHA256 = "aa6d91db12c5ee6eab3005ee2f28d25bffb322111f5ba00f29baf0cfaae963b2"
    const val FPS = 30
    const val DEFAULT_CLIP_DURATION_US = 1_500_000L
    const val FIXTURE_DURATION_US = 2_000_000L

    val TIMELINE = listOf(
        Comment(timeMs = 100L, nickname = "观众A", message = "幕刻 Bootstrap 固定样本 1"),
        Comment(timeMs = 500L, nickname = "观众B", message = "幕刻 Bootstrap 固定样本 2"),
        Comment(timeMs = 900L, nickname = "观众C", message = "幕刻 Bootstrap 固定样本 3"),
    )

    fun fixtureId(mode: ExportMode): String = when (mode) {
        ExportMode.PureDanmu -> "puredanmu-fixed-timeline-v1"
        ExportMode.Composition -> "composition-$FIXTURE_ASSET"
    }

    fun expectedFrameCount(clipDurationUs: Long): Long =
        ExportClip(0, clipDurationUs, true, FPS).frameCount

    fun style(spec: OutputSpec, clipDurationUs: Long): VideoStyle = VideoStyle(
        size = frameSize(spec),
        background = VideoStyle.GREEN,
        text = DanmuTextStyle(
            nicknameColor = 0xffffffff.toInt(),
            messageColor = 0xff000000.toInt(),
        ),
        durationMs = ((clipDurationUs + 999) / 1_000).toInt(),
        videoRegion = com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect.Full,
        videoFitMode = com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode.Fit,
        videoKeepAudio = true,
    )

    fun plan(
        spec: OutputSpec,
        mode: ExportMode,
        clipDurationUs: Long,
        fixtureFile: File?,
        fixtureMetadata: VideoMetadata?,
    ): ExportPlan {
        require(mode in listOf(ExportMode.PureDanmu, ExportMode.Composition)) { "不支持的导出模式：$mode" }
        val style = style(spec, clipDurationUs)
        val clip = ExportClip(0, clipDurationUs, keepContext = true, frameRateFps = spec.fps)
        val asset = if (mode == ExportMode.Composition) {
            requireNotNull(fixtureFile) { "Composition 样本缺少视频夹具" }
            requireNotNull(fixtureMetadata) { "Composition 样本缺少视频元数据" }
            VideoAsset(
                id = "bootstrap-fixture-${fixtureFile.name}",
                fingerprint = FIXTURE_SHA256.take(32),
                access = VideoAssetAccess.File(fixtureFile.absolutePath),
                metadata = fixtureMetadata,
            )
        } else {
            null
        }
        return ExportPlan(
            timeline = TIMELINE,
            style = style,
            clip = clip,
            projectName = "Bootstrap 固定样本",
            video = asset,
            mode = mode,
        )
    }

    fun frameSize(spec: OutputSpec): VideoFrameSize = when (spec.width to spec.height) {
        VideoSize.LANDSCAPE_MEDIUM.width to VideoSize.LANDSCAPE_MEDIUM.height -> VideoSize.LANDSCAPE_MEDIUM
        VideoSize.LANDSCAPE_LARGE.width to VideoSize.LANDSCAPE_LARGE.height -> VideoSize.LANDSCAPE_LARGE
        else -> VideoFrameSize.Custom(spec.width, spec.height)
    }

    fun readMetadata(file: File): VideoMetadata {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            var rotation = 0
            var videoMime: String? = null
            var audioMime: String? = null
            var width = 0
            var height = 0
            var frameRate: Float? = null
            var durationUs = 0L
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME)
                durationUs = maxOf(durationUs, format.optionalLong(MediaFormat.KEY_DURATION))
                if (mime?.startsWith("video/") == true) {
                    videoMime = mime
                    width = format.getInteger(MediaFormat.KEY_WIDTH)
                    height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    rotation = if (format.containsKey(MediaFormat.KEY_ROTATION)) {
                        format.getInteger(MediaFormat.KEY_ROTATION)
                    } else {
                        0
                    }
                    frameRate = format.optionalInt(MediaFormat.KEY_FRAME_RATE).takeIf { it > 0 }?.toFloat()
                } else if (mime?.startsWith("audio/") == true) {
                    audioMime = mime
                }
            }
            require(videoMime != null) { "Bootstrap 夹具缺少视频轨道：${file.name}" }
            val rotated = rotation % 180 != 0
            return VideoMetadata(
                displayName = file.name,
                durationUs = durationUs,
                rotationDegrees = rotation,
                displayWidth = if (rotated) height else width,
                displayHeight = if (rotated) width else height,
                frameRate = frameRate,
                containerMime = "video/mp4",
                videoMime = videoMime,
                audioMime = audioMime,
                hasAudio = audioMime != null,
                sizeBytes = file.length(),
                hdr = false,
                seekable = true,
                modifiedMs = file.lastModified(),
            )
        } finally {
            extractor.release()
        }
    }

    private fun MediaFormat.optionalInt(key: String) = if (containsKey(key)) getInteger(key) else 0

    private fun MediaFormat.optionalLong(key: String) = if (containsKey(key)) getLong(key) else 0L
}
