# 导出异常检测与恢复报告

设备：HUAWEI NOH-AN00 / Android 12 / API 31（HarmonyOS 4.2）；Debug 测试包 `com.pockt48.lrc_to_cc_video.debug`。

## 1. 导出状态机核对

项目现有模型（`domain/model/ExportState.kt`、`ExportFailure.kt`）已覆盖任务要求的全部语义，本轮未修改枚举、未扩大状态数量：

| 需求状态 | 现有模型 | 说明 |
|---|---|---|
| 等待中 | `Working(stage=Waiting)` | 已提交，等待 ExportService 接手 |
| 准备中 | `Working(stage=Preparing/Initializing)` | 校验参数、准备临时文件、初始化编解码器 |
| 编码中 / 合成中 | `Working(stage=Encoding)` | 逐帧编码/合成/封装，进度单调 |
| 文件发布中 | `Working(stage=Finalizing/Saving)` | 核对轨道/时长/解码校验 → 写入相册 |
| 已完成 | `Saved(id, uri, filename, background, audio)` | 成功封装并发布后才进入 |
| 已取消 | `Cancelled(id)` | 用户取消/通知取消 |
| 已中断 | `Interrupted(id)` | 进程死亡/重启后由 `restore()` 标记 |
| 可重试失败 | `Failed(kind)`：`StorageFull` / `AssetMissing` / `Permission` / `Timeout` / `Internal` / `Unknown` | `retryable=true`；UI 提供重试 |
| 不可重试失败 | `Failed(kind)`：`UnsupportedFormat` / `Encoder` | `retryable=false`，同参数重试无意义 |

对账结果 `ExportTaskReconciliation` 区分 `Published` / `NotPublished` / `Unknown`，无法确认是否已发布时保持 `Unknown`，不自动开放重试也不清理日志，避免重复发布或覆盖作品。

## 2. 卡死检测与诊断

实现与行为详见 [background-export-report.md](background-export-report.md) 第 4 节；本轮新增：

- `ExportStallDetector` / `ExportDiagnosticsStore`：10 秒心跳、默认 180 秒阈值；无进度且文件不增长或心跳 gap 超阈值才判定卡死；结构化诊断不含用户敏感内容；持久化 `last_export_diagnostics.json`。
- `ExportCoordinator` watchdog：判定卡死后取消编码协程并记为 `stalled`，由 `ExportService` 转为 `Failed(kind=Timeout, message="导出长时间无进度…请重试")`，清理临时文件、不发布半成品、释放 WakeLock/FGS。
- JVM 测试 `ExportStallDetectorTest`：8/8 PASS（含慢速导出 360s 不误杀、无进度但输出增长 600s 不误杀、无进度无增长 180s 判定、阶段推进重置、冻结 gap 检测、Finalizing 校验进展防误杀与真卡死判定、诊断字段与可操作错误文案、生产阈值 ≥180s）。
- 真机 5 分钟熄屏冻结恢复：`Failed(Timeout)`、`tempExists=false`、`wakeLockStillHeld=false`、journal 非 `saved`、短导出重试 `Saved` 且可读（PASS，证据见 [evidence/freeze-recovery.txt](evidence/freeze-recovery.txt)）。

## 3. 进程死亡与重启恢复

### 3.1 真机强杀恢复（Phase105，主导出链路）

测试 `Phase105ExportKillRecoveryDeviceTest` 分两阶段（adb 显式参数）：

1. 阶段 1：提交 120 秒 Media3 导出，进入 `Encoding` 且进度 ≥3% 后 `Process.killProcess` 强杀整个应用进程（含 ExportService 与测试进程）。
2. 阶段 2：全新进程调用生产 `ExportRepository.restore()`。

结果：**PASS**（阶段 2 `OK (1 test)`，耗时 2.235s）。证据 [evidence/process-kill-recovery.txt](evidence/process-kill-recovery.txt)：

```text
killedTaskId=20261222-012451-221-fdf7b321-c9c6-4f92-9928-c8fb0d7e5fe9
restoredState=Interrupted(id=20261222-012451-221-fdf7b321-c9c6-4f92-9928-c8fb0d7e5fe9)
subsequentExport=Saved(id=20261222-012459-196-8954c407-3a1f-4ef1-8b4d-89dc449f19e8, ... filename=幕刻_20261222_012459_196_8954c407.mp4, background=Green, audio=PureDanmu)
uriReadable=true
```

等价验证：恢复后重复 `restore()` 幂等；被强杀任务不发布半成品、不冒充成功；随后新导出成功并可从相册读取。

### 3.1b 设备整机重启恢复（Phase105 reboot 变体）

脚本 [scripts/run_reboot_recovery.sh](scripts/run_reboot_recovery.sh)：提交 120 秒真实导出，阶段 1 写入 handoff 后立即执行 `adb reboot`（编码中途整机重启），等待开机完成后执行阶段 2 恢复。

结果：**PASS**（阶段 2 `OK (1 test)`，耗时 2.134s）。证据 [evidence/reboot-recovery.txt](evidence/reboot-recovery.txt)、[evidence/reboot-recovery.phase2.log](evidence/reboot-recovery.phase2.log)：

```text
killedTaskId=20261222-015606-231-9409d0c0-03f8-45c0-8573-4031484b10dd
restoredState=Interrupted(id=20261222-015606-231-9409d0c0-03f8-45c0-8573-4031484b10dd)
subsequentExport=Saved(id=20261222-015656-210-8a579f47-fe62-41e9-8c83-c5aa7cd1acd1, ... filename=幕刻_20261222_015656_210_8a579f47.mp4)
uriReadable=true
```

### 3.2 AI 片段批量导出进程死亡恢复

测试 `AiClipRecoveryDeviceTest`（3 片段串行批量，阶段 1 在第 1 段成功、第 2 段 `Running` 时强杀进程；阶段 2 全新进程恢复并 `retry(null)`）：

结果：**PASS**（阶段 2 `OK (1 test)`，耗时 6.427s）。证据 [evidence/ai-clip-kill-recovery.txt](evidence/ai-clip-kill-recovery.txt)：

```text
afterRestore:
恢复第一段 range=[9000,12000) status=Succeeded ... uri=content://media/external/video/media/118691 retryable=false
恢复第二段 range=[15000,20000) status=Failed ... retryable=true message=上次导出被中断，可重试
恢复第三段 range=[21000,24000) status=Pending ... retryable=true
afterRetry:
第一段 status=Succeeded（URI 与阶段 1 完全一致，未重复导出）
第二段 status=Succeeded durationMs=5016
第三段 status=Succeeded durationMs=3000
```

测试断言：恢复阶段不重复导出已成功片段（`publishedCount == 1`、URI 不变）；仅重试未完成片段；最终 3 个独立文件、文件名唯一、均含音轨 960×540、时长符合片段范围。

### 3.3 其余恢复相关设备测试（本轮复跑）

| 测试类 | 用例数 | 结果 |
|---|---:|---|
| `ExportCoordinatorEngineTest#restoreMarksActiveRecordAsInterrupted` | 1 | PASS：journal `active` 记录恢复为 `Interrupted` |
| `ExportCoordinatorEngineTest#restoreDeletesPendingGalleryRecordLeftByKilledProcess` | 1 | PASS：清理被杀进程遗留的 `IS_PENDING=1` 相册记录 |
| `ExportJournalTest` | 8 | PASS：engine/mode/批量记录读写、旧记录回落、按任务 ID 回查 |
| `ExportCoordinatorGateTest` | 11 | PASS：并发/取消租约/回滚不串任务日志、校验失败不发布不留临时文件 |
| `ExportArtifactVerifierTest` | 9 | PASS：容器/帧数/解码校验、损坏文件 fail-closed、取消清理、Finalizing 校验进展回调 >0 |
| `Phase105MediaSpecsDeviceTest` | 1 | PASS：竖屏 720×1280@30 60 帧、PTS 0/1.967s、无残留 |
| `ExportCoordinatorEngineTest`（恢复/取消/重复提交/缺失素材 6 用例组合） | 6 | PASS：`OK (6 tests)`，11.2s 干净退出 |

> 说明：`ExportCoordinatorEngineTest` 上述 6 用例组合在首次运行后曾出现 instrumentation 进程未自行退出的环境性挂起；在保持屏幕唤醒/主界面可见后复测两次均 `OK (6 tests)` 干净退出，未修改生产服务逻辑。

### 3.4 历史/自动化覆盖（既有实现，本轮回归执行）

- `ExportCoordinatorEngineTest` 相关逻辑在既有 phase-10.5 报告中有完整覆盖；本轮通过 JVM 994 用例与设备 Gate/Verifier/Journal 与 EngineTest 6 用例组合回归确认未破坏。
- 取消/重试/幂等不重复发布：`ProjectExportCoordinatorTest`（`restorePublishedTaskWithoutBatchSuccessRecordMapsSucceededWithoutDuplicate`、`restoredOnlyRetriesDefinitelyUnsuccessfulItemsAndIsIdempotent`、`repeatedRestoreAndRetryDoNotRepublishPublishedWork` 等）、`AiClipExportCoordinatorTest`（`restoreReconcilesInterruptedClipsPersistsAndIsolatesAccounts`、`resumePendingAndRetryInterruptedOnlySubmitsUnfinishedClips`）。
- 重启/强停策略：编码器不支持可靠断点续编码，恢复策略明确为「标记 `Interrupted` / 可重试 `Failed(Timeout)` + 清理临时文件 + 从头重新导出」，不伪造断点续传；原项目与原始素材不受影响。

## 4. 文件系统异常（受控故障注入）

未填充用户真实存储、未删除用户已有作品；结果如下：

| 故障场景 | 覆盖方式 | 结果 |
|---|---|---|
| 存储空间不足 | JVM/设备受控异常注入：`ExportFailuresTest#noSpaceLeftMapsToStorageFull`、`ProjectExportCoordinatorTest`/`AiClipExportCoordinatorTest` 队列层 `StorageFull` 注入、`VideoAssetStoreTest#diskPrecheckBlocksTheCopyWithoutLeavingPartials`（不残留 `.partial`） | PASS（等价注入） |
| 文件写入失败 | `ExportFailuresTest#plainIOExceptionIsNotGuessedAsStorageFull`、`ProjectExportCoordinatorTest#persistentBindingFailureBeforeSubmitProducesNoExport`、`terminalPersistFailureKeepsPublishedSuccessTraceableWithoutDuplicate`、`underlyingTerminalWriteFailureKeepsUnknownStateNotRetryable` | PASS（等价注入） |
| MediaStore 创建/发布失败 | 无直接注入 insert/update 失败；等价覆盖：`ExportArtifactVerifierTest`/`ExportCoordinatorGateTest#artifactVerificationFailureDoesNotPublishOrLeaveTemporaryFile`、`invalidEncoderOutputDoesNotPublishOrLeaveTemporaryFile`、`ExportCoordinatorEngineTest#restoreDeletesPendingGalleryRecordLeftByKilledProcess`、`Ue07ProjectExportDeviceTest#cancellingConcatCleansIncompleteFileAndDoesNotPublish` | PASS（等价覆盖）；直接注入 **NOT TESTED** |
| 输入视频不存在 / 素材失效 | `ExportFailuresTest#missingAssetCodesMapToAssetMissing`、`ExportModeTest#planRejectsCompositionWithoutAnAvailableVideo`、`ExportCoordinatorGateTest#compositionRequiresAnAccessibleAssetEvenWithoutDeviceVerification`（本轮设备复跑 PASS）、`VideoAssetStoreTest#leasingAnUnreadableAssetReportsUnavailableWithoutBlockingRemoval` | PASS |
| 文件权限失效 | `VideoAssetStoreTest#reauthorizeKeepsTheAssetIdAndBumpsTheVersion`、`relinkRejectsMismatchedFingerprintAndKeepsOriginalAssetReference`、`PlaybackReviewRegressionTest#unavailableAssetUnloadsPlayerAndReauthorizedAssetReloads`（历史设备测试，本轮未改动） | PASS（历史回归） |
| 原始素材被替换 | `ProjectExportPlannerTest#batchSpecFreezesIndependentSnapshotsAndRejectsUnrelatedAssetOnRetry`、`ProjectTimelineTest#clipLocatorRejectsStaleAssetsAndOutOfRangeClips`、`AiClipRulesTest#validateRejectsMissingAssetFingerprintMismatchAndInvalidRange` | PASS |
| 输出文件重名 | `AiClipBatchExportDeviceTest#duplicateClipNamesReceiveUniqueFilenamesOnDevice`（历史设备测试）、`ProjectExportPlannerTest#selectedPreviewUsesUserOrderDurationAndUniqueNames`、`AiClipRecoveryDeviceTest`（本轮 3 片段文件名唯一断言） | PASS |
| 多任务同时完成 | `ExportCoordinatorGateTest#failedRollbackDoesNotDeleteConcurrentTaskJournalWithoutPrevious` / `failedRollbackRestoresPreviousJournalWithoutOverwritingConcurrentTask`、`ProjectExportCoordinatorTest#concurrentNormalExportDoesNotCrossTaskIdOrTerminal` | PASS |

## 5. 结论与残余风险

- 主导出链路强杀恢复、AI 批量强杀恢复、冻结超时安全恢复均真机 PASS；临时文件清理、不重复发布、不冒充成功、可重试均有断言与证据。
- 未直接注入真实满盘中途 `ENOSPC` 与 `MediaStore.insert/update` 失败（属高风险/需系统钩子），以异常映射与队列/校验等价测试覆盖，标记为 NOT TESTED（直接注入）。
- 设备整机重启变体（`-e phase105KillMode reboot`）已实测 PASS，恢复路径与强杀同为 `restore()` 对账，不依赖进程内状态。
- 强制停止（设置内 force-stop）与强杀/重启同为进程终止路径，由 Phase105 强杀与重启实测覆盖。
- 取消按钮 UI 点击路径未人工点击，但取消服务路径（通知 PendingIntent 对应 `cancelIntent`）由 Gate/Verifier/JVM 测试覆盖。
