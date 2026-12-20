# 幕刻正式发布 · 数据库与备份恢复报告

日期：2026-12-20（CST）
状态：**隔离环境备份恢复演练 PASS；生产真实备份与恢复 NOT TESTED / BLOCKED**
证据：[02-backup-restore-drill.txt](evidence/production-readiness/02-backup-restore-drill.txt)、[backup-verify-before-init.json](evidence/production-readiness/backup-verify-before-init.json)、[backup-verify-after-init.json](evidence/production-readiness/backup-verify-after-init.json)、[backup-init-and-health.json](evidence/production-readiness/backup-init-and-health.json)、[06-database-and-backend-audit.txt](evidence/production-readiness/06-database-and-backend-audit.txt)

> 本演练仅操作本地 Backend 数据快照与 `/tmp` 隔离目录，未访问、修改或清理任何生产数据库/OSS 对象。

## 1. 结论

| 项目 | 结论 | 说明 |
|---|---|---|
| 备份脚本与定时器静态审计 | **PASS** | `scripts/backup-sqlite.sh` 使用 SQLite 在线 `.backup`、临时文件 `chmod 600`、原子改名、保留 14 天；systemd timer 每日 03:30 Asia/Shanghai、`Persistent`、`UMask=0077` |
| 隔离环境备份→恢复→校验演练 | **PASS** | 备份文件、还原库与源库 SHA-256 一致；`integrity_check=ok`；外键违规 0；60 张表逐表行数与内容哈希一致；应用初始化与 `/healthz`/首页 200 通过 |
| 生产真实备份存在性与内容 | **NOT TESTED / BLOCKED** | 无生产服务器 SSH 访问，无法检查 `/var/backups/pocket48-summarizer/` |
| 生产数据库恢复 | **NOT TESTED / BLOCKED** | 未执行，需所有者批准与服务器访问 |
| OSS 对象备份与恢复 | **NOT TESTED / BLOCKED** | 仓库无 OSS 版本控制/跨区域复制/对象备份验证证据 |
| 生产数据库与代码迁移一致性 | **FAIL** | 生产 Web 库（本地快照）45 条迁移含 `029_asr_provider.sql`，Backend main 仅 44 个迁移文件 |

**结论**：不得将隔离演练 PASS 视为“生产备份恢复通过”。仅确认“现有备份脚本在隔离环境可生成可恢复快照并通过数据一致性校验”；生产备份恢复门禁仍为 **NOT TESTED**，构成综合验收第 5 项不通过。

## 2. 生产备份现状（静态审计）

| 项 | 配置 |
|---|---|
| 数据库 | `/var/lib/pocket48-summarizer/pocket48.sqlite3`（SQLite，WAL） |
| 备份目录 | `/var/backups/pocket48-summarizer` |
| 备份脚本 | `scripts/backup-sqlite.sh`（安装至 `/usr/local/lib/pocket48-summarizer/backup-sqlite.sh`） |
| 备份方式 | `sqlite3 "$database" ".timeout 10000" ".backup '$temporary'"` |
| 临时与目标文件 | `.pocket48-<UTC时间戳>.sqlite3.tmp` → `chmod 600` → `mv` 为 `pocket48-<UTC时间戳>.sqlite3` |
| 保留策略 | 删除备份目录中 14 天前的 `pocket48-*.sqlite3` |
| 调度 | `pocket48-summarizer-backup.timer`：`OnCalendar=*-*-* 03:30:00 Asia/Shanghai`，`RandomizedDelaySec=20m`，`Persistent=true`；service：`User=pocket48`、`UMask=0077`、`NoNewPrivileges=true`、`PrivateDevices=true`、`PrivateTmp=true`、`ProtectHome=true`、`ProtectSystem=strict`、`ReadWritePaths=/var/lib/pocket48-summarizer /var/backups/pocket48-summarizer` |
| 异地/加密/完整性告警 | 仓库未发现异地复制、备份加密、备份校验或失败告警实现 |
| OSS 对象备份 | 仓库未发现对象版本控制、跨区域复制或备份策略配置 |

## 3. 隔离环境恢复演练记录

### 3.1 环境与步骤

- 演练目录：`/tmp/p48-backup-drill-20261220094018`（临时目录，不入库；摘要已归档至证据）。
- 源库：本地 Backend `data/pocket48.sqlite3` 的只读快照（演练前后主库 SHA-256 均为 `6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d`，未修改业务数据）。
- 演练步骤：
  1. 复制源库为隔离 `source.sqlite3`；
  2. 在隔离目录按生产脚本同等方式执行 `.backup` 生成备份文件并 `chmod 600`；
  3. 将备份文件复制为独立 `DATA_DIR` 下的 `restore/pocket48.sqlite3` 并 `chmod 600`；
  4. 使用独立校验脚本比较源库与还原库的 `PRAGMA integrity_check`、`PRAGMA foreign_key_check`、全部表行数与内容哈希；
  5. 在隔离环境用还原库执行 `Database.initialize`（迁移幂等）+ FastAPI TestClient 读取 `GET /healthz`、`GET /`；
  6. 再次执行全表校验，确认初始化未改变数据。
- 说明：校验脚本位于临时目录（`/tmp/p48_restore_verify.py`、`/tmp/p48_restore_init_health.py`），未持久化到仓库；关键输出 JSON 已归档。

### 3.2 SHA-256 与文件

| 文件 | 大小（bytes） | 权限 | SHA-256 |
|---|---|---|---|
| source.sqlite3 | 3,424,256 | 600 | `6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d` |
| backup/pocket48-20261220T014018Z.sqlite3 | 3,424,256 | 600 | `8e6042c2b83ce94b3269d1c8655a520288647fe5054798f25c3fd5460bc9a9f1` |
| restore/pocket48.sqlite3 | 3,424,256 | 600 | 与备份文件一致 |
| 本地 Backend 主库 `data/pocket48.sqlite3`（演练后复核） | 3,424,256 | 原样 | `6c612aecd4ff0679f3e6c1480ce25d5f4a891898e0d66da7738c9e8be793c64d` |

> 备份文件 SHA 与源库不同属正常现象：SQLite `.backup` 会重排页面/事务状态，须以逻辑内容校验（见 §3.3），不能以文件字节相等判定恢复成功。

### 3.3 数据一致性校验结果

| 校验项 | 源库 | 还原库 | 结果 |
|---|---|---|---|
| `PRAGMA integrity_check` | `ok` | `ok` | PASS |
| `PRAGMA foreign_key_check` 违规数 | 0 | 0 | PASS |
| 表数量 | 60 | 60 | PASS |
| 迁移数量 | 45 | 45 | PASS |
| 分歧表（行数或内容哈希不同） | — | `[]` | PASS |
| 额外表 | — | `[]` | PASS |
| 全表内容一致性 `restored_matches_source` | — | `true` | PASS |

关键表行数（源库与还原库一致）：

| 表 | 行数 | 说明 |
|---|---|---|
| `users` | 4 | 账号记录 |
| `jobs` | 5 | Web 任务 |
| `job_access` | 5 | 任务访问关联 |
| `job_events` | 99 | 任务事件 |
| `mobile_jobs` | 1 | 移动任务 |
| `mobile_stages` | 4 | 移动阶段 |
| `mobile_results` | 2 | 移动结果 |
| `mobile_uploads` | 1 | 移动上传记录 |
| `mobile_budget` / `mobile_budget_calls` | 0 / 0 | 移动预算账本 |
| `mobile_g4b_authorization` | 1 | 一次性门禁授权记录 |
| `video_clips` / `video_clip_exports` | 0 / 1 | 剪辑与导出 |
| `ai_cover_generations` / `ai_cover_assets` | 0 / 0 | AI 封面 |
| `schema_migrations` | 45 | 迁移记录（末尾 `040`–`044`） |

### 3.4 恢复后应用初始化与只读验证

| 项 | 结果 |
|---|---|
| `Database.initialize` 耗时 | 2 ms |
| 初始化前后 integrity | `ok` |
| 初始化前后外键违规 | 0 |
| 初始化前后迁移数 | 45 → 45（`migrations_unchanged=true`） |
| 初始化前后表计数 | 不变（`table_counts_unchanged=true`） |
| `GET /healthz` | 200，`{"status":"ok","release":"restore-drill-20261220","worker_enabled":false,"missing_configuration":[],"emoji_font":null}` |
| `GET /` | 200 |

## 4. 发现的风险与差距

| ID | 级别 | 风险 | 建议 |
|---|---|---|---|
| BR-01 | P1 | 生产真实备份存在性/最近备份时间/权限/完整性未验证 | 获批后只读核对备份目录与 timer 执行记录；选择最近备份在隔离环境执行一次真实恢复验证 |
| BR-02 | P1 | 备份仅本地 14 天，无异地副本 | 增加异地/跨账号备份（如加密后上传私有 OSS 或对象存储），明确保留周期与恢复 RTO/RPO |
| BR-03 | P1 | 无备份失败/缺失/损坏告警 | 接入监控告警（见 [MONITORING-AND-ALERTING.md](MONITORING-AND-ALERTING.md)） |
| BR-04 | P1 | 生产库迁移与 main 不一致（多 `029_asr_provider.sql`） | 修复前只读核对差异来源；部署前对齐迁移记录并先备份 |
| BR-05 | P2 | 备份文件未加密（依赖文件系统/主机访问控制） | 评估加密与访问权限（`0600`、目录权限、仅 root/备份用户可读） |
| BR-06 | P2 | 未验证大备份耗时与并发写入下的锁等待（`.timeout 10000`） | 生产窗口实测备份耗时与对在线服务影响 |
| BR-07 | P1 | OSS 对象无已证实备份/版本策略 | 明确哪些对象需长期保留（剪辑/封面/录音/临时音频），配置版本控制或生命周期；与数据库备份恢复保持一致点 |
| BR-08 | P2 | 备份恢复演练脚本未纳入仓库自动化 | 后续将脱敏的恢复校验脚本纳入 `scripts/` 并加入 CI/演练手册（不在本阶段修改 Backend 代码） |

## 5. 生产备份恢复验收步骤（获批后执行，当前未执行）

1. 只读检查：
   ```bash
   ls -la /var/backups/pocket48-summarizer | tail -20
   systemctl status pocket48-summarizer-backup.timer pocket48-summarizer-backup.service --no-pager
   journalctl -u pocket48-summarizer-backup.service --since -14d --no-pager | tail -50
   ```
2. 选择最近备份，校验：
   ```bash
   BACKUP=/var/backups/pocket48-summarizer/<最近备份>
   sqlite3 "file:$BACKUP?mode=ro" "PRAGMA integrity_check; PRAGMA foreign_key_check;"
   sqlite3 "file:$BACKUP?mode=ro" "SELECT COUNT(*) FROM schema_migrations;"
   ```
3. 在隔离环境（独立主机/容器/目录，禁止覆盖生产）还原并核对关键表行数/抽样内容、迁移清单与生产当前库一致性、启动应用并验证 `/healthz` 与只读页面。
4. 验证 OSS 对象可恢复性：确认目标对象是否仍在（本阶段不得删除生产对象）；确认生命周期不会误删长期对象。
5. 记录：备份时间点、恢复耗时、数据缺失范围（若有）、验证人、审批人；更新发布门禁第 5 项状态。

## 6. 未验证事项

- 生产 ECS/服务器 `/var/backups/pocket48-summarizer/` 文件、权限、最近成功时间。
- 生产实际数据库文件、表结构、索引、任务/账号数据。
- 隔离演练已核对全部表行数与内容哈希、`integrity_check` 与外键违规，但未逐项比对索引定义与查询计划；生产需只读核对 `sqlite_master` 中索引清单并评估关键查询性能。
- 生产备份恢复与 OSS 对象恢复。
- 备份在磁盘满/权限错误/进程被杀等异常下的行为与告警。
- 跨地域/异地容灾与 RTO/RPO 目标。
