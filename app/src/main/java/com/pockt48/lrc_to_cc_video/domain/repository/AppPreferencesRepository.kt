package com.pockt48.lrc_to_cc_video.domain.repository

import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import kotlinx.coroutines.flow.Flow

internal interface AppPreferencesRepository {
    val preferences: Flow<AppPreferences>
    suspend fun saveAppearance(appearance: Appearance)
    suspend fun saveExportFolder(folder: String)
    suspend fun loadDefaults(): ProjectDefaults
    suspend fun updateDefaults(update: (ProjectDefaults) -> ProjectDefaults): ProjectDefaults

    /**
     * 仅用于历史草稿 FPS 迁移的旧全局帧率读取。
     * 缺失、非法或类型异常均返回 null（不崩溃）；不再作为新建项目默认或运行期全局控制源。
     */
    suspend fun legacyFrameRateFps(): Int?
}
