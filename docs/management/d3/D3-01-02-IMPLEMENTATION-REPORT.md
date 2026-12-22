# D3 第一批实施报告：#145 前台导出会话与中断对账 / #146 统一任务只读模型与账号隔离

- 仓库：`pocket48-lrc-to-mp4-converter`，工作区 `/Users/jiayicong/StudioProjects/pocket48-lrc-to-mp4-converter`（分支 `feature/ue100-b-export-integration`，未创建提交/未推送/未创建 PR）。
- 参考：`AGENTS.md`、`PROJECT.md`、`README.md`、`docs/design/d3-task-center/{README,TECH,PAGES,UX}.md`、GitHub #37/#145/#146（正文已读取；三个 Issue 当前无评论），关联 #129/#107/#141 已核对。
- 说明：`docs/design/d3-task-center/` 为工作区原有未跟踪设计稿，本批只读参考，未修改/未纳入提交。

## 1. 实际完成范围

### D3-01 #145 前台导出会话与中断对账

- 新增 `ExportForegroundSession`：为单次导出、项目批量/合并导出、AI 片段导出建立统一且带运行身份的会话；维护宿主交互前台、屏幕可交互/未锁定、进度界面就绪、权限齐备状态；运行 ID 隔离旧回调。
- `MainActivity` 生命周期与屏幕/锁屏广播接入会话；`EditorScreen` 在单次导出进度页、项目批次进度面板、AI 批量导出队列页可见时上报进度界面就绪。
- `EditorViewModel` 权限返回时重新检查交互前台；进入后台/锁屏后返回权限不再提交导出。
- `ExportCoordinator`、`ExportService` 接入运行身份与中断原因：编码开始前必须等待进度界面就绪与前台准入；发布提交点前再次校验交互前台；切后台/锁屏撤销运行后当前任务转为 `Interrupted`（`ExportJournal.status = "interrupted"`），用户主动取消仍为 `Cancelled`（`"cancelled"`）；已发布文件在 `finishLocked` 中继续按原 recover 对账保留，不重复发布。
- `ProjectExportCoordinator` / `AiClipExportCoordinator`：整批共享同一运行身份；首项及每个后续片段前检查前台准入；系统中断后停止调度后续项、保留已成功项；剩余未执行 `Pending` 项明确标为可重试失败（“因离开应用或锁屏中断，未执行，可重试”），用户取消仍标为 `Cancelled`；返回前台/重启后不自动重试、不自动重编码。
- 保留 #141 的跨项目隔离、批量持久化、发布未知 `Unknown` 阻断重做与 `recheck` 对账、幂等发布机制；未修改回放下载、AI 音频上传、云端分析运行策略。

### D3-02 #146 统一任务只读模型与账号隔离

- Domain（`domain/task`）：统一任务只读模型（`TaskOwner`/`TaskKey`/`TaskKind`/`TaskStage`/`TaskBucket`/`TaskProgress`/`TaskFreshness`/`TaskReason`/`TaskResultRef`/`TaskAction`/`TaskChild`/`TaskRow`/`TaskSourceSlice`/`TaskCenterSnapshot`）；纯领域聚合器 `TaskCenterAggregator`（按 owner/generation 过滤迟到数据、稳定键去重、待处理→进行中→已结束排序）；`TaskCenterReadModel`（会话 `flatMapLatest`、切换即清屏、代次校验、不触发业务操作）；`AiTaskRowMapper`（按绑定归并上传/云端分析、批次子项去重、只读状态映射）。
- Data（`data/task`、`di`）：只读来源适配器：回放下载、单次导出、项目批量导出、AI 上传+云端分析、AI 片段导出；扩展现有 Store 的只读枚举接口（不改变既有写路径/协议/幂等规则）：`ProjectExportQueueStore.readAll`、`AiAudioUploads.taskRecords/liveTaskStates`、`AiProjectBindingStore.listReadOnly`、`AiSnapshotStore.listReadOnly`、`AiClipQueueStore.listReadOnly`；`TaskCenterModule` Hilt 装配。无新历史数据库、无全局调度器、无服务端逻辑复制、未实现 #153。
- 视频类导出来源只读展示停止后的历史/异常/结果；运行中的单次/批次/AI 片段导出不会作为任务中心后台导出入口出现；底层编码子任务不重复成行，批次以 children 聚合。

## 2. 修改文件清单及职责

### 新增
| 文件 | 职责 |
|---|---|
| `data/export/ExportForegroundSession.kt` | 前台导出会话、运行身份、宿主状态、中断原因、编码/继续准入门禁（纯 Kotlin 可 JVM 测试） |
| `domain/task/TaskCenterModels.kt` | 任务中心统一只读模型、来源接口与会话接口 |
| `domain/task/TaskCenterAggregator.kt` | 纯领域聚合、owner/generation 过滤、去重与排序、`TaskCenterReadModel` |
| `domain/task/AiTaskRowMapper.kt` | AI 上传/云端分析/片段导出只读映射与绑定归并 |
| `data/task/TaskCenterDataSources.kt` | 各业务来源只读订阅适配器（回放/单次/批量/AI/片段） |
| `di/TaskCenterModule.kt` | 任务中心只读会话与读模型 Hilt 装配 |
| `test/.../ExportForegroundSessionTest.kt` | D3-01 会话/生命周期/中断/旧运行隔离测试 |
| `test/.../domain/task/TaskCenterAggregatorTest.kt` | 多来源聚合、去重、隔离、迟到切片、离线/部分失败、未知/估算进度 |
| `test/.../domain/task/AiTaskRowMapperTest.kt` | 上传与分析归并、等待同步不成功、待核验、进度/缓存、片段队列 |
| `test/.../domain/task/TaskCenterReadModelTest.kt` | A→B→A、退出清屏、旧响应迟到、部分来源失败/离线 |
| `test/.../data/task/TaskCenterDataSourcesTest.kt` | 真实只读来源映射、跨项目隔离、损坏区分、只读不触发业务提交 |
| `androidTest/.../data/task/D3TaskFoundationDeviceTest.kt` | 真机验证 MainActivity 生命周期接入会话与配置重建保留运行、真实文件 Store 只读枚举与损坏区分 |

### 修改
| 文件 | 职责 |
|---|---|
| `data/export/ExportCoordinator.kt` | 运行身份申请/释放（互斥区内）、批量共享运行绑定、发布前交互前台准入与系统中断分类 |
| `data/export/ExportService.kt` | 注入会话、编码前等待进度界面/前台、系统撤销监听、用户取消 vs 系统中断分类、进程清理 |
| `data/export/ProjectExportCoordinator.kt` | 批次统一运行身份、切项准入、系统中断停止后续项并保留已成功项、取消原因标记 |
| `data/ai/export/AiClipExportCoordinator.kt` | AI 片段队列统一运行身份、切项准入、系统中断收敛、保留已成功片段 |
| `data/export/ProjectExportQueueStore.kt` | 新增只读枚举 `readAll()`（区分无记录/记录损坏，不调用 load/restore/save） |
| `data/ai/upload/AiAudioUploadCoordinator.kt` | 实现只读 `taskRecords` 与按账号过滤的 `liveTaskStates` |
| `domain/ai/repository/AiAudioUploads.kt` | 新增只读任务记录/实时状态接口（默认兼容） |
| `domain/ai/repository/AiProjectBindingStore.kt` / `data/ai/store/AiProjectBindingStore.kt` | 新增 `listReadOnly` 与损坏区分，保留加载/更新行为 |
| `domain/ai/repository/AiRepository.kt` / `data/ai/store/FileAiStores.kt` / `InMemoryAiStores.kt` | 快照新增只读枚举与损坏区分，保留 revision/result_version/幂等逻辑 |
| `domain/ai/repository/AiClipExports.kt` / `data/ai/store/AiClipStores.kt` | 新增片段队列只读枚举与损坏区分 |
| `data/export/ExportPlan.kt` | 增加内存字段 `foregroundRunId`（不改变持久化格式/旧数据兼容） |
| `di/EditorModule.kt` / `di/AiModule.kt` | 提供单例 `ExportForegroundSession` 并装配到项目/AI 导出协调器 |
| `app/src/debug/.../DebugExportEntryPoint.kt` | debug 测试入口暴露前台会话单例（仅 debug 源集，Release 不包含） |
| `MainActivity.kt` | 生命周期/窗口焦点/屏幕/锁屏广播接入会话，向 `EditorScreen` 传入进度界面就绪回调 |
| `ui/editor/EditorScreen.kt` | 单次导出、项目批次、AI 批次进度可见状态上报；参数默认值兼容现有调用 |
| `ui/editor/EditorViewModel.kt` | 权限返回时重新检查交互前台，后台/锁屏时不提交导出 |
| 既有测试文件 `EditorViewModelTest.kt`、`ProjectExportCoordinatorTest.kt`、`AiClipExportCoordinatorTest.kt` | 新增权限返回后台、系统中断停止队列、非前台拒绝等用例；保留并兼容旧测试夹具 |

## 3. 核心架构和数据流

- D3-01：
  - UI/宿主生命周期 → `ExportForegroundSession`（前台/屏幕/焦点/进度界面就绪/权限）。
  - 单次导出：`EditorViewModel` → `ExportRepository.submit` → `ExportCoordinator`（互斥区内申请 Single 运行）→ `ExportService`（等待编码准入）→ `encodeAndPublish`（发布前 `awaitContinue`）→ 终态按会话原因映射 `Cancelled` / `Interrupted` / `Failed` / `Saved` → `finishLocked` 释放运行并保留已发布文件。
  - 批量/AI：协调器在 `start/retry` 申请 ProjectBatch/AiClips 运行并传给所有子任务 `ExportPlan.foregroundRunId`；`runQueue` 在每个片段前 `awaitContinue`；会话撤销时 `ExportService` 停止当前编码，协调器收到终态后停止队列并收敛剩余项，最后释放运行。
  - 运行 ID 绑定：旧任务/旧回调只能匹配自身 runId；旧运行标记/完成不能撤销新运行。
- D3-02：
  - `TaskCenterReadModel.observe()`：`AiRepository.session`（仅 Active 暴露 scope）→ 生成递增 generation → `flatMapLatest` 订阅设备来源 + 当前账号 AI 来源 → `TaskCenterAggregator` 校验 owner/generation、合并去重排序 → `TaskCenterSnapshot`（供 #148 ViewModel/Compose 后续消费）。
  - 各来源只读读取现有 StateFlow/Store 只读方法；不调用 `restore/submit/retry/upload/syncJob/cancel`。

## 4. 前台导出生命周期处理方案

| 生命周期/系统事件 | 会话行为 | 任务结果 |
|---|---|---|
| 正常前台、进度页可见 | `beginRun` 允许；`awaitEncodingStart` 满足 | 正常编码/发布 |
| 非前台/未 resume | `beginRun` 拒绝 `NotForeground`；协调器返回明确错误 | 不创建任务/不启动服务 |
| 屏幕关闭/锁屏 | `onScreenState(false/locked)` 撤销运行 `ScreenLocked` | 当前任务 `Interrupted`；不启动下一项；不自动重试 |
| 切后台（`onStop(false)`） | 撤销运行 `LeftForeground` | 同上；已发布文件保留 |
| 权限弹窗（仅 pause） | 关闭交互准入但不撤销 | 不判用户取消；返回后按剩余时间/状态继续 |
| 旋转/Activity 重建（`onStop(changingConfigurations=true)`） | 保留同一运行身份，等待新界面重新上报就绪 | 不取消、不重启；若上下文无法保留由现有进程重建兜底 |
| 权限返回时已在后台 | `EditorViewModel` 检查 `foreground.canRequestStart()` 失败；协调器门禁同样拒绝 | 明确错误提示，不提交导出 |
| 用户主动取消（取消按钮/通知） | 标记 `UserCancelled` | `Cancelled`（与系统 `Interrupted` 分开记录） |
| 系统撤销与发布竞态 | 发布前 `awaitContinue` 拦截；已进入发布提交点后由 `finishLocked` 对账/recover | 已发布 `Saved` 保留；未知沿用 #141 `Unknown` 阻断重做与 `recheck` |

## 5. 统一任务模型及状态映射表

| 来源 | 运行/进行中 | 待处理（异常/未知/待核验） | 已结束 | 去重/归并规则 |
|---|---|---|---|---|
| 回放下载 `ReplayDownloads.state` | Working→Active（总量未知 `Unknown`，总量估算 `Determinate(estimated=true)`） | Failed/Interrupted→Pending（Interrupted 可续才给 Resume 描述） | Saved/Cancelled→Finished | 按下载 id 单行替换 |
| 单次导出（实时终态 + ExportJournal 最近记录） | 不展示 Working（禁止作为后台导出入口） | Failed（可重试标记）、Interrupted、未知/损坏→Pending + Recheck | Saved/Cancelled→Finished | 忽略带 batchId/itemId 的批量底层记录 |
| 项目批量导出（Store 只读枚举 + 当前实时批次） | 运行中批次不展示 | Unknown/部分失败→Pending（Recheck/Retry 描述） | 全部成功/取消→Finished | 一行一批次；子片段仅 children；不重复成单次行；键含 projectId+batchId |
| AI 上传/提取/创建任务（持久记录 + 实时状态） | Working→Active（精确总量才有百分比，否则 Unknown） | NeedsVerification/createOutcomeUnknown→Pending + VerifyRequest；Failed/Interrupted→Pending；Completed 无云端快照→Pending「等待云端同步」 | Cancelled→Finished | 按绑定 taskId/operationId/jobId 合并为稳定行；不伪造成功/进度 |
| AI 云端分析（绑定 + 快照） | queued/transcribing/normalizing/summarizing/highlighting/cancelling→Active；进度 null→Unknown | failed/partial_failed→Pending；`resultSyncPending`→Stale（保留旧结果引用与版本） | completed/cancelled→Finished | 与上传行合并；`version` 暴露服务端 revision，`result_version` 进入目标引用，不覆盖旧版本 |
| AI 片段导出（按账号只读队列） | 运行中队列不展示 | 停止且含失败→Pending（行+children 可重试描述） | 停止且成功/取消→Finished | 一行一队列，片段为 children；底层导出不重复成行 |

- 所有 `TaskKey` 包含 `TaskOwner`（Device 或完整 `AiAccountScope`）与结构化 `sourceId`；禁止使用标题/URL/列表位置作为身份。
- 结果引用失效由 `TaskResultRef.available` 表示（AI 结果未同步为 false；URI 是否可读留给 #148 打开时校验，避免只读枚举触碰 MediaStore/文件系统造成副作用）。

## 6. 账号隔离与幂等保护

- 会话仅在 `AiSessionState.Active` 暴露 scope；`LoggedOut`/`Expired` 投影为 null → 读模型立即清空所有 AI 行并撤销 AI 来源订阅，设备级回放/导出保持可见。
- `TaskCenterReadModel` 每次作用域变化递增 generation；来源切片必须同时匹配当前 generation 与当前 owner scope，A→B→A 与迟到旧响应均被拒绝；立即先发 loading 空快照，旧账号数据零保留。
- 数据源只读取当前 scope 的 Store 目录（哈希分目录）并先过滤实时状态；不跨账号读取/缓存混合（缓存按 scope key 隔离，离线只显示该 scope 已确认记录并标 `Offline`/`Cached`）。
- AI 服务端 `revision`、`result_version`、`resultSyncPending`、幂等日志、`createOutcomeUnknown`、`NeedsVerification` 等原有语义全部保留；任务中心不调用 submit/createJob/retryJob/reanalyze/restore/syncJob。
- D3-01 运行身份按 runId 隔离；旧任务回调只按任务 ID/运行 ID 生效；批量子任务绑定稳定 taskId 与 #141 的发布对账、未知阻断一致。

## 7. 持久化兼容性

- 未新增/修改任何持久化 JSON 版本号或必填字段；`ExportJournal`、`ProjectExportQueueCodec`、`AiUploadTaskCodec`、`AiClipCodec`、AI 绑定/快照格式保持不变，旧版本数据可继续读取。
- 仅新增只读查询方法（默认实现兼容测试替身）：`ProjectExportQueueStore.readAll`、`AiAudioUploads.taskRecords/liveTaskStates`、`AiProjectBindingStore.listReadOnly`、`AiSnapshotStore.listReadOnly`、`AiClipQueueStore.listReadOnly`。
- `ExportPlan.foregroundRunId` 为内存字段（默认 null），不写入导出日志；`ExportJournal.status` 沿用既有 `"cancelled"` 与 `"interrupted"` 区分用户取消/系统中断，老数据无需迁移。
- `FileAiSnapshotStore`/`FileAiClipQueueStore` 写入前补充父目录创建（兼容首次只读目录不存在/写入目录未建），不改变既有编码内容。

## 8. 新增及回归测试结果

### 必须执行命令

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

- 首次完整运行（修改前序）：JVM 135 测试类 / 999 用例，0 failures / 0 errors / 0 skipped；`assembleDebug`、`lintDebug` 通过（lint：0 error，136 warning，1 hint）。
- **复核修复后最终验证**：`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug` 通过；JVM 135 测试类 / **1000 用例，0 failures / 0 errors / 0 skipped**；`assembleDebug`、`assembleDebugAndroidTest` 通过；`lintDebug` 0 error / 136 warning / 1 hint；`git diff --check` 通过。
- 复核修复：`TaskCenterReadModel` 原先生成器为实例共享计数，多页面同时订阅时第二个订阅会使第一个订阅代次失效；已改为每个订阅独立代次并新增 `multipleConcurrentObserversDoNotInvalidateEachOther` 测试。补齐 `D3TaskFoundationDeviceTest` 真机测试：MainActivity 生命周期接入与 `ActivityScenario.recreate()` 保留同一运行身份、真实 `FileProjectExportQueueStore.readAll` / `FileAiProjectBindingStore.listReadOnly` / `FileAiSnapshotStore.listReadOnly` / `FileAiClipQueueStore.listReadOnly` 有效记录与损坏记录区分（设备 `OK (2 tests)`）。
- 设备用例在 `onTimeout` 系统中断分类细化前执行；该改动仅影响 FGS 超时分支，最终代码已通过全量编译/单测与 D3TaskFoundationDeviceTest 设备复验。

### 新增 D3 测试覆盖

| 需求测试项 | 覆盖位置 | 结果 |
|---|---|---|
| 非前台禁止开始导出 | `ExportForegroundSessionTest.nonForegroundAndMissingPermissionDenyStart`；`ProjectExportCoordinatorTest.backgroundSessionDeniesStartingProjectBatch`；`AiClipExportCoordinatorTest.backgroundSessionDeniesStartingClipBatch` | PASS |
| 导出过程中切后台 | `ExportForegroundSessionTest.permissionDialogPauseAndRotationKeepRunButBackgroundRevokesIt`；`ProjectExportCoordinatorTest.systemInterruptionStopsQueueKeepsPublishedItemAndBlocksNextItem`；`AiClipExportCoordinatorTest.systemInterruptionStopsRemainingClipsAndKeepsSucceededFile` | PASS |
| 锁屏中断 | `ExportForegroundSessionTest.screenOffAndLockRevokeWithDistinctReason` | PASS |
| 权限返回时应用已进入后台 | `EditorViewModelTest.permissionReturnedAfterAppEnteredBackgroundDoesNotStartExport` | PASS |
| 旋转与 Activity 重建 | `ExportForegroundSessionTest.permissionDialogPauseAndRotationKeepRunButBackgroundRevokesIt`（changingConfigurations=true 保留同运行） | PASS |
| 用户取消与系统中断区分 | `ExportForegroundSessionTest.userCancelledAndSystemInterruptionAreDistinctAndOldRunCannotAffectNewRun` + 队列中断测试 | PASS |
| 批量任务中断后禁止启动下一项 | `ProjectExportCoordinatorTest` / `AiClipExportCoordinatorTest` 系统中断用例 | PASS |
| 已成功文件保留 | 上述两队列测试断言首项 Succeeded/URI 保留 | PASS |
| 发布未知禁止重复导出 | 保留 #141 既有 `ProjectExportCoordinatorTest` 用例回归通过；未改动 Unknown/recheck 逻辑 | PASS |
| 旧任务回调不影响新任务 | `ExportForegroundSessionTest` 旧 runId 回调标记/结束不影响新 run；`ExportCoordinatorGateTest` 并发回滚/journal 用例回归 | PASS |
| 进程重启与状态恢复 | 保留既有 `ExportJournalTest`、恢复/Unknown 协调器测试；`ExportCoordinatorGateTest` 与日志设备测试设备复跑 | PASS（现有恢复机制回归） |
| 多来源任务聚合与去重 | `TaskCenterAggregatorTest`、`TaskCenterDataSourcesTest` | PASS |
| AI 上传与分析任务关联 | `AiTaskRowMapperTest.uploadAndCloudAnalysisMergeIntoSingleStableRowByBinding`、`uploadCompletedWithoutCloudSnapshotShowsWaitingSyncNotSuccess` | PASS |
| 批量导出子任务去重 | `TaskCenterDataSourcesTest.projectBatchSource...`、`SingleExportTaskSource` batch 记录过滤、`AiTaskRowMapperTest.clipQueues...` | PASS |
| 跨项目隔离 | `TaskCenterAggregatorTest.sameTitleDifferentProjectsStayIsolated...`、`TaskCenterDataSourcesTest.projectBatchSource...`（同名项目 projectId 隔离） | PASS |
| 账号 A → B → A 切换 | `TaskCenterReadModelTest.accountSwitchClearsPreviousAccountImmediatelyAndRejectsLateResponses` | PASS |
| 登录失效和退出登录 | `TaskCenterReadModelTest.logoutOrExpiredScopeClearsAiRowsButKeepsDeviceRows`（会话投影仅 Active） | PASS |
| 旧响应迟到 | 同上（旧 generation/旧 owner 切片拒绝），`TaskCenterAggregatorTest.rejectsStaleGenerationAndForeignAccountSlices` | PASS |
| 离线及来源损坏 | `TaskCenterAggregatorTest.partialSourceFailureAndOfflineKeepOtherRowsVisible`、`TaskCenterReadModelTest.sourceFailureAndOffline...`、`TaskCenterDataSourcesTest`（损坏记录/读取异常缓存降级） | PASS |
| 未知进度和估算进度 | `ReplayDownloadTaskSource` 测试（Unknown/estimated=true）、`AiTaskRowMapperTest.liveUploadProgress...` | PASS |
| 只读观察不会触发业务提交 | 各来源测试替身的 submit/restore/cancel/retry/sync 均抛错并断言未调用；`ProjectBatchTaskSource` 断言只调用 `readAll` | PASS |
| 历史枚举不会切换当前项目 | `ProjectBatchTaskSource` 仅调用 `store.readAll()`，测试断言不调用 `load/save/clear`；不调用 coordinator.restore | PASS |

### 设备仪器化验证（HUAWEI NOH-AN00 / Android 12 / API 31）

- `ExportJournalTest` (8) + `ExportCoordinatorGateTest` (11)：`OK (19 tests)`。
- `Ue07ProjectExportDeviceTest#separateBatchExportsManualAndAiClipsWithNegativeOffsetAsIndependentFiles`：`OK (1 test)`（真实批量分别导出，确认 D3-01 门禁不破坏既有项目导出）。
- `RenderTaskScreenTest`：`OK (1 test)`（现有进度页 Compose 回归）。
- `D3TaskFoundationDeviceTest`：`OK (2 tests)`（真实 MainActivity 生命周期/配置重建 + 真实文件 Store 只读枚举/损坏区分）。
- 设备测试未覆盖真实按 Home/锁屏后的通道级自动化（HarmonyOS 会冻结无可视 Activity 的测试进程）；对应会话逻辑由 JVM 测试与真实 Activity 重建/生命周期测试覆盖，完整真机通道验收留待 #147/#149。

## 9. 未验证事项和已知风险

1. **真机前台生命周期专项**：MainActivity 生命周期接入、配置重建保留运行已由 `D3TaskFoundationDeviceTest` 真机验证；但 HarmonyOS 会冻结无可视 Activity 的测试进程，故未在真机自动化中执行“导出中按 Home/锁屏→返回前台→核对并手动重试”的完整通道，需第二批 #147 进度页/取消确认一起真机验收。
2. **D3-02 文件型 Store 只读枚举**：真实文件有效/损坏场景已由 `D3TaskFoundationDeviceTest` 在设备上验证（项目队列、AI 绑定、快照、片段队列）；`FileAiUploadTaskStore` 既有真实文件读取由现有 AI 测试覆盖。
3. **结果引用失效校验**：`TaskResultRef.available` 已建模（AI 未同步结果=false），但未在只读枚举中访问 MediaStore/文件校验 URI 可读性，避免读模型副作用；由 #148/#149 打开结果时校验。
4. **AI 快照实时性**：只读来源在上传状态流/片段队列变化时重新读取快照；未额外启动前台同步或轮询（符合禁止重复同步/轮询约束）；云端状态更新依赖原 AI 页面既有同步。
5. **多进程/进程死亡**：`ExportForegroundSession` 为进程内会话，进程死亡后的恢复仍通过现有 ExportJournal/队列恢复机制（`Interrupted`/重启不自动重试）实现；未新增持久化运行身份。
6. **设计稿既有未跟踪目录**：`docs/design/d3-task-center/` 未纳入本批改动；本报告位于 `docs/management/d3/`。

## 10. 对第二批 #147、#148 提供的接口及使用说明

- **#147 前台导出进度页与取消交互**：
  - 通过 Hilt 注入 `ExportForegroundSession`：`setProgressUiReady(true/false)` 应在进度页可见/离开时上报（现有 `EditorScreen` 已给出示例）；`canRequestStart()`/`denialMessage()` 用于提交前提示；`run`/`stopReason` StateFlow 可用于观察运行身份与中断原因；取消按钮仍应走 `ExportRepository.cancel` / 队列 `cancel`，由宿主标记 `UserCancelled`，不要直接改会话原因为系统中断。
  - 导出进行中页面隐藏/返回时应先走取消确认；运行期间不可跳首页（当前 `RenderTaskScreen` 尚未做 P5 交互收紧，属于 #147）。
  - 合并/分别导出在 `ProjectExportCoordinator.start` 前检查前台并展示统一提示；AI 片段在 `AiClipExports.start` 捕获 `IllegalStateException` 显示原因。
- **#148 任务中心列表、详情与返回导航**：
  - 在 ViewModel 中注入 `TaskCenterReadModel`（Hilt 已提供 `@Singleton`），调用 `observe()` 转为只读 `StateFlow<TaskCenterSnapshot>`；使用 `rows`、`children`、`sourceErrors`、`loading`、`offline`、`generation` 渲染。
  - 行身份使用 `TaskRow.key`（不透明），动作使用 `TaskRow.actions` 描述并返回原业务宿主执行；本批不提供执行命令方法。
  - 来源读取失败与 `rows` 为空需分别展示（`sourceErrors` 非空为部分/来源失败，空且无错误为空态）；离线保留 `Offline/Cached` 行并提示非实时。
  - 从详情打开结果/项目时需再次校验 scope、projectId、resultVersion 与 URI 权限；不要用标题匹配项目，不要切换当前编辑项目。

## 11. GitHub Issue 验收条件逐项对照

### #145 [D3-01] 前台导出会话与中断对账

- [x] 权限齐备且进度页在前台才允许编码和启动下一项：`ExportForegroundSession.beginRun` + `awaitEncodingStart` + `awaitContinue`；`EditorScreen` 进度界面就绪上报；`ExportCoordinator`/`ExportService`/两类队列接入。
- [x] 切后台或锁屏建议停止未完成项，显式取消与系统中断分别记录，保留已发布文件：`ExportService`/队列运行身份监听与 `Cancelled` vs `Interrupted` 映射；`finishLocked` recover 保留已发布；JVM 队列测试验证成功项保留。
- [x] 发布竞态先对账，未知阻断重做，重启不自动重试；JVM 覆盖任务 ID 竞态、切项和日志兼容：沿用 #141 机制未改；新增运行 ID 竞态/切项/无自动重试测试；日志格式未变、旧日志兼容。
- [x] 关联 #129/#141：未破坏现有 FGS/通知/编码资源管理；保留跨项目隔离、批量持久化、发布未知对账。

### #146 [D3-02] 统一任务只读模型与账号隔离

- [x] 按作用域和稳定身份去重，上传与分析合并，批次子编码不另列：`TaskKey`+owner/稳定 sourceId；`AiTaskRowMapper` 绑定归并与稳定键；`ProjectBatchTaskSource` 批次行+children，单次来源过滤 batch 记录，AI 片段队列行+children。
- [x] 按项目只读枚举不切换草稿，区分空、损坏、离线和未知进度：`ProjectExportQueueStore.readAll` 只读枚举；Store 返回 `errors`/`unreadable`；`TaskSourceFailure`/`offline`/`TaskFreshness.Offline|Cached`/`TaskProgress.Unknown`；不调用 coordinator.restore/load 切换当前项目。
- [x] JVM 验证 A→B→A 迟到回调、退出清屏、旧版本快照和同名项目隔离：`TaskCenterReadModelTest`、`TaskCenterAggregatorTest`、`AiTaskRowMapperTest`、`TaskCenterDataSourcesTest`。
