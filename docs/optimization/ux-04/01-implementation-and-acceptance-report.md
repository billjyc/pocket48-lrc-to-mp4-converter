# UX-04 编辑工作台样式、画面与时间面板：实施与验收报告

基线：d953f962（main 已快进到 afb1610，与基线之间仅有文档差异）。实现提交：63179d12（已获用户批准，未推送）。
证据等级：源码审计 + JVM + 构建 + Lint + 模拟器与真机（NOH-AN00）定向仪器化。iQOO 与真实导出未验证。

## 1. 差距清单（源码审计结果）
| 范围 | 原功能 / 设计要求 | 当前实现 | 结论 |
|---|---|---|---|
| 样式 | 6 预设、即时预览 | `DanmuPalette` 6 项，`TextStyleChanged` 只替换 `style.text` | 满足，保留 |
| 样式 | 字号小/标准/大、滑条、精确输入、3 种字体 | `DanmuStyleEditor` Font 区 | 满足 |
| 样式 | 昵称/正文平级、预设色/自定义色、B/I/U、HSV/RGB/HEX | `TextTarget`、`StyleSwatches`、`FormatToolbar`、`WorkspaceColorDialog` | 满足 |
| 样式 | 工作台与默认样式共用组件，状态隔离 | `DefaultStyleScreen` 复用 `DanmuStyleEditor`；`ApplyDefaultTextStyle` 只拷贝 `text`；既有 `applyingGlobalDefaultsCopiesOnlyTextIntoCurrentProject` | 满足 |
| 画面 | 背景：纯色/自定义色/图片/模板 | `BackgroundControls` | 满足 |
| 画面 | 6 种比例、各档尺寸、自定义尺寸 | `CanvasRatioControls`、`VideoDimensions`、`VideoSize`（含 960×360 等历史尺寸）| 满足 |
| 画面 | 弹幕区域拖动/精确/恢复全画面；条数、行距、速度、行高 | `CommentLayoutControls` + 区域入口 | 满足 |
| 时间 | 区间、密度、精确输入、当前位置设起终点、全选、片段预览、起点前留言 | `ExportRangeControls` | 满足 |
| 时间 | 时间偏移设置 + **重置能力** | 偏移输入与 ±0.1s/±1s 步进；**无显式重置控件**（只能手输 0） | **差距 G1** |
| 时间 | 偏移只应用一次，[startUs,endUs) | `VideoStyle.timeline` 在 `EditorViewModel` 单点调用 | 满足；补充回归测试 |

仅发现 G1 一项明确差距。未发现需要新建 GitHub Issue 的缺陷。

## 2. 实际修改（未提交）
- `ui/editor/EditorToolPanels.kt`：时间同步页新增「重置偏移为 0」按钮（`offset-reset`），偏移为 0 且无输入错误时禁用。复用 `OffsetChanged`，不新增状态或业务语义。
- `res/values/editor_workspace_strings.xml`：新增 `workbench_offset_reset`。
- `test/.../EditorViewModelTest.kt`：新增 `offsetIsAppliedOnceToTheSourceTimelineAndResetRestoresIt`。
- `androidTest/.../EditorWorkspaceScreenTest.kt`：夹具支持 `OffsetChanged`；新增 `ux04TimePanelSetsRangeFromPlayheadSelectsAllAndResetsOffset`（T09）、`ux04StylePresetAndRatioChangesDoNotTouchUnrelatedFields`（T07）。
- Git SHA：63179d12。未改媒体引擎、导出链路、Registry、FPS 入口。

## 3. 测试结果
| 项目 | 命令 | 结果 |
|---|---|---|
| JVM | `:app:testDebugUnitTest` | 555 tests，0 失败/错误/跳过（统计自 `app/build/test-results` XML） |
| 构建 | `:app:assembleDebug :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| Lint | `:app:lintDebug` | BUILD SUCCESSFUL；SARIF 见 evidence/gradle |
| 仪器化 | EditorWorkspaceScreenTest | 8/8 通过 |
| 仪器化 | DanmuStyleEditorTest | 1/1 通过 |
| 仪器化 | ExportRangeControlsTest | 2/2 通过 |

仪器化设备：
- 模拟器 Pixel_6_Pro_API_34（Android 14）：11/11 通过，XML 在 `evidence/xml/`。
- 真机华为 NOH-AN00（Android 12）：EditorWorkspaceScreenTest 8/8（36s）、DanmuStyleEditorTest 1/1（17s）、ExportRangeControlsTest 2/2（18s），0 失败/错误/跳过，XML 在 `evidence/xml-device/`，日志 `evidence/gradle/connected-noh-*.log`。
- iQOO Neo 10（V2463A，Android 17）：已卸载旧 debug 包，但测试中途设备断开，Gradle 只记录 1 个空 failure（`presetAndTextTargetCardsKeepEqualHeightWithoutLayoutShift`），判为连接中断，**不采信，NOT TESTED**。日志 `evidence/gradle/connected-device-*.log`。

## 4. T07–T09 验收矩阵
| 项 | 证据 | 状态 |
|---|---|---|
| T07 预设、独立昵称/正文色、B/I/U、字体、字号、HEX 校验 | 既有 `DanmuStyleEditorTest`、`EditorViewModelTest.paletteCorrects…`；新增预设不污染测试 | 模拟器 + NOH-AN00 通过 |
| T07 键盘不遮挡、错误校验、360/390dp、大字体 | 既有 `secondaryTabsStayReachableAt360And390DpWithLargeFont` 覆盖 Tab 可达；HEX 键盘遮挡未单独验证 | 部分；键盘 NOT TESTED |
| T08 背景/比例/布局字段保留，不污染 | 源码审计 + 新增隔离测试 + 既有 workspace 测试 | 模拟器 + NOH-AN00 通过；模板应用、图片背景真机 NOT TESTED |
| T09 全选、当前位置设起终点、精确输入、预览、起点前留言 | `ExportRangeControlsTest` + 新增时间测试 | 模拟器 + NOH-AN00 通过 |
| T09 偏移仅应用一次、重置 | 新增 JVM 测试 + 仪器化测试 | 通过 |
| 非零起点导出、偏移后的真实导出 | 复用 `ExportRangeTest`（偏移+区间）；真实导出 NOT TESTED | NOT TESTED |
| 草稿保存/恢复、旧项目兼容 | 本次未改持久化；既有 `ProjectDraftStoreCompatTest` 在 JVM 通过 | 源码+JVM |
| 预览与导出一致 | 本次未改渲染 | NOT TESTED（无改动） |
| 深浅主题、横屏 | NOT TESTED | NOT TESTED |
| 纯弹幕与完整合成真机导出 | NOT TESTED | NOT TESTED |

## 5. 前后截图
未采集，NOT TESTED。本次唯一的 UI 变化是时间同步页新增一个按钮。

## 6. 设备与阻塞
- 两台真机上都存在签名不一致的旧 debug 包（`INSTALL_FAILED_UPDATE_INCOMPATIBLE`），经用户授权后卸载，设备应用数据已清除。
- iQOO 测试期间多次 USB 断连，未取得有效结果。
- 设备断开或 APK 安装失败时，`connectedDebugAndroidTest` 仍输出 BUILD SUCCESSFUL 且不生成 XML。这类日志不作为通过证据。建议以 XML 是否存在且用例数符合预期作为门禁，此事项属于 P3，进入需求池。

## 7. 风险与未验证事项
- iQOO 定向测试 NOT TESTED。纯弹幕和完整合成的非零起点真实导出在两台真机上都 NOT TESTED。
- 无法读取 GitHub Issue #30（`gh` 未认证），验收按任务描述执行。
- 重置按钮没有单独的 TalkBack 验证。
- 工作区存在未跟踪的 `.kiro/`，不属于本次变更。

## 8. 建议
**PASS WITH NOTES（有条件）**：功能完整性经源码审计确认，仅补一处重置缺口。NOH-AN00 真机定向 11/11 通过；iQOO、真实导出、截图 NOT TESTED，需用户决定是否补测。
