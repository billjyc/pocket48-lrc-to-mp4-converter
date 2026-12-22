# RELEASE-06 基线与环境

- 日期：2026-12-22
- 分支：`fix/release-06-signed-rc`；工作树：`/Users/xli62/AndroidStudioProjects/Lrctoccvideo-release-06`
- 基线：`origin/main` `dc5b881`（Merge PR #164 / RELEASE-05 已合入）；RELEASE-04（`629c843`）与 RELEASE-05（`dc5b881`）均在 main。
- 前置 PR 状态：Android 无其他待处理 PR；后端 RELEASE-05 PR #9 已合入（`f6ba90f`）；RELEASE-03 PR #162 仍开放（独立工作树/文档与运维能力，不影响本轮构建基线）。

## 工具链与设备

| 项 | 值 |
| --- | --- |
| Gradle | 9.6.0（Wrapper；华为云镜像分发） |
| Android Gradle Plugin | 9.4.0（`gradle/libs.versions.toml`） |
| Kotlin | 2.3.20；KSP 2.3.15；Hilt 2.59.2 |
| Compose BOM | 2026.02.01；Media3 1.11.1；FFmpegKit lts-min-16kb 6.1.4 |
| 实际构建 JDK | OpenJDK 21.0.2（本机 `.sdkman`；README 推荐完整 JDK 25，本轮使用现有可用 JDK 完成构建；CI/发布工作流使用 JDK 25） |
| Android SDK | compileSdk/targetSdk 37、minSdk 28；build-tools 37.0.0 |
| 模拟器 | AVD `ue04`（Android 12 / API 31 / arm64-v8a / 1080×2220 @420dpi / 4KB 页） |
| 真机 | OPPO PGFM10 / Android 16 / API 36 已连接（已有 `com.pockt48.lrc_to_cc_video` 旧 DEBUGGABLE 构建；按安全规则未覆盖/未卸载/未清数据） |
| 历史版本 | 仓库 `git tag`=0、GitHub Releases=0；无历史正式 APK/证书指纹 |
| 安全边界 | 不读取/打印任何密钥或口令；临时测试 keystore 仅在 `/tmp/release06-test/`，不提交；完成验证后删除 |

## 工作区范围

- 修改/新增：
  - `README.md`：修正正式版本创作入口说明（仅口袋48分享链接/直播 ID 与本地视频导入；独立 LRC 直链/本地 LRC 不是正式用户入口）。
  - `.github/workflows/android-release.yml`：增加 `always()` 清理 runner 临时 keystore 步骤。
  - `docs/management/release-06/`：验收文档、脚本/校验摘要与脱敏证据。
- 未修改：`applicationId`、`versionCode/versionName` 默认值、签名配置/门禁逻辑、生产渲染/媒体/持久化代码、AI 门禁、生产服务器/部署/监控/回滚配置。
