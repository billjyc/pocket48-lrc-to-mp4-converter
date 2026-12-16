# UX-03-04 配置迁移与设置页面优化统一交付报告

## 1. 实际实施范围与 Git SHA

- 实施基线：`cfa7f92`（合并远程文档更新后的 main 为 `7201af3`）。
- 实施代码提交：`ea86eb7`（`feat(ux-03-04): 完成配置迁移、项目级 FPS 收口与设置页优化`）。
- 实施范围：
  1. 历史草稿 FPS 迁移：合法项目级 FPS > 可恢复的合法历史全局 FPS > 默认 30 FPS；迁移幂等并落盘一次。
  2. 新建项目默认 FPS 统一为 30 FPS，覆盖首页新建、历史项目返回后新建、LRC/SRT 导入、模板新建与同源重新导入边界。
  3. 设置页面移除全局 FPS 编辑入口及相关 ViewModel/Repository/资源；保留默认弹幕样式、默认画面、主题、导出保存位置、默认导出分辨率、固定格式/音轨信息、教程与关于等现有功能。
  4. 工作台输出规格浮层沿用 B-03 实现，按 `projectId` 隔离项目切换后的浮层临时状态；FPS 初始值读取当前项目实际值，取消无副作用，确认仅修改当前项目。
  5. 旧配置兼容：保留 `OutputPreferences.frameRateFps` 与 DataStore key `export_frame_rate` 作为迁移兼容读取数据；不再作为新建项目默认来源或运行期全局 FPS 控制源；不删除历史草稿字段。
- 未触碰项：正式 `VerifiedOutputRegistry`、24/25 自动开放策略、CFR/VFR 容差、纯弹幕编码器回退、Media3/Legacy 编解码与渲染链路、导出验证/授权门禁、GitHub #13/#14/#16/#17/#22/#23、UX-03-05 与 AI 高光需求。
- 未新增模块、数据库或框架；未进行无关架构重构。

## 2. FPS 迁移前后的数据结构和兼容策略

### 2.1 数据结构

- `ProjectDraft` 保持既有字段，不删除、不改名：
  - `frameRateFps: Int?`：项目级帧率；历史草稿缺失时为 `null`。
  - `frameRateFieldState`：原有解析诊断状态（Parsed / Uninitialized / InvalidType），旧数据仍可读取。
- `OutputPreferences` 与 DataStore：
  - 保留 `frameRateFps` 及 key `export_frame_rate`，仅作历史兼容读取。
  - 移除 `AppPreferencesRepository.saveFrameRate` 与设置页写入路径，设置页不再能写入全局 FPS。
  - `AppPreferencesStore.legacyFrameRateFps()` 通过 `Preferences.asMap()` 读取原始值并按类型安全转换；非法值/类型异常返回 `null` 并记录日志，不抛出、不崩溃；继续传播协程取消。
- 新增域层纯规则 `domain/model/ProjectFrameRate.kt`：
  - `DEFAULT_FPS = 30`。
  - 数据层合法值域为 `OutputPresets.FRAME_RATES`（24/25/30/50/60），与当前设备/业务是否允许导出无关。
  - `migrate(projectFps, legacyGlobalFps)` 实现三级优先级。

### 2.2 迁移与运行期语义

- 草稿恢复（`EditorViewModel` init restore）：
  1. 项目级 `frameRateFps` 合法：原样保留，不读取旧全局值、不写回（24/25 合法值也不会被改写）。
  2. 项目级缺失、`InvalidType` 或业务非法：读取一次 `legacyFrameRateFps()`，合法则继承，否则回落 30。
  3. 需要迁移时通过 `ProjectDrafts.updateFrameRate` 写入迁移结果一次；写入失败仅记录错误状态，不阻断草稿恢复。
  4. 迁移完成后再次恢复时项目值已合法，命中优先级 1，不被后续全局配置覆盖，满足幂等性。
- 新建项目（`EditorViewModel` 导入提交路径）：
  - `newProject` 为真时统一写入 `frameRateFps = 30`、`frameRateFieldState = Parsed`；无论历史全局 FPS 为何值。
  - 所有新建入口复用同一草稿创建路径：首页新建、历史项目返回后新建、导入 LRC/SRT、模板创建。
  - 同源重新导入保留当前合法项目 FPS；非法/缺失时才回落 30。
  - 其他项目的草稿文件不参与当前项目写入，项目级 FPS 相互隔离。
- 运行期状态：
  - `EditorUiState.effectiveFrameRateFps` 仅取合法项目级 FPS，否则默认 30；不再读取 `output.frameRateFps` 回落。
  - `frameRateAuthorizedForExport`、业务门禁与真实导出计划保持既有 fail-closed 语义；24/25 仍受既有导出门禁限制。
  - 导出计划继续冻结当前项目 `outputSpec` 与实际保存位置。

### 2.3 设置页重复/归属不明确配置审计（本次只记录，不改未批准语义）

| 位置 | 现象 | 建议 |
|---|---|---|
| `AppSettingsScreen.kt:142-145`（默认画面）与 `AppSettingsScreen.kt:148-151`（默认导出设置） | 两处均使用 `VideoDimensions` 编辑同一默认 `size`，分别走 `changeDefaults(size=...)` 与 `changeOutputSize`，入口重复且保存范围命名不同 | 后续批准后合并为单一“默认输出规格/默认画面”入口，或明确导出分辨率与画面尺寸的产品关系 |
| `AppSettingsScreen.kt:128-134`（首页摘要） | “默认画面”和“默认导出设置”摘要均展示同一 `saved.size`，信息重复 | 配合上项统一摘要文案 |
| `AppSettingsScreen.kt:152-156`（默认导出设置页） | 格式/音轨为只读固定项，与导出工作台能力说明存在信息重复 | 可保留为设置页固定信息，或后续统一由输出规格浮层承担说明 |
| `AppSettingsScreen.kt:139-141`、`144`、`158+` | 主题、默认弹幕样式、默认背景、保存位置归属清晰且唯一 | 保持现状 |

## 3. 修改文件清单

生产代码与资源：

- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/ProjectFrameRate.kt`（新增）
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/repository/AppPreferencesRepository.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/AppPreferencesStore.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorUiState.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModel.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreen.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/settings/AppSettingsScreen.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/settings/AppSettingsViewModel.kt`
- `app/src/main/res/values/phase8_strings.xml`
- `app/src/main/res/values/workspace_strings.xml`

测试：

- `app/src/test/java/com/pockt48/lrc_to_cc_video/domain/model/ProjectFrameRateTest.kt`（新增）
- `app/src/test/java/com/pockt48/lrc_to_cc_video/domain/repository/ProjectDraftFrameRateTest.kt`
- `app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModelTest.kt`
- `app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorCapabilityViewModelTest.kt`
- `app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorUiStateCapabilityGateTest.kt`
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/settings/AppPreferencesLegacyFrameRateTest.kt`（新增）
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/settings/ProjectDraftStoreFrameRateTest.kt`（既有，真机复跑）
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/ProjectFrameRateViewModelPersistenceTest.kt`
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/settings/OutputSettingsTest.kt`

本报告与证据：

- `docs/optimization/ux-03-04/01-implementation-and-acceptance-report.md`
- `docs/optimization/ux-03-04/evidence/ui-screenshots-noh/01-settings-before.png`
- `docs/optimization/ux-03-04/evidence/ui-screenshots-noh/02-export-settings-before.png`
- `docs/optimization/ux-03-04/evidence/ui-screenshots-noh/03-settings-after.png`
- `docs/optimization/ux-03-04/evidence/ui-screenshots-noh/04-export-settings-after.png`
- `docs/optimization/ux-03-04/evidence/gradle/gate-summary.txt`
- `docs/optimization/ux-03-04/evidence/device/test-summary.txt`

## 4. 设置页面调整前后截图

设备：HUAWEI NOH-AN00（Android 12，调试包 `com.pockt48.lrc_to_cc_video.debug`）。基线 APK 与当前 APK 在设备上实机安装后截图。

- 调整前设置首页：[01-settings-before.png](evidence/ui-screenshots-noh/01-settings-before.png)
  - 默认导出设置摘要显示 `1920×1080 · 30 FPS`。
- 调整前导出设置详情：[02-export-settings-before.png](evidence/ui-screenshots-noh/02-export-settings-before.png)
  - 存在“输出帧率”及 24/25/30 FPS 选项。
- 调整后设置首页：[03-settings-after.png](evidence/ui-screenshots-noh/03-settings-after.png)
  - 默认导出设置摘要仅显示分辨率 `1920×1080`。
- 调整后导出设置详情：[04-export-settings-after.png](evidence/ui-screenshots-noh/04-export-settings-after.png)
  - “输出帧率”入口及选项已移除；保留分辨率、固定格式/音轨信息与说明文案。

## 5. T01–T16 验收结果

| ID | 场景 | 覆盖测试/证据 | 结果 |
|---|---|---|---|
| T01 | 全新安装后新建项目 | `ProjectFrameRateTest.newProjectDefaultIs30Fps`；`EditorViewModelTest.newProjectDefaultsTo30FpsAndIgnoresLegacyGlobalFrameRateInExportSnapshot`（无历史草稿新建路径）；真机 `ProjectFrameRateViewModelPersistenceTest.switchingToAnotherSourceDoesNotInheritOldProjectFrameRate` | PASS |
| T02 | 历史全局 FPS 为 60，新建项目 | `EditorViewModelTest.newProjectDefaultsTo30FpsAndIgnoresLegacyGlobalFrameRateInExportSnapshot`（legacy=60，断言项目帧率与导出计划均为 30） | PASS |
| T03 | 旧草稿缺少 FPS，存在合法历史配置 | `EditorViewModelTest.legacyDraftWithoutFrameRateMigratesToLegacyGlobalPreferenceAndPersistsOnce`；真机 `legacyDraftInheritsLegacyGlobalFrameRateOnceAndIsNotOverwrittenLater` | PASS |
| T04 | 旧草稿缺少 FPS，历史配置不可恢复 | `EditorViewModelTest.legacyDraftWithoutFrameRateOrRecoverableLegacyDefaultsTo30`；`EditorCapabilityViewModelTest.legacyDraftWithoutFrameRateOrRecoverableLegacyDefaultsTo30AndPersists`；真机 `legacyDraftMissingFrameRateMigratesTo30PersistsAndSurvivesReimport` | PASS |
| T05 | 草稿已有合法项目 FPS | `EditorViewModelTest.projectFrameRateOverridesGlobalPreferenceInRestoredProjectExport`（60 保留且不写回）；`EditorCapabilityViewModelTest.restoredValidProjectFrameRatesEnterSpecConsistently`（24/25/30/50/60） | PASS |
| T06 | 历史配置非法或类型异常 | `EditorViewModelTest.legacyInvalidFrameRateMigratesByPriorityAndNeverCrashes`；`EditorCapabilityViewModelTest.restoredInvalidTypeFrameRateMigratesSafelyAndPersists`、`restoredBusinessInvalidFrameRatesMigrateByPriorityAndNeverEnterSpecAsInvalid`；真机 `AppPreferencesLegacyFrameRateTest` 非法值/字符串类型不崩溃，`ProjectDraftStoreFrameRateTest.invalidFrameRateFieldDoesNotBreakOtherDraftFields` | PASS |
| T07 | 已迁移草稿重复打开 | `EditorViewModelTest.legacyDraftWithoutFrameRateMigratesToLegacyGlobalPreferenceAndPersistsOnce`（后续 global 变更不覆盖、仅一次写入）；真机 `legacyDraftInheritsLegacyGlobalFrameRateOnceAndIsNotOverwrittenLater`（重建后仍 25） | PASS |
| T08 | A 项目改 60，新建 B 项目 | `EditorViewModelTest.changingProjectFrameRatePersistsOnlyForCurrentProject`；真机 `switchingToAnotherSourceDoesNotInheritOldProjectFrameRate`、`ProjectDraftStoreFrameRateTest.differentProjectsKeepTheirOwnFrameRateWithoutLeakage` | PASS |
| T09 | 退出重启后恢复各项目 FPS | 真机 `sameSourceReimportPersistsFrameRateAndRebuildRestoresIt`、`legacyDraftInheritsLegacyGlobalFrameRateOnceAndIsNotOverwrittenLater`（新 store/重建 ViewModel 恢复）；`b03OutputSelectionPersistsResolutionAndProjectFrameRate` | PASS |
| T10 | 同源重新导入 | `EditorViewModelTest.reimportingSameSourcePreservesMigratedProjectFrameRate`；真机 `sameSourceReimportPersistsFrameRateAndRebuildRestoresIt`、`legacyDraftMissingFrameRateMigratesTo30PersistsAndSurvivesReimport` | PASS |
| T11 | 打开并取消输出规格浮层 | 真机 `OutputSpecOverlayTest.topSpecEntryOpensAndClosesOverlayWithoutProjectSideEffects`、`aspectChangeRequiresConfirmationAndCancelLeavesConfigurationUntouched`、`customDimensionsRequireAspectConfirmationAndCancelHasNoSideEffects` | PASS |
| T12 | 确认修改 FPS | 真机 `OutputSpecOverlayTest.fpsSelectionUpdatesExactProjectFrameRateAndDisables24And25`、`EditorCapabilityUiTest.*`；JVM `EditorCapabilityViewModelTest.selecting480pAnd50FpsUpdatesExactSpecQueryAndPersistsProjectFrameRate`、`frameRateChangedPersistsUpdatesSpecAndDoesNotLeakToNewProject`；浮层按 `projectId` 重置临时状态 | PASS |
| T13 | 打开设置页面不再显示全局 FPS 编辑入口 | 真机 `OutputSettingsTest.canEditExportDefaultsAndSaveAValidatedFolder`（断言“输出帧率”“24 FPS”不存在）及调整前后截图 | PASS |
| T14 | 修改其他默认样式不影响当前项目 FPS | `EditorViewModelTest.projectFrameRateOverridesGlobalPreferenceInRestoredProjectExport`（运行期改全局输出偏好/默认配置后仍 60）、`EditorCapabilityViewModelTest.nonFrameRateEditsPreserveProjectFrameRate` | PASS |
| T15 | 恢复历史 24/25 FPS 项目 | 真机 `ProjectFrameRateViewModelPersistenceTest.restoredValid24And25ProjectsKeepSavedValuesAndRespectExportGate`（保留 24/25 且既有门禁阻止导出）；`EditorCapabilityViewModelTest.readyEnvironmentWithQueryFailedAllowsWithWarningAt30AndFpsGateAt24`、`restoredValidProjectFrameRatesEnterSpecConsistently` | PASS |
| T16 | 纯弹幕及视频合成导出无回归 | 真机 `PureDanmuWithVideoTest`（1/1）、`CompositionMediaRegressionTest`（2/2，含 30 秒合成与音频） | PASS |

## 6. Gradle 构建及 CI 结果

本地门禁（实施代码 `ea86eb7` 上执行）：

```text
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
BUILD SUCCESSFUL
JVM 单元测试: 554 tests, 0 failures, 0 errors, 0 skipped
```

- `:app:testDebugUnitTest`：通过（554/554）。
- `:app:assembleDebug`：通过。
- `:app:assembleDebugAndroidTest`：通过。
- `:app:lintDebug`：通过，无阻断性错误。
- 证据摘要：[gate-summary.txt](evidence/gradle/gate-summary.txt)。

CI：

- 工作流：Android CI（`.github/workflows/android.yml`），执行 JVM 单测、Debug/DebugAndroidTest APK 构建与 Lint。
- 推送 `main` 后运行：<https://github.com/billjyc/pocket48-lrc-to-mp4-converter/actions/runs/49837077932>（head `7201af3`，包含 `ea86eb7`）。
- 结果：`completed` / `success`（JVM 单测、两套 APK 构建与 Android Lint 全部通过）。

## 7. 真机实际运行证据

- 设备：HUAWEI NOH-AN00，Android 12，序列号 `PQY5T20B19007228`；当前环境未连接 iQOO Neo 10。
- 覆盖范围：
  - 设置页面前后截图（见第 4 节）。
  - 数据层真实 DataStore / DraftStore 持久化与异常配置容错（`AppPreferencesLegacyFrameRateTest`、`ProjectDraftStoreFrameRateTest`）。
  - ViewModel + 真实草稿持久化：同源重新导入、重建恢复、跨项目隔离、历史缺失/非法/24/25 迁移（`ProjectFrameRateViewModelPersistenceTest`）。
  - 设置页 UI 断言（`OutputSettingsTest`）。
  - 输出规格浮层 9 项交互与取消/确认/能力状态（`OutputSpecOverlayTest`）及顶栏能力 UI（`EditorCapabilityUiTest`）。
  - 代表性导出回归：纯弹幕 `PureDanmuWithVideoTest`、视频合成 `CompositionMediaRegressionTest`。
- 详细清单：[test-summary.txt](evidence/device/test-summary.txt)。

## 8. 未验证事项及新增缺陷

未验证事项：

- iQOO Neo 10 设备未连接，本轮未在该设备复跑设置页面、项目切换、草稿恢复与代表性导出；已按要求用可用真机 NOH-AN00 完成同等功能覆盖，但 iQOO 单机结果仍待补验。
- 未执行 B-05 全量多设备/规格/模式媒体性能矩阵（本轮不要求）。
- 未执行 `./gradlew :app:connectedDebugAndroidTest` 全量仪器化套件，仅执行与改动相关的定向类及代表性导出回归类。
- GitHub Actions 工作流为推送后异步执行；本地已执行等价门禁（单测、Debug APK、AndroidTest APK、Lint）且全部通过，远端运行 `49837077932` 已确认 `success`。
- 设置页重复/归属不明确入口仅完成审计记录，未按未批准决策调整其产品语义。

新增缺陷：无。

## 9. 验收清单

- [x] 历史草稿 FPS 三级迁移规则、幂等写入、兼容读取与异常容错已实现。
- [x] 所有新建项目默认 30 FPS；同源重新导入保留既有合法项目 FPS；项目间隔离。
- [x] 设置页全局 FPS 编辑入口移除，UI/ViewModel/写接口清理，并保留其他设置功能。
- [x] 输出规格浮层沿用现有实现，项目切换临时状态隔离，确认/取消语义正确。
- [x] 旧字段与旧数据兼容保留，未做破坏性存储结构变更。
- [x] 未修改正式 Registry、24/25 门禁、CFR/VFR 容差、编码器回退或核心编码渲染链路。
- [x] T01–T16 均有对应测试或真机证据，结果 PASS。
- [x] Gradle 全部门禁通过，交付报告与截图/摘要证据归档。
- [x] 已提交并推送 GitHub，等待审核；未开始 UX-03-05。
