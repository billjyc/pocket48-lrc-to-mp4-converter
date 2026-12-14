# 06 · 测试与验收方案

> 初始为「验收矩阵 + 命令清单」；UX-01（2026-12-13）已实际执行 JVM 单测、assembleDebug 与 lintDebug，结果见下方「UX-01 执行结果」。

## 命令清单

```sh
# JVM 单测 + 打包
./gradlew :app:testDebugUnitTest :app:assembleDebug
# Lint
./gradlew :app:lintDebug
# 连接设备后
./gradlew :app:connectedDebugAndroidTest
```

## UX-01 执行结果（2026-12-13）

| 命令 | 结果 | 说明 |
|---|---|---|
| `./gradlew :app:testDebugUnitTest :app:assembleDebug` | ✅ BUILD SUCCESSFUL | 179 个 JVM 测试全部通过（含新增 `RecentImportRulesTest`/`SharedLinkTest`/`ProjectDefaultsTest` 与 2 个 ViewModel 时间戳用例） |
| `./gradlew :app:lintDebug` | ✅ BUILD SUCCESSFUL | 0 error；108 warning / 2 hint，均为既有问题（`InlinedApi`、`ModifierParameter`、`UnusedResources`、`UseKtx`），本轮未新增 |
| `./gradlew :app:connectedDebugAndroidTest` | ⚠️ FAILED（11m17s，真机 HUAWEI NOH-AN00 / Android 12） | 119 个仪器化用例：**通过 90 / 失败 29 / 跳过 0**。与 UX-01 相关的 UI 用例**全部通过**；29 个失败全部集中在媒体/导出管线且为缺少设备侧夹具、通知权限或既有断言问题，见下表 |

### 仪器化测试结果分解

与 UX-01 直接相关的用例（全部通过）：

| 测试类 | 结果 |
|---|---|
| `ImportScreenTest`（单入口 / 最近项目重命名删除 / 非法链接提示） | 3 / 3 通过 |
| `EditorWorkspaceScreenTest`、`VideoRegionScreenTest`、`ExportRangeControlsTest`、`OutputSettingsTest` | 1 / 1、1 / 1、2 / 2、1 / 1 通过 |
| `VideoAssetPanelTest`、`MyTemplatesScreenTest`、`RenderTaskScreenTest`、`DanmuStyleEditorTest`、`CustomTemplateEditorScreenTest`、`BrandResourcesTest` | 9 / 9、1 / 1、1 / 1、1 / 1、1 / 1、2 / 2 通过 |

失败用例分类（29 个，均不在本轮改动路径内）：

| 分类 | 数量 | 用例 | 证据 |
|---|---|---|---|
| 缺少设备侧夹具（`cacheDir/smoke/joined.ts`、`files/g104/long_30m.mp4` 等） | 25 | `FfmpegRemuxerProductionTest`(7)、`CompositionGateTest`(3)、`CompositionEngineTest`(2)、`CompositionPlaybackTest`(2)、`TransformerReplaySmokeTest`(2)、`VideoFormatCompatibilityTest`(2)、`ExportClipBenchmarkTest`、`AacPacketTest`、`CompositionFixtureTest`、`CompositionOverlayTest`、`Gate104ReliabilityTest`、`Media3DanmuBenchmarkTest`、`NativeMp4RemuxerTest` | `AssumptionViolatedException`（`assumeTrue` 夹具缺失）或 `IllegalStateException: 缺少夹具 …` |
| 通知未出现 | 1 | `ExportCoordinatorEngineTest.notificationReportsRealProgressDuringExport` | `AssertionError: 通知未出现：[]`（未授予 `POST_NOTIFICATIONS`） |
| 既有包名断言 | 1 | `ExampleInstrumentedTest.useAppContext` | `ComparisonFailure: expected …lrc_to_cc_video but was …lrc_to_cc_video[.debug]` |
| 需人工 kill 探针 | 1 | `ExportKillProbeTest.submitLongExportForKillProbe` | 失败详情为空，用例本身要求外部终止进程 |
| 播放面超时 | 1 | `ExoVideoPlayerTest.reattachingTheSurfaceRendersTheFrameAtTheNewPosition` | `AssertionError: 输出面未绘制出预期画面，最后采样 Unknown（超时 10000ms）` |

说明：

- 首轮全量运行曾出现 `ImportScreenTest.recentProjectMenuRenamesAndDeletesTheSelectedRow` 超时，经单方法重跑、整类重跑与本次全量重跑各一次均通过；该用例依赖本地 `ServerSocket` 连续两次 `accept`，属时序敏感用例，已记录为 flaky 风险。
- **未做改造前代码的对照复跑**（`/tmp/muke-before` worktree 仅用于采 before 截图），因此上表 29 项按「证据归类」判定为既有环境/夹具问题，而非通过 before/after 双跑证明。
- 采集后已 `adb shell wm size reset`、`adb reverse --remove tcp:8234` 并停止本地 HTTP 服务。

### UX-01 缺陷修复复验（D1/D2/D3，2026-12-13）

| 命令 | 结果 | 说明 |
|---|---|---|
| `./gradlew :app:testDebugUnitTest` | ✅ BUILD SUCCESSFUL | **189 个 JVM 测试全部通过**（新增 `ProjectMetaTextTest` 4 例、`ImportFailureTest` 4 例、`RecentImportRulesTest.touchRecordsANewAspectWithoutMovingTheEditTimeForward`、`EditorViewModelTest.importedLinkSharesOneNameBetweenTheProjectAndItsRecentRow`） |
| `./gradlew :app:assembleDebug` | ✅ BUILD SUCCESSFUL | 修复后 APK 用于真机复验 |
| `./gradlew :app:lintDebug` | ✅ BUILD SUCCESSFUL | 0 error，warning 数量与修复前一致 |
| `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=…ImportScreenTest` | ✅ BUILD SUCCESSFUL | 真机 3 / 3 通过（含把「网络链接」断言改为「直播回放」的重命名/删除流程、非法链接中文提示） |

覆盖新增行为的断言：

- `ProjectMetaTextTest`：今天 / 昨天 / 跨年日期格式、时间缺失、比例缺失。
- `ImportFailureTest`：网络类异常→固定中文文案、英文流错误→兜底文案、底层已是中文→保留原因、文件缺失/权限/未知异常。
- `RecentImportRulesTest`：仅比例变化时保留原 `lastEditedAt`（展示变化不算一次编辑）。
- `EditorViewModelTest`：链接导入后当前项目名与最近记录名一致，且最近记录带 `aspectLabel = "16:9"`。

真机复验（360dp，HUAWEI NOH-AN00 / Android 12）：最近项目行显示「直播回放 / 今天 20:27 · 16:9」；两个链接项目同名不同时间；打开最近项目返回后顺序与时间不变；导入失败提示为中文（`after/import-error-360dp.png`）。

未覆盖：`ImportFailure` 的映射逻辑未做 ViewModel 级 JVM 集成断言（`EditorViewModel.load` 的失败分支会调用 `android.util.Log.w`，项目未配置 `returnDefaultValues`，JVM 下会抛 `Method w in android.util.Log not mocked`），改由真机手动复验；如需补测，应先在测试配置中处理 `android.util.Log`。

已知限制：`ImportScreenTest.recentProjectMenuRenamesAndDeletesTheSelectedRow` 依赖设备上只有本次流程产生的项目行；因链接项目默认名统一为「直播回放」，若设备残留同名记录会导致 `「直播回放」的项目操作` 多节点匹配失败，重跑前需 `adb shell pm clear` 或卸载应用（Gradle 连接测试结束后会自动卸载，故标准流程不受影响）。

采集后已 `adb shell wm size reset`、`adb reverse --remove tcp:8234` 并停止本地 HTTP 服务。

### 大字体与 TalkBack 走查复验（D4，2026-12-13）

| 命令 | 结果 | 说明 |
|---|---|---|
| `./gradlew :app:testDebugUnitTest :app:assembleDebug` | ✅ BUILD SUCCESSFUL | 189 个 JVM 测试全部通过（本轮无新增 JVM 用例） |
| `./gradlew :app:lintDebug` | ✅ BUILD SUCCESSFUL | 0 error / 108 warning / 2 hint，与 D1~D3 修复后一致（`UnusedResources` 59、`UseKtx` 18、依赖版本类 11、其余零星），本轮新增/修改文件未引入新告警 |
| `./gradlew :app:connectedDebugAndroidTest -P…class=…ImportScreenTest` | ✅ BUILD SUCCESSFUL | 真机 3 / 3 通过（标准配置：`wm size reset`、font_scale 1.0） |
| `./gradlew :app:connectedDebugAndroidTest -P…class=…ImportScreenAccessibilityTest` | ✅ BUILD SUCCESSFUL | 真机 3 / 3 通过，含本轮新增 `importSheetKeepsPrimaryActionInsideTheWindow` |

新增/变更的仪器化断言：

- `importSheetKeepsPrimaryActionInsideTheWindow`：以弹层窗口语义根节点的最大 `boundsInRoot.bottom` 为基线（弹层在独立窗口，不能用 activity 可用高度），断言「读取链接」底边不超出窗口且下方留 ≥8px 安全间距；实测 `windowBottom=2772`、`action.bottom=2712`（60px ≈ 20dp）。
- `everyClickableNodeOnHomeHasASpokenLabel`：打印每个可点击节点的朗读文本与像素尺寸，并打印应用侧 `displayMetrics`，断言首页不存在无可朗读文本的可点击节点；实测 `density=3.0`（据此修正旧文档按 3.5x 推算的 dp 标注）。
- `recentProjectRowSpeaksItsNameAndEditMetaAsOneItem`：断言最近项目行合并为单一可点击项，朗读内容含项目名、比例与编辑时间。

未覆盖 / 已知限制：

- 全量 `connectedDebugAndroidTest` 本轮未重跑（前次全量结果见上表，29 个既有失败均与 UX-01 无关），仅定向复跑上述两个类。
- 整类连跑时若设备残留同名「直播回放」记录，`recentProjectMenuRenamesAndDeletesTheSelectedRow` 会因 `「直播回放」的项目操作` 匹配到多行而失败。本次曾因被中止的全量运行留下数据复现一次，卸载重装（或 `pm clear`）后 3/3 通过；标准 Gradle 流程测试结束自动卸载，不受影响。
- 设备无 TalkBack，未验证真实语音播报与焦点遍历顺序，详见 `07-visual-review.md`。

### UX-02 前置：视频区域越界策略与手势几何单测（2026-12-13）

| 命令 | 结果 | 说明 |
|---|---|---|
| `./gradlew :app:testDebugUnitTest` | ✅ BUILD SUCCESSFUL | **195** 个 JVM 测试全部通过，其中 `NormalizedRectTest` 由 4 例增至 **10 例** |
| `./gradlew :app:assembleDebug` | ✅ BUILD SUCCESSFUL | debug APK 构建通过 |
| `./gradlew :app:lintDebug` | ✅ BUILD SUCCESSFUL | 0 error / 108 warning / 2 hint，与上一轮一致，改动文件未引入新告警 |
| `./gradlew :app:connectedDebugAndroidTest -P…class=…VideoRegionScreenTest` | ✅ BUILD SUCCESSFUL | 真机 1 / 1 |
| `./gradlew :app:connectedDebugAndroidTest -P…class=…ProjectDraftStoreTest` | ✅ BUILD SUCCESSFUL | 真机 1 / 1，草稿以越界 `videoRegion` 写入并原样恢复 |
| `./gradlew :app:connectedDebugAndroidTest -P…class=…CustomTemplateStoreTest` | ✅ BUILD SUCCESSFUL | 真机 1 / 1，模板以越界 `videoRegion` 保存并原样加载 |

新增 JVM 用例（`NormalizedRectTest`）：

- `videoRegionPanAllowsOverflowButKeepsAReachableEdge`：越界平移时尺寸不变，画布内每轴恰好保留 `MIN_VISIBLE = 8%`。
- `resizingAnOverflowedVideoRegionKeepsTheReachableEdge`：已越界的区域继续拖动手柄不会脱离画布，缩到边缘时整体回移到 8% 可触达位置。
- `videoRegionPanKeepsRegionsSmallerThanTheReachableEdgeFullyVisible`：小于可触达比例的区域不得越界，行为与严格 `move` 一致。
- `videoRegionPanStepsAccumulateLikeOneLargeDrag`：80 次小位移与一次大位移结果一致（手势增量与累计一致）。
- `onlyVideoRegionRestoreAcceptsOverflowAndStillRejectsLossOfTheReachableEdge`：严格 `fromEdges` 拒绝越界值，`allowOverflow = true` 接受；完全移出画布仍拒绝。
- `resettingFromAFullCanvasRegionKeepsAnEdgeToGrab`：全画布区域拖动后仍保留可抓取的 8% 边缘，`pan(0,0)` 幂等。

未覆盖：`RegionCanvas` 手势仍走严格 `move`，越界手势的 UI 接入、越界后预览裁剪与导出锚点（`anchorX/Y` 可能超出 ±1）留待 UX-02 验证。

### UX-01 收尾：入口收口 + 最近项目真实元信息（2026-12-13）

| 命令 | 结果 | 说明 |
|---|---|---|
| `./gradlew :app:testDebugUnitTest :app:assembleDebug` | ✅ BUILD SUCCESSFUL | **196** 个 JVM 测试全部通过（新增 `EditorViewModelTest.rawLrcAddressIsRejectedAtTheImportEntry`） |
| `./gradlew :app:lintDebug` | ✅ BUILD SUCCESSFUL | 0 error / 108 warning / 2 hint，与上一轮一致，改动文件未引入新告警 |
| `./gradlew :app:connectedDebugAndroidTest -P…class=…ImportScreenTest` | ✅ BUILD SUCCESSFUL | 真机 3 / 3（入口只接受直播分享链接、非法链接提示、稳定标识重命名/删除） |
| `./gradlew :app:connectedDebugAndroidTest -P…class=…ImportScreenAccessibilityTest` | ✅ BUILD SUCCESSFUL | 真机 3 / 3 |

新增/变更 JVM 用例：

- `EditorViewModelTest.rawLrcAddressIsRejectedAtTheImportEntry`：正式入口对非直播分享链接（原始 LRC 地址）置 `linkError` 并提示，不产生草稿与最近记录。
- `EditorViewModelTest.importedLinkSharesOneNameBetweenTheProjectAndItsRecentRow`：改用合法直播分享链接 + `FakeReplayDownloads`，仍验证项目行与最近行命名/比例一致。

变更的仪器化断言：

- `ImportScreenTest`：⋯ 按钮定位由 `onNodeWithContentDescription("「名称」的项目操作")` 改为 `onNodeWithTag("project-menu-<source.stableKey()>")`，不再依赖显示名称唯一；弹窗主按钮与标题文案同步改为「开始创作」「导入直播链接」，用 `hasClickAction()` 区分同名 Hero 按钮/标题。

未覆盖：真实项目缩略图（需把视频缩略图引用持久化到最近记录，记为后续项）；40dp 图标按钮的 48dp 有效命中范围仍未在真机以坐标点击复核（仅以 Material `IconButton` 语义尺寸判定）。

### UX-02：视频直接编辑（2026-12-13）

| 命令 | 结果 | 说明 |
|---|---|---|
| `./gradlew :app:testDebugUnitTest :app:assembleDebug` | ✅ BUILD SUCCESSFUL | **202** 个 JVM 测试全部通过（新增 `NormalizedRect` 缩放/吸附 4 例 + `CompositionPlan` 越界裁剪 2 例，后者替换原越界 anchor 用例） |
| `./gradlew :app:connectedDebugAndroidTest -P…class=…VideoRegionEditorOverlayTest` | ✅ 真机 2 / 2 | 点击选中、点空白取消选中 |
| `./gradlew :app:connectedDebugAndroidTest -P…class=…VideoSelectionBarTest` | ✅ 真机 1 / 1 | 适配切换 / 恢复全画面 / 取消选中 |
| `./gradlew :app:connectedDebugAndroidTest -P…class=…VideoAssetPanelTest` | ✅ 真机 9 / 9 | `displayControlsChangeFitModeAndAudio` 由「打开区域页」迁移 |
| `./gradlew :app:connectedDebugAndroidTest -P…class=…EditorWorkspaceScreenTest` | ✅ 真机 1 / 1 | 监视器可见 + 工具切换保留播放 |

新增 JVM 用例：

- `NormalizedRectTest`：`uniformScaleKeepsTheFocalPointAndPreservesAspectRatio`（焦点不动、等比、往返）、`uniformScaleClampsToTheMinimumSideAndKeepsAReachableEdge`（最小边长 + 可触达边缘）、`cornerScaleKeepsTheOppositeCornerFixedAndPreservesAspectRatio`、`snapperAlignsCenterAndEdgesAndReturnsGuides`（中心/边缘吸附 + 辅助线）。
- `CompositionPlanTest`：`overflowRegionIsClippedToTheCanvasSoTheAnchorStaysInRange`（越界区域裁到画布内，锚点恒在 `[-1,1]`，非对称 crop 与 `scale` 覆盖可见条带）、`rejectsRegionsThatFallCompletelyOutsideTheCanvas`（区域完全出画布抛 `IllegalArgumentException`）。

未覆盖 / 已知限制：

- ~~双指缩放、边角拖动、单指↔双指切换、手势取消~~：已由真机 `VideoRegionGestureTest` 8 / 8 覆盖（见下节）。
- ~~越界 `videoRegion` 的真实导出、预览与导出抽帧位置一致~~：已实测，见下节；越界导出原会失败，现已在 `CompositionPlan` 修复并 7 / 7 通过。
- ~~真机截图证据~~：已采集 8 张，见 07。

### UX-02 真机验证补全（2026-12-13）

设备：`HUAWEI NOH-AN00` / Android 12；本轮 `wm size` 实测 1344×2772、`wm density` 560（约 384dp 宽，截图为 1248×702 的画布区域）。

| 命令 | 结果 | 说明 |
|---|---|---|
| `adb shell am instrument -w -e class …VideoRegionGestureTest` | ✅ OK (8 tests) | 单指拖动、双指外扩/内收、边角等比、单指→双指切换、`cancel()`、边界吸附、越界保留 8% 可触达边缘 |
| `adb shell am instrument -w -e class …Ux02EvidenceTest` | ✅ OK (6 tests) | 未选中 / 选中 / 拖动 / 缩放 / 越界 / Fit-Crop 六张画布截图 |
| `adb shell am instrument -w -e class …VideoRegionExportTest` | ✅ OK (7 tests) | 全画幅 Fit/Crop、左半 Crop、下中 Fit、轻微越界导出、严重越界只输出可见条带、旋转源按显示方向构图 |
| `adb shell am instrument -w -e class …EditorVideoRegionWalkthroughTest` | ✅ OK (4 tests) | 切换工具页后仍可编辑、拖动暂停/松手恢复、全屏调整后回工作台保留区域与播放进度、草稿恢复区域作为编辑基准 |
| `adb shell am instrument -w -e class …ExoVideoPlayerTest` | ✅ OK (8 tests) | 播放器基线，含 `reattachingTheSurfaceRendersTheFrameAtTheNewPosition` |
| `adb shell am instrument -w -e class …ProjectDraftStoreTest` | ✅ OK (1 test) | 越界 `videoRegion` + `VideoFitMode.Crop` 由新建 store 实例从磁盘重读后原样恢复 |
| `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` | ✅ BUILD SUCCESSFUL | 202 JVM 用例；Lint 0 error / 108 warning / 1 hint（改动文件无新增告警） |
| `./gradlew :app:connectedDebugAndroidTest`（全量） | ⏸ 未执行 | 既有 29 个环境失败（媒体/导出夹具、通知权限）与本轮无关，仍按定向类执行 |

真机走查发现并修复的缺陷：

- 工作台与全屏预览调用 `VideoRegionEditorOverlay` 时未传 `modifier`，浮层 `Box` 尺寸为 0：选中框画不出、手势也收不到，UX-02 在真实入口不可用。已在 `EditorWorkspaceScreen.kt`、`FullscreenEditorPreview.kt` 补 `Modifier.fillMaxSize()`；修复后 `EditorVideoRegionWalkthroughTest` 4 / 4、`VideoRegionGestureTest` 8 / 8、`Ux02EvidenceTest` 6 / 6 通过。

越界导出实测与修复（替代原「未验证」）：

- 问题：`StaticOverlaySettings.Builder.setBackgroundFrameAnchor(x, y)` 只接受 `[-1,1]`；`NormalizedRect(-0.5f, 0.2f, 0.08f, 0.8f)` 在 `Media3ExportEngine.kt:350` 抛 `IllegalArgumentException` → `VideoFrameProcessingException` → `ExportException: Video frame processing error`，导出整次失败。
- 修复：`CompositionPlan.of` 先把显示矩形与画布求交得到可见矩形 V，再用非对称 `Crop` 边界 + V 中心锚点 + `scale = V尺寸/裁剪像素` 构图，锚点恒在 `[-1,1]`；`Media3ExportEngine` 与导出时间语义未改动，无越界时公式退化为原实现。区域完全落在画布外时抛明确 `IllegalArgumentException`。
- 复测：`VideoRegionExportTest` **7 / 7** 通过；`crop-overflow-strip` 抽帧为 `(0,144)-(103,432)` 左侧窄条带（区域 `(-640,144,103,576)`，只剩右端 8% 在画布内），矩形内背景色 0/9、矩形外 7/7。
- 轻微越界（`left = -0.05`）anchor 仍在范围内，可正常导出且抽帧几何正确。
- 旋转源：`fit-rotated-source`（夹具编码 540×960 + `rotation=90`，显示 960×540）通过，区域 `(320,72,960,648)`、内容 `(320,180,640,360)`，矩形内 0/9、矩形外 8/8 —— 说明几何按显示尺寸计算、Media3 正确应用旋转。
- 预览与导出几何一致性对照（画布 1280×720、背景蓝）：`crop-left-half` 区域 (0,90,640,630)、可见 (0,90,640,540)，矩形内背景色 0/9、矩形外 7/7；`fit-lower-center` 区域 (320,360,960,720)、内容 (538.75,360,202.5,360)，矩形内 0/9、矩形外 7/7。

剩余未验证 / 不可自动化：吸附手感的真机主观评价；「真机 `am kill` 后手动冷启动」的完整链路（`ProjectDraftStoreTest` 已用新实例重读磁盘作为等价验证）。

### UX-02 Final Gate 补充验收（2026-12-13）

见 `UX-02-final-gate.md`。要点：

- `CompositionPlanTest` 新增 5 例（Fit 内容整体出画布拒绝、Fit 内容部分出画布裁剪、Crop 纵向越界、极端宽高比、最小区域），JVM 合计 **207 / 207**。
- `VideoRegionExportTest` 新增 2 例（Fit 内容部分越界只输出可见条带、原生横屏源），真机 **9 / 9**；新增夹具 `region_marks_landscape.mp4`。
- 新增 `CompositionMediaRegressionTest` **2 / 2**：非零起点 5s→8s 成片 3s（视频轨 3.0s / 音频轨 2.995s，含音轨）+ 30s 全范围长合成（视频 30.0s / 音频 30.0s）。分钟级 B 样本 `b.mp4` 缺失，**未验证**。
- 设备级截图 `Ux02FinalGateScreenshotTest` **1 / 1**（`adb screencap` 采集 9 张含真实 `SurfaceView` 的全屏截图）。
- 草稿/手势补充：`EditorVideoRegionWalkthroughTest` 5/5（新增快速拖动 + Fit/Crop 快照）、`ProjectDraftStoreTest` 1/1、`VideoRegionGestureTest` 8/8、`VideoSelectionBarTest` 1/1、`VideoAssetPanelTest` 9/9。
- UX-01 收尾回归：`ImportScreenTest` 3/3、`ImportScreenAccessibilityTest` 3/3。
- 全量 `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug`：BUILD SUCCESSFUL，207 JVM / Lint 0 error / 108 warning / 1 hint。


## 回归验收矩阵（T01~T15，源自设计 04，映射到本工程）

| 测试 | 验收条件 | 状态 |
|---|---|---|
| T01 新建 | 仅直播链接；成功/失败/取消/重复解析；黑底 16:9；无假弹幕 | JVM 单测通过（默认黑底 16:9、分享文案提取、打开/编辑时间戳、失败文案映射）；仪器化 `ImportScreenTest` 3/3 通过（单入口、非法链接提示）；真机手动验证成功/失败/取消与默认黑底 16:9，失败提示为中文（截图见 07） |
| T02 最近项目 | 最后编辑倒序、名称保留、打开旧 LRC 项目、重命名/删除不改变已导出文件语义 | JVM 单测通过（排序、打开不改序、旧记录兼容、仅比例变化不推进编辑时间、重命名/删除）；仪器化 `ImportScreenTest.recentProjectMenuRenamesAndDeletesTheSelectedRow` 通过；真机验证「打开后返回顺序不变」、行内副标题「今天 HH:mm · 比例」、当前项目与最近行同名 |
| T03 手势 | 单指/双指/边角/Fit/Crop/重置/空白取消；横竖源视频/旋转/边界/全屏/工具切换/进程恢复；预览导出位置一致 | 未执行 |
| T04 工作台 | 四工具 + 二级 Tab；上次 Tab、播放头、样式、配置保留；360/390dp 常用项少滚动、大字局部滚动、触控 48dp | 未执行 |
| T05 浮层 | 无标题/完成/绿色右值；3+5 等距档位、拖动/点按、关闭不回滚；前后 canvas bounds 一致；外部点击不穿透；返回/导出最新快照；TalkBack 读值 | 未执行 |
| T06 输出 | 已支持 15 组尺寸×fps 两模式；不支持明确；历史自定义比例/尺寸不丢；音轨/区间/AV/GL 回归 | 未执行 |
| T07 样式 | 六预设及全部实际预设；独立昵称/正文色、B/I/U、字体、精确字号；HEX/RGB 输入键盘无遮挡、校验 | 未执行 |
| T08 画面 | 背景色/图片/自定义/所有旧比例/模板；弹幕区域/精确布局/最小行高/速度；占位符无原样输出 | 未执行 |
| T09 时间 | 选择全部/精确输入/密度图/当前点设起止/片段预览/起点前留言；`[startUs,endUs)` 语义；偏移只应用一次 | 未执行 |
| T10 下载 | 下载/封装、网络失败、用户取消、重试、相册导入、素材失效不破坏现有视频 | 未执行 |
| T11 导出任务 | 正常直接导出、异常提示；取消/失败/重试/成功；真实进度/分享/结果；无 fake ETA；不承诺后台续传 | 未执行 |
| T12 作品 | 搜索/筛选/无结果/生成中/完成/失效/取消/重命名/删除确认；不自动删除记录 | 未执行 |
| T13 模板 | 空库/创建/图片权限/区域精确/规格/预览/保存/应用/另存/复制/重命名/删除/放弃；覆盖清单/旧模板兼容 | 未执行 |
| T14 设置 | 主题/默认样式·画面·导出/保存/恢复默认/存储/清封面/教程/关于；默认不污染当前项目 | 未执行 |
| T15 全局 | 360×800/390×844/短屏/字体 1.3/1.5/2.0/深浅色/横屏/键盘/返回/无障碍；无控件被 CTA 遮挡 | 部分执行：首页在 360dp / 420dp / 浅色主题无重叠与截断；字体 1.3 / 1.5 下首页与导入弹层完整（2.0 被 ROM 封顶，与 1.5 一致）；TalkBack 以合并语义树验证（`ImportScreenAccessibilityTest` 3/3，所有可点击节点均有朗读文本）；发现并修复 D4「弹层主按钮无底部安全间距」。未执行：横屏/宽屏、短屏（<700dp 高）、真实读屏语音 |

## 输出验证（涉及真实视频）

- `ffprobe` 核验：宽高、`avg_frame_rate/r_frame_rate`、帧数、PTS/DTS、音轨、时长，完整解码抽测对齐画布。
- 不以 UI 选中态代替实际文件验证。

## UX-02-Patch-3：Matrix 坐标系最终核查（2026-12-14）

| 命令 | 结果 | 说明 |
|---|---|---|
| `./gradlew :app:testDebugUnitTest --tests "...VideoPreviewMatrixTest"` | ✅ BUILD SUCCESSFUL | **4 / 4**（A/B/C/D 四组坐标断言） |
| `./gradlew :app:testDebugUnitTest :app:assembleDebug` | ✅ BUILD SUCCESSFUL | 全量 JVM + debug 打包通过 |
| `./gradlew :app:compileDebugAndroidTestKotlin` | ✅ BUILD SUCCESSFUL | 仪器化用例编译通过 |
| `Ux02IdentityBaselineTest`（OPPO PGFM10 / Android 16） | ✅ OK (1 test) | identity 下视频**拉伸铺满** TextureView，无留边 |
| `Ux02MatrixPixelTest`（HUAWEI NOH-AN00 / Android 12） | ✅ OK (1 test) | A/B/C/D 四组真实像素断言全部通过 |
| `Ux02RotatedPreviewTest`（HUAWEI NOH-AN00 / Android 12） | ✅ OK (9 tests) | 旋转源预览：Media3 自动应用旋转；90°/180°/270° 三组 Fit 几何与导出一致；90° Crop 视口裁剪 + 视口外零溢出；Crop 且区域向左/右/上/下四个方向越出画布（视口贴住对应画布边、越出部分裁掉，逐标记核对四条色带的期望矩形） |
| `Ux02EvidenceTest` / `EditorVideoRegionWalkthroughTest` / `ExoVideoPlayerTest`（修复后重跑） | ✅ OK (6 / 6 / 8) | 轮廓裁剪修复未影响选中浮层、走查与播放器行为 |
| `VideoRegionExportTest` + `ExoVideoPlayerTest` + `EditorVideoRegionWalkthroughTest` + `VideoRegionGestureTest` | ✅ OK (31 tests) | 定向回归全绿，导出抽帧基线未受影响 |

变更：

- 修正 Matrix 基础坐标系：源矩形由「视频原始像素 540×960」改为「视图物理尺寸」，等价 `Matrix.setRectToRect(source=视图, target=内容矩形 D, FILL)`。
- 抽出纯函数 `videoPreviewMatrix`（`ui/editor/VideoPreviewMatrix.kt`），A/B/C/D 计算与审核候选 scale 值一致（B `1.0/2.107`、C `7.214/3.058`）。
- 新增带旋转元数据的预览夹具用例 `Ux02RotatedPreviewTest`：确认 Media3 在 TextureView 上自动应用旋转（Media3 读为 `rotationDegrees=270`），预览 Matrix 无需叠加基础旋转矩阵，`displayWidth/displayHeight`（960×540）语义正确；并补齐 90°/180°/270° 三组（新增夹具 `region_marks_rotated_180.mp4`、`region_marks_rotated_270.mp4`，由 `ffmpeg -display_rotation -c copy` 生成），180° 组验证不交换宽高的分支、270° 组验证方向不镜像，最大偏差 0.44 输出像素。
- 新增 90° 源的 `Crop` 组（`rotatedSourceCropPreviewClipsToRegion`）：内容矩形放大到 1024×576，视口内只显示窗口中心、黄/青色带落在视口外；同时用整块画布采样 `markerPixelsOutside` 断言视口外零视频像素。
- 新增 `Crop` + 区域越出画布的四个方向用例（`rotatedSourceCropClipsRegionOverflowingTheLeft` / `...TheRight` / `...TheTop` / `...TheBottom`）：四组区域都是 `960×540`（与视频同尺寸，`Crop` 缩放恰为 1:1）、只平移不改尺寸，视口收窄为「区域 ∩ 画布」并贴住对应画布边。左越界 `NormalizedRect(-0.125,0.125,0.625,0.875)` → 视口 (0,90,800,540)，黄带被裁掉、右端青带 760..800 可见；右越界 `(0.375,0.125,1.125,0.875)` → 视口 (480,90,1280,540)，黄带从视口左端出现、青带落在画布外；上越界 `(0.125,-0.125,0.875,0.625)` → 视口 (160,0,1120,450)，绿带只剩 0..180；下越界 `(0.125,0.375,0.875,1.125)` → 视口 (160,270,1120,720)，红带只剩 540..720。四组均逐标记核对（`cropMarkerBounds` 把夹具色带按内容矩形的缩放/原点搬到输出坐标再与视口求交），因为「越界内容被裁掉」与「内容整体错位」在并集边界上没有区别。
- **修复 Crop 预告溢出缺陷**：补该组时发现 55,616 个视口外采样点仍是视频像素（纹理被画到 `TextureView` 边界之外，旧的四组断言只扫视图矩形故未发现）。修复：`VideoSurfaceLayer` 给 `TextureView` 加「轮廓 = 视图矩形」的 `ViewOutlineProvider` + `clipToOutline`，并在 `update` 调 `invalidateOutline()`。修复后 `overflowOutsideWindow=0`。详见 `UX-02-matrix-coordinate-report.md` §7.4。
- 未修改 `CompositionPlan`、导出链路、`SurfaceTexture` buffer 逻辑。

真机四组实测（1280×720 输出坐标，阈值 ±3）：

| 组 | 期望边界 | 实测边界 | 关键指标 |
|---|---|---|---|
| A Full/Fit | (437.5,0,842.5,720) | (437.33,0,842.67,720.59) | 黄带底边 90.07、红绿分界 640 |
| B Crop | (0,90,640,630) | (0,90.07,640,630.52) | 高度 540.4（旧 241）、红绿分界 320 |
| C Crop | (0,144,103,576) | (0,144.59,103.11,577.19) | 旧实现无画面，现为纯绿条带 |
| D Fit | (0,0,74.5,720) | (0,0,74.67,720.59) | 宽度 74.67（旧 79） |

结论：**四组通过，正式接入最小修复、定向回归完成，UX-02 冻结**；不引入独立 GL 预览渲染方案。详见 `UX-02-matrix-coordinate-report.md` §7。

### 仪器化测试全绿收口（2026-12-14）

目标：让 `app/src/androidTest` 下全部用例在标准设备上通过，不删除测试、不弱化断言、不放宽阈值。

| 命令 | 结果 | 说明 |
|---|---|---|
| `./gradlew :app:testDebugUnitTest :app:assembleDebug` | ✅ BUILD SUCCESSFUL | **213** 个 JVM 测试全部通过 |
| `./gradlew :app:lintDebug` | ✅ BUILD SUCCESSFUL | 0 error / 108 warning / 1 hint（基线 108 warning / 2 hint，未新增告警） |
| `am instrument`（全量，HUAWEI NOH-AN00 / Android 12） | ✅ **0 失败** | 167 例：**通过 143 / 跳过 23 / ignored 1** |

跳过 23 例全部是 `assumeTrue` / 参数门控的实验与基准用例，原因是缺少 150MB 级真实回放夹具（`long_30m.mp4` 的 30 分钟真机回放、`joined.ts` 等），属设计内跳过，非失败：`FfmpegRemuxerProductionTest`(7)、`CompositionGateTest`(3)、`CompositionEngineTest`(2)、`CompositionPlaybackTest`(2)、`TransformerReplaySmokeTest`(2)、`ExportClipBenchmarkTest`、`AacPacketTest`、`CompositionFixtureTest`、`CompositionOverlayTest`、`Gate104ReliabilityTest`、`Media3DanmuBenchmarkTest`、`NativeMp4RemuxerTest`。

#### 本轮修复的失败（此前记录在「失败用例分类」表中的 29 项）

| 用例 | 根因 | 修复 |
|---|---|---|
| `ExampleInstrumentedTest.useAppContext` | 断言写死 `applicationId`，debug 构建带 `.debug` 后缀 | 改为断言 `BuildConfig.APPLICATION_ID` |
| `VideoFormatCompatibilityTest`(2) | 依赖手动 `adb push files/g104/*.mp4` | `build.gradle.kts` 把仓库内 `docs/optimization/phase-10.5/fixtures` 挂进 androidTest assets，夹具缺失时自动解压 |
| `ExportCoordinatorEngineTest.notificationReportsRealProgressDuringExport` | 全新安装未授予 `POST_NOTIFICATIONS`，系统丢弃前台服务通知（logcat：`blockNotificationByPermission`） | `@Before` 内用 `UiAutomation.grantRuntimePermission` 自备前置条件，不依赖手动授权；已用 `pm revoke` 反证 |
| `ExoVideoPlayerTest.reattachingTheSurfaceRendersTheFrameAtTheNewPosition` | 前置断言依赖「播放中抓取前 1s 红色帧」，全量高负载下该 1s 窗口被错过 | 改为 `seekTo(500ms)` + `pause()` 把红色帧冻结在输出面上，断言强度不变（仍要求重绑定后看到蓝色） |
| 其余 60 例 Compose UI / 输出面用例 | 设备锁屏：`isKeyguardShowing=true` 时 Activity 无法显示，Compose 语义树为空（`No compose hierarchies found in the app`）、TextureView 不完成布局 | 非代码缺陷；保持亮屏解锁后全绿。华为 `locksettings set-disabled` 需校验密码不可用，改用 12s 键事件保活 |

#### 复现注意事项（环境前置条件）

- **必须保持设备解锁亮屏**。华为 `HwPowerManagerService` 会在屏幕超时后熄屏（`UL_Power Screen timeout occured. mStayOn = true`，即使 `svc power stayon true`），熄屏即触发锁屏，60 个 UI 用例与 3 个输出面用例会连锁失败。
- `ImportScreenTest.recentProjectMenuRenamesAndDeletesTheSelectedRow` 与 `ImportScreenAccessibilityTest.recentProjectRowSpeaksItsNameAndEditMetaAsOneItem` 要求「最近项目」里没有同名历史记录：连续用 `am instrument` 复跑需先 `adb shell pm clear com.pockt48.lrc_to_cc_video.debug`。标准 `connectedDebugAndroidTest` 结束自动卸载，不受影响。本轮曾因未清理残留「8:3」样式的直播回放记录导致一次误报。

### UX-02 证据包复跑与真机冒烟（2026-12-14 15:00–15:30）

#### 一、A/B/C/D 证据包重建

`Ux02MatrixPixelTest` 复跑（HUAWEI NOH-AN00 / Android 12，OK 1 test / 6.3s），用本次运行结果覆盖 `after/parity/` 的 4 张预览、4 份明细与 `pixel-bounds.json`：

| 组 | 标记边界 | 色带 | 结论 |
|---|---|---|---|
| A Fit | (437.33, 0, 842.67, 720.59) | 黄 25992 / 红 86526 / 绿 86697 / 青 8550 | ✅ |
| B Crop | (0, 90.07, 640, 630.52) | 红 123120 / 绿 123120，分界 320 | ✅ |
| C 严重越界 | (0, 144.59, 103.11, 577.19) | **仅绿 31755**（红/黄/青 0） | ✅ 103.11×432.6 绿色条带 |
| D 窄条带 | (0, 0, 74.67, 720.59) | 黄 4788 / 绿 31941 / 青 1575 | ✅ |

Patch-1（`UX-02-preview-parity-patch.md`）与 Patch-2（`UX-02-texture-transform-report.md`）已在文首标注为历史记录，并指出 Patch-2 §2 的 buffer 尺寸推断已被 Patch-3 纠正、§7 的独立 GL 渲染器建议作废。

#### 二、真机冒烟（真实直播回放 `Gate1041-B720.mp4` 1280×720 · 07:03 · AAC）

| 步骤 | 结果 | 证据 |
|---|---|---|
| 导入真实回放 | ✅ 元信息读出 `1280×720 · 07:03 · 196 MB`、音轨 AAC、SDR、30fps | `after/smoke-device/01` |
| 选中视频 | ✅ 出现 8 个控制点 + 画面适配上下文条 | `02` |
| 拖动 | ⚠️ 可移动，但位移被放大（见缺陷 1） | `03` |
| 双指缩放 | ✅ 经 UiAutomator2 注入真实双指事件，放大生效 | `04` |
| Fit / Crop 切换 | ✅ Fit 左右留黑边、Crop 铺满 | `01` / `05` |
| 四方向越界 | ✅ 左/右/上/下越界后均只保留 8% 可抓边缘，其余为背景 | `06`–`09` |
| 旋转源 | ❌ 预览与导出均渲染错误（见缺陷 2） | `10` / `12` |
| 导出并与预览比对 | ✅ 960×360 · 24fps · H.264+AAC；预览与导出首帧逐像素一致 | `11` |

导出校验：`ffprobe` 得 `h264 960x360 24/1 yuv420p` + `aac`，时长 18.54s，与确认弹窗「960×360 · 00:00:18.537 · H.264 MP4 · 24 FPS」一致；成片 1.41 MB。

#### 三、冒烟中发现的缺陷（本轮未修改代码）

**缺陷 1 · 单指拖动位移被累计放大（P1，已修复）**
真机 60px 手指位移使 `videoRegion` 左移约 52% 画布宽度（约 11 倍）。原因：`EditorWorkspaceScreen` 把 `effectiveRegion = gestureRegion ?: style.videoRegion` 传给 `VideoRegionEditorOverlay`，而 `currentRegion` 用 `rememberUpdatedState(region)`，每个 MOVE 事件都以「已经平移过」的区域为基准再叠加 `(position - start)`，形成逐事件累积。仪器化用例用 `performTouchInput` 一次派发全部 MOVE，期间不重组，故测不出。

修复（`VideoRegionEditor.kt`）：按下时快照一次 `baseRegion`，单指平移、手柄缩放与 `inside`/`closestHandle` 判定都改用该快照；双指缩放仍以「上一次预览」为增量基准。

验证：

| 项 | 结果 |
|---|---|
| 新增回归用例 `VideoRegionGestureTest.panIsNotAmplifiedByTheNumberOfMoveEvents` | 逐帧派发 MOVE（帧间 `waitForIdle` 强制重组），断言 10% 位移只产生 10% 平移 |
| 该用例在旧实现下 | ❌ 失败（证明能捕获缺陷） |
| 该用例在修复后 | ✅ 通过，`VideoRegionGestureTest` 9/9、`VideoRegionEditorOverlayTest` 2/2 |
| 真机复测 | 60px 手指位移 → 区域左边界 24+57=81px、内容右边界 1103+60=1163px（修复前同样手势直接飞到 8% 吸附边界） |
| `testDebugUnitTest` / `lintDebug` | ✅ 0 error / 108 warning（与基线一致） |

**缺陷 2 · rotation=90 真实源在预览与导出中渲染错误（P0）**
用 `ffmpeg -ss 120 -t 25 -display_rotation 90 -c copy` 从真实回放生成 1280×720 + rotation 90（显示 720×1280）的片段。应用正确读出 `720×1280`，预览与导出的 letterbox 宽度也等于竖屏比例（960×360 画布下 202px），但内容整体下移约 92% 高度，仅顶部约 30px 的蓝色区可见，人物区域完全不可见。ffmpeg autorotate 与未旋转解码均证明文件本身正常（蓝板在上、人物在下）。
导出对照：预览与导出一致（同样错误），说明问题位于解码/矩阵管线而非某一端。现有 `Ux02RotatedPreviewTest` 用 320×240 / 540×960 小尺寸夹具，未覆盖 720p 硬件解码路径，故未暴露。

完整分析、复现命令、诊断步骤与修复方案见 [UX-02-rotated-source-render-issue.md](UX-02-rotated-source-render-issue.md)。

#### 四、复现环境

- 本地 HTTP 服务提供 LRC（`adb reverse tcp:8234`），从「导入直播链接」建项目；最近项目会在打开时重新拉取链接，离线环境必须先起服务。
- 双指手势用 `io.appium.uiautomator2.server`（10.2.1）W3C actions 注入，`adb shell input` 只能单点。
- 旋转片段 `gate_rot90.mp4` 已推送至设备 `Movies/`（25s / 11.2MB），可复现缺陷 2。
