# 幕刻 Release Acceptance · 正式发布验收报告

日期：2026-12-19（CST）  
执行角色：TRAE CN Agent  
执行模式：Lean Delivery Mode V2  
证据目录：[evidence/](evidence/)

## 1. 最终发布建议

# **NO-GO（不建议正式发布）**

存在未关闭的 P0/P1 发布阻塞：正式签名 RC 缺失、候选分支未合并、长视频性能与多设备矩阵/剪映走查未完成、Backend 生产部署与安全/监控门禁未通过。补充验证已在 HUAWEI NOH-AN00 上对 debug 候选分支取得真机证据（§5.1），但仍不足以放行。不得用 PASS WITH NOTES 替代阻塞项。

### 阻塞摘要（最小放行范围）

1. **基线未冻结一致（P1）**：Android `main` 为 `42789c3`，D2 PR #66、AI-03 PR #67 与 Backend PR #4 均未合并；正式 Release 代码不在 `main`。
2. **Android 正式签名缺失（P0）**：`app/build.gradle.kts` 无 release `signingConfig`，构建产物 `app-release-unsigned.apk`，`apksigner verify` 失败；无法生成可安装 Release Candidate 或执行升级验证。
3. **正式 RC 真机核心验收未完成（P0/P1）**：已在 HUAWEI NOH-AN00 上对 debug 候选分支完成部分真机验证（UX-06/D2/AI-03 Compose、生产导出链路、AI-03 端到端导出，详见 §5.1 与证据 `06-continued-device-verification.txt`）。但正式签名 RC 无法安装，长视频性能矩阵、设备矩阵其余设备（iQOO Neo 10 / OPPO PGFM10 / Pixel API36）、剪映手工走查与 RC 安装/升级仍 **NOT TESTED**。
4. **Android 发布安全配置未决（P1）**：release 主 manifest `usesCleartextTraffic=true` 且 `network_security_config` 允许明文；默认 release 构建 `AI_PRODUCTION_ENABLED=false`（AI 功能不可用）；`allowBackup=true` 未显式排除草稿/偏好。需修复或所有者书面接受并明确正式构建参数。
5. **Backend 生产部署门禁不通过（P1）**：未部署/未验证生产；OSS 专用 RAM 最小权限未完成（G4 主账号风险例外不得带入生产）；生产备份恢复未演练；监控与告警（§8）未实现/未验证；生产服务器容量/健康未核验；env 权限为 `0640` 与 0600 要求存在差异。

## 2. 冻结基线

| 仓库 | 基线与 SHA | 状态 |
|---|---|---|
| Android | `origin/main` `42789c37fdfd59353274cac2c536a47a75a6bffc`；候选分支 `feat/ai-03-highlight-workbench` `3704bfc`（含 D2 PR #66 `df7fa2f`、AI-03 `5f5b8a7`、NOH-AN00 真机测试提交）、`feature/ux-06-default-settings-unification` `7ae8e90`（UX-06，PR #68） | PR #66、#67、#68 **OPEN 未合并** |
| Backend | `origin/main` `ff078acc72341f6ca740dcbfb85ff86652972a74`；候选分支 `fix/ai-int-g4-final-acceptance` `0a88bca` | PR #4 **OPEN 未合并** |

- 工作区状态：Backend 工作区干净；Android 在补充验证期间按任务授权向 feature 分支提交并推送测试/文档提交（含 `d46f24b`、`7ae8e90`、`905cf2a`、`2491e5c`、`3704bfc`），本轮 release 报告与 `06` 证据为本阶段新增改动。
- 未执行任何 `git merge`、生产部署或正式发布。

## 3. CI 结果

| 项 | 结果 |
|---|---|
| Android `main` 最新代码 CI（`cd909e1` run `50450042404`） | success（`42789c3` 为 docs-only 提交） |
| Android PR #66（D2）run `50457941746` | **success**（5m57s） |
| Android PR #67（AI-03）run `50459912786` | **success**（4m46s） |
| Backend `main` `ff078ac` run `50450038748` | **success**（2m22s） |
| Backend PR #4 run `50456446619` | **success**（3m9s） |

## 4. Release Candidate 版本与产物

| 项 | 值 |
|---|---|
| 构建命令 | `./gradlew :app:assembleRelease` |
| 构建结果 | BUILD SUCCESSFUL in 4m32s |
| 产物 | `app/build/outputs/apk/release/app-release-unsigned.apk` |
| 大小 / SHA-256 | `44,487,270` bytes / `b51d898f3aa9e8cae970cb45534619262cad78b5590d25222a297073c92d0a4c` |
| AAB | 未构建（无签名配置，未执行 `bundleRelease`） |
| 包名 / 版本 | `com.pockt48.lrc_to_cc_video` / `versionCode=1`, `versionName=1.0` |
| minSdk / targetSdk / compileSdk | 28 / 37 / 37 |
| 权限 | INTERNET、FOREGROUND_SERVICE、FOREGROUND_SERVICE_DATA_SYNC、FOREGROUND_SERVICE_MEDIA_PROCESSING、POST_NOTIFICATIONS、WRITE_EXTERNAL_STORAGE(maxSdk=28) + 系统仅签名权限 |
| ABI | `arm64-v8a`、`armeabi-v7a`（无 x86） |
| R8 / Lint Vital | `:app:minifyReleaseWithR8`、`:app:lintVitalRelease` 通过 |
| 内置 AI 开关 | `AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED=false`、`AI_ALLOWED_HOST=""` |
| 签名状态 | **未签名（UNSIGNED）**；`apksigner verify` → `DOES NOT VERIFY / Missing META-INF/MANIFEST.MF` |
| 签名证书指纹 | 无（无正式签名配置） |

**结论：无法安装或执行真机 Release Candidate 验证，签名项 FAIL。**

## 5. Android 质量门禁（当前分支）

- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug` → **BUILD SUCCESSFUL**（3m20s）
- JVM：**789 passed / 0 failed / 0 skipped**；Lint：**0 error / 120 warning / 1 hint**
- Compose/AndroidTest：首次验收时编译成功但无设备（AVD `HVF error: HV_DENIED`）；补充验证阶段改用已连接的 HUAWEI NOH-AN00 对 debug 候选分支执行，结果见 §5.1
- 证据：[02-android-tests.txt](evidence/02-android-tests.txt)、[01-android-release-audit.txt](evidence/01-android-release-audit.txt)

### 5.1 补充真机验证（HUAWEI NOH-AN00，2026-12-19）

设备：`NOH-AN00`（序列号 `PQY5T20B19007228`），Android 12 / API 31，HarmonyOS `NOH-AN00 4.2.0.196(C00E182R6P8/P6)`，Kirin，8GB RAM。  
构建：候选分支 debug APK（`feature/ux-06-default-settings-unification` `7ae8e90`、`feat/ai-03-highlight-workbench` `3704bfc`），**不是正式签名 Release Candidate**。  
证据：[06-continued-device-verification.txt](evidence/06-continued-device-verification.txt)

真机通过项（instrumented tests）：

- UX-06：`Ux06SettingsTest` 5/5、`OutputSettingsTest` 1/1、`DefaultStyleScreenTest` 2/2
- D2：`CustomTemplateEditorScreenTest` 5/5
- AI-03 UI：`AiWorkspaceScreenTest` 23/23
- 生产导出链路：`ExportCoordinatorEngineTest` 14/14、`Ux05OffsetClipExportTest` 2/2、`ExportClipTest` 3/3、`ExportArtifactVerifierTest` 8/8、`CompositionMediaRegressionTest` 2/2、`VideoRegionExportTest` 9/9、`PureDanmuWithVideoTest` 1/1、`CustomBackgroundExportTest` 2/2、`CompositionEngineTest` 2 skipped by fixture assumptions（0 failed）
- `data.settings` 包：18/18（draft/template/frame-rate store）
- `ui.editor` 包：99/100；1 项超时（`ProjectFrameRateViewModelPersistenceTest.b03OutputSelectionPersistsResolutionAndProjectFrameRate`）单跑 8/8 通过，属整包负载下偶发
- `Ux02PreviewParityTest.captureFourParitySnapshots` 整包失败、单跑通过（负载/时序偶发）
- `AiClipExportDeviceTest` 1/1：AI-03 编辑快照 `[5000,12000)ms`、弹幕偏移 `+500ms`，经真实授权/警告令牌 → `ExportRepository`/`ExportService`/Media3 合成 → 产物校验 → MediaStore 发布，校验文件名、时长（约 7s）、原音轨、画布分辨率、URI 可读并清理
- 缺陷修复：`ImportScreenTest` 在 NOH-AN00 上因视口裁剪导致 `boundsInRoot` 比较失效（确定性失败），改为 `positionInRoot.y` 比较后 3/3 PASS（提交 `7ae8e90`）

仍 **NOT TESTED**：长视频性能矩阵（§6/§7）、其他设备（iQOO Neo 10 / OPPO PGFM10 / Pixel API36）、正式签名 RC 安装/升级、剪映手工导入走查、真实导出强杀/ENOSPC 注入、屏幕适配/深色/IME 矩阵、AI-01/02 当前版本全链路、Backend 生产部署与运维门禁。

说明：上述真机验证为 **debug 候选分支** 证据，不构成签名 Release Candidate 验收，不解除 REL-P0-01/REL-P0-03 与 REL-P1-01~04 阻塞。

## 6. 长视频性能测试矩阵

**当前 RC：全部 NOT TESTED**（无设备；iQOO Neo 10 不可用）。未伪造任何数值。

| 场景 | 目标 | 当前 RC 状态 |
|---|---|---|
| 1 分钟 720P 30FPS | 基础回归 | NOT TESTED |
| 5 分钟 720P 30FPS | 常规使用（≥3 轮中位数） | NOT TESTED |
| 12 分钟 720P 30FPS | AI 样本（≥3 轮） | NOT TESTED |
| 30 分钟 720P 30FPS | 中长视频（≥3 轮） | NOT TESTED |
| 60 分钟 720P 30FPS | 长视频压力（≥1 轮） | NOT TESTED |
| 120 分钟 720P 30FPS | 扩展压力（≥1 轮） | NOT TESTED |
| 1080P / 竖屏 / 横屏 / 旋转 / VFR / AAC / 无音轨 / HDR 策略 | 补充兼容 | NOT TESTED |

历史参考（**非当前 RC 证据**）：`docs/optimization/phase-10.5/` 记录 P0-1（Media3 多输入合成约 7–8 分钟 `glError: out of memory`）已在 `10.5.1` 通过默认启用的本地 `media3-effect` 补丁修复，历史在 NOH-AN00 上完成 8/10/30/60/97/180 分钟验证（如 30 分钟 720P 371.7s、60 分钟 771.9s、180 分钟 41.1min），iQOO Neo 10 旧版曾复现 P0-1 失败。当前 `settings.gradle.kts` 默认启用该补丁；但当前 RC（含 D2/AI-03）未在真机复测，不得以历史轮次替代。

## 7. 性能多轮结果

**NOT TESTED**（无设备）。无导出耗时、实时倍率、CPU、峰值内存、温度、电量、输出 SHA-256、音画同步与编码器信息可报告。

## 8. 设备兼容性矩阵

| 设备 | 系统 | 状态 |
|---|---|---|
| iQOO Neo 10 | 实际版本 | **NOT TESTED**（未连接） |
| HUAWEI NOH-AN00 | Android 12 / API 31 | **PASS（debug 候选分支）**：UX-06/D2/AI-03 Compose、生产导出链路、AI-03 端到端导出（见 §5.1）；正式签名 RC 安装/升级 **NOT TESTED** |
| OPPO PGFM10 | Android 16 / API 36 | **NOT TESTED**（未连接） |
| Pixel 模拟器 | API 36 | **NOT TESTED**（AVD 启动 HVF 拒绝；历史 2026-12-17 API35 结果仅覆盖旧版本 18 项 AI UI 用例） |

覆盖范围：NOH-AN00 debug 候选分支已覆盖首页/导入/模板/设置/默认画面/默认导出、AI 工作台、模板时间保护、导出/取消/通知进度/相册发布/产物校验、AI-03 端到端导出。仍 **NOT TESTED**：iQOO/OPPO/Pixel 设备矩阵、正式签名 RC 安装与升级、AI-01/02 当前版本全链路、剪映手工导入、屏幕适配（DPI/横竖屏/字体/深浅色/IME/Insets/全屏）。

## 9. 异常恢复矩阵

| 场景 | 当前 RC 状态 | 说明 |
|---|---|---|
| 导出取消 / 重复点击 / 后台切换 | PASS（NOH-AN00 debug）+ NOT TESTED（正式 RC） | `ExportCoordinatorEngineTest` 14/14（含取消无残留、通知真实进度、快照引擎）；重复点击/后台切换真机未单测 |
| App 强杀 / 进程回收 / 重启 / 休眠 | PASS（等价覆盖，NOH-AN00 debug）+ NOT TESTED（真实强杀） | `ExportCoordinatorEngineTest.restoreDeletesPendingGalleryRecordLeftByKilledProcess` 覆盖被杀后 `IS_PENDING` 清理；真实导出强杀/进程回收未测 |
| 存储不足 / 权限撤销 / 源删除或移动 / 编码器异常 / 写入失败 | NOT TESTED（真机） | 失败分类与不发布逻辑由既有测试覆盖；真实 ENOSPC 等仍为历史等价覆盖 |
| 草稿/模板/项目区间/弹幕偏移/高光编辑/原片 URI/AI 缓存/账号隔离 | PASS（JVM）+ PASS（NOH-AN00 `data.settings` 18/18）+ NOT TESTED（剪映/跨进程恢复） | 当前分支 JVM 789 项通过；真机 settings/draft/template/frame-rate 覆盖 |
| AI 异常（拒绝/429/5xx/超时/断网/坏 JSON/Schema/Worker 重启/SQLite 锁/预算/unknown/OSS 中断/签名过期） | PASS（Mock/Backend pytest 754） | 当前阶段未发起真实付费调用；生产故障演练 NOT TESTED |

## 10. AI-01/02/03 联合回归

| 项 | 状态 | 依据 |
|---|---|---|
| AI-01/02 真实闭环（登录→上传→ASR→总结→高光→展示→冷启动） | PASS（历史基线）+ NOT TESTED（当前 RC） | G4-B-R3 真机 PASS（`ff078ac` + `cd909e1`）；当前 RC 未重跑 |
| AI-03 审核/编辑/批量导出/相册/剪映 | PASS（NOH-AN00 debug，除剪映手工走查）+ NOT TESTED（剪映） | JVM 26 项；`AiWorkspaceScreenTest` 23/23；`AiClipExportDeviceTest` 1/1 真实导出→校验→相册发布；剪映手工导入未走查 |
| 高光调整不覆盖原 AI 结果 / 模板不覆盖高光时间 / 账号隔离 / 不串任务 / 不互相覆盖产物 | PASS（JVM） | `AiHighlightReviewRulesTest`、`AiClipRulesTest`、`AiClipExportCoordinatorTest`、`AiWorkspaceViewModelTest`、D2 测试 |
| AI 分析源身份一致 / 指纹不符拒绝 | PASS（JVM） | 计划工厂与 ViewModel 测试 |
| 付费安全（单次调用、ONEJOB、预算账本、unknown 冻结、无重复付费） | PASS（Mock/历史真实运行） | Backend pytest 754；G4-B-R3 真实运行 7 次调用/CNY 0.175221；本阶段 0 次真实调用 |

## 11. 媒体导出专项测试

- NOH-AN00 debug 候选分支真机 **PASS**：`ExportCoordinatorEngineTest` 14/14（Media3/Legacy 全链路、取消、通知进度、被杀后恢复清理）、`Ux05OffsetClipExportTest` 2/2、`ExportClipTest` 3/3、`ExportArtifactVerifierTest` 8/8、`CompositionMediaRegressionTest` 2/2、`VideoRegionExportTest` 9/9、`PureDanmuWithVideoTest` 1/1、`CustomBackgroundExportTest` 2/2、`CompositionEngineTest` 2 skipped（夹具假设，0 failed）、`AiClipExportDeviceTest` 1/1（非零起点、弹幕偏移、原音轨、画布分辨率、相册发布与清理）。
- 仍 **NOT TESTED（真机）**：正式签名 RC 上的导出验证、真实导出强杀/进程回收、存储不足（ENOSPC）注入、权限撤销、源文件删除、失败不发布注入、重复导出不覆盖、剪映导入导出、旋转/横屏/VFR/HDR 组合矩阵。
- JVM 覆盖：绝对毫秒→零起点 PTS、弹幕偏移单次应用、半开区间、方向画布选择、Plan 构建、队列状态与恢复（见 [AI-03-implementation-and-acceptance-report.md](../ai-int/AI-03-implementation-and-acceptance-report.md)）。
- 结论：媒体导出链路已在 NOH-AN00 上获得真机产物证据（debug 候选分支），但正式签名 RC 与长视频/异常注入/剪映仍 NOT TESTED，发布门禁中的媒体项仍未完全关闭。

## 12. Backend 正式部署状态

- 正式生产部署：**NOT PERFORMED**（未获部署授权，未连接生产服务器，未修改生产 DB/配置）。
- 生产服务器容量（2 vCPU/4GB/70GB/6Mbps、共存服务、CPU/内存/磁盘/带宽/DB 增长）：**NOT TESTED**（无访问）。
- 候选代码能力：`mobile_preflight.py` 隔离临时库 exit 0（含 `--first-deploy`）；Worker 单实例/优雅停止/重启冻结 calling、可信代理 HTTPS、账本与付费单次化由既有自动化测试覆盖（754 passed）。
- 生产 API/Worker 同版本、HTTPS 外网验证、健康检查、单实例实际运行：**NOT TESTED**。

## 13. 数据库备份恢复证据

- **隔离 SQLite 验证 PASS**：临时库（44 migrations）执行 `sqlite3 .backup` → `PRAGMA integrity_check=ok`、44 migrations、夹具用户保留；复制到新路径后 `Database.initialize()` 幂等、完整性 ok、数据保留；备份 786,432 bytes。
- 生产：备份脚本 `scripts/backup-sqlite.sh` 与每日 timer（03:30 Asia/Shanghai、文件 0600、保留 14 天）已存在于仓库；**生产实际备份/恢复演练 NOT PERFORMED / NOT VERIFIED**。
- 生产 DB 未连接/未修改（本地数据文件哈希不变）。证据：[03-backend-verification.txt](evidence/03-backend-verification.txt)。

## 14. OSS 权限配置

- 历史 G4 测试使用所有者已确认的主账号凭据**风险例外**，仅操作固定前缀 `mobile/v1/audio/`；本阶段未扩大范围。
- **正式生产所需专用 RAM 最小权限尚未完成**（建议仅 `mobile/v1/audio/*` 的 Put/Get/Delete，可选带 prefix 的 List）；代码前缀守卫有测试覆盖。
- **FAIL / NOT COMPLETED（生产部署阻断）**。测试主账号例外不得带入生产。

## 15. 供应商付费安全门禁

- PASS（Mock 与历史真实运行）：付费调用单次化、无自动重试、429/5xx/超时/unknown 不重投并冻结、ONEJOB 硬门禁、预算预留/结算/警戒/超限阻断、worker 重启冻结 calling、日志脱敏（`create_app` 入口补齐在 PR #4）。
- 本阶段新增真实付费调用：**0 次**；历史账本/ONEJOB 未触碰；本缓存 G4-B-R3 费用 CNY 0.175221 保留。
- 生产预算上限/账本初始化与生产密钥轮换：**NOT TESTED**（未部署）。

## 16. 监控和告警状态

- 仓库存在：`/healthz`、systemd journal 日志、Worker ready/lock、只读 `mobile_preflight`、每日 SQLite 备份 timer。
- **未发现**：API/任务/预算指标导出（/metrics 或等价）、告警规则与通知渠道、unknown 积压/预算警戒/连续失败/付费异常增长告警、磁盘/内存/队列监控面板。
- 结论：**FAIL（§8 最小监控与告警未满足/未验证，生产部署门禁 #10 不通过）**。

## 17. 缺陷清单（P0/P1/P2/P3）

### P0（绝对阻塞）

| ID | 描述 | 状态 |
|---|---|---|
| REL-P0-01 | Android Release Candidate 未签名（无 release signingConfig，APK 无法安装/升级验证） | OPEN |
| REL-P0-02 | 当前 RC 核心媒体导出/真机性能与设备兼容性未验证（NOH-AN00 debug 候选分支已补生产导出链路与 AI-03 端到端导出证据，见 §5.1；但正式签名 RC、长视频性能矩阵、其余设备与剪映走查仍缺证据） | OPEN（部分缓解） |
| REL-P0-03 | Release 候选未合并到 main（PR #66/#67/#4），冻结基线不一致 | OPEN |

### P1（发布阻塞）

| ID | 描述 | 状态 |
|---|---|---|
| REL-P1-01 | Backend 生产部署门禁不通过：OSS 专用 RAM 最小权限未完成 | OPEN |
| REL-P1-02 | 生产部署/HTTPS/API+Worker 同版本/单实例/健康检查/备份恢复演练未执行 | OPEN |
| REL-P1-03 | 监控与告警能力缺失（指标、阈值告警、通知渠道） | OPEN |
| REL-P1-04 | Android release manifest 允许明文流量（`usesCleartextTraffic=true` / base-config true），与 HTTPS 安全要求冲突；AI 功能在默认 release 构建关闭 | OPEN（需修复或所有者书面接受并明确正式构建参数） |
| REL-P1-05 | 当前 RC 设备/异常恢复/Compose/剪映联合回归未执行（NOH-AN00 debug 分支已通过 UX-06/D2/AI-03 Compose、生产导出链路与 AI-03 端到端导出；其余设备、正式 RC、剪映手工走查仍未完成） | OPEN（部分缓解） |

### P2（可接受已知限制，需记录）

| ID | 描述 |
|---|---|
| REL-P2-01 | R8 `packageScope` 收窄后 release 体积 +10.29%（历史 C 类待确认） |
| REL-P2-02 | 真实 ENOSPC、相册发布失败直接注入、超长会话 heap dump 未覆盖（历史等价覆盖） |
| REL-P2-03 | 跨签名覆盖升级未演练（依赖正式签名完成） |
| REL-P2-04 | 依赖 CVE 已知不可达项：guava 33.3.1-android 反序列化、FFmpeg 6.1.4 两处（记录，不阻断） |
| REL-P2-05 | 生产 env 文件权限为 `0640 root:pocket48`（验收提示要求 0600；需评审） |
| REL-P2-06 | Android `allowBackup=true` 且备份规则为占位模板，未显式排除草稿/偏好 |

### P3（后续优化）

| ID | 描述 |
|---|---|
| REL-P3-01 | AI-03 片段样式/模板选择 UI 精简为默认生产样式；可选每片段 LRC/metadata JSON 未生成 |
| REL-P3-02 | 既有非阻塞体验项（#48 真机 IME DEL、部分 P2/P3 Issue）保持跟踪 |

## 18. 已知限制

- 当前目录环境最初无真机、模拟器因 HVF 被拒；后续补充验证已连接 HUAWEI NOH-AN00（Android 12 / API 31），但仅能对 debug 候选分支执行验证（正式 Release Candidate 无签名配置，无法安装/升级验证），且仅此一台设备。
- 未获授权连接生产服务器、执行生产部署或修改生产数据；所有生产相关结论仅基于仓库配置审计与隔离验证。
- AI 联合真机回归的当前版本证据来自 NOH-AN00 debug 候选分支（§5.1）；AI-01/02 当前版本完整链路（登录→上传→ASR→总结→高光）仍依赖历史 G4-B-R3 证据（`cd909e1`/`ff078ac`），不构成当前 RC 的验证。

## 19. 状态汇总（20 项）

| # | 项目 | 状态 |
|---:|---|---|
| 1 | Android Git SHA | PASS（已冻结候选 `d224502`，但未合入 main） |
| 2 | Backend Git SHA | PASS（`ff078ac`；候选 PR #4 `0a88bca` 未合并） |
| 3 | CI 结果 | PASS（PR #66/#67、main、Backend main/PR #4 均 success） |
| 4 | Release Candidate 版本 | PASS WITH NOTES（`1.0/1` release 构建成功但未签名） |
| 5 | APK/AAB SHA-256 | PASS（APK SHA 已记录；AAB 未构建） |
| 6 | 签名证书指纹 | **FAIL**（无 release 签名配置） |
| 7 | 长视频性能矩阵 | **NOT TESTED** |
| 8 | 性能多轮结果 | **NOT TESTED** |
| 9 | 设备兼容性矩阵 | 部分 PASS（NOH-AN00 debug，见 §5.1）/ 其余设备 **NOT TESTED** |
| 10 | 异常恢复矩阵 | PASS（JVM+Mock）+ 部分 PASS（NOH-AN00 导出取消/恢复清理）；其余真机场景 **NOT TESTED** |
| 11 | AI-01/02/03 联合验收 | AI-03 PASS（NOH-AN00 debug，剪映走查除外）；AI-01/02 PASS（历史基线）/ NOT TESTED（当前 RC 全链路） |
| 12 | 媒体导出专项测试 | 部分 PASS（NOH-AN00 debug 生产导出链路 + AI-03 端到端）；正式 RC/长视频/异常注入 **NOT TESTED** |
| 13 | Backend 正式部署状态 | **FAIL / NOT PERFORMED** |
| 14 | 数据库备份恢复 | PASS WITH NOTES（隔离验证通过；生产未演练） |
| 15 | OSS 权限配置 | **FAIL**（生产 RAM 最小权限未完成） |
| 16 | 供应商付费安全门禁 | PASS（Mock/历史真实；本阶段 0 付费） |
| 17 | 监控和告警状态 | **FAIL**（最小监控/告警未实现或未验证） |
| 18 | 缺陷清单 | 已完成（P0×3、P1×5、P2×6、P3×2） |
| 19 | 已知限制 | 已记录 |
| 20 | 最终发布建议 | **NO-GO** |

## 20. 最小放行路径（供所有者审批）

1. 审核并合并 PR #66（D2）、PR #67（AI-03）、Backend PR #4，冻结正式 RC SHA。
2. 配置正式 release 签名（所有者提供/授权；本次未更换或新建签名）；构建并记录签名 APK/AAB SHA-256 与证书指纹。
3. 修复或书面接受 release 明文配置与备份策略；明确正式构建 `-PaiProductionEnabled=true` 的启用决定与服务地址策略。
4. 在 iQOO Neo 10、HUAWEI NOH-AN00、OPPO PGFM10、Pixel API36 模拟器上按矩阵完成性能（含 5/12/30 分钟各 3 轮、60/120 分钟至少 1 轮）、兼容性、异常恢复、RC 安装/升级及 AI-01/02/03 真机联合验收（含实际 MP4/相册/剪映证据）。
5. 完成生产 OSS 专用 RAM 最小权限、生产部署前备份、生产备份恢复演练、容量核验、API/Worker 同版本单实例与 HTTPS 验证，以及最小监控与告警（指标 + 阈值告警 + 通知渠道）。
6. 重新执行对应版本测试与 CI，更新本报告后再申请正式发布审批。

## 21. 本阶段执行边界声明

- 初始验收阶段仅执行只读审计、本地构建/测试、隔离临时数据库验证与文档生成；补充验证阶段（§5.1）经用户授权连接 NOH-AN00，在 feature 分支上修复测试断言并新增 AI-03 真机端到端测试，向 feature 分支提交并推送测试/文档提交。
- 未修改生产代码（除上述测试与文档）；未执行 `git merge`、未向 `main` 推送、未部署、未发布、未访问生产服务器、未新增付费调用、未修改 OSS 权限或预算、未删除任何数据。
- 所有证据见 [evidence/](evidence/)：`00-baseline.txt`、`01-android-release-audit.txt`、`02-android-tests.txt`、`03-backend-verification.txt`、`04-security-and-ops-audit.txt`、`05-not-tested-checklist.txt`、`06-continued-device-verification.txt`。
