# G4-A 最终阻塞问题集中修复证据

日期：2026-12-18（CST）。
Backend：`chore/ai-int-g0-prep` @ `c72c00fe0019d98ad7ffa3cfd6087db1afc6edd0`（基线 `d22c89baad23c003390438f3d979191edcc0a1dd`）。
Android：仅文档/证据更新，无 Android 生产代码变更。未发起任何真实 ASR/LLM 调用，未访问/修改 OSS 对象，未改动生产 Web 数据库，未启动 G4-B。

## 1. 费用预算实现与设计

新增迁移 `src/pocket48_summarizer/migrations/043_mobile_budget.sql`：

- `mobile_budget`（单行全局账本）：`currency='CNY'`、`limit_micros`、`spent_micros`、`reserved_micros`、`unknown_micros`、`guard_state`、`pricing_version`、`updated_ms`。全部为整数**微元**（1 CNY = 1,000,000 micros）。
- `mobile_budget_calls`：每次真实调用的 `call_key`（唯一）、`job_id`、`stage ∈ {asr, summary, highlight}`、`state ∈ {calling, settled, unknown}`、`reserved_micros`、`actual_micros`、`currency`、`pricing_version`、时间戳。

新增 `src/pocket48_summarizer/mobile/budget.py` 并由 `summary.py`、`highlights/scan.py`、`analysis.py`、`worker.py` 调用：

1. **统一账本**：ASR 与 LLM 共用同一 `mobile_budget` 行与同一 `mobile_budget_calls` 表，按任务/跨任务全局共享。
2. **发送前原子预留**：ASR 在写 `submitting` 意图的同一事务中 `budget.reserve`；总结节点在写 calling 节点的同一事务中预留；高光块在插入 calling 行前同一事务中预留。预留失败立即 `StageFailure`，HTTP 请求不会发出。
3. **5 元硬上限**：`MOBILE_BUDGET_CNY` 默认 5、最大 5（`le=5.0`）。任何预留校验 `spent + reserved + unknown + cost <= limit_micros`，否则 `budget_exceeded`。
4. **持久化**：账本、每次调用预留/实际/未知状态全部写入 SQLite；Worker 重启后计数从同一行恢复。
5. **未知冻结**：ASR 提交后超时/断连/5xx/未知结果、LLM 超时/结果未知/缺失 usage、Worker 重启遗留 `calling` 等，均将 `calling` 转 `unknown`，`reserved_micros → unknown_micros` 冻结，不释放、不自动重试。
6. **一次性占用/重复提交保护**：`call_key` 唯一；重复预留抛 `budget_duplicate_call`，不重复扣占；`settle_key`/`freeze_key` 幂等。
7. **守护失效 fail-closed**：每次预留校验账本行存在、币种/价格版本/限额匹配、`guard_state='ok'`、且账本计数与 `mobile_budget_calls` 聚合完全一致；任何 SQLite 错误、缺行、计数不一致均抛 `budget_guard_unavailable`，不发送请求。`actual > reserved` 或账本累计超限时置 `guard_state='fail_closed'`，后续所有预留被拒。
8. **单次最大费用封顶**：
   - LLM：`input_bytes = utf8(system) + utf8(payload) + 8192`（token 数 ≤ UTF-8 字节数，固定 8192 覆盖消息包装/schema/JSON 开销）；`output = MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS`（默认 65536，须覆盖 `LLM_MAX_OUTPUT_TOKENS`/`LLM_TRUNCATION_RETRY_MAX_TOKENS`，否则 `budget_call_unbounded` 拒绝调用）。报价 = `ceil(input_bytes × 输入单价) + ceil(billable_output × 输出单价)`，其中单价按“元/百万 token = 微元/token”精确整数计算。
   - ASR：按协议允许的最大声明时长 `MAX_MS = 18,000,000 ms`（5 小时）报价 = `5h × 0.00008 元/秒 = 1,440,000 micros（1.44 元）`；成功后按 `max(audio.duration_ms, source.duration_ms)` 结算实际，并释放差额。
   - 配置新增：`MOBILE_BUDGET_CNY`、`MOBILE_ASR_PRICE_CNY_PER_SECOND`、`MOBILE_LLM_INPUT_PRICE_CNY_PER_MILLION_TOKENS`、`MOBILE_LLM_OUTPUT_PRICE_CNY_PER_MILLION_TOKENS`、`MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS`、`MOBILE_BUDGET_PRICING_VERSION`；均写入 `deploy/mobile-integration.env.example`。

### 最坏情况费用证明（配置默认值下）

- 任意预留 `cost` 必须满足 `spent + reserved + unknown + cost <= 5,000,000 micros`；结算只能把 `reserved` 转为 `spent(actual)`（actual ≤ reserved 时）或 `unknown`（冻结原预留），不会放大已占额度。成功调用的 `actual <= reserved` 由单次报价上界保证：prompt tokens ≤ prompt UTF-8 字节数（含 8192 字节包装余量）；completion 被配置的 65536 billable cap 封顶；若供应商违背上限返回 actual > reserved，则立即置 `guard_state='fail_closed'` 拒绝所有后续调用。
- 单次 LLM 预留默认上限：输入（示例 1 字节 + 1 字节 + 8192 = 8194 × 2 微元）16,388 micros + 输出 65536 × 8 = 524,288 micros，合计约 **540,676 micros（0.5407 元）**；典型 G4 任务 6 次调用峰值并发（summary ≤ 3、highlight ≤ 3）约 1.6 元；串行完成时每调用后按实际结算释放，默认 5 元总额最多只允许累计预留≤5 元，任何时刻 `spent + reserved + unknown ≤ 5 元`。
- ASR 预留上界 1,440,000 micros（1.44 元）；即使连续产生未知冻结，账本只允许最多 3 次 1.44 元冻结（4.32 元），第 4 次 ASR 预留被 `budget_exceeded` 拒绝，累计仍 ≤5 元。
- 因此按配置上界与账本不变量，任何调用组合下授权支出不会超过 5 CNY；超出单次上限属于供应商违约，代码会记录实际并 fail-closed，停止后续所有调用。

## 2. 费用保护 Mock 测试

新增 `tests/test_mobile_budget.py`（19 个测试）+ 保留/扩展既有 Mock HTTP 测试；所有测试使用 SQLite 临时库与 `httpx.MockTransport`，无真实供应商调用。覆盖要求逐项对应：

- ASR 费用预留、LLM 费用预留、发送前已落账：`test_mock_http_asr_then_llm_reserves_before_send_and_settles`（在 Mock HTTP handler 内读取账本断言状态为 `calling` 且预留金额正确，结算后记录 actual）。
- 跨阶段共享预算：`test_asr_and_llm_share_one_ledger_and_settle_actual`、`test_mock_http_budget_exceeded_blocks_llm_before_send`。
- 多任务并发预留：`test_multi_task_concurrent_reservations_are_atomic`（8 线程竞争 1000 micros，严格 3 成功/5 `budget_exceeded`，总预留 900）。
- 单次调用超过剩余预算：`test_asr_and_llm_share_one_ledger...`、`test_mock_http_budget_exceeded_blocks_asr_before_send`、`test_mock_http_budget_exceeded_blocks_llm_before_send`（HTTP 调用次数 0）。
- Worker 中断/重启：`test_worker_restart_freezes_calling_calls_and_persists_counts`（calling → unknown，reserved → unknown，重启幂等、新连接计数一致并限制新调用）。
- 守护机制异常退出：`test_guard_corruption_or_update_failure_fails_closed`（触发器中止更新→回滚且 `budget_guard_unavailable`；计数篡改→fail-closed）；`test_mock_http_guard_failure_blocks_llm_before_send`（guard_state fail_closed 时 Mock HTTP 0 次）。
- 超时及未知调用：`test_unknown_outcome_freezes_reservation_and_never_releases`、`test_mock_http_unknown_asr_freezes_reservation_without_resubmit`、`test_mock_http_timeout_freezes_llm_reservation`、`test_mock_http_missing_usage_freezes_llm_reservation`。
- 重复提交：`test_duplicate_call_key_is_rejected_without_double_reservation`、既有 `test_uncertain_asr_outcomes_stay_unknown_block_queue_and_never_resubmit`。
- 用户主动重试：`test_user_retry_reserves_new_call_within_remaining_budget`（新 call_key 重新预留，剩余不足时拒绝）。
- 供应商实际费用高于预估：`test_provider_actual_above_naive_estimate_is_charged_truthfully`（actual 8,400 > naive 估算仍 ≤ reserved，按实际记账，guard 保持 ok）；`test_provider_actual_above_reserved_cap_triggers_fail_closed`（actual > reserved → guard fail_closed，拒绝后续调用）。
- 上限配置：`test_budget_cannot_exceed_five_cny_or_use_unbounded_llm`（`budget_cny=5.01`/0 校验失败；无法覆盖 LLM 输出上限时 `budget_call_unbounded`）。

## 3. 后端全量 pytest

命令（隔离环境、cwd=/tmp，无真实凭据）：

```sh
cd ~/PycharmProjects/pocket48-summarizer
env -i PATH=... HOME=... .venv/bin/python -m pytest -q
```

结果（2026-12-18）：**647 passed, 4 skipped, 2 warnings in 73.75s**（0 failed）。完整日志本地保存 `/tmp/p48-g4-isolated/full-pytest.log`（不提交）。

## 4. API / Worker 标准入口与日志脱敏

修复：`src/pocket48_summarizer/cli.py` 增加 `import logging` 与 `from . import logsafe`；`worker_cli.py`/`voice_monitor_cli.py` 保持正确导入。

- 新增 `tests/test_cli_entry.py`（2 passed）：
  - API 标准入口 `cli.main()` 在 monkeypatch `uvicorn.run` 下正常启动（无 `NameError`），并确认 `logsafe` 过滤已挂到根 handler；日志消息与异常栈中的签名 URL 查询串、`Authorization/Bearer`、`LTAI…` 均被脱敏为 `[REDACTED]`。
  - Worker 入口 `worker_cli.main()` 正常运行并安装脱敏；`httpx` INFO 级签名请求日志被抑制。
- 实际启动证据（隔离目录 `/tmp/p48-g4-isolated`，独立 `.env`，端口 18766，`ENABLE_WORKER=false`，`MOBILE_API_ENABLED=true`，`AUTH_REQUIRED=true`，密钥留空）：

```text
python -m pocket48_summarizer.cli
INFO: Started server process [10620]
INFO: Application startup complete.
INFO: Uvicorn running on http://127.0.0.1:18766
GET / -> 200
GET /api/mobile/v1/capabilities -> 403 {"error":{"code":"https_required", ...}}
SIGTERM -> Shutting down / Application shutdown complete / Finished server process
```

- 实际 Worker 入口启动证据（同一隔离目录，使用仅用于启动烟测的占位配置，无真实密钥、无模型调用）：

```text
python -m pocket48_summarizer.worker_cli
worker-ready 文件生成 = yes
WARNING:pocket48_summarizer.worker:Official member catalog sync failed: ... HTTP 502（既有 Web 目录同步逻辑，非移动分析）
SIGTERM -> 进程正常退出
```

## 5. 环境隔离与安全

- 所有者本机 `.env` 权限已由 `0644` 收紧为 **`0600`**（未读取/打印/复制内容；未修改配置值）。
- 重建独立 G4 测试目录：`/tmp/p48-g4-isolated`（目录 `0700`，`.env` `0600`，由 `deploy/mobile-integration.env.example` 生成，密钥栏为空；未复制所有者 `.env`）：
  - `DATA_DIR=/tmp/p48-g4-isolated/data`
  - `DATABASE_NAME=mobile-g4-isolated.sqlite3`
  - `MAINTENANCE_DIR=/tmp/p48-g4-isolated/run`
  - `APP_PORT=18766`，`MOBILE_API_ENABLED=true`、`AUTH_REQUIRED=true`、`ENABLE_WORKER=false`、付费能力默认关闭。
  - 真实迁移应用 43 个（含 `043_mobile_budget.sql`），生成 `mobile_budget` 行 1（limit=5,000,000 micros）、`mobile_budget_calls` 0，mobile 业务表 0；`mobile-preflight.sh` 返回 0。
- 生产 Web 数据库未被修改：修复前后 `data/pocket48.sqlite3` SHA-256 均为 `240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c`。
- 本批次未访问或删除任何 OSS 对象，未执行 Bucket ACL/管理操作。

## 6. 尚未解决/注意事项

1. 历史 G4（17:49）任务状态与费用仍为 UNKNOWN，需所有者按 G4-A 报告 §3 的时间窗与标识核对控制台账单；G3 账单亦仅有所有者提供数字。
2. ASR 单次报价上界基于协议声明的最大时长 5 小时；服务端未对上传音频做媒体时长探测，恶意客户端少报时长属于残余假设；正常 App 流程按协议上限封顶。
3. 真实 `g4guard` 外部脚本不再需要；内部账本已 fail-closed，但生产部署前仍建议复核供应商输出上限（65536 billable tokens 是否符合 qwen3.7-plus 实际计费模型）以及在真实账单中核对单价配置。
4. G4-B 未启动，等待 ChatGPT 审核及项目所有者最终放行；本轮未发起真实 ASR/LLM 调用，未重新提交历史 G4 任务，未改动导出链路/Registry/生产服务器。
