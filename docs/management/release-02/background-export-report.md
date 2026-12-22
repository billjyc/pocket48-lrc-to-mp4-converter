# 后台导出可靠性报告（#129）

- 设备：HUAWEI NOH-AN00（HUAWEI），Android 12 / API 31，HarmonyOS 4.2，硬件编码器 `OMX.hisi.video.encoder.avc`。
- 测试包：`com.pockt48.lrc_to_cc_video.debug`（真实 ExportService / ExportCoordinator / Media3 / MediaCodec）。
- 目标系统：`targetSdk=37`、`minSdk=28`。

## 1. 根因结论（实证）

详见 [harmonyos-investigation.md](harmonyos-investigation.md)。核心结论：

1. 熄屏或应用无可视前台 Activity 时，HarmonyOS `SWAP_Scene` 向本应用发送 `EventType:FREEZE`，进程进入 `D` 状态。
2. 冻结发生时前台服务仍为 `isForeground=true`（系统 `PassThroughStats` 记录 `fg_duration`），**不是** FGS 被停止或通知权限问题。
3. 系统同时强制回收本应用的 `PARTIAL_WAKE_LOCK`（历史日志含 `Force Released WakeLocks`），因此仅靠 WakeLock 无法阻止 OEM 冻结。
4. 冻结期间编码器停止输出、进度停止；恢复前台（`UNFREEZE`）后短冻结（<180s）可继续完成，长冻结（≥180s）需要安全超时与可重试收敛。
5. 关闭电池省电（`cmd power set-mode 0`）后仍复现 FREEZE，排除单一省电开关因素；测试后已恢复 `cmd power set-mode 1`（`low_power=1`）。

## 2. 前台服务核对与实现

| 项 | 当前实现 | 结论 |
|---|---|---|
| 权限声明 | `FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC`、`FOREGROUND_SERVICE_MEDIA_PROCESSING`、`POST_NOTIFICATIONS`、`WAKE_LOCK` | PASS |
| 前台服务类型 | API 35+ `dataSync\|mediaProcessing`（`0x2001`），API 29–34 `dataSync`，API 28 无类型参数 | PASS（aapt2 核对 Release Manifest） |
| 启动时机 | 导出任务进入编码前 `ContextCompat.startForegroundService`；`startForeground` 失败归类 `Failed` 并清理 | PASS |
| 通知渠道/进度/取消 | 渠道 `media_export`（LOW），进度每 5% 更新，通知含「取消」动作走同一 `cancel` 路径 | PASS（导出通知实测；取消走 `ExportCoordinatorEngineTest`/Gate 测试） |
| 生命周期释放 | `finally` 取消续期、释放 WakeLock、`stopForeground(REMOVE)`、`stopSelf`；`onDestroy` 兜底释放并取消 scope | PASS |
| FGS 超时 | `onTimeout` 记录 `timedOutId` 并取消，终态归为可重试 `Timeout` | PASS（代码审查） |
| 多任务资源 | `ExportCoordinator` 单任务互斥 + journal 归属校验；批量/分别/合并导出均经同一 `ExportService` 生命周期 | PASS（JVM/设备恢复与批量测试） |
| 系统运行记录 | 冻结恢复日志显示 `PassThroughStats ... service=...ExportService type=1 fg_duration=309516 bg_duration=0`，结束后 `AppBgModeMgr ... stop` | PASS |

## 3. CPU 休眠与 PARTIAL_WAKE_LOCK

实现 `ExportWakeLock`（`app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportWakeLock.kt`）：

- 仅在 `ExportService.startForeground` 成功、真正开始编码前获取；非编码准备/空闲阶段不持有。
- tag 前缀 `muke:export:<taskId>`；`PARTIAL_WAKE_LOCK`，**不亮屏**。
- 超时 10 分钟（`DEFAULT_TIMEOUT_MS`），续期间隔 3 分钟（`RENEW_INTERVAL_MS`），长任务经设备 30 分钟导出实测持续有效。
- `setReferenceCounted(false)`；同任务重复获取幂等、新任务替换旧锁、按时释放；完成/取消/失败/超时/`onDestroy` 均释放。
- 异常只记录 `Log.w` 不静默吞掉流程；不申请 `ACQUIRE_CAUSES_WAKEUP` 或屏幕常亮权限。

验证证据：

- `ExportWakeLockDeviceTest`：真机获取/续期/跨任务/幂等/释放 PASS（19 项组合设备测试中的一部分）。
- 30m720p30 前台导出 `dumpsys power` 历史：`ACQ muke:export:<taskId> (partial)` → `REL`，时长覆盖 8 分钟导出全程。
- 冻结恢复脚本日志：`FREEZE` 后系统回收锁，解冻瞬间 `wakeLockRenewed ... held=true`，随即检测到卡死并 `wakeLockReleased ... held=false`。
- 冻结恢复测试断言活跃 Wake Lock 区段（`Wake Locks:` 至 `Suspend Blockers:`）不包含任务锁：`wakeLockStillHeld=false`。

## 4. 卡死检测与结构化诊断

实现 `ExportStallDetector`、`ExportDiagnosticsStore`、`ExportCoordinator` watchdog：

- 心跳周期默认 10 秒，卡死阈值默认 **180 秒**（`DEFAULT_STALL_THRESHOLD_MS=180_000`），避免误杀长视频慢速编码。
- 双条件：`sinceProgress ≥ 阈值 && sinceOutput ≥ 阈值`（无进度且输出文件字节不增长）才判定不活跃卡死。
- 冻结 gap：`sinceHeartbeat ≥ 阈值` 同样判定卡死，覆盖 HarmonyOS 解冻瞬间编码器先回调一次进度、随后心跳才执行的情况（否则会被误当作正常推进）。
- 进度推进、阶段切换、输出增长、异常记录都会刷新活跃时间；测试覆盖正常慢速导出 360 秒不被误杀、无进度但文件持续增长 600 秒不被误杀。
- **长视频 Finalizing 校验防误杀（本轮修复）**：Finalizing 阶段会对成片执行容器全 sample 扫描与 FFmpeg 完整解码，30m 1080p30 实测该校验已耗时约 89s；低端设备或更长/更高帧率视频校验超过 180s 时，仅靠进度百分比/输出大小会误判卡死。`ExportArtifactVerifier` 现将容器扫描（每 1024 个 sample）与 FFmpeg 解码进度（`onProgress`）通过 `onActivity` 回传给 `ExportStallDetector`，刷新活跃时间但不改变对外 99% 进度；校验真正失去进展（无回调、无进度、无输出增长）超过阈值时仍判定卡死。新增 JVM 用例 `verificationActivityKeepsSlowFinalizingAliveButDetectsTrueHang` 与设备断言（校验期间进展回调次数 >0）。
- 诊断字段：`taskId`、`stage`、`progress`、`elapsedMs`、`sinceProgressMs`、`sinceOutputMs`、`sinceHeartbeatMs`、`outputBytes`、`outputByteDelta`、`framesEstimate`、`audioProgressMsEstimate`、`lastErrorType`、`stalled`；不包含弹幕文本、素材路径、账号等敏感信息。
- 每次心跳写入 `noBackupFilesDir/last_export_diagnostics.json`（原子写入），并输出单行日志供 logcat/现场诊断。
- 判定卡死后抛 `ExportStalledException : CancellationException`；`ExportService` 通过 `coordinator.consumeStalled(id)` 归类为 `Failed(kind=Timeout)`，清理缓存临时文件、不发布半成品、释放服务与 WakeLock；UI 保持可重试，不永久停在处理中。
- 阈值/心跳仅通过内部 `ExportStallConfig` 供设备测试注入，生产默认固定 180s / 10s。

## 5. 厂商后台策略提示

- `BackgroundExportAdvisory.shouldShow(manufacturer, brand)` 对 HUAWEI、HONOR、HarmonyOS、OPPO、vivo、Xiaomi/Redmi、OnePlus、realme、Meizu 等严格后台管理厂商返回 `true`，纯 Kotlin、无隐藏 API。
- 导出页（普通创作 `RenderTaskScreen` 的进行中任务、AI 片段导出队列）显示公开文案：系统可能限制熄屏/后台运行，建议保持前台；失败后可按原参数重试；已保存到相册作品不会删除。
- 文案不强制用户关闭全部省电功能，不修改系统设置，不申请额外敏感权限；非 OEM 设备不展示。
- 截图证据：[screenshots/release-export-progress-notification.png](screenshots/release-export-progress-notification.png)（含厂商后台提示与通知权限弹窗）。
- 单元测试：`BackgroundExportAdvisoryTest` PASS。

## 6. 冻结恢复真机验证（5 分钟熄屏）

测试：`Release02FreezeRecoveryDeviceTest#frozenScreenOffExportFailsSafelyAndAllowsRetry`，外部编排脚本 [scripts/run_freeze_recovery.sh](scripts/run_freeze_recovery.sh)。

过程：提交 30 分钟 720p30 纯弹幕导出 → 进度 2% 时 `keyevent 26` 熄屏 → 保持熄屏 **301 秒**（超过 180 秒阈值）→ 唤醒并拉起 `MainActivity` 触发 `UNFREEZE`。

结果：**PASS**（`OK (1 test)`，总耗时 316.0s）。

证据摘要（[evidence/freeze-recovery.txt](evidence/freeze-recovery.txt)、[evidence/freeze-recovery.logcat](evidence/freeze-recovery.logcat)）：

```text
beforeOff=Working(progress=2, stage=Encoding, durationMs=1800000, 1280x720, 30fps)
freezeWindowMs=301962
terminal=Failed(message=导出长时间无进度（阶段 Encoding，进度 2%，已 301 秒无新进展），已安全停止，请重试。, kind=Timeout)
journalStatus=failed tempExists=false wakeLockStillHeld=false
diagnostics=stage=Encoding progress=2 elapsedMs=308929 sinceProgressMs=301445 sinceOutputMs=0 sinceHeartbeatMs=298924 outputBytes=2598813 outputByteDelta=344937 framesEstimate=1080 audioProgressMsEstimate=36000 lastErrorType=none stalled=true
retryPlan=frames=90 retrySaved=Saved(...) readable=true
```

日志关键事件：

```text
01:06:51.578 wakeLockAcquired task=010651...
01:07:01.590 diagnostics ... progress=2 ... stalled=false
01:07:02.718 SWAP_Scene EventType:FREEZE pkg:com.pockt48.lrc_to_cc_video.debug
01:12:00.512 diagnostics ... elapsedMs=308929 sinceProgressMs=301445 sinceHeartbeatMs=298924 stalled=true
01:12:00.515 exportStalled task=010651...
01:12:00.517 SWAP_Scene EventType:UNFREEZE pkg:com.pockt48.lrc_to_cc_video.debug
01:12:00.850 ExportService: Export 010651... stopped after stall ... kind=Timeout
01:12:00.851 wakeLockReleased task=010651...
01:12:01.038 PassThroughStats service=...ExportService type=1 fg_duration=309516 bg_duration=0
01:12:01.266 wakeLockAcquired task=011201...（重试短导出）
01:12:03.018 PassThroughStats ... fg_duration=1741 ... stop
```

首次运行还验证了「恢复前台前 301s 无进度且日志无输出异常」以及 `tempExists=false`；首次失败仅因为测试断言误把 `dumpsys power` 历史 ACQ 记录当活跃锁，修正为仅检查活跃区段后复跑 PASS（未改动生产逻辑）。

## 7. 系统状态矩阵结果

| 场景 | 规格 | 结果 | 说明 |
|---|---|---|---|
| 应用前台 | 30m 720p30 纯弹幕 | **PASS** | 485.3s 完成，54,000 帧完整发布（见 long-video-test-report） |
| 应用前台 | 10m 1080p30 纯弹幕 | **PASS** | 详见 long-video-test-report |
| 应用前台 | 10m 1080p30 合成+原声 | **PASS** | 292.0s 完成，见媒体验证 |
| 应用前台 | 3m 1080p30 合成+原声 | **PASS** | 86.4s 完成 |
| 应用前台 | 30m 1080p30 纯弹幕 | **PASS** | 848.7s 完成，54,000 帧完整发布，PSS 102.2→130.1MB（见 long-video-test-report） |
| 应用前台 | 10m 1080p60（设备支持） | **PASS** | 558.6s 完成，36,000 帧，PSS 100.8→117.3MB；`OMX.hisi.video.encoder.avc` 支持 1080p60 |
| 返回桌面（10m 1080p30 后台） | 无可见 Activity | **BLOCKED（OEM 系统策略）** | 与熄屏同源：`SWAP_Scene FREEZE activity:null`，见 harmonyos-investigation；应用侧收敛方案为前台稳定 + 冻结后 Timeout 可重试 + 提示 |
| 熄屏 30m 720p30 连续导出 | 熄屏保持 | **BLOCKED（OEM 系统策略）** | 系统冻结并回收 WakeLock；已用于冻结恢复测试的安全收敛验证 |
| 短时熄屏冻结（约 65s < 180s） | 90s 720p30 | **PASS** | 解冻后继续推进并完成发布（总耗时 96.9s） |
| 长时熄屏冻结（301s ≥ 180s） | 30m 720p30 | **PASS（安全收敛）** | 归类可重试 Timeout、清理临时文件、无半成品发布、短导出重试成功 |
| 通知栏取消 | 长导出取消 | PASS（自动化测试） | `ExportCoordinatorGateTest`、`ExportArtifactVerifierTest`、JVM 协调器测试；取消 ≤3s、无临时文件、不发布相册 |
| 中断后重新打开应用 | 强杀恢复 | **PASS** | `Interrupted` 状态、幂等 restore、不发布半成品、可重新导出；AI 批量仅重试未完成片段（见 failure-recovery-report） |

> 结论边界：HarmonyOS 上「完全不熄屏不切后台、持续 30 分钟后台/熄屏导出」受厂商系统策略限制，无法通过公开 Android API 根治；本专项在不使用隐藏 API/Root/强制亮屏/滥用权限的前提下，保证前台长导出稳定、冻结后可诊断超时并安全重试、界面明确提示，不会永久卡“处理中”或发布半成品。

## 8. 残余风险

1. 非 HarmonyOS 的其他厂商系统后台策略未逐一真机覆盖；`BackgroundExportAdvisory` 已覆盖常见严格厂家，仍以 180s 卡死超时与可重试为统一兜底。
2. 长时冻结后采用「安全重新导出」而非断点续编码（编码器不支持可靠断点续传），已明确不伪造断点续传能力。
3. 前台服务 `onTimeout` 分支为代码审查覆盖，未在真机触发系统 FGS 超时场景。
4. 通知栏取消按钮的 UI 点击路径本轮未人工真机点击（设备自动化已覆盖同一 `cancelIntent` 服务路径）。
