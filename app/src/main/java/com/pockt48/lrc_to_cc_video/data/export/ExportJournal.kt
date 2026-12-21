package com.pockt48.lrc_to_cc_video.data.export

import android.content.Context
import android.util.AtomicFile
import com.pockt48.lrc_to_cc_video.domain.model.ExportAudioTrack
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportFailureKind
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.ExportBackground
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONObject

@Singleton
internal open class ExportJournal @Inject constructor(@ApplicationContext context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "last_export.json"))
    private val taskDirectory = File(context.noBackupFilesDir, "export-task-journal")

    data class Record(
        val id: String,
        val status: String = "active",
        val uri: String = "",
        val bytes: Long = 0,
        val message: String = "",
        val outputName: String? = null,
        val background: ExportBackground? = null,
        val folder: String = OutputPreferences.DefaultFolder,
        val engine: ExportEngineKind = ExportEngineKind.Legacy,
        /** 导出模式快照，用于进程重建后区分合成与纯弹幕。 */
        val mode: ExportMode = ExportMode.PureDanmu,
        /** 成片音轨快照，成功页不再按编辑器当前状态推测。 */
        val audio: ExportAudioTrack = ExportAudioTrack.PureDanmu,
        /** 失败分类快照，用于进程重建后仍能给出可操作提示。 */
        val failure: ExportFailureKind? = null,
        /** 批量导出归属；普通导出为 null。 */
        val batchId: String? = null,
        val itemId: String? = null,
        val projectId: String? = null,
    ) {
        val filename get() = outputName ?: "直播弹幕-$id.mp4"

        fun terminalState(): ExportState = when (status) {
            "saved" -> ExportState.Saved(id, uri, filename, background, audio)
            "failed" -> ExportState.Failed(id, message, failure ?: ExportFailureKind.Unknown)
            "cancelled" -> ExportState.Cancelled(id)
            else -> ExportState.Interrupted(id)
        }
    }

    fun read(): Record? {
        val data = try {
            JSONObject(file.readFully().toString(Charsets.UTF_8))
        } catch (_: FileNotFoundException) {
            if (file.baseFile.exists()) throw IllegalStateException("无法读取上次导出记录")
            return null
        }
        return decode(data)
    }

    /** 按任务 ID 读取批量关联记录（独立于 last_export.json，避免被后续普通导出覆盖）。 */
    open fun readTask(taskId: String): Record? {
        val target = AtomicFile(taskFile(taskId))
        val data = try {
            JSONObject(target.readFully().toString(Charsets.UTF_8))
        } catch (_: FileNotFoundException) {
            if (target.baseFile.exists()) throw IllegalStateException("无法读取任务导出记录")
            val last = read()
            return last?.takeIf { it.id == taskId }
        }
        return decode(data)
    }

    /** 只写任务关联记录，不覆盖 last_export.json。 */
    open fun writeTask(record: Record) {
        writeAtomic(AtomicFile(taskFile(record.id)), encode(record))
    }

    open fun clearTask(taskId: String) {
        try {
            taskFile(taskId).delete()
        } catch (_: Exception) {
            // 清理失败不影响后续恢复：读取时仍会按任务 ID 核对。
        }
    }

    /** 清除日志（用于未接受任务时的回滚）。 */
    open fun clear() {
        file.delete()
    }

    open fun write(record: Record) {
        if (record.batchId != null) writeTask(record)
        writeAtomic(file, encode(record))
    }

    private fun encode(record: Record): JSONObject = JSONObject()
        .put("id", record.id)
        .put("status", record.status)
        .put("uri", record.uri)
        .put("bytes", record.bytes)
        .put("message", record.message)
        .put("outputName", record.outputName)
        .put("background", record.background?.name)
        .put("folder", record.folder)
        .put("engine", record.engine.name)
        .put("mode", record.mode.name)
        .put("audio", record.audio.name)
        .put("failure", record.failure?.name)
        .put("batchId", record.batchId)
        .put("itemId", record.itemId)
        .put("projectId", record.projectId)

    private fun decode(data: JSONObject): Record = Record(
        id = data.getString("id"),
        status = data.getString("status"),
        uri = data.optString("uri"),
        bytes = data.optLong("bytes"),
        message = data.optString("message"),
        outputName = data.optString("outputName").takeUnless(String::isEmpty),
        background = ExportBackground.entries.firstOrNull { it.name == data.optString("background") },
        folder = data.optString("folder").takeIf { OutputPreferences.isValidFolder(it) }
            ?: OutputPreferences.DefaultFolder,
        engine = ExportEngineKind.restore(data.optString("engine")),
        mode = ExportMode.restore(data.optString("mode")),
        audio = ExportAudioTrack.restore(data.optString("audio")),
        failure = ExportFailureKind.entries.firstOrNull { it.name == data.optString("failure") },
        batchId = data.optString("batchId").takeUnless(String::isEmpty),
        itemId = data.optString("itemId").takeUnless(String::isEmpty),
        projectId = data.optString("projectId").takeUnless(String::isEmpty),
    )

    private fun writeAtomic(target: AtomicFile, data: JSONObject) {
        try {
            if (!taskDirectory.isDirectory && target.baseFile.parentFile == taskDirectory) {
                taskDirectory.mkdirs()
            }
        } catch (_: Exception) {
            // write 阶段会以异常暴露失败。
        }
        val stream = target.startWrite()
        try {
            stream.write(data.toString().toByteArray(Charsets.UTF_8))
            target.finishWrite(stream)
        } catch (error: Exception) {
            target.failWrite(stream)
            throw error
        }
    }

    private fun taskFile(taskId: String): File {
        val safe = taskId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(taskDirectory, "$safe.json")
    }
}
