package com.pockt48.lrc_to_cc_video.ui.settings

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.DanmuTextStyle
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal enum class PreferencesStatus { Ready, Loading, Saving, Saved, ReadFailed, SaveFailed }

internal enum class DefaultsScope { Text, Picture }

internal data class AppSettingsUiState(
    val appearance: Appearance = Appearance.Dark,
    val defaults: ProjectDefaults = ProjectDefaults(),
    val savedDefaults: ProjectDefaults? = null,
    val status: PreferencesStatus = PreferencesStatus.Loading,
) {
    val canEdit get() = status != PreferencesStatus.Loading && status != PreferencesStatus.Saving

    fun isDirty(scope: DefaultsScope): Boolean {
        val saved = savedDefaults ?: return false
        return when (scope) {
            DefaultsScope.Text -> defaults.text != saved.text
            DefaultsScope.Picture -> defaults.background != saved.background || defaults.size != saved.size
        }
    }
}

@HiltViewModel
internal class AppSettingsViewModel @Inject constructor(
    private val repository: AppPreferencesRepository,
    private val gallery: GalleryVideos,
) : ViewModel() {
    private val state = MutableStateFlow(AppSettingsUiState())
    val uiState = state.asStateFlow()

    init { reload() }

    fun reload() {
        state.update { it.copy(status = PreferencesStatus.Loading) }
        viewModelScope.launch {
            try {
                val prefs = repository.preferences.first()
                val defaults = repository.loadDefaults()
                state.update { AppSettingsUiState(prefs.appearance, defaults, defaults, status = PreferencesStatus.Ready) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Could not load app preferences", error)
                state.update { it.copy(status = PreferencesStatus.ReadFailed) }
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

    fun changeText(text: DanmuTextStyle) = changeDefaults { it.copy(text = text) }

    fun changeDefaults(change: (ProjectDefaults) -> ProjectDefaults) {
        state.update {
            if (!it.canEdit || it.savedDefaults == null) it
            else it.copy(defaults = change(it.defaults), status = PreferencesStatus.Ready)
        }
    }

    fun discardDefaults() {
        state.update { it.copy(defaults = it.savedDefaults ?: it.defaults, status = PreferencesStatus.Ready) }
    }

    fun saveProjectStyle(text: DanmuTextStyle) = save { saveFields { it.copy(text = text) } }

    fun clearCovers() = save { gallery.clearThumbnails() }

    fun saveDefaults(scope: DefaultsScope) {
        val current = state.value
        if (!current.isDirty(scope)) return
        save {
            saveFields { saved ->
                when (scope) {
                    DefaultsScope.Text -> saved.copy(text = current.defaults.text)
                    DefaultsScope.Picture -> saved.copy(background = current.defaults.background, size = current.defaults.size)
                }
            }
        }
    }

    private suspend fun saveFields(change: (ProjectDefaults) -> ProjectDefaults) {
        val saved = repository.updateDefaults(change)
        state.update { it.copy(defaults = saved, savedDefaults = saved) }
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
                Log.w(TAG, "Could not save app preferences", error)
                state.update { it.copy(status = PreferencesStatus.SaveFailed) }
            }
        }
    }

    private companion object {
        const val TAG = "AppSettingsViewModel"
    }
}
