package com.pockt48.lrc_to_cc_video.data.settings

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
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
                it.username.isEmpty() && it.password.isEmpty() && it.query == null && it.fragment == null
            } == true
            is CommentSource.File -> context.contentResolver.persistedUriPermissions.any {
                it.isReadPermission && it.uri == Uri.parse(source.uri)
            }
        }
        if (!safe) return list()
        val updated = context.workspacePreferences.edit { prefs ->
            val recent = (listOf(entry) + decode(prefs[recentKey]).filter { it.source != entry.source }).take(5)
            prefs[recentKey] = JSONArray().apply {
                for (item in recent) {
                    put(JSONObject().put("name", item.name).apply {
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
            RecentImport(value.getString("name"), source)
        }
    }

    private companion object {
        val recentKey = stringPreferencesKey("recent_lrc_sources")
    }
}
