package com.pockt48.lrc_to_cc_video.data.video

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.displayedSize
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 读取视频真实元数据。全程只读取轨道格式，不解码、不渲染。
 * 快速字段来自 MediaStore 查询，精确字段来自 [MediaMetadataRetriever]，
 * 轨道 MIME/音轨/HDR 来自 [MediaExtractor]。
 */
internal class VideoMetadataReader @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    suspend fun read(uri: Uri): VideoMetadata = withContext(Dispatchers.IO) { readBlocking(uri, path = null) }

    /** 读取私有目录内的本地文件（如下载并 remux 后的回放 MP4），不经过 ContentResolver。 */
    suspend fun readFile(file: File): VideoMetadata = withContext(Dispatchers.IO) {
        readBlocking(Uri.fromFile(file), path = file.absolutePath)
    }

    private fun readBlocking(uri: Uri, path: String?): VideoMetadata {
        val quick = if (path == null) quickFields(uri) else localFields(path)
        val declaredLength = if (path != null) {
            File(path).length()
        } else {
            val opened = try {
                context.contentResolver.openAssetFileDescriptor(uri, "r")
            } catch (error: Exception) {
                Log.w(TAG, "Could not open the selected video", error)
                null
            } ?: throw IOException("无法打开该视频，请先将视频下载到本地")
            opened.use { it.length }
        }
        val seekable = declaredLength >= 0

        var durationUs = quick.durationMs * 1_000
        var rotation = 0
        var encodedWidth = quick.width
        var encodedHeight = quick.height
        var frameRate: Float? = null

        val retriever = MediaMetadataRetriever()
        try {
            if (path != null) retriever.setDataSource(path) else retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                ?.takeIf { it > 0 }?.let { durationUs = it * 1_000 }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
                ?.let { rotation = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                ?.takeIf { it > 0 }?.let { encodedWidth = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                ?.takeIf { it > 0 }?.let { encodedHeight = it }
            frameRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                ?.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f }
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)
                    ?.toIntOrNull()?.takeIf { it > 0 && durationUs > 0 }
                    ?.let { count -> count * 1_000_000f / durationUs }
        } catch (error: RuntimeException) {
            throw IOException("无法读取该视频信息，文件可能已损坏", error)
        } finally {
            runCatching { retriever.release() }
        }

        if (durationUs <= 0 || encodedWidth <= 0 || encodedHeight <= 0) {
            throw IOException("无法读取该视频信息，文件可能已损坏")
        }
        val fingerprintDurationUs = durationUs

        // G3/G4：含 edit list 的回放用 MediaMetadataRetriever 可能读到媒体时长（mdhd），
        // 比容器展示时长（mvhd）更长；以更短的展示时长约束编辑/导出终点，避免尾部补帧。
        Mp4PresentationDuration.read(context, uri, path)?.let { presentationUs ->
            if (presentationUs in 1 until durationUs) durationUs = presentationUs
        }

        val tracks = readTracks(uri, path)
        val (displayWidth, displayHeight) = displayedSize(encodedWidth, encodedHeight, rotation)
        return VideoMetadata(
            displayName = quick.name.ifBlank { uri.lastPathSegment.orEmpty() },
            durationUs = durationUs,
            rotationDegrees = rotation,
            displayWidth = displayWidth,
            displayHeight = displayHeight,
            frameRate = frameRate,
            containerMime = if (path != null) "video/mp4" else context.contentResolver.getType(uri),
            videoMime = tracks.videoMime,
            audioMime = tracks.audioMime,
            hasAudio = tracks.audioMime != null,
            sizeBytes = quick.sizeBytes.takeIf { it > 0 } ?: declaredLength.coerceAtLeast(0),
            hdr = tracks.hdr,
            seekable = seekable,
            modifiedMs = quick.modifiedMs,
            fingerprintDurationUs = fingerprintDurationUs,
        )
    }

    private data class Quick(
        val name: String,
        val durationMs: Long,
        val width: Int,
        val height: Int,
        val sizeBytes: Long,
        val modifiedMs: Long,
    )

    /** 本地文件的快速字段：全部来自文件系统，不查 MediaStore。 */
    private fun localFields(path: String): Quick {
        val file = File(path)
        return Quick(
            name = file.name,
            durationMs = 0,
            width = 0,
            height = 0,
            sizeBytes = file.length(),
            modifiedMs = file.lastModified(),
        )
    }

    private fun quickFields(uri: Uri): Quick {
        val columns = arrayOf(
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_MODIFIED,
        )
        return try {
            context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use Quick("", 0, 0, 0, 0, 0)
                Quick(
                    name = cursor.getString(0).orEmpty(),
                    durationMs = cursor.getLong(1),
                    width = cursor.getInt(2),
                    height = cursor.getInt(3),
                    sizeBytes = cursor.getLong(4),
                    modifiedMs = cursor.getLong(5) * 1_000,
                )
            } ?: Quick("", 0, 0, 0, 0, 0)
        } catch (error: Exception) {
            Log.w(TAG, "Could not query MediaStore fields", error)
            Quick("", 0, 0, 0, 0, 0)
        }
    }

    private data class Tracks(val videoMime: String?, val audioMime: String?, val hdr: Boolean)

    /** 只读轨道格式，不解码。云相册流式 URI 可能失败，此时按「不完整」返回。 */
    private fun readTracks(uri: Uri, path: String?): Tracks {
        val extractor = MediaExtractor()
        return try {
            if (path != null) extractor.setDataSource(path) else extractor.setDataSource(context, uri, null)
            var videoMime: String? = null
            var audioMime: String? = null
            var hdr = false
            for (index in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(index)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                when {
                    mime.startsWith("video/") -> {
                        if (videoMime == null) videoMime = mime
                        hdr = hdr || isHdr(format)
                    }
                    mime.startsWith("audio/") -> if (audioMime == null) audioMime = mime
                }
            }
            Tracks(videoMime, audioMime, hdr)
        } catch (error: Exception) {
            Log.w(TAG, "Could not read track metadata", error)
            Tracks(null, null, false)
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun isHdr(format: MediaFormat): Boolean {
        if (!format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) return false
        val transfer = format.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
        return transfer == MediaFormat.COLOR_TRANSFER_ST2084 || transfer == MediaFormat.COLOR_TRANSFER_HLG
    }

    private companion object {
        const val TAG = "VideoMetadataReader"
    }
}
