package com.pockt48.lrc_to_cc_video.ui.settings

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.StyleRepository
import com.pockt48.lrc_to_cc_video.ui.components.formatRgbColor
import com.pockt48.lrc_to_cc_video.ui.components.parseRgbColor
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class PreferencesStatus { Ready, Loading, Saving, Saved, ReadFailed, SaveFailed }

internal data class AppSettingsUiState(
    val appearance: Appearance = Appearance.Dark,
    val defaults: ProjectDefaults = ProjectDefaults(),
    val savedDefaults: ProjectDefaults? = null,
    val colorInput: String = formatRgbColor(defaults.nickname),
    val status: PreferencesStatus = PreferencesStatus.Loading,
) {
    val colorValid get() = parseRgbColor(colorInput) != null
    val canEdit get() = status != PreferencesStatus.Loading && status != PreferencesStatus.Saving
    val dirty get() = defaults != savedDefaults || !colorValid
    val canSave get() = canEdit && colorValid && dirty
}

@HiltViewModel
internal class AppSettingsViewModel @Inject constructor(
    private val repository: AppPreferencesRepository,
    private val style: StyleRepository,
    private val gallery: GalleryVideos,
) : ViewModel() {
    private val state = MutableStateFlow(AppSettingsUiState())
    val uiState = state.asStateFlow()

    init { reload() }

    fun reload() {
        state.update { it.copy(status = PreferencesStatus.Loading) }
        viewModelScope.launch {
            var prefs = AppPreferences()
            try {
                prefs = repository.preferences.first()
                val defaults = prefs.projectDefaults ?: style.read().let {
                    ProjectDefaults(size = it.size, background = it.background).withTextStyle(it)
                }
                state.update { AppSettingsUiState(prefs.appearance, defaults, defaults, status = PreferencesStatus.Ready) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("AppSettingsViewModel", "Could not load app preferences", error)
                state.update { it.copy(appearance = prefs.appearance, status = PreferencesStatus.ReadFailed) }
            }
        }
    }

    fun changeAppearance(appearance: Appearance) {
        if (appearance == state.value.appearance) return
        save {
            repository.saveAppearance(appearance)
            state.update { it.copy(appearance = appearance) }
        }
    }

    fun changeDefaults(defaults: ProjectDefaults) {
        if (!state.value.canEdit) return
        state.update {
            it.copy(defaults = defaults, colorInput = if (defaults.nickname == it.defaults.nickname) it.colorInput
                else formatRgbColor(defaults.nickname), status = PreferencesStatus.Ready)
        }
    }

    fun changeNickname(value: String) {
        if (!state.value.canEdit) return
        val color = parseRgbColor(value)
        state.update { current ->
            current.copy(
                defaults = if (color == null) current.defaults else current.defaults.copy(nickname = color),
                colorInput = value,
                status = PreferencesStatus.Ready,
            )
        }
    }

    fun discardDefaults() {
        state.update { current ->
            val saved = current.savedDefaults ?: current.defaults
            current.copy(defaults = saved, colorInput = formatRgbColor(saved.nickname), status = PreferencesStatus.Ready)
        }
    }

    fun saveProjectStyle(style: VideoStyle) {
        val current = state.value
        if (!current.canEdit) return
        val saved = (current.savedDefaults ?: current.defaults).withTextStyle(style)
        save {
            repository.saveDefaults(saved)
            state.update { it.copy(defaults = saved, savedDefaults = saved, colorInput = formatRgbColor(saved.nickname)) }
        }
    }

    fun clearCovers() = save { gallery.clearThumbnails() }

    fun saveDefaults() {
        val current = state.value
        if (!current.canSave) return
        save {
            repository.saveDefaults(current.defaults)
            state.update { it.copy(savedDefaults = current.defaults) }
        }
    }

    private fun save(update: suspend () -> Unit) {
        if (!state.value.canEdit) return
        state.update { it.copy(status = PreferencesStatus.Saving) }
        viewModelScope.launch {
            try {
                update()
                state.update { it.copy(status = PreferencesStatus.Saved) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("AppSettingsViewModel", "Could not save app preferences", error)
                state.update { it.copy(status = PreferencesStatus.SaveFailed) }
            }
        }
    }
}
