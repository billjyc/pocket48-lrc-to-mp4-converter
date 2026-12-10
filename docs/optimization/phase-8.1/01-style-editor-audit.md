# Phase 8.1 源码审计

基线为 `63b888c`。这是一项合并任务。[任务书](README.md)定义体验和验收，[补充规范](SUPPLEMENT.md)决定组件、页面状态、配置作用域与执行顺序。[参考图](assets/style-editor-preview.png)是视觉输入，图中薄荷配色与暖棕背景为示例。

| 范围 | 现有实现 | Phase 8.1 处理 |
| --- | --- | --- |
| 设置 → 默认弹幕样式 | `AppSettingsScreen` 的 `SettingsPage.TextStyle` 用 `Choices` 展示预设名，`NumberSlider` 调字号，`NicknameColorField` 与 `CustomColorButton` 分开取色。此页没有字体选择或样式预览。页脚由同一设置壳为文字和画面生成。 | 保留独立设置页，用共享控件替换文字区，加入示例预览和文字范围的保存。 |
| 工作台 → 样式 | `EditorWorkspaceScreen` 的 `EditorTool.Style` 调用 `StyleTool`。已有可视化 `PaletteCard`、22／26／34 px 三档、18–40 px 滑块与三种字体。昵称输入与正文 RGB 弹窗入口不同。 | 提升现有配色卡到共享组件，字号和字体统一。保留上方真实项目监看与下方 Phase 6 工具栏。 |
| 模板编辑 | `CustomTemplateEditorScreen` 含 `CommentTextControls`，另有类似字号、字体、颜色控件。该函数也承载行高、可见条数和动画；模板保存与图片绑定。 | 模板的文字控件接入同一组件，保留布局、选区、预览、保存与主动应用。 |
| 选择器与校验 | 两页已引用同一个 `EditorToolPanels.Palette` 定义，匹配逻辑各写一次。RGB 弹窗 `WorkspaceColorDialog` 已有通道滑块、HEX、快速校验和取消。昵称文本输入的错误分别驻留在两个 ViewModel。 | 配色定义移动至共享边界，复用 RGB 与 `parseRgbColor`，将未提交文本留在颜色面板，新增最近颜色和 B/I/U。 |
| 配置来源 | `AppSettingsViewModel.reload` 在无已保存全局默认时从 `StyleRepository.read()` 派生。 `EditorViewModel.save` 在草稿落盘后仍写相同的 `StyleRepository`。 `ProjectDefaults.withTextStyle` 同时复制行高、显示数量和动画。 | 迁移一次旧默认来源，隔离草稿自动保存和用户默认。用明确的文字字段白名单替代菜单操作里的宽范围复制。 |
| 草稿与模板 | `ProjectDraftStore` JSON 保存当前 style 和导入基线，并管理 `project-*` 图片。`CustomTemplateStore` 使用现有模板目录、JSON 和模板私有图片。快速应用保留项目尺寸和同步参数，显式模板编辑应用可复制完整支持字段。 | 保留已存数据及两种应用行为。补齐独立格式字段、读取兼容、首次导入前模板与默认值的合并顺序。 |
| 预览与导出 | `StudioMonitor.rememberMonitorFrame` 的 painter 按整个 `VideoStyle` 重建。 `MainActivity.createPreview` 与 `Mp4Exporter.render` 都使用 `CommentRenderer`。该渲染器当前将昵称（含冒号）固定加粗，正文以常规字重绘制，无独立斜体或下划线。 | 保留监看、背景缓存和时间轴生命周期。共享文字测量与格式化，把样式更新限定在必要的布局缓存范围。 |
| 任务与恢复 | `EditorViewModel.requestExport` 保存权限请求前的 `ExportPlan`。 `ExportCoordinator.submit` 启动单任务并复制图片；任务日志负责完成恢复与标记中断。已有成片是媒体文件。 | 将双格式作为不可变值纳入 `ExportPlan` 样式，保留现有任务、发布、重试及进程死亡处理。 |

源码入口：[设置页](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/settings/AppSettingsScreen.kt) · [工作台](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreen.kt) · [现有样式工具](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorToolPanels.kt) · [样式保存](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModel.kt) · [文字渲染](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/CommentRenderer.kt)

现版运行证据沿用 [Phase 8 默认样式截图](../phase-8/screenshots/implemented-settings-style.jpg) 和 [Phase 6 工作台截图](../phase-6/evidence/03-after-editor.jpg)。本阶段只新增评审稿和设计文档。
