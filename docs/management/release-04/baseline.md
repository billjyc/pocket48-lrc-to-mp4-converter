# RELEASE-04 基线与执行环境

- 执行日期：2026-12-22（Asia/Shanghai）
- Android 仓库：`billjyc/pocket48-lrc-to-mp4-converter`
- 基线：`origin/main` = `d83f8054738888d94e13f7ce84e6f8ae49d2deda`（Merge PR #161）
- 开发分支：`fix/release-04-android-compatibility`
- 独立工作树：`/Users/xli62/AndroidStudioProjects/Lrctoccvideo-release-04`
- 说明：`docs/ue-final-release-readiness` 分支存在文档 PR #161，基线以合入后的 `origin/main` 为准；RELEASE-03 使用独立工作树 `/Users/xli62/AndroidStudioProjects/Lrctoccvideo-release03`，本轮未修改该工作树与其他开发分支。

## 1. Git 状态

| 项 | 值 |
| --- | --- |
| 执行前工作区 | 主工作树 `docs/ue-final-release-readiness`，无未提交修改；本轮在新 worktree 开发 |
| `git worktree list`（执行前） | `Lrctoccvideo`、`Lrctoccvideo-d3-04`、`Lrctoccvideo-d3-closeout`、`Lrctoccvideo-release03` |
| 新工作树 | `Lrctoccvideo-release-04`，分支 `fix/release-04-android-compatibility` 自 `origin/main` 创建 |
| 远端 | 未执行强制推送；未修改其他分支 |

## 2. 本地工具链

| 项 | 实际值 |
| --- | --- |
| JDK | OpenJDK 21.0.2（`/Users/xli62/.sdkman/candidates/java/21.0.2-open`） |
| Android SDK | `/Users/xli62/Library/Android/sdk`（platform-tools、build-tools 等） |
| 已安装系统镜像 | `android-28/google_apis_playstore/arm64-v8a`、`android-31/google_apis/arm64-v8a` |
| AVD | `ue04`（API 31）；本机无 API 36 模拟器镜像 |
| 宿主机媒体工具 | `/opt/homebrew/bin/ffmpeg`、`/opt/homebrew/bin/ffprobe` |
| 签名资料 | 无 `keystore.properties`、无 `MUKE_RELEASE_*` 环境变量，仓库无 keystore |
| GitHub CLI | 本机无 `gh`；使用 GitHub REST API（`GH_TOKEN`）查询 Issue |

## 3. 基线构建与自动化（本轮实测，不复用历史结果）

| 命令 | 结果 |
| --- | --- |
| `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest` | **BUILD SUCCESSFUL in 3m 34s**（86 tasks） |
| JVM 单测统计 | **147 个测试类 / 1139 tests / 0 failures / 0 errors / 0 skipped** |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk`（112,035,804 bytes；含 arm64-v8a、armeabi-v7a、x86、x86_64） |
| AndroidTest APK | `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk`（12,563,155 bytes） |
| `./gradlew :app:lintDebug :app:lintRelease` | **BUILD SUCCESSFUL in 11m 8s**；Debug **0 errors / 152 warnings / 1 hint**；Release **0 errors / 154 warnings / 1 hint** |
| `assembleRelease` | 未执行（预期被签名门禁阻止；正式签名为 #116 独立门禁，不在本轮修改） |

- 与历史基线对比：JVM 仍为 147 类 / 1139 用例，0 失败；Lint 0 errors。
- Lint 告警差异说明：UE 最终验收记录 Release 153 warnings，本轮 Release 实测 154 warnings（均为既有告警/环境差异，本轮未新增有效告警；修改文件只在 androidTest 中，Lint 未报告新增有效警告）。

## 4. 未验证/阻塞边界

- Pixel API 36 模拟器：本机无 API 36 系统镜像，**BLOCKED**。
- Android API 28 设备/模拟器：本轮未启动 API 28 模拟器，**NOT TESTED**。
- iQOO Neo 10、HUAWEI NOH-AN00：本轮未连接，**NOT TESTED**（复用历史证据并明确标注）。
- 正式签名 Release 构建/升级：#116 **BLOCKED**。
- 真实付费 AI 服务：本轮禁止调用，Debug 使用 Fake AI，**OUT OF SCOPE / NOT TESTED**。
- 外部真实回放供应商：未提供已授权真实回放源，外部链路 **BLOCKED**；以本地真实可解码 HLS 夹具 + 本地 HTTP 服务验收。
