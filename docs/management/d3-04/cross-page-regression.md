# #152 跨页面完整业务验收（X1–X8 / B1–B5）

- 设备：HUAWEI NOH-AN00 / Android 12 / API 31 / HarmonyOS 4.2.0.196
- 本轮真机批次：
  - 主回归批次（21 类）：`TaskCenter*`、`D3CrossPageUiTest`、`D3RecoveryUiTest`、`D3AiRecoveryUiTest`、`ExportHistoryScreenTest`、`Ux05WorksEvidenceTest`、`AiHomeIntegrationTest`、`AiWorkspaceScreenTest`、`AiPanelWorkflowTest`、`VideoAssetPanelTest`、`ImportScreenTest`、`RenderTaskScreenTest`、`ProjectExportUiTest`、`D3TaskFoundationDeviceTest`、`ReplayResumeDeviceTest`、`SharedReplayDownloadDeviceTest`、`ReplayAssetReuseTest`、`ReplayNetworkMatrixDeviceTest` —— **128 项通过**（`evidence/test-logs/d3-04-device-regression.log`）。
  - 证据/恢复 UI 批次：`D3RecoveryUiTest`（含新增 360dp/2.0 字体用例）+ `D3CrossPageEvidenceTest`（4 张截图）—— **7 项通过**（`d3-04-ui-evidence.log`）。
  - 补充跨页 UI 批次：`MyTemplatesScreenTest`、`FullscreenPreviewZoomTest`、`ImportScreenHomeTemplatesTest`、`ImportScreenAccessibilityTest`、`RelinkSheetTest` —— **12 项通过**（`d3-04-ui-supplement.log`）。
- 截图（本轮真机采集）：`evidence/screenshots/11_home_task_dynamics.png`、`12_task_detail_actions.png`、`13_ai_verify_original_dialog.png`、`14_replay_reparse_required.png`。
- JVM 规则/状态与 UI 状态机用例见 [test-results.md](test-results.md)。

## B1 创作首页

| 验证点 | 结果 | 证据 |
| --- | --- | --- |
| 无任务首页不显示动态区域 | PASS | `D3CrossPageUiTest.homeDynamicsHidesWithoutTasksAndShowsSingleTaskOnly`（本轮新增） |
| 仅一条任务动态 / 超过两条最多展示两条 | PASS | 同上 + `homeDynamicsShowsOnlyTwoRowsAndOpensDetail` |
| 异常/待核验/进行中排序与去重 | PASS | `TaskActionRulesTest.homeHighlightsKeepOnlyActionableRowsOrdersByCenterRulesAndLimitsTwo`（JVM 本轮全量） |
| 首页进入任务详情 / 详情返回首页 / 进入完整任务中心 | PASS | `D3CrossPageUiTest.homeDynamics...`、`TaskCenterNavigationStateTest.directOpenedDetailReturnsToSourcePageAndRapidOpenBackStaysConsistent`（真机） |
| 账号切换后旧账号动态立即消失 | PASS | `TaskCenterViewModelTest.accountFirstAndDelayedOldSnapshot...`/`aToBToAQuickSwitch...` + 真机 `rapidAccountSwitchWithLateCallbacks...` |
| 无后台视频导出卡片 | PASS | `ExportHistoryScreenTest.runningExportIsNotShownInGalleryAndFailedShortcutRemainsAvailable`、`TaskCenterScreenTest.detailShows...NoFakeExportControls` |

## B2 作品库

| 验证点 | 结果 | 证据 |
| --- | --- | --- |
| 无作品仍能进入任务中心 | PASS | `ExportHistoryScreenTest.initialEmptyHistoryHidesSearchAndFiltersAndKeepsCreationEntry`、`taskCenterEntryIsVisibleEvenWhenWorksIsEmptyAndDisabledDuringExport`（真机本轮） |
| 搜索、筛选、排序 | PASS | `ExportHistoryScreenTest.searchWithoutMatchesShowsTheEmptyResult`/`filteredEmptyRecordsOfferViewAllAndPreserveMissingRecords`/`taskCenterRoundTripPreservesSearchFilterAndListAnchor` |
| 长列表滚动位置恢复 / 进入成片后返回原位置 | PASS | `ExportHistoryScreenTest.taskCenterRoundTripPreservesSearchFilterAndListAnchor`（Compose 锚点） |
| 作品重命名 / 分享 / 隐藏 / 删除 | PASS | `GalleryViewModelTest.hidingAnEntryLeavesThePublishedVideoAvailable`、`Ux05WorksEvidenceTest`、既有作品页用例（真机本轮重跑） |
| MediaStore 文件外部删除 | PASS | `TaskCenterScreenTest.deletedMediaStoreResultIsDetectedWithoutOpeningAPlayer`（真机本轮，真实创建后删除） |
| 文件读取权限失效 / 权限恢复后重新检查 | NOT TESTED（真实系统撤销未注入） | 代码路径：`TaskVideoAccess.Denied` → `result.video-denied`；`repeatOnLifecycle(RESUMED)` 重新执行 `checkTaskVideo`；语义断言未单独覆盖 Denied 夹具 |
| 文件失效筛选 | PASS | `ExportHistoryScreenTest.missingFilesAreGroupedAsIncompleteRecordsAndNeverSilentlyRemoved`、`filteredEmpty...` |

说明：本轮仅使用测试夹具/测试创建的作品执行删除、重命名、隐藏；未触碰用户已有作品。

## B3 任务中心

| 验证点 | 结果 | 证据 |
| --- | --- | --- |
| 全部/进行中/待处理/已结束筛选 | PASS | `TaskCenterViewModelTest.filtersUseRealBucketsAndAccountErrorsDoNotBecomeEmptyState`、`TaskCenterScreenTest.filterEmptyShowsViewAllAndEmitsFilterEvent`（真机） |
| 不同来源排序、时间、阶段；未知进度 | PASS | `TaskCenterViewModelTest.sortingPrioritizes...`、`TaskCenterScreenTest.listShowsRealStageStatusProgressReasonAndOrdersVerificationFirst`、`TaskCenterDataSourcesTest.replaySourceMapsUnknownAndEstimatedProgressWithoutTriggeringOperations` |
| 部分来源读取失败、空态、加载态、离线态 | PASS | `TaskCenterScreenTest.emptyStateAndSourceFailureAreDistinct`/`offlineLoadingExpiredAndStaleStatesAreVisible`、`TaskCenterViewModelTest.loadingAndOfflineStatesAreDistinctFromEmptyAndStaleSelectionIsReported` |
| 批量任务及子任务 | PASS | `TaskCenterDataSourcesTest.projectBatchSourceEnumeratesAllProjectsReadOnlyAndDistinguishesCorruptRecord`、`TaskCenterScreenTest.detailShowsSourceChildren...`、`TaskCenterNavigationDeviceTest.seededStoppedBatchOpensDetailFromRealListAndReturnsWithBack` |
| 文件删除及权限不足 | PASS（删除）/ NOT TESTED（真实权限撤销） | 删除：`TaskCenterScreenTest.deletedMediaStoreResult...`；权限分支同上 |
| 详情返回列表、直接进入详情返回来源、快速连点/重复返回、底栏切换残留导航 | PASS | `TaskCenterBackNavigationTest.detailBackRestoresFilterAndListAnchor`、`TaskCenterNavigationStateTest.directOpenedDetailReturnsToSourcePageAndRapidOpenBackStaysConsistent`、`TaskCenterNavigationStateTest.deletedSelectedTaskShowsInvalidDetailAndBackReturnsToList`、`TaskCenterNavigationDeviceTest.worksEntryOpensTaskCenterAndBackReturnsToWorks` |
| Activity 重建后的详情、选中任务、筛选恢复 | PASS | `TaskCenterNavigationStateTest.stateRestorationKeepsFilterSelectionAndBackTarget`（`StateRestorationTester`，真机） |
| 账号变化清理旧账号详情 | PASS | `TaskCenterNavigationStateTest.logoutAndExpiryWhileAiDetailShowsImmediatelyClearsContentAndReturnsToList`、`rapidAccountSwitchWithLateCallbacksNeverShowsForeignTasksAndKeepsDeviceRows` |

## B4 编辑器与任务中心联动

| 验证点 | 结果 | 证据 |
| --- | --- | --- |
| 查看下载任务不改变当前编辑项目 | PASS | `EditorScreen` 仅在当前项目来源匹配时进入视频面板，否则提示“原回放项目不是当前项目”；`EditorViewModelTest` 隔离/快速切换用例 |
| 查看导出任务不重置当前草稿 / 不修改未保存输入 | PASS | 任务详情为只读页面，动作回宿主重新校验；`TaskCenterNavigationStateTest` + `EditorViewModelTest` 草稿用例（JVM 全量） |
| 返回编辑器保持播放头、暂停状态 | PASS | 打开详情不触发 `EditorViewModel` 项目重载；`EditorPlaybackTest`、`PlaybackReviewRegressionTest`（JVM/历史设备）、`VideoAssetPanelTest`（真机本轮） |
| 任务属于其他项目明确提示 / 跨项目恢复需确认 | PASS | `EditorScreen` 跨项目确认弹窗 `task.project-switch.confirm` + `D3CrossPageUiTest.taskDetailEmitsRevalidatedActionAndShowsHostError` |
| 原项目删除安全提示 / 原素材失效重新关联 | PASS | `EditorViewModelTest` 项目删除/素材失效重关联用例、`RelinkSheetTest`（真机本轮） |
| 同名不同来源项目不误关联 | PASS | 任务/回放 ID 使用 `replay-<liveId>` 与项目 ID；`EditorViewModelTest.replayDownloadIsIsolatedToTheCurrentProject`、`rapidReplayProjectSwitchKeepsDownloadCardBoundToCurrentProject` |
| 详情不会自动创建业务任务 | PASS | 任务中心只读来源 `sideEffects=0`；`TaskActionRulesTest`；`AiWorkspaceViewModelTest.openingTaskFromCenter...` |

## B5 成片页面

| 来源 | 标题 | 可用操作 | 返回路径 | 播放行为 | 文件可用性 | 项目定位 | 结果 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 新导出成功 | `workspace_result_title` / `phase8_work_details` | 继续、分享、外部打开 | 返回/回首页 | 按原逻辑自动播放（`startPlayback`） | `checkTaskVideo` + `GalleryVideo` | 不涉及 | PASS（`ExportResultScreen` 既有实现 + `ExportResultScreen`/`Ux05` 用例） |
| 作品库历史成片 | `phase8_work_details` | 播放、分享、改名/隐藏/删除入口 | 返回作品 | 自动播放（Gallery 源） | 缺失/失效提示；不触发重做 | 不涉及 | PASS（`GalleryViewModelTest`、`ExportHistoryScreenTest`） |
| 任务中心结果 | `d3_task_result_task_title` | 返回任务详情；无“已保存/回首页”；不显示编辑引导 | 返回任务详情 | **不自动播放**，用户点击播放 | `TaskVideoAccess` 区分缺失/权限/未知；失效仅重新检查 | 不静默切换项目 | PASS（`D3CrossPageUiTest.taskOriginResultDoesNotAutoPlayOrShowNewExportSuccess` 本轮真机） |

验证：任务中心打开成片默认不自动播放（Compose 状态断言 + 代码 `initiallyPlaying=false`），失效引用不触发重新导出（`ExportResultScreen` 无重做按钮，动作仅检查/返回）。

## 遗留与限制

- 真机真实权限撤销（MediaStore 读取权限被系统/用户撤销后恢复）未注入，`TaskVideoAccess.Denied` 仅代码审查 + 既有语义映射，不标记为 PASS 的实际设备场景。
- 横屏布局与人工 TalkBack 走查见 [ui-accessibility.md](ui-accessibility.md)（部分 NOT TESTED）。
- 真实杀进程恢复沿用上一批次 `AiClipRecoveryDeviceTest`（11:50）证据，本轮未重复；其余 X7 场景已在本轮设备/JVM 重跑。
