# 03 · 技术影响分析

> 明确哪些改动安全可独立执行，哪些必须先说明影响、获确认后再动。

## 1. 需确认后再实施（高风险 / 底层变更）

### 1.1 帧率扩展 50/60（媒体能力，非纯 UI）
- 现状：`OutputPreferences.FrameRates=[24,25,30]`；`VideoStyle.FPS=30` 贯穿 `ExportClip`/`ExportRange` 默认与 `PrepareExportUseCase`。
- 影响：`frameRateFps` 直接进入 `Mp4Exporter`（`areSizeAndRateSupported`）与 `Media3ExportEngine.setFrameRate`。加 50/60 需扩展枚举 + 编码能力矩阵 + ffprobe 实测；设备不支持时必须在 UI 禁用并说明，绝不静默回退。
- 已完成决策（2026-12-13）：展示 24/25/30/50/60，未通过媒体能力验证的档位禁用。
- 结论：**UX-03 做「可见档位 + 能力门禁 + 禁用态」的 UI 骨架**；50/60 的真实输出能力单独走媒体验证。UX-01 不实现。

### 1.2 分辨率 480p（854×480）不存在于预设
- 现状 16:9 预设最小为 960×540。设计示例写 854×480。
- 已完成决策（2026-12-13）：新增 854×480 作为 16:9 480p 预设，严格对齐设计稿。
- 结论：UX-03 在 `VideoSize` 枚举新增 854×480（同时保留历史比例与对齐规则）；UX-01 不实现。

### 1.3 视频画布直接编辑（手势→几何映射）
- 现状：预览用 `videoRegionBounds`(归一化→像素) + `videoContentBounds`(Fit/Crop)。手势需把画布 dp → 输出像素 → 归一化 `NormalizedRect`，并做**等比矩形变换**（设计明示不引入自由旋转/多层视频）。
- 影响：必须保证预览与导出使用同一变换；坐标独立于 UI dp；手势过程中临时暂停播放、松手合并一次草稿更新。
- 结论：先做「归一化矩形最小等比变换」纯函数 + 往返单测，再接 UI。禁止把「缩放画布」当「缩放视频」。
- 已完成决策（2026-12-13）：允许视频区域局部越界，但必须保留可操作区域并提供重置。
- 落地（2026-12-13，UX-02 前置，仅领域模型，未接手势 UI）：
  - `NormalizedRect` 两种越界策略：弹幕/文字/背景图区域继续走 `move`、`resize` 与严格的 `fromEdges`（完整落在画布内）；视频区域走新增的 `pan(dx, dy)` 或 `fromEdges(..., allowOverflow = true)`，允许越界但画布内每轴至少保留 `MIN_VISIBLE = 8%` 的可触达边缘（区域本身小于该比例时要求完整可见）。
  - 构造不变量由「四边都在 0..1」放宽为「有限值 + 最小边长 `MIN_SIDE` + 可触达边缘」，越界矩形由 `visibleWidth/visibleHeight` 判定；完全移出画布的矩形仍被拒绝。
  - 持久化：`ProjectDraftStore`、`CustomTemplateStore` 恢复 `videoRegion` 时传 `allowOverflow = true`，`VideoRegionScreen` 的 `rememberSaveable` 恢复同理；`solidRegion`、`customBackground.region` 保持严格解析。
  - 单测：`NormalizedRectTest` 新增 5 例（越界钳制到可触达边缘、小于可触达比例的区域不越界、连续拖动与一次大位移等价、越界仅视频区域可恢复、全画布拖动后仍保留边缘）。
  - 未接入 UI：`RegionCanvas` 仍用严格 `move`，画布内拖拽/缩放需在 UX-02 接入 `pan`，并验证越界后预览裁剪与导出锚点（`anchorX/Y` 可能超出 ±1）。

### 1.4 默认黑底 + 16:9（默认优先级）
- 现状：`ProjectDefaults` 默认已改为 `size=LANDSCAPE_LARGE(1920×1080, 16:9)`、`background=VideoStyle.BLACK`；`VideoStyle` 自身默认值保持不变（旧草稿/旧模板语义不动）。
- 落地：`StyleStore.read()` 在该 DataStore 完全为空时返回 null，`AppPreferencesStore.loadDefaults()` 回退 `ProjectDefaults()`；升级用户旧 last-style 视为「已保存默认」，继续优先。用户主动保存的默认始终覆盖基础默认。
- 结论：**已实施并在 UX-01 验收**；未触碰媒体引擎。

### 1.5 最近项目「最后编辑时间倒序」
- 现状：`RecentImport` 增加可选 `lastEditedAt`，存储 JSON 增加可选 `editedAt`；旧记录无该字段时为 null。
- 落地：`remember()` 对已存在来源完全不改动（打开/浏览不算编辑）；`EditorViewModel` 仅在样式/区间/素材真实写盘成功后调用 `touch()`，同一项目 60s 内的连续编辑合并；`RecentImportRules.ordered()` 用 `lastEditedAt` 倒序、缺失时间戳的旧记录保持原有相对顺序。
- 结论：**已实施并在 UX-01 验收**；最近记录仍不具备独立草稿恢复能力（只保存来源与名称），报告已明示该限制。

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
