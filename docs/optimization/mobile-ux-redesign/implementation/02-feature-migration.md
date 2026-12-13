# 02 · 功能迁移矩阵（源码级）

> 旧入口 → 新归属，标注源码位置、复用组件、需调整状态、保留能力与验证方式。

## A. 创作首页与导入

| 旧功能 | 旧源码 | 新归属 | 复用/调整 | 风险 |
|---|---|---|---|---|
| 开始创作（链接输入） | `ImportScreen.StartCreationButton` → 已改为 `StartCreationCard` + `ModalBottomSheet` | 保留为唯一入口，视觉按稿优化 | 已复用；新增 `SharedLink.urlIn` 从整段分享文案提取链接，`ImportLink` 归一化后导入 | 低 |
| LRC 文件导入入口 | 无 UI 入口（`CommentSource.File` 仅模型/旧草稿） | 不新增；确认无残留 | 保留 `LrcRepository`/`Lrc.parse` 兼容旧草稿 | 低 |
| 最近项目 | `ImportScreen` + `RecentImportStore` | 保留，按最后编辑时间倒序 | ✅ 已实现：`RecentImport.lastEditedAt` 可选字段；打开/浏览不改时间，真实写盘后 `touch` 更新时间（60s 内合并） | 中（存储加字段，已做旧数据兼容） |
| 「继续创作」 | 无此概念，当前为「最近项目 + 当前项目行」 | 明确不使用「继续创作」 | 保留当前项目行（`hasProject`）作为「上次编辑中的项目」 | 低 |
| 我的模板入口 | `ImportScreen` 模板区 + `MyTemplatesScreen` | 按稿优化缩略图/入口 | ✅ 已复用 `TemplateThumbnail`；空库显示空态，不足 2 个时并列「新建模板」虚线卡 | 低 |
| 新建项目默认黑底 16:9 | `ProjectDefaults.newStyle()` | 基础默认改黑 + 16:9 | ✅ 已改 `ProjectDefaults`（`LANDSCAPE_LARGE` 1920×1080 + `VideoStyle.BLACK`）；`StyleStore.read()` 无记录时返回 null，避免旧绿幕被当默认 | 中（默认优先级已确认并落地） |

## B. 视频直接编辑（移除视频展示区域）

> ✅ 已实施（2026-12-13，见 `UX-02-implementation-report.md`）：画布内选中/拖动/双指等比/边角等比/吸附 + 选中上下文条，删除 `VideoRegionScreen` 及入口，全屏复用同一编辑态，测试已迁移。

| 旧功能 | 旧源码 | 新归属 | 复用/调整 | 风险 |
|---|---|---|---|---|
| 视频展示区域独立页 | `VideoRegionScreen`（`EditorWorkspaceScreen.showVideoRegion`） | 删除该页与入口 | 移除 `showVideoRegion` 分支；`VideoAssetPanel.onEditVideoRegion` 改为画布内选中 | 中 |
| 坐标/宽高/比例控件 | `VideoRegionScreen` 的 `Choices` + 精确输入 | 移除；改为手势 + Fit/Crop/重置 | 保留底层 `videoRegion`/`videoFitMode` | 中 |
| 几何算法 | `VideoLayer.videoContentBounds/videoRegionBounds` | 保留，预览/导出共用 | 新增手势→`NormalizedRect` 映射（等比缩放） | 高（需往返一致性测试） |
| Fit/Crop/重置 | `VideoRegionScreen` Fit/Crop 选择 + 恢复全画面 | 选中后上下文条 | 复用 `VideoFitMode` 语义 | 低 |
| 弹幕区域独立页 | `SolidRegionScreen` | 保留（弹幕区域仍可精确/拖动） | 不删除 | 低 |
| 全屏预览 | `FullscreenEditorPreview` | 支持对应编辑操作 | 共享项目状态/同一预览时钟 | 中 |

## C. 编辑工作台重构

| 旧功能 | 旧源码 | 新归属 | 复用/调整 | 风险 |
|---|---|---|---|---|
| 5 个一级工具 | `EditorTool` 枚举（Style/Video/Canvas/Time/Output） | 4 个（样式/视频/画面/时间） | 移除 `Output`；`EditorTools` 重排 | 中 |
| 二级 Tab | 无 | 样式(预设/字体/颜色)、画面(背景/比例/弹幕布局)、时间(导出区间/时间同步) | 新增二级 Tab 组件 + `rememberSaveable` 记忆 | 中 |
| 底部固定导出 CTA | `EditorWorkspaceScreen.bottomBar` 主按钮 | 移除；导出上移顶栏 | 删底部主按钮 | 中 |
| 顶部「导出」TextButton | `EditorWorkspaceScreen.actions` | 顶栏右上「1080p ⌄」+「导出」 | 改为分辨率入口 + 荧光绿导出按钮 | 中 |
| 导出浮层 | 无（`OutputTool` 面板） | 覆盖式 `Popup`/根级 Box overlay | 新组件；BackHandler + outside touch + focusable + IME | 高 |
| 面板折叠/高度 | `PanelHeight` + `PanelHandle` | 保留 | 复用 | 低 |

## D. 编辑工具（OutputTool 内容再分配）

| 旧字段 | 旧源码 | 新归属 | 复用/调整 |
|---|---|---|---|
| 导出模式（纯弹幕/完整合成） | `OutputTool` 模式 Choices | 导出浮层 / 高级设置 | 复用 `ExportMode` + `state.exportModeOptions` |
| 分辨率 | `OutputTool` 分辨率列表 | 导出浮层滑条（480/720/1080p，其他比例保留） | 复用 `WorkspaceOutput.supported` 能力门禁；480p 档位映射已锁定为新增 854×480（UX-03 实现） |
| 帧率 | `OutputTool` 只读 `${fps} FPS` | 导出浮层滑条（24/25/30/50/60） | 扩展 `OutputPreferences.FrameRates` + 能力门禁；50/60 仅记录决策，UX-03 起按验证结果启用 |
| 导出区间 | `OutputTool` + `TimeTool` | 时间 Tab（去重） | 复用 `ExportRangeControls` |
| 保留原声 | `OutputTool.KeepAudioRow` | 导出高级设置 | 复用 `videoKeepAudio` |
| 输出规格摘要 | `OutputTool` 摘要 | 导出浮层底部只读摘要 | 复用 `ToolRow` |

## E. 外围页面（作品/模板/设置/任务）

| 旧功能 | 旧源码 | 新归属/优化 |
|---|---|---|
| 作品列表/筛选/搜索/详情 | `ExportHistoryScreen` + `GalleryViewModel` | 分组（生成中/已完成/未完成），危险色统一 |
| 模板库/编辑器 | `MyTemplatesScreen`/`CustomTemplateEditorScreen` | 区域/规格/预览二级 Tab，单一保存动作 |
| 默认样式/画面/导出 | `DefaultStyleScreen`/`AppSettingsScreen` | 默认样式共享编辑组件；画面管比例/背景；导出管分辨率/fps |
| 下载/导出进度与取消 | `VideoAssetPanel`/`RenderTaskScreen` | 中性取消态、阶段、真实进度、无 fake ETA |
| 危险操作 | 各处 `AlertDialog` | 危险语义色统一 |

## F. 明确移除与保留

| 移除 | 保留（不得删除） |
|---|---|
| 独立 LRC 文件导入入口（UI 已无） | LRC 解析、旧 LRC 草稿读取与渲染 |
| 视频展示区域独立页 | `videoRegion`/`videoFitMode` 底层模型与共享几何函数 |
| 独立导出 Tab + 底部固定导出按钮 | 全部导出字段（模式/原声/自定义尺寸/高级/区间/音轨） |
| 重复正常导出确认 | 异常阻断提示 |
| 昵称/正文重复控制组 | 昵称/正文独立值 + B/I/U + 字体 + 精确字号 |
| 视频坐标/宽高/比例控件 | 弹幕区域/模板的精确（百分比/像素）调整 |
| 原无效任务记录展示 | 未完成分组，不自动删除 |

## G. 高保真稿未覆盖、源码已存在的额外功能（必须追加映射）

- 回放下载/封装/断点续传/任务隔离（Phase 10.2，`ReplayDownload*`）→ 视频面板素材卡 + 下载状态。
- 精确弹幕区域（百分比/像素）→ 弹幕布局二级 Tab 保留。
- 时间偏移步进（0.1s/1s）→ 时间同步二级 Tab 保留。
- 教程全部主题（绿幕/蓝幕/纯色/图片/剪映步骤）→ 设置-帮助保留，不裁。
- 自定义画布尺寸、自定义比例、历史输出尺寸（960×360/1280×480/1920×720 等）→ 导出高级设置保留。
- 面板折叠高度档位、宽屏分栏（≥700dp）→ 保留。
