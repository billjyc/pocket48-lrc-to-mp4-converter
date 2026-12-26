package com.pockt48.lrc_to_cc_video.ui.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiAudioUploadStage
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiErrorInfo
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiJobStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModuleState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiModules
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskError
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiUploadTaskState
import com.pockt48.lrc_to_cc_video.domain.model.Comment
import com.pockt48.lrc_to_cc_video.domain.model.ExportMode
import com.pockt48.lrc_to_cc_video.domain.model.LrcDocument
import com.pockt48.lrc_to_cc_video.domain.model.Panel
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.domain.model.SpeechCue
import com.pockt48.lrc_to_cc_video.domain.model.SpeechTrack
import com.pockt48.lrc_to_cc_video.domain.model.VideoAsset
import com.pockt48.lrc_to_cc_video.domain.model.VideoAssetAccess
import com.pockt48.lrc_to_cc_video.domain.model.VideoSize
import com.pockt48.lrc_to_cc_video.domain.model.VideoStyle
import com.pockt48.lrc_to_cc_video.ui.ai.AiConsentScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiEvent
import com.pockt48.lrc_to_cc_video.ui.ai.AiJobUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiResultTab
import com.pockt48.lrc_to_cc_video.ui.ai.AiScreen
import com.pockt48.lrc_to_cc_video.ui.ai.AiSourceLoad
import com.pockt48.lrc_to_cc_video.ui.ai.AiSourceUi
import com.pockt48.lrc_to_cc_video.ui.ai.AiTestStates
import com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceUiState
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * UE-05 AI 面板核心流程回归：所有验证均使用 Fake/夹具状态，不触发真实登录、上传、分析或计费。
 */
@RunWith(AndroidJUnit4::class)
class AiPanelWorkflowTest {
    @get:Rule
    val compose = createComposeRule()

    private val editorVideo = AiTestStates.asset

    private fun editor(
        panel: Panel = Panel.Ai,
        video: VideoAsset? = editorVideo,
        projectId: String = "project-ai",
    ): EditorUiState {
        val timeline = listOf(
            Comment(12_000, "小满", "今天的天空好温柔"),
            Comment(25_000, "阿梨", "好想去海边吹吹风"),
        )
        return EditorUiState(
            ready = true,
            projectId = projectId,
            sourceName = "海边的傍晚",
            timeline = timeline,
            document = LrcDocument(timeline, emptyList()),
            style = VideoStyle(durationMs = 60_000, size = VideoSize.LANDSCAPE_MEDIUM),
            exportMode = ExportMode.Composition,
            video = video,
            panel = panel,
        )
    }

    private fun bound(ai: AiWorkspaceUiState, editorState: EditorUiState): AiWorkspaceUiState =
        ai.copy(
            projectId = editorState.projectId,
            projectScope = ai.activeScope,
            source = ai.source.copy(asset = editorState.video),
        )

    private fun callbacks(
        onAiEvent: (AiEvent) -> Unit = {},
        onOpenWorkspace: () -> Unit = {},
        onOpenLogin: () -> Unit = {},
        onOpenVideoPanel: () -> Unit = {},
        onContinueEditing: () -> Unit = {},
        onStartAnalysis: (() -> Unit)? = {},
        onOpenSettings: (() -> Unit)? = {},
    ) = AiPanelCallbacks(
        onOpenWorkspace = onOpenWorkspace,
        onOpenLogin = onOpenLogin,
        onOpenVideoPanel = onOpenVideoPanel,
        onContinueEditing = onContinueEditing,
        onStartAnalysis = onStartAnalysis,
        onOpenSettings = onOpenSettings,
        onAiEvent = onAiEvent,
    )

    private fun setPanel(
        editorState: State<EditorUiState>,
        aiState: State<AiWorkspaceUiState?>,
        panelCallbacks: AiPanelCallbacks,
        fontScale: Float = 1f,
        width: Dp? = null,
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                LrcToCcVideoTheme(darkTheme = true) {
                    val details = remember { mutableStateOf(false) }
                    val ai = aiState.value
                    if (details.value && ai?.screen == AiScreen.Consent) {
                        AiConsentScreen(ai) { panelCallbacks.onAiEvent?.invoke(it) }
                    } else {
                        Column(
                            (if (width != null) Modifier.width(width) else Modifier.fillMaxWidth())
                                .height(200.dp).testTag("ai-panel-test-root"),
                        ) {
                            AiPanelContent(
                                editorState.value, ai,
                                panelCallbacks.copy(onOpenWorkspace = {
                                    details.value = true
                                    panelCallbacks.onOpenWorkspace()
                                }),
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun runningStatus(
        state: AiJobState = AiJobState.Highlighting,
        progress: Int? = 40,
        retryable: Boolean = true,
        message: String = "服务暂时不可用",
    ) = AiJobStatus(
        schemaVersion = 1,
        jobId = "job-1",
        status = state,
        revision = 2L,
        resultVersion = 0L,
        progress = progress,
        modules = when (state) {
            AiJobState.Failed -> AiModules(AiModuleState.Completed, AiModuleState.Failed, AiModuleState.Failed)
            AiJobState.PartialFailed -> AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Failed)
            AiJobState.Cancelled -> AiModules(AiModuleState.Completed, AiModuleState.Cancelled, AiModuleState.Cancelled)
            else -> AiModules(AiModuleState.Completed, AiModuleState.Completed, AiModuleState.Running)
        },
        warnings = emptyList(),
        error = if (state == AiJobState.Failed || state == AiJobState.PartialFailed) {
            AiErrorInfo("failed", message, retryable, "req-1")
        } else null,
    )

    @Test
    fun signedOutAndExpiredPanelsRequireExplicitEntryAndEmitNoAiEvents() {
        val editorState = mutableStateOf(editor())
        val ai = mutableStateOf(
            bound(AiTestStates.baseState(loggedIn = false).copy(screen = null, job = AiJobUi()), editorState.value),
        )
        val events = mutableListOf<AiEvent>()
        var loginClicks = 0
        setPanel(
            editorState,
            ai,
            callbacks(onAiEvent = { events += it }, onOpenLogin = { loginClicks++ }),
        )
        compose.onNodeWithTag("ai-panel-signed-out").assertIsDisplayed()
        assertTrue("打开未登录面板不得自动触发任何 AI 事件", events.isEmpty())
        compose.onNodeWithText("登录并使用 AI").performClick()
        assertEquals(1, loginClicks)
        assertTrue(events.isEmpty())

        compose.runOnIdle {
            ai.value = ai.value.copy(session = com.pockt48.lrc_to_cc_video.domain.ai.model.AiSessionState.Expired(
                AiTestStates.demoScope, 1_000L,
            ))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-expired").assertIsDisplayed()
        compose.onNodeWithText("重新登录").performClick()
        assertEquals(2, loginClicks)
        assertTrue(events.isEmpty())
    }

    @Test
    fun longAnalysisTextWrapsInsideCompactPanel() {
        val state = editor(video = editorVideo.copy(metadata = editorVideo.metadata.copy(
            displayName = "超长视频名称".repeat(12) + ".mp4",
        )))
        val ai = bound(AiTestStates.baseState(loggedIn = true).copy(screen = null, job = AiJobUi()), state)
        setPanel(mutableStateOf(state), mutableStateOf(ai), callbacks(), width = 320.dp)
        val panel = compose.onNodeWithTag("ai-panel-test-root").fetchSemanticsNode().size
        for (phrase in listOf("语音识别", "超长视频名称", "普通编辑与导出")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(phrase, substring = true).performScrollTo().assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val text = layouts.single()
            assertTrue(text.lineCount > 1)
            assertTrue(text.size.width <= panel.width && !text.hasVisualOverflow)
        }
        compose.onNodeWithTag("ai-panel-primary").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun readyUnavailableAndUnsupportedStatesOnlyActOnExplicitUserAction() {
        val editorState = mutableStateOf(editor())
        val ai = mutableStateOf(
            bound(AiTestStates.baseState(loggedIn = true).copy(screen = null, job = AiJobUi()), editorState.value),
        )
        val events = mutableListOf<AiEvent>()
        var starts = 0
        var videoClicks = 0
        setPanel(
            editorState,
            ai,
            callbacks(
                onAiEvent = { events += it },
                onStartAnalysis = { starts++ },
                onOpenVideoPanel = { videoClicks++ },
            ),
        )
        compose.onNodeWithTag("ai-panel-ready").assertIsDisplayed()
        assertTrue("打开面板不得自动上传或开始分析", events.isEmpty())
        assertEquals(0, starts)
        compose.onNodeWithText("使用当前原视频开始分析").performClick()
        assertEquals(1, starts)
        assertTrue("开始分析必须先进入授权，不能直接提交分析", events.isEmpty())

        // 素材权限失效：提示重新关联，不展示旧任务入口。
        compose.runOnIdle {
            val unavailable = editorVideo.copy(access = VideoAssetAccess.Unavailable)
            editorState.value = editor().copy(video = unavailable)
            ai.value = bound(
                AiTestStates.baseState(loggedIn = true).copy(screen = null, job = AiJobUi()),
                editorState.value,
            ).copy(source = AiSourceUi(asset = unavailable))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-source-unavailable").assertIsDisplayed()
        compose.onNodeWithText("前往视频面板重新关联").performClick()
        assertEquals(1, videoClicks)

        // 无音轨素材：明确不支持分析。
        compose.runOnIdle {
            val silent = editorVideo.copy(
                metadata = editorVideo.metadata.copy(hasAudio = false, audioMime = null),
            )
            editorState.value = editor().copy(video = silent)
            ai.value = bound(
                AiTestStates.baseState(loggedIn = true).copy(screen = null, job = AiJobUi()),
                editorState.value,
            ).copy(source = AiSourceUi(asset = silent))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-unsupported").assertIsDisplayed()
        compose.onNodeWithText("前往视频面板").performClick()
        assertEquals(2, videoClicks)
        assertTrue(events.isEmpty())
    }

    @Test
    fun consentShowsScopeFeeOptionalDanmakuAndLocksDuplicateConfirmation() {
        val editorState = mutableStateOf(editor())
        val ai = mutableStateOf(bound(AiTestStates.consentState(agreed = false), editorState.value))
        val events = mutableListOf<AiEvent>()
        var confirmed = 0
        setPanel(
            editorState,
            ai,
            callbacks(
                onAiEvent = { event ->
                    events += event
                    ai.value = when (event) {
                        AiEvent.ToggleAgreement -> ai.value.copy(
                            consent = ai.value.consent.copy(agreed = !ai.value.consent.agreed),
                        )
                        AiEvent.ToggleDanmakuUpload -> ai.value.copy(
                            consent = ai.value.consent.copy(uploadDanmaku = !ai.value.consent.uploadDanmaku),
                        )
                        AiEvent.ConfirmAnalysis -> {
                            confirmed++
                            ai.value.copy(consent = ai.value.consent.copy(submitting = true))
                        }
                        else -> ai.value
                    }
                },
            ),
        )
        compose.onNodeWithTag("ai-panel-consent").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-open-consent").performClick()
        assertTrue(events.isEmpty())
        compose.onNodeWithText("分析授权").assertIsDisplayed()
        compose.onNodeWithText("音频（分析所需）").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("同时上传已校准弹幕与昵称").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("分析可能产生服务端模型费用", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("原始视频不会上传").performScrollTo().assertIsDisplayed()
        assertTrue("打开授权面板不得自动触发任何事件", events.isEmpty())
        compose.onNodeWithText("开始分析").assertIsNotEnabled()

        compose.onNodeWithTag("ai-consent-danmaku").performScrollTo().performClick()
        compose.onNodeWithTag("ai-consent-agree").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf(AiEvent.ToggleDanmakuUpload, AiEvent.ToggleAgreement), events)
        assertTrue(ai.value.consent.uploadDanmaku)
        assertTrue(ai.value.consent.agreed)

        compose.onNodeWithText("开始分析").assertIsEnabled().performClick()
        compose.waitForIdle()
        assertEquals(1, confirmed)
        assertTrue(events.last() == AiEvent.ConfirmAnalysis)
        // 提交中按钮禁用，避免重复点击创建重复付费任务。
        compose.onNodeWithText("开始分析").assertIsNotEnabled()
        compose.onNodeWithText("开始分析").performClick()
        compose.waitForIdle()
        assertEquals(1, confirmed)
    }

    @Test
    fun consentNewAnalysisDialogRequiresExplicitReuseOrNewChoice() {
        val editorState = mutableStateOf(editor())
        val base = bound(AiTestStates.consentState(agreed = true), editorState.value)
        val ai = mutableStateOf(
            base.copy(consent = base.consent.copy(showNewAnalysisDialog = true)),
        )
        val events = mutableListOf<AiEvent>()
        setPanel(editorState, ai, callbacks(onAiEvent = { events += it }))
        compose.onNodeWithTag("ai-panel-open-consent").performClick()
        compose.onNodeWithText("已有相同分析任务").assertIsDisplayed()
        compose.onNodeWithText("复用已有任务").performClick()
        assertEquals(AiEvent.ReuseExistingAnalysis, events.last())
        events.clear()
        compose.runOnIdle {
            ai.value = base.copy(consent = base.consent.copy(showNewAnalysisDialog = true))
        }
        compose.waitForIdle()
        compose.onNodeWithText("发起新分析").performClick()
        assertEquals(AiEvent.ConfirmNewAnalysis, events.last())
    }

    @Test
    fun uploadPreparationShowsProgressCancelAndRecoveryActions() {
        val editorState = mutableStateOf(editor())
        val ai = mutableStateOf(bound(AiTestStates.transferState(), editorState.value))
        val events = mutableListOf<AiEvent>()
        var workspaceClicks = 0
        setPanel(
            editorState,
            ai,
            callbacks(onAiEvent = { events += it }, onOpenWorkspace = { workspaceClicks++ }),
        )
        compose.onNodeWithTag("ai-panel-task").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-progress").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-cancel-upload").performScrollTo().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.CancelLocalUpload), events)
        events.clear()

        val working = (ai.value.job.uploadTask as AiUploadTaskState.Working).copy(cancelling = true)
        compose.runOnIdle { ai.value = ai.value.copy(job = ai.value.job.copy(uploadTask = working)) }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-cancel-upload").performScrollTo().assertIsNotEnabled()

        compose.runOnIdle {
            ai.value = ai.value.copy(
                job = ai.value.job.copy(
                    uploadTask = AiUploadTaskState.Cancelled("task-1"),
                ),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-upload-recovery").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-retry-upload").performScrollTo().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.RetryLocalUpload), events)
        events.clear()

        compose.runOnIdle {
            ai.value = ai.value.copy(
                job = ai.value.job.copy(
                    uploadTask = AiUploadTaskState.Interrupted(
                        taskId = "task-1",
                        stage = AiAudioUploadStage.Uploading,
                        recoverable = true,
                    ),
                ),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("恢复上传").performScrollTo().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.RetryLocalUpload), events)
        events.clear()

        compose.runOnIdle {
            ai.value = ai.value.copy(
                job = ai.value.job.copy(
                    uploadTask = AiUploadTaskState.Failed(
                        taskId = "task-1",
                        error = AiUploadTaskError("network", "网络异常，请检查连接后重试", true),
                        retryable = true,
                        stage = AiAudioUploadStage.Verifying,
                    ),
                ),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithText("重试恢复").performScrollTo().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.RetryLocalUpload), events)
        events.clear()

        compose.onNodeWithTag("ai-panel-view-task").performScrollTo().performClick()
        assertEquals(1, workspaceClicks)
        assertTrue(events.none { it == AiEvent.ConfirmAnalysis })
    }

    @Test
    fun runningPanelShowsBackgroundProgressAndCancelDialog() {
        val editorState = mutableStateOf(editor())
        val running = runningStatus()
        val ai = mutableStateOf(
            bound(
                AiTestStates.baseState(loggedIn = true).copy(
                    screen = null,
                    job = AiJobUi(jobId = "job_demo", status = running),
                ),
                editorState.value,
            ),
        )
        val events = mutableListOf<AiEvent>()
        setPanel(editorState, ai, callbacks(onAiEvent = { events += it }))
        compose.onNodeWithTag("ai-panel-task").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-progress").assertIsDisplayed()
        compose.onNodeWithText("服务端进度 40%").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("可继续编辑其他面板", substring = true).performScrollTo().assertIsDisplayed()
        assertTrue("打开运行中面板不得自动触发取消或同步", events.isEmpty())
        compose.onNodeWithTag("ai-panel-cancel-analysis").performScrollTo().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.RequestCancelJob), events)
        events.clear()

        compose.runOnIdle { ai.value = ai.value.copy(job = ai.value.job.copy(showCancelDialog = true)) }
        compose.waitForIdle()
        compose.onNodeWithText("取消云端分析？").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-dismiss-cancel").performClick()
        assertEquals(listOf<AiEvent>(AiEvent.DismissCancelDialog), events)
        events.clear()

        compose.runOnIdle { ai.value = ai.value.copy(job = ai.value.job.copy(showCancelDialog = true)) }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-confirm-cancel").performClick()
        assertEquals(listOf<AiEvent>(AiEvent.ConfirmCancelJob), events)
        events.clear()

        compose.runOnIdle {
            ai.value = ai.value.copy(job = ai.value.job.copy(
                showCancelDialog = false,
                actionMessage = "取消失败，请检查网络",
            ))
        }
        compose.onNodeWithText("取消失败，请检查网络").performScrollTo().assertIsDisplayed()
        assertTrue(events.isEmpty())
        compose.onNodeWithTag("ai-panel-sync-retry").performScrollTo().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.SyncJob), events)
    }

    @Test
    fun partialFailureKeepsSummaryRetryGuardAndDoesNotAutoRetry() {
        val editorState = mutableStateOf(editor())
        val partial = bound(AiTestStates.partialState(), editorState.value)
        val ai = mutableStateOf(partial)
        val events = mutableListOf<AiEvent>()
        setPanel(editorState, ai, callbacks(onAiEvent = { events += it }))
        compose.onNodeWithTag("ai-panel-result").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-partial").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-result-overview").assertIsDisplayed()
        compose.onNodeWithText("主播与观众互动。").assertExists()
        assertTrue("打开部分失败结果不得自动重试", events.isEmpty())
        compose.onNodeWithTag("ai-panel-retry-highlights").performScrollTo().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.RetryHighlights), events)
        events.clear()

        compose.runOnIdle { ai.value = ai.value.copy(job = ai.value.job.copy(retrying = true)) }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-retry-highlights").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("ai-panel-retry-highlights").performClick()
        compose.waitForIdle()
        assertTrue("重试进行中不得重复提交", events.isEmpty())
    }

    @Test
    fun captionsRequireMatchingVideoAndOnlyLoadOnRequest() {
        val editorState = mutableStateOf(editor())
        val ai = mutableStateOf(bound(AiTestStates.resultsState(), editorState.value))
        val binding = requireNotNull(editorState.value.captionBinding(ai.value))
        val requests = mutableListOf<CaptionBinding?>()
        setPanel(editorState, ai, callbacks().copy(onCaptions = { requests += it }))
        val toggle = compose.onNodeWithTag("ai-panel-toggle-captions")
        toggle.performScrollTo().assertIsEnabled()
        assertTrue(requests.isEmpty())
        toggle.performClick()
        assertEquals(listOf(binding), requests)
        compose.runOnIdle {
            editorState.value = editor().copy(captions = EditorCaptions(binding))
        }
        toggle.assertIsNotEnabled()
        val track = SpeechTrack(listOf(SpeechCue(0, 1000, "字幕")))
        compose.runOnIdle {
            editorState.value = editor().copy(captions = EditorCaptions(binding, track))
        }
        toggle.performScrollTo().assertIsEnabled().performClick()
        assertEquals(listOf(binding, null), requests)
        compose.runOnIdle {
            editorState.value = editorState.value.copy(video = editorVideo.copy(fingerprint = "different"))
            assertEquals(null, editorState.value.monitorStyle.speech)
        }
        toggle.assertDoesNotExist()
    }

    @Test
    fun completedResultOpensRequestedTabAndEmptyRecommendationStateKeepsSummary() {
        val editorState = mutableStateOf(editor())
        val full = bound(AiTestStates.resultsState(), editorState.value)
        val ai = mutableStateOf(full)
        val events = mutableListOf<AiEvent>()
        var workspaceClicks = 0
        setPanel(
            editorState,
            ai,
            callbacks(
                onAiEvent = { events += it },
                onOpenWorkspace = { workspaceClicks++ },
            ),
        )
        compose.onNodeWithTag("ai-panel-result").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-result-status").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-open-summary").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-result-overview").assertIsDisplayed()
        compose.onNodeWithTag("editor-secondary-tab-推荐高光").performClick()
        compose.onNodeWithTag("ai-panel-open-highlights").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-result-overview").assertDoesNotExist()
        compose.onNodeWithText("直播总结").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("ai-panel-open-highlights").assertDoesNotExist()
        assertTrue("打开结果面板不得自动触发生成/重试/同步", events.isEmpty())
        compose.onNodeWithTag("ai-panel-open-summary").performScrollTo().performClick()
        assertEquals(AiResultTab.Summary, (events.single() as AiEvent.OpenProjectResult).tab)
        compose.onNodeWithTag("editor-secondary-tab-推荐高光").performClick()
        compose.onNodeWithTag("ai-panel-open-highlights").performScrollTo().performClick()
        assertEquals(AiResultTab.Highlights, (events.last() as AiEvent.OpenProjectResult).tab)
        assertEquals(2, workspaceClicks)
        events.clear()

        compose.runOnIdle {
            ai.value = bound(AiTestStates.emptyHighlightsState(), editorState.value)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-result").assertIsDisplayed()
        compose.onNodeWithTag("editor-secondary-tab-推荐高光").performClick()
        compose.onNodeWithTag("ai-panel-no-recommendation").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-result-overview").assertDoesNotExist()
        compose.onNodeWithText("直播总结").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithTag("ai-panel-open-highlights").assertDoesNotExist()
        compose.onNodeWithTag("ai-panel-result-overview").assertIsDisplayed()
        assertTrue(events.isEmpty())
    }

    @Test
    fun cloudReviewLoadingShowsNoticeAndHidesUnmergedLocators() {
        val editorState = mutableStateOf(editor())
        val loading = bound(AiTestStates.resultsState(), editorState.value).copy(
            review = AiTestStates.resultsState().review.copy(loading = true),
        )
        val ai = mutableStateOf(loading)
        setPanel(
            editorState,
            ai,
            callbacks(),
        )
        compose.onNodeWithTag("ai-panel-result").assertIsDisplayed()
        compose.onNodeWithTag("editor-secondary-tab-推荐高光").performClick()
        compose.onNodeWithTag("ai-panel-review-loading").assertIsDisplayed()
        compose.onNodeWithText("正在加载云端审核状态…").assertExists()
        compose.onNodeWithTag("ai-panel-open-highlights").assertDoesNotExist()

        compose.runOnIdle {
            ai.value = bound(AiTestStates.resultsState(), editorState.value)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-review-loading").assertDoesNotExist()
        compose.onNodeWithTag("editor-secondary-tab-推荐高光").performClick()
        compose.onNodeWithTag("ai-panel-open-highlights").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun offlineCachedResultShowsNoticeAndResyncsWithoutCreatingTask() {
        val editorState = mutableStateOf(editor())
        val offline = bound(
            AiTestStates.resultsState(offline = true).copy(fakeMode = false),
            editorState.value,
        )
        val ai = mutableStateOf(offline)
        val events = mutableListOf<AiEvent>()
        setPanel(editorState, ai, callbacks(onAiEvent = { events += it }))
        compose.onNodeWithTag("ai-panel-result").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-offline").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-sync-retry").performScrollTo().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.SyncJob), events)
        events.clear()

        compose.runOnIdle {
            ai.value = ai.value.copy(job = ai.value.job.copy(offline = false, syncError = null))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-offline").assertDoesNotExist()
        compose.onNodeWithTag("ai-panel-result").assertIsDisplayed()
        assertTrue(events.isEmpty())
    }

    @Test
    fun failedAndCancelledPanelsExposeRetryResyncWithoutReupload() {
        val editorState = mutableStateOf(editor())
        val failedStatus = runningStatus(state = AiJobState.Failed, progress = null)
        val ai = mutableStateOf(
            bound(
                AiTestStates.baseState(loggedIn = true).copy(
                    screen = null,
                    job = AiJobUi(jobId = "job-1", status = failedStatus, syncError = "网络异常，请检查连接后重试"),
                ),
                editorState.value,
            ),
        )
        val events = mutableListOf<AiEvent>()
        setPanel(editorState, ai, callbacks(onAiEvent = { events += it }))
        compose.onNodeWithTag("ai-panel-error").assertIsDisplayed()
        compose.onNodeWithText("服务暂时不可用").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-retry-highlights").performScrollTo().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.RetryHighlights), events)
        events.clear()
        compose.onNodeWithTag("ai-panel-sync-retry").performScrollTo().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.SyncJob), events)
        assertTrue(events.none { it == AiEvent.ConfirmAnalysis || it == AiEvent.ConfirmNewAnalysis })

        compose.runOnIdle {
            ai.value = ai.value.copy(
                job = ai.value.job.copy(
                    status = failedStatus.copy(status = AiJobState.Cancelled, progress = null, error = null),
                    syncError = null,
                ),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-cancelled").assertIsDisplayed()
        compose.onNodeWithText("分析已取消").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-sync-retry").assertDoesNotExist()
    }

    @Test
    fun syncPendingAndFailedWithResultOfferRecoveryWithoutCreatingNewTask() {
        val editorState = mutableStateOf(editor())
        val ai = mutableStateOf(
            bound(
                AiTestStates.baseState(loggedIn = true).copy(
                    screen = null,
                    job = AiJobUi(jobId = "job_demo", status = AiTestStates.statusV2, result = null),
                ),
                editorState.value,
            ),
        )
        val events = mutableListOf<AiEvent>()
        setPanel(editorState, ai, callbacks(onAiEvent = { events += it }))
        compose.onNodeWithTag("ai-panel-sync-pending").assertIsDisplayed()
        assertTrue(events.isEmpty())
        compose.onNodeWithTag("ai-panel-sync-now").performScrollTo().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.SyncJob), events)
        events.clear()

        val failedWithResult = AiTestStates.resultsState().let { state ->
            state.copy(
                job = state.job.copy(
                    status = AiTestStates.statusV2.copy(
                        status = AiJobState.Failed,
                        error = AiErrorInfo("failed", "分析失败但保留旧结果", retryable = true, requestId = "r1"),
                    ),
                ),
            )
        }
        compose.runOnIdle { ai.value = bound(failedWithResult, editorState.value) }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-result").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-failed-result").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-retry-highlights").performScrollTo().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.RetryHighlights), events)
        assertTrue(events.none { it == AiEvent.ConfirmAnalysis || it == AiEvent.ConfirmNewAnalysis })
    }

    @Test
    fun sourceLoadingPanelShowsProgressCancelRetryAndViewTask() {
        val editorState = mutableStateOf(editor())
        val sourceAi = AiTestStates.baseState(loggedIn = true).copy(
            screen = AiScreen.Source,
            projectId = editorState.value.projectId,
            projectScope = AiTestStates.demoScope,
            job = AiJobUi(),
            source = AiSourceUi(
                loading = AiSourceLoad.Downloading(
                    ReplayDownloadProgress(
                        stage = ReplayDownloadStage.Downloading,
                        downloadedBytes = 1_000_000L,
                        totalBytes = 4_000_000L,
                        totalBytesEstimated = true,
                        completedSegments = 2,
                        segmentCount = 8,
                    ),
                ),
            ),
        )
        val ai = mutableStateOf(sourceAi)
        val events = mutableListOf<AiEvent>()
        var workspaceClicks = 0
        setPanel(
            editorState,
            ai,
            callbacks(onAiEvent = { events += it }, onOpenWorkspace = { workspaceClicks++ }),
        )
        compose.onNodeWithTag("ai-panel-source-loading").assertIsDisplayed()
        compose.onNodeWithText("正在下载回放").assertIsDisplayed()
        assertTrue(events.isEmpty())
        compose.onNodeWithTag("ai-panel-source-cancel").performScrollTo().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.CancelSourceLoad), events)
        events.clear()

        compose.runOnIdle {
            ai.value = ai.value.copy(
                source = AiSourceUi(error = "回放下载失败", canRetryLink = true),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-source-error").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-source-retry").performScrollTo().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.RetryLinkDownload), events)
        events.clear()
        compose.onNodeWithTag("ai-panel-view-task").performScrollTo().performClick()
        assertEquals(1, workspaceClicks)
        assertTrue(events.isEmpty())
    }

    @Test
    fun foreignProjectTaskIsHiddenAndOwnTaskReturnsAfterSwitchingBack() {
        val editorState = mutableStateOf(editor())
        val running = runningStatus()
        val ownAi = bound(
            AiTestStates.baseState(loggedIn = true).copy(
                screen = null,
                job = AiJobUi(jobId = "job-1", status = running, revision = 1L),
            ),
            editorState.value,
        )
        val ai = mutableStateOf(ownAi)
        val events = mutableListOf<AiEvent>()
        setPanel(editorState, ai, callbacks(onAiEvent = { events += it }))
        compose.onNodeWithTag("ai-panel-task").assertIsDisplayed()
        compose.onNodeWithText("服务端进度 40%").performScrollTo().assertIsDisplayed()

        // 切换到项目 B：A 的任务进度不得展示到 B 的面板，也不能在 B 直接覆盖 A 的在途任务。
        val videoB = editorVideo.copy(id = "asset-b", fingerprint = "fp-b")
        compose.runOnIdle {
            editorState.value = editor(projectId = "project-b", video = videoB)
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-task").assertDoesNotExist()
        compose.onNodeWithTag("ai-panel-other-active").assertIsDisplayed()
        compose.onNodeWithText("使用当前原视频开始分析").assertDoesNotExist()

        // A 在后台继续推进（进度更新）也不得透出到 B。
        compose.runOnIdle {
            ai.value = ownAi.copy(
                job = ownAi.job.copy(
                    revision = 5L,
                    status = running.copy(revision = 5L, progress = 75),
                ),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-task").assertDoesNotExist()
        compose.onNodeWithTag("ai-panel-other-active").assertIsDisplayed()

        // 切回项目 A：恢复展示 A 自己的后台进度与最新百分比。
        compose.runOnIdle { editorState.value = editor() }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-task").assertIsDisplayed()
        compose.onNodeWithText("服务端进度 75%").performScrollTo().assertIsDisplayed()
        assertTrue("切换项目不得自动发送取消、重试或新分析事件", events.isEmpty())
    }

    private fun preview(): (List<Comment>, VideoStyle) -> PreviewPainter = { _, _ ->
        PreviewPainter {
            object : PreviewFrame {
                override fun draw(canvas: android.graphics.Canvas, mock: Boolean) = Unit
            }
        }
    }

    @Test
    fun switchingPanelsWhileTaskRunsKeepsProgressAndPlaybackWithoutReemittingEvents() {
        val state = mutableStateOf(editor(panel = Panel.Ai))
        val running = runningStatus()
        val ai = mutableStateOf(
            bound(
                AiTestStates.baseState(loggedIn = true).copy(
                    screen = null,
                    job = AiJobUi(jobId = "job_demo", status = running),
                ),
                state.value,
            ),
        )
        val playback = EditorPlayback(mutableLongStateOf(1_700_000L))
        val events = mutableListOf<AiEvent>()
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                EditorWorkspaceScreen(
                    state = state.value,
                    createPreview = preview(),
                    playback = playback,
                    onEvent = { event ->
                        if (event is EditorUiEvent.PickPanel) {
                            state.value = state.value.copy(panel = event.panel)
                        }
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
                    aiState = ai.value,
                    onAiEvent = { events += it },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-panel-task").assertIsDisplayed()
        compose.onNodeWithText("服务端进度 40%").performScrollTo().assertIsDisplayed()

        // 分析进行中切到样式面板继续编辑，不重置播放位置，也不重新派发 AI 事件。
        compose.onNodeWithTag("workspace.panel.style").performClick()
        compose.waitForIdle()
        assertEquals(Panel.Style, state.value.panel)
        compose.runOnIdle { assertEquals(1_700_000L, playback.timeUs()) }
        assertTrue(events.isEmpty())

        // 后台进度继续推进后切回 AI 面板，仍展示同一任务与最新进度。
        compose.runOnIdle {
            ai.value = ai.value.copy(
                job = ai.value.job.copy(status = running.copy(revision = 6L, progress = 80)),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("workspace.panel.ai").performClick()
        compose.waitForIdle()
        assertEquals(Panel.Ai, state.value.panel)
        compose.onNodeWithTag("ai-panel-task").assertIsDisplayed()
        compose.onNodeWithText("服务端进度 80%").performScrollTo().assertIsDisplayed()
        assertTrue(events.isEmpty())
    }

    @Test
    fun smallScreenLargeFontKeepsConsentConfirmAndResultActionsReachable() {
        val editorState = mutableStateOf(editor())
        val ai = mutableStateOf(bound(AiTestStates.consentState(agreed = true), editorState.value))
        val events = mutableListOf<AiEvent>()
        setPanel(
            editorState,
            ai,
            callbacks(onAiEvent = { events += it }),
            fontScale = 2f,
            width = 360.dp,
        )
        compose.onNodeWithTag("ai-panel-consent").assertIsDisplayed()
        compose.onNodeWithTag("ai-panel-open-consent").performClick()
        assertTrue(events.isEmpty())
        compose.onNodeWithText("开始分析").assertIsDisplayed()
        compose.onNodeWithText("开始分析").performClick()
        assertEquals(listOf<AiEvent>(AiEvent.ConfirmAnalysis), events)
        assertTrue(compose.onAllNodesWithText("分析授权").fetchSemanticsNodes().isNotEmpty())
    }
}
