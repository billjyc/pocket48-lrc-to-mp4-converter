# 自动化质量门禁与设备测试结果

- 执行日期：2026-12-22（Asia/Shanghai）
- 设备：HUAWEI NOH-AN00 / Android 12 / API 31 / HarmonyOS 4.2.0.196；Debug 包 `com.pockt48.lrc_to_cc_video.debug`（targetSdk=37，minSdk=28）
- 基线：`origin/main` `71b782b`；分支：`fix/d3-02-export-stability-closeout`

## 1. JVM 单元测试

命令：`./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain`

| 阶段 | 测试类 | 用例 | 失败 | 跳过 |
| --- | ---: | ---: | ---: | ---: |
| 基线（71b782b） | 139 | 1055 | 0 | 0 |
| 首轮交付 | 140 | **1064** | **0** | **0** |

新增 9 项回归：
- `data/export/ExportServiceTerminalTest.kt`（6）：用户取消、系统撤销（优先于卡死竞态）、无撤销真实冻结、前台中断异常、无关取消传播、FGS onTimeout 转可重试 Timeout
- `data/export/ExportForegroundSessionTest.kt`（+2）：权限返回焦点未恢复仍允许请求但编码等待；临时挂起仅对有效未撤销运行生效
- `ui/editor/EditorViewModelTest.kt`（+1）：权限返回窗口焦点未恢复仍提交导出

原有 1055 项全部保持通过。摘要：`evidence/test-logs/jvm-unit-test-summary.txt`。

## 2. 构建与 Lint 门禁

| 命令 | 结果 |
| --- | --- |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| `./gradlew :app:lintDebug` | 0 errors，157 warnings，1 hint |
| `./gradlew :app:lintRelease` | 0 errors，155 warnings，1 hint |
| 变更文件 Lint 审计 | 变更/新增 Kotlin 文件 0 个新增告警；仅 `EditorScreen.kt` 保留 2 个既有告警（line 93 ModifierParameter、line 163 POST_NOTIFICATIONS InlinedApi） |
| `git diff --check origin/main...HEAD` | 通过（无空白错误） |

说明：一次并发运行 lint/long device test 时 Lint 曾因 Kotlin FIR `KaVariableSymbol` 内部异常在 `EditorViewModelTest.kt` 中断分析（lint 自身崩溃）；随后在稳定环境下重跑 `lintDebug`/`lintRelease` 均成功，最终结果以最后一次绿构建为准。摘要：`evidence/test-logs/build-and-lint-summary.txt`。

## 3. 设备仪器化测试

### 3.1 最终 D3 + 导出回归批次（89 项，全通过）

命令：`adb shell am instrument -w -e class "RenderTaskScreenTest,TaskCenterNavigationStateTest,TaskCenterScreenTest,TaskCenterBackNavigationTest,TaskCenterNavigationDeviceTest,ProjectExportUiTest,ExportHistoryScreenTest,D3TaskFoundationDeviceTest,AiWorkspaceScreenTest,ExportJournalTest,ExportCoordinatorGateTest,ExportWakeLockDeviceTest" com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner`

| 测试类 | 用例 | 结果 |
| --- | ---: | --- |
| `RenderTaskScreenTest` | 4 | 通过（含常亮释放、Finalizing/Saving 取消、旧任务状态隔离） |
| `TaskCenterNavigationStateTest`（新增） | 5 | 通过（直接进入详情返回来源、退出/过期、A→B→A 迟到回调、失效任务、配置重建） |
| `TaskCenterScreenTest` | 8 | 通过（新增 2.0 字体窄屏） |
| `TaskCenterBackNavigationTest` | 1 | 通过 |
| `TaskCenterNavigationDeviceTest` | 2 | 通过（真实作品页入口 + 真实 Store 批次详情往返） |
| `ProjectExportUiTest` | 12 | 通过（新增停止批次保留成功项） |
| `ExportHistoryScreenTest` | 7 | 通过 |
| `D3TaskFoundationDeviceTest` | 2 | 通过（Activity 重建保持运行） |
| `AiWorkspaceScreenTest` | 27 | 通过 |
| `ExportJournalTest` | 9 | 通过 |
| `ExportCoordinatorGateTest` | 11 | 通过 |
| `ExportWakeLockDeviceTest` | 1 | 通过 |
| **合计** | **89** | **OK (89 tests)** |

日志：`evidence/test-logs/d3-ui-final.log`

### 3.2 导出引擎、AI 批量与规格

| 测试类 | 用例 | 结果 | 日志 |
| --- | ---: | --- | --- |
| `ExportCoordinatorEngineTest` | 14 | OK (14 tests)，89.9s | `evidence/test-logs/d3-engine.log` |
| `AiClipBatchExportDeviceTest` + `Phase105MediaSpecsDeviceTest` | 4 + 1 | OK (5 tests)，30.1s | `evidence/test-logs/d3-aibatch.log` |
| `Ue07ProjectExportDeviceTest`（separate batch / concat cancel / merge retry） | 3 | OK (3 tests)，9.5s | `evidence/test-logs/d3-ue07.log` |
| `D3UiEvidenceCaptureTest` | 10 | OK (10 tests)，20.1s | `evidence/test-logs/d3-evidence-instr.log`；截图 `evidence/screenshots/` |

### 3.3 RELEASE-02 / HarmonyOS 稳定性场景

| 场景/命令 | 结果 | 证据 |
| --- | --- | --- |
| `run_release02_profiles.sh 30s720p30_front` | OK (1 test)，12.7s | `device-reports/30s720p30_front.txt` |
| `run_release02_profiles.sh 3m1080p30_composition_audio` | OK (1 test)，108.8s | `device-reports/3m1080p30_composition_audio.txt` |
| `run_release02_profiles.sh 10m1080p30_foreground` | TestRunner `run finished: 1 tests, 0 failed`，290.998s；宿主机 adb shell 在测试完成后 teardown 阶段因系统 UiAutomation `DeadObjectException` 返回 255 | `device-reports/10m1080p30_foreground.txt`、`test-logs/release02-profile-10m-teardown-note.txt` |
| `run_release02_profiles.sh 10m1080p30_background_home` | OK (1 test)，13.7s；Interrupted 1.4s、无发布、WakeLock 释放、重试 Saved | `device-reports/10m1080p30_background_home.txt` |
| `run_freeze_recovery.sh 300 /tmp/d3-freeze` | OK (1 test)，313.1s；熄屏 301s、Interrupted、无半成品、WakeLock 释放、重试可读 | `device-reports/freeze-recovery.txt`、`test-logs/freeze-recovery-filtered.logcat` |
| `run_stop_freeze_recovery.sh 200 /tmp/d3-stop-freeze` | OK (1 test)，206.9s；真实进程 SIGSTOP 200s 后 SIGCONT，Failed(Timeout)、诊断 stalled=true、无半成品、重试 Saved | `device-reports/true-freeze-timeout.txt`、`test-logs/true-freeze-filtered.logcat` |
| `Phase105ExportKillRecoveryDeviceTest` 两阶段 | phase1 进程按预期被强杀并写 handoff；phase2 OK (1 test)，2.2s；恢复 Interrupted、新导出 Saved 可读 | `device-reports/process-kill-recovery.txt` |
| `AiClipRecoveryDeviceTest` 两阶段 | phase1 进程按预期强杀；phase2 OK (1 test)，6.4s；首段不重复导出，未完成片段重试成功 | `device-reports/d3-ai-recovery-metadata.txt` |

设备测试合计：129 项测试/阶段通过（phase1 杀死进程为预期行为，phase2 断言通过）。

## 4. 媒体产物验证

命令：`bash docs/management/release-02/scripts/verify_media.sh <mp4> <outdir> <name>`（ffprobe + `ffmpeg -v error -xerror -f null -` 全量解码 + PTS/音频/黑帧/首尾帧检测）

| 产物 | 关键结果 | 证据 |
| --- | --- | --- |
| 30s720p30_front.mp4 | H.264 High 1280×720@30，30.000s，900/900 帧，PTS 无回退/重复，全量解码 OK，0 黑段，无音轨（纯弹幕） | `media-verification/30s720p30_front.verify.txt` |
| 3m1080p30_composition_audio.mp4 | H.264 High 1920×1080@30 + AAC 双声道，180.000s，5400/5400 帧，视频/音频 PTS 单调，轨道尾差 1.1ms，全量解码 OK，0 黑段 | `media-verification/3m1080p30_composition_audio.verify.txt` |
| 10m1080p30_foreground.mp4 | H.264 High 1920×1080@30，600.000s，18000/18000 帧，PTS 单调，全量解码 OK，0 黑段，无音轨（纯弹幕） | `media-verification/10m1080p30_foreground.verify.txt` |
| AI 恢复 clip1/2/3.mp4 | 960×540@30 H.264+AAC，90/150/90 帧（3s/5s/3s），PTS 单调，全量解码 OK，0 黑段 | `media-verification/clip1~3.verify.txt` |

相册发布/重复发布/半成品核对：见 `issue-129-acceptance.md` §3（中断场景 `publishedCount=0`；AI 强杀恢复首段 `publishedCount=1` 且 URI 不变；无重复发布）。

## 5. 结论

- 首轮 JVM 1064 项 0 失败（含原 1055 基线），Lint 0 errors，Debug/AndroidTest 构建通过，`git diff --check origin/main...HEAD` 通过。
- 设备 Compose / 导出引擎 / 任务中心 / 前台会话 / WakeLock / 卡死检测 / 恢复测试全部通过；真机长视频与媒体全量校验通过。
- 唯一需留档的环境异常为 10m profile 测试完成后的系统 UiAutomation teardown 崩溃（非应用/断言失败），以及一次并发 lint 的 Kotlin FIR 崩溃（重跑通过）。

## 第二轮验证

- `:app:testDebugUnitTest` 共 1066 项，失败、错误、跳过均为 0。增加了实际准入等待与失焦卡死区分、详情加载状态判断的 JVM 回归。
- `:app:assembleDebug`、`:app:assembleDebugAndroidTest`、`:app:lintDebug`、`:app:lintRelease` 均通过。
- HUAWEI NOH-AN00 使用 AndroidJUnitRunner 定向执行 41 项，全部通过。任务中心导航、状态和页面三类共 16 项，包括 MainActivity 重建后返回原列表、真实 MediaStore 记录删除后提示失效。导出准入 11 项、引擎 14 项。与首轮存在重合，计数分开。
- 本轮使用模拟时钟覆盖编码、校验及发布阶段失焦时无进展满 180 秒的判定。真机长时间冻结沿用首轮证据。
- 清理证据文本与验收文档的 12 处空白问题，按整个 PR 范围执行 `git diff --check origin/main...HEAD`。
