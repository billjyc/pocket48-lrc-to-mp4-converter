package com.pockt48.lrc_to_cc_video.di

import android.content.Context
import com.pockt48.lrc_to_cc_video.data.export.AndroidExportRepository
import com.pockt48.lrc_to_cc_video.data.export.FileProjectExportQueueStore
import com.pockt48.lrc_to_cc_video.data.export.MediaStoreVideos
import com.pockt48.lrc_to_cc_video.data.export.ProjectExportQueueStore
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.lrc.LrcRepository
import com.pockt48.lrc_to_cc_video.data.settings.AppPreferencesStore
import com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftStore
import com.pockt48.lrc_to_cc_video.data.settings.RecentImportStore
import com.pockt48.lrc_to_cc_video.data.settings.CustomTemplateStore
import com.pockt48.lrc_to_cc_video.data.settings.StyleStore
import com.pockt48.lrc_to_cc_video.data.video.ExoVideoPlayer
import com.pockt48.lrc_to_cc_video.data.video.VideoAssetStore
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CommentRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CustomTemplates
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDrafts
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectEditRepository
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImports
import com.pockt48.lrc_to_cc_video.domain.repository.StyleRepository
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.ui.editor.VideoPlayer
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
internal abstract class EditorModule {
    @Binds
    abstract fun comments(implementation: LrcRepository): CommentRepository

    @Binds
    abstract fun settings(implementation: StyleStore): StyleRepository

    @Binds
    abstract fun templates(implementation: CustomTemplateStore): CustomTemplates

    @Binds
    abstract fun exports(implementation: AndroidExportRepository): ExportRepository

    @Binds
    abstract fun recentImports(implementation: RecentImportStore): RecentImports

    @Binds
    abstract fun gallery(implementation: MediaStoreVideos): GalleryVideos

    @Binds
    abstract fun appPreferences(implementation: AppPreferencesStore): AppPreferencesRepository

    @Binds
    abstract fun videoAssets(implementation: VideoAssetStore): VideoAssets

    @Binds
    abstract fun videoPlayer(implementation: ExoVideoPlayer): VideoPlayer

    companion object {
        @Provides
        @Singleton
        fun projectDraftStore(
            @ApplicationContext context: Context,
            images: BackgroundImageFiles,
            @Named("cpu") cpu: CoroutineDispatcher,
            recent: RecentImports,
        ): ProjectDraftStore = ProjectDraftStore(context, images, cpu, recent)

        @Provides
        fun projectDrafts(store: ProjectDraftStore): ProjectDrafts = store

        @Provides
        fun projectEditRepository(store: ProjectDraftStore): ProjectEditRepository = store

        @Provides
        @Singleton
        fun projectExportQueueStore(@ApplicationContext context: Context): ProjectExportQueueStore =
            FileProjectExportQueueStore(context)

        @Provides
        @Singleton
        fun exportForegroundSession(): com.pockt48.lrc_to_cc_video.data.export.ExportForegroundSession =
            com.pockt48.lrc_to_cc_video.data.export.ExportForegroundSession()

        @Provides
        @Singleton
        @Named("projectExportScope")
        fun projectExportScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        @Provides
        @Singleton
        fun projectExportCoordinator(
            exports: ExportRepository,
            assets: VideoAssets,
            planner: com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportPlanner,
            store: ProjectExportQueueStore,
            @Named("projectExportScope") scope: CoroutineScope,
            foreground: com.pockt48.lrc_to_cc_video.data.export.ExportForegroundSession,
        ): com.pockt48.lrc_to_cc_video.data.export.ProjectExportCoordinator =
            com.pockt48.lrc_to_cc_video.data.export.ProjectExportCoordinator(
                exports = exports,
                assets = assets,
                planner = planner,
                store = store,
                taskScope = scope,
                foreground = foreground,
            )

        @Provides
        @Named("cpu")
        fun cpuDispatcher(): CoroutineDispatcher = Dispatchers.Default

        @Provides
        @Singleton
        fun httpClient(): OkHttpClient = OkHttpClient.Builder()
            .callTimeout(30, TimeUnit.SECONDS)
            .build()

        /**
         * 回放下载专用 client：单次分片可能持续数分钟，因此取消整体调用超时，
         * 但保留连接/读超时，避免死连接把任务永久挂住。
         */
        @Provides
        @Singleton
        @Named("download")
        fun downloadClient(base: OkHttpClient): OkHttpClient = base.newBuilder()
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
