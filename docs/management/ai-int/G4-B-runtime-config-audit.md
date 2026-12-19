# G4-B 运行配置脱敏审计报告

审计日期：2026-12-18（CST）
Backend 分支/Commit：`fix/ai-int-g4b-paid-call-safety` @ `19ff52bfffc104b8e8a3bc44d6944570a0937c2d`
审计方式：只读加载所有者本机受保护 `.env`（权限 0600）与 Backend 代码默认值；仅输出非敏感配置字段。未打印/保存 API Key、AccessKey、Secret、用户密码、OSS 签名 URL、Cookie 或完整 `.env`。未发起任何真实 ASR/LLM/OSS 请求。

> **2026-12-19 后续更新**：G4-B 真实联调失败（G4B-RUN-I01，见 `G4-B-execution-report.md`）后，Backend `669dbb2` 将移动 Summary 单次输出上限由 2048 调整为 **8192**（预算输出预留 `(8192 + 10) × 8 = 65,616 micros`，单次最大预留约 **96,234 micros = 0.096234 元**）；Highlight 仍为 **1536**（计费上界 1546）。`d118d70` 另补充 `mobile_summary_nodes.error_code` 安全诊断码与 worker 阶段失败日志。本文档 §1–§3 其余数值为 2026-12-18 审计时快照。

## 1. 运行配置核验结果

| 配置 | 实际值 | 校验结果 |
|---|---|---|
| `LLM_MODEL` | `qwen3.7-plus` | ✅ 与要求一致；官方文档支持 `max_completion_tokens` 的 Qwen3.5-Plus 之后模型 |
| `LLM_TOKEN_LIMIT_FIELD`（移动路径） | `max_completion_tokens` | ✅ Summary/Highlight settings copy 均覆盖；基础环境仍为 `max_tokens` |
| Summary Token | **2048** | ✅ 实际生效 `llm_max_output_tokens=2048`；计费输出上界 2048+10=2058 |
| Highlight Token | **1536** | ✅ 实际生效 `llm_max_output_tokens=1536`；计费输出上界 1536+10=1546 |
| `EXTERNAL_RETRY_ATTEMPTS`（移动路径） | **1** | ✅ Summary/Highlight 均覆盖为 1；基础环境仍为 3 |
| 输入价格 | **2.0 元/百万 Token** | ✅ `mobile_llm_input_price_cny_per_million_tokens=2.0` |
| 输出价格 | **8.0 元/百万 Token** | ✅ `mobile_llm_output_price_cny_per_million_tokens=8.0` |
| ASR 单价 | **0.00008 元/秒** | ✅ `mobile_asr_price_cny_per_second=8e-05` |
| `MOBILE_BUDGET_CNY` | **5.00** | ✅ 未修改；`budget_limit_micros=5000000` |
| Pricing Version | `cn-2026-12` | ✅ `mobile_budget_pricing_version=cn-2026-12` |
| LLM Endpoint Host（脱敏） | `dashscope.aliyuncs.com` | 仅记录主机名，不输出完整 URL/路径 |
| 应用侧 ceiling | `MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS=65536` | 仅应用侧校验，不替代供应商硬限制 |

## 2. 必须检查项

1. **实际环境配置与上次报告是否一致**：✅ 与 `G4-B-test-execution-config-regression-report.md` 及冻结契约一致：`qwen3.7-plus`、Summary 2048 / Highlight 1536、输入 2 / 输出 8 元/百万 Token、ASR 0.00008 元/秒、`MOBILE_BUDGET_CNY=5.0`、pricing version `cn-2026-12`。
2. **Summary / Highlight 是否确实覆盖基础 Web 配置**：✅ 基础 Web 配置保持 `LLM_TOKEN_LIMIT_FIELD=max_tokens`、`EXTERNAL_RETRY_ATTEMPTS=3`；移动 Summary/Highlight 通过 `Settings.model_copy(update=...)` 覆盖为 `llm_token_limit_field="max_completion_tokens"`、`external_retry_attempts=1`、输出上限 2048/1536。
3. **请求是否使用 `max_completion_tokens`**：✅ 代码仅在 `llm_token_limit_field=="max_completion_tokens"` 且 `external_retry_attempts==1` 时允许移动预算报价，否则 `budget_call_unbounded`；Mock 测试 `test_mobile_llm_requests_use_provider_enforced_max_completion_tokens` 断言实际请求体仅含 `max_completion_tokens`（2048/1536）、不含 `max_tokens`。
4. **预算报价是否包含供应商 10 Token 容差**：✅ `mobile/budget.py::LLM_PROVIDER_OUTPUT_TOLERANCE_TOKENS = 10`；`llm_quote_micros` 输出预留为 `(llm_max_output_tokens + 10) × 输出单价`，Summary 2058 tokens / Highlight 1546 tokens。
5. **unknown 预算是否仍然冻结**：✅ 预算代码仍按 `freeze_key` 将 reserved 转入 unknown 且不自动释放，恢复逻辑不核销 unknown；Mock 测试（`test_missing_or_invalid_usage_freezes_budget_and_never_resends`、`test_generic_transport_error_is_unknown_and_never_resends`、`test_asr_unknown_submit_without_remote_id_survives_restart_without_resubmit`）验证重复 Worker、重启、`/retry` 后 unknown 保持冻结；新隔离账本 `unknown_micros=0`，未触碰任何历史 unknown。
6. **基础 Web 业务原有重试配置是否保持不变**：✅ 基础环境仍为 `max_tokens` + `external_retry_attempts=3`；`clients/llm.py` 与 Web 路径未修改；定向 Web 回归测试 `tests/test_llm.py tests/test_summarization.py tests/test_pipeline.py tests/test_worker.py tests/test_dashscope.py` 实际结果 **35 passed, 0 failed, 0 skipped**（3.39s）；完整 Backend 测试 678 passed / 0 failed。

## 3. 单次最大费用预留计算

- 金额单位：micro-CNY（1 CNY = 1,000,000 micros）。
- 输入上界：`input_bytes = utf8(system) + utf8(payload) + 8192`，按 2 micros/token 计（token 数 ≤ UTF-8 字节数）。
- 输出上界：`(max_completion_tokens + 10) × 8 micros/token`。

| 调用 | Request limit | Provider 容差 | 计费输出上界 | 输入上界 bytes | 单次最大预留 |
|---|---:|---:|---:|---:|---:|
| Summary | 2048 | +10 | 2058 tokens | 15,051 | 30,102 + 16,464 = **46,566 micros = 0.046566 元** |
| Highlight | 1536 | +10 | 1546 tokens | 15,889 | 31,778 + 12,368 = **44,146 micros = 0.044146 元** |
| ASR | — | — | — | — | 5h × 0.00008 = **1,440,000 micros = 1.44 元** |

- 当前独立账本 `limit_micros=5,000,000`（5.00 元），单次最大预留均远低于预算上限。
- 输出上界对应的供应商依据：阿里云百炼官方 OpenAI 兼容-Chat API 文档明确 `max_completion_tokens` 限制“思维链+回答”，支持 Qwen3.5-Plus 及之后模型，且实际输出与设置值最多可能存在 10 个 Token 误差。

## 4. 自动化安全门禁源码检查（只读）

```text
gate_no_safe_to_repeat_true_in_mobile_source=True
gate_no_scan_retry_cycles=True
gate_429_terminal_nonretryable=True
gate_schema_failure_terminal=True
gate_summary_failed_terminal=True
gate_worker_no_safe_to_repeat_requeue=True
gate_provider_output_tolerance_present=True
gate_max_completion_tokens_required_in_quote=True
```

## 5. 脱敏审计原始输出

```text
llm_model=qwen3.7-plus
llm_endpoint_host=dashscope.aliyuncs.com
base_web_llm_token_limit_field=max_tokens
base_web_external_retry_attempts=3
mobile_summary_effective_llm_token_limit_field=max_completion_tokens
mobile_summary_effective_external_retry_attempts=1
summary_max_completion_tokens=2048
mobile_highlight_effective_llm_token_limit_field=max_completion_tokens
mobile_highlight_effective_external_retry_attempts=1
highlight_max_completion_tokens=1536
input_price_cny_per_million_tokens=2.0
output_price_cny_per_million_tokens=8.0
asr_price_cny_per_second=8e-05
mobile_budget_cny=5.0
mobile_llm_max_billable_output_tokens_app_ceiling=65536
mobile_budget_pricing_version=cn-2026-12
budget_limit_micros=5000000
asr_quote_micros=1440000
summary: request_limit=2048 provider_output_tolerance=10 billable_output_upper=2058 input_bytes_upper=15051 quote_upper_micros=46566 quote_upper_cny=0.046566
highlight: request_limit=1536 provider_output_tolerance=10 billable_output_upper=1546 input_bytes_upper=15889 quote_upper_micros=44146 quote_upper_cny=0.044146
```

- 敏感信息扫描：审计输出 1,379 bytes，对所有者的 AccessKey ID/Secret、DashScope API Key、LLM API Key 实际值命中数均为 **0**；常见模式（`sk-…`、`LTAI…`、`Signature=`、`Authorization:`、`Cookie:`）命中数均为 **0**。
- 证据：本地原始输出 `/tmp/G4-B-runtime-config-audit-output.txt`；本报告已包含全部脱敏输出。
