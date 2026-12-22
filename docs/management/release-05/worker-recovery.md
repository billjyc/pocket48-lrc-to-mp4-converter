# RELEASE-05 Worker 恢复、重启与取消验证

- 日期：2026-12-22
- 环境：隔离真实 API/Worker 独立进程 + 临时 SQLite + Fake 供应商（真实 MobileWorker/MobileAnalysis/Repository/预算逻辑）
- 结论：**PASS**（API 重启、Worker 强杀后租约回收且不自动重放收费调用、队列取消；详见 `idempotency-matrix.md` 与 `evidence/backend-e2e/*`）

## 1. 本轮跨进程实测

| 场景 | 操作 | 实际结果 | 证据 |
| --- | --- | --- | --- |
| API 运行中重启（D12） | 提交任务后等待 ASR 提交完成（供应商延迟 3s），终止 API 进程并重启，Worker 独立继续 | 任务 `completed`；供应商 ASR 1 次/结果 1 次/摘要 LLM 1 次/高光 LLM 1 次；新增 Job 0；账本 2 任务累计 spent 7,040 micros，reserved 0，unknown 0 | `backend-e2e-ops.json` `D12_api_restart_mid_job` |
| Worker 在 LLM 阶段被强杀后重启（D13） | 供应商 LLM 延迟 6s，确认已发出 1 次 `llm_summary` 后 SIGKILL Worker，清除故障并启动新 Worker；租约 90s 过期后新 Worker 回收 | 终态 `partial_failed`，error `summary_outcome_unknown`（不可重试）；**llm_summary 调用仍为 1 次，无自动重放**；ASR 已结算 2,400，summary 预留冻结为 unknown 83,366；转写与摘要模块状态正确（transcript completed / summary failed / highlights pending） | 同上 `D13_worker_kill_mid_llm` |
| 队列中取消（D27） | Worker 停止时创建任务并立即 `POST /analysis-jobs/{id}/cancel`，随后启动 Worker | 取消返回 202/`cancelled`；最终状态 `cancelled`；`result` 返回 409；对该任务供应商调用 0；no joined/published result | 同上 `D27_cancel_queued` |
| 未知 ASR 结果阻断后续队列（故障场景观察） | 单独沙箱中 ASR 提交返回 429/5xx/超时后，`transcribing` stage 处于 `unknown`，Worker 按付费安全规则不再从队列取新任务（后续任务保持 queued） | 安全阻断生效，未产生重复付费调用；随后每个故障用例使用独立沙箱隔离验证 | `backend-e2e-rest.json` `faults`（各独立沙箱） |
| 主链路完成后 API/Worker 重启 | 重启 API 后状态/结果一致、result_version 稳定；重启 Worker 后供应商新增调用 0、Job 数不增 | PASS | `backend-e2e-main.json` `api_restart_after_complete`/`worker_restart_after_complete` |

## 2. 后端/Android 既有测试覆盖（本轮 pytest/JVM 全量通过）

- 后端：`tests/test_mobile_worker_cli.py`（共享配置/单实例锁/ready/stop/restart、子进程启动/就绪/SIGINT 回收）、`tests/test_paid_call_safety.py`（summary/highlight 失败无付费重试、缺失 usage、传输错误、ASR resume/unknown、SIGTERM/SIGKILL 子进程恢复、单供应商请求断言）、`tests/test_mobile.py`（`test_worker_restart_recovers_cleanup_phase_after_claim`、`test_worker_restart_recovers_after_oss_delete_before_db_commit`、lease loss/late cancel、closed until ready）、`tests/test_highlight_recovery.py`（terminal failed/unknown 阻断、fresh-block eligibility、digest/budget enforcement、dispatch drain/pause/cancel）。
- Android JVM：`AiOperationRestartPersistenceTest`、`AiAudioUploadCoordinatorTest.processRestartRestoresTaskAndResumesWithPersistedIdempotencyKey`、`unknownCreateOutcomeBlocksResubmitAndResumesWithSameKey`、`unknownCreateThenDefinite422OnSameKeyKeepsProtectionAndForceNewCannotBypass`、`repeatedVerificationTimeoutsKeepUnknownOutcomeFrozenKeyAndOriginalRequest`；OPPO 真机 70 项批含 `Ai02CacheAndAccountDeviceTest`（离线缓存/重登恢复）与 `Ai02WorkspaceDeviceTest`（恢复与不重复创建）。

## 3. 未验证

- 生产真实环境下的 Worker/API 重启（本轮为隔离本地进程；生产运维由 RELEASE-03 独立负责）。
- 多 Worker 实例竞争与真实系统级 OOM/断电 kill（单实例 flock 与租约逻辑由后端测试覆盖）。
