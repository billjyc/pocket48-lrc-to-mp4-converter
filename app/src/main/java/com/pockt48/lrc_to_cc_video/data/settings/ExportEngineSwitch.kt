package com.pockt48.lrc_to_cc_video.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.pockt48.lrc_to_cc_video.domain.model.ExportEngineKind
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * 导出引擎开关。未设置时默认 [DEFAULT]，仅内部可见，不暴露到设置页。
 * 任务提交时读取一次并写入导出日志快照，运行中不再变化。
 */
@Singleton
internal class ExportEngineSwitch @Inject constructor(
    @param:ApplicationContext context: Context,
) {
    private val store = context.workspacePreferences

    suspend fun read(): ExportEngineKind {
        val name = store.data.first()[key].orEmpty()
        return ExportEngineKind.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: DEFAULT
    }

    suspend fun write(kind: ExportEngineKind) {
        store.edit { it[key] = kind.name }
    }

    private companion object {
        val key = stringPreferencesKey("export_engine")
        val DEFAULT = ExportEngineKind.Media3
    }
}
