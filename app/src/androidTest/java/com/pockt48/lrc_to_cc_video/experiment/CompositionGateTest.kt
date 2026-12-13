package com.pockt48.lrc_to_cc_video.experiment

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock.elapsedRealtime
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.util.Clock
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.CanvasOverlay
import androidx.media3.effect.Crop
import androidx.media3.effect.FrameCache
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.export.CommentRenderer
import com.pockt48.lrc_to_cc_video.data.lrc.Lrc
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.model.videoContentBounds
import com.pockt48.lrc_to_cc_video.domain.model.videoRegionBounds
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assume.assumeTrue
import org.junit.Test

@UnstableApi
class CompositionGateTest {
    private val args = InstrumentationRegistry.getArguments()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "g104")
    private val height = args.getString("height", "720").toInt()
    private val width = height * 16 / 9
    private val startUs = args.getString("startUs", "1012345").toLong()
    private val durationMs = args.getString("durationMs", "3000").toLong()
    private val order = args.getString("order", "clock")
    private val renderedUs = AtomicLong(-1)
    private val draws = AtomicLong()
    private val region = videoRegionBounds(
        if (args.getString("narrow") == "yes") NormalizedRect(0f, 0f, .25f, 1f)
        else NormalizedRect(0f, .125f, .5f, .875f),
        width,
        height,
    )

    @Test
    fun measureComposition() {
        val id = args.getString("gate104")
        assumeTrue(id != null)
        require(id!!.matches(Regex("[a-zA-Z0-9_]+")))
        val source = args.getString("source", "b")
        require(source.matches(Regex("[a-zA-Z0-9_]+")))
        val original = File(dir, "$source.mp4")
        require(original.isFile)
        val journal = File(dir, "$id.state")
        // 批量驱动复用同一 id 重跑时清理上一轮残留；单独复现失败场景不传该参数，保留单所有者校验。
        if (args.getString("freshJournal") == "yes") {
            for (suffix in listOf("state", "pid", "partial", "png", "result")) {
                File(dir, "$id.$suffix").delete()
            }
            File(dir, "$id-result.mp4").delete()
        }
        check(journal.createNewFile())
        File(dir, "$id.pid").writeText(Process.myPid().toString())
        journal.writeText("preparing")
        val lease = ParcelFileDescriptor.open(original, ParcelFileDescriptor.MODE_READ_ONLY)
        val png = File(dir, "$id.png")
        try {
            if (args.getString("unlinkFixture") == "yes") {
                require(source == "disposable")
                check(original.delete())
            }
            val output = File(dir, "$id.partial")
            check(output.createNewFile())
            probe(File("/proc/self/fd/${lease.fd}"), output, png, journal)
        } finally {
            if (journal.readText() in setOf("preparing", "cancelled", "done", "failed")) {
                lease.close()
                check(!png.exists() || png.delete())
            }
        }
    }

    private fun probe(input: File, output: File, png: File, journal: File) {
        val id = journal.nameWithoutExtension
        val extractor = MediaExtractor()
        val formats = try {
            extractor.setDataSource(input.path)
            List(extractor.trackCount, extractor::getTrackFormat)
        } finally {
            extractor.release()
        }
        val types = formats.map { it.getString(MediaFormat.KEY_MIME) }
        require(types.all { it == MimeTypes.VIDEO_H264 || it == MimeTypes.AUDIO_AAC })
        val video = formats[types.indexOf(MimeTypes.VIDEO_H264)]
        require(video.optionalInt(MediaFormat.KEY_COLOR_TRANSFER) !in listOf(6, 7)) { "暂不支持 HDR/HLG" }
        val audio = MimeTypes.AUDIO_AAC in types && args.getString("keep") != "no"
        val composeStartMs = elapsedRealtime()
        val composition = compose(input, video, audio, png)
        // 阶段日志只用于定位耗时边界，不含文件路径，也不参与任何断言。
        Log.i("Gate105", "stage=composition_built task=$id atMs=${elapsedRealtime() - composeStartMs}")
        journal.writeText("running")
        val sampler = if (args.getString("sample105") == "yes") ResourceSampler("Gate105").also { it.start() } else null
        val result = try {
            export(composition, output, journal)
        } finally {
            sampler?.finish()
        }
        Log.i("Gate104", "$id $result bytes=${output.length()} draws=$draws lastUs=$renderedUs")
        if (args.getString("expectBlocked") == "yes") {
            check(result == "blocked" && output.exists() && journal.readText().startsWith("blocked"))
            return
        }
        if (result == "failed") {
            check(!output.exists() || output.delete())
            journal.writeText("failed")
            error("Export failed, see Gate104")
        }
        if (result == "cancelled") {
            val bytes = output.length()
            Thread.sleep(500)
            check(bytes == output.length())
            check(!output.exists() || output.delete())
            journal.writeText(result)
            check(args.containsKey("cancelMs") || args.containsKey("stallMs"))
        } else {
            check(result == "done") { result }
            check(!args.containsKey("cancelMs")) { "completed before cancellation" }
            check(output.renameTo(File(dir, "$id-result.mp4").also { check(!it.exists()) }))
            journal.writeText(result)
        }
    }

    /** 同一进程连续多轮导出，观察每轮结束后的稳定内存、FD 与线程数趋势。 */
    @Test
    fun repeatComposition() {
        val prefix = args.getString("repeat105")
        assumeTrue(prefix != null)
        require(prefix!!.matches(Regex("[a-zA-Z0-9_]+")))
        val source = args.getString("source", "checkedB")
        require(source.matches(Regex("[a-zA-Z0-9_]+")))
        val original = File(dir, "$source.mp4")
        require(original.isFile)
        val rounds = args.getString("rounds105", "5").toInt()
        val info = Debug.MemoryInfo()
        val startedMs = elapsedRealtime()
        for (index in 1..rounds) {
            val id = "$prefix-r$index"
            val journal = File(dir, "$id.state")
            check(journal.createNewFile())
            val output = File(dir, "$id.partial")
            check(output.createNewFile())
            val png = File(dir, "$id.png")
            val lease = ParcelFileDescriptor.open(original, ParcelFileDescriptor.MODE_READ_ONLY)
            try {
                probe(File("/proc/self/fd/${lease.fd}"), output, png, journal)
            } finally {
                lease.close()
            }
            // 等编码器与 Muxer 释放后再读，避免把正在释放的内存误判为泄漏。
            Thread.sleep(3000)
            Debug.getMemoryInfo(info)
            Log.i(
                "Gate105",
                "repeat round=$index at_ms=${elapsedRealtime() - startedMs} pss_kb=${info.totalPss} " +
                    "java_kb=${info.getMemoryStat("summary.java-heap")} " +
                    "native_kb=${info.getMemoryStat("summary.native-heap")} " +
                    "graphics_kb=${info.getMemoryStat("summary.graphics")} " +
                    "swap_kb=${info.getMemoryStat("summary.total-swap")} " +
                    "rss_kb=${procStatusKb("VmRSS")} fd=${File("/proc/self/fd").list()?.size} " +
                    "threads=${procStatusKb("Threads")}",
            )
        }
    }

    /** Separate instrumentation invocation. Never infer a dead writer from an idle file. */
    @Test
    fun recoverAfterOwnerExit() {
        val id = args.getString("recover104")
        assumeTrue(id != null)
        require(id!!.matches(Regex("[a-zA-Z0-9_]+")))
        val pid = File(dir, "$id.pid").readText().toInt()
        check(pid > 0)
        try {
            Os.kill(pid, 0)
            error("Owner still present, keeping files")
        } catch (e: ErrnoException) {
            if (e.errno != OsConstants.ESRCH) throw e
        }
        val journal = File(dir, "$id.state")
        val stage = journal.readText().substringBefore(' ')
        check(stage in setOf("running", "cancelling", "blocked", "preparing"))
        check(!File(dir, "$id-result.mp4").exists())
        for (suffix in listOf("partial", "png")) {
            val file = File(dir, "$id.$suffix")
            check(!file.exists() || file.delete())
        }
        journal.writeText("interrupted")
    }

    private fun MediaFormat.optionalInt(key: String) = if (containsKey(key)) getInteger(key) else 0

    /** Scan from the preceding sync sample, comparing presentation times even in decode order. */
    private fun previousFrameUs(file: File): Long {
        if (startUs == 0L) return 0L
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            extractor.selectTrack((0 until extractor.trackCount).first {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == MimeTypes.VIDEO_H264
            })
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            var previousUs = -1L
            while (extractor.sampleTime >= 0) {
                val ptsUs = extractor.sampleTime
                if (ptsUs <= startUs) previousUs = maxOf(previousUs, ptsUs)
                if (ptsUs > startUs && extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) break
                if (!extractor.advance()) break
            }
            check(previousUs >= 0) { "Cannot establish predecessor for $startUs" }
            if (args.getString("warm") == "yes") {
                extractor.seekTo((previousUs - 500_000).coerceAtLeast(0), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val syncUs = extractor.sampleTime
                check(syncUs in 0..previousUs)
                return syncUs
            }
            return previousUs
        } finally {
            extractor.release()
        }
    }

    private fun compose(file: File, format: MediaFormat, audio: Boolean, png: File): Composition {
        val rotated = format.optionalInt(MediaFormat.KEY_ROTATION) % 180 != 0
        val mode = if (args.getString("fit") == "yes") VideoFitMode.Fit else VideoFitMode.Crop
        val displayWidth = format.getInteger(if (rotated) "height" else "width")
        val displayHeight = format.getInteger(if (rotated) "width" else "height")
        val bounds = videoContentBounds(region, displayWidth, displayHeight, mode)
        val x = (region.width / bounds.width).coerceAtMost(1f)
        val y = (region.height / bounds.height).coerceAtMost(1f)
        val crop = Crop(-x, x, -y, y)
        val hold = args.getString("hold") == "yes"
        // 定位实验开关：只削减本测试的构造成分，生产构造保持 10.4 冻结不变。
        // overlayOff 去顶层 OverlayEffect；noCache 在 hold 下去掉 FrameCache。
        val diag = args.getString("diag105", "")
        val videoStartUs = if (hold) previousFrameUs(file) else startUs
        fun clipped(fromUs: Long): MediaItem {
            val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionUs(fromUs)
                .setEndPositionUs(startUs + durationMs * 1000).build()
            return MediaItem.Builder().setUri(Uri.fromFile(file)).setClippingConfiguration(clip).build()
        }
        val itemEffects = if (hold) {
            if (diag == "noCache") {
                listOf(crop, PreviousFrameEffect(startUs - videoStartUs, durationMs * 1000))
            } else {
                listOf(crop, FrameCache(2), PreviousFrameEffect(startUs - videoStartUs, durationMs * 1000))
            }
        } else {
            listOf(crop)
        }
        val item = EditedMediaItem.Builder(clipped(videoStartUs))
            .setEffects(Effects(emptyList(), itemEffects)).setRemoveAudio(!audio || hold)
            .apply { if (!hold) setFrameRate(30) }.build()
        val stream = if (audio && !hold) {
            EditedMediaItemSequence.withAudioAndVideoFrom(listOf(item))
        } else {
            EditedMediaItemSequence.withVideoFrom(listOf(item))
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.BLUE)
        png.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
        val image = EditedMediaItem.Builder(
            MediaItem.Builder().setUri(Uri.fromFile(png)).setImageDurationMs(durationMs).build(),
        ).setFrameRate(30).build()
        fun picture() = EditedMediaItemSequence.withVideoFrom(listOf(image))
        val sequences = when (order) {
            "video" -> listOf(stream, picture())
            "background" -> listOf(picture(), stream)
            "clock" -> listOf(picture(), stream, picture())
            else -> error(order)
        }.toMutableList()
        if (hold && audio) {
            val sound = EditedMediaItem.Builder(clipped(startUs)).setRemoveVideo(true).build()
            sequences.add(EditedMediaItemSequence.withAudioFrom(listOf(sound)))
        }
        val settings = object : VideoCompositorSettings {
            override fun getOutputSize(inputSizes: List<Size>) = Size(width, height)

            override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): StaticOverlaySettings {
                val builder = StaticOverlaySettings.Builder()
                if (order == "clock" && inputId == 0) builder.setAlphaScale(0f)
                if (inputId == sequences.indexOf(stream)) {
                    builder.setBackgroundFrameAnchor(region.width.toFloat() / width - 1f, 0f)
                        .setScale(bounds.width * x / cropWidth, bounds.height * y / cropHeight)
                }
                return builder.build()
            }

            private val cropWidth = kotlin.math.max(1, Math.round(displayWidth * x))
            private val cropHeight = kotlin.math.max(1, Math.round(displayHeight * y))
        }
        val overlayEffects = if (diag == "overlayOff") emptyList() else listOf(OverlayEffect(listOf(overlay())))
        return Composition.Builder(sequences).setVideoCompositorSettings(settings)
            .setTransmuxAudio(audio && args.getString("audioCopy") == "yes")
            .setEffects(Effects(emptyList(), overlayEffects)).build()
    }

    private fun overlay(): CanvasOverlay {
        val style = VideoStyle(offsetMs = args.getString("offsetMs", "250").toInt())
        val rows = if (args.getString("lrc") == "yes") {
            Lrc.parse(Lrc.readText(File(dir, "long.lrc").inputStream())).comments.also { check(it.isNotEmpty()) }
        } else {
            List(900) { Comment(it * 500L, "幕刻", "留言 $it") }
        }
        val renderer = CommentRenderer(style.timeline(rows), style, width / 2, height)
        val paint = Paint().apply { color = Color.RED }
        return object : CanvasOverlay(true) {
            override fun onDraw(canvas: Canvas, presentationTimeUs: Long) {
                canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                canvas.drawRect(40f, 200f, 100f, 260f, paint)
                canvas.save()
                canvas.translate(width / 2f, 0f)
                renderer.draw(canvas, startUs + presentationTimeUs, CommentRenderer.TRANSPARENT)
                canvas.restore()
                renderedUs.set(presentationTimeUs)
                draws.incrementAndGet()
            }
        }
    }

    private fun export(composition: Composition, output: File, journal: File): String {
        val thread = HandlerThread("Gate104").apply { start() }
        val handler = Handler(thread.looper)
        val state = AtomicReference("running")
        val done = CountDownLatch(1)
        val startedMs = elapsedRealtime()
        lateinit var transformer: Transformer
        fun stage(name: String) =
            Log.i("Gate105", "stage=$name task=${journal.nameWithoutExtension} atMs=${elapsedRealtime() - startedMs}")
        fun finish(status: String) {
            check(thread == Thread.currentThread())
            if (state.compareAndSet("running", status)) {
                stage(if (status == "done") "done" else status)
                done.countDown()
            }
        }
        handler.post {
            try {
                transformer = Transformer.Builder(context).setLooper(thread.looper)
                    .apply {
                        if (args.getString("singlePending") == "yes") {
                            check(Build.VERSION.SDK_INT >= 31)
                            val factory = SinglePendingDecoderFactory(DefaultDecoderFactory.Builder(context).build())
                            setAssetLoaderFactory(DefaultAssetLoaderFactory(context, factory, Clock.DEFAULT, null))
                        }
                    }
                    .setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, result: ExportResult) = finish("done")
                        override fun onError(composition: Composition, result: ExportResult, e: ExportException) {
                            Log.e("Gate104", "export", e)
                            finish("failed")
                        }
                    }).build()
                check(transformer.applicationLooper == thread.looper)
                // Fault injection only. This models a busy application looper, not a native deadlock.
                if (args.containsKey("stallMs")) Thread.sleep(args.getString("stallMs")!!.toLong())
                if (state.get() == "running") transformer.start(composition, output.path)
                stage("started")
            } catch (e: Exception) {
                Log.e("Gate104", "start", e)
                finish("failed")
            }
        }
        var lastMs = startedMs
        var lastUs = -1L
        var bytes = 0L
        val cancelMs = args.getString("cancelMs", Long.MAX_VALUE.toString()).toLong()
        val idleLimitMs = if (args.containsKey("stallMs")) 1000L else 30_000L
        val progress = ProgressHolder()
        var recordedMs = startedMs
        var firstFrameLogged = false
        while (!done.await(250, TimeUnit.MILLISECONDS)) {
            val now = elapsedRealtime()
            if (renderedUs.get() > lastUs || output.length() > bytes) {
                if (!firstFrameLogged) {
                    firstFrameLogged = true
                    stage("first_frame")
                }
                lastMs = now
                lastUs = renderedUs.get()
                bytes = output.length()
            }
            if (now - recordedMs >= 2000) {
                journal.writeText("running lastMs=$lastMs pts=$lastUs bytes=$bytes")
                recordedMs = now
            }
            if (now - lastMs >= idleLimitMs || now - startedMs >= cancelMs) {
                if (!state.compareAndSet("running", "cancelling")) break
                journal.writeText("cancelling lastMs=$lastMs pts=$lastUs bytes=$bytes")
                Log.w("Gate104", "cancel lastMs=$lastMs pts=$lastUs bytes=$bytes")
                handler.post {
                    try {
                        transformer.cancel()
                        state.set("cancelled")
                    } catch (e: Exception) {
                        state.set(e.toString())
                        Log.e("Gate104", "cancel", e)
                    } finally {
                        done.countDown()
                    }
                }
                if (!done.await(5, TimeUnit.SECONDS)) {
                    journal.writeText("blocked lastMs=$lastMs pts=$lastUs bytes=$bytes")
                    thread.quitSafely()
                    if (args.getString("expectBlocked") == "yes") return "blocked"
                    error("cancel blocked, quarantine $output")
                }
                break
            }
            handler.post {
                if (state.get() == "running") {
                    try {
                        transformer.getProgress(progress)
                    } catch (e: IllegalStateException) {
                        Log.e("Gate104", "progress", e)
                    }
                }
            }
        }
        thread.quitSafely()
        thread.join(2000)
        check(!thread.isAlive)
        val elapsedMs = elapsedRealtime() - startedMs
        // 批量驱动侧 adb logcat -d 偶发整段返空，耗时随之丢失；同一份数据再落盘一份，保底可追溯。
        File(journal.parentFile, "${journal.nameWithoutExtension}.result")
            .writeText("elapsedMs=$elapsedMs state=${state.get()}")
        Log.i("Gate104", "elapsedMs=$elapsedMs state=$state")
        return state.get()
    }
}
