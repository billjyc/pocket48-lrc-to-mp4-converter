# Phase 10.1 · 本地视频导入与素材管理 — UI 设计规范

版本：v1。对应设计文档 [01-design.md](../01-design.md)（已评审通过决策见其 §10）。
本规范覆盖 10.1 全部 UI 状态；不含下载（10.2）、视频图层/预览（10.3）、合成/编码（10.4）。

---

## 1. 交付物与编辑方式

| 文件 | 内容 |
|---|---|
| `01-video-empty.svg` | 工作台 · 视频面板空状态（导入入口） |
| `02-video-inspecting.svg` | 导入中 · Inspecting（骨架 + 圆形指示器） |
| `03-video-copying.svg` | 导入中 · Copying（线性进度 + 磁盘预检 + 取消） |
| `04-video-asset.svg` | 素材卡正常态（元数据 + 更换/移除） |
| `05-video-unavailable.svg` | 素材失效（重新授权/移除） |
| `06-video-range-conflict.svg` | 导出区间越界提示 |
| `07-video-format-warning.svg` | 非 SDR H.264/AAC「合成支持待验证」 |
| `08-video-import-errors.svg` | 导入失败三态：云端未下载 / 磁盘不足 / 无法读取 |
| `09-photo-picker-reference.svg` | 系统 Photo Picker 流程参考（不可定制） |
| `10-components-tokens.svg` | 组件解剖 + 尺寸标注 + 色板 + 字阶 |

**分层结构**：每个 SVG 使用 Inkscape 命名图层（`inkscape:groupmode="layer"`）：
`01-背景与框架 / 02-顶栏与状态栏 / 03-预览监视器 / 04-视频面板 / 05-底部工具栏 / 06-标注（可隐藏）`。

- **Inkscape**：直接打开，图层面板可逐层显隐/编辑；隐藏「标注」层即得纯设计稿。
- **Figma / Sketch**：直接拖入 SVG，图层映射为分组（group），文本为可编辑文本节点，颜色为纯色填充，可继续拆解为组件。
- 所有文字为真实 `<text>` 节点（非轮廓），字体族 `Roboto / Noto Sans SC / PingFang SC`，时间码 `Roboto Mono`。
- 单位：1 SVG 单位 = 1 dp（文字 = sp，fontScale 1.0）。矢量的，任意倍率导出（@2x = 720×1600 px）。

## 2. 画板基准与适配

- 基准 **360×800 dp**（主流 Android 竖屏）；标注画布 760×840，右侧 348 宽为标注列。
- **320 dp 小屏**：面板内容宽 288；素材卡缩略图 96×54 不变，名称/元数据单行省略；操作按钮两列等分 `(W-32-12)/2`。
- **412/428 dp 大屏**：内容区随宽度线性增加，卡片/按钮全宽自适应，字号不变。
- **宽屏 ≥700 dp**：沿用现有工作台双栏（监视器左、参数面板右，见 `EditorWorkspaceScreen` wide 分支），视频面板装配位置不变。
- **字体缩放**：全部字号用 sp；卡片名称 `maxLines=1 + Ellipsis`，元数据行允许换行；按钮高度 `heightIn(min=…)` 随字体增高。
- 横屏/折叠屏不新增布局，走现有 wide 分支。

## 3. 设计令牌（与源码一致）

来源：`ui/theme/WorkspaceTokens.kt`（WorkspaceDark）。**不新增令牌**，浅色主题由现有 `WorkspaceLight` 自动映射。

### 3.1 颜色

| Token | 色值 | 用途 |
|---|---|---|
| surface / background | `#15171B` | 页面背景、顶栏、底部工具栏 |
| surfaceContainer | `#1D2025` | 参数面板 |
| surfaceVariant / High | `#252A30` | 素材卡、入口卡、禁用按钮底 |
| onSurface | `#F5F6F7` | 主文字 |
| onSurfaceVariant | `#9BA3AD` | 次文字、说明、未激活 Tab |
| primary | `#C9F66C` | 主按钮、进度填充、激活 Tab、就绪圆点 |
| onPrimary | `#19210D` | 主按钮文字 |
| primaryContainer | `#344521` | 激活 Tab 胶囊、Tonal 按钮、音轨 Chip |
| onPrimaryContainer | `#F0FFD4` | 胶囊/Tonal/音轨 Chip 文字 |
| secondary | `#82CFFF` | 信息图标、HDR/HEVC Chip 文字 |
| secondaryContainer | `#253846` | 信息横幅、SDR/fps/格式 Chip 底 |
| onSecondaryContainer | `#D1E8F4` | 信息横幅文字 |
| error | `#FF9B9B` | 错误文字、警示图标、「移除」文字 |
| errorContainer | `#56202A` | 错误/越界横幅、「已失效」Chip 底 |
| onErrorContainer | `#FFDADD` | 错误横幅文字 |
| outline | `#6C7682` | 描边按钮 1dp、手势条 |
| outlineVariant | `#353B43` | 分隔线 1dp、进度轨道、骨架 |
| ViewerMatte | `#0E1013` | 监视器背景 |
| ViewerSecondary | `#ADB4BE` | 走带终点时间 |
| （握把） | `#818A95` | 面板把手 34×4（现有硬编码值） |

### 3.2 字阶（WorkspaceTypography）

| 样式 | 字号/行高 | 字重 | 用途 |
|---|---|---|---|
| titleLarge | 22/28 | SemiBold | 面板标题「视频」 |
| titleMedium | 16/24 | SemiBold | 顶栏标题、素材名称、入口标题、状态标题 |
| bodyMedium | 14/20 | Regular | 元数据、错误/说明正文 |
| labelLarge | 14/20 | Medium | 按钮文字 |
| labelMedium | 12/16 | Medium | Tab 文字、Chip、辅助说明 |
| Mono 12 | 12/16 | Regular | 时间码、进度数值、越界数值 |
| Mono 10 | 10/12 | Regular | 缩略图时长徽章 |

### 3.3 形状与间距

- 圆角：small **6**（Chip/缩略图/Tab 胶囊）、medium **8**（卡片/按钮/横幅）、large **20**（参数面板顶角）。
- 间距令牌：8 / 12 / 20 / 24 / 32；面板内容左右 **16**、条目间 **12**、底部 **20**（沿用现有 inspector）。
- 触控：最小 **48×48**；主按钮最小高 **52**（`WorkspaceSpacing.action`）。

## 4. 页面结构与状态流

工作台仅新增第 5 个工具「视频」，位于「样式」与「画面」之间（01-design §10.1）。
Tab 顺序：**样式 / 视频 / 画面 / 时间 / 导出**，等分 72×60，激活胶囊 40×25。

```mermaid
stateDiagram-v2
    [*] --> 空状态01: video == null（含旧草稿）
    空状态01 --> 系统Picker09: PickVideo
    系统Picker09 --> 空状态01: 取消（无副作用）
    系统Picker09 --> Inspecting02: VideoPicked(uri)
    Inspecting02 --> 素材卡04: URI 引用 / 持久授权成功
    Inspecting02 --> Copying03: 不可 seek / 无法持久授权
    Inspecting02 --> 错误08: 云端未下载 / 损坏
    Copying03 --> 素材卡04: 复制成功（原子改名）
    Copying03 --> 空状态01: 取消（清理临时文件）
    Copying03 --> 错误08: 磁盘不足 / 失败（清理）
    素材卡04 --> 系统Picker09: ReplaceVideo / ReauthorizeVideo
    素材卡04 --> 空状态01: RemoveVideo（解绑，副本删除）
    素材卡04 --> 越界06: endUs > 视频时长
    素材卡04 --> 格式07: 非 SDR H.264/AAC
    素材卡04 --> 失效05: verify() == null（含进程重启）
    失效05 --> 系统Picker09: ReauthorizeVideo（sourceId 不变）
    失效05 --> 空状态01: RemoveVideo
```

06 / 07 是素材卡的叠加横幅，非独立页面；可同时出现（越界在上、格式在下，间距 12）。

## 5. 逐屏规格

### 01 空状态
- 入口卡 328×144，`#252A30` 圆角 8；图标 32×24 `#C9F66C`；标题 16/24 SemiBold；说明 14/20 `#9BA3AD`。
- 主按钮「选择视频」328×52 圆角 8；辅助文案 12/16：「不会修改或删除相册原文件 · 取消选择无副作用」。
- 事件：`PickVideo` → `PickVisualMedia.VideoOnly`；取消返回 null 不改变任何状态。

### 02 Inspecting（videoLoading=true, progress=Inspecting）
- 骨架卡 328×96：缩略图位 96×54 `#353B43`，文本条 168×14 / 120×10 / 84×10（`#353B43`/`#2F353C`）圆角 4。
- 圆形指示器 Ø20 描边 3 `#C9F66C`；标题「正在读取视频信息…」16 SemiBold；说明 14。
- 按钮禁用：底 `#252A30` 文字 `#9BA3AD`「导入中…」。此阶段短耗时，不提供取消。

### 03 Copying（progress=Copying(copied,total)）
- 进度卡 328×180 内边距 12：文件名 14 Medium；说明 12「无法直接引用该视频，正在创建本地副本」。
- 线性进度 304×4：轨道 `#353B43`、填充 `#C9F66C`；数值 Mono 12 左「1.2 GB / 3.6 GB」、右「34%」`#C9F66C`。
- 预检说明 12：「已预检磁盘空间：需 3.6 GB · 可用 21 GB」「取消或失败会自动清理临时文件」。
- 描边按钮「取消复制」328×48 → `CancelVideoImport`；取消传播 `CancellationException` 并清理临时文件。

### 04 素材卡（正常）
- 卡 328×118 内边距 12；缩略图 96×54 圆角 6（源图最长边 ≤320px JPEG）；时长徽章 38×16 黑 65% Mono 10。
- 名称 16/24 SemiBold 单行省略；元数据 14/20 `#9BA3AD`「1920×1080 · 03:25 · 128 MB」（旋转后宽高）。
- Chips h24 圆角 6 间距 8：音轨（`#344521/#F0FFD4`，无音轨为「无音轨」灰 Chip）、SDR/HDR、fps（VFR 显示「约 30 fps」）。
- 就绪行：圆点 Ø8 `#C9F66C` + 12 号说明（引用/副本两种文案）。
- 操作：Tonal「更换视频」158×48 + 描边「移除」158×48（文字 `#FF9B9B`），列间距 12。
- 辅助 12：「移除仅解除引用，不会删除相册原文件」。

### 05 失效
- 缩略图占位 `#353B43` + 断链图标；Chip「已失效」`#56202A/#FFDADD`；元数据降为 `#6C7682`（仅失效态）。
- 错误正文 14/20 `#FF9B9B` 两行；主按钮「重新授权」158×52 + 描边「移除」158×52。
- 重新授权：重走 Picker，`sourceId` 不变，指纹/版本重算；成功后回到 04 并重新校验区间。

### 06 区间越界（videoRangeConflict=true）
- 横幅 328×100 `#56202A` 圆角 8：警示图标描边 `#FF9B9B`；标题 14 SemiBold `#FFDADD`；数值行 Mono 12。
- 文字按钮「调整时间区间 →」14 Medium `#FF9B9B` → 切换到底部「时间」工具。
- 不自动修改区间/时长语义；更换、重新授权后重新校验；移除后本提示消失（回归 LRC 时长语义）。

### 07 格式待验证
- Chips：HDR10 / HEVC（`#253846`，文字 `#82CFFF`）。
- 信息横幅 328×72 `#253846`（非错误色）：「当前格式的合成支持待验证」14 SemiBold `#D1E8F4` + 12 号说明。
- 允许导入、不阻断、不转码；操作与 04 一致。

### 08 导入失败（三态）
- 横幅 328×128 `#56202A`：标题 14 SemiBold `#FFDADD` + 正文 12 `#FFDADD`；按钮 h48。
- 云端未下载：「视频尚未下载到本地」→「重新选择视频」；磁盘不足：「存储空间不足」（展示需求/可用量）→「重试」（重新预检）；无法读取：「无法读取该视频」→「重新选择视频」。
- 共同约束：失败不登记半成品；`videoError` 可被下一次操作清除。

### 09 系统 Photo Picker
- 系统组件，颜色/布局随系统，仅作流程参考；`VideoOnly` 单选，选中即返回 `content://` URI。
- 无需 `READ_MEDIA_VIDEO` 权限；SAF 场景尝试 `takePersistableUriPermission`。

## 6. 动效

| 场景 | 规格 |
|---|---|
| 面板状态切换（空↔加载↔卡片） | `Crossfade` 150ms（M3 motion easing standard）；沿用 `SaveableStateProvider`，不重建滚动位置 |
| Inspecting 指示器 | M3 CircularProgressIndicator 默认旋转（Ø20 描边 3） |
| 骨架屏 | 静态骨架即可；如加 shimmer：alpha 0.6↔1.0，1200ms 循环，reduced-motion 时关闭 |
| 复制进度 | 填充宽度 `animateFloatAsState` 200ms 线性；数值单调递增，禁止回退 |
| 横幅出现/消失 | `expandVertically + fadeIn` 150ms / 收起 120ms |
| Tab 切换 | 沿用现状（无动画，胶囊即时切换） |
| 移除后 | 面板 Crossfade 回空状态；不弹 Toast（辅助文案已说明语义） |

系统「减弱动画」设置开启时：关闭 shimmer 与进度插值，保留状态即时切换。

## 7. 可访问性（实测对比度，WCAG AA）

| 组合 | 对比度 | 结论 |
|---|---|---|
| 主文字 #F5F6F7 / 面板 #1D2025 | 15.10:1 | PASS |
| 次文字 #9BA3AD / 面板 #1D2025 | 6.41:1 | PASS |
| 次文字 #9BA3AD / 卡片 #252A30 | 5.67:1 | PASS |
| 主按钮 #19210D / #C9F66C | 13.35:1 | PASS |
| Tonal #F0FFD4 / #344521 | 9.88:1 | PASS |
| 错误文字 #FF9B9B / #1D2025 | 8.10:1 | PASS |
| 错误横幅 #FFDADD / #56202A | 9.98:1 | PASS |
| 信息横幅 #D1E8F4 / #253846 | 9.56:1 | PASS |
| 信息强调 #82CFFF / #253846 | 7.11:1 | PASS |
| 激活 Tab #C9F66C / #344521 | 8.36:1 | PASS |
| 走带次级 #ADB4BE / #0E1013 | 9.12:1 | PASS |

- 失效态元数据 `#6C7682` 与禁用按钮为**非活动/禁用元素**，不适用 4.5:1 要求；关键信息（失效原因、操作）均用达标色。
- 触控目标全部 ≥48dp；Chip 为纯展示不可点击，不设触控目标。
- 语义要求（Compose 实现时）：
  - 视频 Tab：`Role.Tab + selected`，沿用 `selectableGroup`。
  - 缩略图：`contentDescription = "视频缩略图：<名称>，时长 03:25"`；时长徽章并入描述，不单独朗读。
  - 进度：`stateDescription = "已复制 34%"`；取消按钮独立可聚焦。
  - 错误/警示横幅：`liveRegion = Polite`，出现时朗读一次。
  - 「移除」按钮 `contentDescription = "移除视频引用，不会删除相册原文件"`。
- 字号全部 sp，200% 字体缩放下按钮/卡片高度自适应，名称省略不截断操作。

## 8. 开发对接映射

| 设计元素 | UI State / 事件（01-design §5.3） |
|---|---|
| 01 空状态 | `video == null && !videoLoading` → `PickVideo` |
| 02 Inspecting | `videoLoading && videoProgress is Inspecting` |
| 03 Copying | `videoProgress is Copying(copied,total)` → `CancelVideoImport` |
| 04 素材卡 | `video != null`（access=Uri/File）→ `ReplaceVideo` / `RemoveVideo` |
| 05 失效 | `video.access == Unavailable`（verify 失败）→ `ReauthorizeVideo` / `RemoveVideo` |
| 06 越界横幅 | `videoRangeConflict == true` |
| 07 格式横幅 | `metadata.hdr || videoMime != "video/avc" || audioMime ∉ {null,"audio/mp4a-latm"}` |
| 08 错误横幅 | `videoError != null`（云端未下载/磁盘不足/损坏三类文案） |
| Picker | `EditorScreen` 新增 `PickVisualMedia.VideoOnly` launcher → `VideoPicked(uri)` |

建议新增 strings key（`res/values/editor_workspace_strings.xml` 同风格）：
`workbench_video`（视频）、`video_import_title`、`video_import_action`、`video_import_privacy`、`video_inspecting`、`video_copying_title`、`video_copying_reason`、`video_copy_cancel`、`video_ready_uri` / `video_ready_file`、`video_replace`、`video_remove`、`video_remove_hint`、`video_unavailable_chip`、`video_unavailable_reason`、`video_reauthorize`、`video_range_conflict_title`、`video_range_conflict_detail`、`video_range_adjust`、`video_format_pending`、`video_format_pending_detail`、`video_err_cloud`、`video_err_disk`、`video_err_unreadable`、`video_chip_no_audio`、`video_chip_vfr`。

装配位置：`EditorTool` 枚举在 `Style` 后插入 `Video`；面板内容新建 `VideoAssetPanel.kt`，复用 `WorkspacePrimaryButton` / `WorkspaceMessage` / `MaterialTheme` 令牌，不新增依赖。

## 9. 边界与未验证项

- 本设计不含：下载入口、视频图层预览、合成/导出参数变化、音频提取/OSS/AI。
- 浅色主题为令牌自动映射结果，未单独出稿；如需浅色高保真稿另行确认。
- Photo Picker 跨重启 URI 持久性存在 OEM 差异（01-design §11），失效态（05）为其兜底 UI，需真机验证。
- 骨架 shimmer、横幅动效为设计建议值，实现时以 M3 默认与现有工作台一致性为准。
- SVG 中缩略图为示意占位（绿色帧 + 播放符），实际为用户视频真实缩略图。
