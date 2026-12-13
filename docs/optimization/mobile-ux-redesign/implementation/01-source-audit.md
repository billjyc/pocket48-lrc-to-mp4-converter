# 01 · 源码审计

> 审计日期：2026-12-13。以最新源码为准，不依赖历史 Phase 文档结论。

## 1. Git 与阶段状态

- 分支 `main`，工作区干净；唯一未跟踪项为 `docs/optimization/mobile-ux-redesign/`。
- 领先 `origin/main` 1 个提交：`f30dc23 docs: 添加 UI 操作指南文档及相关截图`。
- 近期已完成：Phase 10.5（Media3 GL 同步对象回移、长片合成 OOM 修复）、10.4（导出确认面板 + 原声开关）、10.2（视频 Tab 回放下载入口与任务隔离）。
- 结论：视频合成/导出链路（Media3 + MediaCodec + FFmpeg remux）已上线且处于「已验证稳定」状态，本轮不得触碰。

## 2. 架构与导航

单 Activity、无 Navigation Compose。`MainActivity` → `EditorScreen` 内部用 `var page: WorkspacePage`（`rememberSaveable`）驱动页面切换。

`WorkspacePage` 枚举：`Home / Style / Preview / Render / History / HistoryResult / Settings / SettingsSection / Templates / TemplateEditor`。

- 底部导航 `WorkspaceNavigation`（`WorkspaceDestination`）：创作 / 作品 / 设置（≥600dp 转 NavigationRail）。
- `Style` = 编辑器工作台（`EditorWorkspaceScreen`）。
- `Preview` = 全屏预览（`FullscreenEditorPreview` 或 `PreviewScreen`）。
- `Home` = `ImportScreen`（创作首页）。

关键 Composable 文件（`ui/editor/`）：
- `EditorScreen.kt`：路由 + 权限 + 导出触发 + 各页分发。
- `EditorWorkspaceScreen.kt`：编辑器主工作台（顶部栏 + 监视器 + 面板 + 底部工具行）。
- `EditorToolPanels.kt`：`OutputTool` / `TimeTool` / `BackgroundControls` / `CommentLayoutControls`。
- `VideoRegionScreen.kt`：视频展示区域独立页（待移除）。
- `SolidRegionScreen.kt`：弹幕区域独立页。
- `VideoSurfaceLayer.kt` / `StudioMonitor.kt`：预览画布与视频图层。
- `VideoAssetPanel.kt`：视频素材面板（视频 Tab 内容）。

## 3. 状态与持久化

- `EditorViewModel`：单一 `MutableStateFlow<EditorUiState>`；`EditorUiEvent` 单向事件；样式修改走 `Channel<StyleEdit>(CONFLATED)` 合流后落盘。
- `CustomTemplateViewModel`：模板库 + `WorkspaceOutput`（输出尺寸能力查询）。
- 草稿 `ProjectDraftStore`：JSON `version=1`，`active-project/project.json` + `{id}.lrc`。字段含 `size/background/videoRegion/videoFit/videoAudio/offset/duration/exportRange/video/replay`。旧字段用 `opt*` 回退兼容。
- 设置 `AppPreferencesStore`（DataStore `workspace_preferences`）：`Appearance`、`ProjectDefaults`、`OutputPreferences`。
- 最近项目 `RecentImportStore`：`RecentImport(name, source, customName)`，`remember()` 按「最近记得/重开」置顶，上限 5 条，**无 `lastEditedAt` 时间戳**。

## 4. 关键模型（几何/配置/媒体）

- `VideoStyle`：`size`（默认 `VideoSize.MEDIUM`=1280×480/8:3）、`background`（默认绿 0xff00ff00）、`solidRegion`（弹幕区域，默认 Full）、`videoRegion`（视频区域，默认 Full）、`videoFitMode`（Fit/Crop）、`videoKeepAudio`、`offsetMs/durationMs`。
- `NormalizedRect` / `PictureBounds` / `PixelBounds`：归一化区域 + 坐标投影，`move/resize` 已实现边角手柄与 MIN_SIDE 约束。
- 视频几何共享函数（`VideoLayer.kt`）：`videoContentBounds`（Fit=Crop 语义）、`videoRegionBounds`（向外取整）。预览（`VideoSurfaceLayer`）与导出（Phase 10.4）共用。
- `OutputPreferences`：`frameRateFps`（默认 30）、`folder`；`FrameRates = [24, 25, 30]`。
- `ExportClip`：`frameRateFps` 参与 `frameCount`、`outputPtsUs`、`previewTimeUs`。
- `VideoAsset`/`VideoMetadata`：素材 + 真实元数据（旋转、宽高、fps、HDR、音轨）。
- 默认值来源：新项目样式来自 `readProjectDefaults().newStyle()`（`ProjectDefaults`），并非 `VideoStyle()` 默认值；`ProjectDefaults` 默认 `size=MEDIUM(8:3)`、`background=GREEN`。

## 5. 设计令牌

`ui/theme/WorkspaceTokens.kt` 已包含：`WorkspaceDark.primary=0xFFC9F66C`（荧光绿）、`surface=0xFF15171B`（石墨黑）、`surfaceContainer=0xFF1D2025`；`ViewerMatte=0xFF0E1013`；`WorkspaceSpacing`（touch=48dp）、`WorkspaceShapes`、`WorkspaceTypography`。与设计稿色彩基调一致，可直接复用。

## 6. 媒体能力（分辨率 / 帧率）

- 分辨率预设 18 档（6 比例 × 3）+ 自定义：`8:3(960×360/1280×480/1920×720)`、`16:9(960×540/1280×720/1920×1080)`、`9:16`、`3:4`、`4:3`、`1:1`。**无 854×480（16:9 480p）预设**。
- 帧率当前仅 `[24,25,30]`；`VideoStyle.FPS=30` 为固定默认。设计要求的 `50/60` 尚未进入 `FrameRates`。
- 能力校验：`AvcEncoderCapabilities.avcSurfaceEncoders()` + `areSizeAndRateSupported(width,height,fps)`；`Mp4Exporter` 编码前用此过滤编码器，`Media3ExportEngine` 直接 `.setFrameRate(plan.frameRateFps)`。
- 结论：fps/resolution 是真实媒体参数，不静默回退是正确约束；50/60fps 属「能力扩展 + 真机验证」，不在纯 UI 改动范围。

## 7. 测试盘点

- JVM 单测 31 个（几何、LRC、导出区间、ViewModel、渲染时间线等）。
- 仪器化测试 40+ 个（导出引擎 parity、Composition、ReplayDownload、UI 屏、模板、Import、ExportRange、DanmuStyleEditor 等）。
- 现有 UI 相关仪器化测试：`EditorWorkspaceScreenTest`、`VideoRegionScreenTest`、`VideoAssetPanelTest`、`ImportScreenTest`、`ExportRangeControlsTest`、`MyTemplatesScreenTest`、`CustomTemplateEditorScreenTest`、`DanmuStyleEditorTest`、`OutputSettingsTest`、`RenderTaskScreenTest`。

## 8. 与设计稿的关键差异（现状 vs 目标）

| # | 现状 | 设计目标 |
|---|---|---|
| 1 | 首页「开始创作」已是仅直播链接（无 LRC 文件入口，`CommentSource.File` 仅留作旧项目兼容） | 已基本满足，需确认无残留文件入口 |
| 2 | 最近项目按「重开/导入时间」置顶，无 `lastEditedAt` | 按最后编辑时间倒序（需引入时间戳） |
| 3 | 新项目默认 8:3 + 绿幕 | 黑底 + 16:9 |
| 4 | 视频区域独立全屏页 `VideoRegionScreen` + 坐标/宽高/比例控件 | 画布内直接选中/拖动/双指缩放/边角/吸附 + Fit/Crop/重置 |
| 5 | 编辑器 5 个一级工具（含 Output） | 4 个（样式/视频/画面/时间），移除 Output，导出上移顶栏 |
| 6 | 无二级 Tab，工具内容纵向堆叠滚动 | 样式(预设/字体/颜色)、画面(背景/比例/弹幕布局)、时间(导出区间/时间同步) 二级 Tab |
| 7 | 导出配置在 Output 工具 + 顶部「导出」TextButton + 底部固定导出 CTA | 顶栏右上「1080p ⌄」+「导出」，覆盖式浮层，无标题/完成/绿色右值 |
| 8 | 帧率 24/25/30，分辨率按比例分组列表 | 480/720/1080p + 24/25/30/50/60 等距离散滑条 |
| 9 | 颜色/字体控件在样式面板堆叠 | 昵称/正文共用编辑对象 + 独立字段，自定义颜色弹窗键盘避让 |
