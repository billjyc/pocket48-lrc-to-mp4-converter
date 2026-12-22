# 安全审计（UE 最终验收 / 发布准备）

- 审计基线：Android `main` @ `4b43a86`；Backend `main` @ `c3fc00c`。
- 审计方式：当前源码/Manifest/Gradle/工作流/依赖与密钥模式静态检查 + 本地构建门禁 + 生产公开端点只读检查；未修改任何生产配置、密钥或服务器。
- 历史详细审计：[../SECURITY-REVIEW.md](../SECURITY-REVIEW.md)（Phase 10.5，2026-12-20）；本轮复核并记录其后的变更与新增发现，不重复复制全文。

## 1. 结论

**FAIL — 安全门禁未通过，正式发布阻止**

- 阻塞项：Android 正式 Release 签名缺失（**#116，P0**）；生产 OSS 最小权限、生产服务器/环境/日志/备份无法独立核验（**BLOCKED**）；生产监控/告警缺失（**#160，P1**）；部署文档/生产工作流域名漂移（**#159，P2**，运维配置缺陷）。
- 相较 Phase 10.5 已关闭：**#117**（Release 明文流量与备份规则）已修复并关闭；当前 Release Manifest 禁止明文、`allowBackup=false`、备份/迁移排除全部本机数据。
- 仓库与公开面未发现真实密钥/私钥泄露；未发现需新增代码修复的 Android 侧 P0/P1 安全缺陷。

## 2. Android Release 检查

| 检查项 | 状态 | 结果与证据 |
| --- | --- | --- |
| 正式 applicationId | PASS | `com.pockt48.lrc_to_cc_video`（未修改）；`aiInt` 为独立 `.aiint` 调试联调构建，不进入 Release |
| versionCode / versionName | 待确认 | 默认 `versionCode=1`、`versionName=1.0`；支持 `-PmukeVersionCode/-PmukeVersionName`；正式发布前需所有者确认历史已发布版本与目标版本（未发现既有正式发布记录） |
| Release 签名 | **FAIL / BLOCKED（#116）** | 无 `keystore.properties`、无 `*.jks`/`*.keystore`、无 `MUKE_RELEASE_*` 环境变量；`:app:assembleRelease` 被 `app/build.gradle.kts` 配置门禁明确拒绝；不能生成可安装/升级的正式签名 APK/AAB |
| 签名证书指纹 | **BLOCKED** | 无正式 keystore，无可登记 SHA-256/证书指纹；不得以临时/测试密钥替代 |
| R8 / ProGuard | PASS（静态）/ 当前 Release 打包未执行 | `release` 启用 `optimization { enable = true; packageScope = setOf("androidx.**") }`；`ndk.abiFilters = arm64-v8a, armeabi-v7a`；Release-02 历史临时签名构建有 mapping 约 347k 行与启动/导出冒烟证据；当前 main 因 #116 门禁无法重新打包，R8 运行时 NOT TESTED（当前构建） |
| Manifest 权限 | PASS | `INTERNET`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`FOREGROUND_SERVICE_MEDIA_PROCESSING`、`POST_NOTIFICATIONS`、`WAKE_LOCK`、`WRITE_EXTERNAL_STORAGE maxSdkVersion=28`；仅 MainActivity exported，`ExportService`/`ReplayDownloadService` exported=false；服务类型明确 |
| 网络安全配置 | PASS（#117 已修） | `android:usesCleartextTraffic="false"` + `network_security_config` `<base-config cleartextTrafficPermitted="false">`；Debug 仅 `src/debug` 覆盖允许本地测试，不进入 Release |
| 备份规则 | PASS（#117 已修） | `android:allowBackup="false"`；`backup_rules.xml` 与 `data_extraction_rules.xml` 对 cloud-backup/device-transfer 排除 root/file/database/sharedpref/external；不云备份草稿/偏好/素材/AI 本地数据 |
| 日志与调试开关 | PASS（静态） | Release `AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED` 默认 false；调试用 `DebugExportEngineReceiver`、`ReviewPermissionProvider` 仅在 `src/debug` Manifest 声明；源码 `Log.w` 仅记录错误描述/异常对象，未发现打印 Token/密钥/签名 URL 的 `Log.d`/`println` 证据（非形式化日志审计，生产日志不可读） |
| API 环境地址 | PASS | Release 无硬编码 AI 生产地址/密钥；仅 Pocket48 公开 API/分享链接域名；AI 服务地址由用户在设置页配置，正式 AI 默认关闭；`aiInt` 的测试证书仅用于内部联调源集，不进入 Release |
| 密钥及敏感信息泄露 | PASS WITH NOTES | 全仓库模式扫描（`LTAI...`、`sk-...`、`PRIVATE KEY`、`OSSAccessKeyId=`、`AccessKeySecret`）无命中；tracked 文件无 `.env`/`.jks`/`.keystore`；仅 `ai_int_local_cert.pem`（公钥证书，无私钥）与 `keystore.properties.example`；**历史证据**中保留生产域名 `api.snh48stats.top`、测试账号 `muke` 等标识（AI-CLOSEOUT §6 已披露，非密钥）；生产 env/log 未核验 |
| 第三方依赖及许可证 | PASS WITH NOTES | Media3 1.11.1（Apache-2.0，含本地 `media3-effect` 1.11.1 补丁，Apache-2.0）、AndroidX/Compose/Material3（Apache-2.0）、Hilt/ksp（Apache-2.0）、OkHttp 4.12.0（Apache-2.0）、DataStore（Apache-2.0）、Kotlin/coroutines（Apache-2.0）、`ffmpeg-kit-lts-min-16kb:6.1.4`（LGPL-3.0，min 包，无 GPL 编码器）。**未发现仓库根 LICENSE 文件**，无依赖漏洞扫描（SCA）CI 证据；建议发布前补齐许可证清单与 SCA 检查（非阻塞 note） |
| APK/AAB 安装与升级 | **BLOCKED（正式）** / 历史证据 | 正式签名 RC 无法构建；RELEASE-02 临时签名 v1→v2 覆盖升级与数据保留 PASS（仅验证流程，**不是正式 RC**）；UE100-D 旧 APK 覆盖探针为历史证据；正式签名与历史正式包兼容升级 NOT TESTED |

## 3. Backend / 生产环境安全检查（只读）

| 检查项 | 状态 | 结果与证据 |
| --- | --- | --- |
| 代码侧认证/会话/CSRF/账号隔离 | PASS（历史+当前 CI） | Phase 10.5 审计：scrypt 密码、5 次失败锁定、Token 摘要存储、CSRF 校验、scope 隔离；当前 CI #20 通过；AI 账号隔离见 [ai-acceptance.md](ai-acceptance.md) |
| 日志脱敏（代码/测试） | PASS | `logsafe.py` + `tests/test_logsafe.py`/`test_cli_entry.py` 在 CI 通过；生产日志 NOT TESTED |
| 生产 OSS 权限与 RAM 最小权限 | **NOT TESTED / BLOCKED** | 无生产只读凭据；#50 的 AccessKey 风险接受仅限隔离测试，不自动扩展到生产；生产 Bucket 私有/前缀权限/生命周期无法核验 |
| 生产环境变量/文件权限/防火墙/SSH/OS 补丁 | **NOT TESTED / BLOCKED** | 无 SSH 访问；无法核验 env 最小权限、22/80/443 暴露、应用仅 127.0.0.1、日志与防火墙 |
| 生产版本一致性 | PASS（本次实测） | `GET https://api.snh48stats.top/healthz` 200，`release=c3fc00c`（等于 Backend main），`missing_configuration=[]`；旧 `p48.ruokezhang.com` 访问超时且部署文档仍引用（#159） |
| 生产监控/告警 | **FAIL（#160）** | 无 `/metrics`、告警规则、通知渠道、告警负责人；无法及时发现安全事件/异常费用/备份失败 |
| 备份与恢复 | 隔离演练 PASS / 生产 NOT TESTED | 隔离备份恢复与全表校验历史 PASS；生产备份存在性、内容、恢复未核验 |
| 真实付费/密钥调用 | PASS（边界遵守） | 本轮 0 次真实 ASR/LLM/OSS 调用、0 元费用；生产付费能力归档为关闭、单任务授权 consumed；未重置账本 |

## 4. 发现项汇总

| ID | 级别 | 状态 | 描述 | 处置 |
| --- | --- | --- | --- | --- |
| SEC-UE-01 | P0 | OPEN（#116） | Android 正式 Release 签名资料缺失，无法生成签名 RC、无法验证安装/升级/证书指纹 | 所有者提供受保护 keystore/环境变量，执行受保护 `android-release.yml`，登记证书与产物 SHA-256；不得用临时密钥替代 |
| SEC-UE-02 | P1 | OPEN（#160） | 生产监控/告警与负责人/通知渠道缺失 | 指定负责人并落地 P0/P1 指标告警，完成演练与静默规则 |
| SEC-UE-03 | P1 | BLOCKED | 生产服务器/env/OSS RAM/日志/备份无只读核验 | 获授权后按 Phase 10.5 [PRODUCTION-READINESS-REPORT.md](../PRODUCTION-READINESS-REPORT.md) 与 ROLLBACK-PLAN 执行只读审计并留存脱敏记录 |
| SEC-UE-04 | P2 | OPEN（#159） | Backend 部署文档/工作流/Caddy/TRUSTED_HOSTS 模板仍指向旧域名 `p48.ruokezhang.com`，与生产 `api.snh48stats.top` 不一致 | 所有者确认生产域名与部署关系，更新文档/模板/工作流/监控检查 |
| SEC-UE-05 | P2 | OPEN（note） | 仓库无根 LICENSE、无 SCA 依赖漏洞扫描证据；历史证据含生产域名/非密钥账号标识 | 发布前评估补充许可证清单/SCA；历史证据脱敏由所有者决定 |
| SEC-UE-06 | P2 | OPEN（note） | 生产回滚未演练、决策人/通知渠道未指定 | 纳入发布准备：指定回滚决策人，在隔离/预发演练蓝绿回滚 |
| SEC-UE-07 | 已关闭 | CLOSED（#117） | Release 明文流量/备份配置问题 | 当前 Manifest/XML 已修复，Release 默认禁止明文与全量排除备份；已复核通过 |

## 5. 结论与边界

- **Android 侧代码/配置安全基线良好**：无真实密钥泄露、Release 禁止明文与备份、隐藏调试入口、AI 默认关闭；#117 已关闭。
- **正式发布安全门禁未通过**：P0 #116（签名）+ P1 #160（监控）+ 生产环境不可独立核验 + #159 配置漂移；不将隔离演练或历史临时签名结果表述为正式发布通过。
- 本审计未执行任何生产修改、密钥轮换、OSS 清理、数据库迁移或正式发布。
