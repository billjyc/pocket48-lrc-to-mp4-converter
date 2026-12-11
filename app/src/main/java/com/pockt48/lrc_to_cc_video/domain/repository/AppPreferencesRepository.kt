package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import kotlinx.coroutines.flow.Flow

internal interface AppPreferencesRepository {
    val preferences: Flow<AppPreferences>
    suspend fun saveAppearance(appearance: Appearance)
    suspend fun saveFrameRate(frameRateFps: Int)
    suspend fun saveExportFolder(folder: String)
    suspend fun loadDefaults(): ProjectDefaults
    suspend fun updateDefaults(update: (ProjectDefaults) -> ProjectDefaults): ProjectDefaults
}
