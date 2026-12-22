# 专项 C：前台导出生命周期与稳定性验收

- 设备：HUAWEI NOH-AN00 / Android 12 / API 31 / HarmonyOS 4.2.0.196
- 本轮真机执行：
  - 导出批次 41 项全部通过：`Ue07ProjectExportDeviceTest`(7)、`AiClipBatchExportDeviceTest`(4)、`ExportJournalTest`(9)、`ExportWakeLockDeviceTest`(1)、`ExportArtifactVerifierTest`(9)、`ExportCoordinatorGateTest`(11)（`evidence/test-logs/d3-04-export-device.log`）。
  - 真实进程冻结脚本：`docs/management/release-02/scripts/run_stop_freeze_recovery.sh 200` → `Release02FreezeRecoveryDeviceTest#frozenProcessWhileForegroundTimesOutSafelyAndAllowsRetry` **OK (1 test)**，真实 SIGSTOP 200s（`evidence/test-logs/d3-04-freeze-recovery*.log`）。
  - 媒体质量见 [media-verification.md](media-verification.md)（19 个本轮 MP4 全量解码 OK）。
- 历史基线证据（非本轮重跑，已标注）：`Release02ExportStabilityDeviceTest`（30s/3m/10m/30m 长视频前台矩阵）、`Release02FreezeRecoveryDeviceTest#frozenScreenOffExportFailsSafelyAndAllowsRetry`、`AiClipRecoveryDeviceTest` 进程强杀恢复、`ExportCoordinatorEngineTest` Legacy/Media3 引擎切换。
- 本轮未修改任何导出编码引擎、前台会话门禁、发布对账或签名/applicationId/发布配置。

## C1 四类导出与实际编码路径

| 导出类型 | 本轮验证 | 结果 |
| --- | --- | --- |
| 普通单次导出 | `Ue07ProjectExportDeviceTest`（原片/纯弹幕单次导出、合并/分别）、`ExportJournalTest`、`ExportCoordinatorGateTest` | PASS |
| 多片段合并导出 | `Ue07ProjectExportDeviceTest.concatenatedComposition720p30...`、`nonFrameAlignedConcat...`、`longVideoMidAndTailClips...`、`mergeFailureThenRetry...`；产物 `01/05/06/08` ffprobe/ffmpeg 校验 | PASS |
| 多片段分别导出 | `Ue07ProjectExportDeviceTest.separateBatchExportsManualAndAiClipsWithNegativeOffsetAsIndependentFiles`（独立文件、阴性偏移、独立发布）；`ProjectExportCoordinatorTest` 全量 JVM | PASS |
| AI 片段批量导出 | `AiClipBatchExportDeviceTest`（3 片段串行、重名唯一、部分失败仅重试失败段、取消不发布）4 项；产物 `aiclip-*` 全量解码 | PASS |

| 编码路径 | 覆盖 | 结果 |
| --- | --- | --- |
| Media3 | 本轮真实导出路径；冻结日志 `encoderCapture ... source=media3 ... actualVideo=OMX.hisi.video.encoder.avc`；Ue07/AiClipBatch 全部产物 | PASS |
| Legacy | 既有 `ExportCoordinatorEngineTest` Legacy 用例与 `ExportEngineSwitch` 测试（历史设备基线）；本批未改动引擎选择逻辑 | PASS（历史） |
| 纯弹幕视频 | Ue07 `sourceOnly1080p30AndPureDanmu720p30ExportRealFiles`（无音轨纯弹幕 720p30）；冻结重试产物 `audio=PureDanmu` | PASS |
| 带原声视频合成 | Ue07 合并/分别/原片产物含 AAC 音轨，尾音视频轨差 ≤ 18.6ms；冻结日志 `audio=PureDanmu` 为纯弹幕重试场景 | PASS |

## C2 前台生命周期矩阵

| 事件 | 验证层级与结果 | 证据 |
| --- | --- | --- |
| 正常前台完成 | PASS（真机） | Ue07/AiClipBatch 全部；冻结测试重试后 `stage=Done`、发布 URI 可读 |
| 系统返回 / 顶部返回 | PASS（真机 Compose + JVM） | `RenderTaskScreenTest`、`ProjectExportUiTest`；`ExportForegroundSessionTest`；返回进入取消确认，不直接离开 |
| 取消后选择继续 | PASS（真机 Compose） | `RenderTaskScreenTest` 取消确认弹窗“继续导出” |
| 确认取消 | PASS（真机 Compose/JVM） | `RenderTaskScreenTest`、`Ue07 cancellingConcatCleansIncompleteFileAndDoesNotPublish`、`ProjectExportCoordinatorTest.cancelStopsRemainingItems...` |
| 连续点击取消 | PASS（Compose/JVM） | 取消按钮确认后禁用/“正在停止导出…”；`EditorViewModelTest` 重复取消去重、`ProjectExportCoordinatorTest` 重复取消幂等 |
| 权限弹窗及权限回调 | PASS（JVM）；真机真实弹窗点击 NOT TESTED | `ExportForegroundSessionTest.nonForegroundAndMissingPermissionDenyStart`、`EditorViewModelTest` 权限等待/迟到回调用例；真机系统弹窗人工点击未本次注入 |
| 横竖屏旋转 / 配置重建 | PASS（重建：真机 + JVM） | `D3TaskFoundationDeviceTest.mainActivityLifecycleBindsForegroundSessionAndRecreationKeepsRun`；`ExportForegroundSessionTest` 旋转保留同一 runId；本轮新增页面横屏布局见 E（NOT TESTED） |
| Home 键切后台 / 切换其他应用 | PASS（JVM + 历史设备） | `ExportForegroundSessionTest.permissionDialogPause...BackgroundRevokesIt`、`ProjectExportCoordinatorTest.systemInterruptionStopsQueue...`；历史 `Release02ExportStabilityDeviceTest` 后台矩阵（本轮未重复界面切出） |
| 锁屏 / 熄屏 | PASS（JVM + 历史设备） | `ExportForegroundSessionTest.screenOffAndLockRevoke...`；历史 `Release02FreezeRecoveryDeviceTest#frozenScreenOff...` 与冻结矩阵（本轮未重跑熄屏脚本） |
| 分屏临时失焦 / 弹窗导致临时失焦 | PASS（JVM 可控时钟）；真机分屏 NOT TESTED | `ExportForegroundSessionTest.admissionWaitsForTemporaryFocusLoss...`、`ExportStallDetectorTest` |
| 进程被系统终止 / App 重启恢复 | PASS（本轮真实进程冻结脚本；历史强杀恢复） | `d3-04-freeze-recovery.instrument.log`：真实进程冻结 200s 后 `Failed(kind=Timeout)`、不自动续编、临时文件清理、可手动重试；`AiClipRecoveryDeviceTest` 历史强杀恢复 |
| 权限齐备且进度页就绪后才允许编码 | PASS（JVM） | `ExportForegroundSessionTest.encodingWaitsForProgressUiReadyAndForeground`；`EditorScreen` 上报 progressSurfaceKey |
| 运行中屏幕常亮 | PASS（真机） | `ExportWakeLockDeviceTest` 本轮通过；冻结日志 `wakeLockAcquired`/`wakeLockReleased held=false` |
| 运行中禁止导航离开/启动第二个导出 | PASS（真机 Compose + JVM） | `RenderTaskScreenTest`、`ProjectExportUiTest`、`ExportForegroundSessionTest`（`Busy` 拒绝）、`ProjectExportCoordinatorTest` 跨项目运行拒绝 |
| 用户取消与系统中断区分 | PASS（JVM） | `ExportForegroundSessionTest.userCancelledAndSystemInterruptionAreDistinct...`、`ProjectExportCoordinatorTest.systemInterruptionStopsQueue...`、`ExportServiceTerminalTest` |
| 重启后不自动重新编码 | PASS（本轮冻结脚本 + 历史） | 冻结脚本终态 `Failed(Timeout)`，未自动续跑；重试需测试显式调用 |
| 终态释放 WakeLock 和屏幕常亮 | PASS（本轮真机） | 冻结日志 `wakeLockReleased ... held=false`、FGS `stop`；`ExportWakeLockDeviceTest` |
| 已发布文件完整 / 未完成临时文件清理 | PASS（本轮真机） | 冻结日志 `publishedCount=0 tempExists=false readable=true`（重试产物 `Saved`）；Ue07 取消报告；见媒体校验 |
| 用户可手动重试 | PASS（本轮真机） | 冻结脚本重试后 `Saved`，`expectedFrames=90 actualFrames=90` 产物可读 |

## C3 关键阶段异常注入与发布临界点

| 阶段/临界点 | 验证与结果 | 证据 |
| --- | --- | --- |
| Preparing | PASS | `ProjectExportCoordinatorTest.persistentBindingFailureBeforeSubmitProducesNoExport`、`ExportCoordinatorGateTest`；`ExportForegroundSessionTest` 准入等待 |
| Initializing | PASS | `ExportCoordinatorGateTest` 编码器/规格门禁；`Ue07` 失败注入重试；冻结日志阶段序列 |
| Encoding | PASS | 本轮冻结真实中断、Ue07/AiClipBatch 取消/失败、`ExportCoordinatorEngineTest` 历史取消预算 |
| Finalizing | PASS（JVM + 历史设备修复） | `ExportStallDetectorTest`、`ProjectExportCoordinatorTest` 发布前对账；历史修复 `04681fa`（Finalizing 进度上报防误杀）+ 既有 Release-02 设备测试 |
| Saving | PASS（JVM + 历史设备） | `ProjectExportCoordinatorTest.terminalPersistFailureKeepsPublishedSuccessTraceableWithoutDuplicate`、`ExportServiceTerminalTest`、`ExportCoordinatorGateTest` |
| MediaStore 发布提交点（发布前/写入中/提交成功未写 Journal） | PASS（JVM + 设备） | `ProjectExportCoordinatorTest.restorePublishedTaskWithoutBatchSuccessRecordMapsSucceededWithoutDuplicate`、`journalReadFailureAfterPublishBlocksRetry...`、`temporaryJournalUnreadableThenRecoveredByRestoreMapsSucceededWithoutNewExport`、`ExportJournalTest` |
| Journal 持久化失败 / 损坏 | PASS | `ProjectExportCoordinatorTest.underlyingTerminalWriteFailureKeepsUnknownStateNotRetryable`、`restoreOnlyRetriesDefinitelyUnsuccessfulItemsAndIsIdempotent`、`ExportJournalTest` 损坏区分 |
| 批量任务切换下一项 | PASS | `ProjectExportCoordinatorTest.systemInterruptionStopsQueueKeepsPublishedItemAndBlocksNextItem`、`separateBatchExportsInOrder...`、`criticalPersistFailureOnSecondItemStopsBeforeSubmit...`、`AiClipBatchExportDeviceTest` 串行/部分失败 |
| 发布前中断 / 文件写入中断 | PASS | `ProjectExportCoordinatorTest.confirmedNotPublishedTaskRemainsRetryable`、`Ue07 cancellingConcat...`、`AiClipBatch` 取消用例 |
| 未知状态 Unknown 重启 / 多次恢复对账 | PASS | `ProjectExportCoordinatorTest.repeatedRestoreAndRetryDoNotRepublishPublishedWork`、`restoreOnlyRetries...`、`TaskActionRulesTest` 禁止未知重试、`TaskCenterDataSourcesTest` |
| 已保存结果不重复发布 / 部分成功不重复生成成功项 / 批次只重试允许项 | PASS | `ProjectExportCoordinatorTest` / `AiClipExportCoordinatorTest` / `AiClipBatchExportDeviceTest.partialFailureDoesNotBlockRemainingClipsAndRetryOnlyExportsFailedClip` |
| 不出现长期进行中状态 | PASS | `ExportServiceTerminalTest`、本轮冻结超时 `Failed(Timeout)`、`ExportForegroundSessionTest` |

## C4 #129 HarmonyOS 协同回归（PR #154/#156/#157 合并后）

| 场景 | 结果 | 证据/层级 |
| --- | --- | --- |
| 1. 正常长视频前台导出 | PASS（历史长视频基线 + 本轮常规真实导出） | 历史 `Release02ExportStabilityDeviceTest` 30s/3m/10m/30m 矩阵；本轮 Ue07/AiClipBatch 全量真实导出通过（未重跑 10m/30m） |
| 2. 编码期间 Home 键切后台 | PASS（JVM + 历史设备） | `ExportForegroundSessionTest` + 历史矩阵；本轮未重复真实 Home 键注入 |
| 3. 编码期间锁屏 | PASS（JVM + 历史设备） | `ExportForegroundSessionTest.screenOffAndLockRevoke...` + 历史熄屏矩阵 |
| 4. 熄屏超过 180 秒后恢复 | PASS（历史） | 历史 `run_freeze_recovery.sh` 300s 证据；本轮未重跑 |
| 5. 真实进程冻结超过 180 秒后恢复 | **PASS（本轮真实执行）** | `run_stop_freeze_recovery.sh 200`：SIGSTOP 200s，watchdog 判定“阶段 Encoding 进度 4%，已 207 秒无新进展”，终态 `Failed(kind=Timeout)`，`tempExists=false`、`wakeLockStillHeld=false`、`publishedCount=0`；随后显式重试 `Saved` 且 90 帧校验通过 |
| 6. 临时失焦超过 180 秒后恢复 | PASS（JVM/可控时钟） | `ExportForegroundSessionTest.admissionWaitsForTemporaryFocusLoss...`、`ExportStallDetectorTest`；未做真机 180s 人工保持弹窗 |
| 7. 临时失焦期间 Finalizing 真实卡死 | PASS（JVM + 历史设备修复） | `ExportStallDetectorTest`、历史 `04681fa` 与 Release-02 设备证据；本轮未重新注入该阶段真机卡死 |
| 8. 临时失焦期间 Saving 真实卡死 | PASS（JVM + 历史设备） | `ExportStallDetectorTest`/`ExportServiceTerminalTest` + 历史设备证据 |
| 9. 中断后用户手动重试 | PASS（本轮真机） | 冻结脚本 `retrySaved=Saved(...)`、`readable=true`、`frames=90` |
| 10. WakeLock、前台服务及临时文件释放核验 | PASS（本轮真机） | 冻结日志 `ExportWakeLock wakeLockReleased ... held=false`、FGS `stop`、`tempExists=false`；`ExportWakeLockDeviceTest`（本轮）、`ExportJournalTest`（本轮） |

特别确认：

| 要求 | 结果 | 依据 |
| --- | --- | --- |
| watchdog 仅在当前任务实际等待准入时暂停相应无进展计时 | PASS（JVM 回归） | `ExportStallDetectorTest`、`ExportForegroundSessionTest`、PR #156 修复逻辑未改动 |
| 单纯窗口失焦不得掩盖真实卡死 | PASS | `ExportStallDetectorTest` 临时失焦超时判定；本轮真实进程冻结不被前台状态掩盖 |
| 系统中断不得误标为用户取消 | PASS（JVM） | `ExportForegroundSessionTest.userCancelledAndSystemInterruptionAreDistinct...`、`ExportServiceTerminalTest`、`ProjectExportCoordinatorTest` |
| 真正的冻结超时可安全失败并手动重试 | PASS（本轮真机） | 场景 5/9 |
| 正常长时间解码校验不会被误杀 | PASS（历史 + 本轮验证器用例） | `ExportArtifactVerifierTest` 9 项本轮通过（含 decodeTimeout/cancellation）；历史长视频 10m/30m 通过；Finalizing 进度上报修复保留 |
