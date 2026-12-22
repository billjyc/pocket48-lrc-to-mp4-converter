# AI 幂等与防重复计费验证（#152 专项 D）

- 零真实付费：本轮未调用任何真实 ASR / LLM、未使用生产凭据、未访问生产数据库或 OSS、未上传真实用户音频。
- 全部为 JVM 单元测试 + Fake/Mock 仓储/HTTP/上传协调器（`ScriptedAiMobileApi`、`FakeAiRepository`、`FakeAiAudioUploads`、`FakeAiOssClient`）；Mock 计数只证明客户端与协议没有重复创建/上传，**不等价于真实供应商计费流水**。
- 后端代码本轮未修改。
- 真实供应商计费与生产数据库对账：**BLOCKED**（按范围禁止）。
- 隔离环境端到端（Android 测试客户端 → 本地隔离 API → 临时数据库 → 模拟 Worker → Fake ASR/LLM → 结果恢复）：本轮未搭建独立 Python 进程链路。后端测试依赖离线不可解析（`uv run --offline pytest` 缺 fastapi 等缓存包），因此：Android 侧完整 Fake/Mock 链路 **PASS**；跨进程后端端到端 **NOT TESTED（环境/范围）**。

## 一、Android 与后端契约核查（D2，静态审查，不修改后端）

| 契约项 | Android 实现 | 后端实现（`src/pocket48_summarizer/mobile/api.py`） | 结论 |
| --- | --- | --- | --- |
| `Idempotency-Key` | `HttpAiMobileApi` 校验并写入 `Idempotency-Key` 头；非法键直接 `InvalidRequest` | `Header(alias="Idempotency-Key", min_length=1, max_length=128, pattern=r"^[!-~]+$")`，重复/非法请求 422 | 一致 |
| 上传授权/完成/放弃 | `POST /uploads/audio`、`POST /uploads/audio/{id}/complete`、`DELETE /uploads/audio/{id}` | 同名路由；grant 需 `Idempotency-Key` 并按用户隔离 | 一致 |
| 创建分析任务 `jobId` | `POST /analysis-jobs`（需幂等键；保存冻结请求快照；响应丢失/超时/网络失败进入未知） | `POST /analysis-jobs` 需 `Key`，`repo.create(user, key, ...)`，单任务门禁可配置 | 一致 |
| 状态/结果只读 | `GET /analysis-jobs/{id}`、`GET /analysis-jobs/{id}/result` | 同名路由按 `user` 作用域读取 | 一致 |
| 重试/取消/高光重分析 | `POST /analysis-jobs/{id}/retry`、`/cancel`、`/highlight-runs`（需幂等键） | 同名路由均按 `user + id` 与 `Key` 执行 | 一致 |
| 账号/服务端作用域 | `AiAccountScope(server, username)` 贯穿凭据、上传任务、绑定、快照、片段队列、任务中心 | `owner` 依赖按用户隔离；`repo` 所有操作带 `user` | 一致（本轮仅静态核对） |
| 冻结请求参数 | 上传任务持久化 `createRequestSnapshot` 与原始幂等键；未知状态仅同键同请求 `resume` | 同 `Idempotency-Key` 重放按幂等记录返回原任务；不同参数同键由服务端冲突处理 | 一致；Android 端禁止借改参数绕开未知任务 |
| `createOutcomeUnknown` / `remote_outcome_unknown` | `AiAudioUploadCoordinator` 持久化 `createOutcomeUnknown`、`NeedsVerification`；`AiRecoveryRules` 统一判定 | 后端未知/中止状态由任务状态与幂等记录表达 | 本批未发现 Android 侧绕过路径 |
| 预算账本 | Android 仅展示/遵守预算相关服务端能力，不在本地伪造账本 | 后端测试覆盖预算门禁（`test_mobile_budget.py` 等，历史 CI 证据） | 静态一致；本轮未运行后端测试 |
| 上传与任务绑定 | `complete` 核验 `upload_id/size` 与授予一致；项目绑定按 scope + taskId | `complete` 校验上传对象并返回绑定结果 | 一致 |
| 本地持久化与恢复 | `AiUploadTaskStore` / `AiOperationJournal` / `AiProjectBindingStore` / `AiClipStores` 按 scope 隔离；损坏记录 fail-closed | 不依赖移动端本地存储 | 一致 |

后端可运行性问题（仅记录，不修改）：当前主机 `python3` 无 pytest；`uv run --offline` 因缓存缺少 pinned 依赖无法解析。历史后端完整测试（744 passed / 0 failed）来自既有 CI/阶段证据，非本轮重新执行。

## 二、防重复提交矩阵 D01–D25

计数口径：上传/创建/状态查询次数均为 Mock/Fake 实际调用计数；「新增任务数」为 Fake 存储创建记录数；「供应商/账本」为 Mock 模拟（真实调用次数 0）。

| 编号 | 场景 | 关键计数/断言 | 幂等键 | 最终客户端状态 | 结果 | 证据（JVM，除注明外） |
| --- | --- | --- | --- | --- | --- | --- |
| D01 | 打开任务中心 | 只读来源无 submit/restore/retry/cancel 副作用（`sideEffects=0`） | 不涉及 | 仅列表读取 | PASS | `TaskCenterDataSourcesTest`、`TaskCenterDataSourcesReviewFixTest`、`TaskCenterViewModelTest` |
| D02 | 打开 AI 任务详情 | `createdJobs` 与创建键集合不变 | 不新增 | 详情只读 | PASS | `AiWorkspaceViewModelTest.openingTaskFromCenterForKnownJob...` |
| D03 | 打开已完成分析结果 | 仅本地快照/只读展示，0 新建 | 不变 | Results/Partial | PASS | 同上 + `offlineCachedCompleteResultOpensReadOnlyAndNewAnalysisStaysGated` |
| D04 | 查看已知 `jobId` | 只读 `jobSnapshot`/必要时只读 `syncJob`，`createCalls=0` | 不变 | Running/Results | PASS | `knownJobIdRestoresWithoutExtractingOrCreating`、`openingTaskFromCenterForKnownJob...` |
| D05 | Activity 重建 | 状态恢复后 0 新提交 | 复用原键 | 恢复详情/结果 | PASS | `TaskCenterNavigationStateTest.stateRestoration...`（真机 Compose）、`savedStateRestoresJobAfterViewModelRecreation...`、`processRecreationRestoresRunningJob...` |
| D06 | App 进程终止后恢复 | 恢复后不自动 resume；`createdJobs` 为空或原任务不新增 | 保持原键 | Interrupted/NeedsVerification | PASS | `unknownCreateOutcomeRestoresAndResumesWithoutDuplicateCreation`、`processRecreationRestoresRunningJobAndResumesSyncAndPolling`；设备强杀历史证据 `AiClipRecoveryDeviceTest`（11:50 批次） |
| D07 | 网络断开后恢复 | 同步失败不触发提交；重连只同步 | 不变 | 离线缓存/只读 | PASS | `offlineCachedCompleteResultOpensReadOnly...`、`serviceDisabledGateBlocksEventsWithoutNetworkOrImport`、`handleSyncFailure` 相关既有用例 |
| D08 | 登录退出及重新登录 | 重新登录恢复同任务，0 重复上传/提取 | 原键 | 恢复原任务 | PASS | `expiredSessionReloginRestoresSameJobWithoutReuploading`、`differentAccountTaskVisibilityAndLogoutAreIsolatedImmediately` |
| D09 | A→B→A 快速切换 | 旧 A 迟到响应丢弃，最终展示最新 A；无跨账号新提交 | 新任务按新账号隔离 | 正确展示最新账号 | PASS | `TaskCenterViewModelTest.aToBToAQuickSwitch...`、`AiWorkspaceViewModelTest.activeToActiveAccountSwitch...`、`openingTaskDropsLateResponse...` |
| D10 | 服务端地址切换 | 作用域包含 server；不同 server 的凭据/任务/快照不可互用 | 按 scope 隔离 | 无旧服务数据 | PASS | `AiAccountScope` 作用域用例（`AiWorkspaceViewModelTest`/`TaskCenterViewModelTest` 使用不同 scope/地址）、`AiLocalStoresTest` |
| D11 | 创建请求送达前连接失败 | 进入未知保护，不自动重放 | 保留原键 | Interrupted/NeedsVerification | PASS | `unknownCreateOutcomeBlocksResubmitAndResumesWithSameKey`、`AiAudioUploadCoordinatorTest` 网络失败用例 |
| D12 | 服务端创建成功但响应丢失 | 恢复同 `jobId`、同键；`createCalls=2` 同键、新增任务 1 | 同键 | Completed 原任务 | PASS | `serverCreatedJobWithLostResponseRecoversSameJobUsingSameKey`、`unknownCreateOutcome...` |
| D13 | 创建请求超时 | 保持未知，forceNew 不能绕过 | 原键 | Interrupted | PASS | `unknownCreateOutcomeBlocksResubmitAndResumesWithSameKey` |
| D14 | 核验请求再次超时 | 连续两次核验超时：`createCalls` 递增但键集合=1、请求参数冻结原样、上传/提取各 1 次、记录仅 1 条 | 同键 | 仍 NeedsVerification | PASS（本轮新增） | `repeatedVerificationTimeoutsKeepUnknownOutcomeFrozenKeyAndOriginalRequest` |
| D15 | 同一按钮连续点击 | 重复 submit 返回同一任务，无新增创建 | 同键 | 同任务 | PASS | `duplicateSubmitReusesActiveAndCompletedTaskWithoutDuplicateJob`、`AiWorkspaceViewModelTest` 确认双击用例、`D3AiRecoveryUiTest` |
| D16 | 同一请求并发提交 | 并发 5 次仅 1 任务/1 操作/1 创建 | 去重同键 | 单任务 | PASS | `concurrentSameRequestSubmitGatedOnStoreList...`/`storeSave...`、`multipleConcurrentSameRequestSubmitsCreateOnlyOneTaskAndOperation`、`duplicateConcurrentSubmissionReusesSameKey`、`submitWhileResumeInFlight...` |
| D17 | 同幂等键不同请求参数 | 待核验任务下改参数 `forceNew=true` 被 `create_pending_verification` 拒绝；核验始终复用冻结原请求 | 同键 | 拒绝新任务/保持原任务 | PASS（本轮新增） | `repeatedVerificationTimeoutsKeepUnknownOutcomeFrozenKeyAndOriginalRequest` |
| D18 | 已知 `jobId` 但本地快照缺失 | 仅前台只读 `syncJob`，不调用创建/提交 | 不变 | 同步/加载态 | PASS（代码审查 + 既有只读同步测试） | `AiWorkspaceViewModel.openTaskFromCenter` 分支 + `AiWorkspaceViewModelTest` 只读同步用例 |
| D19 | 原始请求冻结参数丢失 | 记录损坏/快照无效 fail-closed，不重发新键 | 不生成新键 | 拒绝并提示 | PASS | `corruptTaskRecordBlocksDuplicateCreationAndRecovery`、`unreadableGuardRecordFailsClosed...` |
| D20 | 上传身份与项目绑定不一致 | 上传完成校验 `upload_id/size`；绑定/项目不匹配不继承、不创建 | 不变 | 失败/拒绝恢复 | PASS | `completeObjectMismatchFailsWithoutCreatingJobAndReplayDoesNotRePut`、`switchingFromTaskAToCancelledTaskBNeverResubmitsTaskARequestOrInheritsContext`、`AiProjectBindingStoreTest` |
| D21 | 旧账号异步回调迟到 | 账期/导航代次丢弃旧响应与旧确认 | 不影响新账号 | 新账号状态纯净 | PASS | `activeToActiveAccountSwitchDiscardsLateRestoreResponse...`、`accountSwitchClearsVisibleStateAndLateResponseCannotPolluteNewAccount`、`verifyConfirmationInvalidAfterTaskSwitchAndDoubleConfirmOnlyRunsOnce` |
| D22 | 结果版本发生变化 | 旧版响应不覆盖新版；重分析门禁随版本更新 | 不新建分析 | 展示新版本/守卫 | PASS | `lateOldSnapshotCannotOverwriteNewerResultVersion`、`partialFailurePreservesSummaryRetryUpdatesToV2...`、`verificationFindingNewResultVersionClearsReanalysisGuard` |
| D23 | AI 服务关闭 | 能力门禁阻止上传/分析且不发网络请求；本地已有终态结果仍只读展示 | 不提交 | 受限/只读 | PASS | `disabledCapabilitiesBlockAnalysisWithoutCreatingTask`、`serviceDisabledGateBlocksEventsWithoutNetworkOrImport`、`offlineCachedCompleteResultOpensReadOnly...` |
| D24 | AI 片段重新导出 | 打开片段队列仅 `restore`；重试只重试符合条件片段，不再发起 AI 分析 | 不涉及 | 队列恢复/重试 | PASS | `AiClipExportCoordinatorTest`、`AiClipBatchExportDeviceTest`（本轮真机）、`OpenTaskFromCenter(openClipQueue)` 用例 |
| D25 | 已取消/已失败/未知任务重新进入 | 取消无权威请求拒绝重提；失败不自动提交；未知仅确认后同键核验 | 原键/无键拒绝 | 明确状态 | PASS | `cancelledTaskWithoutAuthoritativeRequestRefusesResubmit`、`switchingFromTaskAToCancelledTaskB...`、`nonRetryableUploadFailureDoesNotAutoSubmitNewTask`、`pendingCreateRequiresExplicitCostConfirmationAndBindsTaskIdentity` |

### 计数口径说明

| 指标 | 本轮证据 |
| --- | --- |
| 上传请求次数 | `RecordingUploads`/`FakeAiAudioUploads`/`ScriptedAiMobileApi` 实际调用计数；同任务核验不新增上传 |
| 创建分析 HTTP 请求次数 | `ScriptedAiMobileApi.createCalls`；打开/恢复/切号/重建 0；未知核验只同键重放 |
| 状态查询次数 | `statusCalls`/`syncJob` 计数；已知 jobId 有本地快照时为 0，无快照时仅只读同步 |
| 后端实际新增任务数 | Fake 存储 `createdJobs`/记录数：同任务始终 1 |
| 模拟 ASR/LLM 请求次数 | Fake 模拟供应商调用；真实调用 0 |
| 模拟账本变化 | 未连接真实账本；仅断言客户端未生成额外计费动作；真实计费验证 BLOCKED |
| 幂等键复用 | 核验/恢复严格复用原键；拒绝同键改个新键绕过的路径；D14/D17 断言键集合为 1 |

## 三、AI 账号隔离（D5）

| 数据/操作 | 隔离机制 | 验证（本轮） | 结果 |
| --- | --- | --- | --- |
| 任务列表 | `TaskCenterReadModel` 按活动账号 scope + 快照 `aiScope` 过滤；立即净化缓存 | `TaskCenterViewModelTest.accountFirstAndDelayedOldSnapshotNeverLeakIntoAnyIntermediateState`/`snapshotFirst...`/`resubscribeAfterAccountSwitch...`/`accountSwitchDuringFirstRead...`；真机 `TaskCenterNavigationStateTest.rapidAccountSwitchWithLateCallbacksNeverShowsForeignTasks...` | PASS |
| 上传状态 | `AiAudioUploadCoordinator` 任务记录与状态流按 scope 隔离 | `differentAccountTaskVisibilityAndLogoutAreIsolatedImmediately`、`newAccountCannotCancelOldAccountActiveTask`、`sameRequestForDifferentAccountCreatesIsolatedTaskAndIdempotencyKey` | PASS |
| 分析摘要/高光片段/结果 | `AiWorkspaceViewModel.applySession` 清空旧可见状态；迟到快照丢弃 | `accountSwitchClearsVisibleStateAndLateResponseCannotPolluteNewAccount`、`restoredReviewIsPreservedAcrossNewAiVersionAndAccountSwitchClearsIt`、`lateOldSnapshotCannotOverwriteNewerResultVersion` | PASS |
| 文件/素材地址 | 绑定按 scope；素材指纹校验；缺失素材不继承旧项目 | `projectBindingRestoresProjectIdForSameAccountWithoutNewTaskAndNeverLeaksToOtherAccount`、`switchingFromTaskAToCancelledTaskB...`、`AiProjectBindingStoreTest` | PASS |
| 任务详情 | 账号变化时 `TaskCenterViewModel` 清空选择/详情；`EditorScreen` 离开旧详情 | 真机 `TaskCenterNavigationStateTest.logoutAndExpiryWhileAiDetailShowsImmediatelyClearsContentAndReturnsToList`、`TaskCenterViewModelTest.switchingAccountClearsOldAccountDetailAndKeepsDeviceRows` | PASS |
| 导出队列 | AI 片段队列 Store 按 scope 读/写；项目批次按项目隔离 | `AiClipBatchExportDeviceTest`、`AiClipExportCoordinatorTest`、`ProjectExportCoordinatorTest.cancelOtherProject...`/`retryOtherProject...` | PASS |
| 对话框及待确认操作 | `RecoveryConfirmation` 绑定 `epoch + scope + taskId + navigation + kind` | `verifyConfirmationInvalidAfterTaskSwitchAndDoubleConfirmOnlyRunsOnce`、`D3AiRecoveryUiTest` | PASS |
| 导航目标 | 进入跨页前再次校验 scope；账号切换清理返回目标 | `openingTaskFromCenterRejectsAnotherAccountScopeWithoutClearingCurrentState`、`leavingTaskPageBeforeResponseDropsLateReadAndClearsConfirmation`、`TaskCenterNavigationStateTest` | PASS |
| 本地快照 | `AiSnapshotStore` 按 scope 存储；损坏隔离/fail-closed | `AiLocalStoresTest.snapshotStoreIsolatesAccountsAndHandlesCorruptFiles`、`snapshotAndBindingStoresNotifyAfterPersistAndRejectStaleSnapshotsConsistently` | PASS |
| 历史项目绑定 | 绑定记录 scope + taskId + projectId；缺绑定不猜测 | `AiProjectBindingStoreTest.fileStorePersistsBindingAcrossInstancesAndKeepsAccountsIsolated`、`AiWorkspaceViewModelTest` 绑定用例 | PASS |

覆盖场景核对：

| 场景 | 结果 | 证据 |
| --- | --- | --- |
| A 账号切换 B | PASS | 上述 `accountSwitch...`、`rapidAccountSwitch...`、`logoutAndExpiry...` |
| A→B→A 快速切换 | PASS | `aToBToAQuickSwitchRejectsFirstASessionLateResultAndClearsDetailOnLogout`、`activeToActiveAccountSwitch...` |
| 退出登录 | PASS | `logoutAndExpiryWhileAiDetailShowsImmediatelyClearsContentAndReturnsToList`、`differentAccountTaskVisibilityAndLogout...` |
| 登录失效（401/过期） | PASS | `expiredSessionReloginRestoresSameJobWithoutReuploading`、`unauthorized401ExpiresSession...`、`DefaultAiRepositoryTest` |
| 同一账号不同服务端 | PASS | scope 含 `AiServiceAddress`；`AiSessionJournalAndConsistencyTest`/`AiLocalStoresTest` 作用域用例 |
| 旧账号异步请求延迟完成 | PASS | `accountFirstAndDelayedOldSnapshot...`、`activeToActiveAccountSwitch...` |
| 页面重建期间账号变化 | PASS | `resubscribeAfterAccountSwitchDoesNotReplayOldAccountUiState`、`accountSwitchDuringFirstReadDiscardsOldScopeData` |
| AI 操作确认框打开期间账号变化 | PASS | `verifyConfirmationInvalidAfterTaskSwitchAndDoubleConfirmOnlyRunsOnce`（登出/切任务后迟到确认失效） |

结论：本轮测试未发现旧账号任务、摘要、素材、确认或导航短暂展示给其他账号的路径；`AiWorkspaceViewModel` 与 `TaskCenterViewModel` 的所有可见状态写入均按账号作用域和代次校验。真实登录态与真实服务端隔离依赖真实服务（本轮 BLOCKED/未调用）。

## Review Fix 01 补充（P2-02：隔离后端验证与 AI01–AI20 矩阵）

原“后端离线依赖缺失无法运行测试”已解决，但历史客户端/Mock 结论保留为历史证据，本轮新增独立执行结果如下：

- 隔离环境：`/tmp/pocket48-d3-04-review-python`（Python 3.12.12，`uv venv` + `requirements.lock` + `--no-deps -e`），未改系统 Python/正式环境/生产 `.env`；后端提交 `c3fc00c` 工作区干净、未修改后端生产代码。
- 后端完整 pytest：**775 passed / 3 skipped / 0 failed**（118.07s；临时 DATA_DIR/SQLite，provider 全 Fake/Mock/`httpx.MockTransport`；`evidence/review-fix-01/backend-isolated/pytest-full.log`）。
- 隔离端到端矩阵：正式 FastAPI 路由 + `MobileService`/`MobileRepository` + 临时 SQLite + 正式 `MobileWorker` + Fake ASR/LLM（AI19/20 用真实 `MobileAnalysis` + `httpx.MockTransport`）：
  - 覆盖 AI01–AI20（AI20 拆预算不足与一次性授权两行）共 **21 行 PASS**，逐行 HTTP 创建/查询次数、DB 新增 Job/upload 复用/jobId 复用、幂等键、冻结参数、Fake ASR/LLM 调用次数、账本 reserved/spent/unknown、是否自动重放、最终状态均记录于 `evidence/review-fix-01/backend-isolated/ai-matrix.log` 与 `ai-matrix.json`。
  - 关键结果：同键/并发/响应丢失/再次超时均 1 Job；同键不同参数 409；重开/API重启/Worker重启/登出重登/A→B→A 切换/旧 token 迟到均不新建、不泄露；AI19 结果未知仅调用 1 次 ASR、`unknown_micros=1,440,000`、无自动重放；AI20 预算不足零供应商调用、`budget_exceeded`；一次性授权消费后第二任务 409 `one_job_limit_reached`。
- 边界：所有供应商调用均为模拟/Fake，**不等价真实供应商计费流水**；真实付费 0 元，真实计费流水 BLOCKED（按范围禁止）。物理 Android 客户端（adb reverse）与本地隔离 API 的跨进程联合执行 **NOT TESTED**；Android 客户端幂等/账号隔离由既有 JVM 测试覆盖，未绕过正式 HTTPS/作用域契约。
- 复现：`docs/management/d3-04/scripts/backend-isolated/run_isolated_backend_verification.sh`；详细说明 [backend-isolated-verification.md](backend-isolated-verification.md)。
