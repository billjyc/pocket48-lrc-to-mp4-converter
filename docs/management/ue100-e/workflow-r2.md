# R2 AI 完整工作流验收

## 1. 环境与边界

- 使用 Debug Fake（`AI_USE_FAKE=true`）与本地脚本化/受控仓储；未联网调用真实 ASR/LLM/OSS。
- **真实付费 AI 云端链路（真实上传、真实 ASR/LLM、真实计费）：BLOCKED**（按任务要求未经单独明确授权禁止上传真实用户素材、调用真实付费服务、消耗生产账号额度）。
- 模拟与真实记录严格分离：本文全部为模拟/Fake/本地夹具结果，不计作真实生产验收。

## 2. 15 项重点验证对照

| # | 验证点 | 结果 | 本轮证据 |
|---|---|---|---|
| 1 | 未登录不能上传 | PASS | JVM `AiWorkspaceViewModelTest.loggedOutUserCanLoadLocalAssetButNeverUploadsOrCreatesJob`；`AiWorkspaceScreenTest` 登录/未登录状态 26/26 通过 |
| 2 | 未授权不能上传 | PASS | JVM `consentDefaultsUncheckedAndRejectingAuthorisationCreatesNoTask`；`AiWorkspaceScreenTest.consentRequiresExplicitAgreementAndDanmakuIsOptional`、`consentConfirmedEnablesAnalysisButton` |
| 3 | 服务关闭不能提交 | PASS | JVM `serviceDisabledGateBlocksEventsWithoutNetworkOrImport`；`AiWorkspaceScreenTest` Blocked 页面 |
| 4 | 连续确认不重复创建任务 | PASS | JVM 既有 `activeTaskGuardPreventsCrossProjectOverwriteAndParallelTask` 等；设备 `AiPanelWorkflowTest.consentShowsScopeFeeOptionalDanmakuAndLocksDuplicateConfirmation`（15/15 全部通过） |
| 5 | 分析中可继续编辑其他项目 | PASS | JVM `activeTaskGuardPreventsCrossProjectOverwriteAndParallelTask`；`AiPanelWorkflowTest.foreignProjectTaskIsHiddenAndOwnTaskReturnsAfterSwitchingBack`、`switchingPanelsWhileTaskRunsKeepsProgressAndPlaybackWithoutReemittingEvents` |
| 6 | 后台完成不强制跳转其他项目 | PASS | JVM `EditorViewModelTest` OpenTarget/自动跳转撤销相关用例；`UnifiedWorkspaceTest.aiPanelCoversServiceLoginSourceTaskResultAndErrorStates`、`aiPanelIsolatesOtherProjectAccountAndUnboundTasksWithoutDisturbingCurrentProject` |
| 7 | 断网后可恢复 | PASS | 设备 `Ai02CacheAndAccountDeviceTest` 4/4（断网、恢复联网、离线缓存、版本不回退）；JVM `offlineCachedCompleteResultOpensReadOnlyAndNewAnalysisStaysGated` |
| 8 | 已缓存结果离线可读 | PASS | 设备 `Ai02CacheAndAccountDeviceTest`、`Ai02WorkspaceDeviceTest`（离线冷启动/上传恢复/缺失缓存显式失败）；JVM 离线缓存用例 |
| 9 | 旧状态不覆盖新状态 | PASS | 设备 `Ai02CacheAndAccountDeviceTest.newerVersionWinsAndStaleResponseDoesNotDowngradeCache`；JVM `lateOldSnapshotCannotOverwriteNewerResultVersion` |
| 10 | 部分失败可明确重试 | PASS | `AiWorkspaceScreenTest` partial/running 用例；`AiPanelWorkflowTest.partialFailureKeepsSummaryRetryGuardAndDoesNotAutoRetry`；设备 `Ai03CloseoutDeviceTest` 批量导出闭环通过 |
| 11 | UNKNOWN 不会自动重复计费 | PASS | JVM `unknownCreateOutcomeRestoresAndResumesWithoutDuplicateCreation`、`unknownReanalysisOutcomeProtectsAcrossExitReentryAndRecreation`、`unreadableGuardRecordFailsClosedWithoutNewOperationOrPaidRequest` |
| 12 | 已调整片段不被重新分析覆盖 | PASS | JVM `restoredReviewIsPreservedAcrossNewAiVersionAndAccountSwitchClearsIt`、`successfulReanalysisWithoutNewResultVersionKeepsPersistedGuard`；设备 `Ai03CloseoutDeviceTest` 审核调整 → 冷启动恢复 → 批量导出 |
| 13 | 同一推荐不能重复添加 | PASS | JVM `aiHighlightClipsDedupePreserveOriginalRangeAndSupportRestore`；设备 `ClipsPanelWorkflowTest.aiPanelAddsHighlightOnceAndDuplicateShowsInlineFeedback`（17/17 通过） |
| 14 | 账号切换后数据严格隔离 | PASS | 设备 `Ai02CacheAndAccountDeviceTest.persistentAccountsAreIsolatedAndReloginRestoresOwnCache`；JVM `activeToActiveAccountSwitchDiscardsLateRestoreResponseAndKeepsAccountsIsolated`、`legacyIndependentTaskRestoresReviewedAdjustmentsOnlyForOwnerWithoutUploadsOrCreation` |
| 15 | 导出失败后只重试失败项 | PASS | JVM `batchExportFailureKeepsSelectionClearsStaleHintsAndRecoversAfterRelink`、`batchExportMissingSourceRequiresRelinkAndSelectionChangeClearsError`；设备 `AiWorkspaceScreenTest.batchExportFailureStaysVisibleAtListBottomOnSmallLargeFontScreen` 等，`AiPanelWorkflowTest`/`ClipsPanelWorkflowTest` 通过 |

## 3. 完整流程链路

| 步骤 | 结果 | 证据 |
|---|---|---|
| 选择素材 | PASS | `AiWorkspaceScreenTest` Source/Login/Blocked；`Ai02WorkspaceDeviceTest` |
| 上传授权 | PASS（Fake） | `AiWorkspaceScreenTest.consent*`；`Ue100eUiEvidenceTest` 授权页截图；JVM `panelPrepareBindsProjectSnapshotAndRequiresExplicitConsentBeforeUpload` |
| 分析进度 | PASS（Fake） | `AiWorkspaceScreenTest.running*`/transfer；`Ue100eUiEvidenceTest` 进度截图；设备 `Ai02WorkspaceDeviceTest` |
| 后台运行 | PASS | `AiPanelWorkflowTest` 后台/切换面板；JVM `leavingPageKeepsTaskRunningAndResumeRestoresScreenAndSavedStateRestoresJob`、`processRecreationRestoresRunningJobAndResumesSyncAndPolling` |
| 分析完成查看摘要/章节/定位 | PASS | `AiWorkspaceScreenTest.resultsTabsSwitchBetweenHighlightsSummaryAndDanmuAndExposeReviewEntry`；`Ai02PreviewDeviceTest` 7/7；`Ue100eUiEvidenceTest` 结果页 |
| 高光审核/调整区间 | PASS（Fake） | `AiWorkspaceViewModelTest.reviewPersistsEditedRangeAdoptionAndRejectsInvalidInput`；`Ai03CloseoutDeviceTest`；`Ue100eUiEvidenceTest.ai-review` 截图 |
| 加入剪辑/混入手动片段/排序 | PASS | `ClipsPanelWorkflowTest` 17/17；`Ue06EndToEndFlowTest` 1/1；JVM `clipCrudMoveSelectionUndoAndConflictPersistInUserOrder` |
| 分别导出 / 合并导出 | PASS（本地真实编码） | `Ai03CloseoutDeviceTest` 真实导出两段；`Ue07ProjectExportDeviceTest` 7/7 合并/分别；产物见 R1 媒体验证表 |
| 相册查看 | PASS（MediaStore 发布） | `Ai03CloseoutDeviceTest` 对导出后相册文件抽检；`ExportHistoryScreenTest` 5/5 |

## 4. 未执行的真实服务验收步骤（需单独授权）

1. 使用独立测试账号与获授权的测试素材/直播链接，配置 `.aiint` 或独立调试服务地址。
2. 记录真实 OSS 授权与上传字节数、ASR/LLM 请求次数、费用策略与额度消耗。
3. 按授权 → 上传 → 进度 → 部分失败重试 → 结果审核 → 调整区间 → 批量导出 → 相册播放完整走查，并对服务端任务 ID、结果版本、幂等性保存脱敏日志。
4. 与本文模拟记录分开归档，不得将 Fake 结果写入真实生产验收。
