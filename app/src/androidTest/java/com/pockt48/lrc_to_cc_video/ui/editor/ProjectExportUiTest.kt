package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.test.espresso.Espresso
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.Delivery
import com.pockt48.lrc_to_cc_video.domain.model.ExportContent
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.ExportScope
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportBatch
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportChoice
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItem
import com.pockt48.lrc_to_cc_video.domain.model.ProjectExportItemStatus
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoMetadata
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.domain.usecase.ProjectExportRules
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class ProjectExportUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val video = VideoAsset(
        id = "video-1",
        fingerprint = "fp-1",
        access = VideoAssetAccess.File("/data/user/0/test/files/video-1.mp4"),
        metadata = VideoMetadata(
            displayName = "海边日落.mp4",
            durationUs = 10_000_000L,
            rotationDegrees = 0,
            displayWidth = 1920,
            displayHeight = 1080,
            frameRate = 30f,
            containerMime = "video/mp4",
            videoMime = "video/avc",
            audioMime = "audio/mp4a-latm",
            hasAudio = true,
            sizeBytes = 123_456L,
            hdr = false,
            seekable = true,
            modifiedMs = 0L,
        ),
    )

    private val timeline = listOf(
        Comment(1_000L, "小满", "今天的天空好温柔"),
        Comment(4_000L, "阿梨", "好想去海边吹吹风"),
        Comment(7_000L, "夏至", "刚好赶上日落啦"),
    )

    private fun state(
        withVideo: Boolean = true,
        withComments: Boolean = true,
        clips: List<ProjectClip> = emptyList(),
        projectExport: ProjectExportBatch? = null,
        projectExportVisible: Boolean = false,
    ): EditorUiState {
        val comments = if (withComments) timeline else emptyList()
        return EditorUiState(
            ready = true,
            projectId = "export-project",
            sourceName = "海边的傍晚",
            timeline = comments,
            document = LrcDocument(comments, emptyList()),
            style = VideoStyle(durationMs = 10_000, size = VideoSize.LANDSCAPE_MEDIUM),
            exportRange = ExportRange(startUs = 1_000_000L, endUs = 8_000_000L),
            offsetInput = "0",
            video = if (withVideo) video else null,
            exportMode = if (withVideo) ExportMode.Composition else ExportMode.PureDanmu,
            frameRateFps = 30,
            clips = clips,
            panel = Panel.Video,
            projectExport = projectExport,
            projectExportVisible = projectExportVisible,
        )
    }

    private fun showWorkspace(
        state: EditorUiState,
        onEvent: (EditorUiEvent) -> Unit = {},
        onExportRequest: (ProjectExportChoice) -> Unit = {},
        narrowLargeFont: Boolean = false,
        currentState: () -> EditorUiState = { state },
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides if (narrowLargeFont) Density(density.density, fontScale = 1.6f) else density,
            ) {
                LrcToCcVideoTheme(darkTheme = true) {
                    val playback = androidx.compose.runtime.remember { EditorPlayback(mutableLongStateOf(0L)) }
                    Box(Modifier.fillMaxSize()) {
                        EditorWorkspaceScreen(
                            state = currentState(),
                            createPreview = { _, _ ->
                                PreviewPainter {
                                    object : PreviewFrame {
                                        override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
                                    }
                                }
                            },
                            playback = playback,
                            onEvent = onEvent,
                            onBack = {},
                            onTemplate = {},
                            onLibrary = {},
                            loadImage = { _, _ -> error("unexpected") },
                            loadVideoThumbnail = { _, _ -> null },
                            outputChoices = WorkspaceOutput(null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM)),
                            onOutputRequest = {},
                            onGenerate = {},
                            onExportRequest = onExportRequest,
                            onFullscreen = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun clipsState(): EditorUiState = state(
        clips = listOf(
            ProjectClip("late", "晚霞", ExportRange(5_000_000L, 8_000_000L), true, video.id, video.fingerprint),
            ProjectClip("skip", "未选", ExportRange(3_000_000L, 4_000_000L), false, video.id, video.fingerprint),
            ProjectClip("early", "开场", ExportRange(0, 2_000_000L), true, video.id, video.fingerprint),
        ),
    ).copy(panel = Panel.Clips)

    @Test
    fun selectedExportOffersSeparateWithoutExportingRangeOrUncheckedClips() {
        val state = clipsState()
        val requests = mutableListOf<ProjectExportChoice>()
        showWorkspace(state, onExportRequest = { requests += it })
        compose.onNodeWithTag("clips-export-selected").assertIsDisplayed()
            .assertTextEquals("导出已选片段（2）").performClick()
        compose.onNodeWithText("每段保存为一个视频，共 2 个").assertIsDisplayed()
        compose.onNodeWithTag("clips-export-separate").performClick()
        compose.onNodeWithTag("export.settings").assertDoesNotExist()
        val request = requests.single()
        assertEquals(ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Separate), request)
        val preview = ProjectExportRules.preview(state.projectExportInput(), request)
        assertEquals(listOf("late", "early"), preview.items.map { it.clipId })
        assertEquals(2, preview.outputCount)
    }

    @Test
    fun managerCanCancelThenMergeSelectedInListOrderAtLargeFont() {
        val state = clipsState().copy(exportMode = ExportMode.PureDanmu)
        val requests = mutableListOf<ProjectExportChoice>()
        showWorkspace(state, onExportRequest = { requests += it }, narrowLargeFont = true)
        compose.onNodeWithTag("clips-manage").performScrollTo().performClick()
        compose.onNodeWithTag("clips-export-selected").assertIsDisplayed().performClick()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithTag("clip-manager").assertIsDisplayed()
        assertTrue(requests.isEmpty())
        compose.onNodeWithTag("clips-export-selected").performClick()
        compose.onNodeWithTag("clips-export-merge").performScrollTo().performClick()
        compose.onNodeWithTag("clip-manager").assertDoesNotExist()
        val request = requests.single()
        assertEquals(ProjectExportChoice(ExportContent.PureDanmu, ExportScope.Selected, Delivery.Concatenate), request)
        val preview = ProjectExportRules.preview(state.projectExportInput(), request)
        assertEquals(listOf("late", "early"), preview.items.map { it.clipId })
        assertEquals(1, preview.outputCount)
        assertEquals(5_000_000L, preview.totalDurationUs)
    }

    @Test
    fun panelCheckBoxesUpdateCountDisableEmptyAndExportOneDirectly() {
        val editor = mutableStateOf(clipsState())
        val requests = mutableListOf<ProjectExportChoice>()
        showWorkspace(
            editor.value,
            currentState = { editor.value },
            onEvent = { event ->
                if (event is EditorUiEvent.SetClipSelected) {
                    val state = editor.value
                    editor.value = state.copy(
                        clips = ProjectClipRules.withSelection(state.clips, event.clipId, event.selected),
                    )
                }
            },
            onExportRequest = { requests += it },
        )
        compose.onNodeWithTag("clip.late.select").performScrollTo().performClick()
        compose.onNodeWithTag("clip.early.select").performScrollTo().performClick()
        compose.onNodeWithTag("clips-export-selected").assertIsDisplayed()
            .assertTextEquals("导出已选片段（0）").assertIsNotEnabled()
        compose.onNodeWithTag("clip.skip.select").performScrollTo().performClick()
        compose.onNodeWithTag("clips-export-selected").assertIsDisplayed()
            .assertTextEquals("导出已选片段（1）").assertIsEnabled().performClick()
        compose.onNodeWithTag("clips-export-merge").assertDoesNotExist()
        assertEquals(ProjectExportChoice(ExportContent.Composition, ExportScope.Selected, Delivery.Separate), requests.single())
    }

    @Test
    fun invalidSelectionBlocksShortcutUntilFixed() {
        val state = clipsState()
        val invalid = state.clips.first().copy(range = ExportRange(0, 15_000_000L))
        showWorkspace(state.copy(clips = listOf(invalid, state.clips.last())))
        compose.onNodeWithTag("clips-export-selected").assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithTag("clips-selected-invalid").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun topExportStartsImmediately() {
        val requests = mutableListOf<ProjectExportChoice>()
        showWorkspace(state(), onExportRequest = { requests.add(it) })
        compose.onNodeWithTag("workspace.export").performClick()
        compose.onNodeWithTag("export.settings").assertDoesNotExist()
        assertEquals(listOf(state().quickExportChoice()), requests)
    }

    @Test
    fun rangeOptionsOpenUnifiedSettingsAndEmitValidatedChoice() {
        var started: ProjectExportChoice? = null
        showWorkspace(state(), onExportRequest = { started = it })

        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("export.range.options").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("export.settings").assertIsDisplayed()
        compose.onNodeWithText("导出内容").assertIsDisplayed()
        compose.onNodeWithText("完整合成").assertIsDisplayed()
        compose.onNodeWithText("纯弹幕").assertIsDisplayed()
        compose.onNodeWithText("原片剪辑").assertIsDisplayed()
        compose.onNodeWithText("导出范围").assertIsDisplayed()
        compose.onNodeWithText("全片").assertIsDisplayed()
        compose.onNodeWithText("指定区间").assertIsDisplayed()
        // 没有片段时不展示无法执行的片段范围。
        compose.onNodeWithText("所选片段").assertDoesNotExist()
        compose.onNodeWithTag("export.summary-count").assertExists()
        compose.onNodeWithTag("export.start").performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()
        // 顶栏默认沿用项目当前有效模式与上次区间（本夹具为非全片区间）。
        assertEquals(ProjectExportChoice(ExportContent.Composition, ExportScope.Range, Delivery.Separate), started)
    }

    @Test
    fun availableContentOptionsFollowProjectCapabilities() {
        showWorkspace(state(withVideo = true, withComments = false))
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("export.range.options").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("完整合成").assertIsDisplayed()
        compose.onNodeWithText("原片剪辑").assertIsDisplayed()
        compose.onNodeWithText("纯弹幕").assertDoesNotExist()
    }

    @Test
    fun danmuOnlyProjectShowsPureDanmuOnlyAndNoDeliveryControls() {
        showWorkspace(state(withVideo = false, withComments = true))
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("export.range.options").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("纯弹幕").assertIsDisplayed()
        compose.onNodeWithText("完整合成").assertDoesNotExist()
        compose.onNodeWithText("原片剪辑").assertDoesNotExist()
        compose.onNodeWithText("交付方式").assertDoesNotExist()
    }

    @Test
    fun selectedInvalidClipBlocksStartAndNamesClipAndReason() {
        var started: ProjectExportChoice? = null
        val clips = listOf(
            ProjectClip("c1", "海边第一束光", ExportRange(1_000_000L, 4_000_000L, true), true, video.id, video.fingerprint),
            ProjectClip("bad", "越界片段", ExportRange(0L, 90_000_000L, true), true, video.id, video.fingerprint),
        )
        showWorkspace(state(clips = clips), onExportRequest = { started = it })
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("export.range.options").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("所选片段").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("export.invalid.bad").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("越界片段", substring = true).assertExists()
        compose.onNodeWithText("超出当前素材可播放范围", substring = true).assertExists()
        compose.onNodeWithTag("export.start").performScrollTo().assertIsNotEnabled()
        assertEquals(null, started)
    }

    @Test
    fun mergeConfirmShowsOrderTotalAndFileNameThenEmitsConcatenate() {
        var started: ProjectExportChoice? = null
        val clips = listOf(
            ProjectClip("c1", "海边的第一束光", ExportRange(5_000_000L, 8_000_000L, true), true, video.id, video.fingerprint),
            ProjectClip("c2", "和大家聊旅行", ExportRange(1_000_000L, 4_000_000L, true), true, video.id, video.fingerprint),
            ProjectClip("c3", "晚风里的合唱", ExportRange(7_000_000L, 9_000_000L, true), true, video.id, video.fingerprint),
        )
        showWorkspace(state(clips = clips), onExportRequest = { started = it })
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("export.range.options").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("所选片段").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("合并为一个").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("export.start").performScrollTo().performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("export.merge").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithTag("export.merge.item.1").fetchSemanticsNodes().isNotEmpty())
        val merged = clips.map { it.title }
        merged.forEachIndexed { index, title ->
            compose.onNodeWithTag("export.merge.item.${index + 1}").assertExists()
            compose.onNodeWithText(title).assertExists()
        }
        compose.onNodeWithText("合并时长", substring = true).assertExists()
        compose.onNodeWithText("海边的傍晚_合并.mp4", substring = true).assertExists()
        compose.onNodeWithText("导出 1 个视频").performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()
        assertTrue(started != null)
        assertEquals(Delivery.Concatenate, started!!.delivery)
        assertEquals(ExportScope.Selected, started!!.scope)
    }

    @Test
    fun batchPartialFailureShowsReasonInViewportAndRetriesOnlyFailedItem() {
        val events = mutableListOf<EditorUiEvent>()
        val batch = ProjectExportBatch(
            batchId = "batch-1",
            projectId = "export-project",
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = listOf(
                ProjectExportItem("c1", "c1", 1, "海边的第一束光", 5_000_000L, 8_000_000L, 3_000_000L, "a.mp4", ProjectExportItemStatus.Succeeded, 100, outputUri = "content://saved/a", filename = "a.mp4"),
                ProjectExportItem("c2", "c2", 2, "和大家聊旅行", 1_000_000L, 4_000_000L, 3_000_000L, "b.mp4", ProjectExportItemStatus.Failed, 0, message = "存储空间不足", retryable = true),
                ProjectExportItem("c3", "c3", 3, "晚风里的合唱", 7_000_000L, 9_000_000L, 2_000_000L, "c.mp4", ProjectExportItemStatus.Succeeded, 100, outputUri = "content://saved/c", filename = "c.mp4"),
            ),
        )
        showWorkspace(state(projectExport = batch, projectExportVisible = true), onEvent = { events += it })
        compose.onNodeWithTag("export.batch.sheet").assertIsDisplayed()
        compose.onNodeWithText("部分失败").assertIsDisplayed()
        compose.onNodeWithTag("export.batch.item-error.c2").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("存储空间不足").assertIsDisplayed()
        compose.onNodeWithTag("export.batch.retry.c2").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(EditorUiEvent.RetryProjectExportItem("c2"), events.last())
        compose.onNodeWithTag("export.batch.retry").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(EditorUiEvent.RetryProjectExportItem(null), events.last())
    }

    @Test
    fun projectExportFailureStaysVisibleAfterSettingsSheetCloses() {
        val state = state().copy(projectExportError = "上次导出结果尚未确认，请先重新核对状态")
        showWorkspace(state)
        compose.onNodeWithTag("workspace.export.error").assertIsDisplayed()
        compose.onNodeWithText("上次导出结果尚未确认，请先重新核对状态").assertIsDisplayed()
    }

    @Test
    fun unknownExportItemsBlockStartAndExplainWhy() {
        var started: ProjectExportChoice? = null
        val batch = ProjectExportBatch(
            batchId = "batch-unknown",
            projectId = "export-project",
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = listOf(
                ProjectExportItem(
                    itemId = "c1", clipId = "c1", index = 1, title = "海边的第一束光",
                    startUs = 1_000_000L, endUs = 4_000_000L, durationUs = 3_000_000L, outputName = "a.mp4",
                    status = ProjectExportItemStatus.Unknown, progress = 100,
                    exportTaskId = "task-1",
                    message = "上次导出结果未知，请重新核对状态",
                ),
            ),
        )
        showWorkspace(state(projectExport = batch, projectExportVisible = false), onExportRequest = { started = it })
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("export.range.options").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("export.unknown-block").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("上次导出结果未知", substring = true).assertExists()
        compose.onNodeWithTag("export.start").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("export.start").performClick()
        compose.waitForIdle()
        assertEquals(null, started)
    }

    @Test
    fun runningBatchSheetBlocksScrimDismissAndRequiresCancelConfirmationOnce() {
        val events = mutableListOf<EditorUiEvent>()
        val batch = ProjectExportBatch(
            batchId = "batch-running",
            projectId = "export-project",
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = listOf(
                ProjectExportItem(
                    "c1", "c1", 1, "第一段", 0L, 1_000_000L, 1_000_000L, "a.mp4",
                    ProjectExportItemStatus.Succeeded, 100,
                    outputUri = "content://saved/a", filename = "a.mp4",
                ),
                ProjectExportItem(
                    "c2", "c2", 2, "正在导出的第二段", 1_000_000L, 2_000_000L, 1_000_000L, "b.mp4",
                    ProjectExportItemStatus.Running, 35,
                    stage = com.pockt48.lrc_to_cc_video.domain.model.ExportStage.Encoding,
                ),
                ProjectExportItem(
                    "c3", "c3", 3, "等待中的第三段", 2_000_000L, 3_000_000L, 1_000_000L, "c.mp4",
                    ProjectExportItemStatus.Pending, 0,
                ),
            ),
        )
        showWorkspace(state(projectExport = batch, projectExportVisible = true), onEvent = { events += it })
        compose.onNodeWithTag("export.batch.sheet").assertIsDisplayed()
        compose.onNodeWithText("导出时请保持幕刻在前台，切换应用或锁屏会中断导出。").assertExists()
        compose.onNodeWithText("正在导出第 2 / 3 个 · 正在导出的第二段").assertExists()
        compose.onNodeWithTag("export.batch.spec").assertExists()
        // 运行中不能通过关闭按钮、返回按钮或遮罩收起面板，也不能穿透点击编辑器。
        compose.onNodeWithTag("export.batch.dismiss").assertDoesNotExist()
        compose.onNodeWithTag("export.batch.back").assertDoesNotExist()
        compose.onNodeWithTag("export.batch.scrim").performTouchInput { click(Offset(8f, 8f)) }
        compose.waitForIdle()
        assertTrue(events.isEmpty())
        // 系统返回键只打开取消确认，不收起面板。
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithTag("export.batch.cancel.dialog").assertExists()
        compose.onNodeWithTag("export.batch.cancel.continue").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("export.batch.sheet").assertIsDisplayed()
        assertTrue(events.isEmpty())
        // 取消必须二次确认，保留继续导出选项，确认后只发送一次取消。
        compose.onNodeWithTag("export.batch.cancel").performScrollTo().performClick()
        compose.onNodeWithTag("export.batch.cancel.dialog").assertExists()
        compose.onNodeWithText("已保存的片段会保留", substring = true).assertExists()
        assertTrue(events.none { it == EditorUiEvent.CancelProjectExport })
        compose.onNodeWithTag("export.batch.cancel.continue").performClick()
        assertTrue(events.none { it == EditorUiEvent.CancelProjectExport })
        compose.onNodeWithTag("export.batch.cancel").performScrollTo().performClick()
        compose.onNodeWithTag("export.batch.cancel.confirm").performClick()
        assertEquals(EditorUiEvent.CancelProjectExport, events.last())
        compose.onNodeWithTag("export.batch.cancel").performScrollTo().assertIsNotEnabled()
        assertEquals(1, events.count { it == EditorUiEvent.CancelProjectExport })
        // 已保存项仍保留查看入口，不被取消删除。
        compose.onNodeWithTag("export.batch.open.c1").performScrollTo().assertIsNotEnabled()
        // 运行中顶部返回、输出规格、导出与底部面板切换均被锁定，禁止切回编辑器。
        compose.onNodeWithTag("workspace.export").assertIsNotEnabled()
        compose.onNodeWithTag("workspace.panel.video").assertIsNotEnabled()
    }

    @Test
    fun stoppedBatchAfterCancelKeepsSucceededItemOpenEnabledAndShowsCancelledItems() {
        val batch = ProjectExportBatch(
            batchId = "batch-cancelled",
            projectId = "export-project",
            content = ExportContent.Composition,
            delivery = Delivery.Separate,
            items = listOf(
                ProjectExportItem(
                    "c1", "c1", 1, "已保存的第一段", 0L, 1_000_000L, 1_000_000L, "a.mp4",
                    ProjectExportItemStatus.Succeeded, 100,
                    outputUri = "content://saved/a", filename = "a.mp4",
                ),
                ProjectExportItem(
                    "c2", "c2", 2, "取消的当前段", 1_000_000L, 2_000_000L, 1_000_000L, "b.mp4",
                    ProjectExportItemStatus.Cancelled, 0,
                ),
                ProjectExportItem(
                    "c3", "c3", 3, "取消的剩余段", 2_000_000L, 3_000_000L, 1_000_000L, "c.mp4",
                    ProjectExportItemStatus.Cancelled, 0,
                ),
            ),
        )
        showWorkspace(state(projectExport = batch, projectExportVisible = true))
        compose.onNodeWithTag("export.batch.sheet").assertIsDisplayed()
        // 停止后不再显示运行中取消按钮，已成功片段保留真实打开入口且可用。
        compose.onNodeWithTag("export.batch.cancel").assertDoesNotExist()
        compose.onNodeWithTag("export.batch.open.c1").performScrollTo().assertIsEnabled()
        assertEquals(1, compose.onAllNodesWithTag("export.batch.item.c2").fetchSemanticsNodes().size)
        assertEquals(2, compose.onAllNodesWithText("已取消，不会保存残缺产物。").fetchSemanticsNodes().size)
    }

    @Test
    fun outputSpecAdjustReusesExistingOverlayWithoutDuplicateControls() {
        showWorkspace(state())
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("export.range.options").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("export.adjust-spec").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("output-spec-overlay").assertIsDisplayed()
        assertEquals(1, compose.onAllNodesWithTag("output-resolution-slider").fetchSemanticsNodes().size)
        // 原有输出规格浮层与统一设置面板共享同一套控件，不重复出现第二套分辨率/帧率选择。
        compose.onNodeWithTag("export.settings").assertIsDisplayed()
    }

    @Test
    fun narrowLargeFontSheetAndStartActionRemainReachable() {
        val clips = listOf(
            ProjectClip("c1", "海边的第一束光", ExportRange(5_000_000L, 8_000_000L, true), true, video.id, video.fingerprint),
            ProjectClip("c2", "晚风里的合唱", ExportRange(7_000_000L, 9_000_000L, true), true, video.id, video.fingerprint),
        )
        showWorkspace(state(clips = clips), narrowLargeFont = true)
        compose.onNodeWithTag("editor-output-spec").performClick()
        compose.onNodeWithTag("export.range.options").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("export.settings").assertIsDisplayed()
        compose.onNodeWithTag("export.start").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("export.close").performScrollTo().assertIsDisplayed()
    }
}
