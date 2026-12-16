# UX-03-03-B-02-B 测试与验收报告

- 任务：B-02-B。
- 交付基线：`main @ 1ae504f94475e9c3354e38058925c3834df07d30`。
- 证据等级：EXECUTED（JVM/构建/Lint）；Android 运行时 **NOT TESTED**（无设备连接，见 §3）。

## 1. JVM 测试与构建命令结果（EXECUTED）

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | **BUILD SUCCESSFUL**；**426** 个测试，0 失败，0 错误，0 跳过（B-02-A 基线 404，本轮 +22） |
| `./gradlew :app:assembleDebug` | **BUILD SUCCESSFUL**（Hilt 编译期图校验通过） |
| `./gradlew :app:lintDebug` | **BUILD SUCCESSFUL**；111 条均为既有 warning/note（110 warning + 1 note），0 error；新增文件无 lint 命中 |
| `./gradlew :app:assembleDebugAndroidTest` | **BUILD SUCCESSFUL**（instrumentation 测试编译/打包通过） |

既有 404 项测试全部保留、未删除/跳过/弱化；仅 `EditorViewModelTest.exercise` 增加新依赖夹具并保留原断言。原始 JVM 结果：`app/build/test-results/testDebugUnitTest/`。

### 本轮新增 JVM 测试（22 项）

| 测试类 | 数量 | 覆盖 |
|---|---:|---|
| `ui/editor/EditorCapabilityViewModelTest` | 11 | ViewModel 初始状态与加载、Supported 但空 Registry 非 VERIFIED、输出规格切换、快速连续切换/乱序返回、协程取消与 lifecycle、非 Ready+Unsupported 前置、非 Ready+QueryFailed 不降级、Pending+QueryFailed、Ready QueryFailed 30fps 警告/24fps 门禁、环境变化缓存失效与同环境复用、请求期间环境变化、Registry 变化仅影响第二层并复用 L1 |
| `ui/editor/CapabilityPresentationTest` | 9 | Supported 不展示为 VERIFIED、仅 Available+Allow 展示已验证、QueryFailed 不展示为不支持、空 Registry 未验证不展示为不支持、Unsupported 文案、环境不完整/24-25 门禁区分、PendingDecision/ResolveThenDecide 不可执行、loading/error 禁用导出、AllowWithWarning 可用且默认状态不变 |
| `domain/policy/SpecCategoryClassifierTest` | 2 | 冻结分辨率×帧率→StandardPreset；其余→Custom |

## 2. 测试门禁对照

| 门禁项 | 状态 | 证据 |
|---|---|---|
| 1. ViewModel 初始状态及能力加载 | PASS（JVM） | `initialLoadingAndSupportedWithoutVerifiedRecordIsNotVerified`（loading→Ready 结果） |
| 2. 输出规格切换 | PASS（JVM） | `outputSpecSwitchUpdatesDeclarationAndPolicy`、`SpecCategoryClassifierTest` |
| 3. 快速连续切换及乱序返回 | PASS（JVM） | `rapidSpecSwitchKeepsOnlyLatestResult`、`environmentChangeDuringRequestDoesNotPublishOldResult` |
| 4. 协程取消和 ViewModel 生命周期 | PASS（JVM） | `cancelledRequestDoesNotPublishAfterViewModelCleared` |
| 5. Unsupported 前置硬禁止 | PASS（JVM） | `unsupportedPrecedesNonReadyEnvironment`、`CapabilityPresentationTest.unsupportedDeclarationShowsUnsupportedAndBlocks` |
| 6. QueryFailed 状态处理 | PASS（JVM） | `readyEnvironmentWithQueryFailedAllowsWithWarningAt30AndFpsGateAt24`、`incompleteEnvironmentWithQueryFailedIsNotPresentedAsUnsupported` |
| 7. 非 Ready 环境处理 | PASS（JVM） | `pendingEnvironmentWithQueryFailedResolvesThenDecide`、Incomplete → Block 用例 |
| 8. 环境变化与缓存失效 | PASS（JVM） | `environmentChangeInvalidatesOldCacheAndSameEnvironmentReusesCache` |
| 9. Registry 变化 | PASS（JVM） | `registryChangeOnlyInvalidatesVerificationAndReusesDeclarationCache`（L1 复用、L2 重新查找、策略 Allow→Block） |
| 10. Supported 与 VERIFIED 严格区分 | PASS（JVM） | `initialLoading...`、`CapabilityPresentationTest` |
| 11. 正式空 Registry 的策略状态 | PASS（JVM） | 空 Registry 黄金 hash 断言 + 标准规格 Unverified Block 用例 |
| 12. 已有编辑器行为回归 | PASS（JVM） | 原 404 项全部通过（合计 426） |
| Android Hilt 容器注入 Smoke | 已实现/编译，**NOT TESTED** | `CapabilityHiltInjectionTest`；`assembleDebugAndroidTest` 通过；无设备 |
| Android 正式环境采集 | 已实现（B-02-A），**NOT TESTED（本轮未重跑）** | `AndroidCapabilitySmokeTest` 已编译；无设备 |
| Android 输出规格切换与状态接线 | 已实现/编译，**NOT TESTED** | `EditorCapabilityUiTest`；无设备 |
| 编辑器相关 UI 回归 | **NOT TESTED** | `EditorWorkspaceScreenTest` 已编译；无设备 |

## 3. Android 运行时验证

- 验证时执行 `adb devices -l`：**无设备连接**（输出为空）。因此本轮定向 instrumentation 测试未执行，**不伪报真机通过**。
- 已完成的 Android 侧编译验证：`./gradlew :app:assembleDebugAndroidTest` → **BUILD SUCCESSFUL**，说明新增 Hilt 入口、Compose UI 测试与既有 UI 测试均可编译打包。
- 因未执行 instrumentation，**未生成定向测试 XML**（无运行产物可归档）。
- 待设备可用后需补跑的定向命令：
  - `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pockt48.lrc_to_cc_video.di.CapabilityHiltInjectionTest`
  - `...class=com.pockt48.lrc_to_cc_video.ui.editor.EditorCapabilityUiTest`
  - `...class=com.pockt48.lrc_to_cc_video.ui.editor.EditorWorkspaceScreenTest`
  - `...class=com.pockt48.lrc_to_cc_video.data.capability.AndroidCapabilitySmokeTest`
  - 每次运行后需将 `app/build/outputs/androidTest-results/connected/debug/*.xml` 单独归档，避免被后续运行覆盖。

## 4. N04 / N05 / N06 关闭情况

| 项 | 实现 | 验证 | 结论 |
|---|---|---|---|
| N04 非 Ready Unsupported 前置 | 协调器直接声明查询 + ViewModel 注入；UI 独立文案 | JVM 覆盖非 Ready+Unsupported、非 Ready+QueryFailed、Pending+QueryFailed | **PASS（JVM）** |
| N05 Hilt 容器验证 | `DebugCapabilityEntryPoint` + `CapabilityHiltInjectionTest`；Singleton/正式 Registry/共享缓存断言 | 仅编译打包通过；设备运行未执行 | **实施完成，运行时 NOT TESTED** |
| N06 环境/Registry 变化与失效 | `refreshCapabilityEnvironment()`（初始化 + ON_RESUME）、`invalidateEnvironment/RegistryVersion`、代际/令牌 | JVM 覆盖 A→B→A 失效、请求中途环境变化、Registry 变化、取消后不发布 | **PASS（JVM）** |

## 5. Git 审核证据

### 5.1 开工基线

```text
$ git branch --show-current
main
$ git rev-parse HEAD
1ae504f94475e9c3354e38058925c3834df07d30
$ git status --short
（空，工作区干净；B-02-A 已独立提交）
```

### 5.2 当前状态

```text
分支：main
HEAD：1ae504f94475e9c3354e38058925c3834df07d30
（本轮未 commit / push / merge）
```

`git status --short`：

```text
 M app/src/main/java/com/pockt48/lrc_to_cc_video/domain/cache/CapabilityQueryCoordinator.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/domain/cache/CapabilityResolution.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorScreen.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorUiState.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModel.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreen.kt
 M app/src/main/res/values/editor_workspace_strings.xml
 M app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModelTest.kt
?? app/src/androidTest/java/com/pockt48/lrc_to_cc_video/di/
?? app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorCapabilityUiTest.kt
?? app/src/debug/java/com/pockt48/lrc_to_cc_video/debug/DebugCapabilityEntryPoint.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/domain/policy/SpecCategoryClassifier.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/CapabilityPresentation.kt
?? app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorCapabilityState.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/domain/policy/SpecCategoryClassifierTest.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/CapabilityPresentationTest.kt
?? app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorCapabilityViewModelTest.kt
?? docs/optimization/ux-03-03-b-02-b/
```

`git diff --stat`：

```text
 .../domain/cache/CapabilityQueryCoordinator.kt     |  37 +++++--
 .../domain/cache/CapabilityResolution.kt           |  17 +++-
 .../lrc_to_cc_video/ui/editor/EditorScreen.kt      |   3 +
 .../lrc_to_cc_video/ui/editor/EditorUiState.kt     |   7 ++
 .../lrc_to_cc_video/ui/editor/EditorViewModel.kt   | 107 +++++++++++++++++++++
 .../ui/editor/EditorWorkspaceScreen.kt             |   9 +-
 .../main/res/values/editor_workspace_strings.xml   |  12 +++
 .../ui/editor/EditorViewModelTest.kt               |  73 ++++++++++++++
 8 files changed, 254 insertions(+), 11 deletions(-)
```

`git diff --check`：无输出（无空白/格式错误）。

未跟踪文件完整清单：

```text
app/src/androidTest/java/com/pockt48/lrc_to_cc_video/di/CapabilityHiltInjectionTest.kt
app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorCapabilityUiTest.kt
app/src/debug/java/com/pockt48/lrc_to_cc_video/debug/DebugCapabilityEntryPoint.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/domain/policy/SpecCategoryClassifier.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/CapabilityPresentation.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorCapabilityState.kt
app/src/test/java/com/pockt48/lrc_to_cc_video/domain/policy/SpecCategoryClassifierTest.kt
app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/CapabilityPresentationTest.kt
app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorCapabilityViewModelTest.kt
docs/optimization/ux-03-03-b-02-b/01-implementation-report.md
docs/optimization/ux-03-03-b-02-b/02-test-and-acceptance-report.md
```

源码 Diff 可通过工作区 `git diff`（已跟踪修改）与上述未跟踪文件内容核对；未自动提交。

## 6. 禁止范围确认

- 未修改 Registry 序列化规范/黄金向量、缓存 Key 语义、`ExportPolicyResolver` 规则、领域枚举。
- 未修改生产 Media3/FFmpeg/GL/CompositionPlan/ExportCoordinator/草稿持久化行为/音频视频同步。
- 未执行 Bootstrap 或写入 VERIFIED 记录；正式 Registry 仍为合法空快照。
- 未修改 minSdk、未新增 UI 交互入口或重做页面视觉设计。
- 未 commit / push / merge / release。

## 7. 未验证事项（NOT TESTED）

1. 真机/模拟器 instrumentation 测试（Hilt 容器注入、Android 实际环境采集重跑、输出规格状态 UI、既有编辑器 UI 回归）：无连接设备，NOT TESTED。
2. Android API 28 真机分支：无设备，延续 NOT TESTED。
3. 真实多线程并发形式化验证：仅 JVM 并发测试 + Mutex/令牌设计。
