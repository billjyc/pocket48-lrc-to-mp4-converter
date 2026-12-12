package com.pockt48.lrc_to_cc_video.data.video

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.pockt48.lrc_to_cc_video.domain.model.formatByteSize
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** 视频缩略图与降级副本的文件读写。 */
@Singleton
internal class VideoAssetFiles @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val copies = File(context.noBackupFilesDir, "video-assets")
    private val thumbnails = File(context.noBackupFilesDir, "video-thumbs")

    fun copyFile(id: String): File = File(copies, "$id.mp4")

    /** 确保私有副本目录存在（供下载产物登记前使用）。 */
    fun ensureCopiesDirectory() {
        ensureDirectory(copies)
    }

    fun thumbnailFile(id: String): File = File(thumbnails, "$id.jpg")

    /**
     * 复制到私有目录。复制前做磁盘预检，流式分块写入临时文件，
     * 成功后原子改名，失败或取消时清理临时文件。
     */
    suspend fun copy(
        uri: Uri,
        id: String,
        expectedBytes: Long,
        onProgress: (copiedBytes: Long, totalBytes: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        ensureDirectory(copies)
        val target = copyFile(id)
        val partial = File(copies, "${target.name}.partial")
        if (expectedBytes > 0) {
            val required = expectedBytes + COPY_MARGIN_BYTES
            val usable = usableBytes()
            if (usable < required) {
                throw IOException(
                    "存储空间不足：需要 ${formatByteSize(required)}，当前可用 ${formatByteSize(usable)}",
                )
            }
        }
        val scope = currentCoroutineContext()
        var copied = 0L
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException("无法打开该视频，请先将视频下载到本地")
            input.use { source ->
                FileOutputStream(partial).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 8)
                    while (true) {
                        scope.ensureActive()
                        val read = source.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        copied += read
                        onProgress(copied, expectedBytes.coerceAtLeast(copied))
                    }
                    output.fd.sync()
                }
            }
            if (!partial.renameTo(target)) throw IOException("无法保存视频副本")
            target
        } catch (error: Throwable) {
            remove(partial)
            remove(target)
            throw error
        }
    }

    fun writeThumbnail(id: String, bitmap: Bitmap) {
        ensureDirectory(thumbnails)
        val target = thumbnailFile(id)
        val partial = File(thumbnails, "${target.name}.partial")
        try {
            FileOutputStream(partial).use { output ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)) {
                    throw IOException("无法写入视频缩略图")
                }
                output.fd.sync()
            }
            if (!partial.renameTo(target)) throw IOException("无法保存视频缩略图")
        } finally {
            remove(partial)
        }
    }

    /** 有界读取缩略图，按 [maxSidePx] 采样，不整图解码。 */
    fun readThumbnail(id: String, maxSidePx: Int): ByteArray? {
        val file = thumbnailFile(id)
        if (!file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSidePx)
        }
        val bitmap = BitmapFactory.decodeFile(file.path, options) ?: return null
        return try {
            ByteArrayOutputStream().use { output ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)) null else output.toByteArray()
            }
        } finally {
            bitmap.recycle()
        }
    }

    fun deleteCopy(id: String) = remove(copyFile(id))

    fun deleteThumbnail(id: String) = remove(thumbnailFile(id))

    private fun usableBytes(): Long {
        val directory = copies.takeIf { it.isDirectory } ?: context.noBackupFilesDir
        return directory.usableSpace
    }

    private fun sampleSize(width: Int, height: Int, maxSidePx: Int): Int {
        val limit = maxSidePx.coerceAtLeast(1)
        var sample = 1
        var longest = maxOf(width, height)
        while (longest / 2 >= limit) {
            sample *= 2
            longest /= 2
        }
        return sample
    }

    private fun ensureDirectory(directory: File) {
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("无法创建视频素材目录")
        }
    }

    private fun remove(file: File) {
        if (!file.delete() && file.exists()) Log.w("VideoAssetFiles", "Could not remove ${file.name}")
    }

    private companion object {
        const val COPY_MARGIN_BYTES = 256L * 1024 * 1024
    }
}
