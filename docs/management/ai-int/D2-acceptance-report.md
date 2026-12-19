# D2 模板应用默认保护项目时间 · 实施与验收报告

日期：2026-12-19（CST）
关联 Issue：#36（D2）
分支：`fix/ai-int-g4-final-acceptance`（PR #66）
Android 基线：`42789c37fdfd59353274cac2c536a47a75a6bffc`（D2 实现提交 `5b0def2`，补充测试见本批次提交）

## 1. 结论

**PASS**

- 产品行为、旧模板兼容、非零起点/非零偏移、重复应用、应用后导出均由 JVM 单元测试验证通过。
- Compose 用例已在真机 HUAWEI NOH-AN00 / Android 12 / API 31 运行通过（`CustomTemplateEditorScreenTest` 5/5，2026-12-19）。
- 未修改 FPS、媒体引擎、正式 Registry 与既有草稿/模板存储格式。

## 2. 产品行为实现

| 场景 | 行为 | 实现位置 |
|---|---|---|
| 完整应用（默认） | 应用模板背景/选区/文字/布局/尺寸；保留当前项目导出区间（`exportRange`、起始/结束时间）与弹幕偏移（`offsetMs`、`durationMs`） | `EditorViewModel.ApplyTemplate`、`EditorUiState.ApplyTemplate(keepProjectTiming, keepProjectLayout)` |
| 完整应用（勾选「同时应用模板的时间设置」） | 以模板 `offsetMs`/`durationMs` 覆盖项目时间，并复位非全量导出区间到全量，避免旧区间超出新时长 | `CustomTemplateEditorScreen` 复选框 + `CustomTemplateEvent.Apply(applyTiming)` + `EditorScreen` 转换 |
| 快速应用（模板库/导入页「使用」） | 保持既有行为：保留项目尺寸、弹幕偏移、时长、选区布局，不覆盖时间设置 | `CustomTemplateEvent.Open(use = true)` → `apply(applyTiming = false)`；`EditorScreen` `keepProjectLayout = !fullApply` |
| 取消 | 弹窗取消/返回不派发事件，不提交任何配置，不产生部分应用状态 | 对话框仅本地状态，确认按钮才发送 `Apply(applyTiming)` |
| 旧模板读取 | 保持 `offset`/`duration` 等原字段与存储格式；新增字段缺失按默认值读取 | `decodeTemplate`（`CustomTemplateStore.kt`） |
| 非零起点项目 | 默认应用后 `exportRange` 与 `ExportClip` 起止保持不变 | `EditorViewModelTest.d2FullTemplateApplyKeepsProjectTimingAndRangeUntilTimingOverrideIsSelected` |
| 非零弹幕偏移 | 默认保留偏移且只应用一次；重复应用不累计 | `EditorViewModelTest.d2RepeatedTemplateApplicationsKeepSingleOffsetWithoutAccumulation`、`d2DefaultTemplateApplyKeepsExportClipAndOffsetWhenExportedImmediately` |
| 应用后立即导出 | `Generate` 生成的 `ExportPlan` 起止时间、偏移与模板背景正确，`fullProject=false` | 同上导出断言 |

说明：完整应用默认保留项目时间时仍应用模板尺寸/背景/选区/布局（属「非时间配置」）；快速应用额外保留项目尺寸与选区（保持既有契约）。

## 3. 数据兼容

- 模板时间字段（`offset`/`duration`）与模板 JSON 结构不变；草稿 `ProjectDraftStore` 与 `ExportRange` 存储格式不变。
- 未新增重复时间数据源：模板时间仍来自模板 `VideoStyle`；项目时间仍由 `exportRange` 与项目 `VideoStyle.offsetMs/durationMs` 表达。
- 未改 FPS（`ProjectFrameRate`/`OutputPresets`）、未改媒体渲染/编码引擎、未改 `VerifiedOutputRegistry`。

## 4. 测试结果（真实执行）

### JVM 单元测试

- 命令：`./gradlew :app:testDebugUnitTest --tests "com.pockt48.lrc_to_cc_video.ui.editor.EditorViewModelTest"`
- 结果：**BUILD SUCCESSFUL**（含新增 2 个 D2 用例；既有 D2 用例、快速应用、旧模板兼容、取消语义等全部通过）。
- 追加后全量 JVM 结果见 `AI-03-implementation-and-acceptance-report.md` 同批次质量门禁（全量运行）。

| 用例 | 覆盖 |
|---|---|
| `d2FullTemplateApplyKeepsProjectTimingAndRangeUntilTimingOverrideIsSelected` | 默认保留项目偏移/时长/非零导出区间；勾选后覆盖并复位区间 |
| `d2RepeatedTemplateApplicationsKeepSingleOffsetWithoutAccumulation` | 保留/覆盖模式重复应用不累计偏移 |
| `d2DefaultTemplateApplyKeepsExportClipAndOffsetWhenExportedImmediately` | 应用后立即导出：`ExportClip` 起止、`style.offsetMs`、弹幕时间与背景正确 |
| `quickTemplateKeepsProjectSizeOffsetAndDuration` | 快速应用保留项目尺寸、偏移、时长 |
| `templateAppliesItsTimelineAndReturningToBlueRestoresThePreviousSolidSize` | 显式覆盖模式保持既有时间应用行为 |
| `CustomTemplateViewModelTest.applyTemplateCarriesExplicitTimingChoiceAndQuickUseKeepsProjectTiming` | 时间选项传递、消费清除、快速应用固定保留时间 |
| `CustomTemplateStoreCompatTest.legacyTemplateWithoutNewerFieldsKeepsStoredTimingAndUsesSafeDefaults` | 旧模板 JSON 兼容读取（保留 offset/duration） |

### Compose UI 测试

- 用例：`CustomTemplateEditorScreenTest.applyDialogDefaultsToKeepingProjectTimingAndCancelCommitsNothing`
  - 断言复选框文案「同时应用模板的时间设置」、默认未勾选、取消零事件、再次打开仍默认未勾选、直接确认发送 `Apply(false)`、主动勾选后确认发送 `Apply(true)`。
- 状态：**PASS（真机执行 5/5）**。执行：`./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pockt48.lrc_to_cc_video.ui.editor.CustomTemplateEditorScreenTest`（HUAWEI NOH-AN00 / Android 12 / API 31），包含 `applyDialogDefaultsToKeepingProjectTimingAndCancelCommitsNothing`。

### 构建与 Lint

- `:app:assembleDebug`、`:app:assembleDebugAndroidTest`、`:app:lintDebug` 结果与全量数据见本批次最终报告；D2 变更无新增 Lint error。

## 5. 已知缺陷 / 未验证事项

| 项 | 状态 | 说明 |
|---|---|---|
| Compose UI 真机运行 | PASS | NOH-AN00 / Android 12 真机 5/5 通过 |
| 真机定向模板应用回归 | PASS（Compose 真机）；手工完整导出未测 | 真机 Compose 覆盖应用对话框默认未勾选/取消零提交/勾选覆盖；真机完整导出链路未在本轮执行 |
| 非零起点真机导出 | NOT TESTED（本轮 D2 范围内） | 非零起点导出能力由既有引擎测试与本次 `ExportPlan` 快照测试覆盖，真机需在设备可用时补测 |
| 已知 P0/P1 缺陷 | 无 | 源码审查未发现阻塞问题 |

## 6. 修改文件清单

- 生产：`ui/editor/EditorUiState.kt`、`EditorViewModel.kt`、`EditorScreen.kt`、`CustomTemplateEditorScreen.kt`、`CustomTemplateViewModel.kt`、`data/settings/CustomTemplateStore.kt`、`res/values/danmu_style_strings.xml`
- 测试：`EditorViewModelTest.kt`、`CustomTemplateViewModelTest.kt`、`CustomTemplateStoreCompatTest.kt`（新增）、`CustomTemplateEditorScreenTest.kt`

## 7. 验收门禁对照

1. 产品行为符合要求：PASS（JVM）。
2. 旧模板兼容：PASS（JVM）。
3. 时间保护测试通过：PASS（JVM + 真机 Compose）。
4. 不影响现有导出链路：PASS（既有导出与 D2 后导出快照测试通过；未改引擎/协调器）。
5. 不修改 FPS 与媒体引擎：PASS（无相关变更）。
6. 源码审查无 P0/P1：PASS（本批次自检）。
