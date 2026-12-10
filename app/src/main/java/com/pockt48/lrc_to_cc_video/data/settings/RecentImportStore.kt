package com.pockt48.lrc_to_cc_video.data.settings

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pockt48.lrc_to_cc_video.data.lrc.Pocket48Replay
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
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
    override suspend fun list(): List<RecentImport> = decode(context.workspacePreferences.data.first()[recentKey])

    override suspend fun remember(entry: RecentImport): List<RecentImport> {
        val safe = when (val source = entry.source) {
            is CommentSource.Link -> source.address.toHttpUrlOrNull()?.let {
                it.username.isEmpty() && it.password.isEmpty() && it.fragment == null &&
                    (it.query == null || it.querySize == 1 && runCatching { Pocket48Replay.liveId(it) }.getOrNull() != null)
            } == true
            is CommentSource.File -> context.contentResolver.persistedUriPermissions.any {
                it.isReadPermission && it.uri == Uri.parse(source.uri)
            }
        }
        if (!safe) return list()
        return update { entries ->
            val existingName = entries.firstOrNull { it.source == entry.source }?.customName
            val current = entry.copy(customName = entry.customName ?: existingName)
            (listOf(current) + entries.filter { it.source != entry.source }).take(5)
        }
    }

    override suspend fun rename(source: CommentSource, name: String): List<RecentImport> = update { entries ->
        entries.map { if (it.source == source) it.copy(customName = name) else it }
    }

    override suspend fun remove(source: CommentSource): List<RecentImport> = update { entries ->
        entries.filterNot { it.source == source }
    }

    private suspend fun update(transform: (List<RecentImport>) -> List<RecentImport>): List<RecentImport> {
        val updated = context.workspacePreferences.edit { prefs ->
            prefs[recentKey] = JSONArray().apply {
                for (item in transform(decode(prefs[recentKey]))) {
                    put(JSONObject().put("name", item.name).put("customName", item.customName).apply {
                        when (val source = item.source) {
                            is CommentSource.Link -> put("url", source.address)
                            is CommentSource.File -> put("uri", source.uri)
                        }
                    })
                }
            }.toString()
        }
        return decode(updated[recentKey])
    }

    private fun decode(saved: String?): List<RecentImport> {
        val array = JSONArray(saved ?: "[]")
        return List(array.length()) { index ->
            val value = array.getJSONObject(index)
            val source = if (value.has("url")) CommentSource.Link(value.getString("url"))
            else CommentSource.File(value.getString("uri"))
            RecentImport(value.getString("name"), source, value.optString("customName").takeIf(String::isNotBlank))
        }
    }

    private companion object {
        val recentKey = stringPreferencesKey("recent_lrc_sources")
    }
}
