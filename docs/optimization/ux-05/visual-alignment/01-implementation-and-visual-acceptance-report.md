# UX-05-VISUAL 实施与视觉验收报告（Issue #33）

结论：**PASS WITH NOTES**（视觉整改与补充验收已完成，有备注项与未验证项，不自动关闭 #31/#33）。

- 分支：`ux-05-visual-alignment`，基于 `main@c468182`。
- 视觉整改提交：`6179542`（已推送；其 26 张真机截图与源码经项目所有者/ChatGPT 走查，结论 PASS WITH NOTES）。
- 本次收口：在 `6179542` 之后追加补充测试、夹具证据、报告更新，并恢复误带的 `docs/optimization/ux-04/evidence/gradle/unit-assemble.log`；分支已推送，PR 关联 Issue #33。
- 本次收口**不修改生产 UI、媒体引擎、导出链路、草稿/模板存储格式、颜色持久化格式或治理门禁**；仅修改测试与验收证据/文档，并回退 1 个历史日志文件。
- D1–D3 产品决策仍保持待确认，未擅自处理。

## 1. 变更文件

### 1.1 视觉整改提交 `6179542`（已有，本轮不改动）

生产：`DefaultStyleScreen.kt`、`EditorWorkspaceScreen.kt`（仅 `StyleTab` 改 internal）、`DanmuStyleEditor.kt`、`VideoPictureInputs.kt`、`RgbColor.kt`、新增 `HsvColorPicker.kt`、`CustomTemplateEditorScreen.kt`、`TemplateRegionCanvas.kt`、`MyTemplatesScreen.kt`、`ExportHistoryScreen.kt`、新增 `res/values/visual_alignment_strings.xml`。
测试：新增 `RgbColorTest`（JVM）、`WorkspaceColorDialogTest`（instrumented）；`CustomTemplateEditorScreenTest` 调整预览入口。

### 1.2 本次收口提交

- 测试补充：
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/components/WorkspaceColorDialogTest.kt`
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/CustomTemplateEditorScreenTest.kt`
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/MyTemplatesScreenTest.kt`
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/settings/DefaultStyleScreenTest.kt`（新增）
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/gallery/Ux05WorksEvidenceTest.kt`（新增）
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/Ux05EvidenceFiles.kt`（新增，证据截图写盘工具）
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/settings/CustomTemplateStoreTest.kt`
  - `app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/CustomTemplateViewModelTest.kt`
- 证据归档：
  - `evidence/screenshots-fixture/`（9 张测试夹具渲染截图）
  - `evidence/xml-visual/`（8 个仪器化测试类 XML）
  - `evidence/xml-unit/`（相关 JVM 测试 XML）
  - `evidence/lint-results-debug.sarif`、`evidence/unit-assemble-lint.log`
- 回退：`docs/optimization/ux-04/evidence/gradle/unit-assemble.log` 恢复为 `c468182` 时的内容（移除 `6179542` 误带的 Gradle daemon 断连堆栈）。

未改动：媒体/导出/MediaCodec、草稿与模板序列化、颜色持久化格式、VerifiedOutputRegistry、FPS、D1–D3。

## 2. V01–V05 状态

| ID | 实际 | 状态 |
|---|---|---|
| V01 | 区域/规格/预览三个二级 Tab（复用 `WorkspaceSecondaryTabs`）；顶栏“保存”，更多菜单含“保存模板/另存为新模板”；底部独立“应用模板”；未保存退出确认、拖动、精确调整、缺图、宽屏布局保留；弹幕区域选框改为品牌绿 | 代码完成；Tab 切换保持配置、保存/另存对话框与重开验证通过 |
| V02 | 默认样式页复用 `StyleTab` 与分区 `DanmuStyleEditor`；顶栏“保存”与更多菜单；显式保存、未保存确认、仅影响新项目逻辑未动 | 代码完成；Tab 间状态一致与保存验证通过 |
| V03 | 缩略图大卡片、新建卡、居中空态+主按钮、缺图占位；卡片操作保留复制/重命名/删除确认；窄屏大字单列 | 代码完成；浅色 360dp 夹具截图与窄屏测试通过 |
| V04 | 同一 `WorkspaceColorDialog` 提供 HSV 色板/色相条 + RGB 滑条 + HEX；非法 HEX 禁用应用；取消不提交；最近色保留；昵称/正文独立入口 | 代码完成；HSV/RGB/HEX 双向联动与浅色大字体测试通过 |
| V05 | 筛选使用统一 `Choices`（绿色 + 勾选）；作品卡片；失效记录单独分组且不自动删除；生成中状态由真实 `TaskSummary` 渲染 | 代码完成；有数据/失效/生成中夹具证据与测试通过 |

## 3. 补充验证与证据

### 3.1 作品页面（明确标注的测试夹具）

`Ux05WorksEvidenceTest` 全部使用 `compose` 测试夹具与 `ExportState.Working` 夹具值渲染，**不写入生产相册、不伪造生产记录**：

| 证据 | 内容 |
|---|---|
| `evidence/screenshots-fixture/works-data-fixture.png` | 2 条已完成作品夹具（卡片、缩略图、规格、绿色选中筛选） |
| `evidence/screenshots-fixture/works-invalid-fixture.png` | 已完成 + 失效记录分组（错误色文案、不自动删除提示） |
| `evidence/screenshots-fixture/works-running-all-fixture.png` | “全部”筛选下 `ExportState.Working` 任务摘要（42%、阶段、已用时间）+ 已完成作品 |
| `evidence/screenshots-fixture/works-running-active-fixture.png` | “生成中”筛选下仅显示任务摘要，不显示空态或已完成作品 |
| `evidence/screenshots-fixture/works-360dp-light-fixture.png` | 360dp、1.3 字号、浅色主题下有数据与失效分组 |

生成中的截图是夹具渲染证据，**不是真实导出任务运行时的生产截图**（见 §6 未验证事项）。

### 3.2 模板 Tab、保存与另存重开

| 验证 | 测试 | 结果 |
|---|---|---|
| 区域→规格→预览→区域切换保留选区、分辨率、偏移与时长 | `CustomTemplateEditorScreenTest.switchingTabsKeepsConfiguredRegionSizeAndTiming` | 通过 |
| 顶栏“保存”与菜单“另存为新模板”预填名称、发送 `asNew` 语义 | `CustomTemplateEditorScreenTest.saveAndSaveAsDialogsEmitRequestedNameAndScope` | 通过 |
| 保存后重开、另存后重开原模板与副本配置 | `CustomTemplateViewModelTest.saveAndSaveAsReopenPersistedConfigurations`（JVM） | 通过 |
| 真实 `CustomTemplateStore` 保存/覆盖/另存后重新读取区域、尺寸、时间与名称 | `CustomTemplateStoreTest.saveAndSaveAsTemplatesReloadWithTheirConfigurations`（设备） | 通过 |

### 3.3 默认样式 Tab 与颜色双向联动

| 验证 | 测试 | 结果 |
|---|---|---|
| 预设→字体→颜色各 Tab 修改在切换后保持，显式保存前不落盘，保存后写入默认值 | `DefaultStyleScreenTest.tabsKeepPresetFontAndColorChangesConsistentUntilExplicitSave` | 通过 |
| HEX 输入同步 HSV 状态与 RGB 滑条，应用值正确 | `WorkspaceColorDialogTest.hexInputUpdatesHsvStateAndRgbSliders` | 通过 |
| 色相条 + 饱和度/明度面板同步 HEX、RGB 滑条与应用值 | `WorkspaceColorDialogTest.hueBarAndSvPanelUpdateHexRgbSlidersAndAppliedColor` | 通过 |
| RGB 滑条反向同步 HEX 与 HSV 状态，应用值正确 | `WorkspaceColorDialogTest.rgbSlidersUpdateHexAndHsvState` | 通过 |
| 非法 HEX 禁用应用、取消不提交 | `WorkspaceColorDialogTest.invalidHexCannotBeAppliedAndCancelCommitsNothing` | 通过 |

### 3.4 浅色主题与窄屏检查

| 验证 | 测试/证据 | 结果 |
|---|---|---|
| 360dp + 1.3 字号 + 浅色：模板库有数据/空态 | `MyTemplatesScreenTest`；`evidence/screenshots-fixture/templates-360dp-light-fixture.png`、`templates-empty-360dp-light-fixture.png` | 通过 |
| 360dp + 1.3 字号 + 浅色：模板编辑页三 Tab、保存、应用模板可达 | `CustomTemplateEditorScreenTest.lightThemeNarrowScreenKeepsTabsAndPrimaryActionsReachable`；`evidence/screenshots-fixture/template-editor-360dp-light-fixture.png` | 通过 |
| 360dp + 1.3 字号 + 浅色：默认样式页 Tab 与内容可达 | `DefaultStyleScreenTest.lightThemeNarrowScreenKeepsTabsAndControlsReachable`；`evidence/screenshots-fixture/default-style-360dp-light-fixture.png` | 通过 |
| 360dp + 1.3 字号 + 浅色：作品页有数据与失效分组 | `Ux05WorksEvidenceTest.worksPageLightThemeNarrowFixture`；`evidence/screenshots-fixture/works-360dp-light-fixture.png` | 通过 |
| 浅色 + 1.3 字号：颜色弹窗 HSV/RGB/HEX 控件可用 | `WorkspaceColorDialogTest.lightThemeLargeFontKeepsHsvRgbAndHexControlsUsable` | 通过 |

## 4. 截图与设计稿对照

- 真机截图：`screenshots/s01–s23、s30–s32`（共 26 张，`6179542` 归档）已经项目所有者/ChatGPT 逐张视觉走查，结论 PASS WITH NOTES，见 [02-visual-walkthrough.md](../02-visual-walkthrough.md) 的审查记录及 PR 审核。
- 本次补充的 9 张为 **Compose 测试夹具渲染图**（`evidence/screenshots-fixture/`），设备为 NOH-AN00（Android 12），仅用于补齐作品有数据/失效/生成中以及浅色 360dp 状态证据；不宣称其为真机生产数据截图，也不作为像素级差分依据。
- 仍不做像素级一致验收；D1（默认画面/导出 size 重复）、D2（完整模板应用时间策略）、D3（多条失败/取消历史持久化）保持原状待项目所有者决策。

## 5. 构建与测试结果（本轮实际执行）

| 项 | 结果 | 证据 |
|---|---|---|
| `./gradlew :app:testDebugUnitTest` | 563 项，0 失败、0 错误、0 跳过（含新增 1 项 `CustomTemplateViewModelTest` 与既有 4 项 `RgbColorTest`） | `evidence/xml-unit/`、`evidence/unit-assemble-lint.log` |
| `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL | 同上 |
| `./gradlew :app:lintDebug` | BUILD SUCCESSFUL，0 error、114 warning、1 hint；修改过的测试文件无新增 lint 问题 | `evidence/lint-results-debug.sarif`、`evidence/unit-assemble-lint.log` |
| 仪器化定向（NOH-AN00 / Android 12 / 1344×2772） | 8 个测试类共 23 项，0 失败、0 错误、0 跳过，逐类 XML 已归档 | `evidence/xml-visual/` |

仪器化明细（均按 XML 用例数与失败数判断）：

| 测试类 | 用例数 | 结果 |
|---|---|---|
| `WorkspaceColorDialogTest` | 5 | 5/5 通过 |
| `DanmuStyleEditorTest` | 1 | 1/1 通过 |
| `ExportHistoryScreenTest` | 2 | 2/2 通过 |
| `Ux05WorksEvidenceTest` | 4 | 4/4 通过 |
| `CustomTemplateEditorScreenTest` | 4 | 4/4 通过 |
| `MyTemplatesScreenTest` | 3 | 3/3 通过 |
| `DefaultStyleScreenTest` | 2 | 2/2 通过 |
| `CustomTemplateStoreTest` | 2 | 2/2 通过 |

此前 `6179542` 归档的 `evidence/androidTest-editor-package.xml`（95 项、0 失败）继续作为历史基线保留。

## 6. 已知风险、差异与未验证事项

- 作品页“生成中”证据为测试夹具渲染，未在真机上实际启动导出任务截取运行中作品页；真实导出任务运行中页面仍属 NOT TESTED。
- 浅色/窄屏截图为 Compose 夹具渲染，不是真机系统显示设置截图；未验证 360/390dp 真机系统字号、横屏及系统导航栏/状态栏影响。
- iQOO Neo 10 仍未连接，相关矩阵 NOT TESTED；TalkBack 未验证；相册与剪映人工播放未重新执行（本阶段未改媒体链路）。
- 作品多条失败/取消历史仍按 D3 待决策，当前仅显示最新任务摘要；模板应用时间策略按 D2 未改；默认画面/导出 `size` 入口按 D1 未改。
- HSV 色板仅触摸操作，无键盘微调；RGB 滑条与 HEX 输入作为可访问的精确替代保留。
- 作品筛选“已完成”文案与“已完成作品”分组标题同时存在，为既有文案差异，本轮未改。
- 未发现阻塞缺陷；未创建新 Issue。

## 7. 后续建议

1. 需要时在真机补采“真实导出任务运行中”的作品页截图（本次按要求未伪造生产记录，使用测试夹具并明确标注）。
2. 由项目所有者确认 D1–D3 后再推进关闭 #33/#31；不自动关闭 Issue。
3. 视觉重构已收口，不启动 UX-06 或 AI 功能；如需继续 iQOO/横屏/TalkBack 矩阵另立任务。
