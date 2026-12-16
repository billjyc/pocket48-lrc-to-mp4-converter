# UX-03-03-B-02-B 测试与验收报告

- 任务：UX-03-03-B-02-B（含审核问题 R01–R03 修复）。
- 本轮审核修复基线：`main @ bf9302dd6588bb492608bc4ac280f330a44cb687`（工作区干净）；首次实施基线 `7785793b495c2a6ff1a14743c2d903534b63c701`。
- 证据等级：EXECUTED（JVM/构建/Lint）；DEVICE（HUAWEI NOH-AN00 / Android 12 / API 31 真机定向 instrumentation）。
- 结论：R01–R03 已修复并有对应确定性测试；JVM / assembleDebug / assembleDebugAndroidTest / lintDebug 通过；本轮 9 次定向真机运行 33 项用例全部通过并逐轮归档，既有 XML 未被覆盖。API 28 真机、真实编码认证（Bootstrap/B-02.5）、B-02-C 门禁与 B-03/B-04 不在本阶段范围。

## 1. JVM 单元测试（EXECUTED）

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | **BUILD SUCCESSFUL**；**460** 个测试，0 失败，0 错误，0 跳过 |
| `./gradlew :app:assembleDebug` | **BUILD SUCCESSFUL**（含 Hilt 编译期图校验） |
| `./gradlew :app:assembleDebugAndroidTest` | **BUILD SUCCESSFUL**（instrumentation 测试编译打包通过） |
| `./gradlew :app:lintDebug` | **BUILD SUCCESSFUL**；111 条 warning/note（SARIF 统计 111 warning，0 error），与既有基线 111 条一致；未新增 error |

测试数量说明：审核修复前基线 **446**（B-02-A 404 + 既有 B-02-B 提交 22 + 首次实施新增 20；任务输入所引 404 与本地差异原因见首次报告）；本轮新增 **14**，合计 **460**。既有 446 项未删除、未跳过、未弱化。

### 本轮新增 JVM 测试（14 项，R01–R03）

| 测试类 | 新增数 | 测试名称与覆盖 |
|---|---:|---|
| `ui/editor/EditorCapabilityViewModelTest` | 7 | `restoredValidProjectFrameRatesEnterSpecConsistently`（24/25/30/50/60 恢复进入规格一致）；`restoredInvalidTypeFrameRateFallsBackWithoutRewriteOrCrash`（类型非法区分）；`restoredBusinessInvalidFrameRatesNeverEnterEffectiveSpecQueryOrRange`（0/-1/29/Int.MIN_VALUE/Int.MAX_VALUE 实际进入 ViewModel，保留原值、不进入 spec/查询/区间、不写回）；`rapidFrameRateSwitchKeepsOnlyLatestResult`（同项目快速切换 FPS）；`exportModeSwitchUpdatesContextAndDoesNotReuseOldModeResult`（切换 ExportMode 不复用旧模式结果）；`supersededResultKeepsUnresolvedThenRecoversWithFreshRequest`（Superseded 保持未解析并恢复）；`unresolvedStateWithoutPolicyDoesNotPermitExport`（未解析不得误放行） |
| `ui/editor/EditorViewModelTest` | 2 | `reimportingSameSourcePersistsCurrentProjectFrameRate`（同来源重导入落盘值为 60 且与状态一致）；`reimportingSameSourceKeepsUninitializedFrameRateNull`（同来源 null 保持 null 不写默认） |
| `domain/cache/CapabilityQueryCoordinatorTest` | 3 | `independentConsumersOutOfOrderBothResolveWithoutMutualInvalidation`；`cancellingLaterConsumerDoesNotInvalidateEarlierConsumerResult`；`cancellingEarlierConsumerDoesNotAffectLaterConsumer` |
| `domain/cache/RequestGenerationTrackerTest` | 1 | `scopedTokensInvalidateOnlyWithinTheirOwnConsumerScope`（同 scope 新旧失效，不同 scope 互不失效，invalidate 全局失效） |
| `ui/editor/CapabilityPresentationTest` | 1 | `unresolvedWithoutValidPolicyDoesNotPermitExport`；原默认状态允许断言调整为未解析不得允许（`allowWithWarningPermitsExport` 保留） |

另：既有 `FrameRateJsonTest`（严格类型解析）、`ProjectDraftFrameRateTest`、`ProjectDraftStoreCompatTest`、`ExportPolicyResolverTest` 及各政策矩阵回归全部通过；未修改冻结 `ExportPolicyResolver` 或 Registry 契约。

## 2. Android 内置 org.json 运行时验证（DEVICE）

设备：`HUAWEI NOH-AN00`，Android 12 / API 31；应用 debug 包（`applicationIdSuffix=.debug`）。测试类：`data/settings/FrameRateJsonAndroidTest`，本轮复跑 **7/7 PASS**（`evidence/11-frame-rate-json-android/`）。

实际运行时类型（logcat tag `B02BFpsRuntime`，已归档）：

| 输入文本/构造 | Android 内置 org.json 运行时类型 | `parseFrameRateFps` 结果 |
|---|---|---|
| `{"frameRateFps":30}` / `60` / `24` | `java.lang.Integer` | 30 / 60 / 24 |
| 缺失字段 | 无 | null（无诊断） |
| `{"frameRateFps":null}` | `JSONObject.NULL` | null（无诊断） |
| `{"frameRateFps":2147483648}` / `-2147483649` / `Long.MAX_VALUE` | `java.lang.Long` | null + 诊断 |
| `{"frameRateFps":9223372036854775808}` | `java.lang.Double` | null + 诊断 |
| `{"frameRateFps":"30"}` | `java.lang.String` | null + 诊断 |
| `{"frameRateFps":30.0}` / `1e2` / `3.0E1` | `java.lang.Double` | null + 诊断 |
| `{"frameRateFps":true}` / 对象 / 数组 | `Boolean` / `JSONObject` / `JSONArray` | null + 诊断 |
| `{"frameRateFps":29}` | `java.lang.Integer` | 29（数据层保留，业务层拒绝） |
| `put("frameRateFps", fps).toString()` 再解析（24/25/30/50/60） | `java.lang.Integer` | 原值往返一致 |

数据解析规则未改；业务合法性由应用层独立校验。

## 3. 草稿读写、恢复与 R01/R02 真机验证（DEVICE）

### 3.1 真实草稿 + 真实 ViewModel 持久化（本轮新增）

测试类：`ui/editor/ProjectFrameRateViewModelPersistenceTest`，**4/4 PASS**（`evidence/09-project-frame-rate-persistence/`），使用真实 `ProjectDraftStore`（AtomicFile + 磁盘草稿）与真实 `EditorViewModel`：

1. `sameSourceReimportPersistsFrameRateAndRebuildRestoresIt`：已保存 60fps 的项目重新导入同一来源 → ViewModel 状态与真实磁盘草稿均为 60fps；重建 ViewModel 后恢复为 60fps，能力查询规格为 `fps=60`。
2. `sameSourceReimportKeepsUninitializedNullAndDoesNotWriteDefault`：null 项目同来源重用后仍为 null，manifest 不含 `frameRateFps` 字段。
3. `switchingToAnotherSourceDoesNotInheritOldProjectFrameRate`：从 60fps 项目切换到其他来源 → 新草稿与状态帧率为 null，不继承旧项目。
4. `restoredBusinessInvalidFrameRateStaysRawAndNeverEntersSpec`：磁盘草稿为 29（业务非法）→ 恢复后 `ProjectFrameRateStatus.InvalidBusiness`，原始 29 保留，`effectiveFrameRateFps/outputSpec/capability.spec/clip` 均为安全回落 30fps；再次读取真实草稿仍为 29（未改写、未迁移）。

### 3.2 草稿存储回归（本轮更新）

测试类：`data/settings/ProjectDraftStoreFrameRateTest`，**5/5 PASS**（`evidence/10-draft-store-frame-rate/`）：

- 独立读写/往返、null 清除；非 FPS 更新（style/video/exportMode/position/rename）保留 60fps；不同项目隔离。
- `invalidFrameRateFieldDoesNotBreakOtherDraftFields` 现明确断言类型状态：字符串/小数为 `FrameRateFieldState.InvalidType`、29 为 `Parsed`、缺失为 `Uninitialized`，其余草稿字段不受影响。
- 既有 `data/settings/ProjectDraftStoreTest` 本轮复跑 **1/1 PASS**（`evidence/12-draft-store-regression/`）。

## 4. 真实 Hilt 容器与 ViewModel 注入（DEVICE）

测试类：`di/CapabilityHiltInjectionTest`，本轮复跑 **2/2 PASS**（`evidence/13-hilt-injection/`）：

1. `containerProvidesSingletonCoordinatorFormalRegistryAndSharedCache`：协调器/Registry 源为 Singleton；正式 Registry 为空快照且 `contentHash=dc57290c...62e8`；共享缓存只查询一次。
2. `editorViewModelUsesRealHiltContainerCapabilityDependencies`：经 `MainActivity` 真实 Hilt `ViewModelProvider.Factory` 获取 `EditorViewModel`，等待真实设备能力解析完成；断言 `state.outputSpec == capability.spec`、`projectId` 一致、`environment != null`，发布 `requestToken` 与容器单例协调器 `currentToken()` 一致（本轮修改令牌作用域后仍成立）。

## 5. 并发、竞态与 R03 确定性测试（JVM）

- R03 新增/复用用例：
  - 同项目快速切换 FPS：`rapidFrameRateSwitchKeepsOnlyLatestResult`；
  - 同项目切换 ExportMode：`exportModeSwitchUpdatesContextAndDoesNotReuseOldModeResult`；
  - A→B→A（规格/项目）：`aToBToARapidSpecSwitchPublishesOnlyLatestRequest`、`projectSwitchDoesNotPublishOldProjectCapabilityResult`；
  - 两个独立消费者同时查询乱序返回：`independentConsumersOutOfOrderBothResolveWithoutMutualInvalidation`（双方均 Resolved，不互相失效）；
  - 后发消费者取消后前发结果：`cancellingLaterConsumerDoesNotInvalidateEarlierConsumerResult`（前发仍 Resolved）；
  - 前发消费者取消后后发完成：`cancellingEarlierConsumerDoesNotAffectLaterConsumer`；
  - 同 scope 语义保持：既有 `sameSpecRepeatedRequestsOutOfOrderKeepOnlyTheLatest`、`staleDeclarationResultIsSupersededWhenNewerRequestCompletesFirst`、`aToBToASwitchKeepsOnlyTheLatestARequestCurrent`；
  - Registry/环境变化旧结果拒绝：`registryVersionChangeMidFlightSupersedesTheStaleVerification`、`registrySnapshotChangeMidFlightSupersedesStaleResultEvenWithoutExplicitInvalidation`、`staleResultReturnedAfterInvalidationDoesNotRepopulateCache`、`environmentChangeDuringRequestDoesNotPublishOldResult`、`environmentChangeDoesNotReuseVerifiedRecordFromOldEnvironment`；
  - Superseded 后状态恢复：`supersededResultKeepsUnresolvedThenRecoversWithFreshRequest`；
  - 尚未有效 policy 不得误呈现允许：`unresolvedWithoutValidPolicyDoesNotPermitExport`、`unresolvedStateWithoutPolicyDoesNotPermitExport`；
  - 多线程：既有 `concurrentResolvesAndInvalidationsStayConsistent`（64 并发）、`concurrentBeginTokensAreUniqueAndMonotonic`（8 线程）。
- 说明：并发验证基于确定性 JVM 测试与实际多线程测试 + Mutex/同步令牌设计，不声称形式化证明；两层缓存 Key 与冻结 Registry 契约未变。

## 6. 本轮 Android 真机定向测试与证据（DEVICE）

设备综合环境：HUAWEI NOH-AN00、Android 12 / API 31；Media3 1.11.1 / pipelineVersion 1；Build fingerprint `HUAWEI/NOH-AN00/HWNOH:12/HUAWEINOH-AN00/104.2.0.196C00:user/release-keys`。

| 轮次目录 | 测试类 | 用例数 | 结果 |
|---|---|---:|---|
| `evidence/09-project-frame-rate-persistence/` | `ui.editor.ProjectFrameRateViewModelPersistenceTest`（新增） | 4 | PASS |
| `evidence/10-draft-store-frame-rate/` | `data.settings.ProjectDraftStoreFrameRateTest` | 5 | PASS |
| `evidence/11-frame-rate-json-android/` | `data.settings.FrameRateJsonAndroidTest` | 7 | PASS |
| `evidence/12-draft-store-regression/` | `data.settings.ProjectDraftStoreTest` | 1 | PASS |
| `evidence/13-hilt-injection/` | `di.CapabilityHiltInjectionTest` | 2 | PASS |
| `evidence/14-android-capability-smoke/` | `data.capability.AndroidCapabilitySmokeTest` | 1 | PASS |
| `evidence/15-registry-cross-platform/` | `domain.registry.RegistrySerializationCrossPlatformTest` | 5 | PASS |
| `evidence/16-editor-capability-ui/` | `ui.editor.EditorCapabilityUiTest` | 2 | PASS |
| `evidence/17-editor-workspace-regression/` | `ui.editor.EditorWorkspaceScreenTest` | 6 | PASS |

本轮 9 次运行、**33** 项用例全部通过，0 失败 0 跳过。每轮运行后立即归档 `TEST-NOH-AN00 - 12.xml` 与 `NOH-AN00 - 12/`（含每用例 `logcat-*.txt`），未覆盖已有 XML。

`AndroidCapabilitySmokeTest` 本轮复跑：环境 `Ready`、`pipelineVersion=1`、`media3Version=1.11.1`；AVC 编码器 `OMX.google.h264.encoder(false)`、`OMX.hisi.video.encoder.avc(true)`、`c2.android.avc.encoder(false)`；`720p@30`/`1080p@30` 均 `Supported`。未执行编码、未写 Registry、未认定为 Bootstrap/VERIFIED。

证据脱敏：测试报告正文不包含设备序列号；`evidence/` 下各轮 XML 与 logcat 中的设备序列号已替换为 `REDACTED_DEVICE`（XML 仍保持良构），未改写 Git 历史，未覆盖已有 XML 的测试结果内容。

## 7. 阶段验收矩阵

| 验收项 | 结果 | 说明 |
|---|---|---|
| R01 同来源重导入保留项目 FPS、磁盘与状态一致、重建恢复 | PASS | JVM 2 项 + 真机真实草稿/ViewModel 4 项（含持久化检查） |
| R01 新项目不继承旧项目 FPS、null 不写默认 | PASS | JVM + 真机 |
| R02 类型解析规则保持、类型非法与业务非法/未初始化严格区分 | PASS | `FrameRateJsonTest`、`FrameRateJsonAndroidTest`、`ProjectDraftStoreFrameRateTest`、ViewModel 恢复测试 |
| R02 非法 FPS 不进入有效规格/查询/预览/区间，不崩溃、不静默改写/迁移 | PASS | `restoredBusinessInvalidFrameRatesNeverEnterEffectiveSpecQueryOrRange`、`restoredInvalidTypeFrameRateFallsBackWithoutRewriteOrCrash`、真机 `restoredBusinessInvalidFrameRateStaysRawAndNeverEntersSpec` |
| R03 不可变请求上下文 + 发布前项目/代际/规格/模式/令牌校验 | PASS | `EditorCapabilityRequest`、`isCurrentCapability` 及 ViewModel 乱序/切换测试 |
| R03 Superseded 不视为成功、保持未解析并恢复 | PASS | `supersededResultKeepsUnresolvedThenRecoversWithFreshRequest` |
| R03 未解析不误呈现允许；无有效 policy 禁止 UI 启用 | PASS | `CapabilityPresentationTest` + ViewModel 测试；UI 回归夹具显式提供已解析策略 |
| R03 多消费者令牌作用域隔离、取消互不影响 | PASS | `RequestGenerationTrackerTest` + 协调器 3 项新用例 + 原有同 scope 并发用例 |
| 两层缓存 Key / Registry 序列化与黄金向量 / 策略 Resolver 未改 | PASS | 相关文件未修改；Registry 跨平台 5/5 真机通过 |
| 既有 JVM 回归 | PASS | 460/460（446 基线 + 本轮 14） |
| 既有 Android 定向回归 | PASS | 本轮 9 轮 33/33（含草稿、Registry、Hilt、能力 smoke、UI/工作区） |
| Debug/AndroidTest 构建与 Lint | PASS | 构建成功；Lint 111 既有 warning/note，0 error |
| API 28 真机兼容（N07） | NOT TESTED | 无 API 28 设备；API < 29 分支仅 JVM 覆盖 |
| 真实编码器认证 / Bootstrap / VERIFIED 记录（B-02.5） | OUT OF SCOPE | 本阶段禁止；正式 Registry 保持合法空快照 |
| B-02-C 业务门禁 / B-03 UI / B-04 编码器捕获 / B-05 | OUT OF SCOPE | 未提前实施 |

## 8. 未执行测试与遗留风险

1. **API 28 真机（N07）**：无 API 28 设备，标 NOT TESTED。
2. **其它设备矩阵**：本轮仅 NOH-AN00（API 31）执行定向测试；PGFM10/iQOO/Pixel 未执行本轮。
3. **真实编码认证/产物验证**：属 B-02.5/B-04/B-05，未执行（禁止）。
4. **无效历史 FPS 产品恢复策略**：当前实现保留原始值 + 诊断并安全回落既有全局兼容路径，不写回不迁移；长期策略（保留/提示/强制重选/清理）为 PENDING，未自行裁决。
5. **类型非法字段在同来源重新导入后的原始字节保留**：恢复流程保留诊断且不改写磁盘；若用户显式重新导入同来源项目，新草稿会按解析结果重写（字段缺失），不视为静默迁移；如需保留非法原始字节待产品确认。
6. **并发**：仅确定性 JVM 测试与实际多线程测试，不声称形式化证明；真机 Hilt 单实例与真机草稿并发由单 Mutex 保证。
7. 其它 UNCONFIRMED 保持：非 API 31 的 `org.json` 整数装箱差异、`EncoderSelector` 实际采用保证、FFmpeg 完整解码/binary 行为、`Mp4Probe` VFR 可靠性、`pipelineVersion` 影响范围等。
8. 完整源码 Diff 独立审核（N10）待复验。

## 9. Git 审核证据

- 分支：`main`；本轮开工 HEAD：`bf9302dd6588bb492608bc4ac280f330a44cb687`；当前 HEAD：`bf9302dd6588bb492608bc4ac280f330a44cb687`（未 commit/push/merge）。
- `git diff --stat -- app`：15 files changed, 578 insertions(+), 83 deletions(-)（详见实施报告 §8.2）。
- `git diff --check`：无输出。
- 完整状态与未跟踪清单：

```text
 M app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/settings/ProjectDraftStoreFrameRateTest.kt
 M app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreenTest.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/ProjectDraftStore.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/domain/cache/CapabilityQueryCoordinator.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/domain/cache/RequestGenerationTracker.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/domain/repository/ProjectDrafts.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/CapabilityPresentation.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorCapabilityState.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorUiState.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModel.kt
 M app/src/test/java/com/pockt48/lrc_to_cc_video/domain/cache/CapabilityQueryCoordinatorTest.kt
 M app/src/test/java/com/pockt48/lrc_to_cc_video/domain/cache/RequestGenerationTrackerTest.kt
 M app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/CapabilityPresentationTest.kt
 M app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorCapabilityViewModelTest.kt
 M app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModelTest.kt
 M docs/optimization/ux-03-03-b-02-b/01-implementation-report.md
 M docs/optimization/ux-03-03-b-02-b/02-test-and-acceptance-report.md
 M docs/optimization/ux-03-03-b-02-b/evidence/01-*/... ～ 08-*/...（仅设备序列号脱敏）
?? app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/ProjectFrameRateViewModelPersistenceTest.kt
?? docs/optimization/ux-03-03-b-02-b/evidence/09-* ～ 17-*（本轮 9 轮独立证据）
```

未修改范围确认：Registry 序列化/黄金向量、`ExportPolicyResolver`、`ExportPolicyResolution`/`CapabilityState` 等冻结领域模型、Media3/FFmpeg/MediaCodec 生产管线、编码器选择机制、纯弹幕回退、`ExportCoordinator`/`Generate` 业务门禁、Gradle/Manifest/资源文件。
