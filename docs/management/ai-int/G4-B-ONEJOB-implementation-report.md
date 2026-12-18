# AI-INT G4-B-ONEJOB：G4-B 一次性分析任务硬门禁实施与费用安全回归报告

日期：2026-12-19（CST）
关联：Backend PR #3、Issue #56
Backend 基线：`48a7264bfd7cdd5d396eafb8ddec5c043ff4840b`（main）
Backend 分支：`fix/ai-int-g4b-one-job-hard-gate` @ `4418bed91e64d4a870c42f5dad10391e3c876b99`
Backend PR：<https://github.com/billjyc/pocket48-summarizer/pull/3>
证据目录：`docs/management/ai-int/evidence/G4B-ONEJOB/`

## 0. 结论

- **G4-B 一次性授权硬门禁实现完成**：Migration 044 持久化单行授权记录，状态机 `available → consumed` 与 `mobile_jobs` 生命周期分离；`MOBILE_SINGLE_JOB_GATE_ENABLED=true` 时在同一创建事务内原子消费，不同幂等键/新上传/终端状态/重启/删除 Job/修改 Job ID/重置幂等键均无法创建第二个 Job；缺失/损坏/不一致状态全部 FAIL CLOSED。
- **预算账本保持 CNY 5.00 不变**；现有 Web 与其他移动端（门禁默认关闭）行为不变。
- **测试**：新增 15 个门禁用例全部通过；费用安全定向回归 80 passed；完整 pytest **737 passed, 0 failed, 0 skipped, 2 warnings**（93.53s）；Ruff / format / compileall / bash 通过；CI（PR #3）结果见 §7。
- 严格零付费：未调用真实 ASR/LLM、未创建真实任务、未上传 OSS、未修改生产配置、未修改 CNY 5.00、未重置历史预算、未修改 Android 生产代码、未部署/合并/发布。
- **Incident（必须审核）**：测试导入 `pocket48_summarizer.app` 时，既有模块级 `app = create_app()`（`app.py:195`）在 Backend 仓库 cwd 读取 `.env` 并初始化 `./data/pocket48.sqlite3`，意外将 **Migration 044** 应用到本地生产 Web DB（仅新增 `mobile_g4b_authorization` 表 1 行 `available` 与 `schema_migrations` 044 记录；`mobile_budget`/`mobile_budget_calls` 仍 0 行，未创建/修改任务或上传；hash `240e43d9...` → `6c612aec...`，mtime `2026-12-19 00:21:57`）。发现后未再修改生产库；证据与根因：`evidence/G4B-ONEJOB/production-db-side-effect.txt`。该事件不涉及任何真实供应商调用或费用，但违反“不修改生产数据库”约束，需所有者决定是否清理并后续修复模块导入副作用。
- 本实现解决 G4-B FINAL GATE 中“一次性任务无全局硬限制”缺口；**OSS 最小权限 FAIL 仍由独立最终门禁报告记录，G4-B 真实分析仍未启动，等待 ChatGPT 独立审核与所有者确认**。

## 1. 一次性授权机制设计说明

### 1.1 状态持久化（Migration 044）

文件：`src/pocket48_summarizer/migrations/044_mobile_g4b_one_job_gate.sql`

```sql
CREATE TABLE IF NOT EXISTS mobile_g4b_authorization (
    id INTEGER PRIMARY KEY CHECK(id = 1),
    policy TEXT NOT NULL CHECK(policy = 'g4b-one-job-v1'),
    state TEXT NOT NULL CHECK(state IN ('available','consumed')),
    job_id TEXT,
    owner_id TEXT,
    claimed_ms INTEGER,
    created_ms INTEGER NOT NULL,
    updated_ms INTEGER NOT NULL,
    CHECK (
        (state = 'available'
         AND job_id IS NULL AND owner_id IS NULL AND claimed_ms IS NULL)
        OR
        (state = 'consumed'
         AND job_id IS NOT NULL AND owner_id IS NOT NULL AND claimed_ms IS NOT NULL)
    )
);
INSERT OR IGNORE INTO mobile_g4b_authorization
(id, policy, state, job_id, owner_id, claimed_ms, created_ms, updated_ms)
VALUES (1, 'g4b-one-job-v1', 'available', NULL, NULL, NULL, 0, 0);
```

- 单数据库单行授权记录，状态独立于 `mobile_jobs` 生命周期，不依赖 active job 数量；Job 删除/完成/失败/取消/unknown 均不会将记录改回 `available`。
- 迁移建表并种入唯一初始 `available` 记录；已有 `mobile_jobs` 的旧库若开启门禁会因“available 但已有 Job”按状态不一致 FAIL CLOSED，G4-B 使用全新隔离库（`mobile_jobs=0`）。

### 1.2 开关与兼容性

- `Settings.mobile_single_job_gate_enabled: bool = False`（环境变量 `MOBILE_SINGLE_JOB_GATE_ENABLED`）。
- 默认 `false`：生产/常规移动端行为、现有测试与 Web 业务不变（原 `check_queue` 等逻辑保留）。
- 隔离 G4-B 配置 `deploy/mobile-integration.env.example` 显式设置 `MOBILE_SINGLE_JOB_GATE_ENABLED=true`；真实 G4-B 执行环境必须保持为 true 并使用全新数据库。
- `deploy/README.md` §11 记录部署/运行/安全假设；`docs/phase-11.2/README.md` 更新迁移说明。

### 1.3 创建流程（原子事务竞争）

`MobileRepository.create(..., one_job_gate_enabled=...)` 在既有 `BEGIN IMMEDIATE` 事务内（API 从 `service.settings.mobile_single_job_gate_enabled` 传入当前值）：

1. **幂等动作判定（先）**：`action(c, owner, "create", key, payload, jid, now)`
   - 同 `Idempotency-Key` + 同 payload 重放：若门禁启用，先校验授权记录为 `consumed` 且 `job_id/owner_id` 与原 Job 一致、原 Job 存在，然后返回原 Job（`202`）；若授权记录缺失/不一致则 FAIL CLOSED `503 authorization_gate_unavailable`。
   - 同键不同 payload：沿用现有 `409 idempotency_conflict`。
2. **前置校验**：上传存在/状态/声明匹配、参数协商（沿用现有逻辑）；失败抛错时事务回滚，不消费授权。
3. **原子消费授权**：`_claim_one_job_gate(c, owner, jid, now)`
   - 读取 `mobile_g4b_authorization` 并校验单行、`id=1`、`policy='g4b-one-job-v1'`、状态及字段组合；
   - `state='available'`：断言无 `mobile_jobs` 行（否则视为不一致 FAIL CLOSED），执行
     `UPDATE mobile_g4b_authorization SET state='consumed', job_id=?, owner_id=?, claimed_ms=?, updated_ms=? WHERE id=1 AND policy=? AND state='available' AND job_id IS NULL AND owner_id IS NULL AND claimed_ms IS NULL`，要求 `rowcount=1`；
   - `state='consumed'`：校验授权引用的 Job 存在且 owner 匹配（否则不一致 FAIL CLOSED，同时覆盖删除 Job/修改 Job ID），返回 `409 one_job_limit_reached`（`retryable=False`）。
4. **插入 Job/绑定上传/幂等记录**：与授权消费同一事务提交；任何失败回滚授权更新与幂等行，不留下半消费状态。
5. SQLite `BEGIN IMMEDIATE` 写锁串行化并发创建：首个提交者消费授权并插入 Job，等待者随后看到 `consumed` 被拒绝；仅一个并发请求成功。

### 1.4 不可绕过与 FAIL CLOSED 清单

| 场景 | 行为 | 结果 |
|---|---|---|
| 首次创建（全新库，available） | 原子消费为 consumed 并绑定新 job_id | 202 允许 |
| 相同 Key 重放（授权匹配原 Job） | 返回原 Job | 202 原 Job |
| 不同 Idempotency-Key 创建第二 Job | consumed → 409 `one_job_limit_reached` | 拒绝 |
| 新上传创建第二 Job | 同上（不因 upload 不同放行） | 拒绝 |
| Job completed / failed / cancelled / unknown 后再创建 | 授权保持 consumed → 409 | 拒绝 |
| 并发两个创建 | 仅一个 202，另一个 409；DB 仅 1 Job | 仅一成功 |
| API 重启（新 app/repository/service 同 DB） | 授权持久 consumed → 409 | 拒绝 |
| Worker 重启（新 MobileWorker 实例同 DB） | 授权持久 consumed → 409 | 拒绝 |
| 删除 Job / 修改 Job ID | consumed 引用 Job 缺失/不匹配 → 503 FAIL CLOSED；无新 Job | 拒绝 |
| 重置/删除幂等键 | 授权仍 consumed → 409/503；不恢复可用 | 拒绝 |
| 授权行缺失 / 授权表缺失 | 503 `authorization_gate_unavailable` | FAIL CLOSED |
| 授权表结构损坏（缺列） | 503 `authorization_gate_unavailable` | FAIL CLOSED |
| consumed 指向缺失 Job / available 但已有 Job / policy/state 非法 | 503 `authorization_gate_unavailable` | FAIL CLOSED |
| 同 Key 重放但授权行缺失 | 503 `authorization_gate_unavailable` | FAIL CLOSED |

所有拒绝路径均不创建 Job、不修改预算账本；门禁不提供重置/恢复接口。

### 1.5 预算账本保持

- `mobile_budget` 仍为 CNY 单行、`limit_micros=5_000_000`（CNY 5.00）、`pricing_version='cn-2026-12'`；`mobile_budget_calls` 不变。
- 一次性门禁不修改、不清理、不重置账本；`Settings` 校验仍禁止 `mobile_budget_cny > 5.00`（`test_mobile_one_job_gate.py::test_gate_disabled_preserves_existing_behavior_and_budget` 断言 `ValidationError`；既有 `test_mobile_budget.py` 全通过）。
- 预算预留/结算/unknown 冻结与付费安全单次调用逻辑未改动。

## 2. 修改文件清单

Backend 仓库（`fix/ai-int-g4b-one-job-hard-gate` @ `4418bed`）：

| 文件 | 变更 |
|---|---|
| `src/pocket48_summarizer/migrations/044_mobile_g4b_one_job_gate.sql` | 新增：单行持久化 G4-B 授权表 + 初始 `available` 记录 + CHECK 约束 |
| `src/pocket48_summarizer/config.py` | 新增 `mobile_single_job_gate_enabled: bool = False`（含注释） |
| `src/pocket48_summarizer/mobile/repository.py` | 新增 gate 常量/加载/重放校验/原子消费函数；`create(..., one_job_gate_enabled=False)` 集成幂等重放校验与事务内消费 |
| `src/pocket48_summarizer/mobile/api.py` | `POST /analysis-jobs` 传入 `service.settings.mobile_single_job_gate_enabled` |
| `deploy/README.md` | 新增 §11 一次性授权硬门禁设计/运维/启用条件 |
| `deploy/mobile-integration.env.example` | 新增 `MOBILE_SINGLE_JOB_GATE_ENABLED=true` 及说明 |
| `docs/phase-11.2/README.md` | 更新迁移 044/门禁开关说明 |
| `tests/test_mobile_one_job_gate.py` | 新增 15 个门禁/Mock/临时 SQLite 测试 |
| `tests/test_db.py` | 迁移期望列表加入 `044_mobile_g4b_one_job_gate.sql` |
| `tests/test_mobile_worker_cli.py` | 迁移计数断言 43 → 44 |
| `tests/test_mobile_preflight_wal.py` | 构造 042 旧库辅助跳过 043 及以上迁移（含 044） |
| `tests/test_mobile_integration_profile.py` | 断言隔离 profile `MOBILE_SINGLE_JOB_GATE_ENABLED=true`；`preflight` subprocess 显式 `check=False` |

Android 仓库：本分支仅新增报告/证据文档，未修改 Android 生产代码。

## 3. 测试矩阵与结果

新增 `tests/test_mobile_one_job_gate.py`：**15 passed**（6.88s），使用临时 SQLite + Fake Store/Adapter（无真实 OSS/DashScope/LLM 网络调用）：

| 场景 | 测试用例 | 预期 | 结果 |
|---|---|---|---|
| 首次创建 Job | `test_first_job_allowed_and_same_key_replay_returns_original` | 202；授权 consumed 且 job_id 绑定；账本 5 CNY 未变 | PASS |
| 相同 Key 重放 | 同上 | 返回原 job_id；Job 数=1；授权记录不变 | PASS |
| 不同 Key 创建第二 Job | `test_different_key_and_new_upload_cannot_create_second_job` | 409 `one_job_limit_reached`；Job 数=1；被拒请求幂等/绑定回滚 | PASS |
| 新上传创建第二 Job | 同上 | 仍 409；新上传保持 verified 未绑定 | PASS |
| 第一个 Job 完成后再创建 | `test_terminal_job_states_do_not_restore_grant[completed]` | Job completed；新上传+新键 409 | PASS |
| 第一个 Job 失败后再创建 | `...[failed]` | Job failed（`analysis_invalid`）；新键 409 | PASS |
| 第一个 Job unknown 后再创建 | `...[unknown]` | Job failed/partial_failed（`remote_outcome_unknown`）；新键 409 | PASS |
| 第一个 Job 取消后再创建 | `...[cancelled]` | Job cancelled；新键 409 | PASS |
| 并发创建两个 Job | `test_concurrent_create_only_one_succeeds` | 状态恰为 [202,409]；Job 数=1，授权绑定胜者 | PASS |
| API 重启后再次创建 | `test_api_restart_keeps_grant_consumed` | 新 app/repo/service 同 DB → 409；Job 数=1 | PASS |
| Worker 重启后再次创建 | `test_worker_restart_keeps_grant_consumed` | 新 MobileWorker start/stop → 409；授权 consumed | PASS |
| 授权记录缺失 FAIL CLOSED | `test_missing_authorization_row_or_table_fails_closed` | 删行/删表 → 503 `authorization_gate_unavailable`；Job 数=0 | PASS |
| 授权表损坏 FAIL CLOSED | `test_malformed_authorization_table_fails_closed` | 缺列表结构 → 503；Job 数=0 | PASS |
| 重放时授权缺失 FAIL CLOSED | `test_replay_fails_closed_when_authorization_missing` | 同 Key 重放 → 503；原 Job 保留 | PASS |
| 状态不一致 FAIL CLOSED | `test_inconsistent_authorization_state_fails_closed` | consumed 指向缺失 Job → 503；available 但已有 Job → 503 | PASS |
| 改 Job ID/重置幂等键 | `test_changing_job_id_or_resetting_keys_cannot_restore_grant` | 删除 actions + 修改 job id 后新键/旧键均 503；无新 Job；授权仍 consumed 引用旧 ID | PASS |
| 门禁关闭保持现有行为 | `test_gate_disabled_preserves_existing_behavior_and_budget` | 可创建 2 个 Job；授权仍 available；账本 5 CNY；`>5.01` 配置仍 ValidationError | PASS |

## 4. 测试与质量结果（真实命令/退出码）

| 命令/任务 | 结果 |
|---|---|
| `.venv/bin/python -m pytest -q tests/test_mobile_one_job_gate.py` | **15 passed**（6.88s，exit 0） |
| `.venv/bin/python -m pytest -q tests/test_mobile_one_job_gate.py tests/test_paid_call_safety.py tests/test_mobile_budget.py tests/test_highlight_recovery.py` | **80 passed**（22.92s，exit 0） |
| `.venv/bin/python -m pytest -q`（commit `4418bed`，工作区干净） | **737 passed, 0 failed, 0 skipped, 2 warnings**（93.53s，exit 0）；日志 `evidence/G4B-ONEJOB/pytest-final.log` |
| 迁移/Profile/Preflight 相关 | `test_db.py`、`test_mobile_worker_cli.py`、`test_mobile_preflight_wal.py`、`test_mobile_integration_profile.py` 全部通过（含在完整 pytest） |
| `uvx ruff check <changed files>` | **All checks passed!**（exit 0） |
| `uvx ruff format --check tests/test_mobile_one_job_gate.py` | 1 file already formatted（exit 0） |
| `.venv/bin/python -m compileall -q src` | exit 0 |
| `bash -n scripts/mobile-preflight.sh` | exit 0 |
| GitHub Actions PR #3 CI | run `50338642017` **success**（737 passed, 2 warnings in 181.87s） |

完整日志与 Diff：`evidence/G4B-ONEJOB/pytest-final.log`、`targeted-regression.log`、`quality.log`、`onejob.diff`。

## 5. Git Diff 摘要

提交 `4418bed91e64d4a870c42f5dad10391e3c876b99`（`feat(mobile): durable G4-B one-job authorization hard gate (migration 044)`）：

```text
12 files changed, 716 insertions(+), 5 deletions(-)
 create mode 100644 src/pocket48_summarizer/migrations/044_mobile_g4b_one_job_gate.sql
 create mode 100644 tests/test_mobile_one_job_gate.py
```

- 源码：`config.py` +4、`mobile/api.py` +8/-?、`mobile/repository.py` +115 行级门禁逻辑；迁移 044；文档 19 行；新增测试 542 行；既有测试更新 6 行。
- 完整 Diff：`evidence/G4B-ONEJOB/onejob.diff`（881 行）。
- 未修改 Android 生产代码/导出链路/Registry；未修改生产配置；未修改 CNY 5.00 预算或历史账本。
- **生产数据库事件**：如 §0 所述，测试导入 `app.py` 模块级 `app = create_app()` 意外将 Migration 044 应用到本地生产 Web DB（仅增量 schema + 1 行 available 授权，业务/预算行未变；已停止进一步写入并保留证据）。根因与前后快照见 `evidence/G4B-ONEJOB/production-db-side-effect.txt`。

## 6. G4-B 费用安全回归报告

- **一次性任务硬门禁**：G4-B FINAL GATE 记录的技术缺口“无全局单 job 硬限制、换幂等键+新上传可创建第二任务”在 `MOBILE_SINGLE_JOB_GATE_ENABLED=true` 的全新隔离库中被关闭：全局单行授权记录持久化、原子消费、不允许通过新键/新上传/Job 终端状态/重启/删除 Job/修改 Job ID/重置幂等键恢复。
- **预算账本不变**：仍为 CNY 5.00（5,000,000 micros）单行账本；不修改/清理/重置；`mobile_budget_cny > 5` 仍校验失败；`test_mobile_budget.py`、`test_paid_call_safety.py`、`test_highlight_recovery.py` 全部通过（定向回归 80 passed 中含 65 项既有付费安全/预算/恢复测试）。
- **单次付费请求安全无回退**：`test_paid_call_safety.py` 33 passed；高光/总结每 call key 最多一次供应商请求；429/5xx/超时/JSON/schema/语义/截断/usage 缺失/Worker 重启/Lease 过期/App 恢复/手动恢复不重投。
- **Web 与其他移动端功能**：门禁默认关闭，`test_mobile.py`、完整 737 passed 证明原有 Web/Mobile 行为无回归；隔离 profile 显式开启门禁并被测试断言。
- **零付费约束**：所有新增测试使用临时 SQLite + Mock Store/Adapter，无真实 OSS/DashScope/LLM 凭据或请求；未创建真实任务、未上传、未部署/合并/发布；生产 DB 仅因 `app.py:195` 模块导入副作用被增量应用 Migration 044（详见 §0 Incident；无业务/预算数据变更、无费用产生）。
- **与 G4-B FINAL GATE 关系**：本 PR 仅解决“一次性任务保护”缺口；G4-B FINAL GATE 中 **E OSS 权限 FAIL / NOT VERIFIED**（主账号 AccessKey 最小权限未满足、Put/Delete 未无破坏验证）仍为独立剩余阻塞项，需所有者/审核方明确处理；G4-B 真实分析仍未启动、未宣称真机/生产 VERIFIED。
- **启用条件**：真实 G4-B 执行前必须使用包含 Migration 044 的全新隔离数据库（初始授权 `available` 且 `mobile_jobs=0`），并在隔离 `.env` 显式设置 `MOBILE_SINGLE_JOB_GATE_ENABLED=true`；`deploy/README.md` §11 已说明。

## 7. CI 结果

GitHub Actions PR #3（`fix/ai-int-g4b-one-job-hard-gate`）run `50338642017` **success**：

- URL：<https://github.com/billjyc/pocket48-summarizer/actions/runs/50338642017>
- head SHA：`4418bed91e64d4a870c42f5dad10391e3c876b99`
- 事件：`pull_request`；job `Test and validate` 全部步骤通过；pytest **737 passed, 2 warnings in 181.87s (0:03:01)**（Python 3.12.16）
- 摘要归档：`evidence/G4B-ONEJOB/ci.txt`

## 8. 证据清单（`docs/management/ai-int/evidence/G4B-ONEJOB/`）

- `pytest-final.log`：完整 737 passed 日志（含 commit `4418bed`、branch、干净状态、起止时间、exit 0）
- `targeted-regression.log`：费用安全定向回归 80 passed + 门禁 15 passed
- `quality.log`：Ruff/format/compileall/bash 检查输出与退出码
- `onejob.diff`：Backend 提交 `4418bed` 完整 Diff
- `ci.txt`：PR #3 CI 运行结果（CI 完成后归档）
- `production-db-side-effect.txt`：生产 Web DB 被模块导入副作用应用 Migration 044 的事件记录、前后哈希/时间线/根因与状态

## 9. 停止声明

本阶段仅零付费实现与测试；未调用真实 ASR/LLM、未创建真实任务、未上传 OSS、未修改生产配置、未修改 CNY 5.00 预算、未重置历史预算、未修改 Android 生产代码、未部署/合并/发布。生产 Web DB 因既有 `app.py:195` 模块导入副作用被增量应用 Migration 044（详见 §0 Incident 与证据文件），发现后未再写入。PR #3 等待 ChatGPT 独立审核与所有者确认。
