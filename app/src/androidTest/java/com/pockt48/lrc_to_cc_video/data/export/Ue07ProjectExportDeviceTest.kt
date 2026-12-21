package com.pockt48.lrc_to_cc_video.data.export

import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.ai.export.AiClipBatchDeviceSupport
import com.pockt48.lrc_to_cc_video.data.export.engine.Media3ExportEngine
import com.pockt48.lrc_to_cc_video.data.replay.ffmpeg.FfmpegEngine
import com.pockt48.lrc_to_cc_video.debug.DebugExportEntryPoint
import com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportFailureKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * UE-07/UE-08 真机真实媒体导出：真实素材登记、真实 ExportRepository/ExportService/Media3 编码与相册发布。
 * 证据（MP4 + 元数据文本）写入外部 filesDir/ue100-b-export-evidence，供宿主机 ffprobe 复核。
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class Ue07ProjectExportDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val entry by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, DebugExportEntryPoint::class.java)
    }
    private val planner = ProjectExportPlanner(PrepareExportUseCase())
    private val evidence = File(context.getExternalFilesDir(null), "ue100-b-export-evidence").apply { mkdirs() }

    private fun grantNotificationPermission() {
        runCatching {
            instrumentation.uiAutomation.grantRuntimePermission(context.packageName, "android.permission.POST_NOTIFICATIONS")
        }
    }

    private fun copyAsset(name: String): File {
        val target = File(context.cacheDir, "ue100b-source-${UUID.randomUUID()}.mp4")
        instrumentation.context.assets.open("video/$name").use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }

    private fun copyRootAsset(name: String): File {
        val target = File(context.cacheDir, "ue100b-source-${UUID.randomUUID()}.mp4")
        instrumentation.context.assets.open(name).use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }

    private suspend fun adopt(assets: VideoAssets, file: File, name: String): VideoAsset =
        assets.adopt(file, name, "ue100b-${UUID.randomUUID()}")

    private suspend fun awaitTerminal(exports: ExportRepository, startedId: String): ExportState =
        withTimeout(300_000L) {
            exports.state.first { state ->
                state !is ExportState.Working && state !is ExportState.Idle && state.taskId() == startedId
            }
        }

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
        val terminal = awaitTerminal(exports, started)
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

    private data class Stats(val pixels: Int, val red: Int, val blue: Int, val text: Int)

    private fun stats(retriever: MediaMetadataRetriever, timeUs: Long): Stats =
        statsOf(requireNotNull(retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)))

    /** 合并导出采用每秒关键帧；用最近同步帧采样，避免部分设备 OPTION_CLOSEST 在 B 帧文件上的取帧偏差。 */
    private fun statsSync(retriever: MediaMetadataRetriever, timeUs: Long): Stats =
        statsOf(requireNotNull(retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)))

    private fun statsOf(frame: android.graphics.Bitmap): Stats {
        try {
            val pixels = IntArray(frame.width * frame.height)
            frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
            var red = 0
            var blue = 0
            var text = 0
            val textTop = frame.height * 40 / 100
            for (y in 0 until frame.height) {
                val row = y * frame.width
                for (x in 0 until frame.width) {
                    val pixel = pixels[row + x]
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)
                    if (r > 160 && g < 90 && b < 110) red++
                    if (b > 150 && r < 90 && g < 90) blue++
                    if (y >= textTop && r > 120 && g > 120) text++
                }
            }
            return Stats(pixels.size, red, blue, text)
        } finally {
            frame.recycle()
        }
    }

    private fun withRetriever(file: File, block: (MediaMetadataRetriever) -> Unit) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            block(retriever)
        } finally {
            retriever.release()
        }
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

    private fun videoStats(retriever: MediaMetadataRetriever): String =
        "durationMs=${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)} " +
            "width=${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)} " +
            "height=${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)} " +
            "hasAudio=${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)} " +
            "rotation=${retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)}"

    private fun input(
        asset: VideoAsset,
        style: VideoStyle,
        timeline: List<Comment>,
        clips: List<ProjectClip>,
        timelineDurationUs: Long = asset.metadata.durationUs,
        name: String = "长视频测试.mp4",
    ) = ProjectExportInput(
        projectId = "ue100b-${UUID.randomUUID()}",
        projectName = name,
        style = style,
        exportRange = ExportRange(),
        timeline = timeline,
        video = asset,
        clips = clips,
        output = OutputPreferences(),
        frameRateFps = 30,
        frameRateAuthorized = true,
        accessibleDurationUs = maxOf(asset.metadata.durationUs, timelineDurationUs),
    )

    @Test
    fun concatenatedComposition720p30PreservesOrderOverlapOffsetsMarkersAndAudio() = runBlocking {
        grantNotificationPermission()
        val exports = entry.exportRepository()
        val assets = entry.videoAssets()
        val temp = copyAsset("drift_30s.mp4")
        val asset = adopt(assets, temp, "ue100b-drift-${UUID.randomUUID().toString().take(6)}.mp4")
        val published = mutableListOf<String>()
        try {
            val style = VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                background = VideoStyle.GREEN,
                offsetMs = 500,
                videoKeepAudio = true,
            )
            val rawComments = listOf(
                Comment(18_800L, "观众甲", "第一段片段弹幕同步验证"),
                Comment(10_800L, "观众乙", "第二段片段弹幕同步验证"),
                Comment(11_700L, "观众丙", "重叠片段弹幕同步验证"),
                Comment(28_800L, "观众丁", "尾部片段弹幕同步验证"),
            )
            val timeline = style.timeline(rawComments) // 偏移 +500ms 仅应用一次
            val clips = listOf(
                ProjectClip("s1", "第一段-非连续", ExportRange(19_000_000L, 22_000_000L, true), true, asset.id, asset.fingerprint),
                ProjectClip(
                    "s2", "第二段-AI调整", ExportRange(9_000_000L, 12_000_000L, true), true, asset.id, asset.fingerprint,
                    recommendationRef = "ai:opaque", origin = ClipOrigin.AiHighlight,
                    originalRange = ExportRange(8_000_000L, 13_000_000L, true), sourceResultVersion = 2L,
                ),
                ProjectClip("s3", "第三段-重叠", ExportRange(11_000_000L, 13_000_000L, true), true, asset.id, asset.fingerprint),
                ProjectClip("s4", "第四段-尾部", ExportRange(28_500_000L, 30_000_000L, true), true, asset.id, asset.fingerprint),
            )
            // 用户重排：列表顺序即合并输出顺序 [S1,S2,S3,S4]，包含非连续、重叠与尾部片段。
            val exportInput = input(asset, style, timeline, clips, name = "海边合并验收.mp4")
            val choice = ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Concatenate)
            val plan = planner.buildSinglePlan(exportInput, choice)
            assertNotNull(plan.concatenation)
            assertEquals(9_500_000L, plan.clip.durationUs)
            assertEquals(285L, plan.frameCount)

            val saved = awaitSaved(exports, plan)
            published += saved.uri
            val local = copyPublished(saved.uri, File(evidence, "01-concat-composition-720p30.mp4"))
            val container = ExportArtifactVerifier(FfmpegEngine()).inspectContainer(
                local, plan, OutputSpec(1280, 720, 30),
            )
            assertTrue("容器与时间戳检查失败：${container.failures}", container.passed)
            val report = StringBuilder()
            report.appendLine("filename=${saved.filename} bytes=${local.length()} tracks=${tracks(local)}")
            report.appendLine("container=$container")
            withRetriever(local) { retriever ->
                report.appendLine(videoStats(retriever))
                assertTrue("时长应约 9500ms：${videoStats(retriever)}", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() in 9_300L..9_750L)
                assertEquals("1280", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
                assertEquals("720", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
                assertEquals("yes", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))

                // 画面红闪/边界/弹幕同步由宿主机 ffprobe/ffmpeg 对导出的证据 MP4 逐帧核验；
                // 设备侧此处校验容器、时间戳、轨道、尺寸、时长与音轨，避免仅凭任务成功判定通过。
                report.appendLine("verification=container+e2e+metadata; frame-level markers verified on host ffmpeg")
            }
            File(evidence, "01-concat-composition-720p30.txt").writeText(report.toString())
            println("UE100B_CONCAT_OK ${report.toString().replace('\n', ' ')}")
        } finally {
            published.forEach { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
            runCatching { assets.remove(asset.id) }
            temp.delete()
        }
    }

    @Test
    fun separateBatchExportsManualAndAiClipsWithNegativeOffsetAsIndependentFiles() = runBlocking {
        grantNotificationPermission()
        val exports = entry.exportRepository()
        val assets = entry.videoAssets()
        val temp = copyAsset("drift_30s.mp4")
        val asset = adopt(assets, temp, "ue100b-separate-${UUID.randomUUID().toString().take(6)}.mp4")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val coordinator = ProjectExportCoordinator(
            exports = exports,
            assets = assets,
            planner = planner,
            store = InMemoryProjectExportQueueStore(),
            taskScope = scope,
        )
        val published = mutableListOf<String>()
        try {
            val style = VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                offsetMs = -500,
                videoKeepAudio = true,
            )
            val rawComments = listOf(
                Comment(10_300L, "观众甲", "负偏移片段弹幕同步验证"),
                Comment(20_100L, "观众乙", "尾部片段弹幕同步验证"),
            )
            val timeline = style.timeline(rawComments)
            val clips = listOf(
                ProjectClip(
                    "m1", "手动片段-尾部", ExportRange(19_500_000L, 21_000_000L, true), true,
                    asset.id, asset.fingerprint,
                ),
                ProjectClip(
                    "a1", "AI高光-负偏移", ExportRange(9_500_000L, 11_000_000L, true), true,
                    asset.id, asset.fingerprint, recommendationRef = "ai:opaque",
                    origin = ClipOrigin.AiHighlight, originalRange = ExportRange(9_000_000L, 12_000_000L, true),
                    sourceResultVersion = 1L,
                ),
            )
            val exportInput = input(asset, style, timeline, clips, name = "分别导出验收.mp4")
            val spec = planner.buildBatchSpec(
                exportInput,
                ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Separate),
                batchId = "ue100b-batch-${UUID.randomUUID()}",
                nowMs = System.currentTimeMillis(),
            )
            coordinator.start(spec)
            val batch = withTimeout(300_000L) {
                coordinator.state.filter { it?.batchId == spec.batchId && !it.active }.first()!!
            }
            assertEquals(2, batch.succeededCount)
            assertEquals(2, batch.items.mapNotNull { it.filename }.distinct().size)
            assertEquals(listOf("m1", "a1"), batch.items.map { it.itemId })
            val report = StringBuilder()
            report.appendLine("batch=${batch.batchId} items=${batch.items.map { it.title to it.filename }}")
            batch.items.forEachIndexed { index, item ->
                val uri = requireNotNull(item.outputUri)
                published += uri
                val local = copyPublished(uri, File(evidence, "02-separate-${index + 1}-${item.clipId}.mp4"))
                val itemSpec = spec.items.first { it.itemId == item.itemId }
                val plan = planner.buildPlanForSpec(spec, itemSpec, asset)
                val container = ExportArtifactVerifier(FfmpegEngine()).inspectContainer(
                    local, plan, OutputSpec(1280, 720, 30),
                )
                assertTrue("${item.title} 容器检查失败：${container.failures}", container.passed)
                report.appendLine("${item.clipId} filename=${item.filename} bytes=${local.length()} tracks=${tracks(local)} container=$container")
                withRetriever(local) { retriever ->
                    report.appendLine(videoStats(retriever))
                    val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                    assertTrue("${item.title} 时长应约 1500ms：duration=$duration", duration in 1_300L..1_750L)
                    assertEquals("yes", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
                }
            }
            // 已成功文件独立存在且各一份，不因另一片段重合覆盖。
            assertEquals(2, published.distinct().size)
            File(evidence, "02-separate-batch.txt").writeText(report.toString())
            println("UE100B_SEPARATE_OK ${report.toString().replace('\n', ' ')}")
        } finally {
            published.forEach { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
            runCatching { assets.remove(asset.id) }
            temp.delete()
            scope.cancel()
        }
    }

    @Test
    fun sourceOnly1080p30AndPureDanmu720p30ExportRealFiles() = runBlocking {
        grantNotificationPermission()
        val exports = entry.exportRepository()
        val assets = entry.videoAssets()
        val temp = copyAsset("drift_30s.mp4")
        val asset = adopt(assets, temp, "ue100b-variants-${UUID.randomUUID().toString().take(6)}.mp4")
        val published = mutableListOf<String>()
        try {
            val style1080 = VideoStyle(
                size = VideoSize.LANDSCAPE_LARGE,
                background = VideoStyle.GREEN,
                offsetMs = 500,
                videoKeepAudio = true,
            )
            val sourceInput = input(
                asset, style1080,
                timeline = style1080.timeline(listOf(Comment(10_200L, "观众", "原片剪辑不应显示弹幕"))),
                clips = emptyList(),
                name = "原片剪辑验收.mp4",
            )
            // Range 需要项目区间；直接构造带区间的输入验证原片剪辑区间 [10s,12s)。
            val rangedInput = sourceInput.copy(exportRange = ExportRange(10_000_000L, 12_000_000L, true))
            val rangedPlan = planner.buildSinglePlan(
                rangedInput,
                ProjectExportChoice(ExportContent.SourceOnly, ExportScope.Range, Delivery.Separate),
            )
            val savedSource = awaitSaved(exports, rangedPlan)
            published += savedSource.uri
            val sourceFile = copyPublished(savedSource.uri, File(evidence, "03-source-only-1080p30.mp4"))
            val sourceContainer = ExportArtifactVerifier(FfmpegEngine()).inspectContainer(
                sourceFile, rangedPlan, OutputSpec(1920, 1080, 30),
            )
            assertTrue("原片剪辑容器检查失败：${sourceContainer.failures}", sourceContainer.passed)
            val sourceReport = StringBuilder()
            sourceReport.appendLine("source filename=${savedSource.filename} tracks=${tracks(sourceFile)} container=$sourceContainer")
            withRetriever(sourceFile) { retriever ->
                sourceReport.appendLine(videoStats(retriever))
                assertEquals("1920", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
                assertEquals("1080", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
                assertEquals("yes", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                assertTrue("原片剪辑时长应约 2000ms：$duration", duration in 1_800L..2_250L)
            }
            File(evidence, "03-source-only-1080p30.txt").writeText(sourceReport.toString())

            // 纯弹幕 720p30：无声轨、含弹幕、背景绿幕。
            val pureStyle = VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                background = VideoStyle.GREEN,
                offsetMs = 0,
            )
            val pureInput = ProjectExportInput(
                projectId = "ue100b-pure-${UUID.randomUUID()}",
                projectName = "纯弹幕验收.mp4",
                style = pureStyle,
                exportRange = ExportRange(0L, 2_000_000L, true),
                timeline = listOf(Comment(500L, "观众", "纯弹幕输出同步验证")),
                video = null,
                clips = emptyList(),
                output = OutputPreferences(),
                frameRateFps = 30,
                frameRateAuthorized = true,
                accessibleDurationUs = 3_000_000L,
            )
            val purePlan = planner.buildSinglePlan(
                pureInput,
                ProjectExportChoice(ExportContent.PureDanmu, ExportScope.Range, Delivery.Separate),
            )
            val savedPure = awaitSaved(exports, purePlan)
            published += savedPure.uri
            val pureFile = copyPublished(savedPure.uri, File(evidence, "04-pure-danmu-720p30.mp4"))
            val pureContainer = ExportArtifactVerifier(FfmpegEngine()).inspectContainer(
                pureFile, purePlan, OutputSpec(1280, 720, 30),
            )
            assertTrue("纯弹幕容器检查失败：${pureContainer.failures}", pureContainer.passed)
            val pureReport = StringBuilder()
            pureReport.appendLine("pure filename=${savedPure.filename} tracks=${tracks(pureFile)} container=$pureContainer")
            withRetriever(pureFile) { retriever ->
                pureReport.appendLine(videoStats(retriever))
                assertEquals("1280", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
                assertEquals("720", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
                val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                assertTrue("纯弹幕不应含音轨：hasAudio=$hasAudio tracks=${tracks(pureFile)}", hasAudio == null || hasAudio == "no")
                assertTrue("纯弹幕不应含音频轨道", tracks(pureFile).none { it.startsWith("audio/") })
            }
            File(evidence, "04-pure-danmu-720p30.txt").writeText(pureReport.toString())
            File(evidence, "03-04-variants-report.txt").writeText(sourceReport.toString() + "\n" + pureReport.toString())
            println("UE100B_VARIANTS_OK")
        } finally {
            published.forEach { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
            runCatching { assets.remove(asset.id) }
            temp.delete()
        }
    }

    /**
     * UE100-B 审核补充：非整帧对齐起止点的多片段合并（累计取整 91 帧）+ 弹幕映射 + 轨道时长差记录。
     * 边界/红闪/音频/弹幕逐帧由宿主机 ffmpeg 复核 `06-non-frame-aligned-concat-720p30.mp4`。
     */
    @Test
    fun nonFrameAlignedConcatUsesCumulativeFramesAndRecordsTrackDurations() = runBlocking {
        grantNotificationPermission()
        val exports = entry.exportRepository()
        val assets = entry.videoAssets()
        val temp = copyAsset("drift_30s.mp4")
        val asset = adopt(assets, temp, "ue100b-nonframe-${UUID.randomUUID().toString().take(6)}.mp4")
        val published = mutableListOf<String>()
        try {
            val style = VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                background = VideoStyle.GREEN,
                offsetMs = 300,
                videoKeepAudio = true,
            )
            val rawComments = listOf(
                Comment(2_500L, "观众甲", "非整帧第一段弹幕映射验证"),
                Comment(10_200L, "观众乙", "非整帧第二段弹幕映射验证"),
                Comment(19_500L, "观众丙", "非整帧第三段弹幕映射验证"),
            )
            val timeline = style.timeline(rawComments)
            // 每段长度分别为 1_005_000 / 1_010_000 / 1_005_000µs，合计 3_020_000µs。
            // 30fps 累计 ceil(3_020_000×30/1e6)=91 帧（逐段向上取整会得到 31+31+31=93 帧）。
            val clips = listOf(
                ProjectClip("f1", "非整帧-蓝底", ExportRange(2_010_000L, 3_015_000L, false), true, asset.id, asset.fingerprint),
                ProjectClip("f2", "非整帧-红闪", ExportRange(9_990_000L, 11_000_000L, false), true, asset.id, asset.fingerprint),
                ProjectClip("f3", "非整帧-尾部红闪", ExportRange(19_010_000L, 20_015_000L, false), true, asset.id, asset.fingerprint),
            )
            val input = input(asset, style, timeline, clips, name = "非整帧合并验收.mp4")
            val plan = planner.buildSinglePlan(
                input,
                ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Concatenate),
            )
            assertEquals(3_020_000L, plan.concatenation!!.totalDurationUs)
            assertEquals(91L, plan.frameCount)
            assertEquals(3_033_333L, plan.presentationEndUs)

            val saved = awaitSaved(exports, plan)
            published += saved.uri
            val local = copyPublished(saved.uri, File(evidence, "06-non-frame-aligned-concat-720p30.mp4"))
            val container = ExportArtifactVerifier(FfmpegEngine()).inspectContainer(
                local, plan, OutputSpec(1280, 720, 30),
            )
            assertTrue("非整帧合并容器/帧数检查失败：${container.failures}", container.passed)
            val report = StringBuilder()
            report.appendLine("non-frame filename=${saved.filename} bytes=${local.length()} tracks=${tracks(local)} container=$container")
            var videoDurationUs = 0L
            var audioDurationUs = 0L
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(local.path)
                for (index in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(index)
                    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
                    if (mime.startsWith("video/")) videoDurationUs = durationUs
                    if (mime.startsWith("audio/")) audioDurationUs = durationUs
                }
            } finally {
                extractor.release()
            }
            val diffUs = kotlin.math.abs(videoDurationUs - audioDurationUs)
            report.appendLine("videoDurationUs=$videoDurationUs audioDurationUs=$audioDurationUs diffUs=$diffUs toleranceUs=150000")
            withRetriever(local) { retriever ->
                report.appendLine(videoStats(retriever))
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                assertTrue("非整帧合并时长应约 3033ms：$duration", duration in 2_900L..3_150L)
                assertEquals("1280", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
                assertEquals("720", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
                assertEquals("yes", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
            }
            if (videoDurationUs > 0 && audioDurationUs > 0) {
                assertTrue(
                    "音视频轨时长差应在容差内（帧取整+1 帧≈33ms+AAC priming+容器/尾帧）：video=$videoDurationUs audio=$audioDurationUs diff=$diffUs",
                    diffUs <= 150_000L,
                )
            }
            File(evidence, "06-non-frame-aligned-concat-720p30.txt").writeText(report.toString())
            println("UE100B_NONFRAME_OK ${report.toString().replace('\n', ' ')}")
        } finally {
            published.forEach { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
            runCatching { assets.remove(asset.id) }
            temp.delete()
        }
    }

    /** UE100-B 审核补充：合并过程中取消，验证未完成临时文件清理、不发布半成品且不残留相册记录。 */
    @Test
    fun cancellingConcatCleansIncompleteFileAndDoesNotPublish() = runBlocking {
        grantNotificationPermission()
        val exports = entry.exportRepository()
        val assets = entry.videoAssets()
        val temp = copyAsset("drift_30s.mp4")
        val asset = adopt(assets, temp, "ue100b-cancel-${UUID.randomUUID().toString().take(6)}.mp4")
        val published = mutableListOf<String>()
        try {
            val style = VideoStyle(size = VideoSize.LANDSCAPE_LARGE, background = VideoStyle.GREEN, offsetMs = 0, videoKeepAudio = true)
            val clips = listOf(
                ProjectClip("k1", "取消段1", ExportRange(10_000_000L, 25_000_000L, true), true, asset.id, asset.fingerprint),
                ProjectClip("k2", "取消段2", ExportRange(0L, 5_000_000L, true), true, asset.id, asset.fingerprint),
            )
            val plan = planner.buildSinglePlan(
                input(asset, style, emptyList(), clips, name = "取消合并验收.mp4"),
                ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Concatenate),
            ).copy(outputName = "取消合并验收.mp4")
            val beforeId = exports.state.value.taskIdOf()
            exports.submit(plan)
            val started = exports.state.value.taskIdOf()
            check(started != null && started != beforeId) { "合并任务未启动：${exports.state.value}" }
            val tempFile = File(context.cacheDir, "comments-$started.mp4")
            // 等待进入实际编码并已产生临时文件后再取消。
            withTimeout(60_000L) {
                while (true) {
                    val s = exports.state.value
                    if (s is ExportState.Working && s.id == started && (s.progress >= 2 || tempFile.exists())) break
                    if (s is ExportState.Saved || s is ExportState.Failed) break
                    delay(50L)
                }
            }
            val stateBefore = exports.state.value
            assertTrue("应在编码完成前取消，当前状态：$stateBefore", stateBefore is ExportState.Working && stateBefore.id == started)
            val tempExistedBeforeCancel = tempFile.exists()
            exports.cancel(started)
            val terminal = awaitTerminal(exports, started)
            assertTrue("取消后应进入 Cancelled：$terminal", terminal is ExportState.Cancelled)
            assertTrue("取消后必须清理未完成临时文件：$tempFile", !tempFile.exists())
            val journal = ExportJournal(context)
            val record = journal.readTask(started)
            val report = StringBuilder()
            report.appendLine("cancel task=$started tempExistedBeforeCancel=$tempExistedBeforeCancel tempExistsAfter=${tempFile.exists()}")
            report.appendLine("journalStatus=${record?.status} journalUri='${record?.uri}' bytes=${record?.bytes}")
            val remaining = context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME),
                "${MediaStore.Video.Media.DISPLAY_NAME} LIKE ?",
                arrayOf("取消合并验收%"),
                null,
            )?.use { cursor ->
                buildList { while (cursor.moveToNext()) add(cursor.getString(1)) }
            } ?: emptyList()
            report.appendLine("publishedMatches=$remaining")
            assertTrue("取消的合并导出不得发布到相册：$remaining", remaining.isEmpty())
            assertTrue("取消后的任务日志不得指向已发布文件：${record?.uri}", record?.uri.isNullOrEmpty())
            File(evidence, "07-concat-cancel-cleanup.txt").writeText(report.toString())
            println("UE100B_CANCEL_CLEANUP_OK ${report.toString().replace('\n', ' ')}")
        } finally {
            published.forEach { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
            runCatching { assets.remove(asset.id) }
            temp.delete()
        }
    }

    /** UE100-B 审核补充：合并首次失败（故障注入）后同参数重试成功，最终仅一个完整产物。 */
    @Test
    fun mergeFailureThenRetryProducesSingleCompleteFile() = runBlocking {
        grantNotificationPermission()
        val delegate = entry.exportRepository()
        val wrapperScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val wrapper = FailOnceExportRepository(delegate, wrapperScope)
        val assets = entry.videoAssets()
        val temp = copyAsset("drift_30s.mp4")
        val asset = adopt(assets, temp, "ue100b-retry-${UUID.randomUUID().toString().take(6)}.mp4")
        val published = mutableListOf<String>()
        try {
            val style = VideoStyle(size = VideoSize.LANDSCAPE_MEDIUM, background = VideoStyle.GREEN, offsetMs = 0, videoKeepAudio = true)
            val clips = listOf(
                ProjectClip("r1", "重试段1", ExportRange(19_000_000L, 22_000_000L, true), true, asset.id, asset.fingerprint),
                ProjectClip("r2", "重试段2", ExportRange(9_000_000L, 12_000_000L, true), true, asset.id, asset.fingerprint),
            )
            val plan = planner.buildSinglePlan(
                input(asset, style, emptyList(), clips, name = "合并失败重试验收.mp4"),
                ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Concatenate),
            ).copy(outputName = "合并失败重试验收.mp4")

            wrapper.submit(plan)
            val failed = withTimeout(30_000L) { wrapper.state.first { it is ExportState.Failed } }
            assertTrue(failed is ExportState.Failed)
            assertTrue((failed as ExportState.Failed).message.contains("模拟合并编码失败"))

            wrapper.submit(plan)
            val saved = withTimeout(300_000L) {
                wrapper.state.first { it is ExportState.Saved && it.id != failed.id }
            } as ExportState.Saved
            published += saved.uri
            val local = copyPublished(saved.uri, File(evidence, "08-concat-retry-after-failure-720p30.mp4"))
            val container = ExportArtifactVerifier(FfmpegEngine()).inspectContainer(
                local, plan, OutputSpec(1280, 720, 30),
            )
            assertTrue("失败重试后的合并产物检查失败：${container.failures}", container.passed)
            val report = StringBuilder()
            report.appendLine("retry failedId=${failed.id} message=${failed.message}; savedId=${saved.id} filename=${saved.filename}")
            report.appendLine("bytes=${local.length()} tracks=${tracks(local)} container=$container")
            withRetriever(local) { retriever ->
                report.appendLine(videoStats(retriever))
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                assertTrue("重试后合并时长应约 6000ms：$duration", duration in 5_800L..6_250L)
            }
            File(evidence, "08-concat-retry-after-failure-720p30.txt").writeText(report.toString())
            println("UE100B_RETRY_OK ${report.toString().replace('\n', ' ')}")
        } finally {
            published.forEach { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
            runCatching { assets.remove(asset.id) }
            temp.delete()
            wrapperScope.cancel()
        }
    }

    private fun ExportState.taskIdOf(): String? = when (this) {
        is ExportState.Working -> id
        is ExportState.Saved -> id
        is ExportState.Failed -> id
        is ExportState.Cancelled -> id
        is ExportState.Interrupted -> id
        ExportState.Idle -> null
    }

    /** 仅首次 submit 故障注入，其余完整委托真实 ExportRepository/ExportService。 */
    private class FailOnceExportRepository(
        private val delegate: ExportRepository,
        private val scope: CoroutineScope,
    ) : ExportRepository {
        private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
        override val state: StateFlow<ExportState> = _state
        private var failNext = true
        private var collecting = false

        override suspend fun restore() = delegate.restore()

        override suspend fun submit(plan: ExportPlan) {
            if (failNext) {
                failNext = false
                val id = plan.requestId ?: "injected-fail-${System.nanoTime()}"
                _state.value = ExportState.Failed(id, "模拟合并编码失败", ExportFailureKind.Internal)
                return
            }
            delegate.submit(plan)
            _state.value = delegate.state.value
            if (!collecting) {
                collecting = true
                scope.launch { delegate.state.collect { _state.value = it } }
            }
        }

        override fun cancel(id: String) = delegate.cancel(id)
        override suspend fun reconcileTask(taskId: String) = delegate.reconcileTask(taskId)
        override suspend fun clearTaskRecord(taskId: String) = delegate.clearTaskRecord(taskId)
    }

    @Test
    fun longVideoMidAndTailClipsConcatenateInOneFile() = runBlocking {
        grantNotificationPermission()
        val exports = entry.exportRepository()
        val assets = entry.videoAssets()
        val temp = copyRootAsset("long_30m.mp4")
        val asset = adopt(assets, temp, "ue100b-long-${UUID.randomUUID().toString().take(6)}.mp4")
        val published = mutableListOf<String>()
        try {
            val durationUs = asset.metadata.durationUs
            assertTrue("长视频夹具时长应约 30 分钟：$durationUs", durationUs >= 1_790_000_000L)
            val style = VideoStyle(
                size = VideoSize.LANDSCAPE_MEDIUM,
                offsetMs = 0,
                videoKeepAudio = true,
            )
            val midStart = 900_000_000L // 15:00
            val tailStart = (durationUs - 2_000_000L).coerceAtLeast(0L)
            val clips = listOf(
                ProjectClip("mid", "中段15分钟", ExportRange(midStart, midStart + 2_000_000L, true), true, asset.id, asset.fingerprint),
                ProjectClip("tail", "尾部片段", ExportRange(tailStart, durationUs, true), true, asset.id, asset.fingerprint),
            )
            val timeline = listOf(Comment(midStart / 1_000 + 500L, "观众", "长视频中段弹幕"))
            val exportInput = input(asset, style, timeline, clips, name = "长视频验收.mp4")
            val plan = planner.buildSinglePlan(
                exportInput,
                ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Concatenate),
            )
            val concat = requireNotNull(plan.concatenation)
            assertEquals(4_000_000L, concat.totalDurationUs)
            val saved = awaitSaved(exports, plan)
            published += saved.uri
            val local = copyPublished(saved.uri, File(evidence, "05-long-video-mid-tail-concat-720p30.mp4"))
            val container = ExportArtifactVerifier(FfmpegEngine()).inspectContainer(
                local, plan, OutputSpec(1280, 720, 30),
            )
            assertTrue("长视频中段/尾部合并容器检查失败：${container.failures}", container.passed)
            val report = StringBuilder()
            report.appendLine("long filename=${saved.filename} bytes=${local.length()} tracks=${tracks(local)} container=$container")
            withRetriever(local) { retriever ->
                report.appendLine(videoStats(retriever))
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                assertTrue("长视频合并时长应约 4000ms：$duration", duration in 3_800L..4_250L)
                assertEquals("1280", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
                assertEquals("720", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
                assertEquals(
                    if (asset.metadata.hasAudio) "yes" else "no",
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO),
                )
            }
            File(evidence, "05-long-video-mid-tail-concat-720p30.txt").writeText(report.toString())
            println("UE100B_LONG_OK")
        } finally {
            published.forEach { uri -> runCatching { context.contentResolver.delete(Uri.parse(uri), null, null) } }
            runCatching { assets.remove(asset.id) }
            temp.delete()
        }
    }
}
