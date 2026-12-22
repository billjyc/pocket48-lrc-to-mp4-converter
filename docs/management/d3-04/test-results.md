# D3-04 测试与构建结果

- 执行日期：2026-12-22（Asia/Shanghai）
- 设备：HUAWEI `NOH-AN00` / Android 12 / API 31 / `NOH-AN00 4.2.0.196(C00E182R6P6)`
- 分支：`fix/d3-04-final-acceptance`；基线：`origin/main` `0d66ab7`

## 1. JVM 单元测试

| 项 | 基线（0d66ab7） | 最终（fix/d3-04） |
| --- | ---: | ---: |
| 测试类 | 145 | **146** |
| 用例数 | 1100 | **1118** |
| 新增 | - | **18** |
| failures | 0 | **0** |
| errors | 0 | **0** |
| skipped | 0 | **0** |

- 基线命令：`./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain`（干净 main worktree，1100/0/0/0）。
- 最终命令：`./gradlew :app:testDebugUnitTest --console=plain`（3m44s，`BUILD SUCCESSFUL`，146 类 / 1118 用例 / 0 失败）。
- 说明：曾执行 `--rerun-tasks`，但因 macOS 在构建输出目录生成的 `.DS_Store` 被编译任务判定为“编译期间新增文件”导致任务失败（无测试失败）；清理 29 个构建产物 `.DS_Store` 后重跑通过。该失败为环境产物问题，非代码/测试失败。

新增 18 项：

| 测试类 | 新增 | 内容 |
| --- | ---: | --- |
| `data.replay.ReplayNetworkRecoveryTest` | 14 | 正常下载；30%/70% 断流与中途断流；429/503 重试；403/404/410；读超时；缺失/截断/损坏分片；旧版缺身份 manifest；查询参数变化；media sequence 变化；分片数缩减；Range 续传与异身份残片清理；并发证明合并；取消无残留 |
| `ui.editor.EditorViewModelTest` | 3 | NeedsReparse 显式重新下载路径；取消双击按任务去重；下载中快速切换项目隔离 |
| `data.ai.upload.AiAudioUploadCoordinatorTest` | 1 | D14/D17：重复核验超时保持未知、同键冻结请求、改参数不能绕过创建 |

既有测试保持未删除、未跳过、未弱化断言；`ReplayDownloads.redownload` 为默认方法，现有 Fake 无需改动。

## 2. 构建与 Lint

| 命令 | 最终结果 |
| --- | --- |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| `./gradlew :app:lintDebug` | **0 errors，147 warnings，1 hint**（`lint-results-debug.txt`） |
| `./gradlew :app:lintRelease` | **0 errors，145 warnings，1 hint**（`lint-results-release.txt`） |
| `git diff --check` | 通过（无空白错误） |

- 最终合并命令：`./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug :app:lintRelease --console=plain` → `BUILD SUCCESSFUL in 22m 33s`（日志 `/tmp/d3-04-final-build-lint.log`）。
- Lint 告警变化说明：0d66ab7 既有交付记录为 157 / 155 warnings（`docs/management/d3-03/test-results.md`）；本轮分支最终实测 147 / 145 warnings、0 errors。对修改文件检查：`ReplayDownloadFiles.kt:48` 的 `UsableSpace` 为既有 `usableSpace` 读取触发（重构前同样存在）；`EditorViewModel.kt:114` `VisibleForTests` 为既有告警；新增测试文件无有效 Lint 告警。未修改 Lint 配置或屏蔽检查。
- 构建环境注意：macOS 会在构建输出目录生成 `.DS_Store`，曾导致一次编译任务失败（“New files were found”），清理后重跑成功；非代码/测试问题。

## 3. 真机仪器化回归

通过 `adb install -r` 安装 Debug 与 AndroidTest APK 后使用 `adb shell am instrument` 执行：

| 批次 | 用例数 | 结果 | 日志 |
| --- | ---: | --- | --- |
| 回放真实网络矩阵（独立首跑） | 11 | OK (11 tests) 7.247s | `evidence/test-logs/d3-04-replay-device.log` |
| D3 跨页/任务中心/恢复/回放主回归（21 类，含上述 11 项） | **128** | **OK (128 tests)** 171.116s | `evidence/test-logs/d3-04-device-regression.log` |
| 恢复 UI（含新增窄屏大字）+ 真机截图证据 | **7** | **OK (7 tests)** 11.478s | `evidence/test-logs/d3-04-ui-evidence.log` |
| 补充跨页 UI（模板/全屏/导入/无障碍/重连） | **12** | **OK (12 tests)** 22.193s | `evidence/test-logs/d3-04-ui-supplement.log` |
| 导出/日志/验证器/门禁（Ue07 7、AiClipBatch 4、ExportJournal 9、ExportWakeLock 1、ExportArtifactVerifier 9、ExportCoordinatorGate 11） | **41** | **OK (41 tests)** 62.634s | `evidence/test-logs/d3-04-export-device.log` |
| 真实进程冻结 200s（`run_stop_freeze_recovery.sh 200`） | **1** | **OK (1 test)** 215.269s；`RELEASE02_TRUE_FREEZE_TIMEOUT_OK` | `evidence/test-logs/d3-04-freeze-recovery*.log` |

去重后本轮真机通过项合计：**187 项**（128 + 5 新增/证据 + 12 补充 + 41 导出 + 1 冻结）。

新增设备用例：

- `ReplayNetworkMatrixDeviceTest` 11 项（真实设备本地 HTTP 服务 + 真实 journal/分片/协调器）。
- `D3CrossPageUiTest.homeDynamicsHidesWithoutTasksAndShowsSingleTaskOnly` 1 项。
- `D3RecoveryUiTest.replayRecoveryActionsRemainReachableAtNarrowWidthAndFontScale2` 1 项。

本次主回归 21 类：

`D3CrossPageUiTest`、`TaskCenterScreenTest`、`TaskCenterBackNavigationTest`、`TaskCenterNavigationStateTest`、`TaskCenterNavigationDeviceTest`、`D3RecoveryUiTest`、`D3AiRecoveryUiTest`、`ExportHistoryScreenTest`、`Ux05WorksEvidenceTest`、`AiHomeIntegrationTest`、`VideoAssetPanelTest`、`ImportScreenTest`、`RenderTaskScreenTest`、`ProjectExportUiTest`、`D3TaskFoundationDeviceTest`、`ReplayResumeDeviceTest`、`SharedReplayDownloadDeviceTest`、`ReplayAssetReuseTest`、`AiWorkspaceScreenTest`、`AiPanelWorkflowTest`、`ReplayNetworkMatrixDeviceTest`。

## 4. 真实进程冻结证据（#129 / C4）

- 脚本：`docs/management/release-02/scripts/run_stop_freeze_recovery.sh 200`（通过 `run-as` 对测试应用自身进程发送 SIGSTOP/SIGCONT，200s < 实际 207s 无进展）。
- 结果：`instrument exit=0`、`OK (1 test)`。
- 关键日志：
  - `beforeFreeze=Working(stage=Encoding, ...)`
  - 终态 `Failed(kind=Timeout, message=导出长时间无进度（阶段 Encoding，进度 4%，已 207 秒无新进展），已安全停止，请重试。)`
  - `tempExists=false wakeLockStillHeld=false publishedCount=0`
  - 重试 `Saved(uri=content://media/external/video/media/118879, filename=幕刻_20261222_140603_289_a6e86f41.mp4)`，`readable=true`，`frames=90`、`actualFrames=90`、`durationDeltaUs=0`
- 设备设置恢复：脚本 trap 恢复 `stay_on_while_plugged_in` 与 `screen_off_timeout`，与本轮基线相同。

## 5. 真实导出媒体校验

- 本轮生成 19 个 MP4（UE07 8 + AI 片段 11），全部 `ffmpeg_decode=OK`、视频/音频 `backwards=0`、视频 `duplicates=0`、`black_segments_ge_0_1s=0`；详见 [media-verification.md](media-verification.md) 与 `evidence/media-verification/`。
- 历史强杀 3 个 MP4（11:50 批次）单独标注，不计入本轮数量。

## 6. 设备与环境

- 型号/系统：HUAWEI `NOH-AN00`，Android 12 / API 31，HarmonyOS 4.2.0.196。
- 屏幕：1344×2772 @560dpi（默认宽度约 384dp）。
- 测试前设置：`font_scale=1.0`、`stay_on_while_plugged_in=7`、`screen_off_timeout=2147483647`；测试后保持一致（见 `evidence/device/device-info.txt`）。
- 未修改用户已有项目/素材/作品；测试创建的夹具/证据文件已在测试内清理（截图保存在 MediaStore `Pictures/D3Evidence`，不删除用户文件）。

## 7. 日志与证据索引

- `evidence/test-logs/d3-04-device-regression.log`（128）
- `evidence/test-logs/d3-04-replay-device.log`（11 独立首跑）
- `evidence/test-logs/d3-04-ui-evidence.log`（7）
- `evidence/test-logs/d3-04-ui-supplement.log`（12）
- `evidence/test-logs/d3-04-export-device.log`（41）
- `evidence/test-logs/d3-04-freeze-recovery.instrument.log` / `.logcat` / `-run.log`
- `evidence/test-logs/d3-04-targeted-jvm.log`
- `evidence/media-verification/*.verify.txt` 与设备端元数据文本
- `evidence/screenshots/11–14*.png`
- `evidence/device/device-info.txt`

## Review Fix 01（PR #158 独立审核整改）实测结果

- 审核基线：`58529cd85ce384e2d2ef8ea2fe5d32e86945e033`；开发分支 `fix/d3-04-final-acceptance`。
- **JVM**：`./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain` → **147 类 / 1139 tests / 0 failures / 0 errors / 0 skipped**（原 1118 基线 + 新增 21：`ReplayDownloadCoordinatorStartFailureTest` 15、`EditorViewModelTest` 6）。日志 `evidence/review-fix-01/test-logs/jvm-full-tests.log`。
- **构建与 Lint**：`assembleDebug`、`assembleDebugAndroidTest` 成功；最终 `lintDebug` 0 errors / 155 warnings / 1 hint；`lintRelease` 0 errors / 153 warnings / 1 hint；本轮新增测试的配置宽度 Lint 警告已改用 `LocalWindowInfo` 消除；`ReplayDownloadCoordinator` API 31 类型判断改用类名避免 NewApi；本轮修改/新增文件无新增有效 Lint 警告（剩余为既有 `EditorViewModel:114 VisibleForTests`、Debug 既有 `DebugExportEngineReceiver ExportedReceiver`、`ReplayDownloadFiles:48 UsableSpace`）。日志 `evidence/review-fix-01/test-logs/final-gate.log`（首次构建曾因新增 API 31 类型引用触发 NewApi，已改为类名判断并复跑通过；失败日志未入库）。
- **真实 HLS 设备验收**：
  - `RealHlsMediaDeviceTest` 13/13 OK；
  - `RealHlsProcessDeathDeviceTest` H10 两阶段（stage2 `OK (1 test)`，stage1 由 `adb am force-stop` 真实强杀）；
  - 14 个真实 MP4 主机 `ffprobe`/`ffmpeg` 全量校验 PASS（13 个 1280×720@30/900 帧/30.037s + H14 导出 1280×480@30/150 帧/5.013s）；
  - 证据 `evidence/review-fix-01/real-hls/`。
- **新增 UI/权限/横屏/无障碍设备测试**：`D3ReviewFix390DpUiTest`（11）、`D3AccessibilityReviewTest`（5）、`D3LandscapeFixturesReviewTest`（1）、`D3PermissionAccessReviewTest`（3）、`D3OrientationDeviceTest`（1）共 **21 项 OK (21 tests)**；日志 `evidence/review-fix-01/device/ui-review-fix-tests.log`。
- **既有设备回归**：`ReplayNetworkMatrixDeviceTest`、`ReplayResumeDeviceTest`、`ReplayAssetReuseTest`、`D3RecoveryUiTest`、`D3CrossPageUiTest`、`TaskCenterScreenTest`、`TaskCenterNavigationStateTest`、`TaskCenterNavigationDeviceTest`、`ExportCoordinatorGateTest`、`ExportCoordinatorEngineTest` 共 63 项；批跑中 `ExportCoordinatorEngineTest` 10 项因同一 instrumentation 进程先前 MainActivity 场景遗留 host attached/未 resumed 被前台门禁拒绝，单独在新进程复跑 `ExportCoordinatorEngineTest` **OK (14 tests)**，其余 53 项批跑通过；无代码缺陷。日志 `evidence/review-fix-01/device/existing-device-regression.log`、`export-coordinator-engine-alone.log`。
- **Python 后端隔离验证**：Python 3.12.12 / 后端 `c3fc00c`；`pytest -q` **775 passed / 3 skipped / 0 failed**（118.07s）；隔离 AI01–AI20 矩阵 **21 行 PASS**；真实供应商调用 0、真实付费 0 元。日志 `evidence/review-fix-01/backend-isolated/`。
- **安全与清理**：测试结束恢复 Debug Provider 授权状态、清空测试创建的素材/任务/临时记录；设备退出分屏并恢复竖屏/字体 1.0；未修改正式应用/其他应用权限；未上传用户真实素材；未产生真实计费。
- **Git 检查**：`git diff --check` / `git diff --cached --check` / 提交后 `git diff --check origin/main...HEAD` 见提交记录（最终提交后执行）。
