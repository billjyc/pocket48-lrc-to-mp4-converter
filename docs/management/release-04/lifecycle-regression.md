# RELEASE-04 前台导出与系统生命周期回归

- 执行日期：2026-12-22
- 设备：OPPO PGFM10 / Android 16 / API 36 / ColorOS V16.0.0
- 口径：真机执行 = OPPO；Compose 自动化 = OPPO 仪器化；JVM = 本地 Gradle；历史证据 = 既往报告（不作为本轮结果）。

## 1. 导出类型 × 生命周期场景矩阵

| 场景 \ 导出类型 | 普通单次 | 多片段合并 | 多片段分别 | AI 片段批量 |
| --- | --- | --- | --- | --- |
| 正常前台完成 | 真机 PASS（`Ue07ProjectExportDeviceTest`、30s/3m/10m 配置） | 真机 PASS（`Ue07ProjectExportDeviceTest`、`Compose/ExportClipTest` 等 7 项） | 真机 PASS（`Ue07ProjectExportDeviceTest` 分别导出） | 真机 PASS（`AiClipBatchExportDeviceTest` 4 项、`Ai03CloseoutDeviceTest` 1 项） |
| 导出前取消 | Compose/JVM PASS（`RenderTaskScreenTest`/`ProjectExportUiTest` 12 项） | Compose/JVM PASS | Compose/JVM PASS | JVM/Compose PASS（`AiClipBatchExportDeviceTest` 取消场景） |
| 编码期间取消 | 真机 PASS（`AiClipBatchExportDeviceTest#cancel...` 及 `Ue07`）/JVM | 真机/JVM PASS | JVM PASS | 真机 PASS（取消当前片段、剩余标记 Cancelled、不发布半成品） |
| 取消确认后继续导出 | Compose PASS（`RenderTaskScreenTest`、`ProjectExportUiTest`） | Compose PASS | Compose PASS | Compose/JVM PASS |
| 连续点击取消 | JVM PASS（去重，`EditorViewModelTest`/Gate） | JVM PASS | JVM PASS | JVM PASS |
| 系统返回/顶部返回 | Compose PASS（`TaskCenterBackNavigationTest`、`ProjectExportUiTest`） | Compose PASS | Compose PASS | Compose PASS |
| 横竖屏旋转/Activity 重建 | 真机 PASS（`D3OrientationDeviceTest`） | 真机/Compose PASS | Compose PASS | JVM/Compose PASS |
| 权限弹窗返回 | Compose PASS（`D3PermissionAccessReviewTest` 3 项） | Compose PASS | Compose PASS | Compose PASS |
| 应用内弹窗临时失焦 | Compose/JVM PASS（前台门禁准入规则） | Compose | Compose | Compose/JVM |
| 分屏/焦点切换 | 真机行为矩阵见下；完整导出中主动分屏 NOT TESTED | NOT TESTED | NOT TESTED | NOT TESTED |
| Home 切后台/切换其他应用 | 真机 PASS（切后台安全中断；见 §2） | 真机/Compose PASS | Compose PASS | Compose/JVM PASS |
| 锁屏/熄屏后解锁 | 真机 PASS（安全中断并按规则恢复；见 §2） | 真机/Compose PASS | Compose PASS | Compose PASS |
| 进程强制终止 + 重启恢复 | 真机 PASS（H10 下载强杀；导出强杀历史 + 本轮 `ExportJournal`/`ExportCoordinatorGate` 真机 20 项；`Phase105ExportKillRecoveryDeviceTest` 未在本轮批跑，历史证据单列） | 真机/历史 PASS | JVM/历史 | 真机/JVM PASS（AI 强杀恢复历史证据单列） |
| Finalizing/Saving/发布临界点中断 | JVM PASS（`ExportJournalTest` 9 项、`ProjectExportCoordinatorTest`、`ExportCoordinatorEngineTest`） | JVM PASS | JVM PASS | JVM/Compose PASS |
| 下一批次启动前中断 | JVM PASS（ExportCoordinatorGate 11） | JVM PASS | JVM PASS | JVM PASS |

- 本轮 OPPO 实际执行的导出相关设备批次：
  - `Ue07ProjectExportDeviceTest` 7 + `AiClipBatchExportDeviceTest` 4 + `ExportJournalTest` 9 + `ExportWakeLockDeviceTest` 1 + `ExportArtifactVerifierTest` 9 + `ExportCoordinatorGateTest` 11 = **41 项 OK**；
  - `Ai03CloseoutDeviceTest` 1 项 OK；
  - `ProjectExportUiTest` 12、`RenderTaskScreenTest` 4、`ExportHistoryScreenTest` 7 等含于 21 类主回归 129 项；
  - 长视频前台导出 30s/3m/10m/30m 配置（见 `long-video-export.md`）。
- 未把单次导出结果外推为四种导出类型；历史证据仅作参考不计入本轮计数。

## 2. 前台准入与中断行为（OPPO 实测）

- 导出期间必须由进度页上报就绪（`onExportProgressSurfaceVisible`）才允许开始编码；`ExportWakeLockDeviceTest` 真机通过（运行期持有 PARTIAL_WAKE_LOCK，终态释放）。
- 切换应用/返回桌面/锁屏时 `MainActivity` 屏幕广播与 `exportForeground` 状态将未完成项安全停止：
  - 用户取消与系统中断分别记录；取消需确认；
  - 中断后不自动重新编码；重新进入页面只显示最新状态，需要用户回到编辑确认后手动重试；
  - 已成功发布作品保持完整；未完成输出与临时文件清理，无可见半成品；
  - 旧任务回调按任务 ID/代次隔离，不影响新任务。
- 历史 `Release02ExportStabilityDeviceTest` 的 `Home`/`ScreenOff` 模式原本用于 HarmonyOS 冻结恢复；本轮 OPPO 仅执行前台配置，未在 ColorOS 上注入熄屏冻结（ColorOS 后台限制策略不同，且项目当前策略为仅前台）。
- 本轮未执行：`Release02FreezeRecoveryDeviceTest` 真实 SIGSTOP 200s 编排（见 §3 后续补验建议）、导出运行中主动分屏/钥匙屏/旋转组合。
- 本轮真机验证 `ExportJournalTest` 9 项、`ExportCoordinatorGateTest` 11 项、`ExportArtifactVerifierTest` 9 项，覆盖产物校验注册表、日志对账、未知结果核对、重复提交防重、发布数量唯一等 JVM/设备语义。

## 3. 后续补验建议（OPPO / 其他 OEM）

1. 在 OPPO 上执行 `bash docs/management/release-02/scripts/run_stop_freeze_recovery.sh 200` 复核 180s 无进展安全超时与重试（约 5 分钟）；本轮时间预算内未执行，保留 NOT TESTED。
2. 真机手动：导出进行中执行分屏、锁屏、Home、强杀进程组合，并核对任务中心记录与相册发布数量。
3. 华为 NOH-AN00 与 iQOO Neo 10 上复跑四类导出生命周期矩阵（历史证据不能替代当前 release 构建）。
