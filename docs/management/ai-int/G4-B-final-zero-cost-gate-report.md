# AI-INT G4-B 最终零付费门禁报告（证据留存与 Preflight 复验）

日期：2026-12-18（CST）
关联：`billjyc/pocket48-lrc-to-mp4-converter#56`

## 1. 基线与结论

| 项 | 值 |
|---|---|
| Android 分支 / Commit | `feature/ai-int-g0-prep` @ **`e702fc5b176c718f60b8b6fb8d0047a4eb8c9dfd`** |
| Backend 分支 / Commit | `fix/ai-int-g4b-paid-call-safety` @ **`19ff52bfffc104b8e8a3bc44d6944570a0937c2d`**（本地与远端一致，工作区干净） |
| 本任务证据分支 | `docs/ai-int-g4b-final-zero-cost-gate` |
| 结论 | **零付费门禁复验通过（PASS）**；未执行/未放行 G4-B 真实分析 |
| 真实供应商调用次数 | **0** |
| 实际新增费用 | **0 元** |
| 新隔离账本费用 | spent 0 / reserved 0 / unknown 0 |

本任务仅运行本地 Mock/Fake 测试、读取脱敏配置、初始化新的独立隔离数据库并运行只读 Preflight；未调用真实 ASR/LLM、未创建 G4-B Job、未上传 12min.mp4、未操作 OSS、未连接/修改生产 Web 数据库、未修改 Backend/Android 生产代码、未修改 ¥5 授权、未部署、未合并 main、未清理任何历史 unknown。

## 2. 任务一：测试日志留存

### 2.1 原始日志检查

- 原始路径：`/tmp/p48-g4b-issue56-pytest.log`
- 存在：是；大小 1,751 bytes；mtime 2026-12-18 22:20；SHA-256 `90dc3c3fde63337558ee8510aad368809eb31a66f8bbd277c309d773c56e79d7`
- 内容：完整 pytest 输出，`678 passed, 4 skipped, 2 warnings in 75.12s`；敏感信息扫描（所有者 AccessKey ID/Secret、DashScope Key、LLM Key 实际值及 `sk-…`、`LTAI…`、`Signature=`、`Authorization:`、`Cookie:` 模式）命中均为 **0**。
- 因原始日志本身不含提交 SHA/执行时间元数据，为确保“日志真实、完整、可追溯到固定 Commit”，在核验远端与本地 Backend 均为指定 Commit `19ff52b...` 后，零供应商调用重新运行一次完整 Mock/Fake 测试，生成带元数据的规范证据日志；未修改或伪造原始日志。

### 2.2 留存日志（GitHub 文档分支）

- 留存位置：`docs/management/ai-int/evidence/G4/G4-B-backend-pytest-19ff52b.log`（已提交到文档分支 `docs/ai-int-g4b-final-zero-cost-gate`）
- 文件大小：2,345 bytes
- **SHA-256**：`56245f59631250f18b04aba0ea2bbd89175b37698f8b76dca764a3182c4d5b75`
- Backend Commit（日志内记录）：`19ff52bfffc104b8e8a3bc44d6944570a0937c2d`
- 工作区状态（日志内记录）：clean
- 命令：`env -i PATH="/usr/bin:/bin:/usr/sbin:/sbin" HOME="/Users/jiayicong" .venv/bin/python -m pytest -q`
- 开始时间：`2026-12-18T14:38:11.050983+00:00`（`2026-12-18T22:38:11.050983+08:00`）
- 结束时间：`2026-12-18T14:39:33.603693+00:00`（`2026-12-18T22:39:33.603693+08:00`）
- 结果：exit_code=0；**678 passed，0 failed，4 skipped，2 warnings**（pytest 耗时 80.84s）
- 敏感信息扫描：对上述凭据/模式命中均为 **0**。

## 3. 任务二：运行配置脱敏审计

完整报告：`docs/management/ai-int/G4-B-runtime-config-audit.md`。

摘要：
- `LLM_MODEL=qwen3.7-plus`；endpoint host `dashscope.aliyuncs.com`（仅主机名）
- 基础 Web 配置保持：`LLM_TOKEN_LIMIT_FIELD=max_tokens`、`EXTERNAL_RETRY_ATTEMPTS=3`
- 移动生效：Summary `max_completion_tokens=2048`、Highlight `1536`；两者 `external_retry_attempts=1`
- 价格：输入 2.0 元/百万 Token、输出 8.0 元/百万 Token、ASR 0.00008 元/秒；`MOBILE_BUDGET_CNY=5.0`；pricing version `cn-2026-12`
- 供应商 10 Token 容差：Summary 输出上界 2058 tokens，单次最大预留 46,566 micros（0.046566 元）；Highlight 输出上界 1546 tokens，单次最大预留 44,146 micros（0.044146 元）；ASR 最大预留 1,440,000 micros（1.44 元）
- 请求只发送 `max_completion_tokens`，预算报价要求 `llm_token_limit_field=="max_completion_tokens"` 且 `external_retry_attempts==1`；unknown 预算仍冻结不释放
- 脱敏输出与源码门禁检查敏感信息命中 0；基础 Web 定向回归实际 **35 passed, 0 failed, 0 skipped（3.39s）**

## 4. 任务三：最终零付费 Preflight

### 4.1 固定版本与隔离环境

- Backend 本地 HEAD、远端 `origin/fix/ai-int-g4b-paid-call-safety` 均为 `19ff52bfffc104b8e8a3bc44d6944570a0937c2d`，未发生变化。
- 新建独立隔离目录：`/tmp/p48-g4b-final-gate`（目录 `/tmp/p48-g4b-final-gate` 权限 `0700`；`.env` 权限 `0600`；`logs` 权限 `0700`）
  - `DATA_DIR=/tmp/p48-g4b-final-gate/data`
  - `DATABASE_NAME=mobile-g4b-final-gate.sqlite3`
  - `MAINTENANCE_DIR=/tmp/p48-g4b-final-gate/run`
  - 日志目录 `/tmp/p48-g4b-final-gate/logs`
  - `APP_PORT=18771`（无监听）、`ENABLE_WORKER=false`、`MOBILE_API_ENABLED=true`
  - 由 `deploy/mobile-integration.env.example` 生成，未复制所有者原始 `.env`，密钥/凭据字段为空
- 独立 Worker：隔离 profile 设置 `ENABLE_WORKER=false`，本机无 `pocket48` API/Worker/测试进程，18769–18773 无监听；未启动其他操作者实例。

### 4.2 数据库迁移与预算账本快照

```text
quick_check=ok
migrations_total=43 contains_043=True
data_dir=/tmp/p48-g4b-final-gate/data
database_path=/tmp/p48-g4b-final-gate/data/mobile-g4b-final-gate.sqlite3
maintenance_dir=/tmp/p48-g4b-final-gate/run
app_port=18771 enable_worker=False mobile_api_enabled=True
mobile_budget_calls=0
mobile_jobs=0
mobile_uploads=0
mobile_stages=0
mobile_summary_nodes=0
mobile_highlight_calls=0
```

账本完整快照（`budget.snapshot`）：

```json
{"ledger": {"id": 1, "currency": "CNY", "limit_micros": 5000000, "spent_micros": 0, "reserved_micros": 0, "unknown_micros": 0, "guard_state": "ok", "pricing_version": "cn-2026-12", "updated_ms": 1}, "calls": [], "available_micros": 5000000}
```

满足：currency=CNY、limit_micros=5000000、pricing_version=cn-2026-12、spent/reserved/unknown=0、guard_state=ok、`mobile_budget_calls=0`、`mobile_jobs=0`。

### 4.3 Preflight 原始输出

```text
$ bash ~/PycharmProjects/pocket48-summarizer/scripts/mobile-preflight.sh /tmp/p48-g4b-final-gate/data/mobile-g4b-final-gate.sqlite3
mobile_jobs_active=0 mobile_jobs_leased=0 mobile_stages_in_flight_or_unknown=0 mobile_summary_nodes_calling_or_unknown=0 mobile_highlight_calls_calling_or_unknown=0
preflight_exit=0
```

### 4.4 自动化安全门禁确认（只读源码 + Mock 测试）

```text
gate_no_safe_to_repeat_true_in_mobile_source=True
gate_no_scan_retry_cycles=True
gate_429_terminal_nonretryable=True
gate_schema_failure_terminal=True
gate_summary_failed_terminal=True
gate_worker_no_safe_to_repeat_requeue=True
gate_provider_output_tolerance_present=True
gate_max_completion_tokens_required_in_quote=True
```

- 付费自动重试 / Schema 自动修复重试 / 截断扩容重试 / 429 自动重试：代码路径均移除或终态失败（`safe_to_repeat=True` 在移动源码无调用；`for cycle in range(3)` 已删除；429 为 `StageFailure(False, code="highlight_rate_limited")`；schema 失败终态 `highlight_invalid`；summary failed 节点终态 `summary_invalid`；MobileWorker 无 safe-to-repeat requeue）。
- 未知结果不自动重新提交：timeout/transport/5xx/取消/缺失或非法 usage 均冻结 unknown；Mock 测试验证重复 Worker、重启、`/retry` 无第二次请求（本次配置相关定向测试 `13 passed, 17 deselected in 6.29s`；完整 678 passed 包含全部相关用例）。
- ASR：已取得 `remote_id` 仅继续查询同一任务（测试 `transcriptions=1, remote_gets=2`）；未取得 `remote_id` 的未知提交不再 submit（`submit_state=unknown, remote_id=None`，重启/恢复/retry 均 `transcriptions=1`）；预算 unknown 不自动释放或核销。

## 5. 生产数据库未修改证据

- 生产 Web 数据库：`/Users/jiayicong/PycharmProjects/pocket48-summarizer/data/pocket48.sqlite3`
- 任务前 SHA-256：`240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c`
- 任务后 SHA-256：`240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c`
- mtime 保持 `Dec 18 21:07:18 2026`，模式 `-rw-r--r--`；本轮仅执行过只读 `shasum/stat`，未打开/连接/迁移/写入生产 Web 数据库。
- 本轮全部数据库操作仅作用于新隔离库 `/tmp/p48-g4b-final-gate/data/mobile-g4b-final-gate.sqlite3`。

## 6. OSS 未操作与真实调用/费用证据

- **OSS 未操作**：本轮未执行任何 OSS SDK/CLI 调用，未列举/上传/下载/删除/修改任何 OSS 对象，未操作 Bucket ACL/管理接口；隔离 `.env` 的 OSS/DashScope/LLM 密钥字段为空且未复制所有者 `.env`；未上传 `12min.mp4`（仅通过 adb 只读核对设备本地文件 SHA-256 `e4d8939f…6381812` 与大小 261,476,002 字节）。
- **真实供应商调用次数：0**：全部测试使用 MockTransport/Fake 与临时数据库；配置审计仅本地读取；Preflight 仅本地 sqlite3 只读检查；未向 DashScope/LLM/OSS 发起任何网络请求。
- **实际新增费用：0 元**：新隔离账本 `spent_micros=0`、`reserved_micros=0`、`unknown_micros=0`、`mobile_budget_calls=0`；未查询/变更任何历史账单；未提高 ¥5 授权。
- **未知状态保留**：新隔离账本无历史 unknown（`unknown_micros=0`）；未清理、重置或核销任何历史未知记录；既有生产/历史数据库保持原状。

## 7. 验收清单

| 验收项 | 结果 | 证据 |
|---|---|---|
| Backend Commit 与指定版本一致 | ✅ | 本地/远端 `19ff52b...` |
| 测试日志真实、完整、可追溯 | ✅ | 规范日志含 commit/时间/命令/SHA-256；原始日志保留且 clean；Git 文档分支留存 |
| 完整 Backend 测试无失败 | ✅ | 678 passed / 0 failed / 4 skipped / 2 warnings |
| 运行配置与冻结契约一致 | ✅ | `G4-B-runtime-config-audit.md` |
| 付费自动重试路径全部关闭 | ✅ | 源码门禁 8/8 为 true + Mock 测试 |
| 预算账本完整且通过 Preflight | ✅ | 账本快照 CNY/5000000/cn-2026-12/0/0/0/ok；preflight exit 0 |
| 生产数据库未连接、未修改 | ✅ | 前后 SHA-256、mtime 不变 |
| OSS 未发生操作 | ✅ | 零 OSS 调用/无对象操作记录/隔离密钥为空 |
| 没有真实供应商调用 | ✅ | 0 次；全部 Mock/Fake |
| 没有新增费用 | ✅ | 0 元；隔离账本全 0 |
| 所有未知状态均已保留并明确报告 | ✅ | 历史 unknown 未清理；新隔离 unknown=0 已记录 |

## 8. 未解决风险与证据缺口

1. **真实供应商行为未演练**：本任务严格零付费，Mock 测试与官方文档证明不替代真实 DashScope 行为；真实 G4-B 执行仍须 ChatGPT 与项目所有者另行放行。
2. **服务进程未在本次 Preflight 启动**：本任务验证了隔离目录/配置/迁移/账本/只读 Preflight 与“无其他实例/端口监听”；未启动标准 API/HTTPS/Worker 进程（避免外部非模型网络与运行实例动作），实际执行前仍需按放行流程确认服务启动与主机绑定。
3. **原始日志元数据**：`/tmp/p48-g4b-issue56-pytest.log` 本身无嵌入 commit/时间，已额外在同一 Commit 上重新运行生成带元数据的规范日志；两日志均通过敏感信息扫描，未修改历史原始日志。
4. **供应商 10-token 容差**：依据官方文档承诺；若供应商实际超出承诺，账本 `actual > reserved` 会置 `guard_state='fail_closed'`，但未通过真实付费调用验证。
5. **历史 unknown/旧任务**：本任务按要求未触碰/未清理历史 unknown 与其他数据库；历史旧 G4 最终任务状态仍不可恢复（费用证据见既有 BSS 报告）。
6. 完整测试中的 4 个 skipped 为既有跳过用例，非失败；本轮未改变。

## 9. 停止声明

- 已完成三项零付费门禁补证：测试日志 GitHub 留存、脱敏配置审计、固定 Commit 的隔离 Preflight 复验。
- 未调用真实 ASR/LLM、未创建 G4-B Job、未上传 12min.mp4、未操作 OSS、未部署、未合并 main、未修改 ¥5 授权、未修改 Backend/Android 生产代码、未清理历史 unknown。
- **立即停止，不自行启动 G4-B 真实分析**；本次证据提交不代表此前 ¥5 费用授权自动允许付费执行，等待 ChatGPT 复核全部证据并由项目所有者最终确认。
