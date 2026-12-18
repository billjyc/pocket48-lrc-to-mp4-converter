package com.pockt48.lrc_to_cc_video.ui.ai

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.pockt48.lrc_to_cc_video.domain.ai.AiEvidenceMode
import com.pockt48.lrc_to_cc_video.domain.ai.AiHighlightSort
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiCapabilitiesState
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmaku
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiDanmakuItem
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiHighlightCategory
import com.pockt48.lrc_to_cc_video.domain.ai.model.AiReviewBudget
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
    ) {
        compose.setContent {
            LrcToCcVideoTheme(darkTheme = true) {
                Box(Modifier.fillMaxSize().testTag("ai-test-root")) {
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
        compose.waitForIdle()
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
        compose.onNodeWithText("登录").performClick()
        assertTrue(events.contains(AiEvent.ServerAddressChanged("https://analysis.example.com")))
        assertTrue(events.contains(AiEvent.UsernameChanged("viewer")))
        assertTrue(events.contains(AiEvent.PasswordChanged("example")))
        assertTrue(events.contains(AiEvent.StartLogin))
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
    fun resultsTabsSwitchBetweenHighlightsSummaryAndDanmuWithoutEditingCtas() {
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
        compose.onNodeWithText("原片暂时不可用").assertExists()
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
    fun capabilityMissingHidesReanalysisEntryAndDisabledCardsAreUnavailable() {
        show(
            AiTestStates.resultsState(
                capabilities = AiCapabilitiesState(AiTestStates.capabilities.copy(features = emptyList())),
            ),
        )
        compose.onNodeWithText("调整高光偏好").assertDoesNotExist()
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
                        AiHomeHeroCard(
                            state = state.value,
                            onEvent = { events += it },
                            onPickVideo = {},
                        )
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
        compose.onNodeWithText("＋ 粘贴直播链接").assertIsNotEnabled()
        compose.onNodeWithText("导入本地视频").assertIsNotEnabled()
        compose.onNodeWithText(
            "正式 AI 服务尚未获得启用授权，AI 分析入口已停用；未授权前不会发起真实 AI 网络请求。普通创作仍可使用。",
        ).assertExists()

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
