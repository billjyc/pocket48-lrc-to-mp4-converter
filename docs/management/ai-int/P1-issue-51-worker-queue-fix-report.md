# Issue #51 ASR 明确拒绝与 Worker 队列阻塞 P1 报告（2026-12-19）

## 1. 基线与结论

| 项 | 值 |
|---|---|
| Backend 仓库 | `billjyc/pocket48-summarizer` |
| 基线 main | `0049b2b43e6286cd37a0d2c608fd8780a1b4017d`（PR #5 合并；已含人工核销白名单修复） |
| 本轮分支 / 测试提交 | `fix/ai-int-p1-worker` @ `25cd1605f616563cde44ecb57d4831bec7d2605e` |
| 生产代码是否修改 | 否（#51 自动分类与人工核销修复已在 main：`d22c89b`、`0a88bca`、`0049b2b`；本轮补齐缺失测试并联合回归） |
| 结论 | **PASS WITH NOTES**：明确拒绝正确失败并释放队列、未知结果 fail-closed 不重投、Worker 停止/强杀在途提交恢复为 unknown、后续任务继续执行；真实云调用未执行 |

## 2. 问题原因与当前 main 修复审计

历史现象：DashScope ASR 返回明确 `403 AllocationQuota.FreeTierOnly`（无 task id）时，`analysis.py` 将任何提交错误统一映射 `remote_outcome_unknown`；Worker 将阶段记为 `unknown`，任务 failed 后 `reconcile` 因无 `remote_id` 永久返回 True/阻塞领取，导致后续 queued 任务全部停摆。另人工核销工具 `Evidence.validate` 曾接受泛 4xx + 任意 provider code，宽于自动白名单。

当前 main 审计：
- `mobile/asr_refusals.py:16` 定义明确拒绝白名单（精确 HTTP 状态 + provider code）：`400 InvalidParameter`、`401 InvalidApiKey`、`403 AccessDenied`、`403 AccessDenied.Unpurchased`、`403 AllocationQuota.FreeTierOnly`、`404 ModelNotFound`。自动与人工核销共用 `is_definite_refusal`/`DEFINITE_ASR_REJECTIONS`。
- `clients/dashscope.py:385` 仅在完整 JSON error body 有 `code` 时抛出 `ProviderRejectedError(http_status, provider_code, task_id_present)`；非 JSON 仍为 `ExternalServiceError`。
- `mobile/analysis.py` 提交仅对 `definite_rejection(exc)` 非空（白名单且无 task id）判为明确拒绝：记录阶段审计错误 `rejected:<status>:<code>`、结算预算 0、抛 `asr_submit_rejected` 不可重试、不重投，后续 queued 任务可领取。其余错误保持 `remote_outcome_unknown` 并冻结预算。
- `mobile/reconcile.py:35-46` 人工核销仅接受同一白名单 + 精确 job/stage/attempt + 无 remote_id + 已终态任务，单事务条件更新并写只追加审计表；不支持批量。
- `mobile/worker.py` 对 `unknown/submitted/submitting` 并发门禁保持 fail-closed；`finish` 将 `remote_outcome_unknown/asr_poll_timeout/result_fetch_failed` 记为 `unknown`；Worker 重启冻结 calling 预算、恢复同 op；`logsafe` 在 API/Worker/CLI 入口脱敏。

## 3. 本轮修改文件

| 仓库 | 文件 | 说明 |
|---|---|---|
| Backend | `tests/test_mobile.py` | 新增 DNS ConnectError 未知场景、403 不泄露供应商 message 断言、P1 联合回归测试 |
| Backend | `tests/test_paid_call_safety.py` | 新增 Worker 优雅停止（SIGTERM 路径）与异常强杀时 ASR 提交在途的恢复测试 |
| Android | `docs/management/ai-int/P1-*.md`、`evidence/P1-closeout/` | 报告与证据 |

本轮未修改 Backend 生产代码：审计确认 main 已包含 #51 主修复与 PR #5 的白名单收紧；新增测试全部通过，未发现需要改动的生产缺陷。

## 4. 状态转换（对照表格）

| 提交阶段结果 | 阶段/任务状态转换 | 队列与预算 |
|---|---|---|
| 白名单明确拒绝（400/401/403/404 + 无 task id） | `pending → submitting → failed(error_code=rejected:<status>:<code>)`；任务 `failed`，错误 `asr_submit_rejected`，`retryable=false` | 预算调用 `settled(actual=0)`；不重投；后续 queued 任务正常领取执行 |
| 429 / 5xx / 非 JSON / 未列出 4xx / 带 task id 的 403 / 200 无 task id | `submitting → unknown`；任务 `failed`，错误 `remote_outcome_unknown`，`retryable=false` | 预算冻结为 `unknown`，预留归零；队列 fail-closed 阻塞等待同键核验或人工核销；重启不重投 |
| DNS 失败 / 连接中断 / 响应超时 | 同 unknown（保守 fail-closed） | 同上；本轮新增 DNS 用例断言 |
| Worker 在 ASR 提交请求在途时优雅停止/强杀 | 进程退出后持久状态为 `submitting` + 预算 `calling`；重启冻结为 `unknown`，重新领取同 attempt 时检测到非 `pending` → `unknown`；任务 `failed(remote_outcome_unknown)` | 供应商 `/transcription` 请求数保持 1；`retry` 返回 409；预算 `reserved=0, unknown>0` |
| 已提交且有 remote_id 后重启 | 状态 `submitted` 保留 remote_id，重启继续轮询同一远端任务 | 不新增 `/transcription`；完成后 ASR 调用 `settled`，预算一致 |
| 人工核销 | `unknown(no remote_id) → failed(error_code=reconciled:<status>:<code>)` + 审计行 | 仅白名单证据、单行、终态任务；核销后队列可继续 |

## 5. 实际测试命令与结果

| 命令 | 结果 |
|---|---|
| `pytest -q tests/test_mobile.py -k "definite_asr_refusal or allowlisted_asr_refusals or uncertain_asr_outcomes or manual_reconcile or reconcile_refuses"` | **18 passed**（含新增 DNS 用例），14.56s |
| `pytest -q tests/test_paid_call_safety.py -k "graceful_stop_during_asr_submit or killed_during_asr_submit"` | **2 passed**，2.70s |
| `pytest -q tests/test_worker.py tests/test_mobile_worker_cli.py tests/test_mobile_asr.py tests/test_dashscope.py tests/test_logsafe.py tests/test_paid_call_safety.py tests/test_mobile_budget.py` | **89 passed**，42.86s |
| `env -i PATH=... HOME=... .venv/bin/python -m pytest -q`（全量） | **754 passed, 4 skipped, 0 failed**，2 warnings，179.54s |
| `python -m compileall -q src` | 通过 |

新增/强化测试：
- `test_uncertain_asr_outcomes_stay_unknown_block_queue_and_never_resubmit[dns]`
- `test_definite_asr_refusal_fails_job_and_next_queued_job_runs` 增加供应商 message 不泄露断言
- `test_worker_graceful_stop_during_asr_submit_recovers_unknown_without_resubmit`
- `test_worker_killed_during_asr_submit_recovers_unknown_without_resubmit`
- `test_p1_joint_regression_isolation_idempotency_refusal_unknown_and_account_switch`

失败测试：无。4 条 skipped 为既有环境依赖（FFmpeg/Noto Color Emoji 等，未修改跳过逻辑），未通过删测试或放宽断言取得通过。

## 6. 日志安全与费用

- `tests/test_logsafe.py` 包含在 89/754 passed：签名 URL query、Bearer/Authorization、Token/密钥脱敏与 httpx/httpcore/oss2/urllib3 降级通过。
- 403 拒绝测试断言 API 响应不包含供应商原文 `Free quota exhausted`；阶段错误码仅保留白名单 `rejected:403:AllocationQuota.FreeTierOnly`。
- 测试使用 `httpx.MockTransport`、内存 Store、Mock LLM；**无真实 ASR/LLM 请求、无真实 OSS、费用 CNY 0.00**。生产 Web 数据库 SHA-256 前后一致（`6c612aec…`），未触碰。

## 7. 尚未解决的问题

- 429、5xx、超时、DNS、断连等保守保持 `remote_outcome_unknown` 并 fail-closed 阻塞队列；真实出现时需同键核验或按白名单证据人工核销（不自动重投，避免重复计费）。这是既定安全策略，不是缺陷。
- Issue #51 可随本轮 PR 审阅关闭；真实云端 403 回归不在本阶段执行（禁止真实调用）。
- **#50 OSS 最小权限仍阻塞真实链路**；真实设备/付费门禁仍未验证。
