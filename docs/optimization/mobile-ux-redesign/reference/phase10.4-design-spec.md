# Phase 10.4 本地视频合成与 MP4 导出 · 高保真 UI 设计规范

> 状态：**设计交付物，未实现任何代码**。本文档与 6 张 SVG 画板是 Phase 10.4 的 UI 权威视觉依据。
> 功能权威依据：`docs/optimization/phase-10.4/01-design.md`。
> 令牌唯一来源：`app/src/main/java/com/pockt48/lrc_to_cc_video/ui/theme/WorkspaceTokens.kt`（**不新增令牌**，全部沿用 Phase 10.3 已冻结的同一套）。
> 画板基准与图层约定完全沿用 Phase 10.1 / 10.3（`docs/optimization/phase-10.1/design/`、`docs/optimization/phase-10.3/design/`），不新增 EditorTool 项。

---

## 1. 交付物与编辑方式

### 1.1 交付物清单（6 个文件）

| 文件 | 用途 |
| --- | --- |
| `00-design-spec.md` | 本规范：基准、逐屏规格、状态流、可访问性、开发映射、边界 |
| `01-composition-export.svg` | Output 面板完整合成导出确认：模式标识、原声开关、分辨率/帧率/区间、导出入口 |
| `02-pure-danmu-mode.svg` | 纯弹幕素材模式（无视频）：模式边界、原声行为差异 |
| `03-export-progress.svg` | 导出进度（复用 RenderTaskScreen）：合成标识、真实进度、取消、后台说明 |
| `04-export-success.svg` | 作品完成（复用 ExportResultScreen）：真实缩略图、播放、规格、分享、剪映衔接 |
| `05-export-error.svg` | 异常态：空间不足 / 无音轨 / 格式待验证 / 失败与重试 |
| `06-components-tokens.svg` | 组件与令牌规格总表 + 6 屏状态流转图 |

### 1.2 编辑方式

- 每张 SVG 含 6 个 Inkscape 命名图层，顺序与 id 固定（沿用 10.3）：
  `01-背景与框架 layer-bg` → `02-顶栏与状态栏 layer-topbar` → `03-预览监视器 layer-monitor` → `04-导出面板 layer-panel` → `05-底部工具栏 layer-toolbar` → `06-标注（可隐藏） layer-annot`。
- 全部文字为可编辑 `<text>`（未转路径、未嵌位图）；素材画面为矢量示意，落地时替换为真实解码帧/缩略图。
- 字体串统一 `Roboto, 'Noto Sans SC', 'PingFang SC', 'Microsoft YaHei', sans-serif`；数值用 `'Roboto Mono', 'SF Mono', Menlo, monospace`。

---

## 2. 画板基准与适配

- 画布 `760×840`，底色 `#101216`；手机框 `rect(20,20,360,800) rx20 #15171B stroke #353B43`，即 **360×800dp** 基准位于 (20,20)。
- 手机内容组统一 `<g transform="translate(20,20)">`，坐标均为手机框内相对坐标；手机框右侧 x∈[400,740] 为标注列（间距、字号、色值、组件尺寸、状态说明）。
- 顶部结构：状态栏高 24；顶栏 y=24 高 64；分隔线 y=88.5；导出按钮 `rect(288,32,64,48) rx8 #C9F66C` 文字 `#19210D`；监视器 `rect(0,89,360,290) #0E1013`。
- 面板：圆角顶 `M0 399 Q0 379 20 379 H340 Q360 379 360 399 V716 H0 Z` 填充 `#1D2025`；面板标题 22sp SemiBold；内容区 x∈[16,344] 宽 328，垂直滚动沿用既有 `verticalScroll`。
- 底部工具栏：y=716.5 分隔线；`rect(0,717,360,83) #15171B`；Tab 胶囊激活 `#344521` + 文字 `#C9F66C`；Home 指示条 `rect(126,790,108,4) #6C7682`。
- **宽屏 ≥700dp**：沿用 `EditorWorkspaceScreen.kt` 左右分栏；**小屏**：工具栏横向滚动、面板垂直滚动。本画板不重复绘制宽屏稿。

---

## 3. 设计令牌（唯一来源 WorkspaceTokens.kt，不新增）

沿用 Phase 10.3 已冻结的同一套令牌（详见 `docs/optimization/phase-10.3/design/00-design-spec.md` §3，本文不重复粘贴完整色值表）。10.4 新增的**语义用途**：

| 令牌 | 10.4 用途 |
| --- | --- |
| primary `#C9F66C` / onPrimary `#19210D` | 导出主按钮、激活 Tab、原声开关开态 |
| primaryContainer `#344521` / onPrimaryContainer `#F0FFD4` | 模式标识「完整合成」激活态 |
| secondaryContainer `#253846` / onSecondaryContainer `#D1E8F4` | 模式标识「纯弹幕素材」、信息横幅 |
| errorContainer `#56202A` / onErrorContainer `#FFDADD` | 失败/空间不足/格式待验证横幅 |
| outlineVariant `#353B43` | 开关关态描边、禁用态 |

数值一律 Roboto Mono：走带时间 12、进度百分比 24、区间时间 12。

触控目标 ≥48dp（逐条核对见 §6）。

---

## 4. 页面结构与状态流

**改动仅落在既有 Output 面板 + 既有导出进度页 + 既有作品完成页。`EditorTool` 顺序不变：Style→Video→Canvas→Time→Output（`EditorWorkspaceScreen.kt`），本期不新增 Tab、不新建页面。**

```
01 完整合成导出确认（Output 面板，有视频）
│   └─ 原声开关 / 模式标识 / 分辨率 / 帧率 / 区间 / 导出
├─ 02 纯弹幕素材模式（Output 面板，无视频）
│   └─ 模式标识「纯弹幕素材」/ 无原声（与 01 同面板不同态）
├─ 导出 ─→ 03 导出进度（RenderTaskScreen，复用；合成标识 + 真实进度 + 取消）
│              └─ 成功 ─→ 04 作品完成（ExportResultScreen，复用）
│              └─ 失败/空间不足/无音轨/格式待验证 ─→ 05 异常态（复用 + 合成语义）
└─ 06 组件与令牌总表 + 上述状态流转图
```

- 有视频 → 导出模式 =「完整合成」（背景 + 视频 + 弹幕 + 原声）；无视频 →「纯弹幕素材」（背景 + 弹幕，无音轨）。模式为**自动派生 + 展示标识**，不是用户可切换的第二套导出管线。
- 「保留原声」只在有视频且有音轨时可用；无音轨禁用并说明；纯弹幕模式无该行。
- 顶栏「导出」按钮：10.3 的「合成导出禁用」移除；有视频时可用，进入完整合成导出；无视频时走既有纯弹幕导出（零回归）。

---

## 5. 逐屏规格

### 5.1 `01-composition-export.svg` 完整合成导出确认

- 监视器：三层叠加示意（背景 + 蓝框视频区域 + 绿框弹幕区域 + 走带暂停），徽章「完整合成」`#344521/#F0FFD4` (16,300,120,22)。走带总时长显示视频时长。
- Output 面板标题「导出」22sp；副标「完整合成」12sp。
- **模式标识区**（新）：信息卡 `rect(16,467,328,48) rx8 #253846/#D1E8F4`，文案「将导出 背景 + 视频 + 弹幕 + 原声」+ 徽章「完整合成」。
- 分辨率：`ToolLabel`「分辨率 1280×480」+ 既有 `OutputSizeOption` 列表（720/1080 可选，选中态 primaryContainer）。
- 帧率行：「帧率 30 FPS」`ToolRow`。
- 格式行：「格式 MP4 · H.264」`ToolRow`。
- **原声行（新，替换原「无音频」行）**：视觉高 48（整行触控 ≥48），标题「保留原声」16sp + 副文案「导出素材原声，供剪映识别字幕」12sp `#9BA3AD`，Switch 52×32 开态；无音轨时禁用并显示「素材无音轨，无法保留原声」（见 05 屏）。
- 区间行：「导出区间 00:00 – 03:25 · 调整 →」12sp（复用既有 `ExportRangeControls`）。
- 导出主按钮：`rect(16,668,328,52) rx8 #C9F66C` 文字「开始合成导出」`#19210D`。
- 说明 11sp (16,728)：「导出为 MP4 · H.264 · AAC；失败不会保存到相册」。

### 5.2 `02-pure-danmu-mode.svg` 纯弹幕素材模式

- 监视器：仅背景 + 弹幕（无蓝框），徽章「纯弹幕素材」`#253846/#D1E8F4` (16,300,130,22)。
- Output 面板与 01 同构，差异：
  - 模式标识区文案「将导出 背景 + 弹幕（无视频、无音轨）」+ 徽章「纯弹幕素材」。
  - **无「保留原声」行**；保持既有「无音频」`ToolRow`。
  - 导出主按钮文案「导出弹幕视频」。
- 说明：「移除视频后恢复纯弹幕导出；原声不可用」。

### 5.3 `03-export-progress.svg` 导出进度（复用 RenderTaskScreen）

- 顶栏标题「导出」+ 返回；底部「取消导出」`OutlinedButton` 52 高，文字 `error` 色。
- 主体：
  - 阶段标题 22sp：「编码中…」（复用 `taskStageLabel`：等待/准备编码器/编码封装/写入相册）。
  - 模式徽章「完整合成」12sp。
  - 进度百分比 `Roboto Mono` 24sp（真实进度，非伪造）；`LinearProgressIndicator` 真实值。
  - 分隔线；格式行「1280×480 · 30 FPS」+ 区间行「00:00 – 03:25」+ 已用时长（复用 `TaskElapsed`）。
  - 后台说明「可返回首页，导出在后台继续」+ 首页 `TextButton`。
- 取消确认对话框（复用 `AlertDialog`）：标题「取消导出？」+ 确认/取消。
- 进度语义沿用 9.2 修复：视频输入下 `Transformer.getProgress()` 不可靠时改用弹幕层已渲染时间轴估算，禁止恒显 100%。

### 5.4 `04-export-success.svg` 作品完成（复用 ExportResultScreen）

- 顶栏「导出完成」+ 更多 `⋯`；底部「回到首页」Outlined + 「分享视频」Primary（各占一半宽）。
- 主体（复用 `ResultDetails`）：
  - 「已保存到相册」headlineSmall。
  - 真实缩略图（非示意，落地替换真实封面帧）+ 播放按钮；规格行「03:25 · 1280×480 · 128 MB」+ 实际帧率。
  - 模式徽章「完整合成」12sp（新增，区分纯弹幕成片）。
  - 「查看剪映编辑说明」`TextButton` → 既有 `BackgroundGuide` 对话框（说明「成片保留原声，可在剪映识别字幕」，不自动控制剪映）。
- 成功态仅在真实文件存在时展示；失败任务不得展示成功状态（沿用 9.2）。

### 5.5 `05-export-error.svg` 异常态（复用 RenderTaskScreen 失败分支 + 面板提示）

- 三种卡片，均 `errorContainer/#FFDADD` 或 `secondaryContainer`：
  - **空间不足**：「存储空间不足：需要约 1.2 GB，可用 0.4 GB」+ 说明「不产生半成品」；主按钮禁用或返回清理。
  - **格式待验证/不支持**：「当前格式的合成支持待验证」（复用 10.1 `VideoFormatBanner`），主按钮禁用并说明「HDR / 非 H.264·AAC 暂不支持合成」。
  - **导出失败**：「视频生成失败：<原因>」+「重试」`WorkspacePrimaryButton`；失败不登记残片、不写入相册。
- 无音轨：非错误，仅原声开关禁用 +「素材无音轨，无法保留原声」说明（输出为无音轨成片）。

### 5.6 `06-components-tokens.svg` 组件与令牌总表

- 面板区：模式标识卡（完整合成/纯弹幕素材）、原声开关三态（开/关/无音轨禁用）、导出主按钮、失败横幅、信息横幅。
- 监视器区：三层叠加示意 + 模式徽章。
- 标注列：色值令牌索引、触控目标 ≥48dp 逐条、6 屏状态流转图（根节点 01，分支 02，导出→03，成功 04 / 失败 05，底排 06）。

---

## 6. 可访问性与触控目标

对比度沿用 10.3 §7 实测结论（`#C9F66C`/`#19210D`、`#F0FFD4`/`#344521`、`#D1E8F4`/`#253846`、`#FFDADD`/`#56202A` 均 ≥4.5:1）。

| 元素 | 触控处理 | 结论 |
| --- | --- | --- |
| 导出主按钮 | 328×52 | ≥48 |
| 原声开关行 | 整行 328×48 | ≥48 |
| 模式标识卡 | 只读，无触控 | — |
| 区间「调整 →」 | 整行 ≥48 | ≥48 |
| 取消导出 | 328×52 | ≥48 |
| 分享/首页按钮 | 各半宽 ≥48 高 | ≥48 |
| 查看剪映说明 | 文字按钮外扩 48 | ≥48 |

所有动效仅预览态；辅助框、徽章、进度条不参与导出渲染。尊重系统「减少动画」设置。

---

## 7. 开发对接映射（设计规划，尚未实现）

源码路径前缀 `SRC = app/src/main/java/com/pockt48/lrc_to_cc_video`。

| 画板元素 | 契约 / 组件 | 现状 |
| --- | --- | --- |
| 01 模式标识 / 原声行 | `SRC/ui/editor/EditorToolPanels.kt` `OutputTool`（:194-223，现「无音频」行 :222） | 已存在；新增模式标识 + 原声开关，替换「无音频」行（有视频时） |
| 01/02 导出按钮 | `EditorWorkspaceScreen.kt` 顶栏导出 → `Generate` 事件 → `RenderTaskScreen` | 已存在；10.3 的 `compositionExportEnabled` 放开 |
| 03 导出进度 | `SRC/ui/editor/RenderTaskScreen.kt`（:44 `RenderTaskScreen`、:121 `ActiveTask`、:143 `taskStageLabel`） | 已存在；新增模式徽章 |
| 04 作品完成 | `SRC/ui/gallery/ExportResultScreen.kt`（:63、:151 `ResultDetails`、:200 `videoSpecs`） | 已存在；新增模式徽章 |
| 05 异常态 | `RenderTaskScreen` 失败分支（:90-97）+ `VideoAssetPanel` `VideoFormatBanner` | 已存在；复用 |
| 原声语义 | `style.videoKeepAudio`（`VideoStyle.kt`）→ `EditedMediaItem.setRemoveAudio`（10.4 Data 层） | 10.3 已存字段，10.4 接入导出 |
| 模式标识 | 派生 `video != null` → 完整合成 / 纯弹幕素材；`ExportJournal.Record.composition` | 10.4 新增 |

### 7.1 strings key（规划新增，尚未实现）

落点 `app/src/main/res/values/editor_workspace_strings.xml`（沿用 `video_*` / `workbench_*` 前缀）：

- 模式标识（4）：`export_mode_composition`（完整合成）、`export_mode_composition_detail`（将导出 背景 + 视频 + 弹幕 + 原声）、`export_mode_pure_danmu`（纯弹幕素材）、`export_mode_pure_danmu_detail`（将导出 背景 + 弹幕（无视频、无音轨））。
- 原声（2）：`export_keep_audio`（保留原声）、`export_keep_audio_hint`（导出素材原声，供剪映识别字幕）；无音轨复用既有 `video_audio_missing`。
- 导出按钮/说明（3）：`export_start_composition`（开始合成导出）、`export_start_danmu`（导出弹幕视频）、`export_output_hint`（导出为 MP4 · H.264 · AAC；失败不会保存到相册）。

---

## 8. 边界与未验证项

1. **模式为派生标识，不是切换**：本文档按需求「清楚标识」实现为自动派生的展示徽章；若产品要求用户可在有视频时选择「降级为纯弹幕导出」，需另行确认（当前「移除视频」即可回到纯弹幕，无需第二套管线）。
2. **真实缩略图/封面**：04 屏的成功页缩略图为真实成片首帧（沿用 `VideoAssets.thumbnail` 与 `MediaStore` 读取），非矢量示意；实际渲染效果待实现后验证。
3. **宽屏分栏与小屏滚动**：沿用 `EditorWorkspaceScreen.kt` 既有实现，画板不重复绘制。
4. 本期**不新增 EditorTool 项、不新建页面**；所有改动落在既有 Output 面板、进度页、完成页内。
