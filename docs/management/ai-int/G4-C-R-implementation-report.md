# AI-INT G4-C-R 后端运行安全与可靠性整改报告

日期：2026-12-18（CST）
关联：`billjyc/pocket48-summarizer` PR #2、`billjyc/pocket48-lrc-to-mp4-converter#56`、`G4-C-implementation-report.md`
证据目录：`docs/management/ai-int/evidence/G4CR/`

## 0. 结论

| 项目 | 结论 |
|---|---|
| G4CR-01 正式 MobileWorker 启动入口 | **PASS** |
| G4CR-02 HTTPS 反向代理信任边界 | **PASS** |
| G4CR-03 SQLite WAL Preflight | **PASS**（含 G4-C-R-BUGFIX-01 强制 Migration 043） |
| G4-B 单次付费请求安全复验 | **PASS**（Mock/Fake 33 用例；真实调用 0） |
| 现有 Web 回归 | **PASS**（全量 715 passed） |
| Backend 全量测试 | **PASS**（BUGFIX-01 后 722 passed / 0 failed / 0 skipped / 2 warnings） |
| Ruff（本次修改/新增文件） | **PASS**（All checks passed） |
| CI | **PASS**（GitHub Actions run 50328737085，success，715 passed） |
| 文档与 Issue | 本报告 + `G4-progress.md` + `G4-report.md` + Backend `deploy/README.md` §8–10 + Issue #56 更新 |
| 供应商计费上界 | **VERIFIED WITH NOTES**（官方文档核定上限/计费口径；10-token 容差原文未找到，保留保守预留） |
| G4-B 真实分析 | **仍 BLOCKED / NOT VERIFIED（不得宣称解锁）** |
| G4-C 真实缓存重排 | **未启动、未获准；本阶段不启动** |

本阶段仅执行零付费源码整改、Mock 测试、运行安全验证与文档维护：未调用真实 ASR/LLM、未上传媒体、未操作 OSS、未修改生产数据库/配置、未部署、未合并 main、未执行 G4-B 真实分析或 G4-C 真实重排。

## 1. 基线与交付版本

- 实施前重新获取远端 `origin/main`：Backend `6321e42844afde631bab2b0d712d01a305aa8fd3`；Android main `509c1eca9bc4d604ba01fe97f7b2101ee2c4a640`。
- Backend 功能分支：`fix/ai-int-g4c-r-runtime-safety`
  - `965af673617f7f0ff8d70202510d1a5794bc67cc` — 运行安全整改与测试/文档
  - `3be0a1e0b39b6a1ac8fdbdf71322800ff66efb01` — PR CI 工作流
  - `8617532b8455889609b6fd82e45a5e3c172bfa4f` — G4-C-R-BUGFIX-01 Preflight 强制 Migration 043
- Backend PR：<https://github.com/billjyc/pocket48-summarizer/pull/2>（OPEN / MERGEABLE，未合并）
- Android 仓库仅更新文档/证据分支 `docs/ai-int-g4c-r-remediation`；未修改 Android 生产代码。
- 后端固定提交未被改写；本阶段从 main 新建分支开发。

## 2. 修改前问题

### G4CR-01（Worker 启动与生命周期）
1. `worker_cli.py` 固定调用 `build_services` → 强制创建并启动旧 Web `DurableWorker`，要求完整 Web 处理配置；隔离移动 profile 中无法启动移动 Worker。
2. `app.py` 在 `mobile_api_enabled and enable_worker` 时也会启动 `MobileService.worker`，与独立 Worker 同开会形成两个 MobileWorker 实例。
3. `MobileWorker` 没有实例级互斥锁、没有 `wait()` 意外退出检测；Web Worker ready 标记清理可能误删其他实例的标记；移动独立启动缺少明确 ready/失败/信号约定。

### G4CR-02（HTTPS 反向代理信任）
1. `uvicorn.run()` 未显式配置代理头，依赖 uvicorn 默认 `proxy_headers=True` 与隐式 `127.0.0.1` 信任；G4-C 已观察到直连明文 loopback 伪造 `X-Forwarded-Proto: https` 会被视为 HTTPS。
2. 没有显式可信代理白名单；`TRUSTED_HOSTS` 允许配置 `*`；Cookie Secure 行为缺少自动化测试。

### G4CR-03（SQLite WAL Preflight）
1. `mobile-preflight.sh` 使用 `sqlite3 -readonly` 逐条查询：G4-C 实测在干净关闭的 WAL 库（无 `-shm/-wal`）上误报 `database unreadable or corrupt`（exit 3，非损坏）；多查询分别建连接无统一快照。
2. 未检查 `mobile_budget_calls` 的 `calling/unknown` 与账本求和一致性、guard 状态。
3. `Database.initialize()` 使用 `with self.connect()` 未显式关闭连接，初始化后 WAL 仍含未 checkpoint 的 schema；`connect()` 在设置 `busy_timeout` 之前执行 `PRAGMA journal_mode=WAL`，存在并发锁竞争窗口。

## 3. 修改方案

### G4CR-01 正式移动 Worker 入口
- `config.py`：新增 `WORKER_MODE=all|web|mobile`（默认 `all`，保留旧 Web 能力）；新增 `mobile_worker_ready_path`、`mobile_worker_lock_path`。
- `mobile/api.py`：新增 `create_mobile_service(settings, db)` 统一 API/Worker 的 MobileService 构造（同配置、同 DB、同预算账本）。
- `app.py`：API lifespan 永不启动 `MobileWorker`；仍保留旧 Web `DurableWorker`（`ENABLE_WORKER=true` 时）与 Web 路由。
- `mobile/worker.py`：`start()` 获取维护目录排他 `flock` 单实例锁，启动前 `budget.recover_after_restart` 冻结遗留 `calling`；新增 `wait()` 检测后台任务意外退出；`stop()` 释放锁/任务；启动异常释放锁。
- `worker_cli.py`：
  - `pocket48-worker` 按 `WORKER_MODE` 选择模式；`pocket48-mobile-worker` 强制 mobile-only。
  - mobile 模式不构造旧 Web 服务，校验 `MOBILE_API_ENABLED=true`、`MOBILE_OSS_VERIFIED=true` 及有效 OSS/分析配置；失败记录错误并非零退出。
  - ready 标记 `mobile-worker-ready` 仅在锁和 `worker.start()` 成功后原子写入，仅清理本进程写入的标记；SIGINT/SIGTERM 正常释放后退出 0；意外退出清理后退出 1。
- `pyproject.toml`：注册 `pocket48-mobile-worker`。
- `deploy/mobile-integration.env.example` 设置 `WORKER_MODE=mobile`；`deploy/app.env.example` 明确 `WORKER_MODE=all` 与 `TRUSTED_PROXY_IPS=127.0.0.1`；`deploy/README.md` §8 补充部署/运行/ready/信号/重启语义。

### G4CR-02 HTTPS 反向代理信任边界
- `config.py`：新增 `TRUSTED_PROXY_IPS`（IP/CIDR 逗号列表；校验非法值与 `/0`；默认空=不信任任何转发头；拒绝 `TRUSTED_HOSTS=*`）。
- `proxy.py`（新增 `TrustedProxyMiddleware`）：
  - 仅当连接对端地址命中 `TRUSTED_PROXY_IPS` 才处理转发头；
  - 仅接受**单个** `X-Forwarded-Proto: http|https`；重复头、逗号多值、其他值一律忽略（fail closed 保持传输层 scheme）；
  - 仅接受**单个** `X-Forwarded-For` 的最右有效 IP 作为 `request.client`（移动登录限流）；非法/重复忽略；不信任标准 `Forwarded`。
- `app.py` 注册中间件；`cli.py` 以 `proxy_headers=False` 启动 uvicorn，关闭隐式默认信任。
- `deploy/app.env.example` / `deploy/mobile-integration.env.example` 增加显式 `TRUSTED_PROXY_IPS=127.0.0.1`；`deploy/README.md` §9 记录可信代理配置、Host/Cookie/Bind 规则、生产迁移前置与残余风险。
- 测试覆盖：可信代理 HTTPS、非可信来源伪造、明文直连、缺失转发头、重复/多值头、错误 Host、`TRUSTED_PROXY_IPS` 校验、`TRUSTED_HOSTS=*`、Cookie Secure 与本地回环例外、API 非回环绑定保护、CLI `proxy_headers=False`。

### G4CR-03 SQLite WAL Preflight
- `scripts/mobile-preflight.sh` 改为定位 Python 并 `exec` 同目录 `scripts/mobile_preflight.py`（保留退出码 0/2/3/64/69）。
- `scripts/mobile_preflight.py`（新增）：
  - `SQLite URI mode=ro` + `PRAGMA query_only=ON` + `busy_timeout=2000` + 显式 `BEGIN` 单一读快照；
  - 读取已提交 WAL 帧（含主库未 checkpoint 数据）；不删除 WAL、不强制 checkpoint；未提交事务不可见；锁定/损坏/不可读任何 `sqlite3.Error` 均 exit 3；
  - 保留原活动任务/租约/stage/node/highlight 检查；新增 `mobile_budget_calls` 的 `calling/unknown`、账本行/表完整性、`CNY`/限额/非负校验、`calling.reserved=reserved_micros`、`unknown.reserved=unknown_micros`、`settled.actual=spent_micros` 一致性、`guard_state`（非 ok → exit 2）；
  - 新增实例 schema 校验（`schema_migrations` 非空 + `users` 表）；错误路径/外来库 exit 3；`--first-deploy` 不隐藏已有活动工作。
- `db.py`：`Database.initialize()` 使用 `closing(...)` + `with connection` 显式关闭迁移连接；`connect()` 先设 `busy_timeout` 再设 `foreign_keys`/`journal_mode`。
- `deploy/README.md` §10 补充 WAL 一致性、并发快照、退出码与运维说明；`docs/phase-11.2/README.md` 修正内嵌 Worker 过时描述。

### 付费安全复验补充
- `tests/test_paid_call_safety.py`：
  - 新增 summary/highlight **语义校验失败**参数场景（每条仍仅 1 次供应商请求、终态失败、usage 可结算）；
  - 新增 `test_manual_retry_and_worker_recovery_reuse_original_call_keys`：验证手动 retry（多个新幂等键）与 Worker 重建均不改变 `asr:{job}:transcribing:1` / `summary:{job}:v1:l0:n0:c1` 调用键且不新增供应商请求；
  - 既有 429/JSON/schema/截断/timeout/5xx/usage 缺失/重启/Lease 过期/App 恢复用例全部保留通过。

## 4. 关键源码证据

- `src/pocket48_summarizer/app.py`：lifespan 中已移除 `services.start_mobile()`；仅 `services.close()` 收尾；`TrustedProxyMiddleware` + `TrustedHostMiddleware` 注册。
- `src/pocket48_summarizer/worker_cli.py`：`run_worker(settings, mode)`；`_run_mobile_worker` 校验配置、单实例启动、ready 原子写/匹配清理、异常非零退出；`_run_legacy_worker` 保留 `worker-ready` 且仅清理本进程写入的标记。
- `src/pocket48_summarizer/mobile/worker.py`：`_acquire_instance_lock`/`_release_instance_lock`、`wait()` 意外退出检测、`start()` 失败释放锁。
- `src/pocket48_summarizer/proxy.py`：`_peer_trusted` + 单头/单值解析；重复/多值直接保持原 scheme。
- `src/pocket48_summarizer/config.py`：`parse_trusted_proxy_networks`、`trusted_proxy_networks`、`worker_mode`、`trusted_host_list` 禁止 `*`。
- `src/pocket48_summarizer/db.py`：`busy_timeout` 顺序、`closing` 显式关闭迁移连接。
- `scripts/mobile_preflight.py`：`mode=ro` URI、`BEGIN` 快照、预算账本一致性 SQL、fail-closed 错误处理。

## 5. 测试命令及结果

| 命令 | 结果 |
|---|---|
| `.venv/bin/python -m pytest -q` | **715 passed, 0 failed, 0 skipped, 2 warnings（89.24s，exit 0）**；带元数据日志见 `evidence/G4CR/G4-C-R-backend-pytest.log` |
| `.venv/bin/python -m pytest -q tests/test_proxy_https.py` | 15 passed, 1 warning |
| `.venv/bin/python -m pytest -q tests/test_mobile_worker_cli.py` | 6 passed |
| `.venv/bin/python -m pytest -q tests/test_mobile_preflight_wal.py` | 9 passed |
| `.venv/bin/python -m pytest -q tests/test_paid_call_safety.py` | 33 passed |
| `.venv/bin/python -m pytest -q tests/test_mobile_integration_profile.py` | 29 passed |
| `.venv/bin/python -m pytest -q tests/test_mobile_preflight_wal.py`（BUGFIX-01 后） | **16 passed** |
| `.venv/bin/python -m pytest -q`（BUGFIX-01 后，commit `8617532`） | **722 passed, 0 failed, 0 skipped, 2 warnings（86.50s，exit 0）**；日志 `evidence/G4CR/G4-C-R-BUGFIX-01-pytest.log` |
| `.venv/bin/python -m pytest -q tests/test_cli_entry.py` | 2 passed |
| `.venv/bin/python -m pytest -q tests/test_worker.py` | 8 passed |
| `uvx ruff check <本次修改/新增 14 个文件>` | **All checks passed**（exit 0）；日志 `evidence/G4CR/G4-C-R-ruff.log` |
| `uvx ruff format`（5 个新增文件） | 已格式化；新增文件 ruff check 通过 |
| `python -m compileall -q src` | 通过 |
| `node --check`（app.js/i18n.js/report.js） | 通过 |
| `bash -n`（5 个部署脚本 + `scripts/mobile-preflight.sh`） | 通过 |
| 部署文件存在性检查 | 通过 |
| `bash scripts/mobile-preflight.sh /tmp/p48-g4b-final-gate/data/mobile-g4b-final-gate.sqlite3` | **exit 0**；输出含 `mobile_budget_calls_calling_or_unknown=0`；主库 SHA-256 保持 `eec3d855...ffb05d`（`evidence/G4CR/G4-C-R-preflight-g4c-db.log`） |
| GitHub Actions CI | **success**：run `50328737085`（715 passed）；BUGFIX-01 提交 `8617532` 的 CI run `50330939619` **success**（722 passed，2m25s，Python 3.12.16）；含 deploy validate 等价检查（verify-color-emoji/compileall/node/bash/部署文件）；见 `evidence/G4CR/G4-C-R-ci.txt`、`evidence/G4CR/G4-C-R-BUGFIX-01-ci.txt` |

说明：仓库原有 Ruff 全量基线存在历史告警（与本轮无关），本轮仅保证本次修改/新增文件 0 告警；CI 工作流执行测试、格式基础检查与部署验证，不引入全量历史 lint 阻断。

## 6. Git Diff 摘要

```text
 .github/workflows/ci.yml                 |  60 +++++
 deploy/README.md                         |  48 ++++
 deploy/app.env.example                   |   5 +
 deploy/mobile-integration.env.example    |   9 +-
 docs/phase-11.2/README.md                |   2 +-
 pyproject.toml                           |   1 +
 scripts/mobile-preflight.sh              |  99 ++------
 scripts/mobile_preflight.py              | 245 +++++++++++++++++++
 src/pocket48_summarizer/app.py           |  20 +-
 src/pocket48_summarizer/cli.py           |   3 +
 src/pocket48_summarizer/config.py        |  79 ++++++-
 src/pocket48_summarizer/db.py            |  27 ++-
 src/pocket48_summarizer/mobile/api.py    |   5 +
 src/pocket48_summarizer/mobile/worker.py |  77 +++++-
 src/pocket48_summarizer/proxy.py         |  73 ++++++
 src/pocket48_summarizer/services.py      |  16 +-
 src/pocket48_summarizer/worker_cli.py    | 154 ++++++++++--
 tests/test_mobile_preflight_wal.py       | 258 ++++++++++++++++++++
 tests/test_mobile_worker_cli.py          | 323 +++++++++++++++++++++++++
 tests/test_paid_call_safety.py           | 119 ++++++++--
 tests/test_proxy_https.py                | 393 +++++++++++++++++++++++++++++++
 21 files changed, 1852 insertions(+), 164 deletions(-)
```

完整 Diff：`docs/management/ai-int/evidence/G4CR/G4-C-R-backend.diff`（2,533 行）。

## 7. 付费安全复验结论

- 所有移动付费逻辑调用键仍满足“每键最多一次供应商请求”：
  - 429/JSON/schema/语义/截断 → 终态失败（已知 200+usage 按实结算，否则冻结），不会重新 dispatch；
  - timeout/transport/5xx/usage 缺失 → `unknown` 冻结，不释放、不重试；
  - Worker 重启/Lease 过期/App 恢复/手动 retry → 复用原 call key，不绕过、不新增请求；
  - ASR 已有 `remote_id` 仅轮询同一任务；未取得 `remote_id` 的 unknown 永不重提；
  - 非移动 Web 的 `clients/llm.py`/DashScope 原有重试逻辑未修改，全套回归通过。
- 供应商计费核验（详见 `evidence/G4CR/vendor-billing-evidence.md`）：
  - 官方模型页（更新 2026-12-08）：`qwen3.7-plus` 最大输出长度 **131072**（思考/非思考均 131072）、最大思维链长度 262144、上下文 1,000,000；北京 `输入<=256k` 输出价 8 元/百万 token、输入 2 元/百万 token；
  - 官方深度思考页（更新 2026-12-17）：思考内容按输出 Token 计费；输出思考过程时全部输出（思考+回复）按思考模式输出价计费；`usage.completion_tokens` 包含 `reasoning_tokens`；
  - 官方 API 参考（更新 2026-12-17）：`max_completion_tokens` 限制“思维链 + 回答”总长度，超出即提前停止并返回 `finish_reason=length`；其他模型默认值与最大值均为模型最大输出长度（即 qwen3.7-plus 最大 131072）。
  - 应用配置 `MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS=65536` 仅为应用 ceiling，**不是**供应商硬上限；实际请求使用 `max_completion_tokens=2048/1536`，预算按 `请求上限+10` 预留。
  - 当前官方公开页面未检索到“实际输出最多超设值 10 token”的原文；该细节标记 **NOT VERIFIED**，`+10` 保留为防御性保守预留。若供应商实际超出 10 token，需重评；预算 `actual > reserved` 仍触发 `fail_closed`。

## 8. 未解决问题

1. **10-token 容差官方原文未取得**：作为防御性预留保留，标记未证实；不影响当前保守报价方向，但需 ChatGPT 审核确认是否接受该处理。
2. **G4-B 真实分析未执行**，真实供应商行为、质量与最终费用仍未验收；G4-B 保持 BLOCKED / NOT VERIFIED。
3. **生产配置迁移前置**：新代码默认 `TRUSTED_PROXY_IPS=""`（fail closed）；部署前必须在生产 `/etc/pocket48-summarizer/app.env` 显式加 `TRUSTED_PROXY_IPS=127.0.0.1` 与 `WORKER_MODE=all`（或 `web`），否则移动 HTTPS 判定与真实客户端 IP 恢复会被视为未信任。本阶段按要求未修改生产配置。
4. **PR 未合并**：上述修复尚未进入 Backend main；合并后需重新执行 G4-C 隔离联调/真机复验，不能直接沿用旧配置/旧日志。
5. **全仓库 Ruff 历史告警**：本次只清理修改/新增文件；仓库级 lint 基线债务未在本阶段扩大处理。
6. **Preflight 只读打开行为**：SQLite `mode=ro` 在干净关闭 WAL 库且目录可写时可能生成空的 `-shm/-wal` 侧文件（主库字节不变）；已文档化，不删除/不强制 checkpoint。

## 9. 安全风险

- 可信代理模型依赖“代理源 IP 上的本机进程可信”；API 必须保持回环绑定，不得暴露明文端口；若同机存在不可信进程可直连 API 仍可在该 IP 上伪造转发头。建议生产以防火墙/最小权限加固；本修复已消除“任何客户端/非白名单来源”伪造。
- Host 白名单拒绝 `*`，但 `TRUSTED_HOSTS` 仍由配置维护；误配为空会在启动时失败（fail closed）。
- 旧 Web `DurableWorker` 行为保留；`WORKER_MODE=web` 可显式禁用移动 Worker；`all` 下移动 Worker 启动失败会导致整 worker 启动失败（可见，而不是静默降级）。
- G4-B 真实付费调用仍受 ¥5 账本、单次化与未知冻结约束；本轮无真实调用，预算与生产 DB 均未触碰。
- 本地测试证书/测试密钥仅存在于测试与 `/tmp`，未进入仓库。

## 10. G4-B 重新进入条件评估

| 条件 | 状态 | 证据 |
|---|---|---|
| 1. P1 自动付费重试缺陷修复并通过源码审查 | ✅ 已修复并复核；待 ChatGPT 审核 PR #2 / main | PR #1 合并 `19ff52b` → main `6321e42`；本轮新增语义/手动恢复用例 |
| 2. Mock 证明 429/schema/语义/截断/unknown/restart/recovery 无二次付费请求 | ✅ PASS | `tests/test_paid_call_safety.py` 33 passed |
| 3. 供应商计费上界得到权威证据/可验证硬限制 | ⚠️ **VERIFIED WITH NOTES**：官方文档确认 max output 131072、`max_completion_tokens` 含 CoT+回答且超限停止、思考 token 按输出计费、8 元/百万输出；10-token 容差原文未取得，保留 +10 保守预留 | `evidence/G4CR/vendor-billing-evidence.md` |
| 4. API/Worker 版本、隔离 HTTPS 入口和单 Worker 运行方式验证 | ✅ 代码与隔离单测/子进程验证；⚠️ 需 PR #2 合并后在隔离环境重新跑真实 API+HTTPS+Worker 联调 | `tests/test_mobile_worker_cli.py`、`tests/test_proxy_https.py`；G4-C 报告 |
| 5. 新隔离库账本初始状态与 Preflight | ✅ 新 Preflight 通过（含旧 G4-C 隔离库 exit 0）；需合并后新建隔离库复验 | `evidence/G4CR/G4-C-R-preflight-g4c-db.log` |
| 6. 设备、APK 构建属性和样本 hash 再次核验 | ⚠️ 本阶段未触碰设备（零付费、无真机任务）；需 G4-B 放行前重新核验 | 历史 G4-C 证据；本阶段未重跑 |
| 7. 所有者授权仍适用（1 job / ¥5 / 未知不重试） | ✅ 原授权仍有效；任何真实执行仍需 ChatGPT 审核与所有者最终确认 | `G4-report.md` §10.2 |

**判断：G4-B 继续保持 BLOCKED / NOT VERIFIED。** 即使供应商计费文档已核验、CI 已通过，也未执行真实分析、未完成合并后复验与所有者最终放行，不得宣称 G4-B 已解锁。

## 11. G4-C 是否允许启动的判断

- **G4-C 联合联调（零付费）**：此前已完成并 PASS WITH NOTES（PR #57）；本轮整改了当时登记的 3 个后端问题（Worker 入口、loopback 代理头、Preflight WAL），代码已通过测试与 CI，但仍在 PR #2 待审，**未合并 main**。
- **G4-C 真实缓存重排/真实业务验收**：**仍不允许、本阶段未启动**。原因：
  1. G4-B 真实分析仍未验收，真实结果缓存不存在；
  2. 本轮未获准任何真实付费调用/G4-C 真实重排；
  3. PR #2 尚未经 ChatGPT 审核与所有者确认，且合并后需重新做隔离/真机联调复验。
- 建议：待 PR #2 审核合并后，在新隔离环境按更新后的 `deploy/README.md` §8–10 重新运行零付费 G4-C 联合复验（新锁/新 ready/可信代理/新 Preflight），再提交 ChatGPT 与所有者决定是否放行后续真实流程。

## 12. 交付清单

- 本报告：`docs/management/ai-int/G4-C-R-implementation-report.md`
- 更新：`docs/management/ai-int/G4-progress.md`、`docs/management/ai-int/G4-report.md`
- 后端文档：`billjyc/pocket48-summarizer` `deploy/README.md` §8–10、`deploy/app.env.example`、`deploy/mobile-integration.env.example`、`docs/phase-11.2/README.md`
- 证据：`docs/management/ai-int/evidence/G4CR/`（测试元数据日志、Backend Diff、Ruff 日志、Preflight 复验、CI 摘要、供应商计费证据）
- GitHub：Backend PR #2；Issue #56 评论更新（验收证据与阻断状态）。

## 13. 停止声明

本阶段完成后立即停止，不合并 PR、不部署、不发布、不修改生产配置/数据库、不调用真实供应商、不启动 G4-C 真实重排；等待 ChatGPT 独立审核 PR #2、代码 Diff、日志与 CI 结果，以及项目所有者确认。

## 14. G4-C-R-BUGFIX-01：Preflight 强制 Migration 043（2026-12-18）

### 14.1 问题
`scripts/mobile_preflight.py` 在 `mobile_budget` 与 `mobile_budget_calls` 均不存在时跳过预算账本检查，因此仅应用 Migration 042 的旧数据库可能返回 exit 0，违反当前 G4-B 费用安全门禁。

### 14.2 修复方案（commit `8617532b8455889609b6fd82e45a5e3c172bfa4f`）
- 从 `schema_migrations` 读取已应用版本，要求存在 `043` 或 `043_*` 记录（实际 `043_mobile_budget.sql`）；未应用时 `unsafe` 退出 **3（fail closed）**，不执行自动迁移。
- 043 存在后强制 `mobile_budget` 与 `mobile_budget_calls` 表存在；缺任一表 exit 3，不再把缺失预算表推断为预算为零。
- 043 之后的预算账本一致性检查完整保留：账本行缺失但存在调用 → exit 3；`CNY`/正限额/非负计数/`calling.reserved`/`unknown.reserved`/`settled.actual` 求和匹配；`guard_state='ok'` 以外继续 exit 2；`calling/unknown` 调用继续计入 exit 2。
- 其他退出码语义不变：0 安全；2 活动/未决/guard fail_closed；3 数据库缺失/不可读/锁定/损坏/错误实例/缺 043/账本不一致；64 用法；69 缺少 Python。`--first-deploy` 仍仅放行缺失/空/未初始化库，不隐藏已有活动，也不放行已初始化但缺 043 的旧库。
- 同步更新 `deploy/README.md` §10 说明；未修改生产数据库/配置，未调用真实供应商。

### 14.3 新增测试（临时 SQLite，真实迁移 001–042 构造旧库）
`tests/test_mobile_preflight_wal.py` 新增 7 个用例：
1. `test_preflight_blocks_database_with_only_migration_042`：仅 042 旧库（无预算表）→ exit 3，含 `--first-deploy` 仍 exit 3。
2. `test_preflight_blocks_missing_043_without_budget_tables`：缺 043 且预算表不存在 → exit 3。
3. `test_preflight_blocks_missing_043_even_if_budget_tables_exist`：缺 043 但预算表/账本存在 → 仍 exit 3。
4. `test_preflight_blocks_043_rows_without_budget_tables`：043 记录存在但预算表缺失 → exit 3。
5. `test_preflight_with_043_blocks_inconsistent_ledger`：043 存在但账本不一致 → exit 3。
6. `test_preflight_with_043_and_consistent_ledger_is_allowed`：043 存在且账本正常 → exit 0，输出预算调用计数 0。
7. `test_preflight_with_043_runs_existing_active_job_checks`：043 存在时原有活动任务检查仍生效 → exit 2。

### 14.4 验证结果
- 相关测试：`tests/test_mobile_preflight_wal.py` **16 passed**（5.08s）；`tests/test_mobile_integration_profile.py` **29 passed**；合计 45 passed。
- 完整测试（commit `8617532`）：**722 passed, 0 failed, 0 skipped, 2 warnings（86.50s，exit 0）**；日志 `evidence/G4CR/G4-C-R-BUGFIX-01-pytest.log`。
- Ruff：`scripts/mobile_preflight.py`、`tests/test_mobile_preflight_wal.py` **All checks passed**；`ruff format` 已执行；`bash -n scripts/mobile-preflight.sh`、`python -m compileall -q src` 通过。
- Git Diff：`deploy/README.md`、`scripts/mobile_preflight.py`、`tests/test_mobile_preflight_wal.py`（+167/-37）；完整 Diff `evidence/G4CR/G4-C-R-BUGFIX-01.diff`。
- 旧 G4-C 隔离库（已含 043）复验：exit 0，预算调用计数 0（`evidence/G4CR/G4-C-R-BUGFIX-01-preflight-g4c-db.log`）。
- CI：GitHub Actions run <https://github.com/billjyc/pocket48-summarizer/actions/runs/50330939619> **success**（2m25s；722 passed, 2 warnings in 104.72s；Python 3.12.16）；摘要 `evidence/G4CR/G4-C-R-BUGFIX-01-ci.txt`。
- PR #2 分支已推送至 `8617532b8455889609b6fd82e45a5e3c172bfa4f`，未合并、未部署、未调用真实供应商；等待 ChatGPT 重新审核。
