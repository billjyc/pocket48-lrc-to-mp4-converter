# D3 第二批收尾与 RELEASE-02 联合集成审查

- 基线：`origin/main` `71b782b`（`Merge pull request #154`，已包含 PR #144、#155 / `204b812`、#154）
- 开发分支：`fix/d3-02-export-stability-closeout`
- 审查范围：#147 前台导出进度与取消、#148 任务中心与导航、#129 合并后的导出稳定性（`ExportCoordinator`、`ExportService`、`ExportForegroundSession`、`ExportForegroundGate`、`ExportEncoderControl`、`ExportWakeLock`、`ExportStallDetector`、`ExportDiagnosticsStore`、`ExportArtifactVerifier`、`ProjectExportCoordinator`、`AiClipExportCoordinator`、`RenderTaskScreen`、`AiClipExportScreens`、`EditorScreen`）。
- 范围声明：未修改 Python 后端；未开发 #149～#153；未调用真实付费 ASR/LLM；未修改 applicationId/签名/发布配置；未清空应用数据或删除用户作品。

## 1. 合并后行为兼容性结论

PR #154（RELEASE-02 稳定性）与 PR #155（D3 第一批/第二批）合并后，存在 **3 个 P1 级兼容/回归缺陷** 与 **2 个 P2 级状态/可用性缺陷**，均已在 `fix/d3-02-export-stability-closeout` 修复并补充回归测试：

| 编号 | 严重度 | 问题 | 根因 | 修复 | 回归测试/证据 |
| --- | --- | --- | --- | --- | --- |
| R-01 | P1 | FGS 系统超时 `onTimeout` 被归类为 `Interrupted` 而非可重试 `Failed(Timeout)` | 合并后 `onTimeout` 先 `markProcessInterrupted`，`ExportService` 优先按停止原因归为 `Interrupted`，但旧 RELEASE-02 的 `timedOutId` 转换只处理 `Cancelled` | `ExportService.kt` 新增纯函数 `resolveExportServiceTerminal`：`timedOutId==taskId` 且结果为 `Cancelled`/`Interrupted` 时统一转为 `Failed(Timeout)`；`finally` 使用该函数 | `ExportServiceTerminalTest.fgsTimeoutConvertsCancelledOrInterruptedResultToRetryableTimeout` 等 6 项 JVM |
| R-02 | P1 | 取消确认框/权限弹窗/分屏失焦等“临时失焦”挂起编码准入，但卡死 watchdog 继续计时，超过 180s 会误判为冻结超时 | D3 临时失焦只暂停准入等待且不记录 stopReason；RELEASE-02 `ExportStallDetector` 仅看进度/输出/心跳，无法区分主动等待与真正冻结 | `ExportForegroundSession.isTemporarilySuspended(runId)` 仅对“运行有效、未被撤销、宿主已接入但暂不处于交互前台”返回 true；`ExportCoordinator` watchdog 仅在该状态且本次任务实际调用 `ExportAdmissionGate.awaitAdmission()` 等待时使用 `detector.onActivity()` 刷新活跃时间；系统撤销/真正冻结仍按原逻辑检测 | `ExportForegroundSessionTest.temporarySuspensionIsTrueOnlyForActiveUnrevokedRun`；真机 `true-freeze-timeout.txt` 证明真正冻结仍会判 `Timeout` |
| R-03 | P1 | RELEASE-02 设备测试（`Release02ExportStabilityDeviceTest`、`Release02FreezeRecoveryDeviceTest`）与 D3 前台契约冲突：直接 `submit` 但不上报进度页就绪会永久等待；熄屏旧测试断言 `Timeout` 与 D3 系统撤销→`Interrupted` 矛盾 | D3 要求“进度页可见 + 交互前台”才编码；切后台/锁屏改为安全中断；旧测试未适配 | 直接提交的设备测试在 `submit` 后显式模拟进度页上报 `setProgressUiReady(true)`；熄屏场景改为断言 `Interrupted`+清理+301s 回前台重试成功；`10m1080p30_background_home` 改为按 Home 安全中断+重试；新增真实冻结设备测试 `frozenProcessWhileForegroundTimesOutSafelyAndAllowsRetry`（SIGSTOP 200s）与脚本 `run_stop_freeze_recovery.sh` | `evidence/device-reports/{30s720p30_front,3m1080p30_composition_audio,10m1080p30_foreground,10m1080p30_background_home,freeze-recovery,true-freeze-timeout}.txt`；`d3-ui-final.log` |
| R-04 | P2 | 权限对话框返回瞬间窗口焦点尚未恢复时 `canRequestStart()` 误拒绝前台导出 | `canRequestStart` 要求 `interactiveForeground`（含 `windowFocused`），而权限回调时 Activity 可能已 resumed 但焦点尚未回来 | 与 `beginRun` 对齐：attached 时只要求 resumed + 屏幕可交互 + 未锁定；编码仍由 `awaitEncodingStart/awaitAdmission` 等待焦点恢复 | `ExportForegroundSessionTest.permissionReturnBeforeWindowFocusRestoredAllowsStartRequestButEncodingStillWaits`；`EditorViewModelTest.permissionReturnedBeforeWindowFocusRestoredStillSubmitsExport` |
| R-05 | P2 | 任务中心快速返回/切底栏可能残留 `pendingTaskDetail`，下次进入时抢占页面 | `EditorScreen.back()` 从 TaskCenter 返回与底部导航切换未清理 `pendingTaskDetail` / 任务选择 | 返回作品页与底部导航切换时清理 `pendingTaskDetail` 并 `CloseTask`；Compose 快速进出回归 | `TaskCenterNavigationStateTest.directOpenedDetailReturnsToSourcePageAndRapidOpenBackStaysConsistent` |

## 2. C1 审查逐项核对（合并后代码）

1. **D3 准入 + 卡死检测协同**：`ExportService` 在 `awaitEncodingStart` 通过后才进入 `encodeAndPublish` 并获取 WakeLock；`ExportCoordinator` 保留 `awaitAdmission` 安全边界与 `stopReason` 监听；`ProjectExportCoordinator`/`AiClipExportCoordinator` 首项与切项前 `awaitContinue`；`ExportService` 停止原因/卡死/超时分类统一经 `classifyExportCancellation` 与 `resolveExportServiceTerminal`。通过。
2. **WakeLock 生命周期**：`acquire` 位于编码资格之后；`finally` 取消续期协程并 `release(id)`；`onDestroy` 兜底；续期协程标记 `@Volatile`；真机 `wakeLockAcquire` → `wakeLockReleased` 与任务一致，终态 `dumpsys power` 活跃锁区段无锁。通过。
3. **续期协程无泄漏**：`wakeRenewal?.cancel()` + 置空；任务终态/服务销毁均触发。通过。
4. **长编码/完整解码校验不误杀**：10m 1080p30 编码 291s `stalled=false`；`ExportArtifactVerifier` 容器扫描每 1024 sample 与 FFmpeg 进度回调均刷新 `onActivity`；`ExportStallDetectorTest` 8 项通过。通过。
5. **状态分类**：用户取消→`Cancelled`；系统撤销（LeftForeground/ScreenLocked/ProcessInterrupted）→`Interrupted` 且优先于解冻瞬间卡死检测；无撤销真实冻结→`Failed(Timeout)` 可重试；FGS 超时→`Failed(Timeout)`。JVM 6 项 + 真机 Home/熄屏/真实冻结证据通过。
6. **发布提交点对账**：未改变 #141 `finishLocked` 的 `gallery.recover`、`journal` 对账，`ProjectExportCoordinator.restore` 仍先对账已发布项；设备强杀恢复/AI 恢复验证不重复导出已保存文件。通过。
7. **Unknown 阻断**：保留 `ExportTaskReconciliation.Unknown`、批量 `Unknown` 不开放重试、恢复只重试确定失败项；`ProjectExportCoordinatorTest` 相关用例全通过。通过。
8. **资源清理**：真机中断/冻结/强杀均 `tempExists=false`、`publishedCount=0`、WakeLock 释放；`ExportCoordinatorEngineTest` 14 项（取消 ≤3s、无残留、资源回收、重复提交）通过；Media3 `transformer.cancel()` + `discardOutput`、FFmpeg 取消路径保持。通过。
9. **页面提示一致**：所有导出入口/运行页统一展示前台限制提示；旧“后台可继续”字符串不再被引用；OEM 提示保留；Compose 测试断言 + 截图。通过。

## 3. 兼容性核查（既有功能与持久化）

- 未新增/修改持久化 JSON 版本号与必填字段；`ExportJournal`、`ProjectExportQueueCodec`、AI 存储、任务中心只读模型保持兼容。
- 未新增自动恢复/自动重试/自动提交；中断后明确提示并允许手动重试。
- 未改变底栏三项、applicationId、签名配置、Release 门禁与既有模板/草稿/历史作品。
- 既有 JVM 1055 项全部保持通过，新增 9 项回归共 1064 项；设备既有 Compose/导出/恢复用例通过（见 `test-results.md`）。
- 新增仅限测试/脚本的适配：
  - `docs/management/release-02/scripts/run_stop_freeze_recovery.sh`（真实进程冻结超时编排，使用 `run-as` 同 uid `kill -STOP/-CONT`，不引入生产后门）
  - `Release02*DeviceTest` 适配 D3 前台契约并补充断言（未删除测试/未弱化断言）
  - 新增 `TaskCenterNavigationStateTest`、`ExportServiceTerminalTest` 及若干既有测试的回归用例。

## 4. 结论

合并后未发现剩余阻断性缺陷；#147、#148、#129 的验收语义已统一到“前台导出 + 系统撤销安全中断 + 真正冻结超时可重试”的当前产品策略，且具备真机与自动化证据。
