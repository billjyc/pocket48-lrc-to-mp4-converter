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
        return Record(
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
        )
    }

    /** 清除日志（用于未接受任务时的回滚）。 */
    open fun clear() {
        file.delete()
    }

    open fun write(record: Record) {
        val data = JSONObject()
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
        val stream = file.startWrite()
        try {
            stream.write(data.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }
}
