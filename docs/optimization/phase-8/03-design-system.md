# 03 · 全局 Design System

沿用 Phase 6／7 的深石墨工作区、幕刻标志和 Material 3 角色。用间距、对齐与真实媒体建立层级。荧光绿用于主动作、已选及进行中，危险动作同时显示文字后果。

| 语义角色 | 深色 | 浅色 | 用途 |
| --- | --- | --- | --- |
| surface | #15171B | #F4F5F1 | 页面、主栏 |
| surfaceContainer | #1D2025 | #ECEEE8 | 导航、草稿与任务区域 |
| surfaceContainerHigh | #252A30 | #E2E6DD | 控件底色 |
| primary / onPrimary | #C9F66C / #19210D | #314719 / #F0FFD4 | 主按钮及进度 |
| primaryContainer / onPrimaryContainer | #344521 / #F0FFD4 | #D8E9B9 / #19210D | 已选导航、筛选加勾选符号 |
| onSurface | #F5F6F7 | #191C20 | 主文与标题 |
| onSurfaceVariant | #9BA3AD | #48515A | 正式应用辅助文字。设计稿深色辅助沿用品牌色板 #A0A8B2 |
| outline / outlineVariant | #6C7682 / #353B43 | #66725E / #D1D6CA | 交互边界和分区线 |
| error | #FF9B9B | #A43139 | 错误和危险操作 |
| ViewerMatte | #0E1013 | #0E1013 | 视频原比例 Fit 衬底 |

- 4 dp 网格，紧凑窗口边距 16–20 dp，常规间距 8–12 dp，跨区 20–24 dp。草稿和任务卡采用 12–16 dp 圆角。
- 主标题 24–28 sp，分区约 18 sp，正文 14–16 sp，辅助 12–14 sp。时间、百分比与尺寸使用等宽数字。列表长标题限制行数，详情保留全名。
- 触控至少 48 dp，主按钮高 48–52 dp，底栏约 66 dp 加系统安全区，600 dp 起用导航轨。360 dp 保留封面、信息与操作列。字体放大时允许双按钮、规格与表单控件换行或纵向堆叠。
- 窗口安全区、键盘和系统返回优先。输入错误跟随字段，底栏和固定操作处理独立 Insets。进度用原生语义，避免逐帧播报。按下、焦点和选择均提供清晰反馈，普通过渡约 150–250 ms，尊重减少动效设置。

| 组件角色 | 复用与增量 |
| --- | --- |
| TopBar 与导航 | 复用 WorkspaceScaffold、WorkspaceBrandIdentity、WorkspaceNavigation。已选项增加指示胶囊，同时保留图标和文字。 |
| ProjectSummary 与 TaskProgress | 草稿摘要复用渲染器取静帧。两处任务入口共享状态映射，详情沿用原进度控件。 |
| VideoThumbnail | 列表与结果共用一套有界缓存、比例 Fit 和取帧失败占位。 |
| SettingsRow / EmptyState / ErrorState | 设置行由短标题、摘要与行为构成。空态只有一个相关主操作，错误提供原因与可用恢复动作。 |
| 样式、背景与尺寸 | 复用工作台的选择、滑块、色板、尺寸和模板编辑组件。 |
