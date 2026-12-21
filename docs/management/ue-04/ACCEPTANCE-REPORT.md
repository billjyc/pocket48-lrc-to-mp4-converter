# UE-04 / Issue #102 验收报告

- 验收对象：统一播放器、项目时间轴与高光定位（Issue #102，Epic #100）
- 分支：`codex/ue-04-unified-timeline`（基于 `origin/main` `ce5cb57`）
- 验收环境：
  - 真机：OPPO PGFM10，Android 16（API 36），1240×2772 / density 560（约 354dp 宽），debug 构建；设备序列号不记录。
  - 交叉验证：Android 12（API 31）arm64 模拟器（AVD `ue04`，1080×2220 / 420，临时环境，不计入真机验收）。
  - 构建：macOS，Gradle Wrapper，`testDebugUnitTest`、`assembleDebug`、`assembleDebugAndroidTest`、`lintDebug`。
- 总体结论：**通过**；存在明确标记的 NOT TESTED 项与一项已复现基线一致的 Android 16 取帧测试差异（非本轮引入）。

## 1. Issue #102 需求逐条对照

| # | 验收条件 | 结论 | 实现位置 | 证据 |
| --- | --- | --- | --- | --- |
| 1 | 点击高光、总结章节或手动片段时主播放器定位到正确时间，退出预览恢复编辑位置 | **PASS** | `EditorTimelineLocate.kt`、`EditorPlayback.kt`（previewLocate/exitPreview/锚点）、`AiPanel.kt`、`EditorWorkspacePanels.kt`、`EditorWorkspaceScreen.kt` | 真机 `UnifiedPlaybackTimelineTest`（AI 高光/章节、连续点击、片段定位、退出恢复 2_345_678µs/1_700_000µs、失效素材错误）；JVM `EditorPlaybackTest`；真机截图 `screenshots-device/01`–`03` |
| 2 | 验证弹幕时长 29:47.565、原片 30:16 等不等长场景，允许访问原片尾部 | **PASS** | `ProjectTimeline.kt`（ProjectDurationPolicy/TimelineViewport）、`PrepareExportUseCase.kt`、`EditorUiState.kt`、`EditorViewModel.kt` | 真机截图 `06-video-tail-30m10s.png`（播放头 30:10 / 00:30:16，可访问尾部）；JVM `ProjectTimelineTest`、`EditorUiStateDurationTest`、`EditorViewModelTest.longerVideoAndOffsetShareDurationPolicyBetweenPreviewAndExport`（±500ms 偏移只应用一次，预览/导出时长均为 1_816_000ms） |
| 3 | 9:16 素材在 16:9 画布无拉伸，拖动框与可见画面一致 | **PASS（自动化回归）** | 本轮未改动几何核心：`VideoLayer.kt`、`VideoSurfaceLayer.kt`、`VideoRegionEditor.kt`、`EditorUiState.kt` 播放时长口径 | JVM `VideoPreviewMatrixTest`（9:16 在 16:9 Fit/Crop、溢出）；真机回归 `EditorVideoRegionWalkthroughTest` 6/6、`VideoRegionGestureTest` 9/9、`VideoRegionEditorOverlayTest` 2/2、`VideoRegionWarningTest` 4/4、`VideoSelectionBarTest` 1/1；几何细节沿用 #54/#92 与 UE-03 验收，未见回归 |
| 4 | 后台恢复和面板切换不会重复播放音频 | **PASS（自动化）** | `RunVideoPlayback.kt`、`EditorPlayback.kt`、`ExoVideoPlayer.kt`、`VideoPlayer.kt`、`MainActivity.kt`、`RunVideoAsset` | 真机 `PlaybackLifecycleTest`（前后台暂停视频与帧时钟、恢复不自动播放且位置不跳变）；真机 `ExoVideoPlayerTest` 11/11（同素材重复加载不重置、输出面所有权、真实 seek 落点）；`UnifiedWorkspaceTest` 单播放器实例与切面板保持播放状态。真实听感录音未执行，见 §5 |

### TECH.md §3 / ACCEPTANCE T1–T3 对照

| 用例 | 结论 | 证据 |
| --- | --- | --- |
| T1 原片 30:16，留言 29:47.565，偏移 ±500ms，定位 30:10：尾部可播、偏移只生效一次、预览与导出一致 | **PASS** | `ProjectTimelineTest`、`EditorViewModelTest`、`EditorUiStateDurationTest`、真机截图 `06-video-tail-30m10s.png`；`PrepareExportUseCase` 统一时长策略；偏移只在 `VideoStyle.timeline` 应用一次，导出计划时间线与偏移相符 |
| T2 连点章节、高光、片段，进入全屏再退出，后台前台往返：回到首次锚点、无双音轨、旧加载回调不能污染新项目 | **PASS（自动化）** | `EditorPlaybackTest`；真机 `UnifiedPlaybackTimelineTest.aiHighlightChapterLocateMainPlayerAndRestoreAnchorAcrossProjects`（连点章节更新目标、退出恢复锚点、切项目自动清理预览并恢复锚点位置）、`fullscreenSharesTimelinePlaybackAndPositionWithWorkspace`、`PlaybackLifecycleTest`；真机 `ExoVideoPlayerTest`（同素材加载幂等、旧输出面销毁不清理新输出面）；VM 导入/时间线/位置保存跨项目归属校验 |
| T3 9:16 置于 16:9，Fit/Crop 互切，拖动、缩放、复位 | **PASS（自动化回归）** | `VideoPreviewMatrixTest` + 真机视频区域 5 个测试类（22 项）通过；本轮未修改几何实现 |

## 2. 重点风险专项核对

| 风险 | 处理与结论 |
| --- | --- |
| 播放器进度回调与用户拖动时间轴覆盖 | `EditorPlayback.seek` 立即暂停并清临时预览；`RunVideoPlayback` 帧循环先检查 `playing/run`，定位/启动时使用 seek settle 屏障，避免旧位置回写；时间轴拖动按帧合并、松手精确 seek。测试：`UnifiedPlaybackTimelineTest.timelineClickDragAndAccessibilityUseProjectTime`、`EditorPlaybackTest` |
| 快速连续 Seek 定位错误 | `ExoVideoPlayer.currentPositionUs` 只返回真实位置；`RunVideoPlayback` 屏幕结算屏障 90 帧超时；`ExoVideoPlayerTest.rapidSeeksAndSeekBeforeReadyLandOnTheLatestTarget` 在真机验证最后一次目标真实落点；`UnifiedPlaybackTimelineTest` 连续定位 |
| 视频时间、项目时间、片段时间混用 | `TimelineViewport` 统一时间↔像素；`ProjectLocator` 统一原片 ms→µs 仅一次；`ProjectDurationPolicy` 统一时长；`ExportClip.previewTimeUs` 沿用帧边界。测试：`ProjectTimelineTest`、`EditorPlaybackTest` |
| 弹幕偏移后预览与导出不同步 | 偏移仅在 `VideoStyle.timeline` 应用一次；`PrepareExportUseCase` 与编辑器共用时长策略。测试：`ProjectTimelineTest.prepareExportUsesUnifiedDurationAndAppliesOffsetOnlyOnce`、`EditorViewModelTest.longerVideoAndOffsetShareDurationPolicyBetweenPreviewAndExport`；模拟器 `Ux05OffsetClipExportTest` 2/2 通过（色块验证偏移一次） |
| 视频媒体时长与实际可播放时长不一致 | `EditorUiState.playbackDurationUs` 取元数据/内容较大值；`RunVideoPlayback` 播到 Ended 时按项目末尾收敛并暂停；定位/浏览不会崩溃。`Mp4PresentationDurationDeviceTest` 真机 6/6 通过 |
| 切换项目后旧异步任务回写新项目 | `EditorViewModel` 视频导入归属检查 + 切换取消 + 进度回调校验；时间线 generation + 项目/草稿校验；保存位置携带 projectId 复核。测试：`EditorViewModelTest.projectSwitchDuringVideoImportDoesNotWriteResultIntoNewProject`、`previewPositionSaveIgnoresStaleProjectId`、`timelineDensityUsesAccessibleDurationWhenExplicitOutputIsShort` |
| AI 历史任务重复打开定位到错误项目 | 定位前 `resolveAiPanelTaskScope` 校验项目/账号/素材绑定；`EditorPlayback.onProjectContextChanged` 切项目/素材清理定位并恢复锚点；`EditorAiNavigation` 历史目标独立 requestId（UE-03）。测试：真机 `UnifiedPlaybackTimelineTest.aiHighlightChapterLocateMainPlayerAndRestoreAnchorAcrossProjects`、`aiLocatorDisablesWhenSourceUnavailable` |
| 面板切换、前后台引起播放器重建或泄漏 | 面板切换不重建播放器；工作台↔全屏共享 `EditorPlayback` 与单例播放器；全屏先 detachSurface 再 attach，旧图层按所有权解绑；后台暂停；`MainActivity.onDestroy` release。测试：`UnifiedWorkspaceTest`、`PlaybackLifecycleTest`、`UnifiedPlaybackTimelineTest.fullscreen...`、`ExoVideoPlayerTest` |
| 素材失效、权限撤销、视频缺失导致崩溃 | 无可用视频时不调用播放器；素材变化暂停并解绑；Exo 失败转为错误横幅；定位返回可读 Invalid 并就地提示；片段引用失效素材不改变播放位置。测试：`aiLocatorDisablesWhenSourceUnavailable`、`clipLocatorPreviewsRestoresAnchorAndReportsInvalidAsset`、`EditorViewModelTest` 失效/关联既有回归 |
| 长视频播放及高频进度更新引发 Compose 性能问题 | 播放头在 Canvas 绘制阶段读取位置；播控时间/滑块拆分为独立小组件；时间轴刻度布局按标签缓存；`rememberProjectMonitorFrame` 使用 snapshotFlow+conflate 后台准备帧；定位/上下文只在低频事件更新状态。未做真机帧率基准，见 §5 |

## 3. 自动化测试命令及实际结果

| 层级 | 命令 | 实际结果 |
| --- | --- | --- |
| JVM 单元测试 | `./gradlew :app:testDebugUnitTest` | **124 类 / 887 用例全部通过**，0 失败、0 错误、0 跳过 |
| Debug 构建 | `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| AndroidTest 构建 | `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| Lint | `./gradlew :app:lintDebug` | 0 errors，121 warnings，1 hint（既有类型；本轮改动文件无新增功能性告警） |
| 真机核心 UI（PGFM10） | `adb shell am instrument -w -e class <6 classes> ...` | **29/29 PASS**（`device-pgfm10-instrumentation-core.txt`） |
| 真机 ExoPlayer 设备 | `am instrument ... ExoVideoPlayerTest` | **11/11 PASS**（`device-pgfm10-exo-video-player.txt`） |
| 真机证据采集 | `am instrument ... Ue04EvidenceTest` | **5/5 PASS**（`device-pgfm10-evidence-capture.txt`） |
| 真机回归 | `am instrument ... <10 classes>` | **79/79 PASS**（`device-pgfm10-instrumentation-regression.txt`） |
| 真机导出常规回归 | `PureDanmuWithVideoTest`、`Mp4PresentationDurationDeviceTest` | **7/7 PASS**（`device-pgfm10-export-regression-pass.txt`） |
| 模拟器交叉验证（API31） | 核心 29 + Exo 11 + 回归 79 + 证据 5 + Ux05 2 | **126/126 PASS**（`emulator-*.txt`） |

### 真机 PGFM10 Android 16 上的既有导出测试差异

- `Ux05OffsetClipExportTest` 在 PGFM10 上 2/2 失败：1.7s 帧红像素=0、末帧红像素=1002；容器帧数/时长/PTS 检查全部通过（90 帧、3s、30fps）。
- 同设备用 `main` 基线 APK（SHA-256 `a30990bc75b040da22c9a960be074bfe24ef0180587233e7ddbb1b26f5c2e0f0`）复现完全相同的 2 项失败（`device-pgfm10-export-offset-baseline-main.txt`）。
- 最终验证使用 Debug APK SHA-256 `7636d5930ff0d9e16c06bf47d19f8dd0b8f29d09d59ba1c243f2e2b4f97b225d`，真机核心 29/29、Exo 11/11、证据 5/5、回归 79/79 在最终代码上复跑通过。
- 同用例在 Android 12/API31 模拟器 2/2 通过（`emulator-export-offset-regression.txt`），历史 RELEASE-01 在 NOH-AN00 Android 12 真机也全部通过。
- 结论：属于 PGFM10 Android 16 上 `MediaMetadataRetriever` 取帧时点/容器呈现差异，**非 UE-04 引入**；本轮未修改导出引擎。

## 4. 真机型号、系统版本、测试场景与状态

| 场景 | 状态 | 说明/证据 |
| --- | --- | --- |
| 真机仪器化核心（播放/时间轴/定位/全屏/面板/前后台） | **PASS** | 29/29，`device-pgfm10-instrumentation-core.txt` |
| 真机真实 ExoPlayer（加载/CFR/VFR seek/快速 seek/旋转/表面所有权/重复加载） | **PASS** | 11/11，`device-pgfm10-exo-video-player.txt` |
| 真机回归（AI 工作台、视频面板/区域/选框、输出规格、能力、证据） | **PASS** | 79/79，`device-pgfm10-instrumentation-regression.txt` |
| 真机主应用冷启动冒烟 | **PASS** | COLD 493ms，无 FATAL；`screenshots-device/07-launch-home-smoke.png` |
| 纯弹幕项目（夹具状态 UI + 回归） | **PASS（自动化）** | `UnifiedWorkspaceTest`、`EditorWorkspaceScreenTest`、`Ux05` 纯弹幕（模拟器）、UI 证据截图；真机系统文件选择器手工导入未执行 → **NOT TESTED** |
| 本地视频项目 / 横竖版视频 | **PASS（自动化）** | 真机 `ExoVideoPlayerTest`（含旋转与可变帧率素材）、`EditorVideoRegionWalkthroughTest`、`UnifiedWorkspaceTest.localVideoWithoutCommentsOpensAndCanExportComposition`；真机实际相册视频手工导入未执行 → **NOT TESTED** |
| 完整合成项目 / 带原声导出 | **PASS（自动化回归）** | `PureDanmuWithVideoTest`、`Mp4PresentationDurationDeviceTest` 真机通过；完整 UI 合成导出本轮沿用 UE-03 证据，未重跑 → **NOT TESTED（本轮手工）** |
| AI 历史项目及已有高光结果 | **PASS（夹具绑定）** | 高光/章节定位、连续点击、退出恢复、跨项目隔离、素材不可用禁用；真实在线 AI 历史任务手工走查 → **NOT TESTED / 不适用**（不触发付费服务） |
| 播放、暂停、拖动、跳转 | **PASS** | 真机 `UnifiedPlaybackTimelineTest`、`ExportRangeControlsTest`、`PlaybackLifecycleTest` |
| 快速切换面板及项目 | **PASS（自动化）** | `UnifiedWorkspaceTest`、`UnifiedPlaybackTimelineTest`（跨项目清理）、`EditorViewModelTest` |
| 前后台切换及重新进入编辑器 | **PASS（自动化）** | `PlaybackLifecycleTest` 真机通过；真机 Activity 重建手工走查沿用 UE-03 → **NOT TESTED（本轮手工）** |
| 草稿保存与恢复 | **PASS（单元）** | `EditorViewModelTest` 位置保存归属/恢复、`EditorPlaybackTest.savedPositionUsesAnchorWhileTemporaryPreviewIsActive`；真机杀进程恢复手工走查 → **NOT TESTED** |
| 现有导出流程回归 | **部分通过** | 真机 `PureDanmuWithVideoTest` + `Mp4PresentationDurationDeviceTest` 7/7；`Ux05` 真机基线同样失败（已有设备问题）；模拟器 `Ux05` 2/2；完整 UI 导出未重跑 |
| 小屏/大字体/横屏/TalkBack | **PASS（自动化）** | 真机 `UnifiedWorkspaceTest.fiveEntriesStayReachableAtSmallScreenLargeFontAndWideLayout`（360dp + 2.0 字体 + 844dp 宽布局）通过；真机本轮未重新截图/语音走查 → **NOT TESTED（手工/语音）** |
| 真机横竖视频 9:16 画布实拍截图 | **NOT TESTED（本轮）** | 几何与手势由真机回归 22 项 + JVM 矩阵验证；未重拍真机 9:16 画面截图（沿用 UE-03 证据） |

### 验收截图（真机 PGFM10，夹具状态）

- `evidence/screenshots-device/01-ai-panel-locators.png`：AI 面板高光与章节定位区
- `evidence/screenshots-device/02-ai-highlight-preview-banner.png`：点击高光进入预览，横幅显示“正在预览：回应观众 / 退出预览”，时间轴显示 00:00–30:16
- `evidence/screenshots-device/03-clip-preview-banner.png`：手动片段定位预览与退出预览
- `evidence/screenshots-device/04-fullscreen-timeline.png`：全屏预览共用时间轴与播控
- `evidence/screenshots-device/05-timeline-zoomed.png`：双指缩放后的时间轴窗口（刻度 02:36–06:53）
- `evidence/screenshots-device/06-video-tail-30m10s.png`：原片 30:16、播放头定位 30:10 尾部
- `evidence/screenshots-device/07-launch-home-smoke.png`：主应用冷启动首页冒烟

> 截图使用测试夹具状态（脱敏演示留言/视频元数据/AI 离线样例），不代表真实服务或真实直播内容。模拟器截图另存于 `evidence/screenshots/`。

## 5. 已知限制、遗留风险与后续依赖

- 已知限制：
  - 本轮未修复 PGFM10 Android 16 上既有 `Ux05OffsetClipExportTest` 取帧差异（基线一致），不属于 UE-04 范围。
  - `ExoVideoPlayer` 为宿主级单例，`MainActivity.onDestroy` 释放；同进程跨页面保留实例以支持全屏交接。
  - 播放器进入 Failed 后需用户重新选择/重新关联素材恢复，不自动重试。
- 未验证事项（NOT TESTED）：
  1. 真实在线 AI 服务登录/上传/ASR/LLM/付费调用（按规则不触发）。
  2. 真机系统文件选择器/真实直播回放入口完整手工导入链路。
  3. 真机扬声器听感双音频录音验证（已通过播放器状态/单例/输出面所有权/生命周期测试，无录音证据）。
  4. 真机物理旋转、TalkBack 语音、软键盘专项手工走查。
  5. 真机完整 UI 合成导出与相册发布流程重跑（已有 UE-03 证据 + 本轮导出引擎/时长回归）。
  6. 真机 9:16 画面实时截图复验（本轮几何回归通过）。
- 后续依赖：
  - **UE-05 (#103)** 可直接复用 `resolveAiLocate` / `PreviewBanner` / 锚点恢复，在 AI 面板内接入授权、进度、结果；不得在面板打开时自动上传或计费。
  - **UE-06 (#104)** 可复用 `ProjectLocator.clipRange` / `EditorPlayback.previewLocate` / `savedPositionUs` 实现片段增删改排与预览。
  - **UE-07 (#105) / #108** 需在导出预检/发布与真机回归中保留本轮时长策略与预览一致性测试。

## 6. 验收结论

- Issue #102 四项验收条件在实现、自动化测试与真机（OPPO PGFM10 / Android 16）仪器化验证范围内全部满足；真机 131 项仪器化用例通过（29 核心 + 11 Exo + 5 证据 + 79 回归 + 7 导出常规），模拟器交叉验证 126 项通过（含 `Ux05` 2 项）。
- 无 P0 问题；独立审查发现 P1/P2 已修复并回归；剩余事项为明确标记的 NOT TESTED 与基线一致的设备取帧差异。
- 结论：**满足 #102 交付标准，建议合并后启动 UE-05（#103）与 UE-06（#104）。**
