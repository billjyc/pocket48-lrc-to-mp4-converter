# AI-INT G4-C-R-VERIFY：合并后零付费复验报告

日期：2026-12-19（CST）
关联：`billjyc/pocket48-summarizer` PR #2（已合入 main）、`billjyc/pocket48-lrc-to-mp4-converter` PR #59（已合入 main）、Issue #56
证据目录：`docs/management/ai-int/evidence/G4CR/verify/`

## 12. 结论（摘要）

**总体结论：PASS WITH NOTES（带说明通过）**

- G4CR-V01 数据库与 Migration 043 安全：**PASS**（独立运行时 11/11 检查通过；旧 042 阻断、缺 043 阻断、缺表阻断、账本不一致阻断、calling/unknown 阻断、不自动迁移、不修改主库、WAL 读取、锁定/损坏/不可读 fail closed）。
- G4CR-V02 MobileWorker 生命周期：**PASS**（独立运行时 8/8 检查通过；专用入口、单实例、ready、SIGTERM/SIGINT、启动失败、重启 unknown 冻结、API 不启动 Worker、同配置同库）。
- G4CR-V03 HTTPS 代理安全：**PASS**（独立运行时 7/7 检查通过，另有 1 项 uvicorn 隐式代理配置断言；可信代理 HTTPS、直接 HTTP 阻断、伪造头无效、重复头忽略、非法 Host 阻断、默认不信任任何代理、Cookie Secure、uvicorn 隐式信任关闭）。
- G4CR-V04 付费请求安全：**PASS**（Mock 测试 `test_paid_call_safety.py` 33 passed；任一 call key 最多一次供应商请求）。
- G4CR-V05 供应商计费边界：**VERIFIED WITH NOTES / 10-token 容差 NOT VERIFIED**（官方文档核定模型上限、`max_completion_tokens` 语义与思考 Token 计费；未检索到“最多超 10 token”官方原文；安全门禁未降低）。
- 全部零付费测试通过；**G4-B 仍 BLOCKED / NOT VERIFIED**，未执行真实 ASR/LLM、未上传、未操作 OSS、未创建真实任务、新增费用 ¥0；未宣称真机或生产 VERIFIED。
- 新发现 1 个非阻塞可观测性缺陷（启动失败日志隐藏具体配置原因）和 1 项 043 精确匹配加固建议（非阻塞）；无阻塞缺陷，未修改任何已通过功能代码。

## 1. 实际 Git 基线

| 项 | 值 |
|---|---|
| Backend 远端/本地 main | `48a7264bfd7cdd5d396eafb8ddec5c043ff4840b` |
| Backend 合并父提交 | `6321e42844afde631bab2b0d712d01a305aa8fd3`（main 基线）、`8617532b8455889609b6fd82e45a5e3c172bfa4f`（PR #2 审核头） |
| 合并树核对 | `git diff --stat 8617532 48a7264` 为空 → 合并树与审核通过的 `8617532` 完全一致 |
| Backend 工作区 | tracked/untracked 均干净（`git status --porcelain` 空） |
| Android main | `b445c4007af0aca940c8b26f26cd63e2d8f2b82e`（PR #59 已合并） |
| Android 工作区 | tracked 干净；存在既存未跟踪目录 `data/`（G4-C 阶段误启动遗留，本阶段未触碰/未提交） |
| 本报告分支 | `docs/ai-int-g4c-r-verify`（基于 Android main `b445c40`） |
| 合并后 main CI | run `50331703392` **success**（`push` main，`48a7264`，2m26s，722 passed in 93.85s，Python 3.12.16）<https://github.com/billjyc/pocket48-summarizer/actions/runs/50331703392> |
| PR #2 CI（合并前） | run `50330939619` success（`8617532`，722 passed）；本次复验另核对合并后 main CI |

基线记录见 `evidence/G4CR/verify/git-baseline.txt`、`main-ci.txt`。

## 2. 修改范围确认

- 合并内容仅来自 PR #2 三个提交：`965af67`（G4CR-01/02/03 整改+测试+文档）、`3be0a1e`（PR CI workflow）、`8617532`（G4-C-R-BUGFIX-01 Preflight 强制 043）。
- 与审核头 `8617532` 树完全一致：无额外合并冲突修改、无夹带改动；无 `applicationId`/导出/Registry/Android 生产代码变更。
- 本复验阶段**未修改任何 Backend 生产代码**；仅新增报告/证据与更新进度文档。
- 残余跟踪：`deploy/app.env.example`、`deploy/mobile-integration.env.example`、`deploy/README.md` §8–10、`docs/phase-11.2/README.md` 为已合并文档变更，本阶段未触碰生产 `.env`。

## 3. 数据库隔离证据

- 所有复验使用全新临时目录 `/tmp/p48-g4cr-verify-run2/` 与独立临时 SQLite 数据库（无复用生产库/旧 G4 库）。
- 生产 Web 数据库 `/Users/jiayicong/PycharmProjects/pocket48-summarizer/data/pocket48.sqlite3`：
  - SHA-256 前：`240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c`
  - SHA-256 后：`240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c`
  - mtime 保持 `Dec 18 21:07:18 2026`；复验脚本仅做只读哈希/stat，未打开/连接/迁移生产库。
- 复验用 SQLite 均位于临时目录；未连接真实 OSS Bucket（Worker 使用 `https://oss.invalid` 占位端点 + 占位凭据，且无上传/任务行，不触发网络调用；测试 Fake Store/Adapter 无网络）；未上传 `12min.mp4`；未调用真实 DashScope/LLM（无真实凭据，Mock HTTP/Fake）。
- 复验结束后无残留测试进程、18775/18776/18777 无监听。

## 4. Migration 043 测试结果（G4CR-V01）

自动化测试：`tests/test_mobile_preflight_wal.py` **16 passed**；`tests/test_mobile_integration_profile.py` **29 passed**（其中 `-k preflight` 23 passed, 6 deselected）；合计 45 passed（9.55s）。

独立运行时复验（27 项全部通过，结果见 `runtime-verification-results.json`）：

| 检查 | 实际结果 | 判定 |
|---|---|---|
| 全新 043 数据库正常通过 | exit 0；输出 `mobile_budget_calls_calling_or_unknown=0`；`schema_migrations=43` 且含 `043_mobile_budget.sql`；主库 SHA-256 前后一致 | PASS |
| 仅 Migration 042 旧库阻断 | exit 3；stderr `migration 043_mobile_budget.sql has not been applied`；`--first-deploy` 仍 exit 3 | PASS |
| Preflight 不自动迁移 | 042 库复验后 `schema_migrations` 仍 42 行、无 `mobile_budget*` 表 | PASS |
| 缺少 043 但预算表存在 | exit 3；stderr 含 `043` | PASS |
| 043 标记但预算表缺失 | exit 3；stderr `budget ledger tables are missing after migration 043` | PASS |
| 043 存在但账本不一致 | exit 3；stderr `budget ledger is inconsistent with calls` | PASS |
| `calling` 预算调用 | exit 2；`mobile_budget_calls_calling_or_unknown=1` | PASS |
| `unknown` 预算调用 | exit 2；`mobile_budget_calls_calling_or_unknown=1` | PASS |
| WAL 已提交数据读取 | writer 未 checkpoint WAL 中插入 active job，Preflight exit 2 且 `mobile_jobs_active=1`；WAL 文件字节前后一致 | PASS |
| WAL Preflight 不修改数据库 | 主库字节不变、WAL 字节不变；不删 WAL/不强制 checkpoint（实现使用 `mode=ro` + `query_only` + `BEGIN` 快照） | PASS |
| 数据库锁定 | 独占锁下 exit 3（2.15s，`NOT SAFE: database unreadable or corrupt`） | PASS |
| 数据库损坏 | 非 SQLite 文件 exit 3 | PASS |
| 数据库不可读 | chmod 000 exit 3（`NOT SAFE: database path is not a readable file`） | PASS |

其他退出码语义未改变：0 安全 / 2 活动或未决或 guard fail_closed / 3 不可读/损坏/错库/缺 043/账本不一致 / 64 用法 / 69 缺少 Python。

补充防御性检查（§五）：当前 043 识别逻辑见 `scripts/mobile_preflight.py` 第 121–125 行：

```python
if not any(
    version == "043" or version.startswith("043_") for version in versions
):
    unsafe("migration 043_mobile_budget.sql has not been applied")
```

评估：仓库实际仅存在 `043_mobile_budget.sql`，`schema_migrations.version` 由迁移器写入精确文件名；若人为写入伪 `043_*` 记录，后续仍强制 `mobile_budget`/`mobile_budget_calls` 表存在与账本一致性检查，因此未发现可实际利用的误放行路径。建议后续作为纵深防御收紧为精确匹配 `043_mobile_budget.sql`；本阶段按“不扩大范围”仅记录建议、不修改代码。

## 5. Worker 生命周期测试（G4CR-V02）

自动化：`tests/test_mobile_worker_cli.py` 6 passed + `tests/test_worker.py` 8 passed = **14 passed**（4.44s）。

独立运行时（临时目录 `/tmp/p48-g4cr-verify-run2/v02-*`，通过 `worker_cli.main_mobile` 入口函数，即 `pyproject.toml` 注册的 `pocket48-mobile-worker = pocket48_summarizer.worker_cli:main_mobile` 目标；外部无真实服务）；`runtime-verification-results.json` 中 V02 共 **8** 条记录，与下表 8 行一一对应：

| 检查（对应运行时证据记录） | 实际结果 | 判定 |
|---|---|---|
| 专用入口与 ready（`V02_worker_ready_and_db`） | 启动成功后写 `run/mobile-worker-ready`（内容为 release cwd）并持有 `mobile-worker-instance.lock`，进程存活 | PASS |
| 初始化迁移与账本（`V02_worker_migration_and_ledger`） | 临时 DB `schema_migrations=43`、`mobile_budget` 1 行（CNY / 5,000,000 / 0 / 0 / 0 / ok） | PASS |
| 第二个 Worker 实例（`V02_second_instance_rejected`） | 立即 exit 1，输出 `Another MobileWorker instance is already running`；第一个进程与 ready 不变 | PASS |
| SIGTERM（`V02_sigterm_cleanup`） | exit 0，ready 标记移除 | PASS |
| 重启冻结 calling（`V02_restart_freezes_calling_to_unknown`） | 预置 calling 预算调用后重启：状态 `unknown`、`actual_micros=NULL`、账本 `(reserved,unknown,spent)=(0,100,0)`、调用行仍 1 条（无新付费请求） | PASS |
| SIGINT（`V02_sigint_cleanup`） | exit 0，ready 标记移除 | PASS |
| 启动失败（`V02_startup_failure_no_ready`） | `MOBILE_OSS_VERIFIED=false`：exit 1，无 ready 标记（fail closed） | PASS |
| API 不启动 MobileWorker 且同配置同数据库（`V02_api_no_mobile_worker_same_db`） | 同一 `.env` 构造 API（`enable_worker=True` 且注入 mock store/adapter）：lifespan 期间 `worker.tasks=0`、未持锁、无 `mobile-worker-ready`/`worker-ready`；API `database_path` == Worker repository DB path == 临时 DB 绝对路径；同一预算账本 | PASS |

说明：启动失败日志出现 `ConfigurationError: configuration_error`，具体 `MOBILE_OSS_VERIFIED` 原因未显示（见 §10 VERIFY-F01，非阻塞）。

## 6. HTTPS 安全测试（G4CR-V03）

自动化：`tests/test_proxy_https.py` **15 passed**（1 warning，1.43s）。

独立运行时（真实 uvicorn API 进程，端口 18775/18776/18777，临时 env/DB）：

| 检查 | 实际结果 | 判定 |
|---|---|---|
| 可信代理 HTTPS 正常 | `TRUSTED_PROXY_IPS=127.0.0.1` + `X-Forwarded-Proto: https` 访问 `/api/mobile/v1/capabilities` → **401 `authentication_required`**（通过 HTTPS 强制门禁，进入鉴权） | PASS |
| 直接 HTTP 阻断 | 无转发头 → **403 `https_required`** | PASS |
| 重复 Forwarded Header | 两个 `X-Forwarded-Proto: https` 请求头 → **403 `https_required`**（忽略/拒绝，fail closed） | PASS |
| 非法 Host | `Host: evil.example` → **400** | PASS |
| Cookie Secure | Web `/login` 303；`p48_session` 与 `p48_csrf` 均带 `Secure` | PASS |
| 非可信客户端伪造 | 配置 `TRUSTED_PROXY_IPS=10.99.99.99`，本机直连伪造 `X-Forwarded-Proto: https` → **403 `https_required`** | PASS |
| 默认不信任任何代理 | `TRUSTED_PROXY_IPS=`（默认空）伪造 `X-Forwarded-Proto: https` → **403 `https_required`**；同时证明 uvicorn 隐式 loopback 代理信任已关闭 | PASS |
| Uvicorn 隐式 Proxy Header（补充：单元测试断言，不计入运行时 7 项） | `cli.py` 传 `proxy_headers=False`；默认空实例行为验证有效 | PASS |

## 7. 付费请求唯一性证据（G4CR-V04）

执行：`pytest -q tests/test_paid_call_safety.py tests/test_mobile_budget.py tests/test_highlight_recovery.py` → **65 passed**（15.81s）；其中 `tests/test_paid_call_safety.py` **33 passed**。

Mock HTTP 统计（`httpx.AsyncBaseTransport`/`MockTransport`，零真实凭据）覆盖：

- HTTP 429、JSON 错误、Schema 错误、语义校验失败（summary/highlight）、输出截断：每个移动付费 call key 最多 1 次供应商请求，终态失败；HTTP 200 有 usage 按实结算，否则冻结。
- HTTP 5xx、网络超时、transport 错误、usage 缺失/非法：`unknown` 冻结，不重试、不释放。
- Worker 重启 / Lease 过期 / App 恢复 / 手动 retry：复用原 call key，不新增供应商请求；重复 retry 不绕过原 call key；ASR 已有 `remote_id` 仅继续查询同一任务。
- 并行高光部分失败：已启动并行槽请求排空并缓存成功结果，不重新 dispatch；失败后新任务不启动。
- 预算账本：每次调用先预留；`reserved/unknown/spent` 与 `calling/unknown/settled` 求和一致；未知不自动释放；超限/守卫异常 fail closed。

## 8. 供应商计费边界状态（G4CR-V05）

复核日期：2026-12-19（CST），公开官方文档只读核对（未调用供应商）：

- `qwen3.7-plus` 官方模型页（更新时间 2026-12-08 20:45:52，本次重新抓取值未变化）：
  - 最大输出长度 `131072`（思考模式下仍 `131072`）、最大思维链长度 `262144`、上下文 `1000000`、最大输入 `991808` / 思考模式 `983616`；
  - 华北2（北京）`输入<=256k`：输入 2 元/百万 token、输出 8 元/百万 token。
- 官方深度思考文档：思考内容按输出 Token 计费；输出思考过程时所有输出 Token（思考 + 回复）均按思考模式输出价格计费；`usage.completion_tokens` 包含 `reasoning_tokens`（官方示例 `completion_tokens=360, reasoning_tokens=286`）。
- 官方 API 参考：`max_completion_tokens` 限制模型输出最大长度，包含思维链和回答；超过时提前停止并返回 `finish_reason=length`；非 GLM 模型默认值与最大值均为模型最大输出长度（即 131072）。
- 应用配置 `MOBILE_LLM_MAX_BILLABLE_OUTPUT_TOKENS=65536` 仅为应用 ceiling，**不是**供应商硬上限；移动实际请求 `max_completion_tokens=2048`（summary）/`1536`（highlight），预算按 `请求上限+10` 保守预留。
- **10-token 容差**：未检索到“实际输出最多超出设置值 10 token”的官方原文，继续标记 **NOT VERIFIED**；`+10` 预留为防御性保守值（若供应商实际超出 10 token，账本 `actual > reserved` 会触发 `fail_closed`）。
- 结论：**VERIFIED WITH NOTES**；未降低任何安全门禁，G4-B 仍保持 BLOCKED / NOT VERIFIED。

## 9. 测试与 CI 结果

| 命令/任务 | 结果 |
|---|---|
| `pytest tests/test_mobile_preflight_wal.py tests/test_mobile_integration_profile.py` | **45 passed**（9.55s，exit 0） |
| `pytest tests/test_mobile_integration_profile.py -k preflight` | 23 passed, 6 deselected（3.90s，exit 0） |
| `pytest tests/test_mobile_worker_cli.py tests/test_worker.py` | **14 passed**（4.44s，exit 0） |
| `pytest tests/test_proxy_https.py` | **15 passed**, 1 warning（1.43s，exit 0） |
| `pytest tests/test_paid_call_safety.py tests/test_mobile_budget.py tests/test_highlight_recovery.py` | **65 passed**（15.81s，exit 0） |
| 完整 `pytest -q`（commit `48a7264`） | **722 passed, 0 failed, 0 skipped, 2 warnings**（87.28s，exit 0）；日志 `evidence/G4CR/verify/backend-pytest.log` |
| `uvx ruff check <G4-C-R 变更文件>` | **All checks passed**（exit 0）；`quality-checks.log` |
| 全仓库 `ruff check src tests scripts/mobile_preflight.py` | 仍存在 **70** 条历史基线告警（未在本次合并范围内引入/处理，非阻塞；CI 未启用全量 ruff） |
| `python -m compileall -q src` | exit 0 |
| `bash -n`（部署脚本 + `scripts/mobile-preflight.sh`） | exit 0 |
| `node --check`（app.js/i18n.js/report.js） | exit 0 |
| 独立运行时复验脚本（V01–V03 + 生产库不变） | **27/27 PASS**（`runtime-verification.log`、`runtime-verification-results.json`、`verify-runtime-script.py`） |
| GitHub Actions 合并后 main CI | run `50331703392` **success**（722 passed in 93.85s）；`main-ci.txt` |

## 10. 新发现的问题

1. **VERIFY-F01（非阻塞，可观测性缺陷）**：Worker 启动失败时 `worker_cli._execute` 记录
   `Worker startup failed: ConfigurationError: configuration_error`，原因是日志优先取 `exc.code` 而隐藏了 `ConfigurationError.message`（例如缺少 `MOBILE_OSS_VERIFIED` 的具体提示）。安全契约仍满足：进程 exit 1、无 ready 标记、fail closed；但运维定位信息弱化。建议后续修复为优先记录 `str(exc)`（保留 `StageFailure.code` 兜底），本阶段按复验-only 不修改已通过功能。
2. **V-Note-1（非阻塞，纵深防御建议）**：Preflight 当前接受 `043` 或 `043_*` 版本记录；实际仅存在 `043_mobile_budget.sql` 且后续仍强制预算表存在与一致性检查，未发现实际误放行风险。建议后续收紧为精确匹配 `043_mobile_budget.sql`。
3. **Ruff 全仓历史基线**：70 条历史告警非本次合并引入；本次 G4-C-R 变更文件为 0 告警。建议后续单独立项处理，不影响本轮门禁。
4. **供应商 10-token 容差**：仍 NOT VERIFIED（见 §8），不阻塞本轮零付费复验，但 G4-B 真实放行仍须 ChatGPT/所有者接受该风险与保守预留方案。
5. **Android 未跟踪 `data/`**：为 G4-C 联调误启动遗留的既存未跟踪目录，本阶段未修改/未提交；未影响测试与构建。

未发现阻塞缺陷；按完成标准继续提交验收报告，不停止流程。

## 11. 实际费用证明

- 真实 ASR 调用：**0**；真实 LLM/总结/高光调用：**0**；真实 OSS 操作：**0**；上传媒体：**0**；创建真实任务：**0**。
- 所有外部交互仅使用 Mock HTTP / Fake Store / 占位无效 endpoint（`oss.invalid`、无真实凭据）；无真实供应商凭据、无真实网络请求发送至供应商。
- 新增费用：**CNY 0.00**。
- 生产 Web 数据库未连接/未修改（前后 SHA-256 一致、mtime 不变）；未修改生产 `.env`；未部署/重启生产服务。
- 未执行 Git 合并或发布；Android 生产代码、导出链路及 Registry 未修改。

## 12. PASS / PASS WITH NOTES / FAIL 结论

**PASS WITH NOTES。**

- 通过项：G4CR-V01、V02、V03、V04、完整测试、Ruff（变更范围）、compileall、CI。
- Notes：VERIFY-F01 非阻塞日志可观测性缺陷；043 精确匹配加固建议；全仓 Ruff 历史基线；供应商 10-token 容差继续 NOT VERIFIED；Android 既存未跟踪 `data/`；本报告仅证明零付费自动化与临时运行环境行为，**不代表真机或生产 VERIFIED**。
- **G4-B 仍 BLOCKED / NOT VERIFIED**；**G4-C 真实缓存重排未启动**。

### 进入 G4-B 的前置条件清单（仅供参考，不自动启动）

1. ChatGPT 审核本复验报告、证据与文档 PR；所有者确认。
2. 生产/隔离环境迁移前置：在目标环境 `.env` 显式配置 `TRUSTED_PROXY_IPS=<可信反代源 IP>` 与 `WORKER_MODE=all`（或 `web`/`mobile` 按部署）；本阶段未修改任何生产配置。
3. 新建隔离目录/数据库/端口；执行 `bash scripts/mobile-preflight.sh <new-db>` 确认 exit 0、migration 043、预算账本初始 spent/reserved/unknown=0。
4. 从同一 main Commit 启动 API 与独立 Worker（`pocket48-worker` 或 `pocket48-mobile-worker`）；确认同一配置/数据库、单 Worker、API 不启动 MobileWorker、ready 仅在启动后出现。
5. 重新核验设备、APK 构建属性/哈希、样本 SHA-256 与 owner 授权（最多 1 job、累计新增 ≤CNY 5.00、未知不重试）。
6. 确认供应商计费边界处理（最大输出 131072、`max_completion_tokens` 含思维链+回答、思考 Token 按输出计费、10-token 容差 NOT VERIFIED 的保守预留）被审核接受；未接受前继续保持阻断。
7. G4-C 真实缓存重排/真实业务验收需 G4-B 真实结果缓存与所有者单独授权，不得随 G4-B 自动启动。
