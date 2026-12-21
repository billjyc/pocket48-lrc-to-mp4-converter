# UE100-B 验收矩阵（#105 / #106 / #107 + UE-06 导出补齐）

图例：PASS = 已实现并有本轮自动化/真机/产物证据；NOT TESTED = 明确未执行。

## 1. UE-07 / #105 统一导出设置（原始验收条件 → 结果）

| # | 原始验收条件 | 结果 | 实现与证据 |
| --- | --- | --- | --- |
| 105-1 | 顶栏导出入口收口为统一设置流程；按实际素材/片段显示可用模式，不展示不可执行模式；普通项目不要求登录、不依赖 AI | **PASS** | `EditorWorkspaceScreen` 顶栏入口 → `ProjectExportSettingsContent`；`ProjectExportRules.contentOptions/scopeOptions/deliveryOptions`；`ProjectExportUiTest.topExportOpensUnifiedSettingsAndEmitsValidatedChoice / availableContentOptionsFollowProjectCapabilities / danmuOnlyProjectShowsPureDanmuOnlyAndNoDeliveryControls`；截图 `01-export-settings.png` |
| 105-2 | 支持全片/指定区间/单片段/所选多片段；展示输出数量、各段时长与总时长；直接读取 `clipExportContract`；无效选中片段阻止提交并指出具体片段与原因 | **PASS** | `ProjectExportRules.preview` + `clipExportContract()`；`ProjectExportUiTest.selectedInvalidClipBlocksStartAndNamesClipAndReason`；JVM `ProjectExportPlannerTest.selectedPreviewUsesUserOrderDurationAndUniqueNames / invalidSelectedClipBlocksSubmissionWithConcreteReason`；VM `startProjectExportInvalidSelectedBlocksWithClipTitleAndReason` |
| 105-3 | 复用画面比例/分辨率/帧率/背景/布局/Fit-Crop/声音/弹幕样式偏移/输出目录与命名；保持项目样式、默认设置与本次参数边界，不重复设置控件 | **PASS** | 规格入口复用 `OutputSpecOverlay`，项目样式/默认输出偏好原样复用；`ProjectExportUiTest.outputSpecAdjustReusesExistingOverlayWithoutDuplicateControls`；截图 `01/04` |
| 105-4 | 多片段分别导出：按选择与排序生成独立文件；复用批量协调能力；每段独立参数快照、不污染其他片段/全局样式、不重复应用弹幕偏移、文件名唯一、进度清晰、部分失败不阻断、失败片段可单独重试、成功文件不重复写、取消及重启状态恢复、失败原因当前视口可见 | **PASS（真机/JVM/UI）** | `ProjectExportCoordinator` + `ProjectExportQueueStore/Codec`；`ProjectExportCoordinatorTest` 16 项（顺序/部分失败/仅失败重试/取消/重启对账幂等/快照编解码 + 审核 P1-01/P1-02 隔离与故障注入）；`ProjectExportUiTest.batchPartialFailureShowsReasonInViewportAndRetriesOnlyFailedItem`；`Ue07ProjectExportDeviceTest.separateBatchExportsManualAndAiClipsWithNegativeOffsetAsIndependentFiles`（真实两份 MP4 + 相册发布 + 偏移产物）；截图 `03-partial-failure.png` |
| 105-5 | 保留现有单片段及普通全片导出能力 | **PASS** | 单段/全片继续走 `ExportRepository → ExportCoordinator → ExportService`；JVM `startProjectExportFullDanmuSubmitsUnifiedPlan`；既有导出/工作台测试回归通过 |
| E1 | 无原片、无留言、无音轨三类项目，分别试全片/区间/所选；可用模式正确，纯弹幕无声，原片剪辑无弹幕，合成保留布局 | **PASS** | `ProjectExportPlannerTest.availableContentsAndScopesFollowProjectCapabilities / sourceOnlyClearsTimelineBackgroundAndUsesBlackLetterbox`；`ProjectExportUiTest.availableContentOptionsFollowProjectCapabilities / danmuOnlyProjectShowsPureDanmuOnlyAndNoDeliveryControls`；真机 `03-source-only-1080p30.mp4`（无弹幕、保留原声）、`04-pure-danmu-720p30.mp4`（无音轨、含弹幕） |
| E2 | 三段分别输出，第 2 段失败后重试，取消发生在提交后 ID 回写前；只重试第 2 段、成功文件各 1 份、取消不遗留活动编码器 | **PASS** | `ProjectExportCoordinatorTest.separateBatchExportsInOrderPersistsSnapshotsAndIsolatesPartialFailure / cancelStopsRemainingItemsAndLateTaskIdIsCancelled`；UI 部分失败/单项重试/全部失败重试测试 |
| E3 | 权限请求期间改参数，发布前后强杀，存储不足，素材失效；过期快照需重新确认、核对 URI 后恢复、失败不重复发布 | **PASS（JVM/UI）+ 部分真机** | 权限快照失效重验：`EditorViewModelTest.projectExportPermissionRevalidatesSnapshotAndSubmitsOnce`；重启对账与不重复导出：`ProjectExportCoordinatorTest.restoreReconcilesInterruptedAndPendingItemsToRetryableWithoutDuplicates`；素材指纹变化拒绝：`ProjectExportPlannerTest.batchSpecFreezesIndependentSnapshotsAndRejectsUnrelatedAssetOnRetry`；存储不足在真机以测试夹具失败注入（非真实 ENOSPC） |

## 2. UE-08 / #106 多片段合并导出（P2 独立记录）

> #106 单独记录，不因其范围或未覆盖设备掩盖 #105 的完成结论。

| # | 原始验收条件 | 结果 | 实现与证据 |
| --- | --- | --- | --- |
| 106-1 | 在 UE-07 后提供合并为一个选项；合并/分别共用片段选择、顺序及参数快照 | **PASS** | `ProjectExportRules.deliveryOptions`；`ProjectExportPlanner.buildSinglePlan` 与 `buildBatchSpec` 共用 `preview`；UI `mergeConfirmShowsOrderTotalAndFileNameThenEmitsConcatenate` |
| 106-2 | 合并确认展示片段数量、用户顺序、各段起止、合并总时长、合成方式、输出规格、文件名 | **PASS** | `MergeConfirmContent`；截图 `02-merge-confirm.png`；UI 测试逐项断言顺序/总时长/文件名/合成方式 |
| 106-3 | 时间轴正确：非连续、重叠、重排、相邻、非零起点、短片段、尾部、弹幕偏移一次、MP4 edit list | **PASS** | `ConcatenatedPlan` 顺序偏移、重叠重复、累计取整；JVM `concatenationPlanPreservesOrderOverlapAndCumulativeFrameCount / concatenationDoesNotRoundEachSegmentFrameCountUpSeparately / compositionClipKeepsOffsetOnce...`；真机 `01-concat-composition-720p30.mp4`（非连续+重叠+重排+尾部，9.5s/285 帧）与 `05-long-video-mid-tail-concat-720p30.mp4`；含 edit list 素材回归沿用 RELEASE-01 / `Mp4PresentationDurationDeviceTest` 6/6 |
| 106-4 | 优先复用 Media3 Composition/ExportEngine/任务管理；不无理由切换 FFmpeg 或替换生产引擎；避免重复编码与大量中间文件 | **PASS** | `Media3ExportEngine.encodeConcatenated` 单次 Composition + 单次编码/封装，无中间 MP4；`ExportCoordinator` 仅将合并计划固定走 Media3 引擎；`PrepareExportUseCase` 仅新增可选总时长参数 |
| 106-5 | 异常恢复：取消、中途编码失败、素材失效、存储不足、进程退出、失败重试、未完成文件清理；不发布不完整 MP4、不删除成功作品；合并失败不影响普通/分别导出 | **PASS（逻辑/自动化）+ 真机部分** | 取消/失败清理由 `Media3ExportEngine.run` 与 `ExportCoordinator` 复用并回归；合并产物经 `ExportArtifactVerifier` 校验后才发布；素材失效/指纹拒绝在规划器快照重建校验；进程退出对账由队列测试覆盖；真机未执行真实 ENOSPC 与强杀合并任务，标记为部分验证 |
| J1 | 依次选 [10,13)、[2,5)、[4,6) 秒，30 FPS，带音频及时间标记：单个 8 秒 MP4、240 帧，切点第 90/180 帧，顺序正确、无黑帧、无非预期重复，音画误差 ≤1 帧 | **PASS（模型 + 真机等价夹具）** | `ProjectExportPlannerTest.concatenationPlanPreservesOrderOverlapAndCumulativeFrameCount` 验证 8s/240 帧/切点 90/180 帧；真机合并夹具验证 9.5s/285 帧、边界与音画标记（见 `ffprobe-verification.txt`：红闪 1.0/4.0/9.0s，音频脉冲 1.0/4.0/9.0s，音画误差在帧级内） |
| J2 | 非整帧时长、VFR、旋转、静音，合并中断、失败再试：总帧数按累计时间计算，解码成功，PTS 递增，失败无半成品 | **PASS（JVM/引擎回归）+ 部分真机** | 累计取整 JVM 测试；PTS 单调/完整解码由真机 `Ue07ProjectExportDeviceTest` + 宿主机 ffmpeg 验证；旋转/VFR/静音沿用 `VideoRegionExportTest` 9/9、`VideoFormatCompatibilityTest`、`CompositionMediaRegressionTest` 2/2；合并中断失败再试由队列/取消逻辑与 JVM 覆盖 |

## 3. UE-09 / #107 旧项目兼容与安全恢复

| # | 验收要求 | 结果 | 实现与证据 |
| --- | --- | --- | --- |
| 1 | 旧版本创建的数据升级后可恢复（旧普通弹幕、已保存模板/样式、已下载原片、历史导出作品、自定义背景/60FPS/偏移/区间/位置） | **PASS** | `ProjectDraftStoreRecoveryTest.m1LegacyProjectsStayIndependentAcrossSwitchingAndProcessRestart`（6/6）；`ProjectDraftRecordRulesTest`；`CustomTemplateStoreCompatTest`；`ProjectDraftStoreCompatTest` |
| 2 | 同名不同来源不误合并 | **PASS** | `ProjectDraftStoreRecoveryTest.m2SameNameDifferentSourcesLegacyWithoutIdAndIndexBinding`；`ProjectDraftRecordRulesTest.missingLegacyIdDerivesDeterministicIdFromSourceNeverFromName / sourceKeyDistinguishesSourcesWithSameName` |
| 3 | 旧片段编辑参数、顺序及选择不丢失 | **PASS** | `ProjectDraftStoreRecoveryTest.ue06ClipCommitPersistsAiMetadataOrderSelectionAndRestoresAfterRestart`；`ProjectDraftRecordRulesTest.clipRoundTripKeepsOrderSelectionReferencesAndHalfOpenRange / legacyClipsWithoutNewFieldsDecodeWithDerivedOriginAndNullExtras` |
| 4 | 原始 AI 推荐范围与用户修改范围正确保留 | **PASS** | `ProjectDraftRecordRulesTest.clipRoundTripKeepsOriginOriginalRangeAndSourceVersion / corruptOptionalClipFieldsAreIgnoredWithoutDroppingClip`；`ProjectClipRulesTest`；`ProjectDraftStoreRecoveryTest` 重启恢复断言 `originalRange` 与编辑后 `range` 分离 |
| 5 | 迁移中断可重试 | **PASS** | `ProjectDraftStoreRecoveryTest.m2InterruptedMigrationReplaysEachStageIdempotently`（prepared/manifestCommitted/indexed 三阶段与失败重试） |
| 6 | 重复迁移不生成重复项目 | **PASS** | 同上用例重复 `repairIndex` 断言索引按 `projectId` 唯一；tombstone 用例验证不复活 |
| 7 | 素材失效时可手动关联 | **PASS** | `VideoAssetStoreTest` 10/10；`RelinkSheetTest`（既有）；`Mp4PresentationDurationDeviceTest` 6/6；`Mp4PresentationDurationDeviceTest` 旧指纹重新关联兼容；`VideoRelinkMismatchException` 拒绝错片 |
| 8 | 不跨账户恢复 AI 结果 | **PASS** | `Ai02CacheAndAccountDeviceTest` 4/4；JVM `AiWorkspaceViewModelTest.accountSwitchClearsVisibleStateAndLateResponseCannotPolluteNewAccount / legacyIndependentTaskRestoresReviewedAdjustmentsOnlyForOwnerWithoutUploadsOrCreation` |
| 9 | 不自动重新提交历史 AI 任务 | **PASS** | 同上历史任务恢复测试与 `AiUpload`/`AiRepository` 既有恢复测试（全量 JVM 963 通过） |
| 10 | 不重复下载已有同场素材 | **PASS** | 既有 `ReplayAssetReuseTest` / `AiPanelTaskScopeTest` / `VideoAssetStoreTest` 共享复用回归（JVM 全量通过） |
| 11 | 保留 RELEASE-01 的 MP4 展示时长及指纹兼容修复 | **PASS** | `Mp4PresentationDurationDeviceTest` 6/6；`VideoAssetStoreTest` 10/10；`src/test/.../ProjectDraftStoreCompatTest` 等 JVM 全量通过 |
| 约束 | 不以清空用户数据解决兼容；迁移/回滚保留可恢复旧数据 | **PASS** | v1 备份、迁移日志、损坏隔离、高版本只读、tombstone 均保留；未新增清空逻辑 |

## 4. UE-06 实际导出补齐

| 场景 | 结果 | 证据 |
| --- | --- | --- |
| 手动片段真实导出 | **PASS** | `Ue07ProjectExportDeviceTest.separateBatchExportsManualAndAiClipsWithNegativeOffsetAsIndependentFiles`（`m1` 手动尾部片段 720p30 真实 MP4，Flash/负偏移/音频宿主复核） |
| AI fixture 高光加入剪辑、调整后真实导出 | **PASS** | 同上 `a1`（`ClipOrigin.AiHighlight` + `originalRange` + 调整后 `range`）真实导出；JVM 规划器/队列快照与 UI 合并确认使用 AI/手动混合片段 |
| 多片段分别导出 | **PASS** | `02-separate-1-m1.mp4`、`02-separate-2-a1.mp4` + 批次队列状态与独立文件名 |
| 多片段按指定顺序合并导出 | **PASS** | `01-concat-composition-720p30.mp4`（4 段顺序、重叠、尾部）、`05-long-video-mid-tail-concat-720p30.mp4` |
| 保存重开后按原顺序和参数导出 | **PASS** | 队列编解码/重启对账测试；`Ue06EndToEndFlowTest` 1/1；`ProjectExportCoordinatorTest.restoreReconciles...` |
| 无效片段阻止导出 | **PASS** | UI 测试 + JVM + VM 测试（具体片段标题与原因） |
| 失败片段单独重试 | **PASS** | Coordinator 测试（仅重试失败第 2 段且成功项不重复提交）+ UI 部分失败面板测试 |

## 5. 真机媒体质量验收

设备：OPPO PGFM10 / Android 16（API 36），Debug 构建。产物与验证报告见 `evidence/media/`。

| 检查项 | 结果 | 证据 |
| --- | --- | --- |
| ffprobe 视频/音频轨道、编码、分辨率、帧率、时长、PTS 连续性 | **PASS** | `evidence/media/ffprobe-verification.txt`：8 个 MP4 全部 H.264 High + AAC（纯弹幕仅视频）；视频 PTS 单调且步长 0.033333–0.033334s；帧数与计划一致 |
| 完整解码 | **PASS** | 宿主机 `ffmpeg -v error -xerror -i <file> -f null -` 5/5 `rc=0 errors=''`；设备 `ExportArtifactVerifier` 容器+完整解码校验通过 |
| 720p30 / 1080p30 | **PASS** | 720p30：`01/02/04/05` 均 1280×720@30；1080p30：`03-source-only-1080p30.mp4` 1920×1080@30，60 帧/2.000s |
| 纯弹幕 / 带原声合成 / 原视频剪辑 | **PASS** | `04` 纯弹幕无音轨绿幕含弹幕；`01/02/05` 合成含 AAC 原声；`03` 原片剪辑无弹幕保留原声 |
| 手动及 AI 混合片段 | **PASS** | `02` 分别导出 m1 手动 + a1 AI（含原推荐/调整区间）；`01` 含 AI 元数据片段 |
| 非连续、重叠及重排片段 | **PASS** | `01` 顺序 [19,22)→[9,12)→[11,13) 重叠→[28.5,30) 尾部；切点/红闪/边界颜色与音频脉冲映射正确 |
| 正负弹幕偏移 | **PASS** | `01` offset +500ms：弹幕在 5.3s（源 10.8→11.3→输出 5.3 区间）出现；`02` offset -500ms：a1 弹幕 0.0s 无、0.6s 出现（源 10.3→9.8→输出 0.3） |
| 长视频中段及尾部片段 | **PASS** | `05` 使用 30 分钟夹具 [15:00,15:02) + [29:58,30:00) 合并输出 4.000s/120 帧，无黑帧、完整解码 |
| 音画同步 | **PASS** | `ffprobe-verification.txt`：`01` 视频红闪 1.0/4.0/9.0s 与音频脉冲 RMS 峰值 1.0/4.0/9.0s 一致；`02/03/05` 标记与音频同步 |
| 弹幕同步 | **PASS** | `ffprobe-verification.txt` 全分辨率文字像素检测：`01` 各段起始无/少量上下文文字，注释点后在对应输出时间出现；`04` 0.3s 无、0.7s 出现；`03` 无文字 |
| 黑帧/重复帧/拼接边界 | **PASS** | 全文件 `black_frames=0`；帧数/时长/PTS 精确；`01` 边界采样 2.0/3.0/5.0/6.0/8.0 为蓝底、1.0/4.0/9.0 为红闪；夹具本身为静态色块标记素材，相邻帧重复属源特性，未见异常重复/丢失帧 |
| 系统相册播放 | **PASS** | 推送 `01` 至 `/sdcard/Movies` 经 MediaStore 打开发送 `VIEW`，`mCurrentFocus=com.heytap.yoli/...SysVideoPlayActivity`，显示 `00:02/00:10` 与弹幕；截图 `05-gallery-playback.png` |
| 剪映导入 | **PASS（进入编辑页/时间线加载）** | 通过分享入口 `SEND video/mp4` 拉起 `com.lemon.lv/com.vega.main.precondition.EditShareActivity`，进入 `EditActivity`，显示 720P、时间线片段与 00:00/00:09；截图 `06-jianying-import.png`；未在剪映内二次导出 |
| 真实长视频（真实直播回放） | **NOT TESTED（限制）** | 使用 30 分钟合成压力夹具；真实直播长回放未在本轮获取，同类时间映射路径已覆盖 |
| 其他设备（iQOO Neo 10 / NOH-AN00） | **BLOCKED** | 本轮仅连接 OPPO PGFM10 |

## 6. PR #141 集中审核修复定向验收

### 6.1 P1-01 任务隔离（`ProjectExportCoordinatorTest` 新增 6 项，均 PASS）

| 审核案例 | 对应测试 | 结果 |
| --- | --- | --- |
| A 正在导出，切换 B，取消 B，A 不受影响 | `cancelOtherProjectDoesNotAffectRunningBatch` | PASS |
| A 正在导出，B 重试失败项，不产生孤立 Pending | `retryOtherProjectWhileRunningRejectedWithoutOrphanPending` | PASS（明确 Rejected） |
| A 正在导出，A→B→A，进度与任务归属正确 | `switchBackToProjectRestoresLatestProgressAndOwnership` | PASS |
| 旧批次取消/重试回调不影响新批次 | `staleBatchCancelAndRetryCallbacksDoNotAffectNewBatch` | PASS（Ignored） |
| 取消发生在素材校验期间 | `cancelDuringAssetVerificationAbortsBeforeSubmit` | PASS |
| 取消发生在 submit 挂起期间，迟到任务正确处理 | `cancelDuringSubmitSuspensionCancelsLateTaskAndDoesNotPublish` | PASS |

### 6.2 P1-02 持久化与中断恢复（`ProjectExportCoordinatorTest` 新增 6 项 + `ExportJournalTest` 2 项，均 PASS）

| 审核故障窗口 | 对应测试 | 结果 |
| --- | --- | --- |
| 提交前持久化失败 | `persistentBindingFailureBeforeSubmitProducesNoExport` | PASS |
| submit 成功但 taskId 未更新时中断 | `restorePublishedTaskWithoutBatchSuccessRecordMapsSucceededWithoutDuplicate` | PASS（taskId 先于 submit 持久化） |
| 底层已发布但批次未记录 Succeeded | 同上 + `ExportJournalTest.batchTaskRecordSurvivesSubsequentNormalExportOverwrite` | PASS |
| 批次成功状态写盘失败 | `terminalPersistFailureKeepsPublishedSuccessTraceableWithoutDuplicate` | PASS |
| 恢复后重复 restore | `restoreReconcilesInterruptedAndPendingItemsToRetryableWithoutDuplicates`、`restoreOnlyRetriesDefinitelyUnsuccessfulItemsAndIsIdempotent` | PASS |
| 重试仅重新执行确定未成功片段 | `restoreOnlyRetriesDefinitelyUnsuccessfulItemsAndIsIdempotent`、`separateBatchExportsInOrderPersistsSnapshotsAndIsolatesPartialFailure` | PASS |
| 普通/AI/批量竞争不串任务 ID/终态 | `concurrentNormalExportDoesNotCrossTaskIdOrTerminal` | PASS |
| 第二段关键绑定写盘失败 | `criticalPersistFailureOnSecondItemStopsBeforeItsSubmitAndRetryOnlyThatItem` | PASS |

### 6.3 UE-08 定向媒体验收（OPPO PGFM10 真机，`Ue07ProjectExportDeviceTest` 7/7）

| 项目 | 结果 | 证据 |
| --- | --- | --- |
| 非整帧对齐多片段合并 | PASS | `06-non-frame-aligned-concat-720p30.mp4`：3.020s、累计 91 帧、PTS 单调、红闪/音频/弹幕映射正确（宿主机 ffprobe/ffmpeg） |
| 音视频轨时长差与容差 | PASS | 视频 3.033333s、音频 3.063492s，差 30.2ms ≤ 150ms（1 帧取整≈33ms + AAC priming/帧对齐 + 尾帧跨度） |
| 合并过程取消清理 | PASS | `07-concat-cancel-cleanup.txt`：取消前临时文件存在→取消后删除；日志 cancelled/uri 空；MediaStore 无记录 |
| 合并失败后重试 | PASS | `08-concat-retry-after-failure-720p30.mp4`（首次 submit 故障注入 Internal→重试成功 6s/180 帧/完整解码）；真实 ENOSPC/强杀未验证并已记录 |
| 普通导出/分别导出不受影响 | PASS | `AiClipExportDeviceTest` 1/1、`CompositionMediaRegressionTest` 2/2、`Ue07ProjectExportDeviceTest` 原 4 项、`ProjectExportUiTest` 8/8 |

## 7. UE-09 审核补充：真实旧 APK 覆盖安装门禁

- 已核查仓库与工作区：**未找到可用旧版本 APK，无独立安全测试环境**。
- 本轮未执行真实旧 APK 覆盖安装验证；该项列为 **UE100-C 删除旧入口之前的验收门禁**（普通项目、独立 AI 历史任务、已调整片段、模板、素材和历史作品）。
- 保留既有迁移机制与已通过的兼容测试，不重新开发迁移模块，不清空真实用户数据，不执行真实付费 AI。
