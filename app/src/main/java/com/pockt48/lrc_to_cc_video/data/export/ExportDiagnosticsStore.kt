package com.pockt48.lrc_to_cc_video.data.export

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.pockt48.lrc_to_cc_video.domain.model.ExportStage
import java.io.File
import java.io.FileNotFoundException
import org.json.JSONObject

/** 持久化最近一次导出心跳诊断，仅用于卡死定位与故障复盘，不包含用户敏感内容。 */
internal class ExportDiagnosticsStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, FILE_NAME))

    fun write(diagnostics: ExportDiagnostics) {
        try {
            val json = JSONObject()
                .put("taskId", diagnostics.taskId)
                .put("stage", diagnostics.stage.name)
                .put("progressPercent", diagnostics.progressPercent)
                .put("elapsedMs", diagnostics.elapsedMs)
                .put("sinceLastProgressMs", diagnostics.sinceLastProgressMs)
                .put("sinceLastOutputMs", diagnostics.sinceLastOutputMs)
                .put("sinceLastHeartbeatMs", diagnostics.sinceLastHeartbeatMs)
                .put("outputBytes", diagnostics.outputBytes)
                .put("outputByteDelta", diagnostics.outputByteDelta)
                .put("estimatedProcessedFrames", diagnostics.estimatedProcessedFrames)
                .put("estimatedAudioProgressMs", diagnostics.estimatedAudioProgressMs)
                .put("lastErrorType", diagnostics.lastErrorType)
                .put("stalled", diagnostics.stalled)
                .put("updatedAtMs", System.currentTimeMillis())
            val stream = file.startWrite()
            try {
                stream.write(json.toString().toByteArray(Charsets.UTF_8))
                file.finishWrite(stream)
            } catch (error: Exception) {
                file.failWrite(stream)
                throw error
            }
        } catch (error: Exception) {
            Log.w(TAG, "Could not persist export diagnostics", error)
        }
    }

    fun read(): ExportDiagnostics? {
        return try {
            val data = JSONObject(file.readFully().toString(Charsets.UTF_8))
            ExportDiagnostics(
                taskId = data.optString("taskId"),
                stage = ExportStage.entries.firstOrNull { it.name == data.optString("stage") }
                    ?: ExportStage.Preparing,
                progressPercent = data.optInt("progressPercent"),
                elapsedMs = data.optLong("elapsedMs"),
                sinceLastProgressMs = data.optLong("sinceLastProgressMs"),
                sinceLastOutputMs = data.optLong("sinceLastOutputMs"),
                sinceLastHeartbeatMs = data.optLong("sinceLastHeartbeatMs"),
                outputBytes = data.optLong("outputBytes"),
                outputByteDelta = data.optLong("outputByteDelta"),
                estimatedProcessedFrames = data.optLong("estimatedProcessedFrames"),
                estimatedAudioProgressMs = data.optLong("estimatedAudioProgressMs"),
                lastErrorType = data.optString("lastErrorType").takeUnless { it.isBlank() || it == "null" },
                stalled = data.optBoolean("stalled"),
            )
        } catch (_: FileNotFoundException) {
            null
        } catch (error: Exception) {
            Log.w(TAG, "Could not read export diagnostics", error)
            null
        }
    }

    private companion object {
        const val TAG = "ExportDiagnostics"
        const val FILE_NAME = "last_export_diagnostics.json"
    }
}
