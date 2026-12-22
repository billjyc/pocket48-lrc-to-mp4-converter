# 幕刻正式发布 · 生产部署方案

日期：2026-12-20（CST）
状态：**方案待所有者批准；未执行任何生产操作**
> 2026-12-22 RELEASE-03 更新：生产公网域名唯一来源为 Backend `deploy/domain.env` 的 `api.snh48stats.top`（历史域名 `p48.ruokezhang.com` 不再用于现行部署/健康检查）；实现与隔离演练见 [RELEASE-03 报告](../release-03/acceptance-report.md)。
>
> **RELEASE-03-REVIEW-FIX-01 架构更正**：当前正式生产为腾讯云轻量（Ubuntu 24.04，2 vCPU/4GB/70GB/6Mbps）+ **现有 Nginx** + 独立 `pocket48-mobile-api.service`（127.0.0.1:18082，`worker_enabled=false`）/`pocket48-mobile-worker.service` + `/opt/pocket48-mobile/releases/` + `/etc/pocket48-mobile/app.env` + `/var/lib/pocket48-mobile` + `/var/backups/pocket48-mobile` + `/run/pocket48-mobile` + `pocket48` 账户；不要将 Nginx 替换为 Caddy，也不要执行历史 `install-server.sh` 或迁移到本文件描述的历史 Caddy 蓝绿环境。当前生产部署/只读预检/监控/备份/回滚见 [production-mobile README](../release-03/operations-runbook.md) 与 Backend `deploy/production-mobile/README.md`；本文件的历史 ECS/Caddy 计划仅作为 legacy 兼容参考。
关联文档：[PRODUCTION-READINESS-REPORT.md](PRODUCTION-READINESS-REPORT.md)、[ROLLBACK-PLAN.md](ROLLBACK-PLAN.md)、[SECURITY-REVIEW.md](SECURITY-REVIEW.md)、[BACKUP-RESTORE-REPORT.md](BACKUP-RESTORE-REPORT.md)、[MONITORING-AND-ALERTING.md](MONITORING-AND-ALERTING.md)
证据：[evidence/production-readiness/](evidence/production-readiness/)

## 1. 目标与前置条件

本方案用于在所有者明确授权后，将 Backend 当前已通过 CI 的 `main` 发布到生产环境，并发布 Android 正式签名版本。方案只基于仓库现有部署脚本与配置，不引入新框架、不扩大服务器资源、不修改生产数据（除经批准的迁移与备份）。

**当前不满足执行前提**：

| 前置条件 | 当前状态 | 阻塞说明 |
|---|---|---|
| 所有者对 B 部分生产操作的明确批准 | **未获得** | 所有生产修改均需单独批准 |
| 生产服务器访问 | **BLOCKED** | `root@47.76.255.186` 公钥被拒，`~/.ssh/p48-ecs.pem` 缺失 |
| 生产服务器基线确认 | **不一致** | 任务描述腾讯云轻量 2 vCPU / 4GB / 70GB / 6Mbps / 600GB；仓库文档为阿里云香港 ECS；DNS 指向 `47.76.255.186` |
| 线上版本可追溯 | **FAIL** | `/healthz release=77c3e013d3861ae4c7b7b7fbc0e0d6c63e4d7c56` 不在 Backend Git 历史中 |
| 仓库来源一致 | **FAIL** | 当前 `origin` 为 `github.com/billjyc/pocket48-summarizer`；`deploy/README.md` 克隆地址为 `github.com/RuokeZhang/pocket48-summarizer` |
| 生产最新备份 | **NOT TESTED** | 需先在服务器上确认 `pocket48-summarizer-backup.timer` 与最近备份文件 |
| 生产 DB 迁移一致 | **FAIL** | 生产 Web 库（本地快照）比 main 多 `029_asr_provider.sql` |
| Android 正式签名 | **FAIL（#116）** | 无 keystore / signingConfig，无法构建可安装 RC |
| 生产 OSS 权限 | **待决策** | 主账号 AccessKey 风险未解除，RAM 最小权限方案未实施 |
| 监控与告警 | **FAIL** | 未实现，不符合正式发布门禁 |
| 回滚演练 | **未做生产演练** | 脚本已审计，生产未演练 |

> 结论：在以上前置条件关闭前，不进入任何 B 部分操作。

## 2. 服务器基线核对（获批后第一步，只读）

任务声明的服务器规格不得直接假设满足要求。获批后在生产服务器执行并留存输出（不输出 env 密钥）：

```bash
# 系统与规格
cat /etc/os-release; uname -a
nproc; free -h; lsblk -o NAME,SIZE,FSTYPE,MOUNTPOINTS; df -h
# 负载与资源占用
uptime; top -b -n1 | head -20
# 监听端口、防火墙/安全组
ss -lntp; sudo ufw status verbose 2>/dev/null || true
sudo iptables -S 2>/dev/null | head -50 || true
# systemd 服务状态
systemctl status caddy pocket48-web@blue pocket48-web@green \
  pocket48-worker pocket48-voice-monitor \
  pocket48-summarizer-backup.timer --no-pager
systemctl list-timers --all | grep -i pocket48
# 日志目录与用量
journalctl -u 'pocket48-web@*' -u pocket48-worker --since -1h --no-pager | tail -50
du -sh /var/lib/pocket48-summarizer /var/backups/pocket48-summarizer /var/log 2>/dev/null
ls -la /var/backups/pocket48-summarizer | tail -20
# 生产版本与只读状态（不打印值）
cat /opt/pocket48-summarizer-slots/blue /opt/pocket48-summarizer-slots/green 2>/dev/null
readlink -f /opt/pocket48-summarizer-worker 2>/dev/null
stat -c '%a %U:%G %n' /etc/pocket48-summarizer/*.env 2>/dev/null
# 共享服务占用评估
systemd-cgtop -b -n1 | head -20
ps -eo pid,ppid,pcpu,pmem,rss,comm --sort=-rss | head -20
```

核对清单：操作系统/补丁、CPU/内存/磁盘余量、带宽与月流量使用（腾讯云/阿里云控制台）、端口暴露（只应有 22/80/443，应用只监听 `127.0.0.1`）、防火墙、Caddy/TLS、systemd 服务、日志脱敏、资源占用、备份文件与权限、共享服务（voice-monitor 等）占用。

**容量评估**：任务声明 6Mbps 带宽 / 600GB 月流量，若为正式移动端音频上传与回放服务，需按日活与音频大小估算峰值带宽；仓库蓝绿部署与 FFmpeg 剪辑/封面会占用 CPU/内存/磁盘（Worker 已设 `MemoryHigh=800M`、`MemoryMax=1G`、`CPUWeight=50`、`OOMScoreAdjust=500`）。基线 2 vCPU / 4GB / 70GB 是否足够，需用真实指标评估后再决定，不得擅自扩容。

## 3. 目标部署架构（现有仓库实现）

| 组件 | 目标配置 |
|---|---|
| 反向代理 / TLS | Caddy，`api.snh48stats.top`（来源 `deploy/domain.env`），80 自动 308 到 443，Let's Encrypt 自动证书，zstd/gzip，1MB 请求体上限，静态缓存，CSP/HSTS/Referrer-Policy/nosniff/X-Frame-Options 安全头 |
| Web API | `pocket48-web@blue`（`127.0.0.1:8000`）与 `pocket48-web@green`（`127.0.0.1:8001`）蓝绿槽位，单活；`ENABLE_WORKER=false`，`ENABLE_CLIPPER=true` |
| 上游切换 | `/etc/caddy/pocket48-upstream.caddy` 指向当前 active 槽位 |
| Worker | 独立 `pocket48-worker.service`，单 Worker，不随 Web 槽位并发 |
| 房间上麦监控 | `pocket48-voice-monitor.service` |
| 备份 | `pocket48-summarizer-backup.timer` 每日 03:30 Asia/Shanghai，`Persistent` |
| 数据目录 | `/var/lib/pocket48-summarizer`（SQLite `pocket48.sqlite3`）；部署状态 `deploy/active-slot`、`deploy/previous-slot` |
| Release 目录 | `/opt/pocket48-summarizer-releases/<commit>`；至少保留最近 3 个 release |
| 生产环境文件 | `/etc/pocket48-summarizer/app.env` 与 `web-blue.env` / `web-green.env`；由 `install-server.sh` 以 `0640 root:pocket48` 安装 |
| 移动端隔离 profile | `deploy/mobile-integration.env.example`：独立 `DATA_DIR=/var/lib/pocket48-integration`、`DATABASE_NAME=mobile-integration.sqlite3`、`APP_PORT=18765`、`WORKER_MODE=mobile`，所有付费门禁默认关闭 |

**注意**：`deploy/app.env.example` 的 `DASHSCOPE_ASR_MODEL=fun-asr` 与移动端 `mobile-integration.env.example` 强制要求的 `paraformer-v2` 不同。生产若同时运行 Web 与移动端，必须明确各自使用哪份 env、哪个模型；不得把移动端配置照搬覆盖 Web，也不得把共享 Web 模型改为 `paraformer-v2` 而不经评估。

## 4. 部署前检查（获批后执行，全部通过才继续）

1. **代码与 CI**：确认发布目标为已合并的 `main` 提交，CI 成功；Android/Backend 对应 SHA 记录。
2. **环境文件**：核对生产 `/etc/pocket48-summarizer/app.env` 键值齐全（`TRUSTED_HOSTS`、`TRUSTED_PROXY_IPS`、`AUTH_REQUIRED=true`、`DATA_DIR`、`DATABASE_NAME`、OSS endpoint/prefix、DashScope/LLM key、`MAX_REPLAY_HOURS` 等），权限 `0600` 或经批准的最小权限方案；不得在终端/日志打印密钥。
3. **依赖**：确认服务器已安装 FFmpeg/ffprobe、`fonts-noto-cjk`、`fonts-lxgw-wenkai`、`fonts-noto-color-emoji=2.042-1`；执行 `verify-color-emoji.py` 与字体校验。
4. **磁盘与资源**：预留足够磁盘（数据库、备份、clips、临时文件、`5 GiB` 磁盘安全预留）；确认内存余量与 Worker 内存限制。
5. **数据库备份**：先停写入或使用 `sqlite3 .backup` 生成快照并校验 `integrity_check`；确认备份文件权限 600 与异地留存。
6. **迁移核对**：对比生产 `schema_migrations` 与发布版本迁移目录，处理 `029_asr_provider.sql` 差异（见 §6）。
7. **OSS 与密钥**：确认生产 RAM 最小权限用户、Bucket 私有、前缀与生命周期规则；确认测试/生产隔离。
8. **监控与告警**：至少完成基础可用性/5xx/Worker/磁盘/费用告警后再发布（或所有者明确书面接受分阶段实施）。
9. **发布窗口与回滚决策人**：明确实施人、窗口、回滚触发条件与数据保留。

## 5. 部署步骤（方案，未执行）

仓库提供两种方式，任选其一，但发布提交必须与已验证 CI 的 `main` 一致：

### 方式 A：服务器本机执行（现有脚本）

```bash
# 在生产服务器以 root 执行；release_ref 必须是已通过 CI 的 main 提交
sudo /opt/pocket48-summarizer/scripts/deploy-release.sh <COMMIT_SHA>
```

`deploy-release.sh` 行为（已审计）：

1. `flock` 防止并发部署；fetch 并解析提交。
2. 若 release 目录无效则从提交归档重建 venv 并安装 `requirements.lock` 与项目；目录权限 `root:pocket48 0750`。
3. 安装 systemd 单元；加载 `/etc/pocket48-summarizer/app.env`，校验 FFmpeg/字体/emoji。
4. 启用 clip maintenance，等待 `video_clips`、`video_clip_exports`、`ai_cover_generations` 的清空/排空（`CLIP_DRAIN_SECONDS` 默认 600）。
5. 在备用槽位建立 release 软链，写入 `web-<slot>.env`（`APP_PORT`、`APP_RELEASE=<commit>`、`ENABLE_WORKER=false`、`ENABLE_CLIPPER=true`），启动备用槽位并执行槽位健康检查（含 `release` 匹配）。
6. 切换 Caddy upstream；连续 5 次（间隔 2s）公网健康检查；失败则自动切回原槽位并退出。
7. 提交状态（`previous-slot`/`active-slot`），停用旧槽位与旧 legacy 服务，清理 maintenance。
8. 切换 Worker release；切换 voice-monitor release；保留最近 3 个 release。

### 方式 B：GitHub Actions `Deploy production`（手动 `workflow_dispatch`）

- 仅允许在 `main` 上触发；`validate` 先运行 `verify-color-emoji.py`、`pytest -q`、`compileall`、`node --check`、`bash -n` 与关键文件存在性检查。
- `deploy` 作业使用 `production` 环境、并发组 `pocket48-production`（不并发）、受限 SSH key 连接 `PRODUCTION_HOST`（需仓库变量与 secrets 已配置），远端执行对应部署命令。
- 当前 GitHub 仓库 `origin` 与部署文档地址不一致，触发前需所有者确认生产方式。

### 部署后验证

```bash
# 只读验证（不输出密钥）
curl -fsS --proto '=https' --tlsv1.2 https://api.snh48stats.top/healthz
# 期望：status=ok, release=<目标 commit>, missing_configuration=[]
systemctl is-active pocket48-web@blue pocket48-web@green caddy
systemctl status pocket48-worker pocket48-voice-monitor --no-pager
journalctl -u pocket48-worker --since -10m --no-pager | tail -50
# 确认 API 与 Worker 指向同一 release commit（通过槽位/Worker 软链与 healthz）
# 确认备份定时器与最近一次备份
systemctl list-timers | grep pocket48
ls -la /var/backups/pocket48-summarizer | tail
```

验收口径：

- 公网 `/healthz` 的 `release` 等于目标提交，`missing_configuration=[]`。
- 蓝绿当前槽位与 Worker 软链指向同一 release；`pocket48-worker.service` 活跃且就绪。
- Caddy/TLS/安全头正常；80→443 跳转。
- 新日志无密钥/签名 URL 泄露；访问日志与单元日志可定位。
- 基础业务 smoke（仅使用已存在测试账号，不发起付费任务）：登录、页面、健康检查、备份脚本手动触发校验。

## 6. 数据库迁移方案

- 迁移由应用启动时 `Database.initialize` 执行（`flock` migration 锁 + `schema_migrations` 记录），发布脚本本身不单独跑迁移。部署前必须明确每个未应用迁移的影响。
- 当前差异：
  - Backend main 迁移 44 个（001–044）；本地生产 Web 库快照 45 条，多出 `029_asr_provider.sql`。
  - 迁移 `043_mobile_budget.sql`（预算账本）、`044_mobile_g4b_one_job_gate.sql`（一次性门禁）为移动端量产依赖，需确认生产库已/将按顺序应用。
- 执行前步骤（获批后）：
  1. 只读导出生产 `schema_migrations`、`PRAGMA integrity_check`、表/索引清单。
  2. 确认 `029_asr_provider.sql` 来源与内容；若生产库为历史手工迁移，需确保不因缺少文件导致后续迁移校验/回滚歧义，并在发布前记录差异处置方案（禁止擅自删除生产 schema 记录）。
  3. 执行 `sqlite3 /var/lib/pocket48-summarizer/pocket48.sqlite3 ".backup ..."` 并校验备份可读；确认最近自动备份存在。
  4. 按蓝绿流程部署新 release，由应用启动执行迁移；观察启动日志与 `schema_migrations` 变化。
  5. 迁移失败即停止切流/回滚（见 [ROLLBACK-PLAN.md](ROLLBACK-PLAN.md)）。
- 迁移策略要求：新增迁移必须向后兼容上一 release（旧版本读取新 schema 不报错），否则回滚需同时恢复数据库备份。

## 7. OSS 与密钥配置方案

- 生产使用独立 RAM 用户最小权限（详见 [SECURITY-REVIEW.md](SECURITY-REVIEW.md) 与 [PRODUCTION-READINESS-REPORT.md](PRODUCTION-READINESS-REPORT.md) §3.3）。
- 生产与测试使用不同 Bucket 或不同受限前缀；测试环境对主账号 AccessKey 的风险接受不自动扩展到生产。
- 环境文件仅存服务器，权限按最小化配置（建议 `0600 root:root` 或 `0640 root:pocket48` 且限制服务用户读取；当前安装脚本为 `0640 root:pocket48`，与 0600 要求存在差异，需所有者决策）。
- 不在部署日志、GitHub Actions 日志、报告、APK 中出现任何长期密钥。

## 8. Android 正式发布步骤（方案，未执行）

1. 所有者提供正式签名 keystore、别名、口令注入方式（CI secrets 或本地安全环境）；不得把 keystore/口令写入仓库。
2. 在 `app/build.gradle.kts` 配置 release signing（`applicationId=com.pockt48.lrc_to_cc_video` 不改；不破坏现有模板/草稿/历史作品）。
3. 修复或书面接受 #117：release 关闭明文流量（或仅白名单受信域）、备份规则排除草稿/偏好/凭据；明确 Release AI 默认开关与允许主机。
4. 构建 `assembleRelease` / `bundleRelease`；运行 `apksigner verify`、`lintVitalRelease`、R8 mapping 归档。
5. 在目标设备矩阵安装签名 RC，执行安装、升级（旧版本数据迁移）、导出核心链路、AI 入口与弱网/异常恢复测试。
6. 生成最终 release 说明、版本号（当前 `versionCode=1`、`versionName=1.0`）、产物 SHA-256 与发布渠道。
7. 发布前再次确认 API 兼容性（生产 Backend 版本、移动端 API 契约与鉴权）。

## 9. 审批与执行清单（B 部分，逐项需所有者批准）

| # | 操作 | 风险 | 批准前要求 |
|---|---|---|---|
| 1 | SSH 登录生产服务器执行只读审计 | 低 | 提供凭据/授权操作人 |
| 2 | 确认生产 OSS 权限并可能切换 RAM 用户 | 高 | 所有者批准方案；旧密钥回退预案 |
| 3 | 修改生产环境变量 | 高 | 审批变更内容与回滚方案；备份 env |
| 4 | 生产数据库迁移 | 高 | 备份 + 迁移差异核对 + 回滚方案 |
| 5 | 生产部署（蓝绿） | 高 | 签名 RC/后端门禁通过；监控与告警就绪或书面接受；回滚决策人到位 |
| 6 | 清理生产 OSS 对象 | 高 | 明确对象前缀、清单与不可恢复风险 |
| 7 | 启动真实付费任务 | 高 | 历史费用核对闭环、预算上限与授权 |
| 8 | 正式发布 Android | 高 | 签名 RC 验收通过、#116/#117 关闭 |

## 10. 未验证事项

- 上述脚本与 GitHub Actions 部署流程未在生产环境实际执行；仅在仓库静态审计与本地隔离环境验证。
- 生产服务器规格、资源占用、防火墙、安全组、日志、env、备份目录、Worker 与 voice-monitor 状态均因无 SSH 访问为 NOT TESTED。
- 腾讯云与阿里云香港 ECS 的差异、账户归属与计费主体需所有者确认。
