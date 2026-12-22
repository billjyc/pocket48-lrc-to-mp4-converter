# AI 请求幂等与零重复创建验证

## 验证环境与方法

- 全部为 JVM 单元测试 + Fake/Mock 仓储、Fake 上传协调器与可控调度器；
- **未调用任何真实付费 ASR/LLM 服务，未访问生产数据库或 OSS**；
- Mock 计费/请求计数仅证明客户端没有重复新建请求，不代表真实供应商计费验证。

## 场景矩阵

| 场景 | 新建分析请求预期 | 验证方式与结果 |
| --- | --- | --- |
| 打开任务中心 | 0 | `TaskCenterDataSourcesTest` / `TaskCenterDataSourcesReviewFixTest` / `TaskCenterViewModelTest`：只读来源不调用 submit/restore/retry；PASS |
| 打开任务详情 | 0 | `TaskDetailScreen` 只展示数据并派发导航；`D3CrossPageUiTest`；PASS |
| 查看已知 jobId | 0 | 新增 `AiWorkspaceViewModelTest.openingTaskFromCenterForKnownJobReusesLocalSnapshotWithoutNewAnalysisRequest`：读取本地快照/同步只读状态，`createdJobs` 与创建幂等键集合不变；PASS |
| 查看已完成结果 | 0 | 同上 + 既有 `AiWorkspaceViewModelTest` 结果恢复用例；PASS |
| Activity 旋转重建 | 0 | 既有 `AiWorkspaceViewModelTest` / `TaskCenterNavigationStateTest.stateRestoration...`；PASS |
| App 进程重启恢复 | 0 | 既有 `unknownCreateOutcomeRestoresAndResumesWithoutDuplicateCreation`：恢复后 `store.createdJobs.isEmpty()`，不自动 resume；PASS |
| 网络断开后恢复 | 0 | 既有离线/同步失败用例 + `handleSyncFailure` 不触发提交；PASS |
| 账号切换 | 0 | 新增 `openingTaskFromCenterRejectsAnotherAccountScopeWithoutClearingCurrentState` + 既有 A→B→A 用例；PASS |
| 创建结果未知时进入页面 | 0 | `AiRecoveryRulesTest` + `unknownCreateOutcomeRestoresAndResumes...` + `D3AiRecoveryUiTest`：只打开确认弹窗，无网络/无提交；PASS |
| AI 片段重新导出 | 0 | 既有 `AiClipExportCoordinatorTest`；`OpenTaskFromCenter(openClipQueue)` 仅 `clipExports.restore`；PASS |
| 服务临时关闭再恢复 | 0 | `openTaskFromCenter` 只展示本地缓存结果，受限操作由门禁禁用；既有 service-disabled 用例通过；PASS |

## 用户确认后的原请求核验

`AiWorkspaceViewModelTest.unknownCreateOutcomeRestoresAndResumesWithoutDuplicateCreation` 覆盖：

1. 首次 `RetryLocalUpload`：`job.showVerifyOriginalDialog=true`，`store.createdJobs` 仍为空、幂等键数量不变；
2. `DismissVerifyOriginalDialog`：不发送请求；
3. `ConfirmVerifyOriginalRequest`：调用 `uploads.resume("task-1")`，复用同一 `taskId` 与原冻结请求快照；
4. 核验完成后：`store.createdJobs == {job_demo}`，`createKeysByTask["task-1"]` 虽记录 2 次尝试但去重后仅 1 个幂等键（同键同请求）；
5. `AiWorkspaceViewModelTest` 既有 `RecordingUploads` 断言 `submit` 未被调用且只调用 `resume`。

`AiAudioUploadCoordinatorTest` 既有用例继续验证：

- 重复提交/双击合并为同一任务，不重复 PUT 或创建分析任务；
- `createRequestSnapshot` 损坏时 fail-closed（`create_payload_invalid`）不重发新键请求；
- 幂等冲突（`idempotency_conflict`）不生成新键绕过；
- 响应丢失/超时进入 `NeedsVerification` 并保留原键。

## PR #157 独立审核补充验证（Mock 计数）

| 场景 | 验证与结果 |
| --- | --- |
| 同账号连续打开任务 A/B（A 迟到） | `openingTaskDropsLateResponse...`：B 先返回、A 后返回，最终仍为 B；打开/切换过程 `submitted` 为空、`createdJobs` 为空；PASS |
| A→B→A 快速切换 | 旧 A1/B 响应均被导航代次丢弃，最终展示最新 A2；PASS |
| 打开 A 后切换到已取消 B | `switchingFromTaskAToCancelledTaskB...`：B 不继承 A 的项目/素材/请求；对 B 重试只提交 B 的权威请求，绝不提交 A；PASS |
| 已取消任务缺少权威请求 | `cancelledTaskWithoutAuthoritativeRequestRefusesResubmit`：`submitted` 为空，提示缺少权威请求；PASS |
| 上传完成但尚未创建分析任务 | `pendingCreateRequiresExplicitCostConfirmationAndBindsTaskIdentity`：首次点击仅显示费用确认，`resumed/submitted` 为空；确认后只恢复当前 taskId，`submitted` 为空，幂等键去重后 ≤1；重复确认不重复恢复；PASS |
| 确认绑定任务身份 | `verifyConfirmationInvalidAfterTaskSwitchAndDoubleConfirmOnlyRunsOnce`：任务切换/退出页面/登出后迟到确认不触发恢复；双击确认只恢复一次；PASS |

## 计数口径（Mock）

| 指标 | 期望 | 证据 |
| --- | --- | --- |
| 上传请求次数 | 同任务核验不新增上传；新提交最多一次 | `RecordingUploads` / `FakeAiAudioUploads` 计数 |
| 创建分析请求次数 | 打开/恢复/切号/重建为 0；确认核验仅重放原请求（同键） | `createKeysByTask`、`createdJobs` |
| 只读状态请求次数 | 已知 jobId 本地有快照时可为 0；无快照时仅只读 `syncJob` | `openTaskFromCenter` 仅 `jobSnapshot`/条件 `syncJob` |
| 模拟服务端新增任务数 | 0（新增路径）或 1（首次分析） | `FakeAiUploadStore.createdJobs` |
| 模拟收费调用次数 | 0（本批全部测试） | 无真实网络/付费调用 |
| 幂等键是否复用 | 核验必须复用原键；禁止新键绕过未知状态 | 新增/既有测试断言 |
