# RELEASE-06 专项 A/B：Release 配置审查与构建验证

- 日期：2026-12-22；分支 `fix/release-06-signed-rc`（基线 `dc5b881`）
- 重要声明：本轮无正式签名资料，正式 `assembleRelease`/`bundleRelease` 在配置阶段被门禁阻止（#116 BLOCKED）。下列构建与产物均使用 `/tmp/release06-test/` 下**明确标注的临时测试密钥**（`CN=R06 Temporary Test Signing, O=Not For Release`），仅验证构建/签名/R8/安装升级机制，**不是正式 Release Candidate，不得发布**。

## 1. Release 配置审查（源文件 + 最终合并 Manifest）

| 检查项 | 实际值 | 结论 |
| --- | --- | --- |
| applicationId / namespace | `com.pockt48.lrc_to_cc_video` | 未修改 |
| minSdk / targetSdk / compileSdk | 28 / 37 / 37 | 符合 README（Android 9+） |
| versionCode / versionName | 默认 1 / 1.0；`-PmukeVersionCode` / `-PmukeVersionName` 覆盖并校验 | 非法值失败（见 §3） |
| signingConfigs | 仅当本地 `keystore.properties` 或 4 个 `MUKE_RELEASE_*` 完整且 keystore 可读时创建 release signingConfig | 无 Debug 回退；缺失明确失败 |
| buildTypes | debug（`.debug`、Fake AI）、release（固定 `AI_USE_FAKE=false`、R8 优化）、aiInt（`.aiint`、内部联调门禁） | Release 不含内部变体配置 |
| optimization / R8 | AGP 9 `optimization { enable = true; packageScope = setOf("androidx.**") }`；无仓库自定义 `.pro` 规则文件（使用 AGP/R8 默认规则 + 依赖自带 consumer 规则） | R8 生效（mapping 见下） |
| ABI 策略 | release `ndk.abiFilters += ["arm64-v8a","armeabi-v7a"]`；Debug 含 x86/x86_64 仅供模拟器调试 | Release 仅手机 ABI（实测 badging native-code 两项） |
| JNI 打包 | FFmpegKit 16KB 变体（`ffmpeg-kit-lts-min-16kb`）；native libs 默认 `extractNativeLibs` 未显式设置（AGP 按 targetSdk 默认对齐打包，实测 stored+16KB 对齐） | 见 native-16kb 报告 |
| 网络配置 | Manifest `usesCleartextTraffic="false"`、`networkSecurityConfig=@xml/network_security_config`；main 配置 `cleartextTrafficPermitted="false"`（Debug 源集单独放行本地测试夹具，aiInt 单独信任联调证书） | Release 无明文放行 |
| BuildConfig 实测（release） | `DEBUG=false`；`AI_USE_FAKE=false`；`AI_PRODUCTION_ENABLED=false`；`AI_ALLOWED_HOST=""`；`APPLICATION_ID=com.pockt48.lrc_to_cc_video`；`VERSION_CODE=1`；`VERSION_NAME=1.0` | 正式 AI 默认关闭；无测试主机白名单 |
| 正式 API 地址 / Secret | Release 不含供应商密钥；AI 服务地址由登录会话/用户配置且要求 HTTPS；AI 默认关闭；无 localhost/测试服务器地址进入 Release Manifest/BuildConfig | 符合 |
| 日志/调试开关 | 未发现 Release 额外日志开关；无 `debuggable`；无测试 Activity/Service/Provider | 见合并 Manifest |
| 依赖注入/运行时库 | Hilt 2.59.2、KSP、Media3 1.11.1、FFmpegKit、DataStore、OkHttp | R8 运行验证见 r8 报告 |

最终合并 Manifest（`app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml`）核对：

- `android:debuggable` 不存在；`android:allowBackup="false"`；`android:usesCleartextTraffic="false"`；`networkSecurityConfig="@xml/network_security_config"`。
- 组件：仅 `MainActivity`（`exported=true`，MAIN/LAUNCHER）、`ExportService`（`exported=false`，`foregroundServiceType="dataSync|mediaProcessing"`）、`ReplayDownloadService`（`exported=false`，`dataSync`）；其余 `androidx.startup.InitializationProvider`、`ProfileInstallReceiver`、emoji2/lifecycle 初始化项为库必需；无测试/Debug Service/Activity/Provider（`grep -E "debuggable|androidx.test|Debug|debug"` 无匹配）。
- 权限：`INTERNET`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`FOREGROUND_SERVICE_MEDIA_PROCESSING`、`POST_NOTIFICATIONS`、`WAKE_LOCK`、`WRITE_EXTERNAL_STORAGE(maxSdkVersion=28)`，以及合并后 `ACCESS_NETWORK_STATE`、库引入的 `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`；无新增危险权限。

## 2. 临时测试签名构建结果

| 项 | 值 |
| --- | --- |
| 命令 | `MUKE_RELEASE_STORE_FILE=/tmp/release06-test/r06-test.keystore MUKE_RELEASE_STORE_PASSWORD=... MUKE_RELEASE_KEY_ALIAS=r06test MUKE_RELEASE_KEY_PASSWORD=... ./gradlew :app:assembleRelease :app:bundleRelease -PmukeVersionCode=1 -PmukeVersionName=1.0 --console=plain` |
| 结果 | **BUILD SUCCESSFUL in 3m 52s**（60 tasks）；最终一次重建 `BUILD SUCCESSFUL in 1s`（58 up-to-date） |
| APK | `app/build/outputs/apk/release/app-release.apk`，46,471,874 bytes，v2 签名 |
| AAB | `app/build/outputs/bundle/release/app-release.aab`，24,412,831 bytes，JAR 签名 |
| mapping/符号 | `app/build/outputs/mapping/release/`：`mapping.txt`（43,982,103 B / 347,052 行）、`seeds.txt`、`usage.txt`、`configuration.txt`、`resources.txt`、`mapping.prt`（归档到 `/tmp/release06/artifacts/`，不入库） |
| 临时密钥指纹 | `CN=R06 Temporary Test Signing, O=Not For Release, C=CN`；cert SHA-256 `4508c7638b1a9f5ec2a2732784f7e19805dab4698615ce452e89ecb62066061d`；SHA-1 `ca4aa2ef633d938a572c10420c5efda8bd0757fa`；**非正式** |
| 升级机制测试构建 v2 | 同临时密钥、`-PmukeVersionCode=2 -PmukeVersionName=1.0.1`，`BUILD SUCCESSFUL in 4m 2s`，归档 `/tmp/release06/artifacts-v2/app-release-v2.apk`（仅升级机制用，非发布候选） |

日志：`evidence/build/release-build-final.log`、`release-build-v2.log`（不含密钥/口令）。

## 3. 签名与版本门禁负向测试（错误注入）

| 场景 | 注入方式（隔离临时配置） | 实际结果 | 日志 |
| --- | --- | --- | --- |
| A 完全缺失签名 | 清空 `MUKE_RELEASE_*` | **BUILD FAILED**：`正式 Release 签名资料缺失，已阻止打包…`（3s） | `evidence/signing/gate-missing.log` |
| B 配置不完整 | 仅 `MUKE_RELEASE_STORE_FILE=/tmp/x.keystore` | **BUILD FAILED**：`正式 Release 签名配置不完整…不得只配置其中一部分` | `evidence/signing/gate-partial.log` |
| C keystore 不存在 | 4 个变量齐全但 `storeFile=/tmp/r06-does-not-exist.keystore` | **BUILD FAILED**：`正式 Release keystore 文件不存在或不可读…` | `evidence/signing/gate-missing-file.log` |
| D alias 不存在 | 临时 keystore + `MUKE_RELEASE_KEY_ALIAS=wrongalias` | **BUILD FAILED**：`No key with alias 'wrongalias' found`（4s） | `evidence/signing/gate-wrong-alias.log` |
| E 口令错误 | 临时 keystore + 错误 store password | **BUILD FAILED**：`keystore password was incorrect`（日志未泄露口令） | `evidence/signing/gate-wrong-password.log` |
| F1 非法 versionCode | 临时签名齐全 + `-PmukeVersionCode=0` | **BUILD FAILED**：`mukeVersionCode 必须为正整数：0` | `evidence/signing/gate-invalid-versioncode.log` |
| F2 非法 versionName | 临时签名齐全 + `-PmukeVersionName='bad name'` | **BUILD FAILED**：`mukeVersionName 格式无效…` | `evidence/signing/gate-invalid-versionname.log` |

说明：未配置签名时版本参数校验位于签名门禁之后，因此无签名时先报签名缺失（`gate-invalid-version.log` 记录该行为，属预期门禁顺序，非缺陷）。所有失败均未产出可安装包，无 Debug 签名回退。

## 4. 构建工具与依赖版本

- Gradle Wrapper 9.6.0；AGP 9.4.0；Kotlin 2.3.20；KSP 2.3.15；Hilt 2.59.2；Compose BOM 2026.02.01；Media3 1.11.1；FFmpegKit `io.github.jamaismagic.ffmpeg:ffmpeg-kit-lts-min-16kb:6.1.4`；OkHttp 4.12.0；DataStore 1.1.7；build-tools 37.0.0；实际 JDK 21.0.2（CI 工作流 JDK 25）。
- 正式签名到位后必须在确定发布提交上以正式 keystore 重新执行 `assembleRelease`/`bundleRelease` 并重新验证指纹/哈希，不能沿用本轮临时测试签名产物。
