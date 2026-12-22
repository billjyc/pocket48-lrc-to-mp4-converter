# Gate 08：后端生产准备

- 审计基线：Backend `origin/main` `f6ba90f`（工作树 `/tmp/final-audit/backend-main`，仅测试）；生产 API `api.snh48stats.top`。
- 证据：[evidence/prod/health-endpoints.txt](evidence/prod/health-endpoints.txt)、[evidence/git/repo-state.txt](evidence/git/repo-state.txt)、[release/ue-final/backend-readiness.md](../release/ue-final/backend-readiness.md)、RELEASE-03 分支（PR #8 / Android PR #162，未合并）、本轮后端全量 pytest 775 passed / 3 skipped / 0 failed。
- 边界：只读代码/CI/公开健康探测；**未登录生产服务器、未访问生产数据库/OSS/日志/环境变量、未部署或回滚**。

## 1. 版本与 CI

| 项 | 结果 |
| --- | --- |
| Backend main | `f6ba90f4c3ecaf67701f3d20675b0b7f644b7304`（RELEASE-05 PR #9 合并） |
| 生产 API `/healthz` | HTTP 200：`status=ok`，`release=c3fc00cff425fc5e8b0c3595d3876caaf3b83ad6`，`missing_configuration=[]`，`emoji_font=Noto Color Emoji`，`worker_enabled=false`（API 进程设计） |
| 生产 vs main 差异 | `c3fc00c..f6ba90f` 仅新增 `scripts/mobile_e2e_fake/`（测试工具 5 文件），**无运行时源码差异** |
| Backend CI | main CI run `51046134234`（`f6ba90f`）success；本轮隔离 venv 全量 pytest **775 passed / 3 skipped / 0 failed**（106.10s，2 warnings：Starlette/hxx 弃用提示、oss2 utcnow 弃用） |
| 开放 PR | #8 RELEASE-03（head `fa1afbb`，CI success，mergeable clean，**未合并**） |

## 2. 生产部署与运维核查

| 检查项 | 结果 | 说明 |
| --- | --- | --- |
| 正式 API 域名与 TLS | FAIL（文档/配置漂移） | 实际移动 API `https://api.snh48stats.top/healthz` 200（nginx 前置）；但 main 仓库 `deploy/README.md`、`deploy/Caddyfile`、`deploy/app.env.example`（`TRUSTED_HOSTS`）、`.github/workflows/deploy-production.yml`、`scripts/github-actions-deploy-command.sh`、`scripts/deploy-common.sh` 仍写 `p48.ruokezhang.com`（Issue #159） |
| 旧域名关系 | 不确定 | `https://p48.ruokezhang.com/healthz` 实测 HTTP 200（Caddy），release `77c3e013d3861ae4c7b7b7fbc0e0d6c63e4d7c56`，该提交不在审计仓库历史；与 `api.snh48stats.top` 为不同 release/部署，需所有者确认拓扑（同一后端的不同槽位/旧站点/另一实例） |
| 反向代理/Trusted Host/Proxy | 静态代码/模板部分 | 仓库有 Host 校验/代理信任测试与 Caddy 模板；生产实际 `TRUSTED_HOSTS`/`TRUSTED_PROXY_IPS` 与 Caddy 配置无只读访问，NOT TESTED；PR #8 统一为 `api.snh48stats.top` 唯一来源但未合并 |
| API 健康检查 | PASS（公开面） | 新域名 200、`missing_configuration=[]`；无延迟/错误率历史指标 |
| Worker 就绪状态 | **NOT TESTED** | `worker_enabled=false` 为 API 设计；独立 `pocket48-worker` 进程/心跳/就绪文件/队列无生产访问，无法核验 |
| 单实例保护 | 代码/测试（隔离） | 单 Worker 锁与队列测试存在；RELEASE-03 PR #8 增加隔离演练；生产实际单实例未核验 |
| 数据库迁移状态 | **NOT TESTED（独立）** | main 有 001–045 连续迁移；归档称生产 001–045 已应用（AI-CLOSEOUT §12）；无生产 DB 访问；历史主/生产迁移名称差异需获批核对 |
| SQLite WAL | 代码/测试（隔离） | 备份/恢复测试覆盖 WAL 已提交数据捕获、临时副本校验（Phase 10.5 隔离 + PR #8）；生产 WAL 状态未核验 |
| 文件存储/磁盘容量 | **NOT TESTED** | 无生产 SSH/只读凭据；磁盘/临时目录/FFmpeg 空间无法核验 |
| OSS 生命周期与 RAM 最小权限 | **NOT TESTED / BLOCKED** | 代码/模板要求私有 Bucket、临时前缀生命周期、专用 RAM 最小权限；生产实际 Bucket 策略/RAM/AccessKey 类型无法核验；#50 测试环境主账号风险例外不自动扩展到生产 |
| 日志脱敏 | PASS（代码/测试） | `logsafe.py` 进程级过滤器（URL query/signature/Bearer/LTAI/sk-/password 等）；`test_logsafe.py` 等在本轮 pytest 通过；生产日志实际内容/轮转/权限未核验 |
| 请求超时/错误处理 | PASS（代码/测试） | 现有超时/错误分类/日志脱敏/测试；本轮 pytest 通过；生产 Caddy 超时/连接配置未核验 |
| 服务重启恢复 | PASS（隔离/测试） | 隔离后端 API/Worker 重启恢复测试（RELEASE-05/PR #8 演练）；生产真实服务重启 NOT TESTED |
| 环境变量/凭据隔离 | **NOT TESTED / BLOCKED** | 仓库 `.env.example`/模板无真实密钥；生产 `/etc/pocket48-summarizer/*.env`、`/etc/pocket48-mobile` 等不可读，无法核验最小权限与真实值 |
| 监控/告警 | **FAIL（#160）** | main 无 `/metrics`、ops monitor、告警规则/通知渠道；PR #8 实现但未合并；详见 [monitoring-review.md](monitoring-review.md) |
| 备份/回滚 | **FAIL（未验证）** | main 有 `scripts/backup-sqlite.sh`（每日 timer、保留 14 天）与 `rollback-release.sh`（CI bash -n）；生产备份存在性/恢复与蓝绿回滚未演练；PR #8 增强恢复安全/门禁/监控但未合并；详见 [backup-rollback-review.md](backup-rollback-review.md) |

## 3. Android ↔ 后端契约

- 移动 AI 契约（上传/创建/状态/结果/幂等/scope）在 [ai-billing-review.md](ai-billing-review.md) 复核通过（零付费隔离/真机 E2E）；当前生产 API 健康端点可达。
- 其他 Web 业务接口与 Android 无直接依赖（Android 仅 Pocket48 公开接口与用户配置的 AI 服务地址）。
- Android Release 默认关闭 AI 网络（`AI_PRODUCTION_ENABLED=false`），不硬编码生产 AI 地址/密钥。

## 4. 判定：Gate 08 FAIL

代码/CI/公开健康端点可达且生产运行时与 main 一致；但：
1. RELEASE-03 修复（域名统一、移动运维脚本、恢复安全门禁等）仍在 OPEN PR #8/#162，主分支未生效；
2. Issue #159 域名/部署拓扑未解决，旧域名仍在线且返回未知 release；
3. 生产服务器/Worker/DB/OSS RAM/日志/备份/环境变量均为 NOT TESTED/BLOCKED，无法完成生产安全与就绪核验；
4. 生产监控缺失（#160）。
