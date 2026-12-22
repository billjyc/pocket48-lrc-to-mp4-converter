# RELEASE-06 测试与验证结果汇总

- 日期：2026-12-22；分支 `fix/release-06-signed-rc`（基线 `dc5b881`）
- 声明：本轮无正式签名资料，正式签名构建 **BLOCKED（#116）**。凡标注“临时测试签名”的构建/运行结果仅用于验证机制，使用已删除的 `/tmp/release06-test/r06-test.keystore`（证书 `CN=R06 Temporary Test Signing, O=Not For Release, C=CN`），**不是正式 Release Candidate**。

## 1. Android 质量门禁（代码与资源）

| 命令 | 结果 | 统计 | 证据 |
| --- | --- | --- | --- |
| `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug :app:lintRelease --console=plain` | **BUILD SUCCESSFUL in 15m 7s**（111 actionable tasks: 103 executed, 8 up-to-date） | JVM 单元测试：147 个测试类 / 1139 用例 / 0 失败 / 0 错误 / 0 跳过；Lint Debug：0 errors, 156 warnings, 1 hint；Lint Release：0 errors, 150 warnings, 1 hint；Debug APK 112,035,804 B；AndroidTest APK 11,978,662 B | `evidence/test-logs/android-gate.log`、`evidence/test-logs/summary.txt` |

说明：

- 本轮仅修改 `README.md` 与 `.github/workflows/android-release.yml`，未改动生产 Kotlin 代码、资源或 `app/build.gradle.kts`。
- Lint 无 error；warning/hint 为本分支基线已有项，未在本轮扩大范围处理。
- YAML 语法校验：Ruby `Psych` 解析 `android-release.yml` 通过（`WORKFLOW_YAML_OK`）。

## 2. 签名配置门禁负向测试

| 注入 | 预期 | 实际 | 证据 |
| --- | --- | --- | --- |
| 无签名资料 | 配置阶段失败 | **BUILD FAILED**：`正式 Release 签名资料缺失，已阻止打包` | `evidence/signing/gate-missing.log` |
| 仅 `MUKE_RELEASE_STORE_FILE` | 配置阶段失败 | **BUILD FAILED**：`正式 Release 签名配置不完整` | `evidence/signing/gate-partial.log` |
| keystore 文件不存在 | 配置阶段失败 | **BUILD FAILED**：`正式 Release keystore 文件不存在或不可读` | `evidence/signing/gate-missing-file.log` |
| 错误 key alias | 配置阶段失败 | **BUILD FAILED**：`No key with alias 'wrongalias' found` | `evidence/signing/gate-wrong-alias.log` |
| 错误 store password | 配置阶段失败且不泄露口令 | **BUILD FAILED**：`keystore password was incorrect`（日志无口令） | `evidence/signing/gate-wrong-password.log` |
| `-PmukeVersionCode=0`（临时签名齐全） | 版本校验失败 | **BUILD FAILED**：`mukeVersionCode 必须为正整数：0` | `evidence/signing/gate-invalid-versioncode.log` |
| `-PmukeVersionName='bad name'`（临时签名齐全） | 版本校验失败 | **BUILD FAILED**：`mukeVersionName 格式无效` | `evidence/signing/gate-invalid-versionname.log` |
| 无签名 + 非法版本 | 失败（签名门禁先行） | **BUILD FAILED**：`正式 Release 签名资料缺失，已阻止打包` | `evidence/signing/gate-invalid-version.log` |

结论：8 次注入均未产生未签名或 Debug 签名回退产物。

## 3. 临时测试签名 Release 构建与产物验证（非正式）

| 项 | 结果 |
| --- | --- |
| `assembleRelease` + `bundleRelease`（v1, code 1 / 1.0） | **BUILD SUCCESSFUL in 3m 52s**；APK 46,471,874 B；AAB 24,412,831 B；日志 `evidence/build/release-build-final.log` |
| v2（code 2 / 1.0.1，升级机制用） | **BUILD SUCCESSFUL in 4m 2s**；日志 `evidence/build/release-build-v2.log` |
| `apksigner verify --verbose --print-certs` | v2 签名有效（`v1=false, v2=true, v3=false`）；证书 SHA-256 `4508c7638b1a9f5ec2a2732784f7e19805dab4698615ce452e89ecb62066061d`（临时） | `evidence/verification/apksigner.txt` |
| `zipalign -c -P 16 -v 4` | exit 0，通过 | `evidence/verification/zipalign.txt` |
| `aapt2 dump badging` | package `com.pockt48.lrc_to_cc_video`，versionCode 1 / 1.0，native-code `arm64-v8a` `armeabi-v7a`，无 `application-debuggable` | `evidence/verification/badging.txt` |
| `jarsigner -verify -verbose -certs` AAB | exit 0（`jar verified`，同一临时测试证书） | `artifact-verification.md` |
| SHA-256 | APK `48275958f26114c8da33f0cc97ecaa618f0e7b2782446ae34f98c7097d6ba4f9`；AAB `5acf45663c2acefebc3d8ebfd88ad245b37d088e98f7b1854211a4a16f474093` | `evidence/verification/sha256.txt` |
| R8 mapping | `mapping.txt` 43,982,103 B / 347,052 行；`seeds.txt`、`usage.txt`、`configuration.txt`、`resources.txt`、`mapping.prt` 齐全（仅本地归档，不入库） | 本地 `/tmp/release06/artifacts/mapping/` |
| 合并 Manifest / BuildConfig | 无 `debuggable`；`allowBackup=false`；`usesCleartextTraffic=false`；`AI_USE_FAKE=false`；`AI_PRODUCTION_ENABLED=false`；`AI_ALLOWED_HOST=""` | `evidence/verification/manifest-buildconfig-summary.txt`（NOTE：中间产物由 v2 构建覆盖，v1 结论以归档产物验证为准） |
| bundletool AAB 校验 / 设备 APK 生成 | **NOT TESTED**（离线环境无 standalone bundletool） | — |

## 4. 原生库与 16KB 对齐

| 检查 | 结果 | 证据 |
| --- | --- | --- |
| APK/AAB `.so` 数量与 ABI | 22 个（arm64-v8a 11 + armeabi-v7a 11：FFmpegKit `libavcodec/libavdevice/libavfilter/libavformat/libavutil/libswresample/libswscale/libffmpegkit/libffmpegkit_abidetect`、`androidx.graphics.path`、`datastore_shared_counter`） | `evidence/verification/native-16kb.txt` |
| APK ZIP 内 `.so` 存储与对齐 | 全部 STORED，数据偏移 % 16384 == 0 | 同上 |
| ELF LOAD 段 `p_align` | 22/22 全部 `p_align=16384`（ELF32/ELF64），issues=0 | 同上 |
| 16KB 页面设备实际运行 | **NOT TESTED**（仅 API31 4KB 页模拟器） | — |

## 5. 临时测试签名 Release 安装、升级与运行时（API31 模拟器）

| 项 | 结果 | 证据 |
| --- | --- | --- |
| 干净全新安装 v1 | `Success`（模拟器原无正式 release 包） | `evidence/emulator/install-upgrade-summary.txt` |
| v1 冷启动 | COLD 1293ms；flags 仅 HAS_CODE/ALLOW_CLEAR_USER_DATA（无 DEBUGGABLE） | 同上 |
| v1→v2 覆盖安装 | `Success`；`firstInstallTime` 保持 2026-12-22 19:46:51，`lastUpdateTime` 更新为 19:54:02；最近项目/作品/任务/偏好保留 | 同上 |
| v2 冷启动 | COLD 1539ms | 同上 |
| 默认降级（v2 上安装 v1，无 `-d`） | `INSTALL_FAILED_VERSION_DOWNGRADE` 拒绝；`adb install -d` 仅 adb 特权路径可强制 | 同上 |
| R8/运行时日志 | 无 `ClassNotFoundException` / `NoSuchMethodError` / `UnsatisfiedLinkError` / `IllegalAccessError` / R8 fatal | `r8-runtime-verification.md` |
| OPPO PGFM10 | 设备已有 DEBUGGABLE 旧包（firstInstallTime 2026-12-11），按约束未覆盖/未卸载/未清数据 | `evidence/emulator/install-upgrade-summary.txt` |

## 6. Release 冒烟与媒体（临时测试签名 Release）

| 项 | 结果 | 证据 |
| --- | --- | --- |
| UI 冒烟 | 首页、创建 Sheet、本地视频导入（Photo Picker，`r06_source.mp4` 6s 720p30 H.264+AAC）、编辑器样式切换（“蜜桃暖橙”）、剪辑面板五分区、作品页、任务中心、返回首页、force-stop 后冷启恢复最近项目/作品/任务、深色模式、AI 入口“正式 AI 服务尚未启用…已停用” | `evidence/emulator/01..06-*.png` |
| 实际导出 | 完整合成 + 保留原声成功，相册 `Movies/直播弹幕/幕刻_20261222_194831_964_5b33206e.mp4` | `evidence/media/release-6s-1080p30-composition.verify.txt` |
| 媒体探测与解码 | 7,115,641 B；H.264 Constrained Baseline 1920×1080 yuv420p 30fps 180 帧 6.000s；AAC LC 48k stereo 282 包 5.9947s；video PTS 0.000–5.967（backwards=0, duplicates=0）；audio -0.021–5.973（backwards=0）；`ffmpeg -xerror` 全量解码 OK；MediaStore duration=6016 size=7115641 relative_path=`Movies/直播弹幕/`；SHA-256 `e95779b3cc668dee728e1078f42eded97f98b0525aa0c0a1822ec7d0071ac905` | 同上 |
| 未执行的 Release 媒体矩阵 | 30s 720p 纯弹幕、3m 1080p 原声、1080p60、多片段、下载素材与 AI 片段、取消/锁屏/中断恢复、大字体 | 见 `media-acceptance.md`、`remaining-issues.md` |

## 7. Git 与工作流检查

| 项 | 结果 |
| --- | --- |
| `git status` | 仅修改 `README.md`、`.github/workflows/android-release.yml`，新增 `docs/management/release-06/`；无临时 keystore、无 APK/AAB/大 MP4 |
| `git diff --check` / `--cached --check` | 无空白错误（提交前执行） |
| 证据脱敏检查 | 全文检索无 keystore 内容、无口令、无 Base64 密钥、无 Secret 值；仅记录临时证书公开指纹与脱敏构建日志 |
| 远端 GitHub Environment/Secrets | Environments API 返回 `[]`（`release-signing` 未配置）；仓库 Secrets 名称列表为空/不可见 → 工作流真实运行 **NOT TESTED** |

## 8. 未验证事项汇总

- 正式签名构建、正式签名 APK/AAB、正式签名安装/升级、正式签名下 R8/冒烟/媒体矩阵（均因 #116 阻塞）。
- 16KB 页面设备运行；AAB 经 bundletool 校验及设备安装。
- Release 构建完整媒体矩阵与未逐项执行的冒烟项。
- GitHub Release 工作流真实运行（`release-signing` Environment 与 Secrets 未配置）。
- 多品牌真机与历史正式版本覆盖升级（无历史正式 APK）。
