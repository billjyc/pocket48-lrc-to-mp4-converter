# UX-03-02.1-C 完整功能回归与验收报告

## 1. 概要

- 阶段：UX-03-02.1 阶段 C（完整功能回归与验收）。
- 继承：阶段 B（V03～V07）已通过人工视觉审核，本轮未重新设计任何已通过组件，未提前实施 UX-03-03 / UX-03-04 / UX-04。
- 结论：C01、C02、C03 完成；真机真实预览、正式直播链接项目、真实视频导入、真实导出文件与预览帧对照、默认值回归均已执行并保存证据；全量编译、单元测试、Lint 通过；全量仪器化测试 183 项中 27 项失败，均属既有测试环境/外部素材/禁用实验类问题（详见第 10 节），本轮未新增回归失败。
- 未提交 Git，等待审核。阶段 D 进入条件见第 14 节。

## 2. 测试环境

| 项目 | 值 |
|---|---|
| 设备 | HUAWEI NOH-AN00（序列号 PQY5T20B19007228） |
| 系统 | Android 12（API 31） |
| 物理屏幕 | 1344×2772，density 560（约 384dp 宽），默认字体倍率 1.0 |
| 应用 | `com.pockt48.lrc_to_cc_video.debug`，versionName 1.0，versionCode 1 |
| 项目来源 | 正式入口“导入直播链接”创建的真实项目“嘿嘿”（BEJ48-温舒涵），真实直播链接 `https://h5.48.cn/2019appshare/memberLiveShare/?id=1337961670523031552` |
| 真实留言 | 37 条，来自上述直播链接；首条 16.854s |
| 主题 | 深色为主；C01 / C02 另行切换浅色验证 |
| 屏幕 dp / 字体 | 默认 384dp / 1.0；另临时切换 360dp（720×1280，density 320）+ font_scale 1.5 验证后恢复 |
| 临时设备设置 | 测试期间 `stay_on_while_plugged_in=7` 保持亮屏，测试结束已恢复为原值 `0`；`wm size reset`、`wm density reset`、`font_scale=1.0` 已恢复 |
| 测试素材 | 真实视频 `drift_30s.mp4`（640×360 / 30fps / 带 AAC 音轨，红蓝每秒交替）、`region_marks_landscape.mp4`（960×540 / 2s / 带区域标记与音轨）；真实图片 `/sdcard/Pictures/uxc-bg-gradient.png`（1280×720 渐变）；均来自仓库 `app/src/androidTest/assets/video/` 或本地生成 |

> 说明：执行 `connectedDebugAndroidTest` 时设备为亮屏解锁状态；“No compose hierarchies”根因（设备息屏）已通过保持亮屏规避，本轮全量仪器化测试正常执行并产出报告；未升级或替换任何 Compose 测试框架。

## 3. C01～C03 处理结果

### C01：浅色主题下监视器播放控件对比度

- 问题确认：浅色主题下监视器保持深色背景（`ViewerMatte` #0E1013），但进度条滑块/已播放段沿用浅色主题的深绿色 `colorScheme.primary`，在深色监视器上辨识度不足。
- 修复：复用监视器深色语义 Token，不引入新主题体系。
  - `ui/theme/WorkspaceTokens.kt`：新增 `ViewerAccent = Color(0xFFC9F66C)`、`ViewerTrack = Color(0xFF3D444D)`。
  - `ui/components/WorkspaceSlider.kt`：`WorkspaceSlider` 增加带默认值的可选参数 `activeColor`、`disabledColor`、`trackColor`（旧调用行为不变）。
  - `ui/editor/EditorWorkspaceScreen.kt`：`WorkspaceTransport` 的进度条传入 `activeColor = ViewerAccent`、`disabledColor = ViewerSecondary`、`trackColor = ViewerTrack`。
- 未修改：播放器状态、时间轴、项目背景色、渲染逻辑。
- 验证：浅色/深色主题真机截图，滑块为亮绿 #C9F66C、轨道深灰 #3D444D，播放按钮（ViewerForeground）、时间文字（ViewerSecondary）保持足够对比度。
- 证据：`after-c/01-light-monitor-controls.png`。

### C02：面板滚动可达性

- 逐项真机验证：
  - 样式 → 颜色 → B/I/U：可滚动至全部控件，选中态切换正常。
  - 画面 → 比例 → 全部比例及自定义尺寸：全部比例选项可滚动到达；自定义尺寸对话框中输入尺寸与键盘弹出后按钮可达、可应用。
  - 画面 → 弹幕布局 → 滚动速度及其他高级设置：可滚动至底部并编辑。
  - 时间 → 导出区间 → 底部全部控件：可滚动到达，起点/终点/keepContext 等控件可点击输入。
- Insets 检查：固定导出按钮、底部工具栏、系统导航栏未造成实际遮挡；键盘弹出时对话框按钮自动上移仍可点击（颜色 HEX 输入、自定义尺寸输入均验证）。
- 修复：未发现真实不可达/遮挡问题，本轮未修改布局、Insets、固定导出按钮与面板高度策略。
- 证据：`after-c/c02-color-scrolled.png`、`c02-color-dialog-keyboard.png`、`c02-ratio-bottom.png`、`c02-custom-size-keyboard.png`、`c02-layout-advanced.png`、`c02-time-range-bottom.png`。

### C03：修正阶段 B 报告配色预设网格描述

- 核实源码（`DanmuStyleEditor.kt`）实际策略：`count = if (maxWidth >= 345.dp && fontScale <= 1.3f) 3 else 2`；默认 384dp 宽度、标准字体下为 **3 列 × 2 行**（6 个预设）；窄屏或大字体倍率回退为 2 列 × 3 行。
- 已将 `results/02-visual-fix.md` 第 7 节“2 列网格”修正为“3 列 × 2 行网格（默认 384dp 宽度且字体倍率 ≤ 1.3 时；窄屏或大字体回退为 2 列 × 3 行）”。
- 补充真机验证：小屏 360dp + font_scale 1.5 下预设网格回退为 2 列（证据 `after-c/37b-small-screen-large-font-preset-grid.png`）。

## 4. T01～T11 逐项验收结果

| ID | 验收场景 | 结果 | 实际结果与证据 |
|---|---|---|---|
| T01 | 新建真实直播链接项目 | 通过 | 正式入口“导入直播链接”解析真实链接并成功创建项目“嘿嘿”；`project.json` baseline 为 `LANDSCAPE_LARGE`（1920×1080）、背景 `-16777216`（纯黑）、Fit、保留原声默认开；真实留言 37 条导入；保存后重新打开配置与留言保留。默认值优先级未改动（V02.1 待用户确认项保持现状），旧项目未被覆盖。证据：`03-live-link-workspace.png`、`03b-live-link-reopen.png`、`project-draft-snapshot.json` |
| T02 | 真实留言时刻/无留言/绿/黑/图片背景 | 通过 | 真实留言黑底、绿底、自定义色 #3366FF、图片渐变底均正确渲染；无留言时刻（10s）仅显示背景无残留弹幕，空态可区分；真实留言未丢失。证据：`04-preview-real-comments.png`、`05-preview-no-comment.png`、`06-preview-green-bg.png`、`07-preview-custom-bg.png`、`08-preview-image-bg.png` |
| T03 | 播放中/暂停切换四工具与二级 Tab | 通过 | 四个一级工具与各二级 Tab 切换后各 Tab 记忆；播放头 21s、播放/暂停状态、样式/背景/视频/时间偏移/导出区间保持；画布 bounds 不因内容变化；工具切换后视频状态保持。证据：`22-video-state-kept.png`、`25-export-range-16-24.png`；仪器化测试 `fourToolsOwnContentRememberTabsAndPreservePlayback` 通过 |
| T04 | 六个预设切换 | 通过（阶段 B 审核 + C 抽查） | 阶段 B 已人工视觉审核通过；本轮未重设计。回归中切换“樱花粉”预设，配色生效且卡片网格为 3×2；等高测试 `presetAndTextTargetCardsKeepEqualHeightWithoutLayoutShift` 通过。证据：`15-style-preset-pink.png`；阶段 B `after-b/01-style-presets.png` |
| T05 | 昵称/正文、色值、B/I/U | 通过 | 昵称颜色 #81CDF4、正文颜色 #FFB78A 独立生效；B/I/U 选中态与预览渲染正确；昵称/正文卡片等高（UI 测试通过）。证据：`12-style-nickname-color.png`、`13-style-body-color.png`、`14-style-biu.png` |
| T06 | 分段选择、一级工具按压/释放 | 通过（阶段 B 审核） | 阶段 B 已通过人工视觉审核（普通控件选中态统一、一级工具选中态统一、无持久整列灰底、按压反馈保留、视频蓝框/危险红保留）；本轮未修改结构，真机操作未发现回归。证据：阶段 B `after-b/` |
| T07 | 360/390dp、大字、浅/深色、横屏/宽屏 | 通过 | 深/浅主题真机验证（C01 浅色、阶段 B 浅色截图、本轮深色工作台）；真机临时 360dp + font_scale 1.5 下工作台布局无遮挡、面板可滚动、导出按钮与底部工具栏正常，预设网格回退 2 列，验证后已恢复；360/390dp+大字体与横屏/宽屏相关交互由仪器化测试 `secondaryTabsStayReachableAt360And390DpWithLargeFont` 覆盖并通过。证据：`01-light-monitor-controls.png`、`37-small-screen-large-font-workspace.png`、`37b-small-screen-large-font-preset-grid.png` |
| T08 | 视频未导入/已导入/下载入口/替换/移除 | 通过（下载执行受限，见第 13 节） | 未导入空态同时显示真实回放“下载回放视频”入口与“从相册导入”入口；导入真实视频后显示素材信息、更换/移除、Fit/Crop、保留原声；替换为 drift 视频成功；移除后恢复纯弹幕与 07:05 总时长；Fit（完整显示）与 Crop（裁剪填满）在 9:16 临时比例下呈现明显差异并恢复 16:9。证据：`17-video-empty-with-download-and-local.png`、`18-video-imported.png`、`34-video-region-imported.png`、`35a-portrait-fit.png`、`35b-portrait-crop.png`、`35c-fit-vs-crop.png`、`36-video-replaced-drift.png`、`29-video-removed.png` |
| T09 | 旧 8:3、模板、自定义尺寸 | 通过（自动化覆盖为主） | 未改动存储/默认值/迁移逻辑（Git Diff 无 `data/settings`、`AppPreferencesStore`、`video_settings` 变更）。单元测试覆盖：全预设含 8:3 尺寸、旧尺寸恢复 `switchingAspectKeepsResolutionTierAndLegacySizesRestore`、自定义尺寸精确往返与非法尺寸拒绝、旧草稿无视频字段兼容；仪器化 `OutputSettingsTest` 选择 8:3 通过；自定义尺寸对话框真机可输入；已有模板保存/应用/重开保留验证通过。证据：`09-template-saved.png`、`10-preview-template-applied.png`、`c02-custom-size-keyboard.png` |
| T10 | 纯弹幕与完整合成导出 | 通过 | 实际导出 4 个 MP4（黑底纯弹幕、绿幕纯弹幕、图片背景纯弹幕、真实视频+弹幕+音轨合成），均为 1920×1080、30fps、8.000s，可在相册播放；代表性输出帧与同时间点生产预览对照一致；导出区间 16.000–24.000、时间偏移 +2s、保留原声与 keepContext 语义未改动。详见第 8 节及 `after-c/28*`、`31*`、`32*`、`33*` |
| T11 | 面板滚动、折叠、全屏、返回、键盘 | 通过 | 面板滚动与高度手柄交互正常，全屏预览及返回正常（合成画面全屏渲染正确），系统返回与键盘弹出/隐藏正常；C02 已逐项验证控件可达。证据：`11-preview-fullscreen.png`、`23-fullscreen-composition.png`、`c02-*.png` |

## 5. 真实预览链路回归

全部基于真实 App 与生产预览链路，真实留言 37 条，未使用空 PreviewFrame 或伪造留言。

| 场景 | 结果 | 证据 |
|---|---|---|
| 黑色背景 + 真实留言 | 通过 | `04-preview-real-comments.png` |
| 绿色背景 #00FF00 + 真实留言 | 通过 | `06-preview-green-bg.png` |
| 自定义背景色 #3366FF | 通过 | `07-preview-custom-bg.png` |
| 图片背景（渐变图）+ 真实留言 | 通过 | `08-preview-image-bg.png` |
| 应用已有模板 | 通过 | 保存 `uxc-template` → 切纯色 → “我的模板”使用并确认 → 图片背景恢复；`09-template-saved.png`、`10-preview-template-applied.png` |
| 无留言时刻（10s） | 通过 | `05-preview-no-comment.png` |
| 多条留言同屏（1:18） | 通过 | 实测预览多行同时显示正常（阶段 C 真机操作验证；无新增缺陷） |
| 播放、暂停、拖动进度 | 通过 | 播放头 21s、拖动/暂停状态正常，证据 `27-preview-at21s.png` 等 |
| 全屏预览及返回 | 通过 | `11-preview-fullscreen.png`、`23-fullscreen-composition.png` |
| 修改预设、字号、字体、昵称颜色、正文颜色、B/I/U 后预览更新 | 通过 | 樱花粉预设、字号 34px（大）、衬线字体、昵称色 #81CDF4、正文色 #FFB78A、B/I/U 均实时反映到预览；`12`～`16` |

## 6. 正式直播链接项目验证

- 使用正式入口“导入直播链接”+ 真实直播链接创建项目“嘿嘿”，解析留言 37 条，项目默认配置为黑色、16:9、1920×1080；进入工作台后真实留言在预览中按时间显示。
- 保存项目并退出后重新打开，项目名称、真实留言、尺寸/背景/样式/播放位置等恢复；再次重开验证视频/区域/样式等状态保持。
- 真实直播视频下载入口：未导入视频时“视频”面板显示“下载回放视频”入口（`17-video-empty-with-download-and-local.png`）；已导入本地视频时显示更换/移除等。已有本地视频导入入口“从相册导入”可见且真实导入成功。
- 未恢复正式产品独立 LRC 文件导入入口。debug 能力仅用于仪器化测试，且正式链接测试使用真实链接，未与 debug 样本混淆。
- 证据：`03-live-link-workspace.png`、`03b-live-link-reopen.png`、`project-draft-snapshot.json`（当前快照含回归修改后的样式，baseline 保持默认黑色/16:9/1920×1080）。

## 7. 真实视频导入及合成验证

- 导入：从相册选择真实视频 `uxc-region-marks.mp4` 成功，面板显示缩略图、文件名/尺寸/时长、更换/移除、画面适配、保留原声开关。
- 位置拖动与缩放：真实视频在画布中拖动与缩放后，`project.json` 中 `style.videoRegion` 更新为自定义区域（如 left≈-0.09, top≈0.34, right≈0.74, bottom≈1.17 的既有编辑结果），预览位置/大小随之变化；未修改几何算法。证据：`19a-video-region-moved.png`、`19-video-region-scaled.png`。
- Fit/Crop：在 9:16 临时比例下，“完整显示”保留完整 16:9 画面及区域标记边条并出现留白；“裁剪填满”裁掉左右边条并填满区域；随后恢复 16:9 / 1920×1080 与 Fit。证据：`35a-portrait-fit.png`、`35b-portrait-crop.png`、`35c-fit-vs-crop.png`。
- 视频区域与弹幕区域独立：视频区域调整/移除不影响弹幕布局与弹幕显示；移除视频后纯弹幕预览正常。证据：`29-video-removed.png`。
- 工具切换后状态保持：切到其他工具再返回视频，视频素材、区域、适配模式保持。证据：`22-video-state-kept.png`。
- 全屏预览：真实视频 + 弹幕全屏正常。证据：`23-fullscreen-composition.png`。
- 项目保存与恢复：关闭重开项目，视频素材与自定义区域、时间偏移、样式恢复。证据：`24-project-reopened-video-kept.png`。
- 替换与移除：用“更换视频”将 region-marks 视频替换为 drift 30s 视频成功，卡片与总时长（自动时长取视频时长 00:30）更新；随后移除视频，总时长恢复 07:05，导出按钮变为“导出弹幕视频”。证据：`36-video-replaced-drift.png`、`29-video-removed.png`。
- 时间偏移：偏移 +0.5s 时 22s 可显示前两条留言；偏移 +2s 时 22s 仅显示第一条（20.897+2=22.897 尚未出现），验证“正数让留言延后”语义正确。音轨设置（保留原声）默认开且合成导出包含 AAC 音轨。证据：`20-time-offset-0.5.png`、`21-time-offset-evidence.png`、`21b-time-offset-2s.png`、`28-export-comp-ffprobe.txt`。
- 未新增视频编辑能力，未修改视频几何算法。

## 8. 真实导出回归（实际文件与预览帧对照）

导出区间统一设为 16.000–24.000（8 秒），时间偏移 +2s，樱花粉预设 + 34px 衬线字体，保留起点前仍可见的留言。导出文件均从设备相册 `/sdcard/Movies/直播弹幕/` 拉取后检查。

| 场景 | 输出文件 | ffprobe 摘要 | 预览帧对照 | 结果 |
|---|---|---|---|---|
| 1. 黑色背景弹幕视频 | `after-c/32-export-black.mp4`（设备名 `幕刻_20261214_230527_948_9e6f7505.mp4`） | 仅 H.264 1920×1080 30fps 8.000s，无音轨，size 492232 | 导出 t=5s（对应项目 21s）与预览 21s 一致性对照，背景纯黑（取色 0,0,0）、白色衬线斜体下划线弹幕位置/内容一致 | 通过 |
| 2. 绿色背景弹幕视频 | `after-c/33-export-green.mp4`（`幕刻_20261214_230626_711_be09f049.mp4`） | 仅 H.264 1920×1080 30fps 8.000s，无音轨，size 560736 | 导出 t=5s 与预览 21s 对照一致，背景取色 0,254,0（编码近似 #00FF00），弹幕一致 | 通过 |
| 3. 图片背景弹幕视频 | `after-c/31-export-image.mp4`（`幕刻_20261214_230329_223_64d27675.mp4`） | 仅 H.264 1920×1080 30fps 8.000s，无音轨，size 1481185 | 导出 t=5s 与移除视频后预览对照一致，渐变背景与弹幕一致 | 通过 |
| 4. 真实视频 + 弹幕合成（同时覆盖 5. 自定义区间 16–24s、6. 保留原声与时间偏移 +2s） | `after-c/28-export-comp.mp4`（`幕刻_20261214_230132_658_e7167e59.mp4`） | H.264 1920×1080 30fps 8.000s + AAC 44100Hz 2ch 7.987664s；容器 8.009455s，size 984462 | 导出 t=5s（项目 21s）与预览 21.002s 对照一致：渐变背景、蓝色视频区域位置/大小（含自定义区域裁剪）、白色衬线斜体下划线弹幕；抽帧 t=4s 红 / t=5s 蓝与源视频交替时间映射一致 | 通过 |

- 对照方式：预览从真机截图按画布区域 `crop=1248:702:48:327` 裁切后与输出帧分别缩放至 1024 宽后上下拼接；对照图见 `28b-comp-preview-vs-export.png`、`31b-image-preview-vs-export.png`、`32b-black-preview-vs-export.png`、`33b-green-preview-vs-export.png`。
- 允许正常编码压缩与色彩空间转换的轻微像素差异，未要求逐像素完全相等。
- 导出完成页显示“已保存到相册”、尺寸/时长/大小/帧率、音轨与保存位置，均与实际文件一致。证据：`26-export-composition-done.png`、`30-export-image-bg-done.png`。
- 未修改导出区间、keepContext、时间偏移及音轨语义，未修改生产渲染引擎。

## 9. 默认值与历史数据回归

- 无历史配置时，新建真实直播链接项目为黑色、16:9、1920×1080：`project.json` baseline 证实；单元测试 `ProjectDefaultsTest.newProjectsStartOnBlackBackgroundAt1080pLandscape` 通过。
- 已有项目保持原配置：真实项目“嘿嘿”多次重新打开，尺寸/背景/样式/视频区域/偏移/区间恢复；旧项目数据未被覆盖。
- 已有模板保持原配置：`uxc-template` 保存后可在“我的模板”查看并重新应用；应用模板提示仅替换背景/选区/文字/布局并保留当前尺寸与时间同步。
- 用户主动保存的默认配置保持原有行为：`EditorViewModelTest.globalDefaultsApplyOnlyOnNewSourceAndBecomeTheProjectResetValue`、`applyingGlobalDefaultsCopiesOnlyTextIntoCurrentProject` 通过；未修改默认值优先级。
- V02.1 老用户默认值优先级仍待用户确认；本轮未修改 `AppPreferencesStore` 默认值优先级、未删除旧版 `video_settings`、未执行数据迁移（Git Diff 未涉及相关文件）。
- 旧 8:3 / 模板 / 自定义尺寸兼容：见 T09。

## 10. 完整测试结果

| 任务 | 结果 | 统计/说明 |
|---|---|---|
| `:app:compileDebugKotlin` | 通过 | 随 `assembleDebug` 成功完成 |
| `:app:compileDebugAndroidTestKotlin` | 通过 | 随 `connectedDebugAndroidTest` 成功编译并安装测试 APK |
| `:app:testDebugUnitTest` | 通过 | 34 个测试套件，224 tests，0 failures，0 errors，0 skipped |
| `:app:assembleDebug` | 通过 | 生成 `app/build/outputs/apk/debug/app-debug.apk` |
| `:app:lintDebug` | 通过 | 0 errors，111 warnings（既有 warning，无新增 error） |
| `:app:connectedDebugAndroidTest` | 失败（既有环境/素材/禁用实验项） | 183 tests，27 failures，0 skipped；无本轮新增回归失败 |

### 仪器化 27 项失败分类（均为历史/环境因素）

| 分类 | 数量 | 明细 |
|---|---|---|
| 外部实验素材缺失或实验门控关闭（`AssumptionViolatedException`） | 23 | `ExportClipBenchmarkTest` 1、`CompositionEngineTest` 2、`CompositionGateTest` 3、`CompositionPlaybackTest` 2、`TransformerReplaySmokeTest` 2、`AacPacketTest` 1、`CompositionFixtureTest` 1、`CompositionOverlayTest` 1、`Gate104ReliabilityTest` 1、`Media3DanmuBenchmarkTest` 1、`NativeMp4RemuxerTest` 1、`FfmpegRemuxerProductionTest` 7（缺少 `smoke/` 样本或 `/sdcard/Movies/gate_*` 等） |
| 缺少外部诊断素材（`IllegalArgumentException`） | 3 | `RotationSurfaceMatrixTest` 3 项，依赖 `/sdcard/Movies/gate_720p_normal.mp4`、`gate_720p_rot90.mp4` 等外部素材 |
| `@Ignore` 手动 adb 探针 | 1 | `ExportKillProbeTest.submitLongExportForKillProbe`（设计上需手动执行，JUnit 仍计 failure） |

- 本轮相关的 Compose 工作台仪器化测试（`EditorWorkspaceScreenTest` 3 项：四工具状态保持、卡片等高、360/390dp 大字体）及导出/设置相关仪器化测试均通过。
- 未删除、跳过或弱化任何测试断言。
- 报告位置：`app/build/reports/androidTests/connected/debug/index.html`；原始结果 `app/build/outputs/androidTest-results/connected/debug/TEST-NOH-AN00 - 12.xml`；Lint 报告 `app/build/reports/lint-results-debug.html`。

## 11. 深浅主题、小屏大字体、滚动、键盘与状态恢复

- 浅色主题：C01 监视器播放控件对比度修复后真机验证；C02 浅色主题面板滚动与对话框验证；阶段 B 浅色截图 `after-b/10-light-time-sync.png`、`11-light-style-color.png` 无回归。
- 深色主题：全部真实预览、视频、导出回归均在深色主题下验证通过。
- 小屏/大字体：临时 360dp（720×1280 / density 320）+ font_scale 1.5 验证工作台、样式面板、预设网格回退 2 列、底部工具栏与导出按钮布局正常，无遮挡；测试后已执行 `wm size reset`、`wm density reset`、`font_scale=1.0` 恢复。
- 键盘：颜色 HEX 输入与自定义尺寸对话框弹出键盘后按钮可达（`c02-color-dialog-keyboard.png`、`c02-custom-size-keyboard.png`）。
- 工具切换/项目状态恢复：切工具保持播放头、配置、视频；保存重开项目恢复真实留言、样式、背景、视频区域/适配、偏移与区间（`03b`、`24`、`22`）。
- 测试结束恢复临时设备设置：`stay_on_while_plugged_in=0`、`font_scale=1.0`、`wm size`/`density` 恢复物理值 1344×2772 / 560。

## 12. 修改文件清单与 Git Diff 摘要

本轮（阶段 C）新增/修改：

| 文件 | 修改内容 |
|---|---|
| `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/theme/WorkspaceTokens.kt` | 新增 `ViewerAccent`、`ViewerTrack` 深色监视器语义色 |
| `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/components/WorkspaceSlider.kt` | 增加可选 `activeColor`/`disabledColor`/`trackColor` 参数（带默认值） |
| `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreen.kt` | 监视器进度条传入深色监视器配色 |
| `docs/optimization/ux-03-02.1/results/02-visual-fix.md` | C03 修正配色预设网格描述为 3 列×2 行（窄屏/大字体 2 列） |
| `docs/optimization/ux-03-02.1/results/03-regression.md` | 本报告 |
| `docs/optimization/ux-03-02.1/results/after-c/` | 本阶段新增证据（修复截图、真实预览/链接/视频/导出、ffprobe 与对照图、项目快照） |

`git status --short`（未提交，含阶段 B 既有未提交修改，全部保护未动）：

```text
 M app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreenTest.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/components/DanmuStyleEditor.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/components/VideoPictureInputs.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/components/WorkspaceInputs.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/components/WorkspaceSlider.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorToolPanels.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreen.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/theme/WorkspaceTokens.kt
 M app/src/main/res/values/editor_workspace_strings.xml
?? app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/CommentRendererAuditTest.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/ui/components/WorkspaceTabs.kt
?? docs/optimization/ux-03-02.1/
?? docs/screenshots/
```

`git diff --stat`（阶段 B + 阶段 C 合并统计）：

```text
 .../ui/editor/EditorWorkspaceScreenTest.kt         | 257 ++++++++++++++++++---
 .../ui/components/DanmuStyleEditor.kt              | 159 +++++++------
 .../ui/components/VideoPictureInputs.kt            |   8 +-
 .../ui/components/WorkspaceInputs.kt               | 149 +++++++++++++-
 .../ui/components/WorkspaceSlider.kt               |   8 +-
 .../lrc_to_cc_video/ui/editor/EditorToolPanels.kt  | 120 ++++++----
 .../ui/editor/EditorWorkspaceScreen.kt             | 116 +++++++---
 .../ui/theme/WorkspaceTokens.kt                    |   2 +
 .../main/res/values/editor_workspace_strings.xml   |   6 +
 9 files changed, 628 insertions(+), 197 deletions(-)
```

- 未修改范围确认：Media3/FFmpeg/MediaCodec/GL/生产渲染引擎、NormalizedRect/CompositionPlan/视频几何、导出区间/keepContext/时间偏移/音轨语义、默认值优先级/历史数据、一级工具与二级 Tab 结构、底部固定导出入口、分辨率与比例配置结构均无改动；未改动 `data/settings` 与默认值存储。

## 13. 未通过、未执行或受阻项

1. `connectedDebugAndroidTest` 27 项失败：均为既有测试环境/外部实验素材缺失或 `@Ignore` 探针（见第 10 节），非本轮新增回归；未伪造通过，也未删除/跳过/弱化断言。
2. 真实直播“下载回放视频”仅验证入口可见（`17-video-empty-with-download-and-local.png`），未实际执行整段回放下载（受限：回放体积/时长与测试环境；未作为通过项，也不影响入口验证）。
3. 旧 8:3 项目、横屏/宽屏、390dp 主要依据现有单元/仪器化测试通过，本轮未在真机单独创建 8:3 项目或横屏截图（未发现回归）。
4. T04 六个预设和 T06 按压态沿用阶段 B 已通过的人工视觉审核，本轮仅抽查“樱花粉”预设与真机操作，未重新生成全部阶段 B 截图（用户明确无需重复阶段 B 全部截图）。
5. V02.1 老用户默认值优先级仍待用户确认，本轮按约束保持现状，未验证/修改优先级。

## 14. 是否满足进入阶段 D 的条件

- C01～C03 已完成并验证；
- 真实预览、真实直播链接项目、真实视频导入/替换/移除/Fit-Crop/位置缩放、真实导出（黑/绿/图片/视频合成+音轨+偏移+自定义区间）与预览帧对照均通过；
- 默认值与历史数据回归通过，未触碰任何禁止修改模块；
- 全量编译、单元测试、Lint 通过；仪器化全量仅存在既有环境/外部素材/禁用实验类 27 项失败，本轮无新增回归失败；
- 建议判定：**满足进入阶段 UX-03-03 的回归验收条件**；但按用户指令本阶段完成后停止，不自动进入阶段 D、不提交 Git，等待人工审核确认。

## 15. 本阶段证据目录（`docs/optimization/ux-03-02.1/results/after-c/`）

- C01/C02：`01-light-monitor-controls.png`、`c02-color-scrolled.png`、`c02-color-dialog-keyboard.png`、`c02-ratio-bottom.png`、`c02-custom-size-keyboard.png`、`c02-layout-advanced.png`、`c02-time-range-bottom.png`
- 真实链接项目：`03-live-link-workspace.png`、`03b-live-link-reopen.png`、`project-draft-snapshot.json`
- 真实预览：`04`～`16`、`23`、`27`
- 真实视频：`17`、`18`、`19`、`19a`、`22`、`24`、`29`、`34`、`35a`～`35c`、`36`
- 真实导出与对照：`25`、`26`、`28-export-comp.mp4`、`28-export-comp-ffprobe.txt`、`28-export-comp-frame-5s.png`、`28b-comp-preview-vs-export.png`、`30`、`31-export-image.mp4`、`31-export-image-ffprobe.txt`、`31-export-image-frame-5s.png`、`31b-image-preview-vs-export.png`、`32-black-bg-preview.png`、`32-export-black.mp4`、`32-export-black-ffprobe.txt`、`32-export-black-frame-5s.png`、`32b-black-preview-vs-export.png`、`33-green-bg-preview.png`、`33-export-green.mp4`、`33-export-green-ffprobe.txt`、`33-export-green-frame-5s.png`、`33b-green-preview-vs-export.png`
- 小屏大字体：`37-small-screen-large-font-workspace.png`、`37b-small-screen-large-font-preset-grid.png`
