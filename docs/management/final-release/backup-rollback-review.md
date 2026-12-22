# Gate 09：备份、恢复与回滚能力

- 审计基线：Android `3247cb4`；Backend `f6ba90f`（生产 `c3fc00c`）
- 证据：[release/BACKUP-RESTORE-REPORT.md](../release/BACKUP-RESTORE-REPORT.md)、[release/ROLLBACK-PLAN.md](../release/ROLLBACK-PLAN.md)、[release/ue-final/rollback-plan.md](../release/ue-final/rollback-plan.md)、Backend main `scripts/backup-sqlite.sh`、`scripts/rollback-release.sh`、`deploy/systemd/pocket48-summarizer-backup.{service,timer}`、RELEASE-03 PR #8 报告（分支，未合并）、[evidence/git/repo-state.txt](evidence/git/repo-state.txt)

## 1. 备份能力（main）

| 项 | 现状（Backend main） | 结论 |
| --- | --- | --- |
| 备份脚本 | `scripts/backup-sqlite.sh`：`sqlite3 .timeout 10000 .backup` 临时文件 → `chmod 600` → 原子 `mv` → 保留 14 天 | PASS（基础） |
| 完整性/外键校验 | main 脚本无 `.backup` 后 integrity/FK 校验、无 `last-success.json` 标记（PR #8 增强，未合并） | 缺口（main） |
| 定时器 | `deploy/systemd/pocket48-summarizer-backup.timer` 每日 03:30（Asia/Shanghai）、`Persistent`、service `UMask=0077`（静态审计） | PASS（静态）；生产实际 timer 执行记录 NOT TESTED |
| 备份失败/缺失告警 | main 无告警（PR #8 才监控）；无生产 timer 日志访问 | **FAIL** |
| 生产真实备份文件 | `/var/backups/pocket48-summarizer/` 无 SSH/只读访问；备份存在性/时间/大小/权限/完整性均未核验 | **NOT TESTED / BLOCKED** |
| OSS 对象备份/版本 | 无生产 OSS 访问；未验证对象版本控制/恢复 | **NOT TESTED** |
| 恢复演练（隔离） | Phase 10.5：隔离 SQLite 备份→恢复→全表校验一致→应用初始化→`/healthz` 200（历史基线，未含迁移 045）；PR #8（未合并）：含 WAL 已提交数据、迁移 001–045、损坏/迁移不兼容/恢复失败拒绝、预算账本一致性、独占锁/中断 journal 等隔离演练 | PASS（隔离/历史）；**生产真实数据恢复未演练** |

## 2. 回滚能力

| 项 | 状态 | 说明 |
| --- | --- | --- |
| Backend 蓝绿回滚脚本（main） | 存在，CI `bash -n` 通过 | `scripts/rollback-release.sh`：root 校验、flock 锁、切槽、排水任务、健康检查、切 Caddy、失败自动回切；改动见 [ROLLBACK-PLAN.md](../release/ROLLBACK-PLAN.md) |
| 生产/预发蓝绿回滚演练 | **NOT TESTED** | 未获授权执行生产回滚；PR #8 隔离演练仅模拟成功/失败槽切换与旧 release 启动检查，未在真实/预发环境演练 |
| 回滚决策人/实施人/值班/通知 | **FAIL（未指定）** | 需所有者在 [owner-decisions.md](owner-decisions.md) 指定 |
| 回滚后不重复付费任务 | PASS（隔离/代码） | PR #8 隔离演练验证 `calling` 预算冻结为 `unknown`、重复重启幂等、未决任务保留、不自动释放；生产真实账本未读取；付费能力关闭 |
| 数据库恢复安全门禁 | PR #8（未合并） | 恢复前校验迁移/状态/进程占用/持久 `restore-safety-gate` 防回退付费能力；main 仅有基础恢复流程与方案；生产未执行 |
| Android 回滚/热修 | 方案存在，未验证 | 当前无正式发布、无正式 RC、无商店版本可回退；相同正式签名热修兼容流程、降级数据兼容（新→旧）NOT TESTED；方案见 [ue-final/rollback-plan.md](../release/ue-final/rollback-plan.md) 与本目录 [release-checklist.md](release-checklist.md) |
| 回滚后检查项 | 文档已列 | `/healthz` 版本/状态、槽位/Worker/备份、只读业务 smoke、付费开关关闭、日志脱敏；需获批后执行 |

## 3. 备份/回滚门禁核对（对照要求 1–12）

| 要求 | 状态 | 说明 |
| --- | --- | --- |
| 1 告警接收人明确 | FAIL | 未指定 |
| 2 通知渠道配置 | FAIL | 未配置 |
| 3 实际告警送达证据 | FAIL | 仅本地模拟接收端 |
| 4 去重及恢复有效 | PASS（隔离实现）/ NOT TESTED（生产） | PR #8 隔离演练 + 单测；未合并/未生产 |
| 5 值守及升级流程明确 | FAIL | 未指定 |
| 6 生产备份策略明确 | PASS（脚本/定时器静态） | main 每日备份 + 14 天保留；PR #8 增强 |
| 7 备份可恢复 | PASS（隔离历史）/ NOT TESTED（生产） | 隔离演练 PASS；生产备份未核验 |
| 8 最新迁移后数据库已验证 | NOT TESTED（生产） | 隔离 001–045 演练在 PR #8；生产 DB 无访问 |
| 9 后端回滚流程已演练 | FAIL | 生产/预发未演练；仅脚本静态/CI 语法 + PR #8 隔离模拟 |
| 10 Android 回退/紧急修复可执行 | BLOCKED/NOT TESTED | 无正式发布制品；方案已准备，待签名后落地 |
| 11 回滚决策人指定 | FAIL | 未指定 |
| 12 回滚后不重复付费任务 | PASS（隔离/设计） | 预算冻结 unknown、不自动释放、重复重启幂等；生产未验 |

## 4. 判定：Gate 09（备份/回滚部分）FAIL

备份脚本与定时器、回滚脚本/方案已存在，隔离演练覆盖较多故障场景（含 PR #8 未合并增强）；但**生产备份未核验、生产/预发备份恢复与蓝绿回滚未演练、告警负责人/回滚决策人/通知渠道未指定、监控未落地**。隔离演练不得替代生产验证；不接受以历史 Phase 10.5 本地快照演练替代发布门禁。
