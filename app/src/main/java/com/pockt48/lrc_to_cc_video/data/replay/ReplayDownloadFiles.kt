package com.pockt48.lrc_to_cc_video.data.replay

import android.content.Context
import android.util.Log
import com.pockt48.lrc_to_cc_video.domain.model.formatByteSize
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * 回放下载的工作目录管理：分片、拼接产物与最终 MP4 都在同一文件系统内，
 * 因此「发布」只需要 rename，不需要再复制一份 GB 级文件。
 *
 * 目录布局：`noBackupFilesDir/replay-downloads/<taskId>/`
 * - `segments/<index>.ts`：已下载分片（失败重试时保留）
 * - `joined.ts`：拼好的单个 TS（remux 成功后删除）
 * - `output.mp4`：remux 产物（登记素材时移入素材目录）
 */
@Singleton
internal class ReplayDownloadFiles @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val root = File(context.noBackupFilesDir, "replay-downloads")

    fun workDirectory(taskId: String): File = File(root, taskId)

    fun segmentsDirectory(taskId: String): File = File(workDirectory(taskId), "segments")

    fun joinedFile(taskId: String): File = File(workDirectory(taskId), "joined.ts")

    fun outputFile(taskId: String): File = File(workDirectory(taskId), "output.mp4")

    /** 拼接后的可用空间要求：一份拼接产物 + 余量。 */
    suspend fun ensureSpaceForJoin(segmentsBytes: Long) = withContext(Dispatchers.IO) {
        val directory = root.takeIf { it.isDirectory } ?: context.noBackupFilesDir
        val required = segmentsBytes + JOIN_MARGIN_BYTES
        val usable = directory.usableSpace
        if (usable < required) {
            throw IOException(
                "存储空间不足：拼接需要 ${formatByteSize(required)}，当前可用 ${formatByteSize(usable)}",
            )
        }
    }

    /** 起链前的粗检：只要低于最低可用空间就直接拒绝，避免下载到一半才失败。 */
    suspend fun ensureMinimumFreeSpace() = withContext(Dispatchers.IO) {
        val directory = root.takeIf { it.isDirectory } ?: context.noBackupFilesDir
        val usable = directory.usableSpace
        if (usable < MIN_FREE_BYTES) {
            throw IOException("存储空间不足：至少需要 ${formatByteSize(MIN_FREE_BYTES)} 可用空间")
        }
    }

    /**
     * 按分片顺序拼接为单个 TS。先写 `.partial`，fsync 后原子改名；
     * 失败或取消时删除 `.partial`，已下载分片保留以便重试。
     */
    suspend fun join(taskId: String, segments: List<File>): File = withContext(Dispatchers.IO) {
        if (segments.isEmpty()) throw IOException("没有可拼接的分片")
        val target = joinedFile(taskId)
        val partial = joinedPartialFile(taskId)
        if (partial.exists()) partial.delete()
        try {
            FileOutputStream(partial).use { output ->
                val buffer = ByteArray(BUFFER_BYTES)
                for (segment in segments) {
                    segment.inputStream().use { input ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                        }
                    }
                }
                output.fd.sync()
            }
            if (!partial.renameTo(target)) throw IOException("无法保存拼接后的视频")
            target
        } catch (error: Throwable) {
            runCatching { partial.delete() }
            throw error
        }
    }

    /** 任务成功：删除整个工作目录。 */
    fun deleteTask(taskId: String) {
        val directory = workDirectory(taskId)
        if (directory.exists() && !directory.deleteRecursively()) {
            Log.w(TAG, "无法清理回放下载目录：${directory.name}")
        }
    }

    /** 失败/取消：删除派生产物，保留分片以便断点重试。 */
    fun deleteDerived(taskId: String) {
        listOf(joinedFile(taskId), joinedPartialFile(taskId), outputFile(taskId)).forEach { file ->
            if (file.exists() && !file.delete()) Log.w(TAG, "无法清理 ${file.name}")
        }
    }

    private fun joinedPartialFile(taskId: String): File =
        File(workDirectory(taskId), "${joinedFile(taskId).name}.partial")

    private companion object {
        const val TAG = "ReplayDownloadFiles"
        const val BUFFER_BYTES = 256 * 1024

        /** 起链最低可用空间。 */
        const val MIN_FREE_BYTES = 512L * 1024 * 1024

        /** 拼接余量。 */
        const val JOIN_MARGIN_BYTES = 256L * 1024 * 1024
    }
}
