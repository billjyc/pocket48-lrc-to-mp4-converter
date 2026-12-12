# Phase 10.4 本地视频合成与 MP4 导出 · 高保真 UI 设计规范

版本 **V1.1**（2026-12-12，评审修订版）。本文档与 SVG 画板 01–06、可交互 `wireframes.html` 构成 Phase 10.4 的 UI 权威视觉依据。

> 功能权威依据：`docs/optimization/phase-10.4/01-design.md`（V1.1 同步 ExportMode）。
> 令牌唯一来源：`app/src/main/java/com/pockt48/lrc_to_cc_video/ui/theme/WorkspaceTokens.kt`（**不新增令牌**）。
> 本次仅修订 UI 设计交付物，不修改正式 Android 业务代码。

---

## 0. V1.0 → V1.1 修订说明

| # | 评审问题 | 修订 |
|---|---|---|
| R1 | 导出模式仅由 `video != null` 自动派生，不可切换 | 新增显式 `ExportMode` 选择（完整合成 / 纯弹幕素材），有视频默认合成、允许切换，无视频仅纯弹幕（§5） |
| R2 | 导出确认页信息层级重复（重复模式徽章与说明卡） | 收敛为 7 步单一信息层级，唯一主按钮固定底部（§6） |
| R3 | 预览/输出规格不一致（1280×480 与选中 720P 与 16:9 并存） | 输出规格=选中项、预览画布比例=实际输出宽高比、修复播放时间越界（§7） |
| R4 | 原声仅两态，无音轨被当作错误 | 覆盖四态；无音轨非错误；输出格式按实际音轨显示；剪映说明仅在有音轨时展示（§8） |
| R5 | 进度页阶段缺失、弹幕进度冒充任务进度 | 补 7 阶段 + 9 状态；只有验证+发布成功才 100%（§9） |
| R6 | 成功页重复分享入口、剪映教程过重 | 折叠剪映教程、按音轨状态给后期说明、增加继续创作/返回编辑（§10） |
| R7 | 异常全堆一页、重试无区分 | 拆为 8 类独立状态，区分可重试/不可重试（§11） |
| R8 | HTML 与规范不一致（基准/按钮/Switch/工具栏/令牌混用/溢出） | 统一 360×800 基准、52dp 主按钮、Switch 52×32、补 EditorTool 工具栏、修正令牌（§12） |
| R9 | 缺状态流转图、UI/业务状态映射、修订记录 | 补 §13 状态流转、§14 UI/业务映射、本表修订记录 |

---

## 1. 交付物清单

| 文件 | 用途 |
| --- | --- |
| `00-design-spec.md` | 本规范：基准、ExportMode、逐屏规格、状态流转、UI/业务映射、可访问性、修订记录 |
| `wireframes.html` | **可交互**高保真稿（导出模式/分辨率/原声/任务状态切换），离线浏览器打开 |
| `01-composition-export.svg` | 完整合成导出确认（有视频默认态） |
| `02-pure-danmu-mode.svg` | 纯弹幕素材（无视频态 / 有视频切换后态） |
| `03-export-progress.svg` | 导出进度（编码中确定进度） |
| `04-export-success.svg` | 作品完成（真实成片 + 剪映折叠入口） |
| `05-export-error.svg` | 异常代表态（存储空间不足 / 格式不支持 / 素材失效） |
| `06-components-tokens.svg` | 组件与令牌总表 + 状态流转图 |

补充状态（在 `wireframes.html` 中可交互切换，不单独成 SVG）：有视频切换纯弹幕、原声关闭、无音轨、取消处理中、取消超时、任务中断、导出失败、小屏适配。

---

## 2. 画板基准与适配

- 基准 **360×800dp**（`wireframes.html` 手机框 360×800 逻辑像素；V3 草图的 390×844 是历史口径，本文档不再使用）。
- SVG 画布 `760×840`：手机框 `rect(20,20,360,800) rx20 #15171B stroke #353B43`；右侧 x∈[400,740] 为标注列。
- **适配范围**：
  - 小屏 360×640：面板内容垂直滚动，底部主按钮始终固定（`WorkspaceFooter` 语义），不随参数滚动。
  - 常规 360×800：本画板基准。
  - 大屏 412×915 / ≥700dp 宽屏：沿用 `EditorWorkspaceScreen` 左右分栏（左监视器、右面板），主按钮固定右面板底部。
  - 系统字体放大、长文本、长视频时长、长文件名：正文可换行/省略，主按钮文案不截断，规格行用 `maxLines=1 + ellipsis`。

---

## 3. 设计令牌（唯一来源 WorkspaceTokens.kt，精确值）

### 3.1 颜色（WorkspaceDark，`WorkspaceTokens.kt:59-70`）

| 令牌 | 色值 | 本 phase 用途 |
| --- | --- | --- |
| surface / background | `#15171B` | 页面/工具栏底 |
| surfaceContainer | `#1D2025` | 面板底、Footer |
| surfaceVariant / surfaceContainerHigh | `#252A30` | 卡片、输入框、禁用底、分段容器 |
| onSurface | `#F5F6F7` | 主文字 |
| onSurfaceVariant | `#9BA3AD` | 次文字、未激活 Tab |
| primary | `#C9F66C` | 主按钮、激活 Tab、弹幕辅助框 |
| onPrimary | `#19210D` | 主按钮文字、开关开态旋钮 |
| primaryContainer | `#344521` | Tonal/分段激活、完整合成徽章 |
| onPrimaryContainer | `#F0FFD4` | Tonal/分段激活文字 |
| secondary | `#82CFFF` | 视频辅助框、纯弹幕徽章边框 |
| onSecondary | `#0E2636` | — |
| secondaryContainer | `#253846` | 纯弹幕徽章、信息横幅 |
| onSecondaryContainer | `#D1E8F4` | 信息横幅文字 |
| error | `#FF9B9B` | 校验错误、危险文字 |
| errorContainer | `#56202A` | 失败/越界横幅、已失效徽章 |
| onErrorContainer | `#FFDADD` | 错误横幅文字 |
| outline | `#6C7682` | 输入框/开关关态描边 |
| outlineVariant | `#353B43` | 分隔线、禁用开关描边 |
| ViewerMatte | `#0E1013` | 监视器底 |
| ViewerForeground | `#F5F6F7` | 监视器主文字 |
| ViewerSecondary | `#ADB4BE` | 走带次级 |

> 修正：不再使用 `#23262C`（V3 草图残留）、`#252930` 等非令牌值。

### 3.2 字阶（WorkspaceTypography，`WorkspaceTokens.kt:30-40`）

| 令牌 | 字号/行高 | 用途 |
| --- | --- | --- |
| headlineSmall | 24/32 SemiBold | 结果/进度页大标题 |
| titleLarge | 22/28 SemiBold | 面板标题 |
| titleMedium | 16/24 SemiBold | 顶栏、卡片标题 |
| bodyLarge | 16/24 | 行文案 |
| bodyMedium | 14/20 | 按钮、分段、正文 |
| labelLarge | 14/20 Medium | 动作文字 |
| labelMedium | 12/16 Medium | 次级说明、徽章、Tab |

数值一律 Roboto Mono：走带 12、进度百分比 40（`displayLarge` 64 过大，进度用 40sp 自定义）、区间 12。

### 3.3 形状与间距

- Shapes：small 6 / medium 8 / large 20（`WorkspaceTokens.kt:24-28`）。
- Spacing：small 8 / medium 12 / large 20 / extraLarge 24 / section 32 / action 52 / touch 48（`:14-22`）。
- **主按钮高 52dp**（`WorkspacePrimaryButton` 用 `heightIn(min = action=52)`，`WorkspaceComponents.kt:91`）；触控目标 ≥48dp（`touch=48`）。
- Switch 用 Material3 默认 **52×32dp**；页面边距 16；卡片间距 12；卡片内边距 12。

---

## 4. 页面结构（不新增 Tab、不新建页面）

所有改动落在既有 **Output 面板 + 导出进度页 + 作品完成页**。`EditorTool` 顺序不变：Style→Video→Canvas→Time→Output（`EditorWorkspaceScreen.kt`）。

- 顶部「导出」入口 = **进入 Output 面板**（查看/调整参数）。
- 底部主按钮 = **正式提交导出任务**（`Generate` 事件）。两者职责不同，不重复触发。

---

## 5. ExportMode 状态定义（核心变更）

废弃「`video != null` 自动派生」的产品设计。新增显式导出模式：

```kotlin
// domain/model/ExportMode.kt（规划，与技术设计一致）
internal enum class ExportMode { Composition, PureDanmu }
```

| 模式 | 内容 | 原声 |
| --- | --- | --- |
| `Composition` 完整合成 | 背景 + 视频 + 弹幕 | 可选（`videoKeepAudio`） |
| `PureDanmu` 纯弹幕素材 | 背景 + 弹幕，无视频 | 无音轨 |

**派生与切换规则**：

1. 有可用视频（`video?.available == true`）：默认 `Composition`，允许切换为 `PureDanmu`。
2. 无视频：固定 `PureDanmu`，不可切 `Composition`（无 `Composition` 选项）。
3. **切换不变量**：切换导出模式 **不删除视频素材、不修改项目配置、不重置 `videoRegion`/`videoFitMode`、不改变 `commentRegion`/`solidRegion`**；仅影响「本次导出是否包含视频图层与原声」。
4. **预览同步**：`Composition` 时监视器叠加视频图层（按 10.3 几何）并允许原声；`PureDanmu` 时监视器隐藏视频、静音、回退纯弹幕模拟时钟，但素材卡与区域配置保留。

**UI/业务状态映射**（见 §14 完整表）：

- `EditorUiState` 增 `exportMode: ExportMode`（有视频默认 `Composition`，无视频 `PureDanmu`）。
- `EditorUiEvent` 增 `ExportModeChanged(mode: ExportMode)`。
- 移除 10.3 的派生属性 `compositionExportEnabled = video == null`，改由 `exportMode` 驱动 `canExport`。

---

## 6. 导出确认页（Output 面板）信息层级

**唯一信息层级（自上而下，7 步）**：

1. **视频预览**（监视器：按 §7 输出比例适配，叠加层随 `ExportMode` 同步）。
2. **导出模式**（`ExportMode` 分段：完整合成 / 纯弹幕素材；无视频时仅纯弹幕，无分段）。
3. **分辨率和帧率**（`OutputSizeOption` 列表 + 帧率行；帧率选项以技术门禁实测能力为准）。
4. **导出区间及实际时长**（`ExportRangeControls`；实际时长 = `clip.durationUs` 帧量化，不用示例值）。
5. **保留原声**（仅 `Composition` 且 `hasAudio` 时显示，§8 四态）。
6. **最终输出规格**（只读汇总卡：分辨率 · 帧率 · 格式 · 时长 · 音轨，全部来自选中项与任务快照，不写死）。
7. **唯一主按钮**（固定底部 `WorkspaceFooter`，「开始合成导出」/「导出弹幕视频」，随 `ExportMode` 变化）。

**删除**：重复的模式徽章、重复的说明卡片、监视器上的模式徽章。模式仅在一处（第 2 步）展示。

---

## 7. 预览与输出规格一致性（硬约束）

- **输出规格 = 选中项**：分辨率、帧率、格式、时长、音轨全部来自当前选中值/任务快照，禁止写死。
- **预览画布比例 = 实际输出宽高比**：监视器 `canvas` 的 `aspect-ratio` 跟随 `style.size`（如选中 1280×720 → 16:9；选中 1920×1080 → 16:9；1280×480 → 8:3）。
- **外部预览区域稳定**：监视器外框尺寸固定（高度固定），内部画布按目标比例适配（letterbox），不跳动。
- Fit/Crop、视频区域、弹幕区域沿用 Phase 10.3 `videoContentBounds` / `videoRegionBounds` / `commentBounds` 几何，预览与导出一致。
- 保留自定义比例能力（`VideoDimensions` 既有）。
- **修复播放时间越界示例**：走带当前位置必须 ≤ 总时长；示例统一用「00:01:42 / 03:25」这类不越界值。

---

## 8. 原声交互（四态）

| 状态 | 展示 | 输出 |
| --- | --- | --- |
| 有音轨 · 保留 | Switch 开态（primary 轨道 + onPrimary 旋钮） | H.264 / AAC |
| 有音轨 · 关闭 | Switch 关态（outline 描边） | H.264（无音轨） |
| 无音轨 | Switch 禁用 +「素材无音轨，无法保留原声」 | H.264（无音轨），**非错误** |
| 纯弹幕模式 | **不展示原声设置行** | 无音轨 |

- 输出格式说明按实际显示：`H.264 / AAC`（有音轨）或 `H.264 无音轨`。
- 剪映语音识别说明**仅当最终文件确实存在可用音轨时展示**（`Composition` 且 `videoKeepAudio=true` 且 `hasAudio=true`）。

---

## 9. 导出进度页（复用 RenderTaskScreen，补阶段与状态）

### 9.1 真实阶段（`taskStageLabel` 扩展为 7 阶段）

| # | 阶段 | 说明 |
| --- | --- | --- |
| 1 | 等待任务 | 已提交、排队/权限申请中，无进度 |
| 2 | 准备素材 | 解析视频访问、生成背景、组装快照 |
| 3 | 初始化媒体引擎 | 构建 Transformer/编解码器，无进度（不确定进度） |
| 4 | 视频合成及编码 | 解码 + GPU 合成 + 编码，确定进度 |
| 5 | 封装及验证 | 封装 MP4 + 全量 sample 校验 |
| 6 | 保存到相册 | MediaStore 发布，`saving` |
| 7 | 完成 | 发布成功后才显示 100% / 完成 |

### 9.2 状态设计（9 态）

| 状态 | 呈现 | 恢复操作 |
| --- | --- | --- |
| 初始化中（不确定进度） | 线性进度条无限动画，不显示百分比 | 等待 |
| 编码中（确定进度） | 真实百分比 + 线性进度条 | — |
| 进度不可获取 | 文案「进度暂不可获取」+ 阶段名，不伪造百分比 | 等待 |
| 长时间无进展 | 警示「长时间无进展」+ 阶段名 + 已用时间，保留取消 | 等待 / 取消 |
| 正在取消 | 文案「正在取消…」+ 取消按钮禁用 | — |
| 取消超时 | 警示「取消超时，正在强制停止」 | 继续等待 / 返回 |
| 任务中断 | 警示「任务中断，可从草稿重新导出」+ 返回/重新导出 | 重新导出 |
| 导出失败 | 失败原因（可重试/不可重试区分）+ 对应操作 | 见 §11 |
| 重新导出 | 复用 `phase8_retry_current` 主按钮 | 重新提交 |

- **弹幕渲染进度 ≠ 任务进度**：弹幕 overlay 的 `renderedUs` 只用于「无法从 Transformer 取真实进度时的估算」（9.2 修复），不得直接当作整任务进度；封装/验证/发布阶段进度由协调器推进。
- **只有最终文件验证 + 相册发布成功后才显示 100% 与完成态**。
- 结合 Phase 10.2 媒体任务阻塞案例：取消/恢复状态必须显示「native 是否已停止」「是否留残片」「是否可安全重试」。

---

## 10. 导出成功页（复用 ExportResultScreen，优化）

保留：成功状态、实际文件名、真实成片缩略图、播放入口、实际文件规格、分享视频、剪映后期编辑指南。

优化：

1. **删除重复分享入口**：底部「分享视频」为唯一分享入口，卡片内不再重复。
2. **剪映教程折叠**：默认折叠为低频「剪映后期编辑说明」`TextButton`，展开后为 3 步流程（导入→识别字幕→校对）。仅在成片有音轨时提示「可识别字幕」；无音轨时提示「无音轨，需自行添加配音或字幕」。
3. **按实际音轨状态给后期说明**（§8）。
4. **增加「继续创作」/「返回原编辑项目」入口**：底部双按钮改为「返回编辑」+「分享视频」，或根据 `startPlayback` 语义提供「回到首页」。
5. **分享必须指向最终已发布的真实视频**（`ExportState.Saved.uri`）。

> 设计稿辅助框、模式标识、示例数据一律不写入成片。

---

## 11. 异常状态（8 类独立，区分可重试）

| # | 状态 | 原因 | 恢复操作 | 可重试 |
| --- | --- | --- | --- | --- |
| 1 | 提交前存储空间不足 | `StatFs` 预检失败 | 清理空间后返回重试 | 是（清理后） |
| 2 | 提交前格式不支持 | HDR / 非 H.264·AAC | 更换素材 / 明确不支持 | 否（需换素材） |
| 3 | 素材访问权限失效 | URI 授权撤销/文件删除 | 重新授权（Photo Picker） | 是（重授权后） |
| 4 | 时间区间冲突 | 起点≥时长 / 终点>时长 | 调整区间（复用 EndpointDialog） | 是（调整后） |
| 5 | 运行中解码/编码失败 | 编解码器不可用 | 重试 / 换格式 | 是（区分具体错误） |
| 6 | 正在取消 | 用户主动取消 | — | — |
| 7 | 取消超时 / 任务中断 | native 未停止 / 进程被杀 | 从草稿重新导出 | 是（重新导出） |
| 8 | 无音轨 | 素材本无音轨 | — | **非错误** |

- 每个异常单独成屏/卡片，不把所有异常堆一页。
- 可重试错误提供「重试」；不可重试错误提供「返回编辑/更换素材」，**不为所有错误提供无意义重试按钮**。

---

## 12. 统一交付标准（HTML 与 SVG 一致）

- 基准 360×800；SVG 画布 760×840（手机框 + 标注列）。
- 主按钮 52dp；触控 ≥48dp；Switch 52×32。
- HTML 补底部 EditorTool 工具栏（Style→Video→Canvas→Time→Output），激活态 primaryContainer。
- 令牌全部取自 WorkspaceTokens.kt（§3），无 `#23262C` 等残留。
- 组件总表不溢出（改为可滚动或精简条目）。
- HTML 面板不做 `overflow:hidden` 截断关键操作；内容区独立滚动，主按钮固定底部。

---

## 13. 状态流转图

```mermaid
flowchart TD
    E[编辑工作台] -->|顶部 导出| O[Output 面板 · 导出确认]
    O -->|选择模式| O
    O -->|底部 开始导出| P[进度页]
    P --> W[等待任务]
    W --> M[准备素材]
    M --> I[初始化媒体引擎]
    I --> C[视频合成及编码]
    C --> V[封装及验证]
    V --> S[保存到相册]
    S -->|成功| OK[作品完成]
    S -->|失败| F[导出失败]
    P -->|取消| CAN[正在取消]
    CAN -->|native 停止| ABORT[取消完成 · 返回编辑]
    CAN -->|超时| TO[取消超时]
    P -->|进程被杀| INT[任务中断]
    INT -->|重新导出| P
    F -->|可重试| P
    F -->|不可重试| O
    O -->|存储不足/格式不支持/权限失效/区间冲突| ERR[对应异常态]
    ERR --> O
```

---

## 14. UI 与业务状态映射

| UI 元素 | 业务状态（规划，本次不实现） | 事件 |
| --- | --- | --- |
| 导出模式分段 | `EditorUiState.exportMode: ExportMode` | `ExportModeChanged(mode)` |
| 保留原声开关 | `VideoStyle.videoKeepAudio`（既有） | `VideoKeepAudioChanged(enabled)` |
| 分辨率选项 | `VideoStyle.size`（既有） | `StyleChanged(style.copy(size=...))` |
| 帧率显示 | `ExportPlan.frameRateFps`（快照） | — |
| 导出区间 | `EditorUiState.exportRange`（既有） | `ExportRangeChanged(range)` |
| 输出规格汇总 | 派生（size + frameRate + clip + hasAudio + exportMode） | — |
| 主按钮文案 | `exportMode` → 「开始合成导出」/「导出弹幕视频」 | `Generate(permission)` |
| 进度阶段 | `ExportState.Working` 扩展阶段字段 | — |
| 成功文件 | `ExportState.Saved(uri, filename, ...)` | — |
| 异常态 | `ExportState.Failed` / `videoError` / `videoRangeConflict` / `video?.available` | 各对应事件 |

> 说明：`ExportMode` 为本次新增业务概念，需与 `01-design.md` 的 Data/导出层定义一致（`ExportPlan` 增 `mode: ExportMode`，`ExportJournal.Record` 增 `mode` 字段，旧记录回落 `Composition` 或 `PureDanmu` 按 `video != null` 推导）。

---

## 15. 可访问性与触控

| 元素 | 尺寸/处理 | 结论 |
| --- | --- | --- |
| 主按钮（底部） | 52dp 高、全宽 | ≥48 |
| 导出模式分段 | 328×48（半区 ≥164×48） | ≥48 |
| 原声开关行 | 整行 328×48 | ≥48 |
| 分辨率选项 | 328×48 | ≥48 |
| 区间「调整」 | 整行 ≥48 | ≥48 |
| 取消/分享/返回 | 52dp 高 | ≥48 |
| 剪映折叠入口 | 文字按钮外扩 48 | ≥48 |

对比度沿用 10.3 实测（§3.1 组合均 ≥4.5:1）。辅助框、徽章、进度条不参与导出渲染；尊重「减少动画」设置。

---

## 16. 开发对接映射（设计规划，本次不实现）

| 画板元素 | 契约 / 组件 | 现状 / 规划 |
| --- | --- | --- |
| 导出模式分段 | `EditorToolPanels.kt` `OutputTool`（`:194-223`） | 规划：新增 `ExportMode` 分段；移除 10.3 禁用提示 |
| 原声开关 | `OutputTool` 现「无音频」行（`:222`） | 规划：`Composition` 且 `hasAudio` 时显示开关 |
| 输出规格汇总 | 派生只读卡 | 规划：新增，全部来自选中项/快照 |
| 进度阶段/状态 | `RenderTaskScreen.kt`（`:44`/`:121`/`:143`） | 规划：`taskStageLabel` 扩 7 阶段，`ExportState.Working` 增阶段字段 |
| 成功页 | `ExportResultScreen.kt`（`:63`/`:151`） | 规划：折叠剪映、去重分享、按音轨给说明、增返回编辑 |
| 异常态 | `RenderTaskScreen` 失败分支 + `VideoAssetPanel` 横幅 | 规划：8 类独立状态 |
| ExportMode 业务层 | `EditorUiState.kt` / `EditorViewModel.kt` / `ExportPlan.kt` / `ExportJournal.kt` | 规划：新增 `ExportMode`，见 §5/§14 |

---

## 17. 未验证项与边界

1. **帧率选项**以技术门禁（G1–G6）实测能力为准，本稿不预先锁定 30fps 为唯一选项。
2. **真实成片规格/缩略图**来自任务快照与 `ExportState.Saved`，非写死；画板中的 128 MB、03:25 等均为演示数据。
3. 宽屏分栏、小屏滚动、字体放大/长文本/长文件名以真机实现后验证为准；画板为规格示意。
4. 本次不修改正式业务代码；`ExportMode` 等标注为「规划」的字段/事件在评审通过并授权后再落地。
