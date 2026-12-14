# UX-03-03-A 顶部导出入口迁移与工作台空间优化报告

- 阶段：UX-03-03-A（顶部导出入口迁移与工作台空间优化）。
- 日期：2026-12-14。
- 设计依据：`docs/optimization/ux-03-02.1/docs/02-design-spec.md`（UX-03-03 约束）、`docs/optimization/ux-03-02.1/design/later/06-canvas-ratio.png`（顶栏返回、标题、`...`、`1080p ▾`、绿色导出；底部仅四个一级工具）、`docs/optimization/mobile-ux-redesign/`（`design/screens/export-pop.png`、`export-pure.png`、`export-advanced.png` 及 `docs/02-ux-spec.md`、`docs/03-feature-migration.md`、`implementation/03-technical-impact.md`、`implementation/04-implementation-plan.md`）。
- 基线提交：`d473b7d`（UX-03-02.1 已完成并提交）；改动前工作区 clean。
- 范围声明：本次仅实施顶部导出入口迁移与工作台空间优化，未实施完整输出规格覆盖浮层、分辨率/帧率滑条、编码能力门禁或高级配置迁移（留待 UX-03-03-B）；未修改渲染引擎、时间轴语义、持久化结构；未执行 Git 提交。

## 1. 当前代码结构审计

| 文件 | 现有职责 | 本次处理 |
|---|---|---|
| `ui/editor/EditorWorkspaceScreen.kt` | 工作台 Scaffold、监视器、参数面板、四工具与底栏 | 顶栏 `actions` 增加输出规格入口与导出按钮；`bottomBar` 移除 `WorkspaceFooter`/`WorkspacePrimaryButton`，仅保留分割线与 `EditorTools` |
| `ui/editor/EditorScreen.kt` | 页面装配、导出确认弹窗、结果页路由 | 将原底部导出的 `openExport`/`requestExport` 迁移给顶栏回调，并增加同帧重复点击守卫 `exportStarting` |
| `ui/editor/EditorViewModel.kt` | 导出校验、确认状态、任务提交 | 未修改；继续由 `EditorUiEvent.Generate` 统一处理，保留既有 `submitting` 防重复与空留言校验 |
| `ui/components/WorkspaceComponents.kt` | 共享工作台组件与 Scaffold | 未修改；顶栏标题已具备 `maxLines = 1` + `TextOverflow.Ellipsis`，返回按钮为 `IconButton` |
| `ui/theme/WorkspaceTokens.kt` | 品牌色与间距令牌 | 未修改；导出按钮复用 `primary`/`onPrimary`，触控高度复用 `WorkspaceSpacing.touch`（48dp） |
| `res/values/editor_workspace_strings.xml` | 工作台文案 | 新增输出规格入口可访问描述字符串 |
| `ui/editor/EditorToolPanels.kt` | 各工具面板（含未被引用的 `OutputTool`） | 未修改；面板内输出尺寸、比例、自定义宽高仍可完整配置 |
| 导出链路（`EditorViewModel`、`data/export/`、`domain/`） | 校验、确认、任务提交、进度/取消/结果 | 未修改 |
| 播放器与时间轴（`EditorPlayback`、`domain/model/*`） | 播放头、播放态、时间偏移、导出区间、keepContext | 未修改；打开输出规格入口不触发暂停/重置 |

审计结论：底部固定导出按钮原由 `EditorWorkspaceScreen` 的 `bottomBar` 渲染，业务动作已经通过 `onGenerate` 与 `EditorScreen` 的 `requestExport` 连接；迁移只需调整入口位置并补充防重复点击保护，无需改动导出业务与渲染链路。

## 2. 修改文件清单

| 文件 | 变更 | 说明 |
|---|---|---|
| `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreen.kt` | 修改（+101 / -33） | 新增 `outputSpecLabel()`；顶栏操作区改为「项目菜单 + 输出规格入口 + 导出按钮」；底部栏移除固定导出 CTA |
| `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorScreen.kt` | 修改（+17 / -5） | `exportStarting` 防重复点击守卫；取消确认后允许再次发起；`onRetry` 重置守卫 |
| `app/src/main/res/values/editor_workspace_strings.xml` | 修改（+1） | 新增 `workbench_output_spec_entry`（输出规格 `%1$s`，点击打开输出设置） |
| `app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/OutputSpecLabelTest.kt` | 新增（未跟踪） | 输出规格文案规则单元测试（3 项） |
| `app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModelTest.kt` | 修改（+12） | 连续两次 `Generate` 只提交 1 个导出任务 |
| `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreenTest.kt` | 修改（+149 / -4） | 顶栏入口、底栏移除、真实规格文案、菜单功能、导出可用性、360/390dp 与大字体顶栏可达性断言 |
| `docs/optimization/ux-03-03/**` | 新增（未跟踪） | 本阶段交付文档与真机截图 |

临时测量探针 `WorkspaceMetricsProbeTest.kt` 仅用于改造前后高度测量，测量完成后已删除，不在最终 Diff 中。

## 3. 原有功能保留清单

| 功能 | 保留方式 | 验证 |
|---|---|---|
| 纯弹幕视频导出 | 顶栏导出按钮复用 `onGenerate` → 原有 `requestExport`/`generate`；有/无视频自动选择模式 | 真机移除视频后导出成功（`after-a/17-*`） |
| 视频与弹幕合成导出 | 同上 | 真机导入视频后导出成功（`after-a/12-*`） |
| 导出模式选择 | 保持现有实现：由是否存在可用视频自动决定 Composition / PureDanmu；确认弹窗与 ViewModel 均未改动 | 真机两种模式导出；既有 `ProjectDefaultsTest`/`EditorViewModelTest` 相关用例通过 |
| 输出尺寸、帧率、导出区间、时间偏移、keepContext | 画面面板与时间面板未改动；顶栏输出规格入口直达「画面 → 比例」 | 真机自定义 1600×900、区间 16–24s 导出与确认弹窗显示；仪器化测试验证播放头/播放态/样式保持 |
| 原声设置 | 视频面板 `VideoDisplayControls` 未改动 | 真机合成导出含 AAC 音轨；ffprobe 证据 |
| 空留言提示 | `EditorViewModel` 校验未改动 | 既有单元测试通过 |
| 导出进度、取消、结果页 | `EditorScreen` 仅新增防重复守卫，页面路由未改动 | 真机成功导出进入结果页；确认弹窗取消返回工作台 |
| 项目菜单全部功能（应用默认样式、设为默认样式、保存当前配置为模板、恢复导入时的项目设置） | 顶栏 `DropdownMenu` 四项完整保留 | 仪器化测试 `projectMenuKeepsAllActionsAfterEntryMigration` |
| 底部四个一级工具 | `EditorTools` 布局、图标、选中态、二级 Tab 记忆未改动 | 仪器化测试 + 真机截图 |
| 返回入口与项目名称省略 | `WorkspaceScaffold` 未改动；操作区限制字体缩放上限 1.3f 并控制间距 | 360/390dp 仪器化断言 + 真机长名称/360dp 大字体截图 |

## 4. 导出入口迁移说明

### 4.1 入口行为

- `EditorWorkspaceScreen` 顶栏在原有 `...` 菜单后新增两个独立入口：
  1. **输出规格入口**：`Surface` 样式（`outlineVariant` 边框、透明背景、`MaterialTheme.shapes.medium`、最小高度 48dp、`testTag("editor-output-spec")`），显示 `outputSpecLabel(style.size)` 与下拉箭头 `Glyph.Down`，语义 `contentDescription = "输出规格 {spec}，点击打开输出设置"`、`Role.Button`。点击后设置 `tool = EditorTool.Canvas`、`canvasTab = CanvasTab.Ratio`，若面板处于 `Collapsed` 则恢复为 `Normal`。不新建浮层、不伪造配置，直接复用现有「画面 → 比例」中的输出尺寸与自定义宽高配置。
  2. **导出按钮**：`Button`（主题 `primary`/`onPrimary` 品牌色、`shapes.medium`、最小高度 48dp、`testTag("editor-top-export")`），文本「导出」加粗，语义 `contentDescription` 沿用原有导出描述（`导出弹幕视频` / 合成导出对应文案）；`enabled = state.canExport && supportedSelection`，与迁移前底部按钮条件完全一致。
- 操作区包裹 `CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f)))`，避免大字体下顶栏操作区过度膨胀挤压标题；标题本身保持 `maxLines = 1` + `TextOverflow.Ellipsis`，长名称不会挤压返回、菜单、输出规格与导出入口。
- 底部栏改为 `Surface { Column(Modifier.navigationBarsPadding().testTag("editor-tool-bar")) { HorizontalDivider(); EditorTools(...) } }`，删除 `WorkspaceFooter` 与 `WorkspacePrimaryButton` 的引用，不再保留固定 CTA 或空白占位。

### 4.2 输出规格文案规则

`internal fun outputSpecLabel(size: VideoFrameSize): String`：

- `VideoSize.LANDSCAPE_MEDIUM`（1280×720）→ `720p`
- `VideoSize.LANDSCAPE_LARGE`（1920×1080）→ `1080p`
- 其余所有预设与 `VideoFrameSize.Custom` → `"${width}×${height}"`（例如默认 `1280×480`、竖屏 `1080×1920`、自定义 `1600×900`；即使自定义值恰为 1920×1080 也显示 `1920×1080` 而不误标为 `1080p` 预设）

文案完全读取 `state.style.size`，不存在硬编码。

### 4.3 防重复提交

- `EditorWorkspaceScreen`：导出按钮在 `state.canExport && supportedSelection` 为 false 时禁用；导出进行中 `canExport` 由 ViewModel 置 false（`submitting`）。
- `EditorScreen`：新增 `exportStarting`（`rememberSaveable`）守卫，`openExport` 与 `requestExport` 同帧重复点击只执行一次；当页面切离 `WorkspacePage.Render` 时自动复位；结果页重试时复位。
- `EditorViewModel`：既有 `submitting` 状态在提交时同步置位，连续 `EditorUiEvent.Generate` 只产生一个导出计划。

### 4.4 状态保持

- 打开/关闭输出规格入口只修改 `tool`/`canvasTab`/必要时的 `height`，不触碰播放头、播放态、视频、弹幕、样式、时间偏移或导出区间。
- 打开导出确认弹窗、取消确认后返回工作台：沿用原 `openExport` 流程（`playback.pause()` → 进入任务页/确认），取消确认后页面与面板状态保留，不新增隐式暂停或恢复策略。
- 切换一级工具、二级 Tab、面板折叠/高度调节逻辑保持原实现。

## 5. 改造前后编辑面板可用高度对比

使用同一临时 Compose 测量探针（`WorkspaceMetricsProbeTest.kt`，测量后已删除，不进入 Diff），在相同测试配置（root 高 884dp、宽 448dp）下读取语义节点 bounds：

| 指标 | 改造前（HEAD `d473b7d`） | 改造后 | 变化 |
|---|---|---|---|
| `editor-parameters` 可用高度 | **425.0dp**（top 331.0 / bottom 756.0） | **494.0dp**（top 331.0 / bottom 825.0） | **+69.0dp** |
| 监视器高度（`monitorLimit` 策略未变） | 210.0dp | 210.0dp | 0 |
| 底部工具条 | 固定导出 CTA 占 ~69dp，工具区紧贴其下，`toolStyleTop=826.0dp` | `editor-tool-bar` 高 59.0dp（top 825.0dp），`toolStyleTop=826.0dp` | 工具位置不变 |
| 顶栏导出按钮 | 不存在（`null`） | 48.0dp，top 8.0dp | 新增于顶栏 |
| 底部残余空白占位 | — | `parametersBottom = 825.0dp` 与 `toolBar.top = 825.0dp` 一致 | 无残余空白 |

结论：释放的 69dp 全部归还编辑面板内容区，监视器尺寸策略、底部四个一级工具位置与二级 Tab 结构均未改变；仪器化测试同时断言 `parametersBottom == toolBar.top`（±2dp）且工具条高度 ≤ 工具高度 + 4dp，防止再次出现占位。

## 6. 测试结果

### 6.1 构建与静态检查

```sh
./gradlew :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

结果：`BUILD SUCCESSFUL`（本轮最后一次执行，任务均成功；无新增 Lint 错误）。

### 6.2 单元测试

- 统计来源：`app/build/test-results/testDebugUnitTest/*.xml`
- 35 个测试类，**228 tests，0 failures，0 errors，0 skipped**。
- 本轮新增/修改：
  - `OutputSpecLabelTest`：标准 720p/1080p、非 16:9 预设真实宽高、自定义尺寸不误标。
  - `EditorViewModelTest.repeatedGenerateClicksBeforeSubmissionOnlyCreateOneExportTask`：连续两次 `Generate` 只产生 1 个导出计划且 `canExport=false`。

### 6.3 仪器化测试（本阶段相关）

```sh
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pockt48.lrc_to_cc_video.ui.editor.EditorWorkspaceScreenTest
```

结果：`BUILD SUCCESSFUL in 33s`；`TEST-NOH-AN00 - 12.xml` 记录 **6 tests，0 failures，0 errors，0 skipped**。覆盖：

1. 顶栏输出规格入口存在、高度 ≥48dp、读取真实规格（默认 `1280×480`，不出现 `1080p`）；
2. 顶栏导出按钮存在、可访问描述唯一、点击触发一次导出；
3. 底部固定 CTA 移除：工具条紧贴 root 底部、`parametersBottom == toolBar.top`、工具条无多余高度；`editor-tool-Output`/“导出设置”不存在；
4. 四个一级工具与二级 Tab 记忆、滚动、播放头/播放态保持；
5. 项目菜单四项功能及恢复设置确认弹窗可取消；
6. 360dp/390dp 大字体下返回、输出规格、导出入口互不重叠且在屏幕内；长项目名 + 自定义 `1920×1440` 仍可达；
7. 点击输出规格进入「画面比例」、播放头/播放态/样式不变；切换 `1080p` 与自定义 `1600×900` 文案正确；折叠面板后点击可恢复；
8. 导出按钮随 `ready`/`submitting` 启用或禁用。

说明：本次未重跑全量仪器化测试（范围仅本阶段相关类）；历史其他类的既有失败未被当作本轮通过或修复。`connectedDebugAndroidTest` 会卸载 debug 应用并清空设备数据，测试后已执行 `./gradlew :app:installDebug -q` 重装。

## 7. 真机验证

设备：HUAWEI NOH-AN00 / Android 12（serial `PQY5T20B19007228`），初始 1344×2772、density 560、font_scale 1.0；360dp 大字体场景临时 `wm density 597` + `font_scale 1.5`，浅色场景 `cmd uimode night no`，验证后均已恢复。

真实项目：正式入口导入真实直播链接创建项目（37 条真实留言，首条 00:00:16.854，时长 00:07:03），真实视频 `uxc-drift-30s.mp4`（640×360，30fps，含 AAC 原声），自定义输出尺寸 1600×900，导出区间 00:00:16.000–00:00:24.000，全部通过生产预览与导出链路。

### 7.1 真实导出验证

| 类型 | 结果文件 | ffprobe 摘要 | 验收 |
|---|---|---|---|
| 视频 + 弹幕合成（保留原声） | `幕刻_20261214_235605_745_b2d7503a.mp4`（结果截图 `12-export-composition-result.png`） | video h264 1600×900 30/1，240 帧，8.009455s，530232B；audio aac 344 帧 | 通过：尺寸、帧率、时长、音轨、keepContext 确认项正确 |
| 纯弹幕（移除视频） | `幕刻_20261214_235923_557_eab708f6.mp4`（结果截图 `17-export-pure-danmu-result.png`） | video h264 1600×900 30/1，240 帧，8.000000s，497887B；无音轨 | 通过：顶栏导出迁移后纯弹幕链路正常 |

导出 MP4 原件未归档到交付目录（约 0.5MB/个），已归档结果页截图与 `*-ffprobe.txt` 原始输出。

### 7.2 真机截图索引

#### 改造前 `results/before-a/`（基线说明）

代码基线 `d473b7d` 对应的真机旧版 APK 已不在设备上；以下 11 张为**同设备、UX-03-02.1 阶段真实 App 运行截图**，从 `docs/optimization/ux-03-02.1/results/after-b/` 与 `after-c/` 复制，作为改造前底栏固定导出按钮的对照基线，不使用静态设计稿或空 `PreviewFrame`：

| 文件 | 来源（ux-03-02.1） | 场景 |
|---|---|---|
| `01-style-presets.png` | `after-b/01` | 样式面板·预设（含底部固定导出 CTA） |
| `02-style-font.png` | `after-b/02` | 样式面板·字体 |
| `03-style-color.png` | `after-b/03` | 样式面板·颜色与文字格式 |
| `04-video-empty.png` | `after-c/17-video-empty-with-download-and-local.png` | 视频未导入（下载入口 + 本地入口） |
| `05-video-imported.png` | `after-c/18-video-imported.png` | 视频已导入 |
| `06-canvas-background.png` | `after-b/05` | 画面面板·背景 |
| `07-time-range.png` | `after-b/09` | 时间面板·区间 |
| `08-export-range-16-24.png` | `after-c/25-export-range-16-24.png` | 时间面板导出区间 16–24s |
| `09-export-composition-done.png` | `after-c/26-export-composition-done.png` | 合成导出结果页 |
| `10-light-theme.png` | `after-b/10-light-time-sync.png` | 浅色主题 |
| `11-small-screen-large-font.png` | `after-c/37-small-screen-large-font-workspace.png` | 360dp + 大字体 |

#### 改造后 `results/after-a/`（本轮真实 App 实拍）

| 文件 | 场景 | 关键点 |
|---|---|---|
| `01-style-presets.png` | 样式面板·预设 | 顶栏 `...` / 真实规格 / 导出；底部仅四个工具 |
| `02-style-font.png` | 样式面板·字体 | 二级 Tab 与选中态未变 |
| `03-style-color.png` | 样式面板·颜色 | 卡片等高与品牌配色未变 |
| `04-video-empty.png` | 视频未导入 | 下载回放视频与从相册导入入口保留 |
| `05-video-imported.png` | 视频已导入 | 真实素材卡与原声开关保留 |
| `06-canvas-background.png` | 画面面板·背景 | 面板空间增大 |
| `07-time-range.png` | 时间面板 | 区间设置正常 |
| `08-output-spec-opened.png` | 顶部输出规格入口打开状态 | 点击顶栏规格切至「画面 → 比例」，非伪造浮层 |
| `09-custom-output-size.png` | 自定义输出尺寸 | 顶栏显示真实 `1600×900`，面板自定义宽高 1600×900 |
| `10-export-confirm.png` | 导出确认 | 顶栏导出打开「核对导出配置」：1600×900、8s、30 FPS、区间 16–24、保留起点前仍可见的留言 |
| `11-export-cancelled-return.png` | 导出确认取消后返回工作台 | 区间 16–24、播放头、1600×900 保持 |
| `12-export-composition-result.png` + `12-export-composition-ffprobe.txt` | 合成导出结果与校验 | 8s 1600×900 30fps，含 AAC 音轨 |
| `13-light-theme-time.png`、`14-light-theme-style.png` | 浅色主题 | 顶栏对比度与面板配色正常 |
| `15-360dp-large-font.png` | 360dp + 大字体 | 顶栏返回/标题/菜单/规格/导出全部可见不重叠 |
| `16-long-project-name.png` | 长项目名称 | 标题省略为 `BEJ48-Live-Replay-...`，其余控件完整 |
| `17-export-pure-danmu-result.png` + `17-export-pure-danmu-ffprobe.txt` | 纯弹幕导出结果与校验 | 移除视频后经顶栏导出纯弹幕，无音轨 |

## 8. 已知问题

1. **导出模式无独立界面开关（既有现状，非本轮引入）**：当前模式由是否存在可用视频自动决定（合成 / 纯弹幕），确认弹窗无模式切换控件；`EditorToolPanels.kt` 的 `OutputTool` 与 `EditorUiEvent.ExportModeChanged` 自 UX-03-02.1 起无页面引用。本轮遵循「不重新实现导出业务逻辑、不扩大范围」，未删除或改写，待后续阶段统一治理。
2. **改造前截图复用前序真实截图**：`before-a/` 来自同设备、同 UX-03-02.1 基线的已验收截图，并非在 `d473b7d` 上重新拍摄；如人工审核要求严格同项目前后对照，需在旧 APK 可用时补拍。
3. **输出规格入口为临时复用方案**：点击跳转「画面 → 比例」，并非覆盖式浮层；用户仍可完成所有输出配置，但需滚动到该面板位置。完整浮层与高级项留待 UX-03-03-B。
4. **设备数据被清空**：仪器化测试卸载应用导致设备上的真实项目草稿被清除；截图与导出验证结果已归档，重装后设备为全新数据。
5. **验证覆盖限制**：仅验证单台华为设备（Android 12）竖屏；横屏、平板与其他厂商未真机验证。真机测试基于 8 秒短片段与自定义 1600×900；未做长视频与 4K/高帧率（本轮未新增能力）。
6. **中文输入限制**：`adb shell input text` 不支持中文，长项目名称截图使用长英文名，未真机截图中文超长名称（仪器化测试已用中文超长名称断言顶栏可达）。

## 9. Git Diff 摘要

基线 `HEAD d473b7d`，工作区未提交（按要求不自动提交）：

| 文件 | 增 | 删 |
|---|---|---|
| `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreenTest.kt` | 149 | 4 |
| `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorScreen.kt` | 17 | 5 |
| `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreen.kt` | 101 | 33 |
| `app/src/main/res/values/editor_workspace_strings.xml` | 1 | 0 |
| `app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModelTest.kt` | 12 | 0 |
| 新增未跟踪：`OutputSpecLabelTest.kt`（3 项单测）、`docs/optimization/ux-03-03/**` | — | — |
| 合计（已跟踪 5 文件） | 280 | 42 |

未涉及：Media3、FFmpeg、MediaCodec/MediaMuxer、GL 同步、生产渲染引擎、`NormalizedRect`、`CompositionPlan`、视频几何与拖动缩放算法、时间偏移与导出区间语义、`keepContext`、音轨处理、历史项目与模板存储、默认值优先级、编码器能力判断、旧 LRC 独立导入入口。

## 10. 是否满足进入 UX-03-03-B 的条件

**结论：满足，建议进入人工视觉审核通过后再启动 UX-03-03-B。**

依据：

- 顶栏真实输出规格入口与品牌导出按钮已就位，底部固定 CTA 及其占位已移除，面板可用高度 +69dp，无残余空白；
- 导出业务完整复用原有校验、确认、提交、进度/取消/结果链路，防重复提交有效；
- 单元测试 228 项全过，阻塞级编译/Lint 通过，本阶段仪器化 6 项全过，真机合成与纯弹幕导出均被 ffprobe 验证；
- 状态保持、360dp 大字体、长项目名、浅色主题、自定义尺寸均有真机证据。

进入 UX-03-03-B 前建议保留/确认项：

1. 人工视觉审核顶栏布局与按钮视觉权重（当前导出按钮使用主题 `primary` 绿，输出规格为描边中性按钮）；
2. 决定完整覆盖式输出规格浮层是否同时承载分辨率/帧率滑条与编码能力门禁，并确定导出模式独立开关的归属阶段；
3. 遗留 `OutputTool` / `ExportModeChanged` 死代码是否随 B 阶段清理。
