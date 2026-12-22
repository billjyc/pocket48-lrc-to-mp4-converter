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
internal class ReplayDownloadFiles private constructor(
    private val context: Context,
    private val availableSpaceOverride: (() -> Long)?,
) : ReplayDownloadWorkspace {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context, null)

    /** 测试用：注入可用空间读数，验证存储不足时的失败分支。 */
    internal constructor(context: Context, availableSpaceBytes: Long) : this(context, { availableSpaceBytes })

    private val root = File(context.noBackupFilesDir, "replay-downloads")

    override fun workDirectory(taskId: String): File = File(root, taskId)

    override fun segmentsDirectory(taskId: String): File = File(workDirectory(taskId), "segments")

    override fun joinedFile(taskId: String): File = File(workDirectory(taskId), "joined.ts")

    override fun outputFile(taskId: String): File = File(workDirectory(taskId), "output.mp4")

    private fun availableBytes(): Long = availableSpaceOverride?.invoke()
        ?: (root.takeIf { it.isDirectory } ?: context.noBackupFilesDir).usableSpace

    /** 拼接后的可用空间要求：一份拼接产物 + 余量。 */
    override suspend fun ensureSpaceForJoin(segmentsBytes: Long) = withContext(Dispatchers.IO) {
        val required = segmentsBytes + JOIN_MARGIN_BYTES
        val usable = availableBytes()
        if (usable < required) {
            throw IOException(
                "存储空间不足：拼接需要 ${formatByteSize(required)}，当前可用 ${formatByteSize(usable)}",
            )
        }
    }

    /** 起链前的粗检：只要低于最低可用空间就直接拒绝，避免下载到一半才失败。 */
    override suspend fun ensureMinimumFreeSpace() = withContext(Dispatchers.IO) {
        val usable = availableBytes()
        if (usable < MIN_FREE_BYTES) {
            throw IOException("存储空间不足：至少需要 ${formatByteSize(MIN_FREE_BYTES)} 可用空间")
        }
    }

    /**
     * 按分片顺序拼接为单个 TS。先写 `.partial`，fsync 后原子改名；
     * 失败或取消时删除 `.partial`，已下载分片保留以便重试。
     */
    override suspend fun join(taskId: String, segments: List<File>): File = withContext(Dispatchers.IO) {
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

    internal data class SegmentInspection(
        val segmentCount: Int = 0,
        val structureValid: Boolean = false,
        val integrityConfirmed: Boolean = false,
        val reason: String? = null,
    )

    /**
     * 只读检查已下载分片：结构有效要求合法索引文件名、每个 TS 包同步字节正确且长度为 188 字节整数倍；
     * 完整性已确认还需权威 journal 清单中的长度与 SHA-256 证据全部匹配。
     * 半截 `.part` 属于未完成残片，不视为有效完整分片，也不会被当作可续传证据。
     */
    override fun inspectSegments(
        taskId: String,
        expectedSegmentCount: Int?,
        proofs: Map<Int, ReplaySegmentProof>,
    ): SegmentInspection = ReplaySegmentInspector.inspect(
        directory = segmentsDirectory(taskId),
        expectedSegmentCount = expectedSegmentCount,
        proofs = proofs,
    )

    /** 任务成功：删除整个工作目录。 */
    override fun deleteTask(taskId: String) {
        val directory = workDirectory(taskId)
        if (directory.exists() && !directory.deleteRecursively()) {
            Log.w(TAG, "无法清理回放下载目录：${directory.name}")
        }
    }

    /**
     * 删除除 [keepTaskId] 之外的工作目录。
     *
     * journal 只跟踪一个回放任务，其余目录（快照丢失、旧版本残留、已删除项目放弃的分片）
     * 没有任何入口能续传，属于孤儿缓存，启动时必须回收，否则会长期占用 GB 级空间。
     */
    override fun pruneExcept(keepTaskId: String?) {
        val entries = root.listFiles() ?: return
        for (entry in entries) {
            if (keepTaskId != null && entry.name == keepTaskId) continue
            if (entry.isDirectory) {
                deleteTask(entry.name)
            } else if (!entry.delete()) {
                Log.w(TAG, "无法清理孤儿文件：${entry.name}")
            }
        }
    }

    /** 失败/取消：删除派生产物，保留分片以便断点重试。 */
    override fun deleteDerived(taskId: String) {
        listOf(
            joinedFile(taskId),
            joinedPartialFile(taskId),
            outputFile(taskId),
            outputPartialFile(taskId),
        ).forEach { file ->
            if (file.exists() && !file.delete()) Log.w(TAG, "无法清理 ${file.name}")
        }
    }

    private fun joinedPartialFile(taskId: String): File =
        File(workDirectory(taskId), "${joinedFile(taskId).name}.partial")

    /**
     * remuxer 先写 `<output>.partial`，校验通过后才改名为 [outputFile]。
     * 进程被杀等硬中断下 remuxer 的清理不会执行，[deleteDerived] 必须一并删除这个 GB 级临时产物。
     */
    private fun outputPartialFile(taskId: String): File =
        File(workDirectory(taskId), "${outputFile(taskId).name}$REMUX_PARTIAL_SUFFIX")

    private companion object {
        const val TAG = "ReplayDownloadFiles"
        const val BUFFER_BYTES = 256 * 1024

        /** 与 remuxer 的临时后缀保持一致。 */
        const val REMUX_PARTIAL_SUFFIX = ".partial"

        /** 起链最低可用空间。 */
        const val MIN_FREE_BYTES = 512L * 1024 * 1024

        /** 拼接余量。 */
        const val JOIN_MARGIN_BYTES = 256L * 1024 * 1024
    }
}
