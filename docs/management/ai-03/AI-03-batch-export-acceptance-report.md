# AI-03 / Phase 11.7 多片段批量导出专项验收报告

日期：2026-12-20（CST）
基线：`main` @ `e0ecaf66e63c8fc047837cdd414829da50189d6c`（2026-12-20 00:52:35 +0800）
验收分支：`codex/ai-03-batch-export-acceptance`
设备：HUAWEI NOH-AN00 / Android 12 / API 31（HarmonyOS 4.2.0.196）
构建：Debug APK SHA-256 `8caa406268955a3466506aebf2da557e7fdea6056b5508db565273cae5db9db4`；AndroidTest APK SHA-256 `c7d218a435cb76bf1329fec9b0f52471b605c51e53d0b6b26ec39c1d76bad243`
证据目录：[evidence](evidence/)；执行与构建记录见 [build-and-execution.txt](evidence/build-and-execution.txt)，设备信息见 [device-info.txt](evidence/device-info.txt)。

## 1. 总结论

**PASS WITH NOTES**

- 多片段批量导出、串行执行、部分失败与重试、取消与进程强杀恢复、文件命名唯一性、视频/音轨/画面、弹幕时间同步、相册播放与剪映导入均已在本轮 NOH-AN00 真机或真实导出链路中验证通过。
- **App 单入口完整手工流程为 FAIL（FAIL / 被既有 Issue #95 阻断）**：Debug Fake 环境中「重试高光」后的样例结果指纹与真实导入素材不一致，结果页无法完成本地片段导出；Release 构建 AI 服务默认关闭。按任务约束不修改 AI-01/AI-02 与 Fake 后端业务，本项不修复，仅记录。
- 本分支**未修改任何生产代码**，仅补充缺失的 JVM 回归测试、真机验收测试、证据与报告。
- 新发现 1 个非阻断性取消竞态问题（[Issue #111](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/111)），已在审计与缺陷表列出，未在本轮修改生产代码。

## 2. 最终验收结论

| 验收项目 | 结论 | 依据摘要 |
|---|---|---|
| 多片段批量导出逻辑 | PASS | 3 个独立 `ExportPlan` 串行导出 3 个独立 MP4（Scene A）；JVM 独立计划与重试回归 |
| 串行执行 | PASS | Scene A 真机观测 `maxConcurrentRunning=1`，执行顺序与 3 个片段一致；JVM 逐片提交断言 |
| 部分失败与重试 | PASS | Scene B 真机中间片段失败、第一/第三成功；仅重试失败片段，已成功片段 URI 不变且相册计数仍为 1（失败在授权层可控注入，见 §5.2 限制） |
| 取消与恢复 | PASS WITH NOTES | Scene C 取消当前+剩余片段均 `Cancelled`、无相册产物；真实 `Process.killProcess` 强杀后恢复为 `Succeeded/Failed(retryable)/Pending` 并仅重试未完成片段；存在提交前取消窗口竞态 #111（未阻断本轮验收） |
| 文件命名与唯一性 | PASS | 同名同区间两片段真机生成 `…_00h00m03s-00h00m05s.mp4` 与 `…_2.mp4`，URI 不同且相册各 1 条 |
| 视频音轨与画面 | PASS | 所有真机产物 ffprobe 可解析：H.264 High 960×540 30fps + AAC LC 44.1kHz 立体声；首帧/红闪/弹幕关键帧已核对 |
| 弹幕时间同步 | PASS | 3 个片段共享 `offset=+500ms`：文本像素在输出 2.0s 前后由 949→2182、2189→3430、3438→4677；2.0s 前无提前出现，偏移仅应用一次 |
| 相册播放 | PASS | 图库 Movies 相册列出 5s 成片，可打开并播放（两行弹幕可见）；华为视频播放器同样可播放 |
| 系统分享 | PASS WITH NOTES | 系统分享面板可见并选中「剪映」；使用与 `GalleryActions.openVideo` 相同的 `ACTION_SEND` video/mp4 + content URI + 读权限 Intent 实测。受 #95 阻断，未在 App 队列页按钮手工触发 |
| 剪映导入 | PASS | 分享至剪映后进入 `com.lemon.lv/...EditActivity`，预览与时间线出现 5s 成片（蓝底+弹幕，无烧录字幕） |
| App 完整操作流程 | FAIL | 手工走到「部分分析已完成」；Debug Fake 重试后指纹不一致（Issue #95，OPEN）导致无法完成审核→批量导出→成片的手工闭环；Release AI 门禁关闭 |

## 3. 任务 1：现状审计

| 检查项 | 现有实现 | 测试证据 | 缺口 | 结论 |
|---|---|---|---|---|
| 1. 多片段独立构建 `ExportPlan` | `AiClipExportCoordinator.exportOne` 逐片段调用 `AiClipPlanFactory.build(item.clip, asset, prepare)`；每个 `AiClipSnapshot` 独立保存 source、range、danmaku、style、fps、mode、title | JVM `AiClipRulesTest`、`AiClipExportCoordinatorTest`（新增 `separateClipPlansIsolateRangeAndApplyDanmakuOffsetOnlyOnce`）；真机 Scene A 三份独立产物 | 无 | PASS |
| 2. 严格串行执行 | `runQueue` 循环 `nextPending` → `exportOne` 等待当前片段终态后才取下一个；单 `worker`；启动前拒绝重复队列 | JVM `startExportsSeriallyAndRetriesOnlyFailedClipsWithoutReexportingSuccess`、新增 3 片段用例；真机 Scene A `maxConcurrentRunning=1` | 无 | PASS |
| 3. 单片段失败不影响其他片段 | `exportOne` 将校验/计划构建/授权/`submit` 异常映射为片段失败；`runQueue` 非取消异常后继续循环；`terminalItem` 只映射当前 `taskId` 终态 | JVM 既有 2 片段失败映射 + 新增 `middleClipFailureDoesNotBlockThirdClip…`、`submitFailureMarksClipRetryableAndContinuesRemainingQueue`；真机 Scene B 中间失败、第三继续成功 | 真机未注入真实磁盘满/编码器崩溃（见 §7） | PASS |
| 4. 重试只重新执行失败片段 | `AiClipExportRules.retry` 仅匹配 `Failed && retryable` 且（clipId 为空或相等）；`retry` 仅在 `worker` 不活跃时启动队列 | JVM 既有仅重试失败项 + 新增 3 片段定向重试；真机 Scene B `retry(clipId)` 仅重导第二段；恢复测试 `retry(null)` 跳过 Succeeded | 无 | PASS |
| 5. 已成功片段不重复导出 | `nextPending` 只取 `Pending`；`retry` 不触碰 `Succeeded`；终态一旦写入保持 | JVM 断言 URI 不变；真机 Scene B 第一段 URI 不变、相册同名计数始终 1；强杀恢复第一段 URI 不变且不重新提交 | 无 | PASS |
| 6. 取消当前与剩余语义 | `cancel()` 置 `cancelRequested`、标记 Pending→Cancelled、对当前带 `exportTaskId` 的 Running 片段调用 `exports.cancel`；队列循环退出；剩余片段不导出 | JVM `cancelStopsCurrentClipAndMarksRemainingCancelled`；真机 Scene C 进度 >0 后取消：两片段均 `Cancelled`、相册产物计数 0 | `Running` 已发布但 `exportTaskId` 尚未写回的提交前窗口内取消，当前片段可能继续导出为 `Succeeded`（**新增 Issue #111**，窗口短暂，未阻断本轮验收） | PASS WITH NOTE |
| 7. 进程强杀后状态恢复 | 队列按账号+任务持久化；`restore()` 加载并把 Running 对账：若匹配当前导出终态则映射，否则 Failed(retryable,「上次导出被中断，可重试」)；Succeeded/Failed/Pending 原样保留 | JVM `restoreReconciles…`、`resumePendingAndRetryInterrupted…`、`reconcileMarksInterrupted…`；真机 `AiClipRecoveryDeviceTest` 真实强杀：恢复后 `[Succeeded, Failed(retryable), Pending]`，重试后 3 成功且第一段未重复 | `AiClipExportCoordinator.restore()` 对账前未先调用 `ExportRepository.restore()`；若强杀恰好发生在相册已发布但队列未持久化成功之间，该片段会保守标为 Failed 可重试，用户手工重试会生成不覆盖旧文件的新文件（安全但不自动判成功） | PASS WITH NOTE |
| 8. 片段区间/弹幕偏移/背景/输出参数隔离 | 每片段独立 snapshot；`AiClipPlanFactory.build` 每次从快照重新调用 `style.timeline(comments)`，偏移只应用一次；`keepContext=true` 保留起点前上下文弹幕；默认样式画布按素材方向选择 | JVM 新增隔离与重复构建幂等测试；真机 Scene A 三段区间 `[9,14)`、`[18,23)`、`[27,30)`，共享 `+500ms` 偏移，文本在输出 2.0s 准时出现，红闪按区间映射到 1.0/2.0/2.5s，首帧均为非零起点蓝底 | 未提供每片段自定义背景/模板选择 UI（既有范围，非本验收阻断项）；`keepContext` 会把起点前历史弹幕作为上下文行保留 | PASS |
| 9. 文件命名冲突不覆盖 | `AiClipFileName.sanitize/baseName`；`ExportCoordinator.submit` 对显式 `outputName` 走 `GalleryPublisher.resolveUniqueName`（含 `IS_PENDING` 查询，`_2`、`_3`…，穷尽后时间戳后缀） | JVM `fileNameSanitizes…` 规则；真机 `duplicateClipNamesReceiveUniqueFilenamesOnDevice` 生成基础名与 `_2`，URI/相册记录均独立 | API 28 旧版 MediaStore LIKE/路径回退未在真机验证（本轮 API 31） | PASS |
| 10. 相册发布失败不留下错误成功态 | `ExportArtifactVerifier` 通过后才写 Journal 并发布；`GalleryPublisher.publish` 使用 `IS_PENDING`，失败删除未完成记录；仅 `IS_PENDING=0` 后返回 `Saved`；`finishLocked` 会 recover 完整记录或标记失败 | JVM `ExportFailuresTest`、`AiClipExportCoordinatorTest`（StorageFull、新增 SecurityException 提交失败）；真机 Scene B 失败片段无任何相册文件且失败文案可见 | 真实磁盘耗尽、系统相册权限撤销、`publish` 写入中途异常未在真机注入验证 | PASS（逻辑/映射），真机异常注入 NOT TESTED |

### 3.1 关键代码位置

- 编排器：`app/src/main/java/com/pockt48/lrc_to_cc_video/data/ai/export/AiClipExportCoordinator.kt`
- 规则与计划工厂：`app/src/main/java/com/pockt48/lrc_to_cc_video/domain/ai/AiClipRules.kt`
- 数据模型：`app/src/main/java/com/pockt48/lrc_to_cc_video/domain/ai/model/AiClipModels.kt`
- 持久化：`app/src/main/java/com/pockt48/lrc_to_cc_video/data/ai/store/AiClipStores.kt`
- 生产导出链：`app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportCoordinator.kt`、`ExportService.kt`、`GalleryPublisher.kt`、`ExportArtifactVerifier.kt`
- 界面与 ViewModel：`app/src/main/java/com/pockt48/lrc_to_cc_video/ui/ai/AiWorkspaceViewModel.kt`、`AiClipExportScreens.kt`

## 4. 任务 2：自动化测试审计与补充

### 4.1 已有可靠覆盖（未重复编写）

- `AiClipExportCoordinatorTest`：准备阶段 allowed/warning/denied/源缺失、2 片段串行+失败重试、取消当前与剩余、警告令牌、账号隔离、损坏 fail-closed、恢复对账、仅提交未完成片段。
- `AiClipRulesTest`：命名清洗/回退/冲突序号、画布方向选择、单片段零起点 PTS + 偏移只应用一次、无弹幕片段、来源/指纹/区间校验、队列进度/终态/重试/取消/恢复规则。
- `AiClipStoresTest`：审核与队列 JSON 往返、账号隔离、损坏 fail-closed、弹幕快照。
- `AiWorkspaceViewModelTest`：审核编辑拒绝非法输入、批量确认构建独立快照与偏移/画布/音频/模式、警告门禁、指纹不匹配拒绝、冷启动恢复、账号切换清空。
- `ExportFailuresTest`：存储不足（ENOSPC/No space left）→ `StorageFull`（可重试）、权限（SecurityException / IO_NO_PERMISSION）→ `Permission`（可重试）、编码器/封装错误分类。
- `AiWorkspaceScreenTest`（真机 23/23，历史证据）：结果页多选与数量/总时长文案、审核页、批量确认参数与警告门禁、队列页状态/失败原因/打开/分享入口/重试/取消/继续按钮。

### 4.2 本轮新增测试（仅补真实缺口）

JVM（`app/src/test`）：

1. `AiClipRulesTest.separateClipPlansIsolateRangeAndApplyDanmakuOffsetOnlyOnce`
   - 两个片段不同区间、共享弹幕列表与 `+500ms` 偏移：各自时间线按区间截断，偏移只应用一次，重复构建幂等且不修改快照，文件名与区间不同。
2. `AiClipExportCoordinatorTest.middleClipFailureDoesNotBlockThirdClipAndRetryOnlySubmitsFailedMiddleClip`
   - 三片段「成功→失败→成功」，验证失败不阻断第三段、仅重试第二段、已成功 URI 不变、不重复提交。
3. `AiClipExportCoordinatorTest.submitFailureMarksClipRetryableAndContinuesRemainingQueue`
   - 首片段 `submit` 抛 `SecurityException`：标记可重试且失败原因保留，队列继续导出第二段；定向重试只增发第一段，已成功段不重复。

真机 Instrumentation（`app/src/androidTest`，新增 3 个文件）：

- `AiClipBatchDeviceSupport.kt`：夹具、状态等待、媒体轨道/时长读取、帧像素统计、MediaStore 唯一性查询、证据文件与 SHA-256。
- `AiClipBatchExportDeviceTest.kt`：
  - `exportsThreeClipsSeriallyVerifiesArtifactsDanmakuTimingAndEvidence`（Scene A + 产物/弹幕/时间同步）
  - `duplicateClipNamesReceiveUniqueFilenamesOnDevice`（同名唯一命名）
  - `partialFailureDoesNotBlockRemainingClipsAndRetryOnlyExportsFailedClip`（Scene B）
  - `cancelStopsCurrentClipAndMarksRemainingCancelledWithoutPublishing`（Scene C 取消）
- `AiClipRecoveryDeviceTest.kt`：
  - `phase1StartBatchAndKillProcess` / `phase2RestoreAfterProcessKillAndOnlyRetryUnfinishedClips`（Scene C 真实进程强杀恢复；需 adb 参数 `ai03RecoveryPhase=1/2`，普通 `connectedDebugAndroidTest` 自动跳过）。

### 4.3 测试覆盖矩阵

| 验收要点 | JVM 覆盖 | 真机覆盖 | 结果 |
|---|---|---|---|
| 两个及以上片段连续成功 | 既有 2 片段 + 新增 3 片段 | Scene A（3 片段） | PASS |
| 第一个成功、第二个失败、第三个成功 | 新增 `middleClipFailure…` | Scene B（授权层可控失败） | PASS |
| 仅重试失败片段 | 既有 + 新增 | Scene B `retry(clipId)` | PASS |
| 已成功片段不重复导出 | 既有 + 新增 | Scene B、强杀恢复 | PASS |
| 取消当前片段 | 既有 | Scene C（进度 >0 后取消） | PASS |
| 取消剩余队列 | 既有 | Scene C（Pending 全部 `Cancelled`） | PASS |
| 强杀后恢复队列 | 既有 | `AiClipRecoveryDeviceTest` 两阶段真实强杀 | PASS |
| 同名文件唯一命名 | 规则层 | `unique-names` | PASS |
| 账号切换后的任务隔离 | 既有 `restoreReconciles…IsolatesAccounts`、ViewModel 账号切换 | 未单独做真机账号切换 | PASS（JVM） |
| 片段间弹幕偏移与时间区间隔离 | 新增 `separateClipPlans…` | Scene A 三段像素证据 | PASS |
| 存储不足失败处理 | `ExportFailuresTest` + Coordinator StorageFull | 真机未注入磁盘耗尽 | PASS（JVM）/ NOT TESTED（真机） |
| 权限失效失败处理 | `ExportFailuresTest` + 新增 submit `SecurityException` | 真机未撤销相册/存储权限 | PASS（JVM）/ NOT TESTED（真机） |

## 5. 任务 3：真机多片段验收

设备：HUAWEI NOH-AN00（Android 12 / API 31），测试时间 2026-12-20 07:47–07:49（CST），APK 见 §1。原始日志：[device-test-batch.log](evidence/logs/device-test-batch.log)、[process-kill-phase1.log](evidence/logs/process-kill-phase1.log)、[process-kill-phase2.log](evidence/logs/process-kill-phase2.log)。执行结果：`AiClipBatchExportDeviceTest` **OK (4 tests)/26.8s**；强杀恢复 phase1 进程崩溃（预期）、phase2 **OK (1 test)/6.582s**。

### 5.1 场景 A：正常批量导出（PASS）

- 素材：`drift_30s.mp4`（30s，640×360，h264+aac）经真实 `VideoAssets.adopt` 导入。
- 3 个片段：`批量第一段 [9000,14000)`、`批量第二段 [18000,23000)`、`批量第三段 [27000,30000)`，共享默认绿幕模板/默认样式与 `+500ms` 弹幕偏移。
- 队列证据（[scene-a-metadata.txt](evidence/scene-a/scene-a-metadata.txt)）：
  - `maxConcurrentRunning=1`，`runningOrder=[批量第一段, 批量第二段, 批量第三段]`；
  - 3 个片段均 `Succeeded`，taskId 唯一；
  - 文件名为 `ai03-batch-9717c5_批量第X段_开始-结束.mp4`，均一次生成且唯一。
- 产物复核（ffprobe）：

| 文件 | 时长(s) | 容器/视频/音频 | 分辨率/帧率 | SHA-256 |
|---|---|---|---|---|
| `1-h1.mp4` | 5.001587 | MP4 / H.264 High / AAC LC 44.1k 2ch | 960×540 / 30fps | `7509f30949745ef153fe175281259f70d616a5bd564a76d49d9742996831c5e5` |
| `2-h2.mp4` | 5.010997 | MP4 / H.264 High / AAC LC 44.1k 2ch | 960×540 / 30fps | `f60bab7b34073d38d1377e41a4736d49a6b07e0be4786d461cff4c6d790d487e` |
| `3-h3.mp4` | 3.000181 | MP4 / H.264 High / AAC LC 44.1k 2ch | 960×540 / 30fps | `e462d48ca24026335dfca649612f4b7cdd1ea819f3f4e8e620f156a09cfeede7` |

- 原始 ffprobe 输出、MP4 与关键帧 PNG 见 [evidence/scene-a/](evidence/scene-a/)。

### 5.2 场景 B：部分失败与重试（PASS，含失败注入限制）

- 为安全、可重复地构造「单片段失败」，在测试自建 `AiClipExportCoordinator` 外层注入可控 `AiClipExportAuthorizer`：仅当 `plan.projectName=="部分失败第二段"` 且开关开启时返回 `RequiresWarning`，队列将其记为可重试失败；第一、第三片段与重试均走真实 `ExportCoordinator`/`ExportService`/Media3/产物校验/MediaStore。
- 结果（[scene-b-metadata.txt](evidence/scene-b/scene-b-metadata.txt)）：
  - 第一轮：第一段 `Succeeded`（URI `…/118404`）、第二段 `Failed/retryable=true`（文案「可控失败：第二个片段模拟授权警告未确认」）、第三段 `Succeeded`（`…/118405`）；
  - 关闭注入并 `retry(clipId=第二段)`：三段均成功，第一段 URI 仍为 `…/118404`、第三段仍为 `…/118405`，相册同名计数第一段保持 1，三份文件名/URI 唯一；
  - 时长 3.000/3.019/3.000s，均 960×540 且保留 AAC 原声。
- **限制**：失败属于授权层可控失败，不等同于真实磁盘不足、编码器失败或相册权限撤销；后者仅在 JVM 失败映射测试覆盖，标注 NOT TESTED（真机注入）。未伪造真实硬件/存储故障结果。

### 5.3 场景 C：取消与进程强杀恢复（PASS WITH NOTES）

**取消当前及剩余（PASS）**：两个 12s 片段串行导出，在第一段进入 `Running` 且 `progress>0` 后调用 `cancel()`；最终两片段均为 `Cancelled`、`filename/outputUri=null`，两个预期文件名的 MediaStore 计数均为 0（[scene-c-metadata.txt](evidence/scene-c-cancel/scene-c-metadata.txt)）。未观测到残留相册文件。

**进程强杀恢复（PASS）**：[AiClipRecoveryDeviceTest](evidence/scene-c-recovery/scene-c-recovery-metadata.txt) 两阶段真实流程：

1. 阶段 1 启动 3 片段队列，等到第一段 `Succeeded`、第二段 `Running` 且已有 `exportTaskId` 后写入交接文件并 `Process.killProcess(Process.myPid())`；`am instrument` 返回 `shortMsg=Process crashed.`，应用进程与前台导出服务同时终止（非模拟内存状态）。
2. 阶段 2 为全新进程，调用真实持久化队列 `restore()`：
   - 恢复后：`恢复第一段 Succeeded`（强杀前 URI `…/118412` 仍可读，相册计数 1）、`恢复第二段 Failed/retryable=true/「上次导出被中断，可重试」`、`恢复第三段 Pending`；
   - `retry(null)` 后：第二、第三段真实导出成功，第一段 URI 仍为 `…/118412` 且相册计数仍为 1，三份文件唯一、时长 3.000/5.016/3.000s、960×540、含 AAC 原声。
- 风险：取消在「Running 已写入但 exportTaskId 尚未回写」的提交前窗口存在竞态（Issue #111）；本轮 Scene C 在进度 >0 后取消，未覆盖该窗口。
- 语义说明：取消后的 Pending 片段标记为 `Cancelled` 且 `retryable=false`，不会出现在「继续/重试未完成片段」中；用户需返回结果页重新确认导出。这是现有产品语义，非本轮新增。

## 6. 任务 4：视频产物验证

- 所有 11 个真机产物均可被 ffprobe 正常解析，均为 MP4 容器、H.264 High 视频 + AAC LC 44.1kHz 双声道音轨，分辨率 960×540、30fps（见各证据目录 `*.ffprobe.txt` 与 `sha256sums.txt`）。
- 关键帧与像素证据（Scene A，[scene-a-metadata.txt](evidence/scene-a/scene-a-metadata.txt)）：

| 验证点 | 第一段 `[9000,14000)` | 第二段 `[18000,23000)` | 第三段 `[27000,30000)` |
|---|---|---|---|
| 首帧上下文（输出 33ms，源 0s 为红闪，应蓝底） | red=0 / blue=516783 | red=0 / blue=514569 | red=0 / blue=512302 |
| 源 10.0s 红闪映射（输出 1033ms） | red=516890（蓝=0） | — | — |
| 源 20.0s 红闪映射（输出 2033ms） | — | red=514821（蓝=0） | — |
| 源 29.5s 红闪映射（输出 2533ms） | — | — | red=510601（蓝=0） |
| 弹幕（原始 10.5/19.5/28.5s + 500ms，输出应 2.0s 出现） | 1.75s text=949；2.45s text=2182 | 1.75s text=2189；2.45s text=3430 | 1.75s text=3438；2.45s text=4677 |
| 偏移仅一次判别 | 若未偏移 1.5s 出现会在 1.75s 被检出；若重复偏移 2.5s 出现则 2.45s 无增量 | 同左 | 同左 |

- 关键帧截图已保存并人工查看：
  - `1-before-danmaku.png` 仅显示「起点前上下文弹幕」，`1-after-danmaku.png` 新增「第一段弹幕时间同步验证」；
  - `2-pulse-2033ms.png` 整帧红闪且保留上下文/第二段弹幕；
  - `3-after-danmaku.png` 在 2.45s 显示 4 行弹幕（含更早片段作为上下文的历史行，符合 `keepContext=true` 语义）。
- 未验证/仅视觉判断：逐帧 CFR/VFR 容差语义保持既有 PENDING 策略，不属于本轮范围；弹幕字体渲染细节未做逐像素 UI 设计比对，仅验证存在性与时间点。

## 7. 任务 5：真实用户流程

- 在本轮 07:46 构建上手工走查：应用首页（AI 直播创作入口可见）→ 点击「导入本地视频」→ 系统文件选择器选择成片 → 「确认素材」页（显示 00:05 · 960×540、AAC、弹幕快照）→ Fake 登录（demo/example，服务器 `https://api.example.com`）→ 「确认 AI 分析」授权页（明确说明仅上传音频、可选弹幕、费用提示、未勾选不创建任务）→ 提交后进入「部分分析已完成」页（显示各阶段、高光超时与可重试/查看结果）。
  - 对应截图：[app-flow/](evidence/app-flow/)（home / picker / source / after-login / partial）。
  - 用户能看到已选片段数量/总时长/每个片段参数、失败原因、队列状态与打开/分享入口：由既有真机 `AiWorkspaceScreenTest`（23/23）与新增设备队列证据共同支撑；失败原因在队列卡片中直接显示中文文案（Scene B 证据）。
  - 菜单跳转总体合理；结果页批量导出失败仅在页顶提示、底部按钮看似无响应的问题已存在 [Issue #96](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/96)（P2，OPEN），本轮未修复。
- **阻断**：Debug Fake 环境中重试高光后样例结果指纹（`demo-fingerprint`，901s）与真实本地素材（本机导入 5s 文件）不一致，`buildClipSnapshots` 按既有安全校验拒绝导出，无法完成 分析结果→审核→批量确认→导出→成片 的手工闭环；Release 构建 AI 服务默认关闭。对应既有 [Issue #95](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/95)（P1，OPEN）。按任务约束不修改 AI-01/AI-02 与 Fake 后端业务，本项结论为 **FAIL（被既有缺陷阻断）**。
- 相册播放、系统分享、剪映导入（使用真实导出成片 `1-h1.mp4` 推送到设备 MediaStore 后验证，验证后已清理临时文件）：
  - 相册播放：华为图库 `Movies` 相册显示 00:05 视频，打开后可见蓝底与「观众：起点前上下文弹幕」，点击播放可看到第二行弹幕进入；华为视频播放器同样可播放。截图：[ai03-gallery-photos-player.png](evidence/manual/ai03-gallery-photos-player.png)、[ai03-gallery-photos-playing2.png](evidence/manual/ai03-gallery-photos-playing2.png)、[ai03-gallery-player2.png](evidence/manual/ai03-gallery-player2.png)。
  - 系统分享：`ACTION_SEND` `video/mp4` + content URI + `FLAG_GRANT_READ_URI_PERMISSION` 打开分享面板，第 2 页出现「剪映」并成功选中。
  - 剪映导入：剪映启动加载并进入编辑页，预览显示蓝底与弹幕，时间线出现 5 秒素材（含红闪缩略图），无烧录字幕，符合“最终语音字幕由剪映处理”。截图：[ai03-jianying-import2.png](evidence/manual/ai03-jianying-import2.png)、[ai03-jianying-import4.png](evidence/manual/ai03-jianying-import4.png)。
  - 限制：受 #95 阻断，未从 App 队列页的「分享 / 导入剪映」按钮手工点击触发；实证使用与 `GalleryActions.openVideo(share=true)` 相同的系统 Intent 路径。

## 8. 缺陷与 Issue 对照表

| 问题 | 状态 | 是否阻断本次验收 | 本轮处理 |
|---|---|---|---|
| [Issue #95](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/95) Debug Fake 重试高光后指纹不一致，真实素材无法本地切片导出 | OPEN（既有，P1） | 是：阻断 App 单入口完整手工流程 | 不修复（超出约束：不修改 AI-01/AI-02 与 Fake 后端）；报告标记 FAIL |
| [Issue #96](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/96) 高光批量导出失败仅在页顶反馈 | OPEN（既有，P2） | 否 | 不修复，记录 |
| [Issue #111](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/111) 片段提交窗口内取消可能仍导出当前片段 | OPEN（本轮新建，P2） | 否（代码审计竞态，Scene C 正常路径通过） | 新建 Issue，未修改生产代码 |
| 无新增阻断 AI-03 多片段批量导出逻辑的缺陷 | — | — | 未因凑提交而修改生产代码 |

## 9. 未完成事项与未验证清单

- App 单入口完整手工流程（受 #95 阻断）：审核→批量确认→导出队列→成片→分享的手工闭环未完成。
- 真机存储耗尽（磁盘写满）、相册权限撤销、编码器/封装中途失败、相册写入中途异常注入未执行；仅有 JVM 失败分类/映射与可控授权失败注入。
- API 28 旧版 MediaStore 命名/扫描路径未验证（本轮设备 API 31）。
- iQOO Neo 10 及其他设备不可用，未执行跨设备矩阵；非 16:9 竖屏/旋转素材的 AI 多片段真机输出未在本轮补测。
- 真机账号切换期间的在途队列隔离未单独做设备用例（JVM 已覆盖队列按 scope 键隔离与界面清空）。
- 未执行性能基准/长时长多片段压力测试（本轮 3 片段、3–5s 片段）。
- 取消提交前窗口竞态（#111）未修复；强杀对账未主动调用 `ExportRepository.restore()` 的极端重复风险未修复。
- JDK 20 在本机运行 Lint 时出现 JVM C1 崩溃，Lint 已改用 JDK 17 完成；不是项目代码问题，但后续 CI 若用同版本 JDK/arm64 需关注。

## 10. 修改文件清单

测试（无生产代码修改）：
- 修改：`app/src/test/java/com/pockt48/lrc_to_cc_video/domain/ai/AiClipRulesTest.kt`
- 修改：`app/src/test/java/com/pockt48/lrc_to_cc_video/data/ai/export/AiClipExportCoordinatorTest.kt`
- 新增：`app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/ai/export/AiClipBatchDeviceSupport.kt`
- 新增：`app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/ai/export/AiClipBatchExportDeviceTest.kt`
- 新增：`app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/ai/export/AiClipRecoveryDeviceTest.kt`

文档与证据：
- 新增：本报告、`docs/management/ai-03/evidence/**`（真机 MP4、关键帧 PNG、ffprobe、队列元数据、SHA-256 清单、测试日志、手工截图）。

## 11. 构建与自动化测试结果（真实执行）

- 全量 JVM：`./gradlew :app:testDebugUnitTest --rerun` → **786 tests / 0 failures / 0 errors / 0 skipped**（109 个测试类，含本轮新增 3 项）。
- 构建：`./gradlew :app:assembleDebug :app:assembleDebugAndroidTest` → **BUILD SUCCESSFUL**。
- Lint：`JAVA_HOME=…/jdk-17.jdk/Contents/Home ./gradlew :app:lintDebug` → **BUILD SUCCESSFUL，0 error / 119 warning / 1 hint**。
- 真机：`AiClipBatchExportDeviceTest` 4/4 PASS（26.8s）；`AiClipRecoveryDeviceTest` phase1 预期崩溃、phase2 1/1 PASS（6.582s）。
- 证据完整性：`docs/management/ai-03/evidence/sha256sums.txt` 记录证据文件 SHA-256。
