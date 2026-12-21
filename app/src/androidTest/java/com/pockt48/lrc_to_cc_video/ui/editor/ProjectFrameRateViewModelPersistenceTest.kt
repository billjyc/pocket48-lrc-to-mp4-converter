package com.pockt48.lrc_to_cc_video.ui.editor

import android.content.ContextWrapper
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.capability.BuiltinVerifiedRegistrySource
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.lrc.Lrc
import com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftStore
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryDeclarationCache
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryVerificationCache
import com.pockt48.lrc_to_cc_video.domain.cache.RequestGenerationTracker
import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
import com.pockt48.lrc_to_cc_video.domain.model.VideoFrameSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.repository.AppPreferencesRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CommentRepository
import com.pockt48.lrc_to_cc_video.domain.repository.CommentSource
import com.pockt48.lrc_to_cc_video.domain.repository.DeclarationCapabilityQuery
import com.pockt48.lrc_to_cc_video.domain.repository.DeviceEnvironmentCollector
import com.pockt48.lrc_to_cc_video.domain.repository.ExportRepository
import com.pockt48.lrc_to_cc_video.domain.repository.ImportProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ImportVideoProgress
import com.pockt48.lrc_to_cc_video.domain.repository.ImportedComments
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDraft
import com.pockt48.lrc_to_cc_video.domain.repository.ProjectDrafts
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImport
import com.pockt48.lrc_to_cc_video.domain.repository.RecentImports
import com.pockt48.lrc_to_cc_video.domain.repository.ReplayDownloads
import com.pockt48.lrc_to_cc_video.domain.repository.VideoAssets
import com.pockt48.lrc_to_cc_video.domain.usecase.PrepareExportUseCase
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R01/R02 真机草稿持久化验证：真实 ProjectDraftStore + 真实 EditorViewModel，
 * 检查同来源重新导入、ViewModel 重建恢复、跨项目隔离与非法帧率不进入有效规格。
 */
@RunWith(AndroidJUnit4::class)
class ProjectFrameRateViewModelPersistenceTest {

    private val raw = "[00:01.250]观众\t你好"

    private fun imported(name: String) = ImportedComments(name, Lrc.parse(raw), raw)

    private fun withFixture(block: (newStore: () -> ProjectDraftStore, directory: File) -> Unit) {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(target.cacheDir, "frame-rate-vm-test-${UUID.randomUUID()}")
        val context = object : ContextWrapper(target) {
            override fun getNoBackupFilesDir() = directory
        }
        val images = BackgroundImageFiles(context)
        try {
            images.prepareDrafts()
            val newStore = { ProjectDraftStore(context, images, Dispatchers.Default) }
            block(newStore, directory)
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun createModel(
        store: ProjectDrafts,
        prefs: FixturePreferences = FixturePreferences(),
    ): EditorViewModel {
        val coordinator = CapabilityQueryCoordinator(
            declarationCache = InMemoryDeclarationCache(),
            verificationCache = InMemoryVerificationCache(),
            registryVersionSource = BuiltinVerifiedRegistrySource.builtIn(),
            tracker = RequestGenerationTracker(),
        )
        val planner = com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportPlanner(PrepareExportUseCase())
        val exports = FixtureExports()
        val projectExports = com.pockt48.lrc_to_cc_video.data.export.ProjectExportCoordinator(
            exports, FixtureVideos, planner,
            com.pockt48.lrc_to_cc_video.data.export.InMemoryProjectExportQueueStore(),
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob()),
        )
        return EditorViewModel(
            comments = FixtureComments,
            exports = exports,
            prepareExport = PrepareExportUseCase(),
            cpuDispatcher = Dispatchers.Default,
            recent = FixtureRecent,
            preferences = prefs,
            drafts = store,
            videos = FixtureVideos,
            replayDownloads = FixtureReplayDownloads,
            environmentCollector = FixtureEnvironmentCollector,
            declarationQuery = FixtureDeclarationQuery,
            capabilityCoordinator = coordinator,
            projectExportPlanner = planner,
            projectExports = projectExports,
        )
    }

    private fun await(timeoutMs: Long = 8_000, message: String = "condition", condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(20)
        }
        throw AssertionError("Timed out waiting for $message")
    }

    @Test
    fun sameSourceReimportPersistsFrameRateAndRebuildRestoresIt() = withFixture { newStore, _ ->
        val store = newStore()
        val source = CommentSource.File("content://same")
        val draftId = UUID.randomUUID().toString()
        runBlocking {
            store.replace(
                ProjectDraft(
                    id = draftId,
                    imported = imported("项目A"),
                    style = VideoStyle(),
                    source = source,
                    frameRateFps = 60,
                ),
            )
        }
        val first = createModel(store)
        try {
            await(message = "restore draft A") {
                first.uiState.value.ready && first.uiState.value.document != null
            }
            assertEquals(60, first.uiState.value.frameRateFps)
            assertEquals(60, first.uiState.value.effectiveFrameRateFps)

            first.onEvent(EditorUiEvent.ImportRecent(RecentImport("样例", source)))
            await(message = "same-source reimport") {
                val state = first.uiState.value
                !state.loading && state.document != null && state.projectId == draftId
            }
            val state = first.uiState.value
            assertEquals(60, state.frameRateFps)
            assertEquals(60, state.effectiveFrameRateFps)
            assertEquals(60, state.capability.request?.spec?.fps)

            val persisted = checkNotNull(runBlocking { newStore().restore() })
            assertEquals("持久化草稿必须与 ViewModel 状态一致", state.projectId, persisted.id)
            assertEquals("同来源重新导入必须保留已保存 60fps", 60, persisted.frameRateFps)
        } finally {
            first.viewModelScope.cancel()
        }

        val rebuilt = createModel(newStore())
        try {
            await(message = "rebuild restore") {
                val state = rebuilt.uiState.value
                state.ready && state.document != null && !state.capability.loading &&
                    state.capability.request?.spec != null
            }
            val restored = rebuilt.uiState.value
            assertEquals(60, restored.frameRateFps)
            assertEquals(60, restored.effectiveFrameRateFps)
            assertEquals(60, restored.outputSpec.fps)
            assertEquals(60, restored.capability.spec?.fps)
            assertEquals(60, restored.capability.request?.spec?.fps)
        } finally {
            rebuilt.viewModelScope.cancel()
        }
    }

    @Test
    fun b03OutputSelectionPersistsResolutionAndProjectFrameRate() = withFixture { newStore, _ ->
        val store = newStore()
        val source = CommentSource.File("content://b03-selection")
        val draftId = UUID.randomUUID().toString()
        runBlocking {
            store.replace(
                ProjectDraft(
                    id = draftId,
                    imported = imported("项目B03"),
                    style = VideoStyle(),
                    source = source,
                    frameRateFps = null,
                ),
            )
        }
        val model = createModel(store)
        try {
            await(message = "restore B03 draft") {
                val state = model.uiState.value
                state.ready && state.document != null
            }
            model.onEvent(
                EditorUiEvent.StyleChanged(
                    model.uiState.value.style.copy(size = VideoFrameSize.Custom(854, 480)),
                ),
            )
            model.onEvent(EditorUiEvent.FrameRateChanged(50))
            await(message = "persist resolution and 50fps") {
                val state = model.uiState.value
                state.style.size == VideoFrameSize.Custom(854, 480) &&
                    state.frameRateFps == 50 && !state.capability.loading &&
                    state.capability.spec == OutputSpec(854, 480, 50)
            }
            val state = model.uiState.value
            assertEquals(OutputSpec(854, 480, 50), state.outputSpec)
            assertEquals(OutputSpec(854, 480, 50), state.capability.request?.spec)
            assertEquals(50, state.effectiveFrameRateFps)
            assertTrue(state.capabilityAppliesToCurrentState)
            var persisted: ProjectDraft? = null
            await(message = "persist resolution and 50fps to disk") {
                // 通过写入方的锁等待落盘，避免另一 AtomicFile 实例在写入中执行恢复。
                // 下方重建 ViewModel 时再使用全新的存储实例验证持久化结果。
                persisted = runBlocking { store.restore() }
                persisted?.style?.size == VideoFrameSize.Custom(854, 480) &&
                    persisted?.frameRateFps == 50
            }
            val saved = checkNotNull(persisted)
            assertEquals(VideoFrameSize.Custom(854, 480), saved.style.size)
            assertEquals(50, saved.frameRateFps)
        } finally {
            model.viewModelScope.cancel()
        }

        val rebuilt = createModel(newStore())
        try {
            await(message = "rebuild restore B03 selection") {
                val state = rebuilt.uiState.value
                state.ready && state.document != null && !state.capability.loading &&
                    state.capability.request?.spec != null
            }
            val restored = rebuilt.uiState.value
            assertEquals(VideoFrameSize.Custom(854, 480), restored.style.size)
            assertEquals(50, restored.frameRateFps)
            assertEquals(OutputSpec(854, 480, 50), restored.outputSpec)
            assertEquals(OutputSpec(854, 480, 50), restored.capability.spec)
            assertEquals(OutputSpec(854, 480, 50), restored.capability.request?.spec)
        } finally {
            rebuilt.viewModelScope.cancel()
        }
    }

    @Test
    fun legacyDraftMissingFrameRateMigratesTo30PersistsAndSurvivesReimport() = withFixture { newStore, directory ->
        val store = newStore()
        val source = CommentSource.File("content://same")
        val draftId = UUID.randomUUID().toString()
        runBlocking {
            store.replace(
                ProjectDraft(
                    id = draftId,
                    imported = imported("项目空帧率"),
                    style = VideoStyle(),
                    source = source,
                    frameRateFps = null,
                ),
            )
        }
        val model = createModel(store)
        try {
            await(message = "restore legacy null draft") {
                val state = model.uiState.value
                state.ready && state.document != null
            }
            val migrated = model.uiState.value
            assertEquals("缺失帧率且无可恢复历史配置时使用 30 FPS", 30, migrated.frameRateFps)
            assertEquals(30, migrated.effectiveFrameRateFps)
            assertEquals(OutputSpec(1280, 480, 30), migrated.outputSpec)

            await(message = "persist migrated frame rate") {
                runBlocking { newStore().restore() }?.frameRateFps == 30
            }
            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("样例", source)))
            await(message = "same-source reimport") {
                val state = model.uiState.value
                !state.loading && state.document != null && state.projectId == draftId
            }
            val state = model.uiState.value
            assertEquals(30, state.frameRateFps)
            val persisted = checkNotNull(runBlocking { newStore().restore() })
            assertEquals(30, persisted.frameRateFps)
            assertEquals(state.projectId, persisted.id)
            val manifest = JSONObject(File(directory, "active-project/project.json").readText())
            assertTrue("迁移后项目必须显式持久化帧率字段", manifest.has("frameRateFps"))
        } finally {
            model.viewModelScope.cancel()
        }
    }

    @Test
    fun legacyDraftInheritsLegacyGlobalFrameRateOnceAndIsNotOverwrittenLater() = withFixture { newStore, _ ->
        val store = newStore()
        val draftId = UUID.randomUUID().toString()
        runBlocking {
            store.replace(
                ProjectDraft(
                    id = draftId,
                    imported = imported("历史项目"),
                    style = VideoStyle(),
                    source = CommentSource.File("content://legacy-global"),
                    frameRateFps = null,
                ),
            )
        }
        val first = createModel(store, FixturePreferences(legacyFrameRate = 25))
        try {
            await(message = "restore legacy draft with global 25") {
                val state = first.uiState.value
                state.ready && state.document != null
            }
            assertEquals(25, first.uiState.value.frameRateFps)
            await(message = "persist migrated 25") {
                runBlocking { newStore().restore() }?.frameRateFps == 25
            }
        } finally {
            first.viewModelScope.cancel()
        }

        // 后续全局配置变化不得覆盖已完成迁移的项目。
        val second = createModel(newStore(), FixturePreferences(legacyFrameRate = 24))
        try {
            await(message = "rebuild restore migrated draft") {
                val state = second.uiState.value
                state.ready && state.document != null
            }
            assertEquals(25, second.uiState.value.frameRateFps)
            assertEquals(25, second.uiState.value.effectiveFrameRateFps)
            assertEquals(25, checkNotNull(runBlocking { newStore().restore() }).frameRateFps)
        } finally {
            second.viewModelScope.cancel()
        }
    }

    @Test
    fun switchingToAnotherSourceDoesNotInheritOldProjectFrameRate() = withFixture { newStore, _ ->
        val store = newStore()
        val oldSource = CommentSource.File("content://same")
        val draftId = UUID.randomUUID().toString()
        runBlocking {
            store.replace(
                ProjectDraft(
                    id = draftId,
                    imported = imported("项目A"),
                    style = VideoStyle(),
                    source = oldSource,
                    frameRateFps = 60,
                ),
            )
        }
        val model = createModel(store)
        try {
            await(message = "restore draft A") {
                model.uiState.value.ready && model.uiState.value.document != null
            }
            assertEquals(60, model.uiState.value.frameRateFps)

            model.onEvent(EditorUiEvent.ImportRecent(RecentImport("新项目", CommentSource.File("content://other"))))
            await(message = "switch to project B") {
                val state = model.uiState.value
                !state.loading && state.document != null && state.projectId != draftId
            }
            val state = model.uiState.value
            assertEquals("新建项目默认 30 FPS", 30, state.frameRateFps)
            assertEquals(30, state.effectiveFrameRateFps)
            val persisted = checkNotNull(runBlocking { newStore().restore() })
            assertEquals(state.projectId, persisted.id)
            assertNotEquals(draftId, persisted.id)
            assertEquals("新项目草稿持久化默认 30 FPS", 30, persisted.frameRateFps)
        } finally {
            model.viewModelScope.cancel()
        }
    }

    @Test
    fun restoredBusinessInvalidFrameRateMigratesTo30AndPersists() = withFixture { newStore, _ ->
        val store = newStore()
        runBlocking {
            store.replace(
                ProjectDraft(
                    id = UUID.randomUUID().toString(),
                    imported = imported("历史项目"),
                    style = VideoStyle(),
                    source = CommentSource.File("content://legacy"),
                    frameRateFps = 29,
                ),
            )
        }
        val model = createModel(store)
        try {
            await(message = "restore business-invalid frame rate") {
                val state = model.uiState.value
                state.ready && state.document != null && !state.capability.loading &&
                    state.capability.policy != null
            }
            val state = model.uiState.value
            assertEquals("非法帧率迁移为默认 30 FPS", 30, state.frameRateFps)
            assertEquals(ProjectFrameRateStatus.Valid, state.projectFrameRateStatus)
            assertEquals(30, state.effectiveFrameRateFps)
            assertEquals(30, state.outputSpec.fps)
            assertEquals(30, state.capability.spec?.fps)
            assertEquals(30, state.capability.request?.spec?.fps)
            assertNotNull(state.clip)
            assertEquals(30, state.clip?.frameRateFps)

            val persisted = checkNotNull(runBlocking { newStore().restore() })
            assertEquals("迁移结果必须落盘", 30, persisted.frameRateFps)
        } finally {
            model.viewModelScope.cancel()
        }
    }

    @Test
    fun migrationPersistenceFailureKeepsRecoveredValueAndNextRestorePersistsOnce() = withFixture { newStore, _ ->
        val store = newStore()
        val draftId = UUID.randomUUID().toString()
        runBlocking {
            store.replace(
                ProjectDraft(
                    id = draftId,
                    imported = imported("迁移写入失败项目"),
                    style = VideoStyle(),
                    source = CommentSource.File("content://migration-failure"),
                    frameRateFps = null,
                ),
            )
        }
        val failing = object : ProjectDrafts by store {
            override suspend fun updateFrameRate(id: String, frameRateFps: Int?) {
                throw java.io.IOException("simulated migration write failure")
            }
        }
        val first = createModel(failing, FixturePreferences(legacyFrameRate = 25))
        try {
            await(message = "restore draft with failing migration write") {
                val state = first.uiState.value
                state.ready && state.document != null
            }
            val state = first.uiState.value
            assertEquals("内存状态保留已恢复的合法帧率", 25, state.frameRateFps)
            assertEquals(25, state.effectiveFrameRateFps)
            assertEquals("无法保存项目帧率", state.settingsError)
            assertNull("写入失败时磁盘草稿仍未迁移", checkNotNull(runBlocking { newStore().restore() }).frameRateFps)
        } finally {
            first.viewModelScope.cancel()
        }

        val second = createModel(newStore(), FixturePreferences(legacyFrameRate = 25))
        try {
            await(message = "next restore retries migration") {
                val state = second.uiState.value
                state.ready && state.document != null
            }
            assertEquals(25, second.uiState.value.frameRateFps)
            assertNull(second.uiState.value.settingsError)
            await(message = "migration write succeeds on next restore") {
                runBlocking { newStore().restore() }?.frameRateFps == 25
            }
        } finally {
            second.viewModelScope.cancel()
        }
    }

    @Test
    fun restoredValid24And25ProjectsKeepSavedValuesAndCanExport() {
        for (fps in listOf(24, 25)) {
            withFixture { newStore, _ ->
                val store = newStore()
                val draftId = UUID.randomUUID().toString()
                runBlocking {
                    store.replace(
                        ProjectDraft(
                            id = draftId,
                            imported = imported("历史合法项目"),
                            style = VideoStyle(size = VideoFrameSize.Custom(854, 480)),
                            source = CommentSource.File("content://legacy-$fps"),
                            frameRateFps = fps,
                        ),
                    )
                }
                val model = createModel(store, FixturePreferences(legacyFrameRate = 30))
                try {
                    await(message = "restore saved $fps project") {
                        val state = model.uiState.value
                        state.ready && state.document != null && !state.capability.loading &&
                            state.capability.policy != null && !state.preparingTimeline && state.timeline.isNotEmpty()
                    }
                    val state = model.uiState.value
                    assertEquals("合法历史项目帧率不得被改写", fps, state.frameRateFps)
                    assertEquals(fps, state.effectiveFrameRateFps)
                    assertEquals(OutputSpec(854, 480, fps), state.outputSpec)
                    assertEquals(fps, checkNotNull(runBlocking { newStore().restore() }).frameRateFps)
                    assertTrue(state.frameRateAuthorizedForExport)
                    assertTrue(state.canExport)
                } finally {
                    model.viewModelScope.cancel()
                }
            }
        }
    }

    private object FixtureComments : CommentRepository {
        override suspend fun load(source: CommentSource, onProgress: (ImportProgress) -> Unit): ImportedComments {
            val text = "[00:01.250]观众\t你好"
            return ImportedComments("样例", Lrc.parse(text), text)
        }
    }

    private object FixtureRecent : RecentImports {
        override suspend fun list(): List<RecentImport> = emptyList()
        override suspend fun remember(entry: RecentImport, editedAt: Long): List<RecentImport> = emptyList()
        override suspend fun touch(source: CommentSource, editedAt: Long, aspectLabel: String?): List<RecentImport> =
            emptyList()
        override suspend fun rename(source: CommentSource, name: String): List<RecentImport> = emptyList()
        override suspend fun remove(source: CommentSource): List<RecentImport> = emptyList()
    }

    private class FixtureExports : ExportRepository {
        override val state = MutableStateFlow<ExportState>(ExportState.Idle)
        override suspend fun restore() = Unit
        override suspend fun submit(plan: ExportPlan) = Unit
        override fun cancel(id: String) = Unit
    }

    private class FixturePreferences(
        private var legacyFrameRate: Int? = null,
    ) : AppPreferencesRepository {
        override val preferences = MutableStateFlow(AppPreferences())
        fun setLegacyFrameRate(fps: Int?) {
            legacyFrameRate = fps
        }
        override suspend fun saveAppearance(appearance: Appearance) {
            preferences.update { it.copy(appearance = appearance) }
        }
        override suspend fun saveExportFolder(folder: String) {
            preferences.update { it.copy(output = it.output.copy(folder = folder)) }
        }
        override suspend fun loadDefaults() = ProjectDefaults()
        override suspend fun updateDefaults(update: (ProjectDefaults) -> ProjectDefaults) = update(ProjectDefaults())
        override suspend fun legacyFrameRateFps(): Int? = legacyFrameRate
    }

    private object FixtureVideos : VideoAssets {
        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit) = error("unused")
        override suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit) =
            error("unused")
        override suspend fun verify(id: String) = null
        override suspend fun remove(id: String) = Unit
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String) = null
        override suspend fun adopt(file: File, displayName: String, sourceId: String) = error("unused")
    }

    private object FixtureReplayDownloads : ReplayDownloads {
        override val state = MutableStateFlow<ReplayDownloadState>(ReplayDownloadState.Idle)
        override fun downloadable(address: String) = false
        override fun taskId(address: String): String? = null
        override suspend fun resolve(address: String): ReplayMediaSource = error("unused")
        override suspend fun submit(source: ReplayMediaSource) = Unit
        override fun cancel(id: String) = Unit
        override suspend fun discard(id: String) = Unit
        override suspend fun restore() = Unit
    }

    private object FixtureEnvironmentCollector : DeviceEnvironmentCollector {
        private val encoder = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
        override suspend fun collect() = DeviceEnvironmentCollection(
            device = DeviceIdentity("HUAWEI", "NOH-AN00", 31),
            resolution = EnvironmentResolution.Ready(
                DeviceEnvironmentFingerprint(
                    buildFingerprint = "fingerprint",
                    avcEncoders = listOf(encoder),
                    media3Version = "1.11.1",
                    pipelineVersion = 1,
                ),
            ),
        )
    }

    private object FixtureDeclarationQuery : DeclarationCapabilityQuery {
        private val encoder = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
        override suspend fun query(spec: OutputSpec): CapabilityQueryResult =
            CapabilityQueryResult.Supported(listOf(encoder))
    }
}
