package com.pockt48.lrc_to_cc_video.di

import android.content.Context
import com.pockt48.lrc_to_cc_video.data.ai.DefaultAiRepository
import com.pockt48.lrc_to_cc_video.data.ai.audio.AiAudioDigester
import com.pockt48.lrc_to_cc_video.data.ai.audio.MediaExtractorAudioExtractor
import com.pockt48.lrc_to_cc_video.data.ai.audio.MessageDigestAiAudioDigester
import com.pockt48.lrc_to_cc_video.data.ai.auth.AiCredentialFileStore
import com.pockt48.lrc_to_cc_video.data.ai.auth.AndroidKeystoreAiCredentialCipher
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiHttpTransport
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiHttpClients
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiOssClient
import com.pockt48.lrc_to_cc_video.data.ai.remote.HttpAiMobileApi
import com.pockt48.lrc_to_cc_video.data.ai.remote.HttpAiOssClient
import com.pockt48.lrc_to_cc_video.data.ai.remote.OkHttpAiHttpTransport
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiOperationJournal
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiSnapshotStore
import com.pockt48.lrc_to_cc_video.data.ai.upload.AiAudioUploadCoordinator
import com.pockt48.lrc_to_cc_video.data.ai.upload.AiUploadFiles
import com.pockt48.lrc_to_cc_video.data.ai.upload.AiUploadTaskStore
import com.pockt48.lrc_to_cc_video.data.ai.upload.FileAiUploadTaskStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioExtractor
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioUploads
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiCredentialStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiOperationJournal
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiRepository
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiSnapshotStore
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Named
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

/**
 * AI 功能独立装配。业务 API 与 OSS 使用各自独立的 OkHttpClient；
 * 未登录或 capabilities 关闭时仅 AI 入口不可用，不影响普通创作链路。
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class AiModule {
    @Binds
    abstract fun aiMobileApi(implementation: HttpAiMobileApi): com.pockt48.lrc_to_cc_video.data.ai.remote.AiMobileApi

    @Binds
    abstract fun aiAudioExtractor(implementation: MediaExtractorAudioExtractor): AiAudioExtractor

    @Binds
    abstract fun aiAudioDigester(implementation: MessageDigestAiAudioDigester): AiAudioDigester

    companion object {
        @Provides
        @Singleton
        @Named("ai")
        fun aiDispatcher(): CoroutineDispatcher = Dispatchers.IO

        @Provides
        @Singleton
        @Named("aiBusinessHttp")
        fun aiBusinessHttpClient(): OkHttpClient = AiHttpClients.business()

        @Provides
        @Singleton
        @Named("aiOssHttp")
        fun aiOssHttpClient(): OkHttpClient = AiHttpClients.oss()

        @Provides
        @Singleton
        fun aiHttpTransport(
            @Named("aiBusinessHttp") client: OkHttpClient,
            @Named("ai") io: CoroutineDispatcher,
        ): AiHttpTransport = OkHttpAiHttpTransport(client, io)

        @Provides
        @Singleton
        fun aiOssClient(
            @Named("aiOssHttp") client: OkHttpClient,
            @Named("ai") io: CoroutineDispatcher,
        ): AiOssClient = HttpAiOssClient(OkHttpAiHttpTransport(client, io))

        @Provides
        @Singleton
        fun aiCredentialStore(
            @ApplicationContext context: Context,
            @Named("ai") io: CoroutineDispatcher,
        ): AiCredentialStore = AiCredentialFileStore(
            file = File(context.noBackupFilesDir, "ai/credentials.bin"),
            cipher = AndroidKeystoreAiCredentialCipher(),
            ioDispatcher = io,
        )

        @Provides
        @Singleton
        fun aiSnapshotStore(
            @ApplicationContext context: Context,
            @Named("ai") io: CoroutineDispatcher,
        ): AiSnapshotStore = FileAiSnapshotStore(
            rootDirectory = File(context.noBackupFilesDir, "ai/snapshots"),
            ioDispatcher = io,
        )

        @Provides
        @Singleton
        fun aiOperationJournal(
            @ApplicationContext context: Context,
            @Named("ai") io: CoroutineDispatcher,
        ): AiOperationJournal = FileAiOperationJournal(
            rootDirectory = File(context.noBackupFilesDir, "ai/operations"),
            ioDispatcher = io,
        )

        @Provides
        @Singleton
        fun aiRepository(
            api: com.pockt48.lrc_to_cc_video.data.ai.remote.AiMobileApi,
            credentials: AiCredentialStore,
            snapshots: AiSnapshotStore,
            journal: AiOperationJournal,
        ): AiRepository = DefaultAiRepository(
            api = api,
            credentials = credentials,
            snapshots = snapshots,
            journal = journal,
        )

        @Provides
        @Singleton
        @Named("aiTaskScope")
        fun aiTaskScope(@Named("ai") io: CoroutineDispatcher): CoroutineScope =
            CoroutineScope(SupervisorJob() + io)

        @Provides
        @Singleton
        fun aiUploadFiles(
            @ApplicationContext context: Context,
            @Named("ai") io: CoroutineDispatcher,
        ): AiUploadFiles = AiUploadFiles(
            rootDirectory = File(context.noBackupFilesDir, "ai/uploads"),
            ioDispatcher = io,
        )

        @Provides
        @Singleton
        fun aiUploadTaskStore(
            @ApplicationContext context: Context,
            @Named("ai") io: CoroutineDispatcher,
        ): AiUploadTaskStore = FileAiUploadTaskStore(
            rootDirectory = File(context.noBackupFilesDir, "ai/upload-tasks"),
            ioDispatcher = io,
        )

        @Provides
        @Singleton
        fun aiAudioUploads(
            assets: VideoAssets,
            extractor: AiAudioExtractor,
            digester: AiAudioDigester,
            repository: AiRepository,
            ossClient: AiOssClient,
            taskStore: AiUploadTaskStore,
            files: AiUploadFiles,
            @Named("aiTaskScope") taskScope: CoroutineScope,
        ): AiAudioUploads = AiAudioUploadCoordinator(
            assets = assets,
            extractor = extractor,
            digester = digester,
            repository = repository,
            ossClient = ossClient,
            taskStore = taskStore,
            files = files,
            taskScope = taskScope,
        )
    }
}
