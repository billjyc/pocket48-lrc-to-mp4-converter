# AI-INT G4-B-ONEJOB-TEST-ISOLATION：测试环境隔离与生产数据库零副作用修复报告

日期：2026-12-19（CST）
Backend 仓库：`billjyc/pocket48-summarizer`
分支：`fix/ai-int-g4b-one-job-hard-gate`
修复提交：`80fad0ee4e27880eb43fd729d80fc9d44b1f52dc`（父提交 ONEJOB `4418bed91e64d4a870c42f5dad10391e3c876b99`；main 基线 `48a7264bfd7cdd5d396eafb8ddec5c043ff4840b`）
Backend PR：<https://github.com/billjyc/pocket48-summarizer/pull/3>
证据目录：`docs/management/ai-int/evidence/G4B-ONEJOB-ISOLATION/`

## 0. 结论

- **测试隔离缺陷已修复**：pytest 启动早期（任何业务模块导入前）设置隔离环境变量/隔离 env 文件；不读取仓库 `.env`、不初始化/连接仓库生产 Web 数据库、不写入仓库 `data/`。
- **App 工厂导入副作用已消除**：移除 `app.py` 模块级 `app = create_app()`，改为 PEP 562 模块 `__getattr__("app")` 惰性创建；生产 `pocket48-summarizer` CLI 与 `uvicorn pocket48_summarizer.app:app` 入口保持兼容。
- **生产数据库保护机制已生效**：pytest 会话开始/结束记录受保护 DB 路径、SHA-256、大小、mtime_ns、WAL/SHM 与仓库 `data/` 目录树指纹；无法确认真实路径时 FAIL CLOSED；本次完整测试前后指纹完全一致。
- **ONEJOB 功能未被削弱**：Migration 044、`mobile_g4b_authorization`、`available→consumed`、原子消费、幂等重放、终态/重启/损坏 fail closed、开关默认 false/隔离 profile true、CNY 5.00 预算全部保持；ONEJOB 15 tests 通过。
- **测试门禁全部重新通过**：隔离回归 4 passed；费用安全定向回归 80 passed；完整 pytest **741 passed, 0 failed, 0 skipped, 2 warnings**（93.47s）；Ruff/format/compileall/bash/diff check 通过；CI run `50344654034` **success**（741 passed in 142.78s）。
- **无新增真实 AI 费用、无新增生产数据库副作用**；历史生产库中的 Migration 044 增量影响按任务要求**未清理/未回滚**，本次仅修复隔离并验证修复后测试不再产生任何写入。

## 1. 根因分析

1. `src/pocket48_summarizer/app.py` 末尾存在模块级 `app = create_app()`。
2. 测试文件导入 `pocket48_summarizer.app`（例如 `from pocket48_summarizer.app import create_app`）时，模块顶层立即执行 `create_app()`；`Settings()` 默认读取仓库根 `.env`（`DATA_DIR=./data`、`LOCK`/指纹等生产本地配置），随后 `settings.prepare_directories()` 与 `Database(settings.database_path).initialize()` 对 `data/pocket48.sqlite3` 执行迁移。
3. 在 `4418bed` 新增 Migration 044 后，首次 pytest 导入即把 `044_mobile_g4b_one_job_gate.sql` 应用到本地生产 Web DB（事件记录见 `evidence/G4B-ONEJOB/production-db-side-effect.txt`）：
   - 历史事件前 SHA-256：`240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c`
   - 历史事件后/本次修复前 SHA-256：`6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d`
   - 仅增量新增 `mobile_g4b_authorization` 表 1 行 `available` 与 `schema_migrations` 044 记录；预算/调用/业务行未变更；未产生任何真实供应商调用或费用。
4. 该问题为既有模块导入副作用（此前 Migration 043 等也依赖同一初始化路径）被新迁移暴露；本次在不修改生产库/不删除历史迁移的前提下，从测试启动链路与 App 工厂两处根治。

## 2. 修改文件

Backend（提交 `80fad0e`，+340/-2，4 文件）：

| 文件 | 修改 |
|---|---|
| `src/pocket48_summarizer/app.py` | 删除模块级 `app = create_app()`；新增 `__getattr__("app")` 惰性工厂属性（其余未知属性抛出 `AttributeError`）；导入模块不再读取 `.env`/初始化数据库 |
| `src/pocket48_summarizer/config.py` | `Settings.model_config.env_file` 读取 `POCKET48_ENV_FILE`（默认 `.env`）；生产默认行为不变，测试可将 env_file 指向隔离文件 |
| `tests/conftest.py` | 在导入任何 `pocket48_summarizer` 模块之前：创建独立临时根 `/tmp/p48-pytest-isolated-*`（data/run 子目录）、写入隔离 `pytest.env`（`DATA_DIR=<iso>/data`、`DATABASE_NAME=pytest-isolated.sqlite3`）、设置 `POCKET48_ENV_FILE` 指向隔离 env 文件；新增生产 DB 只读指纹快照、会话结束 FAIL CLOSED 比较与证据写入；新增 `production_db_baseline`/`production_db_snapshot` fixtures；保留原 `settings`/`repository` fixtures |
| `tests/test_test_isolation.py` | 新增 4 个隔离回归测试（环境隔离、导入 App 零副作用/惰性 ASGI、显式临时 Settings create_app + 044/初始授权、生产指纹前后一致） |

未修改：Migration 044 文件、ONEJOB 业务逻辑（repository gate/claim/replay）、预算模块、Android 生产代码、生产 `.env`、生产配置；未删除/回滚历史 Migration 044，未清理生产 DB 授权表。

## 3. 隔离机制

### 3.1 pytest 启动早期隔离

`tests/conftest.py` 顶部在 `from pocket48_summarizer...` 之前执行：

- `tempfile.mkdtemp(prefix="p48-pytest-isolated-")` 创建本次 pytest 进程独立临时根；创建 `data/`、`run/` 子目录；
- 写入隔离 env 文件：`DATA_DIR=<临时根>/data`、`DATABASE_NAME=pytest-isolated.sqlite3`（不设置全局 `MAINTENANCE_DIR`：默认 Settings 下维护路径随隔离 temp `data_dir` 派生；显式传 `data_dir=tmp_path` 的测试继续使用各自 `tmp_path`，避免覆盖既有测试语义）；
- 设置环境变量 `POCKET48_ENV_FILE=<临时根>/pytest.env`，使 `Settings` 模块在首次导入时绑定隔离 env 文件，**不再打开仓库 `.env`**；
- 默认 `Settings()` 与原 App 工厂即使被调用，也只会写入本次临时目录；测试结束后临时目录保留以便排障（不清理仓库 `data/`）。

### 3.2 App 工厂惰性化与生产兼容

- `app.py` 不再在 import 时执行 `create_app()`；模块导入仅加载定义。
- `pocket48_summarizer.app:app` 通过模块级 `__getattr__("app")` 在真正访问属性时调用 `create_app()`，因此：
  - 生产（`deploy/systemd/*.service`）实际启动命令 `ExecStart=.../pocket48-summarizer` → `cli.main()` → `create_app(Settings())` 路径完全不变；
  - 若外部使用 `uvicorn pocket48_summarizer.app:app`，在服务器启动解析 `app` 属性时才初始化，行为兼容；
  - 测试 `from pocket48_summarizer.app import create_app` 不再触发应用/DB 初始化；测试通过显式 `Settings` + 临时 `data_dir` 创建应用。
- `Settings` 的 `env_file` 仅在模块导入时读取 `POCKET48_ENV_FILE`；未设置时仍为 `.env`，生产/Worker/CLI 行为不变。

### 3.3 生产数据库保护（FAIL CLOSED）

`tests/conftest.py` 在导入任何业务模块前捕获 `_PRODUCTION_BEFORE`（若无法确认路径直接抛错使 pytest FAIL CLOSED）：

- 受保护路径解析：默认 `REPO_ROOT/data/pocket48.sqlite3`；可选 `POCKET48_PROTECTED_DB` 覆盖，但必须为绝对路径且可解析，否则 `RuntimeError`（FAIL CLOSED）；受保护路径若为目录/非常规文件亦抛错。
- 指纹内容：受保护 DB 文件 `exists/size/mtime_ns/sha256`，`-wal` 与 `-shm` 各自 `exists/size/mtime_ns/sha256`；仓库 `data/` 目录递归条目（相对路径、是否目录、size、mtime_ns，其中 sqlite/wal/shm 文件追加 SHA-256）。读取仅使用只读字节读取，不通过 SQLite 打开，不产生 WAL/SHM。
- 会话结束 `pytest_sessionfinish` 再次读取并比较：不一致或读取失败时打印 FAIL CLOSED 错误并强制 `session.exitstatus = TESTS_FAILED`；设置 `POCKET48_TEST_EVIDENCE_DIR` 时自动写出 `production-db-before.txt`、`production-db-after.txt`、`database-integrity-check.txt`。
- 无生产 DB 的全新 CI 环境下，快照记录 `exists=false` 并在结束后确保仍不存在且仓库 `data/` 无新增/变更条目。

## 4. 隔离回归测试覆盖（`tests/test_test_isolation.py`，4 passed）

| 要求 | 测试 | 验证点 | 结果 |
|---|---|---|---|
| 1. pytest 启动不读取仓库 `.env` | `test_pytest_environment_isolated_before_business_imports` | `POCKET48_ENV_FILE` 指向临时隔离 env 文件（非仓库 `.env`）；`Settings()` data_dir/maintenance 路径在临时根内；数据库名为 `pytest-isolated.sqlite3`；`Settings.model_config["env_file"]` 为隔离文件 | PASS |
| 2. 导入 `pocket48_summarizer.app` 不初始化仓库生产数据库 | `test_import_app_never_reads_repo_env_or_touches_production_db` | 子进程 cwd=仓库根，安装 Python audit hook 监听 open：导入 `app` 后模块 `__dict__` 无 `app` 属性、未打开仓库 `.env`、未打开/写入 `data/` 下任何路径；显式访问惰性 `mod.app` 得到 FastAPI 且仍不触碰仓库 `.env`/`data/`；生产指纹不变 | PASS |
| 3. create_app 使用临时 DATA_DIR | 同上 + `test_create_app_uses_explicit_temp_dir_and_migration_044` | `create_app(Settings(_env_file=None, data_dir=tmp_path/...))` 生成的 DB 位于 `tmp_path` 内，非仓库生产 DB | PASS |
| 4. Migration 044 正常应用到临时库 | `test_create_app_uses_explicit_temp_dir_and_migration_044` | 临时 DB `schema_migrations` 包含 `044_mobile_g4b_one_job_gate.sql` | PASS |
| 5. `mobile_g4b_authorization` 初始仅一条 available | 同上 | `SELECT * FROM mobile_g4b_authorization` == `[(1,'g4b-one-job-v1','available',NULL,NULL,NULL,0,0)]` | PASS |
| 6. ONEJOB 启用首次创建成功 | `test_mobile_one_job_gate.py::test_first_job_allowed_and_same_key_replay_returns_original` | 202；授权 consumed 绑定 job；账本 5 CNY | PASS |
| 7. 同 Key 重放返回原 Job | 同上 | 重放 202 原 job_id；Job 数 1 | PASS |
| 8. 不同 Key 创建第二个拒绝 | `test_mobile_one_job_gate.py::test_different_key_and_new_upload_cannot_create_second_job` | 新上传+新 Key → 409 `one_job_limit_reached`；Job 数 1 | PASS |
| 9. 授权记录损坏 FAIL CLOSED | `test_mobile_one_job_gate.py::test_missing_authorization_row_or_table_fails_closed` / `test_malformed_authorization_table_fails_closed` / `test_inconsistent_authorization_state_fails_closed` | 缺失/表损坏/状态不一致 → 503 `authorization_gate_unavailable` | PASS |
| 10. 真实 DB 指纹测试前后一致 | `test_production_db_fingerprint_unchanged` + conftest 会话 guard | 测试内比较及会话结束 guard 均为 `unchanged=true`；生产路径确认 | PASS |

所有涉及任务创建的测试继续使用临时 SQLite + Mock Store/Adapter，无真实 OSS/DashScope/LLM。

## 5. 兼容性分析

- **生产 Web/Worker 启动**：systemd 使用 `pocket48-summarizer` / `pocket48-worker` 等控制台入口；`cli.main()` 仍显式 `Settings()` + `create_app(settings)` + `uvicorn.run(..., proxy_headers=False)`，未变更。
- **ASGI 入口**：`pocket48_summarizer.app:app` 惰性属性在首次解析时调用原 `create_app()`；隔离测试验证 `type == FastAPI` 且使用隔离环境。未修改任何部署命令/环境文件。
- **既有测试兼容**：隔离 env 文件只设置 `DATA_DIR`/`DATABASE_NAME`，不强制全局 `MAINTENANCE_DIR`，避免改变显式 `Settings(data_dir=tmp_path)` 测试对维护目录位置的假设；全量 741 passed（含原 737 基线 + 4 新增隔离测试）。
- **ONEJOB 契约**：Migration 044、授权状态机、原子 `BEGIN IMMEDIATE`、幂等、fail closed、默认关闭/隔离 profile 开启、CNY 5.00 预算均未改动，15 个 ONEJOB 测试全部通过。
- **测试专用钩子**：`POCKET48_ENV_FILE` 仅作为 Settings env_file 覆盖（生产未设置时为 `.env`）；`POCKET48_PROTECTED_DB`/`POCKET48_TEST_EVIDENCE_DIR` 仅 conftest 使用；不写入生产环境。

## 6. 测试与质量结果（真实执行）

| 命令/任务 | 结果 |
|---|---|
| `.venv/bin/python -m pytest -q tests/test_test_isolation.py` | **4 passed**（1.42s，exit 0）；`isolation-regression.log` |
| `.venv/bin/python -m pytest -q tests/test_mobile_one_job_gate.py tests/test_paid_call_safety.py tests/test_mobile_budget.py tests/test_highlight_recovery.py` | **80 passed**（22.94s，exit 0；含 ONEJOB 15 + 既有预算/付费安全/恢复 65）；`targeted-regression.log` |
| 完整 `pytest -q`（commit `80fad0e`，工作区干净） | **741 passed, 0 failed, 0 skipped, 2 warnings**（93.47s，exit 0）；`pytest-final.log` |
| `uvx ruff check`（app.py/config.py/conftest.py/test_test_isolation.py） | **All checks passed!**（exit 0） |
| `uvx ruff format --check tests/conftest.py tests/test_test_isolation.py` | 2 files already formatted（exit 0） |
| `.venv/bin/python -m compileall -q src` | exit 0 |
| `bash -n scripts/mobile-preflight.sh` | exit 0 |
| `git diff --check` | exit 0 |
| GitHub Actions PR #3 CI | run `50344654034` **success**（`Test and validate` 全步骤通过，**741 passed, 2 warnings in 142.78s**）；`ci.txt` |

## 7. 生产数据库零副作用证据

测试前（conftest 导入时）与测试后（pytest_sessionfinish）自动记录并比较：

- 受保护路径：`/Users/jiayicong/PycharmProjects/pocket48-summarizer/data/pocket48.sqlite3`（确认绝对路径存在/解析成功）
- SHA-256：`6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d` → **相同**
- 文件大小：`3424256` bytes → **相同**
- mtime_ns：`1797610917695981347` → **相同**
- WAL/SHM：均 `exists=false` → **相同**（测试未产生 `-wal`/`-shm`）
- 仓库 `data/` 目录树：所有条目路径/目录标记/size/mtime_ns 与 sqlite 文件哈希前后完全一致
- `database-integrity-check.txt`：`"unchanged": true`、`"protected_db_path_confirmed": true`
- Shell 独立核对：前后 `prod_before/prod_after` 亦相同（`shell-fingerprint.txt`）
- 说明：当前生产库仍包含历史事件留下的 `043`/`044` 迁移记录与 `mobile_g4b_authorization` 1 行 `available`（历史事件前哈希 `240e43d9...`，修复前已是 `6c612aec...`）；按本任务要求**未清理、未回滚、未修改生产库**。修复后所有测试运行期间未产生任何新增变化。

## 8. 遗留风险与说明

1. **历史生产库增量**：Migration 044 表/记录仍存在于本地生产库（历史事件遗留）；`MOBILE_SINGLE_JOB_GATE_ENABLED` 默认 false，Web 业务无影响；是否清理由所有者决定，本任务禁止清理/回滚。
2. **测试隔离依赖 pytest 加载 conftest**：`tests/conftest.py` 在 pytest 收集测试前执行，满足 pytest 启动链路；若未来有 pytest 插件/全局钩子在 conftest 之前直接导入 `pocket48_summarizer.app`，`app.py` 现为惰性属性也不会初始化 DB，但如直接调用 `create_app()` 且未加载隔离 env 仍可能命中 `.env`——建议所有测试入口继续通过 pytest + conftest，或后续引入强制隔离包装脚本。
3. **全局 `MAINTENANCE_DIR` 未强设**：默认 Settings() 的维护路径落在隔离 temp `DATA_DIR`；显式 `data_dir=tmp_path` 测试派生到各自 `tmp_path`，均不触碰仓库目录；测试隔离回归已断言默认路径在隔离根内。
4. **生产 DB 保护覆盖范围**：snapshot 读取仓库 `data/` 目录树与受保护 DB 的 SHA/大小/mtime/WAL/SHM；若生产服务在测试期间自行写入数据库，guard 会按指纹变化 FAIL CLOSED（本次没有运行中的生产服务，前后一致）。
5. **供应商/费用**：本次仅测试/配置/导入路径修改，未调用真实 ASR/LLM/OSS，未创建任务、未修改预算（CNY 5.00 不变），费用 ¥0；不触发真实分析。

## 9. 证据清单（`docs/management/ai-int/evidence/G4B-ONEJOB-ISOLATION/`）

- `pytest-final.log`：完整 741 passed 日志（含 commit `80fad0e`、分支、干净状态、起止时间、exit 0）
- `isolation-regression.log`：隔离回归 4 passed 真实输出
- `targeted-regression.log`：ONEJOB + 费用安全定向回归 80 passed 真实输出
- `quality.log`：Ruff、format check、compileall、bash -n、git diff check 输出与退出码
- `production-db-before.txt` / `production-db-after.txt`：conftest 自动记录的受保护 DB 与仓库 `data/` 目录指纹
- `database-integrity-check.txt`：前后比较结果（unchanged=true，protected_db_path_confirmed=true）
- `shell-fingerprint.txt`：Shell 独立哈希/大小/mtime 前后核对
- `git-diff.txt`：修复提交 `80fad0e` 完整 Diff（394 行）
- `ci.txt`：PR #3 CI run `50344654034` 成功摘要

## 10. 停止声明

本次仅在原 ONEJOB 分支提交独立修复 commit（`80fad0e`），未合并 main、未部署、未发布；未调用真实 ASR/LLM、未上传 OSS、未创建真实任务、未修改预算、未修改 Android 生产代码、未清理/回滚历史生产库。等待 ChatGPT 独立源码审核与所有者确认。
