# #100 Epic 全量功能审计矩阵（任务 B，B-07）

- 审计日期：2026-12-23
- 基线：`f3ab729` + `ec35868` + `ddd3033`
- 审计原则：不按 GitHub Issue CLOSED 状态直接判定；逐项核对实现文件、自动化测试、真实设备/媒体证据。
- 状态口径：`PASS` 已实现且验证通过；`PARTIAL` 仅部分实现或部分验收；`FAIL` 存在真实缺陷；`BLOCKED` 受外部服务/设备阻塞；`NOT VERIFIED` 缺少证据；`N/A` 不在范围。
- “本轮”=2026-12-23 在 API28/API36 模拟器或 API31 真机实际执行；“既有”=注明 commit 的历史同源证据（详见 `device-matrix.md` §6）。

## 1. 统计

| 模块 | 总数 | PASS | PARTIAL | FAIL | BLOCKED | NOT VERIFIED | N/A |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 项目与素材（B-01） | 9 | 9 | 0 | 0 | 0 | 0 | 0 |
| 播放器与时间轴（B-02） | 11 | 11 | 0 | 0 | 0 | 0 | 0 |
| AI 工作流（B-03） | 12 | 11 | 1 | 0 | 0 | 0 | 0 |
| 片段编辑（B-04） | 10 | 10 | 0 | 0 | 0 | 0 | 0 |
| 统一导出（B-05） | 15 | 14 | 1 | 0 | 0 | 0 | 0 |
| 导航入口（B-06） | 7 | 7 | 0 | 0 | 0 | 0 | 0 |
| 合计 | 64 | 62 | 2 | 0 | 0 | 0 | 0 |

> 另有“真实付费 AI 服务（ASR/LLM/OSS/计费）”为独立外部阻塞项，计入 `ai-workflow.md` 的 **BLOCKED**，不对应上表 64 个产品功能项（模拟与真实在 `ai-workflow.md` 分开记录）。
>
> 状态严格性说明：标注 PASS 项均有自动化测试或本轮/既有真机媒体证据支持；仅有人工历史证据且当前构建未复跑的人工步骤（如导出结果分享到剪映）降级为 **PARTIAL**，不将组件/自动化测试等同于完整人工端到端验收。真实云端 AI 多高光正例为外部 BLOCKED，未标为通过。

## 2. B-01 项目模型与素材复用

| 功能 | Issue | 实现文件 | 自动化测试 | 真机/设备证据 | 状态 | 缺口 |
| --- | --- | --- | --- | --- | --- | --- |
| 统一项目模型 | #83/#101 | `domain/model/ProjectWorkspace.kt`、`ProjectDraftRecords.kt` | `ProjectWorkspaceContractsTest`、`ProjectDraftStoreTest`（JVM+设备） | 本轮 API36/API31 `ProjectDraftStoreTest` 2/2 | PASS | — |
| 项目唯一标识 | #83 | `OpenTarget(projectId, ...)`、`ProjectDraftStore` | `ProjectDraftStoreRecoveryTest#m1...`、`#m2SameNameDifferentSources...` | 本轮 API36/API31 | PASS | — |
| 素材索引 | #97 | `data/video/VideoAssetStore.kt`、`VideoAssetFiles.kt` | `ReplayAssetReuseTest`、JVM `VideoAssetTest` | 本轮 API36/API31 `ReplayAssetReuseTest` 1/1 | PASS | — |
| 同场回放识别 | #97 | `ReplaySegmentIdentity.kt`、`ReplaySourceResolver.kt` | JVM `ReplaySegmentSourceIdentityTest` | 既有真实 HLS 13/13（`2417695`） | PASS | — |
| 已下载素材复用 | #97 | `ReplayDownloadCoordinator.kt`、`ReplaySegmentReuse.kt` | `SharedReplayDownloadDeviceTest`、`ReplayAssetReuseTest` | 本轮 API36/API31 + 既有 H10 `reused=3/httpRequests=8` | PASS | — |
| 下载中断恢复 | #97/#94 | `ReplayDownloadJournal.kt`、`ReplayDownloadsImpl.kt` | `ReplayResumeDeviceTest`、`ReplayNetworkMatrixDeviceTest`（既有） | 既有真机 H10 强杀恢复（`2417695`） | PASS | 本轮未重跑外网长下载（见 qa-gap） |
| 已删除素材重新获取 | #97 | `VideoAssetStore` / `ReplayDownloadCoordinator` | `ReplayAssetReuseTest#...RemovalInvalidatesIt`、`SharedReplayDownloadDeviceTest#...RecoverAfterAssetRemoval` | 本轮 API36/API31 | PASS | — |
| 老项目读取及迁移 | #107 | `ProjectDraftRecords.kt`、`ProjectDraftStore` 迁移 | `ProjectDraftStoreRecoveryTest`(6)、`AppPreferencesLegacyFrameRateTest`(3)、JVM `ProjectDraftStoreCompatTest` | 本轮 API36/API31；既有 48 条作品+2 旧项目回放（`2417695`） | PASS | 真机同签名覆盖升级受 #116 约束 |
| 进程重启恢复 | #107 | `ProjectDraftStore`、`AiClipQueueStore` | `ProjectDraftStoreRecoveryTest#m1...`、`#m2InterruptedMigration...` | 本轮 API36/API31；既有 `AiClipRecoveryDeviceTest` 两阶段（`2417695`） | PASS | — |

## 3. B-02 统一播放器与时间轴

| 功能 | Issue | 实现文件 | 自动化测试 | 真机/设备证据 | 状态 | 缺口 |
| --- | --- | --- | --- | --- | --- | --- |
| 播放与暂停 | #102 | `ui/editor/EditorPlayback.kt`、`data/video/ExoVideoPlayer.kt` | `EditorPlaybackTest`（JVM）、`PlaybackLifecycleTest` | 本轮 UI 回归（API28/36/31） | PASS | — |
| 拖动定位 | #102 | `WorkspaceTimeline.kt`、`EditorTimelineLocate.kt` | `UnifiedPlaybackTimelineTest#timelineClickDragAndAccessibilityUseProjectTime` | 本轮 API28/36/31 | PASS | — |
| 时间轴缩放 | #102 | `WorkspaceTimeline.kt` | `UnifiedPlaybackTimelineTest#timelinePinchZoomPanAndClickMapInsideVisibleWindow` | 本轮 API28/36/31 | PASS | — |
| 弹幕同步 | #102/#105 | `EditorPlayback.kt`、`RenderTimeline.kt` | `EditorPlaybackTest`、`Ue100dR1` 弹幕帧标记、`CompositionMediaRegressionTest` | 本轮导出产物帧级验证（`media-probe-report.md`） | PASS | — |
| 时间偏移调整 | #101 | `EditorUiState.kt`、`CommentTextControls.kt` | `UnifiedWorkspaceTest`、`EditorImeLayoutTest`、`Ue100dR1` 正/负偏移 | 本轮 API28/36/31 | PASS | — |
| 高光定位 | #102 | `EditorPlayback.kt`、`EditorTimelineLocate.kt` | `UnifiedPlaybackTimelineTest#aiHighlightChapterLocateMainPlayerAndRestoreAnchorAcrossProjects` | 本轮 API28/36/31 | PASS | — |
| 全屏进入与退出 | #102 | `FullscreenEditorPreview.kt` | `EditorImeLayoutTest#fullscreenRoundTripPreservesInputState`、`FullscreenPreviewZoomTest` | 本轮 API28/36/31 | PASS | — |
| 横竖屏切换 | #102 | `EditorScreen.kt`、`VideoPreviewMatrix.kt` | `D3OrientationDeviceTest`、`D3LandscapeFixturesReviewTest` | 本轮 API31 真机旋转重建 | PASS | — |
| 播放器生命周期 | #102 | `EditorPlayback.kt`、`ExoVideoPlayer.kt` | `PlaybackLifecycleTest`、`ExoVideoPlayerTest` | 既有（`2417695`） | PASS | 本轮未单独重跑 |
| 防止重复创建播放器 | #102 | `EditorScreen.kt` / `PlaybackLifecycle` | `UnifiedWorkspaceTest#switchingPanelsKeepsSingleVideoPlayerInstance`、`EditorImeLayoutTest#repeatedImeTransitionsKeepSinglePlayer` | 本轮 API28/36/31 | PASS | — |
| 页面退出后的资源释放 | #102 | `ExoVideoPlayer.kt`、`DisposableEffect` 释放 | `EditorPlaybackTest`、`PlaybackLifecycleTest`、`ExoVideoPlayerTest` | 既有 + 本轮全屏/面板往返 | PASS | 本轮未单独重跑 `PlaybackLifecycleTest` |

## 4. B-03 AI 工作流

| 功能 | Issue | 实现文件 | 自动化测试 | 真机/设备证据 | 状态 | 缺口 |
| --- | --- | --- | --- | --- | --- | --- |
| 登录与授权 | #103 | `AiWorkspaceViewModel.kt`、`DefaultAiRepository.kt`、`AiCredentialStore.kt` | `AiPanelWorkflowTest`、`AiServiceSettingsScreenTest`、JVM `DefaultAiRepositoryTest`/`AiWorkspaceViewModelTest` | 本轮 API36/API31（模拟）；真实服务 **BLOCKED**（历史 401、无账号/费用授权） | PARTIAL | 真实账号登录与服务端验收未完成 |
| AI 分析任务创建 | #103 | `AiWorkspaceViewModel.kt`、`AiAudioUploadCoordinator.kt` | `AiPanelWorkflowTest#consentNewAnalysisDialog...`、JVM 幂等测试 | 本轮 API36/API31（Fake） | PASS | 真实云端任务仅历史 1 例 |
| 后台任务进度 | #103 | `AiPanel.kt`、`AiPanelState.kt` | `AiPanelWorkflowTest#runningPanelShowsBackgroundProgressAndCancelDialog` | 本轮 API36/API31 | PASS | — |
| 分析期间继续编辑 | #103 | `EditorScreen.kt`、`AiPanelWorkflow` | `AiPanelWorkflowTest#switchingPanelsWhileTaskRunsKeepsProgressAndPlaybackWithoutReemittingEvents` | 本轮 API36/API31 | PASS | — |
| 失败重试 | #103 | `DefaultAiRepository.kt`、`AiPanel.kt` | `AiPanelWorkflowTest#partialFailure...`、`#failedAndCancelled...` | 本轮 API36/API31 | PASS | — |
| 任务取消 | #103 | `AiWorkspaceViewModel.kt`、`AiPanel.kt` | `AiPanelWorkflowTest#uploadPreparationShowsProgressCancelAndRecoveryActions`、`AiClipBatchExportDeviceTest#cancelStops...` | 本轮 API36/API31 | PASS | — |
| 历史任务恢复 | #103/#107 | `AiWorkspaceViewModel.kt`、`FileAiSnapshotStore`、`AiProjectBindingStore` | `AiPanelWorkflowTest#offlineCachedResult...`、`#syncPending...`、`D3AiRecoveryUiTest` | 本轮 API36/API31 | PASS | 进程强杀恢复复用既有两阶段证据 |
| 高光结果展示 | #103 | `AiResultsScreen.kt`、`AiComponents.kt` | `Ue06EndToEndFlowTest`、`Ai03CloseoutDeviceTest` | 本轮 API36/API31（夹具高光） | PASS | 真实云端多高光正例 NOT VERIFIED（外部阻塞） |
| 高光片段审核 | #103 | `AiResultsScreen.kt`、`AiHighlightReviewRules.kt` | `Ai03CloseoutDeviceTest`、JVM `AiHighlightReviewRulesTest` | 本轮 API36/API31 | PASS | — |
| 高光时间调整 | #103/#104 | `ClipsEditorSection.kt`、`AiHighlightReviewRules` | `ClipsPanelWorkflowTest#editDialog...`、`AiClipExportDeviceTest` | 本轮 API36/API31 | PASS | — |
| AI 推荐片段转手动编辑 | #104 | `ClipAiImport.kt`、`ClipsEditorSection.kt` | `ClipsPanelWorkflowTest#mixedManualAndAiClips...`、`Ue06EndToEndFlowTest` | 本轮 API36/API31 | PASS | — |
| AI 服务不可用时普通编辑能力 | #103 | `DisabledAiRepository.kt`、`AiBackend.kt` | `DisabledAiBackendTest`（JVM）、`AiPanelWorkflowTest#readyUnavailable...` | 本轮 API28/36/31 普通导出 | PASS | — |

## 5. B-04 统一片段编辑

| 功能 | Issue | 实现文件 | 自动化测试 | 真机/设备证据 | 状态 | 缺口 |
| --- | --- | --- | --- | --- | --- | --- |
| 手动新增片段 | #104 | `ClipsEditorSection.kt`、`ProjectClipRules.kt` | `ClipsPanelWorkflowTest#emptyStateCreatesFirstClip...`、`#consecutiveManualCreation...` | 本轮 API28/36/31 | PASS | — |
| AI 高光片段 | #104 | `ClipAiImport.kt` | `ClipsPanelWorkflowTest#aiPanelAddsHighlightOnce...`、`Ue06EndToEndFlowTest` | 本轮 API36/API31 | PASS | — |
| 修改开始和结束时间 | #104 | `ClipsEditorSection.kt` | `ClipsPanelWorkflowTest#editDialog...`、`#tailPlayheadClamps...` | 本轮 API28/36/31 | PASS | — |
| 删除片段 | #104 | `ClipsEditorSection.kt` | `ClipsPanelWorkflowTest#deletingLastClipStillShowsUndo...`、`#editingClipDeletedWhileDialogOpen...` | 本轮 API28/36/31 | PASS | — |
| 片段排序 | #104 | `ProjectClipRules.kt`、`ClipsEditorSection.kt` | `ClipsPanelWorkflowTest#reorderSelectionBatchUndo...` | 本轮 API28/36/31 | PASS | — |
| 非法时间输入 | #104 | `ProjectClipRules.kt` | `ClipsPanelWorkflowTest#editDialog...`、JVM `ProjectClipRulesTest`、`ProjectExportUiTest#selectedInvalidClipBlocksStart...` | 本轮 API28/36/31 | PASS | — |
| 重叠片段处理 | #104/#106 | `ProjectClipRules.kt`、`ProjectExportPlanner.kt` | JVM `ProjectClipRulesTest`、`Ue07#concatenated...PreservesOrderOverlap...` | 本轮 API36/API31（合并重叠片段产物探测） | PASS | — |
| 空片段处理 | #104 | `ClipsEditorSection.kt`、`ProjectClipRules.kt` | `ClipsPanelWorkflowTest#emptyStateCreatesFirstClip...`、`#deletingLastClip...` | 本轮 API28/36/31 | PASS | — |
| 项目保存及恢复 | #104/#107 | `ProjectDraftStore.kt` | `ProjectDraftStoreRecoveryTest#ue06ClipCommitPersistsAiMetadata...` | 本轮 API36/API31 | PASS | — |
| 编辑状态跨面板保持 | #104 | `EditorScreen.kt`、`EditorUiState.kt` | `ClipsPanelWorkflowTest#switchingPanelsAndProjects...`、`#returningToClipsPanel...` | 本轮 API28/36/31 | PASS | — |

## 6. B-05 统一导出

| 功能 | Issue | 实现文件 | 自动化测试 | 真机/设备证据 | 状态 | 缺口 |
| --- | --- | --- | --- | --- | --- | --- |
| 纯弹幕输出 | #105 | `Media3ExportEngine.kt`、`EditorWorkspaceScreen.kt` | `Ue07#...PureDanmu...`、`Ue100dR1` 纯弹幕、`PureDanmuWithVideoTest` | 本轮 API36 + API31；主机探测无音轨 | PASS | — |
| 带原声完整视频合成 | #105 | `Media3ExportEngine.kt`、`CompositionPlan.kt` | `CompositionMediaRegressionTest`、`Ue100dR1` 1080p30 原声 | 本轮 API36 + API31；主机探测 | PASS | — |
| 原视频剪辑 | #105 | `ProjectExportPlanner.kt`、`RenderTimeline.kt` | `Ue07#03-source-only-1080p30` | 本轮 API36 + API31 | PASS | — |
| 弹幕叠加剪辑 | #105 | `CommentRenderer.kt`、`RenderTimeline.kt` | `Ue07` 帧标记断言、`CompositionMediaRegressionTest` | 本轮 API36 + API31 | PASS | — |
| 多片段分别导出 | #105/#106 | `ProjectExportCoordinator.kt` | `Ue07#separateBatchExports...`、`AiClipBatchExportDeviceTest` | 本轮 API36 + API31 | PASS | — |
| 多片段按用户顺序合并导出 | #106 | `ProjectExportPlanner.kt`、`ProjectExportCoordinator.kt` | `Ue07#concatenated...`、`#longVideoMidAndTail...`、`#nonFrameAligned...` | 本轮 API36 + API31 主机探测 | PASS | — |
| 自定义分辨率 | #105 | `OutputSpecOverlay.kt`、`OutputSpecPresentation.kt` | `Ue100dR1` 1080p30/720p30、既有 `OutputSpecOverlayTest` | 本轮 API36 | PASS | — |
| 帧率及输出规格 | #105/#99 | `ProjectFrameRate.kt`、`OutputSpec.kt` | `Ue100dR1` 720p60、JVM `ProjectFrameRateTest`、`ExportPresentationTest` | 本轮 API36（30/60fps 精确） | PASS | — |
| 导出进度 | #105 | `ExportForegroundSession.kt`、`RenderTaskScreen.kt` | `ProjectExportUiTest`、`RenderTaskScreenTest`（既有） | 既有 `2417695`；本轮导出状态机通过 | PASS | 本轮未重跑两测试类 |
| 取消导出 | #105 | `ExportCoordinator.kt` | `Ue07#cancellingConcatCleans...`、`ProjectExportUiTest`、`AiClipBatchExportDeviceTest#cancel...` | 本轮 API36 `07-concat-cancel-cleanup.txt` | PASS | — |
| 失败重试 | #105 | `ExportCoordinator.kt` | `Ue07#mergeFailureThenRetry...`、`ProjectExportUiTest#projectExportFailure...` | 本轮 API36（180 帧产物解码 OK） | PASS | — |
| 相册写入 | #105 | `GalleryPublisher.kt`、`MediaStoreVideos.kt` | `Ue07` / `Ue100dR1`（读取发布 URI 并拉取） | 本轮 API36 + API31 | PASS | — |
| 导出结果预览 | #105 | `ExportResultScreen.kt`、`GalleryViewModel.kt` | `ExportHistoryScreenTest`、既有 `Ux05WorksEvidenceTest` | 本轮 `ExportHistoryScreenTest` 7/7；既有 UI 截图 | PASS | — |
| 导出结果分享 | #105 | `GalleryActions.kt` | 既有手动+仪器化证据（无当前构建复跑） | 既有 `AI-CLOSEOUT` 分享到剪映（`1a4c505`，2026-12-20）、`UE10` 真机（`2417695`） | PARTIAL | 当前构建未人工复跑分享/剪映导入；组件代码未变 |
| 文件删除后的异常处理 | #105 | `GalleryViewModel.kt`、`ExportHistoryScreen.kt` | `ExportHistoryScreenTest#missingFilesAreGrouped...`、`TaskCenterScreenTest#deletedMediaStore...` | 本轮 API28/36/31 | PASS | — |

## 7. B-06 统一入口

| 功能 | Issue | 实现文件 | 自动化测试 | 真机/设备证据 | 状态 | 缺口 |
| --- | --- | --- | --- | --- | --- | --- |
| 首页新建项目 | #83/#101 | `ImportScreen.kt`、`EditorScreen.kt` | `ImportScreenTest`、`UnifiedWorkspaceTest#localVideoWithoutComments...` | 本轮 API28/36/31 工作台用例；既有真机入口截图 | PASS | — |
| 最近项目 | #83 | `EditorScreen.kt`、`RecentImportStore` | `ProjectDraftStoreRecoveryTest`、JVM `RecentImportRulesTest` | 本轮 API36/API31 | PASS | — |
| 历史项目 | #107 | `ProjectDraftStore.kt`、`EditorViewModel.openTarget` | `ProjectDraftStoreRecoveryTest`(6) | 本轮 API36/API31 + 既有回放证据 | PASS | — |
| AI 历史任务 | #103 | `AiPanel` / `EditorAiReturnRule.kt` | JVM `EditorAiReturnRuleTest`、`EditorAiNavigationTest`、`AiPanelWorkflowTest#foreignProjectTask...` | 本轮 API36/API31 | PASS | — |
| 作品库 | #101 | `ExportHistoryScreen.kt`、`GalleryViewModel.kt` | `ExportHistoryScreenTest`(7)、`D3ReviewFix390DpUiTest` | 本轮 API28/36/31 | PASS | — |
| 全局任务中心 | #37/#101 | `TaskCenterScreen.kt`、`TaskCenterViewModel.kt`、`TaskCenterDataSources.kt` | `TaskCenterScreenTest`(9)、JVM `TaskCenterViewModelTest`、`TaskCenterReadModelTest` | 本轮 API28/36/31 | PASS | — |
| 旧导航参数兼容 | #107/#108 | `EditorScreen.kt`（`taskDetailReturn`/`taskCenterReturn`）、`EditorViewModel.pendingOpenTarget` | `TaskCenterNavigationStateTest`、`TaskCenterBackNavigationTest`、`D3CrossPageUiTest`（既有） | 本轮 `TaskCenterScreenTest` 往返入口、`D3ReviewFix390DpUiTest#taskCenterRoundTrip...`（既有/本轮 ExportHistory） | PASS | 无外部深链（Manifest 仅 MAIN/LAUNCHER，已核查） |

## 8. 结论

- 64 项功能：**62 PASS / 2 PARTIAL / 0 FAIL / 0 BLOCKED**。
- 2 项 PARTIAL：AI 登录与授权（真实服务受外部阻塞，模拟链路完整通过）、导出结果分享（仅历史人工证据，当前构建未人工复跑剪映导入）。
- 真实付费 AI 的 ASR/LLM/OSS/计费单独记录为 **BLOCKED**，不降低 #108/#100 关闭标准。
- 人工端到端流程与自动化/生产管线测试分别记录：本轮实际执行自动化测试、真实 Media3 导出与主机探测；完整人工 UI 走查、剪映人工验收、相册人工播放在本轮未重新执行（沿用既有证据并标注 commit）。
- 少量条目依赖既有同源证据（已注明 commit `2417695` / 历史 AI 联调），本轮未重复执行的原因与范围见 [qa-gap-reconciliation.md](qa-gap-reconciliation.md)。
