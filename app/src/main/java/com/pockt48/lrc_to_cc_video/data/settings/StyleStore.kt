package com.pockt48.lrc_to_cc_video.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.StyleRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.first

private val Context.videoSettings by preferencesDataStore("video_settings")

internal class StyleStore @Inject constructor(
    @ApplicationContext context: Context,
) : StyleRepository {
    private val store = context.videoSettings

    override suspend fun read(): VideoStyle {
        val prefs = store.data.first()
        val defaults = VideoStyle()
        val size = VideoFrameSize.restore(prefs[sizeNameKey], prefs[sizeKey])
            ?: when (prefs[key("size")]) {
                0 -> VideoSize.SMALL
                1 -> VideoSize.MEDIUM
                2 -> VideoSize.LARGE
                else -> defaults.size
            }
        return VideoStyle(
            size = size,
            background = prefs[key("background")] ?: defaults.background,
            nickname = prefs[key("nickname")] ?: defaults.nickname,
            font = prefs[key("font")]?.takeIf { it in 18..40 } ?: defaults.font,
            row = prefs[key("row")]?.takeIf { it in 34..100 } ?: defaults.row,
            visible = prefs[key("visible")]?.takeIf { it in 3..8 } ?: defaults.visible,
            animationMs = prefs[key("animation")]?.takeIf { it in listOf(150, 250, 500) } ?: defaults.animationMs,
            bodyColor = prefs[key("body_color")] ?: defaults.bodyColor,
            typeface = CommentFont.entries.firstOrNull { it.name == prefs[fontFamilyKey] } ?: defaults.typeface,
            offsetMs = prefs[key("offset")] ?: defaults.offsetMs,
            durationMs = prefs[key("duration")]?.coerceAtLeast(0) ?: defaults.durationMs,
        )
    }

    override suspend fun save(style: VideoStyle) {
        store.edit {
            it[sizeNameKey] = style.size.storageKey
            it[key("background")] = style.background
            it[key("nickname")] = style.nickname
            it[key("font")] = style.font
            it[key("row")] = style.row
            it[key("visible")] = style.visible
            it[key("animation")] = style.animationMs
            it[key("body_color")] = style.bodyColor
            it[fontFamilyKey] = style.typeface.name
            it[key("offset")] = style.offsetMs
            it[key("duration")] = style.durationMs
        }
    }

    private fun key(name: String) = intPreferencesKey(name)

    private companion object {
        val fontFamilyKey = stringPreferencesKey("font_family")
        val sizeNameKey = stringPreferencesKey("video_size")
        val sizeKey = intPreferencesKey("size_width")
    }
}
