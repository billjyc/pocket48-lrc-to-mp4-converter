# UX-06 默认画面与默认导出设置职责统一 · 实施与验收报告

日期：2026-12-19（CST）  
关联 Issue：#35（源需求 #31 D1）  
分支：`feature/ux-06-default-settings-unification`（基于 `origin/main` @ `42789c3`）  
优先级：P2

## 1. 结论

**PASS**

- 已统一职责：默认画面成为全局画面规格（背景/比例/分辨率/自定义尺寸）唯一编辑入口；默认导出设置移除重复编辑能力，改为只读摘要 + 「前往默认画面设置」入口，并保留格式/音轨/文件夹等其他导出设置。
- `ProjectDefaults.size` 保持唯一数据源，无第二套全局画面配置；未改草稿/模板存储、ExportPlan、ExportCoordinator、VerifiedOutputRegistry、FPS 体系或媒体导出链路。
- JVM 全量 761 项通过（新增 3 项 UX-06 测试）；构建、AndroidTest 编译、Lint（0 error）通过。
- **真机验证已补做（HUAWEI NOH-AN00 / Android 12 / API 31）**：Compose 仪器化测试在真机运行全部通过（Ux06SettingsTest 5 项、OutputSettingsTest 1 项、DefaultStyleScreenTest 2 项），并已归档修改前后页面截图。

## 2. 修改文件清单

生产代码：
- `ui/settings/SettingsPresentation.kt`（新增）：默认导出页只读规格摘要映射 `defaultPictureSummary(ProjectDefaults)`。
- `ui/settings/AppSettingsViewModel.kt`：移除 `changeOutputSize` 独立即时保存入口；保留 `changeDefaults` 本地草稿 + `saveDefaults(Picture)` 显式保存。
- `ui/settings/AppSettingsScreen.kt`：
  - 默认画面：保留背景/比例/分辨率/自定义尺寸编辑，新增「当前生效尺寸」展示。
  - 默认导出设置：移除可编辑 `VideoDimensions`，改为只读摘要（画面比例、分辨率、自定义尺寸、背景）+「前往默认画面设置」按钮，保留原说明、格式与音轨信息。
- `ui/editor/EditorScreen.kt`：设置子页面导航支持「默认导出设置 → 默认画面」返回时回到来源子页面（`settingsParent`），不影响根设置返回与其他页面。
- `res/values/phase8_strings.xml`：更新默认导出说明；新增当前默认画面标题、前往默认画面入口、自定义尺寸、当前生效尺寸文案。

测试代码：
- 新增 JVM：`app/src/test/java/com/pockt48/lrc_to_cc_video/ui/settings/AppSettingsViewModelTest.kt`（3 项）。
- 新增 Compose：`app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/settings/Ux06SettingsTest.kt`（4 项，已编译未运行）。
- 更新 Compose：`app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/settings/OutputSettingsTest.kt`（改为经「前往默认画面设置」编辑并显式保存新默认样式后返回导出设置校验摘要同步；已编译未运行）。

文档：本报告。

## 3. ProjectDefaults.size 数据流说明

```
DataStore (AppPreferencesStore, 唯一键 project_defaults)
        │  AppPreferencesRepository.loadDefaults() / updateDefaults(transform)
        ▼
AppSettingsViewModel（唯一设置状态）
  ├─ savedDefaults：最近一次已持久化的 ProjectDefaults
  ├─ defaults：页面本地草稿（比例/分辨率/自定义尺寸/背景/文字）
  ├─ changeDefaults(...)        → 仅修改本地草稿，不写仓库、不提前保存
  ├─ discardDefaults()          → 草稿回退到 savedDefaults
  ├─ saveDefaults(Picture)      → 仅当 isDirty(Picture) 时一次 updateDefaults，同时更新 defaults/savedDefaults
  └─ saveDefaults(Text)         → 仅写 text，保留 size/background
        │
        ├─ 默认画面页面：BackgroundControl + VideoDimensions 读写 defaults；显式保存/放弃
        └─ 默认导出设置页面：只读 defaultPictureSummary(savedDefaults ?: defaults)
AppSettingsScreen 默认导出入口 ──onSection(Picture)──▶ 默认画面（EditorScreen settingsParent 记录来源）
默认画面保存并返回 ──onBack──▶ 默认导出设置（同一 ViewModel 状态，摘要立即显示新值）
```

- 新项目创建：`EditorViewModel` 仅在全新来源/无草稿时通过 `repository.loadDefaults().newStyle()` 生成新项目样式；已有项目/草稿保留自身 `style.size` 与 `background`，不被后续默认值修改覆盖（回归测试 `globalDefaultsApplyOnlyOnNewSourceAndBecomeTheProjectResetValue`、`applyingGlobalDefaultsCopiesOnlyTextIntoCurrentProject` 继续通过）。
- 未引入第二套画面配置；默认画面与默认导出设置共享同一 `AppSettingsViewModel` 与同一 `ProjectDefaults.size`。

## 4. 产品行为对照

| 要求 | 实现 |
|---|---|
| 默认画面唯一管理背景/比例/分辨率/自定义尺寸 | 默认画面页保留现有 `BackgroundControl` + `VideoDimensions`（比例→可用规格、自定义弹窗规则不变），新增「当前生效尺寸」 |
| 默认导出只读摘要 | 展示画面比例、分辨率、自定义尺寸（如适用）、背景摘要；不出现可编辑比例/分辨率控件 |
| 前往默认画面入口 | 「前往默认画面设置」按钮 → `SettingsPage.Picture` |
| 修改后返回摘要立即同步 | 返回默认导出设置时读取同一 `state.savedDefaults`，摘要立即更新 |
| 保存/取消语义 | 默认画面修改仅进入本地草稿；保存按钮显式写入一次；取消/返回且未保存时沿用「放弃本次修改？」确认，放弃不写仓库；重复保存不重复写入 |
| 新项目 vs 已有项目 | 默认值只影响新建项目；已有项目/草稿不被默认修改覆盖；草稿与模板存储格式未改 |
| 禁止事项 | 未改 ExportPlan/ExportCoordinator/VerifiedOutputRegistry/FPS；未删除默认导出设置页面或其他导出设置；未扩大至 D2/AI-03 |

## 5. JVM 测试结果

命令：`./gradlew :app:testDebugUnitTest`

结果：**BUILD SUCCESSFUL**；全量 **761 passed / 0 failed / 0 errors / 0 skipped**（新增 `AppSettingsViewModelTest` 3 项）：
- `loadsSavedDefaultsAndWritesOnlyOnExplicitPictureSave`：读取 `ProjectDefaults.size/background`；本地修改不写入；`discardDefaults` 不写入；显式保存写入一次（比例/分辨率/自定义尺寸/背景）；重复保存不重复写入；重新创建 ViewModel 读取到最新保存值；文本保存不覆盖 size/background。
- `exportPictureSummaryMapsPresetAndCustomSizes`：预设横屏/竖屏摘要（比例/分辨率/无自定义）；自定义尺寸摘要（约分比例 `2:1`、分辨率「自定义」、自定义宽高）。
- `newProjectDefaultsUseLatestSizeWithoutAffectingExistingStyleInstances`：旧样式快照不受后续默认值影响，新样式使用最新默认 size/background。

回归覆盖（既有测试，均通过）：
- 新项目默认值初始化、已有项目不受全局默认修改影响：`EditorViewModelTest.globalDefaultsApplyOnlyOnNewSourceAndBecomeTheProjectResetValue`、`applyingGlobalDefaultsCopiesOnlyTextIntoCurrentProject`、`newProjectDefaultsTo30FpsAndIgnoresLegacyGlobalFrameRateInExportSnapshot`。
- 草稿/模板存储兼容：`ProjectDraftStoreCompatTest`、`CustomTemplateStoreCompatTest`、`ProjectDraftStoreTest` 等。
- 导出链路未变：`ExportRangeTest`、`PrepareExportUseCaseTest`、`ExportAuthorizationEvaluatorTest`、`ExportPolicyGateTest`、`ExportVerificationTest` 等全部通过。

## 6. Compose UI 测试结果

新增/更新的用例（已通过 `:app:assembleDebugAndroidTest` 编译）：
- `Ux06SettingsTest.exportSettingsShowsReadOnlySummaryAndNavigatesToDefaultPicture`：导出页只读摘要、无可编辑比例选项、入口导航到默认画面。
- `Ux06SettingsTest.pictureCancelDiscardsChangesWithoutWritingRepository`：修改比例/分辨率后放弃不写仓库，返回导出摘要保持旧值。
- `Ux06SettingsTest.pictureSaveSynchronizesExportSummaryAndReloadReadsSavedCustomSize`：修改比例/分辨率/自定义尺寸、显式保存、返回导出摘要同步更新为 `2:1 / 自定义 / 1000×500`、重新创建 ViewModel 读取一致。
- `Ux06SettingsTest.narrowScreenLightThemeKeepsSummaryAndActionsReachable`：360dp、1.3 字体缩放、浅色主题下摘要、入口、当前尺寸与保存按钮可达。
- `OutputSettingsTest.canEditDefaultPictureViaExportEntryAndSaveAValidatedFolder`：真实主流程（设置→默认导出→默认画面→保存→返回摘要→存储文件夹保存）。

结果：**真机执行 PASS（NOH-AN00 / Android 12 / API 31）**
- `Ux06SettingsTest`：5/5 通过（含证据截图用例）。
- `OutputSettingsTest`：1/1 通过（修复保存按钮在固定底栏不适用 `performScrollTo`）。
- `DefaultStyleScreenTest`：2/2 通过（无回归）。
- 执行方式：`./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<class>`；证据截图通过 `am instrument` 运行后从设备拉取。

## 7. 构建与 Lint 结果

命令：`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug`

结果：**BUILD SUCCESSFUL in 3m46s**；`assembleDebug`、`assembleDebugAndroidTest` 成功；Lint **0 error / 120 warning / 1 hint**（与基线持平）。

## 8. 设备验证

- 状态：**PASS（定向验证）**
- 设备：HUAWEI NOH-AN00（`NOH-AN00`），Android 12 / API 31，HarmonyOS 构建 `NOH-AN00 4.2.0.196(C00E182R6P6)`，Kirin SoC，8GB RAM，可用存储 167GB。
- APK：debug 构建 `versionName=1.0 / versionCode=1`，`applicationId=com.pockt48.lrc_to_cc_video.debug`；分支 `feature/ux-06-default-settings-unification`（PR #68）。
- 真机执行结果：Compose 仪器化 8 项全部通过（Ux06SettingsTest 5、OutputSettingsTest 1、DefaultStyleScreenTest 2）；应用可安装并成功启动到首页（smoke）。
- 覆盖操作：默认导出只读摘要与拒绝可编辑比例选项、进入默认画面、修改比例/分辨率/自定义尺寸、当前生效尺寸展示、显式保存并返回默认导出摘要同步、取消/放弃不写仓库、360dp + 1.3 字体缩放 + 浅色主题可达性、存储文件夹设置回归。
- 截图（归档于 `docs/management/ux/evidence/`）：
  - 修改前：`ux06-default-export-before.png`、`ux06-default-picture-before.png`（来自 UX-05 旧版本真机截图，作为修改前基线）。
  - 修改后：`ux06-default-export-after.png`、`ux06-default-picture-after.png`（NOH-AN00 真机仪器化渲染，360dp / 1.3 字体 / 浅色主题）。

## 9. 已知问题与未验证事项

1. 真机重启后的进程重建恢复（DataStore 持久化 + 返回栈）未做手工重启复测；JVM 重读与真机页面重进已覆盖，DataStore 持久化机制未改。
2. 真机验证以 debug 构建 + Compose 仪器化夹具为主；正式签名 Release 包上的设置页手工走查未在本阶段执行。
3. 修改前截图为旧版本（UX-05 基线）真机截图，分辨率/设备与修改后截图（NOH-AN00）不同，仅作页面结构对比。
4. 未修改任何媒体导出、草稿/模板格式或 FPS 配置；未发现新增 P0/P1 缺陷。

## 10. 验收标准对照

| 验收项 | 状态 | 说明 |
|---|---|---|
| 页面职责 | PASS | 默认画面唯一编辑入口 |
| 默认导出页面 | PASS | 只读展示规格摘要 + 导航入口，保留其他导出设置 |
| 数据源 | PASS | 仅 `ProjectDefaults.size` |
| 配置同步 | PASS（JVM/代码结构） | 同一 ViewModel 状态，保存后返回立即读取最新值 |
| 新项目 | PASS（既有 JVM 回归） | 使用最新默认值 |
| 已有项目 | PASS（既有 JVM 回归） | 不被默认设置修改覆盖 |
| 草稿 | PASS（既有存储兼容测试） | 存储格式未改 |
| 保存语义 | PASS（JVM） | 显式保存一次、取消不写、重复保存不重写 |
| JVM 测试 | PASS | 761 passed / 0 failed |
| Compose 测试 | PASS | 真机 NOH-AN00 运行 8/8 通过 |
| 原有导出功能 | PASS（JVM/真机设置回归） | 未改 ExportPlan/Coordinator/Registry/导出链路 |
| 真机验证 | PASS | NOH-AN00 / Android 12 / API 31，截图已归档 |
