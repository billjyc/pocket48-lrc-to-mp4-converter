# #129 HarmonyOS 熄屏/后台导出冻结根因调查

- 真机：HUAWEI NOH-AN00（HUAWEI），Android 12 / API 31，HarmonyOS 4.2（`ro.build.version.release=12`，设备日志含 `SWAP_Scene`/HwPowerManagerService）。
- 测试包：`com.pockt48.lrc_to_cc_video.debug`（Debug 构建，含真实 Media3/MediaCodec 导出链路）。
- 原设备设置：`low_power=1`（电池省电开启）、`accelerometer_rotation=1`、充电连接且开发选项 `mStayOn=true`。

## 1. 基线复现（修复前）

命令：`adb shell am instrument -w -e class ...ExportCoordinatorEngineTest#exportKeepsProgressingWhileScreenOff ...`（真实 ExportService + ExportRepository + Media3 纯弹幕 90s 导出）。

采集到的证据：

1. 测试启动导出后执行 `input keyevent 26` 熄屏；导出服务确实以前台服务运行：
   - `dumpsys activity services`：`ExportService` 记录 `isForeground=true foregroundId=2048 foregroundNoti=Notification(channel=media_export ...)`，进程 `uidState: FGS`。
2. 同一时刻 `dumpsys power`：
   - `mWakefulness=Asleep`
   - `Wake Locks: size=3`，但仅有系统 `com.huawei.photos` Job 与 `HwVisionService`，**没有本应用的 PARTIAL_WAKE_LOCK**；当屏幕刚灭且其他锁尚未取走时出现 `mHoldingWakeLockSuspendBlocker=false`。
3. 导出进程状态：`ps -A -o PID,STAT,NAME` 显示 `com.pockt48.lrc_to_cc_video.debug` 处于 `D`（不可中断/冻结态）；logcat 无新的编码进度日志。
4. 测试进程在熄屏后无法自行推进/按时恢复，超过 240s 仍未返回；最终需外部唤醒并拉起应用或强停，基线表现为长时间无进度/卡住。

## 2. 加入 PARTIAL_WAKE_LOCK 后的对照实验

按任务 5.3 实现并验证 `ExportWakeLock`（`PARTIAL_WAKE_LOCK`，10 分钟超时、3 分钟续期、仅导出期间持有），重新运行同一用例并观察：

1. 导出启动时成功获取应用 WakeLock：
   - `dumpsys power` 历史：`23:59:51.796 - 10711 - ACQ muke:export:<taskId> (partial)`
   - 导出运行期间 `Wake Locks` 中出现 `muke:export:<taskId>`。
2. 执行 `input keyevent 26` 熄屏约 4 秒后：
   - `PowerManagerService` 历史出现 `REL muke:export:<taskId>`，`dumpsys power` 显示 **Force Released WakeLocks :mLock:... 'muke:export:<taskId>'**。
   - 系统日志（`logcat -b system`）同一毫秒记录：
     `SWAP_Scene: EventType:FREEZE pkg:com.pockt48.lrc_to_cc_video.debug uid:10711 ...`
   - 进程再次进入 `D` 状态，编码进度停止。
3. 排除“仅电池省电导致”：
   - 临时执行 `cmd power set-mode 0` 关闭省电（记录原值 `low_power=1`，测试结束后已恢复 `cmd power set-mode 1`，确认 `low_power=1`），重复熄屏实验后仍出现 `SWAP_Scene EventType:FREEZE`，说明并非单一省电开关导致。
4. 发现“无可视 Activity”同样触发冻结：
   - 在屏幕保持唤醒、仅运行 instrumentation 测试而未打开 Activity 的场景（3 分钟 1080p 合成测试首次尝试，00:12:21），系统日志出现 `SWAP_Scene EventType:FREEZE ... activity:null`，导出同样停止。
   - 通过 `Instrumentation.startActivitySync` 拉起 `MainActivity` 使应用具有可见前台界面后，同一 3 分钟 1080p 合成测试 86.4s 正常完成。
5. 冻结后的恢复行为：
   - 短时间冻结（约 65 秒，< 180s 阈值）：屏幕点亮本身未立即解除冻结；将 `MainActivity` 拉回前台后系统 `UNFREEZE`，任务继续推进并最终发布成功（`ExportCoordinatorEngineTest#exportKeepsProgressingWhileScreenOff` 实测 `OK (1 test)`，总耗时 96.9s）。
   - 长时间冻结（≥180s）：恢复前台后由本轮新增卡死检测在首个心跳发现 `elapsedRealtime` 已超阈值且无进度的文件增长，归类为可重试 Timeout 失败并清理临时文件（由 `Release02FreezeRecoveryDeviceTest` 外部编排验证，见 [background-export-report.md](background-export-report.md)）。

## 3. 根因分类结论

对照任务 5.1 的 10 类候选，证据支持：

| 候选 | 结论 | 证据 |
|---|---|---|
| 1. 应用进程被冻结 | **主因（已证实）** | `SWAP_Scene EventType:FREEZE pkg=com.pockt48...`；进程 `D` 状态；无进度 |
| 2. 前台服务被停止 | 否 | `isForeground=true`、FGS 仍存在 |
| 3. CPU 休眠 | 结果相同但直接原因是 OEM 冻结并强制释放 WakeLock | `Force Released WakeLocks`；WakeLock 被系统回收 |
| 4. 编码器停止输出 | 是冻结的结果，非编码器自身报错 | 无 MediaCodec 错误日志；恢复前台后继续/可完成 |
| 5. EGL/Surface 失效 | 未发现 | 恢复后未重建 surface 可继续 |
| 6. 文件 IO 阻塞 | 未发现 | 无 IO 异常，冻结期间无文件增长 |
| 7. 系统资源不足 | 否 | 内存/存储正常，30s 导出 7.9s 完成 |
| 8. 通知权限/前台服务启动异常 | 否 | 通知与 FGS 均成功，权限已授予 |
| 9. 厂商后台管理策略 | **主因（已证实）** | HarmonyOS `SWAP_Scene` 在熄屏或无可见 Activity 时冻结进程并回收应用 WakeLock |
| 10. 应用自身状态机 | 否（但缺少冻结后安全兜底是本次修复点） | 状态机正常；新增卡死超时与安全重试 |

## 4. 修复措施与边界

已实现：

- 显式声明 `WAKE_LOCK` 权限并实现 `ExportWakeLock`：仅真实编码期间持有 `PARTIAL_WAKE_LOCK`，10 分钟超时 + 3 分钟续期，完成/取消/失败/超时/`onDestroy` 释放，幂等防重复/泄漏；在标准 Android 上防止熄屏 CPU 休眠。
- `ExportStallDetector` + 心跳持久化 `last_export_diagnostics.json`：记录最近有效进度时间、最近输出增长时间、当前阶段、输出字节与增量、估算已处理帧/音频进度、任务 ID、最近异常类型；默认 180 秒双条件阈值避免误杀慢速长视频。
- 冻结恢复：超阈值后在恢复前台时转为 `Failed(Timeout)`，清理临时文件、不发布半成品、UI 可重试（`RenderTaskScreen`/批量任务复用同一状态机）。
- 厂商提示：`BackgroundExportAdvisory` 对华为/荣耀/OPPO/vivo/小米等已知严格后台管理厂商在导出页显示公开提示；不修改系统设置、不使用隐藏 API/强制亮屏/额外敏感权限。
- 修正产品文案：明确“系统允许时继续；长时间无进展请返回本页查看状态或重试”。

不能通过公开 Android API 根治的边界：

- 在 HarmonyOS 上即使持有 FGS + `PARTIAL_WAKE_LOCK`，熄屏或无可视前台 Activity 时系统仍会 `FREEZE` 进程并强制回收 WakeLock。本轮不采用隐藏 API、Root、强制亮屏、滥用其他 FGS 类型或修改系统设置绕过系统策略。
- 因此 HarmonyOS 真机“完全熄屏/后台不间断完成 30 分钟导出”属于 **BLOCKED（系统策略限制）**；产品采用“保持前台稳定完成 + 冻结后安全超时与可重试恢复 + 明确提示”的收敛方案，30 分钟/长视频前台稳定性与冻结恢复均有实测证据。
