package com.pockt48.lrc_to_cc_video.di

import com.pockt48.lrc_to_cc_video.data.export.AndroidExportRepository
import com.pockt48.lrc_to_cc_video.data.export.MediaStoreVideos
import com.pockt48.lrc_to_cc_video.data.lrc.LrcRepository
import com.pockt48.lrc_to_cc_video.data.settings.AppPreferencesStore
import com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftStore
import com.pockt48.lrc_to_cc_video.data.settings.RecentImportStore
import com.pockt48.lrc_to_cc_video.data.settings.CustomTemplateStore
import com.pockt48.lrc_to_cc_video.data.settings.StyleStore
import com.pockt48.lrc_to_cc_video.data.video.VideoAssetStore
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CommentRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CustomTemplates
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.GalleryVideos
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDrafts
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImports
import com.pockt48.lrc_to_cc_video.domain.repository.StyleRepository
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
internal abstract class EditorModule {
    @Binds
    abstract fun comments(implementation: LrcRepository): CommentRepository

    @Binds
    abstract fun drafts(implementation: ProjectDraftStore): ProjectDrafts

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

    companion object {
        @Provides
        @Named("cpu")
        fun cpuDispatcher(): CoroutineDispatcher = Dispatchers.Default

        @Provides
        @Singleton
        fun httpClient(): OkHttpClient = OkHttpClient.Builder()
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
