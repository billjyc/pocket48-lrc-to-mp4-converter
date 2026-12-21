# Release 构建与产物验证

> **重要声明**：当前仓库缺少正式发布 keystore/密码（#116）。以下 `assembleRelease` / `bundleRelease` 产物均使用 `/tmp` 下**明确标注的临时测试自签名密钥**生成，仅用于验证构建流程、R8/签名/安装/Release 运行链路，**不是正式 Release Candidate，不得对外发布**。正式正式签名验证状态为 **BLOCKED**。

## 1. 签名门禁验证（不依赖真实密钥）

| 场景 | 命令 | 结果 |
|---|---|---|
| 未提供任何签名资料打包 Release | `./gradlew :app:assembleRelease` | **FAIL（预期）**：配置阶段明确报“正式 Release 签名资料缺失，已阻止打包…”；未生成未签名/ Debug 签名回退产物 |
| 只提供部分环境变量 | `MUKE_RELEASE_STORE_FILE=/tmp/release02-temp.keystore ./gradlew :app:assembleRelease` | **FAIL（预期）**：提示“正式 Release 签名配置不完整：请同时提供 storeFile/storePassword/keyAlias/keyPassword…” |
| keystore 文件不存在 | 四项环境变量齐全但路径不存在 | **FAIL（预期）**：提示“正式 Release keystore 文件不存在或不可读” |
| Debug / 测试不依赖正式签名 | `:app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug` | **PASS**：无需正式签名，构建/测试/Lint 全部成功 |
| `lintRelease` 不依赖正式签名 | `./gradlew :app:lintRelease` | **PASS**：0 errors / 142 warnings / 1 hint |
| `testReleaseUnitTest` | `./gradlew :app:testReleaseUnitTest` | 当前工程 Gradle 任务列表中不存在（AGP 配置仅生成 `testDebugUnitTest`），非失败门禁；已记录并在 `test-results.md` 说明 |

## 2. 临时测试签名构建结果（隔离验证）

本轮使用两个仅在 `/tmp` 下生成、未入库未提交的临时测试自签名密钥（均非正式发布身份）：

1. 早期临时密钥 `/tmp/release02-temp.keystore`：`CN=Muke Release02 Temporary Test Only, OU=QA, O=Test Only`，证书 SHA-256 `d439c577dca5c78bb05d77db5fcee05f5a06aa9beb03f0c1542897d2f51ffb3d`，用于 v1/v2 构建、Release 运行冒烟与 v1→v2 覆盖升级验证。
2. 最终代码（含 #129 心跳 gap 与 Finalizing 校验进展上报修复）临时密钥 `/tmp/release02-temp-final.keystore`：`CN=Muke Release02 Temporary Test Only Final, OU=QA, O=Test Only`，证书 SHA-256 `09bf50dc00d740c353723054495e6c20f77c88bd3401646451ba3a61189becf2`，用于最终源码的 Release APK/AAB 构建与 SDK 工具验证。

最终代码构建命令（密码通过环境变量注入，不落库、不打印）：

```sh
MUKE_RELEASE_STORE_FILE=/tmp/release02-temp-final.keystore \
MUKE_RELEASE_STORE_PASSWORD=*** MUKE_RELEASE_KEY_ALIAS=release02-temp MUKE_RELEASE_KEY_PASSWORD=*** \
./gradlew :app:assembleRelease :app:bundleRelease \
  -PmukeVersionCode=4 -PmukeVersionName=1.0.3-release02-test
```

结果：**BUILD SUCCESSFUL**（R8 minify/资源优化/lintVitalRelease/package/signReleaseBundle 全部完成，耗时 2m33s）。

| 产物 | 大小 | SHA-256 | 备注 |
|---|---:|---|---|
| **最终源码** `app-release.apk`（v4 临时构建，versionCode=4 / 1.0.3-release02-test） | 45,702,166 B（44MB） | `6173a874cac3f430672707561b3a0d9abb27c01acd6519baa2e6e9993f3598c6` | `apksigner`/`zipalign`/`aapt2`/Manifest 校验全部通过；运行冒烟见第 4 节说明 |
| **最终源码** `app-release.aab`（v4 临时构建） | 24,158,043 B（23MB） | `d9ce8d194922debc1759bab9d72c628bcec32b7024492f0cdcc566f0847004a0` | `jarsigner` 验证通过；不自动发布 |
| 早期 `app-release.apk`（v1 临时构建） | 44MB | `d191b71b9237c3111ae25c909f93ad1dc14acae2a2c44cf0cd294d641f70c96a` | 用于 Release 运行冒烟 |
| 升级测试 APK（v2，versionCode=2） | — | `2bd5f6ee76887698a2ea8219d399b14c20eea304ac60070c72a75e86b0d8f634` | 用于 v1→v2 覆盖升级与升级后运行验证 |
| `mapping.txt` | 42MB / 347,518 行 | — | R8 mapping 已归档（`app/build/outputs/mapping/release/`） |
| `seeds.txt` / `usage.txt` / `configuration.txt` | — | — | R8 配置与保留规则归档 |

最终 APK/AAB 验证原始摘要归档：[evidence/artifact-verification/](evidence/artifact-verification/)（`apksigner.txt`、`zipalign.txt`、`badging.txt`、`SHA256SUMS.txt`、`aab-jarsigner.txt`、`buildconfig-flags.txt`）。

## 3. Android SDK 工具验证（APK）

使用 `$ANDROID_HOME/build-tools/36.0.0`（本机 37.0.0 目录为空/无二进制）：

| 检查项 | 命令 | 结果 |
|---|---|---|
| APK 签名 | `apksigner verify --verbose --print-certs app-release.apk` | **PASS**：`Verifies`；v2 scheme `true`（minSdk 28 无需 v1）；1 个签名者，证书与最终临时测试密钥一致（SHA-256 `09bf50dc...becf2`） |
| 4 字节/16KB 对齐 | `zipalign -c -P 16 -v 4 app-release.apk` | **PASS**：`Verification successful`（`zipalign.txt` 归档） |
| 包名/版本/SDK | `aapt2 dump badging app-release.apk` | `package='com.pockt48.lrc_to_cc_video'`、`versionCode='4'`、`versionName='1.0.3-release02-test'`、`minSdkVersion='28'`、`targetSdkVersion='37'`、`compileSdkVersion='37'` |
| 权限 | aapt2 badging | `INTERNET`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`FOREGROUND_SERVICE_MEDIA_PROCESSING`、`POST_NOTIFICATIONS`、`WAKE_LOCK`、`ACCESS_NETWORK_STATE`、`WRITE_EXTERNAL_STORAGE(maxSdk=28)`；无新增敏感权限 |
| Manifest 安全属性 | `aapt2 dump xmltree` | `allowBackup=false`、`usesCleartextTraffic=false`、存在 `networkSecurityConfig`；无 `debuggable=true`/`testOnly=true` |
| 前台服务类型 | xmltree | `ExportService` `foregroundServiceType=0x00002001`（`dataSync` + `mediaProcessing`）；其他导出/通知服务类型符合预期；Launcher Activity exported=true，其余业务组件 exported=false |
| ABI | `unzip -l app-release.apk` | 仅 `arm64-v8a`、`armeabi-v7a`（不含 x86/x86_64）；FFmpegKit/AndroidX native 库按 ABI 分包 |
| Debug 能力检查 | 生成 `BuildConfig.java` | `DEBUG=false`、`AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED=false`（未传入开启参数） |
| Debug 类/测试资源 | APK dex strings/源集审计 | Release 源集不含 `DebugExportEntryPoint`（位于 `src/debug`），APK 中未检索到 `DebugExportEntryPoint`、`AI_USE_FAKE` 字符串；测试 APK 与 fixture 未打入 Release APK |
| AAB 签名 | `jarsigner -verify -verbose -certs app-release.aab` | 签名有效（最终临时自签名证书；AAB 签名人不带时间戳，属临时密钥预期；`aab-jarsigner.txt` 归档） |

## 4. Release 构建专项运行验证（临时签名，R8 生效）

在 HUAWEI NOH-AN00 / Android 12 上安装早期临时签名 Release APK（v1/v2，正式包名 `com.pockt48.lrc_to_cc_video`，未安装历史正式 Release；最终源码 v4 已使用新临时密钥完成构建与 SDK 静态验证，因与设备上已装临时 v2 签名不同未覆盖安装，其运行时主链路与 v2 的差异仅为本轮 #129 诊断/冻结校验进展上报改动，已由 Debug 真机冻结恢复/长视频/短导出回归测试与校验器设备测试覆盖）：

| 项 | 结果 | 证据 |
|---|---|---|
| 全新安装/启动 | PASS：安装成功，冷启动进入首页，无 `FATAL EXCEPTION` | `screenshots/release-home.png` |
| R8 混淆/Hilt/资源压缩/JSON 反序列化 | PASS：首页正常渲染 DataStore 状态、模板/最近项目/设置可导航；无 `ClassNotFoundException`/`IllegalAccessError` | 启动日志与截图 |
| 正式 AI 门禁 | PASS：首页显示“正式 AI 服务尚未启用”，AI 入口不发起网络/付费请求；`BuildConfig.AI_USE_FAKE=false` | `release-home.png` |
| 文件选择器 | PASS：导入本地视频打开系统 DocumentsUI 并选中 `release02_drift_30s.mp4` | Release 冒烟操作日志 |
| 视频预览/编码/音频处理 | PASS：进入工作台显示真实视频画面与时间轴；720p30 完整合成导出成功，`OMX.hisi.video.encoder.avc` 硬件视频编码 + AAC 音频 | `release-export-result.png`；导出产物 ffprobe 见下 |
| 导出通知/前台服务/权限 | PASS：导出 FGS 正常启动、完成；首次导出弹出通知权限系统对话框，授予后正常；导出期间未崩溃 | 日志 `PassThroughStats ... fg_duration=...`；权限弹窗截图 |
| 相册发布/历史作品 | PASS：MediaStore 生成 `幕刻_20261222_004106_645_349cf3ba.mp4`，历史页数据源可读取；产物可拉取并完整解码 | 产物验证见下 |
| 项目存储/模板/最近项目 | PASS：本地视频项目保存为最近项目，重启/升级后仍可见；模板空状态正常 | 升级截图 |
| 文件分享、系统播放器、剪映导入 | NOT TESTED（本轮 Release 构建未重复人工走查；Debug/UE100 阶段已有历史证据） | `remaining-issues.md` |

Release 导出文件宿主机验证：

```text
/tmp/release02-release-export.mp4（来自 Release 构建导出的相册文件）
format duration=30.000000 size=458048
audio: aac, nb_frames=1292
video: h264, 1280x720, r_frame_rate=30/1, avg_frame_rate=30/1, nb_frames=900
ffmpeg -v error -xerror -i input -f null -  => ffmpeg_decode=OK
```

结论：Release R8/Hilt/资源压缩/媒体编码/相册发布/文件选择/项目持久化主链路冒烟通过；完整正式发布验收仍受正式签名缺失阻塞。

## 5. 未完成/阻塞

- 正式 keystore 缺失 → 正式签名指纹、正式 RC APK/AAB、正式签名兼容升级验证均为 **BLOCKED**（#116）。
- 未在正式签名 Release 上重复执行剪映导入/系统分享/完整 AI 历史兼容检查 → **NOT TESTED**。
- `versionCode=2` 升级使用同一临时测试密钥，仅证明版本号可覆盖升级与数据保留机制，**不等同于正式签名兼容验证**。
