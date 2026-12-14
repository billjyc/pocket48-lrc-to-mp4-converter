# UX-03-02.1 阶段 B（V03–V07）视觉组件统一实施报告

## 0. 执行环境与证据说明

| 项目 | 内容 |
|---|---|
| 设备 | HUAWEI NOH-AN00（真机） |
| 系统 | Android 12 |
| 屏幕 | 1344×2772，density 560，可用宽度约 384dp；系统字体倍率默认 1.0 |
| 构建 | 当前工作区 `:app:assembleDebug`（debug，applicationId `com.pockt48.lrc_to_cc_video.debug`） |
| 项目来源 | 真实 App 导入仓库根目录 `sample.lrc`（332 条真实留言），通过 debug 构建已支持的本地链接入口完成；**非**空 `PreviewFrame`、非伪造留言 |
| 预览链路 | 生产 `CommentRenderer` 预览链路（真实黑色背景 + 真实留言渲染），未改动媒体管线 |
| 截图主题 | 01–09 为深色主题；10–11 为在 App 设置中切换到「浅色」后同一真机项目截图 |
| 截图来源 | **真实 App + ADB `screencap` 截图**（非 Compose 组件测试截图，非设计稿） |
| 构建/测试执行 | 见第 5 节 |

阶段 A 结论继承：不重复渲染引擎排查、不修改媒体渲染管线；老用户默认值优先级保留为待确认任务 V02.1；阶段 C 仍需补充真实预览端到端验证。

## 1. V03～V07 逐项实施结果

### V03 二级 Tab 轻量化（通过）

- 重写公共组件 `WorkspaceSecondaryTabs`：取消选中大色块，改为等宽文字页签 + 底部 26×3dp 圆角主色短指示线 + 下方细分隔线；选中文字 `primary` + SemiBold，未选 `onSurfaceVariant` + Medium。
- 页签最小触控高度 `WorkspaceSpacing.touch`（48dp），`BoxWithConstraints` 按数量均分宽度，空间不足时支持横向滚动；使用 `selectableGroup` 保留单选语义与 TalkBack 可访问性。
- 样式（预设 / 字体 / 颜色）、画面（背景 / 比例 / 弹幕布局）、时间（导出区间 / 时间同步）全部复用该组件；视频工具保持无二级 Tab。
- 保留并验证了原状态管理：`rememberSaveable` 记忆各工具上次二级 Tab；切换不重建预览/播放器，不重置播放头、播放状态、编辑值、视频素材与导出区间。

### V04 普通控件选中态统一（通过）

- 统一共享组件（`WorkspaceInputs.kt`）：
  - `ChoiceSurface`（由 `DanmuStyleEditor` 私有迁移为 internal 共享）：选中态 `primaryContainer` 容器 + `onPrimaryContainer` 内容 + `primary` 1dp 描边；未选中 `surfaceContainerHigh` + `onSurface` + `outlineVariant` 描边；禁用态降透明度；最小高度 48dp、`shapes.medium` 圆角。
  - `workspaceSegmentedColors()`：`SegmentedButton` 选中使用品牌绿容器/内容/描边，未选中透明容器 + `outline` 描边，禁用态降透明度；`Choices` 内各分段按钮最小高度提升至 48dp。
  - `WorkspaceChoiceChip`：封装 `FilterChip`，选中态使用品牌绿容器/描边，并通过 `ChoiceCheck` 作为前置（或已有前置图标时的尾部）勾选提示，不依赖颜色区分；最小高度 48dp。
- 接入范围：
  - 字号档位、字体、时间同步“自动/自定义时长”等原有 `Choices` 分段选择（原蓝色选中统一为绿色语义）；
  - 背景色板（`VideoPictureInputs.BackgroundControl`）与昵称颜色快捷色块改用 `WorkspaceChoiceChip`；
  - 画面工具纯色/图片背景选择卡片（`BackgroundOption`）改用 `ChoiceSurface`；
  - 比例工具输出尺寸选项（`OutputSizeOption`）改用 `ChoiceSurface`，并用固定 16dp 勾选占位保证切换不跳动。
- 未改动视频选区蓝色辅助线、警告/错误等独立语义颜色；未修改任何控件对应的业务值、取值范围及计算逻辑。

### V05 配色预设卡片等高（通过）

- 6 个预设（Gold / Peach / Champagne / Pink / Mint / Forest）全部保留原名称与真实颜色值。
- 每个预设卡片使用 `Row(IntrinsicSize.Min)` + `Modifier.weight(1f).heightIn(min = 94.dp).fillMaxHeight()`，同排等高；选中勾选 `ChoiceCheck` 通过 `BoxScope` 底部右下角叠加定位，不参与高度测量；示例块、预设名称预留空间防止勾选遮挡。
- 真机截图 01 可见 Forest 选中时与其余卡片等高；仪器化测试断言 6 张卡片高度一致，且切换预设后所有卡片高度不变（容差 0.5px）。

### V06 昵称与正文卡片等高（通过）

- 昵称（Nickname）与正文（Message）两张卡片同级、等宽、等高（`Row` + `IntrinsicSize.Min` + `heightIn(min = 65.dp).fillMaxHeight()`），统一色点（14dp）、标题 SemiBold、HEX 色值与格式摘要（次文字 75% 透明度）及右下角叠加勾选布局。
- 切换编辑对象只改变选中态，不改变卡片尺寸；昵称与正文继续使用各自独立的颜色、加粗、斜体、下划线状态，未合并样式状态。
- 格式按钮（B/I/U）同样以 `IntrinsicSize.Min` 等高排布，保留 `testTag("editor-format-*")`。

### V07 一级工具选中态统一（通过）

- 保留样式、视频、画面、时间四个一级工具；选中态仅图标胶囊使用 `primaryContainer`，图标与文字使用 `primary` + SemiBold；取消整列持久灰色背景，仅保留按压 ripple；每个工具最小高度 58dp（≥48dp 触控）。
- 保留原 Tab 切换、二级 Tab 状态恢复与工具面板滚动/折叠/高度调整行为；底部固定“导出弹幕视频”按钮与导出入口保持原样（迁移留给 UX-03-03）。

## 2. 修改文件清单

### 源码

| 文件 | 改动摘要 |
|---|---|
| `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/components/WorkspaceTabs.kt`（当前未跟踪，前序 UX-03-02 新建，本阶段修改） | 重写 `WorkspaceSecondaryTabs` 为轻量文字 Tab + 指示线 + 分隔线 + 均分/可滚动 + ≥48dp 触控 |
| `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/components/WorkspaceInputs.kt` | 新增共享 `ChoiceSurface`、`workspaceSegmentedColors()`、`WorkspaceChoiceChip`；`Choices`、`NicknameColorField` 接入统一选中态与 48dp 最小高度 |
| `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/components/DanmuStyleEditor.kt` | 移除私有 `ChoiceSurface`，预设/昵称/正文/格式卡片改为等高布局与叠加勾选，补充 `testTag` |
| `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/components/VideoPictureInputs.kt` | 背景色板改用 `WorkspaceChoiceChip` |
| `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorToolPanels.kt` | `BackgroundOption`、`OutputSizeOption` 改用 `ChoiceSurface`，固定勾选占位防跳动 |
| `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreen.kt` | 一级工具项轻量化：胶囊选中态、文字/图标选中色、移除整列持久灰底、58dp 最小高度 |
| `app/src/main/res/values/editor_workspace_strings.xml` | 新增二级 Tab 字符串：`workbench_style_presets/font/color`、`workbench_ratio`、`workbench_export_range`、`workbench_time_sync` |

### 测试

| 文件 | 改动摘要 |
|---|---|
| `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreenTest.kt` | 新增 `presetAndTextTargetCardsKeepEqualHeightWithoutLayoutShift`：断言 6 个预设等高且切换不跳动、昵称/正文等高且切换不跳动、编辑昵称斜体不影响正文独立状态 |

### 交付物

- 本报告：`docs/optimization/ux-03-02.1/results/02-visual-fix.md`
- 修改后截图：`docs/optimization/ux-03-02.1/results/after-b/`（01–09 主状态 + 10–11 浅色主题补充）
- 阶段 A 报告：`docs/optimization/ux-03-02.1/results/01-preview-audit.md`（未改）
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/CommentRendererAuditTest.kt`（阶段 A 新增，本阶段未改动）

## 3. 公共组件及 Token 复用情况

未新增平行 UI 组件体系或新的设计系统。复用与收敛如下：

- **既有 Token**：`WorkspaceSpacing.touch`（48dp 触控/最小高度）、`WorkspaceSpacing.small`；`MaterialTheme.shapes.medium`；`MaterialTheme.colorScheme` 的 `primary` / `primaryContainer` / `onPrimaryContainer` / `surfaceContainerHigh` / `onSurface` / `onSurfaceVariant` / `outline` / `outlineVariant` / `error`。
- **既有组件**：`ui.editor.ChoiceCheck`（选中勾选，统一用于卡片、Chip、分段按钮），`WorkspaceSlider`、`GroupTitle` 等未改行为。
- **收敛后的共享组件**（均在 `ui/components/` 内，internal 可见性）：
  - `ChoiceSurface`：所有选择卡片（预设、昵称/正文、背景选项、尺寸选项）的统一选中/未选中/禁用容器；
  - `workspaceSegmentedColors()`：所有 `SegmentedButton` 分段选择的统一配色；
  - `WorkspaceChoiceChip`：所有 `FilterChip`（背景色板、昵称快捷颜色等）的统一配色与勾选提示；
  - `WorkspaceSecondaryTabs`：全部二级 Tab 的唯一实现。
- 未修改 `WorkspaceTokens` 文件本身；未引入新依赖。

## 4. 修改前后截图对比

**截图来源统一说明**：修改后截图全部为真机运行 debug App + `adb exec-out screencap` 获取；**不是** Compose 组件测试截图，也**不是**设计稿。修改前截图沿用 `docs/screenshots/ux03-02/` 既有九张原始工作台截图（此前生成的对比基线；其中预设为旧项目/旧默认值状态，与阶段 A 审计结论一致）。

| 状态 | 修改前（基线） | 修改后（真机） |
|---|---|---|
| 01 样式-预设 | ![](../../../screenshots/ux03-02/01-style-presets.png) | ![](after-b/01-style-presets.png) |
| 02 样式-字体 | ![](../../../screenshots/ux03-02/02-style-font.png) | ![](after-b/02-style-font.png) |
| 03 样式-颜色 | ![](../../../screenshots/ux03-02/03-style-color.png) | ![](after-b/03-style-color.png) |
| 04 视频 | ![](../../../screenshots/ux03-02/04-video.png) | ![](after-b/04-video.png) |
| 05 画面-背景 | ![](../../../screenshots/ux03-02/05-canvas-background.png) | ![](after-b/05-canvas-background.png) |
| 06 画面-比例 | ![](../../../screenshots/ux03-02/06-canvas-ratio.png) | ![](after-b/06-canvas-ratio.png) |
| 07 画面-弹幕布局 | ![](../../../screenshots/ux03-02/07-canvas-layout.png) | ![](after-b/07-canvas-layout.png) |
| 08 时间-导出区间 | ![](../../../screenshots/ux03-02/08-time-range.png) | ![](after-b/08-time-range.png) |
| 09 时间-时间同步 | ![](../../../screenshots/ux03-02/09-time-sync.png) | ![](after-b/09-time-sync.png) |
| 10 浅色主题-时间同步（补充） | — | ![](after-b/10-light-time-sync.png) |
| 11 浅色主题-样式颜色（补充） | — | ![](after-b/11-light-style-color.png) |

逐项可见结论：

- 二级 Tab（01–03、05–09）：选中态由大色块变为绿色文字 + 短下划线；三项/两项页签等宽居中，底部细分隔线统一。
- 普通控件（02、07、09）：分段选择选中态由蓝色变为低饱和品牌绿容器 + 勾选；时间同步“自动时长”、弹幕布局相关选项与全局选中态一致。
- 预设卡片（01）：六张预设同排等高，Forest 选中时不再高于其他卡片，勾选位于右下角不挤占标题。
- 昵称/正文卡片（03、11）：两张卡片同级等高，选中底色/描边/勾选与未选中布局一致；切换编辑对象不改变尺寸。
- 一级工具（全部）：仅图标胶囊有选中底色，文字/图标主色统一，不再出现整列持久灰底差异；底部固定导出按钮不变。
- 预览（全部）：真实 App 生产预览可见真实黑色背景与 `sample.lrc` 真实留言（如 01 的 `小朱同学…… 看看吃蛋糕`），确认阶段 A 的空白截图确由旧截图测试桩导致。

## 5. 编译与测试结果

| 命令 | 结果 | 说明 |
|---|---|---|
| `./gradlew :app:compileDebugKotlin :app:compileDebugAndroidTestKotlin` | BUILD SUCCESSFUL | 主代码与仪器化测试编译通过 |
| `./gradlew :app:testDebugUnitTest :app:assembleDebug` | BUILD SUCCESSFUL | JVM 单元测试与 debug APK 构建通过 |
| `./gradlew :app:lintDebug` | BUILD SUCCESSFUL | Lint 构建通过；报告共 112 条既有非阻断提示（主要为 UnusedResources、UseKtx、NewerVersionAvailable 等），无 error 级别，且没有指向本轮修改文件的条目 |
| `adb shell input keyevent KEYCODE_WAKEUP && adb shell wm dismiss-keyguard` 后执行 `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pockt48.lrc_to_cc_video.ui.editor.EditorWorkspaceScreenTest` | BUILD SUCCESSFUL | 真机 3 个用例全部通过：`fourToolsOwnContentRememberTabsAndPreservePlayback`、`presetAndTextTargetCardsKeepEqualHeightWithoutLayoutShift`、`secondaryTabsStayReachableAt360And390DpWithLargeFont` |
| 真机人工/ADB 验证 | 通过 | 四工具切换、全部二级 Tab 切换与记忆、预设/昵称正文等高切换、浅/深主题（截图 01–11）、固定导出按钮可用；未导入视频保持原空态入口 |

**未验证事项**：

- 本轮未重新运行完整 `connectedDebugAndroidTest` 全量套件（仅运行 `EditorWorkspaceScreenTest`）；阶段 C 完整回归时补全。
- 未执行真实视频素材导入后的视频工具截图与真实导出文件帧对比（视频几何/导出流程本阶段未改动；阶段 C 需用真实素材与生产链路补充端到端验证）。
- 大字体/小屏由 Compose 仪器化测试覆盖（360/390dp + 大字体可滚动可达），未额外截图。

## 6. Compose 测试环境排查结果

- 现象：阶段 A 起 Compose 仪器化测试报 `No compose hierarchies found`。
- 排查过程：核对 `app/build/intermediates/merged_manifest/debug/AndroidManifest.xml`（已包含 `androidx.activity.ComponentActivity` 测试宿主配置）、测试依赖与测试日志；发现测试日志中 Activity START/RESUME 后立即 PAUSED/STOPPED。
- 根因：**真机处于息屏状态**（`dumpsys power` 显示 `mWakefulness=Asleep`），Activity 启动后立即被系统停止，Compose 视图未 attach，导致测试框架找不到语义树。**不是测试框架或依赖配置问题**。
- 处理：执行 `adb shell input keyevent KEYCODE_WAKEUP && adb shell wm dismiss-keyguard` 唤醒并解锁设备后，`EditorWorkspaceScreenTest` 3 个用例全部通过；随后真机截图也恢复正常。
- 结论：未修改测试框架、未升级/新增依赖；建议后续在真机执行仪器化测试前先唤醒并保持亮屏（例如 `adb shell svc power stayon true`），避免复现。

## 7. 与设计稿的差异及原因

| 差异 | 原因 |
|---|---|
| 颜色/圆角使用现有 `MaterialTheme` 语义 Token（如 `primaryContainer`、`shapes.medium`），未硬编码设计稿中的 `#C9F66C`、`#344521` 等数值 | 按工程规则复用既有主题与 `WorkspaceTokens`，不新增一套主题系统；浅色主题由语义 Token 自动适配（截图 10–11） |
| 设计稿中的顶部更多菜单/分辨率与导出迁移浮层、比例图形化等未出现 | 属于 UX-03-03 / UX-03-04 / UX-04，本阶段禁止提前实施；本轮保留底部固定导出按钮与原有入口 |
| 05 画面-背景的新建项目默认纯色为黑色，弹幕布局为默认值而非设计稿示例中的绿色/旧项目状态 | 新建项目按 V02 要求默认黑色与 16:9；旧项目/模板/自定义配置不重置 |
| 视频工具无二级 Tab、未见设计稿中的“测试画面示意/示例预览”标记 | 一是四工具 + 3+3+2 Tab 结构不变且视频不新增无意义 Tab；二是真实 App 展示真实素材状态，不使用示意占位 |
| 预设卡片展示采用实际工程的 3 列 × 2 行网格（默认 384dp 宽度且字体倍率 ≤ 1.3 时；窄屏或大字体回退为 2 列 × 3 行）与真实预设名称，而非设计稿占位文案 | 保留全部 6 个现有配色预设与真实配置值；仅统一高度与选中样式 |
| 预览区仍为黑色视频画布 + 弹幕显示，与应用主题切换独立 | 预览外壳/画布颜色由现有渲染与项目配置决定，本阶段不修改媒体渲染管线 |

## 8. 未解决问题与后续任务

- **V02.1（待确认）**：老用户旧默认值优先级暂不调整，继续保留为待确认任务；历史项目/模板/自定义配置未被覆盖。
- **Compose 测试稳定性**：根因是设备息屏而非测试配置，未改测试框架；阶段 C 全量回归前需确保设备唤醒/亮屏。
- **阶段 C 待办**：补充真实预览端到端验证（真实视频/链接项目、真实导出帧对照）、完整仪器化回归与 T01–T11 验收清单。
- 本阶段范围内无新增未解决视觉阻塞项。

## 9. Git Diff 摘要

当前工作区未提交（按要求不自动提交 Git）。

已跟踪文件变更统计：

```text
 app/src/androidTest/.../ui/editor/EditorWorkspaceScreenTest.kt   | 257 ++++++++++++++++++++++++-------
 app/src/main/.../ui/components/DanmuStyleEditor.kt               | 159 ++++++++--------
 app/src/main/.../ui/components/VideoPictureInputs.kt             |   8 +-
 app/src/main/.../ui/components/WorkspaceInputs.kt                | 149 +++++++++++++-
 app/src/main/.../ui/editor/EditorToolPanels.kt                   | 120 +++++-----
 app/src/main/.../ui/editor/EditorWorkspaceScreen.kt              | 111 ++++++-----
 app/src/main/res/values/editor_workspace_strings.xml             |   6 +
 7 files changed, 616 insertions(+), 194 deletions(-)
```

未跟踪（前序阶段/本轮新增）：

- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/components/WorkspaceTabs.kt`（UX-03-02 新建，本阶段重写）
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/CommentRendererAuditTest.kt`（阶段 A 新增，本阶段未改）
- `docs/optimization/ux-03-02.1/`（需求包、报告与截图）
- `docs/screenshots/`（既有截图）

未改动范围确认：未修改 Media3/FFmpeg/MediaCodec/GL 同步、`CommentRenderer` 生产渲染、视频手势/几何算法、`NormalizedRect`、`CompositionPlan`、项目默认值优先级与历史数据、导出区间/`keepContext`/时间偏移/音轨语义、导出入口及分辨率配置结构；未删除任何现有功能；未进入阶段 C/D。
