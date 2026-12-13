package com.pockt48.lrc_to_cc_video.data.settings

import android.content.Context
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pockt48.lrc_to_cc_video.domain.model.CommentFont
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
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

    override suspend fun read(): VideoStyle? {
        val prefs = store.data.first()
        // 没有任何旧版设置时返回 null，由调用方使用新的基础默认配置。
        if (prefs.asMap().isEmpty()) return null
        val defaults = ProjectDefaults().newStyle()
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
            text = defaults.text.copy(
                nicknameColor = prefs[key("nickname")] ?: defaults.nickname,
                messageColor = prefs[key("body_color")] ?: defaults.bodyColor,
                fontSizePx = prefs[key("font")]?.takeIf { it in DanmuTextStyle.FontSizeRange } ?: defaults.font,
                family = CommentFont.entries.firstOrNull { it.name == prefs[fontFamilyKey] } ?: defaults.typeface,
            ),
            row = prefs[key("row")]?.takeIf { it in 34..100 } ?: defaults.row,
            visible = prefs[key("visible")]?.takeIf { it in 3..8 } ?: defaults.visible,
            animationMs = prefs[key("animation")]?.takeIf { it in listOf(150, 250, 500) } ?: defaults.animationMs,
            offsetMs = prefs[key("offset")] ?: defaults.offsetMs,
            durationMs = prefs[key("duration")]?.coerceAtLeast(0) ?: defaults.durationMs,
        )
    }

    private fun key(name: String) = intPreferencesKey(name)

    private companion object {
        val fontFamilyKey = stringPreferencesKey("font_family")
        val sizeNameKey = stringPreferencesKey("video_size")
        val sizeKey = intPreferencesKey("size_width")
    }
}
