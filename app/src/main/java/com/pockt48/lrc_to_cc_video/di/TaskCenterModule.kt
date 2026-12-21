package com.pockt48.lrc_to_cc_video.di

import com.pockt48.lrc_to_cc_video.data.ai.export.AiClipExportCoordinator
import com.pockt48.lrc_to_cc_video.data.ai.store.key
import com.pockt48.lrc_to_cc_video.data.export.ExportJournal
import com.pockt48.lrc_to_cc_video.data.export.ProjectExportCoordinator
import com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueStore
import com.pockt48.lrc_to_cc_video.data.task.AiAnalysisTaskSource
import com.pockt48.lrc_to_cc_video.data.task.AiClipExportTaskSource
import com.pockt48.lrc_to_cc_video.data.task.ProjectBatchTaskSource
import com.pockt48.lrc_to_cc_video.data.task.ReplayDownloadTaskSource
import com.pockt48.lrc_to_cc_video.data.task.SingleExportTaskSource
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioUploads
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExports
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiRepository
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiSnapshotStore
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayDownloads
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterAccountSession
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterReadModel
import com.pockt48.lrc_to_cc_video.domain.task.TaskCenterSession
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * D3-02 任务中心只读数据基础装配：复用现有 Repository/Store，不引入全局调度器或新历史库。
 * 仅在第二批次 #148 由页面 ViewModel 订阅，不自动启动同步、恢复或业务操作。
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class TaskCenterModule {
    companion object {
        @Provides
        @Singleton
        fun taskCenterSession(ai: AiRepository): TaskCenterSession = object : TaskCenterSession {
            override val activeScope = ai.session.map { state ->
                (state as? AiSessionState.Active)?.scope
            }
        }

        @Provides
        @Singleton
        fun taskCenterAccountSession(ai: AiRepository): TaskCenterAccountSession =
            object : TaskCenterAccountSession {
                override val state: Flow<AiSessionState> = ai.session
            }

        @Provides
        @Singleton
        fun taskCenterReadModel(
            session: TaskCenterSession,
            downloads: ReplayDownloads,
            exports: ExportRepository,
            journal: ExportJournal,
            projectQueueStore: ProjectExportQueueStore,
            projectExportCoordinator: ProjectExportCoordinator,
            uploads: AiAudioUploads,
            bindings: AiProjectBindingStore,
            snapshots: AiSnapshotStore,
            clipQueueStore: AiClipQueueStore,
            clipExports: AiClipExports,
            @Named("ai") io: CoroutineDispatcher,
        ): TaskCenterReadModel = TaskCenterReadModel(
            session = session,
            deviceSources = listOf(
                ReplayDownloadTaskSource(downloads),
                SingleExportTaskSource(exports, ioDispatcher = io) { journal.read() },
                ProjectBatchTaskSource(projectQueueStore, projectExportCoordinator, io),
            ),
            aiSources = listOf(
                AiAnalysisTaskSource(uploads, bindings, snapshots, io),
                AiClipExportTaskSource(clipQueueStore, clipExports, io),
            ),
        )
    }
}
