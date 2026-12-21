# UE100-B 验收报告（#105 / #106 / #107）

- 验收对象：Epic #100 集中阶段 UE100-B（统一导出设置 #105、多片段合并导出 #106、旧项目兼容与安全恢复 #107）及 UE-06 实际导出补充验收
- 分支：`feature/ue100-b-export-integration`；基线 `8d19b11`（PR #140 已合入）
- 真机：OPPO PGFM10，Android 16（API 36），Debug 构建；剪映 `com.lemon.lv` 已安装
- 数据与费用：全部 AI 相关使用 Fake/fixture；未登录真实服务、未调用真实付费 ASR/LLM；仅本地真实视频解码/编码与相册/系统播放器/剪映入口验证
- 总体结论：
  - **#105（统一导出设置）通过**：统一入口、内容/范围/交付方式、片段契约、输出规格复用、批量分别导出持久化/部分失败重试/取消/重启恢复全部实现并通过 JVM、Compose 真机、真实导出真机验证。
  - **#106（多片段合并导出，P2 独立记录）通过**：按顺序单次编码合并、重叠保留、非零起点、尾部、弹幕映射、音频统一重编码、异常恢复沿用既有发布/验证链路；JVM 与真机真实合并产物 + ffprobe/ffmpeg 复核通过。
  - **#107（旧项目兼容与安全恢复）通过**：复用既有 v1→v2 幂等迁移、索引修复、损坏/高版本隔离、账号隔离、素材指纹/重新关联与 MP4 展示时长修复；既有相关 JVM 与真机回归全部通过。
  - **UE-06 导出补齐通过**：手动/AI 混合片段、分别/合并、保存重开参数顺序、无效阻止、失败重试均以真实 MP4 与自动化验证。
  - **PR #141 集中审核修复通过**：P1-01 跨项目取消/重试隔离与 P1-02 任务持久化/中断恢复已修复并通过 12 项新增确定性故障测试与真机定向验收；UE-08 审核补充（非整帧对齐合并、取消清理、失败重试）通过；P1-02 发布状态未知补充修复通过 6 项新增确定性 JVM 测试（确认已发布/确定未发布/状态未知显式区分，未知禁止重试并支持重新核对）。
  - 剩余明确项：真实旧 APK 覆盖安装（列为 UE100-C 删除旧入口前门禁）、真实付费 AI/真实服务链路、iQOO/NOH 其他设备、真实 ENOSPC 强杀合并、真实直播长回放、剪映二次导出、TalkBack 人工走查标记为未验证/阻塞（见 §7）。

## 1. 需求与结论对照

- 逐条验收矩阵（含 #105 E1–E3、#106 J1–J2、#107 11 项与 UE-06 导出项）见 [acceptance-matrix.md](acceptance-matrix.md)。
- 实现与关键决策见 [implementation-report.md](implementation-report.md)。

## 2. 自动化、构建与 Lint

| 层级 | 命令/范围 | 结果 |
| --- | --- | --- |
| 全量 JVM | `./gradlew :app:testDebugUnitTest` | **130 类 / 969 用例 PASS**（0 失败/错误/跳过；基线 931 + 首轮 20 + 审核故障/隔离 12 + 发布状态未知 6） |
| Debug 构建 | `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| AndroidTest 构建 | `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| Lint | `./gradlew :app:lintDebug` | BUILD SUCCESSFUL，**0 errors**（136 warnings + 1 hint，均为既有基线级检查） |
| 真机新增 UI | `ProjectExportUiTest` | **8 / 8 PASS** |
| 真机证据截图 | `Ue100bEvidenceTest` | **4 / 4 PASS** |
| 真机真实媒体导出 | `Ue07ProjectExportDeviceTest` | **7 / 7 PASS**（原 4 + 审核补充 3） |
| 真机导出日志恢复 | `ExportJournalTest` | **8 / 8 PASS**（含批量旁路记录 2 项） |
| 真机导出引擎回归 | `CompositionMediaRegressionTest` 2/2、`VideoRegionExportTest` 9/9、`CustomBackgroundExportTest` 2/2、`AiClipExportDeviceTest` 1/1 | **14 / 14 PASS** |
| 真机工作台/片段/端到端 | `UnifiedWorkspaceTest` 7/7、`EditorWorkspaceScreenTest` 11/11、`Ue06EndToEndFlowTest` 1/1、`ClipsPanelWorkflowTest`（若本轮复跑见命令摘要） | 见 `evidence/test-results/summary.txt` |
| 真机旧项目兼容/素材/账号 | `ProjectDraftStoreRecoveryTest` 6/6、`Mp4PresentationDurationDeviceTest` 6/6、`VideoAssetStoreTest` 10/10、`Ai02CacheAndAccountDeviceTest` 4/4 | **26 / 26 PASS** |

### 2.1 已知设备测试限制（非本次功能回归）

`Ux05OffsetClipExportTest`（既有 UX-05 偏移回归）在 OPPO PGFM10 / Android 16 上 `MediaMetadataRetriever.getFrameAtTime(1.7s, OPTION_CLOSEST)` 返回了较早帧，报告纯弹幕红字像素 0；同一产物由宿主机 ffmpeg 全分辨率解码核对：1.0s 红字像素 0、1.7s 红字像素 1000、2.966s 红字像素 1002，内容正确。该现象与我们在合并导出测试中观察到的同设备 `MediaMetadataRetriever` 在 B 帧/CFR 文件上的取帧偏差一致；纯弹幕编码路径本轮未改动，RELEASE-01 已在 NOH-AN00 通过该用例。判定为 OPPO 设备取帧器测试采样限制，未修改该既有测试断言。

## 2.2 PR #141 集中审核修复对照

### P1-01 批量导出跨项目操作隔离

| 要求 | 修复结果 | 测试证据 |
| --- | --- | --- |
| cancel/retry 绑定 projectId、batchId；查看项目与执行项目分离 | `ProjectExportCoordinator.cancel(projectId,batchId)` / `retry(projectId,batchId,itemId)`；新增 `ProjectExportActionResult(Accepted/Ignored/Rejected)`；`activeKey` 与 `workerBatch` 分离 | `ProjectExportCoordinatorTest` |
| 取消 B 不影响 A | 仅当执行 worker 属于该批次才设置取消标记/调用底层 cancel | `cancelOtherProjectDoesNotAffectRunningBatch` PASS |
| A 运行时重试 B 不产生孤立 Pending | 全局 worker 占用时 `retry` 返回 Rejected，不修改队列、不启动 worker | `retryOtherProjectWhileRunningRejectedWithoutOrphanPending` PASS |
| A→B→A 进度与归属正确 | 进度按项目写入内存队列，仅当前查看项目 publish；`restore(A)` 恢复最新进度/taskId | `switchBackToProjectRestoresLatestProgressAndOwnership` PASS |
| 旧批次回调不影响新批次 | 回调按 batchId 校验，旧 batch cancel/retry 返回 Ignored | `staleBatchCancelAndRetryCallbacksDoNotAffectNewBatch` PASS |
| 素材校验及 submit 挂起期间取消、迟到任务处理 | 校验后/持久化后/submit 返回后检查取消；提交前已持久化 taskId，返回后再次 cancel 迟到任务 | `cancelDuringAssetVerificationAbortsBeforeSubmit`、`cancelDuringSubmitSuspensionCancelsLateTaskAndDoesNotPublish` PASS |

### P1-02 任务持久化及中断恢复

| 故障注入窗口 | 修复结果 | 测试证据 |
| --- | --- | --- |
| 提交前持久化失败 | 任务绑定保存失败直接中止，不调用 `submit`，无不可追踪输出 | `persistentBindingFailureBeforeSubmitProducesNoExport`、`criticalPersistFailureOnSecondItemStopsBeforeItsSubmitAndRetryOnlyThatItem` PASS |
| submit 成功但批次 taskId 未更新时中断 | 任务绑定先于 submit 落盘；恢复按持久 taskId 对账，不重复生成 | `restorePublishedTaskWithoutBatchSuccessRecordMapsSucceededWithoutDuplicate` PASS |
| 底层任务已发布但批次未记录 Succeeded | `ExportJournal` 批量旁路日志按 taskId 保存发布结果；恢复映射 Succeeded 并清除待重试 | 同上 + `ExportJournalTest.batchTaskRecordSurvivesSubsequentNormalExportOverwrite` PASS |
| 批次成功状态写盘失败 | 保留内存终态与任务旁路日志；重启按 taskId 对账为 Succeeded，不重复生成 | `terminalPersistFailureKeepsPublishedSuccessTraceableWithoutDuplicate` PASS |
| 恢复后重复执行 restore | 恢复/重复 restore 幂等，无新增导出 | `restoreReconcilesInterruptedAndPendingItemsToRetryableWithoutDuplicates`、`restoreOnlyRetriesDefinitelyUnsuccessfulItemsAndIsIdempotent` PASS |
| 重试仅执行确定未成功片段 | 仅 Failed && retryable 重置 Pending；已成功/发布项不重新提交 | `restoreOnlyRetriesDefinitelyUnsuccessfulItemsAndIsIdempotent`、`separateBatchExportsInOrderPersistsSnapshotsAndIsolatesPartialFailure` PASS |
| 普通导出/AI 导出/批量竞争不串用任务 ID 与终态 | 任务 ID 显式绑定 `plan.requestId`，校验 startedId 一致；其他导出进行中时批量失败可重试且不读取他人终态 | `concurrentNormalExportDoesNotCrossTaskIdOrTerminal` PASS |

### P1-02 补充：发布状态未知对账（本轮审核阻塞修复）

| 要求 | 修复结果 | 测试证据 |
| --- | --- | --- |
| 显式区分已发布、确定未发布、状态未知 | 新增领域结果 `ExportTaskReconciliation(Published/NotPublished/Unknown)` 与队列项状态 `ProjectExportItemStatus.Unknown`；`ExportCoordinator.reconcileTaskStatus` 仅对确定终态返回确定结果 | `ProjectExportCoordinatorTest`、`queueCodecRoundTripPreservesUnknownStatusAndTaskId` PASS |
| Journal 读取异常不得等同于确定未发布 | 任务日志读取异常、记录缺失/损坏/任务 ID 不一致、终态日志写入失败统一返回 `Unknown`，不再落为 `Failed/retryable=true` | `journalReadFailureAfterPublishBlocksRetryAndKeepsTaskLog` PASS |
| 状态未知时禁止直接重新提交导出 | `Unknown` 项 `retryable=false`；单片段/整批重试均 `Rejected` 并提示先重新核对；存在未知项时禁止直接启动新批次 | 同上 PASS |
| 保留原 taskId、batchId、itemId 及相关 Journal | 未知项保留 `exportTaskId` / `batchId` / `itemId` 与持久化队列；恢复只清理已确认终态项，不清理 `Unknown` 项任务日志 | 同上 + `temporaryJournalUnreadableThenRecoveredByRestoreMapsSucceededWithoutNewExport` PASS |
| 提供重新核对状态能力及明确用户提示 | 新增 `ProjectExportCoordinator.recheck`、`EditorUiEvent.RecheckProjectExportItem` 与面板「重新核对状态」入口；未知项展示「上次导出结果未知，请重新核对状态」，仍未知时给出明确错误提示 | `ProjectExportCoordinatorTest`、`ProjectExportSheet` UI 分支 |
| 重新对账确认已发布恢复 Succeeded 与原 URI | `recheck`/再次 `restore` 读取任务日志后恢复 `Succeeded`、原 `outputUri` 与 `filename`，不提交新导出 | `journalReadFailureAfterPublishBlocksRetryAndKeepsTaskLog`、`temporaryJournalUnreadableThenRecoveredByRestoreMapsSucceededWithoutNewExport` PASS |
| 仅在确认未发布且允许重试时开放重试 | `NotPublished(Failed)` 按底层 `ExportFailureKind.retryable` 开放；`Unknown` 永不开放 | `confirmedNotPublishedTaskRemainsRetryable`、`restoreOnlyRetriesDefinitelyUnsuccessfulItemsAndIsIdempotent` PASS |
| 底层终态写入失败后的恢复 | 对账终态日志写入失败返回 `Unknown` 并保留日志，不误判可安全重试；待写入恢复后重新核对为 `Succeeded` | `underlyingTerminalWriteFailureKeepsUnknownStateNotRetryable` PASS |
| 不通过文件名猜测任务身份、不删除已有作品 | 批量对账使用只读 `GalleryPublisher.checkPublished`，仅信任任务日志 URI 核对发布状态，不按文件名回退且不删除/修改相册记录 | `GalleryPublisher.checkPublished` 实现审查 |
| 重复恢复与重试不重复发布 | 已发布项重复 `restore`/`recheck`/`retry` 均 Ignored；失败项重复重试被拒绝或忽略，仅产生一次新提交 | `repeatedRestoreAndRetryDoNotRepublishPublishedWork` PASS |

本轮验证命令：`./gradlew :app:testDebugUnitTest --tests 'com.pockt48.lrc_to_cc_video.data.export.ProjectExportCoordinatorTest'`（定向 PASS）、`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug`（全量 JVM 130 类 / 969 用例 PASS，构建成功，Lint 0 errors）。未重新执行真机媒体矩阵，未修改既有真实媒体证据。

## 3. UE-06 实际导出补充验收

| 项 | 结果 | 真实证据 |
| --- | --- | --- |
| 手动片段真实导出 | PASS | `02-separate-1-m1.mp4`（手动尾部片段，720p30，H.264/AAC，1.5s/45 帧，源 20s 红闪映射到输出 0.5s） |
| AI fixture 高光加入剪辑、调整后真实导出 | PASS | `02-separate-2-a1.mp4`（AI 来源+原推荐/调整区间，负偏移弹幕 0.3s 出现，720p30，1.5s/45 帧） |
| 多片段分别导出 | PASS | `02-separate-batch.txt`：批次 2 项均成功、独立唯一文件名、未覆盖 |
| 多片段按指定顺序合并导出 | PASS | `01-concat-composition-720p30.mp4`：顺序 [19,22)→[9,12)→[11,13) 重叠→[28.5,30) 尾部，9.5s/285 帧 |
| 保存重开后按原顺序和参数导出 | PASS | `ProjectExportCoordinatorTest` 队列编解码/重启对账；`Ue06EndToEndFlowTest` 1/1 |
| 无效片段阻止导出 | PASS | `ProjectExportUiTest.selectedInvalidClipBlocksStartAndNamesClipAndReason`；VM/JVM 测试明确输出片段名与原因 |
| 失败片段单独重试 | PASS | `ProjectExportCoordinatorTest`（仅第 2 段重试、成功项不重复写入）；UI 部分失败单项/全部失败重试 |

## 4. 真机真实媒体质量验收

- 设备：OPPO PGFM10（Android 16）；导出链路：真实 `ProjectExportPlanner → ExportRepository → ExportCoordinator → ExportService → Media3ExportEngine` → `ExportArtifactVerifier` → MediaStore 相册发布。
- 证据：`evidence/media/*.mp4`（**8 个真实输出 MP4**：01、02 两份、03、04、05、06、08）与 `evidence/media/ffprobe-verification.txt`（宿主机 ffprobe 8.1.2 + ffmpeg 全量分析，含审核补充产物）。

| 文件 | 说明 | 关键核验 |
| --- | --- | --- |
| `01-concat-composition-720p30.mp4` | 4 段合并：非连续/重叠/重排/尾部 + 手动与 AI 混合 + +500ms 偏移 | 1280×720@30、H.264 High + AAC LC 44.1kHz 2ch、285 帧/9.500s、PTS 单调 33.333–33.334ms、完整解码 rc=0、0 黑帧；红闪 1.0/4.0/9.0s 与音频脉冲 RMS 峰值 1.0/4.0/9.0s 对齐；各段弹幕在映射时间出现；边界蓝底正常 |
| `02-separate-1-m1.mp4`、`02-separate-2-a1.mp4` | 分别导出手动尾部片段 + AI 调整片段，-500ms 偏移 | 各 1280×720@30、H.264+AAC、45 帧/1.500s、PTS 单调、完整解码；源 20s/10s 红闪映射到输出 0.5s，音频脉冲同步；a1 弹幕 0s 无/0.6s 出现 |
| `03-source-only-1080p30.mp4` | 原片剪辑 1080p30 [10,12) | 1920×1080@30、H.264+AAC、60 帧/2.000s、完整解码；首帧源 10s 红闪，0.5/1.0s 无弹幕文字；音频脉冲保留 |
| `04-pure-danmu-720p30.mp4` | 纯弹幕 720p30 [0,2) | 1280×720@30、仅 H.264 无音频轨、60 帧/2.000s、完整解码；绿幕背景；0.3s 无文字、0.7s 出现弹幕 |
| `05-long-video-mid-tail-concat-720p30.mp4` | 30 分钟夹具中段 [15:00,15:02) + 尾部 [29:58,30:00) 合并 | 1280×720@30、H.264+AAC、120 帧/4.000s、完整解码、0 黑帧、PTS 单调 |
| `06-non-frame-aligned-concat-720p30.mp4` | 审核补充：非整帧对齐三段 [2.01,3.015)+[9.99,11.0)+[19.01,20.015)=3.020s | 累计取整 **91 帧**（逐段取整会 93）；PTS 0..3.000s、步长 33.333/33.334ms、0 重复/非单调；视频 3.033333s / 音频 3.063492s，轨差 **30.2ms ≤ 150ms 容差**（合理容差 150ms 说明：1 帧取整≈33ms + AAC 1024 采样帧/priming + 尾帧容器跨度）；红闪 1.033–1.100s、尾帧 3.000s 红闪，音频脉冲 1.0–1.1s；弹幕 S1 0.79s→1.0s 出现、S2 1.515s→1.8s 出现、S3 2.805s→3.0s 出现；完整解码 rc=0 |
| `07-concat-cancel-cleanup.txt` | 审核补充：合并过程中取消 | 取消前临时文件 `comments-<id>.mp4` 已存在；取消后进入 `Cancelled`，临时文件删除，任务日志 `status=cancelled/uri=''`，MediaStore 无匹配记录，未发布半成品 |
| `08-concat-retry-after-failure-720p30.mp4` | 审核补充：合并首次 submit 故障注入失败（Internal 可重试）后同参数重试 | 失败后重试成功生成完整单文件：1280×720@30、H.264+AAC、180 帧/6.000s、完整解码 rc=0、红闪 1.0s/4.0s 正确；无重复产物 |
| 普通导出与分别导出不受影响 | 回归确认 | 既有 `AiClipExportDeviceTest` 1/1、`CompositionMediaRegressionTest` 2/2、`Ue07ProjectExportDeviceTest` 原 4 项（含分别导出 02）与 `ProjectExportUiTest` 8/8 全部通过 |

- 系统相册播放：将 `01` 推送到 `/sdcard/Movies` 并经 MediaStore `ACTION_VIEW` 打开，前台为 OPPO 系统视频播放器 `com.heytap.yoli/SysVideoPlayActivity`，显示 `00:02 / 00:10` 与弹幕画面（截图 `evidence/screenshots/05-gallery-playback.png`）。
- 剪映导入：经 `ACTION_SEND video/mp4` 导入剪映，进入 `com.lemon.lv/...EditActivity`，显示 720P、时间线片段与时长（截图 `evidence/screenshots/06-jianying-import.png`）；未在剪映内继续编辑或二次导出。
- 音量/响度与帧间重复：夹具为静态色块+周期红闪/音频脉冲标记素材，相邻静态帧相同属源特性；以帧数、PTS、边界颜色与标记同步判定，无异常丢帧/多帧/黑帧。未重新跑 RELEASE-01 全量性能矩阵。

## 5. 视觉与交互检查

证据截图：`evidence/screenshots/01`–`04`（脱敏夹具）。

- 导出入口清晰：顶栏导出按钮打开统一设置面板。
- 模式/范围/交付不混淆：内容、范围、合并/分别分层展示，仅展示可执行选项；无片段时不显示所选片段，无弹幕不显示纯弹幕。
- 片段数量/顺序/总时长/文件数清晰：摘要行与合并确认列表（序号、标题、起止、时长、合并时长、合成方式、规格、文件名）完整。
- 不重复设置控件：规格调整复用既有 `OutputSpecOverlay`，面板内无第二套分辨率/帧率/背景/布局/弹幕编辑。
- 错误与重试可见：无效片段在设置面板展示具体片段与原因并禁用开始；批量部分失败在当前面板展示失败原因、单项重试与全部失败重试。
- 小屏/大字体/浅色：360dp、1.3 字体、浅色主题截图（`04-export-settings-compact-light.png`）显示内容、摘要与主操作可达；`ProjectExportUiTest.narrowLargeFontSheetAndStartActionRemainReachable` 验证 1.6 字体下开始/关闭可达。
- 系统 Insets/软键盘：面板使用 `imePadding()` + `navigationBarsPadding()` 与内部滚动；未在真机做人工软键盘遮挡走查（已有可达性自动测试）。

## 6. 旧项目兼容与安全恢复结果

- 既有 `ProjectDraftStoreRecoveryTest` 6/6 真机通过：旧 v1 多项目独立切换与重启恢复、同名不同来源、无 ID 绑定、损坏隔离、高版本只读、三阶段迁移中断重试、tombstone 防复活、片段提交/重排/选择/AI 元数据重启恢复。
- 既有 JVM 全量通过：`ProjectDraftRecordRulesTest`、`ProjectDraftStoreCompatTest`、`CustomTemplateStoreCompatTest`、`ProjectClipRulesTest`、`AiWorkspaceViewModelTest.legacyIndependentTaskRestoresReviewedAdjustmentsOnlyForOwnerWithoutUploadsOrCreation` 等。
- 真机素材/指纹/账号：`Mp4PresentationDurationDeviceTest` 6/6、`VideoAssetStoreTest` 10/10、`Ai02CacheAndAccountDeviceTest` 4/4。
- 未引入清空用户数据逻辑；迁移失败保留可重试日志与备份。
- **真实旧版本 APK 覆盖安装门禁**：已核查仓库/工作区未找到可用旧 APK，且无独立安全测试环境，因此本轮未执行真实旧 APK 覆盖安装到本版本的全流程验证。该项明确列为 **UE100-C 删除旧入口之前必须完成的验收门禁**（需覆盖普通项目、独立 AI 历史任务、已调整片段、模板、素材和历史作品）；本轮不重新开发迁移模块，不使用真实用户数据，不执行真实付费 AI。

## 7. 未验证事项与阻塞

- **NOT TESTED**：真实付费 AI 分析/真实云端服务（按约束零真实请求）；真实直播长视频素材（使用 30 分钟合成夹具）；剪映内二次编辑/导出；TalkBack 人工语音与软键盘人工遮挡走查；真实 ENOSPC/发布前强杀合并任务（本轮以队列存储故障注入、任务旁路日志恢复及 submit 故障注入覆盖，不伪造 PASS）；真实旧 APK 覆盖安装（缺旧 APK/安全环境，列为 UE100-C 门禁）。
- **BLOCKED**：iQOO Neo 10、HUAWEI NOH-AN00 等设备本轮未连接，仅 OPPO PGFM10 真机。
- **已知限制**：OPPO API36 `MediaMetadataRetriever` 在既有 `Ux05OffsetClipExportTest` 上的取帧偏差（产物经宿主机 ffmpeg 核验正确，见 §2.1）。
