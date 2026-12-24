# AI-04-FIX-02：Android 授权限制与失败状态展示

- 分支：`feat/ai-04-cloud-analysis-recovery`（追加到原 Android PR #183）
- 日期：2026-12-24
- 范围：Legacy / Grant 重分析能力识别、操作前授权限制提示、服务端授权错误展示、禁止无限等待/重试、保留原高光与审核数据；配套 AI-04 真机 E2E 扩展。

## 1. 能力识别与安全降级

- 继续以 `GET /api/mobile/v1/capabilities` 的 `features` 为唯一能力来源：
  - `highlight_reanalysis` 必须在 features 中且 upload/analysis/highlights 能力开启时才允许重分析；
  - Legacy 策略（`g4b-one-job-v1`）及旧后端不返回该 feature，Android 门禁 `canReanalyzeHighlights=false`，按“未开放”安全降级，不假设具备权限。
- `DefaultAiRepository.reanalyzeHighlights` / `FakeAiRepository.reanalyzeHighlights` 保持能力门禁前置：能力缺失时返回 `AiFailure.CapabilityDisabled("highlight_reanalysis")`，不发送 HTTP 请求、不创建操作日志、不进入排队。
- Grant v2 策略且服务开启重分析时后端返回 `highlight_reanalysis`，Android 正常展示入口并可提交。

## 2. AI 工作台授权提示说明

- **操作前提示（结果页）**：
  - 高光能力可用但 `highlight_reanalysis` 不可用时（Legacy 或旧后端），隐藏“调整高光偏好”入口，并在高光列表/空结果区域展示 `ai-reanalysis-unavailable` 提示：“当前服务或授权策略未开放高光重新推荐；仍可查看、审核并使用现有高光结果。”
  - 设置页能力摘要（`aiServiceCapabilitySummary`）同步展示“重新推荐未开放”，与实际门禁一致。
- **重分析页授权提示**：
  - 能力缺失时展示 `ai-reanalysis-authorization-unavailable`： “当前授权不支持重新推荐，已保留现有分析与审核结果。”
  - 提交按钮保持禁用；不进入排队、不展示“正在排队”状态。
- **服务端授权错误展示**（`AiErrorCodes` 与 Backend 对齐）：
  - `authorization_scope_mismatch` / `authorization_expired` / `authorization_revoked` / `one_job_limit_reached`：明确展示“当前授权策略不支持高光重新推荐，已保留原分析结果与审核”；设置 `reanalysis.authorizationRejected=true`，禁用继续提交，不进入 `outcomeProtected`（不伪装为排队/结果未知），不自动重试。
  - `authorization_gate_unavailable`：展示“授权状态暂时不可用，已保留原分析结果与审核，请稍后重试或检查授权配置”，按明确失败处理，不进入无限等待。
  - `restore_safety_gate`：展示“服务已暂停付费分析，已保留原分析结果与审核，请稍后重试”，不自动重试。
  - `unsupported_feature`：展示“当前服务未开放高光重新推荐，已保留原分析结果与审核”，禁用继续提交。
- **保留数据**：所有授权/能力失败路径均不清除 `job.result`、本地审核缓存、云端审核记录或导出数据；用户可返回结果页继续查看/审核/导出原结果。
- **不确定结果保护保持**：原有的“结果未知可能计费”保护（网络中断、超时、`highlight_outcome_unknown`、`remote_may_bill` 等）继续要求先核验云端；明确的授权拒绝不走该路径。

## 3. 修改文件

- `domain/ai/model/AiFailure.kt`：补充授权相关错误码常量（`authorization_scope_mismatch`、`authorization_gate_unavailable`、`restore_safety_gate`、`unsupported_feature`）。
- `ui/ai/AiWorkspaceUiState.kt`：`AiReanalysisUi.authorizationRejected`。
- `ui/ai/AiWorkspaceViewModel.kt`：
  - 明确授权错误不属于模糊/计费未知失败，直接结束 submitting、清除保护记录并保留原结果；
  - 新增授权拒绝处理分支与用户可读错误文案；
  - `authorizationRejected` 阻止继续提交；
  - `isAmbiguousReanalysisFailure()` 排除已明确业务错误码（403/授权 409/503 门禁等）。
- `ui/ai/AiWorkspaceScreens.kt`：重分析页授权限制提示；授权拒绝后禁用提交。
- `ui/ai/AiResultsScreen.kt`：结果页在能力不支持重分析时展示真实授权限制提示。
- `app/src/androidTest/.../Ai04CloudRecoveryE2eDeviceTest.kt`：Legacy 能力断言与本地拒绝、直接 API 403、API/Worker 重启后 Legacy/Grant 最终状态验证。
- `docs/management/ai-04-e2e/scripts/run_e2e.py`：新增 `legacy-gate-restart`、`reanalysis-restart` 阶段与断言。
- 测试：`AiWorkspaceViewModelTest`、`AiWorkspaceScreenTest` 新增授权能力/拒绝/提示测试。

## 4. 自动化验证

- Android JVM 单测：`./gradlew :app:testDebugUnitTest` → **1180 passed, 0 failed, 0 skipped**。
  - 新增：`legacyCapabilitiesDisableReanalysisSafelyAndKeepResults`、`reanalysisAuthorizationScopeRejectionKeepsResultsAndStopsSubmitting`、`cloudFailedJobShowsFailureAndKeepsPublishedResult`。
- 构建：`:app:assembleDebug`、`:app:assembleDebugAndroidTest` → BUILD SUCCESSFUL。
- Lint：`:app:lintDebug` → BUILD SUCCESSFUL（JDK21 的 Lint UAST 分析进程触发 JVM 21.0.2 C1 编译器崩溃 `Field too big for insn`，改用本机已安装的 JDK 17 执行同一 Gradle 任务通过，仅环境规避，未改项目配置/代码）。
- 真机 UI 测试：`./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceScreenTest` → **30 passed, 0 failed**（OPPO PGFM10 / Android 16 / API 36）。
  - 新增：`legacyCapabilityShowsReanalysisUnavailableNoticeAndKeepsResults`、`authorizationRejectedReanalysisDisablesSubmitAndShowsError`。
- 真实设备 E2E（OPPO PGFM10 / Android 16 / API 36，隔离 SQLite + Fake OSS + Mock ASR/LLM，零真实付费调用）：
  - **场景 A Legacy**：能力 `canReanalyzeHighlights=false`；repository 本地返回 `CapabilityDisabled` 不发请求；直接 API 返回 403 `authorization_scope_mismatch`；无新 queued/预算/供应商调用；原结果/审核保留；API/Worker 重启后仍 `completed:v2` 且能力为 false。
  - **场景 B Grant v2**：能力 `canReanalyzeHighlights=true`；重新分析成功生成 v3；v1/v2 历史版本与 hash 不变；审核迁移后区间不变；预算/调用记录正确；API/Worker 重启后仍 `completed:v3` 且审核/历史版本一致。
  - 证据：`docs/management/ai-04-e2e/ACCEPTANCE.md`、`docs/management/ai-04-e2e/evidence/e2e-report.json`。

## 5. 未解决风险

1. 真实后端下 UI 手工逐屏点击冒烟未执行；由 JVM ViewModel 测试、Compose 设备测试与生产代码路径 E2E 覆盖。
2. 仅单台 OPPO Android 16/API 36 设备参与本轮 E2E，未覆盖 API 28–35 与其他品牌。
3. Grant v2 服务级能力可开放但单任务批次可能未含 `highlight_reanalysis`；此时服务端 403 后界面展示授权限制并禁用继续提交，用户需通过新的合规授权批次/任务重新分析。
