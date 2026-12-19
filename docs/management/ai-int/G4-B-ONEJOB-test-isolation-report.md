# AI-INT G4-B-ONEJOB-TEST-ISOLATION：测试环境变量继承隔离与生产数据库零副作用修复报告

日期：2026-12-19（CST）
Backend 仓库：`billjyc/pocket48-summarizer`
分支：`fix/ai-int-g4b-one-job-hard-gate`
本轮修复提交：`d4f298cd14a55359237e182df77649c1a185ce6d`（父提交 `80fad0e`；ONEJOB 实现 `4418bed`；main 基线 `48a7264`）
Backend PR：<https://github.com/billjyc/pocket48-summarizer/pull/3>
Android 文档 PR：#63（本分支 `docs/ai-int-g4b-onejob-test-isolation` 更新）
证据目录：`docs/management/ai-int/evidence/G4B-ONEJOB-ISOLATION/`

## 0. 结论

**PASS（已修复 ChatGPT 审核指出的 P1 环境变量继承缺陷，并实施 P2 惰性 App 缓存，所有测试与 CI 重新通过）**

- **P1-01**：`tests/conftest.py` 在任何业务模块导入之前显式覆盖进程环境变量 `DATA_DIR`、`DATABASE_NAME`、`MAINTENANCE_DIR`，并同时写入隔离 env 文件；不再仅依赖 dotenv 文件。
- **P1-02**：已逐项审计 `Settings` 实际路径配置及派生属性；额外清除/隔离 `FFMPEG_PATH`、`FFPROBE_PATH`、`POCKET48_PROTECTED_DB`；`POCKET48_TEST_EVIDENCE_DIR` 若指向仓库内则 FAIL CLOSED；保护 DB 路径固定为仓库 `data/pocket48.sqlite3`，不受环境变量重定向。
- **P1-03**：新增恶意环境变量继承子进程测试（继承 `DATA_DIR=/tmp/hostile-production-data`、`DATABASE_NAME=production.sqlite3`、`MAINTENANCE_DIR=/tmp/hostile-production-maintenance`），验证所有最终路径均位于独立隔离根、hostile 路径未创建、生产 DB 指纹不变。
- **P1-04**：恶意环境变量子进程测试通过 Python audit hook 记录首个 `pocket48_summarizer` 模块导入时的环境变量，证明隔离初始化早于业务模块导入；同时验证加载 `tests/conftest.py` 前后顺序。
- **P2**：`app.py` 的 `__getattr__("app")` 缓存 `_cached_app`；首次访问创建、后续访问返回同一 FastAPI 实例；未访问时模块导入不初始化 DB；`uvicorn pocket48_summarizer.app:app` 与生产 CLI 入口兼容。
- **验证结果**：隔离回归 **6 passed**；任务指定定向回归 **86 passed**；完整 pytest **743 passed, 0 failed, 0 skipped, 2 warnings**（91.56s）；Ruff / format / compileall / bash -n / git diff --check 全部通过；CI run `50430621595` **success**（743 passed in 94.85s）。
- **生产 DB 零副作用**：测试前后路径/SHA-256/大小/mtime_ns/WAL/SHM/仓库 `data/` 目录树完全一致；历史 Migration 044 增量按任务要求未清理/未回滚；无新增真实 AI 费用。
- **ONEJOB 未改动**：Migration 044、`mobile_g4b_authorization`、原子消费、幂等/拒绝/fail closed、预算 CNY 5.00 均保持原样；15 项 ONEJOB 测试全部通过。

## 1. 根因与审核问题回顾

- 最初根因：`app.py` 模块级 `app = create_app()` 在 pytest 导入模块时按仓库 cwd 加载 `.env` 并初始化 `data/pocket48.sqlite3`，把新 Migration 044 应用到生产库（历史事件：`240e43d9...` → `6c612aec...`，仅增量表/迁移行）。
- 上一轮修复（`80fad0e`）引入惰性 `__getattr__("app")` 与隔离 env 文件，但仅把 `DATA_DIR`/`DATABASE_NAME` 写入临时 dotenv，未覆盖进程环境变量；Pydantic Settings 优先级为 init kwargs > 进程环境变量 > dotenv，因此若开发机/IDE/Shell/CI 预先导出 `DATA_DIR`/`DATABASE_NAME`/`MAINTENANCE_DIR` 等变量，隔离会失效。
- 本轮（`d4f298c`）按 P1 要求修复继承风险，并按 P2 缓存惰性 ASGI App。

## 2. 修改文件清单与变更说明（提交 `d4f298c`，4 文件 +202/-20）

| 文件 | 变更说明 |
|---|---|
| `tests/conftest.py` | 在导入任何 `pocket48_summarizer` 模块之前：创建 `/tmp/p48-pytest-isolated-*`；显式设置进程环境变量 `DATA_DIR=<iso>/data`、`DATABASE_NAME=pytest-isolated.sqlite3`、`MAINTENANCE_DIR=<iso>/run`，同时写入隔离 `pytest.env` 并设置 `POCKET48_ENV_FILE` / `POCKET48_TEST_ISOLATION=1`；清除继承的 `FFMPEG_PATH`、`FFPROBE_PATH`、`POCKET48_PROTECTED_DB`；校验 `POCKET48_TEST_EVIDENCE_DIR` 不得位于仓库内（否则 FAIL CLOSED）；受保护 DB 路径固定为仓库 `data/pocket48.sqlite3`（忽略任何环境覆盖）；保留会话前后指纹快照/FAIL CLOSED 保护与证据写入 |
| `src/pocket48_summarizer/config.py` | `Settings.__init__` 在仅测试隔离标志 `POCKET48_TEST_ISOLATION=1` 且调用方显式传入 `data_dir`、未显式传入 `maintenance_dir` 时，将 `maintenance_dir` 复位为 `None`，使既有 `Settings(data_dir=tmp_path)` 测试的维护路径仍派生在其 `tmp_path` 下，不被全局隔离 `MAINTENANCE_DIR` 重定向；生产无该标志时行为完全不变 |
| `src/pocket48_summarizer/app.py` | 在上一轮移除模块级 `app = create_app()`、改用 `__getattr__("app")` 基础上，增加 `_cached_app` 缓存：首次属性访问调用 `create_app()`，后续返回同一实例；导入仍不初始化 DB/不读 `.env`；`uvicorn pocket48_summarizer.app:app` 与生产 CLI 兼容 |
| `tests/test_test_isolation.py` | 新增/强化隔离回归测试（6 个）：环境变量与 env 文件隔离；显式 `Settings(data_dir=tmp_path)` 在隔离环境下的维护路径语义；导入 App 审计 hook（不读仓库 `.env`、不触碰 `data/`）与惰性 ASGI 缓存同实例；恶意继承环境变量子进程测试；显式临时 `create_app` + Migration 044 + 初始 available 授权；生产 DB 指纹一致 |

未修改：Migration 044、ONEJOB 授权逻辑（`mobile/repository.py` 等）、预算账本、OSS/ASR/LLM 配置、Android 生产代码、生产 `.env`、生产数据库。

## 3. 路径型环境变量审计（P1-02）

检查 `src/pocket48_summarizer/config.py` 实际定义与路径派生逻辑：

| 路径配置/派生 | 来源/受环境变量影响 | 测试隔离处理 |
|---|---|---|
| `DATA_DIR` → `settings.data_dir` | 字段，可被 `DATA_DIR` 覆盖；`database_path`、`temp_dir`、`preview_dir`、`room_voice_path`、`pocket48_voice_credentials_path`、`annual_report_secret_path`、`pocket48_pa_signing_seed_path`、`room_voice_login_pending_path` 均从中派生 | 进程环境显式改为 `<iso>/data`；隔离 env 文件同步写入 |
| `DATABASE_NAME` → `settings.database_name` | 字段，可被 `DATABASE_NAME` 覆盖；`database_path = data_dir / database_name` | 进程环境显式改为 `pytest-isolated.sqlite3`；隔离 env 文件同步写入 |
| `MAINTENANCE_DIR` → `settings.maintenance_dir` | 字段，可被 `MAINTENANCE_DIR` 覆盖；以下均按 `(maintenance_dir or data_dir)` 派生：`clip_maintenance_path`、`worker_maintenance_path`、`clip_operation_lock_path`、`worker_operation_lock_path`、`worker_ready_path`、`mobile_worker_ready_path`、`mobile_worker_lock_path`、`room_voice_monitor_status_path`、`room_voice_monitor_ready_path` | 进程环境显式改为 `<iso>/run`；隔离 env 文件同步写入；显式 `data_dir` 测试由测试隔离规则保持各自 `tmp_path` 派生 |
| `FFMPEG_PATH` / `FFPROBE_PATH` | `llm` 以外的可执行文件路径字段，可被同名环境变量覆盖 | conftest 启动时从环境清除；测试需要时显式传入 `sys.executable` |
| `WORKER_MAINTENANCE_PATH` / `MOBILE_WORKER_LOCK_PATH` | 经检查 Settings 中**不存在**这两个独立字段/环境变量；它们是 `worker_maintenance_path`、`mobile_worker_lock_path` 派生属性，完全由 `MAINTENANCE_DIR`/`DATA_DIR` 决定 | 随 `MAINTENANCE_DIR` 隔离覆盖，并新增测试断言其落在隔离根 |
| `POCKET48_ENV_FILE` | 测试隔离钩子，决定 `Settings.model_config["env_file"]` | conftest 在导入 config 前覆盖为隔离 env 文件；生产未设置时为 `.env` |
| `POCKET48_PROTECTED_DB` | 上一轮 conftest 可覆盖保护目标 | 本轮移除覆盖能力并从环境清除；保护路径固定为 `REPO_ROOT/data/pocket48.sqlite3`，防止 hostile 重定向 guard |
| `POCKET48_TEST_EVIDENCE_DIR` | conftest 证据输出路径 | 启动时校验绝对路径且不得位于仓库内，否则 FAIL CLOSED；子进程测试会移除继承值 |
| 其他非路径环境变量（密钥、URL、模型等） | 不参与本地文件路径解析；本轮未改变生产默认配置 | 测试中显式 Settings/Mock 使用，未改生产契约 |

## 4. 恶意环境变量继承测试（P1-03/P1-04，子进程）

测试：`tests/test_test_isolation.py::test_hostile_inherited_env_is_overridden_before_business_imports`

- 子进程启动环境注入：
  - `DATA_DIR=/tmp/hostile-production-data`
  - `DATABASE_NAME=production.sqlite3`
  - `MAINTENANCE_DIR=/tmp/hostile-production-maintenance`
- 子进程加载 `tests/conftest.py` 隔离初始化逻辑（业务模块尚未导入），随后导入 `Settings`/`Database`，构建默认 `Settings()`、调用 `prepare_directories()` 与 `Database.initialize()`；Python audit hook 记录每个 `pocket48_summarizer*` 模块 import 事件及当时环境变量。
- 实际断言全部通过：
  - `DATA_DIR` 被覆盖为独立临时根 `/tmp/p48-pytest-isolated-*/data`（解析为 `/private/.../p48-pytest-isolated-*` 本地真实路径）；
  - `DATABASE_NAME` 被覆盖为 `pytest-isolated.sqlite3`；
  - `MAINTENANCE_DIR` 被覆盖为独立临时根 `/run`；
  - 最终 `data_dir`、`database_path`、`maintenance_dir`、`worker_maintenance_path`、`mobile_worker_lock_path`、`clip_operation_lock_path`、`room_voice_monitor_ready_path` 全部位于同一隔离根内，且不含 hostile 路径；
  - 临时 DB 实际创建且迁移数 44（包含 Migration 044）；
  - audit hook 捕获的非空 timeline 中，每个业务模块 import 时环境变量已为隔离值 → 证明隔离初始化早于业务模块导入（P1-04）；
  - `/tmp/hostile-production-data`、`/tmp/hostile-production-maintenance`、`/tmp/hostile-production-data/production.sqlite3` 均未被创建；
  - 生产 DB 指纹与测试前一致。

## 5. 隔离回归测试与 App 惰性缓存（P2）

`tests/test_test_isolation.py` **6 passed**（1.80s）：

1. `test_pytest_environment_isolated_before_business_imports`：验证 `POCKET48_ENV_FILE`、env 文件内容、进程 env 值、`Settings()` 默认路径、`worker_maintenance_path`/`mobile_worker_lock_path` 全在隔离根。
2. `test_explicit_data_dir_keeps_tmp_semantics_under_isolated_env`：全局 `MAINTENANCE_DIR` 为隔离 run 时，显式 `Settings(_env_file=None, data_dir=tmp_path)` 的 `maintenance_dir=None`，所有派生维护/锁/DB 路径仍在 `tmp_path` 下（不改变现有显式 data_dir 测试语义）。
3. `test_import_app_never_reads_repo_env_or_touches_production_db`：子进程 audit hook 证明导入 `pocket48_summarizer.app` 不打开仓库 `.env`/`data/`；首次访问 `mod.app` 得到 FastAPI；`mod.app is mod.app is getattr(mod,"app")` 为 **True**（P2 缓存同实例）；生产指纹不变。
4. `test_hostile_inherited_env_is_overridden_before_business_imports`：见 §4。
5. `test_create_app_uses_explicit_temp_dir_and_migration_044`：显式临时 Settings 创建 App，DB 在 `tmp_path` 内、含 Migration 044、`mobile_g4b_authorization` 仅 1 行 available，生产指纹不变。
6. `test_production_db_fingerprint_unchanged`：测试内直接比较保护路径与基线指纹。

P2 兼容性：`app.py` 仍在模块导入时不初始化；`__getattr__("app")` 首次访问调用 `create_app()` 并缓存 `_cached_app`；`uvicorn pocket48_summarizer.app:app` 仍可通过属性解析（测试确认返回 FastAPI 且多次访问同一实例）；生产 `pocket48-summarizer` CLI 显式 `create_app(settings)` 路径未变。

## 6. ONEJOB 与费用安全回归

- `tests/test_mobile_one_job_gate.py`：**15 passed**（与既有 65 项预算/付费安全/恢复测试合计定向回归 **86 passed**，含本轮隔离 6 tests，23.20s）。
- 保持：Migration 044、`mobile_g4b_authorization` 单行状态机 `available→consumed`、`BEGIN IMMEDIATE` 原子消费、同 Key 重放、不同 Key/新上传/终态/API-Worker 重启拒绝、删除 Job/改 ID/重置幂等键不能恢复、缺失/损坏/不一致 FAIL CLOSED、`MOBILE_SINGLE_JOB_GATE_ENABLED` 默认 false/隔离 profile true。
- 预算保持 CNY 5.00（5,000,000 micros），未重置或提高；本轮未改动预算模块与 `mobile/repository.py` 授权逻辑。
- 零付费：未调用真实 ASR/LLM、未上传 OSS、未创建真实任务、未发起真实供应商请求；无新增费用（CNY 0.00）。

## 7. 测试结果

| 命令/任务 | 结果 |
|---|---|
| `.venv/bin/python -m pytest -q tests/test_test_isolation.py` | **6 passed**（1.80s，exit 0）；`isolation-regression.log` |
| `.venv/bin/python -m pytest -q tests/test_test_isolation.py tests/test_mobile_one_job_gate.py tests/test_paid_call_safety.py tests/test_mobile_budget.py tests/test_highlight_recovery.py` | **86 passed**（23.20s，exit 0）；`targeted-regression.log` |
| 完整 `pytest -q`（commit `d4f298c`，工作区干净） | **743 passed, 0 failed, 0 skipped, 2 warnings**（91.56s，exit 0）；`pytest-final.log` |
| `uvx ruff check`（4 个修改文件） | All checks passed!（exit 0） |
| `uvx ruff format --check tests/conftest.py tests/test_test_isolation.py` | 2 files already formatted（exit 0） |
| `.venv/bin/python -m compileall -q src` | exit 0 |
| `bash -n scripts/mobile-preflight.sh` | exit 0 |
| `git diff --check` | exit 0 |
| GitHub Actions PR #3 CI | run `50430621595` **success**（head `d4f298c`，`Test and validate` 全步骤通过，**743 passed, 2 warnings in 94.85s**）；`ci.txt` |

## 8. 生产数据库零副作用证据（测试前后）

测试前后由 conftest 自动记录并比较（`production-db-before.txt` / `production-db-after.txt` / `database-integrity-check.txt` / `shell-fingerprint.txt`）：

- 受保护路径：`/Users/jiayicong/PycharmProjects/pocket48-summarizer/data/pocket48.sqlite3`（确定性路径确认，忽略环境覆盖）
- SHA-256：`6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d` → **一致**
- 文件大小：`3424256` bytes → **一致**
- mtime_ns：`1797610917695981347` → **一致**（Shell 秒级 mtime `1797610917` 亦一致）
- WAL 文件：`exists=false` → **一致**
- SHM 文件：`exists=false` → **一致**
- 仓库 `data/` 目录树：所有条目路径/目录标记/size/mtime_ns 及 SQLite/WAL/SHM 文件哈希前后完全一致
- `database-integrity-check.txt`：`"unchanged": true`、`"protected_db_path_confirmed": true`
- 历史生产库既有 Migration 044 增量（表与 1 行 available）按任务要求**未清理/未回滚/未修改**；本轮测试期间未产生任何新增写入或副作用。

## 9. 代码质量与 Git 交付

- **分支**：`fix/ai-int-g4b-one-job-hard-gate`
- **Commit SHA**：`d4f298cd14a55359237e182df77649c1a185ce6d`
- **Git Diff**：4 files changed, 202 insertions(+), 20 deletions(-)；完整 Diff 见 `git-diff.txt`（337 行）
- **工作区**：Backend 干净（`git status --porcelain` 为空）
- **CI**：<https://github.com/billjyc/pocket48-summarizer/actions/runs/50430621595>（success，743 passed in 94.85s）
- **PR**：<https://github.com/billjyc/pocket48-summarizer/pull/3>（OPEN，未合并）

## 10. 未解决风险与后续事项

1. **历史生产库 Migration 044 增量**：仍存在 `mobile_g4b_authorization` 表 1 行 `available` 与迁移记录；`MOBILE_SINGLE_JOB_GATE_ENABLED` 默认 false，Web 正常；清理/回滚留待所有者决定，本轮遵守禁止事项未触碰。
2. **测试隔离生效前提**：pytest 需通过 `tests/conftest.py` 启动；若外部工具在 pytest conftest 之前直接调用 `create_app()`（而非仅导入模块），且未设置隔离 env，仍可能按默认 `.env` 初始化——但 `app.py` 模块导入本身已无副作用；建议后续统一以 pytest/隔离包装入口运行测试。
3. **测试专用钩子**：`POCKET48_TEST_ISOLATION=1` 仅在 conftest 中设置；生产环境未设置时 `Settings.__init__` 的显式 data_dir 复位逻辑不生效（生产行为不变）。若未来有其他调用方设置该 env，会改变显式 data_dir+环境 maintenance 的优先关系，需知悉。
4. **guard 行为**：若测试期间真实生产服务自行写入数据库，guard 将报告 FAIL CLOSED；本次会话期间无生产服务写入，指纹一致。保护路径固定为仓库 `data/pocket48.sqlite3`；若仓库结构变更需同步更新。
5. **费用与真实调用**：仍为零真实调用、零新增费用；G4-B 真实分析未启动。

## 11. 证据清单（`docs/management/ai-int/evidence/G4B-ONEJOB-ISOLATION/`）

- `pytest-final.log`：完整 743 passed（commit `d4f298c`，起止时间，exit 0）
- `isolation-regression.log`：隔离回归 6 passed
- `targeted-regression.log`：定向回归 86 passed
- `quality.log`：Ruff / format / compileall / bash -n / git diff check
- `production-db-before.txt` / `production-db-after.txt`：生产 DB 与 `data/` 目录指纹
- `database-integrity-check.txt`：前后一致（unchanged=true，protected_db_path_confirmed=true）
- `shell-fingerprint.txt`：Shell 哈希/大小/mtime 前后核对
- `git-diff.txt`：提交 `d4f298c` 完整 Diff
- `ci.txt`：CI run `50430621595` 成功摘要

## 12. 停止声明

本轮仅修复测试隔离/惰性缓存并更新报告证据；未修改 ONEJOB 授权逻辑、Migration 044、预算、生产 `.env`/数据库、OSS/ASR/LLM 配置或 Android 生产代码；未合并 PR、未部署、未发布、未启动真实分析。等待 ChatGPT 重新独立审核。
