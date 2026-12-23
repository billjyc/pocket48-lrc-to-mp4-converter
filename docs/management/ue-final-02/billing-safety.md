# 异常与计费保护验证（任务 I）

- 执行日期：2026-12-23
- 原则：生产真实服务未人为制造故障、未批量提交任务；异常与计费保护由本轮实际 409 场景 + 自动化测试覆盖。

## 1. 本轮真实服务实测（零费用）

| 场景 | 实测结果 |
| --- | --- |
| 真实创建被服务端门禁拒绝（409 `one_job_limit_reached`） | 未创建任务、`job_id=null`、无模型调用；客户端未自动重试 |
| 重复点击/显式“核验原请求” | 使用**同一幂等键**与冻结请求快照重放；服务端仍 409；未创建第二个任务、未重复上传、未重复计费 |
| 未知提交结果保护 | 保留原幂等键与冻结参数；禁止 `forceNew` 绕过（JVM 测试）；仅明确确认后核验 |
| 本地编辑数据 | 失败/恢复过程中项目样式、导出区间、待核验任务保持不丢失 |
| 敏感信息 | 证据/日志/UI dump 无密码、Token、签名 URL；访问令牌未打印 |
| 不同账号隔离 | 真实服务仅使用单一授权测试账号；跨账号隔离由 `Ai02CacheAndAccountDeviceTest`、`DefaultAiRepositoryTest`、`AiSessionJournalAndConsistencyTest` 等覆盖 |

## 2. 自动化测试覆盖矩阵（本轮执行结果见 `regression-report.md`）

| 异常/保护项 | 覆盖用例（示例） | 结果 |
| --- | --- | --- |
| 登录过期 / 401 | `DefaultAiRepositoryTest#unauthorized401...`、`AiPanelWorkflowTest#signedOutAndExpired...` | PASS（JVM/设备） |
| 权限不足 / 403 / 429 / 5xx / 无效 JSON / 版本不兼容 | `HttpAiMobileApiTest`、`DefaultAiRepositoryTest`、`AiServiceSettingsScreenTest` | PASS |
| 上传失败 / 凭据失效 | `AiAudioUploadCoordinatorTest`（upload_missing/expired/重复核验等） | PASS |
| 创建超时 / 结果未知 | `AiAudioUploadCoordinatorTest`（取消/恢复/同键重放/冻结）、`AiOperationRestartPersistenceTest` | PASS |
| 重复点击分析 | `AiWorkspaceViewModelTest`、`AiPanelWorkflowTest`（提交中禁用/去重） | PASS |
| 断网重试 | `D3AiRecoveryUiTest`、`Ai02CacheAndAccountDeviceTest` | PASS |
| Worker 暂不可用 / 预算不足 / 高光失败 / 取消 / 重试恢复 | `DefaultAiRepositoryTest`、`AiPanelWorkflowTest`、`ClipsPanelWorkflowTest`、`AiClipBatchExportDeviceTest`(4) | PASS |
| 同账号重登恢复 / 不同账号切换隔离 | `DefaultAiRepositoryTest`、`AiSessionJournalAndConsistencyTest`、`Ai02CacheAndAccountDeviceTest`(4) | PASS |
| 普通创作在 AI 不可用时仍可用 | `UnifiedWorkspaceTest`、`AiPanelWorkflowTest#readyUnavailable...`、真实普通路线导出 | PASS |
| 幂等键与授权门禁明确拒绝分类 | **本轮修复**：`AiAudioUploadCoordinatorTest#definitiveOneJobGateRejectionOnFirstCreateFailsWithServerMessageInsteadOfUnknown`、`#ambiguousConflict409OnFirstCreateStillRequiresVerification` | PASS |

## 3. 计费与费用

- 真实任务创建数量：**0**（服务端门禁拒绝）。
- 真实付费 ASR/LLM 调用：**0**；模型费用 **0 元**。
- 仅发生 1 次真实 OSS 上传（6,891,211 bytes），按后端设计属于已授权音频上传，不触发模型费用；对象清理由服务端 Worker 按绑定窗口处理（本轮无主机/DB 访问，未读取账本）。
- 幂等保护：客户端保留原任务与原幂等键；未换键重试、未新建任务。
- 未修改生产预算、未开启额外付费能力、未绕过安全门禁。

## 4. 本轮代码修复（P2：状态分类准确性）

- 现象：生产返回明确 409 `one_job_limit_reached`（授权门禁拒绝，未插入任务）时，客户端首次创建把所有 409 都按“结果未知”处理，界面显示“创建分析请求的结果未知，可能已受理”，并弹出“核验可能产生费用”的确认，掩盖了真实拒绝原因“本次授权仅允许一个分析任务”。
- 修复：在 `AiAudioUploadCoordinator.isCreateOutcomeAmbiguous` 中仅将**明确的授权门禁拒绝码**（`one_job_limit_reached`、`authorization_expired`、`authorization_revoked`）在 HTTP 409 下视为确定性失败；其余 409（如 `idempotency_conflict`）及未知/网络/5xx/401 等仍保守按结果未知处理。
- 影响：确定性门禁拒绝时显示服务端错误信息且不冻结幂等核验；不会新建任务、不会重复计费；已有待核验记录在恢复时因 `priorOutcomeUnknown=true` 仍保持原保守保护。新增 2 项 JVM 测试，全量 1141 单测通过，设备回归通过。
