# 幕刻 Release Acceptance · 正式发布验收报告

日期：2026-12-19（CST）  
执行角色：TRAE CN Agent  
执行模式：Lean Delivery Mode V2  
证据目录：[evidence/](evidence/)

## 1. 最终发布建议

# **NO-GO（不建议正式发布）**

存在未关闭的 P0/P1 发布阻塞：正式签名 RC 缺失、正式签名 RC 上的真机验收未完成、其余设备矩阵/剪映手工走查未完成、Backend 生产部署与安全/监控门禁未通过。Android/Backend 候选 PR 已全部合并至 `main`，NOH-AN00 debug（等价 main 代码）已完成长视频性能矩阵与补充真机测试（§5.1、§6、§7、证据 06/07/08），但仍不足以放行。不得用 PASS WITH NOTES 替代阻塞项。

### 阻塞摘要（最小放行范围）

1. ~~基线未冻结一致~~（已关闭）：Android PR #66~#73 与 Backend PR #4 均已合并至 `main`（Android `7d83166`、Backend `237a3d0`），CI success。
2. **Android 正式签名缺失（P0）**：`app/build.gradle.kts` 无 release `signingConfig`，构建产物 `app-release-unsigned.apk`，`apksigner verify` 失败；无法生成可安装 Release Candidate 或执行升级验证。
3. **正式签名 RC 真机核心验收未完成（P0/P1）**：HUAWEI NOH-AN00 debug（等价 main）已完成 UX-06/D2/AI-03 Compose、生产导出链路、AI-03 端到端导出、长视频性能矩阵（1/5/12/30/60/120 分钟 720P 30FPS）与扩展仪器化测试（§5.1、§6、§7）。但正式签名 RC 无法安装；设备矩阵其余设备（iQOO Neo 10 / OPPO PGFM10 / Pixel API36）、剪映手工导入走查、真实导出强杀/ENOSPC 注入、RC 安装/升级仍 **NOT TESTED**。
4. **Android 发布安全配置未决（P1）**：release 主 manifest `usesCleartextTraffic=true` 且 `network_security_config` 允许明文；默认 release 构建 `AI_PRODUCTION_ENABLED=false`（AI 功能不可用）；`allowBackup=true` 未显式排除草稿/偏好。需修复或所有者书面接受并明确正式构建参数。
5. **Backend 生产部署门禁不通过（P1）**：未部署/未验证生产；OSS 专用 RAM 最小权限未完成（G4 主账号风险例外不得带入生产）；生产备份恢复未演练；监控与告警（§8）未实现/未验证；生产服务器容量/健康未核验；env 权限为 `0640` 与 0600 要求存在差异。

## 2. 冻结基线

| 仓库 | 基线与 SHA | 状态 |
|---|---|---|
| Android | `origin/main` `7d83166df8fe671d5ed48fe6b0d34ccd85818e33`（PR #66/#67/#68/#69/#70/#71/#72/#73 已全部合并，含 D2、AI-03、UX-06、真机测试与 Registry 断言修复） | 已合并，CI success |
| Backend | `origin/main` `237a3d069a327795cb79a12404e5ef9874fc0dbf`（PR #4 已合并：日志脱敏、ASR 拒绝/重启、upload-only 清理测试） | 已合并，CI success |

- 工作区状态：Backend 工作区干净；Android 在补充验证期间按任务授权创建并向 origin 推送 `test/noh-an00-verification`（PR #71）、`test/ai-03-device-export`（PR #72）、`fix/stale-registry-device-tests`（PR #73），以上 PR 已由仓库所有者合并；本轮 release 报告与 `07`/`08` 证据为在 `main` 基础上新增的文档改动。
- 本执行者未执行 `git merge`、未向 `main` 直接推送、未执行生产部署或正式发布。

## 3. CI 结果

| 项 | 结果 |
|---|---|
| Android `main` 最新代码 CI（`cd909e1` run `50450042404`） | success（`42789c3` 为 docs-only 提交） |
| Android PR #66（D2）run `50457941746` | **success**（5m57s） |
| Android PR #67（AI-03）run `50459912786` | **success**（4m46s） |
| Backend `main` `ff078ac` run `50450038748` | **success**（2m22s） |
| Backend PR #4 run `50456446619` | **success**（3m9s） |
| Android `main` `7d83166`（PR #73 合并后）run `50480097880` | **success** |
| Android `main` `749ba46`（PR #72 合并后）run `50478003328` | **success** |
| Android `main` `fdbe86b`（PR #71 合并后）run `50477763388` | **success** |
| Backend `main` `237a3d0`（PR #4 合并后）run `50474473928` | **success** |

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
- JVM：**792 passed / 0 failed / 0 skipped**（最新 main 等价树）；Lint：**0 error / 121 warning / 0 hint**
- Compose/AndroidTest：首次验收时编译成功但无设备（AVD `HVF error: HV_DENIED`）；补充验证阶段改用已连接的 HUAWEI NOH-AN00 对 debug（等价 main）执行，结果见 §5.1 与证据 08
- 证据：[02-android-tests.txt](evidence/02-android-tests.txt)、[01-android-release-audit.txt](evidence/01-android-release-audit.txt)

### 5.1 补充真机验证（HUAWEI NOH-AN00，2026-12-19）

设备：`NOH-AN00`（序列号 `PQY5T20B19007228`），Android 12 / API 31，HarmonyOS `NOH-AN00 4.2.0.196(C00E182R6P8/P6)`，Kirin，8GB RAM。  
构建：debug APK（先后为候选分支 `7ae8e90`/`3704bfc`、main+PR72 树 `b419d52`、`dabe262`，后者树与合并后 main `7d83166` 一致），**不是正式签名 Release Candidate**。  
证据：[06-continued-device-verification.txt](evidence/06-continued-device-verification.txt)、[08-extended-device-verification.txt](evidence/08-extended-device-verification.txt)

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

追加真机通过项（main 等价 debug 树，详见证据 08）：

- `VideoFormatCompatibilityTest` 2/2（mp3 音轨导入但两个计划入口拒绝；AAC 夹具通过合成门禁）
- `ExportCoordinatorGateTest` 20/20、`ExportEncoderCaptureTest` 6/6、`ExportJournalTest` 6/6、`VideoEngineTest` 5/5
- `ExportEngineParityTest` 10/10（Legacy/Media3 契约与画面对比，含 1/5/30 分钟 Media3 合成）
- UI/数据补充：`MyTemplatesScreenTest` 3/3、`ExportHistoryScreenTest` 2/2、`Ux05WorksEvidenceTest` 4/4、`ImportScreenAccessibilityTest` 3/3、`OutputSpecOverlayTest` 10/10、`VideoRegionWarningTest` 4/4、`EditorWorkspaceScreenTest` 8/8、`RenderTaskScreenTest` 1/1、`ExportRangeControlsTest` 2/2、`WorkspaceColorDialogTest` 5/5、`DanmuStyleEditorTest` 1/1、`BrandResourcesTest` 2/2、`ExoVideoPlayerTest` 8/8、`VideoAssetStoreTest` 9/9、`RegistrySerializationCrossPlatformTest` 5/5
- `B05AcceptanceTest` 1 skipped（缺少 `-e b05Id` 参数，属假设跳过，非失败）
- 缺陷修复：`CapabilityHiltInjectionTest` 与 `BootstrapVerificationTest` 仍断言“正式 Registry 为空”，与已批准 V2463A 内置记录不一致；更新为内置批准快照断言（2 条记录、hash `5a07d708a4f0b38bee34c94d56eb12ccfd22479187fb6ee64827b814300abbb7`），PR #73 合并；修复后真机分别 2/2、9/9 PASS

仍 **NOT TESTED**：其他设备（iQOO Neo 10 / OPPO PGFM10 / Pixel API36）、正式签名 RC 安装/升级、剪映手工导入走查、真实导出强杀/ENOSPC 注入、屏幕适配/深色/IME 矩阵、AI-01/02 当前版本全链路、Backend 生产部署与运维门禁。

说明：上述真机验证为 **debug（main 等价代码）** 证据，不构成签名 Release Candidate 验收，不解除 REL-P0-01/REL-P0-02 与 REL-P1-01~04 阻塞。

## 6. 长视频性能测试矩阵

**NOH-AN00 debug（main 等价代码 `dabe262`/`7d83166`）：720P 30FPS 六档全部完成**（`CompositionGateTest` Media3 合成 + 弹幕叠加，1280×720 @30fps，AAC 直通；`sample105` 资源采样）。正式签名 RC 与其余设备仍 **NOT TESTED**。证据：[07-long-video-matrix.txt](evidence/07-long-video-matrix.txt)、[07-long-video-matrix.csv](evidence/07-long-video-matrix.csv)。

| 场景 | 目标 | 状态（NOH-AN00 debug） |
|---|---|---|
| 1 分钟 720P 30FPS | 基础回归 | **PASS**（1 轮：16.1s，3.73×，1,800 帧） |
| 5 分钟 720P 30FPS | 常规使用（≥3 轮中位数） | **PASS**（3 轮：71.7s / 68.3s / 74.2s，中位 71.7s，4.04–4.39×） |
| 12 分钟 720P 30FPS | AI 样本（≥3 轮） | **PASS**（3 轮：218.0s / 165.7s / 166.3s，中位 166.3s，3.30–4.35×） |
| 30 分钟 720P 30FPS | 中长视频（≥3 轮） | **PASS**（3 轮：407.0s / 407.0s / 421.2s，中位 407.0s，4.27–4.42×） |
| 60 分钟 720P 30FPS | 长视频压力（≥1 轮） | **PASS**（1 轮有效：791.3s，4.55×；首轮 `instr_failed` 为 am instrument 客户端退出，重跑成功，详见证据 07） |
| 120 分钟 720P 30FPS | 扩展压力（≥1 轮） | **PASS**（1 轮：1,597.1s，4.51×，216,000 帧） |
| 1080P / 竖屏 / 横屏 / 旋转 / VFR / AAC / 无音轨 / HDR 策略 | 补充兼容 | **部分 PASS**：`VideoFormatCompatibilityTest` 2/2（mp3 拒绝/AAC 通过）、`VideoRegionExportTest` 9/9、`ExportEngineParityTest` 10/10；1080P 长视频矩阵/真实 VFR/HDR/动画矩阵未在本轮覆盖 |

说明：长视频素材为合成压力夹具（`long_30m.mp4` 与本地生成的 `long_120m.mp4`，实心背景 + 标记 + AAC），不是真实 2 小时直播回放；分辨率仅 720P；60/120 分钟为单轮；温度保持 30–31°C、thermal=0。历史 `docs/optimization/phase-10.5/` 数据仍仅作参考，不替代本轮结果。

## 7. 性能多轮结果

以下全部为本轮 NOH-AN00 实测（`07-long-video-matrix.csv` 含每轮完整资源采样、编码器、输出 SHA-256 与阶段日志）；未伪造任何数值。

| 档位 | 轮次（耗时 ms） | 中位耗时 | 实时倍率范围 | 输出帧数 / 成片时长 | 成片字节 / 码率 | 峰值 PSS / native / graphics / FD | 编码器 | 热态 / 电量 / 温度 |
|---|---|---|---|---|---|---|---|---|
| 1m | 16,072 | 16,072 | 3.733× | 1,800 / 60,000.0ms | 4.65MB / 563.9kbps | 229,166 / 34,888 / 77,240KB / 217 | OMX.hisi.video.decoder.avc;OMX.hisi.video.encoder.avc | 0 / 34% / 30.0°C |
| 5m | 71,739 / 68,343 / 74,184 | 71,739 | 4.044–4.390× | 9,000 / 300,000.0ms | 22.99MB / 600.1kbps | 239,229 / 32,296 / 85,380KB / 220 | 同上 | 0 / 34% / 30.0°C |
| 12m | 217,960 / 165,686 / 166,319 | 166,319 | 3.303–4.346× | 21,600 / 720,000.0ms | 40.88MB / 440.4kbps | 242,238 / 32,660 / 83,464KB / 220 | 同上 | 0 / 34% / 30.0°C |
| 30m | 407,043 / 407,047 / 421,164 | 407,047 | 4.274–4.422× | 54,000 / 1,799,999.9ms | 65.93MB / 281.9kbps | 245,754 / 32,972 / 81,760KB / 218 | 同上 | 0 / 34% / 31.0°C |
| 60m | 791,316（重跑有效轮） | 791,316 | 4.549× | 108,000 / 3,599,999.9ms | 107.67MB / 229.0kbps | 290,761 / 32,408 / 85,312KB / 216 | 同上 | 0 / 35% / 31.0°C |
| 120m | 1,597,132 | 1,597,132 | 4.508× | 216,000 / 7,199,999.7ms | 191.15MB / 202.6kbps | 307,388 / 36,564 / 84,040KB / 222 | 同上 | 0 / 35% / 31.0°C |

判读：所有有效轮次 `done`，输出帧数严格等于 `round(durationMs/1000×30)`，成片时长与请求误差小于 1 帧；native/graphics 峰值不随媒体时长增长（30m→120m native 32.9→36.6MB、graphics 81.8→84.0MB），FD 峰值 215–222 有界；编码器为 Kirin 硬件 OMX。60 分钟首轮 `rc_60m720 r1` 记录为 `instr_failed`（`am instrument` 客户端 134s 退出、测试进程仍存活，随后被下一轮 instrumentation 终止，非引擎报错），原始失败行保留在 CSV，重跑 `rc_60m720b r1` 完成。

## 8. 设备兼容性矩阵

| 设备 | 系统 | 状态 |
|---|---|---|
| iQOO Neo 10 | 实际版本 | **NOT TESTED**（未连接） |
| HUAWEI NOH-AN00 | Android 12 / API 31 | **PASS（debug，main 等价代码）**：UX-06/D2/AI-03 Compose、生产导出链路、AI-03 端到端导出、扩展仪器化测试、1/5/12/30/60/120 分钟 720P 长视频矩阵（见 §5.1、§6、证据 06/07/08）；正式签名 RC 安装/升级 **NOT TESTED** |
| OPPO PGFM10 | Android 16 / API 36 | **NOT TESTED**（未连接） |
| Pixel 模拟器 | API 36 | **NOT TESTED**（AVD 启动 HVF 拒绝；历史 2026-12-17 API35 结果仅覆盖旧版本 18 项 AI UI 用例） |

覆盖范围：NOH-AN00 debug（main 等价）已覆盖首页/导入/模板/设置/默认画面/默认导出、AI 工作台、模板时间保护、导出/取消/通知进度/相册发布/产物校验、AI-03 端到端导出、格式兼容与长视频性能矩阵。仍 **NOT TESTED**：iQOO/OPPO/Pixel 设备矩阵、正式签名 RC 安装与升级、AI-01/02 当前版本全链路、剪映手工导入、屏幕适配（DPI/横竖屏/字体/深浅色/IME/Insets/全屏）、真实导出强杀/ENOSPC 注入。

## 9. 异常恢复矩阵

| 场景 | 当前 RC 状态 | 说明 |
|---|---|---|
| 导出取消 / 重复点击 / 后台切换 | PASS（NOH-AN00 debug）+ NOT TESTED（正式 RC） | `ExportCoordinatorEngineTest` 14/14、`ExportCoordinatorGateTest` 20/20、`ExportJournalTest` 6/6（含取消无残留、通知真实进度、快照引擎）；重复点击/后台切换真机未单测 |
| App 强杀 / 进程回收 / 重启 / 休眠 | PASS（等价覆盖，NOH-AN00 debug）+ NOT TESTED（真实强杀） | `ExportCoordinatorEngineTest.restoreDeletesPendingGalleryRecordLeftByKilledProcess` 覆盖被杀后 `IS_PENDING` 清理；`BootstrapVerificationTest` 9/9；真实导出强杀/进程回收未测 |
| 存储不足 / 权限撤销 / 源删除或移动 / 编码器异常 / 写入失败 | NOT TESTED（真机） | 失败分类与不发布逻辑由既有测试覆盖；真实 ENOSPC 等仍为历史等价覆盖 |
| 草稿/模板/项目区间/弹幕偏移/高光编辑/原片 URI/AI 缓存/账号隔离 | PASS（JVM）+ PASS（NOH-AN00 `data.settings` 18/18、`VideoAssetStoreTest` 9/9、`ExportEngineParityTest` 10/10）+ NOT TESTED（剪映/跨进程恢复） | 当前 main 等价树 JVM 792 项通过；真机 settings/draft/template/frame-rate 覆盖 |
| AI 异常（拒绝/429/5xx/超时/断网/坏 JSON/Schema/Worker 重启/SQLite 锁/预算/unknown/OSS 中断/签名过期） | PASS（Mock/Backend pytest 754） | 当前阶段未发起真实付费调用；生产故障演练 NOT TESTED |

## 10. AI-01/02/03 联合回归

| 项 | 状态 | 依据 |
|---|---|---|
| AI-01/02 真实闭环（登录→上传→ASR→总结→高光→展示→冷启动） | PASS（历史基线）+ NOT TESTED（当前 RC） | G4-B-R3 真机 PASS（`ff078ac` + `cd909e1`）；当前 RC 未重跑 |
| AI-03 审核/编辑/批量导出/相册/剪映 | PASS（NOH-AN00 debug，除剪映手工走查）+ NOT TESTED（剪映） | JVM 26 项；`AiWorkspaceScreenTest` 23/23；`AiClipExportDeviceTest` 在候选树与 main 等价树均 1/1 真实导出→校验→相册发布；设备未安装剪映，手工导入未走查 |
| 高光调整不覆盖原 AI 结果 / 模板不覆盖高光时间 / 账号隔离 / 不串任务 / 不互相覆盖产物 | PASS（JVM） | `AiHighlightReviewRulesTest`、`AiClipRulesTest`、`AiClipExportCoordinatorTest`、`AiWorkspaceViewModelTest`、D2 测试 |
| AI 分析源身份一致 / 指纹不符拒绝 | PASS（JVM） | 计划工厂与 ViewModel 测试 |
| 付费安全（单次调用、ONEJOB、预算账本、unknown 冻结、无重复付费） | PASS（Mock/历史真实运行） | Backend pytest 754；G4-B-R3 真实运行 7 次调用/CNY 0.175221；本阶段 0 次真实调用 |

## 11. 媒体导出专项测试

- NOH-AN00 debug（main 等价）真机 **PASS**：`ExportCoordinatorEngineTest` 14/14、`ExportCoordinatorGateTest` 20/20、`ExportEncoderCaptureTest` 6/6、`ExportJournalTest` 6/6、`VideoEngineTest` 5/5、`ExportEngineParityTest` 10/10（Legacy/Media3 对比，含 1/5/30 分钟）、`VideoFormatCompatibilityTest` 2/2、`Ux05OffsetClipExportTest` 2/2、`ExportClipTest` 3/3、`ExportArtifactVerifierTest` 8/8、`CompositionMediaRegressionTest` 2/2、`VideoRegionExportTest` 9/9、`PureDanmuWithVideoTest` 1/1、`CustomBackgroundExportTest` 2/2、`CompositionEngineTest` 2 skipped（夹具假设，0 failed）、`AiClipExportDeviceTest` 1/1；另有 1/5/12/30/60/120 分钟 720P 长视频矩阵（§6/§7）。
- 仍 **NOT TESTED（真机）**：正式签名 RC 上的导出验证、真实导出强杀/进程回收、存储不足（ENOSPC）注入、权限撤销、源文件删除、失败不发布注入、重复导出不覆盖、剪映导入导出、1080P/横屏/VFR/HDR/动画组合矩阵。
- JVM 覆盖：绝对毫秒→零起点 PTS、弹幕偏移单次应用、半开区间、方向画布选择、Plan 构建、队列状态与恢复（见 [AI-03-implementation-and-acceptance-report.md](../ai-int/AI-03-implementation-and-acceptance-report.md)）；当前 main 等价树 JVM 792/792 通过。
- 结论：媒体导出链路与长视频矩阵已在 NOH-AN00 debug（main 等价代码）获得真机产物证据，但正式签名 RC、其余设备、异常注入与剪映仍 NOT TESTED，发布门禁中的媒体项仍未完全关闭。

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
| REL-P0-02 | 当前 RC 核心媒体导出/真机性能与设备兼容性未验证（NOH-AN00 debug main 等价代码已补生产导出链路、AI-03 端到端导出、1/5/12/30/60/120 分钟 720P 长视频矩阵与扩展仪器化测试，见 §5.1/§6/§7；但正式签名 RC、其余设备、真实强杀/ENOSPC 与剪映手工走查仍缺证据） | OPEN（部分缓解） |
| REL-P0-03 | Release 候选未合并到 main（PR #66/#67/#4） | **CLOSED**（Android `7d83166`、Backend `237a3d0` 已合并，CI success） |

### P1（发布阻塞）

| ID | 描述 | 状态 |
|---|---|---|
| REL-P1-01 | Backend 生产部署门禁不通过：OSS 专用 RAM 最小权限未完成 | OPEN |
| REL-P1-02 | 生产部署/HTTPS/API+Worker 同版本/单实例/健康检查/备份恢复演练未执行 | OPEN |
| REL-P1-03 | 监控与告警能力缺失（指标、阈值告警、通知渠道） | OPEN |
| REL-P1-04 | Android release manifest 允许明文流量（`usesCleartextTraffic=true` / base-config true），与 HTTPS 安全要求冲突；AI 功能在默认 release 构建关闭 | OPEN（需修复或所有者书面接受并明确正式构建参数） |
| REL-P1-05 | 当前 RC 设备/异常恢复/Compose/剪映联合回归未执行（NOH-AN00 debug main 等价代码已通过 UX-06/D2/AI-03 Compose、生产导出链路、AI-03 端到端导出与长视频矩阵；其余设备、正式签名 RC、真实强杀/ENOSPC、剪映手工走查仍未完成） | OPEN（部分缓解） |
| REL-P1-06 | 旧真机测试写死“空 Registry”假设（`CapabilityHiltInjectionTest`、`BootstrapVerificationTest`），与已批准 V2463A 内置记录冲突 | **CLOSED**（PR #73 更新为内置快照断言，真机 2/2、9/9 PASS） |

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

- 当前目录环境最初无真机、模拟器因 HVF 被拒；后续补充验证仅连接一台 HUAWEI NOH-AN00（Android 12 / API 31），验证对象均为 debug（main 等价代码），正式 Release Candidate 无签名配置无法安装/升级验证。
- 长视频矩阵使用合成压力夹具（实心背景 + 标记 + AAC），仅覆盖 NOH-AN00 720P 30FPS；不是真实长直播回放，也不覆盖 1080P/竖屏输出/横屏/VFR/HDR 组合。60 分钟首轮为 harness 客户端中断，重跑有效轮为单轮。
- 设备未安装剪映，AI-03 单入口手工点击导出→相册播放→剪映导入走查未执行。
- 未获授权连接生产服务器、执行生产部署或修改生产数据；所有生产相关结论仅基于仓库配置审计与隔离验证。
- AI 联合真机回归的当前版本证据来自 NOH-AN00 debug（main 等价代码，§5.1）；AI-01/02 当前版本完整链路（登录→上传→ASR→总结→高光）仍依赖历史 G4-B-R3 证据（`cd909e1`/`ff078ac`），不构成当前 RC 的验证。

## 19. 状态汇总（20 项）

| # | 项目 | 状态 |
|---:|---|---|
| 1 | Android Git SHA | PASS（已合并 main `7d83166`，CI success） |
| 2 | Backend Git SHA | PASS（已合并 main `237a3d0`，CI success） |
| 3 | CI 结果 | PASS（Android main/PR #66~#73、Backend main/PR #4 均 success） |
| 4 | Release Candidate 版本 | PASS WITH NOTES（`1.0/1` release 构建成功但未签名） |
| 5 | APK/AAB SHA-256 | PASS（APK SHA 已记录；AAB 未构建） |
| 6 | 签名证书指纹 | **FAIL**（无 release 签名配置） |
| 7 | 长视频性能矩阵 | PASS WITH NOTES（NOH-AN00 debug 720P 1/5/12/30/60/120 分钟完成，§6；正式 RC/其余设备 NOT TESTED） |
| 8 | 性能多轮结果 | PASS WITH NOTES（5/12/30 分钟 3 轮中位 71.7/166.3/407.0s；60/120 单轮 791.3/1597.1s，§7） |
| 9 | 设备兼容性矩阵 | 部分 PASS（NOH-AN00 debug，含长视频矩阵）/ 其余设备 **NOT TESTED** |
| 10 | 异常恢复矩阵 | PASS（JVM+Mock）+ 部分 PASS（NOH-AN00 导出取消/恢复清理/Registry）；真实强杀/ENOSPC **NOT TESTED** |
| 11 | AI-01/02/03 联合验收 | AI-03 PASS（NOH-AN00 debug 含端到端导出，剪映走查除外）；AI-01/02 PASS（历史基线）/ NOT TESTED（当前 RC 全链路） |
| 12 | 媒体导出专项测试 | PASS WITH NOTES（NOH-AN00 debug 生产导出链路+AI-03 E2E+长视频矩阵）；正式 RC/异常注入/剪映 **NOT TESTED** |
| 13 | Backend 正式部署状态 | **FAIL / NOT PERFORMED** |
| 14 | 数据库备份恢复 | PASS WITH NOTES（隔离验证通过；生产未演练） |
| 15 | OSS 权限配置 | **FAIL**（生产 RAM 最小权限未完成） |
| 16 | 供应商付费安全门禁 | PASS（Mock/历史真实；本阶段 0 付费） |
| 17 | 监控和告警状态 | **FAIL**（最小监控/告警未实现或未验证） |
| 18 | 缺陷清单 | 已完成（P0×2 OPEN + 1 CLOSED、P1×5 OPEN + 1 CLOSED、P2×6、P3×2） |
| 19 | 已知限制 | 已记录 |
| 20 | 最终发布建议 | **NO-GO** |

## 20. 最小放行路径（供所有者审批）

1. ~~审核并合并候选 PR~~（已完成：Android PR #66~#73、Backend PR #4 均已合入 `main`）；基于 Android `7d83166` + Backend `237a3d0` 冻结正式 RC SHA。
2. 配置正式 release 签名（所有者提供/授权；本次未更换或新建签名）；构建并记录签名 APK/AAB SHA-256 与证书指纹。
3. 修复或书面接受 release 明文配置与备份策略；明确正式构建 `-PaiProductionEnabled=true` 的启用决定与服务地址策略。
4. 在正式签名 RC 上完成安装/升级验证；在 iQOO Neo 10、OPPO PGFM10、Pixel API36 模拟器及 NOH-AN00 上完成剩余设备矩阵、AI-01/02/03 真机联合验收（含实际 MP4/相册/剪映手工导入）、真实导出强杀/ENOSPC 注入与屏幕适配矩阵；NOH-AN00 已完成 1/5/12/30/60/120 分钟 720P debug 长视频矩阵，可在正式 RC 复跑确认。
5. 完成生产 OSS 专用 RAM 最小权限、生产部署前备份、生产备份恢复演练、容量核验、API/Worker 同版本单实例与 HTTPS 验证，以及最小监控与告警（指标 + 阈值告警 + 通知渠道）。
6. 重新执行对应版本测试与 CI，更新本报告后再申请正式发布审批。

## 21. 本阶段执行边界声明

- 初始验收阶段仅执行只读审计、本地构建/测试、隔离临时数据库验证与文档生成；补充验证阶段（§5.1）经用户授权连接 NOH-AN00，在 feature 分支上修复测试断言、新增 AI-03 真机端到端测试、执行扩展仪器化测试与长视频性能矩阵，并通过 PR #71/#72/#73 提交（均已由所有者合并到 main）。
- 未修改生产代码（除测试与文档）；未执行 `git merge`、未向 `main` 直接推送、未部署、未发布、未访问生产服务器、未新增付费调用（AI 相关测试均使用本地/假数据与 0 次真实付费调用）、未修改 OSS 权限或预算、未删除任何数据。
- 所有证据见 [evidence/](evidence/)：`00-baseline.txt`、`01-android-release-audit.txt`、`02-android-tests.txt`、`03-backend-verification.txt`、`04-security-and-ops-audit.txt`、`05-not-tested-checklist.txt`、`06-continued-device-verification.txt`、`07-long-video-matrix.txt`、`07-long-video-matrix.csv`、`08-extended-device-verification.txt`。
