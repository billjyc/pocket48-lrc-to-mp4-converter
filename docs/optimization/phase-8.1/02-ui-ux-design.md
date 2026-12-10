# Phase 8.1 高保真方案

[打开可点击原型](prototype/index.html) · [查看用户参考图](assets/style-editor-preview.png)

以下画面均为 Chrome 渲染的高保真设计稿。工作台稿用演示留言与模拟时间轴表达复用后的状态。Android 实装由用户的真实项目驱动。

| 默认弹幕样式 | 编辑工作台 → 样式 |
| --- | --- |
| [首屏 PNG](designs/default-style.png) · [昵称色板与格式](designs/default-target.png) · [浅色版](designs/default-light.png) | [首屏 PNG](designs/project-style.png) · [正文色板与格式](designs/project-format.png) · [项目操作菜单](designs/project-actions.png) |
| <img src="designs/default-style.png" alt="默认弹幕样式，暖棕示例留言与固定保存栏" width="290"> | <img src="designs/project-style.png" alt="工作台样式，真实项目监看位置、时间轴与现有底栏" width="290"> |

[共享自定义颜色面板](designs/custom-color.png)展示正文的 RGB、HEX、最近使用与确认操作。两个页面可分别切换昵称和正文，再打开同一个颜色面板。

## 页面行为

- **默认样式**从设置进入。顶部显示生效范围和「恢复出厂样式」。示例监看与保存条固定，控件区独立滚动。暖棕、深色、绿幕、浅色测试背景即时可切换。小高度允许折叠示例。编辑后返回提供保存、放弃、继续编辑。保存中禁用重复动作，失败保持草稿与重试入口，成功以短时提示反馈。
- **编辑工作台**保留 Phase 6 的真项目画面、现有时间轴、全屏、参数拖动区域、底部工具栏和顶部导出。文字面板只增量换为共享组件。颜色与格式编辑直接更新当前监看和项目草稿。「应用默认样式」「设为默认样式」「保存为模板」收在已有菜单，确认文案分别说明配置范围。
- **共享控件**的顺序是可视化配色、字号和字体、颜色和文字格式。自定义颜色保留输入时的预览色，确认后才应用。昵称与正文并列，显示各自颜色、HEX 和 B/I/U 摘要。滚动任一场景的控件区时，上方预览仍可用于对照。
- **适配**沿用 Phase 8 语义色、Phase 6 工作区结构、48 dp 热区及安全区。控制层用项目真实深浅色主题。窄区预设两列，常规三列，文案允许回流；原生大字模式允许工具条增高、按钮换行和预览收起。工作台宽屏继续沿用现有左右分栏。不用荧光色替代语义文字或选中图形。

默认页画面选择暖棕与清新薄荷，以便和参考图评审。工作台展示当前项目用绿幕、昵称加粗、正文斜体及下划线。这些是设计示例值，发布默认值依旧来自现有配置迁移规则。

## 设计验证

在 Chrome 以 412 × 950 CSS px 渲染七张评审图。交互检查覆盖六套预设、格式和两类文字目标独立、测试背景、HEX 错误与取消、精确字号、默认保存和放弃、项目默认应用与播放位置。360 px／1.3 倍及 393 px／2 倍字体下检查参数滚动区横向尺寸，确认目标卡触控高度至少 48 CSS px。浏览器检查不能替代 Compose 真机、Android 无障碍和成片验证。

本次实际使用 Impeccable、Design System、UI/UX Pro Max 和 Mobile Android Design 审视参考图、主题、信息层级与交互。Android Architecture Review、Compose Kotlin Agent Skills 下的架构、Compose 和测试技能，以及 Android Testing Quality 用于审计状态、迁移与测试边界。

## 技术方案入口

[审计与基线](01-style-editor-audit.md) · [组件架构](06-shared-style-editor-design.md) · [逐项复用](08-style-component-reuse-audit.md) · [文字模型](03-text-format-model.md) · [配置隔离](07-style-configuration-isolation.md) · [渲染与文件清单](04-renderer-integration.md) · [验证矩阵](05-test-report.md) · [集成计划](09-integration-test-report.md)
