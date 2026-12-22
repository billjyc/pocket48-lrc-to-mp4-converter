package com.pockt48.lrc_to_cc_video.data.ai.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.pockt48.lrc_to_cc_video.domain.ai.AiClipStyleRules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiTimeRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeout

/** AI-03 多片段批量真机验收共用的夹具、产物解码与证据写入工具。 */
internal object AiClipBatchDeviceSupport {
    val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val context: Context get() = instrumentation.targetContext

    fun evidenceDirectory(case: String): File =
        File(context.getExternalFilesDir(null), "ai03-batch-evidence/$case").apply { mkdirs() }

    fun deviceSummary(): String =
        "model=${Build.MODEL} manufacturer=${Build.MANUFACTURER} release=${Build.VERSION.RELEASE} sdk=${Build.VERSION.SDK_INT}"

    suspend fun adoptDriftFixture(assets: VideoAssets, displayName: String): Pair<VideoAsset, File> {
        val temp = File(context.cacheDir, "ai03-source-${UUID.randomUUID()}.mp4")
        instrumentation.context.assets.open("video/drift_30s.mp4").use { input ->
            temp.outputStream().use { output -> input.copyTo(output) }
        }
        val asset = assets.adopt(temp, displayName, "ai03-src-${UUID.randomUUID()}")
        return asset to temp
    }

    fun clip(
        jobId: String,
        highlightId: String,
        title: String,
        startMs: Long,
        endMs: Long,
        asset: VideoAsset,
        sourceName: String,
        danmaku: AiClipDanmaku,
    ): AiClipSnapshot {
        val durationMs = asset.metadata.durationUs / 1_000
        val source = AiSourceIdentity(
            sourceId = asset.sourceId ?: "ai03-device",
            sourceFingerprint = asset.fingerprint,
            durationMs = durationMs,
        )
        return AiClipSnapshot(
            clipId = "$jobId:$highlightId",
            jobId = jobId,
            highlightId = highlightId,
            title = title,
            category = "emotion",
            score = 85,
            reason = "AI-03 多片段真机验收",
            evidenceExcerpt = null,
            source = source,
            assetId = asset.id,
            sourceName = sourceName,
            range = AiTimeRange(startMs, endMs),
            original = AiTimeRange(startMs, endMs),
            edited = false,
            sourceResultVersion = 2L,
            danmaku = danmaku,
            style = AiClipStyleRules.clipsStyle(asset.metadata, danmaku.offsetMs, durationMs),
            frameRateFps = 30,
            mode = ExportMode.Composition,
            outputFolder = OutputPreferences.DefaultFolder,
            createdAtMs = System.currentTimeMillis(),
        )
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun copyToEvidence(uriString: String, target: File): File {
        val uri = Uri.parse(uriString)
        target.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: error("无法读取相册产物：$uriString")
        return target
    }

    @Suppress("DEPRECATION")
    fun publishedCount(filename: String): Int {
        val collection = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.setIncludePending(MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val selection: String
        val args: Array<String>
        if (Build.VERSION.SDK_INT >= 29) {
            selection = "${MediaStore.Video.Media.DISPLAY_NAME} = ? AND ${MediaStore.Video.Media.OWNER_PACKAGE_NAME} = ?"
            args = arrayOf(filename, context.packageName)
        } else {
            selection = "${MediaStore.Video.Media.DISPLAY_NAME} = ?"
            args = arrayOf(filename)
        }
        return context.contentResolver.query(
            collection,
            arrayOf(MediaStore.Video.Media._ID),
            selection,
            args,
            null,
        )?.use { it.count } ?: 0
    }

    fun extractTracks(uriString: String): List<String> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, Uri.parse(uriString), null)
            return (0 until extractor.trackCount).map { index ->
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                val width = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0
                val height = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
                "$mime:${width}x$height"
            }
        } finally {
            extractor.release()
        }
    }

    fun withRetriever(uriString: String, block: (MediaMetadataRetriever) -> Unit) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, Uri.parse(uriString))
            block(retriever)
        } finally {
            retriever.release()
        }
    }

    fun videoDurationMs(retriever: MediaMetadataRetriever): Long =
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L

    /**
     * 按时间戳精确抽帧。部分 ColorOS / Android 16 设备的 `MediaMetadataRetriever.getFrameAtTime`
     * 会返回错误时间点的帧（同一文件在宿主机 ffmpeg 上时间正确），因此统一改用随包附带的
     * FFmpegKit 按 PTS 定位抽取，保证像素断言与设备 ROM 的 seek 实现无关。
     */
    fun frameAt(file: File, timeUs: Long): Bitmap {
        val out = File(context.cacheDir, "ai03-frame-${UUID.randomUUID()}.png")
        try {
            val seconds = String.format(Locale.US, "%.6f", timeUs / 1_000_000.0)
            val session = FFmpegKit.executeWithArguments(
                arrayOf(
                    "-hide_banner",
                    "-loglevel",
                    "error",
                    "-y",
                    "-ss",
                    seconds,
                    "-i",
                    file.absolutePath,
                    "-frames:v",
                    "1",
                    out.absolutePath,
                ),
            )
            check(ReturnCode.isSuccess(session.returnCode)) {
                "FFmpeg 抽帧失败（${session.returnCode?.value}）：${session.output?.takeLast(400)}"
            }
            return checkNotNull(BitmapFactory.decodeFile(out.absolutePath)) {
                "无法解码 ${timeUs}us 帧 PNG"
            }
        } finally {
            out.delete()
        }
    }

    /** 统计单帧中红/蓝/弹幕浅色文字像素；drift 夹具只有蓝底、红色闪光，弹幕文字为浅色。 */
    fun frameStats(file: File, timeUs: Long): FrameStats {
        val frame = frameAt(file, timeUs)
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
            return FrameStats(pixels = frame.width * frame.height, red = red, blue = blue, text = text)
        } finally {
            frame.recycle()
        }
    }

    data class FrameStats(val pixels: Int, val red: Int, val blue: Int, val text: Int) {
        override fun toString() = "pixels=$pixels red=$red blue=$blue text=$text"
    }

    val AiClipExportStatus.isTerminal: Boolean
        get() = this != AiClipExportStatus.Pending && this != AiClipExportStatus.Running

    suspend fun awaitTerminal(
        state: StateFlow<AiClipExportQueue?>,
        jobId: String,
        timeoutMs: Long,
        onSnapshot: (AiClipExportQueue) -> Unit = {},
    ): AiClipExportQueue = withTimeout(timeoutMs) {
        var result: AiClipExportQueue? = null
        while (result == null) {
            val queue = state.value
            if (queue != null && queue.jobId == jobId) {
                onSnapshot(queue)
                if (queue.items.isNotEmpty() && queue.items.all { it.status.isTerminal }) result = queue
            }
            if (result == null) delay(20)
        }
        result!!
    }

    fun describeItems(items: List<com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem>): String =
        items.joinToString("\n") { item ->
            buildString {
                append("title=${item.clip.title} ")
                append("range=[${item.clip.range.startMs},${item.clip.range.endMs}) ")
                append("status=${item.status} ")
                append("progress=${item.progress} ")
                append("taskId=${item.exportTaskId} ")
                append("filename=${item.filename} ")
                append("uri=${item.outputUri} ")
                append("retryable=${item.retryable} ")
                append("message=${item.message}")
            }
        }
}
