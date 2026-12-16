# UX-03-03-B-02-C 测试与验收报告

- 任务：UX-03-03-B-02-C（业务门禁与执行前校验）。
- 开工基线：`main @ db54310a4a2a29581cd4c618e8b1ff6a0e95204e`（工作区干净；本轮未 commit/push/merge）。
- 证据等级：EXECUTED（JVM/构建/Lint）；DEVICE（HUAWEI NOH-AN00 / Android 12 / API 31 真机定向 instrumentation）。
- 结论：JVM 499/499、assembleDebug、assembleDebugAndroidTest、lintDebug 通过；Android 真机 16 轮 53 次用例执行全部通过，逐轮独立归档；冻结策略矩阵、Registry 契约与生产编码引擎未修改。

## 1. JVM 单元测试（EXECUTED）

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | **BUILD SUCCESSFUL**；**499** 个测试，0 失败，0 错误，0 跳过 |
| `./gradlew :app:assembleDebug` | **BUILD SUCCESSFUL**（含 Hilt 编译期图校验） |
| `./gradlew :app:assembleDebugAndroidTest` | **BUILD SUCCESSFUL** |
| `./gradlew :app:lintDebug` | **BUILD SUCCESSFUL**；111 条既有 warning（SARIF 统计 111 warning，0 error），与基线一致 |

测试数量：B-02-B 基线 **460**；本轮新增 **39**，合计 **499**。既有 460 项未删除、未跳过、未弱化；受新门禁影响的既有编辑器测试仅同步了测试夹具（匹配当前策略的测试 Registry / 能力 request 上下文）与按新契约调整断言。

### 本轮新增 JVM 测试（39 项）

| 测试类 | 新增数 | 关键覆盖 |
|---|---:|---|
| `domain/policy/ExportPolicyGateTest` | 3 | 仅 Allow/AllowWithWarning 允许执行；仅 AllowWithWarning 需警告确认；Block/ResolveThenDecide/PendingDecision/null 拒绝；拒绝消息按 Unsupported→环境→24/25→通用优先级 |
| `domain/policy/ExportAuthorizationEvaluatorTest` | 10 | Matched VERIFIED→Allow 无警告；自定义 Supported 未匹配→AllowWithWarning；QueryFailed+NotMatched 标准/自定义→AllowWithWarning（D-007/D-019）；Unsupported 前置硬禁止覆盖 Ready/Pending/Incomplete；24/25 FPS 门禁（Custom 不绕过、Matched 通过）；QueryFailed+Matched / Ambiguous→PendingDecision 拒绝；Pending/Incomplete/NotQueried 环境规则；失效令牌/Superseded 拒绝；环境变化不复用旧 VERIFIED；RegistryVersion 变化不复用旧验证 |
| `ui/editor/EditorUiStateCapabilityGateTest` | 4 | 能力结果必须匹配当前 projectId/spec/mode；无 request 上下文或 Block 策略不启用；非法历史 FPS（29/0/-1/InvalidType）即使 Allow 策略也不授权，未初始化与合法值可授权；pendingExportWarning/awaitingPermission/submitting 属于 exportInProgress |
| `ui/editor/EditorViewModelTest` | 19 | 直接 `Generate` 无法绕过 Block / Unsupported / 24/25 FPS 门禁 / PendingDecision / 非 Ready 环境；未解析时等待并在解析后提交；AllowWithWarning 取消不提交、确认后提交、确认后再请求权限；警告等待期间设置变化使确认失效；非法历史 FPS（29/InvalidType）回落不授权导出；权限等待期间样式/FPS/模式/区间变化中止旧快照；权限等待期间项目切换尝试被忽略；权限等待期间 Registry 变化或环境变化导致返回后重新校验拒绝；能力解析期间规格变化丢弃旧响应；Superseded 门禁请求不授权导出 |
| `domain/cache/CapabilityQueryCoordinatorTest` | 1 | `releaseScope` 仅使其作用域在途结果 Superseded，另一消费者不受影响 |
| `domain/cache/RequestGenerationTrackerTest` | 1 | 释放作用域后旧令牌失效、同作用域新令牌可用、其他作用域不受影响 |
| `domain/usecase/PrepareExportUseCaseTest` | 1 | `frameRateAuthorized = false` 被拒绝，不生成可提交计划 |

测试组对照（任务要求）：

| 要求 | 结果 | 证据 |
|---|---|---|
| 全部冻结策略组合 | PASS | 既有 `ExportPolicyResolverTest` 全矩阵回归；新增 `ExportAuthorizationEvaluatorTest`、`ExportPolicyGateTest` 覆盖执行层解释 |
| Generate 直接调用不能绕过门禁 | PASS | `EditorViewModelTest.directGenerateCannotBypassBlockPolicy` / `...UnsupportedPreGate` / `...FpsGateAt24And25EvenForCustomSpec` / `...RejectsPendingDecision` / `...RejectsNonReadyEnvironmentsByEnvironmentRules` |
| 实际执行前再次校验 | PASS | ViewModel 权限返回/警告确认重新授权测试；`ExportCoordinatorGateTest` 独立校验；`ExportCoordinator.submit` 接受前二次令牌校验 |
| 未解析及过期策略 | PASS | `generateWaitsForUnresolvedGateThenSubmitsAfterResolution`、`supersededGateRequestDoesNotAuthorizeExport`、评估器失效/过期测试 |
| PendingDecision 不可执行 | PASS | 评估器与 ViewModel 测试（QueryFailed+Matched、Ambiguous） |
| Unsupported 前置硬禁止 | PASS | 评估器 Ready/Pending/Incomplete + Unsupported；ViewModel 直接 Generate；Coordinator 拒绝不启服务 |
| 24/25 FPS 门禁 | PASS | 评估器 + ViewModel Custom 24/25（含 QueryFailed）拒绝；Matched 通过 |
| 历史与自定义规格策略 | PASS | Custom Supported 未匹配→AllowWithWarning；QueryFailed→AllowWithWarning；标准未验证→Block；历史/自定义状态同样经 resolver |
| 警告确认及取消 | PASS | `allowWithWarningRequiresConfirmationAndCancelDoesNotSubmit`、`allowWithWarningConfirmThenRequestsPermissionBeforeSubmit`、`changingSettingsWhileWarningPendingAbortsConfirm` |
| 权限等待期间项目或规格变化 | PASS | 样式/FPS/模式/区间变化中止；项目切换尝试被 `canImport`/导出进行中阻止；权限返回重新校验策略与快照 |
| 旧令牌、乱序请求及 ABA | PASS | 既有 ABA/乱序/取消测试回归 + 新增 Superseded 门禁测试、作用域释放测试、规格变化丢弃旧响应 |
| 多消费者作用域释放 | PASS | Tracker/Coordinator releaseScope 测试；`EditorViewModel.onCleared` 释放 `capabilityScope`/`exportGateScope` |
| 门禁拒绝时不启动编码/不发布/不泄露资源 | PASS | `ExportCoordinatorGateTest` 断言无服务启动、无 journal 写入、无素材租约、无临时输出、状态不进入 Working |
| 原有编辑器及生产导出适用范围回归 | PASS | 既有 460 项 JVM 回归通过；Android 编辑器/工作区/草稿/Hilt/能力/Registry 与两个真实导出路径定向用例通过 |

## 2. Android 真机定向测试（DEVICE）

设备环境：HUAWEI NOH-AN00、Android 12 / API 31；Media3 1.11.1 / pipelineVersion 1；设备序列号在报告与归档证据中统一脱敏为 `REDACTED_DEVICE`。

| 轮次目录（`docs/optimization/ux-03-03-b-02-c/evidence/`） | 测试类 / 目标 | 用例数 | 结果 |
|---|---|---:|---|
| `01-export-coordinator-gate/` | `data.export.ExportCoordinatorGateTest`（新增） | 4 | PASS |
| `02-editor-capability-ui/` | `ui.editor.EditorCapabilityUiTest` | 2 | PASS |
| `03-editor-workspace-regression/` | `ui.editor.EditorWorkspaceScreenTest` | 6 | PASS |
| `04-project-frame-rate-persistence/` | `ui.editor.ProjectFrameRateViewModelPersistenceTest` | 4 | PASS |
| `05-hilt-injection/` | `di.CapabilityHiltInjectionTest` | 2 | PASS |
| `06-frame-rate-json-android/` | `data.settings.FrameRateJsonAndroidTest` | 7 | PASS |
| `07-draft-store-frame-rate/` | `data.settings.ProjectDraftStoreFrameRateTest` | 5 | PASS |
| `08-draft-store-regression/` | `data.settings.ProjectDraftStoreTest` | 1 | PASS |
| `09-android-capability-smoke/` | `data.capability.AndroidCapabilitySmokeTest` | 1 | PASS |
| `10-registry-cross-platform/` | `domain.registry.RegistrySerializationCrossPlatformTest` | 5 | PASS |
| `11-export-coordinator-engine-regression/` | `ExportCoordinatorEngineTest#compositionSubmitRejectsUnavailableAssetAtEarliestStage` | 1 | PASS |
| `12-export-coordinator-engine-allow/` | `ExportCoordinatorEngineTest#legacyEngineCompletesFullExport` | 1 | PASS |
| `13-final-editor-workspace/` | `EditorWorkspaceScreenTest`（最终代码复跑） | 6 | PASS |
| `14-final-editor-capability-ui/` | `EditorCapabilityUiTest`（最终代码复跑） | 2 | PASS |
| `15-final-frame-rate-persistence/` | `ProjectFrameRateViewModelPersistenceTest`（最终代码复跑） | 4 | PASS |
| `16-final-hilt-injection/` | `CapabilityHiltInjectionTest`（最终代码复跑） | 2 | PASS |

合计 16 轮、53 次用例执行，0 失败 0 跳过（不同测试用例 39 项；13–16 为最终代码对受影响 VM/UI/Hilt 路径的复跑）。每轮执行后立即归档 `TEST-NOH-AN00 - 12.xml` 与 `NOH-AN00 - 12/`（含每用例 logcat），未覆盖既有 XML。

### 2.1 ExportCoordinatorGateTest 真机证据（4/4）

1. `unsupportedDeclarationRejectsBeforeJournalLeaseOrServiceStart`：Pending 环境 + Unsupported → 拒绝（“设备明确不支持当前规格”），未启动服务、未创建 Working、未写 journal、未申请素材租约、无临时输出。
2. `fpsGateRejectsEvenWhenDeclarationSupported`：Supported + 24fps（Custom）无匹配 VERIFIED → 拒绝（“当前帧率需通过设备验证后才能导出”），无副作用。
3. `standardPresetWithoutVerifiedRecordRejects`：标准 720p@30 Supported 未匹配 → 拒绝（“当前规格暂不可导出”），无副作用。
4. `unauthorizedProjectFrameRateRejectsBeforeEnvironmentCollection`：`frameRateAuthorized=false` 在环境采集前拒绝，collector 调用 0，无服务/日志/租约。

### 2.2 真实导出路径回归

- `ExportCoordinatorEngineTest#compositionSubmitRejectsUnavailableAssetAtEarliestStage`（真实 Hilt 容器 + 真实设备能力采集）：自定义规格 Supported 未匹配 → AllowWithWarning 通过能力门禁，随后在素材租约阶段按原逻辑以“素材”提示拒绝，不进入运行态、不留 active 记录 → 证明门禁与既有素材最早阶段拒绝顺序兼容。
- `ExportCoordinatorEngineTest#legacyEngineCompletesFullExport`：真实前台服务完整导出成功并发布相册（AllowWithWarning 路径可执行），未修改 Legacy/Media3 编码实现。

### 2.3 设备能力与草稿证据

- `AndroidCapabilitySmokeTest`：环境 `Ready`，Media3 `1.11.1`，pipelineVersion `1`；AVC 编码器 `OMX.google.h264.encoder(false)` / `OMX.hisi.video.encoder.avc(true)` / `c2.android.avc.encoder(false)`；720p@30、1080p@30 → Supported；未执行编码/未写 Registry/未认定 VERIFIED。
- `RegistrySerializationCrossPlatformTest`：5/5 黄金向量与字节一致，未修改序列化规范。
- `ProjectFrameRateViewModelPersistenceTest`：真实草稿存储与 ViewModel 重建恢复 4/4；既有 `FrameRateJsonAndroidTest` 7/7、`ProjectDraftStoreFrameRateTest` 5/5、`ProjectDraftStoreTest` 1/1。
- `EditorWorkspaceScreenTest` 6/6、`EditorCapabilityUiTest` 2/2、`CapabilityHiltInjectionTest` 2/2：顶栏导出状态/能力提示/工作区布局与 Hilt 共享协调器接线回归通过。

## 3. 阶段验收矩阵

| 验收项 | 结果 | 说明 |
|---|---|---|
| 顶栏导出状态与业务门禁一致 | PASS | `EditorUiState.capabilityPermitsExport` 校验 request 上下文、帧率授权与策略；`EditorCapabilityUiTest`/`EditorUiStateCapabilityGateTest` |
| Generate 独立业务校验，不能仅依赖 UI | PASS | ViewModel 直接调用 Generate 全路径门禁测试 |
| Allow / AllowWithWarning / Block / ResolveThenDecide / PendingDecision 边界 | PASS | 共用 `ExportPolicyGate`；仅前两者可执行且 AllowWithWarning 确认；其余拒绝 |
| 权限等待/警告确认/项目、规格、模式变化快照一致 | PASS | `ExportSnapshot` + `isSnapshotCurrent`：权限等待变化中止、警告确认失效、项目切换被阻止、权限返回/确认重新授权 |
| ExportCoordinator 执行前独立校验 | PASS | 真机 `ExportCoordinatorGateTest` 4/4 + 真实导出定向回归 2/2 |
| 消费者作用域生命周期与旧结果 | PASS | `releaseScope`、ViewModel `onCleared`、令牌/快照校验与确定性测试 |
| 非法历史 FPS 导出授权边界 | PASS | 回落不视为许可：UI/ViewModel/Plan/UseCase 四层防护；不写回不迁移 |
| Unsupported 前置硬禁止与 24/25 FPS 门禁不可绕过 | PASS | 评估器/ViewModel/Coordinator 均经冻结 resolver；多入口测试 |
| 不修改冻结策略矩阵/序列化/生产编码引擎 | PASS | 相关文件未修改；Registry 跨平台 5/5、真实 Legacy 导出成功 |
| JVM 回归 | PASS | 499/499（基线 460 + 39） |
| Android 定向与回归 | PASS | 16 轮 53 次执行全部通过 |
| Debug/AndroidTest 构建 / Lint | PASS | 构建成功；Lint 111 既有 warning，0 error |
| API 28 真机（N07） | NOT TESTED | 无 API 28 设备 |
| 其它设备矩阵（PGFM10/iQOO/Pixel） | NOT TESTED | 本轮仅 NOH-AN00 连接 |
| 完整 ExportCoordinatorEngineTest 长用例套件 | NOT TESTED | 本轮仅执行 2 个定向方法（拒绝与真实 Legacy 导出）；其余长用例/熄屏/取消/资源循环未执行 |
| 警告弹窗视觉仪器化 | NOT TESTED | Dialog 接线已实现并编译；确认/取消逻辑由 ViewModel JVM 测试覆盖，未单独 Compose 断言弹窗 |
| Bootstrap / VERIFIED 认证（B-02.5） | OUT OF SCOPE | 未执行；正式 Registry 保持合法空快照 |
| B-03 输出规格浮层 / B-04 产物验证 / B-05 | OUT OF SCOPE | 未提前实施 |

## 4. 未验证事项与遗留风险

1. API 28 真机（N07）与多设备矩阵仍 NOT TESTED。
2. `ExportCoordinatorEngineTest` 其余长用例（取消超时、重复提交、熄屏、通知进度、资源回收、进程中断）未在本轮执行；构造器与夹具已更新并通过编译，尚未获得本轮真机证据。
3. 警告确认/取消的用户界面仅按现有 AlertDialog 模式接线，未新增视觉设计或独立 Compose 断言；视觉细节由 B-03 后续统一设计范围决定。
4. 非法历史 FPS 的长期产品恢复策略仍为 PENDING：当前保留原始值与诊断、不进入有效规格、回落不授权导出、不写回不迁移；后续是否提示强制重选/清理待产品裁决。
5. `QueryFailed + Matched` / `NotQueried + Matched` 等保持 `PendingDecision` 不可执行，未擅自确定最终策略。
6. 并发仍以确定性 JVM 测试 + 实际多线程测试 + 同步令牌/快照校验为证据，不声称形式化证明。
7. 既有 UNCONFIRMED 清单保留（真实编码器选择保证、FFmpeg 完整解码行为、Mp4Probe VFR 可靠性、pipelineVersion 影响范围、非 API 31 org.json 装箱等）。

## 5. Git 审核证据

- 分支 `main`；开工/当前 HEAD 均为 `db54310a4a2a29581cd4c618e8b1ff6a0e95204e`（未 commit/push/merge）。
- 生产/测试源码 diff：`git diff --stat -- app` = 18 files changed, 935 insertions(+), 69 deletions(-)；全新未跟踪生产文件 2 个、测试文件 4 个、证据/报告目录 1 个（完整清单见 `01-implementation-report.md` §3、§6）。
- `git diff --check`：无输出。
- 未修改：`ExportPolicyResolver`、Registry 序列化/快照/黄金向量、Media3/FFmpeg/GL/MediaCodec 生产编码引擎、编码器选择、音视频同步、纯弹幕回退、`CompositionPlan`/`ExportEngine` 实现、Gradle/Manifest/applicationId/签名配置。
- 证据脱敏：本轮证据目录 XML 与 logcat 中设备序列号均已替换为 `REDACTED_DEVICE`，未修改 Git 历史，未覆盖任何已有轮次 XML。

---

# 审核问题修复验证（C-R01～C-R03）

- 修复基线：`main @ be24497d8e549a4ffccb83464dc4999aabe14859`；当前 HEAD 不变（未 commit/push/merge）。
- 结论：C-R01～C-R03 全部修复并有对应测试证据；JVM **510/510**、assembleDebug、assembleDebugAndroidTest、lintDebug 通过；NOH-AN00 真机定向门禁/UI/合法导出回归通过。

## 1. 构建与静态检查

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | BUILD SUCCESSFUL；**510** 项，0 失败 0 错误 0 跳过（基线 499 + 新增 11） |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| `./gradlew :app:lintDebug` | BUILD SUCCESSFUL；111 既有 warning，0 error |

保留既有 499 项 JVM 测试，未删除、未跳过、未弱化；受新令牌模型影响的既有场景测试更新为等价生产流程（AllowWithWarning 通过授权评估器 + 警告确认持有者模拟用户确认，执行层仍独立校验并消费令牌）。

## 2. 新增/补充的 JVM 测试（11 项新增 + 既有增强）

- `PrepareExportUseCaseTest`：`rejectsFrameRateOutsideFrozenPresetsAtPlanPreparation`（0/-1/20/29/120/Int.MIN/Int.MAX 拒绝）、`acceptsFrozenFrameRatesAtPlanPreparation`（24/25/30/50/60 通过）。
- `ExportAuthorizationEvaluatorTest`：`illegalFrameRateIsRejectedBeforeEnvironmentCollection`（非法 fps 在环境采集前拒绝）；既有策略组合/环境/Registry/令牌用例全部通过。
- `CapabilityQueryCoordinatorTest`：`invalidationEpochAdvancesOnEnvironmentAndRegistryInvalidation`；`releaseScope`/多消费者/ABA/乱序/取消全部回归通过。
- `RequestGenerationTrackerTest`：`scopedTokensInvalidateOnlyWithinTheirOwnConsumerScope` 增加断言“全局 latest token 不等于自身令牌但自身令牌仍有效”。
- `EditorCapabilityViewModelTest`：`registryInvalidationMarksPublishedCapabilityUnusableAndRequeues`、`environmentInvalidationMarksPublishedCapabilityUnusableAndRequeues`（失效立即 loading/policy=null/不可导出，随后重新查询并发布新自身令牌）、`anotherConsumerAdvancingGlobalTokenDoesNotInvalidatePublishedCapability`。
- `EditorViewModelTest`：
  - 既有 AllowWithWarning 确认用例断言计划携带非空确认令牌；
  - `warningConfirmationExpiresWhenRegistryChangesDuringPermissionWait`；
  - `warningConfirmationExpiresWhenEnvironmentChangesDuringPermissionWait`；
  - `policyChangingFromAllowToAllowWithWarningDuringPermissionWaitRequiresConfirmation`；
  - `changingAuthorizationContextWhileWarningPendingRejectsOldConfirmation`；
  - 既有直接 Generate 门禁/Block/Unsupported/24-25/PendingDecision/权限等待快照/非法历史 FPS 等测试全部通过。

## 3. 真机定向验证证据（NOH-AN00 / Android 12 / API 31）

证据目录：`docs/optimization/ux-03-03-b-02-c/evidence/`（设备序列号已脱敏）。

| 轮次 | 测试/目标 | 用例 | 结果 |
|---|---|---:|---|
| `review-fix-01-export-gate/` | `ExportCoordinatorGateTest`（扩展） | 11 | PASS |
| `review-fix-03-engine-export/` | `ExportCoordinatorEngineTest#legacyEngineCompletesFullExport` | 1 | PASS |
| `review-fix-06-frame-rate-persistence/` | `ProjectFrameRateViewModelPersistenceTest` | 4 | PASS |
| `review-fix-07-hilt-injection/` | `CapabilityHiltInjectionTest`（自身令牌断言） | 2 | PASS |
| `review-fix-08-engine-reject/` | `ExportCoordinatorEngineTest#compositionSubmitRejectsUnavailableAssetAtEarliestStage` | 1 | PASS |
| `review-fix-09-editor-workspace/` | `EditorWorkspaceScreenTest` | 6 | PASS |
| `review-fix-10-editor-capability-ui/` | `EditorCapabilityUiTest` | 2 | PASS |
| `review-fix-11-engine-export/` | `ExportCoordinatorEngineTest#legacyEngineCompletesFullExport`（最终代码复跑） | 1 | PASS |

通过证据合计 **28 次用例执行**（11 + 1 + 4 + 2 + 1 + 6 + 2 + 1），0 失败。

中间失败记录（如实保留在独立目录，未覆盖）：
- `review-fix-02-engine-reject/`：该用例直接构造 `ExportCoordinator` 提交 AllowWithWarning 计划，测试自身未走新的警告确认流程，被正确拒绝；随后将测试改为通过生产授权评估器 + `ExportWarningAuthority` 模拟确认，在 `review-fix-08` 通过（证明 direct submit 无法绕过确认）。
- `review-fix-04-editor-workspace/`、`review-fix-05-editor-capability-ui/`：设备息屏导致 Compose 测试无窗口（`No compose hierarchies`）；唤醒屏幕后分别在 `review-fix-09` / `review-fix-10` 通过。

### 3.1 测试门禁逐项对照

| 要求 | 证据 |
|---|---|
| 1. 未确认警告直接提交拒绝执行 | 真机 `ExportCoordinatorGateTest.allowWithWarningWithoutValidConfirmationRejectedBeforeSideEffects`（缺失令牌与伪造 token 均拒绝，无服务/日志/租约/临时文件/Working）；`validWarningConfirmationAllowsExecutionAndIsSingleUse` 验证令牌单次消费不可复用 |
| 2. 已有效确认警告允许执行 | 真机 `validWarningConfirmationAllowsExecutionAndIsSingleUse`、`ExportCoordinatorEngineTest#legacyEngineCompletesFullExport`（真实完整导出成功）；JVM AllowWithWarning 确认后提交计划携带非空 token |
| 3. Allow 执行前变为 AllowWithWarning 不得无确认执行 | 真机 `allowBecomingAllowWithWarningBeforeExecutionRejectsUnconfirmedPlan`；JVM `policyChangingFromAllowToAllowWithWarningDuringPermissionWaitRequiresConfirmation` |
| 4. 环境/Registry/警告条件变化后旧确认失效 | 真机 `confirmationInvalidAfterEnvironmentChange`、`confirmationInvalidAfterRegistryVersionChange`；JVM `warningConfirmationExpiresWhenRegistryChangesDuringPermissionWait`、`warningConfirmationExpiresWhenEnvironmentChangesDuringPermissionWait`、`changingAuthorizationContextWhileWarningPendingRejectsOldConfirmation` |
| 5. 权限等待期间授权变化旧授权不得继续使用 | JVM 上述 Registry/环境/Allow→Warning 权限等待用例；权限返回后重新授权且旧 token 失效/重新确认 |
| 6. 29 FPS 等非法或直接构造规格执行层拒绝 | 真机 `illegalFrameRateOutsideFrozenPresetsRejectedAtExecutionLayer`（20/29/120 拒绝且不采环境、无副作用）；JVM `PrepareExportUseCaseTest`、`ExportAuthorizationEvaluatorTest`、既有 24/25 Custom 门禁与非法历史 FPS 测试 |
| 7. 合法 FPS 不回归 | JVM `acceptsFrozenFrameRatesAtPlanPreparation`（24/25/30/50/60）；既有 499 项回归；真机真实导出成功 |
| 8. 同规格能力失效后顶栏/生成按钮不可执行 | JVM `registryInvalidationMarksPublishedCapabilityUnusableAndRequeues`、`environmentInvalidationMarksPublishedCapabilityUnusableAndRequeues`（失效立即 `capabilityPermitsExport=false`、loading/policy=null 并重查）；UI/工作区真机回归通过 |
| 9. 多消费者、ABA、乱序、作用域失效回归 | 既有协调器多消费者/乱序/ABA/取消/releaseScope 全通过；新增 `anotherConsumerAdvancingGlobalTokenDoesNotInvalidatePublishedCapability`、Tracker 作用域令牌断言；Hilt 注入断言改为消费者自身 `isCurrent(token)` |
| 10. 拒绝执行时不启动服务/不创建任务/不遗留资源 | 真机 `ExportCoordinatorGateTest` 全部拒绝用例断言无服务、无 journal、无 Working、无租约/临时文件；`tokenInvalidBeforeAcceptanceReleasesLeaseAndDoesNotStartService` 验证接受前令牌失效释放租约、不写日志不启动服务 |

## 4. 本次变更与 Git Diff

- 分支 `main`；HEAD `be24497d8e549a4ffccb83464dc4999aabe14859`（未 commit/push/merge）。
- `git diff --stat -- app`：**19 files changed, 822 insertions(+), 113 deletions(-)**；未跟踪新增 `domain/policy/ExportWarningAuthority.kt` 与 `evidence/review-fix-01`～`11`。
- `git diff --check`：无输出。
- 实际修改文件清单见 `01-implementation-report.md` 审核修复章节 §4。
- 未修改：`ExportPolicyResolver` 冻结矩阵、Registry 稳定序列化/黄金向量、Media3/Legacy/FFmpeg/GL/生产编码器、编码器选择、音视频同步、纯弹幕回退、Gradle/Manifest/applicationId/签名配置。

## 5. 未验证事项（本次修复）

1. API 28 真机（N07）与其它设备矩阵仍 NOT TESTED（本轮仅 NOH-AN00）。
2. `ExportCoordinatorEngineTest` 其余长用例（取消超时、通知进度、熄屏、重复提交、资源循环、进程中断恢复）本轮未执行，仅定向回归 2 个方法。
3. 警告弹窗的 Compose 视觉/交互未单独断言；确认/取消/失效逻辑由 ViewModel JVM 测试与 Coordinator 真机门禁测试覆盖，UI 回归使用既有工作区/能力界面测试。
4. 非法历史 FPS 的长期恢复策略、`QueryFailed/NotQueried + Matched` 等继续 PENDING，未裁决。
5. 并发结论基于确定性 JVM 测试、实际多线程测试与同步令牌/绑定校验，不声称形式化证明。

---

# 复核问题修复验证（第二轮，基线 a5af4ac）

- 复核基线：`HEAD = a5af4ac82e557890dfa8ab5a8e4bd7fb9d2eaeef`（与 origin/main 一致；被审修复提交 `bfc40d8`）。
- 结论：复核 P1/P2/P3 问题已修复并补充确定性测试；JVM **517/517**、构建与 Lint 通过；NOH-AN00 真机 7 轮 30 次执行全部通过。

## 1. 构建与静态检查

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | BUILD SUCCESSFUL；**517** 项，0 失败 0 错误 0 跳过（上一轮 510 + 新增 7） |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| `./gradlew :app:lintDebug` | BUILD SUCCESSFUL；111 既有 warning，0 error |

## 2. 第二轮新增/恢复的测试

- 新增 `domain/policy/ExportWarningAuthorityTest`（2）：令牌计划+授权上下文绑定/一次消费/变化失效/撤销与 `activeCount`。
- 新增 `EditorViewModelTest`（5）：
  - `permissionLaunchFailureRevokesWarningConfirmation`（权限启动失败撤销确认令牌）
  - `storagePermissionDenialRevokesWarningConfirmation`（存储权限拒绝撤销确认令牌）
  - `snapshotChangeAfterWarningConfirmRevokesIssuedToken`（确认后快照失效撤销令牌）
  - `deniedAuthorizationAfterWarningConfirmRevokesIssuedToken`（确认签发后紧接授权被拒撤销令牌）
  - `exportEvaluatorEnvironmentInvalidationDoesNotDoubleInvalidateDuringAutoRefresh`（评估器失效后自动刷新不二次全局失效）
- 恢复精确断言：`supersededGateRequestDoesNotAuthorizeExport` 使用一次性 `gateNext` 控制自动刷新，断言 `assertEquals(1, declaration.requests.size)`（完成前后均为 1），不再使用 `isNotEmpty()` 弱化。
- 真机新增 `ExportCoordinatorGateTest` 用例（3）：
  - `consumedWarningTokenDuringJournalWriteRejectsAndRollsBackJournal`（日志写入后、接受前警告令牌被消费 → 拒绝、回滚日志、无服务/Working、令牌不残留）
  - `capabilityInvalidatedDuringJournalWriteRejectsRollsBackAndReleasesLease`（日志写入后能力失效 → 拒绝、回滚日志、归还租约）
  - `cancellingWhileWaitingForExportLockReleasesAcquiredLease`（已获取租约等待导出锁时取消 → 归还租约、不启动服务）

## 3. 真机定向验证证据（NOH-AN00 / Android 12 / API 31）

| 轮次（`evidence/`） | 测试/目标 | 用例 | 结果 |
|---|---|---:|---|
| `review-round2-01-export-gate/` | `ExportCoordinatorGateTest`（共 14 项，含 3 项新增） | 14 | PASS |
| `review-round2-02-engine-reject/` | `ExportCoordinatorEngineTest#compositionSubmitRejectsUnavailableAssetAtEarliestStage` | 1 | PASS |
| `review-round2-03-engine-export/` | `ExportCoordinatorEngineTest#legacyEngineCompletesFullExport` | 1 | PASS |
| `review-round2-04-hilt-injection/` | `CapabilityHiltInjectionTest` | 2 | PASS |
| `review-round2-05-frame-rate-persistence/` | `ProjectFrameRateViewModelPersistenceTest` | 4 | PASS |
| `review-round2-06-editor-workspace/` | `EditorWorkspaceScreenTest` | 6 | PASS |
| `review-round2-07-editor-capability-ui/` | `EditorCapabilityUiTest` | 2 | PASS |

合计 7 轮、**30** 次用例执行，0 失败；XML 与 logcat 已脱敏为 `REDACTED_DEVICE`，未覆盖既有证据目录。（说明：首轮执行 GateTest 时因旧测试夹具占锁死锁超时，未归档；已修正测试并完整通过 14 项后归档。）

## 4. 复核问题逐项关闭

| 复核发现 | 结果 | 证据 |
|---|---|---|
| P1 取消授权后执行层仍可能接受任务（TOCTOU） | PASS | `ExportCoordinator.submit` 在所有挂起准备完成后无挂起点重新校验能力令牌 + `consume` 警告令牌并检查结果 + 再次校验 + `ensureActive`；失败回滚日志/背景/租约；真机 3 个窗口用例 |
| P2 等待导出锁取消泄漏素材租约 | PASS | 外层 finally 覆盖 acquireLease 与 mutex 等待，清理 NonCancellable；`cancellingWhileWaitingForExportLockReleasesAcquiredLease` 验证 |
| P2 失败/权限路径未撤销旧确认令牌 | PASS | `activeConfirmationToken` + `clearPendingExport/failExport` 统一撤销；5 项新增 JVM 测试与 `activeCount` 断言 |
| P3 既有回归断言被弱化 | PASS | 恢复 `assertEquals(1, declaration.requests.size)` 精确断言并增加完成前后双重校验 |
| P2 重复失效误伤新签发授权 | PASS | 评估器/ViewModel 采集前记录 invalidation epoch，已全局失效时不再重复失效；监听刷新前清空旧环境基线；交叉时序测试断言 epoch 仅 +1 |
| C-R02 | 保持已关闭 | 本轮未改动冻结帧率校验逻辑，510 项既有回归 + 新增全部通过 |

## 5. 第二轮变更与 Git Diff

- 分支 `main`；HEAD `a5af4ac82e557890dfa8ab5a8e4bd7fb9d2eaeef`（未 commit/push/merge）。
- `git diff --stat -- app`：**7 files changed, 523 insertions(+), 139 deletions(-)**；未跟踪新增 `ExportWarningAuthorityTest.kt` 与 `evidence/review-round2-01`～`07`。
- `git diff --check`：无输出。
- 修改文件：`ExportCoordinator.kt`、`ExportJournal.kt`、`EditorViewModel.kt`、`ExportAuthorizationEvaluator.kt`、`ExportWarningAuthority.kt`、`EditorViewModelTest.kt`、`ExportCoordinatorGateTest.kt`、新增 `ExportWarningAuthorityTest.kt`。
- 未修改：`ExportPolicyResolver` 冻结矩阵、Registry 序列化/黄金向量、Media3/Legacy/FFmpeg/GL/生产编码器、编码器选择、音视频同步、纯弹幕回退、Gradle/Manifest/applicationId/签名配置。

## 6. 第二轮未验证事项

1. API 28 真机（N07）与其它设备矩阵仍 NOT TESTED。
2. `ExportCoordinatorEngineTest` 其余长用例（取消超时、通知进度、熄屏、重复提交、资源循环、进程中断恢复）本轮未执行。
3. 警告弹窗视觉未单独 Compose 断言；确认/取消/撤销/失效逻辑由 JVM + 真机 Coordinator 门禁测试覆盖。
4. 非法历史 FPS 长期恢复策略、`QueryFailed/NotQueried + Matched` 等仍保持 PENDING。

---

# C-R04 定向修复验证

- 修复基线：`main @ 36947f636d4b15e0600c8154ef8adacae975da36`（当前 HEAD 不变；未 commit/push/merge）。
- 结论：C-R04 的共享 Journal 回滚并发窗口与租约所有权转移问题已修复；JVM 517/517、构建与 Lint 通过；NOH-AN00 真机 GateTest 17/17 与合法导出回归通过。

## 1. 验证命令与结果

| 命令/测试 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | BUILD SUCCESSFUL；**517** 项，0 失败 0 错误 0 跳过（保留全部现有 JVM 测试） |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| `./gradlew :app:lintDebug` | BUILD SUCCESSFUL；111 既有 warning，0 error |
| 真机 `ExportCoordinatorGateTest` | **17/17 PASS**（原 14 项 + 新增 3 项） |
| 真机合法导出回归 `ExportCoordinatorEngineTest#legacyEngineCompletesFullExport` | **1/1 PASS** |
| 真机素材拒绝回归 `ExportCoordinatorEngineTest#compositionSubmitRejectsUnavailableAssetAtEarliestStage` | **1/1 PASS** |

## 2. 新增真机测试证据

| 轮次（`evidence/`） | 用例 | 结果 |
|---|---|---|
| `review-round3-01-export-gate/` | `failedRollbackDoesNotDeleteConcurrentTaskJournalWithoutPrevious`、`failedRollbackRestoresPreviousJournalWithoutOverwritingConcurrentTask`、`cancellingDuringLeaseAcquisitionReleasesOwnershipOnceReturned` 等全部 GateTest | 17 PASS |
| `review-round3-02-engine-export/` | `ExportCoordinatorEngineTest#legacyEngineCompletesFullExport` | 1 PASS |
| `review-round3-03-engine-reject/` | `ExportCoordinatorEngineTest#compositionSubmitRejectsUnavailableAssetAtEarliestStage` | 1 PASS |

合计 3 轮 19 次用例执行，0 失败；XML 与 logcat 设备序列号已脱敏为 `REDACTED_DEVICE`，未覆盖既有证据。

## 3. 覆盖对照

| 要求 | 证据 |
|---|---|
| A 写 Journal → A 授权失效失败清理 → B 提交合法任务 → A 完成回滚 → 验证 B Journal ID/内容正确、仅 B 启动服务、A 资源释放 | 真机 `failedRollbackDoesNotDeleteConcurrentTaskJournalWithoutPrevious`（无旧 Journal）与 `failedRollbackRestoresPreviousJournalWithoutOverwritingConcurrentTask`（有旧 Journal） |
| 不存在旧 Journal 的情况 | 无旧 Journal 并发测试：B 写入前 Journal 为空；最终为 B 的记录 |
| 存在旧 Journal 的情况 | 有旧 Journal 并发测试：B 写入前 Journal 恢复为 `old-record`；最终为 B 的记录 |
| 获取素材租约期间取消 | 真机 `cancellingDuringLeaseAcquisitionReleasesOwnershipOnceReturned` |
| 等待导出锁期间取消 | 真机 `cancellingWhileWaitingForExportLockReleasesAcquiredLease`（保留并通过） |
| 已有警告确认与能力失效回归 | GateTest 原有用例（令牌消费/撤销/环境/Registry 变化/接受前失效）全部通过；Engine 合法导出与素材拒绝回归通过 |

## 4. 本次 Git Diff 统计

- 分支 `main`；HEAD `36947f636d4b15e0600c8154ef8adacae975da36`（未 commit/push/merge）。
- `git diff --stat -- app`：**2 files changed, 266 insertions(+), 71 deletions(-)**（`ExportCoordinator.kt`、`ExportCoordinatorGateTest.kt`）。
- `git diff --check`：无输出。
- 未跟踪新增：`evidence/review-round3-01`～`03`；未修改冻结策略矩阵、Registry、媒体编码引擎、警告确认体系。

## 5. 未验证事项

1. API 28 真机与其它设备矩阵仍 NOT TESTED。
2. `ExportCoordinatorEngineTest` 其余长用例（取消超时、通知进度、熄屏、重复提交、资源循环、进程中断恢复）本轮未执行。
3. 警告弹窗视觉未单独 Compose 断言；本轮未改动其逻辑。
4. 非法历史 FPS 长期恢复策略、`QueryFailed/NotQueried + Matched` 等仍保持 PENDING。

---

# C-R04 复验补丁验证（环境采集失效竞态）

- 基线：`HEAD = a57a984115bd373366bcaad170e880f1db705062`（当前 HEAD 不变；未 commit/push/merge）。
- 结论：采集期间全局失效竞态已修复；JVM 519/519、构建与 Lint 通过；NOH-AN00 真机受影响回归全部通过。

## 1. 结果

| 项目 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | BUILD SUCCESSFUL；**519** 项，0 失败 0 错误 0 跳过（保留 517 + 新增 2） |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| `./gradlew :app:lintDebug` | BUILD SUCCESSFUL；111 既有 warning，0 error |
| NOH-AN00 真机 `ExportCoordinatorGateTest` | 17/17 PASS（`evidence/review-round4-01-export-gate/`） |
| NOH-AN00 `ExportCoordinatorEngineTest#legacyEngineCompletesFullExport` | 1/1 PASS（`review-round4-02-engine-export/`） |
| NOH-AN00 `CapabilityHiltInjectionTest` | 2/2 PASS（`review-round4-03-hilt-injection/`） |
| NOH-AN00 `ProjectFrameRateViewModelPersistenceTest` | 4/4 PASS（`review-round4-04-frame-rate-persistence/`） |
| NOH-AN00 `EditorWorkspaceScreenTest` | 6/6 PASS（`review-round4-05-editor-workspace/`） |

真机合计 5 轮 30 次执行全部通过；XML/logcat 设备序列号脱敏为 `REDACTED_DEVICE`，未覆盖既有证据。

## 2. 新增确定性测试

- `ExportAuthorizationEvaluatorTest.epochChangeDuringCollectDiscardsStaleEnvironmentAndDenies`：
  - Registry 对旧环境为 Allow；`collect()` 内部调用 `invalidateEnvironment()` 并返回失效前环境；
  - 断言结果必须为 `Denied("设备能力策略已过期，请重试")`，绝不签出 `Authorized`；collect 调用 1 次（直接拒绝）。
- `EditorCapabilityViewModelTest.environmentInvalidationDuringRefreshCollectDiscardsStaleSnapshotAndRequeries`：
  - 初始 Allow 能力已发布；刷新采集期间 `collect` 内部触发全局失效并返回旧环境，下一次采集返回新环境；
  - 断言丢弃旧快照并重新采集（collect 调用 +2），最终发布新环境的 Block 策略、`capabilityPermitsExport=false`，不重新发布旧环境 Allow。

## 3. 变更与 Git Diff

- 分支 `main`；HEAD `a57a984115bd373366bcaad170e880f1db705062`（未 commit/push/merge）。
- `git diff --stat -- app`：4 files changed, 154 insertions(+), 14 deletions(-)（`ExportAuthorizationEvaluator.kt`、`EditorViewModel.kt`、`ExportAuthorizationEvaluatorTest.kt`、`EditorCapabilityViewModelTest.kt`）。
- `git diff --check`：无输出。
- 未跟踪新增：`evidence/review-round4-01`～`05`。
- 未修改冻结策略矩阵、正式 Registry、媒体编码引擎、警告确认体系与 B-03/B-04 范围。

## 4. 未验证事项

1. API 28 真机与其它设备矩阵仍 NOT TESTED。
2. `ExportCoordinatorEngineTest` 其余长用例本轮未执行。
3. 警告弹窗视觉未单独 Compose 断言；本轮未改动其逻辑。
4. 非法历史 FPS 长期恢复策略、`QueryFailed/NotQueried + Matched` 等仍保持 PENDING。
