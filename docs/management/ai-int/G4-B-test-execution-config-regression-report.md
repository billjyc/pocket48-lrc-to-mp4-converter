# G4-B Remediation — 测试执行结果、运行配置审计与完整 Backend 回归报告

执行时间：2026-12-18（CST）
Backend 分支：`fix/ai-int-g4b-paid-call-safety`
Backend Commit：`19ff52bfffc104b8e8a3bc44d6944570a0937c2d`（工作区干净）
执行环境：`~/PycharmProjects/pocket48-summarizer` 的 `.venv`，`env -i` 清理环境变量，全部为 Mock/Fake 测试，无真实 ASR/LLM 调用。

## 1. 测试执行结果

执行命令与实际输出（均为实际运行结果，非预期值）：

| 测试命令 | passed | failed | skipped | 耗时/备注 |
|---|---:|---:|---:|---|
| `.venv/bin/python -m pytest -q tests/test_paid_call_safety.py` | **30** | **0** | **0** | 12.27s |
| `.venv/bin/python -m pytest -q tests/test_highlight_recovery.py` | **13** | **0** | **0** | 0.36s |
| `.venv/bin/python -m pytest -q tests/test_mobile.py` | **57** | **0** | **0** | 28.80s，1 warning（既有 oss2 DeprecationWarning） |
| `.venv/bin/python -m pytest -q tests/test_mobile_budget.py` | **19** | **0** | **0** | 4.11s |
| `.venv/bin/python -m pytest -q`（完整 Backend） | **678** | **0** | **4** | 75.12s，2 warnings（Starlette/httpx DeprecationWarning、oss2 DeprecationWarning） |

原始输出摘要：

```text
tests/test_paid_call_safety.py:      30 passed in 12.27s
tests/test_highlight_recovery.py:    13 passed in 0.36s
tests/test_mobile.py:                57 passed, 1 warning in 28.80s
tests/test_mobile_budget.py:         19 passed in 4.11s
完整 Backend 套件:                   678 passed, 4 skipped, 2 warnings in 75.12s
```

完整测试日志本机保存：`/tmp/p48-g4b-issue56-pytest.log`（不提交）。

## 2. 运行配置审计

从所有者本机受保护 `.env`（权限 0600）读取实际运行配置；以下仅输出非敏感字段，未输出任何 API Key、Token、签名 URL 或账号标识。

### 2.1 审计结果

| 配置项 | 实际值 | 说明 |
|---|---|---|
| `LLM_MODEL` | `qwen3.7-plus` | 经官方文档确认属于支持 `max_completion_tokens` 的 Qwen3.5-Plus 及之后模型 |
| LLM endpoint host | `dashscope.aliyuncs.com` | 仅记录主机名 |
| 基础环境 `LLM_TOKEN_LIMIT_FIELD` | `max_tokens` | 基础/Web 配置保持原值（未改变 Web 行为） |
| 基础环境 `EXTERNAL_RETRY_ATTEMPTS` | `3` | 基础/Web 重试行为保持原值 |
| Summary 生效 `llm_token_limit_field` | `max_completion_tokens` | `summary.summarize` settings copy 覆盖 |
| Summary 生效 `external_retry_attempts` | `1` | 禁用客户端重试/截断扩容 |
| Summary 实际 `max_completion_tokens` | **2048** | 请求参数值 |
| Highlight 生效 `llm_token_limit_field` | `max_completion_tokens` | `scan.scan` settings copy 覆盖 |
| Highlight 生效 `external_retry_attempts` | `1` | 禁用客户端重试/截断扩容 |
| Highlight 实际 `max_completion_tokens` | **1536** | 请求参数值 |
| 输入价格 | **2.0 元 / 百万 token** | 官方原价，`0<Token≤256K` 档；移动 prompt 远低于 256K |
| 输出价格 | **8.0 元 / 百万 token** | 官方原价；非思考与思考模式（思维链+回答）同价 |
| ASR 单价 | **0.00008 元/秒** | 协议最大时长 5 小时预留 |
| `MOBILE_BUDGET_CNY` | **5.0** | 未修改；预算上限 `5,000,000 micros` |
| `MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS` | 65536 | 仅应用侧 ceiling 校验，不替代供应商硬限制 |
| `MOBILE_BUDGET_PRICING_VERSION` | `cn-2026-12` | 账本价格版本 |

### 2.2 单次最大费用预留计算

预算报价函数：`budget.llm_quote_micros`，金额单位为 micro-CNY（1 CNY = 1,000,000 micros）：

- 输入上界：`input_bytes = utf8(system) + utf8(payload) + 8192`，按 `2 micros/token` 计（tokens ≤ UTF-8 bytes）。
- 输出上界：供应商强制 `max_completion_tokens` + 文档 10-token 误差容限，按 `8 micros/token` 计。
- 请求体仅发送 `max_completion_tokens`（不再发送 `max_tokens`）；基础 Web 配置不受影响。

| 调用 | `max_completion_tokens` | 计费输出上界 | 输入上界 bytes（代码 payload 上限） | 单次最大预留 |
|---|---:|---:|---:|---:|
| Summary | 2048 | 2058 tokens | 15,051 bytes（SYSTEM + 6400 payload + 8192 overhead） | 输入 30,102 + 输出 16,464 = **46,566 micros = 0.046566 元** |
| Highlight | 1536 | 1546 tokens | 15,889 bytes（SYSTEM + 7000 payload + 8192 overhead） | 输入 31,778 + 输出 12,368 = **44,146 micros = 0.044146 元** |
| ASR | — | — | — | 5h × 0.00008 = **1,440,000 micros = 1.44 元** |

- 所有单次预留上限合计在当前 `MOBILE_BUDGET_CNY=5.0`（5,000,000 micros）以内；账本仍以 `spent + reserved + unknown ≤ 5,000,000` 拒绝超预算调用。
- 基础配置中 `LLM_TOKEN_LIMIT_FIELD=max_tokens` 与 `EXTERNAL_RETRY_ATTEMPTS=3` 仅作用于未覆盖这些字段的 Web/基础路径；移动 Summary/Highlight 实际生效值均为 `max_completion_tokens`、`external_retry_attempts=1`。

## 3. 完整 Backend 回归报告

- 命令：`env -i PATH="/usr/bin:/bin:/usr/sbin:/sbin" HOME="$HOME" .venv/bin/python -m pytest -q`
- 工作目录：`~/PycharmProjects/pocket48-summarizer`
- 分支/Commit：`fix/ai-int-g4b-paid-call-safety` @ `19ff52bfffc104b8e8a3bc44d6944570a0937c2d`
- 实际结果：**678 passed，0 failed，4 skipped**，2 warnings，耗时 **75.12s**。
- 跳过项：4 个（完整套件中既有的 skip 用例）；失败项：0。
- 覆盖范围：完整 Backend 测试目录（包括 `tests/test_paid_call_safety.py`、`tests/test_highlight_recovery.py`、`tests/test_mobile.py`、`tests/test_mobile_budget.py`，以及 LLM/Summarization/Pipeline/Worker/DashScope 等非移动 Web 测试）。
- 本轮未执行真实 ASR/LLM 调用、未创建真实 G4-B Job、未上传 12min.mp4、未操作 OSS、未部署、未合并 main、未修改 ¥5 费用授权、未清理历史 unknown 记录。
