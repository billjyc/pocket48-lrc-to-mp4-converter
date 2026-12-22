# RELEASE-06 专项 C：签名及产物完整性验证

- 日期：2026-12-22
- 对象：临时测试签名 Release 构建产物（`/tmp/release06/artifacts/app-release.apk`、`app-release.aab`）；**非正式 RC**。
- 工具：Android SDK build-tools 37.0.0 `apksigner`、`zipalign`、`aapt2`；JDK `jarsigner`；`bundletool` 不可用（离线无法获取，见下）。

## 1. APK 验证

| 项 | 结果 |
| --- | --- |
| `apksigner verify --verbose --print-certs` | **Verifies**；v1=false，**v2=true**，v3/v3.1/v3.2/v4=false；signers=1；cert DN `CN=R06 Temporary Test Signing, O=Not For Release, C=CN`；cert SHA-256 `4508c7638b1a9f5ec2a2732784f7e19805dab4698615ce452e89ecb62066061d`；SHA-1 `ca4aa2ef633d938a572c10420c5efda8bd0757fa`；RSA 2048 |
| `zipalign -c -P 16 -v 4` | **exit 0 / Verification successful**（16KB 页对齐 + 4 字节对齐；见 native-16kb 报告） |
| `aapt2 dump badging` | `package: name='com.pockt48.lrc_to_cc_video' versionCode='1' versionName='1.0' compileSdkVersion='37' minSdkVersion='28' targetSdkVersion='37'`；`application-label:'幕刻'`；`launchable-activity: com.pockt48.lrc_to_cc_video.MainActivity`；`native-code: 'arm64-v8a' 'armeabi-v7a'`；无 `application-debuggable` |
| APK 大小 / SHA-256 | 46,471,874 bytes；`48275958f26114c8da33f0cc97ecaa618f0e7b2782446ae34f98c7097d6ba4f9` |
| debuggable 属性 | 不存在（合并 Manifest 无 `android:debuggable`；dumpsys flags 仅 `HAS_CODE`，无 `DEBUGGABLE`） |
| 权限 | `INTERNET`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`FOREGROUND_SERVICE_MEDIA_PROCESSING`、`POST_NOTIFICATIONS`、`WAKE_LOCK`、`WRITE_EXTERNAL_STORAGE(maxSdkVersion=28)`、合并后 `ACCESS_NETWORK_STATE`、`com.pockt48.lrc_to_cc_video.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` |
| 导出组件 | `MainActivity`（exported=true，MAIN/LAUNCHER，唯一用户入口）；`ExportService`/`ReplayDownloadService` exported=false；库组件 `ProfileInstallReceiver`/初始化 Provider 为 AndroidX 标准组件；无测试/Debug Activity/Service/Provider |
| 网络安全配置 | `usesCleartextTraffic=false`、`networkSecurityConfig=@xml/network_security_config`（`cleartextTrafficPermitted=false`，无 user/自定义 CA） |
| 签名边界 | 仅临时测试签名身份；**不是正式 RC**；正式签名到位后需重新构建并核对正式证书指纹与历史升级兼容 |

## 2. AAB 验证

| 项 | 结果 |
| --- | --- |
| `jarsigner -verify -verbose -certs` | **exit 0**：`jar verified`（JAR 签名；证书为同一临时测试证书；提示 POSIX 文件权限/symlink 属性不被签名保护，属 AAB 打包常规提示） |
| AAB 大小 / SHA-256 | 24,412,831 bytes；`5acf45663c2acefebc3d8ebfd88ad245b37d088e98f7b1854211a4a16f474093` |
| native libs | `base/lib/{arm64-v8a,armeabi-v7a}/*.so` 共 22 个（ELF LOAD 16KB 对齐，见 native 报告） |
| `bundletool validate` | **NOT TESTED**：Gradle 缓存中的 `bundletool-1.18.3.jar` 非 standalone（缺少依赖/无 Main-Class），离线无法下载 bundletool-all；AAB 仅通过 Gradle 构建生成 + `jarsigner` 签名验证 |
| 由 AAB 生成设备 APK 并安装 | **NOT TESTED**（同上工具不可用）；Release APK 安装/升级/冒烟使用 `assembleRelease` 产出的临时测试签名 APK 验证 |
| Play App Signing | 未接入/未知；上传证书与应用签名证书关系未建立，需所有者确认发布渠道后补 |

## 3. 结论

- 临时测试签名 APK 的签名方案（v2）、ZIP/16KB 对齐、Manifest 属性、权限、导出组件、网络安全配置与预期发布配置一致；R8/Release 运行时（`r8-runtime-verification.md`）通过。
- 正式签名验证（证书指纹、历史升级兼容、Play 上传/应用签名证书）**BLOCKED**；不得将上述产物作为正式 RC 发布。
