# UX-03-02.1-D 最终验收与阶段收尾报告

- 阶段：UX-03-02.1 阶段 D（最终验收、证据核查、文档归档与 Git 提交准备）。
- 日期：2026-12-14。
- 前序依据：`results/01-preview-audit.md`（阶段 A）、`results/02-visual-fix.md`（阶段 B）、`results/03-regression.md`（阶段 C）。阶段 C 报告已通过人工审核，获准进入阶段 D，但尚未批准进入 UX-03-03。
- 范围声明：本阶段未新增功能、未重新设计 UI、未修改生产代码、未修改测试或测试运行器、未执行默认值迁移、未执行任何 Git 写操作（`git add`/`commit`/`rm` 等均未执行）。本阶段只产生本报告并更新 `README.md` 的阶段状态。
- 验收状态枚举：`PASS`（完整通过）、`PASS_WITH_LIMITATION`（核心功能通过，但存在明确测试限制）、`FAIL`（真实功能缺陷）、`BLOCKED`（因素材/环境无法验证）、`DEFERRED`（明确延期处理）。未执行的测试不标记为 PASS。

## 1. 阶段 A～D 总结

| 阶段 | 目标 | 主要结论 | 产物 |
|---|---|---|---|
| A | V01/V02：预览为空/绿色根因、新建默认值核实 | 预览为空与“绿色配置/深黑预览不一致”的根因是上一轮截图所用测试桩传入空 `PreviewFrame`，非产品渲染缺陷；生产 `CommentRenderer` 渲染链路正确。新建项目默认 `ProjectDefaults()` = 黑色 `#000000` + 16:9 1920×1080 已实证；旧配置与模板保留；老用户默认值优先级单列为 V02.1 待用户确认。 | `results/01-preview-audit.md`、`results/before/`（2 张渲染对照）、新增审计测试 `CommentRendererAuditTest.kt`（androidTest，无生产代码改动） |
| B | V03～V07：二级 Tab、选中态、卡片等高、一级工具一致性 | 二级 Tab 改为轻量文字页签 + 短指示线 + ≥48dp 触控；`ChoiceSurface`/`workspaceSegmentedColors()`/`WorkspaceChoiceChip` 统一普通选中态（仅绿色品牌语义，视频蓝框与危险红保留）；6 个预设卡片 3 列×2 行等高（默认 384dp、字体倍率 ≤1.3），窄屏/大字体回退 2 列×3 行；昵称/正文卡片等高；一级工具胶囊选中态 58dp、取消整列灰底。人工视觉审核通过。 | `results/02-visual-fix.md`、`results/after-b/`（11 张真机截图）；修改 7 个生产/资源/测试文件 |
| C | C01～C03 + T01～T11 + 真实链路回归 | C01 浅色监视器播放控件改用深色语义色 `ViewerAccent #C9F66C` / `ViewerTrack #3D444D`；C02 逐项真机验证面板滚动、Insets、键盘，无真实遮挡，未改布局；C03 修正阶段 B 报告网格描述并补充 360dp+大字体 2 列真机证据。真实直播链接创建项目“嘿嘿”（37 条真实留言）、真实视频导入/拖动缩放/Fit-Crop/替换/移除/偏移/全屏/重开、4 个真实 MP4 导出（黑/绿/图片/视频合成+音轨）与预览帧对照全部执行并留证；全量编译、单元测试、Lint 通过；全量仪器化 183 项中 27 项失败均为既有环境/素材/禁用实验类。设备设置已恢复。 | `results/03-regression.md`、`results/after-c/`（56 个文件，含 4 个 MP4、ffprobe、帧对照与项目快照） |
| D | 最终验收、失败归档、默认值审计、代码与提交审计 | 本报告完成 V01～V07、C01～C03、T01～T11 最终验收矩阵；核实 27 项仪器化失败明细与历史基线；记录 V02.1 默认值源码审计与建议方案；完成阶段 A～C 完整 Git Diff 审计与建议提交清单；列出 5 项独立遗留任务。无新增生产改动。 | 本报告、`README.md` 阶段状态更新 |

### 阶段成果边界与五组事项区分

| 事项 | 已证实 | 未证实/限制 |
|---|---|---|
| 正式直播链接解析 | T01：正式入口“导入直播链接”真实链接解析成功并创建真实项目，配置为黑色 16:9 1920×1080，37 条真实留言导入并重开保留 | 未执行“下载回放视频”真实整段下载，仅验证下载入口可见（`17-video-empty-with-download-and-local.png`） |
| 短视频导出 | T10：4 个 8 秒 1920×1080 30fps 真实导出文件（黑/绿/图片/合成+音轨）ffprobe 与帧对照通过 | 未做长视频（数分钟级）导出性能与稳定性回归，列为遗留任务 |
| 真机验证 | 真机 HUAWEI NOH-AN00 / Android 12：深浅主题、360dp+font_scale 1.5、真实预览/视频/导出/重开均实际执行并留证 | 横屏、宽屏、其他厂商设备与平板未真机验证；仅有自动化测试与布局代码约束 |
| 新项目默认值 | 无历史配置的新项目实证为黑色 16:9 1920×1080（`project.json` + 单元测试） | V02.1 老用户默认值优先级未修改、未验证，等待专项确认 |
| 人工视觉验收 | 阶段 B 11 张截图已人工视觉审核通过；阶段 C 对 C01、C02、C03 与真实场景抽查 | 阶段 C 未重做阶段 B 全量视觉截图（按用户指示无需重复），人工视觉验收不等同于全量功能回归，功能以阶段 C 实际执行与测试证据为准 |

## 2. 最终验收矩阵

证据路径均相对 `docs/optimization/ux-03-02.1/results/`。

### 2.1 视觉与预览（V01～V07）

| ID | 原始需求 | 实际实现 | 测试方式 | 测试证据 | 最终状态 | 已知限制 |
|---|---|---|---|---|---|---|
| V01 | 复现并区分预览为空、加载、真实背景、Surface/合成问题；用真实素材验证即时反馈，不得硬填示例或改引擎掩盖 | 定位为空 `PreviewFrame` 测试桩问题，生产 `CommentRenderer` 链路本身正常；阶段 C 以真实链接项目 + 真实留言在真机验证多种背景、无留言空态、全屏与时间定位预览 | 阶段 A 源码审计 + 渲染对照；阶段 C 真机预览验证；新增 `CommentRendererAuditTest`（androidTest） | `01-preview-audit.md`、`before/render-black-comments.png`、`before/render-green-comments.png`、`after-c/04`～`08`、`11`、`23`、`27`、`35*` | PASS | 多条留言同屏与播放/暂停切换未单独截图，阶段 C 以真机操作方式验证 |
| V02 | 新建直播链接项目验证黑色 `#000000`、16:9；旧草稿/模板保留；不擅自覆盖用户默认配置 | `ProjectDefaults()` 已为黑色 + `LANDSCAPE_LARGE`（16:9 1920×1080）；新建真实直播链接项目实证；旧项目/模板保持；默认值优先级未改（V02.1 单列） | 单元测试 + 真机新建真实项目检查 `project.json` 基线 | `ProjectDefaultsTest.newProjectsStartOnBlackBackgroundAt1080pLandscape`、`legacyDefaultsKeepTheStoredStyle`、`videoStyleItselfKeepsItsHistoricalDefaults`；`after-c/03-live-link-workspace.png`、`project-draft-snapshot.json` | PASS | 老用户默认值优先级见 2.4 V02.1（DEFERRED） |
| V03 | 二级 Tab 改为统一文字 Tab + 短绿色指示线，≥48dp 点击区，内容独立滚动 | 重写 `WorkspaceSecondaryTabs`：等宽文字 + 26×3dp 指示线 + 分隔线，最小 48dp 触控，空间不足可横滚，`selectableGroup` 保留语义；保留各工具二级 Tab 记忆 | 阶段 B 人工视觉审核 + 真机截图；仪器化测试 | `02-visual-fix.md` §1；`after-b/01`～`09`；`EditorWorkspaceScreenTest.fourToolsOwnContentRememberTabsAndPreservePlayback`、`secondaryTabsStayReachableAt360And390DpWithLargeFont` | PASS | — |
| V04 | 普通选中态统一绿色语义；视频几何蓝色、危险红色保留；不改全局无关组件 | 共享 `ChoiceSurface`、`workspaceSegmentedColors()`、`WorkspaceChoiceChip`，接入字号/字体/时长分段、背景色板、昵称色块、纯色/图片背景、输出尺寸选项；视频蓝框/错误红未动 | 阶段 B 人工视觉审核 + 真机截图；真机操作抽查 | `02-visual-fix.md` §1；`after-b/02`、`03`、`05`、`06`、`07`、`08`、`09`；`after-c/12`～`16` | PASS | — |
| V05 | 预设卡片同排等高、对勾不挤布局、长文案可读、原配色生效 | `Row(IntrinsicSize.Min)` + `weight(1f)` + `fillMaxHeight()`，勾选右下角叠加不参与测量，6 个预设名称与颜色值全部保留；3 列×2 行（窄屏/大字体回退 2 列×3 行） | 阶段 B 人工视觉审核 + 仪器化等高断言 + 阶段 C 真机抽查与小屏回退截图 | `EditorWorkspaceScreenTest.presetAndTextTargetCardsKeepEqualHeightWithoutLayoutShift`；`after-b/01`；`after-c/15`、`37b-small-screen-large-font-preset-grid.png` | PASS | — |
| V06 | 昵称/正文卡片等高、切换不改变布局、独立颜色及 B/I/U 保留 | `IntrinsicSize.Min` 等高 + 叠加勾选；昵称与正文颜色、B/I/U 保持独立状态 | 阶段 B 人工视觉审核 + 仪器化断言 + 阶段 C 真机操作 | 同上仪器化用例；`after-b/03`；`after-c/12`、`13`、`14` | PASS | — |
| V07 | 区分按压与持久选中；统一一级工具胶囊/文字，保留可访问反馈 | 选中态仅图标胶囊 `primaryContainer`，取消整列灰底，仅按压 ripple；最小高度 58dp；四个工具、底部固定导出按钮均保留 | 阶段 B 人工视觉审核 + 仪器化测试 | `02-visual-fix.md` §1；`after-b/01`～`09`；`EditorWorkspaceScreenTest.fourToolsOwnContentRememberTabsAndPreservePlayback` | PASS | — |

### 2.2 阶段 C 修正项（C01～C03）

| ID | 原始需求 | 实际实现 | 测试方式 | 测试证据 | 最终状态 | 已知限制 |
|---|---|---|---|---|---|---|
| C01 | 修复浅色主题下监视器播放控件对比度 | `WorkspaceTokens` 新增 `ViewerAccent #C9F66C`、`ViewerTrack #3D444D`；`WorkspaceSlider` 增加带默认值的颜色参数；`WorkspaceTransport` 进度条传入深色监视器语义色 | 浅/深主题真机截图验证 | `03-regression.md` §3；`after-c/01-light-monitor-controls.png` | PASS | 仅监视器进度条配色调整，未改播放器状态与时间轴 |
| C02 | 真机验证面板滚动可达性，按需修复 Insets | 逐项真机滚动验证颜色/B/I/U、比例与自定义尺寸、布局高级设置、导出区间底部；未发现真实遮挡，未改布局、Insets 与面板高度策略 | 真机滚动与键盘弹出验证 + 截图 | `03-regression.md` §3；`after-c/c02-color-scrolled.png`、`c02-color-dialog-keyboard.png`、`c02-ratio-bottom.png`、`c02-custom-size-keyboard.png`、`c02-layout-advanced.png`、`c02-time-range-bottom.png` | PASS | 未在横屏/其他设备重复验证（归入遗留设备覆盖） |
| C03 | 核实预设网格策略并修正阶段 B 报告描述 | 源码 `count = if (maxWidth >= 345.dp && fontScale <= 1.3f) 3 else 2`；报告修正为 3 列×2 行（窄屏/大字体回退 2 列×3 行）；补充 360dp+font_scale 1.5 真机截图 | 源码审计 + 报告修正 + 真机小屏大字体验证 | `03-regression.md` §3；`02-visual-fix.md` §7；`after-c/37b-small-screen-large-font-preset-grid.png` | PASS | — |

### 2.3 功能与回归验收（T01～T11）

| ID | 原始需求 | 实际实现 | 测试方式 | 测试证据 | 最终状态 | 已知限制 |
|---|---|---|---|---|---|---|
| T01 | 新建真实直播链接项目：默认黑色/16:9；记录默认配置优先级；旧项目不变 | 正式入口解析真实直播链接创建项目“嘿嘿”，基线配置黑色 16:9 1920×1080，导入 37 条真实留言，保存重开一致 | 真机正式业务流程 + 项目快照检查 + 默认值单元测试 | `after-c/03-live-link-workspace.png`、`03b-live-link-reopen.png`、`project-draft-snapshot.json`；`ProjectDefaultsTest.*` | PASS | 未执行回放视频真实下载（见遗留任务 2）；默认值优先级保持现状 |
| T02 | 真实留言时刻、无留言时刻、绿/黑/图片背景；预览反映配置，空态可区分，留言/视频不丢失 | 真机验证真实留言、无留言空态、黑/绿/自定义色/图片背景预览；留言与视频状态保持 | 真机截图与操作 | `after-c/04`～`08`、`32-black-bg-preview.png`、`33-green-bg-preview.png` | PASS | — |
| T03 | 播放中及暂停时切换四工具与二级 Tab：记忆、播放头/状态/配置/素材/区间保持、预览 bounds 不变 | 实际真机切换验证 + 仪器化断言 | 真机操作 + 仪器化测试 | `EditorWorkspaceScreenTest.fourToolsOwnContentRememberTabsAndPreservePlayback`；`after-c/25-export-range-16-24.png`、`27-preview-at21s.png`、`22-video-state-kept.png` | PASS | 未单独保存播放中/暂停切换过程的逐步截图 |
| T04 | 六个预设切换：同排高度一致、对勾不挤布局、原配色生效 | 保留 6 个预设及真实颜色；等高布局与右下角叠加勾选；真机抽查“樱花粉”生效 | 阶段 B 人工视觉审核 + 仪器化测试 + 阶段 C 真机抽查 | `EditorWorkspaceScreenTest.presetAndTextTargetCardsKeepEqualHeightWithoutLayoutShift`；`after-b/01`；`after-c/15` | PASS | 阶段 C 未重拍全部 6 个预设（复用阶段 B 已审核证据） |
| T05 | 昵称/正文切换、色值和 B/I/U：等高、独立设置、无回归 | 独立颜色与格式状态、等高卡片；真机验证切换与色值/B/I/U 操作 | 阶段 B 人工视觉审核 + 仪器化测试 + 阶段 C 真机截图 | `EditorWorkspaceScreenTest.presetAndTextTargetCardsKeepEqualHeightWithoutLayoutShift`；`after-b/03`；`after-c/12`～`14` | PASS | 阶段 C 未重拍阶段 B 已审核的全部交互状态 |
| T06 | 分段选择、一级工具按压/释放：普通选中态统一、无整列灰底、按压反馈与视频蓝框/危险红保留 | 阶段 B 统一选中态与一级工具胶囊；阶段 C 仅做回归抽查 | 阶段 B 人工视觉审核 + 自动化 + 阶段 C 抽查 | `02-visual-fix.md` §1；`after-b/02`、`07`、`09`；`after-c/14`、`15` | PASS | 按压态为瞬态，人工审核基于阶段 B 真机截图/操作 |
| T07 | 360/390dp、字体放大、浅/深主题、横屏/宽屏：无遮挡、可滚动、触控≥48dp、可访问语义、预览尺寸不变 | 360dp + font_scale 1.5 真机验证与浅/深主题验证；`secondaryTabsStayReachableAt360And390DpWithLargeFont` 覆盖 360/390dp | 真机小屏大字体 + 浅色主题截图；仪器化测试 | `after-c/37-small-screen-large-font-workspace.png`、`37b-*`、`01-light-monitor-controls.png`；`after-b/10`、`11`；`EditorWorkspaceScreenTest.secondaryTabsStayReachableAt360And390DpWithLargeFont` | PASS_WITH_LIMITATION | 横屏、宽屏、平板无真机验证，仅有自动化与布局约束，未发现遮挡 |
| T08 | 视频未导入、已导入、链接项目下载入口、替换/移除：原素材流程、Fit/Crop、原声等不丢失 | 真机验证空态（下载入口+本地入口）、真实视频导入、区域缩放/移动、Fit/Crop、替换、移除、原声开关与导出 | 真机操作 + 截图 + 真实导出文件 | `after-c/17`、`18`、`19`、`19a`、`22`、`24`、`29`、`34`、`35a`～`35c`、`36`、`28-export-comp.mp4` | PASS_WITH_LIMITATION | 真实回放整段下载未执行，仅验证入口存在；视频几何算法未改动 |
| T09 | 旧 8:3 项目、模板、自定义尺寸：兼容原配置，不因 UI 改造覆盖数据 | 模板保存/应用真机验证；旧版存储读取与自定义尺寸兼容由既有自动化测试覆盖；未修改项目/模板持久化 | 真机模板流程 + 既有单元/仪器化测试 | `after-c/09-template-saved.png`、`10-preview-template-applied.png`；`ProjectDefaultsTest.legacyDefaultsKeepTheStoredStyle`、`EditorViewModelTest` 相关用例；阶段 C 既有 `OutputSettingsTest`/旧尺寸兼容测试通过 | PASS_WITH_LIMITATION | 未在真机单独创建旧 8:3 项目进行手工回归，仅依据自动化兼容测试与未改持久化代码 |
| T10 | 纯弹幕与完整合成导出：底部入口可用；导出首帧/选定时刻与预览对照；区间、音轨、keepContext 无回归 | 实际用固定底部导出按钮导出 4 个 MP4：黑/绿/图片背景（纯弹幕 H.264 无音轨）与视频合成+音轨，统一 16–24s 区间、+2s 偏移、keepContext 开启；ffprobe 与预览帧对照一致 | 真机实际导出 + ffprobe 检查 + 抽帧拼接对照 | `after-c/25`、`26`、`28`、`28b`、`30`、`31`、`31b`、`32`、`32b`、`33`、`33b`（含 4 组 `.mp4`/`-ffprobe.txt`/`-frame-5s.png`） | PASS | 导出素材为 8 秒短片段；长视频导出性能与稳定性未回归，列为遗留任务 3 |
| T11 | 面板滚动、折叠、全屏、返回、键盘：原交互保留，控件可达，系统导航正常 | C02 真机验证滚动与键盘；全屏预览/合成截图；返回与重开项目保持状态 | 真机操作 + 截图 | `after-c/11-preview-fullscreen.png`、`23-fullscreen-composition.png`、`24-project-reopened-video-kept.png`、`c02-*` 6 张 | PASS | 折叠/展开的每一步未单独截图，阶段 C 真机操作验证通过 |

### 2.4 延期项（V02.1）

| ID | 原始需求 | 实际处理 | 审计与记录 | 最终状态 | 已知限制 |
|---|---|---|---|---|---|
| V02.1 | 老用户默认值优先级：“未主动设置默认值的老用户采用新版默认值、主动保存过的保留用户设置” | 本阶段未修改优先级、未迁移数据；仅完成 `AppPreferencesStore` 源码审计与方案记录（见第 5 章） | 第 5 章默认值优先级审计 | DEFERRED | 现有存储无法可靠区分“旧版自动写入的默认配置”与“用户主动保存的默认配置”，需后续专项设计并确认 |

## 3. 测试结果与证据索引

> 阶段 D 按指令复用阶段 C 已执行的构建、测试与截图证据，未重复运行耗时全量仪器化测试，未重复截图。以下数据来自阶段 C 原始结果文件与报告核对。

### 3.1 构建与测试结果

| 任务 | 结果 | 统计与依据 |
|---|---|---|
| `:app:compileDebugKotlin` / `:app:compileDebugAndroidTestKotlin` | 通过 | 阶段 C `assembleDebug` 与 `connectedDebugAndroidTest` 成功编译安装测试 APK |
| `:app:testDebugUnitTest` | 通过 | 34 个测试套件，224 tests，0 failures，0 errors，0 skipped |
| `:app:assembleDebug` | 通过 | 生成 `app/build/outputs/apk/debug/app-debug.apk`（构建产物，不纳入提交） |
| `:app:lintDebug` | 通过 | 0 errors，111 warnings（均为既有 warning，无新增 error） |
| `:app:connectedDebugAndroidTest` | 183 tests，27 failures，0 errors，0 skipped（15m08s） | 原始 XML `app/build/outputs/androidTest-results/connected/debug/TEST-NOH-AN00 - 12.xml`（`tests=183 failures=27 errors=0 skipped=0`，27 条均为 `<failure>` 且无 `<skipped>`）；HTML `app/build/reports/androidTests/connected/debug/index.html`（183/27/0）。失败分类见第 4 章。 |

阶段 D 补充核对：已直接解析上述 XML 确认 183/27/0/0 与 27 条失败明细；阶段 D 未新增或修改任何测试。

### 3.2 证据索引（相对 `docs/optimization/ux-03-02.1/`）

| 类别 | 位置 | 内容与核查结果 |
|---|---|---|
| 阶段 A | `results/01-preview-audit.md`、`results/before/`（2 张） | 预览根因审计、渲染对照（黑/绿背景 + 真实留言） |
| 阶段 B | `results/02-visual-fix.md`、`results/after-b/`（11 张） | V03～V07 真机截图：预设/字体/颜色/视频/背景/比例/布局/区间/时间同步，含浅色主题 2 张 |
| 阶段 C 报告 | `results/03-regression.md` | T01～T11、C01～C03、测试结果、导出摘要、默认值回归、Git 摘要、未执行项 |
| 正式直播链接项目 | `after-c/03-live-link-workspace.png`、`03b-live-link-reopen.png`、`project-draft-snapshot.json` | 真实链接项目“嘿嘿”、37 条真实留言、基线黑色 16:9 1920×1080、重开配置保持 |
| 真实留言预览 | `after-c/04-preview-real-comments.png`、`05-preview-no-comment.png`、`06-preview-green-bg.png`、`07-preview-custom-bg.png`、`08-preview-image-bg.png`、`11-preview-fullscreen.png`、`23-fullscreen-composition.png`、`27-preview-at21s.png` | 真实留言/无留言/绿/黑/自定义/图片背景、全屏、时间定位；证据充分 |
| 深浅主题 | `after-b/10-light-time-sync.png`、`after-b/11-light-style-color.png`、`after-c/01-light-monitor-controls.png` | 浅色主题二次 Tab/颜色面板及 C01 监视器控件；深色贯穿全部 after-b/after-c 截图 |
| 小屏与大字体 | `after-c/37-small-screen-large-font-workspace.png`、`37b-small-screen-large-font-preset-grid.png` | 360dp + `font_scale 1.5` 工作台与预设网格回退 2 列 |
| 视频导入与几何 | `after-c/17`～`19a`、`22`、`24`、`29`、`34`、`35a`～`35c`、`36` | 空态入口、导入、区域缩放/移动、Fit/Crop、替换、移除、重开保持 |
| 时间偏移与区间 | `after-c/20`、`21`、`21b`、`25` | +0.5s/+2s 偏移证据、导出区间 16–24s |
| 四种导出与帧对照 | `after-c/28*`、`31*`、`32*`、`33*`、`26`、`30` | 合成/图片/黑/绿 4 个 MP4 + ffprobe + 5s 帧 + 预览对照图；均 1920×1080 30fps 8.000s，合成含 AAC 44100Hz 2ch |
| 面板滚动/键盘 | `after-c/c02-*`（6 张） | 颜色 HEX 键盘、自定义尺寸键盘、比例/布局/区间底部可达 |
| 模板保存与恢复 | `after-c/09-template-saved.png`、`10-preview-template-applied.png`、`22`、`24`、`29` | 模板保存与应用、项目重开状态保持 |

证据完整性核查结论：关键场景证据齐全且可复用。存在以下非阻塞证据限制（不影响本次核心验收，但已在矩阵与遗留任务中记录）：

- 无“多条留言同屏”独立截图（阶段 C 真机操作已验证，但未单独留证）。
- 无播放/暂停切换过程逐步截图（由 `22`、`25`、`27` 等状态截图与真机操作覆盖）。
- 无横屏/宽屏、旧 8:3 项目的真机截图（仅有自动化测试覆盖）。
- 无长视频导出文件或性能数据（仅 8 秒短片段导出）。

## 4. 仪器化测试失败分类及基线核查

### 4.1 原始报告核查

- 原始 XML：`app/build/outputs/androidTest-results/connected/debug/TEST-NOH-AN00 - 12.xml`。根节点 `tests=183 failures=27 errors=0 skipped=0`；27 条失败全部是 `<failure>` 元素，无 `<error>`、无 `<skipped>`。HTML：`app/build/reports/androidTests/connected/debug/index.html` 显示 tests 183 / failures 27 / skipped 0，与 XML 一致。
- 27 项构成：23 项 `org.junit.AssumptionViolatedException`、3 项 `java.lang.IllegalArgumentException`（缺少 `/storage/emulated/0/Movies/gate_*.mp4`）、1 项 `@Ignore` 手动 ADB 探针（`ExportKillProbeTest.submitLongExportForKillProbe`，源码注释 `需手动配合 adb 在编码中途 force-stop`，XML 中 failure 文本为空）。
- 为什么被统计为 failure 而不是 skipped/ignored：当前通过 `./gradlew :app:connectedDebugAndroidTest`（AGP 9.4.0 / UTP 测试运行链路）执行时，结果 XML 将上述 27 项全部写入 `<failure>`，连 `assumeTrue` 拒绝与 JUnit `@Ignore` 用例也未被映射为 `<skipped>`（`skipped=0`）。这表明**当前 Gradle/UTP 结果映射口径**把断言假设失败与忽略用例计为失败；但本阶段未深入定位该映射是 AGP 9.4.0 UTP 解析、`androidx.test` runner 版本（1.3.0）还是 XML 生成层所致，具体机制**尚未证实**。

### 4.2 27 项失败明细

| # | 测试类 | 失败用例 | 原因分类 |
|---|---|---|---|
| 1 | `data.export.ExportClipBenchmarkTest` | `measuresASelectedRangeOnTheSameSixMinuteTimeline` | AssumptionViolated（缺少 6 分钟级回放/基准夹具门控） |
| 2 | `data.export.ExportKillProbeTest` | `submitLongExportForKillProbe` | `@Ignore` 手动 ADB force-stop 探针，failure 文本为空 |
| 3–4 | `data.export.engine.CompositionEngineTest` | `exportsBottomRightRegion`、`exportsLeftHalfRegion` | AssumptionViolated（缺外部合成夹具） |
| 5–7 | `diagnostics.RotationSurfaceMatrixTest` | `regressionMatrix`、`compareStyleVariants`、`collectSurfaceGeometry` | `IllegalArgumentException`：缺 `/storage/emulated/0/Movies/gate_720p_normal.mp4`、`gate_720p_rot90.mp4` |
| 8 | `experiment.AacPacketTest` | `preservesAacPayloadAndSourceClock` | AssumptionViolated（缺实验样本门控） |
| 9 | `experiment.CompositionFixtureTest` | `prepareSilentInputs` | AssumptionViolated（缺实验夹具） |
| 10–12 | `experiment.CompositionGateTest` | `recoverAfterOwnerExit`、`measureComposition`、`repeatComposition` | AssumptionViolated（缺实验门控） |
| 13 | `experiment.CompositionOverlayTest` | `matchesHistoricalRowsAndAnimation` | AssumptionViolated（缺实验样本） |
| 14–15 | `experiment.CompositionPlaybackTest` | `prepareLongReplay`、`rendersBeforeAndAfterSeek` | AssumptionViolated（缺长回放样本 `long_30m` 级夹具） |
| 16–22 | `experiment.FfmpegRemuxerProductionTest` | `cancelStopsNativeFfmpeg`、`sequentialRemuxesBothSucceed`、`stalePartialIsCleanedBeforeRemux`、`cancelLeavesNoPartialOrTarget`、`remuxesSampleThreeTimesAndReportsMedian`、`truncatedSourceNeverPublishesInvalidMp4`、`sourceWithoutAudioTrackProducesVideoOnlyMp4` | AssumptionViolated：缺少样本 `cache/smoke/joined.ts` |
| 23 | `experiment.Gate104ReliabilityTest` | `runCase` | AssumptionViolated（缺实验样本） |
| 24 | `experiment.Media3DanmuBenchmarkTest` | `measuresMedia3CanvasOverlayPipeline` | AssumptionViolated（基准夹具门控） |
| 25 | `experiment.NativeMp4RemuxerTest` | `nativeRemuxProducesValidMp4` | AssumptionViolated：缺少样本 `smoke/joined.ts` |
| 26–27 | `experiment.TransformerReplaySmokeTest` | `concatenatedTsTransmuxesAndKeepsPtsGap`（缺 `smoke/joined.ts`）、`hlsUriDirectInputIsSupported`（未引入 media3-exoplayer-hls，设计内跳过） | AssumptionViolated |

均与本轮 UI 修改无关：本轮涉及的 `EditorWorkspaceScreenTest`（3 项）与 `CommentRendererAuditTest` 均通过，无与本轮修改直接相关的真实失败。

### 4.3 历史基线核查

- 历史文档 `docs/optimization/mobile-ux-redesign/implementation/06-test-report.md`：
  - 早期 `./gradlew :app:connectedDebugAndroidTest` 运行 119 个用例，通过 90 / 失败 29 / 跳过 0，29 项全部集中在媒体/导出管线，归因为没有设备侧夹具、通知权限或既有断言问题；同文档明确说明未做改造前代码的对照复跑，是按证据归类为既有环境/夹具问题（第 22、47 行附近）。
  - 后续用 `am instrument` 直接执行全量 167 例：**0 失败**，通过 143 / 跳过 23 / ignored 1；并明确列出 23 项跳过全部为 `assumeTrue` / 参数门控的实验与基准用例（`FfmpegRemuxerProductionTest`(7)、`CompositionGateTest`(3)、`CompositionEngineTest`(2)、`CompositionPlaybackTest`(2)、`TransformerReplaySmokeTest`(2)、`ExportClipBenchmarkTest`、`AacPacketTest`、`CompositionFixtureTest`、`CompositionOverlayTest`、`Gate104ReliabilityTest`、`Media3DanmuBenchmarkTest`、`NativeMp4RemuxerTest`），与当前 23 项失败的测试类分布完全对应；`@Ignore` 1 项对应当前 `ExportKillProbeTest`。
- 结论（严格表述）：**23 项假设门控失败与 1 项 `@Ignore` 在历史 `am instrument` 口径下被记为 skipped/ignored、并非功能回归，有历史基线佐证；3 项 `RotationSurfaceMatrixTest` 依赖外部 `gate_*` 诊断素材属于环境依赖。但尚未建立与当前 `./gradlew :app:connectedDebugAndroidTest`（AGP 9.4.0 / UTP）相同口径的历史基线，当前口径把 AssumptionViolatedException 与 @Ignore 记为 failure 且 skipped=0 的具体原因尚未查明。整体归类为：疑似既有环境或测试治理问题，部分有历史基线佐证，尚未通过同口径基线证明。**
- 按指令未为获取基线而修改当前工作区、未回退或切换历史提交、未修改测试运行器、未删除/跳过/弱化任何断言。

### 4.4 遗留测试问题清单

| 测试类 | 失败原因 | 影响范围 | 复现条件 | 后续处理建议 |
|---|---|---|---|---|
| `experiment.FfmpegRemuxerProductionTest`（7）、`experiment.NativeMp4RemuxerTest`、`experiment.TransformerReplaySmokeTest` 等 12 个实验/基准类共 23 项 | `assumeTrue` 门控：缺 `smoke/joined.ts`、`long_30m` 级长回放或对应实验素材 | 媒体/导出实验与基准测试治理；不影响生产功能 | 无设备侧夹具执行全量 `connectedDebugAndroidTest` | 单独专项：明确实验测试目录与 CI 配置，按需推送夹具或迁移为显式 Gradle 测试任务/标签，不改生产代码 |
| `diagnostics.RotationSurfaceMatrixTest`（3 项） | 缺少 `/storage/emulated/0/Movies/gate_720p_normal.mp4`、`gate_720p_rot90.mp4` 外部诊断素材 | 诊断类测试可重复性 | 设备未预置 `gate_*` 文件 | 在专项中补充诊断素材准备脚本或改为从测试资产注入 |
| `data.export.ExportKillProbeTest.submitLongExportForKillProbe`（1 项） | `@Ignore` 手动 ADB force-stop 探针，被当前运行口径计为 failure | 全量仪器化结果呈现 | 全量执行 `connectedDebugAndroidTest` | 专项中确认该手动探针是否应移出常规测试集（需人工确认，本阶段不动） |
| 测试结果映射机制（`connectedDebugAndroidTest` vs `am instrument`） | 同口径差异：Assumption/忽略用例被记为 failure、skipped=0 | 后续所有自动化验收统计口径 | 使用 AGP 9.4.0 UTP 运行含 assumption/`@Ignore` 的测试 | 专项核对 AGP 9.4.0 与 `androidx.test` 版本的行为，建立同口径基线后再调整测试治理 |

## 5. 默认值优先级审计（V02.1）

本阶段仅做源码审计与方案记录，**未修改任何代码、未执行数据迁移**。源码位置：

- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/AppPreferencesStore.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/StyleStore.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/AppPreferences.kt`

### 5.1 现有行为

- `ProjectDefaults` 默认值：`size = VideoSize.LANDSCAPE_LARGE`（16:9 1920×1080）、`background = VideoStyle.BLACK`（`#000000`）、`text = DanmuTextStyle()`、`row = 68`、`visible = 6`、`animationMs = 250`。因此**全新安装、无任何旧版记录**时新建项目即为黑色 16:9 1080p，已由 T01 与 `ProjectDefaultsTest.newProjectsStartOnBlackBackgroundAt1080pLandscape` 证实。
- `loadDefaults()` 逻辑：若 `workspace_preferences` 中已存在 `default_font_px`，直接按现存 `default_*` 键还原；否则读取旧版 `video_settings`（`StyleStore.read()`），存在则经 `ProjectDefaults.fromLegacy` 映射，否则使用新版 `ProjectDefaults()`，并**立即将结果写入同一组 `default_*` 键**（`writeDefaults`）。
- `updateDefaults()` 也写入同一组 `default_*` 键；`AppPreferencesStore` 无任何来源、版本或“用户显式保存”标记字段。
- 旧版 `video_settings` 由旧版样式保存行为写入，包含 `size`/`background`/`font`/`row`/`visible`/`animation`/`offset`/`duration` 等键，无法判断其内容是“旧版自动保存的最后一次使用样式”还是“用户主动保存的默认值”。

### 5.2 能否区分两种配置

**结论：不能可靠区分。** 原因：

1. 旧版自动保存的最后样式与用户主动保存的默认值在旧存储中没有区分标记；
2. `loadDefaults()` 在首次读取时把旧样式或新版默认值写入同一组 `default_*` 键，与 `updateDefaults()` 用户主动保存写入的键完全一致；
3. 一旦首次读取完成，后续读取无法知道 `default_*` 是来自旧版迁移、系统默认落盘还是用户主动保存。

因此“未主动设置默认值的老用户采用新版默认值，而主动保存过默认值的用户保留设置”无法仅凭现有存储无歧义实现，存在误覆盖用户已保存默认值的风险。若强行按“旧 `video_settings` 存在即视为主动保存”实现，会把大量旧版自动保存过样式的老用户误判为主动设置，从而保留旧样式（可能含旧绿色/旧比例），与原建议方案相冲突。

### 5.3 建议方案（仅记录，后续专项确认）

| 场景 | 建议行为 |
|---|---|
| 全新安装 | 黑色、16:9、1920×1080（现状已满足） |
| 未主动设置默认值的老用户 | 采用新版默认值；需要专项决定如何判定“未主动设置” |
| 主动保存过默认值的用户 | 保留用户设置（需要新增可辨识的“显式保存”来源标记或在后续版本开始记录来源） |
| 历史项目 | 保持项目自身原有配置，不受默认值变化影响 |
| 已有模板 | 保持现有应用语义（仅替换背景/选区/文字/布局，保留当前尺寸与时间同步） |
| 恢复系统默认值 | 恢复新版默认值（黑色 16:9 1920×1080） |

### 5.4 后续专项确认点与风险

- 需要决定“主动保存过的默认值”的历史数据是否可接受统一按用户配置保留（保守方案，改动最小），或是否引入一次性迁移/来源标记（风险较高，需处理无法区分的历史记录）。
- 不得删除旧版 `video_settings`；不得在未确认前覆盖任何已有 `default_*` 键。
- 迁移/优先级调整必须单独任务、单独测试（含旧数据模拟、模板兼容、恢复默认值、历史项目不受影响）。
- 本阶段未执行上述任何改动；V02.1 标记 `DEFERRED`。

## 6. 完整 Git Diff 审计

审计基准：`git status --short`、`git diff --stat`、`git diff` 全量、`git ls-files --others --exclude-standard`（156 个未跟踪文件）。全部改动均为阶段 A/B/C 未提交成果，本阶段未改动、未回退、未删除任何已有文件，仅新增本报告并更新 `README.md`。

### 6.1 已修改文件（9 个）

| 文件 | 归属 | 审计结论 |
|---|---|---|
| `app/src/main/java/.../ui/components/DanmuStyleEditor.kt` | 阶段 B | 预设/昵称/正文/格式卡片等高布局与叠加勾选、`testTag`；3 列×2 行/回退 2 列策略仍在；保留原配色与业务值 |
| `app/src/main/java/.../ui/components/VideoPictureInputs.kt` | 阶段 B | 背景色板改用 `WorkspaceChoiceChip`，仅 UI 选中态 |
| `app/src/main/java/.../ui/components/WorkspaceInputs.kt` | 阶段 B | 新增共享 `ChoiceSurface`、`workspaceSegmentedColors()`、`WorkspaceChoiceChip`，统一选中态与 48dp 高度 |
| `app/src/main/java/.../ui/components/WorkspaceSlider.kt` | 阶段 C | 新增带默认值的 `activeColor`/`disabledColor`/`trackColor` 可选参数，旧调用行为不变 |
| `app/src/main/java/.../ui/editor/EditorToolPanels.kt` | 阶段 B | `BackgroundOption`/`OutputSizeOption` 改用 `ChoiceSurface` 与固定勾选占位 |
| `app/src/main/java/.../ui/editor/EditorWorkspaceScreen.kt` | 阶段 B + C | 一级工具胶囊选中态/58dp；监视器进度条传入 `ViewerAccent`/`ViewerTrack`；未改 Tab 结构与底部导出入口 |
| `app/src/main/java/.../ui/theme/WorkspaceTokens.kt` | 阶段 C | 新增 `ViewerAccent = #C9F66C`、`ViewerTrack = #3D444D` |
| `app/src/main/res/values/editor_workspace_strings.xml` | 阶段 B | 新增 6 个二级 Tab 字符串 |
| `app/src/androidTest/.../ui/editor/EditorWorkspaceScreenTest.kt` | 阶段 B | 新增等高/布局稳定、四工具状态保持、360/390dp 大字体等测试 |

### 6.2 未跟踪的应用文件（2 个）

| 文件 | 归属 | 审计结论 |
|---|---|---|
| `app/src/main/java/.../ui/components/WorkspaceTabs.kt` | 前序 UX-03-02 新建、阶段 B 重写 | 生产 UI 组件（二级 Tab），无调试代码、无硬编码测试数据 |
| `app/src/androidTest/.../data/export/CommentRendererAuditTest.kt` | 阶段 A 新增 | 审计用仪器化测试，调用生产 `CommentRenderer` 校验渲染输出，属测试资产 |

### 6.3 禁止修改范围核查

| 检查项 | 结论 |
|---|---|
| Media3、FFmpeg、MediaCodec、MediaMuxer、Transformer、EGL/GL 同步、生产渲染引擎 | 未修改（不在 Diff 中） |
| `NormalizedRect`、`CompositionPlan`、视频几何算法 | 未修改 |
| 时间偏移、`keepContext`、导出区间语义 | 未修改（导出仅调用既有参数，实际导出验证无回归） |
| 音轨处理、原声开关 | 未修改 |
| 历史项目与模板存储（项目/模板持久化） | 未修改（`data/` 下无改动） |
| 默认值优先级（`AppPreferencesStore`、`StyleStore`） | 未修改 |
| 正式直播链接导入业务流程 | 未修改（Diff 仅 UI 与测试） |
| 正式产品独立 LRC 导入入口 | 未恢复；阶段 B 使用的 `sample.lrc` 本地链接为 debug 既有能力，仅用于测试，正式 T01 使用真实直播链接 |
| 固定导出按钮、一级工具/二级 Tab 结构、分辨率与比例配置结构、工作台整体设计 | 未改动（迁移与重设计留给 UX-03-03/04） |
| 临时 debug 代码、`TODO`/`FIXME`/`println`、硬编码测试数据、无用资源或诊断逻辑 | 在 Diff 中未发现；无敏感密钥/凭据 |

### 6.4 发现项（仅记录，未删除、未修改既有文件）

1. `results/03-regression.md` 第 14 行包含真机设备序列号，**建议在提交前脱敏**（本报告不复述该序列号）。
2. `results/01-preview-audit.md` 中 Markdown 链接包含本机绝对路径（`file:///Users/...`），属本地环境路径，提交前可按需要改为相对路径。
3. `results/after-c.zip`（10M）为 `after-c/` 的重复压缩归档，属临时归档产物，建议不纳入提交。
4. `results/after-c/` 下 4 个短导出 MP4（`28-export-comp.mp4` 961K、`31-export-image.mp4` 1.4M、`32-export-black.mp4` 481K、`33-export-green.mp4` 548K，合计约 3.4M）未被 `.gitignore` 忽略；作为导出证据有用，是否提交需按仓库大文件策略确认。
5. `docs/screenshots/ux03-02/`（9 张 PNG，约 1.2M）为前序 UX-03-02 的未跟踪截图，与本阶段 UX-03-02.1 无直接关系，建议与本次提交分开处理。
6. `.DS_Store`（3 处）已被 `.gitignore` 规则忽略，不会进入提交；按指令未删除。
7. `app/build/` 下测试 XML/HTML/Lint 报告、APK 等构建产物均不在 Git 跟踪范围（未出现在 `git status`），不得提交。

## 7. 建议提交文件清单

建议提交范围（需人工确认后自行执行，本阶段未执行 `git add` 或 `git commit`）：

| 类别 | 建议纳入 | 说明 |
|---|---|---|
| 生产代码（9 文件） | `ui/components/WorkspaceTabs.kt`（新增）、`ui/components/WorkspaceInputs.kt`、`ui/components/DanmuStyleEditor.kt`、`ui/components/VideoPictureInputs.kt`、`ui/components/WorkspaceSlider.kt`、`ui/editor/EditorWorkspaceScreen.kt`、`ui/editor/EditorToolPanels.kt`、`ui/theme/WorkspaceTokens.kt`、`res/values/editor_workspace_strings.xml` | 阶段 B/C 全部 UI 改造与 C01 配色修复 |
| 自动化测试（2 文件） | `androidTest/.../ui/editor/EditorWorkspaceScreenTest.kt`、`androidTest/.../data/export/CommentRendererAuditTest.kt`（新增） | 等高布局、状态保持、大字体、渲染审计 |
| 设计与验收文档 | `docs/optimization/ux-03-02.1/` 下的 `README.md`、`TRAE_START.md`、`design/**`、`docs/**`、`prompts/**`、`results/*.md` | 交付包、设计规范与阶段报告；提交前建议完成 6.4 第 1、2 项脱敏/路径处理 |
| 必要截图 | `results/before/`（2 张）、`results/after-b/`（11 张）、`results/after-c/` 下全部 PNG（含预览对照图） | 阶段 A 对照、阶段 B 视觉验收、阶段 C 回归证据 |
| 导出证据与视频测试产物 | `after-c/` 下 4 个 MP4、4 个 `-ffprobe.txt`、`project-draft-snapshot.json` | 短导出产物约 3.4M；如仓库不接受二进制视频可仅保留 ffprobe/抽帧对照图，由用户决定 |
| 不建议纳入 | `results/after-c.zip`（10M 重复归档）、`.DS_Store`（已忽略）、`app/build/**`、APK、Gradle 缓存 | 临时归档/构建/系统产物 |
| 与本阶段无关的历史修改 | `docs/screenshots/ux03-02/`（9 张前序截图） | 建议由用户确认是否单独提交或排除 |

建议提交信息：

```text
refactor(editor): unify workspace UI and verify preview-export consistency
```

提交前检查清单：确认不包含 APK、`app/build/`、`.DS_Store`、`after-c.zip`、设备序列号与本地绝对路径；确认 `git diff --cached --stat` 范围内只有上述 UI/测试/文档变更。

## 8. 遗留问题及影响范围（独立遗留任务，不纳入 UX-03-03）

| # | 遗留任务 | 现状与影响范围 | 建议处理 |
|---|---|---|---|
| 1 | 历史仪器化测试分类与治理 | 全量 `connectedDebugAndroidTest` 183 项中 27 项失败（23 假设门控 + 3 缺外部诊断素材 + 1 `@Ignore` 探针），导致自动化结果长期呈红色；历史 `am instrument` 口径曾为 0 失败/23 skipped/1 ignored，同口径基线缺失 | 单独专项：核对 AGP 9.4.0 UTP 与 `androidx.test` 映射口径，分离实验/基准/手动探针测试任务，补齐诊断素材准备流程；不修改生产代码 |
| 2 | 真实直播回放下载完整链路验证 | 仅验证下载入口存在与真实链接解析，未执行整段回放下载、转码/存储与后续编辑导出全链路 | 单独专项：使用合适长度真实回放验证下载、进度、取消、恢复、存储与导出联动 |
| 3 | 长视频导出性能与稳定性回归 | 真实导出证据均为 8 秒 1920×1080 30fps 片段；数分钟级素材的编码耗时、长时间稳定性、取消/恢复未回归 | 单独专项：在不同设备与长度上记录耗时、帧率、音画同步、内存与取消清理 |
| 4 | V02.1 老用户默认值兼容策略 | 现有 `AppPreferencesStore` 无法区分旧版自动样式与用户主动保存默认值；当前老用户可能继续沿用旧默认（含旧绿色/旧比例），与新版默认不一致 | 按本报告第 5 章专项确认判定策略与是否需要来源标记/一次性迁移（不得删除旧 `video_settings`） |
| 5 | 未覆盖的设备、横屏与宽屏场景 | 真机仅验证 HUAWEI NOH-AN00 Android 12 竖屏（384dp 及临时 360dp+大字体）；横屏、宽屏、平板、其他厂商系统无真机证据 | 单独专项：补充横屏/宽屏/多设备视觉与触控/插图回归 |

以上遗留任务均**不与 UX-03-03 混入**；进入 UX-03-03 时不自动处理。

## 9. 是否满足结束 UX-03-02.1 的条件

**结论：满足结束 UX-03-02.1 的条件（待人工最终确认）。**

依据：

- V01～V07 全部 PASS（V01 根因定位与真实预览验证、V02 新建默认值已验证、V03～V07 人工视觉审核通过并有自动化与真机证据）。
- C01～C03 全部 PASS（浅色监视器对比度修复、面板可达性与键盘验证、网格策略与报告修正）。
- T01～T11 无 FAIL：9 项 PASS、3 项 PASS_WITH_LIMITATION（T07 横屏/宽屏仅自动化覆盖、T08 未执行真实回放整段下载、T09 未真机手建旧 8:3 项目），限制均明确记录且不涉及核心缺陷。
- 编译、单元测试（224/0）、Lint（0 error）通过；仪器化无本轮新增回归失败，27 项历史/环境/治理失败已归档说明，未伪造为通过。
- 真实预览、真实直播链接项目、真实视频与四种真实导出、帧对照、默认值与历史数据回归均有可复用证据。
- V02.1 明确 DEFERRED 并完成源码审计与建议方案记录，未擅自迁移。
- 未修改任何禁止范围，未恢复独立 LRC 入口，无新增生产代码遗留问题。

未满足为 `FAIL` 的条件：无真实功能缺陷；无 `BLOCKED` 项阻塞本轮验收。

## 10. 是否建议进入 UX-03-03

**建议：在人工审核通过本报告并确认提交清单后，可进入 UX-03-03（V08–V09 相关范围）。** 本阶段不自动进入。

前置与边界提醒：

- 需人工确认的事项：`03-regression.md` 设备序列号脱敏、`01-preview-audit.md` 本地绝对路径处理、4 个导出 MP4 是否随文档提交、`docs/screenshots/ux03-02/` 的前序截图是否纳入或排除、`after-c.zip` 排除。
- UX-03-03 若涉及固定导出按钮迁移与顶部输出规格浮层，应沿用既有阶段范围与验收标准，不顺手处理 V02.1 默认值迁移、历史测试治理、真实回放下载与长视频导出等第 8 章遗留任务。
- 本阶段到此停止，等待人工审核。

