package com.pockt48.lrc_to_cc_video.di

import android.content.Context
import com.pockt48.lrc_to_cc_video.BuildConfig
import com.pockt48.lrc_to_cc_video.data.ai.DefaultAiRepository
import com.pockt48.lrc_to_cc_video.data.ai.DisabledAiAudioUploads
import com.pockt48.lrc_to_cc_video.data.ai.DisabledAiRepository
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiAudioUploads
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiRepository
import com.pockt48.lrc_to_cc_video.data.ai.fake.FakeAiSourceRegistry
import com.pockt48.lrc_to_cc_video.data.ai.audio.AiAudioDigester
import com.pockt48.lrc_to_cc_video.data.ai.audio.MediaExtractorAudioExtractor
import com.pockt48.lrc_to_cc_video.data.ai.audio.MessageDigestAiAudioDigester
import com.pockt48.lrc_to_cc_video.data.ai.auth.AiCredentialFileStore
import com.pockt48.lrc_to_cc_video.data.ai.export.AiClipExportCoordinator
import com.pockt48.lrc_to_cc_video.data.ai.export.ExportAuthorizationClipAuthorizer
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiClipQueueStore
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiProjectBindingStore
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiHighlightReviewStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExportAuthorizer
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipExports
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiClipQueueStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiHighlightReviewStore
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import com.pockt48.lrc_to_cc_video.data.ai.auth.AndroidKeystoreAiCredentialCipher
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiHttpTransport
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiHttpClients
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiMobileApi
import com.pockt48.lrc_to_cc_video.data.ai.remote.AiOssClient
import com.pockt48.lrc_to_cc_video.data.ai.remote.GatedAiMobileApi
import com.pockt48.lrc_to_cc_video.data.ai.remote.HttpAiMobileApi
import com.pockt48.lrc_to_cc_video.data.ai.remote.HttpAiOssClient
import com.pockt48.lrc_to_cc_video.data.ai.remote.OkHttpAiHttpTransport
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiOperationJournal
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiReanalysisGuardStore
import com.pockt48.lrc_to_cc_video.data.ai.store.FileAiSnapshotStore
import com.pockt48.lrc_to_cc_video.data.ai.upload.AiAudioUploadCoordinator
import com.pockt48.lrc_to_cc_video.data.ai.upload.AiUploadFiles
import com.pockt48.lrc_to_cc_video.data.ai.upload.AiUploadTaskStore
import com.pockt48.lrc_to_cc_video.data.ai.upload.FileAiUploadTaskStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioExtractor
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiAudioUploads
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiCredentialStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiOperationJournal
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiProjectBindingStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiReanalysisGuardStore
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiRepository
import com.pockt48.lrc_to_cc_video.domain.ai.repository.AiSnapshotStore
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuSnapshot
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiRuntimeConfig
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiSourceIdentity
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
    abstract fun aiAudioExtractor(implementation: MediaExtractorAudioExtractor): AiAudioExtractor

    @Binds
    abstract fun aiAudioDigester(implementation: MessageDigestAiAudioDigester): AiAudioDigester

    companion object {
        private fun backend(): AiBackend =
            aiBackendFor(BuildConfig.AI_USE_FAKE, BuildConfig.AI_PRODUCTION_ENABLED)

        @Provides
        @Singleton
        fun aiMobileApi(implementation: HttpAiMobileApi): AiMobileApi =
            // 真实网络调用边界：仅正式门禁开启时放行到 HTTP 实现。
            GatedAiMobileApi(
                implementation,
                allowed = backend() == AiBackend.Production,
                allowedHost = BuildConfig.AI_ALLOWED_HOST.ifBlank { null },
            )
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
        fun aiReanalysisGuardStore(
            @ApplicationContext context: Context,
            @Named("ai") io: CoroutineDispatcher,
        ): AiReanalysisGuardStore = FileAiReanalysisGuardStore(
            rootDirectory = File(context.noBackupFilesDir, "ai/reanalysis-guards"),
            ioDispatcher = io,
        )

        @Provides
        @Singleton
        fun aiHighlightReviewStore(
            @ApplicationContext context: Context,
            @Named("ai") io: CoroutineDispatcher,
        ): AiHighlightReviewStore = FileAiHighlightReviewStore(
            rootDirectory = File(context.noBackupFilesDir, "ai/reviews"),
            ioDispatcher = io,
        )

        @Provides
        @Singleton
        fun aiClipQueueStore(
            @ApplicationContext context: Context,
            @Named("ai") io: CoroutineDispatcher,
        ): AiClipQueueStore = FileAiClipQueueStore(
            rootDirectory = File(context.noBackupFilesDir, "ai/clip-exports"),
            ioDispatcher = io,
        )

        @Provides
        @Singleton
        fun aiProjectBindingStore(
            @ApplicationContext context: Context,
            @Named("ai") io: CoroutineDispatcher,
        ): AiProjectBindingStore = FileAiProjectBindingStore(
            rootDirectory = File(context.noBackupFilesDir, "ai/project-bindings"),
            ioDispatcher = io,
        )

        @Provides
        @Singleton
        fun aiClipExportAuthorizer(): AiClipExportAuthorizer = ExportAuthorizationClipAuthorizer()

        @Provides
        @Singleton
        fun aiClipExports(
            exports: ExportRepository,
            assets: VideoAssets,
            prepare: PrepareExportUseCase,
            authorizer: AiClipExportAuthorizer,
            store: AiClipQueueStore,
            @Named("aiTaskScope") taskScope: CoroutineScope,
            foreground: com.pockt48.lrc_to_cc_video.data.export.ExportForegroundSession,
        ): AiClipExports = AiClipExportCoordinator(
            exports = exports,
            assets = assets,
            prepare = prepare,
            authorizer = authorizer,
            store = store,
            taskScope = taskScope,
            foreground = foreground,
        )

        @Provides
        @Singleton
        fun fakeAiSourceRegistry(): FakeAiSourceRegistry = FakeAiSourceRegistry()

        @Provides
        @Singleton
        fun aiRepository(
            @ApplicationContext context: Context,
            api: AiMobileApi,
            credentials: AiCredentialStore,
            snapshots: AiSnapshotStore,
            journal: AiOperationJournal,
            fakeSources: FakeAiSourceRegistry,
        ): AiRepository = when (backend()) {
            AiBackend.Fake -> {
                // 仅 Debug（AI_USE_FAKE=true）读取调试样例。
                val json = context.assets.open("phase11-examples.json")
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
                FakeAiRepository.fromJson(json, sourceRegistry = fakeSources)
            }
            AiBackend.Production -> DefaultAiRepository(
                api = api,
                credentials = credentials,
                snapshots = snapshots,
                journal = journal,
            )
            // Release 默认门禁关闭：不构造真实 Repository/协调器，避免任何真实 AI 调用。
            AiBackend.Disabled -> DisabledAiRepository()
        }

        @Provides
        @Singleton
        fun aiRuntimeConfig(): AiRuntimeConfig = when (backend()) {
            AiBackend.Fake -> AiRuntimeConfig(
                fakeMode = true,
                danmakuSnapshot = AiDanmakuSnapshot(
                    label = "示例弹幕快照（Fake 数据）",
                    danmaku = AiDanmaku.Inline(
                        offsetMs = -200L,
                        items = listOf(AiDanmakuItem(id = "d1", timeMs = 12_200L, nickname = "示例", text = "好听")),
                    ),
                ),
            )
            AiBackend.Production -> AiRuntimeConfig(fakeMode = false, productionEnabled = true, danmakuSnapshot = null)
            AiBackend.Disabled -> AiRuntimeConfig(fakeMode = false, productionEnabled = false, danmakuSnapshot = null)
        }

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
            fakeSources: FakeAiSourceRegistry,
            @Named("aiTaskScope") taskScope: CoroutineScope,
        ): AiAudioUploads = when (backend()) {
            AiBackend.Fake -> FakeAiAudioUploads(
                repository = repository,
                scope = taskScope,
                sourceRegistry = fakeSources,
                sourceForAsset = { assetId ->
                    assets.verify(assetId)?.let { asset ->
                        AiSourceIdentity(
                            sourceId = asset.id,
                            sourceFingerprint = asset.fingerprint,
                            durationMs = (asset.metadata.durationUs / 1_000L).coerceAtLeast(1L),
                        )
                    }
                },
            )
            AiBackend.Production -> AiAudioUploadCoordinator(
                assets = assets,
                extractor = extractor,
                digester = digester,
                repository = repository,
                ossClient = ossClient,
                taskStore = taskStore,
                files = files,
                taskScope = taskScope,
            )
            AiBackend.Disabled -> DisabledAiAudioUploads()
        }
    }
}
