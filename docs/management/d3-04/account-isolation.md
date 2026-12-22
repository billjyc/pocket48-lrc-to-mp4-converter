# 账号隔离专项（#152 / #146 / #151）

- 对应需求：#146 统一任务只读模型与账号隔离；#152 专项 D5；#151 AI 面板/结果联动账号隔离。
- 本轮执行：JVM 全量（含账号/作用域/迟到响应用例）、真机 `TaskCenterNavigationStateTest`/`D3AiRecoveryUiTest`/`D3AiRecoveryUiTest` 等（见 [test-results.md](test-results.md)）。
- 真实登录态与真实服务端数据隔离：不调用真实服务（范围禁止）；以作用域模型、Fake/Mock 与本地持久化测试验证。

## 隔离边界

| 数据/能力 | 归属与隔离实现 | 关键验证 | 结果 |
| --- | --- | --- | --- |
| 任务列表 | `TaskCenterReadModel` 按活动 `AiAccountScope(server, username)` 过滤；快照带 `aiScope`；`TaskCenterViewModel` 在生成每个 UiState 前按完整作用域净化缓存；订阅按 `flatMapLatest`/代次隔离 | `TaskCenterViewModelTest.accountFirstAndDelayedOldSnapshotNeverLeakIntoAnyIntermediateState`、`snapshotFirstAndDelayedAccountChangeDropsNewScopeRowsUntilAccountArrives`、`resubscribeAfterAccountSwitchDoesNotReplayOldAccountUiState`、`accountSwitchDuringFirstReadDiscardsOldScopeData`；真机 `TaskCenterNavigationStateTest.rapidAccountSwitchWithLateCallbacksNeverShowsForeignTasksAndKeepsDeviceRows` | PASS |
| 任务详情 | 切换/过期/退出立即清空旧 AI 选择与详情；`EditorScreen` 观察清除后离开详情/成片并清理返回目标 | `TaskCenterViewModelTest.switchingAccountClearsOldAccountDetailAndKeepsDeviceRows`；真机 `TaskCenterNavigationStateTest.logoutAndExpiryWhileAiDetailShowsImmediatelyClearsContentAndReturnsToList` | PASS |
| 上传状态与任务记录 | `AiAudioUploadCoordinator` 记录/状态流按 scope；旧账号任务不可被新账号取消或恢复 | `AiAudioUploadCoordinatorTest.differentAccountTaskVisibilityAndLogoutAreIsolatedImmediately`、`newAccountCannotCancelOldAccountActiveTask`、`sameRequestForDifferentAccountCreatesIsolatedTaskAndIdempotencyKey` | PASS |
| 分析结果/摘要/高光审核 | `AiWorkspaceViewModel.applySession` 清理旧账号可见状态；旧响应/旧快照/迟到确认按代次丢弃；审核记录按 scope + jobId | `AiWorkspaceViewModelTest.accountSwitchClearsVisibleStateAndLateResponseCannotPolluteNewAccount`、`restoredReviewIsPreservedAcrossNewAiVersionAndAccountSwitchClearsIt`、`lateOldSnapshotCannotOverwriteNewerResultVersion`、`openingTaskFromCenterRejectsAnotherAccountScopeWithoutClearingCurrentState` | PASS |
| 本地快照 | `AiSnapshotStore` 以 scope 分区持久化；损坏文件隔离并 fail-closed；通知按 scope | `AiLocalStoresTest.snapshotStoreIsolatesAccountsAndHandlesCorruptFiles`、`snapshotAndBindingStoresNotifyAfterPersistAndRejectStaleSnapshotsConsistently`、`AiOperationRestartPersistenceTest` | PASS |
| 历史项目绑定 | 绑定记录包含 scope、taskId、operationId、projectId；缺绑定不猜测，不继承旧项目 | `AiProjectBindingStoreTest.fileStorePersistsBindingAcrossInstancesAndKeepsAccountsIsolated`、`AiWorkspaceViewModelTest.projectBindingRestoresProjectIdForSameAccountWithoutNewTaskAndNeverLeaksToOtherAccount`、`switchingFromTaskAToCancelledTaskBNeverResubmitsTaskARequestOrInheritsContext` | PASS |
| 导出队列 | AI 片段队列按 scope 读取/保存/重试；项目批次按 projectId 隔离 | `AiClipStoresTest`/`AiClipExportCoordinatorTest`、`ProjectExportCoordinatorTest.cancelOtherProjectDoesNotAffectRunningBatch`、`retryOtherProjectWhileRunningRejectedWithoutOrphanPending` | PASS |
| 对话框/待确认 | `RecoveryConfirmation` 绑定 epoch/scope/taskId/navigation/kind；账号切换、登出、退出页面、切任务立即失效；双击只执行一次 | `AiWorkspaceViewModelTest.verifyConfirmationInvalidAfterTaskSwitchAndDoubleConfirmOnlyRunsOnce`；真机 `D3AiRecoveryUiTest` | PASS |
| 导航目标 | 打开跨页前校验 scope 与任务身份；账号变化时清理目标并回到安全落点 | `AiWorkspaceViewModelTest.leavingTaskPageBeforeResponseDropsLateReadAndClearsConfirmation`、`openingTaskFromCenterDropsLateResponseFromPreviousTaskAndSupportsRapidTaskSwitch`、真机 `TaskCenterNavigationStateTest` | PASS |
| 文件/素材地址 | 结果打开前按权限/任务检查；素材不回退到旧账号文件；`checkTaskVideo` 区分缺失/权限/未知 | `TaskCenterScreenTest.deletedMediaStoreResultIsDetectedWithoutOpeningAPlayer`、`GalleryViewModelTest`、`AiWorkspaceViewModelTest` 素材缺失用例（`coldStartRestoresSourceDisplayNameWhenOriginalAssetIsUnavailable`、`offlineCacheAndMissingSourceKeepResultsButRequireFingerprintToRelink`） | PASS |
| 凭据与登录态 | 凭据按 scope（含服务地址）存储；401/过期只对原账号恢复原任务；不泄露旧账号标题/计数 | `DefaultAiRepositoryTest.loginStoresCredentialsQueriesCapabilitiesAndLogoutClearsEverything`、`unauthorized401ExpiresSessionAndSameAccountResumesPendingCreateWithSameKey`、`localExpiryBlocksRequestsWithoutCallingServer`、`restoreSessionLoadsActiveCredentialsAndExpiresStaleOnes` | PASS |

## 场景覆盖

| 场景 | 结果 | 说明 |
| --- | --- | --- |
| A 账号切换 B 账号 | PASS | 同上；旧任务/详情/确认立即失效，设备级任务仍保留 |
| A→B→A 快速切换 | PASS | 旧 A 第 1 次异步结果丢弃；最终展示最新 A |
| 退出登录 | PASS | 清空旧账号详情/操作/返回栈；无旧标题 |
| 登录失效 | PASS | 过期状态只留通用登录提示；同账号重新登录恢复原任务不重复上传/创建 |
| 同一账号不同服务端 | PASS | `AiServiceAddress` 参与 scope；不同服务端凭据/任务/快照隔离 |
| 旧账号异步请求延迟完成 | PASS | 代次 + scope 双重校验后丢弃 |
| 页面重建期间账号变化 | PASS | 订阅重建不重放旧账号缓存 |
| AI 操作确认框打开期间账号变化 | PASS | 确认令牌随 scope/epoch 失效 |

## 结论与限制

- 未发现旧账号数据短暂展示给其他账号的路径；所有测试断言切换过程中间发射也不包含旧账号行。
- 限制：本轮未连接真实后端账号系统；真实登录态、服务端数据分区与跨设备行为属于真实环境验证范围（BLOCKED/未授权）。
