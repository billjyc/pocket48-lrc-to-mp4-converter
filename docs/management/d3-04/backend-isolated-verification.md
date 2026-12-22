# P2-02 Python 后端隔离验证及 AI 防重复计费补齐

## 1. 隔离环境

- 后端仓库：`/Users/xli62/PycharmProjects/pocket48-summarizer`
- 后端提交：`c3fc00c`（`git status` 干净，未修改任何后端生产代码/测试）
- 虚拟环境：`/tmp/pocket48-d3-04-review-python`（独立临时目录，Python **3.12.12**；未修改系统 Python、未修改正式服务环境、未加载生产 `.env`）
- 依赖安装：`uv venv --python 3.12` → `uv pip install -r requirements.lock` → `uv pip install --no-deps -e <backend>`；未关闭 TLS 校验；FastAPI 0.141.1 / pytest 9.1.1 / httpx 0.28.1 / pydantic-settings 2.15.0 等锁定版本安装成功（`evidence/review-fix-01/backend-isolated/dependency-install.log`、`installed-packages.txt`）。
- 数据库/存储：pytest `tests/conftest.py` 强制临时 `DATA_DIR`/`MAINTENANCE_DIR`/`pytest-isolated.sqlite3`，并带生产库零副作用指纹守卫；AI 矩阵脚本同样使用独立临时目录与 `review-isolated.sqlite3`。
- 外部供应商：全部 FakeStore / FakeAdapter / `httpx.MockTransport`；**真实供应商调用 0 次、真实付费金额 0 元**。

一键复现脚本：`docs/management/d3-04/scripts/backend-isolated/run_isolated_backend_verification.sh`

## 2. 后端完整测试结果

命令：`cd /Users/xli62/PycharmProjects/pocket48-summarizer && /tmp/pocket48-d3-04-review-python/bin/python -m pytest -q`

| 项 | 结果 |
| --- | --- |
| Python | 3.12.12 |
| 通过 | **775 passed** |
| 跳过 | **3 skipped**（既有环境条件跳过用例） |
| 失败/错误 | **0 failed / 0 errors** |
| 耗时 | 118.07s |
| 真实供应商调用 | 0 |
| 日志 | `evidence/review-fix-01/backend-isolated/pytest-full.log` |

覆盖范围包括 `test_mobile.py`、`test_mobile_asr.py`、`test_mobile_summary.py`、`test_mobile_highlights.py`、`test_mobile_budget.py`、`test_paid_call_safety.py`、`test_mobile_one_job_gate.py`、`test_mobile_worker_cli.py`、`test_highlight_recovery.py`、`test_mobile_integration_profile.py`、`test_test_isolation.py` 及全部其余后端用例。

## 3. 隔离端到端与 AI01–AI20 矩阵

脚本：`docs/management/d3-04/scripts/backend-isolated/verify_ai_matrix.py`
链路：隔离 Python 测试客户端（`httpx.ASGITransport` 计数包装）→ 正式 FastAPI `create_app` / `/api/mobile/v1` 路由 → 正式 `MobileService` / `MobileRepository` → 临时 SQLite 迁移库 → 正式 `MobileWorker` 阶段执行 → Fake ASR/LLM 或 `MobileAnalysis` + `httpx.MockTransport` 模拟供应商 → 结果/状态只读恢复。
结果：**21 行全部 PASS**（AI01–AI20，AI20 拆预算不足与一次性授权两行）；`ai-matrix.log` / `ai-matrix.json`。

| 编号 | 场景 | 关键计数/结果 | 结论 |
| --- | --- | --- | --- |
| AI01 | 同一幂等键连续提交 | create HTTP=2，新增 Job=1，jobId/uploadId 复用，键一致 | PASS |
| AI02 | 同一幂等键并发提交 | 并发 5 次，HTTP=5，statuses=[202]，新增 Job=1，distinctJobIds=1 | PASS |
| AI03 | 服务端创建成功但客户端响应丢失 | HTTP=2，新增 Job=1，重放复用原 jobId/uploadId | PASS |
| AI04 | 首次请求未发送成功 | attempted=1，HTTP=1，新增 Job=1，uploadId 复用 | PASS |
| AI05 | 创建结果未知后重新进入任务中心 | 同键重放+只读 GET，新增 Job=1，jobId 复用，最终 queued | PASS |
| AI06 | 原请求核验 | 同键 request_digest 相同、resource_id 为原 jobId | PASS |
| AI07 | 原请求核验再次超时 | 多次同键重放 HTTP=4，新增 Job=1，keys=1，jobId 复用 | PASS |
| AI08 | 同幂等键不同参数 | 409 `idempotency_conflict`，新增 Job=1，冻结参数未改 | PASS |
| AI09 | 已知 jobId 只读同步 | create=1，GET 不新增 Job，Fake ASR/LLM=0 | PASS |
| AI10 | Android 进程重启（新客户端会话） | 重新登录只读 GET，新增 Job=0，jobId 复用 | PASS |
| AI11 | API 重启（同 SQLite 重建服务/App） | 重启后同键重放仍同 jobId，新增 Job=0，result_version 稳定 | PASS |
| AI12 | Worker 重启 | Fake ASR/LLM 增量 0，新增 Job=0，无自动重放 | PASS |
| AI13 | 上传已完成但未创建分析任务 | 上传完成阶段 Job=0；重复 complete 幂等；后续创建仅 1 Job，uploadId 复用 | PASS |
| AI14 | 用户退出登录后重新登录 | 新增 Job=1，重新登录可见原任务，uploadId 复用 | PASS |
| AI15 | A→B→A 账号切换 | B 读取 A 任务 404；切回 A 可见；Job 增量 0；token 隔离 | PASS |
| AI16 | 旧账号请求迟到 | 登出后旧 token 请求返回 401，无数据泄露，Job 增量 0 | PASS |
| AI17 | AI 分析完成后重复查看 | 3 次只读 result 查询，Job 增量 0，Fake ASR/LLM=0，result_version 稳定 | PASS |
| AI18 | AI 片段重复导出 | 后端无片段导出接口；重复读取不新建分析/模型调用；Android 片段导出由既有 Coordinator/设备测试覆盖 | PASS（分层） |
| AI19 | 模拟供应商请求结果未知 | ASR 调用 1 次、重跑仍 1 次（无自动重放）；最终 failed/`remote_outcome_unknown` 不可重试；账本 `unknown_micros=1,440,000`、`reserved=0`、`spent=0`；Fake ASR/LLM 之外无真实调用 | PASS |
| AI20-BUDGET | 模拟预算不足 | 预留 3,600,000 后剩余不足 ASR 报价；供应商请求 0；最终 failed/`budget_exceeded`；ledger reserved=3,600,000、spent=0 | PASS |
| AI20-AUTH | 一次性授权已消费 | 第二上传+新键创建 409 `one_job_limit_reached`；Job=1；gate=consumed 且绑定首任务；create action=1 | PASS |

## 4. 证据边界与未验证事项

- 上述后端验证使用**真实后端 API/Repository/Worker/SQLite 迁移与幂等/预算/门禁契约**，但 ASR/LLM/OSS 为 Fake/Mock，**不等价真实供应商计费流水**；真实供应商扣费验证仍 BLOCKED（按范围禁止）。
- Android 客户端侧幂等/账号隔离/未知核验由既有 JVM 测试（`AiWorkspaceViewModelTest`、`AiAudioUploadCoordinatorTest`、`TaskCenterViewModelTest` 等）覆盖；本轮新增了后端隔离矩阵脚本。**物理 Android 设备测试客户端 → 本地隔离 API 的跨进程联合执行（adb reverse）NOT TESTED**，未修改后端/Android 生产代码来绕过正式 HTTPS/作用域契约；已在 `REVIEW-FIX-01.md` 与 `remaining-issues.md` 记录。
- 隔离测试后后端仓库工作区保持干净，无生产数据库/OSS 副作用。
