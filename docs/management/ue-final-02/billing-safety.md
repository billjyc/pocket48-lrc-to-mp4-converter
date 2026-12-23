# 异常与计费保护验证（任务 I）

- 执行日期：2026-12-23（Asia/Shanghai）
- 原则：生产真实服务未人为制造故障、未批量提交任务；真实 409 场景 + 唯一真实任务 + 自动化测试覆盖。

## 1. 本轮真实服务实测

| 场景 | 实测结果 |
| --- | --- |
| 首次创建被服务端授权门禁拒绝（409 `one_job_limit_reached`） | 未创建任务、无模型调用；客户端保留待核验任务，不自动重试 |
| 显式“核验原请求” | 使用**同一幂等键**与冻结请求重放；旧门禁期间仍 409；服务恢复后同键重放成功创建唯一任务（未重新上传音频） |
| 真实任务数量 | **1 个**（completed，result_version=2）；`UploadGrant` 1 次 Succeeded、`CreateJob` 1 次 Succeeded |
| 重复上传 / 重复创建 / 重复扣费 | 无；操作记录与本地任务记录均唯一 |
| 失败/恢复期间本地编辑 | 草稿、样式、手动片段、导出区间、审核结果在失败与强杀冷启动中均不丢失 |
| 敏感信息 | 证据/日志/UI dump 无密码、Token、签名 URL；签名 URL 不落盘 |
| 账号隔离 | 真实服务单一测试账号；跨账号隔离由 `Ai02CacheAndAccountDeviceTest`、`DefaultAiRepositoryTest`、`AiSessionJournalAndConsistencyTest` 等覆盖并通过 |

## 2. 自动化测试覆盖（最终结果见 `regression-report.md`）

| 异常/保护项 | 覆盖用例（示例） | 结果 |
| --- | --- | --- |
| 登录过期 / 401 / 403 / 429 / 5xx / 无效 JSON / 版本不兼容 | `HttpAiMobileApiTest`、`DefaultAiRepositoryTest`、`AiPanelWorkflowTest`、`AiServiceSettingsScreenTest` | PASS |
| 上传失败 / 凭据失效 / 重复核验 | `AiAudioUploadCoordinatorTest` | PASS |
| 创建超时 / 结果未知 / 恢复同键 | `AiAudioUploadCoordinatorTest`、`AiOperationRestartPersistenceTest` | PASS |
| 重复点击分析 / 并发提交 | `AiWorkspaceViewModelTest`、`AiAudioUploadCoordinatorTest` 并发用例 | PASS |
| 断网重试 / 离线缓存 / 重新同步 | `D3AiRecoveryUiTest`、`Ai02CacheAndAccountDeviceTest` | PASS |
| Worker 不可用 / 预算不足 / 高光失败 / 取消 / 批量导出部分失败重试 | `DefaultAiRepositoryTest`、`AiPanelWorkflowTest`、`ClipsPanelWorkflowTest`、`AiClipBatchExportDeviceTest`(4) | PASS |
| 同账号重登恢复 / 不同账号切换隔离 | `DefaultAiRepositoryTest`、`AiSessionJournalAndConsistencyTest`、`Ai02CacheAndAccountDeviceTest`(4) | PASS |
| AI 不可用时普通创作仍可用 | `UnifiedWorkspaceTest`、真实普通导出与作品库修复验证 | PASS |
| 确定性授权门禁 409 分类（DEF-01 修复） | `AiAudioUploadCoordinatorTest#definiteOneJobGateRejectionOnFirstCreateFailsWithServerMessageInsteadOfUnknown`、`#ambiguousConflict409OnFirstCreateStillRequiresVerification` | PASS |
| 真实 UNKNOWN 结果注入 | 未在生产真实链路人为注入（由后端既有自动化与客户端 JVM 测试覆盖） | 未执行（标注） |

## 3. 真实费用状态

- 创建的真实分析任务：**1 个**（符合所有者“仅允许创建一个真实 AI 分析任务”授权）。
- 任务在服务端 5 元硬上限/一次性授权范围内完成；客户端无生产账本/BSS 只读权限，**实际扣费金额待项目所有者核对**（不伪造账单数字）。
- 无重复创建、无重复上传、无自动重试引发的额外费用。
- 未修改生产预算、授权门禁、后端代码或配置。

## 4. 本轮代码修复

1. **DEF-01（P2，已修复）**：确定性授权门禁 409（`one_job_limit_reached`、`authorization_expired`、`authorization_revoked`）不再误判为“创建结果未知”；其余 409（如 `idempotency_conflict`）、网络/5xx/401 等仍保守保护。新增 2 项 JVM 测试。
2. **DEF-02（P1，已修复）**：作品库文件名校验不识别新片段/合并导出命名，导致新导出显示“文件不存在”且不可应用内预览；修复 `ManagedExportFileNames` 统一识别历史+新命名，新增 2 项 JVM 测试，实机验证 8 个作品全部识别并可预览。
3. **DEF-03（P3，已修复）**：合并导出设置摘要错误显示“3 个 MP4”；修正 `ProjectExportPreview.outputCount` 合并模式返回 1，新增 1 项 JVM 测试。
