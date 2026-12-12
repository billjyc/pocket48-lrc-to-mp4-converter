package com.pockt48.lrc_to_cc_video.experiment

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock.elapsedRealtime
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.VideoCompositorSettings
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Crop
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.Codec
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.domain.model.NormalizedRect
import com.pockt48.lrc_to_cc_video.domain.model.VideoFitMode
import com.pockt48.lrc_to_cc_video.domain.model.videoContentBounds
import com.pockt48.lrc_to_cc_video.domain.model.videoRegionBounds
import java.io.File
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlin.math.roundToInt
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * 10.4 G6/G9 剩余缺口的真机注入测试。
 *
 * 每个用例由 `-e gate104r <id>` 选择任务 ID，`-e case <name>` 选择场景；不带参数时 Assume 跳过。
 * 产物一律留在 `files/g104`，测试夹具 `b.mp4`/`bframes.mp4` 只读不删。
 */
@UnstableApi
class Gate104ReliabilityTest {
    private val args = InstrumentationRegistry.getArguments()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File(context.filesDir, "g104")
    private val startUs = args.getString("startUs", "1012345").toLong()
    private val durationMs = args.getString("durationMs", "3000").toLong()

    @Test
    fun runCase() {
        val id = args.getString("gate104r")
        assumeTrue(id != null)
        require(id!!.matches(Regex("[a-zA-Z0-9_]+")))
        val case = args.getString("case")
        assumeTrue(case != null)
        Log.i("Gate104R", "$id case=$case sdk=${android.os.Build.VERSION.SDK_INT}")
        when (case) {
            "encoderUnavailable" -> encoderUnavailable(id)
            "outputUnwritable" -> outputUnwritable(id)
            "killDuringWrite" -> killDuringWrite(id)
            "concurrentCancel" -> concurrentCancel(id)
            "cacheCleanupKeepsLease" -> cacheCleanupKeepsLease(id)
            "projectSwitch" -> projectSwitch(id)
            "uriWithoutGrant" -> uriWithoutGrant(id)
            "templateReplacedMidTask" -> templateReplacedMidTask(id)
            else -> error("未知用例 $case")
        }
    }

    /** 透明图时钟（input 0，alpha 0）+ 视频副流（input 1）+ 不透明背景（input 2），统一 30fps 输出。 */
    private fun compose(
        videoItem: MediaItem,
        sourceDisplay: Size,
        backgroundPng: File,
        outputWidth: Int,
        outputHeight: Int,
        imageDurationMs: Long,
    ): Composition {
        val region = videoRegionBounds(NormalizedRect(0f, .125f, .5f, .875f), outputWidth, outputHeight)
        val bounds = videoContentBounds(region, sourceDisplay.width, sourceDisplay.height, VideoFitMode.Crop)
        val x = (region.width / bounds.width).coerceAtMost(1f)
        val y = (region.height / bounds.height).coerceAtMost(1f)
        val cropWidth = max(1, (sourceDisplay.width * x).roundToInt())
        val cropHeight = max(1, (sourceDisplay.height * y).roundToInt())
        val stream = EditedMediaItem.Builder(videoItem)
            .setEffects(Effects(emptyList(), listOf(Crop(-x, x, -y, y))))
            .setRemoveAudio(true)
            .setFrameRate(30)
            .build()
        fun picture(): EditedMediaItem = EditedMediaItem.Builder(
            MediaItem.Builder().setUri(Uri.fromFile(backgroundPng)).setImageDurationMs(imageDurationMs).build(),
        ).setFrameRate(30).build()
        val sequences = listOf(
            EditedMediaItemSequence.withVideoFrom(listOf(picture())),
            EditedMediaItemSequence.withVideoFrom(listOf(stream)),
            EditedMediaItemSequence.withVideoFrom(listOf(picture())),
        )
        val settings = object : VideoCompositorSettings {
            override fun getOutputSize(inputSizes: List<Size>) = Size(outputWidth, outputHeight)

            override fun getOverlaySettings(inputId: Int, presentationTimeUs: Long): StaticOverlaySettings {
                val builder = StaticOverlaySettings.Builder()
                when (inputId) {
                    0 -> builder.setAlphaScale(0f)
                    1 -> builder.setBackgroundFrameAnchor(region.width.toFloat() / outputWidth - 1f, 0f)
                        .setScale(bounds.width * x / cropWidth, bounds.height * y / cropHeight)
                }
                return builder.build()
            }
        }
        return Composition.Builder(sequences).setVideoCompositorSettings(settings).build()
    }

    private fun clippedItem(uri: Uri, fromUs: Long, toUs: Long): MediaItem {
        val clip = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionUs(fromUs).setEndPositionUs(toUs).build()
        return MediaItem.Builder().setUri(uri).setClippingConfiguration(clip).build()
    }

    private fun videoFormat(path: String): MediaFormat {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(path)
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                if (format.getString(MediaFormat.KEY_MIME) == MimeTypes.VIDEO_H264) return format
            }
            error("$path 中没有 H.264 视频轨")
        } finally {
            extractor.release()
        }
    }

    /** 旋转后的显示尺寸。 */
    private fun MediaFormat.displaySize(): Size {
        val rotated = containsKey(MediaFormat.KEY_ROTATION) && getInteger(MediaFormat.KEY_ROTATION) % 180 != 0
        return if (rotated) Size(getInteger("height"), getInteger("width")) else Size(getInteger("width"), getInteger("height"))
    }

    private class VideoTrack(val widthPx: Int, val heightPx: Int, val samples: Int)

    private fun videoTrack(file: File): VideoTrack {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                if (format.getString(MediaFormat.KEY_MIME) != MimeTypes.VIDEO_H264) continue
                extractor.selectTrack(index)
                var samples = 0
                while (extractor.sampleTime >= 0) {
                    samples++
                    if (!extractor.advance()) break
                }
                return VideoTrack(format.getInteger("width"), format.getInteger("height"), samples)
            }
            error("${file.path} 中没有 H.264 视频轨")
        } finally {
            extractor.release()
        }
    }

    private fun journalFor(id: String) = File(dir, "$id.state")

    private fun resultFor(id: String) = File(dir, "$id-result.mp4")

    /** 新建 journal 与 pid，禁止复用旧 ID。 */
    private fun beginJournal(id: String): File {
        check(dir.isDirectory || dir.mkdirs())
        val journal = journalFor(id)
        check(journal.createNewFile()) { "ID $id 已存在，换新 ID" }
        File(dir, "$id.pid").writeText(Process.myPid().toString())
        journal.writeText("preparing")
        return journal
    }

    private fun drawBackground(png: File, color: Int = Color.BLUE) {
        val bitmap = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        png.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
    }

    private fun fixture(name: String): File {
        val file = File(dir, "$name.mp4")
        require(file.isFile) { "缺少夹具 ${file.path}" }
        return file
    }

    private class ExportRun(
        val state: String,
        val error: ExportException?,
        val thrown: Throwable?,
        val elapsedMs: Long,
        val bytes: Long,
        val cancelNotes: List<String>,
    )

    /**
     * 受控导出：handler 线程持有 Transformer，本线程按 250ms 轮询产物长度写入 journal。
     * cancelWhenBytes/cancelAtMs 触发取消，doubleCancel 让两个线程同一时刻并发 cancel，
     * killAtBytes 触发故意杀进程，afterStart 在启动 3s 后回调用于中途替换模板。
     */
    private fun export(
        composition: Composition,
        output: File,
        journal: File,
        videoMime: String = MimeTypes.VIDEO_H264,
        encoderFactory: Codec.EncoderFactory? = null,
        cancelWhenBytes: Long = -1L,
        cancelAtMs: Long = Long.MAX_VALUE,
        doubleCancel: Boolean = false,
        idleLimitMs: Long = 30_000L,
        killAtBytes: Long = -1L,
        afterStart: ((Long) -> Unit)? = null,
    ): ExportRun {
        val thread = HandlerThread("Gate104R").apply { start() }
        val handler = Handler(thread.looper)
        val state = AtomicReference("running")
        val error = AtomicReference<ExportException?>()
        val thrown = AtomicReference<Throwable?>()
        val done = CountDownLatch(1)
        val startedMs = elapsedRealtime()
        val cancelNotes = Collections.synchronizedList(mutableListOf<String>())
        lateinit var transformer: Transformer
        fun finish(status: String) {
            if (state.compareAndSet("running", status)) done.countDown()
        }
        handler.post {
            try {
                transformer = Transformer.Builder(context).setLooper(thread.looper)
                    .setVideoMimeType(videoMime)
                    .apply { if (encoderFactory != null) setEncoderFactory(encoderFactory) }
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, result: ExportResult) = finish("done")

                        override fun onError(
                            composition: Composition,
                            result: ExportResult,
                            e: ExportException,
                        ) {
                            Log.e("Gate104", "export error", e)
                            Log.e(
                                "Gate104R",
                                "onError code=${e.errorCode} name=${e.errorCodeName} " +
                                    "cause=${e.cause?.javaClass?.name} message=${e.message}",
                            )
                            error.set(e)
                            finish("failed")
                        }
                    }).build()
                if (state.get() == "running") transformer.start(composition, output.path)
            } catch (e: Throwable) {
                Log.e("Gate104R", "start threw ${e.javaClass.name}: ${e.message}")
                thrown.set(e)
                finish("failed")
            }
        }
        var lastMs = startedMs
        var previousBytes = 0L
        var growth = 0
        var hookFired = false
        var cancelled = false
        while (!done.await(250, TimeUnit.MILLISECONDS)) {
            val now = elapsedRealtime()
            val elapsed = now - startedMs
            val length = output.length()
            val grew = length > previousBytes
            if (grew) {
                lastMs = now
                previousBytes = length
            }
            journal.writeText("running bytes=$length elapsedMs=$elapsed")
            if (afterStart != null && !hookFired && elapsed >= 3000) {
                hookFired = true
                afterStart(elapsed)
            }
            if (killAtBytes > 0 && length >= killAtBytes) {
                growth = if (grew) growth + 1 else 0
                if (growth >= 3) {
                    journal.writeText("running bytes=$length killedAtMs=$elapsed")
                    Log.w("Gate104R", "killProcess bytes=$length elapsedMs=$elapsed fd=${output.path}")
                    Process.killProcess(Process.myPid())
                }
            }
            val stalled = now - lastMs >= idleLimitMs
            if (!cancelled && (stalled || elapsed >= cancelAtMs || (cancelWhenBytes > 0 && length >= cancelWhenBytes))) {
                cancelled = true
                Log.w("Gate104R", "cancel requested stalled=$stalled elapsedMs=$elapsed bytes=$length")
                val callers = if (doubleCancel) 2 else 1
                val cancelDone = CountDownLatch(callers)
                val gate = CountDownLatch(1)
                repeat(callers) { index ->
                    Thread({
                        try {
                            gate.await()
                        } catch (e: InterruptedException) {
                            Thread.currentThread().interrupt()
                        }
                        handler.post {
                            try {
                                transformer.cancel()
                                cancelNotes.add("#${index + 1} ok")
                            } catch (e: Throwable) {
                                cancelNotes.add("#${index + 1} ${e.javaClass.simpleName}: ${e.message}")
                                Log.e("Gate104R", "cancel #${index + 1}", e)
                            } finally {
                                cancelDone.countDown()
                            }
                        }
                    }, "cancel-$index").start()
                }
                gate.countDown()
                val posted = cancelDone.await(10, TimeUnit.SECONDS)
                cancelNotes.add("bothPosted=$posted")
                finish(if (stalled) "stalled" else "cancelled")
                break
            }
        }
        thread.quitSafely()
        thread.join(2000)
        val elapsed = elapsedRealtime() - startedMs
        Log.i(
            "Gate104R",
            "export state=${state.get()} elapsedMs=$elapsed bytes=${output.length()} " +
                "alive=${thread.isAlive} notes=$cancelNotes",
        )
        return ExportRun(state.get(), error.get(), thrown.get(), elapsed, output.length(), cancelNotes.toList())
    }

    /** G6 编码器不可用：请求尺寸超过 H.264 编码器能力上界，或显式指定设备无编码器的 MIME。 */
    private fun encoderUnavailable(id: String) {
        val mode = args.getString("encMode", "width")
        var capsMaxWidth = 0
        val encoderMimes = mutableSetOf<String>()
        for (info in MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos) {
            if (!info.isEncoder) continue
            for (type in info.supportedTypes) {
                encoderMimes.add(type.lowercase())
                if (!type.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true)) continue
                val video = runCatching { info.getCapabilitiesForType(type).videoCapabilities }.getOrNull() ?: continue
                capsMaxWidth = max(capsMaxWidth, video.supportedWidths.upper)
            }
        }
        require(capsMaxWidth > 0) { "找不到 H.264 编码器" }
        val unsupported = listOf("video/av01", "video/x-vnd.on2.vp9", "video/mp4v-es", "video/3gpp")
            .firstOrNull { it !in encoderMimes } ?: "video/x-gate104-unsupported"
        val requestWidth = even(minOf(capsMaxWidth * 2, 16_384))
        val requestHeight = even(requestWidth * 9 / 16)
        val videoMime = if (mode == "mime") unsupported else MimeTypes.VIDEO_H264
        // 尺寸/MIME 注入会被 DefaultEncoderFactory 的默认回退静默降级；strict 关闭回退让能力不匹配硬失败。
        val encoderFactory = if (mode == "strict") {
            DefaultEncoderFactory.Builder(context).setEnableFallback(false).setEnableFormatFallback(false).build()
        } else {
            null
        }
        Log.i(
            "Gate104R",
            "$id encoder mode=$mode capsMaxWidth=$capsMaxWidth request=${requestWidth}x$requestHeight " +
                "videoMime=$videoMime unsupportedCandidate=$unsupported fallback=${encoderFactory == null}",
        )
        val journal = beginJournal(id)
        val png = File(dir, "$id.png").also { drawBackground(it) }
        val format = videoFormat(fixture("b").path)
        val item = clippedItem(Uri.fromFile(fixture("b")), startUs, startUs + durationMs * 1000)
        val composition = compose(item, format.displaySize(), png, requestWidth, requestHeight, durationMs)
        val output = File(dir, "$id.partial")
        check(output.createNewFile())
        journal.writeText("running")
        val run = export(composition, output, journal, videoMime = videoMime, encoderFactory = encoderFactory)
        val e = run.error
        Log.i(
            "Gate104R",
            "$id result state=${run.state} errorCode=${e?.errorCode} errorName=${e?.errorCodeName} " +
                "cause=${e?.cause?.javaClass?.name} thrown=${run.thrown?.javaClass?.name}",
        )
        journal.writeText("failed state=${run.state} code=${e?.errorCode}")
        check(run.state == "failed") { "编码器不可用注入后导出仍 ${run.state}，bytes=${output.length()}" }
        check(e != null || run.thrown != null) { "失败没有留下异常" }
        check(!resultFor(id).exists())
        if (output.exists()) {
            Log.i("Gate104R", "$id partial bytes=${output.length()}")
            check(output.delete())
        }
        check(!output.exists())
        Log.i("Gate104R", "$id PASS state=failed cleanup=ok")
    }

    /** G6 写入失败：输出路径被同名目录占位，muxer 无法创建输出文件。 */
    private fun outputUnwritable(id: String) {
        val journal = beginJournal(id)
        val png = File(dir, "$id.png").also { drawBackground(it) }
        val format = videoFormat(fixture("b").path)
        val item = clippedItem(Uri.fromFile(fixture("b")), startUs, startUs + durationMs * 1000)
        val target = File(dir, "$id-target.mp4")
        check(target.mkdir()) { "无法占位目录 ${target.path}" }
        val composition = compose(item, format.displaySize(), png, 1280, 720, durationMs)
        journal.writeText("running")
        val run = export(composition, target, journal)
        val e = run.error
        Log.i(
            "Gate104R",
            "$id result state=${run.state} errorCode=${e?.errorCode} errorName=${e?.errorCodeName} " +
                "cause=${e?.cause?.javaClass?.name} thrown=${run.thrown?.javaClass?.name}",
        )
        check(run.state == "failed") { "写入不可用目录仍 ${run.state}" }
        check(e != null || run.thrown != null) { "失败没有留下异常" }
        check(target.isDirectory)
        check(!resultFor(id).exists())
        journal.writeText("failed code=${e?.errorCode}")
        Log.i("Gate104R", "$id PASS state=failed targetIsDir=${target.isDirectory}")
    }

    /** G6 写入中进程被杀：产物超过 512KB 且持续增长时故意杀死测试进程，恢复另起一次 instrument 验证。 */
    private fun killDuringWrite(id: String) {
        val journal = beginJournal(id)
        val png = File(dir, "$id.png").also { drawBackground(it) }
        val format = videoFormat(fixture("b").path)
        val item = clippedItem(Uri.fromFile(fixture("b")), startUs, startUs + durationMs * 1000)
        val composition = compose(item, format.displaySize(), png, 1280, 720, durationMs)
        val output = File(dir, "$id.partial")
        check(output.createNewFile())
        journal.writeText("running")
        val run = export(composition, output, journal, killAtBytes = 512L * 1024)
        // 只有没被杀死才会走到这里，属于用例失败现场保留。
        Log.e("Gate104R", "$id NOT killed state=${run.state} bytes=${output.length()}")
        journal.writeText("failed not-killed state=${run.state}")
        error("killDuringWrite 未触发杀进程，state=${run.state} bytes=${output.length()}")
    }

    /** G6 竞争压力：两个线程同一时刻并发 cancel，必须都不抛出未捕获异常且最终无成品。 */
    private fun concurrentCancel(id: String) {
        val journal = beginJournal(id)
        val png = File(dir, "$id.png").also { drawBackground(it) }
        val format = videoFormat(fixture("b").path)
        val item = clippedItem(Uri.fromFile(fixture("b")), startUs, startUs + durationMs * 1000)
        val composition = compose(item, format.displaySize(), png, 1280, 720, durationMs)
        val output = File(dir, "$id.partial")
        check(output.createNewFile())
        journal.writeText("running")
        val run = export(composition, output, journal, cancelWhenBytes = 1024L, doubleCancel = true)
        Log.i("Gate104R", "$id cancelNotes=${run.cancelNotes}")
        check(run.cancelNotes.count { it.startsWith("#") } == 2) { "两次 cancel 未都执行：${run.cancelNotes}" }
        check(run.cancelNotes.contains("bothPosted=true")) { "cancel 投递超时：${run.cancelNotes}" }
        check(!resultFor(id).exists()) { "取消后仍有成品" }
        val stage = journalFor(id).readText().substringBefore(' ')
        check(!stage.startsWith("done")) { "journal 记为 $stage" }
        journal.writeText("cancelled bytes=${output.length()} notes=${run.cancelNotes}")
        Log.i(
            "Gate104R",
            "$id PASS alive=true state=${run.state} bytes=${output.length()} partial=${output.exists()} " +
                "result=${resultFor(id).exists()}",
        )
    }

    /** G9 缓存清理：复制夹具到 cacheDir，打开描述符后递归删除整个缓存目录，再用 /proc/self/fd 导出。 */
    private fun cacheCleanupKeepsLease(id: String) {
        val journal = beginJournal(id)
        val cacheRoot = File(context.cacheDir, "g104cache-$id")
        check(cacheRoot.mkdirs()) { "无法创建 ${cacheRoot.path}" }
        val copied = File(cacheRoot, "src.mp4")
        fixture("b").inputStream().use { input ->
            copied.outputStream().use { output -> input.copyTo(output, 1 shl 16) }
        }
        check(copied.length() == fixture("b").length())
        val png = File(dir, "$id.png").also { drawBackground(it) }
        val lease = ParcelFileDescriptor.open(copied, ParcelFileDescriptor.MODE_READ_ONLY)
        try {
            val fdPath = File("/proc/self/fd/${lease.fd}")
            require(fdPath.exists())
            val beforeLength = copied.length()
            check(cacheRoot.deleteRecursively()) { "无法删除 ${cacheRoot.path}" }
            Log.i(
                "Gate104R",
                "$id sourceExists=${copied.exists()} cacheRootExists=${cacheRoot.exists()} " +
                    "fd=${lease.fd} fdReadable=${fdPath.exists()} copiedBytes=$beforeLength",
            )
            check(!copied.exists()) { "源路径未被删除" }
            require(fdPath.exists()) { "描述符不可读" }
            val format = videoFormat(fdPath.path)
            val item = clippedItem(Uri.fromFile(fdPath), startUs, startUs + durationMs * 1000)
            val composition = compose(item, format.displaySize(), png, 1280, 720, durationMs)
            val output = File(dir, "$id.partial")
            check(output.createNewFile())
            journal.writeText("running")
            val run = export(composition, output, journal)
            check(run.state == "done") { "导出 ${run.state}：${run.error?.errorCode} ${run.error?.message}" }
            val result = resultFor(id)
            check(output.renameTo(result))
            journal.writeText("done")
            val track = videoTrack(result)
            Log.i(
                "Gate104R",
                "$id PASS bytes=${result.length()} frames=${track.samples} " +
                    "size=${track.widthPx}x${track.heightPx}",
            )
            check(track.samples > 0) { "输出无视频帧" }
            check(track.widthPx > 0 && track.heightPx > 0)
            check(result.length() > 10_000)
        } finally {
            lease.close()
        }
    }

    /** G9 项目切换：连续两次导出不同素材，产物互不覆盖且分辨率各自对应源。 */
    private fun projectSwitch(id: String) {
        val first = exportOnce("${id}a", "b", startUs, durationMs)
        val firstBytes = resultFor("${id}a").length()
        val second = exportOnce("${id}b", "bframes", 0L, 1000L)
        val firstAfter = resultFor("${id}a")
        Log.i(
            "Gate104R",
            "${id}a size=${first.widthPx}x${first.heightPx} frames=${first.samples} bytes=$firstBytes " +
                "-> after=${if (firstAfter.exists()) firstAfter.length() else -1}",
        )
        Log.i(
            "Gate104R",
            "${id}b size=${second.widthPx}x${second.heightPx} frames=${second.samples} " +
                "bytes=${resultFor("${id}b").length()}",
        )
        check(firstAfter.exists()) { "第一次产物被覆盖或删除" }
        check(firstAfter.length() == firstBytes) { "第一次产物字节数被改动" }
        val expected = videoFormat(fixture("bframes").path).displaySize()
        check(second.widthPx == expected.width && second.heightPx == expected.height) {
            "第二次输出 ${second.widthPx}x${second.heightPx} 与源 ${expected.width}x${expected.height} 不符"
        }
        check(second.samples > 0)
        check(firstBytes != resultFor("${id}b").length()) { "两次产物字节数相同" }
        check(second.widthPx != first.widthPx || second.heightPx != first.heightPx) { "两次输出分辨率相同" }
        Log.i("Gate104R", "$id PASS bothResultsExist=true resolutionsDiffer=true")
    }

    private fun exportOnce(id: String, source: String, fromUs: Long, millis: Long): VideoTrack {
        val journal = beginJournal(id)
        val png = File(dir, "$id.png").also { drawBackground(it) }
        val format = videoFormat(fixture(source).path)
        val display = format.displaySize()
        val item = clippedItem(Uri.fromFile(fixture(source)), fromUs, fromUs + millis * 1000)
        val composition = compose(item, display, png, even(display.width), even(display.height), millis)
        val output = File(dir, "$id.partial")
        check(output.createNewFile())
        journal.writeText("running")
        val run = export(composition, output, journal)
        check(run.state == "done") { "$id 导出 ${run.state}：${run.error?.errorCode} ${run.error?.message}" }
        check(output.renameTo(resultFor(id)))
        journal.writeText("done")
        return videoTrack(resultFor(id))
    }

    /** G9 URI 无授权：构造不存在且未授权的 content URI，验证失败分支可诊断。 */
    private fun uriWithoutGrant(id: String) {
        val journal = beginJournal(id)
        val png = File(dir, "$id.png").also { drawBackground(it) }
        val uri = Uri.parse("content://com.pockt48.lrc_to_cc_video.debug.test/not-granted-$id")
        Log.i("Gate104R", "$id uri=$uri")
        val item = MediaItem.Builder().setUri(uri).build()
        val composition = compose(item, Size(1280, 720), png, 1280, 720, durationMs)
        val output = File(dir, "$id.partial")
        check(output.createNewFile())
        journal.writeText("running")
        val run = export(composition, output, journal)
        val e = run.error
        val message = e?.message ?: e?.cause?.message
        Log.i(
            "Gate104R",
            "$id result state=${run.state} errorCode=${e?.errorCode} errorName=${e?.errorCodeName} " +
                "cause=${e?.cause?.javaClass?.name} message=$message",
        )
        check(run.state == "failed") { "无授权 URI 仍 ${run.state}" }
        check(e != null) { "失败未包装成 ExportException，thrown=${run.thrown?.javaClass?.name}" }
        check(!message.isNullOrBlank()) { "异常信息为空" }
        check(!resultFor(id).exists())
        journal.writeText("failed code=${e.errorCode}")
        if (output.exists()) check(output.delete())
        Log.i("Gate104R", "$id PASS state=failed code=${e.errorCode}")
    }

    /** G9 模板替换：5 分钟导出中途把蓝色背景 PNG 覆盖成绿色，验证快照语义与产物留存。 */
    private fun templateReplacedMidTask(id: String) {
        val journal = beginJournal(id)
        val png = File(dir, "$id.png").also { drawBackground(it) }
        val format = videoFormat(fixture("b").path)
        val item = clippedItem(Uri.fromFile(fixture("b")), startUs, startUs + durationMs * 1000)
        val composition = compose(item, format.displaySize(), png, 1280, 720, durationMs)
        val output = File(dir, "$id.partial")
        check(output.createNewFile())
        journal.writeText("running")
        val marker = File(dir, "$id.replace-at")
        val run = export(composition, output, journal) { elapsed ->
            drawBackground(png, Color.GREEN)
            marker.writeText("$elapsed")
            journal.writeText("running replaceAtMs=$elapsed bytes=${output.length()}")
            Log.i("Gate104R", "$id replace background at ${elapsed}ms pngBytes=${png.length()}")
        }
        check(run.state == "done") { "导出 ${run.state}：${run.error?.errorCode} ${run.error?.message}" }
        val result = resultFor(id)
        check(output.renameTo(result))
        val track = videoTrack(result)
        journal.writeText("done replaceAtMs=${marker.readText()}")
        Log.i(
            "Gate104R",
            "$id PASS bytes=${result.length()} frames=${track.samples} " +
                "size=${track.widthPx}x${track.heightPx} replaceAtMs=${marker.readText()} " +
                "elapsedMs=${run.elapsedMs} result=${result.path}",
        )
        check(result.length() > 100_000) { "5 分钟产物过小" }
        check(track.samples > 0)
        check(marker.isFile)
    }

    private fun even(value: Int) = if (value % 2 == 0) value else value - 1
}
