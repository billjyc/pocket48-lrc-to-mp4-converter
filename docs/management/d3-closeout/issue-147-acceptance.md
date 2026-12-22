# Issue #147 [D3-03] 前台导出进度页和取消交互 — 验收报告

- 基线：`origin/main` `71b782b`（包含 PR #144 / #154 / #155）
- 分支：`fix/d3-02-export-stability-closeout`
- 真机：HUAWEI NOH-AN00 / Android 12 / API 31 / HarmonyOS 4.2.0.196（EmotionUI_14.2.0）
- 结论：**满足关闭条件（PASS）**；真机人工权限弹窗/分屏专项已明确记录为 NOT TESTED（见下表）。

## 1. Issue #147 原始验收条件逐项对照

| 验收条件 | 实现情况 | 测试方法 | 实际结果 | 证据路径 | 状态 |
| --- | --- | --- | --- | --- | --- |
| 四种导出全程常亮，无首页、任务中心、收起或遮罩穿透入口 | `KeepScreenOn` 覆盖单次/合并、项目批量面板、AI 队列；单次运行中移除返回首页；批量运行中隐藏关闭/返回、遮罩点击无效并锁定顶部返回/规格/导出/底部面板；作品页任务中心入口由 `exportBusy` 禁用；AI 队列运行中禁用打开/分享并拦截返回 | Compose：`RenderTaskScreenTest`（keepScreenOn 进入/退出恢复、运行中无返回首页）、`ProjectExportUiTest.runningBatchSheetBlocksScrimDismissAndRequiresCancelConfirmationOnce`、`AiWorkspaceScreenTest.activeBatchQueueShowsForegroundNoticeAndRequiresCancelConfirmationOnBackAndCancel`、`ExportHistoryScreenTest.taskCenterEntryIsVisibleEvenWhenWorksIsEmptyAndDisabledDuringExport`；真机截图 | 全部通过；常亮进入时开启、离开/终态恢复；遮罩/返回/顶部按钮均无法绕过运行锁定；任务中心入口运行中禁用 | `evidence/test-logs/d3-ui-final.log`、`evidence/screenshots/01~05` | PASS |
| 系统返回与取消都需确认，可继续导出；停止等回执，批量保留成功项 | 统一 `ExportCancelDialog`；系统返回、顶部返回、取消按钮均只打开确认；确认后设置本地取消标记、按钮切换“正在停止导出…”并禁用，直到真实终态；批量取消提示“已保存的片段会保留”，已成功项保留结果入口 | Compose：`RenderTaskScreenTest.runningExportBlocksHomeAndCancelRequiresConfirmationThenWaitsForStop`、`finalizingAndSavingStagesKeepCancelConfirmationAndOldCancelStateDoesNotLeak`、`ProjectExportUiTest`、`AiWorkspaceScreenTest`；JVM：`ProjectExportCoordinatorTest.cancelStopsRemainingItemsAndLateTaskIdIsCancelled`、`AiClipExportCoordinatorTest.cancelStopsCurrentClipAndMarksRemainingCancelled`；设备：`ExportCoordinatorEngineTest.cancelReachesTerminalStateWithinBudget`、`Ue07ProjectExportDeviceTest.cancellingConcatCleansIncompleteFileAndDoesNotPublish`、`AiClipBatchExportDeviceTest.cancelStopsCurrentClipAndMarksRemainingCancelledWithoutPublishing` | 通过；取消到真实终态 ≤3s；批量/合并取消无残片、不发布会半成品；成功项保留 | `evidence/test-logs/d3-ui-final.log`、`d3-engine.log`、`d3-ue07.log`、`d3-aibatch.log` | PASS |
| Compose 覆盖旋转、权限回调、取消竞态、回前台核对和终态释放常亮 | 会话区分临时失焦与系统撤销；进度界面 ready 按任务身份清理/重报；取消确认期间临时失焦不撤销运行；权限返回时重新检查前台（并修复窗口焦点尚未恢复导致误拒绝）；旧任务终态后新任务不继承取消状态 | Compose：`RenderTaskScreenTest`（终态释放常亮、Finalizing/Saving 取消、旧任务取消不污染新任务）；JVM：`ExportForegroundSessionTest`（旋转/配置重建、临时失焦挂起、后台/锁屏撤销、权限回调失焦、旧运行隔离）、`EditorViewModelTest`（权限返回后台不提交 / 焦点未恢复仍提交）；真机：`D3TaskFoundationDeviceTest.mainActivityLifecycleBindsForegroundSessionAndRecreationKeepsRun`（Activity recreate 保持运行身份）；权限弹窗真实 UI 流程见 §2 说明 | JVM/Compose/设备 Activity 重建均通过；权限回调在 JVM 验证，真机手动权限弹窗未单独复测 | `evidence/test-logs/d3-ui-final.log`、`jvm-unit-test-summary.txt` | PASS（真机人工权限弹窗 UI：NOT TESTED） |
| 禁止自动恢复编码或导出 | 未新增任何自动恢复/自动重新导出路径；中断后仅提示手动重试，已发布作品按既有对账保留 | 代码审查 + JVM：`ExportForegroundSessionTest`、`ProjectExportCoordinatorTest`、`AiClipExportCoordinatorTest`；设备脚本仅显式手动重试 | 通过；中断后不自动重编/自动重试 | `integration-review.md`、`evidence/test-logs/jvm-unit-test-summary.txt` | PASS |

## 2. 专项 A — 四种导出路径核验

| 路径 | 前台提示与准入 | 运行锁定 / 常亮 | 取消与保留 | 真机/媒体验证 | 状态 |
| --- | --- | --- | --- | --- | --- |
| 普通单次导出 | 单次确认弹窗、统一导出设置、进度页均展示 `d3_export_foreground_notice`；权限与进度页可见后才编码 | `KeepScreenOn`；运行中无返回首页；顶部/系统返回转取消确认 | 确认取消后禁用重复取消并等待真实终态；无自动重启 | 30s 720p30、3m 1080p30 合成+原声、10m 1080p30 真机导出成功；ffprobe/ffmpeg 全量校验通过 | PASS |
| 多片段合并导出 | 合并确认页展示前台提示；进入单次进度页 | 同单次 | 取消后临时文件清理、不发布半成品；失败后按原参数重试出单文件 | `Ue07ProjectExportDeviceTest` 合并取消清理、合并失败重试、`ProjectExportUiTest` 合并确认 | PASS |
| 多片段分别导出 | 设置/批量面板展示前台提示；进度面板可见后编码 | 面板 `KeepScreenOn`；遮罩/关闭/返回锁定；顶部/底栏禁用 | 取消确认保留已保存片段；停止后打开成片可用；逐项失败重试不重复导出 | `Ue07ProjectExportDeviceTest.separateBatchExportsManualAndAiClipsWithNegativeOffsetAsIndependentFiles`、`ProjectExportUiTest`（含新增 `stoppedBatchAfterCancelKeepsSucceededItemOpenEnabledAndShowsCancelledItems`） | PASS |
| AI 片段批量导出 | 确认页与队列页前台提示；队列页可见后编码 | 队列 `KeepScreenOn`；返回/取消确认；运行中禁用打开/分享/导入剪映 | 取消只派发一次并禁用重复取消；失败项可单独重试，已成功片段 URI 不变、不重复发布 | `AiWorkspaceScreenTest`（27）、`AiClipBatchExportDeviceTest`（4）、`AiClipRecoveryDeviceTest` 两阶段强杀恢复 | PASS |

说明：单次导出在完整区间场景下直接进入进度准备页并立即展示前台提示，编码在“进度页可见 + 交互前台”前不会开始；非完整区间仍有导出确认弹窗展示同一提示。

## 3. 专项 A2 — 生命周期与竞态

| 场景 | 覆盖层 | 实际结果 | 状态 |
| --- | --- | --- | --- |
| 编码期间横竖屏旋转 / Activity 重建 | JVM `ExportForegroundSessionTest`；真机 `D3TaskFoundationDeviceTest` Activity recreate | 运行身份保持、不撤销、不重启编码；新界面重新上报进度就绪 | PASS |
| 运行期间权限弹窗及权限回调 | JVM `ExportForegroundSessionTest`、`EditorViewModelTest`（后台拒绝、焦点未恢复仍提交） | 权限弹窗失焦仅挂起等待，不记取消；返回后台不提交；焦点未恢复仍可提交但编码等待焦点 | PASS（JVM；真机人工权限弹窗 NOT TESTED） |
| 取消确认框造成临时失焦 | JVM 会话挂起/恢复；Compose 取消对话框；协调器临时挂起期间卡死检测刷新 | 不记停止原因、不误判卡死、继续后可恢复 | PASS（JVM/Compose；连续失焦 180s 真机场景 NOT TESTED） |
| 分屏及临时失焦恢复 | JVM `ExportForegroundSessionTest`（window focus false/true 挂起与恢复） | 恢复后继续；系统撤销才中断 | PASS（JVM；真机分屏 NOT TESTED） |
| Home 键切后台 | 真机 `10m1080p30_background_home` 场景 | 1.4s 内 `Interrupted`、日志 interrupted、临时文件清理、WakeLock 释放、publishedCount=0；回前台重试成功 | PASS |
| 锁屏 / 熄屏及重新解锁 | 真机 `Release02FreezeRecoveryDeviceTest`（熄屏保持 301s 后唤醒） | 熄屏撤销前台资格并安全中断 `Interrupted`，无半成品、WakeLock 释放；唤醒后重试成功并可读 | PASS |
| 编码初始化期间取消 | Compose 准备/初始化阶段取消；JVM `AiClipExportCoordinatorTest.cancelBeforeSubmit...`、`ProjectExportCoordinatorTest.cancelDuringAssetVerification...` | 不提交/不发布、无残留临时文件 | PASS |
| 编码即将结束 / Finalizing / Saving 阶段取消 | Compose `RenderTaskScreenTest` Finalizing/Saving 确认与回执；设备 `ExportCoordinatorEngineTest.cancelReachesTerminalStateWithinBudget` | 取消仍走确认与真实终态，不提前退出；取消 ≤3s | PASS（Saving 阶段精确时点注入 NOT TESTED） |
| 批量任务切换下一项时取消 | JVM `ProjectExportCoordinatorTest.cancelDuringSubmitSuspensionCancelsLateTaskAndDoesNotPublish`、`cancelStopsRemainingItems...`；`AiClipExportCoordinatorTest.cancelDuringSubmitWindow...` | 晚到的任务 ID 被取消，后续项不启动，已成功项保留 | PASS（JVM） |
| 快速连续点击取消及重试 | Compose 取消按钮确认后禁用；JVM `AiClipExportCoordinatorTest.rapidDoubleRetryCreatesSingleWorkerAndRejectedRetryDoesNotAutoRunAfterRestart`、`ProjectExportCoordinatorTest` 重复恢复/重试幂等 | 单次取消/单 worker，无重复任务、无重复发布 | PASS |
| 旧任务回调迟到 / 新任务已经开始 | JVM `ExportForegroundSessionTest.userCancelledAndSystemInterruptionAreDistinctAndOldRunCannotAffectNewRun`、`staleProgressReadyFromFinishedRunCannotAdmitNextRun`；`ProjectExportCoordinatorTest.staleBatchCancelAndRetryCallbacksDoNotAffectNewBatch`；Compose 旧取消状态不污染新任务 | 旧 runId 回调无法撤销/覆盖新运行 | PASS |

## 4. 结论

Issue #147 的原始验收条件均有对应实现与自动化/真机证据；未发现未解决的前台导出交互缺陷。真机人工权限弹窗与分屏操作未在本轮单独执行，已在 `remaining-issues.md` 中记为 NOT TESTED（已有 JVM/Activity 生命周期层验证），不将其表述为真机人工通过。
