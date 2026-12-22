# 实施设计

## 1. 架构边界与复用

继续遵循 UI → Domain ← Data 的单向依赖与单一业务状态来源，未新增任务执行器、第二套状态机或历史数据库：

- 任务只读聚合继续使用 `TaskCenterReadModel` / `TaskCenterSource` / `TaskCenterAggregator`，数据来源仍为 `ReplayDownloads`、`ExportRepository`、`ExportJournal`、`ProjectExportQueueStore`、`AiAudioUploads`、`AiProjectBindingStore`、`AiSnapshotStore`、`AiClipQueueStore`。
- 任务中心不直接调用导出、上传、重试或同步；动作只携带类型安全引用，由 `EditorScreen` / `AiWorkspaceViewModel` / `EditorViewModel` 在各业务宿主执行前重新校验。
- 回放下载继续复用 `ReplayDownloadCoordinator`、`ReplayDownloadJournal`、`ReplayDownloadFiles`、`ReplayDownloadService`；新增的只是只读校验与 UI 恢复状态。
- AI 继续复用 `AiAudioUploadCoordinator` 的既有幂等协议、冻结请求快照、`AiOperationJournal` 与原 `resume` 路径；未新增幂等键或重放路径。

## 2. 类型安全的跨页面动作

`ui/taskcenter/TaskCrossPage.kt`：

- `TaskDetailAction`：`OpenResult / OpenProject / OpenSource / VerifyRequest / Recheck / Retry / ResumeDownload`。
- `TaskActionRequest(key, action, version, target, childItemId)`：不包含可执行命令、令牌或媒体 URI。
- `TaskActionRules.allows(current, request)`：
  - 当前行必须存在且 key 一致，版本不得回退；
  - 动作必须仍在当前行或子项的真实 `actions` 中；
  - `export_result_unknown` / `create_outcome_unknown` 一律拒绝 `Retry`；
  - 已结束任务拒绝 `Retry`。
- `TaskActionRules.homeHighlights(rows, limit = 2)`：只保留 Activity/Pending，复用 `TaskCenterRules.order`（待核对/待核验 → 进行中 → 待处理），按键去重，最多两条。

## 3. 数据模型增量

- `TaskRow` 增加 `sourceTaskId`、`sourceJobId`（默认 null），来自真实来源字段，仅用于跨页定位，不参与去重键。
- `AiUploadTaskState.Interrupted` 增加 `needsVerification`；`Failed` 增加 `needsVerification`（均有默认值，保持兼容）。
- `ReplayResumeStatus` / `ReplayResumeCheck` / `ReplayResumeEvidence` / `ReplayResumeRules`：纯领域续传判定。
- `ResultOrigin`：成片页进入来源，替代单个全局布尔变量。

## 4. 恢复判定统一

`domain/ai/AiRecoveryRules.kt` 将任务状态分为：

| 状态 | 判定 | 允许动作 | 是否需要确认 | 可能产生费用 |
| --- | --- | --- | --- | --- |
| `Interrupted(needsVerification=true)` / `Failed(create_pending_verification)` | CreateOutcomeUnknown | 仅核验原请求 | 是 | 是 |
| `Interrupted(recoverable=true, needsVerification=false)` | ResumeUpload | 恢复原上传 | 否 | 否（同一原任务） |
| `Failed(retryable=true)`（非待核验） | RetryableFailure | 恢复原任务 | 否 | 否（同一原任务） |
| `Cancelled` 且有请求快照 | CancelledResubmit | 重新提交 | 用户显式操作 | 与普通新提交一致 |
| 其余 | NotRecoverable | 无 | — | — |

`AiTaskRowMapper`、`AiPanelWorkflow`、`AiWorkspaceScreens` 与 `AiWorkspaceViewModel` 均使用同一 `AiRecoveryRules` 结论。

## 5. 状态与返回来源

- `WorkspacePage` 增加 `TaskResult`；`taskCenterReturn` 记录任务中心来源（首页/作品），`taskDetailReturn` 保留既有来源记录；`TaskResult` 返回任务详情。
- 从任务中心/首页进入详情、从详情进入成片或 AI 页面均不自动切换项目；切换项目需经确认弹窗 `task.project-switch.confirm`，提示当前可能有未保存编辑，且不会自动导出/重试。
- 账号变化时 `TaskCenterViewModel` 立即净化 UI 状态；`EditorScreen` 观察到选择失效后立即离开详情/成片页并清理返回目标；`AiWorkspaceViewModel.applySession` 清空旧账号可见状态。
