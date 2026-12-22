# 发布回滚方案（UE 最终验收版）

- 基线：Android `main` @ `4b43a86`；Backend `main` @ `c3fc00c`（生产 `/healthz` 返回同版本）。
- 状态：**方案已准备，未执行任何生产回滚；回滚验证门禁为 PARTIAL / FAIL（未通过）**。
- 详细步骤沿用：[../ROLLBACK-PLAN.md](../ROLLBACK-PLAN.md)、[../BACKUP-RESTORE-REPORT.md](../BACKUP-RESTORE-REPORT.md)、[../PRODUCTION-DEPLOYMENT-PLAN.md](../PRODUCTION-DEPLOYMENT-PLAN.md)；本文只记录当前发布状态、增量差异与验收结论，不复制全文。

## 1. 当前发布状态对回滚的影响

| 对象 | 当前状态 | 回滚前提/说明 |
| --- | --- | --- |
| Android 正式版 | **未发布**（无签名 Release、无 Tag、无应用商店分发） | 当前无已发布版本可回滚；正式签名 RC 构建被 #116 阻止。需先完成签名与 RC 验收，才能定义商店/分发渠道回滚 |
| Backend 生产 API | 生产 `https://api.snh48stats.top/healthz` 返回 `release=c3fc00c`，等于当前 main | 本次无 Backend 代码增量，**无需执行生产部署/迁移**；若后续发布新提交，沿用现有蓝绿部署与回滚脚本 |
| 生产数据库 | 归档记录迁移 001–045 已应用（AI-CLOSEOUT §12） | 迁移 045 仅新增 `mobile_uploads.cleanup_recheck` 列并修正旧数据，SQLite 加列向后兼容；代码回滚到上一 release 静态评估不需同时回滚 schema（发布前仍需在预发/只读副本复核） |
| 生产域名/配置 | 实际移动 API `api.snh48stats.top`；Backend 部署文档/工作流仍含旧 `p48.ruokezhang.com`（#159） | 回滚/健康检查必须使用经所有者确认的实际生产域名；先解决 #159，避免脚本检查错误地址 |

## 2. 回滚触发与决策

沿用 [../ROLLBACK-PLAN.md](../ROLLBACK-PLAN.md) §3 分级（P0/P1/P2）。当前缺口：

- **回滚决策人、实施人、值班人、通知渠道未指定**（Phase 10.5 综合验收第 10 项 FAIL；本轮仍未指定）。
- 生产监控/告警缺失（#160），无法自动发现 5xx/Worker/费用/备份异常并触发回滚。
- 未获得所有者授权前，不执行任何生产回滚/恢复。

## 3. 回滚操作路径（获批后执行，详见原方案）

### 3.1 Backend 代码回滚（蓝绿）

- 前置：确认上一可用 release 目录存在、与当前数据库 schema 兼容、备份 `/etc/pocket48-summarizer/app.env` 与 `web-*.env`（不打印密钥）、确认 `active-slot`/`previous-slot` 与 Worker 软链。
- 执行：Backend 仓库 `scripts/rollback-release.sh`（CI 执行 `bash -n`；脚本行为见原 [ROLLBACK-PLAN.md](../ROLLBACK-PLAN.md) §4：校验 root → 锁 → 切槽 → 排水剪贴/导出/AI 封面任务 → 启动目标槽并 `health_check_slot` → 切 Caddy upstream → 公网健康检查 → 停旧槽 → 切 Worker/voice-monitor；失败自动回切）。
- 验证：`GET https://api.snh48stats.top/healthz` 期望 `status=ok`、`release=<上一 release commit>`、`missing_configuration=[]`；API 槽位与 Worker 指向同一 release；关键只读业务 smoke；不调用付费任务。
- 注意：脚本/文档中的旧域名 `p48.ruokezhang.com` 需按 #159 核对后再用于健康检查。

### 3.2 数据库恢复（仅在迁移不兼容/损坏时，需所有者批准）

- 停止写入方（Worker/Web/voice-monitor）→ 保留故障现场副本 → 只读校验备份 `integrity_check`/`foreign_key_check`/`schema_migrations` → 原子替换主库（不复制 `-wal`/`-shm`）→ 启动旧 release → 健康检查与数据一致性 → 记录 RPO/丢失数据范围。
- **不得擅自执行不可逆数据库迁移或恢复**；当前生产库真实备份/恢复未独立核验（BLOCKED）。
- 恢复后检查 `mobile_budget`/`mobile_g4b_authorization` 状态，防止 UNKNOWN 被误释放或重复计费。

### 3.3 Android 回滚（待正式签名发布后）

- 因当前无正式发布，暂无商店/分发渠道回滚对象；正式发布后需定义：
  - 暂停分发/回退上一商店版本/下架；
  - 新版本写入的草稿/模板/偏好需保证旧版本可安全读取（当前 `ProjectDraftStoreCompatTest`/`ProjectDraftStoreRecoveryTest` 证明旧数据向前兼容；**新版本→旧版本降级兼容 NOT TESTED**）；
  - 回滚前确认已导出 MP4/相册文件不因版本回退被删除；
  - 签名密钥泄露应急由所有者决定吊销/更换，禁止擅自修改签名配置。

## 4. 回滚验证状态

| 验证项 | 状态 | 证据/说明 |
| --- | --- | --- |
| SQLite 备份→还原→全表校验→应用初始化→健康检查（隔离环境） | PASS（历史） | Phase 10.5 [BACKUP-RESTORE-REPORT.md](../BACKUP-RESTORE-REPORT.md)（2026-12-20，隔离目录，未访问生产）；快照为 2026-12-20，之后新增迁移 045，未对含 045 的生产真实备份重跑演练 |
| 蓝绿回滚脚本静态审计/CI 语法 | PASS | `scripts/rollback-release.sh` 存在；Backend CI #20 执行 `bash -n` 通过 |
| 蓝绿回滚生产/预发演练 | **NOT TESTED** | 无生产 SSH/授权；未在预发环境演练 |
| 生产真实备份恢复 | **NOT TESTED / BLOCKED** | 无法确认生产备份文件存在与可用 |
| 生产回滚决策人/通知渠道 | **FAIL** | 未指定 |
| Android 商店版本回退 | **NOT TESTED / N/A** | 无正式签名发布 |
| OSS 对象恢复 | **NOT TESTED** | 未配置/未验证对象版本控制或备份 |

## 5. 回滚后健康检查清单（获批执行后使用）

1. `GET https://api.snh48stats.top/healthz` → 200、`status=ok`、`release` 等于预期回滚目标、`missing_configuration=[]`。
2. API 槽位、Caddy upstream、`pocket48-worker`、`pocket48-voice-monitor`、备份 timer 状态正常（需 SSH）。
3. 只读检查数据库 `PRAGMA integrity_check` / `schema_migrations` 与预期一致；若做过恢复，核对备份时间点。
4. 移动端登录/capabilities/只读结果读取 smoke（不发起真实付费任务）；确认付费开关仍关闭、单任务授权未重置。
5. 日志无密钥/签名 URL 泄露；5xx/延迟/磁盘/Worker/备份指标正常（若监控已落地）。
6. 记录事件时间线、影响、根因、回滚路径、数据丢失范围与后续复盘负责人。

## 6. 结论

**回滚门禁：FAIL（未通过）**——方案与脚本存在且隔离备份恢复演练有历史 PASS，但生产蓝绿回滚未演练、生产真实备份/恢复未核验、决策人与通知渠道未指定、Android 正式发布尚未发生。作为发布准备交付，本方案已更新至当前 main `4b43a86` / Backend `c3fc00c` 状态；不执行任何回滚/生产操作。
