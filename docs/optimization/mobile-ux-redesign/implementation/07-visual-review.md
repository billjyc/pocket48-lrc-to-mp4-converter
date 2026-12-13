# 07 · 视觉走查记录

> 用于真机截图与高保真稿逐屏对照；执行 UX 各阶段后填写。

## 重要声明

- 本轮（2026-12-13）**已确认当前模型支持视觉输入**，并实际识别了 UX-01 相关高保真稿：`design/screens/home.png`（品牌头 / Hero 卡 / 最近项目 / 我的模板 / 底部导航）；`import-link`、`import-loading`、`import-error`、首页最近项目状态、模板入口状态以 `screens.json` 与 `03-feature-migration.md` 的文字规格为准，未逐张识别。
- 真机已接入并完成 before / after 截图采集：`HUAWEI NOH-AN00`，Android 12（API 31），物理 1344×2772。
  - **度量修正（2026-12-13）**：`wm density` 报 `Physical density: 560`（3.5x），但仪器化测试打印的应用侧 `resources.displayMetrics.density = 3.0`（`A11Y density=3.0`），即应用实际按 1dp=3px 布局。据此换算：`wm size 1260x2730` = **420dp**（非 360dp）、`wm size 1365x2772` = **455dp**（非 390dp）、`wm size 1080x2340` = **360dp**。
  - 旧截图文件名中的 `-360dp` / `-390dp` 为按 3.5x 推算的错误标注，**保留原文件名不改**，以本节映射为准。
  - 补采的真实 360dp 证据：`after/home-large-font-360dp.png`、`after/import-sheet-large-font-360dp.png`（`wm size 1080x2340`，font_scale 1.5）；420dp 大字体证据：`after/import-sheet-large-font-420dp.png`（`wm size 1260x2730`，font_scale 1.5）。
  - 深浅主题：应用内「设置 → 主题模式 → 浅色 / 深色」（应用默认 `Appearance.Dark`，不跟随系统，故 `cmd uimode night` 不会改变界面）。
- `before/` 截图取自改造前提交 `26ab063` 的独立 worktree 构建产物（`/tmp/muke-before`），已 `pm clear` 清空本地数据后采集；`after/` 取自本轮 `app-debug.apk`。

## 逐屏核对清单（真机截图 → 设计稿 ID）

| 设计稿 ID | 对应源码页面 | 核对项 | 结果 |
|---|---|---|---|
| home / import-link / import-loading / import-error | `ImportScreen` | 单入口、Hero 层级、最近项目、模板入口 | **已核对**（`after/home-360dp.png`、`after/home-390dp.png`、`after/home-360dp-light.png`）：单入口「导入直播链接」、Hero 卡 eyebrow/标题/副标题/全宽按钮、最近项目行 + 溢出菜单、我的模板空态 + 虚线「新建模板」卡、底部三 Tab 均与稿一致，无重叠/截断。差异 D1/D2 已修复 |
| （状态补充）import 弹层 | `ImportScreen` 弹层 | 分享文案归一化、解析中、取消、失败 | **已核对**：`after/import-share-copy-360dp.png`（整段分享文案 → 单一 URL + 失败提示）、`after/import-loading-360dp.png`（「正在读取留言…」+ 进度 + 取消导入，控件禁用）、`after/import-cancelled-360dp.png`（取消后恢复可操作）、`before/import-error-360dp.png`（改造前失败态）、`after/import-error-360dp.png`（中文失败提示）。差异 D3 已修复。**收尾（2026-12-13）**：标题改「导入直播链接」、输入框仅提示「直播分享链接」、主按钮改「开始创作」，非直播分享链接在入口即报错 |
| （状态补充）最近项目列表 | `ImportScreen` 最近项目 | 排序、打开不改序、重命名/删除 | **已核对**：`after/home-recent-360dp.png`、`after/home-recent-two-360dp.png`、`after/opened-recent-360dp.png`、`after/home-after-open-360dp.png`（打开后返回，顺序不变）。差异 D1 已修复。**收尾（2026-12-13）**：缩略图由「LRC」改为视频占位图标，项目名优先真实标题、副标题优先「主播 · 开播日期 · 比例」 |
| style-presets / style-font / style-color / color-picker | 样式面板（待重构） | 三 Tab、共用颜色控件 | 待核对（UX-03） |
| video / video-empty / video-selected | `VideoAssetPanel` + 画布 | 素材卡 + 选中蓝线 | **已核对（2026-12-13 真机）**：画布内点击选中、蓝色边框、四角控制点、单指拖动、双指等比缩放、边角等比、中心/边缘吸附、点空白取消、选中上下文条（Fit/Crop/重置/取消选中）。证据：`after/video-unselected.png`、`after/video-selected.png`、`after/video-dragged.png`、`after/video-scaled.png`、`after/video-overflow.png`、`after/video-fit-crop-bar.png`（1248×702 画布区域，SurfaceView 画面不在 Compose 截图内）。观察项见下「UX-02 证据与观察」 |
| canvas-bg / canvas-ratio / canvas-layout / danmu-region / region-precision / layout-advanced | 画面面板 | 背景/比例/弹幕布局 | 待核对（UX-02） |
| time-range / time-input / time-sync | 时间面板 | 导出区间/时间同步 | 待核对（UX-03） |
| export-pop / export-pure / export-advanced | 顶部导出浮层（待实现） | 无标题/完成/绿色右值、等距滑条 | 待核对（UX-03） |
| fullscreen | `FullscreenEditorPreview` | 支持编辑操作 | **已核对（2026-12-13 真机）**：全屏接入视频图层 + 同一选中覆盖层 + 选中上下文条，与工作台共享 `videoRegion`；证据 `after/fullscreen-video-adjusted.png`（全屏内拖动后），返回工作台后区域与播放进度保留（`EditorVideoRegionWalkthroughTest`） |
| works* / work-* | `ExportHistoryScreen` | 分组/搜索/详情/危险色 | 待核对（UX-04） |
| template* | `MyTemplatesScreen`/`CustomTemplateEditorScreen` | 区域/规格/预览 | 待核对（UX-04） |
| settings / theme / light-example / default-* / storage / clear-covers / about / guide | `AppSettingsScreen` | 默认样式/画面/导出共享 | 待核对（UX-05） |
| downloading / remuxing / download-* / export-* | `VideoAssetPanel`/`RenderTaskScreen` | 阶段/取消/成功 | 待核对（UX-02/UX-03） |

## 视觉差异（D1/D2/D3 已修复，2026-12-13）

- **D1 最近项目行副标题**（已修复）：新增 `ProjectMetaText`，行内副标题为「今天/昨天 HH:mm · 比例」，缺失部分自动省略；旧记录无时间/比例时回退为来源类型文案。`RecentImport` 新增可选 `aspectLabel`，随最近记录持久化（JSON 可选字段，旧数据不受影响）；`RecentImportRules.touch` 支持「仅比例变化不推进编辑时间」。真机截图：`after/home-recent-360dp.png`（今天 20:27 · 16:9）、`after/home-recent-two-360dp.png`（20:28 / 20:27 两行）、`after/home-after-open-360dp.png`（打开后顺序不变、时间不刷新）。
- **D2 名称不一致**（已修复）：链接类项目的默认名称统一由 `LrcRepository` 生成「直播回放」，最近记录直接复用导入结果名称，不再使用 `URI.host`；当前项目行与最近行同名。截图同上。
- **D3 导入失败提示本地化**（已修复）：新增 `ImportFailure` 按异常类型映射中文文案（网络类 →「无法连接到链接，请检查网络后重试」、文件缺失 →「找不到该文件，请重新选择」、权限 →「没有读取该文件的权限」、其余 →「读取留言失败，请重试」）；若底层 `message` 已是中文（如「请输入完整的直播分享链接或 LRC 文件链接」「服务器返回 500」）则保留细节，不再展示英文原始异常。真机截图：`after/import-error-360dp.png`（连接被拒绝 → 中文提示）。

真机验证（2026-12-13，360dp）：导入 `first.lrc` → 单行「直播回放 / 今天 20:27 · 16:9」；再导入 `second.lrc` → 两行同名「直播回放」、时间分别为 20:28 / 20:27；打开最近项目返回后顺序与时间不变；停止本地 HTTP 服务后导入 → 「读取留言失败，请重试」；改用 `http://127.0.0.1:1/x.lrc` → 「无法连接到链接，请检查网络后重试」。

已知遗留（非视觉差异）：`ImportScreenTest.recentProjectMenuRenamesAndDeletesTheSelectedRow` 依赖设备上只存在本次流程产生的项目行，若手工试用留下同名记录会导致「「直播回放」的项目操作」多节点匹配失败；重跑前需 `pm clear` 或卸载应用。

## 适配核对

- 360dp（780dp 高）：首页内容在 `verticalScroll` 内完整展示，Hero 卡与最近项目、模板卡两列均未截断；底部导航三 Tab 文案可见。截图 `after/home-360dp.png`。
- 390dp（792dp 高）：间距与卡片宽度随 `WorkspaceWidth` 放宽，无拉伸变形。截图 `after/home-390dp.png`。
- 深浅主题：应用内切换「浅色」后整体配色正确（表面 `#F7F8F4` 系、Hero 卡浅绿、底部导航浅色），无深色残留；截图 `after/home-360dp-light.png`。
- 未执行：横屏/宽屏、短屏（<700dp 高）。

## 大字体与 TalkBack 走查（2026-12-13）

### 大字体

`adb shell settings put system font_scale <值>` + `am force-stop` / `am start` 生效后逐屏核对（首页、最近项目、模板空态、底部导航、导入弹层）：

| 配置 | font_scale | 结果 |
|---|---|---|
| 420dp（`wm size 1260x2730`） | 1.0 | 首页无截断、无重叠；Hero 卡标题两行、按钮完整 |
| 420dp | 1.3 | 同上，卡片高度自适应增高，底部三 Tab 文案完整 |
| 420dp | 1.5 | 首页正常；**导入弹层主按钮贴到窗口底边**（缺陷，见下） |
| 420dp | 2.0 | 渲染与 1.5 一致——本 ROM 字体缩放大档封顶约 1.5，2.0 未产生额外放大 |
| 360dp（`wm size 1080x2340`） | 1.5 | 首页 Hero 卡「让每一场直播留下精彩」/「开始创作」/「导入直播链接」、我的模板空态、底部三 Tab 全部完整；导入弹层「导入留言」「提示两行」「直播分享链接或 LRC 地址两行」「粘贴」「读取链接」全部可见 |

**缺陷 D4（已修复）导入弹层主按钮无底部安全间距**：`ModalBottomSheet` 已是全展开（`sheetState` 顶边约 1884px，非半展开），真实问题是内容列底部无间距，1.5 字体下「读取链接」底边正好落在窗口底边。修复：`ImportScreen` 弹层内容改为 `skipPartiallyExpanded = true` 的全展开 sheet，内容列加 `navigationBarsPadding().imePadding()` 与 `padding(bottom = WorkspaceSpacing.large)`（该 ROM 的对话框窗口未下发导航栏 insets，实测 `navigationBarsPadding()` 为 0，实际生效的是 20dp 纵向间距）。修复后仪器化打印 `windowBottom=2772 action=Rect(60, 2556, 1284, 2712)`，底部留白 60px（20dp），截图 `after/import-sheet-large-font-420dp.png`、`after/import-sheet-large-font-360dp.png` 四角完整。

### TalkBack 语义走查

设备未安装 TalkBack，仅有的华为「屏幕朗读」(`com.bjbyhd.screenreader_huawei`) 无法脚本化驱动、语音也无法采集，因此以 **Compose 合并语义树（merged semantics）作为朗读内容的权威证据**：读屏软件的朗读来源即该合并树，用 `ImportScreenAccessibilityTest` 在真机上取 `hasClickAction()` 节点并打印文本/尺寸，断言不存在无标签可点击节点。

真机实测（`density=3.0`，448dp 宽）：

```
A11Y clickable: '导入直播链接' 1104x144px
A11Y clickable: 'LRC 直播回放 今天 21:12 · 16:9' 1068x144px
A11Y clickable: '「直播回放」的项目操作' 120x120px
A11Y clickable: '查看全部' 240x120px
A11Y clickable: '新建模板' 1224x324px
A11Y clickable: '帮助' 174x120px
A11Y clickable: '创作' / '作品' / '设置' 432x240px
A11Y recent row: 'LRC 直播回放 今天 21:12 · 16:9'
```

结论：

- 首页所有可点击节点均有可朗读文本，无空标签节点。
- 最近项目行合并为**一个**可点击项，朗读内容依次包含项目名「直播回放」、编辑时间「今天 21:12」、比例「16:9」，与视觉层一致。
- 底部三 Tab 合并正常；`uiautomator dump` 原始树中出现的 0×0 / 无 text 节点是未合并副本，非缺陷。
- 「⋯ 项目操作」按钮语义尺寸 120px = **40dp**，是 Material 3 `IconButton` 的标准语义尺寸，最小 48dp 触控目标由 Material/Compose 在命中测试层扩展，**不构成触控缺陷**（此前按 3.5x 误算为 34dp，已修正）。
- 未覆盖：真实读屏软件的语音播报、焦点遍历顺序（设备无 TalkBack，无法验证）。

## UX-02 证据与观察（2026-12-13 真机）

设备 `HUAWEI NOH-AN00` / Android 12（`wm size` 1344×2772、`wm density` 560，约 384dp 宽）。截图由 `Ux02EvidenceTest`、`EditorVideoRegionWalkthroughTest` 在真机上 `captureToImage` 直接落盘到 `files/ux02-evidence/`，再用 `run-as … cat` 取回。

| 文件 | 场景 | 观察 |
|---|---|---|
| `after/video-unselected.png` | 未选中 | 只有画面与参数条，无选中框/把手 |
| `after/video-selected.png` | 选中（全画面） | 蓝色边框贴画布四边，四角把手在边缘被切半——属预期（把手中心落在边界上） |
| `after/video-dragged.png` | 单指拖动后 | 边框整体右移，尺寸不变 |
| `after/video-scaled.png` | 双指缩小后 | 等比缩小、中心保持 |
| `after/video-overflow.png` | 局部越界（left/top < 0） | 边框与把手绘制到画布边界之外（overlay 未裁剪），与「允许局部越界」策略一致 |
| `after/video-fit-crop-bar.png` | 选中 + 上下文条 | 「画面适配 / 完整显示 / 裁剪填满」「恢复全画面」「取消选中」均可见 |
| `after/fullscreen-video-adjusted.png` | 全屏预览内拖动后 | 全屏画布内同样是蓝框 + 八把手 + 白色视频底层 |
| `after/draft-restored-video-region.png` | 草稿恢复（`.1,.2,.9,.95` + 裁剪填满） | 恢复的区域即选中框位置，把手完整落在画布内 |

导出抽帧对照（真实导出，1280×720 / 30fps / H.264 / 2s，背景蓝）：

- `after/export-crop-left-half.png`：左半区域裁剪填满，内容严格占画布左半 (0,90)–(640,630)，右侧为纯蓝背景。
- `after/export-fit-lower-center.png`：下中区域完整显示，内容 (538.75,360,202.5×360)，四周（上/左/右/下）均为纯蓝背景。
- `after/export-crop-overflow-strip.png`：区域 92.5% 落在画布左侧之外，仅输出画布内 `(0,144)–(103,432)` 的窄条带，其余为纯蓝背景——越界不再导致导出失败。
- `after/export-fit-rotated-source.png`：源 `rotation=90`（编码 540×960、显示 960×540），内容按横屏铺在画布中部，黄条在左、青条在右、绿上红下，方向与预览的显示方向一致。

观察项（未改动代码）：

- 全画面时把手贴边被切半；越界时选中框绘制到画布外。两者与「可触达边缘 + 允许局部越界」的策略一致，若后续要求视觉收敛，可在 overlay 上加 `clipToBounds()`。
- 真实入口曾因浮层缺 `modifier` 尺寸为 0 导致完全不可编辑，已修复并复测（见 06 与 UX-02 报告第 5 节）。
- 越界区域导出曾因 `setBackgroundFrameAnchor` 的 `[-1,1]` 约束整次失败，现改为先裁到画布内再构图；抽帧中画布外部分不出现、画布内条带位置与区域一致（见 `export-crop-overflow-strip.png`）。

## UX-02 Final Gate 设备级截图（2026-12-13，`adb screencap`，1344×2772 全屏）

Compose `captureToImage` 拿不到 `SurfaceView`，本轮用 `adb exec-out screencap -p` 抓完整屏幕，真实视频画面可见。每场景 seek 到 1s 暂停。

| 文件 | 场景 | 观察 |
|---|---|---|
| `01-fit-unselected.png` | 正常 Fit、未选中 | 竖屏内容居中、左右蓝背景、无编辑 chrome |
| `02-fit-selected.png` | 正常 Fit、选中 | 蓝框 + 八把手，边缘把手贴边被切半 |
| `03-crop-selected.png` | 左半 Crop、选中 | 内容裁到左半区，上下文条「画面适配/裁剪填满」可见 |
| `04-video-dragged.png` | 拖动后 | 选中框整体位移、尺寸不变 |
| `05-video-scaled.png` | 双指内收后 | 等比缩小、中心保持 |
| `06-video-overflow.png` | 严重局部越界 | 只留左侧窄条视频，右侧为背景 |
| `07-rotated-source.png` | 旋转 90° 源 | 横屏内容按显示方向铺开 |
| `08-video-panel.png` | 视频素材面板 | 「视频」工具页可见 |
| `09-fullscreen-edit.png` | 全屏预览编辑 | 全屏画布 + 编辑 chrome |

导出抽帧对照（1280×720，1s）：`export-fit-lower-center.png`（Fit）、`export-crop-left-half.png`（Crop）、`export-crop-overflow-strip.png`（越界）、`export-fit-rotated-source.png`（旋转）、`fit-overflow-strip.png`（Fit 内容部分越界）、`fit-landscape-source.png`（横屏源）。抽样校验：`01` 中心绿、两侧蓝；`06` 中心蓝、左侧窄条；`07` 中心绿 —— 与导出抽帧像素断言一致。

## 采集说明

- `before/`：`home-360dp.png`、`home-390dp.png`、`import-link-360dp.png`、`import-error-360dp.png`。
- `after/` UX-02 证据（2026-12-13）：`video-unselected.png`、`video-selected.png`、`video-dragged.png`、`video-scaled.png`、`video-overflow.png`、`video-fit-crop-bar.png`（1248×702 画布区域）、`fullscreen-video-adjusted.png`、`draft-restored-video-region.png`、`export-crop-left-half.png`、`export-fit-lower-center.png`、`export-crop-overflow-strip.png`、`export-fit-rotated-source.png`（后四张为 1280×720 导出抽帧）。
- `after/`：`home-360dp.png`、`home-390dp.png`、`home-360dp-light.png`、`import-link-360dp.png`、`import-share-copy-360dp.png`、`import-loading-360dp.png`、`import-cancelled-360dp.png`、`import-error-360dp.png`、`home-recent-360dp.png`、`home-recent-two-360dp.png`、`opened-recent-360dp.png`、`home-after-open-360dp.png`。其中 `home-recent-360dp.png`、`home-recent-two-360dp.png`、`home-after-open-360dp.png` 已按 D1/D2 修复后重新采集（2026-12-13）。
- `after/` 大字体证据（2026-12-13 补采，font_scale 1.5）：`home-large-font-360dp.png`（1080×2340 = 360dp）、`import-sheet-large-font-360dp.png`（同上，D4 修复后）、`import-sheet-large-font-420dp.png`（1260×2730 = 420dp，D4 修复后）。
- 采集后已执行 `adb shell wm size reset`、`adb shell settings put system font_scale 1.0`、`adb reverse --remove-all` 并停止本地 HTTP 服务，设备显示、字号与端口转发恢复原状。
