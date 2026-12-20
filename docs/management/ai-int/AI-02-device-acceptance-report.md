# AI-02 直播分析工作台 · Phase 11.5 真机验收报告

日期：2026-12-20（CST）
关联 Issue：#26（AI-02 工作台）、#53（离线缓存/Worker 状态/任务恢复）、#54（原片预览比例）
基线：`main` @ `25845d4739c7d089d412d01ded59eec38ff8dcfb`（2026-12-20，含 PR #112）
验收分支：`codex/ai-02-device-acceptance`（仅新增测试与文档，未修改生产代码）
设备：HUAWEI NOH-AN00 / Android 12 / API 31（HarmonyOS `NOH-AN00 4.2.0.196(C00E182R6P6)`）
被测 APK SHA-256：app-debug `7c74941ddbf03beec74e72f975eacbc93e2af1215c039af69863d33481f5b01b`；androidTest `52390c334263fc2bbf8a1e302418942d5d70c6b8f1d75516c04f0807ab398c79`
证据目录：[AI-02-device-acceptance](evidence/AI-02-device-acceptance/)；执行记录见 [build-and-execution.txt](evidence/AI-02-device-acceptance/build-and-execution.txt)，设备信息见 [device-info.txt](evidence/AI-02-device-acceptance/device-info.txt)。

## 1. 执行前审计

| 审计项 | 结论 |
|---|---|
| 最新 main SHA | `25845d4739c7d089d412d01ded59eec38ff8dcfb`；验收分支基于该提交创建，初始工作区干净 |
| #26 状态 | OPEN（P1）。最新评论确认 AI-02 主体已进入 main，剩余为真实服务联调/设备验收与 #53/#54 等收口；未重新开发工作台 |
| #53 状态 | OPEN（P2）。G3-fix 已实现离线只读缓存、诚实离线标签、warning 中文映射；SIGTERM 历史现象在 G3-fix 11 次模拟未复现；要求 G4 同轮真机复验 |
| #54 状态 | OPEN（P2，bug）。G3-fix 已实现按显示宽高比（含旋转元数据）等比适配；缺少真实设备复验；本轮完成真机复验 |
| AI-02 相关 PR | PR #45（AI-02 Fake 基线）、#57（联调）、#66（G4 收尾）、#67/#69（AI-03）、#75（AI-03 证据）、#112（统一创作入口，最新 main）均已合并；无未合并的 AI-02 修复分支 |
| 现有测试报告 | 已读 `G3-fix-report.md`、`G4-final-acceptance-report.md`（#53/#54 当时为 NOT TESTED）、AI-03 报告（Compose 23/23）。本轮不重复已有 JVM 单元测试，只补缺失的 Android 真机测试 |
| 代码审计 | `DefaultAiRepository`（会话代次、幂等日志、按账号 FileAiSnapshotStore、revision/result_version 单调合并、离线 `jobSnapshot`）；`AiWorkspaceViewModel`（只读恢复、离线标记、门禁、预览目标、账号切换清空）；`AiPreviewScreen`（按 `displayedSize` 等比适配、绝对毫秒→微秒单次转换）；`FileAiStores`（文件权限/哈希目录隔离）；Fake/Debug 仅在 `AI_USE_FAKE=true` 生效 |

## 2. 测试素材与视频规格

所有视频夹具均来自仓库 `app/src/androidTest/assets/video/`，不涉及真实直播素材：

| 夹具 | 编码尺寸 | 旋转元数据 | 显示尺寸 | 时长 | 用途 |
|---|---|---|---|---|---|
| `region_marks.mp4` | 540×960 | 0 | 540×960（9:16） | 2s | 竖屏比例、尺寸变化、标记色检查 |
| `region_marks_landscape.mp4` | 960×540 | 0 | 960×540（16:9） | 2s | 横屏比例、标记色 |
| `sample_h264_aac.mp4` | 320×240 | 无旋转元数据（0） | 320×240（4:3） | 2s | 4:3 / 缺少旋转元数据 |
| `region_marks_rotated.mp4` | 540×960 | 90（平台读作 270） | 960×540 | 2s | 旋转 90° 场景；显示「绿顶/红底/黄左/青右」 |
| `region_marks_rotated_270.mp4` | 540×960 | 270（平台读作 90） | 960×540 | 2s | 旋转 270° 场景；显示「红顶/绿底/青左/黄右」 |
| `color_switch.mp4` | 320×240 | 0 | 320×240 | 2s（0–1s 红、1–2s 蓝） | 章节/高光定位、暂停/继续、重新打开 |
| `drift_30s.mp4` | 640×360 | 0 | 640×360（16:9） | 30s（首帧红闪、其余蓝底） | 长视频非零起点高光 11s 定位 |

AI 服务数据：使用 `phase11-examples.json` 的 v1（partial_failed，仅总结）与 v2（completed，含 1 个章节 `11_000–15_000ms` 与 1 个高光 `h1 11_000–41_000ms`）模型，通过测试内脚本化 `AiMobileApi` 注入网络响应与断网；不访问真实服务、不消耗任何模型费用。

## 3. 测试场景与结果

### 任务 A：离线缓存（#53）— **PASS**

| 验收点 | 结果 | 依据 |
|---|---|---|
| 在线完成后缓存总结/章节/高光 | PASS | `Ai02CacheAndAccountDeviceTest.completedResultIsCachedReadableOfflineAndRefetchedAfterCacheClear`：生产 `DefaultAiRepository` 同步 v2（summary/chapters/highlights）后真实文件落盘，缓存文件存在 |
| 断网后重新进入工作台可展示缓存 | PASS | 新建 Repository/ViewModel 冷启动（仅真实文件存储）且脚本化网络断网：`jobSnapshot` 返回 v2 完整结果；ViewModel 进入 `Results`，`offline=true`，章节 1、高光「回应观众」展示，`syncError=模拟断网` |
| 缓存缺失明确状态、不展示假结果 | PASS | `Ai02WorkspaceDeviceTest.missingCacheOfflineShowsExplicitFailureWithoutFakeResult`：仅登录无快照时 `result=null/status=null/offline=false`，首页摘要「任务待恢复同步」；触发同步后显示明确网络错误，不伪造结果 |
| 缓存版本变化正确失效 | PASS | 将快照 `snapshot_version` 改为 999 及写入损坏 JSON：`jobSnapshot` 均返回 `null`（不展示半截数据） |
| 不同任务不串用缓存 | PASS | 同账号 `job_demo` 与 `job_other` 各自缓存且内容互不覆盖；`job_unknown` 返回 null |
| 缓存重排不隐式发起付费分析 | PASS | 离线读取/同步失败/前后台切换全程脚本化 API：`create/retry/cancel/reanalyze` 调用均为 0；离线尝试 `OpenReanalysis` 不进入重排页 |
| 缓存恢复不覆盖更新版本 | PASS | `newerVersionWinsAndStaleResponseDoesNotDowngradeCache`：v1→v2 后服务端回退返回 v1 旧响应，缓存保持 `resultVersion=2/completed/高光`；冷启动读取仍为 v2 |
| 清除缓存后可重新获取 | PASS | 删除真实快照目录后 `jobSnapshot=null`；在线 `syncJob` 重新拉取并重建缓存文件（`statusCalls=1 resultCalls=1 file=true`） |
| 在线已同步不显示「离线缓存」 | PASS（JVM/既有覆盖） | `AiWorkspaceViewModelTest.restoredResultIsNotLabelledOfflineWhenTheConfirmingSyncSucceeds` 通过（本轮全量 JVM 787）；真机离线标签在同步失败时显示已由上面的 ViewModel 测试验证 |

原始证据：[cache-offline.txt](evidence/AI-02-device-acceptance/cache-offline/cache-offline.txt)、[cache-version.txt](evidence/AI-02-device-acceptance/cache-version/cache-version.txt)、[cache-missing.txt](evidence/AI-02-device-acceptance/cache-missing/cache-missing.txt)、[workspace-offline.txt](evidence/AI-02-device-acceptance/workspace-offline/workspace-offline.txt)。

### 任务 B：视频预览与比例适配（#54）— **PASS**

真实 `ExoVideoPlayer` + 真实 `AiPreviewScreen`（`Ai02PreviewDeviceTest`，6 项 + 1 项非零起点长视频，共 7 项）：

| 场景 | Surface 实际尺寸/比例 | 期望显示比例 | 标记色/画面核对 | 结果 |
|---|---|---|---|---|
| 9:16 竖屏（540×960） | 864×1536 / 0.5625 | 0.5625 | 顶部黄、左中红、右中绿；上下留黑边正确 | PASS |
| 9:16 预览区域变窄（260dp） | 441×784 / 0.5625 | 0.5625 | 定位位置 500000us → 500000us 不变 | PASS |
| 16:9 横屏（960×540） | 1152×648 / 1.7778 | 1.7778 | 上半红/下半绿标记正确 | PASS |
| 4:3 且无旋转元数据（320×240） | 1152×864 / 1.3333 | 1.3333 | 非黑画面采样 6/6 点通过，rotationDegrees=0 | PASS |
| 旋转 90° 夹具（平台 rotation=270，显示 960×540） | 1152×648 / 1.7778 | 1.7778 | 绿顶/红底/黄左/青右全部命中；时间轴位置 500000us | PASS |
| 旋转 270° 夹具（平台 rotation=90，显示 960×540） | 1152×648 / 1.7778 | 1.7778 | 红顶/绿底/青左/黄右全部命中；时间轴位置 500000us | PASS |
| 不同分辨率（320×240 / 540×960 / 640×360 / 960×540） | 各 Surface 比例均与显示尺寸一致（误差 ≤0.02） | 对应显示比例 | 全部画面铺满视图且无拉伸/裁切标记 | PASS |

- 结论：按视频实际显示宽高比（包含旋转元数据）等比适配，留黑边，不拉伸、不裁切关键画面；预览区域宽度变化不改变原始定位时间戳；旋转元数据由播放器应用到输出面且不影响时间轴。
- 截图与布局数据：[preview/](evidence/AI-02-device-acceptance/preview/)。

### 任务 C：账号切换与数据隔离 — **PASS**

| 验收点 | 结果 | 依据 |
|---|---|---|
| A 登录产生结果 → 退出 → B 登录 | PASS | 真实文件凭据/快照存储：A（alice）登录并同步 `job_demo` 后 `logout()` 清空凭据，B（bob）登录成功 |
| B 不得读取 A 的任务/缓存 | PASS | B 下 `jobSnapshot("job_demo")=null`；`syncJob("job_demo")` 收到 404 拒绝；B 只能看到自己的 `job_bob` |
| 缓存目录按账号隔离 | PASS | 两个账号在快照根目录下使用不同哈希目录，各自目录仅含本账号任务文件 |
| 再次登录 A 恢复 A 数据 | PASS | 重新登录 A 后 `jobSnapshot("job_demo")` 返回 v2 高光结果且同步成功；B 的任务对 A 不可见 |
| UI 切换账号清空旧结果 | PASS | `Ai02WorkspaceDeviceTest`：退出登录后界面 `session=LoggedOut/result=null/screen=null`；登录 B 后 `jobId=null/result=null`，不得恢复 A 结果 |
| 迟到旧账号响应不污染新账号 | PASS（JVM） | 既有 `AiSessionJournalAndConsistencyTest.pendingAccountARequestSwitchingToBDoesNotDeliverResultToB`、`AiWorkspaceViewModelTest.activeToActiveAccountSwitchDiscardsLateRestoreResponseAndKeepsAccountsIsolated` 随全量 JVM 通过 |

原始证据：[account-isolation.txt](evidence/AI-02-device-acceptance/account-isolation/account-isolation.txt)、[workspace-offline.txt](evidence/AI-02-device-acceptance/workspace-offline/workspace-offline.txt)。

### 任务 D：原片定位 — **PASS**

| 验收点 | 结果 | 依据 |
|---|---|---|
| 点击章节定位目标正确 | PASS | ViewModel 设备测试：`PreviewChapter(0)` → 预览目标 `11000–15000ms`、`chapterIndex=0`，原片就绪且非缺失；真实播放器定位到 `1500ms` 章节目标时画面为蓝色（与源时间一致） |
| 点击高光定位目标正确 | PASS | `PreviewHighlight("h1")` → 目标 `11000–41000ms`、`highlightId=h1`；真实播放器定位 `500ms` 高光目标显示红色 |
| 时间戳与播放位置一致 | PASS | `color_switch.mp4`：目标 500ms → `positionUs=500000`；目标 1500ms → `1500000`；误差 ≤20ms |
| 非零起点片段定位正确 | PASS | 长视频 `drift_30s.mp4` 高光目标 `11000ms` → `positionUs=11000000`，呈现蓝底（源 0s 首帧为红闪，证明不是从 0 开始） |
| 暂停/继续后定位正确 | PASS | 从 500ms 播放至 1.288s 暂停，画面为蓝；点击「定位起点」回到 `500000us` 红色画面 |
| 旋转视频不影响时间轴 | PASS | 旋转 90/270 夹具均定位到 `500000us`，输出方向与标记色正确 |
| 重新打开预览恢复合理位置 | PASS | 关闭预览后以 `1500ms` 目标重新打开，重新定位 `1500000us` 并显示蓝色画面 |

原始证据：[positioning.txt](evidence/AI-02-device-acceptance/preview/positioning.txt)、[nonzero-target.txt](evidence/AI-02-device-acceptance/preview/nonzero-target.txt)、[workspace-offline.txt](evidence/AI-02-device-acceptance/workspace-offline/workspace-offline.txt)，以及对应 PNG 截图。

### 任务 E：任务状态恢复与费用保护 — **PASS WITH NOTES**

| 场景 | 结果 | 依据 |
|---|---|---|
| 应用切后台/回前台 | PASS | 设备 ViewModel 测试：终态缓存结果在 `onForeground(false→true)` 后保持完整；不额外触发 `syncJob`/结果拉取；`reanalyze=0`；运行中任务的离页/回页与轮询由 JVM `leavingPageKeepsTaskRunningAndResumeRestoresScreenAndSavedStateRestoresJob` 覆盖 |
| 应用进程被系统终止（真实强杀） | PASS | `Ai02RecoveryDeviceTest.phase1` 使用 `Process.killProcess` 终止应用进程（`am instrument` 返回 `Process crashed.`）；全新进程离线恢复账号会话与 v2 缓存 |
| 设备重新启动 | PASS | 强杀后执行 `adb reboot`，确认 `sys.boot_completed=1` 且 `/proc/uptime=31.93s`（真实重启）；阶段 2 在重启后恢复结果：`resultVersion=2 / Completed / highlights=1 / chapters=1`，`offlineSyncFailure=true`，`create/retry/reanalyze=0` |
| 网络断开与恢复 | PASS | `networkRecoveryAfterServerCompletionFetchesFinalResultWithoutDuplicatePaidCalls`：客户端最后缓存 v1 partial_failed，断网期间保持 v1；恢复网络后服务端已完成到 v2，客户端只读同步取得 `Completed/v2/高光1`，不产生额外 create/retry/cancel/reanalyze 调用 |
| Worker 执行期间应用退出 | PASS（Fake 上传链路真机 + 既有真实上传协调器 JVM） | 设备 `Ai02WorkspaceDeviceTest.interruptedUploadRestoresAndResumesWithoutDuplicateCreation`：Fake 上传执行中中止，重建 ViewModel 恢复为 `Interrupted(recoverable=true)` 且无 jobId；用户确认恢复后复用同一 taskId 完成唯一创建（`createdJobs=[job_demo]`，创建幂等键 distinct=1） |
| 任务已完成但客户端未收到最终响应 | PASS（脚本化服务端 + 生产 Repository） | 同上 network recovery 场景：离线期间服务端完成任务，客户端未收到最终响应；重连后只读同步到 v2，不重新创建/不重复计费 |
| 状态不回退、不重复付费 | PASS | 全量 JVM 787 通过（含 revision/result_version 单调、401 过期、未知结果保护、幂等键复用、崩溃恢复）；设备缓存/版本/网络恢复/前后台测试脚本化 API 的付费调用计数均为 0 |

**说明**：进程强杀与设备重启测试使用生产 `DefaultAiRepository` + 真实文件凭据/快照/幂等日志存储 + 脚本化 API；未调用真实后端，因此不宣称真实服务端的任务重建已在本轮复测（历史 G4-B-R3 真实任务闭环见 `G4-final-acceptance-report.md`，本轮未产生新费用）。

原始证据：[recovery-metadata.txt](evidence/AI-02-device-acceptance/recovery/recovery-metadata.txt)、[reboot-step.txt](evidence/AI-02-device-acceptance/recovery/reboot-step.txt)、[network-recovery.txt](evidence/AI-02-device-acceptance/network-recovery/network-recovery.txt)、[upload-recovery.txt](evidence/AI-02-device-acceptance/upload-recovery/upload-recovery.txt)、[workspace-offline.txt](evidence/AI-02-device-acceptance/workspace-offline/workspace-offline.txt)。

## 4. 自动化测试结果

| 测试 | 设备/环境 | 结果 |
|---|---|---|
| 新增 `Ai02CacheAndAccountDeviceTest`（4 项）、`Ai02WorkspaceDeviceTest`（3 项）、`Ai02PreviewDeviceTest`（7 项） | NOH-AN00 / API 31 | **14/14 PASS**（19.085s） |
| 新增 `Ai02RecoveryDeviceTest` phase1 + 真实重启 + phase2 | NOH-AN00 / API 31 | phase1 预期 `Process crashed.`；重启后 phase2 **1/1 PASS**（0.13s） |
| 既有 `AiWorkspaceScreenTest` + `AiHomeIntegrationTest` | NOH-AN00 / API 31 | **27/27 PASS**（41.918s） |
| 既有 `Ai02EvidenceTest`（关键页面截图） | NOH-AN00 / API 31 | **14/14 PASS**（18.608s） |
| 全量 JVM `./gradlew :app:testDebugUnitTest --rerun` | 本机 | **787 tests / 0 failures / 0 errors / 0 skipped** |
| `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest` | 本机 | BUILD SUCCESSFUL |
| `JAVA_HOME=<JDK17> ./gradlew :app:lintDebug` | 本机 | BUILD SUCCESSFUL，0 error / 119 warning / 1 hint |

日志：[ai02-all-new-tests.log](evidence/AI-02-device-acceptance/logs/ai02-all-new-tests.log)、[ai02-compose-tests.log](evidence/AI-02-device-acceptance/logs/ai02-compose-tests.log)、[ai02-evidence-tests.log](evidence/AI-02-device-acceptance/logs/ai02-evidence-tests.log)、[ai02-recovery-phase1.log](evidence/AI-02-device-acceptance/logs/ai02-recovery-phase1.log)、[ai02-recovery-phase2.log](evidence/AI-02-device-acceptance/logs/ai02-recovery-phase2.log)、[jvm-testDebugUnitTest.log](evidence/AI-02-device-acceptance/logs/jvm-testDebugUnitTest.log)、[lint-summary.txt](evidence/AI-02-device-acceptance/logs/lint-summary.txt)。

新增测试文件（不修改生产代码）：
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/ai/Ai02DeviceTestSupport.kt`
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/ai/Ai02CacheAndAccountDeviceTest.kt`
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/ai/Ai02RecoveryDeviceTest.kt`
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/ai/Ai02WorkspaceDeviceTest.kt`
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/ai/Ai02PreviewDeviceTest.kt`

## 5. 截图与原始日志

- [preview/](evidence/AI-02-device-acceptance/preview/)：9:16 全宽/窄屏、16:9、4:3、旋转 90/270、500ms/1500ms/暂停/重新打开、11s 非零起点真实设备截图与布局/标记色文本。
- [states/](evidence/AI-02-device-acceptance/states/)：本次 NOH-AN00 现场生成的登录、授权、上传、运行、部分失败、高光结果（深色/浅色）、总结、弹幕、重新推荐、预览 14 张页面截图。
- 各场景元数据文本：`cache-offline`、`cache-version`、`cache-missing`、`network-recovery`、`account-isolation`、`workspace-offline`、`upload-recovery`、`recovery/recovery-metadata.txt`、`recovery/reboot-step.txt`。
- `logs/`：三条设备测试原始输出、强杀两阶段日志、JVM 全量日志、Lint 摘要。

## 6. 已修复缺陷

**本轮无生产代码改动，无新增修复项。**

- #53 的离线只读缓存、离线标签与 warning 文案已在 main 的 G3-fix 实现，本轮在 NOH-AN00 上用生产 Repository/真实文件存储 + 脚本化网络边界复验通过。
- #54 的等比适配已在 main 的 G3-fix 实现，本轮在 NOH-AN00 真实 `ExoVideoPlayer` + 真实 `AiPreviewScreen` 上完成 9:16/16:9/4:3/旋转 90/270/不同分辨率与定位复验通过。
- 本轮未发现需要修复的阻断性 P1 新缺陷，未创建重复 Issue。

## 7. 尚未完成事项与限制

1. **未调用真实 AI 服务**：按零费用约束，网络全部通过测试内脚本化 `AiMobileApi`；真实 aiInt 服务联调及真实任务结果准确性沿用历史 G4-B-R3 报告，本轮未复测、未新增费用。
2. **#53 后端 Worker SIGTERM（P3）**：Android 侧离线缓存与标签已复验；后端 worker 的 SIGTERM 偶发现象未在本轮 Android 任务中重复压测，保留为后端部署前观察项。
3. **真实上传协调器与真实 OSS 中断**：设备侧用 Fake 上传链路验证了 Worker 中断/恢复/幂等键复用；真实 `AiAudioUploadCoordinator`（OSS/HTTP）中断与未知创建结果由既有 JVM 测试覆盖，未在真机联网复测。
4. **其他设备**：仅 NOH-AN00 可用，iQOO Neo 10 等跨设备矩阵未执行。
5. **原片 URI 跨进程重关联**：进程重启后原片访问权限丢失时显示「原片暂时不可用」并需重新关联的行为由既有 JVM/Compose 用例覆盖；本轮真机恢复测试中未恢复失效原片的真实相册 URI 重新授权流程。
6. 本轮未做性能/内存基准测试。

## 8. #53、#54 最新状态

| Issue | 最新状态 | 本轮结论 | 建议 |
|---|---|---|---|
| #53 `[P2][AI-INT] G3 真机：离线无法打开已缓存结果等问题` | OPEN | **PASS WITH NOTES**（离线缓存读取、缺失/版本失效、离线标签、真实重启恢复均通过；后端 worker SIGTERM 未重测） | 审核本报告与 PR 后，可关闭 Android 侧缓存/恢复验收项；SIGTERM 作为后端部署前观察项保留 |
| #54 `[BUG][P2] AI 原片预览将竖屏视频横向拉伸` | OPEN | **PASS**（9:16/16:9/4:3/旋转 90/270/不同分辨率/无旋转元数据均等比适配、不拉伸不裁切，定位时间轴一致） | 审核本报告与 PR 后关闭 |

## 9. 最终结论汇总

| 验收项目 | 结论 |
|---|---|
| 离线缓存（任务 A / #53） | PASS（在线已同步标签为 JVM 覆盖） |
| 视频预览与比例适配（任务 B / #54） | PASS |
| 账号切换与数据隔离（任务 C） | PASS |
| 原片定位（任务 D） | PASS |
| 应用切后台/回前台 | PASS |
| 进程强杀与设备重启恢复 | PASS |
| 网络断开与恢复 / 未知最终响应 | PASS（脚本化服务端） |
| Worker 执行期间退出恢复 | PASS（Fake 上传真机 + 真实上传 JVM） |
| 不重复付费分析 | PASS |
| #53 明确验收结论 | PASS WITH NOTES |
| #54 明确验收结论 | PASS |
| 无未处理 P1 阻断缺陷 | PASS（本轮无新增 P1） |
