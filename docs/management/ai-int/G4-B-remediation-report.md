# AI-INT G4-B Remediation 报告（Issue #56：移动端付费调用单次化安全修复）

日期：2026-12-18（CST）
关联：GitHub Issue #56、G4-B 阻断报告（`G4-B-execution-report.md`）

## 0. 结论

- **移动端付费调用“每个逻辑调用最多一次真实供应商请求”修复：完成并通过 Mock/全量测试**。
- **Qwen3.7-plus 单次计费输出上界：已验证并采用供应商可强制执行上限**：移动端 LLM 请求强制使用 `max_completion_tokens`（包含思维链 + 回答），官方文档声明实际输出与设置值最多可能存在 10 个 Token 误差；预算单次预留按 `请求上限 + 10 tokens` 计算，不再使用本地配置值冒充供应商硬限制。**G4-B 仍未重新放行**（按 Issue #56，需完成源码审核并重新执行所有者授权的 preflight/放行流程）。
- 本轮全部测试使用 Mock/Fake，无真实 ASR/LLM 调用、无新 Job、无上传/OSS 操作、无生产 Web 数据库修改、未提高 ¥5 预算上限、未修改 Android/媒体导出链路、未合并 main/部署/发布。

Backend 修复分支：`fix/ai-int-g4b-paid-call-safety`，基线 `c72c00fe0019d98ad7ffa3cfd6087db1afc6edd0` → **`f91d08c5349b332efc977b519bc5d69f543af71f`**（本批提交 `5d354df` 单次化 + `f91d08c` 供应商上界；已推送，未合并到 `chore/ai-int-g0-prep` 或 main）。
完整 Git Diff：`evidence/G4/g4b-remediation.diff`（1309 行）；`git diff c72c00f..f91d08c --stat`：

```text
 src/pocket48_summarizer/config.py                                  |  4 +-
 src/pocket48_summarizer/mobile/budget.py                           | 20 +-
 src/pocket48_summarizer/mobile/highlights/recovery.py              | 30 +-
 src/pocket48_summarizer/mobile/highlights/scan.py                  | 103 ++--
 src/pocket48_summarizer/mobile/summary.py                          | 41 +-
 src/pocket48_summarizer/mobile/worker.py                           | 15 -
 tests/test_highlight_recovery.py                                   | 56 +-
 tests/test_mobile.py                                               | 55 +-
 tests/test_mobile_budget.py                                        | 23 +-
 tests/test_paid_call_safety.py                                     | 626 +++
 10 files changed, 827 insertions(+), 146 deletions(-)
```

## 1. 修改文件清单

- `src/pocket48_summarizer/mobile/highlights/recovery.py`
  - `classify`：任何已有调用记录的 block（failed、done 无缓存、calling、unknown）均终止；`retry` 永远为空；仅零调用记录的 `fresh` 可分派。
  - `can_resume`：仅当缺失 block 全部为 `fresh` 且没有 unknown/exhausted 时允许（即不存在失败/未知调用时）。
- `src/pocket48_summarizer/mobile/highlights/scan.py`
  - 删除 `for cycle in range(3)` 重试循环与 `sleep(1)` 重新 dispatch；仅单次 `dispatch`。
  - 删除 429 的 `safe_to_repeat` 重试；429 变为终态 `highlight_rate_limited`（`retryable=False`）。
  - 删除 schema/JSON/语义校验失败后的第二次尝试；首次失败即终态 `highlight_invalid`（`retryable=False`）。
  - `reserve`：任何既有 call 行（failed/calling/unknown/done）都拒绝再次调用；attempt 固定 1，call_key 固定 `highlight:{job}:{scan_digest}:b{i}:a1:r{run_no}`；预算预留仍在同事务。
  - `dispatch`：3 并发槽；任一任务失败后停止启动新任务，等待/排空已启动并行任务后抛出首个失败；成功 peer 结果照常写入缓存并结算/冻结账本；取消时安全取消并 gather 活跃任务。
  - 删除失败模式依赖的 attempt 分支；失败立即抛出终态码，无返回重试路径。
- `src/pocket48_summarizer/mobile/summary.py`
  - `node`：已存在 `failed` 节点直接 `summary_invalid`；`unknown/calling` 直接 `summary_outcome_unknown`；仅 `done` 返回缓存；删除 failed 节点重试与 `calls<3` 分支；call_key 固定 `summary:{job}:v{version}:l{level}:n{index}:c1`。
  - `node` 异常：validation/JSON/语义/截断/429 等已知失败终态 `summary_invalid` 且 `retryable=False`；timeout/transport/HTTP 5xx 标记 `unknown` 且 `retryable=False`（新增 HTTP 状态上下文捕获）。
  - 移动 settings 强制 `llm_token_limit_field="max_completion_tokens"`（与 `external_retry_attempts=1`、`llm_max_output_tokens=2048` 一起）。
  - 保留 `run_wave` 的 `asyncio.gather(return_exceptions)` 并行排空行为，成功后缓存保留。
  - 账本：每次调用仍先预留，成功/失败有 usage 时按实际结算，无 usage/未知时冻结。
- `src/pocket48_summarizer/mobile/budget.py`
  - `llm_quote_micros`：要求 `llm_token_limit_field=="max_completion_tokens"` 且 `external_retry_attempts==1`；输出上界 = `llm_max_output_tokens + 10`（供应商文档容差）；否则 `budget_call_unbounded`；保留 `mobile_llm_max_billable_output_tokens` 仅作为应用侧 ceiling 校验。
- `src/pocket48_summarizer/config.py`
  - 更新 `mobile_llm_max_billable_output_tokens` 注释：仅应用上限校验，不替代供应商输出限制。
- `src/pocket48_summarizer/mobile/highlights/scan.py`
  - 除上述无重试改造外，移动 settings 强制 `llm_token_limit_field="max_completion_tokens"`（与 `external_retry_attempts=1`、`llm_max_output_tokens=1536` 一起）。
- `src/pocket48_summarizer/mobile/worker.py`
  - 删除 mobile safe-to-repeat 自动重新排队分支（原 `failure.retryable and failure.safe_to_repeat and attempt <= 2`）。失败/未知阶段不再自动 requeue。
- `tests/test_highlight_recovery.py`
  - 按新不变量重写恢复测试：prior failed/unknown/calling 不重派；done 无缓存不重建；仅 fresh 可分派；dispatch 失败后停止启动并排空 peers。
- `tests/test_mobile.py`
  - 更新旧自动重试用例预期：429/`repair`/`bad` 均只发出一次高光请求且终态失败；不再自动重试或用户重试；safe-to-repeat 不再自动排队。
- `tests/test_mobile_budget.py`
  - 更新单次报价与预算阻断测试：按 `max_completion_tokens + 10` 计算；`max_tokens` 或不可覆盖上限时拒绝。
- `tests/test_paid_call_safety.py`（新增 18 个 Mock HTTP 端到端用例）
  - 逐场景断言真实 MockTransport HTTP 请求次数与预算账本不变量；新增请求体断言移动 summary/highlight 仅发送 `max_completion_tokens`（2048/1536），不发送已废弃的 `max_tokens`。

## 2. 完整调用链审计表

| 付费调用链 | 逻辑调用键 | 供应商请求入口 | 客户端/业务重试审计 | 失败/未知语义 | 恢复/重试/重启/租约行为 |
|---|---|---|---|---|---|
| ASR 提交与轮询 `mobile/analysis.py::transcribe` | `asr:{job}:transcribing:{attempt}` | `DashScopeClient.submit` → `/audio/asr/transcription` | `DashScopeClient._post` 无重试循环；`submit` 单次；移动 worker 不再自动 requeue | 提交前 OSS 失败：无付费调用可重试；提交明确拒绝：ledger settle 0、`asr_submit_rejected` nonretryable；提交未知/超时：ledger freeze unknown、`remote_outcome_unknown` nonretryable；轮询超时/抓取失败：ledger freeze unknown、仅保留 remote_id | worker 重启/租约过期：已提交 ASR 仍只轮询同一 `remote_id`（GET 非付费），不会重新提交；未提交 unknown 被 worker/queue 阻断；`/retry` 仅恢复同一 remote task；`reconcile` 仅 GET 状态/免费 cancel，无 submit |
| 总结节点 `mobile/summary.py::node` | `summary:{job}:v{version}:l{level}:n{index}:c1` | `OpenAICompatibleClient.chat_json` → `/chat/completions` | 移动 summary 复制 `external_retry_attempts=1`，客户端循环/截断扩容不触发；节点层无重试（failed/unknown 均终止） | 429/JSON/schema/语义/截断：`failed`、node 状态 failed、`summary_invalid` nonretryable；timeout/transport/5xx：`unknown`、`summary_outcome_unknown` nonretryable；无 usage 冻结账本 | 已有 failed/calling/unknown 节点再次进入直接报错不发 HTTP；成功缓存 done 直接复用；并行 wave 排空成功 peer 后传播首个失败；worker 重启/租约过期 node calling→unknown 冻结，无第二次请求；`/retry` 对 nonretryable 返回 409 |
| 高光扫描 `mobile/highlights/scan.py` | `highlight:{job}:{scan_digest}:b{i}:a1:r{run_no}` | `OpenAICompatibleClient.chat_json` → `/chat/completions` | 移动 highlight 复制 `external_retry_attempts=1`；删除 scan cycle 重试、429 retry、schema retry；每 block 仅 attempt=1 | 429：失败终态 `highlight_rate_limited`；JSON/schema/语义/截断：失败终态 `highlight_invalid`；timeout/transport/5xx：`unknown`终态 `highlight_outcome_unknown`；有 usage 按实结算，无 usage 冻结 | 仅 fresh block 可分派；已有 failed/done无缓存/calling/unknown 均阻断（`highlight_invalid` 或 `highlight_outcome_unknown`）；失败时停止新启动并排空 3 槽活跃请求，成功 peer 缓存；重启/租约过期调用行仍阻断无第二次请求；`can_resume` 对含 failed/unknown 为 false，`/retry` 409 |
| 移动 Worker 调度 `mobile/worker.py::finish/run_one/claim` | — | — | 已删除 `safe_to_repeat` 自动 requeue；`claim` 对 transcribing failed 的 fresh 仅发生于尚未提交付费调用的前置失败；highlight 阶段 attempt 增加仍被 scan 的 block call 行阻断 | 失败/未知阶段直接 `failed/partial_failed`，`retryable` 由 StageFailure 决定（付费阶段失败均 nonretryable，除 ASR 轮询超时/结果抓取保留同 remote 轮询） | worker 重启 `budget.recover_after_restart` 冻结遗留账本 calling；lease 过期仅允许新 worker 继续同一阶段，但节点/块/call_key 已终止，无法产生第二次请求；取消/超时安全释放或冻结 |
| 高光恢复与缓存 `highlights/recovery.py` | 同上 | — | 无供应商调用 | 丢失 done payload 视 exhausted，不再生成 | 仅 fresh 可续跑；unknown/calling/exhausted 全部阻断；`can_resume` 仅全 fresh 返回 true |
| LLM 通用客户端 `clients/llm.py`（非移动 Web 共用） | — | `/chat/completions` | **未修改**；保留 Web 的 `external_retry_attempts`/truncation retry 行为 | 移动调用以 settings copy 固定 attempts=1 规避 | Web 行为不变；回归测试通过 |
| App 操作/恢复 `mobile/api.py` / `repository.py` | — | 仅读状态/结果/幂等 action | `POST analysis-jobs` 幂等键 action；`POST retry` 仅允许 `error.retryable`；GET/result 只读 | 付费阶段失败 nonretryable → 409；ASR 可重试只复用同 remote_id | 重复点击同幂等键返回原资源；重复 `GET`、重新登录、重复 `/retry`、重复 worker 扫描均无新供应商请求（测试断言） |

## 3. 测试矩阵与真实 Mock HTTP 请求计数

所有测试使用 `httpx.AsyncBaseTransport` / `MockTransport` 或 SQLite 内存库；无真实供应商调用。新文件 `tests/test_paid_call_safety.py` 18 passed；更新后的 `tests/test_mobile.py` / `tests/test_highlight_recovery.py` 全部通过。

| 场景 | 测试用例 | 断言的真实 Mock HTTP 请求计数 | 结果 |
|---|---|---|---|
| HTTP 429（高光） | `test_highlight_failures_make_exactly_one_provider_request[429]` | 高光 chat=1，总 chat=2（summary1+highlight1）；终态 `highlight_rate_limited`，retry 409；账本 frozen unknown | PASS |
| JSON 格式错误（高光） | `...[json]` | 高光 chat=1，总 chat=2；终态 `highlight_invalid`；HTTP200 有 usage 则按实结算 | PASS |
| Schema/语义校验失败（高光） | `...[schema]` | 高光 chat=1，总 chat=2；终态 `highlight_invalid`，不重派、不重试 | PASS |
| 输出截断（高光） | `...[truncated]` | 高光 chat=1，总 chat=2；终态 `highlight_invalid`（客户端 truncation retry 未触发） | PASS |
| Timeout（高光） | `...[timeout]` | 高光 chat=1，总 chat=2；终态 `highlight_outcome_unknown`，账本 unknown 冻结 | PASS |
| HTTP 5xx（高光 503） | `...[5xx]` | 高光 chat=1，总 chat=2；终态 `highlight_outcome_unknown`，账本 unknown 冻结 | PASS |
| 429/JSON/schema/截断/timeout/5xx（Summary） | `test_summary_failures_make_exactly_one_provider_request[...]` 6 组 | 每次 summary chat=1、transcription=1；终态 `summary_invalid`（已知）或 `summary_outcome_unknown`（timeout/5xx）；retry 409；无二次请求 | PASS |
| 并行请求部分失败 | `test_parallel_partial_failure_drains_peers_caches_success_and_never_retries` | 3 块并行：highlight chat=3（3 个活跃槽全部发出，1 失败 2 成功）；summary chat=4；总计 7；失败后停止新启动；2 个成功块缓存、1 个 unknown；retry 后仍为 3 高光请求 | PASS |
| Worker 重启（高光在途） | `test_worker_restart_during_highlight_call_never_resends` | 高光 chat=1，总 chat=2；取消在途后 budget reserved→unknown；新 worker 重 claim 只终态失败，不再发 HTTP；retry 409 | PASS |
| Lease 过期（Summary 在途） | `test_lease_expiry_during_summary_call_never_resends` | summary chat=1；新 worker 取得过期租约后因 node calling 立即 `summary_outcome_unknown`，不再发 HTTP；账本 reserved=0、unknown>0 | PASS |
| ASR Job Resume + 重复点击 | `test_asr_poll_resume_and_duplicate_retry_never_resubmit` | transcription 请求=1；remote GET=2；summary chat=1；重复/不同幂等键 retry 不新增 transcription | PASS |
| App 恢复/重复操作 | `test_app_recovery_and_duplicate_actions_do_not_issue_new_requests` | 成功后 GET/re-login/worker/retry：transcription=1、summary=1、highlight=1、总 chat=2，calls 列表完全不变 | PASS |
| 供应商硬上限参数 | `test_mobile_llm_requests_use_provider_enforced_max_completion_tokens` | 2 次 chat 请求仅携带 `max_completion_tokens`（2048/1536），不含 `max_tokens`；预算实际支出 < 1 元 | PASS |
| 旧回归（429/坏 JSON/未知/5xx） | `tests/test_mobile.py::test_highlight_pipeline[limited/repair/bad/unknown/unavailable/deadline]` | 高光 chat=1、总 chat=2（总 calls=5 含 ASR 3）；终态失败、retry 409、无二次请求 | PASS |
| Summary failed 恢复 | `tests/test_mobile.py::test_real_mobile_analysis_with_mock_http[retry]` | summary chat=1；终态 `summary_invalid`、retry 409、无二次请求 | PASS |
| 无自动 safe-repeat 重排 | `tests/test_mobile.py::test_safe_retry_budget_and_retention` | fake adapter 失败后直接 failed，不自动 queued；用户 retry 后才完成 | PASS |
| 高光恢复/缓存不变量 | `tests/test_highlight_recovery.py` | 全部 prior failed/unknown/calling/exhausted 不重派；dispatch 停止新启动并排空 | PASS |
| 预算账本约束 | `tests/test_mobile_budget.py`（19 个） | 预留/结算/冻结/重启/并发/守护/无上限拒绝 | PASS |

## 4. 全量测试与回归结果

- 新测试文件：`pytest -q tests/test_paid_call_safety.py` → **18 passed**（含供应商参数与预算上界用例）；`tests/test_mobile_budget.py + tests/test_paid_call_safety.py + tests/test_llm.py` → **45 passed in 12.68s**。
- 移动/高光相关：`pytest -q tests/test_mobile.py tests/test_highlight_recovery.py` → **70 passed**。
- 非移动 Web 定向：`pytest -q tests/test_llm.py tests/test_summarization.py tests/test_pipeline.py tests/test_worker.py tests/test_dashscope.py` → **35 passed in 3.19s**。
- **后端全量 pytest**：`env -i PATH=... HOME=... .venv/bin/python -m pytest -q` → **666 passed, 4 skipped, 2 warnings in 74.94s (0 failed)**（日志保存 `/tmp/p48-g4b-issue56-pytest.log`）。

## 5. 数据库预算一致性证据

- 预算机制保持不变：迁移 `043_mobile_budget.sql` 的 `mobile_budget` 单行 + `mobile_budget_calls` 明细；每次调用仍先原子预留，成功/已知失败有 usage 按实结算，timeout/5xx/无 usage/重启冻结为 unknown；`guard_state` fail-closed 保持。
- 新测试 `_assert_budget_consistent` 在每个端到端场景后断言：
  - `ledger.reserved_micros == sum(calling 预留)`
  - `ledger.unknown_micros == sum(unknown 预留)`
  - `ledger.spent_micros == sum(settled actual)`
  - `spent + reserved + unknown <= 5,000,000`
  - 每个逻辑 call_key 唯一且仅 1 条 `mobile_budget_calls` 行；不生成第二次 call key。
- 场景结果：
  - HTTP 200 JSON/schema/截断失败且返回 usage：ledger `settled`（actual 记账、spent>0、unknown=0）。
  - 429/timeout/5xx/无 usage/Worker 重启/Lease 过期：ledger `unknown`（reserved=0、unknown=该预留额），不释放。
  - 并行部分失败：3 个 highlight call 行状态 `settled, settled, unknown`，reserved=0；成功 peer 结果保留。
- 既有 `tests/test_mobile_budget.py` 19 个测试继续通过（含并发预留、重复 key、guard fail-closed、5 元上限、重启恢复）。

## 6. 非移动 Web 回归证据

- 未修改文件：`clients/llm.py`（Web 通用重试/truncation 逻辑）、Web `pipeline/worker` 等；`mobile/worker.py` 为移动专属调度器。
- 非移动定向 35 passed（含 `test_llm.py` 的 Web 重试/截断扩容用例）；全量 665 passed。
- 结论：Web 非移动重试行为保持不变。

## 7. Qwen3.7-plus 单次计费上界证明（已通过供应商可强制执行上限验证）

### 已获取的官方证据

1. 模型信息页 `qwen3.7-plus`（<https://help.aliyun.com/zh/model-studio/qwen3-7-plus>，更新时间 2026-12-08）：
   - 上下文长度 1,000,000；最大输入长度 991808；最大输出长度 131072；
   - 最大输入长度（思考模式）983616；最大输出长度（思考模式）131072；最大思维链长度 262144。
2. 模型价格页（<https://help.aliyun.com/zh/model-studio/model-pricing>，更新时间 2026-12-17）：
   - `qwen3.7-plus` `0<Token≤256K`：输入原价 2 元/百万 token；输出原价 8 元/百万 token；
   - 输出单价列明确区分 **非思考模式** 与 **思考模式（思维链+回答）**，两者均为原价 8 元/百万 token（限时 8 折）→ reasoning/思维链 token 与回答一起按输出 token 计费。
3. 官方 **OpenAI 兼容-Chat API 参考**（<https://help.aliyun.com/zh/model-studio/qwen-api-via-openai-chat-completions>）原文（2026-12-18 访问）：
   - `max_tokens` 即将废弃；对“其他模型”（包括 Qwen3.7-plus）：`max_tokens` 仅为“模型回答的最大 Token 数（不包含思维链）”，因此不能限制推理 token 计费；
   - `max_completion_tokens`：**“模型输出的最大长度，包含思维链和模型回答。模型输出超过此值时生成将提前停止，返回的 finish_reason 为 length。”**
   - “与 max_tokens 的区别：max_completion_tokens 始终限制模型完整输出（思维链 + 回答）”；
   - 支持模型：**千问 Plus：Qwen3.5-Plus 及之后的模型**（`qwen3.7-plus` 在列）；
   - **“实际输出 Token 数与设置的 max_completion_tokens 值之间最多可能存在 10 个 Token 的误差。”**
   - 同说明也出现在 DashScope API 参考页（<https://help.aliyun.com/zh/model-studio/qwen-api-via-dashscope>）。
4. 2026-12-18 BSS 账单实测：G4-B 的 qwen 输出计费数量恰好等于数据库记录 `completion_tokens` 12,304（8 元/百万 token 原价）；G3 曾出现 completion 2732 > `llm_max_output_tokens=1536`，与官方“max_tokens 不包含思维链”的说明一致。

### 采用的供应商可强制执行上限与实现

- 移动端 summary/highlight 的 settings copy 强制 `llm_token_limit_field="max_completion_tokens"`，实际发送限制为 summary **2048**、highlight **1536**（同时保持 `external_retry_attempts=1`，无 truncation retry/自动重试）。
- 因此供应商强制保证单次请求实际计费输出 tokens ≤ `请求 max_completion_tokens + 10`（文档 10-token 误差容限），即 summary ≤ **2058 tokens**、highlight ≤ **1546 tokens**。
- `mobile/budget.py::llm_quote_micros`：
  - 拒绝 `llm_token_limit_field != "max_completion_tokens"` 或 `external_retry_attempts != 1` 的调用（`budget_call_unbounded`）；
  - 输出预留 = `(llm_max_output_tokens + 10) × 输出单价`；输入上界仍为 `UTF-8 字节数 + 8192`（prompt 远小于 256K 输入档，适用 2/8 元档）；
  - `MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS=65536` 仅作应用侧 ceiling 校验，不再冒充供应商硬限制。
- 单次 LLM 最坏预留：summary 输出 2058×8=16,464 micros + 输入约 15k bytes×2≈30k micros ≈ **0.047 元**；highlight 输出 1546×8=12,368 micros + 输入≈30k ≈ **0.043 元**；远低于 5 元，且求和/未知冻结不变量保证总额 ≤5 元。ASR 单次上界仍为协议最大 5 小时×0.00008=**1.44 元**。
- 测试已断言移动请求体只带 `max_completion_tokens`（2048/1536），不带 `max_tokens`；`tests/test_mobile_budget.py` 验证 `max_tokens` 路径被拒绝、报价按 `+10` 计算。

### 残余说明

- 若供应商实际超出文档承诺的 10-token 误差或计费口径变化，预算账本 `actual > reserved` 会置 `guard_state='fail_closed'` 拒绝后续调用；最终账单仍以阿里云结算为准。
- 上述验证不改变“G4-B 未重新放行”的结论：按 Issue #56，仍需源码级审核、并重新执行所有者授权的 preflight/放行流程；本轮未发起真实调用。

## 8. 未解决风险与回滚方案

### 未解决/风险

1. **供应商上限依赖官方文档承诺的 10-token 容差**（§7）：已由 `max_completion_tokens + 10` 预留覆盖；若供应商未来调整参数语义/误差/计费，需同步复审并保持 `actual > reserved → fail_closed` 兜底。
2. **失败后不再自动恢复**：付费阶段失败后任务终态 `failed/partial_failed`，用户不能通过 retry 重新发起同一逻辑付费调用（符合安全要求，但降低恢复率）；需要新任务/新逻辑 call_key 才能再次调用。高光并行失败时未启动的 fresh 块本次不继续启动；缓存成功的 peer 保留。
3. **在途崩溃状态**：worker 崩溃/取消时 `mobile_highlight_calls`/`mobile_summary_nodes` 可能保留 `calling` 行，业务层按 unknown/frozen 处理，budget 账本由恢复逻辑冻结为 unknown；不清理历史失败记录（按要求）。
4. **固定阈值/配置**：5 元上限未变；预算预留仍按当前价格配置（2/8 元原价、ASR 0.00008 元/秒）。若后续供应商价格调整，需要同步复审。
5. 本轮未执行真实供应商调用，计费口径结论来自官方文档与历史 BSS 账单证据，实际最终结算仍以阿里云账单为准。

### 回滚方案

- 代码改动集中在 `fix/ai-int-g4b-paid-call-safety` 两个提交 `5d354df`（单次化）与 `f91d08c`（供应商硬上限）；无数据库迁移/模式变更。
- 回滚：在 Backend 执行 `git revert f91d08c 5d354df`（或放弃该分支）即可恢复 `c72c00f` 的行为；不影响已有缓存、账本或迁移。回滚后 G4-B 仍应保持阻断（旧自动重试风险恢复）。
- 预算账本/unknown 记录不会因代码回滚被清除；不执行手工核销或删除历史记录。

## 9. 声明

- 未执行真实 ASR/LLM 调用；未创建 G4-B Job；未上传 12min.mp4；未操作 OSS；未修改生产 Web 数据库；未修改 Android 媒体导出链路；未提高 ¥5 预算上限；未清除 unknown/历史失败记录；未合并 main、未部署、未发布。
- 供应商上限已通过官方文档与供应商可强制执行参数验证；G4-B 仍未重新放行，等待 ChatGPT 源码级审核与项目所有者重新执行授权 preflight。

## Sources

- [qwen3.7-plus 模型信息（阿里云百炼帮助中心，更新 2026-12-08）](https://help.aliyun.com/zh/model-studio/qwen3-7-plus)
- [模型调用价格（阿里云百炼帮助中心，更新 2026-12-17）](https://help.aliyun.com/zh/model-studio/model-pricing)
- [OpenAI兼容-Chat API 参考（阿里云百炼帮助中心）](https://help.aliyun.com/zh/model-studio/qwen-api-via-openai-chat-completions)
- [DashScope API 参考（阿里云百炼帮助中心，更新 2026-12-17）](https://help.aliyun.com/zh/model-studio/qwen-api-via-dashscope)
