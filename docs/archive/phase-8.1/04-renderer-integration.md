# 文字渲染接入与预计修改文件

```mermaid
flowchart LR
    A["设置示例<br/>固定样本与测试背景"]
    B["项目监看<br/>真实 LRC 与播放位置"]
    C["MP4 任务<br/>不可变 ExportPlan"]
    R["CommentRenderer<br/>格式、StaticLayout、测量与裁剪"]
    A --> R
    B --> R
    C --> R
```

- 保留现有 Android Canvas、`SpannableString`、`TextPaint` 和 `StaticLayout`。昵称 span 包含昵称、旧有省略号及冒号，正文 span 排除分隔空格。两段独立应用颜色与 B/I/U，在同一布局进行跨行测量。优先验证 `StyleSpan`、`UnderlineSpan` 与字体回退。每个 layout 保持独立 Paint，防止不同段、不同线程共享可变状态。
- 沿用参考宽度 1280、图片按长边缩放、行高、grapheme 截断、Emoji fallback、fallback 行距与裁剪。测试字体 B/I/U 组合的英文斜体边缘、中文合成斜体、下划线位置、基线和有限区域中的长句。对比应使用相同字体、参考字号、背景、区域、分辨率和时间戳。MP4 有损压缩允许合理像素误差。
- 当前 `CommentRenderer` 有每实例 64 条 `StaticLayout` 的 LRU，按留言索引缓存，样式固定。导出保持原缓存与不可变快照。项目监看在现有串行 prepare 边界保留会话，文字变化仅失效布局代际及缓存帧。已提交给 Canvas 的帧持有旧布局快照，首个新样式帧采用最新代际，忽略老请求。画布尺寸、背景图片或素材改变才按需重建会话。沿用图片缓存、不改变播放位置与时间轴、不重新解析 LRC。
- 示例预览将固定 `Comment` 数据映射到同一文字布局，使用参考画布承载中文、英文、混排、Emoji 与长留言。测试背景作为绘制参数，不进入导出配置，也不触发布局重新测量。
- 图片路径继续由 `BackgroundComposition` 和原 Canvas 局部透明弹幕层经 EGL 合成。只调整生成文字画面的参数。MediaCodec、MediaMuxer、EncoderSurface、RenderTimeline、PTS、排空、取消、相册发布与缓存上限沿用原机制。

任务仍在现有权限与提交边界拍摄配置快照。提交成功前验证引用图片，确认已有任务拥有独立的 `task-*` 图片。若权限往返时原项目资源已失效，显式拒绝该次提交并让用户重试，不能换用当前项目的其他图片。用并发用例验证任务提交后更改草稿和删除模板，均不会改变已开始的导出。

## 批次与文件

生产源码路径相对于 `app/src/main/java/com/pockt48/lrc_to_cc_video/`。

| 批次 | 预计文件 | 改动 |
| --- | --- | --- |
| 1 · 模型与兼容 | 新增 `domain/model/DanmuTextStyle.kt`；`domain/model/VideoStyle.kt`、`AppPreferences.kt`；`domain/repository/AppPreferencesRepository.kt`；`data/settings/{AppPreferencesStore,ProjectDraftStore,CustomTemplateStore,StyleStore}.kt` | 单一文字子模型、旧字段兼容、全局分范围写入、默认来源迁移、模板和草稿双格式。 |
| 2 · 共享控件 | 新增 `ui/components/DanmuStyleEditor.kt`；按需增量 `ui/components/{WorkspaceInputs,VideoPictureInputs,WorkspaceSlider,RgbColor}.kt`；`ui/editor/{EditorToolPanels,CommentTextControls,CustomTemplateEditorScreen}.kt`；字符串资源 | 预设、字号、字体、目标、色板、RGB/HEX、B/I/U。保留模板布局和其他颜色入口。 |
| 3 · 页面及业务 | `ui/settings/{AppSettingsScreen,AppSettingsViewModel}.kt`；`ui/editor/{EditorScreen,EditorWorkspaceScreen,EditorViewModel,EditorUiState,CustomTemplateViewModel}.kt`；默认样式页宿主按需独立 | 设置预览与保存，项目样式菜单与自动保存，模板初始化和应用的范围。 |
| 4 · 共用文字渲染 | `data/export/CommentRenderer.kt`；`MainActivity.kt`、`ui/editor/{StudioMonitor,VideoPreview}.kt`；只在需要补配置快照时调整 `domain/model/ExportPlan.kt` 或 `domain/usecase/PrepareExportUseCase.kt` | 文字测量、格式、预览缓存与静帧。保留核心编码和任务流程。 |
| 5 · 回归 | `app/src/test`、`app/src/androidTest` 对应 domain、settings、editor、export；`05-test-report.md`、`09-integration-test-report.md` 及实测素材 | 补兼容、状态、真实视频、UI 与性能证据。 |

实现批次在同一个 Phase 8.1 分支累积，逐批验证。发布验收以预览和实际 MP4 都通过为条件。本轮提交评审方案，Android 生产代码等待批准。
