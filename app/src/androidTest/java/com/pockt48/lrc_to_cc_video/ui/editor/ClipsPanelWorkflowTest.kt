package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockt48.lrc_to_cc_video.R
import com.pockt48.lrc_to_cc_video.domain.model.ClipOrigin
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportClip
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.ExportRange
import com.pockt48.lrc_to_cc_video.domain.model.LocateKind
import com.pockt48.lrc_to_cc_video.domain.model.LocateTarget
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClip
import com.pockt48.lrc_to_cc_video.domain.model.ProjectClipRules
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.ai.AiResultTab
import com.pockt48.lrc_to_cc_video.ui.ai.AiResultsScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClipsPanelWorkflowTest {
    @get:Rule
    val compose = createComposeRule()

    private val video = AiTestStates.asset
    private var nextSaveFailure: String? = null

    private fun preview(): (List<Comment>, VideoStyle) -> PreviewPainter = { _, _ ->
        PreviewPainter {
            object : PreviewFrame {
                override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
            }
        }
    }

    private fun state(
        panel: Panel = Panel.Clips,
        clips: List<ProjectClip> = emptyList(),
        video: VideoAsset? = null,
        projectId: String = "project-a",
        durationMs: Int = 60_000,
        activeClipId: String? = null,
    ): EditorUiState {
        val timeline = listOf(Comment(1_000, "小满", "今天的天空好温柔"))
        return EditorUiState(
            ready = true,
            projectId = projectId,
            sourceName = "海边的傍晚",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(durationMs = durationMs, size = VideoSize.LANDSCAPE_MEDIUM),
            exportMode = ExportMode.Composition,
            video = video,
            panel = panel,
            clips = clips,
            activeClipId = activeClipId,
        )
    }

    private fun nextClipId(clips: List<ProjectClip>): String {
        var index = clips.size + 1
        while (clips.any { it.id == "clip-$index" }) index++
        return "clip-$index"
    }

    private fun handleEvent(
        editor: MutableState<EditorUiState>,
        playback: EditorPlayback,
        event: EditorUiEvent,
    ) {
        val current = editor.value
        val projectId = current.projectId ?: "project-a"
        when (event) {
            is EditorUiEvent.PickPanel -> editor.value = current.copy(panel = event.panel)
            is EditorUiEvent.ConsumeClipTarget -> if (event.request == current.clipRangeRequest) {
                editor.value = current.copy(clipRangeRequest = 0L)
            }
            is EditorUiEvent.SaveClip -> {
                val failure = nextSaveFailure
                if (failure != null) {
                    nextSaveFailure = null
                    editor.value = current.copy(
                        pendingClipSaveRequestId = null,
                        clipOperationResult = ClipOperationResult(
                            projectId, event.requestId, event.clip.id.takeIf { it.isNotBlank() },
                            success = false, message = failure,
                        ),
                        clipFeedback = ClipFeedback(projectId, error = failure),
                    )
                    return
                }
                val existing = current.clips.firstOrNull { it.id == event.clip.id }
                val id = existing?.id ?: nextClipId(current.clips)
                val title = event.clip.title.trim().ifBlank {
                    existing?.title ?: ProjectClipRules.nextDefaultTitle(current.clips)
                }
                val clip = if (existing != null) {
                    ProjectClipRules.editedClip(existing, title, event.clip.range)
                } else {
                    ProjectClipRules.manualClip(
                        id = id,
                        title = title,
                        range = event.clip.range,
                        assetId = current.video?.takeIf { it.available }?.id,
                        fingerprint = current.video?.takeIf { it.available }?.fingerprint,
                    )
                }
                val updated = if (existing != null) {
                    current.clips.map { if (it.id == id) clip else it }
                } else current.clips + clip
                editor.value = current.copy(
                    clips = updated,
                    activeClipId = id,
                    revision = current.revision + 1,
                    pendingClipSaveRequestId = null,
                    clipOperationResult = ClipOperationResult(projectId, event.requestId, id, true, "已保存片段"),
                    clipFeedback = ClipFeedback(projectId, notice = "已保存片段「$title」"),
                )
            }
            is EditorUiEvent.AckClipOperation -> {
                if (current.clipOperationResult?.requestId == event.requestId) {
                    editor.value = current.copy(clipOperationResult = null)
                }
            }
            EditorUiEvent.ClearClipFeedback -> editor.value = current.copy(clipFeedback = null, clipOperationResult = null)
            is EditorUiEvent.MoveClip -> {
                val moved = ProjectClipRules.moveClip(current.clips, event.clipId, event.anchorClipId, event.placeAfter)
                editor.value = current.copy(clips = moved, revision = current.revision + 1)
            }
            is EditorUiEvent.RemoveClip -> {
                val index = current.clips.indexOfFirst { it.id == event.clipId }
                if (index >= 0) {
                    val removed = current.clips[index]
                    editor.value = current.copy(
                        clips = current.clips.filterNot { it.id == event.clipId },
                        activeClipId = if (current.activeClipId == event.clipId) null else current.activeClipId,
                        revision = current.revision + 1,
                        clipUndo = ClipUndo(projectId, removed, index),
                    )
                }
            }
            EditorUiEvent.UndoRemoveClip -> {
                val undo = current.clipUndo
                if (undo != null && undo.projectId == projectId && current.clips.none { it.id == undo.clip.id }) {
                    val target = undo.index.coerceIn(0, current.clips.size)
                    val restored = current.clips.toMutableList().apply { add(target, undo.clip) }
                    editor.value = current.copy(clips = restored, clipUndo = null, revision = current.revision + 1)
                }
            }
            is EditorUiEvent.SetClipSelected -> editor.value = current.copy(
                clips = ProjectClipRules.withSelection(current.clips, event.clipId, event.selected),
                revision = current.revision + 1,
            )
            EditorUiEvent.SelectAllClips -> editor.value = current.copy(
                clips = ProjectClipRules.selectAll(current.clips),
                revision = current.revision + 1,
            )
            EditorUiEvent.ClearClipSelection -> editor.value = current.copy(
                clips = ProjectClipRules.clearSelection(current.clips),
                revision = current.revision + 1,
            )
            is EditorUiEvent.RestoreRecommendation -> {
                val target = current.clips.firstOrNull { it.id == event.clipId }
                val restored = target?.let {
                    ProjectClipRules.restoredRecommendation(it, current.playbackDurationUs, current.effectiveFrameRateFps)
                }
                if (target != null && restored != null) {
                    editor.value = current.copy(
                        clips = current.clips.map { if (it.id == event.clipId) restored else it },
                        activeClipId = event.clipId,
                        revision = current.revision + 1,
                    )
                }
            }
            is EditorUiEvent.AddAiClip -> {
                val existing = current.clips.firstOrNull { it.recommendationRef == event.import.recommendationRef }
                if (existing != null) {
                    editor.value = current.copy(
                        clipFeedback = ClipFeedback(projectId, notice = "该 AI 推荐已在片段列表中"),
                    )
                } else {
                    val id = nextClipId(current.clips)
                    val title = ProjectClipRules.nextDefaultTitle(current.clips)
                    val clip = ProjectClipRules.aiClip(id, title, event.import)
                    editor.value = current.copy(
                        clips = current.clips + clip,
                        activeClipId = id,
                        revision = current.revision + 1,
                        clipOperationResult = ClipOperationResult(projectId, event.requestId, id, true, "已加入片段"),
                        clipFeedback = ClipFeedback(projectId, notice = "已加入片段「$title」"),
                    )
                }
            }
            else -> Unit
        }
    }

    private fun showWorkspace(
        editor: State<EditorUiState>,
        playback: EditorPlayback,
        aiState: AiWorkspaceUiState? = null,
        compact: Boolean = false,
        fontScale: Float = 1f,
        editorState: MutableState<EditorUiState>? = null,
    ) {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                val content: @androidx.compose.runtime.Composable () -> Unit = {
                    val showResults = remember { mutableStateOf(false) }
                    if (aiState != null && showResults.value && editorState != null) {
                        AiResultsScreen(
                            aiState, onEvent = {},
                            onAddHighlight = rememberAiClipImporter(
                                editor.value, aiState, { aiState }, { handleEvent(editorState, playback, it) },
                            ) {
                                showResults.value = false
                                handleEvent(editorState, playback, EditorUiEvent.PickPanel(Panel.Clips))
                            },
                        )
                    } else EditorWorkspaceScreen(
                        state = editor.value,
                        createPreview = preview(),
                        playback = playback,
                        onEvent = { event ->
                            if (editorState != null) handleEvent(editorState, playback, event)
                        },
                        onBack = {},
                        onTemplate = {},
                        onLibrary = {},
                        loadImage = { _, _ -> error("unexpected") },
                        loadVideoThumbnail = { _, _ -> null },
                        outputChoices = WorkspaceOutput(
                            null, VideoSize.LANDSCAPE_MEDIUM, emptyList(), setOf(VideoSize.LANDSCAPE_MEDIUM),
                        ),
                        onOutputRequest = {},
                        onGenerate = {},
                        onFullscreen = {},
                        aiState = aiState,
                        onOpenAiWorkspace = { showResults.value = true },
                        onAiEvent = {},
                    )
                }
                if (compact) {
                    val density = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                        Box(Modifier.requiredWidth(360.dp).fillMaxHeight()) { content() }
                    }
                } else {
                    content()
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun emptyStateCreatesFirstClipAtPlayheadWithExactRangeAndStableIdentity() {
        val editor = mutableStateOf(state())
        val playback = EditorPlayback(mutableLongStateOf(1_234_567L))
        showWorkspace(editor, playback, editorState = editor)
        compose.onNodeWithTag("clips-empty").assertIsDisplayed()
        compose.onNodeWithText("还没有片段").assertIsDisplayed()
        compose.onNodeWithTag("clips-new").performScrollTo().assertIsEnabled().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-dialog").assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-title").assertTextContains("片段 1")
        compose.onNodeWithTag("clip-edit-start").assertTextContains("00:00:01.234")
        compose.onNodeWithTag("clip-edit-end").assertTextContains("00:00:11.234")
        compose.onNodeWithTag("clip-edit-save").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-dialog").assertDoesNotExist()
        val clip = editor.value.clips.single()
        assertEquals("clip-1", clip.id)
        assertEquals("片段 1", clip.title)
        assertEquals(1_234_567L, clip.range.startUs)
        assertEquals(11_234_567L, clip.range.endUs)
        assertTrue(clip.selected)
        assertEquals(ClipOrigin.Manual, clip.origin)
        assertEquals(1L, editor.value.revision)
        compose.onNodeWithTag("clip.clip-1.row").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("clip.clip-1.source").assertTextContains("手动")
        compose.onNodeWithTag("clips-total-duration").performScrollTo().assertTextContains("00:00:10.000", substring = true)
    }

    @Test
    fun consecutiveManualCreationKeepsStableOrderTitlesAndRanges() {
        val editor = mutableStateOf(state())
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback, editorState = editor)
        compose.onNodeWithTag("clips-new").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-title").assertTextContains("片段 1")
        compose.onNodeWithTag("clip-edit-save").performClick()
        compose.waitForIdle()

        compose.runOnIdle { playback.seek(12_000_000L) }
        compose.onNodeWithTag("clips-new").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-title").assertTextContains("片段 2")
        compose.onNodeWithTag("clip-edit-start").assertTextContains("00:00:12.000")
        compose.onNodeWithTag("clip-edit-end").assertTextContains("00:00:22.000")
        compose.onNodeWithTag("clip-edit-save").performClick()
        compose.waitForIdle()

        val clips = editor.value.clips
        assertEquals(2, clips.size)
        assertEquals(listOf("clip-1", "clip-2"), clips.map { it.id })
        assertEquals(listOf("片段 1", "片段 2"), clips.map { it.title })
        assertEquals(0L, clips[0].range.startUs)
        assertEquals(10_000_000L, clips[0].range.endUs)
        assertEquals(12_000_000L, clips[1].range.startUs)
        assertEquals(22_000_000L, clips[1].range.endUs)
        compose.onNodeWithTag("clip.clip-2.row").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("clips-total-duration").performScrollTo().assertTextContains("00:00:20.000", substring = true)
    }

    @Test
    fun mixedManualAndAiClipsShowSourceRestoreOriginalAndInvalidBadge() {
        val aiOriginal = ExportRange(1_000_000L, 4_000_000L, keepContext = true)
        val aiClip = ProjectClip(
            id = "ai-1",
            title = "片段 1",
            range = ExportRange(1_500_000L, 3_500_000L, keepContext = true),
            selected = true,
            assetId = null,
            fingerprint = null,
            recommendationRef = "ai:opaque",
            origin = ClipOrigin.AiHighlight,
            originalRange = aiOriginal,
            sourceResultVersion = 2L,
        )
        val manual = ProjectClip("m-1", "手动片段", ExportRange(5_000_000L, 6_000_000L), selected = false)
        val invalid = ProjectClip(
            id = "bad-1",
            title = "失效片段",
            range = ExportRange(2_000_000L, 3_000_000L),
            selected = true,
            assetId = "video-missing",
            fingerprint = "fp-missing",
        )
        val editor = mutableStateOf(state(clips = listOf(aiClip, manual, invalid)))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback, editorState = editor)
        compose.onNodeWithTag("clip.ai-1.source").performScrollTo().assertTextContains("AI")
        compose.onNodeWithTag("clip.m-1.source").performScrollTo().assertTextContains("手动")
        compose.onNodeWithTag("clip.bad-1.invalid").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("clip.ai-1.restore").performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        val restored = editor.value.clips.first { it.id == "ai-1" }
        assertEquals(1_000_000L, restored.range.startUs)
        assertEquals(4_000_000L, restored.range.endUs)
        assertEquals(aiOriginal, restored.originalRange)
        compose.onNodeWithTag("clip.ai-1.restore").assertDoesNotExist()

        // 点击标题打开编辑，修改标题不改身份和来源。
        compose.onNodeWithTag("clip.m-1.edit").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-title").performTextReplacement("改名手动")
        compose.onNodeWithTag("clip-edit-save").performClick()
        compose.waitForIdle()
        val renamed = editor.value.clips.first { it.id == "m-1" }
        assertEquals("改名手动", renamed.title)
        assertEquals(ClipOrigin.Manual, renamed.origin)
        assertEquals(5_000_000L, renamed.range.startUs)
        assertEquals(6_000_000L, renamed.range.endUs)
    }

    @Test
    fun editDialogPreservesSubMillisecondPrecisionAndValidatesBoundaries() {
        val clip = ProjectClip(
            id = "m-1",
            title = "原片段",
            range = ExportRange(33_334L, 2_033_334L),
        )
        val editor = mutableStateOf(state(clips = listOf(clip)))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback, editorState = editor)
        compose.onNodeWithTag("clip.m-1.edit").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-start").assertTextContains("00:00:00.033")
        compose.onNodeWithTag("clip-edit-end").assertTextContains("00:00:02.033")
        compose.onNodeWithTag("clip-edit-title").performTextReplacement("只改标题")
        compose.onNodeWithTag("clip-edit-save").performClick()
        compose.waitForIdle()
        val saved = editor.value.clips.single()
        assertEquals("只改标题", saved.title)
        assertEquals("未修改时间文本时保留精确微秒", 33_334L, saved.range.startUs)
        assertEquals(2_033_334L, saved.range.endUs)

        // 非法输入：格式错误、结束不晚于开始、不足一帧、超出素材范围。
        compose.onNodeWithTag("clip.m-1.edit").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-start").performTextReplacement("abc")
        compose.onNodeWithTag("clip-edit-error").assertTextContains("请输入 时:分:秒.毫秒", substring = true)
        compose.onNodeWithTag("clip-edit-save").assertIsNotEnabled()

        compose.onNodeWithTag("clip-edit-start").performTextReplacement("00:00:05.000")
        compose.onNodeWithTag("clip-edit-end").performTextReplacement("00:00:03.000")
        compose.onNodeWithTag("clip-edit-error").assertTextContains("结束时间必须晚于开始时间", substring = true)
        compose.onNodeWithTag("clip-edit-save").assertIsNotEnabled()

        compose.onNodeWithTag("clip-edit-end").performTextReplacement("00:00:05.010")
        compose.onNodeWithTag("clip-edit-error").assertTextContains("至少需要 1 帧", substring = true)
        compose.onNodeWithTag("clip-edit-save").assertIsNotEnabled()

        compose.onNodeWithTag("clip-edit-end").performTextReplacement("01:00:05.000")
        compose.onNodeWithTag("clip-edit-error").assertTextContains("超出当前素材可播放范围", substring = true)
        compose.onNodeWithTag("clip-edit-save").assertIsNotEnabled()

        compose.onNodeWithTag("clip-edit-start").performTextReplacement("00:00:02.000")
        compose.onNodeWithTag("clip-edit-end").performTextReplacement("00:00:04.000")
        compose.onNodeWithTag("clip-edit-error").assertDoesNotExist()
        compose.onNodeWithTag("clip-edit-save").assertIsEnabled()

        // 逐帧微调与取播放头保持精确值。
        compose.onNodeWithTag("clip-edit-end-next").performClick()
        compose.onNodeWithTag("clip-edit-end").assertTextContains("00:00:04.033")
        compose.onNodeWithTag("clip-edit-start-prev").performClick()
        compose.onNodeWithTag("clip-edit-start").assertTextContains("00:00:01.966")
        compose.runOnIdle { playback.seek(1_700_000L) }
        compose.onNodeWithTag("clip-edit-start-playhead").performClick()
        compose.onNodeWithTag("clip-edit-start").assertTextContains("00:00:01.700")
        compose.onNodeWithTag("clip-edit-save").performClick()
        compose.waitForIdle()
        val adjusted = editor.value.clips.single()
        assertEquals(1_700_000L, adjusted.range.startUs)
        val endUs = adjusted.range.endUs ?: 0L
        assertTrue("逐帧后结束时间应为 4s + 1 帧", endUs >= 4_033_334L && endUs <= 4_033_336L)
    }

    @Test
    fun tailPlayheadClampsToOneFrameAndSavesValidRange() {
        val tailEditor = mutableStateOf(state(durationMs = 60_000))
        val tailPlayback = EditorPlayback(mutableLongStateOf(61_000_000L))
        showWorkspace(tailEditor, tailPlayback, editorState = tailEditor)
        compose.onNodeWithTag("clips-new").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-start").assertTextContains("00:00:59.966")
        compose.onNodeWithTag("clip-edit-end").assertTextContains("00:01:00.000")
        compose.onNodeWithTag("clip-edit-duration").assertTextContains("00:00:00.033", substring = true)
        compose.onNodeWithTag("clip-edit-save").assertIsEnabled().performClick()
        compose.waitForIdle()
        val clip = tailEditor.value.clips.single()
        assertEquals(59_966_666L, clip.range.startUs)
        assertEquals(60_000_000L, clip.range.endUs)
    }

    @Test
    fun longStripLocatesByIdAndSelectionDoesNotRestartPreview() {
        val clips = List(20) { index ->
            val start = index * 1_000_000L
            ProjectClip("id-$index", "片段名称".repeat(20), ExportRange(start, start + 900_001L))
        }
        val editor = mutableStateOf(state(clips = clips))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback, editorState = editor)
        val beforeSeek = compose.runOnIdle { playback.revealVersion }
        compose.onNodeWithTag("clip.id-19.seek").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(19_000_000L, playback.timeUs())
            assertEquals(19_000_000L, playback.revealTimeUs)
            assertTrue(playback.revealVersion > beforeSeek)
        }
        compose.onNodeWithTag("clip.id-19.locate").performScrollTo().performClick()
        compose.waitForIdle()
        val before = playback.run
        compose.onNodeWithTag("clips-manage").performScrollTo().performClick()
        compose.onNodeWithTag("clip.id-19.select").performScrollTo().performClick()
        compose.onNodeWithTag("clip.id-19.move-up").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(before, playback.run)
            assertEquals("id-19", editor.value.clips[18].id)
            assertEquals(19_900_001L, playback.clip?.endUs)
        }
    }

    @Test
    fun verticalClipCardsKeepActionsWithinWidthAndAnnounceFullTitle() {
        val clips = listOf(
            ProjectClip("a", "开场问候", ExportRange(2_000_000L, 4_000_000L)),
            ProjectClip("b", "海边的傍晚与晚霞下的告别", ExportRange(4_000_000L, 7_000_000L)),
        )
        val editor = mutableStateOf(state(clips = clips))
        showWorkspace(editor, EditorPlayback(mutableLongStateOf(0L)), editorState = editor)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val strip = compose.onNodeWithTag("clips-strip").assertIsDisplayed().fetchSemanticsNode()
        assertTrue(strip.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.HorizontalScrollAxisRange) == null)
        val first = compose.onNodeWithTag("clip.a.row").fetchSemanticsNode()
        val second = compose.onNodeWithTag("clip.b.row").fetchSemanticsNode()
        assertTrue(first.positionInRoot.y + first.size.height <= second.positionInRoot.y)
        for (clip in clips) {
            compose.onNodeWithTag("clip.${clip.id}.edit").performScrollTo().assertIsDisplayed()
                .assertContentDescriptionEquals(context.getString(R.string.clips_edit_desc, clip.title))
            compose.onNodeWithTag("clip.${clip.id}.delete").performScrollTo().assertIsDisplayed()
                .assertContentDescriptionEquals(context.getString(R.string.clips_delete_desc, clip.title))
        }
        compose.onNodeWithTag("clip.b.delete").performClick()
        compose.runOnIdle { assertEquals(listOf("a"), editor.value.clips.map { it.id }) }
    }

    @Test
    fun reorderSelectionBatchUndoAndTotalDurationFollowUserOrder() {
        val clips = listOf(
            ProjectClip("a", "A", ExportRange(2_000_000L, 4_000_000L), selected = true),
            ProjectClip("b", "B", ExportRange(4_000_000L, 7_000_000L), selected = true),
            ProjectClip("c", "C", ExportRange(7_000_000L, 8_000_000L), selected = false),
        )
        val editor = mutableStateOf(state(clips = clips))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback, editorState = editor)
        compose.onNodeWithTag("clips-total-duration").performScrollTo().assertTextContains("00:00:05.000", substring = true)

        compose.onNodeWithTag("clips-manage").performScrollTo().performClick()
        compose.onNodeWithTag("clip-manager").assertIsDisplayed()
        // 上移 B -> B,A,C；边界按钮禁用。
        compose.onNodeWithTag("clip.b.move-up").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf("b", "a", "c"), editor.value.clips.map { it.id })
        compose.onNodeWithTag("clip.b.move-up").assertIsNotEnabled()
        compose.onNodeWithTag("clip.c.move-down").assertIsNotEnabled()

        // 全选/全不选与单段选择。
        compose.onNodeWithTag("clips-clear-selection").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(editor.value.clips.none { it.selected })
        compose.onNodeWithTag("clips-select-all").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(editor.value.clips.all { it.selected })
        compose.onNodeWithTag("clip.c.select").performScrollTo().performClick()
        compose.waitForIdle()
        assertFalse(editor.value.clips.first { it.id == "c" }.selected)
        compose.onNodeWithTag("clips-total-duration").performScrollTo().assertTextContains("00:00:05.000", substring = true)

        // 删除 B 后撤销恢复原位置与选择状态。
        compose.onNodeWithTag("clip.b.delete").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf("a", "c"), editor.value.clips.map { it.id })
        compose.onNodeWithTag("clips-undo-row").assertIsDisplayed()
        compose.onNodeWithTag("clips-undo").performClick()
        compose.waitForIdle()
        assertEquals(listOf("b", "a", "c"), editor.value.clips.map { it.id })
        assertTrue(editor.value.clips.first { it.id == "b" }.selected)
        compose.onNodeWithTag("clips-undo-row").assertDoesNotExist()
    }

    @Test
    fun previewRapidSwitchingDeleteActiveAndEditUpdatesPreview() {
        val clips = listOf(
            ProjectClip("a", "A", ExportRange(5_000_000L, 8_000_000L)),
            ProjectClip("b", "B", ExportRange(9_000_000L, 10_000_000L)),
            ProjectClip("c", "C", ExportRange(12_000_000L, 15_000_000L)),
        )
        val editor = mutableStateOf(state(clips = clips))
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(editor, playback, editorState = editor)
        compose.onNodeWithTag("clip.a.locate").performScrollTo().performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue(playback.previewActive)
            assertEquals("A", playback.previewLabel)
            assertEquals(5_000_000L, playback.timeUs())
        }
        // 快速连续切换：最后一次操作生效，且锚点仍为首次进入预览前的位置。
        compose.onNodeWithTag("clip.b.locate").performScrollTo().performClick()
        compose.onNodeWithTag("clip.c.locate").performScrollTo().performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue(playback.previewActive)
            assertEquals("C", playback.previewLabel)
            assertEquals(12_000_000L, playback.timeUs())
            assertEquals(15_000_000L, playback.clip?.endUs)
        }
        compose.onNodeWithTag("playback.exitPreview").performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertFalse(playback.previewActive)
            assertEquals(1_700_000L, playback.timeUs())
        }

        // 编辑当前预览片段后立即更新预览范围。
        compose.onNodeWithTag("clip.a.locate").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip.a.edit").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-end").performTextReplacement("00:00:07.000")
        compose.onNodeWithTag("clip-edit-save").performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue(playback.previewActive)
            assertEquals("A", playback.previewLabel)
            assertEquals(5_000_000L, playback.clip?.startUs)
            assertEquals(7_000_000L, playback.clip?.endUs)
        }

        // 子页移出组合后，播放中的片段仍由播放器按 ID 维护。
        compose.onNodeWithTag("editor-secondary-tab-时间同步").performScrollTo().performClick()
        compose.onNodeWithTag("editor-secondary-tab-片段").performScrollTo().performClick()
        // 删除当前预览片段：退出预览并恢复首次锚点（仍在 1.7s），不留悬挂状态。
        compose.onNodeWithTag("clip.a.delete").performScrollTo().performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertFalse(playback.previewActive)
            assertNull(playback.clip)
            assertEquals(1_700_000L, playback.timeUs())
            assertFalse(editor.value.clips.any { it.id == "a" })
        }
    }

    @Test
    fun explicitClipTargetOverridesRestoredTabAndIsConsumedOnlyOnce() {
        val editor = mutableStateOf(state())
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback, editorState = editor)
        compose.onNodeWithTag("editor-secondary-tab-时间同步").performScrollTo().performClick()
        compose.onNodeWithTag("workspace.panel.video").performClick()
        compose.runOnIdle { editor.value = editor.value.copy(panel = Panel.Clips, clipRangeRequest = 1L) }
        compose.onNodeWithTag("clip.range.start").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(0L, editor.value.clipRangeRequest)
            editor.value = editor.value.copy(clipRangeRequest = -1L)
        }
        compose.onNodeWithTag("clips-empty").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0L, editor.value.clipRangeRequest) }
    }

    @Test
    fun switchingPanelsAndProjectsPreservesOrIsolatesClipState() {
        val clipsA = listOf(
            ProjectClip("a", "A", ExportRange(2_000_000L, 4_000_000L), selected = true),
            ProjectClip("b", "B", ExportRange(5_000_000L, 6_000_000L), selected = false),
        )
        val editor = mutableStateOf(state(panel = Panel.Clips, clips = clipsA))
        val playback = EditorPlayback(mutableLongStateOf(2_345_678L))
        showWorkspace(editor, playback, editorState = editor)
        compose.onNodeWithTag("clips-manage").performScrollTo().performClick()
        compose.onNodeWithTag("clip-manager").assertIsDisplayed()
        compose.onNodeWithTag("clip.b.select").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(editor.value.clips.first { it.id == "b" }.selected)

        compose.onNodeWithTag("clip-manager-back").performClick()
        // 切面板再返回：片段列表、选择与播放位置保持。
        compose.onNodeWithTag("workspace.panel.style").performClick()
        compose.waitForIdle()
        assertEquals(Panel.Style, editor.value.panel)
        compose.runOnIdle { assertEquals(2_345_678L, playback.timeUs()) }
        compose.onNodeWithTag("workspace.panel.clips").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip.a.row").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("clip.b.row").performScrollTo().assertIsDisplayed()
        assertEquals(listOf("a", "b"), editor.value.clips.map { it.id })
        assertTrue(editor.value.clips.all { it.selected })

        // 切换项目：B 项目不显示 A 项目的片段；切回 A 恢复。
        compose.runOnIdle {
            editor.value = state(
                panel = Panel.Clips,
                clips = listOf(ProjectClip("other", "B项目片段", ExportRange(1_000_000L, 2_000_000L))),
                projectId = "project-b",
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("clip.a.row").assertDoesNotExist()
        compose.onNodeWithTag("clip.other.row").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { editor.value = state(panel = Panel.Clips, clips = clipsA, projectId = "project-a") }
        compose.waitForIdle()
        compose.onNodeWithTag("clip.a.row").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("clip.other.row").assertDoesNotExist()
    }

    @Test
    fun aiPanelAddsHighlightOnceAndDuplicateShowsInlineFeedback() {
        val ai = AiTestStates.resultsState()
        val editor = mutableStateOf(
            state(panel = Panel.Ai, video = video, durationMs = 901_000).copy(projectId = "project-ai"),
        )
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val aiState = ai.copy(
            projectId = editor.value.projectId,
            projectScope = ai.activeScope,
            source = ai.source.copy(asset = video),
        )
        showWorkspace(editor, playback, aiState = aiState, editorState = editor)
        compose.onNodeWithTag("editor-secondary-tab-推荐高光").performClick()
        compose.onNodeWithTag("ai-panel-open-highlights").performScrollTo().performClick()
        compose.onNodeWithTag("ai-add-clip-h1").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(Panel.Clips, editor.value.panel)
        val added = editor.value.clips.single()
        assertEquals("片段 1", added.title)
        assertEquals(ClipOrigin.AiHighlight, added.origin)
        assertEquals(11_000_000L, added.range.startUs)
        assertEquals(41_000_000L, added.range.endUs)
        assertEquals(11_000_000L, added.originalRange?.startUs)
        assertEquals(video.id, added.assetId)
        assertEquals(video.fingerprint, added.fingerprint)
        assertTrue(added.recommendationRef!!.startsWith("ai:"))
        assertTrue(!added.title.contains("AI"))
        compose.onNodeWithTag("clip.clip-1.row").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("clip.clip-1.source").assertTextContains("AI")

        // 回到 AI 面板重复点击：显示重复反馈，不新增片段。
        compose.onNodeWithTag("workspace.panel.ai").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("editor-secondary-tab-推荐高光").performClick()
        compose.onNodeWithTag("ai-panel-open-highlights").performScrollTo().performClick()
        compose.onNodeWithTag("ai-add-clip-h1").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(1, editor.value.clips.size)
        assertEquals(Panel.Ai, editor.value.panel)
        compose.onNodeWithTag("ai-add-clip-h1").assertIsDisplayed()
        assertTrue(editor.value.resolveAiHighlightClip(aiState, "h1") is AiClipImportResolution.Duplicate)
    }

    @Test
    fun delayedAiClipSuccessAcknowledgesSaveWithoutLeavingAnotherReview() {
        checkDelayedImport(returnToResults = false)
    }

    @Test
    fun returningFromReviewDoesNotRestoreOldImportNavigation() {
        checkDelayedImport(returnToResults = true)
    }

    @Test
    fun delayedAiClipSuccessDoesNotCloseSummaryTab() {
        checkDelayedImport(returnToResults = false, openSummary = true)
    }

    @Test
    fun summaryRefreshAcknowledgesOnlyOriginalImportWithoutLeavingNewVersion() {
        checkImportAcrossResultRefresh(AiResultTab.Summary)
    }

    @Test
    fun refreshedHighlightsKeepPendingImportWithoutRestoringNavigation() {
        checkImportAcrossResultRefresh(AiResultTab.Highlights)
    }

    private fun checkImportAcrossResultRefresh(tab: AiResultTab) {
        val editor = mutableStateOf(state(panel = Panel.Ai, video = video, durationMs = 901_000))
        val projectId = checkNotNull(editor.value.projectId)
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val initial = AiTestStates.resultsState()
        val ai = mutableStateOf(initial.copy(projectId = projectId, projectScope = initial.activeScope))
        val requests = mutableListOf<EditorUiEvent.AddAiClip>()
        val acknowledgements = mutableListOf<String>()
        var add: ((String) -> Unit)? = null
        var navigations = 0
        compose.setContent {
            add = rememberAiClipImporter(editor.value, ai.value, { ai.value }, { event ->
                if (event is EditorUiEvent.AddAiClip) {
                    requests += event
                } else {
                    if (event is EditorUiEvent.AckClipOperation) acknowledgements += event.requestId
                    handleEvent(editor, playback, event)
                }
            }) { navigations++ }
        }
        compose.runOnIdle { checkNotNull(add)("h1") }
        val request = compose.runOnIdle {
            assertNull(add)
            ai.value = ai.value.copy(results = ai.value.results.copy(tab = tab))
            requests.single()
        }
        compose.runOnIdle {
            val result = AiTestStates.resultV2.copy(
                resultVersion = 3L,
                highlights = listOf(AiTestStates.highlight.copy(startMs = 15_000L)),
            )
            val status = AiTestStates.statusV2.copy(revision = AiTestStates.statusV2.revision + 1, resultVersion = 3L)
            val snapshot = AiTestStates.snapshotV2.copy(result = result, status = status, resultVersion = 3L)
            ai.value = ai.value.copy(job = AiTestStates.resultsState(result, status, snapshot).job)
        }
        val otherProject = ClipOperationResult("project-b", request.requestId, "other", true, null)
        val otherRequest = otherProject.copy(projectId = projectId, requestId = "unrelated")
        for (unrelated in listOf(otherProject, otherRequest)) {
            compose.runOnIdle {
                assertNull(add)
                editor.value = editor.value.copy(clipOperationResult = unrelated)
            }
            compose.runOnIdle {
                assertEquals(unrelated, editor.value.clipOperationResult)
                assertTrue(acknowledgements.isEmpty())
            }
        }
        compose.runOnIdle { handleEvent(editor, playback, request) }
        compose.runOnIdle {
            assertEquals(listOf(request.requestId), acknowledgements)
            assertNull(editor.value.clipOperationResult)
            assertEquals(1, requests.size)
            val saved = editor.value.clips.single()
            assertEquals(2L, saved.sourceResultVersion)
            assertEquals(11_000_000L, saved.range.startUs)
            assertEquals(3L, ai.value.job.resultVersion)
            assertEquals(tab, ai.value.results.tab)
            assertEquals(0, navigations)
        }
    }

    private fun checkDelayedImport(returnToResults: Boolean, openSummary: Boolean = false) {
        val editor = mutableStateOf(state(panel = Panel.Ai, video = video, durationMs = 901_000))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val first = AiTestStates.highlight
        val result = AiTestStates.resultV2.copy(highlights = listOf(first, first.copy(id = "h2")))
        val results = AiTestStates.resultsState(result = result)
        val ai = mutableStateOf(results.copy(projectId = editor.value.projectId, projectScope = results.activeScope))
        var add: ((String) -> Unit)? = null
        lateinit var delayed: EditorUiEvent.AddAiClip
        var navigations = 0
        compose.setContent {
            add = rememberAiClipImporter(editor.value, ai.value, { ai.value }, { event ->
                if (event is EditorUiEvent.AddAiClip) delayed = event else handleEvent(editor, playback, event)
            }) { navigations++ }
        }
        compose.runOnIdle { checkNotNull(add)("h1") }
        compose.runOnIdle {
            assertNull(add)
            ai.value = if (openSummary) {
                ai.value.copy(results = ai.value.results.copy(tab = AiResultTab.Summary))
            } else ai.value.copy(
                screen = AiScreen.Review,
                review = ai.value.review.copy(detailHighlightId = "h2", startInput = "12.345"),
            )
        }
        if (returnToResults) {
            compose.runOnIdle { ai.value = ai.value.copy(screen = AiScreen.Results) }
        }
        compose.runOnIdle { handleEvent(editor, playback, delayed) }
        compose.runOnIdle {
            assertEquals(1, editor.value.clips.size)
            assertNull(editor.value.clipOperationResult)
            assertEquals(0, navigations)
            if (openSummary) assertEquals(AiResultTab.Summary, ai.value.results.tab)
            else assertEquals("12.345", ai.value.review.startInput)
        }
    }

    @Test
    fun restoringNewClipWhileSavingBlocksResubmitAndConsumesDelayedSuccess() {
        restoreNewClipWhileSaving(keepPendingRequest = true)
    }

    @Test
    fun restoringNewClipWithoutPendingRequestKeepsDraftAndAllowsRetry() {
        restoreNewClipWhileSaving(keepPendingRequest = false)
    }

    private fun restoreNewClipWhileSaving(keepPendingRequest: Boolean) {
        val restoration = StateRestorationTester(compose)
        val editor = mutableStateOf(state())
        val playback = EditorPlayback(mutableLongStateOf(0L))
        val saves = mutableListOf<EditorUiEvent.SaveClip>()
        restoration.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                ClipsEditorSection(
                    state = editor.value,
                    playback = playback,
                    onEvent = { event ->
                        if (event is EditorUiEvent.SaveClip) {
                            saves.add(event)
                            editor.value = editor.value.copy(pendingClipSaveRequestId = event.requestId)
                        } else handleEvent(editor, playback, event)
                    },
                    onViewAi = {},
                    onPreviewClip = {},
                )
            }
        }
        compose.onNodeWithTag("clips-new").performClick()
        compose.onNodeWithTag("clip-edit-title").performTextReplacement("重建时保存")
        compose.onNodeWithTag("clip-edit-save").performClick()
        compose.onNodeWithTag("clip-edit-save").assertIsNotEnabled()

        // 进程重建时，同一项目的新编辑器没有旧请求，也不会再收到它的回执。
        if (!keepPendingRequest) compose.runOnIdle { editor.value = state() }
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithTag("clip-edit-title").assertTextContains("重建时保存")
        if (keepPendingRequest) {
            compose.onNodeWithTag("clip-edit-save").assertIsNotEnabled()
        } else {
            compose.onNodeWithTag("clip-edit-save").assertIsEnabled().performClick()
            compose.runOnIdle { assertTrue(saves.first().requestId != saves.last().requestId) }
        }
        compose.runOnIdle { handleEvent(editor, playback, saves.last()) }
        compose.onNodeWithTag("clip-edit-dialog").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(if (keepPendingRequest) 1 else 2, saves.size)
            assertEquals("重建时保存", editor.value.clips.single().title)
            assertNull(editor.value.clipOperationResult)
        }
    }

    @Test
    fun editSaveFailureKeepsDialogAndAllowsRetryAfterEditing() {
        val editor = mutableStateOf(state())
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback, editorState = editor)
        compose.onNodeWithTag("clips-new").performScrollTo().performClick()
        compose.waitForIdle()
        nextSaveFailure = "保存片段失败，请重试"
        compose.onNodeWithTag("clip-edit-save").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-dialog").assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-error").assertTextContains("保存片段失败", substring = true)
        compose.onNodeWithTag("clip-edit-save").assertIsEnabled()

        // 用户修改输入后清空服务端错误，可直接重试保存。
        compose.onNodeWithTag("clip-edit-title").performTextReplacement("重试片段")
        compose.onNodeWithTag("clip-edit-error").assertDoesNotExist()
        compose.onNodeWithTag("clip-edit-save").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-dialog").assertDoesNotExist()
        assertEquals("重试片段", editor.value.clips.single().title)
    }

    @Test
    fun deletingLastClipStillShowsUndoAndRestoresIt() {
        val editor = mutableStateOf(
            state(clips = listOf(ProjectClip("only", "唯一片段", ExportRange(1_000_000L, 2_000_000L)))),
        )
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback, editorState = editor)
        compose.onNodeWithTag("clip.only.delete").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue(editor.value.clips.isEmpty())
        compose.onNodeWithTag("clips-empty").assertIsDisplayed()
        compose.onNodeWithTag("clips-undo-row").assertIsDisplayed()
        compose.onNodeWithTag("clips-undo").performClick()
        compose.waitForIdle()
        assertEquals("only", editor.value.clips.single().id)
        compose.onNodeWithTag("clip.only.row").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("clips-undo-row").assertDoesNotExist()
    }

    @Test
    fun editingClipDeletedWhileDialogOpenFailsWithoutCreatingNewClip() {
        val clip = ProjectClip("a", "原片段", ExportRange(1_000_000L, 2_000_000L))
        val editor = mutableStateOf(state(clips = listOf(clip)))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback, editorState = editor)
        compose.onNodeWithTag("clip.a.edit").performScrollTo().performClick()
        compose.waitForIdle()
        // 弹层打开期间草稿被刷新/删除。
        compose.runOnIdle { editor.value = editor.value.copy(clips = emptyList()) }
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-title").performTextReplacement("误改")
        compose.onNodeWithTag("clip-edit-save").performClick()
        compose.waitForIdle()
        assertTrue(editor.value.clips.isEmpty())
        compose.onNodeWithTag("clip-edit-dialog").assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-error").assertTextContains("片段不存在", substring = true)
    }

    @Test
    fun unavailableVideoBlocksNewClipAndActualVideoDurationBoundsNewRange() {
        val unavailable = video.copy(access = VideoAssetAccess.Unavailable)
        val blockedEditor = mutableStateOf(state(video = unavailable))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(blockedEditor, playback, editorState = blockedEditor)
        compose.onNodeWithTag("clips-new").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("clips-new-blocked").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun newClipRangeUsesActualVideoDurationWhenStyleOutputIsLonger() {
        val shortVideo = video.copy(metadata = video.metadata.copy(durationUs = 10_000_000L))
        val editor = mutableStateOf(state(video = shortVideo, durationMs = 60_000))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback, editorState = editor)
        compose.onNodeWithTag("clips-new").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-end").assertTextContains("00:00:10.000")
        compose.onNodeWithTag("clip-edit-error").assertDoesNotExist()
        compose.onNodeWithTag("clip-edit-save").performClick()
        compose.waitForIdle()
        val clip = editor.value.clips.single()
        assertEquals(0L, clip.range.startUs)
        assertEquals(10_000_000L, clip.range.endUs)
        assertEquals(shortVideo.id, clip.assetId)
    }

    @Test
    fun returningToClipsPanelDoesNotOverrideNewPreviewTarget() {
        val clips = listOf(ProjectClip("a", "A", ExportRange(5_000_000L, 8_000_000L)))
        val editor = mutableStateOf(state(clips = clips))
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(editor, playback, editorState = editor)
        compose.onNodeWithTag("clip.a.locate").performScrollTo().performClick()
        compose.waitForIdle()
        compose.runOnIdle { assertEquals("A", playback.previewLabel) }
        // 切到其他面板并定位其它目标（模拟 AI 高光），再返回剪辑面板。
        compose.onNodeWithTag("workspace.panel.style").performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            playback.previewLocate(
                LocateTarget(
                    projectId = "project-a",
                    assetId = null,
                    assetFingerprint = null,
                    startUs = 1_000_000L,
                    endUs = 2_000_000L,
                    title = "AI高光",
                    kind = LocateKind.Highlight,
                ),
                ExportClip(1_000_000L, 2_000_000L, keepContext = true, frameRateFps = 30),
            )
        }
        compose.onNodeWithTag("workspace.panel.clips").performClick()
        compose.waitForIdle()
        compose.runOnIdle {
            assertTrue(playback.previewActive)
            assertEquals("AI高光", playback.previewLabel)
            assertEquals(1_000_000L, playback.timeUs())
            assertEquals(2_000_000L, playback.clip?.endUs)
        }
    }

    @Test
    fun invalidClipPreviewKeepsCurrentValidPreviewAndShowsError() {
        val clips = listOf(
            ProjectClip("a", "A", ExportRange(5_000_000L, 8_000_000L)),
            ProjectClip(
                id = "bad",
                title = "失效片段",
                range = ExportRange(2_000_000L, 3_000_000L),
                assetId = "missing-video",
                fingerprint = "missing-fp",
            ),
        )
        val editor = mutableStateOf(state(clips = clips))
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        showWorkspace(editor, playback, editorState = editor)
        compose.onNodeWithTag("clip.a.locate").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip.bad.locate").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("playback.locateError").assertIsDisplayed()
        compose.runOnIdle {
            assertTrue("失效片段不得替换当前有效预览", playback.previewActive)
            assertEquals("A", playback.previewLabel)
            assertEquals(5_000_000L, playback.timeUs())
            assertEquals(8_000_000L, playback.clip?.endUs)
        }
    }

    @Test
    fun smallScreenFont2xKeepsClipDialogScrollableAndActionsReachable() {
        val clips = listOf(
            ProjectClip(
                "a",
                "很长的片段标题用于验证小屏大字体下不遮挡关键操作",
                ExportRange(2_000_000L, 4_000_000L),
            ),
        )
        val editor = mutableStateOf(state(clips = clips))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback, editorState = editor, compact = true, fontScale = 2f)
        compose.onNodeWithTag("clip.a.edit").performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        // 底部操作固定可见；中间内容区在高度受限时可滚动到末尾字段与时长摘要。
        compose.onNodeWithTag("clip-edit-save").assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-cancel").assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-end-playhead").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-duration").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-save").assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-title").performTextReplacement("2倍字体改名")
        compose.onNodeWithTag("clip-edit-save").performClick()
        compose.waitForIdle()
        assertEquals("2倍字体改名", editor.value.clips.single().title)
    }

    @Test
    fun smallScreenLargeFontKeepsClipActionsAndDialogReachable() {
        val clips = listOf(
            ProjectClip("a", "很长的片段标题用于验证小屏大字体下不遮挡关键操作", ExportRange(2_000_000L, 4_000_000L)),
        )
        val editor = mutableStateOf(state(clips = clips))
        val playback = EditorPlayback(mutableLongStateOf(0L))
        showWorkspace(editor, playback, editorState = editor, compact = true, fontScale = 1.3f)
        compose.onNodeWithTag("clips-new").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("clip.a.edit").performScrollTo().assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("clip-edit-save").assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-cancel").assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-start-playhead").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-end-playhead").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("clip-edit-title").performTextReplacement("小屏改名")
        compose.onNodeWithTag("clip-edit-save").performClick()
        compose.waitForIdle()
        assertEquals("小屏改名", editor.value.clips.single().title)
    }
}
