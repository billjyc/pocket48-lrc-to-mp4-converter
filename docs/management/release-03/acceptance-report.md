# RELEASE-03 生产部署、监控告警与回滚能力建设 · 验收报告

- 日期：2026-12-22（Asia/Shanghai）
- 关联 Issue：[billjyc/pocket48-lrc-to-mp4-converter#159](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/159)、[billjyc/pocket48-lrc-to-mp4-converter#160](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/160)
- 工作分支：两端 `release-03/ops-readiness`（独立 worktree，未改动其他开发者工作区；未自动合并/关闭 Issue）
- 交付 PR：
  - Android（本仓库）：[billjyc/pocket48-lrc-to-mp4-converter#162](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/162)（文档/验收/证据；仅文档改动）
  - Backend：[billjyc/pocket48-summarizer#8](https://github.com/billjyc/pocket48-summarizer/pull/8)
- 基线 / 最终 SHA：
  - Android：初轮基线 `d83f8054738888d94e13f7ce84e6f8ae49d2deda`；REVIEW-FIX-01 前 HEAD `7949fa0f040186ecc1789b3f4ab816bd2a89ca9d`；已合并同步 `origin/main` `dc5b881...`（RELEASE-04/05）；最终 SHA 见 PR #162 head
  - Backend：初轮基线 `c3fc00cff425fc5e8b0c3595d3876caaf3b83ad6`；REVIEW-FIX-01 前 HEAD `e2831a529917bec002dc49f29ff1861e7ddd4b9a`；已合并同步 `origin/main` `f6ba90f...`（RELEASE-05）；REVIEW-FIX-01 提交 `a8429ec6a066d45fcf948d3fb3161d6c987cc353`
- 边界：全部实现、测试与演练均在隔离环境完成。未执行任何生产部署、DNS/Nginx/证书变更、真实通知、生产数据访问或付费调用；未启用任何推送即修改生产环境的新流程。
- **REVIEW-FIX-01 集中修复已在本报告基础上完成**：详见 [REVIEW-FIX-01.md](REVIEW-FIX-01.md) 与更新后的 [operations-runbook.md](operations-runbook.md)。
- **REVIEW-FIX-02 定向修复已完成**：外部状态未核实时生产恢复保留持久安全门禁、`/proc` 扫描对 EACCES/EPERM/I/O fail-closed、生产虚拟环境统一使用 `/opt/pocket48-mobile/.venv`；详见 [REVIEW-FIX-02.md](REVIEW-FIX-02.md)。Backend 全量测试更新为 **851 passed / 3 skipped / 0 failed**（较上一轮 +4 项定向测试）。生产验证项仍保持 NOT TESTED/待授权，发布结论仍 **BLOCKED**。

## 1. 实现摘要

### #159 统一部署域名

- 搜索两端仓库后确认旧域名 `p48.ruokezhang.com` 用途：① Backend 现行部署配置/健康检查/工作流（已全部改为统一来源）；② Backend 产品导出水印/分享海报（产品品牌历史用途，保留）；③ Android 历史审计/证据与现行发布方案文档（历史记录保留，现行操作文档已同步）；④ 未发现其他现行工作流/脚本依赖。
- 实测生产入口：`GET https://api.snh48stats.top/healthz` → HTTP 200、`release=c3fc00cff425fc5e8b0c3595d3876caaf3b83ad6`、`missing_configuration=[]`；`https://p48.ruokezhang.com/healthz` DNS `47.76.255.186` 超时（10s）。
- 新增 Backend `deploy/domain.env` 作为唯一来源（`api.snh48stats.top`），并统一到 `deploy/Caddyfile`、`deploy/app.env.example`、`scripts/install-server.sh`（Caddy systemd drop-in）、`scripts/deploy-common.sh`（槽位/公网健康检查强制 HTTPS+TLS 证书校验、Host 校验、超时、状态码/release/missing_configuration 严格匹配、失败非零退出）、`scripts/github-actions-deploy-command.sh`、`.github/workflows/deploy-production.yml`（`vars.PRODUCTION_URL` 默认 canonical，HTTPS 校验）、`scripts/traffic_report.py`、`deploy/README.md`。
- 新增 `scripts/check_deployment_config.py` 并接入 CI/发布校验，防止旧域名回流；`scripts/check_deployment_config.py` 本地执行 OK。
- 回滚流程复用 `scripts/deploy-common.sh`，旧域名不再被部署或回滚健康检查使用。

### #160 监控与告警

- Backend 新增只读聚合指标 `GET /metrics`（默认关闭；启用需 `OPS_METRICS_ENABLED=true` + 非空 `OPS_METRICS_TOKEN`，否则启动校验失败；Token 支持 `X-Ops-Token`/Bearer，聚合计数与延迟桶不含路径、查询串、Token 或用户内容）。
- Worker 每 15 秒原子写心跳文件（`worker-heartbeat`/`mobile-worker-heartbeat`，正常退出清理）；监控区分正常空闲、主动关闭/维护（`worker-maintenance`/`ops-maintenance` 抑制非 P0 告警且不误发恢复）、进程失联（systemd inactive/failed 无维护或心跳超时）。
- 新增 `pocket48-ops-monitor`：只读采集 API 可用性/延迟/错误率（健康探测 + `/metrics` 300s 窗口 5xx/4xx/P95）、Worker/队列、SQLite `quick_check`/WAL、磁盘、备份时效/有效性（`last-success.json`）、AI 调用 UNKNOWN 冻结/预算账本一致性/使用率/日费用异常、监控自身中断与状态损坏。
- 告警生命周期：P0/P1/P2 分级、按级别重发间隔去重、恢复通知、维护抑制（P0 永不静默）、发送失败 pending 队列指数退避重试 + 最大尝试后脱敏死信、接收端 URL/Header/Token/Owner 经环境变量管理；消息与状态不包含密钥、签名 URL、原始音频、转写或用户素材。
- 新增 `deploy/systemd/pocket48-ops-monitor.service`、`pocket48-ops-monitor.timer`（每分钟、`Persistent=true`）、`deploy/ops-monitor.env.example`、`deploy/OPERATIONS-RUNBOOK.md`（每项信号的采集位置/窗口/阈值/级别/恢复/处置/负责人，阈值与负责人默认值明确标注待所有者确认）。
- 监控自身中断发现：状态文件 `last_run_ms` 间隔 >180s 触发 `monitor_interrupted`，状态损坏触发 `monitor_state_corrupt`；若 timer 永久停止且不再运行，需外部 watchdog/人工巡检发现（当前未配置，列为待所有者确认项）。

### 备份恢复与回滚

- Backend `scripts/backup-sqlite.sh` 增加 `.backup` 后完整性/外键校验（失败非零退出且不更新标记）、`0600`、原子改名、`last-success.json`（`finished_ms/filename/size_bytes/sha256/integrity`）、保留期可配置。
- 新增 `scripts/ops_restore.py`（verify/restore）：完整性、外键、迁移清单与目标 release 兼容性、任务状态/租约、预算账本一致性校验；临时副本二次校验后原子替换并清理目标 `-wal/-shm`；生产库路径必须 `--confirm-production` 且服务全部停止，systemd 状态无法确认时 fail closed，禁止直接覆盖运行中的生产库。
- 新增 `scripts/ops_readiness_drill.py` 可重复隔离演练，覆盖监控故障注入、WAL 备份恢复、损坏/迁移不兼容/恢复失败拒绝、蓝绿健康检查失败保持旧槽并切回、单 Worker 锁、未决任务保留、`calling` 预算冻结幂等不重复扣费、恢复后旧 release 启动健康检查。
- Android 侧新增本报告与 [operations-runbook.md](operations-runbook.md)，并同步现行发布方案/监控方案/回滚方案中的域名与验证状态。

## 2. 测试与演练结果

| 项 | 命令 | 结果 |
| --- | --- | --- |
| Backend 全量单测 | `.venv/bin/python -m pytest -q` | **847 passed / 3 skipped / 0 failed**（152.31s；REVIEW-FIX-01 后，原 818 passed + 29 项新增专项） |
| 域名配置门禁 | `python3 scripts/check_deployment_config.py` | OK：`api.snh48stats.top (https://api.snh48stats.top)` |
| 脚本静态校验 | `bash -n` 部署/回滚/安装/备份/工作流脚本；`py_compile`/`compileall` | 全部 exit 0 |
| 隔离演练 | `.venv/bin/python scripts/ops_readiness_drill.py --output /tmp/release-03-drill-final.json` | rc=0；脱敏结果见 [release-03-drill.json](evidence/release-03-drill.json) |
| 测试统计证据 | 见 [test-summary.txt](evidence/test-summary.txt)、[deployment-config-check.txt](evidence/deployment-config-check.txt) | 已归档 |

### 2.1 #159 模拟 HTTP/配置验证

`tests/test_deployment_domain.py` 与 `tests/test_deploy_common.py` 覆盖并通过：配置渲染/一致性、无效域名/非 HTTPS/路径/userinfo 拒绝且失败退出、环境变量覆盖、槽位成功响应与 Host 头、5xx 异常状态码、版本不匹配、超时（耗时受 `--max-time` 约束）、自签证书默认拒绝、显式 CA 信任成功、`missing_configuration` 非空拒绝；现有 `test_proxy_https.py` 覆盖代理信任边界与 Host 校验。

### 2.2 #160 故障注入记录（隔离 + 本地模拟接收端）

| 场景 | 触发结果 | 去重/抑制/恢复 | 证据 |
| --- | --- | --- | --- |
| API 不可用（503） | `api_unavailable` P0 1 次送达 | 重复运行不重发（`duplicate_delivered=0`）；恢复后 1 次 recovery；共 2 事件 | drill `api_unavailable` |
| API 超时 | 分类 `reason=timeout`，消息不含 URL | — | drill `api_timeout` |
| API TLS 证书错误 | 分类 `reason=tls_error` | — | 单测 `test_api_tls_certificate_error_is_classified` |
| Worker 停止/失联 | `worker_unhealthy` P1（`reason=process_lost`） | 维护中抑制 `worker_unhealthy/worker_heartbeat_stale/queue_backlog` 且不误恢复；恢复后 1 次 recovery | drill `worker_lost_and_maintenance` |
| 队列积压（25 排队） | `queue_backlog` P1 | 清理后 recovery；payload/state 不含注入的用户内容标记 | drill `queue_backlog` |
| 备份过期（30h） | `backup_stale` P1 | 新备份后 recovery | drill `backup_stale` |
| 备份损坏/空文件 | `backup_invalid` P1 | — | 单测 `test_backup_stale_invalid_and_recovery` |
| AI UNKNOWN / guard fail_closed / 预算 92%+ / 日费用异常 | 对应 P1 全部触发 | 清理后全部 recovery；不自动释放 UNKNOWN | drill `budget`、单测 `test_budget_unknown_guard_usage_and_spend_alerts` |
| 5xx/4xx/P95（300s 窗口） | `api_5xx_rate_high` P0、`api_4xx_rate_high` P2、`api_p95_latency_high` P1 | 进程重启模拟后全部 recovery | 单测 `test_metrics_window_error_rate_latency_and_recovery` |
| 接收端 500 | pending=1、attempts=1，0 送达 | 退避后重试成功 1 次送达；耗尽重试进入脱敏死信 | drill `receiver_outage_retry`、单测 `test_alert_delivery_failure_retries_and_dead_letter` |
| 监控自身中断 600s | `monitor_interrupted` P1 | 下次正常后 recovery | drill `monitor_interruption` |
| 状态文件损坏 | `monitor_state_corrupt` P1 | 重置后正常/recovery | 单测 `test_monitor_gap_and_corrupt_state` |
| 脱敏 | receiver token 不在 payload；token 不在 state；用户内容标记未出现 | 通过 | drill `redaction`、单测 `test_metrics_counts_requests_without_paths_or_secrets` |

### 2.3 备份恢复与回滚演练结果（隔离）

实测耗时（本机隔离临时目录，不代表生产数据量/磁盘）：备份脚本 `638.5 ms`、校验 `11.5 ms`、原子恢复 `18.7 ms`。

- 最新迁移 001–045 临时 SQLite；WAL 未 checkpoint 已提交任务行被 `.backup` 捕获（`wal_committed_data_present=true`）、完整性 `ok`、外键 0、61 张表、45 条迁移、恢复后状态一致（`restored_state_matches=true`）。
- 损坏备份拒绝、迁移不兼容（缺少 045 的目标 release / 不存在迁移）拒绝、恢复目标异常失败且不破坏原目标：全部通过；预算账本不一致被 verify 拒绝。
- 蓝绿回滚：新槽健康检查失败（500）→ 保持旧槽，旧槽健康检查通过（`rollback_choice=old`）；恢复后旧 release 启动 `/healthz` 200（`old_release_restored_startup_ok=true`）；未决 queued 任务保留；单 Worker 实例锁拒绝第二实例；`calling` 预算在重启后冻结为 `unknown`（2000 micros），重复重启幂等，无重复扣费/自动释放。
- 运行手册包含触发条件、决策人（待所有者指定）、备份位置、命令、停止条件、失败处理、回滚后检查与实测耗时，见 [operations-runbook.md](operations-runbook.md) 与 Backend `deploy/OPERATIONS-RUNBOOK.md`。

## 3. 状态对照（已实现 / 隔离验证 / 生产验证 / 待授权 / 未验证）

### #159

| 验收项 | 已实现 | 隔离环境已验证 | 生产已验证 | 待授权/未验证 |
| --- | --- | --- | --- | --- |
| 旧域名用途盘点与文档/配置更新 | 是 | 是（脚本/单测/文档） | 否（未执行生产配置变更） | 生产 `/etc/pocket48-summarizer/app.env` 的 `TRUSTED_HOSTS`、`domain.env`、Caddy 配置同步需所有者授权部署 |
| 域名唯一来源与一致性门禁 | 是 | 是（`check_deployment_config.py`） | 否 | 仓库变量 `PRODUCTION_URL` 是否设置待确认 |
| HTTPS/Host/代理信任/证书校验与失败退出 | 是 | 是（成功/超时/证书错误/5xx/版本不匹配/配置错误） | 否（仅对公开 `/healthz` 只读探测成功） | 生产部署后真实探针需重新验证 |
| 部署/回滚流程不再依赖旧域名 | 是 | 是（静态检查 + 回滚健康检查模拟） | 否 | 生产回滚未演练 |

### #160

| 验收项 | 已实现 | 隔离环境已验证 | 生产已验证 | 待授权/未验证 |
| --- | --- | --- | --- | --- |
| API 可用性/延迟/错误率 | 是（健康探测 + `/metrics` 聚合） | 是 | 否 | 生产需启用 `OPS_METRICS_ENABLED` + Token 并配置接收端 |
| Worker 心跳/空闲/维护/失联 | 是 | 是 | 否 | 生产 Worker 心跳/服务状态未独立核验 |
| 队列积压 | 是 | 是 | 否 | 生产实际队列阈值需标定 |
| 数据库/WAL/磁盘 | 是 | 是 | 否 | 生产备份/数据库状态未独立核验 |
| 备份时效/有效性 | 是（脚本标记 + 监控） | 是 | 否 | 生产备份文件与 timer 未独立核验 |
| AI UNKNOWN/预算异常/日费用 | 是 | 是 | 否 | 生产实时账本/供应商账单未读取（付费关闭） |
| 明确采集位置/窗口/阈值/级别/恢复/处置/负责人 | 是（runbook；阈值标注默认待确认） | — | 否 | **真实告警负责人/值班升级待所有者指定** |
| 去重/抑制/恢复/发送失败处理 | 是 | 是 | 否 | 生产通知渠道未配置 |
| 监控自身中断发现 | 是（状态间隔/损坏告警） | 是 | 否 | 无外部 watchdog（timer 永久停摆需人工/外部发现），待所有者确认 |
| 脱敏（消息/标签/日志/证据） | 是 | 是（含隐藏标记扫描） | 否 | 生产真实日志/送达需核验 |
| 真实接收渠道与生产送达 | 否（需所有者配置） | 本地模拟接收端已验证 | 否 | **阻塞：真实负责人、接收渠道、生产送达验证待所有者确认** |

### 发布门禁（对照 `docs/management/release/ue-final/release-gates.md`）

| 门禁 | RELEASE-03 后状态 | 说明 |
| --- | --- | --- |
| Git 基线 | PASS（本 PR 与 Backend PR #8 待审核） | 两端独立 worktree 基于最新 `origin/main`；未自动合并/关闭 Issue |
| Android CI / Backend CI | PASS | Backend PR #8 `Test and validate` success；Android PR #162 `Unit tests, Lint and Debug APK` success（当前 head checks 见 PR 页面） |
| 安全（#159/#160 部分） | 已实现 + 隔离验证；生产安全门禁仍 **BLOCKED** | 生产服务器/env/OSS RAM/日志/备份无法独立只读核验（SEC-UE-03）；真实报警渠道/负责人未确认（SEC-UE-02/06） |
| 回滚 | 隔离演练 PASS；生产回滚/真实备份恢复 **NOT TESTED** | 决策人/通知渠道仍待所有者指定；生产蓝绿回滚未演练 |
| 签名（#116） | 未在本轮范围，仍 **FAIL/BLOCKED** | 无正式 keystore，不能判定 READY |
| 设备验收 | 未在本轮范围，仍 **FAIL（不完整）** | 见 `ue-final/release-gates.md` |

## 4. 已知风险与待所有者确认

1. **生产阻塞保持**：真实告警负责人/值班升级、真实接收端与生产送达验证未完成；生产 `OPS_METRICS_ENABLED`/Token、`ops-monitor.env`、`TRUSTED_HOSTS` 未配置，不能将隔离演练表述为生产已验证。
2. **阈值**：所有阈值（延迟 2000ms、5xx 5%、4xx 25%、队列 20/900s、心跳 120s、备份 26h、磁盘 85%/5GiB、预算 80%、日费用 3×中位数）均为建议默认值，待所有者结合 2 vCPU/4GB 基线标定。
3. **监控自发现**：若 `pocket48-ops-monitor.timer` 永久停摆且不再运行，状态间隔告警无法自行发出；需外部 watchdog 或人工巡检（待所有者确认）。
4. **生产运维访问**：生产服务器/真实备份/数据库/OSS/日志仍不可独立核验；需只读授权或授权操作人。
5. **Android**：本轮仅文档/证据，无 App 代码变更；#116 签名与设备矩阵仍是发布阻塞。

## 5. 未验证事项

- 生产 `/etc/pocket48-summarizer/app.env`、`ops-monitor.env`、Caddy/systemd 实际配置与重载；生产 `TRUSTED_HOSTS` 是否已含 `api.snh48stats.top`。
- 生产真实通知发送与恢复通知送达、真实负责人/值班响应。
- 生产蓝绿 `rollback-release.sh` 实切、Caddy upstream 实切、真实生产备份恢复与 OSS 对象恢复。
- 生产 Worker 心跳/队列/备份 timer/数据库实时状态；真实付费账本与供应商账单核对（付费能力保持关闭）。
- 生产数量级下的备份/恢复耗时与 RPO/RTO。

## 5.1 RELEASE-03-REVIEW-FIX-01 更新摘要（2026-12-22）

- 审核 P1/P2 全部按集中修复执行，逐项证据/状态见 [REVIEW-FIX-01.md](REVIEW-FIX-01.md)：
  - P1-01 当前腾讯云 Mobile API + Nginx + 独立 API/Worker + 版本化 Release 架构适配（mobile/legacy profile 分离、数据库路径从 `app.env` 解析不猜测、Release 从 systemd 解析、Mobile 专用监控/备份/预检/安装/应用回滚模板与脚本）；隔离演练 PASS；生产 NOT TESTED/待授权。
  - P1-02 恢复目标分类/保护别名/自定义 `--production-db` 不绕过/严格写入方状态与进程占用/独占锁与中断 journal；隔离故障测试 PASS；生产未执行。
  - P1-03 差异审计（预算/授权/任务/云端调用/结果/OSS 引用）、默认阻止普通生产恢复、灾难恢复授权、持久 `restore-safety-gate.json`（DB 恢复不能回退）使付费能力/Worker 关闭；隔离测试 PASS；生产外部账单/OSS 对账未执行。
  - P1-04 分阶段恢复、保留 UID/GID 与安全权限/服务账户访问校验、WAL/SHM 现场保护与防旧 WAL 应用、切换/切换后失败语义、临时/持久门禁；故障注入 PASS；真实 root/pocket48 权限实测未执行。
  - P2-05 内存/OOM/进程 RSS、TLS 证书 30/14/7 分级与域名校验、独立 deadman（本机 timer 停摆；整机失联外部 watchdog 未配置标记待授权）、备份 SHA-256 周期复核、通用 webhook 既有能力保留；隔离验证 PASS；真实接收端/负责人/生产送达/阈值待所有者确认。
- 新增/更新生产运维交付脚本：`mobile_prod_preflight.py`、`check_mobile_deploy.py`、`install_mobile_ops.py`、`backup_sqlite.py`/`backup-sqlite.sh`、`ops_restore.py`、`rollback_mobile_release.py`、`ops_deadman.py`、`ops_monitor.py`、`ops_profile.py`、`ops_preflight.py`、`mobile/safety_gate.py` 及 `deploy/production-mobile/**` 模板。
- 两端 PR 已安全合并最新 `origin/main` 解决合并冲突并推送；未自动合并/关闭 Issue；#159/#160 生产验证前保持 OPEN；发布结论继续保持 **BLOCKED**。
- 现有 Release Gate 更新见 `docs/management/release/ue-final/release-gates.md` 的 RELEASE-03-REVIEW-FIX-01 说明；当前剩余阻塞为生产验证/所有者授权项与 #116/#5 等既有门禁。

## 6. 下一阶段建议

1. 所有者确认告警负责人/值班升级与真实接收渠道，授权在隔离/预发验证生产 webhook 送达后，再按 runbook 启用生产 `pocket48-ops-monitor.timer` 与 `OPS_METRICS_ENABLED`。
2. 所有者授权只读/维护窗口：核对生产 `TRUSTED_HOSTS`、`deploy/domain.env`、Caddy/systemd drop-in，执行一次预发/维护窗口蓝绿回滚与真实备份恢复演练并记录耗时。
3. 按 #116 继续解决正式签名与设备矩阵；本 PR 不自动合并或关闭 #159/#160。
