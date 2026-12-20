# 幕刻正式发布 · 生产就绪评审报告

日期：2026-12-20（CST）
执行角色：TRAE CN Agent
审计模式：生产准备审计（A 部分：只读检查与隔离验证）；未执行任何生产操作（B 部分）
Android 基线：`origin/main` @ `25845d4739c7d089d412d01ded59eec38ff8dcfb`（CI run `50557888268` success）
Backend 基线：`origin/main` @ `384239586d8d16b1a26d5c1121b85fb704fdb715`（CI run `50494116205` success）
证据目录：[evidence/production-readiness/](evidence/production-readiness/)

## 1. 最终发布结论

# **NO-GO**

存在未关闭的核心发布阻断项；同时，生产环境实际核验与任何生产操作因**缺少所有者明确授权**及**缺少生产服务器 SSH 访问凭据**而 **BLOCKED**。不得以 GO 或 GO WITH NOTES 替代阻断项，也不得为了按期发布降低门禁。

### 1.1 结论依据（最小放行范围）

1. **Android 正式签名缺失（P0，Issue #116）**：无 release `signingConfig` / keystore / 签名环境变量，Release 仅产出未签名 APK/AAB，无法安装、升级、执行正式 RC 验收。
2. **Android Release 安全配置未决（P1，Issue #117）**：`usesCleartextTraffic=true` + `network_security_config` 允许明文；`allowBackup=true` 且备份规则为占位模板。
3. **生产环境状态不可核验（BLOCKED）**：`p48.ruokezhang.com` 解析到 `47.76.255.186`（仓库部署文档为阿里云香港 ECS），与任务描述的腾讯云轻量服务器基线不一致；SSH `root@47.76.255.186` 公钥认证被拒，`~/.ssh/p48-ecs.pem` 缺失，无法检查操作系统、资源、端口、防火墙、服务、日志、备份、Worker 与真实环境变量。
4. **生产版本不可追溯**：线上 `/healthz` 返回 `release=77c3e013d3861ae4c7b7b7fbc0e0d6c63e4d7c56`，该提交不在当前 Backend 本地/远端 Git 历史中；部署文档克隆地址（`RuokeZhang/pocket48-summarizer`）与当前 `origin`（`billjyc/pocket48-summarizer`）不一致，无法确认 API 与 Worker 版本一致。
5. **生产数据库与代码迁移不一致**：生产 Web 库迁移 45 条，Backend main 仅 44 个迁移文件，生产库多出 `029_asr_provider.sql`。
6. **生产 OSS 权限风险未解除**：测试环境接受主账号 AccessKey 风险的决定不构成生产授权；生产专用 RAM 最小权限方案尚未落地；生产 Bucket/前缀/生命周期权限无法核验。
7. **监控与告警缺失（FAIL）**：仓库无 `/metrics`、指标采集、告警规则、通知渠道与告警负责人实现；仅有 `/healthz`、journald、备份定时器。
8. **生产备份与恢复未验证（NOT TESTED）**：仅完成本地隔离环境备份恢复演练（PASS）；生产真实备份存在性、备份内容与恢复流程无法核验，OSS 对象备份未验证。
9. **AI-01/02 真实服务联合验收未完成（FAIL / BLOCKED）**：Phase 1 零费用门禁触发“历史费用未核对”与“本次无执行授权”，真实 OSS/ASR/LLM/设备端到端为 NOT TESTED。
10. **Phase 10.5 媒体发布验收 NO-GO（PR #118）**：设备矩阵仅 NOH-AN00 完成；60/120/180 分钟本轮未复测；正式签名 RC 无法安装。
11. **权责与运维负责人未明确**：发布审批、告警负责人、故障响应人、生产变更操作人未指定。

## 2. 本阶段授权边界与执行声明

| 项 | 状态 |
|---|---|
| 只读检查配置/代码/公开端点 | 已执行 |
| 生成部署、迁移、回滚方案 | 已执行 |
| 本地/隔离环境验证（含数据库备份恢复演练） | 已执行 |
| 修改生产服务器 / 环境变量 / OSS 权限 | **未执行**（等待批准） |
| 生产数据库迁移 / 清理生产对象 | **未执行** |
| 真实供应商付费调用 | **未执行** |
| 生产部署 / 正式发布 | **未执行** |
| 密钥轮换 / 扩大服务器资源 / 合并 PR | **未执行** |

## 3. 六阶段审计摘要

### 3.1 服务器（Task Phase 1）

| 检查项 | 结论 | 说明 |
|---|---|---|
| 操作系统 / 内核 / 补丁 | **NOT TESTED / BLOCKED** | 无 SSH 访问 |
| CPU / 内存 / 磁盘容量与使用率 | **NOT TESTED / BLOCKED** | 任务声明 2 vCPU / 4GB / 70GB SSD / 6Mbps / 600GB；与部署文档（阿里云香港 ECS 建议 ≥2 vCPU/2GiB/40GiB）及线上 IP 归属不一致，需所有者澄清实际服务器 |
| 共享服务资源占用 | **NOT TESTED / BLOCKED** | 无服务器访问，无法评估 voice-monitor、worker、其他服务占用 |
| 端口暴露 / 防火墙 / 安全组 | **NOT TESTED / BLOCKED** | 仅从公网侧确认 80/443 可达；22 端口 SSH 可达但密钥被拒；无法确认 8000 是否仅监听 127.0.0.1 |
| HTTPS / 证书 | **PASS WITH NOTES** | Let's Encrypt 证书 CN=`p48.ruokezhang.com`，有效期 2026-10-23 至 2027-01-21；HTTP 308 跳转 HTTPS；HSTS `max-age=31536000`；自动续期状态未核验 |
| 反向代理 / 安全头 | **PASS** | Caddy 返回 CSP、HSTS、Referrer-Policy、nosniff、X-Frame-Options DENY；与仓库 `deploy/Caddyfile` 一致 |
| 进程管理 / systemd | **NOT TESTED / BLOCKED** | 仓库存在 `pocket48-web@`、`pocket48-worker`、`pocket48-voice-monitor`、backup timer 单元；生产运行状态无法核验 |
| 日志目录 / 轮转 | **NOT TESTED / BLOCKED** | 无法访问 journald |
| 系统资源使用率 | **NOT TESTED / BLOCKED** | 无法采集 |

证据：[01-server-probe.txt](evidence/production-readiness/01-server-probe.txt)、[06-database-and-backend-audit.txt](evidence/production-readiness/06-database-and-backend-audit.txt)。

### 3.2 Backend（Task Phase 2）

| 检查项 | 结论 | 说明 |
|---|---|---|
| API 服务启动 / 健康检查 | **PASS（公开面）/ BLOCKED（进程）** | `GET /healthz` 200，`status=ok`，`missing_configuration=[]`；无法确认 systemd 进程与资源 |
| Worker 启动 / 队列 | **BLOCKED** | API slot 的 `healthz.worker_enabled=false` 属于蓝绿部署设计（Worker 为独立 systemd 服务），但不能据此判断 Worker 是否运行；需 SSH 核验 `pocket48-worker.service` 与就绪文件 |
| API 与 Worker 版本一致 | **FAIL / BLOCKED** | 线上 release 哈希不在仓库历史；无法读取 Worker release/就绪状态 |
| 数据库连接 | **NOT TESTED / BLOCKED** | 无法访问生产 DB 与 env |
| 任务队列 / 任务状态恢复 | **NOT TESTED（生产）** | 代码与自动化测试覆盖（pytest 765 passed 历史记录）；真实生产队列未核验 |
| 供应商配置 / 环境变量 | **NOT TESTED / BLOCKED** | 生产 env 不可读；模板 `deploy/app.env.example` 与 `deploy/mobile-integration.env.example` 明确分离，但移动端 `DASHSCOPE_ASR_MODEL=paraformer-v2` 与共享 Web 模板 `fun-asr` 不同，不能混用 |
| 健康检查 | **PASS（只读公开）** | `/healthz` 字段符合实现 |
| 日志脱敏 | **PASS（代码/测试）/ NOT TESTED（生产日志）** | `logsafe.py` 覆盖签名 URL、Bearer、Authorization、LTAI、sk-、password/secret 等；测试通过；生产日志未检查 |
| 异常恢复 | **PASS（代码/测试）/ NOT TESTED（生产）** | 代码有任务状态机、Worker 重启/清理、预算 UNKNOWN 冻结；生产行为未演练 |

线上 `/healthz` 响应（脱敏，无密钥）：

```json
{"status":"ok","release":"77c3e013d3861ae4c7b7b7fbc0e0d6c63e4d7c56","worker_enabled":false,"missing_configuration":[],"emoji_font":"Noto Color Emoji"}
```

### 3.3 OSS（Task Phase 3）

| 检查项 | 结论 | 说明 |
|---|---|---|
| AccessKey 是否泄露 | **PASS（仓库检查）** | 双仓库 tracked 文件与 Git 历史未发现真实 AccessKey/私钥；命中项均为测试/文档合成占位（见安全报告）；本地 Backend `.env` 未跟踪、权限 0600；**生产服务器 env 未检查** |
| 密钥是否进入 Git 历史 | **PASS（已检查范围）** | Android/Backend `git log --all --name-only` 未出现 `.env/*.pem/*.jks/*.keystore`；敏感模式命中均为合成夹具 |
| 对象前缀隔离 | **PASS（代码）/ NOT TESTED（生产 OSS）** | 移动端固定前缀 `mobile/v1/audio/`，`sign/head/delete/sign_read` 均校验前缀；Web 使用 `ALIYUN_OSS_PREFIX`/`ALIYUN_OSS_CLIP_PREFIX`；生产实际 Bucket/前缀无法核验 |
| 文件访问权限 | **PASS WITH NOTES（代码）** | 部署文档要求私有 Bucket + 阻止公开访问；预签名 URL 读取；生产配置未核验 |
| 预签名 URL 有效期 | **PASS WITH NOTES** | 移动端 `sign_read` TTL 21600s（6 小时）；Web 模板 `ALIYUN_OSS_SIGNED_URL_SECONDS=14400`、剪辑 3600、AI 封面 3600、源图 900；移动端 6 小时偏长，生产建议缩短并复核 |
| 对象清理策略 | **PASS（代码）/ NOT TESTED（生产）** | Worker 定时清理过期的移动上传对象；失败/取消清理逻辑存在；生产实际清理效果未核验 |
| 生命周期规则 | **NOT TESTED / BLOCKED** | 需阿里云控制台确认临时前缀 1 天规则且不覆盖永久剪辑/封面前缀；无法从仓库验证 |
| 测试对象/生产对象隔离 | **FAIL / 待所有者决策** | 当前测试/隔离验证 Bucket 为共用 Bucket；生产需独立 Bucket 或仅限前缀的专用 RAM 策略；测试环境主账号 AccessKey 风险接受**不自动扩大**为生产授权 |

**生产专用 RAM 最小权限方案（建议，待所有者批准并实施）**：

- 创建独立 RAM 用户（如 `pocket48-prod-app`），禁用控制台登录，仅启用 OpenAPI AccessKey。
- 授权策略限定到生产 Bucket 的具体前缀：
  - 临时音频前缀（Web 回放临时对象，如 `pocket48-summarizer/`）与移动端固定前缀 `mobile/v1/audio/`：`oss:PutObject`、`oss:GetObject`、`oss:DeleteObject`。
  - 长期剪辑/封面/封面源图前缀（`pocket48-clips/` 等）：按实际功能授予 `oss:PutObject`、`oss:GetObject`（是否允许 Delete 需业务确认）。
  - `oss:ListObjects` 默认不授予；如 Worker 清理需要列举，再按前缀最小化授予。
- 显式拒绝 Bucket 级管理、权限修改、生命周期修改、跨 Bucket 访问。
- AccessKey 仅存生产服务器 `root:pocket48 0600`（或 0640 且组隔离）环境文件；不进 Git、不进镜像、不进 Android APK。
- 测试/联调环境与生产使用不同 RAM 用户、不同 Bucket 或不同前缀，并执行生命周期与账期隔离。
- 若所有者最终仍选择生产使用主账号 AccessKey，必须在生产变更记录中单独写明：决策人、日期、影响范围（全账号 OSS 权限）、补偿控制（IP 白名单/操作审计/密钥轮换周期/泄露应急流程）与复核时间。

### 3.4 数据库与备份（Task Phase 4）

| 检查项 | 结论 | 说明 |
|---|---|---|
| 数据库版本 | **PASS（本地观测）** | SQLite（WAL）；生产实例版本未核验 |
| 表结构 / 索引 | **PASS（本地隔离验证）/ NOT TESTED（生产）** | 本地快照 60 张表、integrity ok、外键违规 0；生产表/索引未核验 |
| 任务数据 / 账号数据 | **NOT TESTED（生产）** | 无生产 DB 访问；本地快照关键表已做一致性校验 |
| 任务状态恢复 | **PASS（隔离演练）/ NOT TESTED（生产）** | 隔离恢复后 `Database.initialize` 幂等、`/healthz` 200、首页 200 |
| 数据库备份机制 | **PASS（脚本/定时器静态审计）** | `scripts/backup-sqlite.sh` 使用 `.backup`、临时文件 chmod 600、原子改名、保留 14 天；`pocket48-summarizer-backup.timer` 每日 03:30 Asia/Shanghai，Persistent |
| 生产实际备份 | **NOT TESTED / BLOCKED** | 无法确认 `/var/backups/pocket48-summarizer/` 文件、最近备份时间、权限、异地留存 |
| OSS 对象备份策略 | **NOT TESTED / BLOCKED** | 无版本控制/跨区域复制/备份策略配置证据 |
| 恢复流程 | **PASS（隔离演练）** | 演练详情与 SHA-256 见 `BACKUP-RESTORE-REPORT.md` |
| 迁移一致性 | **FAIL** | 本地生产 Web 库 45 条迁移（含仓库缺失的 `029_asr_provider.sql`），Backend main 仅 44 个文件；生产服务器实际迁移未知 |

### 3.5 监控与告警（Task Phase 5）

**现状：FAIL**。无指标端点、无告警规则、无通知渠道、无告警负责人。完整指标、阈值、渠道、流程设计见 [MONITORING-AND-ALERTING.md](MONITORING-AND-ALERTING.md)。

### 3.6 正式发布候选版本（Task Phase 6）

| 检查项 | 结论 | 说明 |
|---|---|---|
| Android 正式签名 | **FAIL（P0 #116）** | `app/build.gradle.kts` 无 release `signingConfig`；仓库无 keystore/JKS；Release 产物未签名 |
| 版本号 / Version Code | **PASS（待发布确认）** | `applicationId=com.pockt48.lrc_to_cc_video`、`versionCode=1`、`versionName="1.0"`、minSdk 28 / targetSdk 37 / compileSdk 37；发布前需所有者确认未与其他发布冲突 |
| Release APK / AAB | **FAIL / BLOCKED** | 可构建未签名 APK；AAB 未构建；无法安装验证 |
| 安装升级 | **NOT TESTED / BLOCKED** | 未签名 RC 无法安装；升级路径与数据迁移未验证 |
| 数据迁移（Android） | **NOT TESTED** | 旧版本到 1.0 的草稿/模板/设置兼容未在签名 RC 验证；代码层保留现有存储格式 |
| API 兼容性 | **NOT TESTED / BLOCKED** | 生产 API 版本未知；Android 与 Backend 契约仅在本地/Mock/隔离环境验证 |
| 服务器版本 / 配置版本 | **FAIL / BLOCKED** | 线上 release 哈希不在仓库；无法确认 API/Worker 同版本；生产 env 配置版本未知 |
| 数据库迁移方案 | **待批准（见部署计划）** | 需先核对生产 DB 迁移清单与 029 差异，先备份后迁移，准备回滚 |
| 回滚方案 | **方案已编写，未演练** | 蓝绿回滚脚本已审计；生产实际回滚未执行 |

## 4. 发布前综合验收（10 项）

| # | 验收项 | 结论 | 依据 / 缺口 |
|---|---|---|---|
| 1 | AI-01/02 真实服务联合验收完成 | **FAIL / BLOCKED** | PR #115 Phase 1 零费用门禁 FAIL：历史费用未核对、本次无所有者执行授权；真实 OSS/ASR/LLM/设备端到端 NOT TESTED |
| 2 | AI-03 多片段批量导出通过 | **PASS WITH NOTES** | PR #113 专项验收：NOH-AN00 Debug 真机多片段导出、弹幕同步、相册/剪映验证 PASS；App 单入口手工流程受 #95 阻断 FAIL；正式签名 RC 下 NOT TESTED |
| 3 | 10.5 媒体性能与设备矩阵通过 | **FAIL** | PR #118 NO-GO：仅 NOH-AN00 完成；iQOO Neo 10 / OPPO PGFM10 / Pixel API 36 NOT TESTED；60/120/180 分钟未复测 |
| 4 | Release RC 设备测试通过 | **FAIL / BLOCKED** | #116 签名缺失导致 RC 无法安装/升级；#117 Release 明文与备份配置未决；R8 运行时 NOT TESTED |
| 5 | 数据库备份恢复通过 | **PASS（隔离演练）/ NOT TESTED（生产）** | 本地隔离恢复 + 全表校验 + 应用初始化 PASS；生产真实备份与恢复无法核验（BLOCKED） |
| 6 | 监控和告警可用 | **FAIL** | 未实现指标、告警规则与通知渠道 |
| 7 | 安全审计通过 | **FAIL** | #116、#117、生产 OSS 主账号风险未解除、生产环境/密钥/日志无法核验；仓库侧认证、脱敏、前缀隔离、账号隔离检查通过 |
| 8 | 无未解决 P0/P1 | **FAIL** | #116（P0）、#117（P1）OPEN；另有 #95（P1）、#108/#107/#105（P1）等未关闭 |
| 9 | 费用门禁有效 | **PASS WITH NOTES / BLOCKED（对账）** | 预算账本（043）、单次授权门禁（044）与 fail-closed 测试通过；但历史费用未与账单核对、生产库历史移动任务未入账、本次无付费调用授权 |
| 10 | 所有权责和运维负责人明确 | **FAIL / BLOCKED** | 发布决策人、运维负责人、告警负责人、备份恢复负责人、生产操作授权记录未指定 |

## 5. 建议的所有者决策清单（B 部分授权前必须确认）

1. 确认**实际生产服务器**：腾讯云轻量 2C4G70GB 与当前域名解析/仓库文档的阿里云香港 ECS `47.76.255.186` 哪个是正式生产环境；提供只读审计与部署所需的 SSH 凭据或授权操作人。
2. 批准或拒绝生产使用主账号 AccessKey；批准生产 RAM 最小权限方案并指定实施窗口。
3. 提供 Android 正式签名资料（keystore、别名、口令管理方式）或指定签名负责人；明确 `#117` 是修复还是书面接受。
4. 明确生产部署与数据库迁移审批人、实施窗口、回滚决策人。
5. 指定监控告警负责人、通知渠道、值班机制与故障响应流程。
6. 批准或调整 AI-INT 第二阶段真实执行计划与费用上限；先完成历史费用对账。
7. 确认发布版本号/versionCode，批准 Release RC 的真机与升级验收范围。
8. 指定生产备份恢复演练窗口（隔离环境或生产只读副本）。

## 6. 证据索引

| 文件 | 内容 |
|---|---|
| [00-baseline.txt](evidence/production-readiness/00-baseline.txt) | 双仓库基线、CI、未合并 PR、前序结论、阻塞 Issue |
| [01-server-probe.txt](evidence/production-readiness/01-server-probe.txt) | DNS、HTTP 308、HTTPS 安全头、TLS 证书、SSH 失败、线上 release 哈希不可追溯 |
| [02-backup-restore-drill.txt](evidence/production-readiness/02-backup-restore-drill.txt) | 隔离备份恢复演练命令、SHA-256、校验结果、限制 |
| [03-security-audit.txt](evidence/production-readiness/03-security-audit.txt) | 双仓库敏感文件/密钥模式扫描、模板密钥字段长度、证书资源检查 |
| [04-android-release-audit.txt](evidence/production-readiness/04-android-release-audit.txt) | 版本、签名配置、Manifest 明文/备份规则 |
| [05-monitoring-audit.txt](evidence/production-readiness/05-monitoring-audit.txt) | 监控/告警/APM 缺失现状 |
| [06-database-and-backend-audit.txt](evidence/production-readiness/06-database-and-backend-audit.txt) | 迁移差异、备份脚本、systemd 单元、部署模板关键项 |
| [07-not-tested-and-blockers.txt](evidence/production-readiness/07-not-tested-and-blockers.txt) | 未验证事项与阻断项清单 |
| [backup-verify-before-init.json](evidence/production-readiness/backup-verify-before-init.json) / [backup-verify-after-init.json](evidence/production-readiness/backup-verify-after-init.json) / [backup-init-and-health.json](evidence/production-readiness/backup-init-and-health.json) | 恢复演练全表校验与健康检查原始 JSON |

配套交付文档：

- [PRODUCTION-DEPLOYMENT-PLAN.md](PRODUCTION-DEPLOYMENT-PLAN.md)
- [ROLLBACK-PLAN.md](ROLLBACK-PLAN.md)
- [SECURITY-REVIEW.md](SECURITY-REVIEW.md)
- [BACKUP-RESTORE-REPORT.md](BACKUP-RESTORE-REPORT.md)
- [MONITORING-AND-ALERTING.md](MONITORING-AND-ALERTING.md)

## 7. 已知风险与未验证事项

- 本报告未输出任何真实密钥；所有扫描仅记录文件名、键名和长度。
- 本阶段未修改 Android 生产代码、签名配置、Backend 代码、生产环境变量、生产数据库与 OSS。
- 前序报告（PR #113/#114/#115/#118）证据位于各自分支，尚未合并至 `main`；本报告引用其结论，不将其作为正式签名 RC 或生产验收通过的替代。
- 完整未验证事项见 [07-not-tested-and-blockers.txt](evidence/production-readiness/07-not-tested-and-blockers.txt)。

## 8. 下一步建议（按顺序）

1. 所有者澄清生产服务器基线并提供只读审计访问（或授权运维执行审计清单）。
2. 关闭 P0 #116 与 P1 #117；生成签名 Release Candidate 并完成 RC 安装/升级与核心设备验收。
3. 落地生产专用 RAM 最小权限与 OSS 隔离；确认生命周期、Bucket 私有、前缀策略。
4. 核验生产 API/Worker 版本一致与来源可追溯；处理 `029_asr_provider.sql` 迁移差异。
5. 完成生产真实备份与恢复演练（含 OSS 对象），补齐异地留存与失败告警。
6. 实现监控指标与告警，明确负责人和故障流程。
7. 完成 AI-01/02 真实联合验收与费用对账闭环。
8. 重新执行发布前综合验收；全部核心门禁满足后再提交 B 部分生产操作授权申请。
