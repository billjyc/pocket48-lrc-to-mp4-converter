# UX-03-05 工作台、配置迁移与输出规格联合回归验收报告

## 1. 结论与 SHA

**验收建议：PASS WITH NOTES**

- 工作台、项目级 FPS、历史配置迁移、输出规格浮层与生产导出链路在最终构建上联合回归通过。
- 唯一需要说明的覆盖缺口：当前环境未连接 iQOO Neo 10，iQOO 侧标记为 **NOT TESTED**；已用 NOH-AN00 完成最终构建的同等定向回归，并复用 B-05 已归档的 iQOO 原始证据。
- 未发现阻塞缺陷，未修改生产代码、渲染/编码引擎、正式 VerifiedOutputRegistry 或导出验证门禁。

Git 信息：

- 验收基线：`bbc261a`（UX-03-04 报告提交，含 `ea86eb7` 实施代码与 `7201af3` 远程文档合并）。
- 补充验证用例提交：`ee57b34`（仅测试代码：迁移持久化失败/恢复、浮层项目切换临时状态隔离）。
- 本报告及证据提交：见 `docs/optimization/ux-03-05/` 所在提交；报告基于已通过门禁的 `ee57b34` 内容生成。

## 2. 验证环境与构建版本

- 真机（最终构建定向回归）：HUAWEI NOH-AN00，Android 12（API 31），设备序列号 `PQY5T20B19007228`。
- 真机（iQOO Neo 10）：当前未连接，**NOT TESTED**；导出链路基础矩阵复用 `docs/optimization/ux-03-03-b-05/evidence/device/final-iqoo-*.log` 既有原始证据。
- 构建：`app/build/outputs/apk/debug/app-debug.apk`（`applicationId` 为调试包 `com.pockt48.lrc_to_cc_video.debug`，未修改生产 `applicationId`/签名）。
- 测试输入：仓库根目录 `sample.lrc`（332 条样例，本地 HTTP 夹具用于真机冷启动验证）；仪器化导出测试使用既有合成夹具。
- 产物校验：由 `ExportArtifactVerifierTest`（结构/流/帧数/规格/解码校验）与 `ExportCoordinatorGateTest`（不合格产物不发布、不留临时文件）执行，原始结果见对应 XML。

## 3. 验收矩阵与实际结果

### A. 项目及配置持久化

| 项 | 验证方式 | 实际结果 |
|---|---|---|
| 新建项目默认 30 FPS | JVM `EditorViewModelTest.newProjectDefaultsTo30FpsAndIgnoresLegacyGlobalFrameRateInExportSnapshot`；真机 `ProjectFrameRateViewModelPersistenceTest.switchingToAnotherSourceDoesNotInheritOldProjectFrameRate`；真机 UI 新建项目浮层初始值 `1920×1080 · 30 fps` | PASS |
| 历史草稿三级迁移规则及幂等性 | 真机 `AppPreferencesLegacyFrameRateTest`（3/3）、`ProjectFrameRateViewModelPersistenceTest.legacyDraftMissingFrameRateMigratesTo30PersistsAndSurvivesReimport`、`legacyDraftInheritsLegacyGlobalFrameRateOnceAndIsNotOverwrittenLater`；JVM 554 项（含 `ProjectFrameRateTest` 与 `EditorViewModelTest`） | PASS |
| 合法 24/25 FPS 恢复与导出门禁 | 真机 `ProjectFrameRateViewModelPersistenceTest.restoredValid24And25ProjectsKeepSavedValuesAndRespectExportGate`；JVM `EditorCapabilityViewModelTest` 相关门禁用例 | PASS |
| 跨项目隔离、同源重新导入 | 真机 `ProjectFrameRateViewModelPersistenceTest.b03OutputSelectionPersistsResolutionAndProjectFrameRate`、`sameSourceReimportPersistsFrameRateAndRebuildRestoresIt`、`switchingToAnotherSourceDoesNotInheritOldProjectFrameRate`；`ProjectDraftStoreFrameRateTest.differentProjectsKeepTheirOwnFrameRateWithoutLeakage` | PASS |
| 实际冷启动恢复 | NOH-AN00 实机 UI 导入 `sample.lrc` 新建项目（初始 30 fps）→ 浮层改 60 FPS → `am force-stop` 杀进程 → 重启 App → 打开项目与输出规格浮层仍为 `1920×1080 · 60 fps`，`run-as` 读取 `no_backup/active-project/project.json` 为 `frameRateFps: 60` | PASS（人工 adb 证据，见证据目录） |
| 迁移持久化失败及后续恢复 | 新增补充用例 `ProjectFrameRateViewModelPersistenceTest.migrationPersistenceFailureKeepsRecoveredValueAndNextRestorePersistsOnce`（模拟 `updateFrameRate` 写盘失败：内存保留已恢复 25 FPS、磁盘仍未迁移；下次恢复成功写回 25 FPS 且不重复写） | PASS |

### B. 工作台交互

| 项 | 验证方式 | 实际结果 |
|---|---|---|
| 四个一级工具及二级 Tab | 真机 `EditorWorkspaceScreenTest`（6/6，含 `fourToolsOwnContentRememberTabsAndPreservePlayback`、`secondaryTabsStayReachableAt360And390DpWithLargeFont`） | PASS |
| 顶栏输出规格与项目实际状态一致 | 真机 `EditorWorkspaceScreenTest.topOutputSpecReadsRealProjectStateAndOpensOutputOverlayWithoutSideEffects`、`EditorCapabilityUiTest`（2/2） | PASS |
| 浮层取消、确认、项目切换及临时状态隔离 | 新增补充用例 `OutputSpecOverlayTest.projectSwitchResetsOverlayTransientStateAndReadsNewProjectFps`；真机 `OutputSpecOverlayTest`（10/10，含取消无副作用、确认更新、24/25 受限、能力状态展示、360dp 大字体） | PASS |
| 设置页面不再出现全局 FPS 入口 | 真机 `OutputSettingsTest`（1/1）；真机 UI dump 仅有“默认导出设置”“1920×1080”，无“输出帧率/FPS”；截图 `final-settings-no-global-fps.png` | PASS |
| 修改其他默认设置不污染当前项目 | JVM `EditorViewModelTest.projectFrameRateOverridesGlobalPreferenceInRestoredProjectExport`、`EditorCapabilityViewModelTest.nonFrameRateEditsPreserveProjectFrameRate`；全量 JVM 单测通过 | PASS |

### C. 生产导出链路

| 项 | 验证方式 | 实际结果 |
|---|---|---|
| 导出计划使用正确的项目规格及最新快照 | JVM 554 项（含 `EditorViewModelTest`、`ExportFailuresTest`、`ExportPresentationTest`）；真机 `ExportCoordinatorGateTest`（20/20）、`ExportCoordinatorEngineTest`（14/14） | PASS |
| 代表性纯弹幕及视频合成导出 | NOH-AN00 最终构建：`PureDanmuWithVideoTest`（1/1）、`CompositionMediaRegressionTest`（2/2） | PASS |
| 非零起点、音轨同步、末帧及输出区间 | `CompositionMediaRegressionTest.nonZeroStartKeepsAudioAndAlignsTracks`、`thirtySecondCompositionCompletesWithAudio`；`ExportClipTest`（3/3，含 `clipRestoresTheProjectFrameAndKeepsMuxedTimestampsRelative`）；`VideoRegionExportTest`（9/9） | PASS |
| 能力不足、导出失败、取消、重试 | 真机 `ExportCoordinatorGateTest`（能力/门禁/警告确认/取消租约）、`ExportCoordinatorEngineTest`（取消无残留、重复提交、中断恢复、资源有界、灭屏导出等 14 项）；JVM `ExportFailuresTest`（可重试分类）、`EditorViewModelTest.launcherFailureClearsThePendingRequestAndAllowsRetry` | PASS |
| 不合格产物不得发布至相册 | 真机 `ExportCoordinatorGateTest.artifactVerificationFailureDoesNotPublishOrLeaveTemporaryFile`、`encoderIdentityMismatchDoesNotPublishOrLeaveTemporaryFile`；`ExportArtifactVerifierTest`（8/8，含错误规格、帧数不变量、损坏容器、解码超时、取消无残留） | PASS |

## 4. 构建与测试结果

### 4.1 Gradle 门禁（基线 `bbc261a` + 补充测试 `ee57b34`）

```text
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
BUILD SUCCESSFUL
JVM 单元测试: 554 tests, 0 failures, 0 errors, 0 skipped
```

- `:app:testDebugUnitTest`：通过（554/554）。
- `:app:assembleDebug`：通过。
- `:app:assembleDebugAndroidTest`：通过。
- `:app:lintDebug`：通过，无阻断性错误。
- 原始门禁日志：[gradle-final-gate.log](evidence/gradle/gradle-final-gate.log)。

### 4.2 定向仪器化测试（NOH-AN00，最终构建）

执行方式：`./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<class>`

| 测试类 | 用例数 | 结果 | 原始 XML |
|---|---:|---|---|
| `AppPreferencesLegacyFrameRateTest` | 3 | 0 失败 | [xml](evidence/device/xml/AppPreferencesLegacyFrameRateTest.xml) |
| `ProjectDraftStoreFrameRateTest` | 5 | 0 失败 | [xml](evidence/device/xml/ProjectDraftStoreFrameRateTest.xml) |
| `ProjectFrameRateViewModelPersistenceTest` | 8 | 0 失败 | [xml](evidence/device/xml/ProjectFrameRateViewModelPersistenceTest.xml) |
| `OutputSettingsTest` | 1 | 0 失败 | [xml](evidence/device/xml/OutputSettingsTest.xml) |
| `OutputSpecOverlayTest` | 10 | 0 失败 | [xml](evidence/device/xml/OutputSpecOverlayTest.xml) |
| `EditorWorkspaceScreenTest` | 6 | 0 失败 | [xml](evidence/device/xml/EditorWorkspaceScreenTest.xml) |
| `EditorCapabilityUiTest` | 2 | 0 失败 | [xml](evidence/device/xml/EditorCapabilityUiTest.xml) |
| `ExportCoordinatorGateTest` | 20 | 0 失败 | [xml](evidence/device/xml/ExportCoordinatorGateTest.xml) |
| `ExportArtifactVerifierTest` | 8 | 0 失败 | [xml](evidence/device/xml/ExportArtifactVerifierTest.xml) |
| `ExportClipTest` | 3 | 0 失败 | [xml](evidence/device/xml/ExportClipTest.xml) |
| `ExportCoordinatorEngineTest` | 14 | 0 失败 | [xml](evidence/device/xml/ExportCoordinatorEngineTest.xml) |
| `PureDanmuWithVideoTest` | 1 | 0 失败 | [xml](evidence/device/xml/PureDanmuWithVideoTest.xml) |
| `CompositionMediaRegressionTest` | 2 | 0 失败 | [xml](evidence/device/xml/CompositionMediaRegressionTest.xml) |
| `VideoRegionExportTest` | 9 | 0 失败 | [xml](evidence/device/xml/VideoRegionExportTest.xml) |
| **合计** | **92** | **0 失败 / 0 错误** | |

对应命令原始日志位于 `docs/optimization/ux-03-05/evidence/device/*.log`。

### 4.3 真机冷启动与截图证据

- 冷启动观察记录：[cold-start-observations.txt](evidence/device/cold-start-observations.txt)
- 冷启动恢复 60 FPS 浮层截图：[cold-start-restored-60fps.png](evidence/device/cold-start-restored-60fps.png)
- 最终构建设置页无全局 FPS 入口截图：[final-settings-no-global-fps.png](evidence/device/final-settings-no-global-fps.png)

## 5. 补充的验证用例（仅测试代码）

1. `ProjectFrameRateViewModelPersistenceTest.migrationPersistenceFailureKeepsRecoveredValueAndNextRestorePersistsOnce`
   - 覆盖“迁移持久化失败及后续恢复”：真实草稿存储委托 wrapper 在 `updateFrameRate` 抛 `IOException`，验证恢复后内存状态保留合法帧率、磁盘草稿未伪迁移；下一次恢复成功写回且仅写一次。
2. `OutputSpecOverlayTest.projectSwitchResetsOverlayTransientStateAndReadsNewProjectFps`
   - 覆盖“项目切换浮层临时状态隔离”：展开高级设置后切换项目，浮层临时展开态重置，摘要与选中项读取新项目实际 60 FPS。
3. 既有 `EditorViewModelTest` 仅清理测试代码空行，未改变断言。

## 6. 实际缺陷与未验证事项

实际缺陷：

- 本轮联合回归未发现产品/导出链路缺陷。

未验证事项（NOT TESTED）：

- iQOO Neo 10 真机：当前环境未连接，本轮未执行；复用 B-05 已归档 iQOO 原始导出证据作为历史参考，最终构建 iQOO 结果标记 NOT TESTED。
- 未执行全量 `./gradlew :app:connectedDebugAndroidTest`（按要求仅执行受影响/缺失验证的定向仪器化类）。
- 未重复执行 B-05 全量多设备/多规格媒体性能矩阵。
- 实际冷启动通过 NOH-AN00 adb 人工步骤与真实草稿文件验证，未纳入自动化仪器化用例（作为报告附带原始观察与截图证据归档）。

## 7. 证据目录

```text
docs/optimization/ux-03-05/
├── 01-joint-acceptance-report.md
└── evidence/
    ├── gradle/gradle-final-gate.log
    └── device/
        ├── *.log（14 个定向测试类原始命令日志）
        ├── xml/*.xml（14 个测试类原始 XML，共 92 用例）
        ├── cold-start-observations.txt
        ├── cold-start-restored-60fps.png
        └── final-settings-no-global-fps.png
```
