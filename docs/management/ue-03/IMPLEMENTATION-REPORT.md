# UE-03 / Issue #101 实施报告：统一编辑工作台与五个功能面板

- 需求：GitHub Issue #101「[UE-03][P1] 统一编辑工作台，保留画布并切换五个功能面板」，Epic #100。
- 分支：`codex/ue-03-unified-workspace`（独立 worktree，未覆盖主工作区 `codex/ai-closeout`）。
- 基线：`f5e303c`（`origin/main`，Merge PR #123）；实现提交：`b8d189b`。
- 交付内容：生产代码、JVM 单元测试、Compose/仪器化测试、Lint、真机走查、截图与设计稿并排对照、证据与验收报告。

## 1. 实现摘要

1. **单一工作台结构**：基于现有 `EditorWorkspaceScreen` 重构为自上而下的「状态栏 / 56dp 顶栏 / 常驻画布 / 48dp 播控 / 70dp 时间轴 / 可折叠参数面板 / 固定五入口底部导航 / 系统导航栏」。顶栏提供返回、项目名、输出规格入口与品牌导出按钮；输出规格弹层与导出流程保持原有 #83/#97 行为。
2. **五个功能面板**：底部固定「样式 / 视频 / 画面 / 剪辑 / AI」五个入口，面板状态收口到 `EditorUiState.panel` 与 `EditorUiEvent.PickPanel`。
   - 样式：保留预设 / 字体 / 颜色并从既有控件拆分出「滚动」二级页（可见条数、行距、滚动速度）；「保存为模板 / 应用默认样式 / 设为默认样式 / 恢复导入时的项目设置」移入面板底部「项目与模板」区域。
   - 视频：复用既有素材卡片、下载回放、本地选择、取消、重试、失效重新关联（`RelinkSheet`）与移除流程；空态按设计稿 13 调整；移除原片后可继续纯弹幕导出；无留言本地视频可编辑导出。
   - 画面：整合分辨率/比例、背景（纯色/图片/自定义图）、视频适配（Fit/Crop）、恢复默认、全屏调整与弹幕展示区域入口；重复的 Fit/Crop 入口从视频面板与选中条移除。
   - 剪辑：升级原「时间」入口，顶部展示真实片段只读列表（`state.clips`）与空态「还没有片段 → 查看 AI 高光」，下方保留「导出区间 / 时间同步」全部既有能力（偏移、时长、起止点、保留上下文、区间预览、恢复全片）；不伪造片段新增、排序或已完成操作。
   - AI：底部第五项；覆盖服务关闭（设计稿 17）、未登录、登录失效、已有结果、已有任务、服务异常、服务不可用、有可用视频、仅有回放链接、缺少原视频等状态；打开面板不自动登录、上传、创建任务、付费或重新下载素材。完整内嵌流程留给 #103。
3. **播放与状态保持**：单一 `videoPlayer` 实例与 `EditorPlayback` 在面板切换、全屏与横竖布局中复用；面板切换不重建播放器、不重置播放位置、不丢失选区、样式与项目状态。面板切换、全屏、Activity 重建后恢复未提交的时间输入与焦点。
4. **AI 路由收口**：移除 `EditorScreen` 中监听 `aiState.screen` / `aiState.projectId` 的自动跳页/自动切项目逻辑；新增 `EditorAiReturnRule`，仅在用户显式打开 AI 页面并退出到根时回到工作台。首页 AI 任务卡片通过 #107 `OpenTarget(projectId, Panel.Ai, jobId)` 恢复对应项目并切到 AI 面板；后台 A 项目结果不会切走正在编辑的 B 项目。
5. **样式写入防抖**：用按项目合并的待写队列 + 每项目 250ms 防抖 + `Mutex` 串行写入替代旧的全局 conflated Channel；在切换面板、切换项目、提交导入等交互点立即刷新，避免拖动滑块高频写盘及跨项目吞写。
6. **视觉与可访问性**：使用 `WorkspaceTokens`/品牌色，适配深色/浅色主题、360dp 小屏、1.3 字体缩放、横屏宽布局；底部导航采用胶囊选中态 + 文字加粗双编码；时间轴提供语义描述与 ±1 秒/逐帧无障碍动作；主要触控区域 ≥ 48dp。

## 2. 关键技术决策

### 2.1 面板状态与临时输入

- 面板真实来源为 `EditorUiState.panel`，`PickPanel` 是唯一入口；`pendingPanel` 仅用于 `OpenTarget` 跨项目路由，在 `activateDraft` / 提交导入时消费后清空。
- `SavedStateHandle` 按 projectId 保存：
  - `editor_panel_<projectId>`：当前面板名；
  - `editor_offset_input_<projectId>` / `editor_duration_input_<projectId>`：未提交的偏移/时长输入原文。
- `restoreTransientInputs` 在草稿恢复、激活草稿、新项目导入与 `OpenTarget` 打开项目时按项目恢复输入与校验状态；删除项目时清理对应 key。项目 A 的临时输入不会污染项目 B，返回 A 仍保留。
- 面板内容通过 `SaveableStateProvider(panel.name)` 与 `rememberSaveable` 保留各自二级页签与滚动位置；面板拖拽高度支持折叠/常规/展开三档。

### 2.2 样式写入队列

- `EditorViewModel` 维护 `pendingStyleEdits: LinkedHashMap<projectId, StyleEdit>`、`styleSaveJobs: HashMap<projectId, Job>` 与 `styleSaveMutex`。
- `queueStyle` 更新该项目最新待写值并重启 250ms 防抖任务；`flushStyleEdit` 取出并串行 `save(edit)`；`flushPendingStyleEdits` 在 `PickPanel`、`activateDraft`、导入提交前调用，保证每个项目保留最后一次编辑。
- `deleteCurrentProject` 取消对应任务并清理 `SavedStateHandle` 中的面板与输入 key。

### 2.3 AI 导航规则

- 删除 `returnToEditor` 与两个自动导航 `LaunchedEffect`。
- `EditorAiReturnRule.shouldReturnToWorkspace(pageIsAi, openedExplicitly, aiScreenPresent)`：只有显式打开 AI 页面且 AI 根屏关闭（`screen == null`）时返回工作台（有文档回工作台，无文档回首页）。
- 显式入口：
  - 首页 AI 任务/登录/重新登录 → `AiHomeTasksSection.onOpenAiWorkspace` → `EditorScreen.openAiFromHome`（带 `OpenTarget(panel = Ai)`）；
  - 工作台 AI 面板 → `onOpenAiWorkspace` / `onOpenAiLogin`；
  - 工作台触发分析（启动分析 / 提交回放链接）后进入 AI 页面。
- 从首页打开 AI 任务时通过 `AiEvent.ResumeTask` + `OpenTarget(projectId, Panel.Ai, jobId, requestId = "ai-history:...")` 恢复对应项目，不新建副本。

### 2.4 复用与边界

- 复用 #107 契约：`Panel`、`OpenTarget`、`ProjectClip`、`EditList`、`ProjectDraftStore`（v2）、`AiProjectBindingStore`、`RelinkSheet`。
- 预览继续复用 `VideoRegionEditorOverlay`、`VideoSurfaceLayer`、`RunVideoPlayback` 与 `createPreview`；选中视频区域条 `VideoSelectionBar` 只保留「恢复全画面 / 取消选中」，Fit/Crop 统一在画面面板。
- 时间轴 `WorkspaceTimeline` 使用真实 `state.timelineDensity`（无数据不绘制虚构波形）、等分刻度、选区遮罩/绿色描边、白色播放头；点击/拖动只更新共享 `EditorPlayback`，不写回整个 `EditorUiState`。播放头读取 `playback.timeUs()`（初始 0），修复了未初始化位置被误绘到时间轴末端的问题。
- 响应式：`BoxWithConstraints` 判断 `maxWidth >= 600.dp` 为宽布局（左预览/播控/时间轴，右面板 320–400dp）；窄屏为单列；`maxWidth <= 360dp` 或 `fontScale >= 1.3` 时压缩预览高度上限；底部导航与顶栏输出规格局部将字体缩放限制在 1.3 以内避免溢出。
- 字符串本地化：新增文案集中在 `res/values/editor_workspace_strings.xml`；`AiPanel` 的高光统计、上传准备中、任务关联文案也迁入资源。

## 3. 修改文件清单

### 生产代码（`app/src/main/java/com/pockt48/lrc_to_cc_video/`）

| 文件 | 职责与改动 |
| --- | --- |
| `ui/editor/EditorUiState.kt` | 新增 `panel: Panel = Panel.Style`；新增 `EditorUiEvent.PickPanel(panel)`。 |
| `ui/editor/EditorViewModel.kt` | 面板选择与 `SavedStateHandle` 持久化；按项目保存/恢复未提交时间输入；样式写入防抖队列与刷新；`OpenTarget` 面板消费；删除项目清理。 |
| `ui/editor/EditorWorkspaceScreen.kt` | 统一工作台重构：56dp 顶栏、常驻预览、48dp 播控、时间轴、可折叠面板、五入口底栏；宽/窄布局；全屏与输出规格弹层；`aiState` 与 AI 回调透传。 |
| `ui/editor/WorkspaceTimeline.kt`（新增） | 70dp 项目时间轴：真实密度、刻度、选区、播放头、点击/拖动 seek、无障碍动作与语义。 |
| `ui/editor/EditorWorkspacePanels.kt`（新增） | 样式/画面/剪辑面板内容；二级页签；片段只读列表与空态；项目与模板区域。 |
| `ui/editor/AiPanel.kt`（新增） | AI 面板基础状态展示与显式回调；不自动触发网络或付费。 |
| `ui/editor/EditorAiReturnRule.kt`（新增） | 显式打开 AI 后退出返回工作台的判定规则。 |
| `ui/editor/EditorScreen.kt` | 移除 AI 自动跳转/切项目 effect；新增显式 AI 入口、首页历史任务 `OpenTarget(Panel.Ai)` 路由与分析后进入 AI 页面。 |
| `ui/editor/EditorToolPanels.kt` | 时间同步字段焦点/输入恢复；`CanvasRatioControls` 传入 `showSizeChoices = false` 去除画面面板重复分辨率选项。 |
| `ui/editor/CommentTextControls.kt` | `TimingField` 新增 `modifier`、`focusRequester`、`onFocusChanged` 可选参数。 |
| `ui/editor/VideoAssetPanel.kt` | 视频面板空态与既有素材卡片适配；移除重复 Fit/Crop 入口，仅保留原声开关。 |
| `ui/editor/WorkspaceGlyph.kt` | 新增 `Clip`、`Ai`、`Sound`、`Download` 图标路径。 |
| `ui/editor/ImportScreen.kt` | 新增可选 `onOpenAi` 透传至 AI 首页任务区。 |
| `ui/ai/AiHomeSection.kt` | AI 任务/登录入口新增可选 `onOpenAiWorkspace` 回调。 |
| `ui/settings/DefaultStyleScreen.kt` | 适配 `StyleTab.Scroll`：默认样式页不显示滚动页签。 |
| `ui/components/VideoPictureInputs.kt` | `VideoDimensions` 新增 `showSizeChoices` 以支持画面面板去重。 |
| `res/values/editor_workspace_strings.xml` | 新增面板、时间轴、空态、画面、剪辑、AI 面板等中文字符串。 |

### 测试

| 文件 | 覆盖 |
| --- | --- |
| `app/src/test/java/.../ui/editor/EditorViewModelTest.kt` | 面板切换保持项目/文档/样式/选区/片段；Activity 重建恢复面板与输入；项目间临时输入隔离；样式写入防抖与切面板刷新；`OpenTarget` 面板断言。 |
| `app/src/test/java/.../ui/editor/EditorAiReturnRuleTest.kt` | 后台 AI 结果不切页/不切项目；显式打开 AI 的返回规则。 |
| `app/src/androidTest/java/.../ui/editor/UnifiedWorkspaceTest.kt` | 五面板切换不重置播放/项目；切面板仅单个播放器实例；未提交输入与焦点跨面板/全屏保持；AI 面板七类状态与回调；无留言本地视频合成导出；360dp 大字体/浅色与 844dp 宽布局可达性。 |
| `app/src/androidTest/java/.../ui/editor/EditorWorkspaceScreenTest.kt` | 工作台结构、顶栏/底栏、样式页签、面板切换、时间设置、项目与模板、AI 下载确认、语义标签迁移等 9 项。 |
| `app/src/androidTest/java/.../ui/editor/EditorVideoRegionWalkthroughTest.kt` | 区域选中条与画面面板 Fit/Crop 迁移后的交互回归。 |
| `app/src/androidTest/java/.../ui/editor/VideoAssetPanelTest.kt` | 视频空态与素材面板回归。 |
| `app/src/androidTest/java/.../ui/editor/VideoSelectionBarTest.kt` | 选中条不再重复 Fit/Crop。 |
| `app/src/androidTest/java/.../ui/editor/OutputSpecOverlayTest.kt`、`EditorCapabilityUiTest.kt` | `workspace.export` 语义标签迁移回归。 |

### 交付证据（`docs/management/ue-03/`）

- 本报告与 `ACCEPTANCE-REPORT.md`；
- `evidence/screenshots/`：01–14 真机截图；
- `evidence/comparison/`：8 组设计稿与真机并排对照；
- `evidence/test-results/`：单元/仪器化/Lint 汇总、仪器化 XML、真机导出 ffprobe 校验。

## 4. 构建与自动化测试结果

全部在 worktree 目录执行（macOS，2026-12-21）：

| 命令 | 结果 |
| --- | --- |
| `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug` | **BUILD SUCCESSFUL** |
| JVM 单元测试 | 848 个用例，0 失败，0 错误，0 跳过 |
| `./gradlew :app:lintDebug` | 0 errors，131 warnings，1 hint（均为既有工程警告，本次改动文件未新增 Lint 错误） |
| `./gradlew :app:assembleDebug` | 成功，产出 `app/build/outputs/apk/debug/app-debug.apk` |
| `./gradlew :app:assembleDebugAndroidTest` | 成功 |
| `./gradlew :app:assembleAiInt` | 成功，用于真机验证 AI 服务关闭状态（`AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED=false`） |

真机仪器化测试（NOH-AN00，Android 12，序列号 `PQY5T20B19007228`，逐类串行执行）：

- 18 个测试类、90 个用例，0 失败、0 错误、0 跳过。
- 覆盖：`UnifiedWorkspaceTest`(6)、`EditorWorkspaceScreenTest`(9)、`EditorVideoRegionWalkthroughTest`(6)、`VideoAssetPanelTest`(9)、`VideoSelectionBarTest`(1)、`OutputSpecOverlayTest`(13)、`EditorCapabilityUiTest`(2)、`Ux03B03EvidenceTest`(7)、`RelinkSheetTest`(2)、`VideoRegionEditorOverlayTest`(2)、`VideoRegionGestureTest`(9)、`VideoRegionWarningTest`(4)、`FullscreenPreviewZoomTest`(2)、`ExportRangeControlsTest`(2)、`ProjectFrameRateViewModelPersistenceTest`(8)、`ImportScreenTest`(3)、`ImportScreenAccessibilityTest`(3)、`ImportScreenHomeTemplatesTest`(2)。
- 明细见 `evidence/test-results/instrumentation-summary.txt` 与 `instrumentation/` 下 XML。

## 5. 真机验收与证据

### 5.1 截图清单（`evidence/screenshots/`）

1. `01-style-panel.png` 样式面板（预设页签、项目与模板）
2. `02-video-panel.png` 视频面板（当前素材、原声）
3. `03-canvas-panel.png` 画面面板（分辨率/比例/适配/全屏调整）
4. `04-clips-panel.png` 剪辑面板（片段列表、时间设置）
5. `05-ai-panel.png` AI 面板（未登录）
6. `06-fullscreen-preview.png` 全屏预览
7. `07-no-source.png` 无原片状态（纯弹幕预览与时间轴）
8. `08-light-style.png` 浅色主题样式面板
9. `09-light-ai.png` 浅色主题 AI 面板
10. `10-light-clips.png` 浅色主题剪辑面板
11. `11-small-large-font-style.png` / `11-small-large-font-clips.png` 360×740dp + 1.3 字体
12. `12-ai-service-disabled.png` AI 服务关闭状态（设计稿 17）
13. `13-export-with-audio-success.png` 真机带原声合成导出完成
14. `14-export-pure-danmu-success.png` 真机纯弹幕导出完成

> 说明：截图使用真机 + debug/aiInt 构建，演示项目「海边的傍晚」为通过应用私有目录注入的本地脱敏演示数据（3 条留言 + 15 秒测试视频 + 3 个片段），不含任何账号令牌或私人素材；导出前将项目区间调整为 0–8 秒（带原声）与全 24 秒（纯弹幕）以匹配测试素材。

### 5.2 设计稿并排对照（`evidence/comparison/`）

- `01-clips-design-vs-device.png`（设计 01 / 真机剪辑）
- `02-style-design-vs-device.png`（设计 02 / 真机样式）
- `03-video-design-vs-device.png`（设计 03 / 真机视频）
- `04-canvas-design-vs-device.png`（设计 04 / 真机画面）
- `05-ai-disabled-design-vs-device.png`（设计 17 / 真机 AI 服务关闭）
- `06-no-source-design-vs-device.png`（设计 13 / 真机无原片）
- `07-light-design-vs-device.png`（设计 19 / 真机浅色剪辑）
- `08-small-large-font-design-vs-device.png`（设计 20 / 真机小屏大字体）

对照差异说明：
- 设计稿中片段右侧的排序/「新建片段」与缩略图未在 #101 实现：需求明确禁止伪造片段操作与使用虚构数据，本阶段只展示真实 `state.clips` 只读列表，排序/新增/导出所选由后续阶段接入。
- 设计稿 02 只有「文字/颜色/滚动」三页；为保留既有的配色预设与模板能力，样式面板实际为「预设 / 字体 / 颜色 / 滚动」四页。
- 设计稿 13 含「下载回放」按钮；本地无回放链接的演示项目只显示「选择本地视频」，有回放链接时仍复用既有下载回放入口（由 `replayDownloadable` 控制）。
- 设计稿 04 的画布比例/适配布局以现有完整分辨率与比例控件为基础整合，背景与弹幕展示区域在下方可滚动到达。
- 真实视频素材为测试用合成日落动画，截图中无真实直播回放内容。

### 5.3 真机执行记录

- 五个面板连续切换并截图：通过。
- 播放中切换面板：通过（播放进度持续前进，未重置到 00:00；Compose 测试进一步断言 `playing == true` 且位置保持不变）。
- 全屏预览进入/返回：通过，返回后保持在原面板与播放位置。
- Activity 重建（开启「不保留活动」后回桌面再进入）：通过，仍停留在原面板（剪辑）。
- 浅色主题切换：通过（设置页切换后样式/AI/剪辑面板均正常）。
- 小屏大字体：通过（`wm size 1080x2220` + `density 480` → 360×740dp，`font_scale 1.3`，五入口仍全部可达）。
- AI 服务关闭状态：通过（aiInt 构建，AI 面板显示「AI 服务暂未开放 / 去剪辑」，点击「去剪辑」切到剪辑面板）。
- 带原声合成导出：通过。8 秒、1280×720@30fps、1.04MB；ffprobe 校验输出为 H.264 视频 + AAC 44.1kHz 单声道音频（`evidence/test-results/device-export-with-audio-ffprobe.txt`）。
- 无原片纯弹幕导出：通过。24.5 秒、1280×720@30fps、721KB；ffprobe 校验仅 H.264 视频轨、无音频轨（`evidence/test-results/device-export-pure-danmu-ffprobe.txt`）。全程未登录。
- 首次导出失败排查：注入的测试视频缺少音轨而元数据误标 `hasAudio=true`，导致带原声合成报 `Asset loader error`；更换为带 AAC 音轨的测试视频并同步元数据后导出成功，确认非 #101 代码回归。

## 6. 已知风险与未验证事项

### 已知风险 / 限制

- 面板与临时输入仅通过 `SavedStateHandle` 在 Activity/进程重建的 saved state 范围内恢复；冷启动新进程后回到默认样式面板（与 `rememberSaveable` 页面状态一致）。
- 样式防抖为 250ms，快速修改后若进程立即被杀，最后一次未刷新样式可能未落盘（与切换面板/切换项目/导入等提交点已刷新）。
- 面板拖拽高度三档目前为固定比例，非自由高度；宽屏面板宽度 320–400dp，极端字体缩放/折叠组合仍有滚动区域兜底。
- `AiPanel` 仅提供入口与基础状态，不内嵌完整任务/登录/结果流程（#103 范围）；`AiPanelCallbacks.onOpenSettings` 预留但当前未使用。
- 剪辑片段列表只读，无排序/新增/选择/导出所选（#104 范围）。
- 时间轴未实现缩放窗口、多片段轨与高音高亮定位（#102/#104 范围）。

### 未验证事项（NOT TESTED）

- 真机横屏旋转完整走查：未执行（仅通过 `UnifiedWorkspaceTest` 的 844dp 宽布局 Compose 测试验证）。标记 **NOT TESTED**。
- 真机 TalkBack 语音走查：未执行（仅通过语义标签、内容描述与自定义无障碍动作测试验证）。标记 **NOT TESTED**。
- 多项目 A/B 切换的真机手工走查：未在真机上执行（由 `EditorViewModelTest` 的项目隔离/重建恢复测试与 `EditorAiReturnRuleTest` 覆盖）。标记 **NOT TESTED**（单元/Compose 已覆盖）。
- 真机 `Ux02PreviewParityTest` 宿主截图流水线（需要宿主机信号目录）：未执行。标记 **NOT TESTED**。
- 真实在线 AI 服务、真实登录、ASR/LLM 付费调用：按需求未触发且不在本阶段范围，标记 **NOT TESTED / 不适用**。
- 相册选择器交互（系统文件选择器选中本地视频）真机走查未执行（`VideoAssetPanelTest` 与 `UnifiedWorkspaceTest` 已覆盖无留言本地视频编辑导出路径）。标记 **NOT TESTED**。
- Release 签名构建与发布：未执行（未修改签名配置，仅 debug/aiInt 验证）。标记 **NOT TESTED**。

## 7. 后续阶段接入建议

- **#102 时间轴/播放**：在 `WorkspaceTimeline` 内部扩展缩放窗口、多片段轨与拖动选区；保持对 `EditorPlayback` 的单向 seek，不把高频播放位置写回 `EditorUiState`。播控栏 `WorkspaceTransportBar` 可增加片段循环/吸附开关。
- **#103 AI 内嵌流程**：在 `AiPanelContent` 的 `ai-panel-*` 状态插槽中接入 `AiWorkspace` 的登录/授权/任务/结果组件；`AiPanelCallbacks` 已将打开工作台、登录、切视频面板、继续编辑、开始分析（回放需二次确认）独立为回调，可直接复用；若要嵌入完整流程，可替换 `onOpenWorkspace` 为面板内展开。
- **#104 高光/片段编辑**：在 `ClipsPanelContent` 的 `ClipsListSection` 列表插槽接入选择、排序、新增与「导出所选」，数据契约使用 `ProjectClip` / `EditList` / `ProjectEditRepository`；导出所选可复用 `EditorUiEvent.ExportRangeChanged` 与既有导出服务。
- **通用**：新增面板状态与持久化沿用 `EditorUiState.panel` + `PickPanel` + `SavedStateHandle(editor_panel_<projectId>)`；新增用户可见字符串统一放入 `editor_workspace_strings.xml`；新增仪器化测试若直接渲染 `EditorWorkspaceScreen`，测试 `onEvent` 需要处理 `PickPanel`。

## 8. RELEASE-01 主分支同步记录

- 合入 `main` `e8c8b4c`（PR #127 / RELEASE-01），合并提交 `35828b7`；无文本冲突，Git 自动合并成功。
- 重叠文件核对：
  - `EditorToolPanels.kt`：保留 RELEASE-01 `exportModeHelpOf(modes, mode)` 调用与 UE-03 `VideoDimensions(..., showSizeChoices = false)`。
  - `editor_workspace_strings.xml`：保留 RELEASE-01 `workbench_mode_composition_only_help` 与 UE-03 新增字符串。
- 未改动 RELEASE-01 的任何生产修复、测试修复与验收证据目录（`docs/management/release-01/`、`docs/optimization/phase-10.5/` 等）。
- 同步后本地复验：
  - `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug` → BUILD SUCCESSFUL；
  - JVM 120 个测试类 / 855 用例全部通过；Lint 0 errors / 131 warnings / 1 hint；
  - 定向真机回归（OPPO PGFM10，Android 16，序列号 `Q8798X794L65TS9P`）：`OutputSettingsTest` 3/3、`ImportScreenAccessibilityTest` 3/3、`Mp4PresentationDurationDeviceTest` 6/6、`EditorCapabilityUiTest` 2/2 通过；`OutputSpecOverlayTest`、`EditorWorkspaceScreenTest`、`UnifiedWorkspaceTest` 首次共 5 个用例因 Android 16 Edge-to-Edge Insets、354dp 窄屏及二级 Tab 横向滚动容器的测试夹具假设失败，基线 `6fd60b7` 同设备复跑同样失败，确认非本次同步引入。
  - 已修复 5 个仪器化用例（仅测试夹具，不改生产行为）：二级 Tab 通过外层参数面板滚动触达；卡片高度改用未裁剪布局尺寸；360/390dp 宽度模拟改为密度缩放；固定逻辑视口测试消费系统 Insets；OutputSpec 二次应用前先滚动到按钮。修复后 `EditorWorkspaceScreenTest` 9/9、`OutputSpecOverlayTest` 13/13、`UnifiedWorkspaceTest` 6/6（共 28 用例）全部通过；本地 JVM 测试、Debug/AndroidTest 构建与 Lint 复验通过。
- 合入后 PR #128 转为 Ready for review，等待最新 HEAD 的 Android CI 结果。

## 9. 审查问题修复记录（#130–#133）

- `ui/ai/AiWorkspaceUiState.kt` / `AiWorkspaceViewModel.kt`：新增并维护 `projectScope` 账号绑定；分析选择、链接提交、SavedState 恢复与绑定恢复同步写入，账号切换/清理同步清空。
- `ui/editor/AiPanel.kt` + `res/values/editor_workspace_strings.xml`：新增 `AiPanelTaskScope` / `resolveAiPanelTaskScope` 归属校验；面板仅在账号、项目、素材绑定一致时展示任务/结果/错误；未绑定旧任务显示 `ai-panel-unlinked` 重新关联引导；服务不可用无任务时提供「查看 AI 服务设置」。
- `ui/editor/EditorAiReturnRule.kt` / `EditorScreen.kt` / `EditorWorkspaceScreen.kt`：新增 `EditorAiNavigation`（可进入工作台判定、独立历史 requestId、目标构造）；拦截无目的页进入 AI 工作台；透传 AI 服务设置入口。
- `ui/editor/EditorViewModel.kt`：`ResetStyle` / `ApplyTemplate` 清理 `SavedStateHandle` 中按项目的偏移/时长输入缓存，避免旧输入或错误状态跨项目/重建回流。
- 新增/更新测试：`AiPanelTaskScopeTest`、`EditorAiNavigationTest`、`EditorViewModelTest`（重置合法/非法、模板保留/覆盖、历史任务重复打开导航）、`UnifiedWorkspaceTest`（跨项目/账号/未绑定隔离与画布/播放保持）、`EditorWorkspaceScreenTest`（服务不可用设置入口与历史结果可达）。
- 复验：JVM 122 个测试类 / 866 用例通过；真机 `UnifiedWorkspaceTest` 7/7、`EditorWorkspaceScreenTest` 11/11 通过；Debug/AndroidTest 构建与 Lint 通过（0 errors / 131 warnings / 1 hint）。
