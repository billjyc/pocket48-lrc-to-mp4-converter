# 幕刻视频编辑工作台 Implementation Plan

> 2026-12-24 执行记录见 [验收记录](../../design/editor-workspace/ACCEPTANCE.md)。已勾选的条目表示相应实现或检查已落实。未逐项验证的组合、未以旧版实跑的预期失败保持未勾选。测试名称以实际工程为准。

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 让用户在稳定的预览区内完成视觉模板复用、弹幕和布局编辑、剪辑，并保留历史数据。

**Architecture:** 沿用单模块、单向状态流和现有播放器。用一个纯函数合并视觉字段，试用状态只供预览读取，确认才经现有项目写入路径保存。工作台按窗口和字号分配固定工具区，展示中的内容不参与分配。

**Tech Stack:** Kotlin、Jetpack Compose、Material 3、Flow、Hilt、DataStore、JVM 与 Compose 仪器测试。

**Spec:** [已批准 PRD v1.0](../specs/2026-12-24-editor-workspace-design.md) · 2026-12-24 技术评审已完成，按 [架构决策](../../design/editor-workspace/ARCHITECTURE.md) 实施。交互样稿只验证设计选择。

## Global Constraints

- 先阅读仓库 AGENTS.md 和 PRD。手机固定竖屏。视频、AI、模板、样式、画面、剪辑六入口同时可见。预览容器同窗口位置与高度变化 0px，工具区不纵向滚动，触控目标至少 48dp。
- 320×568dp 在 1.0、1.3 倍系统字号下为基线，另测 360×640dp、大屏、2.0 倍和分屏。空间受限时拆页，不能隐藏时间轴或裁切操作。
- 仅在隔离设备和夹具执行安装、升级与 AI 回归。禁止真实 AI 消费、改生产库、清原机、自动提交或推送。每项通过后仅检查该项路径的 diff，保留独立提交边界。
- 文件以 app/src/{main,test,androidTest}/java/com/pockt48/lrc_to_cc_video 为根。下文 E = ui/editor，M = domain/model，S = data/settings，C = ui/components，+ 标记新文件，省略 .kt。可见文案进入 app/src/main/res/values 对应 strings 文件。
- 每项先加测试，再用该项命令单跑指定用例，确认预期断言失败或缺少新符号。实现后跑同一命令的整类及所列既有测试，要求全部通过。测试中 U 指 JVM，D 指隔离模拟器上的 Android 测试。下面两个函数在仓库根目录的 Bash 中定义。

```bash
unit_class() { ./gradlew :app:testDebugUnitTest --tests "com.pockt48.lrc_to_cc_video.$1"; }
device_class() {
  [[ "$UE101_EMULATOR" =~ ^emulator-[0-9]+$ ]] || return 2
  adb -s "$UE101_EMULATOR" shell am instrument -w -r -e class "com.pockt48.lrc_to_cc_video.$1" \
    com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
}
```

设备前置：仅在独立测试模拟器上，使用 ./gradlew -PaiDebugProduction=false :app:assembleDebug :app:assembleDebugAndroidTest 构建；检查 AI_USE_FAKE=true 且 AI_PRODUCTION_ENABLED=false，显式指定 adb -s 目标。结果必须有实际测试数和 OK，不能只读进程退出码。默认配置的门禁 JVM 测试与 Fake 设备包分别验证。

## Review Focus

1. A 迟于 B 返回、预览期间换项目或退出。旧结果和背景副本不得污染新项目（任务 3）。
2. 旧库新增纯色模板时整库序列化，未覆盖的旧条目和资源必须保持可读（任务 2）。
3. 854×480 被按旧枚举映射成 540p。切比例与模板共用短边映射，设备不支持必须可取消（任务 1）。
4. 系统旋转或播放器换 Surface 时丢失试用状态、重复音轨或误写布局（任务 7）。
5. 大字、软键盘和异常提示同时出现时，最后一行按钮与预览区仍须可用（任务 4、10）。

---

### 1. 视觉白名单与比例映射 · TPL-02、CANVAS-01

**Files:** +M/VisualTemplate、M/VideoStyle、E/OutputSpecPresentation、E/OutputSpecOverlay、E/EditorWorkspaceScreen。U +M/VisualTemplateTest、E/OutputSpecPresentationTest。

**Interfaces:** 输入 VideoStyle 和设备支持集合。M 中新增 visualOf(style: VideoStyle): VisualTemplate、applyVisual(base: VideoStyle, visual: VisualTemplate, size: VideoFrameSize): VideoStyle。E 中新增 preferredSize(input: VideoFrameSize, aspect: VideoAspect): VideoFrameSize。候选尺寸与设备支持检查分开。

- [x] 写 preservesProjectFields，断言 applyVisual 的 offsetMs、durationMs、videoKeepAudio 等于 base。写 tier480，断言 854×480 转竖屏、4:3、1:1 分别为 480×854、640×480、480×480，同一比例保留尺寸。
- [x] 跑 unit_class domain.model.VisualTemplateTest 和 unit_class ui.editor.OutputSpecPresentationTest，确认红灯。
- [x] VisualTemplate 只含 PRD §5 白名单，比例保留自定义宽高比，旧字体照读。统一输出栏和比例页按短边 480/720/1080 映射，保留其他历史档；不支持时返回可选尺寸给确认层，取消不更新项目。
- [x] 重跑两类，补测自定义尺寸、1080p 转 3:4 和不支持时取消。核对调用方不再强转 VideoSize。

### 2. 新旧模板混存 · TPL-01、03

**Files:** M/CustomVideoTemplate、domain/repository/CustomTemplates、S/CustomTemplateStore、E/{CustomTemplateViewModel,CustomTemplateEditorScreen,MyTemplatesScreen,ImportScreen}。U S/CustomTemplateStoreCompatTest，D S/CustomTemplateStoreTest、E/MyTemplatesScreenTest。

**Interfaces:** 沿用 save(id: String?, name: String, style: VideoStyle): CustomVideoTemplate，内部调用 visualOf。background 改为 CustomBackground?，保留 open(id: String, use: Boolean): VideoStyle 的读兼容。新版本持久化视觉配置，不写项目时间及音频。

- [x] 写 mixedRecordsSurviveRestart，保存旧图条目原始 JSON，新增纯色、复制、重启、覆盖另一项，断言旧条目内容与图片不变。写 failedOverwriteKeepsOldImage，模拟写失败后原图仍可读。
- [ ] 跑 unit_class data.settings.CustomTemplateStoreCompatTest 与 device_class data.settings.CustomTemplateStoreTest，确认无图保存失败。
- [x] 兼容旧库和按条目标记的新版记录；对未改条目保留原载荷。创建、列表、复制、重命名、删除、资源回收及缩略图分支允许无图片。元数据更新不升级视觉内容，成功写入后才清理不再使用的旧图。
- [x] 重跑三类，覆盖缺图与纯色区别、同名、1–80 字符校验及读写失败。

### 3. 临时预览与显式保存 · TPL-01 至 03

**Files:** E/{EditorScreen,EditorUiState,EditorViewModel,CustomTemplateViewModel,ImportScreen}、+E/TemplatePanel。U E/{EditorViewModelTest,CustomTemplateViewModelTest}，D +E/TemplatePanelTest、E/ImportScreenHomeTemplatesTest。

**Interfaces:** 新增 TemplateTrial(projectId: String, token: Long, templateId: String, candidate: VideoStyle)，EditorUiState.previewStyle: VideoStyle（正常与全屏共享），事件 PreviewTemplate(id: String)、CancelTrial、ConfirmTrial。消费任务 1、2。项目正式 style 始终为草稿和导出来源。

- [x] 写 latestTrialWins、homePresetSkipsRestoredDraft、cancelLeavesNoWrite。用延迟 Fake 先发 A 再发 B，倒序返回后断言 previewStyle 等于 B、草稿写入 0 次，确认后仅一次，取消后恢复基准。
- [ ] 跑 unit_class ui.editor.EditorViewModelTest 和 unit_class ui.editor.CustomTemplateViewModelTest，验证旧直接应用路径会失败。
- [x] 按项目和 token 丢弃迟到结果。试用显式校验图片副本与缺图，管理态可修复缺图，取消仅回收试用副本，确认在 styleSaveMutex 下 flush 和 commit，S/ProjectDraftStore.persist 返回实际存储图片身份，成功才 markUsed。首页预选只在下一次成功新建后触发试用，恢复旧草稿不消费。
- [x] 实现横向卡片、空库保存、命名、目标选择及覆盖二次确认。试用期间禁导出与覆盖，跨比例显示实际变更，退出或切页取消。所有入口合并视觉字段；调整旧完整应用测试，保留其时间和范围保护断言。
- [ ] 重跑 U 和 device_class ui.editor.TemplatePanelTest、device_class ui.editor.ImportScreenHomeTemplatesTest。验证进程恢复、切换项目、取消后导出和旧图清理。

### 4. 固定工作台与路由 · UI-01、02

**Files:** M/ProjectWorkspace、E/{EditorViewModel,EditorWorkspaceScreen,EditorWorkspacePanels,EditorUiState,EditorScreen,WorkspaceGlyph,ImeFocusSupport}、+E/WorkspaceLayout。D E/{EditorWorkspaceScreenTest,EditorImeLayoutTest}，U M/ProjectWorkspaceContractsTest。

**Interfaces:** workspaceLayout(widthDp: Int, heightDp: Int, fontScale: Float): WorkspaceLayout，返回分栏模式、工具高度、分页等级。Panel 顺序为 Video、Ai、Template、Style、Canvas、Clips。旧 Ratio 入口解析为 Canvas 下 Ratio。新项目默认 Style，旧项目恢复上次有效页。

- [ ] 写 stableMonitorAcrossPanels，记录 preview 容器 boundsInRoot，逐项切换断言 assertEquals(before, after)，再逐帧检查过渡；底部六入口均显示且不使用 performScrollTo。
- [ ] 跑 device_class ui.editor.EditorWorkspaceScreenTest，验证旧比例模式和滚动行为不符合断言。
- [x] 只由窗口和字体决定预算。移除高度档位、外层纵向滚动及比例专属高度；按页保留播放、时间轴和焦点。小屏拆页，输入对话框独立承接 IME，切工具仍刷新待写草稿。接入模板和画面比例子页，迁移枚举分支及测试路由。
- [ ] 重跑三类，验证大字、窄屏、键盘开合、任务中心回跳、旧面板恢复；子面板内容完整性在任务 10 集中复测。

### 5. 弹幕样式与默认值 · STYLE-01

**Files:** M/{AppPreferences,VideoStyle}、S/{AppPreferencesStore,StyleStore}、C/DanmuStyleEditor、E/{EditorWorkspacePanels,EditorToolPanels,EditorScreen}。U +M/WorkspaceDefaultsTest，D C/DanmuStyleEditorTest。

**Interfaces:** ProjectDefaults().newStyle()，StyleTab 六项为 Presets、Size、Color、Format、Layout、Scroll。沿用 TextStyleChanged 和 StyleChanged。

- [x] 写 freshVsSavedDefaults，断言新值为 4/34/26/250，已存 6/68 保留。写 sizeOnlyHasSlider，断言字号页无字体、快捷档和输入框。
- [ ] 跑 unit_class domain.model.WorkspaceDefaultsTest 与 device_class ui.components.DanmuStyleEditorTest，确认原默认及控件不符。
- [x] 更新出厂值与缺省读取，不覆盖项目或旧模板。限定工作台样式页只提供六项工具；字号 18–40、行数 3–8、行高 34–100，仅滑块。昵称与正文颜色、格式独立。项目重置移至项目菜单。
- [ ] 重跑两类，核对最大字号与最小行高警告、既有字体及默认样式写入范围。

### 6. 画面编辑 · CANVAS-01

**Files:** +M/CommentRegionMapping、M/VideoStyle、S/ProjectDraftStore、data/export/ProjectExportQueueCodec、E/{EditorViewModel,EditorToolPanels,EditorWorkspacePanels,VideoRegionEditor,StudioMonitor,EditorScreen,VideoPreviewMatrix}。U +M/CommentRegionMappingTest，D E/{VideoRegionGestureTest,Ux02PreviewParityTest}。

**Interfaces:** mapCommentRegion(style: VideoStyle, next: BackgroundImage?): RegionProposal，结果含 region: NormalizedRect、needsConfirmation: Boolean。使用任务 1 的 preferredSize。二级页为背景、比例、视频布局、弹幕布局。

- [ ] 写 portraitSwitchKeepsBounds，换图前后画布归一化边界误差不超过 1 输出像素，容不下须确认，取消仍为旧图。写 singleOverlayOnly，验两种选框互斥。
- [ ] 跑 unit_class domain.model.CommentRegionMappingTest 及 device_class ui.editor.VideoRegionGestureTest，确认旧入口仍跳页。
- [x] 系统选图独立于模板编辑。旧框投影至画布后对新图 fit 逆变换；换图不改变视觉字号，旧项目沿用原渲染基准。保留视频允许部分越界、弹幕严格在有效区域内的区别。实现平移、四角缩放、快捷布局、重置和吸附；只在手势结束提交。
- [ ] 重跑三类，覆盖同图取消、无视频、跨比例确认、切页隐藏和预览导出一致性。

### 7. 全屏播放 · FULL-01

**Files:** E/{EditorScreen,FullscreenEditorPreview,EditorPlayback,VideoPlayer,RunVideoPlayback,WorkspaceTimeline}、MainActivity。D E/{FullscreenPreviewZoomTest,PlaybackLifecycleTest}、+E/FullscreenOrientationTest。

**Interfaces:** previewOrientation(size: VideoFrameSize): Int 使用 previewStyle.size；进入及离开时恢复方向所有权，播放器沿用同一实例。

- [ ] 写 portraitAssetLandscapeOutput 和 returnsToPendingTrial，验证输出定向而非素材定向，返回恢复原候选、播放位置、暂停状态和二级页。
- [ ] 跑 device_class ui.editor.FullscreenOrientationTest，确认旧全屏不定向。
- [x] 仅手机编辑锁竖屏，全屏宽大于高横屏，其他竖屏。处理 Activity 重建、Surface 交接和方向受限。移除全屏布局手势，保留播放、进度、退出与单击显示控制，播放 3 秒后隐藏。
- [ ] 重跑三类，反复进出，检查音轨、选框、留边和正常退出与系统返回。

### 8. 视频及 AI 状态 · VIDEO-01、AI-01

**Files:** E/{VideoAssetPanel,EditorViewModel,AiPanel,AiPanelState,AiPanelWorkflow,EditorScreen,EditorWorkspaceScreen}、ui/ai/{AiWorkspaceUiState,AiWorkspaceViewModel,AiWorkspaceScreen,AiResultsScreen}。U E/{AiPanelStateTest,EditorAiNavigationTest}，D E/VideoAssetPanelTest、S/ProjectDraftStoreRecoveryTest。

**Interfaces:** 复用 ReplayDownloadState、AiPanelStage 和现有任务事件。新增 VideoPane 状态和 videoPane(state: EditorUiState): VideoPane，仅投影当前素材、下载与可恢复异常，不触发后台工作。

- [ ] 写 retryAfterResolveError、legacyDraftCanRelink、completedWithoutLocalVideo、zeroHighlights。断言均有对应入口，Fake 分析创建计数为 0。
- [ ] 跑 unit_class ui.editor.AiPanelStateTest 与 device_class ui.editor.VideoAssetPanelTest，验证失败路径。
- [x] 视频按单面板承载下载、续传、导入、素材摘要、原声与异常修复。清理仅服务旧本地 LRC 新建的代码，保留合法本地视频和旧草稿读取。AI 结果卡片直达对应工作区，复用账号校验、计费确认和已有云端恢复。
- [ ] 重跑全部四类，核对切号、下载中切页、解析失败、禁用与无音轨状态。测试不连接真实 AI。

### 9. 剪辑分层 · CLIP-01

**Files:** E/{ClipsEditorSection,EditorWorkspacePanels,EditorToolPanels,ExportRangeControls,EditorScreen,WorkspaceTimeline}、+E/ClipManagerScreen。D E/{ClipsPanelWorkflowTest,ExportRangeControlsTest}，U E/ClipAiImportTest。

**Interfaces:** ClipTab 为 Clips、Range、Sync。ClipManagerScreen(state: EditorUiState, onEvent: (EditorUiEvent) -> Unit, onBack: () -> Unit) 复用 ProjectClip.id 和现有编辑事件。

- [ ] 写 mixedClipsAfterReorder，断言选中的手动和 AI 片段排序后原始来源、总时长、撤销及重开结果相同。
- [ ] 跑 device_class ui.editor.ClipsPanelWorkflowTest，确认旧面板需向下滚动。
- [x] 横向定位、预览及单项编辑，批量选择与排序进入独立页面。范围复用主时间轴，精调、上下文与自动或自定义时长按同高子页拆分。同步保留偏移、重置和重播。
- [ ] 重跑三类，覆盖空列表、长标题、20 条片段、毫秒端点、超界及实际导出顺序。

### 10. 隔离升级与交付 · REG-01

**Files:** D +E/EditorReleaseAcceptanceTest，回归 E/{EditorImeLayoutTest,Ux02PreviewParityTest}。验收记录写入 docs/design/editor-workspace/ACCEPTANCE.md。

- [x] 通过独立包的 seed、verify、reopen 三阶段实跑旧版写入、同签升级与新进程回读。项目、模板、片段、素材、回放、AI 快照与审核、历史导出均已核对，见[专项记录](../../design/editor-workspace/UPGRADE-ACCEPTANCE.md)。
- [x] 模拟器执行带音轨旋转、前后台、合并与分别导出，并用旧版对照时间戳。非整帧尾音问题两版均复现。
- [ ] 在隔离设备复现旧界面失败，补齐实体机输入法错误态与音画验收。
- [ ] 串联全部入口，复查各面板共同预算、旋转、键盘及错误反馈；逐项关闭发现的问题并为每个修复增加回归。
- [x] 运行 ./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug，要求 BUILD SUCCESSFUL。
- [ ] 按前置条件逐类跑本次变更涉及的仪器用例，单列需要独立 HTTP 后端、账号和证书的 Release05BackendE2eDeviceTest，另在隔离测试机核对升级前后记录、导出样片、音轨和帧位置。升级验证用独立数据副本，避免测试安装流程清除种子。
- [ ] 按 PRD 第 7 节记录每项设备、系统、窗口、字体、截图和实际结果，区分未测、阻塞、通过。单独记录 CI，不能用本地测试替代。

## UE-101 评审补充与交接顺序

原计划任务号为追踪编号。各条实现按以下接口分工，不允许两个开发者同时覆写共享宿主文件。

|交接|修订后的可验证交付|新增断言|
|---|---|---|
|01 → 02、03、06|M/VisualTemplate 使用约分比例独立于分辨率。比例提案区分同尺寸、可切换、需显式选择与不可用，支持查询带实际帧率。|横竖 480p 往返、旧 8:3、1080p 转 4:3、同尺寸异类型、未支持不静默回退|
|02 → 03|保留原记录、缺图可修复、仅新写条目用新版。图片所有权按库图、候选副本、项目副本区分。|CustomTemplateStoreCompatTest 保留旧时间字段解码断言，CustomTemplateStoreTest 对新版验证不写非视觉字段|
|03 → 04、07|宿主统一候选，项目切换、回退及导出路径同步防护。确认拿到持久化结果再释放资源。|预选不影响旧草稿；失效回调、缺图、存储故障、确认重复点击均安全|
|04 → 05、06、08、09|固定工具区提供三行及子页。共享宿主负责路由，先移除纵向滚动依赖再按屏核对内容。|UnifiedWorkspaceTest、Ue100eUiEvidenceTest 与 EditorViewModelTest 一起改旧枚举分支，验证旧 Ratio 名称恢复|
|05、06 → 07|稳定文字缩放基准，模板、草稿与队列同时覆盖。选框放在两条渲染分支之外。|无视频弹幕框、9:16 纯色换图往返、真实弹幕边界及剪辑帧核对|
|07 → 10|全屏只读，方向由宿主独占。|EditorVideoRegionWalkthroughTest 更新为全屏无写入；PlaybackReviewRegressionTest 核对单次加载及后台暂停|
|08 → 09|查询和归属分离，结果工作区提供加入入口；加入成功按目标片段打开剪辑。|A 有结果 → B 查询失败、切号迟到、无视频只读、同版本刷新不抢焦点、失败不跳页|
|09 → 10|片段定位、预览和项目持久化按稳定 ID 关联。|有声/无声片段混排、删除预览中片段、非整帧区间；核对 ProjectDraftStoreRecoveryTest 与 Ue07ProjectExportDeviceTest|
|10 → 验收|验证旧版种子、同包同签升级、独立读取摘要。|浏览器与 Android 结果分别记录；默认 Debug 安装禁止进入该流程|
