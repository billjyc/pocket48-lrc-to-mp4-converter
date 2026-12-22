# RELEASE-03 运行手册（Android 视图）

- 生效日期：2026-12-22
- 关联文档：Backend [deploy/OPERATIONS-RUNBOOK.md](https://github.com/billjyc/pocket48-summarizer/blob/release-03/ops-readiness/deploy/OPERATIONS-RUNBOOK.md)（PR #8）；[acceptance-report.md](acceptance-report.md)
- 边界：本手册与所有命令中的生产操作（部署、DNS、真实通知、生产数据访问、付费调用）均需所有者另行授权；当前仅在隔离环境验证。禁止把旧数据库直接覆盖正在运行的生产库。

## 1. 生产域名与配置

- 唯一来源：Backend `deploy/domain.env`（`PUBLIC_DOMAIN=api.snh48stats.top`、`PUBLIC_BASE_URL=https://api.snh48stats.top`）。
- 同步面：`deploy/Caddyfile`、`deploy/app.env.example` / 生产 `TRUSTED_HOSTS`、`scripts/install-server.sh` Caddy drop-in、`scripts/deploy-common.sh` 槽位/公网健康检查、GitHub Actions `deploy-production.yml` 的 `vars.PRODUCTION_URL`、`deploy/README.md`、监控 `OPS_HEALTH_URL`。
- 历史域名 `p48.ruokezhang.com` 仅保留在历史审计/证据与产品水印文案中，不再用于现行部署、健康检查与监控；兼容入口需所有者明确决定。
- 可重复检查：

```bash
cd /opt/pocket48-summarizer  # 或 Backend 工作区
python3 scripts/check_deployment_config.py
curl -fsS --proto '=https' --tlsv1.2 https://api.snh48stats.top/healthz
# 期望：status=ok、release 与 active slot 一致、missing_configuration=[]
```

## 2. 监控与告警

- 采集：`pocket48-ops-monitor` systemd timer 每分钟只读采集；`/metrics` 需 `OPS_METRICS_ENABLED=true` + `OPS_METRICS_TOKEN`（默认关闭）。
- 信号：API 可用性/延迟/5xx/4xx、Worker 心跳/空闲/维护/失联、队列积压、SQLite/WAL、磁盘、备份时效/有效性、AI UNKNOWN/预算账本/使用率/日费用、监控自身中断/状态损坏。
- 阈值/级别/恢复/处置/负责人：见 Backend `deploy/OPERATIONS-RUNBOOK.md` §2；阈值与负责人默认值为**待所有者确认**，不得据此宣称生产已验证。
- 告警去重/恢复/发送失败：按级别间隔去重、条件恢复发送 recovery、发送失败 pending 退避重试（默认 5 次）后进入脱敏死信；未配置 webhook 仅写 journald 并标记 `not_configured`。
- 维护静默：发布/演练前创建 `/run/pocket48-summarizer/ops-maintenance`（或由 deploy 脚本 `worker-maintenance`）；只抑制非 P0 告警，P0 永不静默。
- 启用（所有者授权后）：

```bash
# app.env: OPS_METRICS_ENABLED=true, OPS_METRICS_TOKEN=<随机值>
# /etc/pocket48-summarizer/ops-monitor.env: 同值 OPS_METRICS_TOKEN，
#   OPS_ALERT_WEBHOOK_URL/TOKEN/OWNER，按需调整阈值
sudo systemctl daemon-reload
sudo systemctl enable --now pocket48-ops-monitor.timer
sudo systemctl list-timers pocket48-ops-monitor.timer
sudo -u pocket48 /opt/pocket48-summarizer/.venv/bin/pocket48-ops-monitor --print-summary
```

- 监控自身中断：运行间隔超过 `OPS_MONITOR_MAX_GAP_SECONDS`（默认 180s）触发 `monitor_interrupted`；状态损坏触发 `monitor_state_corrupt`；若 timer 永久停止且不再运行需外部 watchdog/人工检查 `systemctl list-timers`（未配置，待所有者确认）。

## 3. 备份与恢复

- 备份位置：`/var/backups/pocket48-summarizer/pocket48-<UTC>.sqlite3` 与 `last-success.json`（`finished_ms/filename/size_bytes/sha256/integrity`）；保留 14 天；每日 03:30 Asia/Shanghai timer。
- 备份脚本校验：`PRAGMA integrity_check=ok`、`PRAGMA foreign_key_check` 无违规、`0600`、原子改名；失败非零退出且不更新成功标记。
- 触发条件：数据库损坏/完整性失败、迁移失败启动失败、回滚目标与 schema 不兼容需回到备份点、所有者批准的恢复演练。
- 决策人：项目所有者 / 指定运维负责人（**待所有者指定**）。本执行者不擅自执行生产恢复。
- 命令（获批后、维护窗口）：

```bash
# 1) 备份配置（不打印密钥）
sudo install -d -m 0700 /var/backups/pocket48-summarizer/env-<ts>
sudo cp -a /etc/pocket48-summarizer/app.env /etc/pocket48-summarizer/web-*.env \
  /var/backups/pocket48-summarizer/env-<ts>/ 2>/dev/null || true
sudo chmod -R 600 /var/backups/pocket48-summarizer/env-<ts>

# 2) 停止写入方（生产库覆盖保护要求所有服务已停止）
sudo systemctl stop pocket48-worker 'pocket48-web@*' pocket48-voice-monitor

# 3) 验证备份（只读）
BACKUP=/var/backups/pocket48-summarizer/<filename>
sudo python3 /opt/pocket48-summarizer/scripts/ops_restore.py verify \
  --backup "$BACKUP" \
  --migrations-dir /opt/pocket48-summarizer/src/pocket48_summarizer/migrations --json

# 4) 保留故障现场
sudo install -m 600 /var/lib/pocket48-summarizer/pocket48.sqlite3 \
  /var/backups/pocket48-summarizer/pocket48-before-restore-<ts>.sqlite3

# 5) 原子恢复（生产路径需 --confirm-production 且所有服务已停；否则 fail closed）
sudo python3 /opt/pocket48-summarizer/scripts/ops_restore.py restore \
  --backup "$BACKUP" \
  --target /var/lib/pocket48-summarizer/pocket48.sqlite3 \
  --migrations-dir /opt/pocket48-summarizer/src/pocket48_summarizer/migrations \
  --replace --confirm-production --json

# 6) 启动目标 release
sudo systemctl start pocket48-web@<slot> pocket48-worker pocket48-voice-monitor
```

- 停止条件：备份完整性/外键/迁移兼容/预算账本校验失败、生产服务仍在运行或 systemd 状态无法确认、目标磁盘/权限失败。停止后不继续覆盖，保留现场并通知所有者。
- 失败处理：脚本失败非零退出且不修改目标，临时文件自动清理；若替换后启动失败，保留现场、通知所有者，禁止反复覆盖或自动重试。
- 恢复后检查：
  1. `GET https://api.snh48stats.top/healthz` → 200、`status=ok`、`release` 与预期一致、`missing_configuration=[]`；`scripts/check_deployment_config.py` 通过。
  2. 数据库 `PRAGMA integrity_check=ok`、`schema_migrations` 与目标 release 兼容、任务状态保留。
  3. `mobile_budget` 与 `mobile_budget_calls` 一致、`unknown_micros` 未被清零、`mobile_g4b_authorization` 未重置；Worker 重启仅将 `calling` 转 `unknown`，不重复收费、不自动释放。
  4. 仅一个 Worker 实例；`MAINTENANCE_DIR/mobile-worker-instance.lock` 有效。
  5. 日志脱敏、监控无 P0/P1；记录恢复耗时与 RPO。
- 实测耗时（隔离演练，2026-12-22，非生产数据量）：备份 `638.5 ms`、校验 `11.5 ms`、恢复 `18.7 ms`；详见 [release-03-drill.json](evidence/release-03-drill.json)。

## 4. 蓝绿回滚

- 触发条件：新 release 健康检查失败、5xx/延迟异常、迁移/功能回归、Worker 切换失败。
- 决策人：项目所有者 / 指定发布决策人（**待所有者指定**）。
- 备份位置：上一 release 目录 `/opt/pocket48-summarizer-releases/<commit>`（保留最近 3 个）、配置备份目录 `/var/backups/pocket48-summarizer/env-<ts>`。
- 命令：

```bash
# 只读记录
sudo cat /var/lib/pocket48-summarizer/deploy/active-slot /var/lib/pocket48-summarizer/deploy/previous-slot
curl -fsS --proto '=https' --tlsv1.2 https://api.snh48stats.top/healthz
# 执行回滚（脚本内健康检查使用统一域名，失败自动回切/保持原槽）
sudo /opt/pocket48-summarizer/scripts/rollback-release.sh
```

- 停止条件：目标槽健康检查失败、公网健康检查失败、Caddy 校验失败、Worker 排空超时（默认 600s）、数据库迁移不兼容。遇停止条件保持/回切原槽并通知所有者，不继续自动重试。
- 回滚后检查：`/healthz` release 与 active slot 一致；Worker/voice-monitor 指向同一 release；未决任务保留；预算账本一致且 UNKNOWN 未释放；监控无 P0/P1；日志无密钥/签名 URL；记录事件时间线与影响。
- 隔离演练结果：新槽健康检查失败后保持旧槽、旧槽健康检查通过；恢复后旧 release 启动 `/healthz` 200；单 Worker 锁拒绝第二实例；`calling` 预算冻结为 `unknown` 且重复重启幂等；耗时 `1999.0 ms`（隔离 HTTP/TestClient 模拟，不代表生产 systemd/Caddy 实切）。
- Android 回滚：当前无正式签名发布（#116 仍阻塞）；正式发布后需定义暂停分发/回退上一商店版本/下架流程，确认草稿/模板/偏好旧版本可读（新→旧降级兼容仍 NOT TESTED），导出/相册文件不因回退删除。

## 5. 未验证/待授权

- 生产部署、DNS/域名配置变更、Caddy/systemd 重载与真实蓝绿回滚演练。
- 真实告警接收渠道、负责人/值班升级、生产送达验证与阈值标定。
- 生产备份存在性/恢复、OSS 对象恢复、生产数据库/日志/环境变量只读核验。
- Android 正式签名 RC 与设备矩阵（#116/#5）。
