package com.pockt48.lrc_to_cc_video.data.export

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.net.toUri
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class GalleryPublisher @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val resolver get() = context.contentResolver
    private val collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    @Suppress("DEPRECATION")
    fun publish(file: File, record: ExportJournal.Record, job: Job, onInserted: (Uri) -> Unit): ExportState.Saved {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, record.filename)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/${record.folder}")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            } else {
                val output = legacyOutput(record)
                val folder = checkNotNull(output.parentFile) { "找不到相册目录" }
                check(folder.isDirectory || folder.mkdirs()) { "无法创建相册目录" }
                put(MediaStore.Video.Media.DATA, output.absolutePath)
            }
        }

        job.ensureActive()
        val freeBytes = Environment.getExternalStorageDirectory().usableSpace
        check(freeBytes == 0L || freeBytes >= record.bytes) { "相册空间不足，无法保存视频" }
        val uri = checkNotNull(resolver.insert(collection, values)) { "无法创建相册文件" }
        try {
            onInserted(uri)
            val output = checkNotNull(resolver.openOutputStream(uri)) { "无法写入相册文件" }
            output.use { stream ->
                file.inputStream().use { input ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        job.ensureActive()
                        val size = input.read(buffer)
                        if (size < 0) break
                        stream.write(buffer, 0, size)
                    }
                }
            }
            job.ensureActive()
            if (Build.VERSION.SDK_INT >= 29) {
                val published = resolver.update(uri, ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }, null, null)
                check(published == 1) { "无法发布相册文件" }
            }
            return ExportState.Saved(record.id, uri.toString(), record.filename, record.background, record.audio)
        } catch (error: Exception) {
            try {
                deleteIncomplete(uri)
            } catch (cleanup: Exception) {
                error.addSuppressed(cleanup)
                Log.w(TAG, "Could not roll back incomplete gallery output", cleanup)
                throw IllegalStateException("无法清理未完成的相册文件", error)
            }
            throw error
        }
    }

    /**
     * 将下载并校验完成的 MP4 写入相册 `Movies/<folder>`，成功返回可长期读取的 content URI。
     * 先写 IS_PENDING 记录，复制完成后再发布；失败或取消时回滚未完成记录。
     */
    @Suppress("DEPRECATION")
    suspend fun publishFile(file: File, filename: String, folder: String): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, filename)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/$folder")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            } else {
                val output = legacyFile(folder, filename)
                val parent = checkNotNull(output.parentFile) { "找不到相册目录" }
                check(parent.isDirectory || parent.mkdirs()) { "无法创建相册目录" }
                put(MediaStore.Video.Media.DATA, output.absolutePath)
            }
        }
        currentCoroutineContext().ensureActive()
        val freeBytes = Environment.getExternalStorageDirectory().usableSpace
        check(freeBytes == 0L || freeBytes >= file.length()) { "相册空间不足，无法保存视频" }
        val uri = checkNotNull(resolver.insert(collection, values)) { "无法创建相册文件" }
        try {
            val output = checkNotNull(resolver.openOutputStream(uri)) { "无法写入相册文件" }
            output.use { stream ->
                file.inputStream().use { input ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val size = input.read(buffer)
                        if (size < 0) break
                        stream.write(buffer, 0, size)
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            if (Build.VERSION.SDK_INT >= 29) {
                val published = resolver.update(uri, ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }, null, null)
                check(published == 1) { "无法发布相册文件" }
            }
            return uri
        } catch (error: Throwable) {
            runCatching { deleteIncomplete(uri) }
                .onFailure { cleanup -> error.addSuppressed(cleanup); Log.w(TAG, "Could not roll back gallery file", cleanup) }
            throw error
        }
    }

    /** 素材登记失败时尽量清理刚发布的下载文件，避免留下孤儿记录。 */
    fun deletePublished(uri: Uri) {
        runCatching { resolver.delete(uri, null, null) }
            .onFailure { error -> Log.w(TAG, "Could not delete published download", error) }
    }

    @Suppress("DEPRECATION")
    private fun legacyFile(folder: String, filename: String): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "$folder/$filename")

    @Suppress("DEPRECATION")
    fun recover(record: ExportJournal.Record): ExportState {
        val uri = record.uri.takeIf(String::isNotBlank)?.let(Uri::parse) ?: findByName(record)
            ?: return ExportState.Interrupted(record.id)
        val columns = if (Build.VERSION.SDK_INT >= 29) {
            arrayOf(MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.IS_PENDING)
        } else {
            arrayOf(MediaStore.Video.Media.DISPLAY_NAME)
        }
        val complete = resolver.query(uri, columns, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst() || cursor.getString(0) != record.filename) {
                null
            } else if (Build.VERSION.SDK_INT >= 29) {
                cursor.getInt(1) == 0
            } else {
                record.bytes > 0 && legacyOutput(record).length() == record.bytes
            }
        } ?: return ExportState.Interrupted(record.id)
        if (complete) {
            return ExportState.Saved(record.id, uri.toString(), record.filename, record.background, record.audio)
        }
        deleteIncomplete(uri)
        return ExportState.Interrupted(record.id)
    }

    /**
     * 批量任务对账专用：只读核对日志记录的发布结果。
     * 仅信任任务日志中记录的 URI，不按文件名猜测任务身份，不删除或修改任何相册记录；
     * 返回 Saved 表示确认已发布，Interrupted 表示确认未发布，null 表示无法确认。
     */
    fun checkPublished(record: ExportJournal.Record): ExportState? {
        val rawUri = record.uri.takeIf(String::isNotBlank) ?: return ExportState.Interrupted(record.id)
        val uri = rawUri.toUri()
        val columns = if (Build.VERSION.SDK_INT >= 29) {
            arrayOf(MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.IS_PENDING)
        } else {
            arrayOf(MediaStore.Video.Media.DISPLAY_NAME)
        }
        val cursor = try {
            resolver.query(uri, columns, null, null, null)
        } catch (error: Exception) {
            Log.w(TAG, "Could not verify published record for ${record.id}", error)
            return null
        } ?: return null
        val complete = cursor.use { value ->
            if (!value.moveToFirst() || value.getString(0) != record.filename) {
                false
            } else if (Build.VERSION.SDK_INT >= 29) {
                value.getInt(1) == 0
            } else {
                record.bytes > 0 && legacyOutput(record).length() == record.bytes
            }
        }
        return if (complete) {
            ExportState.Saved(record.id, uri.toString(), record.filename, record.background, record.audio)
        } else {
            ExportState.Interrupted(record.id)
        }
    }

    /**
     * 为显式命名的导出（AI 高光片段）生成不覆盖已有相册文件的唯一文件名。
     * 已有同名记录（含 IS_PENDING）时追加 `_2`、`_3`…；查询失败时保守回退到带时间戳后缀的名称。
     */
    @Suppress("DEPRECATION")
    fun resolveUniqueName(desired: String, folder: String): String {
        val base = desired.removeSuffix(".mp4")
        var attempt = 1
        while (attempt <= MAX_NAME_ATTEMPTS) {
            val candidate = if (attempt == 1) "$base.mp4" else "${base}_$attempt.mp4"
            if (!nameTaken(candidate, folder)) return candidate
            attempt++
        }
        return "${base}_${System.currentTimeMillis()}.mp4"
    }

    @Suppress("DEPRECATION")
    private fun nameTaken(filename: String, folder: String): Boolean {
        val source = if (Build.VERSION.SDK_INT >= 29) MediaStore.setIncludePending(collection) else collection
        return if (Build.VERSION.SDK_INT >= 29) {
            resolver.query(
                source,
                arrayOf(MediaStore.Video.Media._ID),
                "${MediaStore.Video.Media.DISPLAY_NAME} = ? AND ${MediaStore.Video.Media.RELATIVE_PATH} = ? AND ${MediaStore.Video.Media.OWNER_PACKAGE_NAME} = ?",
                arrayOf(filename, "${Environment.DIRECTORY_MOVIES}/${folder}/", context.packageName),
                null,
            )?.use { it.moveToFirst() } ?: false
        } else {
            val legacy = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                "$folder/$filename",
            )
            resolver.query(
                collection,
                arrayOf(MediaStore.Video.Media._ID),
                "${MediaStore.Video.Media.DATA} = ?",
                arrayOf(legacy.absolutePath),
                null,
            )?.use { it.moveToFirst() } ?: false
        }
    }

    private fun deleteIncomplete(uri: Uri) {
        check(resolver.delete(uri, null, null) == 1) { "无法删除未完成的相册记录" }
    }

    @Suppress("DEPRECATION")
    private fun findByName(record: ExportJournal.Record): Uri? {
        val source = if (Build.VERSION.SDK_INT >= 29) MediaStore.setIncludePending(collection) else collection
        return resolver.query(
            source,
            arrayOf(MediaStore.Video.Media._ID),
            if (Build.VERSION.SDK_INT >= 29)
                "${MediaStore.Video.Media.DISPLAY_NAME} = ? AND ${MediaStore.Video.Media.RELATIVE_PATH} = ? AND ${MediaStore.Video.Media.OWNER_PACKAGE_NAME} = ?"
            else "${MediaStore.Video.Media.DATA} = ?",
            if (Build.VERSION.SDK_INT >= 29)
                arrayOf(record.filename, "${Environment.DIRECTORY_MOVIES}/${record.folder}/", context.packageName)
            else arrayOf(legacyOutput(record).absolutePath),
            null,
        )?.use { if (it.moveToFirst()) ContentUris.withAppendedId(collection, it.getLong(0)) else null }
    }

    @Suppress("DEPRECATION")
    private fun legacyOutput(record: ExportJournal.Record): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "${record.folder}/${record.filename}")

    private companion object {
        const val TAG = "GalleryPublisher"
        const val MAX_NAME_ATTEMPTS = 999
    }
}
