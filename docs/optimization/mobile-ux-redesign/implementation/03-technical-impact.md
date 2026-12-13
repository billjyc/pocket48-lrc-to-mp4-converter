# 03 · 技术影响分析

> 明确哪些改动安全可独立执行，哪些必须先说明影响、获确认后再动。

## 1. 需确认后再实施（高风险 / 底层变更）

### 1.1 帧率扩展 50/60（媒体能力，非纯 UI）
- 现状：`OutputPreferences.FrameRates=[24,25,30]`；`VideoStyle.FPS=30` 贯穿 `ExportClip`/`ExportRange` 默认与 `PrepareExportUseCase`。
- 影响：`frameRateFps` 直接进入 `Mp4Exporter`（`areSizeAndRateSupported`）与 `Media3ExportEngine.setFrameRate`。加 50/60 需扩展枚举 + 编码能力矩阵 + ffprobe 实测；设备不支持时必须在 UI 禁用并说明，绝不静默回退。
- 结论：**UX-03 先做「可见档位 + 能力门禁 + 禁用态」的 UI 骨架**；50/60 的「真实输出能力」单独走媒体验证，不在 UI 阶段伪造。

### 1.2 分辨率 480p（854×480）不存在于预设
- 现状 16:9 预设最小为 960×540。设计示例写 854×480。
- 影响：`VideoSize` 枚举新增 854×480 或复用 960×540 需决策；涉及对齐规则与历史比例不丢。
- 结论：与帧率同样走「能力门禁」，先确认档位映射（480p→854×480 新增 还是 960×540 近似）。

### 1.3 视频画布直接编辑（手势→几何映射）
- 现状：预览用 `videoRegionBounds`(归一化→像素) + `videoContentBounds`(Fit/Crop)。手势需把画布 dp → 输出像素 → 归一化 `NormalizedRect`，并做**等比矩形变换**（设计明示不引入自由旋转/多层视频）。
- 影响：必须保证预览与导出使用同一变换；坐标独立于 UI dp；手势过程中临时暂停播放、松手合并一次草稿更新。
- 结论：先做「归一化矩形最小等比变换」纯函数 + 往返单测，再接 UI。禁止把「缩放画布」当「缩放视频」。

### 1.4 默认黑底 + 16:9（默认优先级）
- 现状：`ProjectDefaults` 默认 `size=MEDIUM(8:3)`、`background=GREEN`；用户主动保存的默认存在 `AppPreferencesStore`。
- 影响：改基础默认不能覆盖用户已保存的默认；不能覆盖既有草稿。需明确「基础默认 vs 用户默认」优先级规则。
- 结论：改 `ProjectDefaults` 默认值；已保存的用户默认继续生效。

### 1.5 最近项目「最后编辑时间倒序」
- 现状：`RecentImport` 无时间戳，`remember()` 按「重开/导入」置顶。
- 影响：需给 `RecentImport`/存储加 `lastEditedAt`，并兼容旧数据（无时间戳时按现有顺序）。「浏览不算编辑」的判定需明确。
- 结论：加可选时间戳字段，旧数据回退兼容；「编辑」= 打开项目后发生样式/区间变更时更新。

## 2. 可独立执行（低风险，已确认缺陷）

- 移除 `VideoRegionScreen` 的入口（保留几何模型）。
- 移除底部固定导出 CTA + `EditorTool.Output`，导出上移顶栏。
- 顶栏分辨率入口 + 覆盖式浮层（无标题/完成/绿色右值、等距滑条、松手提交、外部点击收起不穿透）。
- 一级工具 4 项 + 二级 Tab（记忆上一 Tab，切换不重置播放/配置/画布）。
- 样式「预设/字体/颜色」三 Tab 重组；昵称/正文共用控件、独立字段。
- 画面「背景/比例/弹幕布局」三 Tab 重组。
- 时间「导出区间/时间同步」两 Tab 重组。
- 危险操作危险色统一、取消中性态、百分比/像素占位符修复、HEX 输入键盘避让。
- 深浅主题/小屏/大字体适配（复用 `WorkspaceTokens`，触控 ≥48dp）。

## 3. 技术红线（本轮不碰）

- 不替换 Media3/FFmpeg/MediaCodec；不动 GL 同步与音画同步修复。
- 不改导出区间 `[startUs,endUs)` 语义；`keepContext` 起点前留言语义不变。
- 不改变原声音轨策略；不删旧草稿/模板字段。
- 不提前开发 ASR 字幕/AI；不新增未验证媒体 API。
- 不覆盖用户未提交代码。

## 4. 需要新增的 UI 状态（建议与持久状态分离）

```
EditorUiState（持久，现有）
  + 不新增持久字段（几何/配置仍在 style/exportRange/output 中）

局部 UI 状态（rememberSaveable，非持久）
  - activeTool / activeSubTab / exportPopupOpen
  - selectedLayer（None|Video|DanmuRegion）
  - gesture 临时值（拖动中的 region、吸附候选）
```
手势/滑条临时值只改 UI，松手/提交一次性 `StyleChanged`/`ExportModeChanged` 写回。

## 5. 导出浮层实现要点

- Compose `Popup`（或根级 Box overlay）+ `focusable` + `BackHandler` + 外部点击拦截（`pointerInput` 消费，不传给底层画布）。
- 锚定顶栏下方覆盖，不参与预览布局（不挤压画布，`canvas bounds` 开启前后一致）。
- 分辨率 `[480p,720p,1080p]`、帧率 `[24,25,30,50,60]` 等距离散；档位文字可点；拖动更新视觉、松手 `StyleChanged(size)`/`output` 提交一次并落盘。
- 顶部摘要显示当前分辨率/规格，底部只读规格；无「导出设置」标题、无完成/关闭按钮、无绿色右值。
- 保留：导出模式、原声、自定义尺寸、高级配置入口、纯弹幕/完整合成锁定逻辑。
