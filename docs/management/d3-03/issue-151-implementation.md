# Issue #151 [D3-07] AI 面板、上传核验与分析结果联动

## 已实现内容

### 统一恢复判定

- 新增 `domain/ai/AiRecoveryRules`：
  - `CreateOutcomeUnknown`：`Interrupted(needsVerification=true)` 或 `Failed(code=create_pending_verification/needsVerification=true)`；
  - `ResumeUpload`：普通可恢复上传中断；
  - `RetryableFailure`：普通可重试失败（复用原任务恢复）；
  - `CancelledResubmit`：已取消且保留请求快照；
  - `NotRecoverable`：其余状态。
- `AiUploadTaskState.Interrupted` / `Failed` 新增 `needsVerification`；`AiAudioUploadCoordinator` 在 `NeedsVerification`、创建路径失败/取消/中断与 `failClosedCreatePayload` 等状态统一标记；`FakeAiAudioUploads` 同步。
- `AiTaskRowMapper` 对创建结果未知统一生成 `create_outcome_unknown` 原因 + `VerifyRequest` 动作，不再同时提供 `Retry`；已存在 jobId 快照映射为只读结果行并携带 `sourceJobId`。
- `AiPanelWorkflow`、`AiWorkspaceScreens` 与任务中心共用同一判断，文案与可用操作一致。

### createOutcomeUnknown 核验确认

- `AiEvent.RetryLocalUpload` 在创建结果未知时不再直接调用 `resume`，只打开 `job.showVerifyOriginalDialog`。
- 新增 `AiEvent.ConfirmVerifyOriginalRequest`：用户明确确认后才调用 `AiUploads.resume(taskId)`，复用原 `taskId`、原 `Idempotency-Key`（`create-job:<taskId>`）与冻结的 `createRequestSnapshot`。
- `AiEvent.DismissVerifyOriginalDialog` 关闭确认；`job.verifyingOriginal` 在核验期间禁用重复点击，并展示“正在核验原请求…”。
- 确认弹窗说明“可能已受理/可能产生费用/复用原幂等键与冻结参数，不会新建第二个任务”。
- 查看任务、恢复页面、重启、网络恢复、账号切换均不自动发送创建请求；`AiAudioUploads.restore()` / `AiWorkspaceViewModel` 恢复流程不启动 `resume`。

### 已知 jobId 只读打开与结果联动

- 新增 `AiEvent.OpenTaskFromCenter(scope, taskId, jobId, projectId, openClipQueue)`：
  - 严格校验当前活动账号作用域与任务 owner 一致，不一致直接忽略，不清理/污染当前状态；
  - 已知 `jobId` 只读取当前账号本地 `AiJobSnapshot`（`repository.jobSnapshot`，本地只读），不调用 `submit/createJob/retryJob/reanalyzeHighlights`；
  - 设置项目/账号绑定后按结果状态进入 `Results` / `Partial` / `Running`；本地无快照时仅在应用前台调用只读 `syncJob` 并轮询；
  - 调用既有 `loadReanalysisGuardFor`、`ensureJobExtras` 恢复本地审核/片段队列（只读）；
  - 服务关闭时若本地存在终态结果仍可展示结果页，受限操作继续由能力门禁禁用；
  - `openClipQueue=true` 时只调用 `clipExports.restore` 并进入 Batch 队列页，不提交新的片段导出。
- `AiAudioUploads` 新增 `taskState(scope, taskId)` 只读查找（协调器读取持久记录，不恢复/不续跑），用于任务中心打开上传任务。
- 任务中心详情点击“查看分析结果”进入成片结果视图/ AI 结果页；任务结果携带 `projectId` 时不自动切换编辑器项目，AI 页面只记录绑定，由原宿主决定项目打开。
- 账号切换：`TaskCenterViewModel` 清空旧 AI 选择与详情；`EditorScreen` 离开旧详情/成片页；`AiWorkspaceViewModel` 清空旧账号可见状态；`OpenTaskFromCenter` 拒绝其他账号作用域。

### 零重复创建约束

- 所有跨页打开路径均不调用 `submit(forceNew=false/true)`、`createJob`、`retryJob`、`reanalyzeHighlights`；只有用户显式点击“核验原请求”并确认后，才通过既有 `resume` 重放原创建请求（同键同请求）。
- AI 片段重试仍由既有 `AiClipExports.retry` 处理，只重试符合条件的片段，不重新发起 AI 分析。
- 结果版本与审核记录沿用既有 `AiHighlightReviewRules`、`AiJobSnapshotRules` 与 reanalysis guard；本批未改变结果覆盖规则。

## 验收条件逐项结果

| 验收条件 | 结果 | 证据 |
| --- | --- | --- |
| 区分普通中断与 createOutcomeUnknown，不能仅依赖 recoverable | PASS | `AiRecoveryRulesTest`、`AiTaskRowMapperRecoveryTest`、`AiWorkspaceViewModelTest.unknownCreateOutcome...` |
| 已知 jobId 只读同步、打开详情零提交 | PASS（JVM/Mock） | `AiWorkspaceViewModelTest.openingTaskFromCenterForKnownJob...`（createdJobs/幂等键均不增加）、`AiRecoveryRulesTest` |
| 原请求核验复用冻结参数和幂等键，可能产生费用须确认 | PASS（代码+JVM+Compose） | `AiWorkspaceViewModelTest` 断言确认前不提交、确认后幂等键仅 1 个去重；`D3AiRecoveryUiTest`、截图 `13_ai_verify_original_dialog.png` |
| 打开详情零提交 / 旋转重建 / 重启 / 网络恢复 / 账号切换不新建分析 | PASS（JVM 计数 + 代码审查） | `AiWorkspaceViewModelTest` 既有恢复/多账号/断网用例 + 新增打开任务用例；AI 片段进程强杀恢复另由 `AiClipRecoveryDeviceTest` 真机验证通过（不重新发起 AI 分析） |
| AI 片段导出复用前台准入、已完成片段不重复生成 | PASS（复用既有） | 既有 `AiClipExportCoordinatorTest` / `AiClipExportDeviceTest` 未改动；`AiWorkspaceViewModel` 新增只读片段队列打开 |
| AI 导出失败重试不得重新发起 AI 分析 | PASS（复用既有） | `retryClip` 仅调用 `clipExports.retry`；本批未接入提交路径 |
| 服务关闭展示本地已有结果及受限操作 | PASS（代码+JVM 路径） | `openTaskFromCenter` 在 `!serviceEnabled` 且有缓存结果时进入 Results/Partial；`AiRecoveryRules` / `AiWorkspaceViewModelTest` 既有 service-disabled 用例通过 |
| 旧结果不得静默覆盖用户调整 | PASS（复用既有） | 既有 `AiHighlightReviewRules` / `AiWorkspaceViewModelTest` 审核合并用例全部通过 |
| 账号切换/退出/过期不泄露旧账号信息 | PASS | 既有 `TaskCenterViewModelTest`/`TaskCenterNavigationStateTest` + 新增账号作用域拒绝用例 |
| 禁止调用真实付费服务 | PASS | 全程使用 Fake/Mock 与 JVM 计数，未发起任何真实 ASR/LLM 请求 |

## 剩余限制

- 任务中心未新增“取消 AI 任务/重试分析”直接按钮；这两类操作继续留在原 AI 工作台，由宿主根据能力门禁执行。
- “上传完成但尚未创建分析任务”按普通可恢复任务直接恢复（保持既有行为与文案），未增加额外费用确认弹窗；创建结果未知路径已强制确认。
