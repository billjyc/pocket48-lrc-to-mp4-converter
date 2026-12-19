# Issue #51 ASR 明确拒绝与 Worker 队列阻塞 P1 报告（2026-12-19，定向修正版）

## 1. 基线与结论

| 项 | 值 |
|---|---|
| Backend 仓库 | `billjyc/pocket48-summarizer` |
| 基线 main | `0049b2b43e6286cd37a0d2c608fd8780a1b4017d`（PR #5 合并；已含人工核销白名单修复） |
| 本轮分支 / 最终提交 | `fix/ai-int-p1-worker` @ `3d2666b8573a419f2d4d82cacb767227ef3ca31d`（含前置测试提交 `25cd160`） |
| 当前 Backend main | `384239586d8d16b1a26d5c1121b85fb704fdb715`（PR #6 已合并，包含 `3d2666b`；PR CI `50493241830` success） |
| 生产代码是否修改 | **是（仅本轮定向修正）**：`errors.py`、`clients/dashscope.py`、`mobile/asr_refusals.py`；不改已合入的 #42/#44/#51 主逻辑 |
| 结论 | **PASS WITH NOTES（已合并）**：明确 4xx 拒绝与 DNS/连接建立失败正确进入明确失败并释放队列；ReadTimeout/RemoteProtocolError/WriteError 等保持 UNKNOWN；真实子进程 SIGTERM/SIGKILL 在途恢复为 UNKNOWN 且不重投；真实云调用未执行 |

## 2. 问题原因与修复内容

### 2.1 历史问题（main 已有修复）

DashScope ASR 返回明确 `403 AllocationQuota.FreeTierOnly`（无 task id）时曾被统一映射 `remote_outcome_unknown`，任务 failed 后阶段 `unknown` 无 `remote_id`，Worker 队列永久阻塞。当前 main 已修复：
- `mobile/asr_refusals.py` 明确拒绝白名单：`400 InvalidParameter`、`401 InvalidApiKey`、`403 AccessDenied`、`403 AccessDenied.Unpurchased`、`403 AllocationQuota.FreeTierOnly`、`404 ModelNotFound`。
- `clients/dashscope.py` 仅在完整 JSON error body 有 `code` 时抛 `ProviderRejectedError(http_status, provider_code, task_id_present)`。
- `mobile/analysis.py` 仅对 `definite_rejection(exc)` 非空判为明确拒绝：阶段 `failed(error_code=...)`、预算 `settled(0)`、任务 `asr_submit_rejected` 不可重试；其余保持 `remote_outcome_unknown` 并冻结预算。
- `mobile/reconcile.py` 人工核销仅接受同一白名单 + 精确定位 + 已终态任务，单事务更新并写只追加审计。

### 2.2 本轮定向修正：DNS/连接建立失败分类

此前 `DashScopeClient._post` 将 `httpx.ConnectError`（DNS 失败）等传输异常也抛为通用 `ExternalServiceError`，被 `analysis.py` 归入 `remote_outcome_unknown`，导致一个未发出的请求阻塞整个队列。本轮改为结构化分类：

| 异常 | 判定 | 处理结果 |
|---|---|---|
| `httpx.ConnectError`（DNS 解析、连接拒绝、TLS 握手等连接建立失败） | 请求未发出 → 明确未受理 | 抛 `ProviderRequestNotSentError` → `definite_rejection="rejected:not_sent"` → 任务 `failed(asr_submit_rejected, retryable=false)`，阶段 `failed`，预算 `settled(0)`，后续 queued 任务继续 |
| `httpx.ConnectTimeout` | 连接建立阶段超时、尚未建立连接 → 请求未发出 | 同上 |
| `httpx.PoolTimeout`、`httpx.UnsupportedProtocol` | 获取连接前/协议分派前失败 → 请求未发出 | 同上 |
| `httpx.ReadTimeout`、`httpx.RemoteProtocolError` | 可能已发送并等待响应/协议中断 | 保持 `ExternalServiceError` → `remote_outcome_unknown`，fail-closed |
| `httpx.WriteTimeout`、`httpx.WriteError`、`httpx.ReadError`、`httpx.CloseError`、`httpx.ProxyError` 等 | 可能已写出部分或全部请求 | 保持 UNKNOWN |
| 5xx、429、未列出 4xx、非 JSON、带 task id、200 无 task id、响应解析失败 | 不能证明未受理 | 保持 UNKNOWN |
| 明确 provider code 白名单（无 task id） | 供应商完整 JSON 明确拒绝 | 保持原逻辑：`rejected:<status>:<code>` 明确失败 |

实现不是依赖 `retryable` 或错误文本，而是 `DashScopeClient._post` 对传输异常类型做结构化转换，`asr_refusals.py` 只消费显式类型 `ProviderRequestNotSentError`；其他异常（含 malformed response 引发的 `ValueError/AttributeError/TypeError` 或非白名单 `AppError`）均保持 UNKNOWN。

## 3. 本轮修改文件（Backend）

| 文件 | 修改 |
|---|---|
| `src/pocket48_summarizer/errors.py` | 新增结构化 `ProviderRequestNotSentError(ExternalServiceError)`，注释明确仅表示请求确定未发出 |
| `src/pocket48_summarizer/clients/dashscope.py` | `_post` 对 `ConnectError/ConnectTimeout/PoolTimeout/UnsupportedProtocol` 抛 `ProviderRequestNotSentError("dashscope_request_not_sent", …, False)`；其他 `RequestError` 保持 `ExternalServiceError` UNKNOWN |
| `src/pocket48_summarizer/mobile/asr_refusals.py` | `definite_rejection` 将 `ProviderRequestNotSentError` 映射为 `rejected:not_sent`；人工核销仍只接受 provider 4xx 白名单证据 |
| `tests/test_dashscope.py` | 新增 7 项传输异常分类矩阵（DNS/connect-timeout/pool/protocol 为 not-sent；read-timeout/remote-protocol/write-error 为 UNKNOWN） |
| `tests/test_mobile.py` | 新增 DNS/ConnectTimeout 明确失败+后续队列继续+预算结算+重启不重投测试；unknown 集合移除 DNS、补充 WriteError；联合回归的 UNKNOWN 场景改用 ReadTimeout |
| `tests/test_paid_call_safety.py` | 保留进程内 `worker.stop()` / `run_one().cancel()` 测试并注明仅覆盖协程级取消；新增真实子进程 SIGTERM/SIGKILL 在途恢复测试 |

## 4. 状态转换（修改前后）

| 场景 | 修正前 | 修正后 |
|---|---|---|
| DNS 失败 / ConnectTimeout | `submitting → unknown`，任务 `remote_outcome_unknown`，队列阻塞 | `pending → submitting → failed(error_code=rejected:not_sent)`，任务 `failed(asr_submit_rejected, retryable=false)`，预算 `settled(0)`，不重投，后续 queued 任务可领取并完成 |
| 明确 400/401/403/404 白名单拒绝 | `failed(rejected:<status>:<code>)`，队列释放 | 不变（继续通过） |
| ReadTimeout / RemoteProtocolError / WriteError / 5xx / 429 / 未列出 4xx / 带 task id / 非 JSON / 200 无 task id | `submitting → unknown`，队列 fail-closed | 不变；重启不重投，预算 `unknown` 冻结 |
| Worker 进程在 ASR 提交在途收到 SIGTERM（真实子进程） | 未做进程级验证 | 阶段保持 `submitting`+预算 `calling`；重启冻结为 `unknown`，同 attempt 检测非 `pending` → `failed(remote_outcome_unknown)`；供应商 `/transcription` 仅 1 次；预算 `reserved=0, unknown=原预留, spent=0`；`retry` 409 |
| Worker 进程在 ASR 提交在途被 SIGKILL（真实子进程） | 未做进程级验证 | 同上；进程退出码 -9、无清理；重启后状态/预算/不重投断言一致 |
| 已提交且有 remote_id 后重启 | `submitted` 保留 remote_id，继续轮询同一任务 | 不变 |

测试范围说明：
- `test_worker_graceful_stop_during_asr_submit_recovers_unknown_without_resubmit`：**进程内协程** `MobileWorker.stop()` 取消路径，不代表操作系统 SIGTERM。
- `test_worker_killed_during_asr_submit_recovers_unknown_without_resubmit`：**进程内** `run_one().cancel()` 任务取消，不代表操作系统 SIGKILL。
- `test_worker_process_signal_during_asr_submit_recovers_unknown_without_resubmit[SIGTERM/SIGKILL]`：独立子进程运行真实 `worker_cli.run_worker(mode="mobile")`，供应商仅使用 `httpx.MockTransport` 挂起 `/transcription`；父进程发送真实 OS `SIGTERM`/`SIGKILL`，再启动第二个子进程完成重启恢复。

## 5. 实际测试命令与结果（均在最终提交 `3d2666b` 上复核）

| 命令 | 结果 |
|---|---|
| `pytest -q tests/test_mobile.py -k "request_definitely_not_sent or uncertain_asr_outcomes or definite_asr_refusal or allowlisted_asr_refusals or manual_reconcile or reconcile_refuses or p1_joint_regression"` | **21 passed**，13.27s |
| `pytest -q tests/test_dashscope.py` | **9 passed**，1.08s（含新增 7 项分类矩阵） |
| `pytest -q tests/test_paid_call_safety.py -k "worker_process_signal_during_asr_submit or worker_graceful_stop_during_asr_submit or worker_killed_during_asr_submit"` | **4 passed**，5.41s（2 个进程内 + 2 个真实子进程 SIGTERM/SIGKILL） |
| `pytest -q tests/test_worker.py tests/test_mobile_worker_cli.py tests/test_mobile_asr.py tests/test_dashscope.py tests/test_logsafe.py tests/test_paid_call_safety.py tests/test_mobile_budget.py` | **98 passed**，27.27s（修前失败 1 项为旧 `test_asr_unknown...` 仍用 ConnectError 模拟 UNKNOWN，已改为 `ReadTimeout` 保持 UNKNOWN 语义） |
| `env -i PATH=... HOME=... .venv/bin/python -m pytest -q`（全量） | **765 passed, 4 skipped, 0 failed**，2 warnings（最终提交上重跑；见证据日志） |
| `python -m compileall -q src` | 通过 |

新增测试证明 DNS/ConnectTimeout 场景：
1. 当前任务 `failed(asr_submit_rejected)` 且阶段 `failed`、`error_code=rejected:not_sent`、`remote_id=NULL`；
2. `/transcription` 仅 1 次尝试，任务不重投；
3. 后续 queued job B 正常 `completed`；
4. Worker restart 后提交尝试次数与 job A 状态不变；
5. 预算：job A ASR 调用 `settled(actual=0)`，全账本 `reserved=0/unknown=0`，job B 正常结算 `spent>0`。

## 6. 日志安全与费用

- `tests/test_logsafe.py` 通过（含在 98 / 765）：签名 URL、Bearer/Authorization、Token/密钥脱敏与 SDK 日志降级。
- 新异常只携带通用中文消息 `dashscope_request_not_sent`，不包含 URL、密钥或供应商响应正文；403 拒绝测试断言响应无供应商原文。
- 全部为 `MockTransport`/Mock Store/内存数据库/Fake 环境；**无真实 ASR/LLM/OSS 调用，费用 CNY 0.00**。生产 Web 数据库 SHA-256 前后一致 `6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d`。

## 7. 尚未解决的问题

- 429、5xx、ReadTimeout、RemoteProtocolError、WriteError 等仍按既定策略保持 `remote_outcome_unknown` 并 fail-closed 阻塞队列；真实出现时需同键核验或按 provider 4xx 白名单证据人工核销，不自动重投。
- 真实云端 DNS/403/超时回归不在本阶段执行（禁止真实调用）。
- **#50 已按所有者风险接受决定关闭**（不等于 OSS 最小权限技术 PASS）；真实设备/付费门禁仍未验证。
- Backend PR #6 已合并（main `3842395` 包含 `3d2666b`），Issue #51 在文档同步后关闭。
