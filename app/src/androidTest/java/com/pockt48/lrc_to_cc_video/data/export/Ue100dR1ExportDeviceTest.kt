package com.pockt48.lrc_to_cc_video.data.export

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportInput
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportPlanner
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R1 普通用户完整导出链路补充矩阵：1080p30 合成（正偏移/自定义区间/原声）、
 * 720p30 纯弹幕（负偏移/自定义区间/无音轨）、设备支持时的 720p60 合成。
 * 真实媒体经生产 ExportRepository → MediaStore 发布，并复制到外部证据目录供宿主机 ffprobe 复核。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class Ue100dR1ExportDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val entry by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, DebugExportEntryPoint::class.java)
    }
    private val planner = ProjectExportPlanner(PrepareExportUseCase())
    private val evidence = File(context.getExternalFilesDir(null), "ue100-d-evidence").apply { mkdirs() }

    private fun grantNotificationPermission() {
        runCatching {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, "android.permission.POST_NOTIFICATIONS")
        }
    }

    private fun copyAsset(name: String): File {
        val target = File(context.cacheDir, "ue100d-source-${UUID.randomUUID()}.mp4")
        instrumentation.context.assets.open("video/$name").use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }

    private suspend fun adopt(assets: VideoAssets, file: File, name: String): VideoAsset =
        assets.adopt(file, name, "ue100d-${UUID.randomUUID()}")

    private fun ExportState.taskId(): String? = when (this) {
        is ExportState.Working -> id
        is ExportState.Saved -> id
        is ExportState.Failed -> id
        is ExportState.Cancelled -> id
        is ExportState.Interrupted -> id
        ExportState.Idle -> null
    }

    private fun awaitSaved(exports: ExportRepository, plan: ExportPlan): ExportState.Saved = runBlocking {
        val before = exports.state.value.taskId()
        exports.submit(plan)
        val started = exports.state.value.taskId()
        check(started != null && started != before) { "导出任务未启动：${exports.state.value}" }
        val terminal = withTimeout(300_000L) {
            exports.state.first { state ->
                state !is ExportState.Working && state !is ExportState.Idle && state.taskId() == started
            }
        }
        if (terminal is ExportState.Failed) error("导出失败：${terminal.message}")
        check(terminal is ExportState.Saved) { "导出未保存：$terminal" }
        terminal
    }

    private fun copyPublished(uri: String, target: File): File {
        target.parentFile?.mkdirs()
        context.contentResolver.openInputStream(Uri.parse(uri))?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: error("无法读取已发布产物：$uri")
        return target
    }

    private fun tracks(file: File): List<String> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            return (0 until extractor.trackCount).map { index ->
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                val w = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0
                val h = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
                if (mime.startsWith("video/")) "$mime:${w}x$h" else mime
            }
        } finally {
            extractor.release()
        }
    }

    private fun metadata(file: File): String {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            return "durationMs=${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)} " +
                "width=${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)} " +
                "height=${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)} " +
                "hasAudio=${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)}"
        } finally {
            retriever.release()
        }
    }

    private fun input(
        asset: VideoAsset?,
        style: VideoStyle,
        timeline: List<Comment>,
        range: ExportRange,
        frameRateFps: Int,
        name: String,
    ) = ProjectExportInput(
        projectId = "ue100d-${UUID.randomUUID()}",
        projectName = name,
        style = style,
        exportRange = range,
        timeline = timeline,
        video = asset,
        clips = emptyList(),
        output = OutputPreferences(),
        frameRateFps = frameRateFps,
        frameRateAuthorized = true,
        accessibleDurationUs = asset?.metadata?.durationUs ?: 3_000_000L,
    )

    @Test
    fun composition1080p30WithPositiveOffsetCustomRangeAndOriginalAudio() = runBlocking {
        grantNotificationPermission()
        val exports = entry.exportRepository()
        val assets = entry.videoAssets()
        val temp = copyAsset("drift_30s.mp4")
        val asset = adopt(assets, temp, "ue100d-r1-1080-${UUID.randomUUID().toString().take(6)}.mp4")
        val published = mutableListOf<String>()
        try {
            val style = VideoStyle(
                size = VideoSize.LANDSCAPE_LARGE,
                background = VideoStyle.GREEN,
                offsetMs = 500,
                videoKeepAudio = true,
            )
            val timeline = style.timeline(listOf(Comment(10_000L, "观众甲", "正偏移区间弹幕验证")))
            val plan = planner.buildSinglePlan(
                input(asset, style, timeline, ExportRange(9_500_000L, 12_500_000L, true), 30, "R1-1080p30正偏移区间.mp4"),
                ProjectExportChoice(ExportContent.Composition, ExportScope.Range, Delivery.Separate),
            )
            assertEquals(3_000_000L, plan.clip.durationUs)
            assertEquals(90L, plan.frameCount)
            val saved = awaitSaved(exports, plan)
            published += saved.uri
            val local = copyPublished(saved.uri, File(evidence, "r1-composition-1080p30-positive-offset.mp4"))
            val container = ExportArtifactVerifier(FfmpegEngine()).inspectContainer(
                local, plan, OutputSpec(1920, 1080, 30),
            )
            assertTrue("1080p30 容器/时间戳检查失败：${container.failures}", container.passed)
            assertTrue(local.isFile && local.length() > 0)
            val report = buildString {
                appendLine("device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}")
                appendLine("filename=${saved.filename} bytes=${local.length()} tracks=${tracks(local)}")
                appendLine("container=$container")
                appendLine(metadata(local))
                appendLine("expected=1920x1080@30fps,h264+aac,3.000s,90frames,flashAt0.5s,danmakuAt1.0s,audioPulseAt0.5s")
            }
            File(evidence, "r1-composition-1080p30-positive-offset.txt").writeText(report)
            assertTrue(tracks(local).any { it.startsWith("video/avc:1920x1080") })
            assertTrue(tracks(local).any { it.startsWith("audio/") })
            println("UE100D_R1_1080P30_OK ${report.replace('\n', ' ')}")
        } finally {
            published.forEach { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
            runCatching { assets.remove(asset.id) }
            temp.delete()
        }
    }

    @Test
    fun pureDanmu720p30WithNegativeOffsetCustomRangeAndNoAudioTrack() = runBlocking {
        grantNotificationPermission()
        val exports = entry.exportRepository()
        val published = mutableListOf<String>()
        try {
            val style = VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                background = VideoStyle.GREEN,
                offsetMs = -500,
            )
            val timeline = style.timeline(listOf(Comment(1_500L, "观众乙", "负偏移纯弹幕同步验证")))
            val range = ExportRange(500_000L, 2_500_000L, true)
            val plan = planner.buildSinglePlan(
                input(null, style, timeline, range, 30, "R1-720p30纯弹幕负偏移.mp4"),
                ProjectExportChoice(ExportContent.PureDanmu, ExportScope.Range, Delivery.Separate),
            )
            assertEquals(2_000_000L, plan.clip.durationUs)
            assertEquals(60L, plan.frameCount)
            val saved = awaitSaved(exports, plan)
            published += saved.uri
            val local = copyPublished(saved.uri, File(evidence, "r1-pure-danmu-720p30-negative-offset.mp4"))
            val container = ExportArtifactVerifier(FfmpegEngine()).inspectContainer(
                local, plan, OutputSpec(1280, 720, 30),
            )
            assertTrue("720p30 纯弹幕容器/时间戳检查失败：${container.failures}", container.passed)
            assertTrue("纯弹幕不得包含音频轨：${tracks(local)}", tracks(local).none { it.startsWith("audio/") })
            val report = buildString {
                appendLine("device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}")
                appendLine("filename=${saved.filename} bytes=${local.length()} tracks=${tracks(local)}")
                appendLine("container=$container")
                appendLine(metadata(local))
                appendLine("expected=1280x720@30fps,h264-only-no-audio,2.000s,60frames,danmakuAt0.5s")
            }
            File(evidence, "r1-pure-danmu-720p30-negative-offset.txt").writeText(report)
            assertTrue(tracks(local).any { it.startsWith("video/avc:1280x720") })
            println("UE100D_R1_PURE_OK ${report.replace('\n', ' ')}")
        } finally {
            published.forEach { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
        }
    }

    @Test
    fun composition720p60WhenDeviceEncoderSupportsIt() = runBlocking {
        grantNotificationPermission()
        val encoders = avcSurfaceEncoders().map { "${it.info.name}:supports720p60=${it.supports(1280, 720, 60)}" }
        val supported = avcSurfaceEncoders().any { it.supports(1280, 720, 60) }
        val supportReport = "device=model=${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT}\n" +
            "supported720p60=$supported\nencoders=$encoders\n"
        if (!supported) {
            File(evidence, "r1-720p60-support.txt").writeText(supportReport + "result=NOT_TESTED(device encoder unsupported)\n")
            return@runBlocking
        }
        val exports = entry.exportRepository()
        val assets = entry.videoAssets()
        val temp = copyAsset("drift_30s.mp4")
        val asset = adopt(assets, temp, "ue100d-r1-60fps-${UUID.randomUUID().toString().take(6)}.mp4")
        val published = mutableListOf<String>()
        try {
            val style = VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                background = VideoStyle.GREEN,
                offsetMs = 0,
                videoKeepAudio = true,
            )
            val timeline = style.timeline(listOf(Comment(10_200L, "观众丙", "60帧合成验证")))
            val plan = planner.buildSinglePlan(
                input(asset, style, timeline, ExportRange(10_000_000L, 11_500_000L, true), 60, "R1-720p60合成.mp4"),
                ProjectExportChoice(ExportContent.Composition, ExportScope.Range, Delivery.Separate),
            )
            assertEquals(90L, plan.frameCount)
            val saved = awaitSaved(exports, plan)
            published += saved.uri
            val local = copyPublished(saved.uri, File(evidence, "r1-composition-720p60.mp4"))
            val container = ExportArtifactVerifier(FfmpegEngine()).inspectContainer(
                local, plan, OutputSpec(1280, 720, 60),
            )
            assertTrue("720p60 容器/时间戳检查失败：${container.failures}", container.passed)
            assertEquals("yes", MediaMetadataRetriever().let { retriever ->
                try {
                    retriever.setDataSource(local.path)
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                } finally {
                    retriever.release()
                }
            })
            val report = supportReport + buildString {
                appendLine("filename=${saved.filename} bytes=${local.length()} tracks=${tracks(local)}")
                appendLine("container=$container")
                appendLine(metadata(local))
                appendLine("expected=1280x720@60fps,h264+aac,1.500s,90frames")
            }
            File(evidence, "r1-720p60-support.txt").writeText(report)
            assertTrue(tracks(local).any { it.startsWith("video/avc:1280x720") })
            assertTrue(tracks(local).any { it.startsWith("audio/") })
            println("UE100D_R1_60FPS_OK ${report.replace('\n', ' ')}")
        } finally {
            published.forEach { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
            runCatching { assets.remove(asset.id) }
            temp.delete()
        }
    }
}
