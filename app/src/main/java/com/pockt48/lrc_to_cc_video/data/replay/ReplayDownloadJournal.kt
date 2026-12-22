package com.pockt48.lrc_to_cc_video.data.replay

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONObject

/**
 * 回放下载任务快照。用 [AtomicFile] 原子写入，进程随时被杀都不会留下半截 JSON。
 *
 * 只记录「恢复所需的最小信息」：来源、状态与已下载字节。分片文件本身留在工作目录里，
 * 是断点续传的事实来源；journal 只负责告诉重启后的进程「上次在干什么」。
 */
@Singleton
internal class ReplayDownloadJournal @Inject constructor(
    @param:ApplicationContext context: Context,
) : ReplayDownloadRecordStore {
    private val file = AtomicFile(File(context.noBackupFilesDir, "last_replay_download.json"))

    data class Record(
        val id: String,
        val liveId: String = "",
        val playlistUrl: String = "",
        val title: String = "",
        val streamerName: String = "",
        val startedAtMs: Long = 0L,
        val downloadedBytes: Long = 0L,
        val segmentCount: Int = 0,
        val completedSegments: Int = 0,
        val assetId: String = "",
        /** active / saved / failed / cancelled */
        val status: String = ACTIVE,
        val message: String = "",
        /** 已完成分片的权威完整性清单（长度 + SHA-256），旧版本记录为空表示无法确认完整性。 */
        val segmentManifest: String = "",
    ) {
        fun source(): ReplayMediaSource? = if (playlistUrl.isBlank()) {
            null
        } else {
            ReplayMediaSource(liveId, playlistUrl, title, streamerName, startedAtMs)
        }

        fun terminalState(): ReplayDownloadState? = when (status) {
            SAVED -> ReplayDownloadState.Saved(id, assetId, title.ifBlank { liveId }, 0L)
            FAILED -> ReplayDownloadState.Failed(id, message.ifBlank { "下载失败" })
            CANCELLED -> ReplayDownloadState.Cancelled(id)
            else -> null
        }
    }

    override fun read(): Record? = try {
        if (!file.baseFile.exists()) {
            null
        } else {
            val json = JSONObject(file.readFully().toString(Charsets.UTF_8))
            Record(
                id = json.optString("id"),
                liveId = json.optString("liveId"),
                playlistUrl = json.optString("playlistUrl"),
                title = json.optString("title"),
                streamerName = json.optString("streamerName"),
                startedAtMs = json.optLong("startedAtMs"),
                downloadedBytes = json.optLong("downloadedBytes"),
                segmentCount = json.optInt("segmentCount"),
                completedSegments = json.optInt("completedSegments"),
                assetId = json.optString("assetId"),
                status = json.optString("status", ACTIVE),
                message = json.optString("message"),
                segmentManifest = json.optString("segmentManifest"),
            ).takeIf { it.id.isNotBlank() }
        }
    } catch (error: Exception) {
        Log.w(TAG, "Could not read the replay download snapshot", error)
        null
    }

    override fun write(record: Record) {
        val json = JSONObject()
            .put("id", record.id)
            .put("liveId", record.liveId)
            .put("playlistUrl", record.playlistUrl)
            .put("title", record.title)
            .put("streamerName", record.streamerName)
            .put("startedAtMs", record.startedAtMs)
            .put("downloadedBytes", record.downloadedBytes)
            .put("segmentCount", record.segmentCount)
            .put("completedSegments", record.completedSegments)
            .put("assetId", record.assetId)
            .put("status", record.status)
            .put("message", record.message)
            .put("segmentManifest", record.segmentManifest)
        var stream: java.io.FileOutputStream? = null
        try {
            stream = file.startWrite()
            stream.write(json.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (error: Exception) {
            stream?.let { file.failWrite(it) }
            Log.w(TAG, "Could not persist the replay download snapshot", error)
        }
    }

    /** 清空快照（丢弃任务时调用）。 */
    override fun clear() {
        try {
            file.delete()
        } catch (error: Exception) {
            Log.w(TAG, "Could not clear the replay download snapshot", error)
        }
    }

    companion object {
        const val ACTIVE = "active"
        const val SAVED = "saved"
        const val FAILED = "failed"
        const val CANCELLED = "cancelled"
        private const val TAG = "ReplayDownloadJournal"
    }
}
