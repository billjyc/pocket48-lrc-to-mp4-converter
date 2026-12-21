package com.pockt48.lrc_to_cc_video.ui.editor

import android.content.ContextWrapper
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.data.capability.BuiltinVerifiedRegistrySource
import com.pockt48.lrc_to_cc_video.data.image.BackgroundImageFiles
import com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftStore
import com.pockt48.lrc_to_cc_video.domain.cache.CapabilityQueryCoordinator
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryDeclarationCache
import com.pockt48.lrc_to_cc_video.domain.cache.InMemoryVerificationCache
import com.pockt48.lrc_to_cc_video.domain.cache.RequestGenerationTracker
import com.pockt48.lrc_to_cc_video.domain.model.AppPreferences
import com.pockt48.lrc_to_cc_video.domain.model.Appearance
import com.pockt48.lrc_to_cc_video.domain.model.CapabilityQueryResult
import com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentCollection
import com.pockt48.lrc_to_cc_video.domain.model.DeviceEnvironmentFingerprint
import com.pockt48.lrc_to_cc_video.domain.model.DeviceIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EncoderIdentity
import com.pockt48.lrc_to_cc_video.domain.model.EnvironmentResolution
import com.pockt48.lrc_to_cc_video.domain.model.ExportPlan
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportState
import com.pockt48.lrc_to_cc_video.domain.model.LocateResolution
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.OutputSpec
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules
import com.pockt48.lrc_to_cc_video.domain.model.ProjectDefaults
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadState
import com.pockt48.lrc_to_cc_video.domain.model.ReplayMediaSource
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
import com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * UE-06 端到端验证：真实 ProjectDraftStore + 真实 EditorViewModel。
 * 覆盖 UE-05 实际 AI 面板结果（resolveAiHighlightClip）→ 加入片段 → 编辑 → 排序 →
 * 选择 → 预览锚点恢复 → 保存 → 重新打开项目恢复完整状态与导出契约。
 */
@RunWith(AndroidJUnit4::class)
class Ue06EndToEndFlowTest {

    private val asset = AiTestStates.asset
    private val raw = "[00:01.000]观众\t你好"

    private fun withFixture(block: (newStore: () -> ProjectDraftStore, directory: File) -> Unit) {
        val target = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(target.cacheDir, "ue06-e2e-${UUID.randomUUID()}")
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

    private fun createModel(store: ProjectDrafts): EditorViewModel {
        val coordinator = CapabilityQueryCoordinator(
            declarationCache = InMemoryDeclarationCache(),
            verificationCache = InMemoryVerificationCache(),
            registryVersionSource = BuiltinVerifiedRegistrySource.builtIn(),
            tracker = RequestGenerationTracker(),
        )
        val planner = com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportPlanner(PrepareExportUseCase())
        val exports = Ue06Exports()
        val projectExports = com.pockt48.lrc_to_cc_video.data.export.ProjectExportCoordinator(
            exports, Ue06Videos(asset), planner,
            com.pockt48.lrc_to_cc_video.data.export.InMemoryProjectExportQueueStore(),
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob()),
        )
        return EditorViewModel(
            comments = Ue06Comments,
            exports = exports,
            prepareExport = PrepareExportUseCase(),
            cpuDispatcher = Dispatchers.Default,
            recent = Ue06Recent,
            preferences = Ue06Preferences(),
            drafts = store,
            videos = Ue06Videos(asset),
            replayDownloads = Ue06ReplayDownloads,
            environmentCollector = Ue06EnvironmentCollector,
            declarationQuery = Ue06DeclarationQuery,
            capabilityCoordinator = coordinator,
            projectExportPlanner = planner,
            projectExports = projectExports,
        )
    }

    private fun await(timeoutMs: Long = 8_000L, message: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(20)
        }
        throw AssertionError("Timed out waiting for $message")
    }

    @Test
    fun aiHighlightAddEditReorderPreviewSaveAndReopenKeepsExactContract() = withFixture { newStore, _ ->
        val projectId = UUID.randomUUID().toString()
        val initialStore = newStore()
        runBlocking {
            initialStore.replace(
                ProjectDraft(
                    id = projectId,
                    imported = ImportedComments(
                        name = "UE-06 端到端项目",
                        document = LrcDocument(listOf(Comment(1_000, "观众", "你好")), emptyList()),
                        sourceText = raw,
                    ),
                    style = VideoStyle(),
                    source = CommentSource.File("content://ue06-e2e"),
                    videoSourceId = asset.id,
                    frameRateFps = 30,
                ),
            )
        }

        val first = createModel(initialStore)
        val addedAiClipId: String
        val editedAiClip: ProjectClip
        val manualClip: ProjectClip
        try {
            await(message = "restore project and video") {
                val value = first.uiState.value
                value.ready && value.projectId == projectId && value.video?.available == true
            }

            // 1) 使用 UE-05 实际 AI 面板结果解析可加入的高光（不发起任何真实网络或付费请求）。
            val aiState = AiTestStates.resultsState().let { ai ->
                ai.copy(
                    projectId = projectId,
                    projectScope = ai.activeScope,
                    source = ai.source.copy(asset = asset),
                )
            }
            val resolved = first.uiState.value.resolveAiHighlightClip(aiState, "h1")
            assertTrue("AI 高光应可加入当前项目片段", resolved is AiClipImportResolution.Ready)
            val ready = resolved as AiClipImportResolution.Ready
            assertEquals("片段 1", ready.defaultTitle)
            assertEquals(projectId, ready.import.projectId)

            // 跨项目/跨素材的 AI 结果不得进入当前项目片段。
            val otherProject = first.uiState.value.resolveAiHighlightClip(
                aiState.copy(projectId = "other-project"),
                "h1",
            )
            assertTrue(otherProject is AiClipImportResolution.Invalid)
            val otherAsset = first.uiState.value.resolveAiHighlightClip(
                aiState.copy(source = aiState.source.copy(asset = asset.copy(id = "asset-other"))),
                "h1",
            )
            assertTrue(otherAsset is AiClipImportResolution.Invalid)

            // 2) 加入片段。
            first.onEvent(EditorUiEvent.AddAiClip(ready.import, requestId = "e2e-add-ai"))
            await(message = "AI clip added") {
                first.uiState.value.clips.size == 1 && first.uiState.value.clipOperationResult?.success == true
            }
            val added = first.uiState.value.clips.single()
            addedAiClipId = added.id
            assertEquals("片段 1", added.title)
            assertEquals(ClipOrigin.AiHighlight, added.origin)
            assertEquals(11_000_000L, added.range.startUs)
            assertEquals(41_000_000L, added.range.endUs)
            assertEquals(ExportRange(11_000_000L, 41_000_000L, keepContext = true), added.originalRange)
            assertEquals(2L, added.sourceResultVersion)
            assertEquals(asset.id, added.assetId)
            assertEquals(asset.fingerprint, added.fingerprint)
            assertTrue(added.recommendationRef!!.startsWith("ai:"))

            // 3) 编辑 AI 片段：当前区间与标题可改，原始推荐区间与来源引用不变。
            first.onEvent(
                EditorUiEvent.SaveClip(
                    ProjectClipRules.editedClip(added, "改名高光", ExportRange(12_500_000L, 40_500_000L, keepContext = true)),
                    requestId = "e2e-edit-ai",
                ),
            )
            await(message = "AI clip edited") {
                first.uiState.value.clipOperationResult?.requestId == "e2e-edit-ai" &&
                    first.uiState.value.clipOperationResult?.success == true
            }
            editedAiClip = first.uiState.value.clips.single()
            assertEquals("改名高光", editedAiClip.title)
            assertEquals(12_500_000L, editedAiClip.range.startUs)
            assertEquals(40_500_000L, editedAiClip.range.endUs)
            assertEquals(added.originalRange, editedAiClip.originalRange)
            assertEquals(added.recommendationRef, editedAiClip.recommendationRef)
            assertEquals(ClipOrigin.AiHighlight, editedAiClip.origin)

            // 4) 手动新建片段，并与 AI 片段共同形成用户排列顺序。
            first.onEvent(
                EditorUiEvent.SaveClip(
                    ProjectClip("", "手动补录", ExportRange(60_000_000L, 70_000_000L)),
                    requestId = "e2e-add-manual",
                ),
            )
            await(message = "manual clip added") {
                first.uiState.value.clips.size == 2 && first.uiState.value.clipOperationResult?.success == true
            }
            manualClip = first.uiState.value.clips.last()
            assertEquals("手动补录", manualClip.title)
            assertEquals(ClipOrigin.Manual, manualClip.origin)
            assertEquals(asset.id, manualClip.assetId)
            assertEquals(asset.fingerprint, manualClip.fingerprint)

            // 5) 排序：把手动片段移到 AI 片段之前；选择状态按稳定 ID 保留。
            first.onEvent(EditorUiEvent.MoveClip(manualClip.id, addedAiClipId, placeAfter = false))
            await(message = "clips reordered") {
                first.uiState.value.clips.map { it.id } == listOf(manualClip.id, addedAiClipId)
            }
            first.onEvent(EditorUiEvent.SetClipSelected(addedAiClipId, false))
            await(message = "AI clip deselected") {
                first.uiState.value.clips.first { it.id == addedAiClipId }.selected.not()
            }

            // 6) 预览：点击片段定位到精确起点，播放到终点自动停止，退出恢复首次锚点。
            val stateBeforePreview = first.uiState.value
            val locate = stateBeforePreview.resolveClipLocate(editedAiClip)
            assertTrue("有效片段应可定位", locate is LocateResolution.Valid)
            val valid = locate as LocateResolution.Valid
            val playback = EditorPlayback(mutableLongStateOf(5_000_000L))
            playback.previewLocate(valid.target, valid.clip, play = true)
            assertTrue(playback.previewActive)
            assertEquals(12_500_000L, playback.timeUs())
            assertEquals(40_500_000L, playback.clip?.endUs ?: 0L)
            assertEquals(5_000_000L, playback.savedPositionUs())
            playback.advance(45_000_000L, stateBeforePreview.playbackDurationUs)
            assertEquals(40_500_000L, playback.timeUs())
            assertFalse("到达片段终点后应停止播放", playback.playing)
            playback.exitPreview()
            assertFalse(playback.previewActive)
            assertEquals(5_000_000L, playback.timeUs())

            // 保存播放锚点位置（只写位置，不推进实质修改 revision）。
            first.savePreviewPosition(projectId, playback.savedPositionUs())
        } finally {
            first.viewModelScope.cancel()
        }

        // 7) 重新打开项目：新 Store + 新 ViewModel 恢复片段内容、顺序、选择与 AI 元数据。
        val reopenedStore = newStore()
        val reopened = createModel(reopenedStore)
        try {
            await(message = "reopen project with clips") {
                val value = reopened.uiState.value
                value.ready && value.projectId == projectId && value.video?.available == true &&
                    value.clips.size == 2
            }
            val state = reopened.uiState.value
            assertEquals(listOf(manualClip.id, addedAiClipId), state.clips.map { it.id })
            assertEquals(listOf("手动补录", "改名高光"), state.clips.map { it.title })
            assertEquals(listOf(true, false), state.clips.map { it.selected })
            assertEquals(60_000_000L, state.clips[0].range.startUs)
            assertEquals(70_000_000L, state.clips[0].range.endUs)
            assertEquals(12_500_000L, state.clips[1].range.startUs)
            assertEquals(40_500_000L, state.clips[1].range.endUs)
            assertEquals(ClipOrigin.Manual, state.clips[0].origin)
            assertEquals(ClipOrigin.AiHighlight, state.clips[1].origin)
            assertEquals(ExportRange(11_000_000L, 41_000_000L, keepContext = true), state.clips[1].originalRange)
            assertEquals(2L, state.clips[1].sourceResultVersion)
            assertEquals(addedAiClipId, state.clips[1].id)

            // 导出契约：按用户顺序返回选中片段，并给出精确时长与无效原因。
            val contract = state.clipExportContract()
            assertEquals(projectId, contract.projectId)
            assertEquals(listOf(manualClip.id, addedAiClipId), contract.orderedClips.map { it.id })
            assertEquals(listOf(manualClip.id), contract.orderedSelected.map { it.clip.id })
            assertEquals(1, contract.selectedCount)
            assertEquals(10_000_000L, contract.totalSelectedDurationUs)
            assertTrue(contract.invalidClips.isEmpty())
            assertFalse(contract.hasInvalidSelected)

            // 重新打开后仍可基于契约定位 AI 片段。
            val restoredAi = state.clips.first { it.id == addedAiClipId }
            val locate = state.resolveClipLocate(restoredAi)
            assertTrue(locate is LocateResolution.Valid)
        } finally {
            reopened.viewModelScope.cancel()
        }
    }

    private object Ue06Comments : CommentRepository {
        override suspend fun load(source: CommentSource, onProgress: (ImportProgress) -> Unit): ImportedComments =
            ImportedComments(
                name = "UE-06 端到端项目",
                document = LrcDocument(listOf(Comment(1_000, "观众", "你好")), emptyList()),
                sourceText = "[00:01.000]观众\t你好",
            )
    }

    private class Ue06Exports : ExportRepository {
        override val state = MutableStateFlow<ExportState>(ExportState.Idle)
        override suspend fun restore() = Unit
        override suspend fun submit(plan: ExportPlan) = Unit
        override fun cancel(id: String) = Unit
    }

    private object Ue06Recent : RecentImports {
        override suspend fun list(): List<RecentImport> = emptyList()
        override suspend fun remember(entry: RecentImport, editedAt: Long): List<RecentImport> = emptyList()
        override suspend fun touch(source: CommentSource, editedAt: Long, aspectLabel: String?): List<RecentImport> =
            emptyList()
        override suspend fun rename(source: CommentSource, name: String): List<RecentImport> = emptyList()
        override suspend fun remove(source: CommentSource): List<RecentImport> = emptyList()
    }

    private class Ue06Preferences : AppPreferencesRepository {
        override val preferences = MutableStateFlow(AppPreferences())
        override suspend fun saveAppearance(appearance: Appearance) {
            preferences.update { it.copy(appearance = appearance) }
        }
        override suspend fun saveExportFolder(folder: String) {
            preferences.update { it.copy(output = it.output.copy(folder = folder)) }
        }
        override suspend fun loadDefaults() = ProjectDefaults()
        override suspend fun updateDefaults(update: (ProjectDefaults) -> ProjectDefaults) = update(ProjectDefaults())
        override suspend fun legacyFrameRateFps(): Int? = null
    }

    private class Ue06Videos(private val asset: com.pockt48.lrc_to_cc_video.domain.model.VideoAsset) : VideoAssets {
        override suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit) = error("unused")
        override suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit) =
            error("unused")
        override suspend fun verify(id: String) = asset.takeIf { it.id == id }
        override suspend fun remove(id: String) = Unit
        override suspend fun thumbnail(id: String, maxSidePx: Int): ByteArray? = null
        override suspend fun lease(id: String) = null
        override suspend fun adopt(file: File, displayName: String, sourceId: String) = error("unused")
    }

    private object Ue06ReplayDownloads : ReplayDownloads {
        override val state = MutableStateFlow<ReplayDownloadState>(ReplayDownloadState.Idle)
        override fun downloadable(address: String) = false
        override fun taskId(address: String): String? = null
        override suspend fun resolve(address: String): ReplayMediaSource = error("unused")
        override suspend fun submit(source: ReplayMediaSource) = Unit
        override fun cancel(id: String) = Unit
        override suspend fun discard(id: String) = Unit
        override suspend fun restore() = Unit
    }

    private object Ue06EnvironmentCollector : DeviceEnvironmentCollector {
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

    private object Ue06DeclarationQuery : DeclarationCapabilityQuery {
        private val encoder = EncoderIdentity("OMX.hisi.video.encoder.avc", hardwareAccelerated = true)
        override suspend fun query(spec: OutputSpec): CapabilityQueryResult =
            CapabilityQueryResult.Supported(listOf(encoder))
    }
}
