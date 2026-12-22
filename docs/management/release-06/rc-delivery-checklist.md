# RELEASE-06 专项 J：RC 交付清单（当前：正式签名阻塞，未形成正式 RC）

- 日期：2026-12-22
- **本清单当前状态：BLOCKED（#116）**。下表标注 `[BLOCKED]` 的正式交付项必须在正式签名资料到位后，在确定发布提交（`origin/main` 或正式 release tag 对应提交）上重新构建正式签名 APK/AAB 并重新填写；**不得用本轮临时测试签名产物冒充正式 RC**。

| 交付项 | 正式 RC 状态 | 当前可提供（临时测试签名验证用，非发布） |
| --- | --- | --- |
| Git SHA（确定发布提交） | `[BLOCKED]` 待正式签名到位后在确定提交上构建 | 基线 `dc5b881` + 本分支文档/整改（不含生产代码改动） |
| versionName / versionCode | `[BLOCKED]` 由所有者确认正式版本号 | 1 / 1.0（正式默认）；升级机制测试 v2: 2 / 1.0.1 |
| 正式签名证书 SHA-256 | **缺失** | 临时测试证书 `4508c7638b1a9f5ec2a2732784f7e19805dab4698615ce452e89ecb62066061d`（非正式） |
| 正式 APK | `[BLOCKED]` 未生成 | `/tmp/release06/artifacts/app-release.apk`（46,471,874 B，SHA-256 `48275958f26114c8da33f0cc97ecaa618f0e7b2782446ae34f98c7097d6ba4f9`；临时签名） |
| 正式 AAB | `[BLOCKED]` 未生成 | `/tmp/release06/artifacts/app-release.aab`（24,412,831 B，SHA-256 `5acf45663c2acefebc3d8ebfd88ad245b37d088e98f7b1854211a4a16f474093`；临时签名） |
| mapping.txt | 正式构建后需重新生成归档 | `/tmp/release06/artifacts/mapping.txt`（347,052 行）及 seeds/usage/configuration/resources/resources.txt/mapping.prt |
| 原生符号文件 | 未单独生成/无适用独立符号表（FFmpegKit 预编译 `.so`；R8 mapping 已归档） | ABI：arm64-v8a、armeabi-v7a，22 个 `.so` 16KB 对齐通过 |
| 版本更新说明 | 待正式版本内容确认 | 本轮为发布工程/签名验证与 2 项发布质量整改，无用户侧功能变更 |
| 已知问题 | 见 `remaining-issues.md` / `release-readiness.md` | 正式签名阻塞、16KB 设备运行未测、AAB 设备安装未测、Release 完整媒体/真机矩阵未完成、README 入口说明已修正 |
| 测试设备矩阵 | 本轮：AVD API31；OPPO 未覆盖旧包；Huawei/iQOO 未连 | 见 `test-results.md` 与 `installation-upgrade.md` |
| 安装升级报告 | 临时签名机制 PASS；正式签名升级 BLOCKED（首次发布无历史正式包） | `installation-upgrade.md` + `evidence/emulator/install-upgrade-summary.txt` |
| 构建环境版本 | 本机 JDK 21.0.2 / Gradle 9.6.0 / AGP 9.4.0 / build-tools 37.0.0；CI 工作流 JDK 25 | `baseline.md` |
| 回退策略 | 见 `rollback-plan.md` | — |

## 正式 RC 生成前置（所有者执行）

1. 按 `signing-audit.md` 确认首次发布并授权/提供正式密钥（本地 `keystore.properties` 或 GitHub Environment `release-signing` + 4 个 Secrets）。
2. 确定正式 versionCode/versionName 与发布渠道/Play App Signing 方案。
3. 在确定发布提交上执行正式签名构建（本地命令或审批后的 `workflow_dispatch`），核对正式证书 SHA-256 与历史预期一致、APK/AAB 签名与 zipalign/16KB 对齐通过。
4. 在真机完成正式签名全新安装、核心冒烟、完整 Release 媒体矩阵与 16KB 设备验证。
5. 保存正式产物、mapping 与哈希至受保护制品存储，更新本清单为正式值后交付。
