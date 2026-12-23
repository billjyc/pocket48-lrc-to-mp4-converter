# AI 路线端到端验收（任务 E）

- 执行日期：2026-12-23
- 被测构建：`f3ab729` + `ec35868` + `ddd3033`（Debug / AndroidTest）
- 重要原则：**模拟服务与真实服务严格分开记录**。本轮未读取/打印/提交任何用户密钥、密码、Token，未绕过认证，未创建真实付费任务，未修改服务器配置。

## E-01 模拟环境（Fake / 夹具后端）

Debug 构建 `AI_USE_FAKE=true`，使用 `FakeAiRepository` / `FakeAiAudioUploads` 与本地夹具；导出链路为真实 Media3 编码与 MediaStore 发布。本轮在 API 36 模拟器（`evidence/api36-ai.txt`，42 项）与 API 31 真机（`evidence/api31-ai.txt`，42 项）全部通过。

| # | 验证项 | 结果 | 自动化用例 |
| ---: | --- | --- | --- |
| 1 | AI 授权状态（未登录/过期/不可用/无音轨） | PASS | `AiPanelWorkflowTest#signedOutAndExpiredPanelsRequireExplicitEntryAndEmitNoAiEvents`、`readyUnavailableAndUnsupportedStatesOnlyActOnExplicitUserAction`、`consentShowsScopeFeeOptionalDanmakuAndLocksDuplicateConfirmation`、`AiServiceSettingsScreenTest`(2) |
| 2 | 创建分析任务（显式确认、幂等） | PASS | `AiPanelWorkflowTest#consentNewAnalysisDialogRequiresExplicitReuseOrNewChoice`；JVM `AiWorkspaceViewModelTest`、`DefaultAiRepositoryTest`（1139 单测） |
| 3 | 轮询任务进度 / 后台进度 | PASS | `AiPanelWorkflowTest#uploadPreparationShowsProgressCancelAndRecoveryActions`、`runningPanelShowsBackgroundProgressAndCancelDialog` |
| 4 | 分析期间继续编辑（切面板不丢进度/播放位置、不重复发事件） | PASS | `AiPanelWorkflowTest#switchingPanelsWhileTaskRunsKeepsProgressAndPlaybackWithoutReemittingEvents` |
| 5 | 分析失败 / 部分失败（不自动重试、不重复创建） | PASS | `AiPanelWorkflowTest#partialFailureKeepsSummaryRetryGuardAndDoesNotAutoRetry`、`failedAndCancelledPanelsExposeRetryResyncWithoutReupload` |
| 6 | 重试 / 恢复（同步中失败、取消后恢复、离线缓存） | PASS | `AiPanelWorkflowTest#syncPendingAndFailedWithResultOfferRecoveryWithoutCreatingNewTask`、`offlineCachedResultShowsNoticeAndResyncsWithoutCreatingTask`、`failedAndCancelledPanelsExposeRetryResyncWithoutReupload`；`D3AiRecoveryUiTest`(2) |
| 7 | 恢复任务（进程/账号隔离/历史任务） | PASS | `AiPanelWorkflowTest#foreignProjectTaskIsHiddenAndOwnTaskReturnsAfterSwitchingBack`；`AiClipRecoveryDeviceTest` 为既有两阶段进程强杀证据（本轮未重跑，见 `qa-gap-reconciliation.md`） |
| 8 | 获取推荐高光（展示） | PASS | `Ue06EndToEndFlowTest#aiHighlightAddEditReorderPreviewSaveAndReopenKeepsExactContract`、`ClipsPanelWorkflowTest#aiPanelAddsHighlightOnceAndDuplicateShowsInlineFeedback` |
| 9 | 审核高光片段（采用/拒绝/恢复） | PASS | `Ai03CloseoutDeviceTest#fixtureHighlightReviewEditColdStartAndBatchExportOnDevice`（夹具高光，非云端结果） |
| 10 | 修改片段时间（非法输入不保存） | PASS | `ClipsPanelWorkflowTest#editDialogPreservesSubMillisecondPrecisionAndValidatesBoundaries`、`AiClipExportDeviceTest`（夹具高光编辑后真实切片导出）；JVM `AiHighlightReviewRulesTest` |
| 11 | 添加手动片段（与 AI 高光共用列表） | PASS | `ClipsPanelWorkflowTest#mixedManualAndAiClipsShowSourceRestoreOriginalAndInvalidBadge`、`Ue06EndToEndFlowTest` |
| 12 | 实际导出剪辑结果（单片段 / 批量 / 取消 / 部分失败重试） | PASS | `AiClipExportDeviceTest`(1)、`Ai03CloseoutDeviceTest`(1)、`AiClipBatchExportDeviceTest`(4：串行导出 3 片段、唯一命名、部分失败重试、取消不发布) |
| 补充 | 任务中心 / 账号隔离 / 迟到回调 / 可访问性 | PASS | `TaskCenterScreenTest`(9)、`D3AccessibilityReviewTest`(5)、`D3PermissionAccessReviewTest`(3)（API31 真机本轮执行） |

## E-02 真实服务审计与结果

### 2.1 配置与契约审计

| 检查项 | 现状（源码审计） |
| --- | --- |
| App API Base URL | 无硬编码正式服务地址；由用户在设置/登录页输入，必须为 HTTPS（`AiServiceAddress.parse`），规范化去尾部 `/` 并剥离已含的 `/api/mobile/v1` |
| 登录接口契约 | `POST {base}/api/mobile/v1/auth/login`，请求体 JSON `{username, password}`，响应 `access_token / token_type / expires_at`（`HttpAiMobileApi`、`AiJsonCodec`） |
| Debug 配置 | `applicationIdSuffix=.debug`，`AI_USE_FAKE=true`，`AI_PRODUCTION_ENABLED` 默认 `false` → `FakeAiRepository`，**不发起真实 HTTP**。因此 Debug 包不可能完成真实服务登录 |
| Release 配置 | `AI_USE_FAKE=false`，`AI_PRODUCTION_ENABLED` 默认 `false` → `DisabledAiRepository`（所有 AI 调用返回“AI 服务未启用”）。仅在显式 `-PaiProductionEnabled=true` 时启用真实网络 |
| 内部联调构建 `aiInt` | 独立 applicationId `.aiint`、`AI_USE_FAKE=false`，需 `-PaiIntProductionEnabled=true -PaiIntServerHost=<host>`，`GatedAiMobileApi` 仅放行该主机 |
| Token 读取与持久化 | `AiCredentialFileStore` 写入应用私有 `noBackupFilesDir/ai/credentials.bin`（AES-GCM + Android Keystore 加密，原子写入）；不可解密时清除并要求重新登录 |
| Token 过期与 401 处理 | 本地 `expiresAtMs` 判定 `Expired`；服务端 401 经 `handleUnauthorized` 使当前会话过期并清除凭据，同账号重新登录后恢复待处理操作（`DefaultAiRepositoryTest#unauthorized401ExpiresSessionAndSameAccountResumesPendingCreateWithSameKey` 等 JVM 用例） |
| 认证请求头 | 业务请求显式 `Authorization: Bearer <token>`（`HttpAiMobileApi.authenticated`），不写入日志 |
| 服务端错误处理 | 严格解析失败响应模型（含 `error/retryable/status`），`401/429/5xx` 等分类映射到可追踪失败与可重试策略；未知提交结果冻结幂等键、不自动重放 |
| 开发/生产差异 | Debug=Fake；Release 默认 Disabled；`aiInt` 仅受控主机联调；真实付费门禁与后端 `MOBILE_BUDGET_CNY`、单任务授权、一次性授权门禁共同约束 |

### 2.2 本轮真实服务结果

| 项 | 状态 | 说明 |
| --- | --- | --- |
| 真实 AI 登录 / 授权 | **BLOCKED** | 无已授权的可用测试账号与有效测试服务地址；历史验收（`docs/management/ue10/UE10-CLOSEOUT-REPORT.md` §4，2026-12-23，`2417695`）记录“已获口头授权但服务器 401 拒绝登录”。本轮未尝试输入任何真实凭据或绕过认证 |
| 真实 ASR / LLM / OSS / 计费 | **BLOCKED** | 需费用授权与后端门禁开启；不得擅自创建付费任务 |
| 真实服务历史正向链路（非本轮） | PASS WITH NOTES（历史） | `docs/management/ai-int/AI-INT-real-service-joint-acceptance.md` / `docs/management/release/ue-final/ai-acceptance.md`（2026-12-20，Backend `3842395`）：1 个真实任务完成上传→ASR→总结；高光返回 0 条，真实高光正例与 BSS 计费流水未验证 |
| 模拟服务 | PASS | 见 E-01（API36/API31 各 42 项） |

### 2.3 最小解除阻塞条件

1. 提供已授权测试账号、可用测试服务地址（HTTPS）与明确的费用授权/预算上限；
2. 使用 `aiInt` 构建（`-PaiIntProductionEnabled=true -PaiIntServerHost=<测试主机>`）或获批准的 Release 正式门禁配置；
3. 后端侧确认该账号可登录（解决历史 401：核对账号口令、账号状态、服务端开关与 IP/域名可达性）并开启对应能力；
4. 验收后按 `docs/management/ai-int/` 模板记录脱敏证据与实际账单，不写入任何凭据/Token。

### 2.4 当前 401 排查建议（仅分析，未改动）

- 历史 401 出现在真实服务登录环节；从客户端契约看登录请求与错误处理均有测试覆盖（`HttpAiMobileApiTest`、`DefaultAiRepositoryTest` 1139 单测内）。
- 高概率原因在服务端：账号不存在/口令不一致/账号被禁用/登录限流或测试环境与生产域名不一致。建议在获批后用同一账号直连测试服务（脱敏记录）确认响应体错误码，再决定是否需要客户端或后端修复。
- 未发现需要修改 Android 客户端登录契约的确定性缺陷，本轮不修改认证代码。

## 结论

- **模拟链路完整 PASS**：授权门禁、创建/轮询/失败/重试/恢复、继续编辑、高光展示/审核/微调/手动片段、真实切片与批量导出均在当前构建通过。
- **真实服务 BLOCKED**：与历史结论一致，缺账号/授权与可用服务；不满足 #108 “真实 AI 验收达到原 Issue 要求”，因此 #108/#100 不建议本轮关闭。
