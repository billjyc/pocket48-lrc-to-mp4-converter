package com.pockt48.lrc_to_cc_video.data.settings

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pockt48.lrc_to_cc_video.data.lrc.Pocket48Replay
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImportRules
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImports
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject

internal val Context.workspacePreferences by preferencesDataStore("workspace_preferences")

internal class RecentImportStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : RecentImports {
    override suspend fun list(): List<RecentImport> =
        RecentImportRules.ordered(decode(context.workspacePreferences.data.first()[recentKey]))

    override suspend fun remember(entry: RecentImport, editedAt: Long): List<RecentImport> {
        val hasSavedFile = entry.projectId != null && entry.source is CommentSource.File
        if (!hasSavedFile && !isRestorable(entry.source)) return list()
        val current = list()
        val next = RecentImportRules.remember(current, entry, editedAt)
        return if (next == current) current else update { next }
    }

    override suspend fun touch(source: CommentSource, editedAt: Long, aspectLabel: String?): List<RecentImport> {
        val current = list()
        val next = RecentImportRules.touch(current, source, editedAt, aspectLabel)
        return if (next == current) current else update { next }
    }

    override suspend fun rename(source: CommentSource, name: String): List<RecentImport> = update { entries ->
        entries.map { if (it.source == source) it.copy(customName = name) else it }
    }

    override suspend fun remove(source: CommentSource): List<RecentImport> = update { entries ->
        entries.filterNot { it.source == source }
    }

    override suspend fun reconcile(entry: RecentImport, editedAt: Long): List<RecentImport> {
        val current = list()
        val next = RecentImportRules.reconcile(current, entry, editedAt)
        return if (next == current) current else update { next }
    }

    override suspend fun removeByProjectId(projectId: String): List<RecentImport> {
        val current = list()
        val next = current.filterNot { it.projectId == projectId }
        return if (next == current) current else update { next }
    }

    private suspend fun update(transform: (List<RecentImport>) -> List<RecentImport>): List<RecentImport> {
        val updated = context.workspacePreferences.edit { prefs ->
            prefs[recentKey] = JSONArray().apply {
                for (item in RecentImportRules.ordered(transform(decode(prefs[recentKey])))) {
                    put(JSONObject().put("name", item.name).put("customName", item.customName).apply {
                        item.lastEditedAt?.let { put("editedAt", it) }
                        item.aspectLabel?.let { put("aspect", it) }
                        item.title?.let { put("title", it) }
                        item.streamerName?.let { put("streamer", it) }
                        item.startedAtMs?.let { put("startedAt", it) }
                        item.projectId?.let { put("projectId", it) }
                        when (val source = item.source) {
                            is CommentSource.Link -> put("url", source.address)
                            is CommentSource.File -> put("uri", source.uri)
                            is CommentSource.VideoProject -> put("videoProject", source.projectId)
                        }
                    })
                }
            }.toString()
        }
        return RecentImportRules.ordered(decode(updated[recentKey]))
    }

    private fun decode(saved: String?): List<RecentImport> {
        val array = JSONArray(saved ?: "[]")
        return List(array.length()) { index ->
            val value = array.getJSONObject(index)
            val source = if (value.has("url")) CommentSource.Link(value.getString("url"))
            else if (value.has("videoProject")) CommentSource.VideoProject(value.getString("videoProject"))
            else CommentSource.File(value.getString("uri"))
            RecentImport(
                name = value.getString("name"),
                source = source,
                customName = value.optString("customName").takeIf(String::isNotBlank),
                lastEditedAt = value.optLong("editedAt", 0L).takeIf { it > 0 },
                aspectLabel = value.optString("aspect").takeIf(String::isNotBlank),
                title = value.optString("title").takeIf(String::isNotBlank),
                streamerName = value.optString("streamer").takeIf(String::isNotBlank),
                startedAtMs = value.optLong("startedAt", 0L).takeIf { it > 0 },
                projectId = value.optString("projectId").takeIf(String::isNotBlank),
            )
        }
    }

    /** 只登记仍可重新读取的来源，避免最近项目里出现无法打开的记录。 */
    private fun isRestorable(source: CommentSource): Boolean = when (source) {
        is CommentSource.Link -> source.address.toHttpUrlOrNull()?.let {
            it.username.isEmpty() && it.password.isEmpty() && it.fragment == null &&
                (it.query == null || it.querySize == 1 && runCatching { Pocket48Replay.liveId(it) }.getOrNull() != null)
        } == true
        is CommentSource.VideoProject -> true
        is CommentSource.File -> context.contentResolver.persistedUriPermissions.any {
            it.isReadPermission && it.uri == Uri.parse(source.uri)
        }
    }

    private companion object {
        val recentKey = stringPreferencesKey("recent_lrc_sources")
    }
}
