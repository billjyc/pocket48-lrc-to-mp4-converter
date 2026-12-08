package com.pockt48.lrc_to_cc_video.di

import com.pockt48.lrc_to_cc_video.data.export.AndroidExportRepository
import com.pockt48.lrc_to_cc_video.data.lrc.LrcRepository
import com.pockt48.lrc_to_cc_video.data.settings.StyleStore
import com.pockt48.lrc_to_cc_video.domain.repository.CommentRepository
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.StyleRepository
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
    abstract fun settings(implementation: StyleStore): StyleRepository

    @Binds
    abstract fun exports(implementation: AndroidExportRepository): ExportRepository

    companion object {
        @Provides
        @Named("timeline")
        fun timelineDispatcher(): CoroutineDispatcher = Dispatchers.Default

        @Provides
        @Singleton
        fun httpClient(): OkHttpClient = OkHttpClient.Builder()
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
