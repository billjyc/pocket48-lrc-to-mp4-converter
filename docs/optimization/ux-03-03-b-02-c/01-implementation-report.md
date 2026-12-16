# UX-03-03-B-02-C 实施报告

- 任务：UX-03-03-B-02-C（业务门禁与执行前校验）。
- 开工基线：`main @ db54310a4a2a29581cd4c618e8b1ff6a0e95204e`（工作区干净；B-02-B 复验结论 PASS WITH NOTES）。
- 契约依据：`docs/optimization/ux-03-03-b/06-r2.1.1-errata-rev2.2.md`（Rev.2.2 Final Patch 3）、已批准 Registry 稳定序列化规范、R2.1.1 未被补丁覆盖条款、B-02-B 最新实施/验收报告。
- 结论：本阶段范围已完成；JVM 499/499、assembleDebug、assembleDebugAndroidTest、lintDebug（111 既有 warning、0 error）通过；真机 NOH-AN00 定向测试（16 轮、53 次用例执行）全部通过并逐轮归档，详见 `02-test-and-acceptance-report.md`。

## 1. 实施目标与范围

1. 顶栏导出状态与业务门禁的一致性：UI 启用条件同时校验策略、请求上下文与当前项目/规格/模式一致性，以及项目帧率授权边界。
2. `EditorViewModel` 的 `Generate` 独立业务校验：不依赖 UI 按钮；直接调用 `Generate` 也必须经过独立能力/策略校验。
3. 处理 `Allow / AllowWithWarning / Block / ResolveThenDecide / PendingDecision` 的执行边界：仅 Allow 与 AllowWithWarning 可执行；AllowWithWarning 需用户显式确认；其余一律拒绝。
4. 权限等待、警告确认、项目切换、规格切换、模式变化期间的导出快照一致性校验。
5. `ExportCoordinator` 实际执行前独立能力与策略校验：直接调用 `ExportRepository.submit` / `ExportCoordinator.submit` 也无法绕过。
6. 关闭 B-02-B 遗留的消费者作用域生命周期与旧结果使用风险（作用域释放 + 快照/令牌校验）。
7. 明确非法历史 FPS 的安全恢复与导出授权边界：兼容回落不视为导出许可，不写回、不迁移。
8. 所有导出入口无法绕过 Unsupported 前置硬禁止、24/25 FPS 门禁与完整策略矩阵。

## 2. 实际实现

### 2.1 共用策略门禁（复用 ExportPolicyResolver，无第二套矩阵）

- 新增 `domain/policy/ExportPolicyGate.kt`：
  - `permitsExecution(policy)`：仅 `Resolved(Allow)` 与 `Resolved(AllowWithWarning)` 允许进入实际执行；`Block`、`ResolveThenDecide`、`PendingDecision`、未解析（null）均拒绝；
  - `requiresWarning(policy)`：仅 `Resolved(AllowWithWarning)` 需要警告确认；
  - `denialMessage(...)`：按 Unsupported 前置硬禁止 → 环境状态 → 24/25 FPS 门禁 → 通用拒绝/待决给出明确提示，不重复实现矩阵。
- `CapabilityPresentation.editorCapabilityPermitsExport` 改为复用 `ExportPolicyGate.permitsExecution`，保证 UI 与业务门禁解释一致。
- 冻结的 `ExportPolicyResolver` 规则、`CapabilityQueryResult`/`CapabilityState`/`VerifiedMatchResult`/`ExportPolicyResolution` 模型与 Registry 序列化均未修改。

### 2.2 独立能力与策略校验器

- 新增 `domain/policy/ExportAuthorizationEvaluator.kt`（`ExportAuthorization.Authorized / Denied`）：
  - 每次评估重新调用 `DeviceEnvironmentCollector.collect()` 采集当前设备环境，并读取 `CapabilityQueryCoordinator.currentRegistryVersion()` 当前 Registry 快照；
  - 检测环境变化 → `invalidateEnvironment()`（两层缓存失效）；检测 RegistryVersion 变化 → `invalidateRegistryVersion()`（仅验证层失效）；
  - 通过既有 `CapabilityQueryCoordinator.resolve(...)`（复用两层缓存、VerifiedRecordLookup、ExportPolicyResolver）得到最新决议；`Superseded` 或发布前令牌不再有效均返回 `Denied("设备能力策略已过期，请重试")`；
  - 基于 `SpecCategoryClassifier` 精确使用 `width/height/fps/mode` 与 `ExportPolicyGate` 判定授权及是否需警告；
  - 按消费者 `scope` 使用独立请求令牌，旧环境/旧 Registry/旧请求结果不能授权当前导出。

### 2.3 EditorViewModel Generate 与执行边界

- `EditorViewModel.kt`（L852–L1050）将导出流程改为显式快照 + 状态机：
  - `ExportSnapshot` 固化 `projectId / spec(width,height,fps) / mode / style / exportRange / output / timeline / video / sourceName / frameRateAuthorized / warningConfirmed`；
  - `requestExport(permission)`：独立校验结构可用性、`frameRateAuthorizedForExport` 与 `exportInProgress`；直接调用 `Generate` 也进入完整校验，不依赖 UI 按钮；
  - `advanceExport(snapshot, permission)`：调用 `ExportAuthorizationEvaluator.authorize`；每次恢复/确认后都重新采集环境与解析策略；
    - `Block` / `ResolveThenDecide` / `PendingDecision` / 过期未解析 → `Denied`，写入 `exportError`，不创建计划、不申请权限、不提交、不写日志、不启动服务；
    - `Allow` → 无需警告，按需请求权限或提交；
    - `AllowWithWarning` 且尚未确认 → `state.pendingExportWarning = true`，等待用户确认或取消；
  - `confirmExportWarning()`：确认前校验快照仍与当前状态一致并重新授权（策略可能已变化）；确认后按需进入权限等待或提交；
  - `dismissExportWarning()`：清除警告等待状态，不提交、不请求权限；
  - `onPermissionReturned`：权限返回时再次校验快照一致性并重新授权；权限等待期间项目/规格/FPS/模式/样式/区间/输出设置/时间线/素材发生变化则拒绝旧快照并给出“项目或导出设置已变更，请重新导出”；
  - `submitSnapshot`：从同一快照构建计划，构建前后再次校验快照一致性；`PrepareExportUseCase` 接收 `frameRateFps` 与 `frameRateAuthorized`；
  - 异常保护：授权过程异常转换为 `exportError`，不崩溃、不遗留提交中状态；
  - `exportInProgress` 纳入 `pendingExportWarning`，警告等待/权限等待/提交中均阻止重复 Generate 与项目切换/导入。
- `EditorUiState.kt`：
  - 新增 `pendingExportWarning`；
  - `frameRateAuthorizedForExport`：合法显式 FPS 与未初始化（沿用既有兼容路径）可授权；类型非法/业务非法的历史 FPS 即使回落也不得获得导出许可；
  - `capabilityAppliesToCurrentState`：能力结果必须携带匹配当前 `projectId / outputSpec / effectiveExportMode` 的不可变 `request` 上下文，否则 UI 不启用导出；
  - `capabilityPermitsExport = frameRateAuthorizedForExport && capabilityAppliesToCurrentState && editorCapabilityPermitsExport(capability)`。
- UI（不新增 B-03 浮层、不重做页面）：
  - `EditorScreen.kt` 在 `state.pendingExportWarning` 时复用现有 AlertDialog 风格显示警告确认/取消，分别派发 `ConfirmExportWarning` / `DismissExportWarning`；
  - `PreviewScreen.kt` 底部生成按钮同样使用 `state.capabilityPermitsExport`；
  - 新增 3 条警告文案资源（`phase8_export_warning_title/message/continue`）。
- 新建入口/历史策略/24/25/FPS/模式：
  - 策略矩阵全部由 `ExportPolicyResolver` 产出；`Block` 覆盖 Unsupported 前置硬禁止、环境 Pending/Incomplete、标准预设 Supported 未验证、QueryFailed+Matched/NotQueried+Matched/Ambiguous 的 `PendingDecision` 等；
  - `AllowWithWarning` 覆盖 QueryFailed+NotMatched（D-007/D-019）、历史/自定义 Supported 未验证（PD-6）等，但必须经用户确认且经过执行前再校验；
  - 24/25 FPS：仅在对应规格存在匹配 VERIFIED 记录时通过门禁，仍需进入通用矩阵；`Custom` 入口不绕过；
  - 非 Ready 环境 `Pending` + `Unsupported` → `Block`，优先于 `ResolveThenDecide`。

### 2.4 ExportCoordinator 执行前独立校验

- `ExportCoordinator.kt`（L49–L140）：
  - 构造注入现有 `DeviceEnvironmentCollector`、`DeclarationCapabilityQuery`、`CapabilityQueryCoordinator`（沿用正式 Hilt 单例与 Registry 数据源），使用独立消费者 scope 构造 `ExportAuthorizationEvaluator`；
  - `submit(plan, startService)` 第一行校验 `plan.frameRateAuthorized`；随后以 `OutputSpec(plan.style.width, height, plan.frameRateFps)` 与 `plan.mode` 执行独立策略授权；
  - `Denied` / 过期结果直接抛出明确错误，发生在 `restore()`、素材租约、导出日志写入、临时文件/背景图复制、任务创建与 `startService` 之前 → 不启动编码、不发布产物、不泄漏素材租约/背景图/临时文件；
  - 校验通过后到接受任务前再次检查 `capabilityCoordinator.isCurrent(token)`，令牌过期则释放租约并拒绝，不写任务；
  - `AllowWithWarning` 在 Coordinator 层允许执行（用户警告确认由 UI/ViewModel 在提交前完成）；`Allow` 允许执行；其他全部拒绝。
- `PrepareExportUseCase.kt` / `ExportPlan.kt`：Plan 增加 `frameRateAuthorized: Boolean = true`，UseCase 拒绝 `frameRateAuthorized = false`（“项目保存的输出帧率无效，请重新选择帧率后再导出”），非法历史 FPS 的回落值不会生成可提交计划。
- 未修改编码引擎（Legacy/Media3）、Media3/FFmpeg/GL、编码器选择、音视频同步、纯弹幕回退与相册发布实现。

### 2.5 消费者作用域生命周期与旧结果风险（B-02-B 遗留）

- `RequestGenerationTracker.kt`：新增 `releaseScope(scope)`，移除该消费者最新令牌与追踪记录，使其在途令牌立即失效；不同消费者作用域仍互不失效；`invalidate()` 仍全局失效。
- `CapabilityQueryCoordinator.kt`：新增 `releaseScope(scope)` 透传给追踪器。
- `EditorViewModel.kt`：`capabilityScope`（UI 能力刷新）与 `exportGateScope`（导出前校验）为独立消费者作用域；`onCleared()` 释放两个作用域，避免 ViewModel 生命周期结束后残留追踪记录或在途旧结果。
- 结果接收校验覆盖：当前项目、请求代际、`OutputSpec`、`ExportMode`、业务/帧率授权状态与协调器令牌；`Superseded` 不视为成功；未解析/过期策略不展示为允许执行。
- 保留两层缓存 Key 结构与冻结 Registry 契约不变。

## 3. 修改文件清单

### 新增生产文件（未跟踪）

- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/policy/ExportPolicyGate.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/policy/ExportAuthorizationEvaluator.kt`

### 修改生产文件

- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportCoordinator.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/cache/CapabilityQueryCoordinator.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/cache/RequestGenerationTracker.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/ExportPlan.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/usecase/PrepareExportUseCase.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/CapabilityPresentation.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorScreen.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorUiState.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModel.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/PreviewScreen.kt`
- `app/src/main/res/values/phase8_strings.xml`

### 新增测试（未跟踪）

- `app/src/test/java/com/pockt48/lrc_to_cc_video/domain/policy/ExportPolicyGateTest.kt`
- `app/src/test/java/com/pockt48/lrc_to_cc_video/domain/policy/ExportAuthorizationEvaluatorTest.kt`
- `app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorUiStateCapabilityGateTest.kt`
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/ExportCoordinatorGateTest.kt`

### 修改测试

- `app/src/test/java/com/pockt48/lrc_to_cc_video/domain/cache/CapabilityQueryCoordinatorTest.kt`
- `app/src/test/java/com/pockt48/lrc_to_cc_video/domain/cache/RequestGenerationTrackerTest.kt`
- `app/src/test/java/com/pockt48/lrc_to_cc_video/domain/usecase/PrepareExportUseCaseTest.kt`
- `app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModelTest.kt`
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/ExportCoordinatorEngineTest.kt`（构造器补充正式能力依赖；longPlan 使用自定义尺寸以符合新门禁）
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorCapabilityUiTest.kt`（能力夹具补齐 request 上下文）
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreenTest.kt`（能力夹具补齐 request 上下文；规格变化时同步更新夹具）

### 证据

- `docs/optimization/ux-03-03-b-02-c/evidence/01-*` ～ `16-*`（每轮 XML + logcat，设备序列号已脱敏为 `REDACTED_DEVICE`，未覆盖任何已有轮次）。

## 4. 冻结契约符合性

| 契约/要求 | 实施证据 |
|---|---|
| 复用 `CapabilityQueryCoordinator`、`ExportPolicyResolver`、正式 Registry | `ExportAuthorizationEvaluator` 仅调用既有 coordinator/declaration query；UI 与业务共用 `ExportPolicyGate` |
| 不修改冻结策略矩阵与序列化规范 | `ExportPolicyResolver`、Registry 序列化/金色向量/Registry 数据源未改；Registry 跨平台 5/5 真机通过 |
| Unsupported 前置硬禁止优先于环境与匹配状态 | `ExportPolicyResolver` 顺序未改；`ExportPolicyGate.denialMessage` 先判 Unsupported；评估器与 Coordinator 均走 resolver |
| 24/25 FPS 硬门禁；Custom 不绕过 | 评估器/ViewModel/Coordinator 统一以精确 spec fps 判定；测试覆盖 24/25 未匹配拒绝、已匹配通过 |
| PendingDecision 不可执行、未解析/过期不可执行 | `ExportPolicyGate.permitsExecution` 仅 Allow/AllowWithWarning；`Superseded`/过期令牌/未解析均拒绝 |
| AllowWithWarning 警告确认与取消 | `pendingExportWarning` 状态 + `ConfirmExportWarning`/`DismissExportWarning`；确认前再校验，取消不提交 |
| 权限等待/警告确认期间快照一致性 | `ExportSnapshot` + `isSnapshotCurrent`（项目、spec、mode、style、range、output、timeline、video、sourceName、帧率授权）；权限返回/警告确认重新校验与授权 |
| ExportCoordinator 独立执行前校验 | `ExportCoordinator.submit` 先校验帧率授权与策略；拒绝发生在日志/租约/临时文件/服务启动之前；接受前再次校验令牌 |
| 非法历史 FPS 边界 | `frameRateAuthorizedForExport` + `ExportPlan.frameRateAuthorized` + `PrepareExportUseCase` 拒绝；回落不视为导出许可，不写回、不迁移 |
| 消费者作用域生命周期与旧结果 | `releaseScope` + ViewModel `onCleared` 释放；旧请求/ABA/乱序/环境/Registry 变化不授权当前导出 |
| 不提前实现 B-03/B-04/B-02.5/B-05 | 未新增输出规格浮层、未实现编码器捕获/产物验证/编码认证；正式 Registry 仍为空快照 |
| 不修改生产编码引擎/编码器选择/音视频同步/纯弹幕回退 | 相关文件未修改 |

## 5. 保留的 PENDING / UNCONFIRMED / 未验证

- PENDING（未裁决）：PD-1 后续（旧项目 FPS 迁移、新项目默认 FPS、设置页默认 FPS 保留与否）；业务非法/类型非法历史 FPS 的长期恢复策略（当前保留原值+诊断并安全回落但不授权导出）；`QueryFailed/NotQueried + Matched` 的最终产品策略（保持 `PendingDecision`）；CFR/VFR 容差、Bootstrap 交互、EncoderIdentity 扩展、Ambiguous 人工裁决流程等。
- UNCONFIRMED：保持既有清单（真机编码器身份/选择保证、FFmpeg 完整解码行为、Mp4Probe VFR 可靠性、pipelineVersion 影响范围、其他 Android 版本 org.json 装箱等）。
- NOT TESTED：API 28 真机（N07）；其他设备矩阵；完整 `ExportCoordinatorEngineTest` 长用例套件（本轮仅定向执行两个方法）；警告弹窗视觉未单独 Compose 仪器化断言（ViewModel 确认/取消行为与工作区 UI 回归已测）。

## 6. Git 审核证据

### 6.1 开工基线

```text
$ git branch --show-current
main
$ git rev-parse HEAD
db54310a4a2a29581cd4c618e8b1ff6a0e95204e
$ git status --short
（空，工作区干净）
$ git diff --stat
（空）
$ git diff --check
（空）
```

### 6.2 当前状态（未 commit/push/merge）

- 分支：`main`；当前 HEAD 仍为 `db54310a4a2a29581cd4c618e8b1ff6a0e95204e`。
- `git diff --check`：无输出。
- `git diff --stat -- app`：

```text
 .../data/export/ExportCoordinatorEngineTest.kt     |  15 +-
 .../ui/editor/EditorCapabilityUiTest.kt            |   4 +
 .../ui/editor/EditorWorkspaceScreenTest.kt         |  17 +-
 .../data/export/ExportCoordinator.kt               |  32 ++
 .../domain/cache/CapabilityQueryCoordinator.kt     |   5 +
 .../domain/cache/RequestGenerationTracker.kt       |   7 +
 .../lrc_to_cc_video/domain/model/ExportPlan.kt     |   2 +
 .../domain/usecase/PrepareExportUseCase.kt         |   4 +
 .../ui/editor/CapabilityPresentation.kt            |  10 +-
 .../lrc_to_cc_video/ui/editor/EditorScreen.kt      |  17 +
 .../lrc_to_cc_video/ui/editor/EditorUiState.kt     |  30 +-
 .../lrc_to_cc_video/ui/editor/EditorViewModel.kt   | 283 +++++++++--
 .../lrc_to_cc_video/ui/editor/PreviewScreen.kt     |   2 +-
 app/src/main/res/values/phase8_strings.xml         |   3 +
 .../domain/cache/CapabilityQueryCoordinatorTest.kt |  24 +
 .../domain/cache/RequestGenerationTrackerTest.kt   |  17 +
 .../domain/usecase/PrepareExportUseCaseTest.kt     |  13 +
 .../ui/editor/EditorViewModelTest.kt               | 519 ++++++++++++++++++++-
 18 files changed, 935 insertions(+), 69 deletions(-)
```

未跟踪新增完整清单：

```text
app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/ExportCoordinatorGateTest.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/domain/policy/ExportAuthorizationEvaluator.kt
app/src/main/java/com/pockt48/lrc_to_cc_video/domain/policy/ExportPolicyGate.kt
app/src/test/java/com/pockt48/lrc_to_cc_video/domain/policy/ExportAuthorizationEvaluatorTest.kt
app/src/test/java/com/pockt48/lrc_to_cc_video/domain/policy/ExportPolicyGateTest.kt
app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorUiStateCapabilityGateTest.kt
docs/optimization/ux-03-03-b-02-c/ （含两份报告与 evidence/01-16）
```

---

# 审核问题修复（C-R01～C-R03）

- 修复开工基线：`main @ be24497d8e549a4ffccb83464dc4999aabe14859`（工作区干净；未 commit/push/merge）。
- 修复范围：仅 B-02-C 阶段内验收修复；未修改冻结策略矩阵、Registry 序列化、生产编码引擎/编码器/音视频同步，未提前实施 B-02.5/B-03/B-04。

## 1. C-R01：警告确认与实际执行授权闭环

### 根因

1. `ExportPlan` 无警告确认凭据，`ExportCoordinator.submit` 丢弃 `Authorized.warningRequired`，AllowWithWarning 计划可直接提交绕过警告确认。
2. ViewModel 仅以布尔 `warningConfirmed=true` 表达确认，无法绑定快照/环境/Registry/策略，旧确认可被继续使用，也无法阻止 Allow 在执行前变为 AllowWithWarning。

### 修复结果

- 新增 `domain/policy/ExportWarningAuthority.kt`：
  - `ExportAuthorizationContext`：包含 device、EnvironmentResolution（含指纹）、RegistryVersion、policy、declaration、verifiedMatch；
  - `ExportExecutionBinding`：由 `ExportPlan` 内容（spec/mode/clip 区间/keepContext/frameRateAuthorized/style/timeline/folder/video/projectName）与授权上下文组成不可变绑定；
  - `ExportWarningAuthority`：进程内单例持有者，仅通过签发不可伪造 token，`matches(binding)` / `consume(binding)` / `revoke`，不提供布尔旁路。
- `ExportPlan` 新增 `warningConfirmationToken: String? = null`；`PrepareExportUseCase` 透传该令牌。
- `EditorViewModel`：
  - `ExportSnapshot` 以 `confirmationToken` 替代 `warningConfirmed` 布尔；
  - `advanceExport`：`warningRequired` 时基于当前授权上下文与快照重建计划，校验既有 token 与绑定完全一致；缺失/失效则撤销旧令牌并重新进入 `pendingExportWarning`；权限等待期间 Allow 变为 AllowWithWarning 时因无 token 重新要求确认；
  - `confirmExportWarning`：重新采集环境/读取 Registry 并授权；若策略仍需警告且授权上下文与用户看到的警告上下文不一致 → 旧确认失效并拒绝（“警告条件已变化，请重新导出”）；一致时由 `ExportWarningAuthority.issue` 签发绑定令牌后继续；变为 Allow 时按 Allow 路径继续；
  - 权限等待返回后重新授权：若环境/Registry/声明/策略变化导致绑定失效，撤销旧确认并重新进入警告确认，不自动执行；快照变化继续中止；
  - 提交失败/取消在 finally 撤销未消费令牌。
- `ExportCoordinator.submit`：
  - 每次执行前重新采集环境、读取 RegistryVersion 并授权；
  - `warningRequired` 时必须存在且匹配 `ExportWarningAuthority` 中与当前计划及最新授权上下文绑定的令牌；缺失、伪造、旧环境/旧 Registry/旧策略/旧计划令牌一律拒绝（“当前规格需要确认导出警告，请重新确认后再导出”/“警告确认已失效，请重新确认后再导出”）；
  - 接受任务前再次校验令牌与警告确认绑定，有效时在创建任务时消费令牌（单次使用）；直接调用 `submit` 无法绕过；
  - 保留合法 AllowWithWarning 路径（测试用生产授权评估器+警告确认持有者模拟确认后计划可正常执行）。

## 2. C-R02：执行层 FPS 独立校验

### 根因

`PrepareExportUseCase` 仅校验 `frameRateFps > 0`，`ExportAuthorizationEvaluator`/`ExportCoordinator` 未独立校验冻结集合；直接构造 Custom 规格 29fps 计划可进入执行层并被 AllowWithWarning 放行。

### 修复结果

- `PrepareExportUseCase`：`require(frameRateFps in OutputPresets.FRAME_RATES)`，并与 `frameRateAuthorized` 独立校验；冻结集合外（0/-1/20/29/120/Int 极值）拒绝，合法 24/25/30/50/60 无回归。
- `ExportAuthorizationEvaluator.authorize`：采集环境前独立校验 `spec.fps in OutputPresets.FRAME_RATES`，非法直接 Denied（“输出帧率无效，请重新选择帧率后再导出”）。
- `ExportCoordinator.submit`：在授权前独立校验 `plan.frameRateFps in OutputPresets.FRAME_RATES`，拒绝不触达环境采集/日志/租约/服务。
- 24/25 FPS 门禁仍由冻结 `ExportPolicyResolver` 执行，Custom 规格不能绕过；非法历史 FPS 的兼容回落继续由 `frameRateAuthorized=false` 拒绝导出；未修改草稿迁移与新项目默认 FPS 的 PENDING 决策。

## 3. C-R03：已发布能力结果的失效处理

### 根因

1. `CapabilityQueryCoordinator.invalidateEnvironment/invalidateRegistryVersion` 仅清理缓存与令牌，ViewModel 已发布的 `EditorCapabilityState` 仍保持旧策略与旧令牌，UI 可能在失效后继续显示可导出。
2. 部分测试/校验用全局 `currentToken()` 代替消费者自身令牌；导出任务接受前的临时资源失败路径不完整（`engines.read()` 等在 lease 保护 try 之外）。

### 修复结果

- `CapabilityQueryCoordinator`：新增 `invalidations: StateFlow<Long>`，在环境/Registry 全局失效时递增；令牌有效性继续由作用域感知 `isCurrent(token)` 判定；`currentToken()` 明确仅诊断用途，不再作为有效性判断。
- `EditorViewModel`：init 订阅 `invalidations`；若已发布能力结果 `requestToken != 0` 且 `!capabilityCoordinator.isCurrent(token)`，立即调用 `scheduleCapabilityRefresh(collectEnvironment = true)`，同步将 `capability` 重置为 `loading=true`/`policy=null`/无 request（`capabilityPermitsExport=false`），随后重新采集并发布新令牌结果；多消费者作用域隔离保持不变。
- Hilt/记录测试改为断言 `coordinator.isCurrent(capability.requestToken)`（消费者自身令牌），不再依赖全局 latest token。
- `ExportCoordinator.submit`：授权、警告确认、租约获取纳入统一 try/finally；令牌在接受前失效/警告确认失效/`engines.read()`/背景复制/日志写入任一失败均释放素材租约并删除可能已复制背景图；成功接受才消费令牌并置 `accepted=true`。
- ViewModel `onCleared` 已释放 `capabilityScope` / `exportGateScope`（承继 B-02-B）。

## 4. 本次实际修改文件

- 新增生产：`app/src/main/java/com/pockt48/lrc_to_cc_video/domain/policy/ExportWarningAuthority.kt`
- 修改生产：`ExportCoordinator.kt`、`ExportAuthorizationEvaluator.kt`、`ExportPlan.kt`、`PrepareExportUseCase.kt`、`CapabilityQueryCoordinator.kt`、`RequestGenerationTracker.kt`（注释说明）、`EditorViewModel.kt`、`CapabilityModule.kt`、`DebugExportEntryPoint.kt`
- 修改测试：`ExportCoordinatorGateTest.kt`、`ExportCoordinatorEngineTest.kt`、`CapabilityHiltInjectionTest.kt`、`ProjectFrameRateViewModelPersistenceTest.kt`、`EditorViewModelTest.kt`、`EditorCapabilityViewModelTest.kt`、`ExportAuthorizationEvaluatorTest.kt`、`PrepareExportUseCaseTest.kt`、`CapabilityQueryCoordinatorTest.kt`、`RequestGenerationTrackerTest.kt`
- 证据：`docs/optimization/ux-03-03-b-02-c/evidence/review-fix-01` ～ `review-fix-11`（逐轮 XML+logcat，设备序列号脱敏为 `REDACTED_DEVICE`，未覆盖任何已有轮次）
- 报告：更新本文件与 `02-test-and-acceptance-report.md`

## 5. 新增测试与回归结果

- JVM：**510/510 PASS**（B-02-C 基线 499 + 本次修复新增 11），0 失败 0 跳过。
- 新增 11 项 JVM 测试：
  - `PrepareExportUseCaseTest.rejectsFrameRateOutsideFrozenPresetsAtPlanPreparation`、`acceptsFrozenFrameRatesAtPlanPreparation`（2）
  - `ExportAuthorizationEvaluatorTest.illegalFrameRateIsRejectedBeforeEnvironmentCollection`（1）
  - `CapabilityQueryCoordinatorTest.invalidationEpochAdvancesOnEnvironmentAndRegistryInvalidation`（1）
  - `EditorCapabilityViewModelTest.registryInvalidationMarksPublishedCapabilityUnusableAndRequeues`、`environmentInvalidationMarksPublishedCapabilityUnusableAndRequeues`、`anotherConsumerAdvancingGlobalTokenDoesNotInvalidatePublishedCapability`（3）
  - `EditorViewModelTest.warningConfirmationExpiresWhenRegistryChangesDuringPermissionWait`、`warningConfirmationExpiresWhenEnvironmentChangesDuringPermissionWait`、`policyChangingFromAllowToAllowWithWarningDuringPermissionWaitRequiresConfirmation`、`changingAuthorizationContextWhileWarningPendingRejectsOldConfirmation`（4）
  - 补充/增强断言：既有 AllowWithWarning 确认用例断言计划携带非空确认令牌；`RequestGenerationTrackerTest` 断言自身令牌有效而全局 latest 不同；`supersededGateRequest` 适配失效联动后重新确认语义。
- 构建：`:app:testDebugUnitTest`、`:app:assembleDebug`、`:app:assembleDebugAndroidTest`、`:app:lintDebug` 全部 BUILD SUCCESSFUL；Lint 111 既有 warning、0 error。
- 详见验收报告修复章节。

## 6. 未验证事项（本次修复）

- API 28 真机（N07）、其它设备矩阵仍 NOT TESTED。
- `ExportCoordinatorEngineTest` 其余长用例（取消超时、通知、熄屏、资源循环等）未在本轮执行，仅回归 `compositionSubmitRejectsUnavailableAssetAtEarliestStage` 与 `legacyEngineCompletesFullExport`。
- 警告弹窗视觉仍未单独 Compose 断言；确认/取消/失效逻辑由 ViewModel JVM 测试与 Coordinator 真机门禁测试覆盖。
- 非法历史 FPS 长期恢复策略、`QueryFailed/NotQueried + Matched` 等继续 PENDING，未裁决。

## 7. 本次 Git Diff 统计

- 当前分支 `main`；HEAD 仍为 `be24497d8e549a4ffccb83464dc4999aabe14859`（未 commit/push/merge）。
- `git diff --stat -- app`：**19 files changed, 822 insertions(+), 113 deletions(-)**；未跟踪新增 `ExportWarningAuthority.kt`、`evidence/review-fix-01`～`11`。
- `git diff --check`：无输出。

---

# 复核问题修复（第二轮，基线 a5af4ac）

- 复核基线：`HEAD = a5af4ac82e557890dfa8ab5a8e4bd7fb9d2eaeef`（与 origin/main 一致；被审修复提交 `bfc40d8`；工作区干净）。
- 复核结论：FAIL；C-R02 已关闭；C-R01/C-R03 仍存在 P1/P2 缺口，并要求恢复被弱化的回归断言。

## 1. P1（C-R01/C-R03）：执行层接受任务前的 TOCTOU 与令牌消费

### 根因

`ExportCoordinator.submit` 在初步校验之后仍经过 `engines.read()`、背景图复制、`journal.write()` 等挂起点，恢复后直接发布 `Working` 并启动服务，未在最终窗口重新校验能力令牌/警告确认；`warningAuthority.consume(...)` 返回值被忽略。取消/失效/撤销确认仍可能启动导出或留下未回滚日志/资源。

### 修复结果（`ExportCoordinator.kt` L108–L236、`ExportJournal.kt` L74–L80）

- 外层 `try/finally` 从 `acquireLease` 前开始，统一覆盖租约获取、等待导出锁、准备、日志写入与任务接受；失败/取消在 `NonCancellable` 中归还租约、回滚日志、删除背景副本。
- 在全部可能挂起的准备工作（`engines.read()`、背景图复制、`journal.write()`）完成后、发布 `work`/`Working`/`startService` 之前，**无挂起点原子地**：
  1. 校验 `capabilityCoordinator.isCurrent(resolution.token)`；
  2. `warningAuthority.consume(confirmation, binding)` 并检查布尔结果；
  3. 再次校验能力令牌；
  4. `currentCoroutineContext().ensureActive()`；
  5. 才设置 `work`、`accepted=true`、发布 `Working` 并启动服务。
- 日志写入前保存原记录 `previousJournal`；未接受时恢复原记录（原为空则 `ExportJournal.clear()` 删除日志），随后恢复失败状态不再残留 active 记录。
- `ExportJournal` 变为可继承并新增 `clear()`，仅用于回滚与确定性测试验证；不改变生产读写格式与 Registry 序列化。

## 2. P2（C-R03）：等待导出锁/取消时的租约泄漏

### 修复结果

- `lease` 获取与 `mutex.withLock` 等待纳入同一外层 `try/finally`；`acquireLease` 使用 `NonCancellable + IO` 避免取得租约后因取消丢失引用；清理阶段使用 `NonCancellable`，确保协程取消时仍归还租约。
- `restore()` 增加 `restored` 快速路径（`@Volatile` + 双检锁），已恢复后不再阻塞于导出锁，使后续提交可到达“已取得租约等待锁”的窗口且不引入额外行为变化。

## 3. P2（C-R01）：失败/权限路径未撤销确认令牌

### 修复结果（`EditorViewModel.kt` L103、L502–L506、L860–L880、L966–L992、L1054、L1072–L1078、L1102、L1132、L1494）

- 新增 `activeConfirmationToken` 跟踪已签发但尚未消费/提交的确认令牌；`clearPendingExport()`/`failExport()` 同时撤销 pending 与 active 令牌并清空 `permissionToLaunch`。
- `PermissionLaunchFailed` 改为调用 `failExport(...)`，撤销令牌。
- `onPermissionReturned` 在权限拒绝/快照失效时先保留 `pendingPermission` 再 `failExport`，确保令牌可被撤销；成功路径保留令牌到提交层。
- `confirmExportWarning` 签发令牌后立即登记 active；随后 `advanceExport` 被拒/抛异常由 `failExport` 撤销；`advanceExport` 判定旧令牌失效时同步清理 active。
- `submitSnapshot` finally 撤销并清理 active；`dismissExportWarning` 与 `onCleared` 统一走 `clearPendingExport()`。
- `ExportWarningAuthority` 新增 `activeCount` 诊断字段用于断言令牌无残留。

## 4. P3：恢复被弱化的回归断言

- `EditorViewModelTest.supersededGateRequestDoesNotAuthorizeExport`：
  - `FakeEnvironmentCollector` 新增一次性 `gateNext`，精确控制 ViewModel 失效联动刷新停在环境采集，仅导出前校验发起手动查询；
  - 断言恢复为 `assertEquals(1, declaration.requests.size)`，并在完成后再次断言仍为 1，验证失效重查不产生多余门禁请求。

## 5. P2：重复失效误伤新签发授权

### 修复结果

- `EditorViewModel` 失效监听在重新刷新前清空 `collectedEnvironment` / `lastRegistryVersion`；`scheduleCapabilityRefresh` 在采集前记录 `coordinator.invalidations.value`，若采集期间已发生全局失效（epoch 变化）则不再重复调用 `invalidateEnvironment()/invalidateRegistryVersion()`。
- `ExportAuthorizationEvaluator` 同样在 `collect()` 前记录失效 epoch，避免发现环境变化后重复全局失效误伤其他消费者刚签发的新令牌。
- 新增 `exportEvaluatorEnvironmentInvalidationDoesNotDoubleInvalidateDuringAutoRefresh` 覆盖“评估器发现变化 → ViewModel 自动刷新”交叉时序，断言 epoch 仅递增 1。

## 6. 第二轮修改文件

- 生产：`ExportCoordinator.kt`、`ExportJournal.kt`、`EditorViewModel.kt`、`ExportAuthorizationEvaluator.kt`、`ExportWarningAuthority.kt`（新增 `activeCount`）
- 测试：`EditorViewModelTest.kt`、`ExportCoordinatorGateTest.kt`、新增 `domain/policy/ExportWarningAuthorityTest.kt`
- 证据：`docs/optimization/ux-03-03-b-02-c/evidence/review-round2-01`～`07`（设备序列号脱敏；未覆盖既有目录）

## 7. 第二轮测试结果

- JVM：**517/517 PASS**（上一轮 510 + 新增 7），0 失败 0 跳过。
  - 新增 `ExportWarningAuthorityTest`（2）：令牌绑定计划/授权上下文与一次消费；环境/Registry/计划变化不匹配与显式撤销。
  - 新增 `EditorViewModelTest`（5）：`permissionLaunchFailureRevokesWarningConfirmation`、`storagePermissionDenialRevokesWarningConfirmation`、`snapshotChangeAfterWarningConfirmRevokesIssuedToken`、`deniedAuthorizationAfterWarningConfirmRevokesIssuedToken`、`exportEvaluatorEnvironmentInvalidationDoesNotDoubleInvalidateDuringAutoRefresh`。
  - 恢复 `supersededGateRequestDoesNotAuthorizeExport` 精确请求数断言。
- 构建与 Lint：`:app:testDebugUnitTest`、`:app:assembleDebug`、`:app:assembleDebugAndroidTest`、`:app:lintDebug` 全部 BUILD SUCCESSFUL；Lint 111 既有 warning、0 error。
- 真机 NOH-AN00 定向测试：7 轮 **30** 次执行全部通过（详见验收报告第二轮章节）。

## 8. 第二轮 Git Diff 统计

- 分支 `main`；HEAD 仍为 `a5af4ac82e557890dfa8ab5a8e4bd7fb9d2eaeef`（未 commit/push/merge）。
- `git diff --stat -- app`：**7 files changed, 523 insertions(+), 139 deletions(-)**；未跟踪新增 `ExportWarningAuthorityTest.kt`、`evidence/review-round2-01`～`07`。
- `git diff --check`：无输出。
- 未修改冻结策略矩阵、Registry 序列化/黄金向量、Media3/Legacy/FFmpeg/生产编码器、编码器选择、音视频同步。

## 9. 第二轮未验证事项

- API 28 真机、其它设备矩阵仍 NOT TESTED。
- `ExportCoordinatorEngineTest` 其余长用例本轮仍未执行，仅定向回归 `compositionSubmitRejectsUnavailableAssetAtEarliestStage` 与 `legacyEngineCompletesFullExport`。
- 警告弹窗视觉未单独 Compose 断言；确认/取消/失效/撤销逻辑由 JVM + 真机 Coordinator 门禁测试覆盖。
- 非法历史 FPS 长期恢复策略、`QueryFailed/NotQueried + Matched` 等仍保持 PENDING。

---

# C-R04 定向修复

- 开工基线：`main @ 36947f636d4b15e0600c8154ef8adacae975da36`（工作区干净；未 commit/push/merge）。
- 范围：仅 C-R04；未重新实施/重构 C-R01～C-R03，未修改冻结策略矩阵、正式 Registry、媒体编码引擎、警告确认体系。

## 1. 根因

1. `ExportCoordinator.submit` 的 Journal 回滚位于 `mutex.withLock` 之外的 `finally`：任务 A 在校验窗口失败后释放导出锁，其回滚（`journal.clear()` / 恢复旧记录）可能与随后进入的任务 B 写入并发，覆盖或删除 B 的合法 Journal。
2. `acquireLease` 在 `withContext(IO)` 返回租约后由外层赋值；若 IO 返回期间协程被取消，返回值可能丢失导致租约所有权未登记而泄漏。

## 2. 修复结果（ExportCoordinator.kt L108–L236）

- 将日志读取（保存 `previousJournal`）、写入、失败回滚（恢复旧记录或 `clear()`）和背景图清理全部移入 `mutex.withLock` 内部的内层 `try/finally`：
  - 失败任务 A 的回滚与任务 B 的日志读取/写入/任务接受共享同一导出互斥，B 必须等待 A 回滚完成后才能写入，A 的回滚不会覆盖/删除 B 的 Journal；
  - 回滚仍保持原语义：存在旧 Journal 时恢复旧记录，不存在时清除；
  - 内层清理均使用 `NonCancellable`；外层 `finally` 继续负责未转移租约的释放，资源异常/取消路径不丢失。
- 租约所有权转移：
  - `withContext(NonCancellable) { lease = acquireLease(plan) }`，保证在 IO 返回后先于取消检查把租约写入持有变量；
  - 增加 `leaseTransferred` 标记：仅在任务被接受（`work` 已持有租约）时置为 true，否则外层 `finally` 在 `NonCancellable` 中释放；
  - 等待导出锁期间取消、等待 `acquireLease` IO 返回期间取消、最终校验失败等路径均释放租约。
- 保留 `restore()` 已恢复快速路径与第二轮接受前原子校验/警告令牌消费逻辑；未改变其他生产行为。

## 3. 新增测试（Android 真机 `ExportCoordinatorGateTest`）

在既有 14 项基础上新增 3 项（共 17 项）：

1. `failedRollbackDoesNotDeleteConcurrentTaskJournalWithoutPrevious`：不存在旧 Journal 时，A 写入 Journal → 授权失效进入失败清理（回滚清除被阻塞以确定并发窗口）→ B 提交合法 Composition 任务并等待导出锁 → A 完成清除回滚 → B 写入并接受；验证仅 B 启动服务、B 的 Journal ID/文件夹/active 状态正确、B 写入前 Journal 为空、A 租约已释放（`releaseCalls==1`），随后清理 B 租约。
2. `failedRollbackRestoresPreviousJournalWithoutOverwritingConcurrentTask`：存在旧 Journal（`old-record`）时同样并发交错；验证 A 回滚恢复旧记录而非覆盖 B、B 写入前读到旧记录、最终 Journal 为 B 的 ID/文件夹/active、仅 B 启动服务、A 租约释放。
3. `cancellingDuringLeaseAcquisitionReleasesOwnershipOnceReturned`：Composition 任务在 `assets.lease` IO 中悬挂时取消协程，释放 IO 返回租约后由清理路径接手归还；验证不启动服务、不写 Journal、无 Working 状态、`leaseCalls==1`/`releaseCalls==1`、无临时文件。

## 4. 验证结果

- JVM：`./gradlew :app:testDebugUnitTest` → **517/517 PASS**（保留现有 517 项，0 失败 0 跳过）。
- 构建：`:app:assembleDebug`、`:app:assembleDebugAndroidTest` BUILD SUCCESSFUL。
- Lint：`:app:lintDebug` BUILD SUCCESSFUL；111 既有 warning、0 error。
- NOH-AN00 真机（Android 12 / API 31）：
  - `ExportCoordinatorGateTest`：**17/17 PASS**（`evidence/review-round3-01-export-gate/`）
  - `ExportCoordinatorEngineTest#legacyEngineCompletesFullExport`：**1/1 PASS**（`evidence/review-round3-02-engine-export/`）
  - `ExportCoordinatorEngineTest#compositionSubmitRejectsUnavailableAssetAtEarliestStage`：**1/1 PASS**（`evidence/review-round3-03-engine-reject/`）
  - 证据 XML 与 logcat 已脱敏设备序列号为 `REDACTED_DEVICE`，未覆盖既有轮次。

## 5. 本次 Git Diff 统计

- 分支 `main`；HEAD 仍为 `36947f636d4b15e0600c8154ef8adacae975da36`（未 commit/push/merge）。
- `git diff --stat -- app`：**2 files changed, 266 insertions(+), 71 deletions(-)**（`ExportCoordinator.kt`、`ExportCoordinatorGateTest.kt`）。
- `git diff --check`：无输出。
- 未跟踪新增：`docs/optimization/ux-03-03-b-02-c/evidence/review-round3-01`～`03`；未修改其它生产文件。

## 6. 未验证事项

- API 28 真机与其它设备矩阵仍 NOT TESTED。
- `ExportCoordinatorEngineTest` 其余长用例（取消超时、通知、熄屏、重复提交、资源循环、进程中断）本轮未执行。
- 警告弹窗视觉未单独 Compose 断言；本轮未改动其逻辑。
- 非法历史 FPS 长期恢复策略、`QueryFailed/NotQueried + Matched` 等继续 PENDING。

---

# C-R04 复验补丁：环境采集期间全局失效竞态

- 基线：`HEAD = a57a984115bd373366bcaad170e880f1db705062`（工作区干净；未 commit/push/merge）。
- 根因：`ExportAuthorizationEvaluator` 与 `EditorViewModel.scheduleCapabilityRefresh` 在 `collect()` 前记录失效 epoch，但采集后仅跳过自身失效处理，仍使用可能来自失效前环境的采集结果调用 resolve/发布；且 resolve 后签发的 scope 令牌在失效之后有效，导致旧环境可签出 Authorized。
- 修复：
  1. `ExportAuthorizationEvaluator.authorize`：采集后若 `coordinator.invalidations.value` 变化，立即丢弃快照、清空本地环境/版本基线并返回 `Denied("设备能力策略已过期，请重试")`；自身失效后再次校验 epoch 精确 +1，避免外部失效交错；resolve 后再次校验 epoch，变化则拒绝并清空基线。
  2. `EditorViewModel.scheduleCapabilityRefresh`：采集期间 epoch 变化时丢弃快照、清空 `collectedEnvironment`/`lastRegistryVersion` 并重新采集（最多 3 次，超限进入不可执行错误状态）；自身失效后记录 `resolutionEpoch`，resolve 返回后若 epoch 变化则丢弃结果并重新采集，不发布旧环境能力/策略。
  3. 保留第二轮 `invalidate` 监听与失效 epoch 单次递增逻辑，避免重复失效误伤新令牌。
- 新增确定性测试：
  - `ExportAuthorizationEvaluatorTest.epochChangeDuringCollectDiscardsStaleEnvironmentAndDenies`：旧环境 Registry Allow；`collect()` 内部调用 `invalidateEnvironment()` 且返回旧环境；断言不得返回 Authorized，结果为 `Denied("设备能力策略已过期，请重试")`。
  - `EditorCapabilityViewModelTest.environmentInvalidationDuringRefreshCollectDiscardsStaleSnapshotAndRequeries`：刷新采集期间全局失效并返回旧环境；断言丢弃旧快照并重新采集一次（collect 调用 +2）、最终发布新环境 Block 结果而非旧环境 Allow，且 `capabilityPermitsExport=false`。
- 验证结果：
  - `:app:testDebugUnitTest`：**519/519 PASS**（保留 517 项 + 新增 2 项），0 失败 0 跳过。
  - `:app:assembleDebug` / `:app:assembleDebugAndroidTest` / `:app:lintDebug`：BUILD SUCCESSFUL；Lint 111 既有 warning、0 error。
  - NOH-AN00 真机：`ExportCoordinatorGateTest` 17/17、`ExportCoordinatorEngineTest#legacyEngineCompletesFullExport` 1/1、`CapabilityHiltInjectionTest` 2/2、`ProjectFrameRateViewModelPersistenceTest` 4/4、`EditorWorkspaceScreenTest` 6/6 全部通过（`evidence/review-round4-01`～`05`，已脱敏）。
- Git Diff：4 files changed, 154 insertions(+), 14 deletions(-)（`ExportAuthorizationEvaluator.kt`、`EditorViewModel.kt`、`ExportAuthorizationEvaluatorTest.kt`、`EditorCapabilityViewModelTest.kt`）；`git diff --check` 无输出。
- 未验证事项：同前（API 28/其它设备矩阵、Engine 其余长用例、警告弹窗视觉、PENDING 产品策略）。
