# UE100-D 验收报告（M1–M3 / U1–U2 / R1–R3）

状态含义：`PASS`＝已实际执行并断言通过；`FAIL`＝执行失败；`BLOCKED`＝前置条件阻塞；`NOT TESTED`＝未执行，不计入通过。

验证层级标注：`JVM`＝单元测试；`DEVICE-AUTO`＝真机 Compose/Instrumentation 自动化；`DEVICE-FIXTURE`＝真机真实媒体管线 + 合成夹具；`DEVICE-SIM`＝真机模拟/脚本化服务；`DEVICE-REAL`＝真实云端/真实直播网络（本轮均未执行）。

| 项 | 子项 | 结果 | 验证层级与证据 |
|---|---|---|---|
| M1 | 旧版 APK 覆盖安装到当前版本 | PASS | DEVICE-AUTO：`UpgradeProbeD.kt` seed 在旧版基线 `b1ab950`（versionCode 1，`.ue100d`）写入，新版（versionCode 2）`adb install -r` 覆盖；`firstInstallTime=2026-12-21 22:05:46` 保持，`lastUpdateTime=22:05:54` |
| M1 | 至少两个独立项目 A/B | PASS | 探针：A 链接项目（自定义背景、60 FPS、+500 ms、0.5–2.5 s 区间、842 ms 位置、2 条留言、真实视频素材）；B 本地视频项目（-200 ms、30 FPS、120 ms 位置、独立素材） |
| M1 | 自定义背景/参数/素材完整保留 | PASS | 探针：恢复校验 `style.offsetMs/frameRateFps/exportRange/previewPositionUs/comments/customBackground`、`images.exists`、`videos.verify().available`、按 `replay:ue100d-a` 复用素材 |
| M1 | A → B → A 切换独立 | PASS | 探针：`drafts.open(idB)` 校验 B 字段与 A 不同，再 `open(idA)` 复验 A 未被污染 |
| M1 | 强制停止并重启数据一致 | PASS | 探针 `verify` 连续执行两轮，中间 `adb shell am force-stop com.pockt48.lrc_to_cc_video.ue100d`，两轮均 `OK (1 test)`，见 [upgrade-probe.txt](upgrade-probe.txt) |
| M1 | 最近项目列表无重复 ID | PASS | 探针：`repairIndex()` 后 `recent.list()` 的 `projectId` 数量与去重数量一致，且包含 A/B/C/D |
| M2 | 同名不同来源不误合并 | PASS | 探针：C/D 同名“同名项目”不同文件来源，ID 不同、各自偏移 10/20 ms 保留；`ProjectDraftStoreRecoveryTest` 设备测试 6/6 通过 |
| M2 | 旧无 ID 项目派生稳定 ID | PASS | 探针：写入无 ID v1 归档（文件名使用确定性派生 ID），升级后打开 ID 一致、旧 LRC 留言可读、重复打开稳定；`ProjectDraftStoreRecoveryTest` 覆盖旧无 ID 最近记录唯一来源绑定 |
| M2 | 损坏 JSON 隔离且其他项目可打开 | PASS | 探针：首次打开损坏项目抛 `CorruptProjectException` 且 `corrupt/` 保留非空副本，原文件移走；再次打开安全返回缺失；A/B/C/D 仍可打开 |
| M2 | 未知版本只读且不覆盖 | PASS | 探针：version=99 抛 `UnsupportedProjectVersionException`，打开前后文件字节完全一致，其他项目可打开 |
| M2 | 三阶段中断迁移重试两次 | PASS | DEVICE-AUTO：`ProjectDraftStoreRecoveryTest.m2InterruptedMigrationReplaysEachStageIdempotently` 覆盖 `prepared`、`manifestCommitted`、`indexed`（含索引写入失败重试两次），本轮真机 6/6 通过 |
| M2 | 素材权限失效/错片拒绝关联 | PASS | DEVICE-AUTO/JVM：`EditorViewModelTest.unavailableVideoShowsRelinkSheetAndRejectsMismatchedFileWithoutChangingDraft`、`RelinkSheetTest`、`VideoAssetStoreTest`（既有真机）与 UI 恢复关联冒烟通过；探针验证 B 与 A 素材不串联 |
| M3 | 旧 AI 任务完整离线结果可读 | PASS | DEVICE-AUTO：探针写入 Completed/summary/chapters/2 highlights/resultVersion=2，升级后逐字段校验一致；`Ai02CacheAndAccountDeviceTest` 4/4 真机通过 |
| M3 | 已调整高光/审核状态/顺序保持 | PASS | DEVICE-AUTO：探针校验 h1 调整区间 500–1500 ms + Adopted、h2 Rejected 且原区间与顺序保持；`AiWorkspaceViewModelTest` 旧任务恢复测试通过 |
| M3 | 账号甲退出/乙登录/甲重登隔离且可恢复 | PASS | DEVICE-AUTO/JVM：探针 bob scope 读快照为 null、审核为 Missing，alice 重读结果完全一致；`Ai02CacheAndAccountDeviceTest.persistentAccountsAreIsolatedAndReloginRestoresOwnCache` 通过；`AiWorkspaceViewModelTest.legacyIndependentTaskRestoresReviewedAdjustmentsOnlyForOwnerWithoutUploadsOrCreation` 断言上传调用与创建任务计数均为 0（不新增上传/创建） |
| M3 | 恢复过程不触发重复上传/创建 | PASS | JVM：同上断言 uploadCalls=1 未增加、createdJobs 未增加；探针断言快照/审核文件字节读取前后完全一致（无重写） |
| M3 | 真实云端账号链路 | NOT TESTED | DEVICE-REAL：按约束未登录/调用真实云端 |
| U1 | 时间输入临时值、样式、选区、面板切换、全屏、旋转/重建、焦点恢复 | PASS | DEVICE-AUTO：`UnifiedWorkspaceTest.temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen`、`fivePanelsSwitchWithoutResettingPlaybackOrProjectState`、`EditorViewModelTest.pickPanelKeepsProjectStateAndRestoresPanelAfterRecreation`、`transientTimingInputIsIsolatedPerProjectAndRestoredForOwner` |
| U1 | 播放器实例计数为 1、无双播放器/双音轨 | PASS | DEVICE-AUTO：`UnifiedWorkspaceTest.switchingPanelsKeepsSingleVideoPlayerInstance`（CountingVideoPlayer loads=1）、`UnifiedPlaybackTimelineTest.fullscreenSharesTimelinePlaybackAndPositionWithWorkspace`；PlaybackLifecycleTest 后台暂停 |
| U2 | 360×740 / 390×844 / 横屏 844×390 | PASS | DEVICE-AUTO：`Ue100dUiEvidenceTest` 14/14，截图覆盖 360×740、390×844、844×390（逻辑画布等比适配测试窗口），五个面板入口高度 ≥48 dp |
| U2 | 字体 1.0 / 1.3 / 2.0 | PASS | DEVICE-AUTO：矩阵截图与可点击性断言；2.0 字体下发现并修复总时长换行问题；编辑弹层在 2.0 字体下时间输入与保存/取消可达 |
| U2 | 浅色 / 深色主题 | PASS | DEVICE-AUTO：双主题截图 15 张（见 screenshots）；`UnifiedWorkspaceTest` 浅色 2.0 字体入口可达 |
| U2 | 五个面板入口与主要操作可达、无文字裁切/重叠/遮挡 | PASS | DEVICE-AUTO：`fiveEntriesStayReachableAtSmallScreenLargeFontAndWideLayout`、`Ue100dUiEvidenceTest`（核心节点 displayed、clip 编辑/保存可达、导出设置 sheet 可达、批量部分失败 sheet 可达）、`AiPanelWorkflowTest.smallScreenLargeFontKeepsConsentConfirmAndResultActionsReachable`、`ClipsPanelWorkflowTest.smallScreenLargeFontKeepsClipActionsAndDialogReachable` |
| U2 | 可点击控件具备可理解无障碍语义 | PASS | DEVICE-AUTO：`Ue100dUiEvidenceTest.assertWorkspaceCoreReachable` 对当前页面所有点击节点断言 `Text/ContentDescription` 非空；`ImportScreenAccessibilityTest` 首页可点击节点均有朗读文本 |
| U2 | TalkBack 真实语音与焦点顺序 | NOT TESTED | 需人工开启 TalkBack 走查；本轮仅完成语义标签自动化与截图检查 |
| U2 | 软键盘弹出时不遮挡时间输入框 | NOT TESTED（人工 IME） | 2.0 字体弹层内开始/结束时间、保存/取消可达已自动化通过；未在真机实际弹出软键盘截图验证；`EditorWorkspaceScreen` 根节点与导出/批量 sheet 已使用 `imePadding()` |
| R1 | 1080p / 720p、30 FPS / 设备支持时 60 FPS | PASS | DEVICE-FIXTURE：`Ue100dR1ExportDeviceTest` 3/3；NOH-AN00 编码器 `supports720p60=true`，实际导出 1920×1080@30（90 帧）、1280×720@30（纯弹幕 60 帧）、1280×720@60（90 帧、16.67 ms 步长） |
| R1 | 纯弹幕与原片合成、保留原声 | PASS | DEVICE-FIXTURE：纯弹幕仅视频轨绿幕、无音轨；合成 1080p/720p 含 H.264+AAC；`Ue07ProjectExportDeviceTest` 7/7 含原片剪辑 1080p30 |
| R1 | 正/负时间偏移、自定义导出区间 | PASS | DEVICE-FIXTURE + 宿主机 ffmpeg：+500 ms 1080p 合成区间 [9.5,12.5) 红闪/弹幕/音频脉冲同步；-500 ms 720p 纯弹幕区间 [0.5,2.5) 弹幕 0.5 s 出现；Ue07 负偏移分别导出与 +300 ms 非整帧合并通过 |
| R1 | 保存后重新打开项目 | PASS | DEVICE-AUTO：`Ue06EndToEndFlowTest` 真实草稿保存重开；`ProjectDraftStoreRecoveryTest` 项目切换/重启；`UnifiedPlaybackTimelineTest` 锚点恢复 |
| R1 | 编码格式、分辨率、实际帧率、轨道、时长、首尾帧、时间戳连续、音画同步、弹幕同步、完整解码 | PASS | DEVICE-FIXTURE + 宿主机：13 个 MP4 全量 `ffprobe`/`ffmpeg -xerror` 解码 rc=0，PTS 单调且无重复/缺失帧，音视频轨时长差在容差内（最大 51 ms ≤150 ms），R1 与 Ue07 关键红闪/弹幕/脉冲抽样全 PASS，见 [media-verification.md](media-verification.md) |
| R1 | 相册系统播放器播放 | PASS | DEVICE-FIXTURE：将导出的 1080p30 文件登记到 MediaStore 并用系统“华为视频”打开播放，截图 `screenshots/gallery-system-player-playback.png`；验证后删除合成测试记录 |
| R1 | 真实有效直播 ID → 未登录导入 → 获取回放 → 导出的连续链路 | NOT TESTED | 未使用真实直播 ID 下载数百 MB 回放；本轮使用本地夹具与可控 HLS 服务分别验证链路各段 |
| R2 | 授权、上传、分析进度、部分失败、重试、结果、审核、调整、加入剪辑、混入手动片段、排序、批量导出、相册 | PASS | DEVICE-SIM/JVM：`AiWorkspaceViewModelTest`（含部分失败重试、审核、批量导出、重试失败项）、`Ai02WorkspaceDeviceTest` 4/4、`Ai02PreviewDeviceTest` 7/7、`Ai03CloseoutDeviceTest` 1/1（审核调整 → 冷启动恢复 → 真实批量导出 2 段 → 相册文件抽检）、`AiPanelWorkflowTest` 15/15、`ClipsPanelWorkflowTest` 17/17、`Ue06EndToEndFlowTest` |
| R2 | 未登录、服务关闭、拒绝授权不上传 | PASS | JVM：`AiWorkspaceViewModelTest.loggedOutUserCanLoadLocalAssetButNeverUploadsOrCreatesJob`、`disabledCapabilitiesBlockAnalysisWithoutCreatingTask`、`consentDefaultsUncheckedAndRejectingAuthorisationCreatesNoTask`、`serviceDisabledGateBlocksEventsWithoutNetworkOrImport` + 真机 `AiWorkspaceScreenTest` 阻断状态 |
| R2 | 快速重复点击不重复创建任务 | PASS | JVM：`confirmedConsentSubmitsWithForceNewFalse...`、`activeTaskGuardPreventsCrossProjectOverwriteAndParallelTask`；DEVICE-AUTO：`AiPanelWorkflowTest.consentShows...LocksDuplicateConfirmation` |
| R2 | 后台恢复、断网恢复、进程重启、离线缓存 | PASS | JVM：`leavingPageKeepsTaskRunningAndResumeRestoresScreenAndSavedStateRestoresJob`、`processRecreationRestoresRunningJobAndResumesSyncAndPolling`、`offlineCacheAndMissingSourceKeepResultsButRequireFingerprintToRelink`；DEVICE-AUTO：`Ai02CacheAndAccountDeviceTest`（断网、网络恢复、账号隔离）与 `Ai02WorkspaceDeviceTest`（离线冷启动、上传恢复） |
| R2 | 旧响应不覆盖新版本、重新分析不覆盖已调整片段 | PASS | JVM：`lateOldSnapshotCannotOverwriteNewerResultVersion`、`restoredReviewIsPreservedAcrossNewAiVersionAndAccountSwitchClearsIt`；DEVICE-AUTO：`Ai02CacheAndAccountDeviceTest.newerVersionWinsAndStaleResponseDoesNotDowngradeCache` |
| R2 | 导出失败仅重试失败项、素材失效重新关联 | PASS | JVM：`batchExportFailureKeepsSelectionClearsStaleHintsAndRecoversAfterRelink`、`batchExportMissingSourceRequiresRelinkAndSelectionChangeClearsError`；DEVICE-AUTO：`AiWorkspaceScreenTest.batchExportFailure...`、`reviewScreenMissingSourceOffersRelink` |
| R2 | 真实付费 AI 云端链路 | NOT TESTED | 按用户约束未授权，未发起真实上传或计费调用 |
| R3 | 普通/AI 入口同场同时下载只创建一次、不重复下载/登记、共享进度结果 | PASS | DEVICE-AUTO：`SharedReplayDownloadDeviceTest` 1/1（本地可控 HLS 服务，并发 submit 只启动 1 个任务、adoptCalls=1、完成后再次 submit 不重下）；JVM：`AiWorkspaceViewModelTest.inFlightReplayDownloadStartedByEditorIsSharedWithoutSecondTaskOrRegistration`、`EditorViewModelTest` 新增强停/移除/切换测试 |
| R3 | 下载期间手动替换不被覆盖、校验期间替换/移除不被覆盖 | PASS | JVM：`EditorViewModelTest.manualReplacementWinsBeforeReplayCompletion`、`manualReplacementWinsDuringReplayVerification`、`manualReplacementIsPersistedAndSurvivesForceStopRestore`、`removingVideoDuringReplayVerificationIsNotOverwritten` |
| R3 | 切换到项目 B 不被 A 异步结果污染、返回 A 自动关联、强停重启 | PASS | JVM：`EditorViewModelTest.replayCompletedWhileEditingAnotherProjectIsAdoptedAfterReturningAndRestart`、`manualBindingAndAutomaticBindingAreIsolatedAcrossProjectSwitch`、`removedVideoStaysRemovedAfterRestartUntilExplicitRedownloadRestoresBinding` |
| R3 | 旧任务入口/深链重入 | PASS（模拟入口） | JVM：`EditorViewModelTest.openTargetIsConsumedOnceAcrossRecreationAndMissingTargetKeepsCurrentProject`、`repeatedAiHistoryOpenWithFreshRequestIdsReturnsToTargetProject`、P0-02 测试二次全新 `ViewModel` 进入恢复；未通过系统外部真实深链逐个唤起（见 remaining） |
| R3 | 已有有效素材复用、失效/删除后重新下载、其他入口正常关联 | PASS | DEVICE-AUTO：`ReplayAssetReuseTest`、`SharedReplayDownloadDeviceTest`（失效后重新下载）；JVM：`linkProjectReusesExistingReplayAssetWithoutDownloadingAgain`、`replayDownloadActionReusesExistingAssetWithoutResolvingOrSubmitting`、`replayCompletedByAnotherInitiatorIsAdoptedIntoBoundProject` |
| R3 | 真实直播环境并发下载 | NOT TESTED | 未在真实数百 MB 回放上双入口人工连续走查；用可控本地 HLS 服务完成并发与计数验证 |
