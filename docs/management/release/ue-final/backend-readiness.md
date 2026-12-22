# 后端生产准备审计

- 审计日期：2026-12-22（Asia/Shanghai）
- Backend 仓库：`billjyc/pocket48-summarizer`，`main` @ `c3fc00cff425fc5e8b0c3595d3876caaf3b83ad6`（本地与 `origin/main` 一致，工作区干净）。
- 关联历史报告：[PRODUCTION-READINESS-REPORT.md](../PRODUCTION-READINESS-REPORT.md)、[PRODUCTION-DEPLOYMENT-PLAN.md](../PRODUCTION-DEPLOYMENT-PLAN.md)、[ROLLBACK-PLAN.md](../ROLLBACK-PLAN.md)、[BACKUP-RESTORE-REPORT.md](../BACKUP-RESTORE-REPORT.md)、[MONITORING-AND-ALERTING.md](../MONITORING-AND-ALERTING.md)、[AI-CLOSEOUT-acceptance-report.md](../../ai-int/AI-CLOSEOUT-acceptance-report.md) §12、[release-01/acceptance-report.md](../../release-01/acceptance-report.md)。
- 审计边界：只做代码/CI/公开健康端点只读检查；**未登录生产服务器、未修改任何生产配置/数据库/OSS、未调用付费服务**。

## 1. 基线、CI 与健康状态

| 检查项 | 状态 | 证据/说明 |
| --- | --- | --- |
| Backend main 最新 CI | PASS | GitHub Actions CI run **#20**（`head_sha=c3fc00c`）**success**，2026-12-20T13:25:13Z；工作流执行 `verify-color-emoji.py`、`pytest -q`、`compileall`、JS 语法检查、部署脚本 `bash -n`、关键 systemd/配置存在性检查 |
| 本地主分支一致性 | PASS | 本地 `main` == `origin/main` == `c3fc00c`；仓库干净 |
| 生产 API 健康状态（公开只读） | PASS | `GET https://api.snh48stats.top/healthz` → HTTP 200：`{"status":"ok","release":"c3fc00cff425fc5e8b0c3595d3876caaf3b83ad6","worker_enabled":false,"missing_configuration":[],"emoji_font":"Noto Color Emoji"}`；生产 API 版本与 main 一致 |
| Worker 状态 | NOT TESTED（无生产访问） | `worker_enabled=false` 是蓝绿架构 API 进程设计，不代表独立 `pocket48-worker` 状态；AI-CLOSEOUT §12/RELEASE-01 负责人归档称正式 API 与独立 Worker 正常运行（2026-12-20），本轮无法独立核验进程/心跳/就绪文件/队列 |
| 生产配置 | NOT TESTED / BLOCKED | `/etc/pocket48-summarizer/*.env` 不可读；无法核验移动端开关、OSS/DashScope/LLM 配置、`TRUSTED_HOSTS`、`TRUSTED_PROXY_IPS` 等实际值 |
| 旧域名与部署文档一致性 | **FAIL（#159）** | Backend 仓库 `deploy/README.md`、`deploy/Caddyfile`、`deploy/app.env.example`、`.github/workflows/deploy-production.yml` 仍指向 `p48.ruokezhang.com`；本机 DNS 仍解析到旧 IP，HTTPS 8s 超时；当前实际移动生产 API 为 `api.snh48stats.top`（health 200，release `c3fc00c`）。已创建 Issue #159 |

## 2. OSS、RAM 最小权限与对象清理

| 检查项 | 状态 | 证据/说明 |
| --- | --- | --- |
| 移动端对象前缀隔离（代码/测试） | PASS | 移动上传固定前缀 `mobile/v1/audio/`，`sign/head/delete/sign_read` 前缀校验；`deploy/mobile-integration.env.example` 说明需独立私有 Bucket 或限定前缀 RAM 策略 |
| 生产 RAM 最小权限 | **NOT TESTED / BLOCKED** | Phase 10.5 报告记录测试环境主账号 AccessKey 风险接受（Issue #50 已按测试环境风险例外关闭），明确不自动扩展到生产；无生产只读凭据，无法核验当前生产 AccessKey 是否已切换为最小权限 RAM 用户、Bucket 私有策略、前缀权限、生命周期规则 |
| 对象清理逻辑 | PASS（代码/隔离） | Backend 测试覆盖清理、迟到 PUT 复查停止调度、normalizing 失败清理；AI-CLOSEOUT §12 记录 2026-12-20 OSS 审计 5 条历史记录 deleted、实际对象 0、未知 0；本轮未直接访问 OSS |
| 测试/生产隔离 | NOT TESTED（生产） | 模板提供 `mobile-integration.env.example` 独立数据/端口；生产实际隔离状态未核验 |

## 3. 数据库迁移

| 检查项 | 状态 | 证据/说明 |
| --- | --- | --- |
| 迁移文件完整 | PASS（代码） | `src/pocket48_summarizer/migrations/` 001–045；本次相关：043 预算账本、044 一次性任务门禁、045 上传清理复查 |
| 生产迁移已应用 | PASS（归档，未独立核验） | AI-CLOSEOUT §12/RELEASE-01 负责人归档：正式数据库迁移 045 已成功执行；本轮无生产 DB 访问，无法独立查询 `schema_migrations` |
| 历史差异 `029_asr_provider.sql` | 需关注 | Phase 10.5 报告指出本地生产快照 45 条迁移含 `029_asr_provider.sql`，而当时 main 仅 44 个迁移文件；当前 main 有 001–045 连续文件；生产库实际迁移清单需在获批只读访问后核对，禁止擅自删除生产 schema 记录 |
| 迁移回滚兼容性（045） | PASS（静态评估） | 045 仅 `ALTER TABLE mobile_uploads ADD COLUMN cleanup_recheck ... DEFAULT 0` + 数据修正；SQLite 加列向后兼容，旧 release 读取 `SELECT *`/显式列插入不受影响；发布前仍建议按回滚方案核对旧版本代码 |

## 4. 预算与单任务授权门禁

| 检查项 | 状态 | 证据/说明 |
| --- | --- | --- |
| 代码与测试 | PASS | 迁移 043/044、`MOBILE_BUDGET_CNY`、单次调用保守预留、unknown 冻结、一次性授权门禁；D3-04 Review Fix 01 隔离环境完整 pytest **775 passed / 3 skipped / 0 failed**；AI01–AI20 矩阵 21 行 PASS（预算不足 0 供应商调用、授权消费后 409 `one_job_limit_reached`） |
| 生产状态（归档） | PASS WITH NOTE（未独立读取） | AI-CLOSEOUT §12/RELEASE-01 归档：生产付费分析/高光/重新分析均关闭；单任务授权 consumed；预算上限 5 CNY、已结算 0.069455 CNY、账本未重置；本轮未发起任何付费调用（0 元） |
| 生产实时门禁状态 | NOT TESTED | 无生产 DB/API 凭据；不通过未授权登录/付费请求验证；若未来开付费需另行授权与对账 |

## 5. 备份、恢复与回滚

| 检查项 | 状态 | 证据/说明 |
| --- | --- | --- |
| 备份脚本与定时器 | PASS（静态审计） | `scripts/backup-sqlite.sh`：`.timeout 10000` `.backup`、`chmod 600`、原子 `mv`、保留 14 天；systemd timer 每日 03:30 Asia/Shanghai、`Persistent`、`UMask=0077` |
| 隔离备份恢复演练 | PASS（历史） | Phase 10.5 [BACKUP-RESTORE-REPORT.md](../BACKUP-RESTORE-REPORT.md)：隔离 SQLite 备份→还原→全表校验一致→应用初始化→`/healthz` 200；演练为 2026-12-20 本地快照，未包含后续迁移 045 的生产真实备份 |
| 生产真实备份/恢复 | NOT TESTED / BLOCKED | 无 SSH，无法检查 `/var/backups/pocket48-summarizer/`、最近备份时间、权限、timer 执行记录；未执行生产恢复或 OSS 对象恢复 |
| 回滚脚本与方案 | PASS（静态/CI 语法）；生产演练 NOT TESTED | Backend `scripts/rollback-release.sh` 存在，CI 执行 `bash -n`；Phase 10.5 [ROLLBACK-PLAN.md](../ROLLBACK-PLAN.md) 已审计蓝绿回滚/数据库恢复；生产回滚未演练；回滚决策人/通知渠道未指定 |
| 发布增量需求 | PASS / 无需部署 | 生产 API `/healthz` 的 release 已等于当前 Backend main `c3fc00c`；本次无 Backend 代码变更，不需要生产部署增量。若后续更新，按 [rollback-plan.md](rollback-plan.md) 与既有部署方案执行（需单独授权） |

## 6. 日志、监控与告警

| 检查项 | 状态 | 证据/说明 |
| --- | --- | --- |
| 日志脱敏（代码/测试） | PASS | `logsafe.py` 覆盖签名 URL/Bearer/Authorization/LTAI/sk-/password 等；`tests/test_logsafe.py` 等在 CI 通过；生产日志实际脱敏效果 NOT TESTED（无 SSH） |
| 生产日志可访问性 | NOT TESTED / BLOCKED | 无法读取 journald/轮转/访问日志 |
| 监控指标与告警 | **FAIL（#160）** | 仓库无 `/metrics`、Prometheus/OpenTelemetry/Sentry、告警规则文件、通知渠道实现或告警负责人；`/healthz` 不足以证明 Worker 存活或 5xx/延迟/队列/预算/备份状态。Phase 10.5 [MONITORING-AND-ALERTING.md](../MONITORING-AND-ALERTING.md) 已记录现状 FAIL；本轮复核未见新增实现；已创建 Issue #160 |
| 备份失败告警 | FAIL（同上 #160） | 无备份缺失/失败告警；无法确认生产备份任务健康 |

## 7. API 与 Android 兼容性

| 检查项 | 状态 | 证据/说明 |
| --- | --- | --- |
| 契约一致性 | PASS | `docs/management/d3-04/ai-idempotency-and-billing.md` 静态核对 Android `HttpAiMobileApi` 与后端 `mobile/api.py`（Idempotency-Key、上传/完成/放弃、创建任务、状态/结果只读、重试/取消/高光重分析、scope）；D3-04 Review Fix 01 隔离矩阵真实 FastAPI/Repository/Worker；后端代码本轮未修改 |
| 真实设备 ↔ 生产 API | PASS（历史 G3/G4，2026-12-20） | `aiInt` 构建连接 `https://api.snh48stats.top`：登录、capabilities、上传、创建 1 个真实任务、结果展示、本地剪辑导出；生产 API 版本当时 `3842395`，当前健康端点已为 `c3fc00c`（Backend main） |
| 物理 Android ↔ 本地隔离 API 跨进程 | NOT TESTED | 无 adb reverse 联合脚本；Android 客户端与后端分别以 Mock/隔离矩阵覆盖，未绕过正式 HTTPS/作用域契约 |
| Release 默认 AI 配置 | PASS（静态） | Release `AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED` 默认 false；服务地址由用户配置，无硬编码生产密钥/地址；未验证正式 Release 构建（签名门禁阻止） |

## 8. 结论

- **代码/CI/生产 API 版本**：PASS WITH NOTES（Backend main `c3fc00c`、CI #20 success、生产 `/healthz` 200 且版本一致、隔离 pytest 775 passed/3 skipped/0 failed）。
- **生产运维就绪**：**FAIL / BLOCKED**——生产服务器/Worker/DB/OSS/RAM/备份/日志无独立只读核验；监控告警缺失（#160）；部署文档/工作流域名漂移（#159）；回滚未生产演练、决策人未指定。
- 本轮未修改任何生产配置或服务器；上述 NOT TESTED / BLOCKED 不得表述为通过。
