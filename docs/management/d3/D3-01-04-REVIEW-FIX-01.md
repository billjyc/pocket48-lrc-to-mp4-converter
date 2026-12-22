# D3-01～D3-04 第一轮 Code Review Fix 报告

- 任务：GitHub #37 / #145 / #146 / #147 / #148 第一轮 Code Review Fix（4 个 P1 + 3 个 P2）
- 工作区：`pocket48-lrc-to-mp4-converter`，保留前两批未提交实现与原有未跟踪设计/管理文档
- 约束：未提前实施 #149/#150/#151；未新增历史数据库/全局任务调度器/底部导航；未修改 Python 后端与服务端协议；未调用真实付费 AI；未 Commit / Push / 建 PR / 关闭 Issue。

## 1. 本轮修复概述

本轮沿真实调用链逐项验证并修复以下问题：

1. **P1-01 导出归属与去重**：新增可持久化 `ExportSource` 来源身份（Single / ProjectBatch / AiClip / Unknown），贯穿 ExportPlan、ExportJournal、ExportCoordinator、项目批量与 AI 片段协调器；设备级单次导出来源只接受权威持久化 Single 记录，Journal 缺失/损坏/ID 不匹配时 fail-closed，不凭全局 ExportState 泄露任务。
2. **P1-02 AI 快照实时刷新**：为 `AiSnapshotStore` 与 `AiProjectBindingStore` 增加持久化成功后的 `changes` 通知（文件与内存实现一致），`AiAnalysisTaskSource` 合并上传状态与快照/绑定变更通知刷新；存储层补齐旧 revision/结果版本写入兜底。
3. **P1-03 账号隔离竞态**：重构 `TaskCenterViewModel` 为带会话净化缓存的只读状态机，在任何 UiState 发射前按完整 `AiAccountScope` 校验快照/行/错误/选择，账号变化立即清除缓存 AI 内容并保留设备任务；仅存在 UI 订阅时启动聚合，重新订阅不重放旧账号缓存。
4. **P1-04 AI 重试一致性**：调整 AI 片段 `retry` 先申请前台运行资格，再持久化并公开 Pending；拒绝/持久化失败/取消/worker 创建失败全部回滚并释放运行身份；worker 退出 finally 规范 Running/Pending 残留，防止无 worker 的永久 active 队列。项目批量现有路径验证无同类缺陷并补测试。
5. **P2-01 编码前台限制**：新增编码准入闸门 `ExportForegroundGate`，单次导出编码循环、系统撤销监听、编码完成/发布边界、Legacy 每帧提交、Media3 启动与进度循环统一使用准入；临时失焦/旋转仅挂起等待，后台/锁屏/用户取消立即中止；进度 UI ready 在运行身份切换时清理，UI 按任务身份重新上报，避免旧 ready 误放行。
6. **P2-02 主线程 IO 与重复读取**：任务来源注入 IO Dispatcher；Single 来源只在身份/终态变化重读 Journal，忽略进度心跳；ProjectBatch/AI 来源忽略无意义的进度刷新；TaskCenterViewModel 仅在任务中心页面订阅，离开后停止来源读取。
7. **P2-03 首次订阅丢更新**：移除 `emit(load()) + state.drop(1).collect` 模式，统一改为基于 StateFlow 当前值、`conflate().mapLatest` 与生成代次/取消保护的最新读取；AI 来源拆分持久化触发与实时进度映射，避免高频事件重复全量扫描磁盘。

## 2. 七项 Review 意见汇总表

| 编号 | 问题 | 根因 | 修复状态 | 回归测试 | 验证结果 |
| --- | --- | --- | --- | --- | --- |
| P1-01 | AI 导出归属与去重 | ExportPlan/Journal 缺少持久化来源身份，SingleExportTaskSource 仅凭 batchId/itemId 判断，且会直接暴露全局 ExportState 终态 | 已修复并验证 | `TaskCenterDataSourcesReviewFixTest.exportSourceDecodeKeepsLegacyCompatibilityAndSafeUnknown`、`singleExportSourceUsesPersistedIdentityAndFailsClosedWithoutAuthoritativeJournal`、`aiClipSourceIsAccountScopedAndDoesNotDuplicateDeviceSingleExport`；`ExportJournalTest.exportSourceIdentitySurvivesRoundTripAndLegacyRecordsDecodeCompatibly`；`ProjectExportCoordinatorTest.separateBatchExportsInOrderPersistsSnapshotsAndIsolatesPartialFailure`；`AiClipExportCoordinatorTest.retryDeniedByBusy...` 中的 Plan source 断言 | JVM 全通过；真机 `ExportJournalTest` 9/9 通过 |
| P1-02 | AI 快照实时刷新 | 任务中心只监听 `uploads.states`，云端状态/结果同步/绑定变化写入快照存储后无通知；存储层无旧版本写入兜底 | 已修复并验证 | `TaskCenterDataSourcesReviewFixTest.aiAnalysisRefreshesOnSnapshotChangesWithoutUploadStateChanges`、`aiAnalysisMergesBindingUpdateAndDeleteWithoutDuplicateRows`、`oldAccountSnapshotUpdatesDoNotPolluteCurrentAccountReadModel`；`AiLocalStoresTest.snapshotAndBindingStoresNotifyAfterPersistAndRejectStaleSnapshotsConsistently` | JVM 全通过；文件/内存存储行为一致测试通过；只读 Fake 的写/网络方法均抛错，观察过程无业务提交 |
| P1-03 | 账号隔离竞态 | `combine` 直接使用 snapshot.rows，账号状态先到或旧快照延迟、停止订阅后缓存重放时可能短暂/重新显示旧账号任务 | 已修复并验证 | `TaskCenterViewModelTest.accountFirstAndDelayedOldSnapshotNeverLeakIntoAnyIntermediateState`、`snapshotFirstAndDelayedAccountChangeDropsNewScopeRowsUntilAccountArrives`、`aToBToAQuickSwitchRejectsFirstASessionLateResultAndClearsDetailOnLogout`、`resubscribeAfterAccountSwitchDoesNotReplayOldAccountUiState`、`accountSwitchDuringFirstReadDiscardsOldScopeData` | 新测试对每个中间 UiState 断言，JVM 全通过；设备任务在所有切换场景保持可见 |
| P1-04 | AI 重试永久 Pending | `retry` 先把失败项改为 Pending 持久化/公开，再申请前台运行；被拒绝时留下无 worker 的 active 队列；worker 异常退出未规范残留 Running/Pending | 已修复并验证 | `AiClipExportCoordinatorTest.retryDeniedByBusyBackgroundAndLockKeepsFailedStateWithoutOrphanPending`、`retryPersistenceFailureAndCancellationReleaseForegroundRun`、`rapidDoubleRetryCreatesSingleWorkerAndRejectedRetryDoesNotAutoRunAfterRestart`；`ProjectExportCoordinatorTest.backgroundSessionDeniesRetryAndKeepsFailedQueueWithoutOrphanPending` | JVM 全通过；否定/后台/锁屏/写盘失败/取消/双击/重启场景队列保持失败且无孤儿运行身份 |
| P2-01 | 编码期间前台限制 | 运行中编码循环缺少准入检查；系统撤销依赖服务层；进度 UI ready 为全局布尔，可能被旧运行状态误放行 | 已修复，待设备验证 | `ExportForegroundSessionTest.admissionWaitsForTemporaryFocusLossAndRotationWithoutRecordingStop`、`admissionReturnsFalseOnBackgroundScreenOffAndUserCancelWhileWaiting`、`staleProgressReadyFromFinishedRunCannotAdmitNextRun`；设备回归 `ExportCoordinatorEngineTest` 14/14、`ExportCoordinatorGateTest` 11/11、`Phase105MediaSpecsDeviceTest` 1/1 | JVM 与真实编码引擎/规格设备回归通过；真机手动旋转/锁屏/分屏失焦与长任务交互仍建议第二轮真机专项确认 |
| P2-02 | 主线程磁盘读取 | TaskCenter 来源读取未显式切换 IO；SingleExportTaskSource 每个进度心跳都读 AtomicFile/JSON；EditorScreen 离开任务中心仍持续订阅 | 已修复并验证 | `TaskCenterDataSourcesReviewFixTest.singleJournalReadsOnInjectedIoAndIgnoresExportProgressHeartbeats`；`EditorScreen` 条件订阅；JVM 27+ 新测试 | 指定线程名验证日志读取在注入 IO Dispatcher；100 次进度心跳读取次数保持 1，终态仅 +1；取消订阅后不再读取 |
| P2-03 | 首次订阅丢失更新 | `emit(load(...))` 与 `state.drop(1)` 之间存在时间窗口，首次读取期间的状态变化可能被丢弃，旧读取可能晚完成 | 已修复并验证 | `TaskCenterDataSourcesReviewFixTest.singleExportFirstSubscriptionUpdateDuringReadIsNotLost`、`projectBatchFirstSubscriptionTerminalUpdateDuringReadIsNotLost`、`aiSnapshotFirstSubscriptionUpdateDuringReadIsNotLost`、`accountSwitchDuringFirstReadDiscardsOldScopeData` | 用 CompletableDeferred/NonCancellable 构造首次读取挂起与旧读取晚完成，最终状态不丢且旧结果不覆盖；无 Thread.sleep/随机时序 |

## 3. 逐项原始位置、根因与修改

### P1-01 AI 片段导出归属与去重

- **原始代码位置（修复前）**
  - `data/task/TaskCenterDataSources.kt`：`SingleExportTaskSource.singleRow` 仅判断 `record.batchId != null || record.itemId != null`，并优先返回 `terminalLiveRow(live)`。
  - `domain/model/ExportPlan.kt`：仅有 `foregroundRunId`，无来源身份。
  - `data/export/ExportJournal.kt`：Record 无 `sourceKind/scope/job/clip` 持久化字段。
  - `data/ai/export/AiClipExportCoordinator.kt`：AI `authorizedPlan.copy` 未设置来源。
  - `data/export/ProjectExportCoordinator.kt`：仅设置 batchId/itemId，无统一来源。
- **根因**：批量/AI 子任务与广播的全局 `ExportState` 之间缺少持久化身份关联；AI 队列归属信息只在账号私有队列内，设备级单次来源无法可靠排除；Journal 缺失/不匹配时兜底展示实时任务会跨账号泄露名称与 URI。
- **修改方案**
  - 新增 [ExportSource.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/ExportSource.kt#L10-L58)：`Single`、`ProjectBatch`、`AiClip(scopeKeyHash, jobId, clipId)`、`Unknown` 及旧记录解码规则。
  - `ExportPlan` 增加默认 `source = Single`；Journal Record 增加 `source` 并在 JSON 写入/读取来源字段（当前 [ExportJournal.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportJournal.kt#L46-L170)）。
  - ExportCoordinator 创建记录/终态更新传递 `plan.source` 并保留 previous.source（[ExportCoordinator.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportCoordinator.kt#L163) / [L433-L454](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportCoordinator.kt#L433-L454)）。
  - 项目批量绑定 `source = ProjectBatch(batchId,itemId,projectId)`（[ProjectExportCoordinator.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ProjectExportCoordinator.kt#L613)）；AI 片段绑定 `source = AiClip(sha256Hex(scope.key()), clip.jobId, clip.clipId)`，仅存不可逆作用域哈希（[AiClipExportCoordinator.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/ai/export/AiClipExportCoordinator.kt#L509)）。
  - SingleExportTaskSource 只接受有效 `Single` 来源；非 Single/Unknown 直接跳过；实时终态必须同时满足 Journal 存在、ID 匹配、来源为 Single；日志损坏/缺失不泄露实时任务（[TaskCenterDataSources.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/task/TaskCenterDataSources.kt#L179-L390)）。
  - 旧记录规则：无 `sourceKind` 且无 batch 标记 → 兼容 Single；有 batchId/itemId → ProjectBatch；未知新 sourceKind → Unknown（安全隐藏）；旧 AI 记录因无来源元数据按兼容规则视作旧普通记录，属明确降级边界。
- **兼容性**：旧普通导出记录仍显示；旧批量记录仍归类 ProjectBatch；不改变 #141 Journal 发布对账字段与状态恢复路径。

### P1-02 云端 AI 分析状态持续更新

- **原始代码位置（修复前）**
  - `data/task/TaskCenterDataSources.kt`：`AiAnalysisTaskSource.observe` 仅 `uploads.states.drop(1)` 触发。
  - `domain/ai/repository/AiRepository.kt` `AiSnapshotStore`、`domain/ai/repository/AiProjectBindingStore.kt`：无变更通知。
  - `data/ai/store/FileAiStores.kt`、`InMemoryAiStores.kt`、`data/ai/store/AiProjectBindingStore.kt`：写入后不通知，快照保存无存储层单调兜底。
- **根因**：快照/绑定写入是独立存储，上传状态不变时 TaskCenter 来源无任何触发；高频 `uploads.states` 进度若直接触发全量读又会重复扫描磁盘。
- **修改方案**
  - 接口新增 `changes: Flow<Unit>` 默认 `emptyFlow()`（[AiRepository.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/domain/ai/repository/AiRepository.kt#L101)、[AiProjectBindingStore.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/domain/ai/repository/AiProjectBindingStore.kt#L14)）。
  - 文件与内存存储均在持久化成功/删除成功后递增 revision 发出合并通知（[FileAiStores.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/ai/store/FileAiStores.kt#L38-L72)、[InMemoryAiStores.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/ai/store/InMemoryAiStores.kt#L39-L51)、[AiProjectBindingStore.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/ai/store/AiProjectBindingStore.kt#L30-L134) 及内存实现 L224-L291）。
  - `AiJobSnapshotRules.acceptsSnapshotWrite` 兜底拒绝旧 revision、旧结果版本、丢失已有结果的覆盖，文件/内存保存共用（[AiJobSnapshotRules.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/domain/ai/AiJobSnapshotRules.kt#L133)）。
  - `AiAnalysisTaskSource` 使用 `uploads.states` 持久化相关信号（忽略字节进度）+ `bindings.changes` + `snapshots.changes` 作为磁盘读取触发器，使用 conflate + mapLatest 读取；实时映射结合 `uploads.liveTaskStates` 仅做内存重映射，不重复读盘（[TaskCenterDataSources.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/task/TaskCenterDataSources.kt#L540-L640)）。
  - 未新增网络轮询、定时刷新、syncJob、上传恢复/自动重试逻辑。
- **兼容性**：默认 `changes = emptyFlow()` 保持旧 Fake/无持久化实现编译与行为兼容；读取失败仍保留缓存并标 Offline。

### P1-03 账号切换短暂泄露

- **原始代码位置（修复前）**
  - `ui/taskcenter/TaskCenterViewModel.kt`：`combine(readModel.observe(), filter, selection, account.state)` 只用账号校验 selectedKey，rows/allRows/errors/offline 直接取 snapshot；`stateIn(WhileSubscribed(5000))` 可能保留旧账号缓存并在重新订阅时重放。
  - `ui/editor/EditorScreen.kt`：无条件 `collectAsStateWithLifecycle` 持续订阅任务中心。
- **根因**：账号状态与来源快照是两条异步流，组合输出前没有对完整 snapshot/rows/errors 做作用域归属验证；StateFlow 缓存跨账号保留。
- **修改方案**
  - 重构 [TaskCenterViewModel.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/ui/taskcenter/TaskCenterViewModel.kt#L35-L230)：
    - `buildState` 在组合前验证 `snapshot.aiScope == activeScope`、逐行 owner scope、来源错误归属 AI/设备来源、offline 计算、selectedKey/selectedTask；不匹配时丢弃 AI 内容、保留验证后的设备行。
    - 账号会话变化时 `sanitizeForSession` 立即净化已缓存 UiState（AI 行/错误/选择清除、设备任务保留、account/loading 更新），再按新会话校验组合结果。
    - 订阅仅在 `mutableUiState.subscriptionCount > 0` 时启动；停止订阅期间账号切换后，重新订阅首个状态已是被净化的安全缓存，不重放旧账号数据。
    - `OpenTask` 对 AI 任务校验当前活跃 scope，拒绝旧账号待执行导航。
  - `EditorScreen` 仅在 TaskCenter / TaskDetail / pending detail 时收集任务中心状态（[EditorScreen.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorScreen.kt#L187-L194)）。
- **兼容性**：筛选状态、选择与设备级任务语义不变；TaskCenter UI 状态模型字段未改。

### P1-04 AI 片段重试被拒绝后永久 Pending

- **原始代码位置（修复前）**
  - `data/ai/export/AiClipExportCoordinator.kt` `retry`：先 `queues[key] = updated; persist; publish`，后 `beginRun`；Denied 时仅 publish 返回。
  - `runQueue`：标记 Running 先改内存再写盘；finally 仅处理 Pending 且仅在 userCancelled/stopReason 时；worker 异常退出可能留下 Running/Pending。
  - `start`：launch 失败无回滚；`updateQueue/exportOne withTask` 保存失败直接抛出可能留下半状态。
- **根因**：前台运行资格与队列状态变更不在同一事务顺序内，拒绝后已公开 Pending；异常路径缺少运行身份释放与队列规范化。
- **修改方案**
  - `retry` 在 mutex 内先计算 updated；worker active 时先持久化再公开；无 worker 时先 `beginRun`，Denied 抛出带明确原因的 `IllegalStateException` 且不改队列/不写盘/不启动 worker；写盘失败/取消/launch 失败回滚并 `finishRun`（[AiClipExportCoordinator.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/ai/export/AiClipExportCoordinator.kt#L243-L320)）。
  - `start` 增加 `failStartLocked` 处理 worker 创建失败；`runQueue` 标记 Running 先持久化再公开，写盘失败不公开；finally 统一规范化退出时的 Pending/Running：优先用 ExportState 终态对账保留已保存片段，用户取消落 Cancelled，系统中断落 Failed retryable，异常中止落 Failed retryable，不保留无 worker 的 active 队列（[L360-L480](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/ai/export/AiClipExportCoordinator.kt#L360-L480)）。
  - `updateQueue`/`exportOne` 任务 ID 写回 saveQuietly 记录错误日志但保留内存终态，避免已发布结果回退重复导出；ViewModel 重试错误优先透出具体原因（[AiWorkspaceViewModel.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/ui/ai/AiWorkspaceViewModel.kt)）。
  - 复核项目批量：`retry/start` 已在 mutex 内先 beginRun 再持久化，失败回滚 finishRun；补充后台拒绝重试回归测试确认无孤儿 Pending。
- **兼容性**：成功片段与输出 URI 不变；无新增自动执行/自动重试逻辑；持久化 schema 未改。

### P2-01 前台运行限制未完整覆盖编码过程

- **原始代码位置（修复前）**
  - `data/export/ExportCoordinator.kt` `encodeAndPublish` 仅在 engine.encode 前后/发布前等待，编码运行中无系统撤销监听。
  - `data/export/Mp4Exporter.kt` render 帧循环只检查 `job.ensureActive`，不检查前台准入。
  - `data/export/engine/Media3ExportEngine.kt` `run` 的进度循环/启动无前台准入。
  - `data/export/ExportForegroundSession.kt` `progressUiReady` 跨运行保留；`ui/editor/EditorScreen.kt` 只按可见布尔上报，任务身份切换不重发。
- **根因**：编码期间缺少统一的准入闸门与系统撤销监控；进度界面 ready 与服务端单次导出运行身份未绑定。
- **修改方案**
  - 新增 [ExportForegroundGate.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportForegroundGate.kt)；`ExportEncoderControl` 携带默认 `Allow` 的闸门（[ExportEncoderControl.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportEncoderControl.kt)）。
  - `ExportForegroundSession` 新增 `awaitAdmission`（基于 StateFlow combine，无阻塞/忙等/Thread.sleep，可被取消打断）：临时失焦/旋转挂起等待且不记 stopReason，后台/锁屏/用户取消立即返回 false；`beginRun` 与 `finishRun` 清除 `progressUiReady`（[ExportForegroundSession.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportForegroundSession.kt#L161-L254)）。
  - `ExportCoordinator` 在编码阶段并发监听 `foreground.stopReason`，非 UserCancelled 撤销立即取消编码协程；编码前/编码完成后/发布前均校验准入（[ExportCoordinator.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportCoordinator.kt#L177-L347)）。
  - Legacy `Mp4Exporter` 每帧提交前等待准入，撤销/取消抛 `ExportForegroundInterruptedException`，沿用原有 codec/surface/muxer 清理（[Mp4Exporter.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/Mp4Exporter.kt#L49-L140)）。
  - Media3 在启动 Transform、进度循环中使用同一闸门（[Media3ExportEngine.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/Media3ExportEngine.kt#L486-L510)）；Media3 无 pause API，临时失焦时进度准入与启动/发布边界等待，进入后台/锁屏由协调器监听立即取消并清理。
  - `EditorScreen` 进度界面 readiness 改为按当前任务身份 key 重新上报（single task id / preparing、batchId、AI jobId），避免旧运行 ready 误放行新运行（[EditorScreen.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorScreen.kt#L379-L393)）。
- **兼容性**：未接入宿主/旧测试默认 `awaitAdmission` 放行，未改变编码器线程归属与资源释放顺序；取消确认/权限弹窗不会产生 stopReason 或用户取消。

### P2-02 任务中心主线程磁盘读取

- **原始代码位置（修复前）**
  - `data/task/TaskCenterDataSources.kt`：`SingleExportTaskSource` 直接调用 `readJournal()`（AtomicFile/JSON），且每个 `exports.state` 进度发射都重读；ProjectBatch/AiAnalysis/AiClip 读取未显式调度器；`di/TaskCenterModule.kt` 未注入 IO Dispatcher。
- **根因**：ViewModel 在 Main 上收集来源 Flow，文件/JSON/全量枚举可能落主线程；高频进度触发不必要读盘。
- **修改方案**
  - 所有磁盘型来源构造器注入 `CoroutineDispatcher = Dispatchers.IO`，实际读取包在 `withContext(ioDispatcher)` 中并正确传播 `CancellationException`；`TaskCenterModule` 注入 `@Named("ai") io`（[TaskCenterModule.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/di/TaskCenterModule.kt)）。
  - Single 来源按 `exportSignal`（仅 Idle/Working id/终态身份与内容）distinct+conflate+mapLatest 触发，忽略进度/阶段心跳（[TaskCenterDataSources.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/task/TaskCenterDataSources.kt#L179-L200)）。
  - ProjectBatch/AiClip 来源忽略 active 进度心跳，仅在停止/终态身份变化时读取；AI 来源磁盘触发忽略上传字节进度，仅在持久化相关状态/绑定/快照变更时读盘，实时行映射在内存中更新。
  - TaskCenterViewModel 用 subscriptionCount 控制上游聚合订阅，仅任务中心页面存在订阅；离开后停止来源读取。
- **兼容性**：保留错误来源与缓存 Offline 语义，无新增无界缓存或隐藏异常。

### P2-03 多来源首次订阅丢失更新

- **原始代码位置（修复前）**
  - `data/task/TaskCenterDataSources.kt`：Single/ProjectBatch/AiAnalysis/AiClip 均为 `emit(load(...)); state.drop(1).collect { emit(load(...)) }`。
- **根因**：首次 load 与建立状态订阅之间存在窗口，期间状态变化被 `drop(1)` 丢弃；旧读取晚完成可能覆盖新读取。
- **修改方案**
  - 全部四个来源改为从当前 StateFlow 直接驱动 `map { ... }.distinctUntilChanged().conflate().mapLatest { load() }`（或 `combine(disk, uploads.states)`）；StateFlow 订阅即取当前值，无初始读取窗口；变化期间 mapLatest 取消旧读取并读取最新状态，旧结果无法覆盖；并发更新由 conflate 合并为最新一次必要读取，不增加固定延时或轮询（[TaskCenterDataSources.kt](file:///Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter/app/src/main/java/com/pockt48/lrc_to_cc_video/data/task/TaskCenterDataSources.kt#L179-L700)）。
- **兼容性**：Flow 输出结构仍为 `TaskSourceSlice`，取消订阅会随 mapLatest/combine 取消下游读取。

## 4. 修改文件路径（本轮）

### 生产代码

- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/ExportSource.kt`（新增）
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/ExportPlan.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportJournal.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportCoordinator.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ProjectExportCoordinator.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportForegroundSession.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportForegroundGate.kt`（新增）
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportEncoderControl.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/Mp4Exporter.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/LegacyExportEngine.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/Media3ExportEngine.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/ai/export/AiClipExportCoordinator.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/ai/AiWorkspaceViewModel.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/ai/repository/AiRepository.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/ai/repository/AiProjectBindingStore.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/ai/AiJobSnapshotRules.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/ai/store/FileAiStores.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/ai/store/InMemoryAiStores.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/ai/store/AiProjectBindingStore.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/task/TaskCenterDataSources.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/di/TaskCenterModule.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/taskcenter/TaskCenterViewModel.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorScreen.kt`

### 测试

- 新增：`app/src/test/java/com/pockt48/lrc_to_cc_video/data/task/TaskCenterDataSourcesReviewFixTest.kt`
- 修改：
  - `app/src/test/java/com/pockt48/lrc_to_cc_video/ui/taskcenter/TaskCenterViewModelTest.kt`
  - `app/src/test/java/com/pockt48/lrc_to_cc_video/data/ai/export/AiClipExportCoordinatorTest.kt`
  - `app/src/test/java/com/pockt48/lrc_to_cc_video/data/export/ExportForegroundSessionTest.kt`
  - `app/src/test/java/com/pockt48/lrc_to_cc_video/data/ai/store/AiLocalStoresTest.kt`
  - `app/src/test/java/com/pockt48/lrc_to_cc_video/data/export/ProjectExportCoordinatorTest.kt`
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/ExportJournalTest.kt`

### 文档

- `docs/management/d3/D3-01-04-REVIEW-FIX-01.md`（本报告）

## 5. 新增回归测试名称与原始问题复现方式

### P1-01

- `TaskCenterDataSourcesReviewFixTest.exportSourceDecodeKeepsLegacyCompatibilityAndSafeUnknown`：验证 Single/ProjectBatch/AiClip/Unknown 与旧记录decode规则。
- `singleExportSourceUsesPersistedIdentityAndFailsClosedWithoutAuthoritativeJournal`：分别构造 AI/批量/Unknown 日志、旧普通日志、旧批量日志、实时 Saved ID 匹配/不匹配、Journal 为空/损坏，验证设备级只出现一次普通任务且缺失/不匹配/损坏都不泄露实时任务。
- `aiClipSourceIsAccountScopedAndDoesNotDuplicateDeviceSingleExport`：同一 AI Journal 记录 + AI 队列，验证设备来源为空、A 账号队列仅 A 可见、B 不可见、子任务名称/URI 正确。
- `ExportJournalTest.exportSourceIdentitySurvivesRoundTripAndLegacyRecordsDecodeCompatibly`（设备）：真实 `last_export.json` 往返 AI/Single 来源；旧版无字段记录兼容 Single；旧 batchId/itemId 记录识别 ProjectBatch。
- `ProjectExportCoordinatorTest.separateBatchExportsInOrderPersistsSnapshotsAndIsolatesPartialFailure`：断言所有提交计划来源为 ProjectBatch。
- `AiClipExportCoordinatorTest.retryDenied...`：断言计划来源为 AiClip 且 hash/jobId/clipId 匹配。

### P1-02

- `aiAnalysisRefreshesOnSnapshotChangesWithoutUploadStateChanges`：上传状态不变，依次保存 Transcribing/Completed/syncPending/带结果/失败快照，断言每次 source slice 自动更新字段、Stale→Cached、available 变化、reason 变化；随后保存旧 revision 确认不覆盖。
- `aiAnalysisMergesBindingUpdateAndDeleteWithoutDuplicateRows`：初始 upload+snapshot 一行，保存绑定后归并为一行 binding key，删除绑定后仍一行刷新，不出现两条。
- `oldAccountSnapshotUpdatesDoNotPolluteCurrentAccountReadModel`：A/B 快照均存在，切到 B 后更新 A 快照，最后收集结果仅 B 行。
- `AiLocalStoresTest.snapshotAndBindingStoresNotifyAfterPersistAndRejectStaleSnapshotsConsistently`：文件与内存 Snapshot/BindingStore 均验证写入/更新/删除通知次数与拒绝旧 revision 不改状态。

### P1-03

- `accountFirstAndDelayedOldSnapshotNeverLeakIntoAnyIntermediateState`：账号状态先切 B、旧 A 快照/来源延迟，收集所有中间 UiState 断言无 A 名称/URI、设备任务保留、B 加载后仅 B。
- `snapshotFirstAndDelayedAccountChangeDropsNewScopeRowsUntilAccountArrives`：来源快照先到 B、账号仍 A 时拒绝显示 B，账号到达后才显示。
- `aToBToAQuickSwitchRejectsFirstASessionLateResultAndClearsDetailOnLogout`：快速切换中间每个 UiState 无旧 A/B 串数据；打开详情后退出登录立即清空 selectedKey/selectedTask/AI 行并保留设备行；切换其他账号不泄露旧数据。
- `resubscribeAfterAccountSwitchDoesNotReplayOldAccountUiState`：停止订阅后切账号再订阅，所有新订阅发射不含旧 A 数据且保留设备任务。
- `accountSwitchDuringFirstReadDiscardsOldScopeData`：首次 AI 来源读取挂起时切账号，旧读取迟到完成不进入后续 UiState。

### P1-04

- `retryDeniedByBusyBackgroundAndLockKeepsFailedStateWithoutOrphanPending`：Busy/后台/锁屏三种拒绝均保持原 Failed/原错误，不产生 Pending、不提交计划、不占新运行身份；恢复后重试成功。
- `retryPersistenceFailureAndCancellationReleaseForegroundRun`：保存抛 IOException、保存挂起时取消协程，均释放 currentRunId、保持原失败磁盘/内存状态、无 plan；再次重试成功。
- `rapidDoubleRetryCreatesSingleWorkerAndRejectedRetryDoesNotAutoRunAfterRestart`：保存 gate 挂起时并发两次 retry 只生成一个 worker/plan；重启 restore 后后台拒绝重试保持失败且不会自动执行。
- `ProjectExportCoordinatorTest.backgroundSessionDeniesRetryAndKeepsFailedQueueWithoutOrphanPending`：项目批量后台拒绝重试返回 Rejected，无 Pending/计划/运行身份。

### P2-01

- `ExportForegroundSessionTest.admissionWaitsForTemporaryFocusLossAndRotationWithoutRecordingStop`：临时失焦与配置重建期间 `awaitAdmission` 挂起、不记录 stopReason，恢复后返回 true 且运行身份不变。
- `admissionReturnsFalseOnBackgroundScreenOffAndUserCancelWhileWaiting`：等待准入期间后台/锁屏/用户取消分别立即返回 false 并记录正确原因。
- `staleProgressReadyFromFinishedRunCannotAdmitNextRun`：第一运行 ready 后 finish，下一运行 begin 时 cannot start encoding，需新进度 UI ready。

### P2-02 / P2-03

- `singleExportFirstSubscriptionUpdateDuringReadIsNotLost`、`projectBatchFirstSubscriptionTerminalUpdateDuringReadIsNotLost`、`aiSnapshotFirstSubscriptionUpdateDuringReadIsNotLost`：分别用 CompletableDeferred + NonCancellable 让首次读取挂起、期间状态变化（Working→Saved / active→停止 / Transcribing→Completed），旧读取晚完成后最终 slice 为最新状态。
- `singleJournalReadsOnInjectedIoAndIgnoresExportProgressHeartbeats`：指定线程名执行器验证日志在注入 IO Dispatcher；100 次 Working 进度变化后读取次数仍为 1，终态仅增至 2；取消订阅后不再增加读取。
- `TaskCenterViewModelTest` 账号切换/重新订阅测试同时验证停止订阅期间不会持续读来源并在重新订阅时正确刷新（与 P2-02 目标 9 对应）。

## 6. 对现有功能与持久化兼容性的影响

- **普通单次导出**：ExportPlan 默认 `source=Single`，Journal 新记录写入 sourceKind，旧 Journal 无字段仍按 Single 兼容读取；设备级单次导出只展示一次。
- **项目批量导出**：Journal/Plan 明确 ProjectBatch，仍保留旧 batchId/itemId/projectId 字段；任务中心依然由项目批量来源聚合，不重复显示子任务单次行；#141 对账与成功片段保留不变。
- **AI 片段导出**：Journal/Plan 记录 AiClip scopeKeyHash/jobId/clipId；AI 队列存储与绑定隔离逻辑不变；设备级任务中心不再展示 AI Journal 记录，账号退出/切换后旧队列与快照均不可见。
- **AI 存储**：文件与内存实现增加 changes 通知与单调写入兜底；旧数据文件仍可加载；损坏文件仍走既有 Unreadable/Offline 语义。接口默认 `emptyFlow()` 兼容旧测试替身/禁用实现。
- **导出前台会话**：`progressUiReady` 在 begin/finish 清理，EditorScreen 按任务身份重发；旧测试未接入宿主时仍宽松放行；导出引擎默认 `Allow` 闸门保持已有直接调用测试兼容。
- **AI 重试/队列**：成功项结果与最终对账逻辑保留（finally 优先读取 ExportState 终态）；拒绝/失败不再写虚假 Pending；未改 Store schema。
- **任务中心**：筛选、排序、页面与导航未变；仅增加作用域校验、条件订阅、IO 调度与刷新机制；无新增数据库/任务调度器/底部导航。

## 7. Gradle 构建、测试、Lint 及设备测试结果

### 7.1 命令门禁

| 命令 | 结果 |
| --- | --- |
| `./gradlew :app:testDebugUnitTest --rerun-tasks` | 通过：137 个测试类 / 1027 个用例，0 失败 |
| `./gradlew :app:assembleDebug` | 通过 |
| `./gradlew :app:assembleDebugAndroidTest` | 通过 |
| `./gradlew :app:lintDebug` | 通过：0 errors，144 warnings，1 hint |
| `git diff --check` | 通过（无输出） |

### 7.2 设备仪器化测试（NOH-AN00 / Android 12，序列号 PQY5T20B19007228）

设备可用且已授权，按测试类执行结果：

| 测试类 | 用例数 | 结果 |
| --- | --- | --- |
| `ExportJournalTest`（含新来源往返/旧记录兼容） | 9 | 全通过 |
| `TaskCenterScreenTest` | 7 | 全通过 |
| `TaskCenterNavigationDeviceTest` | 1 | 通过 |
| `TaskCenterBackNavigationTest` | 1 | 通过 |
| `RenderTaskScreenTest` | 2 | 全通过 |
| `ProjectExportUiTest` | 9 | 全通过 |
| `AiWorkspaceScreenTest` | 27 | 全通过 |
| `D3TaskFoundationDeviceTest` | 2 | 全通过 |
| `ExportCoordinatorGateTest` | 11 | 全通过 |
| `ExportCoordinatorEngineTest` | 14 | 全通过 |
| `Phase105MediaSpecsDeviceTest`（Media3 真实导出规格） | 1 | 通过 |
| **合计** | **84** | **全通过** |

未执行全项目所有历史仪器化测试类（部分长视频/基准/验收类未全量运行）；上述覆盖本轮涉及的导出日志、前台准入/引擎、取消确认、批量导出、AI 导出 UI、任务中心刷新/导航/返回恢复与真实编码引擎回归。

## 8. 剩余风险与待真机验证事项

1. **P2-01 真机界面场景**：JVM 会话准入测试与真实 Legacy/Media3 编码引擎、Media3 规格设备测试均通过；但真机上“导出中弹出应用内确认框/权限弹窗、旋转重建、分屏失焦、锁屏/熄屏”的完整体验（含 Media3 临时失焦期间 Transformer 无法暂停只能等待安全边界的表现）仍建议进行人工/专项真机确认。Media3 无 pause API，临时失焦时进度与阶段准入会等待，进入后台/锁屏则由协调器监听立即取消并清理；这是当前引擎能力边界。
2. **旧 AI Journal 记录**：旧版本如果存在 AI 片段导出写下的 `last_export.json` 且无任何 batch/source 元数据，因无法在不猜测文件名/标题的前提下与旧普通导出区分，按兼容规则视作旧 Single 记录。新版本 AI 记录全部带 `ai_clip` 来源且设备级来源跳过；该旧数据边界已在测试与规则中明确。
3. **AI 片段 restore 的 Pending 语义**：本轮未改变既有 `reconcile` 对历史 Pending 项的保留语义（既有测试要求）；本轮保证 retry 被拒绝/失败/取消不会新增无 worker 的 Pending。若后续需要将历史 Pending 全部降级为可重试失败，需要单独确认既有恢复行为兼容性。
4. **快照事件实时性**：通知机制为持久化成功后 StateFlow revision + conflate 读取，满足只读刷新；若未来新增不经过 Store save 的快照写入路径，必须同样发出通知，否则任务中心不会感知。
5. **设备测试范围**：未运行全部历史长视频/基准类；未调用真实付费 AI 服务；未提交 Git，工作区保留全部修改等待 Codex 第二轮审核。

## 9. 对下一批开发（#149/#150/#151）的影响

- 任务中心新增来源身份 `ExportSource` 与 Journal 字段可直接作为第三批跨页面详情/操作归属依据；“设备级单次任务只接受权威 Single 记录”的 fail-closed 规则必须保持，后续新增任务来源需扩展 `ExportSource` 与解码规则，禁止用文件名/标题猜测归属。
- `TaskCenterViewModel` 现为按订阅运行、账号会话净化缓存、统一作用域校验；第三批增加跨页面操作状态/弹窗时必须放入该作用域校验链路或随账号变化清理，不得直接暴露 snapshot.rows。
- AI 分析来源已具备快照/绑定持久化通知；第三批如增加新的 AI 持久化元数据，应沿用 Store 成功写后 `changes` 通知与 mapLatest 重读模式，不新增轮询/定时刷新。
- 编码前台准入已统一到 `ExportForegroundGate` 与 `ExportEncoderControl`；第三批/后续新增导出引擎必须接入同一闸门并在安全边界检查，保留 `progressUiReady` 按任务身份重报机制。
- 任务来源 Flow 现统一使用 StateFlow 初始值 + conflate/mapLatest；新增来源禁止恢复 `emit(load)+drop(1)` 模式。
