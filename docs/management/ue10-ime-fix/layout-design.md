# 自适应布局设计

对应设计规范：[docs/design/ue100/README.md](../../../design/ue100/README.md)「键盘弹起时缩小预览，弹层跟随 IME，焦点和保存按钮可滚动到达」与 B-04/B-05 布局约束。

## 1. 核心原则

1. 编辑中的输入框、输入值、错误提示在软键盘可见期间保持可见可编辑；
2. 按实际 Compose 测量约束与 `WindowInsets.ime` 自适应，不硬编码设备像素；
3. 正常高度下保持原有工作台布局不变（预览/播控/时间轴/面板/五入口尺寸与顺序不变）；
4. 不通过主动隐藏键盘规避问题；
5. 预览与时间轴保持组合，键盘切换不重建播放器、不丢失时间轴视口状态；
6. 不丢失输入值、焦点、错误态与播放位置。

## 2. 布局规则

### 2.1 IME 容器

- `Scaffold` 根布局统一应用 `Modifier.fillMaxSize().imePadding()`，整个工作台（含顶栏、底部面板栏）位于软键盘上方；内容区不再重复叠加 `imePadding`。
- IME 可见时底部面板栏不再应用 `navigationBarsPadding()`，避免重复留白。
- 内部导出弹层/批量面板既有的 `imePadding()` 在根布局消费后不会重复叠加，继续跟随 IME。

### 2.2 可用高度驱动的紧凑编辑模式

在 `BoxWithConstraints` 中基于实际 `maxHeight` 与 IME inset 计算：

- `availableHeightDp = maxHeight - imeBottomDp`：供 chrome 折叠判断（兼容 edge-to-edge 与 adjustResize 窗口收缩）；
- `compactEditing`：`imeVisible`，或窄屏 `maxHeight < 460.dp`，或宽屏 `maxHeight < 160.dp`，或 `compactImeChrome` 为真；
- 时间轴：`compactEditing && maxHeight < 420.dp` 时高度设为 `0.dp`（保持组合以保留缩放/定位状态）；
- 播控条：`compactEditing && maxHeight < 200.dp` 时不显示（极小高度折叠非必要区域）；
- 预览预算：
  - 窄屏：`previewLimit = (maxHeight - chromeHeight - ImePanelMinHeight).coerceAtMost(compactPreviewLimit)`，为参数面板保留 `220.dp`；
  - 宽屏：`previewLimit = (maxHeight - chromeHeight - 8.dp).coerceAtMost(compactPreviewLimit)`，右侧面板本就占满高度；
  - 预算低于 `56.dp` 时预览高度降为 0（仍保持组合，不释放播放器）；
- 非 `compactEditing` 时沿用原公式，保证正常模式完全一致。

### 2.3 极小高度下折叠 chrome

- `availableHeightDp < 260.dp`（如横屏大键盘、adjustResize 后仅剩极少高度）时：
  - 临时不渲染顶栏与底部面板栏；
  - 不渲染 `PanelHandle` 拖动手柄；
  - 内容区（参数面板）取得全部可用高度。
- 此时系统返回键/手势可先收起键盘；键盘收起后立即恢复顶栏、底部面板栏、拖动手柄与原布局尺寸。
- 常规竖屏（API 36 可用高度约 555dp）不会触发 chrome 折叠，保留五面板入口与顶栏。

### 2.4 输入项自动滚入视口

- 新增 `rememberImeAwareBringIntoView(focused)`：在输入框聚焦及 IME 可见状态变化后，等待下一帧布局完成，再通过 `BringIntoViewRequester` 请求父级滚动容器滚动。
- 接入位置：
  - `TimingField`（时间偏移、弹幕时长共用）；
  - 输出规格浮层自定义分辨率输入行；
  - 片段编辑弹层（标题、开始时间、结束时间）；
  - 起止时间 EndpointDialog 输入框。
- 保留输入值、错误态与焦点，不修改业务状态。

## 3. 状态保持与播放器生命周期

- `WorkspacePreview` 始终保留在组合中，仅通过 `heightLimit` 调整高度；`RunVideoAsset` 的绑定不因键盘弹出/收起重建，`CountingVideoPlayer.loads` 始终为 1。
- `WorkspaceTimeline` 新增 `height: Dp = WorkspaceTimelineHeight` 参数，IME 模式下以 0 高度保持组合，`TimelineViewport` 内存状态不丢失。
- 参数面板 `ScrollState` 通过 `SaveableStateProvider` / `rememberScrollState` 保持；键盘收起后布局高度恢复，滚动位置与焦点保持。
- 播放位置、输入值、错误态由 `EditorUiState` / `EditorPlayback` 单一状态源持有，不受键盘布局影响。

## 4. 对照示意（B-05）

- 正常模式：保持原有「顶栏 / 预览 / 播控 / 时间轴 / 参数面板 / 五入口」纵向布局与横向两栏布局。
- 键盘弹出模式（API 36 竖屏）：顶栏保持；预览按预算压缩；播控保持；时间轴临时收起；参数面板保留最小 220dp 并可滚动，当前输入框自动进入视口；底部面板栏位于键盘上方；系统键盘位于最下方。
- 极小高度（横屏大键盘 / 旧版本窗口收缩）：折叠顶栏、面板栏与拖动手柄等非必要区域，将全部可用高度留给参数面板与当前输入项。
