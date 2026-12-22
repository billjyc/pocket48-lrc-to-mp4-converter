# RELEASE-03 运行手册（Android 视图 · REVIEW-FIX-01 更新）

- 生效日期：2026-12-22
- 关联文档：Backend [deploy/OPERATIONS-RUNBOOK.md](https://github.com/billjyc/pocket48-summarizer/blob/release-03/ops-readiness/deploy/OPERATIONS-RUNBOOK.md)（PR #8）；Backend [production-mobile/README.md](https://github.com/billjyc/pocket48-summarizer/blob/release-03/ops-readiness/deploy/production-mobile/README.md)；[REVIEW-FIX-01.md](REVIEW-FIX-01.md)；[REVIEW-FIX-02.md](REVIEW-FIX-02.md)；[acceptance-report.md](acceptance-report.md)
- 生产 Python 环境：使用已知虚拟环境 `/opt/pocket48-mobile/.venv`（不假设 `/opt/pocket48/source/.venv` 存在）；系统运维模板由 `install_mobile_ops.py --venv-dir /opt/pocket48-mobile/.venv` 渲染。
- 边界：所有生产操作（部署、Nginx/DNS/证书、真实通知、生产数据访问、付费调用）需所有者另行授权；当前仅在隔离环境验证。禁止把旧数据库直接覆盖正在运行的生产库；不将 Caddy 替换为 Nginx，也不将当前生产迁移到历史 Caddy 蓝绿架构。

## 1. 当前生产架构基线（腾讯云轻量 · Mobile API + Nginx）

| 项 | 当前生产配置 |
| --- | --- |
| 云/系统/资源 | 腾讯云 Ubuntu 24.04，2 vCPU / 4 GB / 70 GB，6 Mbps |
| 生产域名 / 反代 | `api.snh48stats.top`；现有 Nginx（`/etc/nginx/conf.d/pocket48-api.conf`，证书 `/etc/nginx/ssl/pocket48-api/`） |
| API / Worker | 独立 `pocket48-mobile-api.service`（127.0.0.1:18082，`worker_enabled=false`）与 `pocket48-mobile-worker.service`（单实例） |
| 目录 | 根 `/opt/pocket48-mobile`；源码 `/opt/pocket48/source`；Release `/opt/pocket48-mobile/releases/` |
| 配置/数据/备份/运行 | `/etc/pocket48-mobile/app.env`（`DATA_DIR`+`DATABASE_NAME` 决定实际库文件，不猜测）；`/var/lib/pocket48-mobile`；`/var/backups/pocket48-mobile`；`/run/pocket48-mobile` |
| 服务账户 | `pocket48` |
| 付费基线 | `MOBILE_ANALYSIS_ENABLED=false`、`MOBILE_HIGHLIGHTS_ENABLED=false`、`MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false`、`MOBILE_UPLOAD_ONLY_ENABLED=true`、`MOBILE_SINGLE_JOB_GATE_ENABLED=true` |
| 历史记录 | 已部署历史 Release `c3fc00c...` 仅为记录；实际当前 Release 必须由 systemd drop-in/WorkingDirectory 只读预检确认，不宣称仍为最新 |

历史 Caddy 蓝绿（`deploy/Caddyfile`、`pocket48-web@.service`、`scripts/install-server.sh`）仅作为 legacy profile 保留；不得用于当前生产。不要对当前生产执行 `install-server.sh` 或修改其他服务/Nginx。

## 2. 域名、预检与部署后检查

- 唯一域名来源 Backend `deploy/domain.env`（`api.snh48stats.top`）；`python3 scripts/check_deployment_config.py` 检查一致性；旧 `p48.ruokezhang.com` 仅历史/水印保留。
- 只读预检（不写文件、不打印密钥）：

```bash
sudo -u pocket48 /opt/pocket48-mobile/.venv/bin/python \
  /opt/pocket48/source/scripts/mobile_prod_preflight.py --json
```

检查：app.env 可读与真实 DB 路径、SQLite quick_check/迁移、付费门禁、systemd 解析当前 Release 与可执行文件、API/Worker 独立状态、Worker 心跳/ready、`/healthz`（HTTPS/TLS、`status=ok`、`missing_configuration=[]`、`worker_enabled=false`、release 与当前 Release 一致）、Nginx 配置/证书有效期、备份标记/时效、恢复安全门禁、外部 watchdog 状态（未配置标记 `not_configured_pending_authorization`）。

- 部署后严格检查：

```bash
sudo -u pocket48 /opt/pocket48-mobile/.venv/bin/python \
  /opt/pocket48/source/scripts/check_mobile_deploy.py \
  --expected-release <SHA> --json
```

## 3. 监控与告警

- 交付：`scripts/install_mobile_ops.py`（按当前 Release 渲染 `pocket48-ops-monitor-mobile.{service,timer}`、`pocket48-ops-deadman-mobile.{service,timer}`、`pocket48-mobile-backup.{service,timer}`，安装 `/usr/local/lib/pocket48-mobile/backup-sqlite.sh`+`backup_sqlite.py`，缺失时复制 `/etc/pocket48-mobile/ops-monitor.env`）。默认不启用 timer。
- `deploy/production-mobile/ops-monitor-mobile.env.example` 通过环境变量配置：接收端 webhook URL/Header/Token、owner 占位、metrics token、证书/内存/备份哈希/阈值；不写入仓库真实值。
- 信号覆盖：API 可用性/服务状态/`worker_enabled=false` 角色/release 一致性、延迟/5xx/4xx、独立 Worker 状态与心跳（区分空闲/维护抑制/失联/状态未知）、队列积压、SQLite/WAL、磁盘、备份时效与 SHA-256 周期复核、AI UNKNOWN/预算账本/使用率/日费用异常、内存压力（连续样本）/OOM/API+Worker RSS、TLS 证书 30/14/7 天分级与域名匹配（保持 TLS 校验）、监控自身中断/状态损坏/恢复安全门禁、独立 dead-man。
- 告警生命周期：P0/P1/P2 分级、按级别重发间隔去重、恢复通知、维护抑制（P0 永不静默）、发送失败退避重试与脱敏死信、payload/state/日志脱敏；未配置接收端仅写 journald 并标 `not_configured`，不算生产送达。
- 监控自身失联：`monitor_interrupted`/`monitor_state_corrupt` + 独立 `pocket48-ops-deadman-mobile.timer` 检测本机主 timer 停摆；整机失联需外部 watchdog（`OPS_EXTERNAL_WATCHDOG_PING_URL` 为空时标记待授权，不宣称完整覆盖）。
- 启用（所有者授权后）：编辑 `/etc/pocket48-mobile/ops-monitor.env`，在 `app.env` 设置 `OPS_METRICS_ENABLED=true` 与同值 `OPS_METRICS_TOKEN`，`systemctl daemon-reload && systemctl enable --now pocket48-ops-monitor-mobile.timer pocket48-ops-deadman-mobile.timer pocket48-mobile-backup.timer`。
- **待所有者确认**：真实负责人/值班升级、真实接收渠道、生产送达验证、阈值标定、外部 watchdog 渠道。

## 4. 备份与恢复安全（REVIEW-FIX-01）

### 4.1 备份

- 位置 `/var/backups/pocket48-mobile/pocket48-<UTC>.sqlite3` + `last-success.json`（含 `finished_ms/filename/size_bytes/sha256/integrity`）；每日 03:30 Asia/Shanghai；保留 14 天。
- 脚本：`/usr/local/lib/pocket48-mobile/backup-sqlite.sh` → `backup_sqlite.py`；SQLite 在线备份（WAL 一致）→ 完整性/外键校验 → SHA-256 → 0600 → 原子替换 → 成功标记；失败非零退出且不更新标记；共享操作锁与恢复/部署互斥；mobile 无 `DATA_DIR`/`DATABASE_NAME` 时 fail closed 不猜库名。
- 手动校验：

```bash
BACKUP=/var/backups/pocket48-mobile/<filename>
MIGRATIONS=/opt/pocket48-mobile/releases/<sha>/src/pocket48_summarizer/migrations
sudo /opt/pocket48-mobile/.venv/bin/python /opt/pocket48/source/scripts/ops_restore.py verify \
  --backup "$BACKUP" --migrations-dir "$MIGRATIONS" --json
```

### 4.2 生产恢复（fail-closed）

触发：DB 损坏/完整性失败、迁移失败无法启动、回滚目标 schema 不兼容需回退备份点、所有者批准演练。决策人：项目所有者/指定运维负责人（**待所有者指定**）。

安全模型：
1. 目标分类：受保护生产路径（内置 `/var/lib/pocket48-mobile`、`/var/lib/pocket48-summarizer`、解析出的实际 DB、符号链接/硬链接 inode 别名、附加保护路径）→ production；显式 `--isolate` 且不命中保护路径 → isolated；其余 unknown 拒绝。`--isolate` 不能覆盖生产；`--production-db` 仅追加保护不能替换内置保护。
2. 生产恢复必须 `--confirm-production`；全部写入方单元（API/Worker/备份 service+timer，legacy 对应单元）必须确认 `LoadState=loaded & ActiveState=inactive & SubState=dead & MainPID=0`；active/activating/deactivating/reloading/failed/not-found/query_failed/timeout/permission_denied/systemd 不可用全部拒绝；扫描 `/proc/*/fd` 拒绝仍有进程持有 DB/WAL/SHM。
3. 独占维护锁 `<runtime>/ops-operation.lock`；维护标记 `ops-restore-maintenance` + `worker-maintenance`；中断/失败 journal `ops-restore-in-progress.json`（需 `--acknowledge-interrupted` 才能继续）。
4. 保留现场目录 `pre-restore-<UTC>-<id>/`：当前库快照或损坏库原始主库+`-wal`/`-shm`、`restore-audit.json`、`restore-result.json`。
5. 差异审计：对比当前库与备份的预算/调用（settled/calling/unknown/金额）、一次性授权转换、任务/阶段/remote_id、结果、对账审计、上传/OSS 引用与删除状态；报告只含计数/状态转换，不泄露 key/对象/请求 ID/用户内容；声明供应商账单/OSS 存在性未本地核验。当前库损坏→UNKNOWN，不视为无差异。
6. 默认阻止：存在外部副作用差异或当前库不可读时普通生产恢复拒绝；灾难恢复必须 `--disaster-recovery --authorization-reference <审批号> --recovery-plan <说明>`；在目标旁写持久安全门禁 `restore-safety-gate.json`（独立于 DB，历史恢复不能回退）。**外部状态未核实**（`external_unverified`: 供应商账单/OSS 对象/远端进行中任务、`external_reconciliation_required=true`、`fully_verified=false`）时，本地库无差异也不视为完全通过，生产恢复必须保留持久安全门禁（`reason=external_reconciliation_pending`），付费能力保持关闭；仅显式 `--confirm-external-reconciliation --external-reconciliation-reference <证据号>` 且本地无差异/无灾难时避免新门禁。门禁生效时应用强制关闭付费分析/高光/重分析（`503 restore_safety_gate`），Worker 不 claim/不清理/不调用供应商，重启不自动解除；须人工完成外部对账（供应商账单/OSS 对象/一次性授权/未决任务）并留存证据后**显式删除门禁**。
6.1 写入方停止检查中的 `/proc/*/fd` 扫描：ENOENT/ESRCH（确认进程已退出）可忽略；EACCES、EPERM、I/O 等无法确认错误按 `proc_unverifiable` 拒绝恢复。
7. 暂存副本二次校验 → `calling` 预算冻结为 `unknown`（不释放 UNKNOWN、不重复扣费、重复恢复幂等）→ 保留原 UID/GID 与安全权限（0600/0640，不 777）并校验服务账户对父目录执行+目标读写 → 旧 `-wal`/`-shm` 复制现场后移出目标 → 原子替换+fsync → 切换后再次校验完整性/写入方/权限。
8. 失败区分 `pre_switch_failed`（原库未改）/`switched_post_validation_failed`（已切换但校验失败）/`unknown`；切换后失败不声称原库未改，保留维护标记/门禁、服务停止；禁止自动回退更早备份。

命令（获批后、维护窗口）：

```bash
# 1) 备份配置（不打印密钥）
sudo install -d -m 0700 /var/backups/pocket48-mobile/env-<ts>
sudo cp -a /etc/pocket48-mobile/app.env /etc/pocket48-mobile/ops-monitor.env \
  /var/backups/pocket48-mobile/env-<ts>/ 2>/dev/null || true
sudo chmod -R 600 /var/backups/pocket48-mobile/env-<ts>
# 2) 停止写入方
sudo systemctl stop pocket48-mobile-worker.service pocket48-mobile-api.service \
  pocket48-mobile-backup.timer pocket48-mobile-backup.service
# 3) 普通恢复（本地无差异、当前库可读；外部状态未核实时仍保留持久安全门禁）
sudo /opt/pocket48-mobile/.venv/bin/python /opt/pocket48/source/scripts/ops_restore.py restore \
  --profile mobile --backup "$BACKUP" \
  --target /var/lib/pocket48-mobile/<实际数据库文件名> \
  --migrations-dir "$MIGRATIONS" --replace --confirm-production --json
# 外部账单/OSS/在途任务已人工对账并留存证据时，可额外传入：
#   --confirm-external-reconciliation --external-reconciliation-reference "<对账证据号>"
# 4) 存在差异/当前库损坏时（另需所有者授权）
sudo /opt/pocket48-mobile/.venv/bin/python /opt/pocket48/source/scripts/ops_restore.py restore \
  --profile mobile --backup "$BACKUP" \
  --target /var/lib/pocket48-mobile/<实际数据库文件名> \
  --migrations-dir "$MIGRATIONS" --replace --confirm-production \
  --disaster-recovery --authorization-reference "<审批号>" \
  --recovery-plan "<外部对账与恢复计划>" --json
# 5) 启动并检查
sudo systemctl start pocket48-mobile-api.service pocket48-mobile-worker.service
sudo /opt/pocket48-mobile/.venv/bin/python /opt/pocket48/source/scripts/check_mobile_deploy.py --expected-release <sha> --json
```

停止条件：目标无法分类/生产未确认、写入方非确认停止或 systemd 未知、进程占用 DB、迁移不兼容、完整性/预算账本/权限/WAL/切换失败、锁冲突、门禁写入失败。失败处理：非零退出、按阶段保留现场/门禁/维护标记，不反复覆盖；通知所有者。

失败后检查：`/healthz` 200/status/release/missing_configuration/worker_enabled=false；verify 完整性/外键/迁移；预算账本一致、UNKNOWN 未释放、`calling->unknown`、授权未被误重置/消耗；门禁告警可见；单 Worker 锁有效；日志脱敏；记录 RPO/耗时。隔离实测耗时（不代表生产数据量）：备份约 638.5ms、校验 11.5ms、恢复 18.7ms（首轮演练；REVIEW-FIX-01 扩展演练见证据 JSON）。

## 5. 应用 Release 回滚（与数据库恢复分离）

```bash
sudo /opt/pocket48-mobile/.venv/bin/python /opt/pocket48/source/scripts/rollback_mobile_release.py \
  --target-release /opt/pocket48-mobile/releases/<previous-compatible-sha> \
  --health-url https://api.snh48stats.top/healthz --confirm --json
```

- 仅回滚应用：保留当前数据库/账本/一次性授权/恢复安全门禁/app.env，先只读校验当前库迁移均为目标 Release 已知迁移；不兼容或 DB 损坏则拒绝并转入 §4 数据库灾难恢复。
- 备份现有 API/Worker drop-in（含 `zz-pocket48-release-path.conf`），写入目标 Release 的 `WorkingDirectory` + 重置 `ExecStart`（替换原 argv 前缀），`daemon-reload` + 重启 API/Worker，核验 `/healthz` release/config/worker_enabled 与 DB/门禁哈希不变。
- 失败恢复备份 drop-in 并重启原服务，报告 `failed_rollback_restored`/`failed_rollback_unknown`。决策人：项目所有者/指定发布决策人（待所有者指定）。

## 6. 运维配置增量安装与撤销

```bash
sudo /opt/pocket48-mobile/.venv/bin/python /opt/pocket48/source/scripts/install_mobile_ops.py \
  --release-dir /opt/pocket48-mobile/releases/<sha> --dry-run
sudo /opt/pocket48-mobile/.venv/bin/python /opt/pocket48/source/scripts/install_mobile_ops.py \
  --release-dir /opt/pocket48-mobile/releases/<sha>
sudo /opt/pocket48-mobile/.venv/bin/python /opt/pocket48/source/scripts/install_mobile_ops.py \
  --rollback /var/backups/pocket48-mobile/ops-install-<ts>
sudo /opt/pocket48-mobile/.venv/bin/python /opt/pocket48/source/scripts/install_mobile_ops.py --uninstall
```

仅写本套运维文件，验证目标 Release SHA 与可执行文件，幂等 `unchanged`，失败自动回滚，不打印密钥，不改 Nginx/其他 systemd 服务；撤销/卸载保留 `ops-monitor.env` 与监控状态供审计。

## 7. 未验证/待授权（保持发布阻塞）

- 生产只读预检（实际库名/当前运行 Release/systemd drop-in/Nginx/cert/环境变量）。
- 生产真实通知发送与恢复通知送达、真实负责人/值班升级；阈值标定。
- 生产恢复/应用 Release 回滚/真实备份恢复/OSS 恢复/外部账单与对象对账；真实 root 下 `pocket48` 账号权限实测。
- 外部 watchdog 渠道（整机失联）；`pocket48-ops-monitor-mobile.timer`/deadman/backup timer 生产启用。
- #116 正式签名、设备矩阵等非本轮范围发布阻塞；正式发布结论仍为 **BLOCKED**。
