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
- 回放 journal 增加 `segmentManifest`（分片索引、完整 URL 指纹、HLS media sequence、长度、SHA-256 清单）；`ReplaySegmentProof` / `ReplaySegmentManifest` 负责编解码与摘要计算。
- `ReplaySegmentIdentity` 使用规范化完整 URL（保留全部查询参数）的 SHA-256 与 media sequence 绑定分片来源身份；不持久化原始签名 URL/敏感查询参数。
- `ReplaySegmentReuse.canReuse` 仅当索引、来源身份、media sequence、长度、SHA-256 与 TS 结构全部一致时允许复用；任何不确定项只重下该分片。
- `ReplayDownloadFiles.SegmentInspection` 区分 `structureValid` 与 `integrityConfirmed`，缺权威证据时保守返回 `NeedsReparse`。

## 3.1 PR #157 独立审核修复设计

### P1-01 同账号任务异步隔离
- `ActionContext` 新增 `navigation` 代次；`isCurrent(context)` 同时校验账号 scopeEpoch、scope 与任务导航代次。
- `openTaskFromCenter` 先推进 `taskNavEpoch`、取消 `taskOpenJob` / `pollJob` / `fakeSimulationJob`，再创建新读取；所有 snapshot、uploadState、asset、binding、record、review、clipQueue、extras、guard、poll 写入前都经 `isCurrent` + job/task 身份校验。
- `extrasJob` 单独跟踪并在导航变化时取消；`ensureJobExtras` 在任何外部状态写入和 `clipExports.restore` 前重新校验。
- `LeaveToHome` / `handleBack` 退出任务页时推进代次并清理确认，不取消真实后台上传或导出任务。

### P1-02 AI 任务请求及素材上下文隔离
- 打开任务前 `resetTaskScopedContextForOpen` 清空 `lastRequest/lastTaskId/lastRequestTaskId`、素材指纹、`source`、`consent`、`job`、`results`、`review`、`preview`、`reanalysis`、`clipExport`、确认与重分析临时字段，并清除旧 saved job。
- 从 `AiAudioUploads.taskRecord`、`AiProjectBindingStore`、`assets.verify` 恢复当前任务真实 request / asset / project；缺少绑定不继承旧 projectId；缺少素材显示待关联/不可用提示。
- `currentAuthoritativeRequest` 只在 `lastRequestTaskId == 当前 uploadTaskId` 时允许兜底；已取消任务无权威请求时拒绝重新提交；提交前校验当前任务身份与请求一致性，执行后再次校验身份。
- `AiRecoveryRules` 新增 `PendingCreate`：上传完成尚未创建分析任务时，恢复必须经费用确认弹窗，复用原 taskId 与原幂等键。

### P2-03 回放续传分片校验
- 分片文件名必须匹配 `^(0|[1-9][0-9]*)\.ts$`，索引唯一且小于 journal 记录的分片总数。
- 校验每个 188 字节 TS 包的同步字节（扫描整个文件），而非仅首字节。
- 下载器在分片改名成功后回调协调器，持久化 `{index, urlFingerprint, mediaSequence, bytes, sha256}` 证据及下载字节/完成数；旧记录无清单或缺少来源身份字段时保守不视为可信。
- `HlsMediaPlaylist` 解析 `#EXT-X-MEDIA-SEQUENCE`（缺省按 RFC 8216 为 0）并为每个分片生成完整 URL 摘要指纹与 `mediaSequence = 起始序号 + index`。
- 校验时同时输出结构有效性与完整性确认结果；`ReplayResumeRules` 仅在两者均通过且来源/状态匹配时返回 `Available`。
- 用户点击继续下载时 ViewModel 重新校验；协调器 `submit` 在状态为同任务 `Interrupted` 时再次校验，失败抛错且不删除分片。
- 下载器逐分片执行 `ReplaySegmentReuse.canReuse`：索引、当前播放列表 URL 指纹、media sequence、长度、SHA-256、TS 结构全部一致才复用；否则仅删除并重下该分片，保留其余已验证分片；残片文件名绑定来源身份，播放列表变化时不会续写旧残片。
- 播放列表变化时协调器按当前分片索引过滤过期证明；显式“重新下载”不再清空整个任务分片目录，而是按当前播放列表逐片复核复用/重下。

### P2-04 核验确认绑定任务身份
- `RecoveryConfirmation` 绑定 `epoch + accountScope + taskId + navigation + kind`；弹窗仅表示存在待确认动作。
- 任务切换、账号切换/登出、退出页面、新任务打开均清除确认并推进导航代次。
- 确认事件执行前重新校验账号、代次、当前任务 ID、未在处理中且当前状态仍为同类需确认动作；同步消费确认令牌后再恢复，双击/重复事件不会发起第二次请求。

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
