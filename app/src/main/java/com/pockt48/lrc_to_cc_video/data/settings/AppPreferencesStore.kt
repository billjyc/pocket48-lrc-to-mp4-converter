package com.pockt48.lrc_to_cc_video.data.settings

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.model.OutputPreferences
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.StyleRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

internal class AppPreferencesStore @Inject constructor(
    @param:ApplicationContext context: Context,
    private val legacy: StyleRepository,
) : AppPreferencesRepository {
    private val store = context.workspacePreferences

    override val preferences = store.data.map { prefs ->
        val appearance = Appearance.entries.find { it.name == prefs[appearanceKey] } ?: Appearance.Dark
        val output = OutputPreferences(
            frameRateFps = prefs[frameRateKey]?.takeIf { it in OutputPreferences.FrameRates }
                ?: OutputPreferences().frameRateFps,
            folder = prefs[folderKey]?.takeIf { OutputPreferences.isValidFolder(it) } ?: OutputPreferences.DefaultFolder,
        )
        AppPreferences(appearance, readDefaults(prefs), output)
    }.distinctUntilChanged()

    override suspend fun saveAppearance(appearance: Appearance) {
        store.edit { it[appearanceKey] = appearance.name }
    }

    override suspend fun saveFrameRate(frameRateFps: Int) {
        require(frameRateFps in OutputPreferences.FrameRates)
        store.edit { it[frameRateKey] = frameRateFps }
    }

    override suspend fun saveExportFolder(folder: String) {
        require(OutputPreferences.isValidFolder(folder))
        store.edit { it[folderKey] = folder }
    }

    override suspend fun loadDefaults(): ProjectDefaults {
        readDefaults(store.data.first())?.let { return it }
        // 旧版最后一次使用的样式视为用户已保存的默认值；从未保存过时落到新的基础默认（黑底 16:9）。
        val fallback = legacy.read()?.let(ProjectDefaults::fromLegacy) ?: ProjectDefaults()
        val stored = store.edit { prefs ->
            if (prefs[fontKey] == null) writeDefaults(prefs, fallback)
        }
        return checkNotNull(readDefaults(stored))
    }

    override suspend fun updateDefaults(update: (ProjectDefaults) -> ProjectDefaults): ProjectDefaults {
        val fallback = loadDefaults()
        val stored = store.edit { prefs -> writeDefaults(prefs, update(readDefaults(prefs) ?: fallback)) }
        return checkNotNull(readDefaults(stored))
    }

    private fun readDefaults(prefs: Preferences): ProjectDefaults? {
        val font = prefs[fontKey] ?: return null
        val factory = ProjectDefaults()
        return ProjectDefaults(
            size = VideoFrameSize.restore(prefs[resolutionNameKey], prefs[resolutionKey]) ?: factory.size,
            background = prefs[backgroundKey] ?: factory.background,
            text = factory.text.copy(
                nicknameColor = prefs[nicknameKey] ?: factory.nickname,
                messageColor = prefs[bodyKey] ?: factory.bodyColor,
                fontSizePx = font.takeIf { it in DanmuTextStyle.FontSizeRange } ?: factory.font,
                family = CommentFont.entries.firstOrNull { it.name == prefs[typefaceKey] } ?: factory.typeface,
                nicknameFormat = prefs[nicknameFormatKey].toTextFormat(factory.text.nicknameFormat),
                messageFormat = prefs[messageFormatKey].toTextFormat(factory.text.messageFormat),
            ),
            row = prefs[rowKey]?.takeIf { it in 34..100 } ?: factory.row,
            visible = prefs[visibleKey]?.takeIf { it in 3..8 } ?: factory.visible,
            animationMs = prefs[animationKey]?.takeIf { it in 150..500 } ?: factory.animationMs,
        )
    }

    private fun writeDefaults(prefs: MutablePreferences, defaults: ProjectDefaults) {
        prefs[fontKey] = defaults.font
        prefs[resolutionNameKey] = defaults.size.storageKey
        prefs[backgroundKey] = defaults.background
        prefs[nicknameKey] = defaults.nickname
        prefs[bodyKey] = defaults.bodyColor
        prefs[typefaceKey] = defaults.typeface.name
        prefs[nicknameFormatKey] = defaults.text.nicknameFormat.toFlags()
        prefs[messageFormatKey] = defaults.text.messageFormat.toFlags()
        prefs[rowKey] = defaults.row
        prefs[visibleKey] = defaults.visible
        prefs[animationKey] = defaults.animationMs
    }

    private companion object {
        val appearanceKey = stringPreferencesKey("appearance")
        val frameRateKey = intPreferencesKey("export_frame_rate")
        val folderKey = stringPreferencesKey("export_folder")
        val nicknameFormatKey = intPreferencesKey("default_nickname_format")
        val messageFormatKey = intPreferencesKey("default_message_format")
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
