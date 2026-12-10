# 组件复用清单

| 元件 | 基线来源 | 拟归宿 |
| --- | --- | --- |
| 六套颜色及预设匹配 | `EditorToolPanels.Palette`，`StyleTool` 和 `AppSettingsScreen` 各自匹配 | 一份可共享的定义和匹配逻辑。沿用已有资源文案，配色卡在两页与模板文字区一致。 |
| 色卡视觉 | 工作台 `PaletteCard`。设置用标签型 `Choices` | 提升 `PaletteCard` 与选中标识。固定中性样张衬底便于跨场景对比，测试背景只用于示例监看。 |
| 字号与字体 | 工作台 `StyleTool`，设置 `NumberSlider`，模板 `CommentTextControls` | 复用 `WorkspaceSlider`、快捷档、字体定义和字号菜单，一个精确输入。 |
| 颜色输入 | `NicknameColorField`、`WorkspaceColorDialog`、`CustomColorButton` | 统一平级目标色板。复用 RGB 与 HEX 解析，样式入口统一；保留其他仍有调用的原有组件。 |
| 文字格式 | `CommentRenderer.buildLayout` 固定昵称粗体 | 新增共享 B/I/U 开关，统一可访问名称、选中态和摘要。通过同一模型贯通实际文字渲染。 |
| 模板布局 | `CommentTextControls` 同时含字号与布局 | 文字区复用共享组件；行高、可见条数、动画和裁剪提示仍归模板自身。原入口继续可达。 |
| 导航和保存 | `WorkspaceScaffold`、`WorkspacePrimaryButton`、工作台项目菜单 | 继续沿用各自宿主的 UX。示例监看和设置保存条只在默认场景，工作台继续使用其顶部导出与工具栏。 |

合入前执行调用点搜索，只有无调用方的旧文字控件和重复预设逻辑可删除。已有背景选择器、布局控件及编辑面板仍由原调用方使用。
