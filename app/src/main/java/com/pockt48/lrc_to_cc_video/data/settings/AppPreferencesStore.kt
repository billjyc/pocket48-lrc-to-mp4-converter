package com.pockt48.lrc_to_cc_video.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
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
        val appearance = Appearance.entries.find { it.name == prefs[appearanceKey] } ?: Appearance.Dark
        val defaults = prefs[fontKey]?.let { font ->
            ProjectDefaults(
                size = VideoFrameSize.restore(prefs[resolutionNameKey], prefs[resolutionKey]) ?: factory.size,
                background = prefs[backgroundKey] ?: factory.background,
                nickname = prefs[nicknameKey] ?: factory.nickname,
                font = font.takeIf { it in 18..40 } ?: factory.font,
                bodyColor = prefs[bodyKey] ?: factory.bodyColor,
                typeface = CommentFont.entries.firstOrNull { it.name == prefs[typefaceKey] } ?: factory.typeface,
                row = prefs[rowKey]?.takeIf { it in 34..100 } ?: factory.row,
                visible = prefs[visibleKey]?.takeIf { it in 3..8 } ?: factory.visible,
                animationMs = prefs[animationKey]?.takeIf { it in 150..500 } ?: factory.animationMs,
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
            it[resolutionNameKey] = defaults.size.storageKey
            it[backgroundKey] = defaults.background
            it[nicknameKey] = defaults.nickname
            it[bodyKey] = defaults.bodyColor
            it[typefaceKey] = defaults.typeface.name
            it[rowKey] = defaults.row
            it[visibleKey] = defaults.visible
            it[animationKey] = defaults.animationMs
        }
    }

    private companion object {
        val appearanceKey = stringPreferencesKey("appearance")
        val fontKey = intPreferencesKey("default_font_px")
        val resolutionNameKey = stringPreferencesKey("default_video_size")
        val resolutionKey = intPreferencesKey("default_video_width_px")
        val backgroundKey = intPreferencesKey("default_background")
        val bodyKey = intPreferencesKey("default_body_color")
        val typefaceKey = stringPreferencesKey("default_typeface")
        val rowKey = intPreferencesKey("default_row_px")
        val visibleKey = intPreferencesKey("default_visible")
        val animationKey = intPreferencesKey("default_animation_ms")
        val nicknameKey = intPreferencesKey("default_nickname_color")
    }
}
