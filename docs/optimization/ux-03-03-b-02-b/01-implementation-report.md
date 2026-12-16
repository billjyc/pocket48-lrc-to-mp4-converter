# UX-03-03-B-02-B 实施报告

- 任务：B-02-B（设备能力查询体系与 EditorViewModel / UI 状态流接线）。
- 开工基线：`main @ 1ae504f94475e9c3354e38058925c3834df07d30`（工作区干净，B-02-A 已形成独立提交基线）。
- 契约依据：`docs/optimization/ux-03-03-b/06-r2.1.1-errata-rev2.2.md`、已批准 Registry 序列化规范、R2.1.1 其他有效条款、B-02-A 实施/测试报告。
- 结论：实施完成；JVM/构建/Lint 通过；Android 运行时验证因验证时无连接设备 **NOT TESTED**（详见 `02-test-and-acceptance-report.md`）。

## 1. 实际实现

### A. ViewModel 与 DI 接线

- 复用现有 `CapabilityModule`（未新增第二套 Registry / 缓存 / 协调器）：
  - `EditorViewModel` 构造器新增注入：`DeviceEnvironmentCollector`、`DeclarationCapabilityQuery`、`CapabilityQueryCoordinator`（全部由 Hilt 提供）。
  - 单例协调器继续持有唯一 `Mutex`、请求令牌和两层缓存；ViewModel 不创建任何缓存或 Registry。
  - 匹配规则继续复用 `VerifiedRecordLookup`（协调器默认 `queryVerification`），ViewModel 不重复实现声明/验证逻辑。
  - `ExportPolicyResolver` 继续作为唯一策略规则；ViewModel/UI 不做策略二次判定。
- `CapabilityQueryCoordinator` 仅做结果透出增强：
  - `CapabilityResolution.Resolved` 增加 `declaration` / `verifiedMatch` / `capabilityState`（`CapabilityStateMapper.derive` 结果）字段，供 UI 状态直接消费。
  - 新增 `currentRegistryVersion()` 供 Registry 变化检测（不改同源快照读取规则）。
  - 非 Ready 路径保留直接声明结果（`Unsupported` 仍优先；`QueryFailed` 不再被抹成 `NotQueried`）。
- 新增 `SpecCategoryClassifier`：标准预设 = 冻结分辨率预设 × 冻结帧率集合，其余按 Custom（历史/自定义策略一致），供 `ExportPolicyResolver` 输入。

### B. 能力查询状态管理（`EditorUiState` / `EditorCapabilityState`）

- `EditorUiState` 新增：
  - `capability: EditorCapabilityState`：保存 `spec`、`environment`、`declaration`、`verifiedMatch`、`capabilityState`、`policy`、`loading`、`requestToken`、`error`。
  - `outputSpec`：由 `style.size` 与现有 `output.frameRateFps` 计算（未改变导出 FPS 语义）。
  - `capabilityPermitsExport`：仅由领域策略决议翻译的 UI 启用条件。
- `EditorViewModel`：
  - 观察 `(style.size, output.frameRateFps, effectiveExportMode)` 变化触发能力解析；切换规格/模式自动重算。
  - 启动与生命周期恢复时通过 `DeviceEnvironmentCollector.collect()` 采集设备环境；状态在 `loading` / 结果之间单向流动。
  - 每次能力解析持有本地代际 + 取消旧 `Job`；协程取消（含 ViewModel 清除）后不再发布状态。
  - 查询异常被捕获为 `capability.error` 并停止 loading，不影响编辑器其他功能。
  - 未修改 `Generate` / 导出业务门禁（属 B-02-C），未修改导出计划语义。

### C. N04 关闭：非 Ready 环境的 Unsupported 前置硬禁止

- `EditorViewModel` 向协调器传入 `queryDeclarationWithoutEnvironment = { _, spec -> declarationQuery.query(spec) }`。
- 协调器在非 Ready（Pending/Incomplete）路径先执行直接声明查询（锁外执行，不阻塞主线程），再校验令牌并交给 `ExportPolicyResolver`：
  - 非 Ready + 明确 `Unsupported` → `Resolved(Block)`（先于 Pending 的 `ResolveThenDecide`）；
  - 非 Ready + 无明确 `Unsupported` 证据 → 按环境状态解析（Pending → `ResolveThenDecide`，Incomplete → `Block`）；
  - `QueryFailed` 保留为 `QueryFailed`，不降级为 `Unsupported`；
  - 不使用其他规格或旧请求结果：均由本次 `spec` 查询且受代际/令牌保护。
- UI 提示对 `Unsupported` 与 `QueryFailed` / 环境不完整使用不同文案，不能通过 UI 临时判断绕过领域策略。

### D. N05：真实 Hilt 容器运行时验证（已实现测试，运行时 NOT TESTED）

- 新增 debug 入口 `DebugCapabilityEntryPoint`（与既有 `DebugExportEntryPoint` 同模式，androidTest 不参与 Hilt 聚合）。
- 新增 `CapabilityHiltInjectionTest`（androidTest）：
  - 通过 `EntryPointAccessors.fromApplication(...)` 从真实应用容器获取 `CapabilityQueryCoordinator`、`RegistryVersionSource`、`DeviceEnvironmentCollector`、`DeclarationCapabilityQuery`；
  - 断言协调器与 Registry 数据源为同一 Singleton 实例；
  - 断言正式 Registry 为空快照且 `contentHash` 为已批准空向量 `dc57290c...62e8`，`coordinator.currentRegistryVersion()` 与快照同源；
  - 两个消费者通过同一协调器解析，第二次命中共享缓存（声明查询只发生一次）。
- `assembleDebugAndroidTest` 通过；但验证时 `adb devices` 为空，设备运行结果 **NOT TESTED**。

### E. N06：环境变化检测与缓存失效

- 触发点：`EditorViewModel` 初始化与 `EditorScreen` 的 `Lifecycle.Event.ON_RESUME`（未引入轮询、持久化或新入口）。
- `refreshCapabilityEnvironment()` 重新采集环境：
  - 环境变化（`DeviceEnvironmentCollection` 不等）→ `coordinator.invalidateEnvironment()`（两层失效）；
  - 环境未变但 `currentRegistryVersion()` 变化 → `coordinator.invalidateRegistryVersion()`（仅第二层失效）；
  - 请求执行期间发生环境变化/规格切换：取消旧 Job + 代际校验 + 协调器令牌，旧结果不发布、不污染缓存；
  - ViewModel 清除后协程取消，不再发布失效 UI 状态。
- 已有 JVM 测试覆盖环境 A→B→A 缓存失效、环境变化中途请求、Registry 变化仅失效第二层并复用第一层。

### F. UI 接线

- 在既有工作台面板提示区域（不新增入口、不改变既有布局结构）显示一条能力状态提示（`testTag("editor-capability-status")`），仅由 `CapabilityPresentation` 翻译领域状态：
  - 只有 `CapabilityState.Available + Resolved(Allow)` 才展示“已通过设备验证”；
  - `Supported` + 空 Registry 的标准规格显示“尚未通过设备验证”（Block），不显示“设备不支持”；
  - `QueryFailed` 显示“查询失败，可尝试导出”，不显示“不支持”；
  - `Unsupported` 才显示“设备明确不支持当前规格”；
  - `PendingDecision` / 环境不完整 / 24/25 门禁 / `ResolveThenDecide` 均有独立提示。
- 顶栏导出按钮启用条件追加 `state.capabilityPermitsExport`（策略 Block / PendingDecision / ResolveThenDecide / loading / error 时禁用；Allow / AllowWithWarning 可用；默认未接入能力状态的既有 UI 测试状态保持原行为）。
- 既有输出规格入口（尺寸/比例）保留未删除。

## 2. 文件变更

修改（已跟踪）：

- `domain/cache/CapabilityQueryCoordinator.kt`：结果透出声明/验证/能力状态、非 Ready 声明保留、`currentRegistryVersion()`。
- `domain/cache/CapabilityResolution.kt`：`Resolved` 扩展字段。
- `ui/editor/EditorUiState.kt`：新增 `capability`、`outputSpec`、`capabilityPermitsExport`。
- `ui/editor/EditorViewModel.kt`：能力查询调度、环境/Registry 变化检测、代际/取消保护。
- `ui/editor/EditorScreen.kt`：`ON_RESUME` 刷新环境。
- `ui/editor/EditorWorkspaceScreen.kt`：能力提示 + 顶栏导出按钮策略启用条件。
- `res/values/editor_workspace_strings.xml`：新增能力状态文案。
- `test/.../ui/editor/EditorViewModelTest.kt`：按新构造参数装配测试夹具（保留全部既有断言）。

新增（未跟踪）：

- `domain/policy/SpecCategoryClassifier.kt`
- `ui/editor/EditorCapabilityState.kt`
- `ui/editor/CapabilityPresentation.kt`
- `debug/.../DebugCapabilityEntryPoint.kt`
- `test/.../domain/policy/SpecCategoryClassifierTest.kt`
- `test/.../ui/editor/EditorCapabilityViewModelTest.kt`
- `test/.../ui/editor/CapabilityPresentationTest.kt`
- `androidTest/.../di/CapabilityHiltInjectionTest.kt`
- `androidTest/.../ui/editor/EditorCapabilityUiTest.kt`

## 3. 契约符合情况

| 契约/要求 | 实现证据 |
|---|---|
| 复用 `CapabilityModule`、Hilt 注入、无第二套缓存/Registry | `EditorViewModel` 构造器注入；`CapabilityModule` 未变；协调器单例 |
| 复用 `ExportPolicyResolver` / `VerifiedRecordLookup` | ViewModel 未重实现策略或匹配；协调器默认 lookup |
| UI 状态不形成第二套判断规则 | `EditorCapabilityState` 直接保存领域结果；`capabilityNoticeOf` 仅翻译；`capabilityPermitsExport` 仅读 `ExportPolicyResolution` |
| 不新增/改变冻结状态枚举 | 未修改任何领域枚举 |
| 禁止 Supported 展示为 VERIFIED | 仅 `Available + Allow` 显示已验证；JVM 测试覆盖 |
| QueryFailed 不显示为不支持 | 独立提示；JVM 测试覆盖 |
| 空 Registry 不解释为全部不支持 | 标准预设未验证显示“未通过设备验证”；JVM 测试覆盖 |
| 不删除现有输出规格 | 输出规格入口与比例控件保留 |
| 不修改序列化/黄金向量/缓存 Key/Resolver 规则/导出引擎 | 相关文件未修改（`RegistrySerializer`、`DeclarationCacheKey`、`VerificationCacheKey`、`ExportPolicyResolver` 未动） |
| 不处理旧项目 FPS 迁移/新项目默认 | 未改动 FPS 持久化或默认值；`outputSpec` 沿用现有 `output.frameRateFps` |

## 4. 遗留问题 / 未验证

1. **Android 运行时测试 NOT TESTED**：验证时 `adb devices` 无设备；`CapabilityHiltInjectionTest`、`EditorCapabilityUiTest`、既有 `EditorWorkspaceScreenTest`、`AndroidCapabilitySmokeTest` 已编译通过（`assembleDebugAndroidTest`），但未在真机执行。N05 运行时关闭证据待补。
2. 环境检测仅在 ViewModel 初始化与 `EditorScreen` ON_RESUME 触发；未引入后台/轮询机制（符合“无必要不轮询/不持久化”）。
3. 规格类别未区分 `Historical` 与 `Custom`（两者策略完全一致，当前统一按 `Custom` 处理）。
4. 业务层导出前二次校验未实现（B-02-C 范围）；当前仅 UI 启用状态 + 领域策略状态。
5. 项目级 FPS 字段未在 ViewModel 读写持久化（受“不改变草稿持久化行为”约束）；仍沿用现有 `output.frameRateFps` 作为导出/输出规格帧率来源。
