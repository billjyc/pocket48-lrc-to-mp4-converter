# AI-INT G4-B Remediation — 测试补证与最终验收准备报告

日期：2026-12-18（CST）
分支：Backend `fix/ai-int-g4b-paid-call-safety`
基线：`c72c00fe0019d98ad7ffa3cfd6087db1afc6edd0`
最新 Commit：**`19ff52bfffc104b8e8a3bc44d6944570a0937c2d`**（提交 `5d354df` 单次化、`f91d08c` 供应商硬上界、`19ff52b` 测试补证与 usage 类型保护）
完整 Git Diff：`evidence/G4/g4b-remediation.diff`（1598 行，对比 `c72c00f..19ff52b`）

`git diff c72c00f..19ff52b --stat`：

```text
 src/pocket48_summarizer/config.py                                  |  4 +-
 src/pocket48_summarizer/mobile/budget.py                           | 20 +-
 src/pocket48_summarizer/mobile/highlights/recovery.py              | 30 +-
 src/pocket48_summarizer/mobile/highlights/scan.py                  | 103 ++-
 src/pocket48_summarizer/mobile/summary.py                          | 43 +-
 src/pocket48_summarizer/mobile/worker.py                           | 15 -
 tests/test_highlight_recovery.py                                   | 56 +-
 tests/test_mobile.py                                               | 55 +-
 tests/test_mobile_budget.py                                        | 23 +-
 tests/test_paid_call_safety.py                                     | 907 +++++++++++
 10 files changed, 1110 insertions(+), 146 deletions(-)
```

## 1. 补充测试代码（新增 12 个 Mock 测试，文件共 30 个）

修改：
- `src/pocket48_summarizer/mobile/summary.py`：`record_usage` 增加 `isinstance(data, dict)` 防护，usage 为错误类型时安全按“缺失 usage”处理，不抛异常、不重发。
- `tests/test_paid_call_safety.py`：新增以下测试。

### 1.1 Summary / Highlight 缺失或非法 usage（参数化 2 × 4 = 8 个）

`test_missing_or_invalid_usage_freezes_budget_and_never_resends[target, usage_mode]`
- target：`summary` / `highlight`
- usage_mode：
  1. `missing_usage`：HTTP 200 成功结果但无 `usage` 字段；
  2. `usage_wrong_type`：`usage` 整体类型错误（字符串 `"invalid"`）；
  3. `field_wrong_type`：usage 内 `prompt_tokens` 类型错误（字符串 `"60"`，其余 int）；
  4. `missing_completion`：usage 缺少 `completion_tokens`。

每个用例同时断言：
1. **HTTP 实际请求次数**：transcription=1；summary 目标总 chat=1（summary=1, highlight=0）；highlight 目标总 chat=2（summary=1, highlight=1）。
2. **逻辑调用记录**：`mobile_summary_nodes` 或 `mobile_highlight_calls` 均只有 1 行且为 `done`；成功 highlight 的 block payload 已缓存；`mobile_budget_calls` 精确为：
   - summary 目标：`[("asr","settled"), ("summary","unknown")]`
   - highlight 目标：`[("asr","settled"), ("summary","settled"), ("highlight","unknown")]`
3. **状态**：任务 `completed`（结果成功缓存），目标节点/调用 `done`；预算明细调用 `unknown`（usage 缺失/非法无法定价）。
4. **预算 spent/reserved/unknown**：`reserved=0`；`unknown == 该目标调用 reserved_micros`；`spent == ASR actual`（summary 目标）或 `> ASR actual`（highlight 目标，含 summary 已结算）；`_assert_budget_consistent` 校验聚合一致且 ≤5,000,000。
5. **重复 Worker**：再次 `worker.run_one()` 返回 false、`/retry` 409、provider calls 列表完全不变、`unknown` 金额保持不变（不释放/不核销）。

### 1.2 通用 transport error（区别于 ReadTimeout，参数化 2 个）

`test_generic_transport_error_is_unknown_and_never_resends[summary|highlight]`
- 注入 `httpx.ConnectError("connection refused")`（非 `ReadTimeout`/`TimeoutException`）。
- 每个用例断言：
  1. HTTP 次数：transcription=1；summary 目标 chat=1；highlight 目标 chat=2。
  2. 逻辑记录：summary `mobile_summary_nodes` 1 行 `unknown`；highlight `mobile_highlight_calls` 1 行 `unknown`；预算调用表目标阶段 1 行 `unknown`。
  3. 状态：任务 `partial_failed`；错误码 `summary_outcome_unknown` / `highlight_outcome_unknown`，`retryable=False`。
  4. 预算：`reserved=0`；`unknown == 目标调用 reserved_micros`；`_assert_budget_consistent`。
  5. 重复 Worker/人工 retry：`worker.run_one()` false、`/retry` 409、provider calls 不变、`unknown` 不释放。

### 1.3 ASR 单次提交与重启（新增 2 个）

- `test_asr_unknown_submit_without_remote_id_survives_restart_without_resubmit`
  - `httpx.ConnectError` 提交失败；transcription=1；任务 `failed`/`remote_outcome_unknown` nonretryable；stage `submit_state=unknown, remote_id=None`；预算 ASR call `unknown` 且 `unknown==reserved`、`reserved=0`、`spent=0`；执行 `budget.recover_after_restart` + 新 `MobileWorker` 后仍无第二次提交、`/retry` 409、unknown 不变。
- `test_asr_worker_restart_resumes_same_remote_task_without_new_submission`
  - 首次提交成功取得 `remote_id=remote1` 后，在查询同一任务时取消 Worker；stage `submit_state=submitted, remote_id=remote1`；预算 call 保持 reserved（`recover_after_restart` 对已提交 ASR 不释放/不冻结）；新 Worker 恢复后仅继续 GET 同一 `remote1` 任务（`remote_gets=2`），`transcriptions=1`；完成后 ledger `settled`，`reserved=0`；重复 Worker 不再请求。

## 2. ASR 单次提交审核结论

| 审核点 | 结论 | 证据/实现 |
|---|---|---|
| ASR submission 只发生一次 | ✅ | `analysis.transcribe` 仅在新 attempt 通过 `intent` 同事务 `budget.reserve` 后调用一次 `DashScopeClient.submit`；`DashScopeClient._post` 无内部重试；worker 删除 safe-to-repeat 自动重排；测试断言 `transcriptions=1` |
| 已取得 remote task ID 后允许继续查询同一任务 | ✅ | `lookup` 按 `remote_id IS NOT NULL` 复用既有 remote id；恢复后只 `_get_task(remote_id)`；`test_asr_worker_restart_resumes_same_remote_task_without_new_submission` 断言 `transcriptions=1, remote_gets=2` 且同一 `remote1`；`test_asr_poll_resume_and_duplicate_retry_never_resubmit` 同样断言 transcription=1 |
| 未取得 remote task ID 的未知提交结果不得重新提交 | ✅ | 提交前 `intent` 写 `submitting` 并预留；提交异常/未知调用 `freeze_ledger` 冻结 unknown；`submit_state` 不是 `pending/failed` 时 `transcribe` 直接 `remote_outcome_unknown`，不再次调用 `submit`；无 remote id 时 `reconcile` 不发送任何请求；测试 `test_asr_unknown_submit_without_remote_id_survives_restart_without_resubmit` |
| Worker 重启不会产生第二次 ASR submission | ✅ | `recover_after_restart` 保留已提交 ASR 的 reserved 以便恢复同一任务；未提交未知冻结为 unknown；新 Worker 只能 GET 同一 remote id 或直接终态失败；两个重启测试均断言 `transcriptions=1` |
| 预算 unknown 不得自动释放或核销 | ✅ | `budget.freeze_key`/恢复逻辑只把 reserved 转入 unknown；`settle_key` 对 unknown 幂等不释放；ASR 未知测试断言恢复前后 `unknown_micros` 不变、`reserved=0`；无任何人工核销调用 |

## 3. 测试执行报告（实际命令与结果）

所有测试均使用 Mock/Fake 与临时 SQLite，无真实 ASR/LLM 调用。

在 `~/PycharmProjects/pocket48-summarizer`（分支 `fix/ai-int-g4b-paid-call-safety` @ `19ff52b`）：

```sh
env -i PATH=... HOME=... .venv/bin/python -m pytest -q tests/test_paid_call_safety.py
→ 30 passed, 0 failed, 0 skipped in 11.60s

env -i PATH=... HOME=... .venv/bin/python -m pytest -q tests/test_highlight_recovery.py
→ 13 passed, 0 failed, 0 skipped in 0.27s

env -i PATH=... HOME=... .venv/bin/python -m pytest -q tests/test_mobile.py
→ 57 passed, 0 failed, 0 skipped, 1 warning in 26.92s

env -i PATH=... HOME=... .venv/bin/python -m pytest -q tests/test_mobile_budget.py
→ 19 passed, 0 failed, 0 skipped in 3.59s

env -i PATH=... HOME=... .venv/bin/python -m pytest -q
→ 678 passed, 0 failed, 4 skipped, 2 warnings in 75.31s
```

补充：
```sh
env -i PATH=... HOME=... .venv/bin/python -m pytest -q \
  tests/test_llm.py tests/test_summarization.py tests/test_pipeline.py \
  tests/test_worker.py tests/test_dashscope.py
→ 35 passed, 0 failed, 0 skipped in 2.93s
```

完整测试日志保存在本机 `/tmp/p48-g4b-issue56-pytest.log`（不提交）。

## 4. 配置审计报告（脱敏证据）

从所有者本机受保护 `.env`（权限 0600）读取并仅输出以下非敏感配置；未输出任何密钥、Token、签名 URL、账号 ID。

| 配置项 | 实际值 | 说明 |
|---|---|---|
| `LLM_MODEL` | `qwen3.7-plus` | 与官方模型页一致、支持 `max_completion_tokens` 的 Qwen3.5-Plus 之后版本 |
| `LLM_BASE_URL` host | `dashscope.aliyuncs.com` | 仅主机名，URL 其余部分不输出 |
| 基础环境 `LLM_TOKEN_LIMIT_FIELD` | `max_tokens` | Web/基础配置保持原值（未修改 Web 行为） |
| 基础环境 `EXTERNAL_RETRY_ATTEMPTS` | `3` | Web 原重试行为未改 |
| 移动 Summary 生效 `llm_token_limit_field` | `max_completion_tokens` | `summary.summarize` settings copy 强制覆盖 |
| 移动 Summary 生效 `external_retry_attempts` | `1` | 禁用客户端循环/truncation retry |
| Summary 实际 `max_completion_tokens` | **2048** | 供应商强制上限；计费输出上界 = 2048+10 = **2058 tokens** |
| 移动 Highlight 生效 `llm_token_limit_field` | `max_completion_tokens` | `scan.scan` settings copy 强制覆盖 |
| 移动 Highlight 生效 `external_retry_attempts` | `1` | 禁用客户端循环/truncation retry |
| Highlight 实际 `max_completion_tokens` | **1536** | 供应商强制上限；计费输出上界 = 1536+10 = **1546 tokens** |
| 输入价格 | 2.0 元/百万 token | 官方原价 `0<Token≤256K` 档（移动 prompt 远低于 256K） |
| 输出价格 | 8.0 元/百万 token | 官方原价；非思考与思考模式（思维链+回答）同价 |
| `MOBILE_BUDGET_CNY` | **5.0** | 未修改；`budget_limit_micros=5,000,000` |
| ASR 单价 | 0.00008 元/秒 | 单次按协议最大 5h 预留 = 1,440,000 micros（1.44 元） |
| `MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS` | 65536 | 仅应用侧 ceiling 校验，不作为供应商硬限制 |
| `MOBILE_BUDGET_PRICING_VERSION` | `cn-2026-12` | 账本价格版本 |

### 单次最大费用预留计算（`budget.llm_quote_micros`）

- 公式：`ceil(input_bytes × 2) + (max_completion_tokens + 10) × 8` micros，其中 `input_bytes = utf8(system) + utf8(payload) + 8192`；1 CNY = 1,000,000 micros。
- 按代码 payload 上限（summary ≤6400 bytes、highlight ≤7000 bytes）计算：
  - Summary：input_bytes ≤ 15,309 → 输入 30,618 micros + 输出 2058×8=16,464 micros = **46,566 micros（0.046566 元）**；最小 prompt 示例 32,852 micros（0.032852 元）。
  - Highlight：input_bytes ≤ 16,147 → 输入 32,294 micros + 输出 1546×8=12,368 micros = **44,146 micros（0.044146 元）**；最小 prompt 示例 28,756 micros（0.028756 元）。
- ASR：单次预留 **1,440,000 micros（1.44 元）**。
- 所有单次预留远低于 5 元，且账本 `spent+reserved+unknown ≤ 5,000,000` 硬约束保持不变。
- 模型确认：官方 OpenAI 兼容-Chat / DashScope API 文档明确 `max_completion_tokens` 支持“千问 Plus：Qwen3.5-Plus 及之后的模型”，`qwen3.7-plus` 在列；实际输出与设置值最多差 10 tokens；`max_tokens` 不包含思维链，不能用作硬上限。移动测试已断言请求体仅发送 `max_completion_tokens`（2048/1536）、不发送 `max_tokens`。

## 5. 非移动业务回归报告

- 本次修改文件均位于 `mobile/` 或 mobile 专用测试；`clients/llm.py`、Web pipeline/worker、DashScope Web 路径**未修改**。
- 基础 Web 配置保持不变：`LLM_TOKEN_LIMIT_FIELD=max_tokens`、`EXTERNAL_RETRY_ATTEMPTS=3`；移动端通过 settings copy 局部覆盖，不影响 Web 调用。
- 定向 Web/非移动回归（含 `test_llm.py` 的 Web max_tokens/截断扩容重试测试、summarization/pipeline/worker/dashscope）：
  - `35 passed, 0 failed, 0 skipped in 2.93s`
- 完整测试套件（含所有 Web 与移动测试）：`678 passed, 0 failed, 4 skipped`。
- 结论：原有 Web 业务重试行为未改变，回归通过。

## 6. 最新提交与交付

- Backend 分支：`fix/ai-int-g4b-paid-call-safety`，最新 Commit：`19ff52bfffc104b8e8a3bc44d6944570a0937c2d`（`5d354df` → `f91d08c` → `19ff52b`）
- 最新完整 Git Diff：`docs/management/ai-int/evidence/G4/g4b-remediation.diff`（1598 行）
- 本轮未调用真实 ASR/LLM、未创建真实 G4-B Job、未上传 12min.mp4、未操作 OSS、未部署、未合并 main、未修改 ¥5 费用授权、未清理历史 unknown 记录。
- 完成后停止，等待 ChatGPT 最终审核。
