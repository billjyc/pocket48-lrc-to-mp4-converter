# AI-INT G4-C 预算与隔离报告

日期：2026-12-18（CST）
关联：`G4-C-implementation-report.md`、`G4-C-test-matrix.md`；Backend 固定 Commit `19ff52bfffc104b8e8a3bc44d6944570a0937c2d`

## 1. 隔离环境

| 项 | 值 |
|---|---|
| 隔离根目录 | `/tmp/p48-g4b-final-gate`（权限 0700；沿用 G4-B 最终门禁目录，未覆盖既有文件） |
| 配置文件 | `/tmp/p48-g4b-final-gate/.env`（权限 0600；由 `deploy/mobile-integration.env.example` 生成，未复制所有者 `.env`） |
| 隔离数据目录 | `/tmp/p48-g4b-final-gate/data` |
| 隔离数据库 | `/tmp/p48-g4b-final-gate/data/mobile-g4b-final-gate.sqlite3` |
| 运行目录 | `/tmp/p48-g4b-final-gate/run` |
| 日志目录 | `/tmp/p48-g4b-final-gate/logs`（权限 0700） |
| 关键配置 | `APP_HOST=127.0.0.1`、`APP_PORT=18771`、`TRUSTED_HOSTS=127.0.0.1,localhost`、`AUTH_REQUIRED=true`、`ENABLE_WORKER=false`、`MOBILE_API_ENABLED=true`、`MOBILE_OSS_VERIFIED=false`、`MOBILE_ANALYSIS_ENABLED=false`、`MOBILE_HIGHLIGHTS_ENABLED=false`、`MOBILE_UPLOAD_ONLY_ENABLED=false` |
| 密钥字段 | OSS / DashScope / LLM 相关密钥字段为空；未使用任何真实供应商凭据 |
| 生产环境 | 未连接、未修改生产 Web DB 与生产配置；未修改 ¥5 授权；未执行部署 |

## 2. 服务与 Worker 隔离

- **API**：`python -m pocket48_summarizer.cli`，固定 Commit `19ff52b...` 源码，cwd 为隔离目录以加载隔离 `.env`，监听 `127.0.0.1:18771`，`ENABLE_WORKER=false`，进程 28335。日志 `evidence/G4C/logs/api.log` 显示正常启动、访问状态码与 SIGTERM 优雅关闭。
- **HTTPS 终止代理**：临时脚本 `/tmp/p48-g4c/tls_proxy.py`，仅回环监听，不记录请求头/体（见 `G4-C-network-and-https-report.md`）。
- **Worker**：临时 launcher `/tmp/p48-g4c/mobile_worker_only.py`（证据副本 `evidence/G4C/scripts/mobile_worker_only.py`）：
  - 使用同一固定 Backend Commit、同一隔离 DB 与 `.env`；
  - `LocalOnlyStore.sign()` 直接抛出异常，禁止任何 OSS 签名/访问；
  - `DisabledAdapter.execute()` 递增 `provider_requests` 并断言失败，确保无真实 ASR/LLM 调用可能；
  - 断言 `service.worker` 为 `MobileWorker`，只调用 `MobileWorker.start()/stop()`；不导入/不启动旧 Web `DurableWorker`。
  - 启动/重启/停止记录见 `evidence/G4C/logs/worker.log`：两次启动（pid 28449、28537）与两次停止均 `worker_class=MobileWorker`、`legacy_durable_worker_loaded=false`、`provider_requests=0`，停止时 `remaining_tasks=0`、`release=resources_released`。

### 2.1 标准 Worker 入口缺陷（Note-1，未修改固定版本）

- 固定版本 Backend 的标准 Worker 入口 `python -m pocket48_summarizer.worker_cli` 会通过 `build_services` 创建并启动旧 Web `DurableWorker`；在隔离 profile（`MOBILE_OSS_VERIFIED=false`）下 `MobileService.worker=None`，无法单独启动移动 Worker。
- 为遵守“固定 Backend Commit 不修改、禁止旧 Web DurableWorker 启动、禁止真实付费”约束，本轮使用临时 launcher 完成移动 Worker 联调，并将该差异记录为待 Backend 后续修复项（建议新增显式 mobile-only 模式及自动化断言）。

## 3. 零费用与 Provider 计数

| 项 | 结果 |
|---|---|
| 真实 ASR 调用 | 0 |
| 真实 LLM / 总结 / 高光调用 | 0 |
| 真实 OSS 操作（列/传/下/删/ACL） | 0 |
| 上传 `12min.mp4` | 未上传 |
| 创建真实 G4-B Job / Upload | 0（`mobile_jobs=0`、`mobile_uploads=0`） |
| Worker Provider 计数 | 两次启动/停止均 `provider_requests=0` |
| 新增费用 | 0 元 |

## 4. 预算账本与数据库快照

### 4.1 隔离数据库前后快照

联调前（G4-B 最终门禁初始化并 Preflight 后，见 `G4-B-final-zero-cost-gate-report.md`）与联调后（全部服务停止后，见 `evidence/G4C/db-snapshot-final.txt`）：

| 项 | 联调前 | 联调后 |
|---|---|---|
| `PRAGMA quick_check` | ok | ok |
| `schema_migrations` | 43（含 `043_mobile_budget.sql`） | 43（含 `043_mobile_budget.sql`） |
| `mobile_budget` 行 | 1（CNY / 5,000,000 / 0 / 0 / 0 / ok / cn-2026-12） | 同左，无变化 |
| `mobile_budget_calls` | 0 | 0（`[]`） |
| `mobile_jobs` | 0 | 0 |
| `mobile_uploads` | 0 | 0 |
| `mobile_stages` | 0 | 0 |
| `mobile_summary_nodes` | 0 | 0 |
| `mobile_highlight_calls` | 0 | 0 |
| `users` | 1（local） | 2（local + 测试账号 `g4cuser`） |
| `mobile_tokens` | 0 | 2（均为测试账号 `g4cuser` 的登录令牌；仅存在于隔离库） |

- 账本完整内容：`currency=CNY`、`limit_micros=5000000`、`spent_micros=0`、`reserved_micros=0`、`unknown_micros=0`、`guard_state=ok`、`pricing_version=cn-2026-12`、`calls=[]`。**spent/reserved/unknown 均未增加。**
- 仅认证/过期测试新增了隔离测试账号与令牌行；未改变任何业务、预算或费用数据。
- 隔离库最终文件 SHA-256：`eec3d8550e37a052cf75f11762eae2026c09392a90f8230f38aedcdcd6ffb05d`（联调期间读取时曾为 `fd696dc6...`；收口校验时 sqlite 打开触发 WAL checkpoint 导致文件字节变化，业务/预算快照与上表一致）。未清理或重置任何历史未知记录（本轮无 unknown 产生）。

### 4.2 Preflight

- 服务运行期间执行 `scripts/mobile-preflight.sh`：`preflight_exit=0`。
- 全部服务停止后首次直接执行返回 `exit=3`（提示 `database unreadable or corrupt`），经核查为 WAL 库在无 `-shm/-wal` 时 `sqlite3 -readonly` 无法创建共享内存的边界行为，并非损坏（已在隔离副本复现）；先用 sqlite3 打开一次生成 `-shm/-wal` 后重跑得到：

```text
mobile_jobs_active=0 mobile_jobs_leased=0 mobile_stages_in_flight_or_unknown=0 mobile_summary_nodes_calling_or_unknown=0 mobile_highlight_calls_calling_or_unknown=0
preflight_exit=0
```

完整记录见 `evidence/G4C/preflight-final.txt`（Note-4）。

### 4.3 生产 Web 数据库未修改

| 项 | 值 |
|---|---|
| 生产库路径 | `/Users/jiayicong/PycharmProjects/pocket48-summarizer/data/pocket48.sqlite3` |
| SHA-256（任务前） | `240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c` |
| SHA-256（任务后） | `240e43d955179c9481104ba6838d6754b28069c7070b8cbd0092fdf1a0849e2c` |
| mtime | `Dec 18 21:07:18 2026`（未变） |
| 本轮访问方式 | 仅只读 `shasum/stat`；未打开、连接、迁移或写入生产库 |

哈希记录见 `evidence/G4C/db-hashes.txt`。

## 5. 清理与停止状态

- 已向 Worker（pid 28537）、TLS 代理、API（pid 28335）发送 SIGTERM；三者均正常退出。
- 收口检查：`lsof` 显示 18770/18771 无监听；`pgrep` 无 `mobile_worker_only|pocket48_summarizer.cli|tls_proxy` 残留进程；`run/` 仅保留 `api.pid`、`proxy.pid`、`worker.pid`、`mobile-worker-status.json`（state=stopped）、`worker-operation.lock`（0 字节）；`mobile-worker-ready` 已删除。
- 临时敏感文件 `/tmp/p48-g4c/pw`、`/tmp/p48-g4c/token` 权限 0600，未移入仓库、未输出明文；证据副本仅包含脚本与脱敏日志。
- **Note-6**：首次启动 API 时因未设置隔离 cwd，后端默认配置在前端仓库根生成未跟踪的 `data/`（含默认 `pocket48.sqlite3`，约 746 KB，创建时间 22:55）。该目录未用于联调、未提交、未覆盖任何已有文件；建议项目所有者确认后清理。
- 未触碰的历史 unknown、OSS 对象、ACL、¥5 授权、生产配置均保持原状。

## 6. 结论

- 零费用门禁满足：Provider 0 次、新增费用 0 元、预算账本无变化、业务表无新增、生产 DB 哈希不变、OSS 0 操作、未上传样本。
- 隔离边界满足（附 Note-1 标准 Worker 入口差异与 Note-4 Preflight 边界说明）。
- 立即停止，不启动 G4-D 或任何真实分析；等待 ChatGPT 审核与本项目所有者确认。
