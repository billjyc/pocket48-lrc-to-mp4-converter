# Phase 10.3 单视频图层、模板与同步预览 · 高保真设计规范

> 状态：**设计交付物，未实现任何代码**。本文档与 12 张 SVG 画板是 Phase 10.3 的 UI 权威视觉依据。
> 功能权威依据：`docs/optimization/phase-10.3/01-design.md`（281 行，12 章）。
> 令牌唯一来源：`app/src/main/java/com/pockt48/lrc_to_cc_video/ui/theme/WorkspaceTokens.kt`。
> 画板基准与图层约定完全沿用 Phase 10.1（`docs/optimization/phase-10.1/design/`），不新增令牌、不新增 EditorTool 项。

---

## 1. 交付物与编辑方式

### 1.1 交付物清单（13 个文件）

| 文件 | 用途 |
| --- | --- |
| `00-design-spec.md` | 本规范：基准、令牌、逐屏规格、动效、可访问性实测、开发映射、边界 |
| `01-video-layer-main.svg` | 视频图层编辑主态：监视器三层叠加（背景 + 蓝色视频框 + 绿色弹幕框）、素材卡、区域入口、Fit/Crop 分段、保留原声开关 |
| `02-region-dragging.svg` | 区域拖拽/缩放中：8 把手、对齐辅助线、实时归一化数值气泡、MIN_SIDE=0.02 边界提示 |
| `03-fit-vs-crop.svg` | Fit 与 Crop 并列对比：同一 9:16 素材在横画布中的留边/裁切呈现与比例公式 |
| `04-region-precise.svg` | 区域精确数值：left/top/right/bottom 百分比输入、越界校验、重置、非法时应用禁用 |
| `05-audio-toggle.svg` | 原声开关三形态：开启 / 关闭 / 无音轨禁用（含禁用原因文案） |
| `06-time-sync.svg` | 时间范围与同步（既有 Time 面板）：视频时长基准、LRC 偏移、±0.1s/±1s 步进（本期新增）、精确输入 |
| `07-transport.svg` | 播放/暂停/seek 传输条三态：异步 seek 按最新请求生效、暂停立即恢复弹幕上下文 |
| `08-range-conflict.svg` | 区间越界双向提示：起点 ≥ 视频时长 / 终点 > 视频时长，提前结束按原规则保留留言 |
| `09-asset-unavailable.svg` | 素材缺失/相册权限丢失：占位态、重新授权、更换、移除，预览回退纯弹幕模拟时钟 |
| `10-export-disabled.svg` | 合成导出入口禁用态：明示待 Phase 10.4；纯弹幕导出仍可用的边界区分 |
| `11-template-save-apply.svg` | 模板保存与应用：区域 + 适配模式 + 可选默认原声；不绑定 URI/偏移/区间；应用不清素材 |
| `12-components-tokens.svg` | 组件与令牌规格总表 + 12 屏状态流转图 |

### 1.2 编辑方式

- 每张 SVG 含 6 个 Inkscape 命名图层，顺序与 id 固定：
  `01-背景与框架 layer-bg` → `02-顶栏与状态栏 layer-topbar` → `03-预览监视器 layer-monitor` → `04-视频面板 layer-panel`（06 屏 label 为 `04-时间面板`，id 不变）→ `05-底部工具栏 layer-toolbar` → `06-标注（可隐藏） layer-annot`。
- 在 Inkscape 中可独立隐藏任意图层；隐藏 `layer-annot` 即得纯净界面稿。
- 全部文字为可编辑 `<text>`（未转路径、未嵌位图）；素材画面为矢量示意（深绿底 + 剪影 + 「回放」徽章），落地时替换为真实解码帧。
- 字体串统一 `Roboto, 'Noto Sans SC', 'PingFang SC', 'Microsoft YaHei', sans-serif`；数值用 `'Roboto Mono', 'SF Mono', Menlo, monospace`。
- 每张图含中文 `<title>` 与 `<desc>`；底部工具 Tab 各自成组（`工具Tab-样式/视频/画面/时间/导出`）。

---

## 2. 画板基准与适配

- 画布 `760×840`，底色 `#101216`；手机框 `rect(20,20,360,800) rx20 #15171B stroke #353B43`，即 **360×800dp** 基准位于 (20,20)。
- 手机内容组统一 `<g transform="translate(20,20)">`，内部坐标相对手机框；本文档坐标均为手机框内相对坐标。
- 手机框右侧 x∈[400,740] 为标注列：间距、字号、色值、组件尺寸、状态说明；引导线 `#6C7682` 虚线 2-3 + r2.5 圆点。
- 顶部结构：状态栏高 24；顶栏 y=24 高 64；分隔线 y=88.5；导出按钮 `rect(288,32,64,48) rx8 #C9F66C` 文字 `#19210D`；监视器 `rect(0,89,360,290) #0E1013`。
- 面板：圆角顶 `M0 399 Q0 379 20 379 H340 Q360 379 360 399 V716 H0 Z` 填充 `#1D2025`；拖拽把手 `rect(163,401,34,4) #818A95`；面板标题 22sp SemiBold (16,459)；内容区 x∈[16,344] 宽 328，垂直滚动沿用既有 `verticalScroll`。
- 底部工具栏：分隔线 y=716.5；`rect(0,717,360,83) #15171B`；Tab 胶囊 `rect(x,727,40,25) rx6`，激活 `#344521` + 图标文字 `#C9F66C`，未激活 `#9BA3AD`；标签 12sp y=765；Home 指示条 `rect(126,790,108,4) #6C7682`。
- **宽屏 ≥700dp**：沿用 `EditorWorkspaceScreen.kt:170-177` 的左右分栏（左监视器、右面板），本画板不重复绘制宽屏稿，分栏比例与断点以该实现为准。
- **小屏**：底部工具栏横向滚动沿用 `EditorWorkspaceScreen.kt:333`；面板内容垂直滚动，01 屏即按滚动视口绘制（原声开关行视觉高 32、整行触控 48）。

---

## 3. 设计令牌（唯一来源 WorkspaceTokens.kt，不新增）

### 3.1 颜色（行号为 WorkspaceTokens.kt 实读，全文件共 70 行；配色条目位于 `WorkspaceDark` :59-70 内）

| 令牌 | 色值 | 行号 | 本 phase 用途 |
| --- | --- | --- | --- |
| surface | `#15171B` | :64 | 页面/工具栏底 |
| surfaceContainer | `#1D2025` | :65 | 面板底、背景示意 |
| surfaceVariant | `#252A30` | :66 | 卡片、输入框、禁用底、分段容器 |
| onSurface | `#F5F6F7` | :64 | 主文字 |
| onSurfaceVariant | `#9BA3AD` | :67 | 次文字、未激活 Tab |
| primary | `#C9F66C` | :60 | 主按钮、激活 Tab、**弹幕区域辅助框**、走带填充 |
| onPrimary | `#19210D` | :60 | 主按钮文字、开关开态旋钮 |
| primaryContainer | `#344521` | :61 | Tonal 按钮、分段激活半区、Tab 胶囊 |
| onPrimaryContainer | `#F0FFD4` | :61 | Tonal/分段激活文字 |
| secondary | `#82CFFF` | :62 | **视频区域辅助框**、区域数值强调、对齐辅助线 |
| secondaryContainer | `#253846` | :63 | 数值气泡、信息横幅 |
| onSecondaryContainer | `#D1E8F4` | :63 | 气泡/信息横幅文字 |
| error | `#FF9B9B` | :69 | 校验错误、移除文字 |
| errorContainer | `#56202A` | :69 | 越界横幅、已失效徽章 |
| onErrorContainer | `#FFDADD` | :69 | 错误横幅文字 |
| outline | `#6C7682` | :68 | 输入框描边、开关关态描边、引导线 |
| outlineVariant | `#353B43` | :68 | 分隔线、走带轨道、禁用开关描边 |
| ViewerMatte | `#0E1013` | :42 | 监视器底 |
| ViewerForeground | `#F5F6F7` | :43 | 监视器主文字/图标 |
| ViewerSecondary | `#ADB4BE` | :44 | 走带总时长、画布内提示 |

### 3.2 字阶（WorkspaceTypography，:30-40）

| 令牌 | 字号/行高 | 行号 | 用途 |
| --- | --- | --- | --- |
| titleLarge | 22/28 SemiBold | :34 | 面板标题 |
| titleMedium | 16/24 SemiBold | :35 | 顶栏标题、卡片标题、行标题 |
| bodyLarge | 16/24 | :36 | 行文案 |
| bodyMedium | 14/20 | :37 | 按钮文字、分段文字 |
| labelLarge | 14/20 Medium | :38 | 动作文字（编辑→/调整→） |
| labelMedium | 12/16 Medium | :39 | 次级说明、徽章、Tab 标签 |

数值一律 Roboto Mono：走带时间 12、区域百分比 12、精确输入 20、气泡 11。

### 3.3 形状与间距（WorkspaceShapes，:24-28）

- small 6dp :25（徽章、Tab 胶囊、气泡）；medium 8dp :26（卡片、按钮、输入框、分段）；large 20dp :27（手机框/面板圆角语义）。
- 间距令牌 `WorkspaceSpacing`（:14-22）：small 8 / medium 12 / large 20 / extraLarge 24 / section 32 / action 52 / touch 48。画板间距沿用 10.1 实测：页面边距 16；卡片间距 12；双列按钮间距 12（158+12+158=328）；四列步进间距 8（76×4+8×3=328）；卡片内边距 12。
- 触控目标 ≥48dp（见 §7.2 逐条核对）。

---

## 4. 页面结构与状态流

**所有改动落在既有 Video / Canvas / Time 面板内。`EditorTool` 顺序与数量不变：Style→Video→Canvas→Time→Output（`EditorWorkspaceScreen.kt:74-79`），本期不新增 Tab、不改顺序。**

```
01 视频图层主态（Video 面板）
├─ 区域入口 ─→ 02 区域拖拽/缩放（全屏，先例 SolidRegionScreen）
│               └─ 精确数值 ─→ 04 精确输入 ──（同一 NormalizedRect 双向同步）──┘
│               └─ 完成/返回 ─→ 01
├─ Fit/Crop 分段 ─→ 03 对比语义（即时刷新预览，无独立页面）
├─ 保留原声 ─→ 05 三形态（无音轨→禁用）
├─ 时间 Tab ─→ 06 时间同步（既有 Time 面板）
│               └─ 区间越界 ─→ 08 双向提示 ─ 调整→既有 EndpointDialog ─→ 06
├─ 走带条 ─→ 07 播放/暂停/seek 三态
├─ 素材失效 ─→ 09 占位态 ─ 重新授权/更换→01；移除→纯弹幕回退
├─ 导出 Tab ─→ 10 合成导出禁用（纯弹幕导出仍可用）
└─ 模板 ─→ 11 保存/应用（应用后回 01，素材保留）
12 组件与令牌总表 + 上述状态流转图
```

- 监视器图层顺序恒为 **背景 → 单视频 → 弹幕**；蓝色辅助框（视频）与绿色辅助框（弹幕）仅编辑态显示，**均不导出**。
- 背景图片自带字幕留白保持原样：**不创建字幕图层、选区或额外控件**。
- 无视频/素材失效时回退既有模拟时钟纯弹幕预览（09 屏徽章明示）。

---

## 5. 逐屏规格

### 5.1 `01-video-layer-main.svg` 视频图层主态

- 监视器：16:9 画布示意 `rect(16,109,328,184.5)`；背景层含顶部标题带（高 16%）与底部字幕留白带（高 14%，属背景图本身，无选区）。
- 视频区域：归一化 `(0.03,0.10,0.40,0.94)` → `rect(25.8,127.5,121.4,155)`，蓝框 `#82CFFF` 2dp；Fit 后 9:16 画面 87.2×155 水平居中（x=42.9），两侧露出背景；标签「视频区域」9sp `#82CFFF` (26,124)。
- 弹幕区域：`(0.45,0.18,0.97,0.80)` → `rect(163.6,142.2,170.6,114.4)`，绿框 `#C9F66C` 1.5dp；弹幕文字 8sp 白/黄/蓝示意；标签 (163.6,139)。
- 走带条：播放中显示暂停图标 (20..32,347..363)；当前时间 Mono 12 (48,359)；轨道 `rect(96,353,150,4) rx2 #353B43`，填充 `#C9F66C`，旋钮 r7；总时长 `#ADB4BE` (254,359)；全屏图标 316..334。
- Video 面板（内容区 328 宽）：
  - 素材卡 `rect(16,467,328,84) rx8 #252A30`（紧凑 variant，10.1 为 118 高）：缩略图 96×54 (28,479)，时长徽章 38×16 黑 65%；文件名 16sp (136,495)；元数据 12sp (136,515)；「更换视频」14sp `#F0FFD4` (136,541)、「移除」14sp `#FF9B9B` (216,541)，文字按钮触控区外扩至 ≥48dp。
  - 区域入口行 `rect(16,563,328,48) rx8`：标题 16sp (28,592)，当前值 Mono 12 `#82CFFF` (160,592)，「编辑 →」14sp `#C9F66C` 右对齐 332。
  - Fit/Crop 分段 `rect(16,623,328,48) rx8 #252A30`，激活半区 `#344521`/`#F0FFD4`，文案「完整显示 Fit」「裁剪填满 Crop」。
  - 原声行：视觉高 32（y683..715，滚动视口内），标题 16sp (16,704)，副文案 12sp (120,704)，Switch 52×32 (292,683) 开态；整行触控 ≥48dp。
- 顶栏导出按钮为既有纯弹幕导出能力；合成导出边界见 10 屏。

### 5.2 `02-region-dragging.svg` 区域拖拽/缩放中

- 全屏区域编辑页（先例 SolidRegionScreen）：顶栏标题「视频展示区域」，右侧「完成」64×48 Primary；**无底部工具 Tab**（toolbar 层仅 Home 指示条）。
- 画布区 y89..600 `#0E1013`；9:16 源适配 287.4×511 (36.3,89)。
- 当前区域 `(0.10,0.20,0.62,0.72)` → `rect(65,191.2,149.5,265.7)` 蓝框 2dp；拖拽前幽灵框虚线 `#82CFFF` 45%（137.9×244.2）。
- 把手 8 个（四角 + 四边中点）：黑环 r6 + 白点 r4（`TemplateRegionCanvas.kt:170-174`），命中半径 24dp（:93 传入，`closestHandle` 定义 :183-188）；拖拽中把手外显白色光环 r13 + 方向箭头。
- 对齐辅助线：源中心十字虚线 `#82CFFF` 1dp 4-4；接近时显示并轻吸附；**不导出**。
- 数值气泡 `rect(226,400,120,44) rx6 #253846`：上行 Mono 11 `#D1E8F4`「右 0.62 · 下 0.72」，下行 Mono 11 `#82CFFF`「52% × 52%」，跟随把手。
- MIN_SIDE 提示 11sp `#ADB4BE` (16,592)：「最小边长 2%（MIN_SIDE=0.02）· 到达边界自动钳制」。
- 底部操作区 y600..716：手势说明 12sp (16,628)；「精确数值」Outlined 158×48 (16,640)、「重置为全屏」Tonal 158×48 (186,640)；写回说明 11sp (16,708)。
- 手势复用 `RegionCanvas(sourceWidth, sourceHeight, bitmap, background, region, description, onRegion, modifier, browse, resetZoom)`（`TemplateRegionCanvas.kt:64`），手势 :83-145、绘制 :146-175。

### 5.3 `03-fit-vs-crop.svg` Fit 与 Crop 对比

- 监视器内上下两块 16:9 画布 213×120 (73,106) 与 (73,250)，蓝框 1.5dp 表示区域=画布全域；本屏为对比图，走带条省略。
- Fit：`scale=min(rw/vw, rh/vh)`，9:16 画面 67.5×120 水平居中 (145.8,106)，两侧留边各 72.75 透出背景，「留边」9sp 标注。
- Crop：`scale=max(rw/vw, rh/vh)`，画面填满 213×120，上下裁切边界以虚线 (y244/y375) + 「裁切」9sp `#82CFFF` 标注；裁切只影响显示，不改源文件。
- 面板：Fit/Crop 分段 (16,467,328,48)；公式卡 `rect(16,527,328,104) rx8`：两行公式 12sp、示例行 12sp `#9BA3AD`、结果行 12sp `#82CFFF`「Fit 宽 ≈ 607.5px（仅示例，不硬编码）」；说明两行 12sp (16,655/673)。
- **607.5px 仅为需求示例（9:16 @ 1920×1080），代码不得硬编码**；实际按输出分辨率与区域动态计算（`PictureBounds.fit`，`NormalizedRect.kt:70`）。

### 5.4 `04-region-precise.svg` 区域精确数值

- 监视器：主态画布 + 蓝框 + 8 把手（静态展示），走带暂停 00:00。
- 面板标题「视频展示区域」22sp，右侧副标「百分比输入」12sp。
- 输入 2×2 网格：158×64 rx8 `#252A30`，位置 (16,467)(186,467)(16,543)(186,543)；标签 12sp、数值 Mono 20、单位 % 14sp 右对齐。
- UI 百分比 0–100 ↔ 内部归一化 0..1（÷100）；模型 `NormalizedRect(left,top,right,bottom)`（`NormalizedRect.kt:6`），`fromEdges` 校验。
- 校验：① 各值 ∈[0,100]；② right>left 且 bottom>top；③ 宽/高 ≥2%（MIN_SIDE=0.02f，:29-32）。示例错误态：right=102.0，描边与数值 `#FF9B9B`，文案 12sp (16,627)。
- 非法时「应用」禁用（`#252A30/#9BA3AD`）；「重置为全屏」Tonal → (0,0,1,1)。按钮 158×48 (16/186,660)。
- 合法输入即时映射监视器蓝框；非法输入保留上一次合法区域（规划）。

### 5.5 `05-audio-toggle.svg` 原声开关三形态

- 三张卡片 328×72 rx8，y467/551/635，间距 12；整行可点 ≥48dp。
- 开启：轨道 `#C9F66C` rx16，旋钮 `#19210D` r12 右置；「预览与成片均保留素材原声」。
- 关闭：轨道 `#252A30` 描边 `#6C7682` 1.5dp，旋钮 `#9BA3AD` r10 左置；「静音预览；成片无音轨」。
- 禁用（无音轨）：轨道描边 `#353B43`，旋钮 `#6C7682`；标题 `#9BA3AD` + 灰徽章「无音轨」；原因文案 12sp「素材无音轨，无法保留原声」。
- 预览音量用 `Player.setVolume(1f/0f)` 稳定 API（规划），切换时不重建播放器。
- 默认开启（U6 待产品确认）；hasAudio 由素材探测得出，探测中显示「检测中…」并禁用。

### 5.6 `06-time-sync.svg` 时间范围与同步（04-时间面板）

- 面板标题「时间」，副标「以视频时长为基准」；底部 Tab 激活「时间」。
- 区间行 `rect(16,467,328,48)`：「导出区间」16sp + Mono 12「12:30 – 18:00」+「调整」14sp `#C9F66C`（走既有 EndpointDialog / ExportRangeControls）。
- 偏移标签 14sp (16,545)「留言偏移（正 = 弹幕延后）」+ 蓝徽章「本期新增步进」(240,531,104,22)。
- 偏移输入卡 `rect(16,559,328,48)`：Mono 20「+2.5」+ 单位「秒」；沿用既有 `TimingField` 文本输入与 `offsetInput/offsetError` 状态。
- **±0.1s/±1s 步进按钮：现有 Phase 9 源码中不存在，属本期新增小控件**。4×(76×48) Outlined，x16/100/184/268 y619，间距 8；点击一次 ±0.1s 或 ±1s，长按不连发；与文本输入写同一状态。
- 说明两行 12sp (16,687/705)：偏移只应用一次（时间线平移）不重复叠加；区间外留言按既有 Phase 9 规则处理。
- 同步试听沿用既有「同步」行（`updateClip(null)` + `replay()`）；不另造第二套时间轴。

### 5.7 `07-transport.svg` 播放/暂停/seek

- 监视器主态播放中；面板三张状态卡 328×64 rx8，y467/543/619：
  - 播放中：位置=播放器真实时钟（规划 `RunVideoPlayback`，节拍沿用 `EditorPlayback.kt:88-101` 的 `withFrameNanos`（循环体 :92-99）），逐帧同步弹幕。
  - 已暂停：立即按当前位置恢复弹幕上下文（`rememberMonitorFrame` 按 timeUs 重绘），不丢帧、不销毁播放器。
  - 拖动 seek 中：UI 先显示请求位置（乐观更新），`player.seekTo` 异步、连续拖动只按最新请求生效；松手后以实际位置收敛。旋钮 r9 + 光环 r14。
- 到达 exportEndUs 自动暂停，不循环；重播从区间起点（既有 replay 语义）。
- 有视频图层时不得用模拟时钟冒充真实位置；无视频才回退 simulate。

### 5.8 `08-range-conflict.svg` 区间越界双向提示

- 双向条件独立判定（01-design）：① `startUs ≥ videoDurationUs`；② `endUs > videoDurationUs`。图中两者同时出现。
- 横幅 328×56 rx8 `#56202A` 文字 `#FFDADD`，y563/631：标题 14sp SemiBold + 说明 12sp + 「调整 →」12sp 右对齐（打开既有 EndpointDialog）。
  - ①「起点超出视频时长」「起点 04:00 ≥ 视频时长 03:25，无法播放」→ 走带禁用，不伪造位置、不静默钳制。
  - ②「终点超出视频时长」「终点 04:10 > 03:25，播放将提前结束」→ 提前结束按原规则，超出部分留言保留在时间线不截断。
- 底部说明 11sp (16,705)：留言提前结束按原规则保留；留言早于区间起点按既有 ExportClip 规则裁剪，不额外提示；`hasCommentsBeyondDuration` 既有提示保留。
- 素材卡元数据行显示「视频时长 03:25 · 区间 04:00 – 04:10」；走带停在 03:25/03:25。

### 5.9 `09-asset-unavailable.svg` 素材缺失/权限丢失

- 触发：content URI 授权失效 / 文件被删除 / 探测失败（沿用 10.1 失效判定）。
- 监视器：仅背景 + 弹幕（无蓝框），灰徽章「纯弹幕预览 · 模拟时钟」(16,300,190,22)；不得用旧帧/黑帧冒充画面。
- 占位卡 328×96 (16,467)：断链图标 96×54 虚线框 + 红叉；徽章「已失效」`#56202A/#FFDADD` (28,537,62,22)；保留原文件名 16sp；原因 12sp「相册授权失效或文件已被删除」；恢复提示 12sp。
- 操作：「重新授权」Primary 328×52 (16,575)（调起系统 Photo Picker，不仿造选择器）；「更换视频」Tonal 158×48 + 「移除」Outlined 危险文字 158×48 (y639)。
- 移除只清视频图层，背景/弹幕/草稿保留；纯弹幕导出仍走既有管线；进程重建后按持久化 URI 重新校验（10.1 机制）。

### 5.10 `10-export-disabled.svg` 合成导出禁用

- 顶栏「导出」禁用：`#252A30/#9BA3AD`（更多按钮同灰）。
- 信息横幅 328×64 rx8 `#253846/#D1E8F4` (16,467)：「视频合成导出将在 Phase 10.4 提供」「当前可预览合成效果，但尚不能导出成片」。
- 「合成导出（待 10.4）」禁用按钮 328×52 (16,543)：不可点击、无水波纹、可聚焦朗读原因。
- 分隔线 y615；「纯弹幕导出（不含视频图层）」14sp SemiBold (16,639)；「导出纯弹幕视频」Primary 328×52 (16,651)，仅背景 + 弹幕走既有 ExportService 管线。
- 监视器灰徽章「预览 ≠ 可导出」(16,300,130,22)；分辨率/帧率选择沿用既有 OutputTool；10.4 验收通过前不得出现可点击空壳。

### 5.11 `11-template-save-apply.svg` 模板保存与应用

- 保存卡 328×132 (16,467)：标题 16sp；名称输入 200×36 (28,503) `#1D2025` 描边 `#6C7682`（整行触控 ≥48dp）；「保存」Primary 96×48 (236,497)。
- 摘要 Chips h22 y551：区域 37%×84%（蓝）/ Fit（绿）/ 原声开（绿）；说明 11sp「不保存：素材 URI · 时间偏移 · 导出区间」。
- **模板内容 = 视频展示区域 + Fit/Crop + 可选默认原声开关；不绑定 URI/偏移/区间**（`CustomTemplateStore` encode/decode 增量，字段由 VideoStyle 携带；规划新增，尚未实现）。
- 应用前后双卡 158×72 y635，箭头 `#C9F66C`：应用前「素材 A · 旧区域 / Crop · 原声关」→ 应用后「素材 A 保留 / 新区域 · Fit · 原声开」。**应用模板不清除当前素材**、不重置偏移与区间；素材无音轨时原声项保持禁用。
- 旧模板无视频字段时按缺省不变更；不破坏已有模板/草稿/历史作品。

### 5.12 `12-components-tokens.svg` 组件与令牌总表

- 监视器区：A 辅助框规格（蓝框 2dp + 8 把手 / 绿框 1.5dp / 对齐虚线 1dp 4-4 / 数值气泡）；B 走带三态图标 + seek 传输条。
- 面板区：Fit/Crop 分段、原声开关三态、±步进四按钮、禁用/Primary 按钮样例；底部注明「全部令牌取自 WorkspaceTokens.kt · 不新增令牌」。
- 标注列：颜色令牌 20 项行号索引、字阶/形状/触控摘要、12 屏状态流转图（根节点 01，双列分支 02/04/03/05 与 06/08/07/09，底排 10/11）。

---

## 6. 动效

| 场景 | 时长 | 缓动 | 说明 |
| --- | --- | --- | --- |
| Fit/Crop 切换 | 200ms | FastOutSlowIn | 画面缩放/位移过渡，区域框不动 |
| 区域把手拖拽 | 实时 | 无（跟手） | 数值气泡实时刷新，无延迟动画 |
| 把手吸附 | 120ms | LinearOutSlowIn | 接近源中心/边线时轻吸附 + 辅助线淡入 |
| 辅助线显隐 | 100ms | Linear | 淡入淡出，不闪烁 |
| seek 旋钮 | 拖动实时 / 松手 150ms | Decelerate | 拖动跟手；松手后向播放器实际位置收敛 |
| seek 光环 | 拖动中常驻 | — | r14 光环表示请求未收敛 |
| 播放/暂停图标 | 150ms | FastOutSlowIn | 三角↔双杠形变 |
| 开关切换 | 150ms | FastOutSlowIn | 旋钮位移 + 轨道颜色过渡 |
| 越界横幅出现 | 200ms | Decelerate | 高度展开 + 淡入；消失 150ms |
| 面板/Tab 切换 | 沿用既有 | 沿用既有 | 不新增导航动效 |

- 所有动效仅预览态；辅助框、辅助线、气泡、光环**不参与导出渲染**。
- 尊重系统「减少动画」设置时退化为瞬时切换。

## 7. 可访问性（实测）

### 7.1 WCAG 对比度（临时 Python 脚本 `/tmp/wcag103.py` 实际计算，非估算）

正文 ≥4.5:1，大字/非文本 ≥3:1。全部 26 组 PASS：

| 前景 / 背景 | 实测 | 要求 | 结果 |
| --- | --- | --- | --- |
| #F5F6F7 / #1D2025 面板主文字 | 15.10:1 | 4.5 | PASS |
| #9BA3AD / #1D2025 面板次文字 | 6.41:1 | 4.5 | PASS |
| #9BA3AD / #252A30 卡片次文字 | 5.67:1 | 4.5 | PASS |
| #F5F6F7 / #252A30 卡片主文字 | 13.36:1 | 4.5 | PASS |
| #F5F6F7 / #15171B 页面主文字 | 16.58:1 | 4.5 | PASS |
| #9BA3AD / #15171B 页面次文字 | 7.04:1 | 4.5 | PASS |
| #19210D / #C9F66C 主按钮 | 13.35:1 | 4.5 | PASS |
| #F0FFD4 / #344521 Tonal/分段激活 | 9.88:1 | 4.5 | PASS |
| #C9F66C / #344521 激活 Tab | 8.36:1 | 4.5 | PASS |
| #FF9B9B / #1D2025 错误文字 | 8.10:1 | 4.5 | PASS |
| #FF9B9B / #252A30 卡片危险文字 | 7.17:1 | 4.5 | PASS |
| #FFDADD / #56202A 错误横幅 | 9.98:1 | 4.5 | PASS |
| #D1E8F4 / #253846 信息横幅/气泡 | 9.56:1 | 4.5 | PASS |
| #82CFFF / #253846 气泡强调 | 7.11:1 | 4.5 | PASS |
| #82CFFF / #1D2025 区域数值 | 9.58:1 | 4.5 | PASS |
| #C9F66C / #1D2025 动作文字 | 13.13:1 | 4.5 | PASS |
| #F5F6F7 / #0E1013 监视器主文字 | 17.61:1 | 4.5 | PASS |
| #ADB4BE / #0E1013 走带次级 | 9.12:1 | 4.5 | PASS |
| **#82CFFF 蓝辅助框 / #0E1013 深底** | **11.18:1** | 3（非文本） | PASS |
| **#C9F66C 绿辅助框 / #0E1013 深底** | **15.32:1** | 3（非文本） | PASS |
| #82CFFF / #2B3A2E 视频画面底 | 7.05:1 | 3（非文本） | PASS |
| #C9F66C / #2B3A2E 视频画面底 | 9.66:1 | 3（非文本） | PASS |
| #FFFFFF 把手 / #000000 黑环 | 21.00:1 | 3（非文本） | PASS |
| #9BA3AD / #252A30 关态旋钮 | 5.67:1 | 3（非文本） | PASS |
| #19210D / #C9F66C 开态旋钮 | 13.35:1 | 3（非文本） | PASS |
| #9BA3AD / #252A30 禁用文字 | 5.67:1 | 禁用豁免 | 参考达标 |

蓝/绿辅助框在深底与视频画面底上均 ≥3:1，且蓝绿色相差明显（色相分离），不依赖单一颜色传达语义（另有文字标签「视频区域/弹幕区域」）。

### 7.2 触控目标 ≥48dp 逐条核对

| 元素 | 视觉尺寸 | 触控处理 | 结论 |
| --- | --- | --- | --- |
| 顶栏导出/完成 | 64×48 | 原样 | ≥48 |
| 顶栏返回 | 图标 12×20 | 命中区外扩 48×48 | ≥48 |
| 底部 Tab | 胶囊 40×25 | Tab 项整列 72×83 | ≥48 |
| 播放/暂停 | 图标 16×16 | 按钮命中 48×48 | ≥48 |
| 走带滑条 | 轨道 150×4 | 整行高 ≥48，旋钮命中外扩 | ≥48 |
| 素材卡 更换/移除 | 文字高 20 | 命中区外扩至 48 高 | ≥48（设计要求） |
| 区域入口行 | 328×48 | 原样 | ≥48 |
| Fit/Crop 分段 | 328×48（半区 164×48） | 原样 | ≥48 |
| 原声开关行 | 开关 52×32 | 整行 328×48 | ≥48 |
| ±0.1s/±1s 步进 | 76×48 | 原样 | ≥48 |
| 精确输入框 | 158×64 | 原样 | ≥48 |
| 重置/应用/精确数值 | 158×48 | 原样 | ≥48 |
| 重新授权 | 328×52 | 原样 | ≥48 |
| 更换/移除（09 屏） | 158×48 | 原样 | ≥48 |
| 模板保存 | 96×48 | 原样 | ≥48 |
| 区域把手 | 白点 r4 | 命中半径 24dp（直径 48，RegionCanvas :93 / closestHandle :183-188） | ≥48 |
| 越界横幅「调整 →」 | 文字 | 整条横幅可点 328×56 | ≥48 |

## 8. 开发对接映射（设计规划，尚未实现）

源码路径前缀 `SRC = app/src/main/java/com/pockt48/lrc_to_cc_video`；以下「现状」行号均为实读核实。

### 8.1 Composable 落点

| 画板元素 | 契约 / 组件 | 现状 |
| --- | --- | --- |
| 01/07 监视器真实时钟 | 规划 `VideoPlayer` 抽象（01-design §5.2）+ `RunVideoPlayback`（01-design §4.5） | 未实现；节拍复用 `EditorPlayback.kt:88-101`（循环体 :92-99） |
| 01 三层叠加 | `VideoStyle` 视频图层字段增量（videoRegion/videoFitMode/videoKeepAudio，01-design §3.5/§5.1） | 未实现；在既有 VideoStyle 上扩展 |
| 01 面板扩展 | `SRC/ui/editor/VideoAssetPanel.kt:59` VideoAssetPanel（内部组件 :144 VideoImportCard、:204 VideoCard、:341 VideoRangeBanner、:363 VideoFormatBanner） | 已存在；Fit/Crop 分段、原声行、区域入口行为面板内新增 |
| 02/04 区域模型 | `NormalizedRect`（:6）、MIN_SIDE=0.02f（:29-32）、`RegionHandle`（:43） | 已存在，直接复用 |
| 02 手势画布 | `RegionCanvas(sourceWidth, sourceHeight, bitmap, background, region, description, onRegion, modifier, browse, resetZoom)`（`TemplateRegionCanvas.kt:64`，手势 :83-145、绘制 :146-175）；全屏页先例 `SolidRegionScreen.kt:70-73` | 已存在，视频区域手势直接复用；新增 `VideoRegionScreen`（规划） |
| 03 Fit 计算 | `PictureBounds`（:48）transform :57 / project :64 / fit :70；`PixelBounds` :80 | fit 已存在；Crop 语义（`videoContentBounds`）为规划增量 |
| 05 原声预览 | `Player.setVolume(1f/0f)` 稳定 API | 规划接入；切换音量不重建播放器 |
| 06 偏移/区间 | 既有 `TimingField`（`CommentTextControls.kt:38`）、`OffsetChanged`（`EditorUiState.kt:109`）、TimeTool/SyncTool（`EditorToolPanels.kt:138-146/:149-168`）、ExportRangeControls/EndpointDialog（`ExportRangeControls.kt:58/:238`） | 已存在；**±0.1s/±1s 步进为本期新增小控件** |
| 07 走带条 | 既有 `WorkspaceTransport`（`EditorWorkspaceScreen.kt:309`）+ `EditorPlayback` 本地控制（toggle :57 / seek :37 / seekFraction :42） | 已存在；视频模式位置改读播放器（规划） |
| 08 越界判定 | startUs/endUs 与 videoDurationUs 双向比较（01-design §3.3） | 现状仅单向 endUs 判定（`EditorViewModel.kt:668-669`）；双向为规划增量 |
| 09 失效回退 | 10.1 素材探测/持久化 URI 校验机制（`VideoAssetPanel.kt:85-100` 重新授权/移除既有） | 沿用，不新增检测 |
| 10 导出边界 | 既有 ExportService 纯弹幕管线；`OutputTool`（`EditorToolPanels.kt:171`）内合成入口禁用 | 合成未实现（待 10.4），入口禁用 |
| 11 模板 | `CustomTemplateStore` encode（:209-223）/decode（:225-247）增量，字段由 VideoStyle 携带 | 未实现；不绑定 URI/偏移/区间；应用走既有 `ApplyTemplate(keepProjectTiming)` |
| 全部面板 | **在既有 Video / Canvas / Time 面板内扩展，不新增 EditorTool 项**（`EditorWorkspaceScreen.kt:74-79` 顺序 Style→Video→Canvas→Time→Output 不变） | 硬约束 |

### 8.2 EditorUiState 字段增量（规划新增，尚未实现）

现有基线（`SRC/ui/editor/EditorUiState.kt` 实读）：`video` :27、`videoLoading` :28、`videoProgress` :29、`videoError` :30、`videoRangeConflict` :31、`videoPick` :32（`VideoPick{Import,Replace,Reauthorize}` :92）、`style` :44、`offsetInput` :45 / `offsetError` :47、`durationMs/durationUs` :56-57、`canExport` :62。本期增量：

| 字段 | 类型 / 缺省 | 用途（画板） | 状态 |
| --- | --- | --- | --- |
| `style.videoRegion` | `NormalizedRect = Full` | 01/02/04 视频区域，随 style 持久化并被模板携带（01-design §5.1） | 规划新增 |
| `style.videoFitMode` | `VideoFitMode = Fit` | 01/03 Fit/Crop 分段 | 规划新增 |
| `style.videoKeepAudio` | `Boolean = true` | 05 原声开关（U6 默认开启待确认） | 规划新增 |
| `videoPlayerStatus` | `VideoPlayerStatus = Idle` | 07/09 播放器状态（Idle/Preparing/Ready/Playing/Paused/Ended/Error，01-design §5.2） | 规划新增 |
| `videoPlayerError` | `String? = null` | 07 播放错误原因 + 重试入口 | 规划新增 |
| `videoSeekRequestUs` | `Long? = null` | 07 异步 seek 乐观位置；收敛后 null（最新请求生效，01-design §5.3） | 规划新增 |
| `compositionExportEnabled` | 派生 `Boolean` | 10 `video != null` 时 false（10.4 交付前）；纯弹幕导出不受影响 | 规划新增 |
| `durationUs` 基准 | 派生属性语义变更 | 06 有可用视频时默认 videoDurationUs；`durationMs>0` 自定义仍优先 | 规划变更（非新字段） |
| `videoRangeConflict` | 既有 :31 语义扩展 | 08 双向越界（startUs≥videoDurationUs 亦冲突） | 规划变更（非新字段） |
| 区域百分比输入临时态 | 面板局部 `rememberSaveable` | 04 四个百分比字符串 + 校验错误标志；先例 SyncTool 自定义偏移局部态（`EditorToolPanels.kt:150`），不强制入 UiState | 设计建议 |

### 8.3 EditorUiEvent 增量（规划新增，尚未实现）

现有命名风格基线（`EditorUiState.kt` 实读）：`ApplyTemplate` :104、`StyleChanged` :105、`ExportRangeChanged` :108、`OffsetChanged` :109、`PickVideo` :115、`VideoPicked` :116、`ReplaceVideo` :117、`RemoveVideo` :118、`ReauthorizeVideo` :119、`CancelVideoImport` :120。

| 事件 / 交互 | 定义 | 对应画板 | 状态 |
| --- | --- | --- | --- |
| `VideoRegionChanged(val region: NormalizedRect)` | 区域写回 → ViewModel 更新 style 并持久化 | 02/04 | 规划新增 |
| `VideoFitModeChanged(val mode: VideoFitMode)` | Fit/Crop 切换 → 更新 style，不重建播放器 | 01/03 | 规划新增 |
| `VideoKeepAudioChanged(val enabled: Boolean)` | 原声切换 → `Player.setVolume`；无音轨禁用时不派发 | 05 | 规划新增 |
| 播放/暂停 | 沿用 `EditorPlayback.toggle()`（:57）本地模式；视频模式由 `RunVideoPlayback` 桥接 player.play/pause，**不新增 UiEvent**（01-design §5.3） | 07 | 复用 |
| seek | 沿用 `playback.seek/seekFraction`（:37/:42）+ `videoSeekRequestUs` 乐观位置；`player.seekTo` 最新请求生效，**不新增 UiEvent** | 07 | 复用 |
| ±0.1s/±1s 步进 | 复用 `OffsetChanged(input)`（:109），与文本输入写同一 `offsetInput` 状态，**不新增 UiEvent** | 06 | 复用 |
| 区间调整 | 复用 `ExportRangeChanged`（:108）+ 既有 EndpointDialog | 06/08 | 复用 |
| 应用模板 | 复用 `ApplyTemplate(style, keepProjectTiming=true)`（:104）保留素材/偏移/区间 | 11 | 复用 |
| 素材失效恢复 | 复用 `ReauthorizeVideo`/`ReplaceVideo`/`RemoveVideo`（:117-119） | 09 | 复用 |

### 8.4 strings key（规划新增，尚未实现）

落点 `app/src/main/res/values/editor_workspace_strings.xml`（现有 `workbench_*` / `video_*` 前缀风格，如 `workbench_style`、`video_range_conflict_title`）。共 34 个新增 key：

- **Fit/Crop 分段（3）**：`video_fit_mode`（分段标题）、`video_fit`（完整显示 Fit）、`video_crop`（裁剪填满 Crop）。
- **原声（5）**：`video_keep_audio`（保留原声）、`video_keep_audio_on_hint`（预览与成片均保留素材原声）、`video_keep_audio_off_hint`（静音预览；成片无音轨）、`video_no_audio_disabled`（素材无音轨，无法保留原声）、`video_audio_detecting`（检测中…）。
- **区域编辑（8）**：`video_region`（视频展示区域）、`video_region_edit`（编辑）、`video_region_precise`（精确数值）、`video_region_reset`（重置为全屏）、`video_region_apply`（应用）、`video_region_invalid`（百分比越界/最小边长校验错误）、`video_region_min_side`（最小边长 2%（MIN_SIDE=0.02）· 到达边界自动钳制）、`video_region_desc`（画布 contentDescription）。
- **步进按钮（4）**：`workbench_offset_step_back_1s`（−1s）、`workbench_offset_step_back_01s`（−0.1s）、`workbench_offset_step_forward_01s`（+0.1s）、`workbench_offset_step_forward_1s`（+1s）。
- **区间越界双向（2）**：`video_range_start_conflict_title`（起点超出视频时长）、`video_range_start_conflict_detail`（起点 %1$s ≥ 视频时长 %2$s，无法播放）；终点方向复用既有 `video_range_conflict_title/detail`。
- **素材缺失/回退（1）**：`video_fallback_simulate`（纯弹幕预览 · 模拟时钟）；重新授权/更换/移除复用既有 `video_unavailable`、`video_unavailable_reason`、`video_reauthorize`、`video_reauthorize_hint`、`video_replace`、`video_remove`。
- **合成导出禁用（6）**：`video_compose_pending_title`（视频合成导出将在 Phase 10.4 提供）、`video_compose_pending_detail`（当前可预览合成效果，但尚不能导出成片）、`video_compose_disabled`（合成导出（待 10.4））、`video_pure_danmu_section`（纯弹幕导出（不含视频图层））、`video_pure_danmu_export`（导出纯弹幕视频）、`video_preview_not_exportable`（预览 ≠ 可导出）。
- **模板保存/应用（5）**：`video_template_chip_region`（区域 %1$s）、`video_template_chip_fit`（Fit/Crop 摘要）、`video_template_chip_audio`（原声开/关摘要）、`video_template_excludes`（不保存：素材 URI · 时间偏移 · 导出区间）、`video_template_applied`（模板已应用，当前素材保留）；保存按钮复用既有 `workbench_save_template`。

## 9. 边界与未验证项

1. **U5：Surface 叠放 z-order 待真机验证**——背景/视频/弹幕三层在预览 Surface 上的叠放顺序与透明度表现需真机确认（01-design 未决项）。
2. **U6：原声默认值待确认**——本稿按「默认开启」绘制，需产品确认；无音轨禁用逻辑不受影响。
3. **需求与源码差异（必须写明）**：需求要求的 **±0.1s / ±1s 步进按钮在现有 Phase 9 组件中不存在**（`EditorToolPanels.kt` SyncTool 仅有 TimingField 文本输入）。本稿将其作为本期新增小控件绘制并在 06 屏徽章与标注中明示。
4. 全高 9:16 在 1920×1080 画布宽约 607.5px **仅为示例，不硬编码**；实际按输出分辨率与区域动态计算。
5. 本期**不实现正式合成导出**（10 屏禁用态）、**不做 ASR 字幕**（不创建字幕图层/选区/控件，背景字幕留白保持原样）、**不实现任何代码**——本交付物仅为设计。
6. V3 草图（`docs/roadmap/muke-next/ui/screens/05-video-editor.png`、`06-time-sync.png`）为模拟布局，本稿以 01-design.md 与实际源码为准；草图中的独立时间轴/字幕控件未采纳（超出本期范围）。
7. 画板中素材画面为矢量示意，真实缩略图/解码帧效果、宽屏分栏与小屏滚动的实际表现均**待实现后验证**。
8. 对比度为脚本实测（§7.1），但真机渲染（字体抗锯齿、深色模式强制反色等）下的可读性待设备验证。
