# RELEASE-04 测试与构建结果

- 执行日期：2026-12-22（Asia/Shanghai）
- 仓库/基线：`origin/main` `d83f805`；分支 `fix/release-04-android-compatibility`
- 设备：OPPO PGFM10 / Android 16 / API 36 / ColorOS V16.0.0（另有 AVD `ue04` API 31 未作为本轮主验收设备）
- 口径：以下统计全部来自本轮实际执行输出，不复用历史结果。

## 1. JVM 单元测试（基线 + 最终）

| 项 | 本轮实测 |
| --- | --- |
| 命令 | `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest` |
| 结果 | `BUILD SUCCESSFUL in 3m 34s`（86 tasks） |
| 测试类 | **147** |
| 用例数 | **1139** |
| failures / errors / skipped | **0 / 0 / 0** |
| 历史基线对比 | 1139 项保持一致，无删除/跳过 |

说明：本轮代码修改仅涉及 `androidTest` 测试探针/断言与 README/文档，无生产代码改动；JVM 基线测试在修改前后语义一致。最终 `assembleDebugAndroidTest` 在修改后重新执行成功（实测多次，最后一次 `BUILD SUCCESSFUL in 54s` 含 Lint 缓存任务；单独 `assembleDebugAndroidTest` 亦成功）。

## 2. 构建

| 命令 | 结果 |
| --- | --- |
| `./gradlew :app:assembleDebug` | **BUILD SUCCESSFUL**；`app-debug.apk` 112,035,804 bytes（arm64-v8a + armeabi-v7a + x86 + x86_64） |
| `./gradlew :app:assembleDebugAndroidTest` | **BUILD SUCCESSFUL**；`app-debug-androidTest.apk` 12,563,155 bytes |
| `./gradlew :app:assembleRelease` | 未执行（预期签名门禁失败，#116 阻塞；不生成未签名/回退包） |

基线汇总：`evidence/test-logs/baseline-summary.txt`。

## 3. Lint

| 命令 | 结果 |
| --- | --- |
| `./gradlew :app:lintDebug :app:lintRelease`（基线） | `BUILD SUCCESSFUL in 11m 8s` |
| `./gradlew :app:lintDebug :app:lintRelease`（修改 androidTest 后复跑） | `BUILD SUCCESSFUL in 54s`（配置缓存命中，分析任务重跑） |
| `lintDebug` | **0 errors, 152 warnings, 1 hint** |
| `lintRelease` | **0 errors, 154 warnings, 1 hint**（UE 最终验收历史为 153；差异为既有告警/环境，本轮修改文件无新增有效警告） |

未修改 Lint 配置、未屏蔽检查。

## 4. OPPO 真机仪器化测试（Debug + AndroidTest APK，经 OPPO 绕过脚本安装）

| 批次 | 测试类数 | 用例数 | 结果 | 耗时 | 日志 |
| --- | ---: | ---: | --- | ---: | --- |
| 跨页/任务中心/恢复/回放主回归（21 类） | 21 | **129** | OK (129 tests) | 164.662s | `evidence/test-logs/oppo-device-regression.log` |
| 导出/日志/校验/门禁/唤醒锁/AI 批量 | 6 | **41** | OK (41 tests) | 67.251s | `evidence/test-logs/oppo-export-device.log` |
| AI 收尾端到端（`Ai03CloseoutDeviceTest`） | 1 | **1** | OK (1 test) | 9.825s | `evidence/test-logs/oppo-ai03-closeout.log` |
| UI/无障碍/横屏/权限/旋转 | 5 | **21** | OK (21 tests) | 42.499s | `evidence/test-logs/oppo-ui-reviewfix.log` |
| 持久化/org.json/帧率/视频时长 | 7 | **36** | OK (36 tests) | 5.862s | `evidence/test-logs/oppo-persistence-device.log` |
| 真实 HLS 下载/转封装/预览/导出（H01–H09,H11–H14） | 1 | **13** | OK (13 tests) | 29.228s | `evidence/replay/real-hls-media-device.log` |
| 真实强杀恢复 H10（两阶段 orchestration） | 1 | **1** | OK (1 test)，stage1 被 `am force-stop` 真实强杀 | — | `evidence/replay/h10-stage1.log` / `h10-stage2.log` |
| 长视频 30s / 3m 1080p 合成 / 10m 1080p / 30m 720p | 1 | **4** | OK (4 tests) | 9.2 / 61.6 / 189.6 / 547.7s | `evidence/test-logs/oppo-profile-*.log` |
| **合计** | — | **246** | **全部通过** | — | — |

执行前发现并修复的失败（详见 [defect-register.md](defect-register.md)）：

1. `AiClipBatchExportDeviceTest` 首跑 1 项失败（ColorOS `MediaMetadataRetriever.getFrameAtTime` 返回错误时间帧）→ 改用随包 FFmpegKit 精确抽帧；`AiClipBatchExportDeviceTest` 4/4 OK，导出批复跑 41/41 OK。
2. `RealHlsMediaDeviceTest#h11...` 整类批跑偶发失败（测试竞态：文件落盘与权威证明写入的极窄窗口）→ 测试按 journal 权威确认口径断言；整类复跑 13/13 OK。

未执行的设备/测试：

- `ExportCoordinatorEngineTest`：本轮未单独在 OPPO 执行（历史 Huawei 14 项通过；归类为未验证项）。
- `Phase105ExportKillRecoveryDeviceTest`、`AiClipRecoveryDeviceTest`、`Release02FreezeRecoveryDeviceTest`（真实 SIGSTOP 200s）、`AndroidCapabilitySmokeTest`、`Media3*`、实验类 `experiment/`、`diagnostics/RotationDiagnosticTest` 等：未在本轮 OPPO 批跑（NOT TESTED；不将历史结果计入本轮）。
- `connectedDebugAndroidTest` 全量：未执行（使用 `am instrument` 分批执行以隔离耗时/避免全量实验类失败污染）。

## 5. 主应用冒烟（OPPO 真机）

| 项 | 结果 |
| --- | --- |
| Debug 安装（OPPO 绕过脚本） | 两 APK `Success`；安装后绕过状态恢复 |
| 冷启动 | `am start -W`：`Status: ok`、`LaunchState: COLD`、`TotalTime: 487ms` |
| 热启动/已在前台 | `LaunchState: UNKNOWN (0)`（已在栈顶，符合预期） |
| 创作首页 | 展示“让每一场直播留下精彩 / 制作直播视频 / 开始创作 / 分析任务（登录后查看）/ 我的模板 / 创作·作品·设置”；截图 `evidence/screenshots/01-oppo-home.png` |
| 作品页 | 底栏进入成功，显示搜索、已完成/文件失效/全部筛选、作品列表与任务中心入口；截图 `evidence/screenshots/02-oppo-works.png` |
| 任务中心 | 从作品页进入，显示“仅显示本机仍有记录的任务”、全部/进行中/待处理/已结束、未登录提示与 30m 导出记录（已结束/视频导出·已保存/100%）；截图 `evidence/screenshots/03-oppo-task-center.png` |
| 相册发布 | 30s/3m/10m/30m 导出经真实 `ExportService` → MediaStore 保存并由测试校验可读（测试结束按设计删除已发布测试文件）；调试测试遗留的 `ai03-batch-*` 测试视频已从设备 MediaStore 清理 |
| 导入 sample.lrc / 手动编辑逐项点按（A3 20 项） | 主路径由 246 项自动化在 OPPO 覆盖（含 `ImportScreenTest`、`EditorWorkspaceScreenTest` 等）；未做逐项人工点按脚本，记为部分人工 NOT TESTED |

## 6. Git 检查与 CI

| 项 | 结果 |
| --- | --- |
| `git diff --check` / `git diff --cached --check` | 通过（证据 CSV/日志已规范为 LF 且去除文件尾多余空行） |
| 提交后 `git diff --check origin/main...HEAD` | 通过 |
| 提交 | `191be89`（测试探针/断言修正 + README）、`f388dc8`（RELEASE-04 文档与证据） |
| PR | #163（开放，等待独立审核） |
| GitHub Actions Android CI | **success**（run `51034171480`，head `f388dc8`） |

## 7. 敏感数据与大型媒体

- 提交内容仅包含脱敏摘要、日志、CSV、verify 文本、ffmpeg 输出与小体积 PNG 截图；**不含** APK/AAB、MP4/HLS 分片、Token/密码/账号、设备序列号明文、完整敏感 logcat。
- 日志中设备序列号未出现；`device-inventory.md` 中序列号已脱敏。
