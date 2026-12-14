package com.pockt48.lrc_to_cc_video.diagnostics

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * UX-02 旋转源缺陷诊断（只读，不修改生产渲染逻辑）。
 *
 * 逐个素材记录：容器元数据、Media3 的 Format / VideoSize、Media3 选中的解码器，
 * 以及直接驱动 MediaCodec 时带 `rotation-degrees` 与不带时的输出格式。
 * 结果写入 externalFilesDir/diag/report.txt 并同步打到 logcat（tag=RotDiag）。
 */
@RunWith(AndroidJUnit4::class)
class RotationDiagnosticTest {

    private val sb = StringBuilder()
    private var playerRef: ExoPlayer? = null

    @Test
    fun collectRotationDiagnostics() {
        val specs = collectSpecs()
        sb.appendLine("device=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} sdk=${android.os.Build.VERSION.SDK_INT} release=${android.os.Build.VERSION.RELEASE}")
        sb.appendLine("media3=${media3VersionHint()}")
        sb.appendLine()
        for (spec in specs) {
            sb.appendLine("========== ${spec.label} (${spec.file.length()} bytes) ==========")
            sb.appendLine(runCatching { reportRetriever(spec.file) }.getOrElse { "retriever failed: $it" })
            sb.appendLine(runCatching { reportExtractor(spec.file) }.getOrElse { "extractor failed: $it" })
            sb.appendLine(runCatching { reportMedia3(spec.file) }.getOrElse { "media3 failed: $it" })
            sb.appendLine(runCatching { reportCodec(spec.file, applyRotation = false) }.getOrElse { "codec(no-rotation) failed: $it" })
            sb.appendLine(runCatching { reportCodec(spec.file, applyRotation = true) }.getOrElse { "codec(rotation) failed: $it" })
            sb.appendLine()
        }
        val out = File(targetContext().getExternalFilesDir(null), "diag/report.txt")
        out.parentFile?.mkdirs()
        out.writeText(sb.toString())
        for (line in sb.lines()) Log.i("RotDiag", line)
        Log.i("RotDiag", "REPORT_WRITTEN=${out.absolutePath}")
    }

    private data class Spec(val label: String, val file: File)

    private fun targetContext() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun collectSpecs(): List<Spec> {
        val ext = File(targetContext().getExternalFilesDir(null), "diag")
        val list = mutableListOf(
            Spec("gate_720p_normal", File(ext, "gate_720p_normal.mp4")),
            Spec("gate_720p_rot90", File(ext, "gate_720p_rot90.mp4")),
            Spec("gate_rot90_25s", File(ext, "gate_rot90.mp4")),
        )
        val testAssets = InstrumentationRegistry.getInstrumentation().context.assets
        for (name in listOf("rotation_90.mp4", "region_marks_rotated.mp4")) {
            val out = File(targetContext().cacheDir, "diag-$name")
            if (!out.exists()) {
                out.parentFile?.mkdirs()
                testAssets.open("video/$name").use { input ->
                    out.outputStream().use { input.copyTo(it) }
                }
            }
            list += Spec(name, out)
        }
        return list.filter { it.file.exists() }
    }

    private fun media3VersionHint(): String = runCatching {
        Class.forName("androidx.media3.common.MediaLibraryInfo")
            .getField("LIBRARY_VERSION").get(null).toString()
    }.getOrElse { "unknown" }

    private fun reportRetriever(file: File): String {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.absolutePath)
            fun m(key: Int) = r.extractMetadata(key) ?: "null"
            return "retriever: width=${m(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)} " +
                "height=${m(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)} " +
                "rotation=${m(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)} " +
                "mime=${m(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)} " +
                "durationMs=${m(MediaMetadataRetriever.METADATA_KEY_DURATION)} " +
                "bitrate=${m(MediaMetadataRetriever.METADATA_KEY_BITRATE)}"
        } finally {
            r.release()
        }
    }

    private fun reportExtractor(file: File): String {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("video/")) continue
                val rotation = if (f.containsKey("rotation-degrees")) f.getInteger("rotation-degrees") else -1
                return "container: mime=$mime encoded=${f.getInteger(MediaFormat.KEY_WIDTH)}x" +
                    "${f.getInteger(MediaFormat.KEY_HEIGHT)} trackRotationDegrees=$rotation " +
                    "frameRate=${f.numberOrNull(MediaFormat.KEY_FRAME_RATE)} " +
                    "profile=${f.intOrNull(MediaFormat.KEY_PROFILE)} level=${f.intOrNull(MediaFormat.KEY_LEVEL)} " +
                    "hasCsd0=${f.containsKey("csd-0")}"
            }
            return "container: no video track"
        } finally {
            extractor.release()
        }
    }

    private fun reportMedia3(file: File): String {
        val context = targetContext()
        var format: Format? = null
        var videoSizeWidth = -1
        var videoSizeHeight = -1
        var surfaceSize = "unset"
        val instrumentation = InstrumentationRegistry.getInstrumentation()

        instrumentation.runOnMainSync {
            val player = ExoPlayer.Builder(context).build()
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            player.prepare()
            player.playWhenReady = true
            playerRef = player
        }
        val player = playerRef ?: return "media3: player not created"

        try {
            val deadline = System.currentTimeMillis() + 10_000
            while (System.currentTimeMillis() < deadline) {
                var ready = false
                instrumentation.runOnMainSync {
                    ready = player.videoFormat != null && player.videoSize.height > 0
                }
                if (ready) break
                Thread.sleep(100)
            }
            instrumentation.runOnMainSync {
                val f = player.videoFormat
                val vs = player.videoSize
                format = f
                videoSizeWidth = vs.width
                videoSizeHeight = vs.height
                surfaceSize = "pixelWidthHeightRatio=${vs.pixelWidthHeightRatio} state=${player.playbackState}"
            }
        } finally {
            instrumentation.runOnMainSync { player.release() }
        }

        val fmt = format ?: return "media3: no video format"
        val selector = runCatching {
            MediaCodecSelector.DEFAULT.getDecoderInfos(
                fmt.sampleMimeType.orEmpty(),
                false,
                false,
            ).joinToString(" | ") { "${it.name}(hw=${it.hardwareAccelerated})" }
        }.getOrElse { "selector failed: $it" }

        return "media3: format=${fmt.width}x${fmt.height} rotationDegrees=${fmt.rotationDegrees} " +
            "pixelWidthHeightRatio=${fmt.pixelWidthHeightRatio} codecs=${fmt.codecs} " +
            "videoSize=${videoSizeWidth}x${videoSizeHeight} $surfaceSize | decoders=$selector"
    }

    /**
     * 直接用 MediaCodec 解码到 ByteBuffer，观察配置了 `rotation-degrees` 之后输出格式是否变化。
     * 这是判断「解码器是否自己应用旋转」的直接证据：若输出宽高不变，说明旋转未被解码器应用。
     */
    private fun reportCodec(file: File, applyRotation: Boolean): String {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(file.absolutePath)
            var trackIndex = -1
            var src: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    trackIndex = i
                    src = f
                    break
                }
            }
            val srcFormat = src ?: return "codec($applyRotation): no video track"
            val mime = srcFormat.getString(MediaFormat.KEY_MIME)!!
            val encodedW = srcFormat.getInteger(MediaFormat.KEY_WIDTH)
            val encodedH = srcFormat.getInteger(MediaFormat.KEY_HEIGHT)
            val rotation = if (srcFormat.containsKey("rotation-degrees")) {
                srcFormat.getInteger("rotation-degrees")
            } else {
                0
            }
            extractor.selectTrack(trackIndex)

            val nameHint = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .firstOrNull { info ->
                    info.isEncoder.not() && info.supportedTypes.any { it.equals(mime, true) } &&
                        runCatching {
                            info.getCapabilitiesForType(mime).videoCapabilities
                                ?.isSizeSupported(encodedW, encodedH) == true
                        }.getOrDefault(false)
                }?.name

            codec = MediaCodec.createDecoderByType(mime)
            val config = MediaFormat.createVideoFormat(mime, encodedW, encodedH)
            for (key in listOf("csd-0", "csd-1")) {
                if (srcFormat.containsKey(key)) config.setByteBuffer(key, srcFormat.getByteBuffer(key))
            }
            if (applyRotation && rotation != 0) config.setInteger("rotation-degrees", rotation)
            codec.configure(config, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var outputLabel = "none"
            var frames = 0
            val deadline = System.currentTimeMillis() + 6_000
            var inputDone = false
            while (System.currentTimeMillis() < deadline && frames < 2) {
                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)!!
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                when (val outIndex = codec.dequeueOutputBuffer(info, 10_000)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val o = codec.outputFormat
                        val ow = o.getInteger(MediaFormat.KEY_WIDTH)
                        val oh = o.getInteger(MediaFormat.KEY_HEIGHT)
                        val crop = if (o.containsKey("crop-right")) {
                            val cropW = o.getInteger("crop-right") - o.getInteger("crop-left") + 1
                            val cropH = o.getInteger("crop-bottom") - o.getInteger("crop-top") + 1
                            cropW.toString() + "x" + cropH
                        } else {
                            "none"
                        }
                        outputLabel = "outputFormat=${ow}x$oh crop=$crop"
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    else -> if (outIndex >= 0) {
                        codec.releaseOutputBuffer(outIndex, false)
                        frames++
                    }
                }
            }
            val codecName = codec.name
            val caps = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
                .firstOrNull { it.name == codecName }
                ?.let { info ->
                    runCatching {
                        val vc = info.getCapabilitiesForType(mime).videoCapabilities
                        "rotationSupported=${runCatching { vc?.isSizeSupported(encodedW, encodedH) }.getOrNull()} " +
                            "hw=${info.isHardwareAccelerated}"
                    }.getOrElse { "caps unavailable" }
                }
            val configured = encodedW.toString() + "x" + encodedH
            return "codec(applyRotation=$applyRotation): configured=$configured rotation=$rotation " +
                "name=$codecName hint=$nameHint $outputLabel decodedFrames=$frames $caps " +
                "colorFormats=${colorFormatsOf(codecName, mime)}"
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun colorFormatsOf(codecName: String?, mime: String): String = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .firstOrNull { it.name == codecName }
            ?.getCapabilitiesForType(mime)
            ?.colorFormats
            ?.joinToString(",")
            ?: "unknown"
    }.getOrElse { "unknown" }

    private fun MediaFormat.intOrNull(key: String): Int? =
        if (containsKey(key)) getInteger(key) else null

    private fun MediaFormat.numberOrNull(key: String): Any? = runCatching {
        if (!containsKey(key)) null else getFloat(key)
    }.getOrElse {
        runCatching { getInteger(key) }.getOrNull()
    }
}
