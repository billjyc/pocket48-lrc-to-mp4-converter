# UX-03-03-B-02-B 测试与验收报告

- 任务：UX-03-03-B-02-B。
- 交付基线：开工 `main @ 7785793b495c2a6ff1a14743c2d903534b63c701`（工作区干净；本轮未 commit）。
- 证据等级：EXECUTED（JVM/构建/Lint）；DEVICE（HUAWEI NOH-AN00 / Android 12 / API 31 真机定向 instrumentation）。
- 结论：实施完成；JVM / assembleDebug / assembleDebugAndroidTest / lintDebug 通过；8 次定向真机运行共 29 项用例全部通过并逐轮归档。API 28 真机、真实编码认证（Bootstrap/B-02.5）、B-02-C 门禁与 B-03/B-04 不在本阶段范围。

## 1. JVM 单元测试（EXECUTED）

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | **BUILD SUCCESSFUL**；**446** 个测试，0 失败，0 错误，0 跳过 |
| `./gradlew :app:assembleDebug` | **BUILD SUCCESSFUL**（含 Hilt 编译期图校验） |
| `./gradlew :app:assembleDebugAndroidTest` | **BUILD SUCCESSFUL**（instrumentation 测试编译打包通过） |
| `./gradlew :app:lintDebug` | **BUILD SUCCESSFUL**；111 条 warning/note（SARIF 统计 111 warning，0 error），与 B-02-A 基线 111 条一致；未新增 error |

基线核对：

- 任务输入参考上一阶段报告 404 项 JVM 基线；实际开工时本地 `main @ 7785793` 已包含 B-02-A 提交 `1ae504f` 与既有 B-02-B 提交 `35c9993`（既有 `EditorCapabilityViewModelTest` 11 + `CapabilityPresentationTest` 9 + `SpecCategoryClassifierTest` 2 = 22 项），另含 B-01 既有 `FrameRateJsonTest`/`ProjectDraftFrameRateTest`/`ProjectDraftStoreCompatTest`。实测基线 **426**，本轮新增 **20**，合计 **446**。
- 既有 426 项未删除、未跳过、未弱化；仅按新接口给测试夹具补充 `updateFrameRate` 实现与可配置字段。

### 本轮新增 JVM 测试（20 项）

| 测试类 | 新增数 | 覆盖 |
|---|---:|---|
| `data/settings/FrameRateJsonTest` | 4 | 真实 JSON 文本整数严格解析；文本超 Int 范围（2147483648 / -2147483649 / 超 Long）；字符串/小数/指数文本拒绝+诊断；`storeFrameRateFps` 写入/null 移除往返 |
| `ui/editor/EditorCapabilityViewModelTest` | 11 | 恢复项目 FPS 驱动查询规格且不受全局偏好覆盖；历史草稿 null 不写默认并回落全局；FrameRateChanged 落盘/更新规格/不泄漏新项目；非法业务帧率 29 被业务层拒绝；非 FPS 编辑保留项目 FPS；Ready+Unsupported→Block；旧规格 Unsupported 不污染当前 Custom 规格；A→B→A 快速切换仅发布最新；项目切换不发布旧项目结果；QueryFailed+Matched→PendingDecision；环境变化不复用旧环境 VERIFIED |
| `ui/editor/EditorViewModelTest` | 4 | 恢复项目显式 60fps 覆盖全局 24fps 且导出计划为 60fps；历史草稿无 FPS 不写默认；修改项目 FPS 仅影响当前项目/新项目重置 null；非 FPS 字段编辑保留 60fps |
| `domain/cache/CapabilityQueryCoordinatorTest` | 1 | 一个消费者取消不取消/不影响另一消费者的有效查询 |

### 测试组 T01–T16 对照

| 组 | 覆盖与结果 | 证据 |
|---|---|---|
| T01 项目级 FPS 模型及独立性 | PASS | 既有 `ProjectDraftFrameRateTest`（3）+ 新增 ViewModel 恢复/隔离测试 |
| T02 草稿严格 JSON 类型解析 | PASS（JVM + Android 运行时） | `FrameRateJsonTest`（15）+ `FrameRateJsonAndroidTest`（7） |
| T03 FPS 业务合法性与数据解析分离 | PASS | `dataParsingAcceptsIntegerRejectedByBusinessRulesSeparately`（Android）；`FrameRateJsonTest.dataParsingAcceptsAnIntegerThatBusinessRulesMayReject`；`invalidProjectFrameRateIsRejectedAtBusinessLayer` |
| T04 草稿 FPS 保存、恢复及往返一致性 | PASS（Android 真机存储） | `storeFrameRateWritesValidValueAndRemovesOnNull`；`ProjectDraftStoreFrameRateTest.frameRateRoundTripsAndUpdatesIndependently` |
| T05 历史草稿兼容及非法字段容错 | PASS | `FrameRateJsonTest`；`FrameRateJsonAndroidTest`；`ProjectDraftStoreFrameRateTest.legacyDraftWithoutFrameRateRestoresNullWithoutWritingDefault` / `invalidFrameRateFieldDoesNotBreakOtherDraftFields` |
| T06 非 FPS 字段更新时保留 FPS | PASS | `nonFrameRateEditsPreserveProjectFrameRate`、`editingNonFrameRateFieldsKeepsSavedProjectFrameRate`、`ProjectDraftStoreFrameRateTest.nonFrameRateUpdatesPreserveSavedProjectFrameRate` |
| T07 不同项目 FPS 隔离 | PASS | `frameRateChangedPersistsUpdatesSpecAndDoesNotLeakToNewProject`、`changingProjectFrameRatePersistsOnlyForCurrentProject`、`ProjectDraftStoreFrameRateTest.differentProjectsKeepTheirOwnFrameRateWithoutLeakage` |
| T08 ViewModel 初始化与恢复 | PASS | 既有 `initialLoadingAndSupportedWithoutVerifiedRecordIsNotVerified` + `restoredProjectFrameRateDrivesSpecAndIgnoresGlobalPreference` + Android 真机 Hilt ViewModel 注入 |
| T09 输出规格查询上下文一致性 | PASS | `outputSpecSwitchUpdatesDeclarationAndPolicy`、`restoredProjectFrameRateDrivesSpecAndIgnoresGlobalPreference`、`nonFrameRateEditsPreserveProjectFrameRate`（projectId/spec/declaration 查询规格） |
| T10 快速切换及乱序返回 | PASS | `rapidSpecSwitchKeepsOnlyLatestResult`、`aToBToARapidSpecSwitchPublishesOnlyLatestRequest`；协调器乱序用例 |
| T11 请求取消及 ABA 竞态 | PASS | `cancelledRequestDoesNotPublishAfterViewModelCleared`、`projectSwitchDoesNotPublishOldProjectCapabilityResult`、`aToBToARapidSpecSwitchPublishesOnlyLatestRequest`、`cancellingOneConsumerDoesNotCancelAnotherConsumersValidQuery`、既有协调器 ABA/取消用例 |
| T12 Unsupported 前置硬禁止 | PASS | `unsupportedPrecedesNonReadyEnvironment`、`readyUnsupportedDeclarationBlocksRegardlessOfRegistry`、`staleUnsupportedFromPreviousSpecDoesNotPolluteCurrentCustomSpec`、协调器 `unsupportedPrecedesNonReadyEnvironmentWhenDirectQueryProvided` |
| T13 环境变化及缓存失效 | PASS | `environmentChangeInvalidatesOldCacheAndSameEnvironmentReusesCache`、`environmentChangeDuringRequestDoesNotPublishOldResult`、`environmentChangeDoesNotReuseVerifiedRecordFromOldEnvironment` |
| T14 RegistryVersion 变化及缓存隔离 | PASS | `registryChangeOnlyInvalidatesVerificationAndReusesDeclarationCache`；协调器 `registryVersionChangeInvalidatesOnlyVerificationCache` |
| T15 空 Registry / QueryFailed / PendingDecision 状态传递 | PASS | 空 Registry 用例（`initialLoading...`）、QueryFailed 用例、`verifiedMatchWithQueryFailedPropagatesPendingDecision`、`CapabilityPresentationTest` |
| T16 既有编辑器功能回归 | PASS | 既有 426 项 JVM 全部通过；Android 端 `EditorWorkspaceScreenTest` 6/6 通过 |

原始结果目录：`app/build/test-results/testDebugUnitTest/`（446 tests，0 failures，0 errors，0 skipped）。

## 2. Android 内置 org.json 运行时验证（DEVICE）

设备：`HUAWEI NOH-AN00`，Android 12 / API 31，序列号 `PQY5T20B19007228`；应用 debug 包 `applicationIdSuffix=.debug`。测试类：`data/settings/FrameRateJsonAndroidTest`，**7/7 PASS**。

实际运行时类型（写入 logcat tag `B02BFpsRuntime`，已归档）：

| 输入文本/构造 | Android 内置 org.json 运行时类型 | `parseFrameRateFps` 结果 |
|---|---|---|
| `{"frameRateFps":30}` / `60` / `24` | `java.lang.Integer` | 30 / 60 / 24 |
| 缺失字段 | 无 | null（无诊断） |
| `{"frameRateFps":null}` | `JSONObject.NULL` | null（无诊断） |
| `{"frameRateFps":2147483648}` | `java.lang.Long` | null + 诊断 |
| `{"frameRateFps":-2147483649}` | `java.lang.Long` | null + 诊断 |
| `{"frameRateFps":9223372036854775807}` | `java.lang.Long` | null + 诊断 |
| `{"frameRateFps":9223372036854775808}` | `java.lang.Double` | null + 诊断 |
| `{"frameRateFps":"30"}` | `java.lang.String` | null + 诊断 |
| `{"frameRateFps":30.0}` / `1e2` / `3.0E1` | `java.lang.Double` | null + 诊断 |
| `{"frameRateFps":true}` | `java.lang.Boolean` | null + 诊断 |
| `{"frameRateFps":{"fps":30}}` | `org.json.JSONObject` | null + 诊断 |
| `{"frameRateFps":[30]}` | `org.json.JSONArray` | null + 诊断 |
| `{"frameRateFps":29}` | `java.lang.Integer` | 29（无类型诊断）；业务层判定 29 ∉ `OutputPresets.FRAME_RATES` |
| `put("frameRateFps", fps).toString()` 再解析（24/25/30/50/60） | `java.lang.Integer` | 原值往返一致 |

结论：Android API 31 文本解析整数为 `Integer`（超 Int 为 `Long`，超 Long 为 `Double`），与 JVM 侧严格解析结果一致；未出现字符串转换、小数截断或默认值回填。

## 3. 草稿读写与恢复真机验证（DEVICE）

测试类：`data/settings/ProjectDraftStoreFrameRateTest`，**5/5 PASS**（Android 真机真实 `AtomicFile` 与文件目录）：

1. `frameRateRoundTripsAndUpdatesIndependently`：replace 60 → restore 60；`updateFrameRate(25)` → restore 25；`updateFrameRate(null)` → restore null 且 manifest 不含 `frameRateFps`。
2. `legacyDraftWithoutFrameRateRestoresNullWithoutWritingDefault`：新/历史草稿无字段 → restore null，manifest 仍无字段。
3. `nonFrameRateUpdatesPreserveSavedProjectFrameRate`：`updateStyle` / `updateVideo` / `updateExportMode` / `updatePosition` / `rename` 后 `frameRateFps` 仍为 60，其余字段均正确更新。
4. `invalidFrameRateFieldDoesNotBreakOtherDraftFields`：改写真实 manifest 的 `frameRateFps` 为字符串 `"30"` / 小数 `30.5` / 业务非法整数 `29` / 缺失，均能恢复其余字段（id、name、style、exportRange、exportMode、position）；字符串/小数降级 null，29 保留在数据层。
5. `differentProjectsKeepTheirOwnFrameRateWithoutLeakage`：项目 A 60 → 项目 B（null）不继承 → 更新 B 为 25 → 项目 C 50，均按项目隔离。

既有 `data/settings/ProjectDraftStoreTest` 1/1 回归通过。

## 4. 真实 Hilt 容器与 ViewModel 注入（DEVICE）

测试类：`di/CapabilityHiltInjectionTest`，**2/2 PASS**：

1. `containerProvidesSingletonCoordinatorFormalRegistryAndSharedCache`（既有）：两个入口获取的 `CapabilityQueryCoordinator` 与 `RegistryVersionSource` 为同一 Singleton；正式 Registry 为空快照且 `contentHash=dc57290c...62e8`；`currentRegistryVersion()` 与快照同源；两消费者共享同一协调器缓存（声明查询只发生一次）。
2. `editorViewModelUsesRealHiltContainerCapabilityDependencies`（新增）：通过 `MainActivity` 真实 Hilt `ViewModelProvider.Factory` 获取 `EditorViewModel`；等待真实设备环境采集与能力解析完成，断言 `state.outputSpec == capability.spec`、`state.projectId == capability.projectId`、`capability.environment != null`，且发布结果 `requestToken` 与容器单例协调器 `currentToken()` 相等（证明 ViewModel 使用正式能力依赖与同一共享缓存协调体系）。

真机 logcat 证据（tag `B02BHilt`）：

```text
editorViewModel capability ok spec=OutputSpec(width=1920, height=1080, fps=30) token=4
declaration=Supported(encoders=[OMX.google.h264.encoder(false), OMX.hisi.video.encoder.avc(true), c2.android.avc.encoder(false)])
policy=Resolved(policy=Block)
```

（真实 Registry 为空，Supported 未验证为标准预设 → Block，未伪造 Available/VERIFIED。）

## 5. 其他真机定向验证与既有回归（DEVICE）

| 轮次目录 | 测试类 | 用例数 | 结果 |
|---|---|---:|---|
| `evidence/01-frame-rate-json-android/` | `data.settings.FrameRateJsonAndroidTest` | 7 | PASS |
| `evidence/02-draft-store-frame-rate/` | `data.settings.ProjectDraftStoreFrameRateTest` | 5 | PASS |
| `evidence/03-draft-store-regression/` | `data.settings.ProjectDraftStoreTest` | 1 | PASS |
| `evidence/04-hilt-injection/` | `di.CapabilityHiltInjectionTest` | 2 | PASS |
| `evidence/05-android-capability-smoke/` | `data.capability.AndroidCapabilitySmokeTest` | 1 | PASS |
| `evidence/06-registry-cross-platform/` | `domain.registry.RegistrySerializationCrossPlatformTest` | 5 | PASS |
| `evidence/07-editor-capability-ui/` | `ui.editor.EditorCapabilityUiTest` | 2 | PASS |
| `evidence/08-editor-workspace-regression/` | `ui.editor.EditorWorkspaceScreenTest` | 6 | PASS |

合计 8 次定向运行、29 项用例，0 失败 0 跳过。每次运行后已单独归档 `TEST-NOH-AN00 - 12.xml` 与 `NOH-AN00 - 12/`（含每用例 `logcat-*.txt`），后一次运行未覆盖前一次证据（N08）。

`AndroidCapabilitySmokeTest` 本轮实测（NOH-AN00 / API 31）：

- 环境：`Ready`，`pipelineVersion=1`，`media3Version=1.11.1`，`buildFingerprint=HUAWEI/NOH-AN00/HWNOH:12/HUAWEINOH-AN00/104.2.0.196C00:user/release-keys`。
- AVC 编码器：`OMX.google.h264.encoder`(false)、`OMX.hisi.video.encoder.avc`(true)、`c2.android.avc.encoder`(false)。
- 声明查询：`720p@30`、`1080p@30` → `Supported`（上述 3 编码器）。
- 未执行编码、未写入 Registry、未认定为 Bootstrap/VERIFIED。

## 6. 并发与竞态测试（JVM）

- 项目切换/乱序/取消/ABA：ViewModel 代际 + 项目身份校验；协调器 `RequestGenerationTracker` 令牌 + 快照版本校验。
- 真实多线程：`CapabilityQueryCoordinatorTest.concurrentResolvesAndInvalidationsStayConsistent`（64 并发协程与失效）；`RequestGenerationTrackerTest` 8 线程令牌唯一单调（既有）。
- 新增 `cancellingOneConsumerDoesNotCancelAnotherConsumersValidQuery` 验证单消费者取消不影响另一消费者有效查询。
- 说明：并发验证基于 JVM 确定性测试与实际多线程测试 + Mutex/AtomicLong 设计，不声称形式化并发证明。

## 7. 设备与测试环境记录

| 项 | 值 |
|---|---|
| 设备型号 | HUAWEI NOH-AN00（序列号 PQY5T20B19007228） |
| Android / API | Android 12 / API 31 |
| Build fingerprint | `HUAWEI/NOH-AN00/HWNOH:12/HUAWEINOH-AN00/104.2.0.196C00:user/release-keys` |
| Media3 / pipelineVersion | 1.11.1 / 1 |
| 应用包 | debug（`com.pockt48.lrc_to_cc_video.debug`，测试包同 debug） |
| 测试命令 | 见各节 `./gradlew ...`；instrumentation 使用 `-Pandroid.testInstrumentationRunnerArguments.class=<类名>` 逐类执行 |

## 8. 阶段验收矩阵

| 验收项 | 结果 | 说明 |
|---|---|---|
| 项目级 FPS 数据流完整、与项目绑定、与分辨率独立 | PASS | JVM + Android 真机草稿存储 |
| 草稿 FPS 保存/恢复与往返一致、历史兼容、未执行未经批准迁移、不写默认值 | PASS | JVM + Android 真机 |
| 严格 JSON 解析具有 Android 内置 org.json 运行时证据 | PASS | `FrameRateJsonAndroidTest` 7/7 |
| FPS 类型解析与业务合法性分离 | PASS | 29 数据层保留、业务层拒绝；Android/JVM |
| 非 FPS 字段更新保留 FPS、不同项目隔离、全局设置不覆盖显式项目 FPS | PASS | JVM + Android 真机 |
| EditorViewModel 复用正式能力查询依赖与策略解析 | PASS | 构造器注入；Hilt 真机 `requestToken` 同源断言 |
| 查询上下文（项目身份/代际/规格/模式/环境/Registry 快照）与生命周期一致性 | PASS | JVM 并发/乱序/取消/项目切换用例；代码核对 |
| N04 Unsupported 前置硬禁止接线 | PASS | Pending/Incomplete/Ready + Unsupported；QueryFailed 不降级；旧规格不污染 |
| N05 真实 Hilt 容器验证 | PASS | `CapabilityHiltInjectionTest` 真机 2/2 |
| N06 环境/Registry 变化与缓存失效接线 | PASS | JVM 失效/中途变化/Registry 隔离；ON_RESUME/初始化触发点 |
| N08 测试证据归档 | PASS | `evidence/01`～`08` 逐轮独立 XML + logcat |
| 既有 JVM 回归 | PASS | 446/446（基线 426 + 新增 20） |
| 既有 Android 编辑器/草稿/Registry/能力/UI 回归 | PASS | 8 次定向运行 29/29 |
| Debug 构建 / AndroidTest 构建 / Lint | PASS | assembleDebug、assembleDebugAndroidTest 成功；lint 111 既有 warning/note，0 error |
| API 28 真机兼容（N07） | NOT TESTED | 无 API 28 设备；API < 29 分支仅 JVM 覆盖 |
| 真实编码器认证 / Bootstrap / VERIFIED 记录（B-02.5） | OUT OF SCOPE | 本阶段明确禁止；正式 Registry 保持合法空快照 |
| B-02-C 业务门禁 / B-03 UI / B-04 编码器捕获 / B-05 联合验收 | OUT OF SCOPE | 未提前实施 |

## 9. 未执行测试及原因

1. **API 28 真机 / 模拟器**：当前环境无 API 28 设备；`AndroidApiCompatibility` 与 `Incomplete/QueryFailed` 分支仅 JVM 单测覆盖，标 NOT TESTED（N07 继续保留）。
2. **真实多设备矩阵**：本轮仅 NOH-AN00（API 31）连接；PGFM10/iQOO/Pixel 未执行本轮定向测试。
3. **真实编码认证 / 编码产物验证**：属 B-02.5/B-04/B-05，本阶段禁止。
4. **B-02-C Generate/ExportCoordinator 执行前门禁、B-03 输出规格浮层与 FPS 选择 UI**：未实施（禁止提前）。
5. **Hilt ViewModel 注入测试依赖真实 `MainActivity` 启动与本机持久化状态**：测试断言使用与当前状态一致的不变量（spec 一致、token 同源、policy 已解析），不对具体默认规格/策略值做固定断言，避免受设备已有草稿影响。

## 10. 遗留风险

1. PD-1 后续（旧草稿迁移策略、新项目默认 FPS、设置页默认 FPS 保留与否）仍为 PENDING；当前历史草稿保持 `null` 并回落全局设置（默认 30），若未来产品改变兼容路径需另行实现迁移。
2. `EditorUiEvent.FrameRateChanged` 已就绪但本阶段无 UI 入口；B-03 接入时需复用该业务校验（`OutputPresets.FRAME_RATES`）。
3. Android `org.json` 整数装箱行为仅在 NOH-AN00 API 31 实测（Integer/Long/Double）；其它 AOSP 版本差异仍由 UNCONFIRMED 清单跟踪；严格解析已兼容 Int/Long/拒绝超范围。
4. 环境变化检测仅在初始化与 `ON_RESUME` 触发；无后台轮询（符合契约）。若设备编码器状态在页面存活期间变化但无 resume，需等下次刷新。
5. `PipelineVersion` 维护机制（N09）仍依赖 `CompositionPipelineVersion.CURRENT` 明确常量；版本升级需同步更新。
6. 完整源码 Diff 独立审核（N10）待 ChatGPT/人工审核执行。
