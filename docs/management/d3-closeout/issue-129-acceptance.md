# Issue #129 [RELEASE-01][P2] HarmonyOS 熄屏/后台冻结导出进程 — 联合验收报告

- 真机（HarmonyOS）：**HUAWEI NOH-AN00**，Android 12 / API 31，**HarmonyOS 4.2.0.196**（`NOH-AN00 4.2.0.196(C00E182R6P6)` / EmotionUI_14.2.0），硬件编码器 `OMX.hisi.video.encoder.avc`
- 基线：`origin/main` `71b782b`（PR #144 / #154 / #155 合并后）；分支：`fix/d3-02-export-stability-closeout`
- 结论：**具备关闭条件（前台导出与稳定性收敛 PASS；熄屏/后台连续导出为产品策略限制并已安全中断，PASS WITH NOTES）**。

## 1. Issue #129 原始验收口径

| 验收项 | 本轮实现与结果 | 证据 | 状态 |
| --- | --- | --- | --- |
| 前台导出 PASS（真机与自动化证据有效） | 30s 720p30、3m 1080p30 合成+原声、10m 1080p30 真实导出成功；时长、帧数、PTS、全量解码、音视频同步全部通过；10m 期间 `muke:export:*` PARTIAL_WAKE_LOCK 持续持有 | `evidence/device-reports/30s720p30_front.txt`、`3m1080p30_composition_audio.txt`、`10m1080p30_foreground.txt`；`evidence/media-verification/*.verify.txt` | PASS |
| 后台/熄屏导出受限（不得表述为全部后台场景可用） | 采用当前产品“前台导出”策略：按 Home / 熄屏→系统撤销前台资格→安全中断（`Interrupted`），不清空已保存作品；不声称支持熄屏/后台连续导出 | `evidence/device-reports/10m1080p30_background_home.txt`、`freeze-recovery.txt` | PASS WITH NOTES（受限） |
| 后续评估 WakeLock、前台服务保活、任务恢复提示与 OEM 兼容验证；不重构导出调度架构 | WakeLock 仅在编码资格通过后获取、终态全部释放、续期协程有明确所有者；保留 FGS + 通知 + 卡死检测 + 诊断 + OEM 提示；未重构导出调度架构、未使用隐藏 API/Root/强制亮屏 | 见 §3～§5；`d3-engine.log`（14 项引擎回归）、`d3-ui-final.log`（89 项含 WakeLock/Gate） | PASS |

## 2. 合并后专项 C1 代码审查结论

| 审查项 | 结论 | 说明 |
| --- | --- | --- |
| 1. D3 前台准入与 RELEASE-02 卡死检测协同 | 通过（修复 2 处缺陷） | 修复：① FGS `onTimeout` 合并后因先标记 `ProcessInterrupted` 导致终态落入 `Interrupted`，现统一经 `resolveExportServiceTerminal` 归类为可重试 `Failed(Timeout)`；② 取消确认框/权限弹窗/分屏失焦会挂起编码准入，卡死 watchdog 原会继续累计无进展，现通过 `isTemporarilySuspended` 在等待期间刷新活跃时间，避免 180s 误杀；系统撤销/真正冻结仍正常检测 |
| 2. WakeLock 具备编码资格后获取，所有终态释放 | 通过 | `ExportService` 在 `foreground.awaitEncodingStart(runId)` 通过后才 `wakeLock.acquire`；`finally` 中取消续期、`wakeLock.release(id)`；`onDestroy` 兜底释放；真机日志显示 ACQ/REL 与任务一致，终态后 `dumpsys power` 活跃锁区段无残留 |
| 3. WakeLock 续期协程无泄漏 | 通过（小幅加固） | `wakeRenewal` 标记 `@Volatile`，`finally`/`onDestroy` 始终 cancel 并置空；无宿主/未开始编码时不启动续期 |
| 4. 正常长编码/完整解码校验不误判卡死 | 通过 | 10m 1080p30 编码 291s 全程 `stalled=false`；3m 1080p 合成 Finalizing `onActivity` 持续刷新、判 `passed=true`；JVM `ExportStallDetectorTest` 覆盖慢速推进/仅文件增长/校验活动/真实冻结；真机 SIGSTOP 200s 冻结正确判 `Timeout` |
| 5. 用户取消、系统撤销、冻结超时状态分类正确 | 通过（修复并新增回归） | `classifyExportCancellation` 纯函数：用户取消→`Cancelled`；系统撤销（切后台/锁屏/进程中断/FGS 超时）→`Interrupted`，即使解冻瞬间同时触发卡死检测也保持系统中断语义；无系统撤销的真正冻结→可重试 `Failed(Timeout)`；新增 JVM `ExportServiceTerminalTest`（6 项）与真机 3 类场景证据 |
| 6. 已进入发布提交点的任务先发布对账 | 通过（代码审查 + 回归） | 保留 #141 `finishLocked`/`gallery.recover`/`checkPublished` 对账逻辑；设备 Phase105 恢复与 AI 片段恢复验证不重复导出已保存作品；`ProjectExportCoordinatorTest.restorePublishedTaskWithoutBatchSuccessRecordMapsSucceededWithoutDuplicate` 等通过 |
| 7. Unknown 状态阻断重复发布及自动重试 | 通过（代码审查 + 回归） | 保持 `ExportTaskReconciliation.Unknown`、批量 `Unknown` 项 `retryable=false`、恢复只重试确定失败项；未新增自动重试路径；`ProjectExportCoordinatorTest` 恢复/幂等/Unknown 用例全通过 |
| 8. 临时文件、编码器、Surface、Muxer、前台服务正确释放 | 通过 | 真机中断/冻结/强杀证据均 `tempExists=false`、`publishedCount=0`、WakeLock 释放；`ExportCoordinatorEngineTest`（14）覆盖取消残留、资源回收、重复提交、相册发布；Media3 取消路径保留 `transformer.cancel()` + `discardOutput` |
| 9. 页面提示与当前前台导出策略一致 | 通过 | 导出进度页/AI 队列/合并与批量确认统一展示“导出时请保持幕刻在前台，切换应用或锁屏会中断导出。”；不再引用旧的“可返回后台继续生成”文案（遗留字符串资源未被代码/R 引用）；OEM 提示保留且与安全中断/重试策略一致；Compose 测试断言前台提示与 OEM 提示 |

### 2.1 发现的缺陷与修复（本轮）

1. **P1 合并回归：FGS 系统超时归类错误**
   合并前 RELEASE-02 的 `onTimeout` 通过 `Cancelled → Failed(Timeout)` 转换；合并后 `onTimeout` 先 `markProcessInterrupted`，`ExportService` 分类改为 `Interrupted`，原转换只处理 `Cancelled`，导致 FGS 超时被归为 `Interrupted` 而非可重试 `Timeout`。修复为 `resolveExportServiceTerminal`（`Cancelled`/`Interrupted` 且 `timedOutId==taskId` 均转为 `Failed(Timeout)`），新增 JVM 回归。
2. **P1 竞态/误判：临时失焦期间卡死检测误杀**
   取消确认框、权限弹窗、分屏失焦、旋转重建会按 D3 策略挂起编码准入等待恢复，但 watchdog 仍按无进展计时，超过 180s 会把临时失焦误判为冻结超时。修复：仅当本次任务实际阻塞于前台准入时才允许刷新活跃时间。`ExportForegroundSession.isTemporarilySuspended(runId)` 仅对“运行有效、未撤销、宿主已接入但暂不交互前台”返回 true；`ExportCoordinator` watchdog 在该状态下 `detector.onActivity()` 刷新活跃时间。新增会话标记 JVM 测试。
3. **P2 可用性：权限对话框返回瞬间窗口焦点未恢复被误拒绝**
   `canRequestStart()` 原要求 `interactiveForeground`（含 `windowFocused`）；权限回调瞬间 Activity 可能已 resumed 但窗口焦点尚未恢复，导致误报“请保持幕刻在前台”。修复为与 `beginRun` 一致的检查（attached 时要求 resumed + 屏幕可交互 + 未锁定），编码仍由 `awaitEncodingStart/awaitAdmission` 等待焦点恢复后才开始。新增 `ExportForegroundSessionTest` 与 `EditorViewModelTest` 回归。
4. **P1 验收冲突：RELEASE-02 设备测试与 D3 前台契约不兼容**
   `Release02ExportStabilityDeviceTest` 与 `Release02FreezeRecoveryDeviceTest` 拉起 `MainActivity` 后直接 `exports.submit`，未上报进度页就绪，导致 `awaitEncodingStart` 永久等待；且旧熄屏测试断言 `Failed(Timeout)`，与 D3“熄屏/后台撤销前台资格→Interrupted”语义冲突。处理见 §4 与 `integration-review.md`：测试改为在直接提交后模拟上报进度就绪；熄屏场景断言 `Interrupted` + 清理 + 延迟 301s 后回前台重试成功；另新增真实冻结（SIGSTOP 200s > 180s，无前台撤销）设备测试断言 `Failed(Timeout)`。未删除/弱化断言。

## 3. 专项 C2 真机场景结果（HUAWEI NOH-AN00 / HarmonyOS 4.2.0.196）

| 场景 | 方法/规格 | 实际结果 | 证据 | 状态 |
| --- | --- | --- | --- | --- |
| 30 秒 720p30 前台导出 | `Release02ExportStabilityDeviceTest` `30s720p30_front` | 成功；900 帧、30.000s、H.264 High 1280×720@30、无音轨（纯弹幕）；8.37s 完成 | `device-reports/30s720p30_front.txt`、`media-verification/30s720p30_front.verify.txt` | PASS |
| 3 分钟 1080p30 前台导出 | `3m1080p30_composition_audio`（1080p30 合成+原声，180s） | 成功；5400 帧、180.000s、AAC + H.264 1920×1080@30；103.9s 完成；A/V 轨道尾差 1.1ms | `device-reports/3m1080p30_composition_audio.txt`、`media-verification/3m1080p30_composition_audio.verify.txt` | PASS |
| 10 分钟 1080p30 前台导出 | `10m1080p30_foreground`（600s 纯弹幕 1080p30） | 成功；18000 帧、600.000s；290.998s 完成；PSS 97.7→124.2MB；`stalled=false`；测试运行 `run finished: 1 tests, 0 failed`（宿主机 adb shell 退出码 255 为系统 UiAutomation teardown DeadObjectException，见 note） | `device-reports/10m1080p30_foreground.txt`、`media-verification/10m1080p30_foreground.verify.txt`、`test-logs/release02-profile-10m-teardown-note.txt` | PASS |
| 长时间编码期间按 Home | `10m1080p30_background_home` 在进度 2% 按 Home | 1.4s 内进入 `Interrupted`；日志 `interrupted`；临时文件清理；`publishedCount=0`；WakeLock 已释放；回前台按原参数（缩短时长）重试 `Saved` 且可读 | `device-reports/10m1080p30_background_home.txt` | PASS |
| 长时间编码期间锁屏/熄屏 | `Release02FreezeRecoveryDeviceTest` 熄屏保持 301 秒后唤醒 | 熄屏触发前台撤销→`Interrupted`；日志 `interrupted`；无半成品、临时文件清理、WakeLock 释放；唤醒后重试 `Saved` 可读 | `device-reports/freeze-recovery.txt`、`test-logs/freeze-recovery-filtered.logcat` | PASS |
| 熄屏超过 180 秒后恢复 | 同上，实际熄屏窗口 301s | 301s 后脚本唤醒并拉起主界面，宿主恢复后按原参数重试成功；不自动重试、不重复发布 | `device-reports/freeze-recovery.txt` | PASS |
| 真正冻结达到超时阈值并恢复 | 新增 `Release02FreezeRecoveryDeviceTest.frozenProcessWhileForegroundTimesOutSafelyAndAllowsRetry`；外部脚本 `run_stop_freeze_recovery.sh` 以 `run-as kill -STOP` 冻结 200s（>180s）后 `SIGCONT`，前台未被撤销 | 终态 `Failed(kind=Timeout, message=导出长时间无进度…请重试。)`；日志 `failed`；诊断 `stalled=true`、`sinceProgressMs=200455`；临时文件清理、WakeLock 释放、`publishedCount=0`；重试 `Saved` 可读 | `device-reports/true-freeze-timeout.txt`、`test-logs/true-freeze-filtered.logcat` | PASS |
| 导出中进程被系统终止后重启 | `Phase105ExportKillRecoveryDeviceTest` 两阶段（120s 导出编码中强杀进程；新进程 `restore()`） | 恢复为 `Interrupted` 原任务 ID；不发布半成品；同进程新导出 `Saved` 且可读 | `device-reports/process-kill-recovery.txt` | PASS |
| 批量导出中断后恢复 | AI 片段批量两阶段强杀恢复（真实 3 片段）；项目批量中断/恢复语义由 JVM `ProjectExportCoordinatorTest` 覆盖 | AI 阶段 1 首段成功、次段 Running 时强杀；阶段 2 恢复为 Succeeded/Failed(可重试)/Pending，仅重试未完成片段，首段 URI 不变、相册数量 1；最终 3 片段成功 | `device-reports/d3-ai-recovery-metadata.txt`、`media-verification/clip1~3.verify.txt` | PASS（AI 批量真机；项目批量真机强杀 NOT TESTED，JVM 覆盖） |
| AI 片段导出中断后恢复 | 同上 `AiClipRecoveryDeviceTest` 两阶段 | 通过；无重复导出已成功片段，重试后 3 个独立文件均成功 | `device-reports/d3-ai-recovery-metadata.txt` | PASS |
| 中断后按原参数手动重试 | Home 中断 / 熄屏恢复 / 真实冻结超时三场景均执行 3s 同规格重试 | 均 `Saved` 且相册 URI 可读；非自动重试，由测试/用户显式提交 | 上述对应证据 | PASS |
| 已保存作品保留及重复发布检查 | 各中断/恢复场景断言 | Home/熄屏/真实冻结中断 `publishedCount=0`；AI 强杀恢复首段 `publishedCount=1`、URI 不变；Phase105 新导出成功；重试产物可读 | 上述对应证据 | PASS |

## 4. 专项 C3 媒体产物检查（ffprobe / ffmpeg）

| 文件 | 容器/编码 | 分辨率/帧率 | 时长/帧数 | PTS | 音频/同步 | 全量解码 | 可读/发布 | 状态 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 30s720p30_front.mp4 | MP4 / H.264 High | 1280×720@30 | 30.000s / 900 帧 | 900 packets，无回退/重复，max_gap=0 | 纯弹幕无音轨（预期） | `ffmpeg_decode=OK`，0 黑段 | 1,913,447 bytes；相册发布可读 | PASS |
| 3m1080p30_composition_audio.mp4 | MP4 / H.264 High + AAC LC 44.1k 双声道 | 1920×1080@30 | 180.000s / 5400 帧；音频 7752 packets | 视频/音频均无回退/重复；尾部视频 179.999989s、音频 180.001497s，轨道尾差 1.1ms | 音轨存在且与视频同步，尾部原始尾差 1.508ms | `ffmpeg_decode=OK`，0 黑段，首尾亮度均值 131.3/131.3 | 25,625,381 bytes；可读 | PASS |
| 10m1080p30_foreground.mp4 | MP4 / H.264 High | 1920×1080@30 | 600.000s / 18000 帧 | 18000 packets，无回退/重复，max_gap=0 | 纯弹幕无音轨（预期） | `ffmpeg_decode=OK`，0 黑段，首尾亮度 172/169.6 | 80,240,232 bytes；可读 | PASS |
| AI 恢复 clip1/2/3.mp4 | MP4 / H.264 + AAC | 960×540@30 | 3s/90 帧、5s/150 帧、3s/90 帧 | 全部无回退/重复 | 音频 packets 129/216/129，时间范围与视频一致 | 全部 `ffmpeg_decode=OK`，0 黑段 | 首段 URI 不变、`publishedCount=1`；重试后无重复文件 | PASS |

附加事实：
- 所有中断场景 `tempExists=false`、`publishedCount=0`（无半成品）；`finishLocked` 对已进入发布提交点的任务先 `gallery.recover/checkPublished` 对账，不重复发布。
- 强杀/重启恢复不自动续编/不自动重试；恢复状态为 `Interrupted` / 未完成片段 `Failed(retryable)` / `Pending`，仅显式重试。
- 10m 证据中的 `diagnostics` 为 `stage=Saving progress=99 stalled=false`，长导出/校验未被误判卡死。

## 5. 语义冲突核查（`Release02FreezeRecoveryDeviceTest` 与 D3 新状态机）

- **原测试假设**：熄屏后进程被 HarmonyOS 冻结 301s，解冻后由 watchdog 归类为 `Failed(Timeout)`，随后重试成功；且测试绕过 UI 直接提交导出，默认编码可立即开始。
- **D3 新契约**：① 编码必须在“权限齐备 + 进度页可见 + 交互前台”后才开始；② 熄屏/切后台会触发前台资格撤销，当前任务应安全中断（`Interrupted`），区别于用户取消（`Cancelled`）；③ 只有真正发生冻结且无系统撤销达到阈值时归为 `Failed(Timeout)`。
- **冲突**：旧测试在 D3 合入后既会因未上报进度就绪而永久等待，又会在熄屏场景错误期待 `Timeout`。若按旧断言通过，等同于否定 D3 的前台导出策略。
- **处理（未删除测试、未弱化断言）**：
  1. 两处直接提交设备测试在 `submit` 后显式模拟“进度页已可见”上报 `setProgressUiReady(true)`（与真实导出页行为一致，`beginRun` 清空旧 ready）。
  2. 熄屏场景改为断言：`Interrupted`、journal `interrupted`、`publishedCount=0`、临时文件清理、WakeLock 释放、301s 后回前台手动重试 `Saved` 可读。
  3. 新增“真实进程冻结超时”设备测试（前台未撤销，`SIGSTOP` 200s > 180s 阈值）：断言 `Failed(Timeout)`、诊断 `stalled=true`、清理与重试成功。
  4. `10m1080p30_background_home` profile 同步改为按 Home 触发安全中断并验证重试，不再期待后台继续导出。
  5. 在 `integration-review.md` 记录该语义变更与验证对应关系。

## 6. 结论

- #129 的前台导出稳定性、WakeLock、卡死检测、结构化诊断、冻结/中断后的安全归类与可重试收敛均已实现并有真机/自动化证据。
- HarmonyOS 熄屏/后台“连续不间断导出”仍受 OEM 系统策略限制，不属于可用能力；当前产品策略为前台导出，切后台/熄屏安全中断并保留已发布作品，符合 Issue 原本“前台 PASS、后台/熄屏受限”的验收口径。
