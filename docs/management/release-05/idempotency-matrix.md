# RELEASE-05 幂等、防重复计费与异常恢复矩阵（D01–D30）

- 日期：2026-12-22
- 零真实付费：全部为 Fake/Mock 供应商 + 临时 SQLite；真实供应商调用 0、真实费用 0 元。
- 执行层说明：
  - **CP-E2E**：本轮新增真实跨进程 HTTP/TLS 端到端（真实 API/Worker 进程 + 真实 MobileAnalysis + Mock 供应商 + 磁盘假 OSS），证据 `evidence/backend-e2e/*.json`；
  - **MTX**：隔离后端在进程内 ASGI 的 AI01–AI20 矩阵（真实 `/api/mobile/v1`、真实 MobileService/Repository/Worker、Fake 供应商），21 行 PASS，证据 `evidence/ai-matrix/verify-ai-matrix.log`；
  - **BE-PY**：后端隔离 pytest（真实 API/MobileAnalysis/Worker/预算/单任务门禁代码，Mock HTTP）；
  - **AND-JVM / AND-DEV**：Android JVM 测试 / OPPO 真机仪器化（脚本化 API 或本轮 CP-E2E 真机测试）。
- 每个 CP-E2E/MTX 行记录：上传/创建/查询次数、幂等键复用、uploadId/jobId、新增 Job 数、供应商调用、账本变化、终态与重复计费风险。

## 1. 跨进程 E2E 实测关键数值

| 场景 | HTTP 创建请求 | 状态查询 | 幂等键 | 新增 Job | ASR submit / result | LLM summary / highlight | 账本（micros，1 CNY=1e6） | 终态/提示 |
| --- | ---: | ---: | --- | ---: | --- | --- | --- | --- |
| 主链路（响应丢失 + 5 并发重放 + 再次重放 + 冲突 + 门禁） | 8（丢失 1 + 并发 5 + 重放 1 + 冲突 1；不含门禁新键另计） | 0（创建期） | `create-main` 复用；不同参数同键被 409 拒绝 | **1** | 1 / 1 | 1 / 1 | limit 5,000,000；spent 3,520；reserved 0；unknown 0 | completed；summary 2 章、highlights 1 条 |
| 同键不同参数 | +1 | — | 同键 | 0 | 0 | 0 | 未变 | 409 `idempotency_conflict` |
| 一次性门禁二次创建（新键/新上传） | +1 | — | 新键 | 0 | 0 | 0 | 未变 | 409 `one_job_limit_reached`；gate=consumed |
| 已知 jobId 重进（3 状态 + 2 结果） | **0** | 5（含 2 result） | 未创建 | **0** | **0 / 0** | **0 / 0** | 未变 | 结果版本稳定 |
| 响应超时/再超时/原键恢复 | 3（两次 ReadTimeout + 一次成功） | 轮询 | 同键 3 次 | **1** | 1 / 1 | 1 / 1 | spent 3,520；reserved 0；unknown 0 | completed |
| API 运行中重启 | 0 | 轮询 | 原 jobId | **0** | 1 / 1 | 1 / 1 | spent 7,040（累计 2 任务）；reserved 0；unknown 0 | completed |
| Worker 运行中强杀（LLM 阶段） | 0 | 轮询 | 原 jobId | **0** | 1 / 1 | **1** / 0 | spent 9,440；reserved 0；**unknown 83,366** | partial_failed `summary_outcome_unknown`；不自动重放 |
| 队列中取消 | 0 | 轮询 | 原 jobId | **0** | **0 / 0** | **0 / 0** | 未增加 | cancelled；result 409 |
| 故障：ASR 429 | 1 | 轮询 | 新键 | 1 | **1 / 0** | 0 / 0 | spent 0；reserved 0；**unknown 1,440,000** | failed `remote_outcome_unknown`；result 409 |
| 故障：ASR 5xx | 1 | 轮询 | 新键 | 1 | **1 / 0** | 0 / 0 | unknown 1,440,000 | failed `remote_outcome_unknown`；result 409 |
| 故障：ASR 提交超时（未知） | 1 | 轮询 | 新键 | 1 | **1 / 0** | 0 / 0 | unknown 1,440,000 | failed `remote_outcome_unknown`；result 409 |
| 故障：LLM 超时 | 1 | 轮询 | 新键 | 1 | 1 / 1 | **1** / 0 | spent 2,400；reserved 0；**unknown 83,366** | partial_failed `summary_outcome_unknown`；result 409 |
| 故障：LLM 非法 JSON | 1 | 轮询 | 新键 | 1 | 1 / 1 | **1** / 0 | spent 2,960；reserved 0；unknown 0 | partial_failed `summary_invalid`；result 409 |
| 故障：摘要语义校验失败 | 1 | 轮询 | 新键 | 1 | 1 / 1 | **1** / 0 | spent 2,960；reserved 0；unknown 0 | partial_failed `summary_invalid`；result 409 |
| 故障：高光语义校验失败 | 1 | 轮询 | 新键 | 1 | 1 / 1 | 1 / **1** | spent 3,520；reserved 0；unknown 0 | partial_failed `highlight_invalid`；result 200（仅已通过模块发布） |
| 故障：LLM usage 缺失 | 1 | 轮询 | 新键 | 1 | 1 / 1 | 1 / 1 | spent 2,960；reserved 0；**unknown 83,366** | **completed**（结果可用）但缺失 usage 的 LLM 费用按未知冻结，不按 0 结算 |
| 预算不足（limit 100 micros） | 1 | 轮询 | 新键 | 1 | **0 / 0** | **0 / 0** | spent 0；reserved 0；unknown 0 | failed `budget_exceeded`（供应商调用前阻断） |
| 发送前失败（端口无监听） | 0 到达服务端 | 0 | — | **0** | 0 / 0 | 0 / 0 | 未变 | 客户端连接失败；服务端零新增 |

## 2. D01–D30 逐项结论

| 编号 | 场景 | 执行层与关键断言 | 结果 |
| --- | --- | --- | --- |
| D01 | 连续点击创建分析 | CP-E2E：同键并发 5 次 + 重放 → 1 Job、1 条 create action；同键冲突 409。AND-JVM：`AiAudioUploadCoordinatorTest` 重复提交/同键恢复。 | PASS |
| D02 | 同一幂等键并发创建 | CP-E2E：5 个并发请求全部返回同一 jobId，DB jobs=1；MTX AI02：5 并发 jobsAdded=1。 | PASS |
| D03 | 同幂等键不同参数 | CP-E2E：409 `idempotency_conflict`，jobs=1，冻结参数未变；MTX AI08 同。 | PASS |
| D04 | 创建成功但响应丢失 | CP-E2E：代理转发后端后丢弃响应 → 客户端异常；同键重放返回同一 jobId，jobs=1。MTX AI03 同。 | PASS |
| D05 | 创建请求发送前失败 | CP-E2E：连接无监听端口失败，jobs 未增加；Android JVM：网络失败不写成功状态。 | PASS |
| D06 | 创建响应超时 | CP-E2E timeout 场景：客户端 ReadTimeout，服务端已创建 1 Job；同键恢复返回同一 jobId。 | PASS |
| D07 | 创建结果未知 | CP-E2E timeout：未知结果不新建；Android JVM：`unknownCreateOutcomeBlocksResubmitAndResumesWithSameKey`、`unknownCreateOutcomeRestoresAndResumesWithoutDuplicateCreation`。 | PASS |
| D08 | 原请求核验再次超时 | CP-E2E timeout：第二次仍 ReadTimeout；第三次同键返回同一 jobId，jobs=1，ASR/LLM 各 1；MTX AI07 同。 | PASS |
| D09 | 已知 jobId 后重新进入 | CP-E2E：仅状态/结果查询，创建请求 0、供应商 0、jobs+0；MTX AI09。 | PASS |
| D10 | 用户切换项目 | AND-JVM：`AiWorkspaceViewModelTest.activeTaskGuardPreventsCrossProjectOverwriteAndParallelTask`、`projectBindingRestoresProjectIdForSameAccountWithoutNewTaskAndNeverLeaksToOtherAccount`；后端按 upload/job 绑定隔离。 | PASS（Android JVM） |
| D11 | App 强制终止 | CP-E2E：设备测试重建 Repository/文件存储后恢复会话与结果快照，不产生新创建/供应商调用；AND-JVM：`processRestartRestoresTaskAndResumesWithPersistedIdempotencyKey`、`AiOperationRestartPersistenceTest`；真实操作系统强杀历史由 D3-04/AI-02 设备阶段记录（本轮未重跑 OS 强杀流程）。 | PASS（可重启恢复）；OS 强杀本轮 NOT RE-RUN |
| D12 | API 重启 | CP-E2E ops：任务运行中终止并重启 API，Worker 独立完成，供应商各 1、jobs+0、账本一致；MTX AI11。 | PASS |
| D13 | Worker 重启 | CP-E2E ops：LLM 阶段强杀 Worker 后重启，租约过期回收 → partial_failed `summary_outcome_unknown`，llm_summary=1 无自动重放，账本 unknown 83,366；MTX AI12、BE-PY `test_mobile_worker_cli.py`/`test_paid_call_safety.py`。 | PASS |
| D14 | ASR 429 | CP-E2E faults：供应商调用 1 次后 failed `remote_outcome_unknown`，不重试、不重复请求，预留转入 unknown 1,440,000；BE-PY paid-call safety 覆盖 429 分类。 | PASS |
| D15 | ASR 5xx | CP-E2E faults：failed `remote_outcome_unknown`，调用 1 次，unknown 1,440,000，无自动重放。 | PASS |
| D16 | ASR 网络结果未知 | CP-E2E faults：提交超时 → failed `remote_outcome_unknown`，调用 1 次，unknown 1,440,000；MTX AI19 冻结 1,440,000 不重放。 | PASS |
| D17 | LLM 超时 | CP-E2E faults：partial_failed `summary_outcome_unknown`，llm_summary=1，ASR 已结算 2,400，summary 冻结 unknown 83,366。 | PASS |
| D18 | LLM 返回异常 JSON | CP-E2E faults：partial_failed `summary_invalid`，llm_summary=1，无自动重放；BE-PY `test_mobile.py`/`test_paid_call_safety.py`。 | PASS |
| D19 | 摘要语义校验失败 | CP-E2E faults：evidence 非法 → partial_failed `summary_invalid`，llm_summary=1。 | PASS |
| D20 | 高光结果校验失败 | CP-E2E faults：evidence 越界 → partial_failed `highlight_invalid`，llm_highlight=1，已完成摘要仍发布（result 200），失败模块不发布假高光。 | PASS |
| D21 | usage 缺失 | CP-E2E faults：任务可完成但摘要用量无法确认 → 该调用转入 unknown 冻结 83,366，不按 0 结算；BE-PY `test_mobile_budget.py`/`test_paid_call_safety.py`。 | PASS |
| D22 | 无可用预算 | CP-E2E budget：limit=100 micros，创建后失败 `budget_exceeded`，供应商调用 0，账本无预留/支出；MTX AI20-BUDGET。 | PASS |
| D23 | 一次性授权已消费 | CP-E2E main：新键/新上传二次创建 → 409 `one_job_limit_reached`，jobs=1，gate=consumed；MTX AI20-AUTH。 | PASS |
| D24 | 任务等待期间退出登录 | CP-E2E main：注销后旧 token 访问 401；重新登录可见原结果，供应商调用 0、jobs+0；AND-JVM：账号切换/退出隔离即时清空且旧请求不可写新账号。 | PASS（等待中切号的 UI 层由 AND-JVM 覆盖） |
| D25 | 同一账号不同服务地址 | AND-JVM：`AiAccountScope(server, account)` 作用域隔离（`AiLocalStoresTest`/`AiWorkspaceViewModelTest`/`GatedAiMobileApiTest`）；本轮 JVM 全量通过。 | PASS（Android JVM） |
| D26 | A→B→A 快速切换 | CP-E2E main：A→B（404/409）→A 恢复本地快照；MTX AI15/AI16；OPPO 真机 `Ai02CacheAndAccountDeviceTest`/`Ai02WorkspaceDeviceTest`（70 项批）通过。 | PASS |
| D27 | AI 任务被用户取消 | CP-E2E ops：队列中取消 → cancelled，result 409，供应商调用 0；BE-PY `test_running_cancel_does_not_publish`。 | PASS |
| D28 | 重复打开分析结果 | CP-E2E main：3 次状态 + 2 次结果查询，创建 0、供应商 0；AND-JVM/设备缓存重开测试。 | PASS |
| D29 | 重复导出 AI 片段 | MTX AI18：不创建新分析、供应商 0；OPPO 真机 `AiClipBatchExportDeviceTest` 4 项、`AiClipExportDeviceTest` 1 项（70 项批）+ `Ai03CloseoutDeviceTest` 独立复跑通过。 | PASS |
| D30 | 网络恢复后重新进入应用 | OPPO 真机 `Ai02CacheAndAccountDeviceTest`（离线缓存、服务端完成后网络恢复不重复付费调用、账号隔离）本轮通过；CP-E2E 已知 jobId 重进无新增调用。 | PASS |

## 3. 一致性结论

- 全部已执行场景中：同一幂等键始终复用、未出现服务端重复 Job；未知结果不会自动新建或重放收费请求；一次性授权只消费一次；预算预留/结算/unknown 冻结与真实行为一致；已有 jobId 仅查询状态/结果。
- 未发现重复请求/重复计费风险；真实供应商计费流水核对为 **BLOCKED（Phase B 未授权）**，不将 Fake 账本冒充真实账单。
