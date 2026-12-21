package com.pockt48.lrc_to_cc_video.data.export

import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

internal class AndroidExportRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val coordinator: ExportCoordinator,
) : ExportRepository {
    override val state = coordinator.state

    override suspend fun restore() = coordinator.restore()

    override suspend fun submit(plan: ExportPlan) = coordinator.submit(plan) { id ->
        ContextCompat.startForegroundService(context, ExportService.intent(context, id))
    }

    override fun cancel(id: String) {
        if (!coordinator.hasWork(id)) return
        try {
            context.startService(ExportService.cancelIntent(context, id))
        } catch (error: Exception) {
            Log.w("ExportRepository", "Could not send cancellation to export $id", error)
        }
    }

    override suspend fun reconcileTask(taskId: String) = coordinator.reconcileTask(taskId)

    override suspend fun reconcileTaskStatus(taskId: String) = coordinator.reconcileTaskStatus(taskId)

    override suspend fun clearTaskRecord(taskId: String) = coordinator.clearTaskRecord(taskId)
}
