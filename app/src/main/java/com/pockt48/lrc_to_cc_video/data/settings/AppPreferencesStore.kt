package com.pockt48.lrc_to_cc_video.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal class AppPreferencesStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : AppPreferencesRepository {
    override val preferences = context.workspacePreferences.data.map { prefs ->
        val factory = ProjectDefaults()
        val appearance = Appearance.entries.find { it.name == prefs[appearanceKey] } ?: Appearance.System
        val defaults = prefs[fontKey]?.let { font ->
            ProjectDefaults(
                size = VideoSize.entries.find { it.width == prefs[resolutionKey] } ?: factory.size,
                background = prefs[backgroundKey]?.takeIf { it == VideoStyle.GREEN || it == VideoStyle.BLUE } ?: factory.background,
                nickname = prefs[nicknameKey] ?: factory.nickname,
                font = font.takeIf { it in 18..40 } ?: factory.font,
            )
        }
        AppPreferences(appearance, defaults)
    }.distinctUntilChanged()

    override suspend fun saveAppearance(appearance: Appearance) {
        context.workspacePreferences.edit { it[appearanceKey] = appearance.name }
    }

    override suspend fun saveDefaults(defaults: ProjectDefaults) {
        context.workspacePreferences.edit {
            it[fontKey] = defaults.font
            it[resolutionKey] = defaults.size.width
            it[backgroundKey] = defaults.background
            it[nicknameKey] = defaults.nickname
        }
    }

    private companion object {
        val appearanceKey = stringPreferencesKey("appearance")
        val fontKey = intPreferencesKey("default_font_px")
        val resolutionKey = intPreferencesKey("default_video_width_px")
        val backgroundKey = intPreferencesKey("default_background")
        val nicknameKey = intPreferencesKey("default_nickname_color")
    }
}
