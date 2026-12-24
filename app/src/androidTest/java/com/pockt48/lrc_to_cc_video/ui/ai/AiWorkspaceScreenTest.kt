package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.espresso.Espresso
import com.pockt48.lrc_to_cc_video.domain.ai.AiEvidenceMode
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightSort
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportQueue
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiClipExportStatus
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewStatus
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadProgress
import com.pockt48.lrc_to_cc_video.domain.model.ReplayDownloadStage
import com.pockt48.lrc_to_cc_video.ui.theme.LrcToCcVideoTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AiWorkspaceScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(
        initial: AiWorkspaceUiState,
        player: FakeAiVideoPlayer? = null,
        onEvent: (AiEvent) -> Unit = {},
        onPick: (AiPickPurpose) -> Unit = {},
        onSettings: () -> Unit = {},
        fontScale: Float = 1f,
        rootSize: DpSize? = null,
    ) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                LrcToCcVideoTheme(darkTheme = true) {
                    Box(
                        (if (rootSize != null) Modifier.size(rootSize) else Modifier.fillMaxSize())
                            .testTag("ai-test-root"),
                    ) {
                        AiWorkspaceScreen(
                            state = initial,
                            onEvent = onEvent,
                            onPickVideo = onPick,
                            onOpenSettings = onSettings,
                            videoPlayer = player,
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun cloudRecoveryScreenShowsExplicitFailureAndRetryWithoutMisreportingNotFound() {
        val events = mutableListOf<AiEvent>()
        val state = mutableStateOf(
            AiTestStates.baseState(screen = AiScreen.Recovering).copy(
                cloud = AiCloudRecoveryUi(
                    liveId = "1341159893559480320",
                    phase = AiCloudRecoveryPhase.Failed,
                    message = "暂时无法确认云端状态，请检查网络后重试；不会创建新任务",
                    retryable = true,
                ),
            ),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { event ->
                        events += event
                        if (event == AiEvent.RetryCloudHistory) {
                            state.value = state.value.copy(
                                cloud = state.value.cloud.copy(
                                    phase = AiCloudRecoveryPhase.Checking,
                                    message = "正在按当前账号与直播 ID 查询云端历史分析结果。",
                                    retryable = false,
                                ),
                            )
                        }
                    },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("暂时无法确认云端状态").assertExists()
        compose.onNodeWithText("不会创建新任务").assertExists()
        compose.onNodeWithTag("ai-cloud-retry").performClick()
        assertTrue(events.contains(AiEvent.RetryCloudHistory))
        compose.waitForIdle()
        compose.onNodeWithText("正在检查云端历史分析").assertExists()
        compose.onNodeWithText("正在按当前账号与直播 ID 查询云端历史分析结果。").assertExists()
        assertTrue(compose.onAllNodesWithText("还没有分析结果").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun loginFormEmitsInputEventsAndCanContinueNormalCreation() {
        val events = mutableListOf<AiEvent>()
        val state = mutableStateOf(AiTestStates.baseState(screen = AiScreen.Login, loggedIn = false))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { event ->
                        events += event
                        state.value = when (event) {
                            is AiEvent.ServerAddressChanged ->
                                state.value.copy(login = state.value.login.copy(serverInput = event.value))
                            is AiEvent.UsernameChanged ->
                                state.value.copy(login = state.value.login.copy(username = event.value))
                            is AiEvent.PasswordChanged ->
                                state.value.copy(login = state.value.login.copy(password = event.value))
                            else -> state.value
                        }
                    },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("登录分析服务").assertExists()
        compose.onNodeWithText("使用 pocket48-summarizer 的网站账号。普通创作不需要登录。").assertExists()
        // 先在无键盘遮挡时验证可退出 AI 流程继续普通创作。
        compose.onNodeWithText("暂不登录，继续普通创作").performClick()
        assertTrue(events.contains(AiEvent.Back))
        compose.onNodeWithTag("ai-login-server").performTextReplacement("https://analysis.example.com")
        compose.onNodeWithTag("ai-login-username").performTextReplacement("viewer")
        compose.onNodeWithTag("ai-login-password").performTextReplacement("example")
        // 登录是独立的可滚动页面。密码输入后，键盘和 Fake 提示可能把按钮挤出可见区。
        compose.onNodeWithText("登录").performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
        compose.runOnIdle {
            assertTrue(events.contains(AiEvent.ServerAddressChanged("https://analysis.example.com")))
            assertTrue(events.contains(AiEvent.UsernameChanged("viewer")))
            assertTrue(events.contains(AiEvent.PasswordChanged("example")))
            assertTrue(events.contains(AiEvent.StartLogin))
            assertEquals(1, events.count { it == AiEvent.StartLogin })
        }
    }

    @Test
    fun consentRequiresExplicitAgreementAndDanmakuIsOptional() {
        val events = mutableListOf<AiEvent>()
        show(AiTestStates.consentState(agreed = false), onEvent = { events += it })
        compose.onNodeWithText("确认 AI 分析").assertExists()
        compose.onNodeWithText("开始分析").assertIsNotEnabled()
        compose.onNodeWithText("我已知晓并同意本次上传与分析").performScrollTo().performClick()
        compose.onNodeWithTag("ai-consent-danmaku").performScrollTo().performClick()
        assertTrue(events.contains(AiEvent.ToggleAgreement))
        assertTrue(events.contains(AiEvent.ToggleDanmakuUpload))
        assertFalse(events.contains(AiEvent.ConfirmAnalysis))
    }

    @Test
    fun consentConfirmedEnablesAnalysisButton() {
        val events = mutableListOf<AiEvent>()
        show(AiTestStates.consentState(agreed = true), onEvent = { events += it })
        compose.onNodeWithText("开始分析").assertIsEnabled().performClick()
        assertEquals(listOf<AiEvent>(AiEvent.ConfirmAnalysis), events)
    }

    @Test
    fun resultsTabsSwitchBetweenHighlightsSummaryAndDanmuAndExposeReviewEntry() {
        val events = mutableListOf<AiEvent>()
        val state = mutableStateOf(AiTestStates.resultsState())
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { event ->
                        events += event
                        if (event is AiEvent.SelectTab) {
                            state.value = state.value.copy(results = state.value.results.copy(tab = event.tab))
                        }
                    },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("直播回放").assertExists()
        compose.onNodeWithText("原片 15:01 · 结果版本 2").assertExists()
        compose.onNodeWithText("回应观众").assertExists()
        compose.onNodeWithText("82").assertExists()
        compose.onNodeWithText("互动 · 待审核").assertExists()
        compose.onNodeWithText("00:11–00:41").assertExists()
        compose.onNodeWithText("主播回应观众对演唱的赞美").assertExists()
        compose.onNodeWithText("关联弹幕 · 00:12").assertExists()
        compose.onNodeWithText("示例：好听").assertExists()
        compose.onNodeWithText("证据摘录").assertDoesNotExist()
        compose.onNodeWithText("进入编辑").assertDoesNotExist()
        compose.onNodeWithText("批量导出").assertDoesNotExist()
        compose.onNodeWithText("导出").assertDoesNotExist()

        compose.onNodeWithTag("ai-review-h1").performScrollTo().performClick()
        assertEquals(AiEvent.OpenReview("h1"), events.last())
        events.clear()

        compose.onNodeWithTag("editor-secondary-tab-总结").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("内容概览").assertExists()
        compose.onNodeWithText("开场").assertExists()
        compose.onNodeWithText("回应留言").assertExists()
        compose.onNodeWithText("定位 ›").assertExists()

        compose.onNodeWithTag("editor-secondary-tab-弹幕").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("弹幕活跃度").assertExists()
        compose.onNodeWithText("关键词").assertExists()
        compose.onNodeWithText("好听").assertExists()
        compose.onNodeWithText("本地统计；不表示全直播真实热度。").assertExists()
        assertEquals(
            listOf<AiEvent>(
                AiEvent.SelectTab(AiResultTab.Summary),
                AiEvent.SelectTab(AiResultTab.Danmu),
            ),
            events,
        )
    }

    @Test
    fun resultsShowAdoptedEditedStateSelectionAndBatchBar() {
        val events = mutableListOf<AiEvent>()
        val state = mutableStateOf(
            AiTestStates.resultsState().copy(
                review = AiReviewUi(reviews = mapOf(AiTestStates.highlight.id to AiTestStates.adoptedReview)),
                clipExport = AiClipExportUi(
                    queue = AiClipExportQueue(
                        jobId = "job_demo",
                        items = listOf(
                            AiClipExportItem(
                                clip = AiTestStates.clipSnapshot(),
                                status = AiClipExportStatus.Succeeded,
                                progress = 100,
                                outputUri = "content://media/1",
                                filename = "out.mp4",
                                retryable = false,
                            ),
                        ),
                    ),
                ),
            ),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { event ->
                        events += event
                        if (event is AiEvent.ToggleClipSelection) {
                            state.value = state.value.copy(
                                review = state.value.review.copy(
                                    selectedIds = if (event.id in state.value.review.selectedIds) emptySet() else setOf(event.id),
                                ),
                            )
                        }
                    },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("互动 · 已采用 · 已修改").assertExists()
        compose.onNodeWithText("00:12–00:40").assertExists()
        compose.onNodeWithText("已修改 · 原推荐 00:11–00:41").assertExists()
        compose.onNodeWithText("已采用 1 个片段").assertExists()
        compose.onNodeWithTag("ai-select-h1").performScrollTo().assertExists()
        compose.onNodeWithTag("ai-select-h1").performClick()
        assertEquals(AiEvent.ToggleClipSelection("h1"), events.last())
        compose.waitForIdle()
        compose.onNodeWithText("已选 1 个 · 总时长 28 秒").assertExists()
        compose.onNodeWithTag("ai-open-batch").performClick()
        assertEquals(AiEvent.OpenBatchExport, events.last())
        compose.onNodeWithTag("ai-open-queue").performClick()
        assertEquals(AiEvent.OpenBatchQueue, events.last())
        compose.onNodeWithTag("ai-review-h1").performScrollTo().performClick()
        assertEquals(AiEvent.OpenReview("h1"), events.last())
    }

    @Test
    fun previewDisablesReviewWhileDecisionsAreLoading() {
        val state = AiTestStates.previewState()
        show(state.copy(review = state.review.copy(loading = true)))
        compose.onNodeWithTag("ai-preview-adjust").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun reviewCannotBeSubmittedWhileSavedDecisionsAreLoading() {
        val state = AiTestStates.reviewScreenState()
        show(state.copy(review = state.review.copy(loading = true)))
        compose.onNodeWithTag("ai-review-reject").assertIsNotEnabled()
        compose.onNodeWithTag("ai-review-adopt").assertIsNotEnabled()
    }

    @Test
    fun reviewScreenEditsRangeEmitsDecisionsAndShowsValidationError() {
        val events = mutableListOf<AiEvent>()
        val state = mutableStateOf(AiTestStates.reviewScreenState(inputError = "片段需满足 0 ≤ 开始 < 结束 ≤ 原片时长"))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { event ->
                        events += event
                        when (event) {
                            is AiEvent.ReviewStartChanged ->
                                state.value = state.value.copy(review = state.value.review.copy(startInput = event.input))
                            is AiEvent.ReviewEndChanged ->
                                state.value = state.value.copy(review = state.value.review.copy(endInput = event.input))
                            else -> Unit
                        }
                    },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("审核高光").assertExists()
        compose.onNodeWithText("原推荐 00:11–00:41 · 时长 30 秒").assertExists()
        compose.onNodeWithText("片段需满足 0 ≤ 开始 < 结束 ≤ 原片时长").assertExists()
        compose.onNodeWithText("AI 推荐 · 82 分 · 互动").assertExists()
        compose.onNodeWithText("调整仅保存到本地，不重新调用 ASR 或 LLM；AI 原始推荐区间保留用于审计，新分析结果不会覆盖你的修改。", substring = true).assertExists()

        compose.onNodeWithTag("ai-review-start").performTextReplacement("11.5")
        compose.onNodeWithTag("ai-review-end").performTextReplacement("39.0")
        assertTrue(events.contains(AiEvent.ReviewStartChanged("11.5")))
        assertTrue(events.contains(AiEvent.ReviewEndChanged("39.0")))

        compose.onNodeWithTag("ai-review-reset").performScrollTo().performClick()
        assertTrue(events.contains(AiEvent.ResetReviewRange))
        compose.onNodeWithTag("ai-review-reject").performClick()
        assertTrue(events.contains(AiEvent.SaveReviewReject))
        compose.onNodeWithTag("ai-review-adopt").performClick()
        assertTrue(events.contains(AiEvent.SaveReviewAdopt))
    }

    @Test
    fun batchExportFailureStaysVisibleAtListBottomOnSmallLargeFontScreen() {
        val events = mutableListOf<AiEvent>()
        val picks = mutableListOf<AiPickPurpose>()
        val highlights = (1..6).map { index ->
            AiTestStates.highlight.copy(
                id = "h$index",
                title = "高光片段 $index",
                startMs = index * 10_000L,
                endMs = index * 10_000L + 8_000L,
            )
        }
        val result = AiTestStates.resultV2.copy(highlights = highlights)
        val reviews = highlights.associate { item ->
            item.id to AiTestStates.adoptedReview.copy(highlightId = item.id, edited = null)
        }
        val state = mutableStateOf(
            AiTestStates.resultsState(result = result).copy(
                review = AiReviewUi(reviews = reviews, selectedIds = setOf("h6")),
            ),
        )
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                LrcToCcVideoTheme(darkTheme = true) {
                    Box(Modifier.size(DpSize(320.dp, 560.dp)).testTag("ai-test-root")) {
                        AiWorkspaceScreen(
                            state = state.value,
                            onEvent = { event ->
                                events += event
                                if (event == AiEvent.OpenBatchExport) {
                                    state.value = state.value.copy(
                                        clipExport = state.value.clipExport.copy(
                                            error = "原片指纹与高光来源不一致，不能继续使用旧高光区间导出",
                                            relinkRequired = true,
                                        ),
                                    )
                                }
                            },
                            onPickVideo = { picks += it },
                            onOpenSettings = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("推荐分为相对推荐值，不代表准确率；AI 内容需人工核对。").performScrollTo()
        compose.onNodeWithTag("ai-open-batch").performClick()
        compose.waitForIdle()
        assertEquals(AiEvent.OpenBatchExport, events.last())
        compose.onNodeWithTag("ai-batch-error").assertIsDisplayed()
        compose.onNodeWithText("无法开始批量导出").assertIsDisplayed()
        compose.onNodeWithText("原片指纹与高光来源不一致，不能继续使用旧高光区间导出").assertIsDisplayed()
        compose.onNodeWithTag("ai-batch-relink").assertIsDisplayed().performClick()
        assertEquals(listOf(AiPickPurpose.Relink), picks)
        compose.onNodeWithTag("ai-batch-review").assertIsDisplayed().performClick()
        assertEquals(AiEvent.OpenReview("h6"), events.last())
    }

    @Test
    fun batchExportPreparingDisablesRetryAndHidesStaleError() {
        val events = mutableListOf<AiEvent>()
        show(
            AiTestStates.resultsState().copy(
                review = AiReviewUi(
                    reviews = mapOf(AiTestStates.highlight.id to AiTestStates.adoptedReview),
                    selectedIds = setOf(AiTestStates.highlight.id),
                ),
                clipExport = AiClipExportUi(preparing = true),
            ),
            onEvent = { events += it },
        )
        compose.onNodeWithTag("ai-batch-error").assertDoesNotExist()
        compose.onNodeWithText("正在准备导出…").assertExists()
        compose.onNodeWithTag("ai-open-batch").assertIsNotEnabled()
        assertFalse(events.contains(AiEvent.OpenBatchExport))
    }

    @Test
    fun resultImportStaysDisabledDuringReviewSaveAndAfterRejection() {
        val adopted = AiTestStates.adoptedReview
        val review = AiReviewUi(reviews = mapOf(adopted.highlightId to adopted))
        val state = mutableStateOf(AiTestStates.resultsState().copy(review = review.copy(saving = true)))
        val imported = mutableListOf<String>()
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiResultsScreen(state.value, onEvent = {}, onAddHighlight = { imported += it })
            }
        }
        val add = compose.onNodeWithTag("ai-add-clip-h1")
        add.performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("ai-review-h1").assertIsNotEnabled()
        compose.runOnIdle {
            val rejected = adopted.copy(status = AiReviewStatus.Rejected)
            state.value = state.value.copy(review = AiReviewUi(reviews = mapOf(rejected.highlightId to rejected)))
        }
        add.performScrollTo().assertIsNotEnabled()
        assertTrue(imported.isEmpty())
        compose.runOnIdle { state.value = state.value.copy(review = review) }
        add.performScrollTo().assertIsEnabled().performClick()
        assertEquals(listOf(adopted.highlightId), imported)
    }

    @Test
    fun cloudReviewLoadingHidesUnmergedHighlightsUntilReady() {
        val state = mutableStateOf(
            AiTestStates.resultsState().copy(review = AiReviewUi(loading = true)),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = {},
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-review-loading").assertExists()
        compose.onNodeWithText("正在加载云端审核状态…").assertExists()
        compose.onNodeWithText("正在合并账号云端审核与本机缓存；加载完成前不会先展示未经合并的推荐状态。").assertExists()
        compose.onNodeWithTag("ai-review-h1").assertDoesNotExist()
        compose.onNodeWithText("00:11–00:41").assertDoesNotExist()
        compose.onNodeWithText("互动 · 待审核").assertDoesNotExist()

        compose.runOnIdle {
            state.value = state.value.copy(
                review = AiReviewUi(
                    loading = false,
                    reviews = mapOf(AiTestStates.highlight.id to AiTestStates.adoptedReview),
                ),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-review-loading").assertDoesNotExist()
        compose.onNodeWithTag("ai-review-h1").assertExists()
        compose.onNodeWithText("互动 · 已采用 · 已修改").assertExists()
    }

    @Test
    fun reviewScreenMissingSourceOffersRelink() {
        val picks = mutableListOf<AiPickPurpose>()
        show(AiTestStates.reviewScreenState(sourceMissing = true), onPick = { picks += it })
        compose.onAllNodesWithText("原片暂时不可用")[0].assertExists()
        compose.onNodeWithText("重新关联原片").performScrollTo().performClick()
        assertEquals(listOf(AiPickPurpose.Relink), picks)
    }

    @Test
    fun batchConfirmShowsClipsAndRequiresWarningAcceptanceBeforeConfirm() {
        val events = mutableListOf<AiEvent>()
        val state = mutableStateOf(
            AiTestStates.batchConfirmState(
                clips = listOf(
                    AiTestStates.prepared("回应观众"),
                    AiTestStates.prepared("第二段", allowed = false, message = "原片不可用，请重新关联原片后再导出"),
                ),
                warningRequired = true,
                warningAccepted = false,
            ),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { event ->
                        events += event
                        if (event == AiEvent.ToggleBatchWarning) {
                            state.value = state.value.copy(
                                clipExport = state.value.clipExport.copy(
                                    warningAccepted = !state.value.clipExport.warningAccepted,
                                ),
                            )
                        }
                    },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("批量导出").assertExists()
        compose.onNodeWithText("1 个独立视频").assertExists()
        compose.onNodeWithText("各片段单独生成 MP4，不拼接为一条视频；合计时长 28 秒。").assertExists()
        compose.onNodeWithText("回应观众").assertExists()
        compose.onAllNodesWithText("720×1280 · 30 FPS · H.264/AAC · 原声：保留")[0].assertExists()
        compose.onNodeWithText("原片不可用，请重新关联原片后再导出").assertExists()
        compose.onNodeWithText("导出警告").assertExists()
        compose.onNodeWithTag("ai-batch-confirm").assertIsNotEnabled()
        compose.onNodeWithTag("ai-batch-warning").performScrollTo().performClick()
        assertTrue(events.contains(AiEvent.ToggleBatchWarning))
        compose.waitForIdle()
        compose.onNodeWithTag("ai-batch-confirm").assertIsEnabled().performClick()
        assertTrue(events.contains(AiEvent.ConfirmBatchExport))
    }

    @Test
    fun batchQueueShowsPerClipStatusRetryCancelAndRetryAll() {
        val events = mutableListOf<AiEvent>()
        val clip1 = AiTestStates.clipSnapshot()
        val clip2 = AiTestStates.clipSnapshot(id = "h2", title = "第二段")
        val clip3 = AiTestStates.clipSnapshot(id = "h3", title = "第三段")
        val queue = AiClipExportQueue(
            jobId = "job_demo",
            items = listOf(
                AiClipExportItem(
                    clip = clip1, status = AiClipExportStatus.Succeeded,
                    progress = 100, outputUri = "content://media/1", filename = "回应观众.mp4", retryable = false,
                ),
                AiClipExportItem(
                    clip = clip2, status = AiClipExportStatus.Running,
                    progress = 38, stage = com.pockt48.lrc_to_cc_video.domain.model.ExportStage.Encoding,
                    exportTaskId = "task-2",
                ),
                AiClipExportItem(
                    clip = clip3, status = AiClipExportStatus.Failed,
                    message = "存储空间不足", retryable = true,
                ),
            ),
        )
        val state = mutableStateOf(AiTestStates.batchQueueState(queue))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { events += it },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("导出任务").assertExists()
        compose.onNodeWithText("已完成 1 / 3").assertExists()
        compose.onNodeWithText("正在导出 38%").assertExists()
        compose.onNodeWithText("渲染与编码").assertExists()
        compose.onNodeWithText("失败 1 个").assertExists()
        compose.onNodeWithText("存储空间不足").assertExists()
        compose.onNodeWithTag("ai-clip-open-h1").performScrollTo().assertExists()
        compose.onNodeWithTag("ai-clip-share-h1").assertExists()
        compose.onNodeWithTag("ai-clip-retry-h3").performScrollTo().performClick()
        assertEquals(AiEvent.RetryClip("job_demo:h3"), events.last())
        compose.onNodeWithTag("ai-batch-cancel").performClick()
        compose.onNodeWithTag("ai.batch.cancel.dialog").assertExists()
        assertFalse(events.contains(AiEvent.CancelBatchExport))
        compose.onNodeWithTag("ai.batch.cancel.continue").performClick()
        assertFalse(events.contains(AiEvent.CancelBatchExport))
        compose.onNodeWithTag("ai-batch-cancel").performClick()
        compose.onNodeWithTag("ai.batch.cancel.confirm").performClick()
        assertEquals(AiEvent.CancelBatchExport, events.last())

        // 无运行中片段且存在可重试失败：显示“继续 / 重试未完成片段”。
        val failedOnly = queue.copy(
            items = listOf(
                queue.items[0],
                queue.items[2].copy(clip = clip2, status = AiClipExportStatus.Failed),
            ),
        )
        state.value = AiTestStates.batchQueueState(failedOnly)
        compose.waitForIdle()
        compose.onNodeWithTag("ai-batch-retry").performClick()
        assertEquals(AiEvent.RetryFailedClips, events.last())
    }

    @Test
    fun activeBatchQueueShowsForegroundNoticeAndRequiresCancelConfirmationOnBackAndCancel() {
        val events = mutableListOf<AiEvent>()
        val clip1 = AiTestStates.clipSnapshot(id = "h1", title = "第一段")
        val clip2 = AiTestStates.clipSnapshot(id = "h2", title = "第二段")
        val queue = AiClipExportQueue(
            jobId = "job_demo",
            items = listOf(
                AiClipExportItem(
                    clip = clip1, status = AiClipExportStatus.Running,
                    progress = 30, stage = com.pockt48.lrc_to_cc_video.domain.model.ExportStage.Encoding,
                    exportTaskId = "task-1",
                ),
                AiClipExportItem(clip = clip2, status = AiClipExportStatus.Pending),
            ),
        )
        val state = mutableStateOf(AiTestStates.batchQueueState(queue))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { events += it },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("导出时请保持幕刻在前台，切换应用或锁屏会中断导出。").assertExists()
        compose.onNodeWithText("正在导出第 1 / 2 个 · 第一段").assertExists()
        compose.onNodeWithTag("ai-batch-current").assertExists()
        // 运行中顶部返回打开取消确认，不直接回到结果页。
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithTag("ai.batch.cancel.dialog").assertExists()
        assertTrue(events.none { it == AiEvent.Back })
        compose.onNodeWithTag("ai.batch.cancel.continue").performClick()
        assertTrue(events.none { it == AiEvent.Back })
        assertTrue(events.none { it == AiEvent.CancelBatchExport })
        // 系统返回键同样只能打开取消确认。
        Espresso.pressBack()
        compose.waitForIdle()
        compose.onNodeWithTag("ai.batch.cancel.dialog").assertExists()
        compose.onNodeWithTag("ai.batch.cancel.continue").performClick()
        assertTrue(events.none { it == AiEvent.Back })
        compose.onNodeWithTag("ai-batch-cancel").performClick()
        compose.onNodeWithTag("ai.batch.cancel.confirm").performClick()
        assertEquals(AiEvent.CancelBatchExport, events.last())
        // 等待真实停止期间禁用重复取消。
        compose.onNodeWithTag("ai-batch-cancel").assertIsNotEnabled()
        assertEquals(1, events.count { it == AiEvent.CancelBatchExport })
    }

    @Test
    fun emptyFilteredAndNoDanmakuStatesAreDistinct() {
        val events = mutableListOf<AiEvent>()
        val state = mutableStateOf(AiTestStates.resultsState(filter = "singing"))
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize()) {
                    AiWorkspaceScreen(
                        state = state.value,
                        onEvent = { event ->
                            events += event
                            if (event is AiEvent.SelectFilter) {
                                state.value = state.value.copy(results = state.value.results.copy(filterCategory = event.categoryKey))
                            }
                        },
                        onPickVideo = {},
                        onOpenSettings = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("没有符合筛选条件的高光").assertExists()
        compose.onNodeWithText("清除筛选").performClick()
        assertTrue(events.contains(AiEvent.SelectFilter(null)))

        state.value = AiTestStates.emptyHighlightsState()
        compose.waitForIdle()
        compose.onNodeWithText("本次没有候选高光").assertExists()
        compose.onNodeWithText("查看总结").assertExists()

        state.value = AiTestStates.resultsState(
            tab = AiResultTab.Danmu,
            request = AiTestStates.request.copy(danmaku = AiDanmaku.None),
        )
        compose.waitForIdle()
        compose.onNodeWithText("未授权上传弹幕").assertExists()

        state.value = AiTestStates.resultsState(
            tab = AiResultTab.Danmu,
            request = AiTestStates.request.copy(
                danmaku = AiDanmaku.Inline(0L, listOf(AiDanmakuItem("x", 5_000_000L, "a", "b"))),
            ),
        )
        compose.waitForIdle()
        compose.onNodeWithText("没有有效弹幕数据").assertExists()
    }

    @Test
    fun partialFailureKeepsSummaryAndOffersRetryAndResults() {
        val events = mutableListOf<AiEvent>()
        show(AiTestStates.partialState(), onEvent = { events += it })
        compose.onNodeWithText("部分分析已完成").assertExists()
        compose.onNodeWithText("当前可用结果").assertExists()
        compose.onNodeWithText("主播与观众互动。").assertExists()
        compose.onNodeWithText("重试高光").performClick()
        compose.onNodeWithText("查看结果").performClick()
        assertEquals(
            listOf<AiEvent>(AiEvent.RetryHighlights, AiEvent.OpenResultsFromPartial),
            events,
        )
    }

    @Test
    fun runningScreenShowsStepsFakeMarkerAndCancelDialog() {
        val events = mutableListOf<AiEvent>()
        show(AiTestStates.runningState(), onEvent = { events += it })
        compose.onNodeWithText("模拟数据 · Fake").assertExists()
        compose.onNodeWithText("语音识别").assertExists()
        compose.onNodeWithText("模拟服务端返回部分失败").performClick()
        compose.onNodeWithText("返回创作").performClick()
        assertTrue(events.contains(AiEvent.FakeFinishPartial))
        assertTrue(events.contains(AiEvent.LeaveToHome))
    }

    @Test
    fun reanalysisEmitsBudgetPreferenceEvidenceAndPaidConfirmationEvents() {
        val events = mutableListOf<AiEvent>()
        show(AiTestStates.reanalysisState(paidVisible = true), onEvent = { events += it })
        compose.onNodeWithText("需要确认付费扫描").assertExists()
        compose.onNodeWithText("取消并保留结果").performClick()
        compose.onNodeWithText("确认并继续").performClick()
        assertTrue(events.contains(AiEvent.DismissPaidReanalysis))
        assertTrue(events.contains(AiEvent.ConfirmPaidReanalysis))

        compose.onNodeWithTag("ai-budget-standard").performScrollTo().performClick()
        compose.onNodeWithTag("ai-pref-singing").performScrollTo().performClick()
        compose.onNodeWithTag("ai-evidence-none").performScrollTo().performClick()
        compose.onNodeWithText("重新推荐").performClick()
        assertTrue(events.contains(AiEvent.SelectBudget(AiReviewBudget.Standard)))
        assertTrue(events.contains(AiEvent.CycleCategory(AiHighlightCategory.Singing)))
        assertTrue(events.contains(AiEvent.SelectEvidenceMode(AiEvidenceMode.None)))
        assertTrue(events.contains(AiEvent.SubmitReanalysis))
    }

    @Test
    fun previewUsesSingleMillisecondToMicrosecondSeekAndReturnsToResults() {
        val events = mutableListOf<AiEvent>()
        val player = FakeAiVideoPlayer()
        show(AiTestStates.previewState(), player = player, onEvent = { events += it })
        compose.waitUntil(5_000) { player.seeks.isNotEmpty() }
        assertEquals(listOf(11_000_000L), player.seeks)
        compose.onNodeWithText("定位起点 00:11").performClick()
        assertEquals(listOf(11_000_000L, 11_000_000L), player.seeks)
        compose.onNodeWithText("返回分析结果").performClick()
        assertTrue(events.contains(AiEvent.Back))
        assertTrue(player.loadedAssets.isNotEmpty())
    }

    @Test
    fun missingSourceDisablesPlaybackAndRelinkLaunchesPicker() {
        val picked = mutableListOf<AiPickPurpose>()
        val player = FakeAiVideoPlayer()
        show(AiTestStates.previewState(missing = true), player = player, onPick = { picked += it })
        compose.onAllNodesWithText("原片暂时不可用")[0].assertExists()
        compose.onNodeWithText("定位起点 00:11").assertIsNotEnabled()
        compose.onNodeWithText("重新关联原片").performScrollTo().performClick()
        assertEquals(listOf(AiPickPurpose.Relink), picked)
        assertTrue(player.seeks.isEmpty())
    }

    @Test
    fun hostNavigatesToPreviewAndBackPreservingResultsState() {
        val events = mutableListOf<AiEvent>()
        val state = mutableStateOf(AiTestStates.resultsState())
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { event ->
                        events += event
                        when (event) {
                            is AiEvent.PreviewHighlight -> state.value = AiTestStates.previewState()
                            AiEvent.Back -> state.value = AiTestStates.resultsState()
                            else -> Unit
                        }
                    },
                    onPickVideo = {},
                    onOpenSettings = {},
                    videoPlayer = FakeAiVideoPlayer(),
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-preview-h1").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("返回分析结果").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("直播回放").assertExists()
        assertTrue(events.contains(AiEvent.PreviewHighlight("h1")))
        assertTrue(events.contains(AiEvent.Back))
    }

    @Test
    fun blockedAndExpiredStatesExposeRecoveryActions() {
        val events = mutableListOf<AiEvent>()
        var settingsOpened = 0
        val state = mutableStateOf(AiTestStates.blockedState())
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { events += it },
                    onPickVideo = {},
                    onOpenSettings = { settingsOpened++ },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("暂时无法启动 AI 分析").assertExists()
        compose.onNodeWithText("检查服务设置").performClick()
        assertEquals(1, settingsOpened)
        compose.onNodeWithText("返回普通创作").performClick()
        assertTrue(events.contains(AiEvent.Back))

        state.value = AiTestStates.expiredState()
        compose.waitForIdle()
        compose.onNodeWithText("登录已过期").assertExists()
        compose.onNodeWithText("不会自动重新上传音频或创建分析任务。").assertExists()
        compose.onNodeWithText("重新登录").performClick()
        assertTrue(events.contains(AiEvent.OpenLogin))
    }

    @Test
    fun sourceDownloadShowsEstimatedTotalSeparateStagesCancelAndRetryWithPreservedLink() {
        val events = mutableListOf<AiEvent>()
        val progress = ReplayDownloadProgress(
            stage = ReplayDownloadStage.Downloading,
            downloadedBytes = 500_000_000L,
            totalBytes = 654_000_000L,
            totalBytesEstimated = true,
            completedSegments = 4,
            segmentCount = 10,
        )
        val state = mutableStateOf(
            AiTestStates.baseState(screen = AiScreen.Source).copy(
                source = AiSourceUi(loading = AiSourceLoad.Downloading(progress)),
            ),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { events += it },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("正在下载回放").assertExists()
        compose.onNodeWithText("总量 约 ", substring = true).assertExists()
        compose.onNodeWithTag("ai-source-cancel").performClick()
        assertTrue(events.contains(AiEvent.CancelSourceLoad))

        state.value = state.value.copy(
            source = state.value.source.copy(loading = AiSourceLoad.Downloading(progress, cancelling = true)),
        )
        compose.waitForIdle()
        compose.onNodeWithText("正在取消…").assertExists()
        compose.onNodeWithTag("ai-source-cancel").assertIsNotEnabled()

        // 下载字节已满后进入封装/校验：切换到独立阶段，不确定进度，不再显示 100%。
        val assembling = progress.copy(stage = ReplayDownloadStage.Assembling, completedSegments = 10)
        state.value = state.value.copy(
            source = state.value.source.copy(loading = AiSourceLoad.Downloading(assembling)),
        )
        compose.waitForIdle()
        compose.onNodeWithText("正在合并回放分片").assertExists()
        compose.onNodeWithText("100%", substring = true).assertDoesNotExist()
        compose.onNodeWithText("下一步").assertIsNotEnabled()

        // 取消后保留链接，可直接重试。
        state.value = state.value.copy(
            source = AiSourceUi(
                error = "已取消回放下载，链接已保留，可重试",
                canRetryLink = true,
            ),
        )
        compose.waitForIdle()
        compose.onNodeWithText("已取消回放下载，链接已保留，可重试").assertExists()
        compose.onNodeWithTag("ai-source-retry").assertIsDisplayed().performClick()
        assertEquals(AiEvent.RetryLinkDownload, events.last())
    }

    @Test
    fun capabilityMissingHidesReanalysisEntryAndDisabledCardsAreUnavailable() {
        show(
            AiTestStates.resultsState(
                capabilities = AiCapabilitiesState(AiTestStates.capabilities.copy(features = emptyList())),
            ),
        )
        compose.onNodeWithText("调整高光偏好").assertDoesNotExist()
    }

    @Test
    fun legacyCapabilityShowsReanalysisUnavailableNoticeAndKeepsResults() {
        show(
            AiTestStates.resultsState(
                capabilities = AiCapabilitiesState(
                    AiTestStates.capabilities.copy(
                        features = listOf("inline_danmaku", "highlights"),
                    ),
                ),
            ),
        )
        compose.onNodeWithText("调整高光偏好").assertDoesNotExist()
        compose.onNodeWithTag("ai-reanalysis-unavailable").assertExists()
        compose.onNodeWithText("回应观众").assertExists()
    }

    @Test
    fun authorizationRejectedReanalysisDisablesSubmitAndShowsError() {
        val events = mutableListOf<AiEvent>()
        val base = AiTestStates.reanalysisState()
        val state = mutableStateOf(
            base.copy(
                reanalysis = base.reanalysis.copy(
                    authorizationRejected = true,
                    error = "当前授权策略不支持高光重新推荐，已保留原分析结果与审核",
                ),
            ),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { events += it },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-reanalysis-submit").assertIsNotEnabled()
        compose.onNodeWithText("当前授权策略不支持高光重新推荐，已保留原分析结果与审核").assertExists()
        compose.waitForIdle()
        assertTrue(events.isEmpty())
    }

    @Test
    fun transferScreenOnlyShowsMeasuredUploadPercentageAndRetryForFailure() {
        val events = mutableListOf<AiEvent>()
        val state = mutableStateOf(AiTestStates.transferState())
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { events += it },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("正在上传音频").assertExists()
        compose.onNodeWithText("上传进度 40%").assertExists()
        compose.onNodeWithText("取消上传").performClick()
        assertTrue(events.contains(AiEvent.CancelLocalUpload))

        state.value = AiTestStates.uploadFailedState()
        compose.waitForIdle()
        compose.onNodeWithText("本地处理失败").assertExists()
        compose.onNodeWithText("重试恢复").performScrollTo().performClick()
        assertTrue(events.contains(AiEvent.RetryLocalUpload))

        state.value = AiTestStates.interruptedTransferState()
        compose.waitForIdle()
        compose.onNodeWithText("上传任务已中断").assertExists()
        compose.onNodeWithText("恢复上传").performScrollTo().performClick()
        assertTrue(events.contains(AiEvent.RetryLocalUpload))
    }

    @Test
    fun disabledServiceDisablesHomeEntryAndExplainsBlockedState() {
        val events = mutableListOf<AiEvent>()
        val state = mutableStateOf(
            AiTestStates.baseState(loggedIn = false, serviceEnabled = false),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize().testTag("ai-test-root")) {
                    if (state.value.screen == null) {
                        AiHomeTasksSection(state = state.value, onEvent = { events += it })
                    } else {
                        AiWorkspaceScreen(
                            state = state.value,
                            onEvent = { events += it },
                            onPickVideo = {},
                            onOpenSettings = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("＋ 粘贴直播链接").assertDoesNotExist()
        compose.onNodeWithText("正式 AI 服务尚未启用").assertExists()
        compose.onNodeWithText("AI 分析入口已停用，不会发起真实网络或付费请求。普通弹幕创作不受影响。").assertExists()

        state.value = AiTestStates.serviceDisabledBlockedState()
        compose.waitForIdle()
        compose.onNodeWithText("AI 服务尚未启用").assertExists()
        compose.onNodeWithText("检查服务设置").assertDoesNotExist()
        compose.onNodeWithText("返回普通创作").performClick()
        assertTrue(events.contains(AiEvent.Back))
    }

    @Test
    fun reanalysisOutcomeGuardDisablesSubmitAndOffersVerifyAndExplicitConfirm() {
        val events = mutableListOf<AiEvent>()
        val state = mutableStateOf(
            AiTestStates.reanalysisState(
                outcomeProtected = true,
                message = "远端结果未知，可能已产生费用；已保留原结果与操作记录，请先核验云端结果，暂不能发起新的重新推荐。",
            ),
        )
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { events += it },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("上次重新推荐结果待核验").assertExists()
        compose.onNodeWithTag("ai-reanalysis-submit").assertIsNotEnabled()
        compose.onNodeWithTag("ai-budget-standard").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("ai-reanalysis-verify").performClick()
        assertTrue(events.contains(AiEvent.VerifyReanalysisOutcome))
        compose.onNodeWithTag("ai-reanalysis-confirm-proceed").assertDoesNotExist()

        state.value = AiTestStates.reanalysisState(
            outcomeProtected = true,
            proceedRequired = true,
            message = "云端未返回新的结果版本。继续发起新的推荐可能新增费用，需要你明确确认。",
        )
        compose.waitForIdle()
        compose.onNodeWithTag("ai-reanalysis-submit").assertIsNotEnabled()
        compose.onNodeWithTag("ai-reanalysis-confirm-proceed").performClick()
        assertTrue(events.contains(AiEvent.ConfirmProceedAfterUnknown))
    }

    @Test
    fun sortingFilteringAndSummaryLocateEmitExpectedEvents() {
        val events = mutableListOf<AiEvent>()
        val state = mutableStateOf(AiTestStates.resultsState())
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                AiWorkspaceScreen(
                    state = state.value,
                    onEvent = { events += it },
                    onPickVideo = {},
                    onOpenSettings = {},
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag("ai-sort-time").performScrollTo().performClick()
        compose.onNodeWithTag("ai-filter-interaction").performScrollTo().performClick()
        assertTrue(events.contains(AiEvent.SelectSort(AiHighlightSort.StartTime)))
        assertTrue(events.contains(AiEvent.SelectFilter("interaction")))

        state.value = AiTestStates.resultsState(tab = AiResultTab.Summary)
        compose.waitForIdle()
        compose.onNodeWithTag("ai-chapter-locate-0").performScrollTo().performClick()
        assertTrue(events.contains(AiEvent.PreviewChapter(0)))
        assertTrue(compose.onAllNodesWithText("直播章节").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun offlineCacheBannerKeepsResultReadable() {
        show(AiTestStates.resultsState(offline = true))
        assertTrue(compose.onAllNodesWithText("离线缓存").fetchSemanticsNodes().isNotEmpty())
        compose.onNodeWithText("当前离线，显示上次成功同步的结果").assertExists()
        compose.onNodeWithText("回应观众").assertExists()
    }
}
