# Gate 11：正式签名与 Release 制品

- 审计基线：Android `main` `3247cb4`（生产源码与 RELEASE-06 构建源码相同）
- 证据：[evidence/artifacts/temp-signed-verification.txt](evidence/artifacts/temp-signed-verification.txt)、[evidence/artifacts/temp-signed-apksigner.txt](evidence/artifacts/temp-signed-apksigner.txt)、[evidence/artifacts/temp-signed-aapt2-badging.txt](evidence/artifacts/temp-signed-aapt2-badging.txt)、[evidence/artifacts/temp-signed-zipalign.txt](evidence/artifacts/temp-signed-zipalign.txt)、[evidence/tests/release-signing-gate.log](evidence/tests/release-signing-gate.log)、[release-06/artifact-verification.md](../release-06/artifact-verification.md)、[release-06/native-16kb-compatibility.md](../release-06/native-16kb-compatibility.md)

## 1. 正式签名状态：缺失 / BLOCKED（#116）

| 检查项 | 结果 |
| --- | --- |
| 仓库/工作区 keystore | 无 `keystore.properties`、无 `*.jks`/`*.keystore`；未发现正式证书/历史 Tag/Release/Play 签名记录 |
| 环境变量 | `MUKE_RELEASE_*` 数量 0 |
| GitHub Environments / Secrets / Variables | 均返回空（`release-signing` 未配置） |
| 正式构建尝试 | `./gradlew :app:assembleRelease :app:bundleRelease` → **BUILD FAILED in 1s**：`正式 Release 签名资料缺失，已阻止打包…`；无 Debug/未签名回退产物 |
| 正式 APK / AAB | **未生成**（无 SHA-256、无证书指纹） |
| 签名密钥创建 | 未创建/未修改/未替换任何正式密钥；临时测试密钥已删除 |

## 2. 临时测试签名制品（非正式，仅机制验证）

来源：RELEASE-06 使用 `/tmp/release06-test/r06-test.keystore`（证书 `CN=R06 Temporary Test Signing, O=Not For Release, C=CN`，已删除）构建；app 源码与当前 `main` `3247cb4` 一致（仅文档/README/工作流差异）。**不得作为正式发布包、不得上传商店/分发。**

| 项 | APK | AAB |
| --- | --- | --- |
| 路径（本地受控归档，未入库） | `/tmp/release06/artifacts/app-release.apk` | `/tmp/release06/artifacts/app-release.aab` |
| 大小 | 46,471,874 B | 24,412,831 B |
| SHA-256 | `48275958f26114c8da33f0cc97ecaa618f0e7b2782446ae34f98c7097d6ba4f9` | `5acf45663c2acefebc3d8ebfd88ad245b37d088e98f7b1854211a4a16f474093` |
| 签名验证 | `apksigner verify --verbose --print-certs`：Verifies；v2=true（v1=false、v3=false）；证书 SHA-256 `4508c7638b1a9f5ec2a2732784f7e19805dab4698615ce452e89ecb62066061d`（临时） | `jarsigner -verify -verbose -certs` exit 0（RELEASE-06 记录；同一临时证书） |
| 对齐 | `zipalign -c -P 16 -v 4` exit 0 | N/A |
| badging | package `com.pockt48.lrc_to_cc_video`，versionCode `1`，versionName `1.0`，targetSdk `37`，minSdk `28`，native-code `arm64-v8a`/`armeabi-v7a`，**无 `application-debuggable`** | N/A |
| mapping | `mapping.txt` 43,982,103 B / 347,052 行（仅本地归档） | 同 |
| 16KB（本次独立复核） | 22 个 `.so` 全部 STORED 且 ZIP 数据偏移 %16384==0；75 个 PT_LOAD 全部 `p_align=0x4000`（16384），issues=0 | RELEASE-06 记录 AAB 同步通过（本轮未对 AAB 重跑 ELF 解析，但 AAB 与 APK 同构建同 .so） |
| bundletool validate / AAB 设备安装 | **NOT TESTED**（离线无 standalone bundletool；Gradle 缓存 jar 非 standalone） | 同 |
| apkanalyzer | 本机 SDK cmdline-tools 未安装 → **NOT TESTED** | 同 |

## 3. Release 配置与安全项（源码/合并 Manifest 复核）

| 检查项 | 结果 |
| --- | --- |
| applicationId | `com.pockt48.lrc_to_cc_video`（未修改） |
| versionCode / versionName | 默认 `1` / `1.0`，支持 `-PmukeVersionCode`/`-PmukeVersionName` 并校验；**所有者未冻结** |
| minSdk / targetSdk / compileSdk | 28 / 37 / 37 |
| ABI | Release 仅 `arm64-v8a` + `armeabi-v7a`（badging 确认） |
| R8 | `optimization { enable=true; packageScope=setOf("androidx.**") }`；无仓库自定义 `.pro`；mapping 完整；临时签名运行冒烟无 R8 崩溃（API31 模拟器） |
| 最终 Manifest | 无 `debuggable`；`allowBackup=false`；`usesCleartextTraffic=false`；`networkSecurityConfig` 禁明文；仅 MainActivity exported；ExportService/ReplayDownloadService exported=false；无测试/Debug 组件 |
| BuildConfig | Release `DEBUG=false`、`AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED=false`、`AI_ALLOWED_HOST=""`（RELEASE-06 记录；当前源码一致） |
| 正式 API 地址/本地服务地址 | Release 无硬编码 AI 生产地址/密钥；无 127.0.0.1/localhost 测试入口；仅 Pocket48 公开接口与用户配置 AI 服务地址 |
| 临时/测试密钥/调试组件进入 Release | 未发现；测试证书仅在 `aiInt` 源集；Debug Receiver/Provider 仅在 `src/debug` |
| 16KB 页面设备实际运行 | **NOT TESTED**（仅 API31 4KB 页模拟器临时签名冒烟） |
| 安装/升级 | 正式签名安装/覆盖升级 **BLOCKED**（无正式包）；临时测试签名 API31 模拟器全新安装、v1→v2 覆盖升级、降级拒绝见 [release-06/installation-upgrade.md](../release-06/installation-upgrade.md) |

## 4. 发布 Tag/Release 检查

- 仓库 0 Tag、0 Release；未创建正式 Tag（符合门禁要求）。`android-release.yml` 仅在人工 `workflow_dispatch` + `release-signing` Environment 下运行；当前未触发，且已包含临时 keystore `always()` 清理步骤（RELEASE-06 整改）。
- 任何通过正式门禁前不得创建正式发布 Tag。

## 5. 判定：Gate 11 FAIL / BLOCKED

正式签名资料缺失，无正式签名 APK/AAB/证书指纹，无法验证正式安装与升级。临时测试签名产物仅验证构建/签名方案/16KB 对齐/R8 机制，且仍缺 16KB 设备运行与 AAB 设备安装验证；不得替代正式 RC。
