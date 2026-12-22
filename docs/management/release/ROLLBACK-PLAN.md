# 幕刻正式发布 · 回滚方案

日期：2026-12-20（CST）
状态：**方案待所有者批准；隔离演练已由 RELEASE-03 补齐（见 §9 与 [RELEASE-03 报告](../release-03/acceptance-report.md)），生产回滚仍未演练**
关联运行手册：[RELEASE-03 运行手册](../release-03/operations-runbook.md)、[REVIEW-FIX-01](../release-03/REVIEW-FIX-01.md)、Backend `deploy/OPERATIONS-RUNBOOK.md`（PR #8）
> **REVIEW-FIX-01 更新**：当前腾讯云 Mobile API + Nginx 架构的应用 Release 回滚与数据库恢复必须分离：`scripts/rollback_mobile_release.py` 仅切换 API/Worker systemd drop-in 到兼容 Release（保留数据库/账本/一次性授权/恢复安全门禁，先校验 schema 兼容；失败恢复旧 drop-in）；仅 schema 不兼容或数据库损坏时才进入 `scripts/ops_restore.py` 独立灾难恢复（目标分类 fail-closed、写入方严格停止确认、差异审计、持久 `restore-safety-gate.json` 关闭付费能力、人工外部对账后显式解除）。禁止用历史库恢复替代应用回滚或自动回退更早备份；生产未验证，门禁仍 BLOCKED。
关联文档：[PRODUCTION-READINESS-REPORT.md](PRODUCTION-READINESS-REPORT.md)、[PRODUCTION-DEPLOYMENT-PLAN.md](PRODUCTION-DEPLOYMENT-PLAN.md)、[BACKUP-RESTORE-REPORT.md](BACKUP-RESTORE-REPORT.md)

## 1. 回滚原则

- 所有生产变更必须预先具备回滚路径、数据保护、验证步骤与决策人；回滚无法覆盖的风险必须先取得所有者书面接受。
- 优先使用既有蓝绿回滚脚本与 SQLite 在线备份；不引入未验证的新机制。
- 回滚不删除已成功发布给用户的数据/文件，除非所有者明确批准清理生产对象。
- 发生安全泄露（真实密钥、签名文件、客户数据）时先阻断入口（停服务/撤令牌/禁用 RAM 用户），由所有者决定轮换，不由本执行者自动轮换。
- 未获得所有者批准前，不执行任何生产回滚操作。

## 2. 现有回滚能力审计

| 能力 | 实现 | 状态 |
|---|---|---|
| Web 蓝绿回滚 | `scripts/rollback-release.sh`：校验 root → `flock` 部署锁 → 切到 `other_slot` 对应的上一 release 软链 → 安装该 release 单元 → 启用 clip maintenance 并等待 `video_clips`、`video_clip_exports`、`ai_cover_generations` 排空（`CLIP_DRAIN_SECONDS` 默认 600） → 启动目标槽位并 `health_check_slot` 验证 release → 切换 Caddy upstream → 公网健康检查 → 停用原槽位 → 切换 Worker/voice-monitor → 更新状态；失败 `cleanup` 自动切回原槽位并恢复 | 已静态审计；**未在生产演练** |
| 发布失败自动回退 | `scripts/deploy-release.sh` 的 `cleanup`：未提交时切回原槽位 upstream、记录 active-slot、禁用备用槽位、恢复 standby env 备份、清理临时 release 目录 | 已静态审计；未在生产演练 |
| Release 保留 | `prune_old_releases 3`，保留最近 3 个 release 供回滚 | 已审计 |
| 环境文件备份 | 部署/回滚时对 `web-<slot>.env` 做临时备份并在 cleanup 恢复；主 `app.env` 需人工备份 | 需补充主 env 备份步骤 |
| 数据库备份 | `scripts/backup-sqlite.sh`：SQLite `.timeout 10000` `.backup` 到 `/var/backups/pocket48-summarizer/pocket48-<UTC>.sqlite3`，临时文件 chmod 600 后原子 `mv`，删除 14 天前文件；定时器每日 03:30 Asia/Shanghai、`Persistent`、`UMask=0077` | 脚本已审计；生产备份存在性 NOT TESTED |
| 隔离恢复验证 | 本地隔离环境完成备份→还原→全表校验→应用初始化→`/healthz` 200 演练（PASS） | 见 [BACKUP-RESTORE-REPORT.md](BACKUP-RESTORE-REPORT.md) |
| Android 回滚 | 签名 RC 未生成；发布渠道回滚（暂停分发/回退上一个商店版本）未配置 | **BLOCKED** |

## 3. 回滚触发条件与决策

| 级别 | 触发条件 | 处理 | 决策人 |
|---|---|---|---|
| P0 | 生产 API 不可用、`/healthz` 持续失败、公网健康检查失败、数据库损坏/迁移失败导致启动失败、密钥泄露 | 立即停止切流/回滚到上一 release；必要时恢复数据库备份；阻断暴露入口 | 所有者 / 指定发布决策人（待指定） |
| P1 | 5xx 比例显著升高、Worker 不消费/队列积压、任务失败激增、UNKNOWN 任务异常、费用异常增长、日志泄露签名 URL/密钥、备份连续失败 | 评估是否回滚；暂停 Worker/付费门禁；修复或前滚 | 所有者 / 运维负责人（待指定） |
| P2 | 非核心功能异常、单个页面/资源错误 | 热修复或下一个 release，不立即回滚 | 运维负责人 |

**当前未指定回滚决策人、值班人与通知渠道**（综合验收第 10 项 FAIL）。获批执行前必须明确。

## 4. 后端代码回滚步骤（获批后执行）

前置：确认上一 release commit 与当前 release 均在 `/opt/pocket48-summarizer-releases/`；确认上一 release 与当前数据库 schema 兼容；备份当前 `/etc/pocket48-summarizer/app.env` 与 `web-*.env`；通知相关方进入维护窗口。

```bash
# 1) 记录现场（只读，不输出 env 密钥）
systemctl status pocket48-web@blue pocket48-web@green pocket48-worker --no-pager
cat /opt/pocket48-summarizer-slots/blue /opt/pocket48-summarizer-slots/green 2>/dev/null
cat /var/lib/pocket48-summarizer/deploy/active-slot /var/lib/pocket48-summarizer/deploy/previous-slot 2>/dev/null
curl -fsS --proto '=https' --tlsv1.2 https://api.snh48stats.top/healthz

# 2) 备份当前环境文件（600）
install -m 0600 /etc/pocket48-summarizer/app.env /var/backups/pocket48-summarizer/app.env.$(date -u +%Y%m%dT%H%M%SZ)
for f in /etc/pocket48-summarizer/web-blue.env /etc/pocket48-summarizer/web-green.env; do
  [ -f "$f" ] && install -m 0600 "$f" "/var/backups/pocket48-summarizer/$(basename "$f").$(date -u +%Y%m%dT%H%M%SZ)"
done

# 3) 执行蓝绿回滚（切回上一槽位 release）
sudo /opt/pocket48-summarizer/scripts/rollback-release.sh

# 4) 验证
curl -fsS --proto '=https' --tlsv1.2 https://api.snh48stats.top/healthz
systemctl is-active caddy
journalctl -u 'pocket48-web@*' -u pocket48-worker --since -10m --no-pager | tail -100
```

回滚后验收：

- `/healthz` 的 `release` 与 `active-slot` 指向上一 release，`status=ok`，`missing_configuration=[]`。
- 公网首页/静态资源/登录可用；关键接口 smoke 通过。
- Worker、voice-monitor 与 Web 使用同一 release；若 Worker 切换失败，检查日志并恢复上一 Worker 软链。
- 若 `rollback-release.sh` 失败，其 `cleanup` 应保持当前/回切槽位可用；若 Caddy upstream 未恢复，人工检查 `/etc/caddy/pocket48-upstream.caddy` 并 `caddy validate`/reload（需批准）。

## 5. 环境变量与配置回滚

- 从 §4 步骤 2 的备份恢复对应 env 文件并确认 `0640 root:pocket48`（或批准的最小权限）；不得打印内容。
- `deploy-release.sh` 仅管理 `web-<slot>.env` 中的 `APP_PORT`/`APP_RELEASE`/`ENABLE_WORKER`/`ENABLE_CLIPPER`；其余生产配置（OSS、DashScope、LLM、budget、mobile gates）位于 `app.env`，变更需单独备份与回滚。
- 若配置变更导致预算/付费门禁异常：优先关闭付费门禁（`MOBILE_ANALYSIS_ENABLED=false`、`MOBILE_HIGHLIGHTS_ENABLED=false`、`MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false` 等），恢复旧配置并重启 Worker/Web（需批准）。
- 配置回滚后必须验证 `/healthz` 与关键开关状态（不输出密钥值）。

## 6. 数据库回滚与前滚策略

### 6.1 决策

- **代码可回滚、迁移向后兼容**：直接 `rollback-release.sh` 切回上一 release，无需改数据库。
- **迁移不兼容或数据库损坏**：停止 `pocket48-worker` 与 `pocket48-web@*` → 恢复最近可用备份 → 重启旧 release → 校验 → 恢复服务。此路径会**丢失备份时间点之后写入的数据**，必须由所有者批准并记录数据丢失范围。
- **无法安全回滚**：采用前滚修复（新 release 修 bug），保持服务可用；不删除数据。

### 6.2 恢复步骤（获批后）

```bash
# 1) 停止写入方
sudo systemctl stop pocket48-worker 'pocket48-web@*' pocket48-voice-monitor

# 2) 保留故障现场副本
install -m 0600 /var/lib/pocket48-summarizer/pocket48.sqlite3 \
  /var/backups/pocket48-summarizer/pocket48-before-restore-$(date -u +%Y%m%dT%H%M%SZ).sqlite3

# 3) 校验备份可用（只读）
BACKUP=/var/backups/pocket48-summarizer/<选择时间点的备份文件>
sqlite3 "file:$BACKUP?mode=ro" "PRAGMA integrity_check; PRAGMA foreign_key_check;"
sqlite3 "file:$BACKUP?mode=ro" "SELECT COUNT(*) FROM schema_migrations;"

# 4) 原子替换（不复制 -wal/-shm 侧文件）
TMP=/var/lib/pocket48-summarizer/pocket48.sqlite3.restore.tmp
install -m 0600 -o pocket48 -g pocket48 "$BACKUP" "$TMP"
mv -f "$TMP" /var/lib/pocket48-summarizer/pocket48.sqlite3
rm -f /var/lib/pocket48-summarizer/pocket48.sqlite3-wal \
      /var/lib/pocket48-summarizer/pocket48.sqlite3-shm

# 5) 启动旧 release 并校验
sudo systemctl start pocket48-web@<旧槽位>
curl -fsS --proto '=https' --tlsv1.2 https://api.snh48stats.top/healthz
sqlite3 /var/lib/pocket48-summarizer/pocket48.sqlite3 "PRAGMA integrity_check;"
```

注意事项：

- 当前生产库与 main 迁移存在 `029_asr_provider.sql` 差异；恢复前需核对所选备份的迁移清单与目标 release 的预期一致。
- 失败/取消的导出临时文件、未完成 MediaStore 记录、OSS 临时对象按既有清理逻辑处理；不手动删除生产对象，除非所有者批准。
- 恢复后检查 `mobile_budget` / `mobile_g4b_authorization` 等付费门禁状态，防止重复付费或 UNKNOWN 误释放。
- 恢复完成时间与数据丢失范围记录到发布记录。

## 7. OSS 回滚

- **不删除生产对象**作为回滚手段；被覆盖/删除的对象只能依赖 OSS 版本控制或备份恢复（当前未配置/未验证）。
- 若 AccessKey 泄露：由所有者在阿里云控制台禁用/删除泄露的 RAM 用户 AccessKey、检查操作审计并轮换服务器 env；本执行者不自动轮换密钥。
- 若 RAM 最小权限切换导致上传失败：所有者可临时回退旧凭据（风险评估与时限由所有者批准），同时保留审计记录。
- 临时前缀对象依赖生命周期/Worker 清理；不执行手工批量删除。

## 8. Android 回滚

- 当前无签名 RC、无发布渠道，无法执行安装回滚；#116 关闭后需定义：
  - 商店/分发渠道下架或回退上一版本流程。
  - 版本兼容：新版本写入的草稿/模板/偏好需保证旧版本可安全读取，或在回滚说明中告知不兼容范围（目标是不破坏已有模板、草稿及历史作品）。
  - 签名密钥若泄露：所有者决定吊销/更换签名并处理升级路径；禁止擅自修改签名配置。
- 回滚前需验证导出文件与相册文件不因版本回退被删除。

## 9. 回滚演练计划

| 演练 | 环境 | 状态 |
|---|---|---|
| SQLite 备份→还原→全表校验→应用初始化→健康检查 | 本地隔离环境 | **PASS**（2026-12-20，见 [BACKUP-RESTORE-REPORT.md](BACKUP-RESTORE-REPORT.md)）；RELEASE-03 已对 001–045 最新迁移 + WAL 数据重跑并通过，见 [RELEASE-03 证据](../release-03/evidence/release-03-drill.json) |
| RELEASE-03 备份/恢复/回滚隔离演练（WAL、损坏/不兼容/恢复失败拒绝、健康检查失败切回旧槽、单 Worker 锁、calling 预算冻结、恢复后启动） | 本地隔离环境 | **PASS**（2026-12-22，见 [RELEASE-03 报告](../release-03/acceptance-report.md) 与脱敏证据） |
| 蓝绿回滚脚本（含 Caddy 切流与 Worker 切换） | 隔离/预发环境或生产窗口 | **NOT TESTED / BLOCKED**（无生产访问） |
| 数据库从真实生产备份恢复 | 隔离恢复环境 | **NOT TESTED**（需生产备份文件与访问授权） |
| OSS 对象恢复 | 隔离 Bucket | **NOT TESTED** |
| Android 商店版本回退 | 发布渠道 | **NOT TESTED**（无签名发布） |

## 10. 待所有者确认

1. 回滚决策人、实施人、通知渠道与值班机制。
2. 生产服务器访问方式与只读审计窗口。
3. 数据丢失可接受范围（RPO/RTO）与跨地域备份要求。
4. 发生密钥泄露时的责任人、轮换流程与对外沟通口径。
5. 蓝绿回滚与数据库恢复演练的批准窗口。
