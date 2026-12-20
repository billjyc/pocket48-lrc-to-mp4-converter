# 幕刻正式发布 · 安全审计报告

日期：2026-12-20（CST）
审计范围：Android 客户端、Backend 仓库与部署配置、生产域名公开面、OSS/供应商配置模板、生产服务器可访问性边界
基线：Android `origin/main` `25845d4739c7d089d412d01ded59eec38ff8dcfb`；Backend `origin/main` `384239586d8d16b1a26d5c1121b85fb704fdb715`
证据：[03-security-audit.txt](evidence/production-readiness/03-security-audit.txt)、[01-server-probe.txt](evidence/production-readiness/01-server-probe.txt)、[04-android-release-audit.txt](evidence/production-readiness/04-android-release-audit.txt)

> 本报告不包含任何真实密钥、口令、Token、私钥或证书私钥内容。所有扫描结果仅记录文件名、键名、长度和是否命中。

## 1. 结论

**FAIL（安全审计未通过，阻断正式发布）**

- 阻塞项：Android 正式签名缺失（P0 #116）、Release 明文流量与备份配置（P1 #117）、生产 OSS 主账号 AccessKey 风险未解除、生产服务器/环境/日志/备份/OAuth 之外的密钥管理无法核验、监控告警缺失导致安全事件不可发现。
- 仓库与公开面通过项：无真实密钥进入 Git；HTTPS/TLS/安全头正常；认证（scrypt、锁定、会话/Token 摘要、CSRF）、日志脱敏、移动端上传前缀校验、账号/任务隔离在代码与测试层通过；无供应商回调端点。
- 生产实际环境的安全配置（防火墙、安全组、SSH 限制、OS 补丁、env 文件权限、OSS Bucket 权限、日志脱敏效果）因无 SSH 访问与无所有者授权为 **NOT TESTED / BLOCKED**。

## 2. 泄露检查（阻断条件）

| 检查项 | 结果 | 说明 |
|---|---|---|
| Android tracked 文件敏感文件名（`.env`/`.jks`/`.keystore`/`.key`/`.p12`） | 未发现 | `git ls-files` 检查 |
| Android 高信号密钥模式（`LTAI...`、`sk-...`、`BEGIN ... PRIVATE KEY`） | 命中 2 个文件，均为合成/文档占位 | `docs/management/ai-int/G4-final-acceptance-report.md`（描述测试夹具的假 AccessKey / 假 API Key）；`tools/ai-int/test_redact_log.py`（假 AccessKey 与签名 URL 夹具） |
| Android 证书资源 | 仅证书，无私钥 | `app/src/aiInt/res/raw/ai_int_local_cert.pem`：`BEGIN CERTIFICATE` 1，`PRIVATE KEY` 0 |
| Backend tracked 文件敏感文件名（`.env`/`.pem`/`.key`/`.p12`） | 未发现 | `git ls-files` 检查 |
| Backend 高信号密钥模式 | 命中 2 个测试文件，均为合成占位 | `tests/test_cli_entry.py`、`tests/test_logsafe.py`（假 AccessKey / 假 API Key / 假签名 URL 夹具） |
| Git 历史敏感文件名 | 未发现 `.env`/`.jks`/`.keystore`/`.pem` | 双仓库 `git log --all --name-only` 检查 |
| 部署模板密钥字段 | 模板密钥项均为空（长度 0） | `deploy/app.env.example`、`deploy/mobile-integration.env.example` 中 `ARK_API_KEY`、`ALIYUN_ACCESS_KEY_ID/SECRET`、`DASHSCOPE_API_KEY`、`LLM_API_KEY` 均为空 |
| 本地 Backend `.env` | 未跟踪、权限 `600` | 未输出内容；不在 Git 中 |
| 生产服务器 env | **NOT TESTED / BLOCKED** | 无 SSH 访问 |
| 生产日志 | **NOT TESTED / BLOCKED** | 无 SSH 访问 |

**判定**：在已检查的仓库与公开面中未发现真实密钥泄露；因此不触发“发现泄露立即阻断发布”的泄露阻断，但上述未检查的生产范围仍需获批后核验。

## 3. 十项安全审计

| # | 检查项 | 结论 | 证据与说明 |
|---|---|---|---|
| 1 | AccessKey | **FAIL（生产风险未解除）/ PASS（仓库无泄露）** | 仓库与历史无真实 AccessKey；测试环境继续使用主账号 AccessKey 的风险接受仅限当前测试环境，不构成生产授权；生产专用 RAM 最小权限未实施与验证；生产 OSS 权限无法核验 |
| 2 | 数据库密码 | **PASS WITH NOTES** | SQLite 无数据库口令；依赖文件系统权限与 OS 用户隔离。生产 DB/env 权限无法核验；安装脚本 env 权限 `0640 root:pocket48` 与“0600”要求存在差异 |
| 3 | API Token | **PASS（实现/测试）/ NOT TESTED（生产）** | 移动端 Token 仅存摘要（token digest）、TTL 24h；会话 token 以哈希存储；密码使用 scrypt（N=2^15, r=8, p=1）与恒定时间比较；5 次失败锁定 15 分钟；CSRF token 哈希校验；无真实 Token 进仓库 |
| 4 | JWT 签名密钥 | **PASS（N/A）** | 当前不使用 JWT；使用服务端会话 + 随机 Token 摘要。若未来引入 JWT，需新增密钥管理与轮换方案 |
| 5 | HTTPS 证书 | **PASS WITH NOTES** | Let's Encrypt 证书 CN=`p48.ruokezhang.com`，有效 2026-10-23 至 2027-01-21；HTTP 308→HTTPS；HSTS `max-age=31536000`；自动续期运行状态未核验（无 SSH） |
| 6 | 日志脱敏 | **PASS（代码/测试）/ NOT TESTED（生产）** | `logsafe.py` 过滤签名 URL、Bearer、Authorization、`LTAI*`、`sk-*`、password/secret 等；CLI/各入口启用日志卫生；测试通过。生产日志实际内容与轮转未检查 |
| 7 | 文件上传权限 | **PASS WITH NOTES（代码）/ NOT TESTED（生产）** | 移动端固定前缀 `mobile/v1/audio/`，`sign/head/delete/sign_read` 均校验前缀；上传授权 15 分钟；读取签名 URL TTL 21600s（6 小时，偏长，建议生产缩短并评估）；Web 模板 TTL：普通 14400s、剪辑 3600s、AI 封面 3600s、源图 900s；生产 Bucket 私有策略/生命周期/CORS 无法核验 |
| 8 | 账号隔离 | **PASS（代码/设备测试）/ NOT TESTED（生产）** | 移动端凭据/缓存按账号哈希目录隔离；AI-02 设备测试覆盖账号切换、旧账号响应不污染新账号（PR #114）；生产账号数据未核验 |
| 9 | 任务权限校验 | **PASS（代码/测试）/ NOT TESTED（生产）** | 任务归属校验、移动任务隔离、幂等/一次性门禁（044）、预算账本（043）与 fail-closed 逻辑有 pytest 覆盖；生产真实权限矩阵未核验 |
| 10 | 供应商回调验证 | **PASS（N/A，当前无回调）** | 代码中未发现 provider callback/webhook 端点；供应商交互为服务端主动调用/轮询。若未来启用回调，必须实现签名校验、防重放、来源白名单与幂等；当前无需阻断 |

## 4. 发现项与风险清单

| ID | 级别 | 状态 | 描述 | 处置建议 |
|---|---|---|---|---|
| SEC-01 | **P0** | OPEN（Issue #116） | Android 无正式签名配置，Release 仅未签名 APK/AAB，无法安装/升级/验签 | 所有者提供 keystore 与安全注入方式；配置 release signing；生成签名 RC 并 `apksigner verify` |
| SEC-02 | **P1** | OPEN（Issue #117） | Release `usesCleartextTraffic=true` 且 `network_security_config` 允许明文；`allowBackup=true` 且备份规则模板为空 | Release 禁止明文或仅白名单 TLS；备份规则排除草稿/偏好/凭据（或关闭备份）；重新构建验证 |
| SEC-03 | **P1** | OPEN（待所有者） | 生产 OSS 主账号 AccessKey 权限过大，测试风险接受不得扩大到生产 | 采用 §5 专用 RAM 最小权限；测试/生产隔离；Owner 决策与记录 |
| SEC-04 | **P1** | BLOCKED（无 SSH） | 生产环境变量、密钥有效性、文件权限、日志脱敏、防火墙、安全组、SSH 暴露、OS 补丁无法核验 | 获批后按部署方案只读审计；确认仅 22/80/443 开放、应用仅监听 127.0.0.1、env 最小权限 |
| SEC-05 | **P1** | BLOCKED（无 SSH/版本不明） | 线上 release 哈希不在仓库历史；部署文档仓库地址与当前 `origin` 不一致 | 确认部署来源、提交与 CI 对应关系；启用部署审计记录 |
| SEC-06 | **P2（测试夹具）** | 已确认非真实泄露 | 测试/文档中的假 AccessKey/sk- 字符串 | 保留为安全回归夹具；持续使用高信号扫描防止真实密钥误提交 |
| SEC-07 | **P2** | OPEN（建议改进） | 移动端读取签名 URL TTL 21600s 偏长；生产 env 权限 `0640` 与 0600 要求有差异 | 评估缩短读取 URL TTL、限制可达对象；Owner 决策 env 权限基线并记录 |
| SEC-08 | **P1** | OPEN（监控缺失） | 无安全事件/异常/费用告警，泄露或异常调用难以发现 | 落地 [MONITORING-AND-ALERTING.md](MONITORING-AND-ALERTING.md) |
| SEC-09 | **P2** | 建议 | 无 CSRF/认证相关生产安全头之外的审计日志导出与告警；无依赖漏洞扫描定期任务证据 | 增加依赖扫描与日志告警；不改变当前功能范围 |

## 5. 生产专用 RAM 最小权限方案

目标：生产不再使用主账号 AccessKey；测试环境风险接受不自动扩展。

1. 新建 RAM 用户 `pocket48-prod-app`（无控制台登录），仅 OpenAPI AccessKey。
2. 自定义策略限定生产 Bucket 与路径前缀：
   - 临时音频/移动端前缀 `mobile/v1/audio/`：`oss:PutObject`、`oss:GetObject`、`oss:DeleteObject`。
   - Web 临时前缀（如 `pocket48-summarizer/`）：`oss:PutObject`、`oss:GetObject`、`oss:DeleteObject`，配合 1 天生命周期。
   - 长期剪辑/封面前缀（如 `pocket48-clips/`）：按功能授予 `oss:PutObject`、`oss:GetObject`（删除权限按业务最小化确认）。
   - 默认不授予 `oss:ListObjects`、Bucket 管理、权限/ACL、生命周期、跨 Bucket 操作。
3. Bucket 保持私有、阻止公共访问；读取仅通过短期签名 URL；上传/回放路径经 HTTPS。
4. 生产服务器仅以最小权限文件保存新 AccessKey；旧主账号 AccessKey 从生产 env 移除（由所有者批准与执行轮换）。
5. 监控 RAM 用户调用异常、失败率与费用；配置告警。
6. 测试/联调使用独立 RAM 用户、独立 Bucket 或受限前缀；控制台确认生命周期规则只作用于临时前缀。
7. 验收：以新 RAM 用户执行上传/读取/删除/越权访问测试（请求非授权前缀应被拒绝）；留存脱敏结果。

**若所有者最终决定生产继续使用主账号 AccessKey**：必须单独记录决策（决策人、日期）、影响范围（OSS 全部权限）、补偿控制（IP 白名单/操作审计/最短有效期/定期轮换/泄露应急）与复核日期；本报告不将其视为已通过的技术最小权限。

## 6. 生产变更安全边界

以下操作均需所有者明确批准，本阶段未执行：

- 修改生产服务器防火墙/安全组/SSH/服务配置。
- 修改生产环境变量、OSS 权限或 RAM 用户。
- 轮换密钥、删除或清理生产 OSS 对象、迁移生产数据库。
- 生产部署、Android 正式发布。
- 启动真实付费 ASR/LLM 调用。

## 7. 未验证事项

- 生产服务器与生产环境（见 [07-not-tested-and-blockers.txt](evidence/production-readiness/07-not-tested-and-blockers.txt)）。
- 生产 OSS Bucket 公开访问阻止、生命周期、CORS、RAM 策略。
- 生产日志真实脱敏效果与日志可访问性。
- 生产账号与任务权限矩阵的真实数据检查。
- 证书自动续期与生产 TLS 配置持久化。
- 供应商密钥有效性与账单/费用异常。
