# Gate 10：安全、隐私及依赖审查

- 审计基线：Android `main` `3247cb4`；Backend `main` `f6ba90f`（生产 `c3fc00c`）
- 证据：[evidence/security/config-audit.txt](evidence/security/config-audit.txt)、[dependency-review.md](dependency-review.md)、[evidence/prod/health-endpoints.txt](evidence/prod/health-endpoints.txt)、[release-06/signing-audit.md](../release-06/signing-audit.md)、[release/ue-final/security-review.md](../release/ue-final/security-review.md)
- 边界：静态配置/源码/依赖/公开端点只读检查；未执行生产攻击测试、密钥轮换、OSS/DB 写操作；未打印任何完整凭据。

## 1. Android 安全配置（独立复核）

| 检查项 | 结果 | 说明 |
| --- | --- | --- |
| applicationId / 签名配置 | FAIL（#116） | `com.pockt48.lrc_to_cc_video` 未变；正式签名资料缺失，签名门禁阻止打包 |
| Manifest 权限 | PASS | INTERNET、FOREGROUND_SERVICE、FOREGROUND_SERVICE_DATA_SYNC、FOREGROUND_SERVICE_MEDIA_PROCESSING、POST_NOTIFICATIONS、WAKE_LOCK、WRITE_EXTERNAL_STORAGE(maxSdk 28)；无存储/位置/通讯录等多余危险权限 |
| exported 组件 | PASS | 仅 `MainActivity`（MAIN/LAUNCHER）；`ExportService`/`ReplayDownloadService` `exported=false`；无多余 Provider/Receiver/Broadcast；Debug 组件（`DebugExportEngineReceiver`、`ReviewPermissionProvider`）仅在 `src/debug` Manifest |
| 深链/Intent/FileProvider/URI 授权 | PASS | main Manifest 无外部 deep link scheme；无自定义 FileProvider 暴露；Photo Picker/MediaStore 按系统授权；无 `grantUriPermissions` 宽泛授权 |
| 网络安全配置 | PASS | `usesCleartextTraffic=false` + `network_security_config` base-config 禁止明文；Debug 源集单独允许本地 127.0.0.1 测试，不进入 Release；aiInt 测试证书仅在 aiInt 源集 |
| 凭据存储/登录令牌 | PASS（静态） | 登录凭据使用应用私有存储/加密摘要（按既有测试与实现）；Release 不含供应商/OSS/LLM 密钥；AI 服务地址由用户配置并要求 HTTPS；未发现硬编码 Token |
| 用户数据隔离 | PASS（测试） | 项目/素材/草稿/作品与 AI 账号 scope 隔离；`allowBackup=false` 且备份/迁移规则排除全部本机数据；A↔B 账号隔离测试通过 |
| 外部文件访问 | PASS | 相册导入/导出按系统选择器与 MediaStore；不读取任意外部路径；应用私有目录临时文件终态清理 |
| 日志脱敏 | PASS WITH NOTES | Android 未发现打印 Token/密钥/签名 URL 的 `Log.d`/`println` 证据（源码模式检查）；非形式化全量日志审计；Release 实际崩溃日志未采集（无崩溃上报 SDK） |
| 上传文件保留及删除 | PASS（隔离/代码） | Backend 隔离测试覆盖清理复查；Android 本地音频提取临时文件导出后清理；生产 OSS 实际对象未核验 |
| Debug 入口 | PASS（Release） | Debug 导出引擎 Receiver/测试 Provider/明文放行仅 `src/debug`；Release 合并 Manifest 无 Debug 组件（RELEASE-06 合并 Manifest 核对） |
| 正式 AI 配置 | PASS（默认关闭） | Release `AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED` 默认 `false`、`AI_ALLOWED_HOST=""`；用户入口停用提示；需所有者确认首版停用决策 |
| 隐私政策/用户授权说明 | NOTES | README 说明数据本机处理、AI 需用户授权上传、不云端备份本地数据；应用内隐私政策/授权文案未在本轮逐页审计，需发布前确认（P2/Note） |
| 仓库敏感信息扫描 | PASS WITH NOTES | 模式扫描命中仅为测试/文档中的假值（`tools/ai-int/test_redact_log.py`、G4 报告）；tracked 敏感文件仅 `ai_int_local_cert.pem`（公钥证书，CN=127.0.0.1，非私钥）；无 `.env`/`.jks`/`.keystore` 入库；历史证据含生产域名/非密钥账号标识（已披露） |
| 开源许可证 | FAIL（note/P2） | Android 仓库无根 `LICENSE`；第三方依赖许可证已在文档梳理（FFmpegKit LGPL-3.0 min 无 GPL，其余 Apache-2.0/MIT 等），但无自动化许可证/SCA 门禁（FINAL-P2-003） |

## 2. Backend / 生产安全

| 检查项 | 结果 | 说明 |
| --- | --- | --- |
| 认证/会话/CSRF/账号隔离 | PASS（代码/测试/CI） | 历史审计 scrypt/锁定/Token 摘要/CSRF/scope + 当前 pytest 775 passed；真实生产账号安全未独立验证 |
| 日志脱敏 | PASS（代码/测试） | `logsafe.py` + 测试通过；生产日志内容/权限/轮转 NOT TESTED |
| 生产 OSS RAM 最小权限/桶策略/生命周期 | **NOT TESTED / BLOCKED** | 无生产只读凭据；测试环境主账号风险例外不扩展到生产（#50） |
| 生产 env/文件权限/防火墙/SSH/OS 补丁 | **NOT TESTED / BLOCKED** | 无 SSH/只读访问；无法核验 `/etc/pocket48-summarizer/*.env`、监听地址、22/80/443 暴露、系统补丁 |
| 生产版本/域名 | FAIL（#159） | `api.snh48stats.top` 200 release `c3fc00c`；旧域名 `p48.ruokezhang.com` 同样 200 且 release `77c3e01…` 不在仓库历史；部署文档/工作流/TRUSTED_HOSTS 模板仍写旧域名 |
| 生产监控/告警 | FAIL（#160） | main 无 `/metrics`/告警/通知渠道/负责人；PR #8 未合并；详见 [monitoring-review.md](monitoring-review.md) |
| 备份/恢复/回滚 | FAIL（未验证） | 见 [backup-rollback-review.md](backup-rollback-review.md) |
| 依赖安全 | FAIL/P2 | 本轮 OSV 查询发现 `Pillow 12.3.0` 44 GHSA、`urllib3 2.7.0` 3 GHSA、`certifi 2026.7.22` 1 GHSA；详见 [dependency-review.md](dependency-review.md) |
| 历史测试材料脱敏 | NOTES | 仓库历史证据含公开生产域名/测试账号等非密钥标识；无真实用户音频/转写/密码/Token/私钥入库证据；完整扫描有限（模式匹配，非全量熵扫描） |

## 3. 依赖与正式制品扫描

- Android Release 临时测试签名 APK 由 R8 构建（mapping 347,052 行），无 `application-debuggable`，仅 arm64-v8a/armeabi-v7a；`aapt2 badging`、`apksigner`、`zipalign` 复核见 [release-artifacts.md](release-artifacts.md)。正式制品不存在，无法对其执行最终凭据扫描。
- Android 依赖 OSV 查询 252 个 module:version 记录：仅 Guava（选中 33.3.1-android，媒体库传递依赖）1 项 GHSA（P2，见 dependency-review）。
- Backend OSV 查询 42 个锁定包：3 个包命中（Pillow/urllib3/certifi），均已修复版本可用（P2）。
- 仓库根 LICENSE：Android 缺失；Backend 为 MIT LICENSE。SCA/许可证检查未接入 CI。

## 4. 判定：Gate 10 FAIL

安全门禁未通过：P0 #116 正式签名缺失；P1 #160 监控告警缺失；P1 生产服务器/OSS/env/日志/备份无法独立核验（BLOCKED）；P2 #159 域名漂移；新增 P2 依赖安全公告（Pillow/urllib3/certifi/Guava）与 Android 无根 LICENSE/SCA。Android 代码侧安全基线（禁明文、禁云备份、组件最小导出、无密钥泄露、AI 默认关闭）未发现新的 P0/P1 代码缺陷。
