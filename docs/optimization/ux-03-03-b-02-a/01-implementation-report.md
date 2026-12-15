# UX-03-03-B-02-A 实施报告

- 阶段：UX-03-03-B-02-A（Android 设备能力适配与依赖装配）。
- 开工基线：`main @ 0d86fdab5857a720a0c465ce0671aaa171571a25`（工作区干净）；执行期间远端文档归档提交被合入，当前 HEAD `bd8d3d5e0fb56b9c83ceb3e4a7def46b947a3b2b`（仅文档移动，无源码冲突）。
- 契约：R2.1.1 Rev.2.2 Final Patch 3、继承有效契约、已批准的 Registry 序列化规范。

## 1. 实际实现

### N01：Registry 快照不可变性

- `VerifiedOutputRegistry` 改为 `internal class`（非 data class）+ **私有构造器**，移除 `copy()` 旁路；唯一正式入口 `build(schemaVersion, records)`。
- `RegistrySnapshotBuilder.prepare(...)` 返回 `RegistrySnapshotPreparation.Ready/Invalid`；`VerifiedOutputRegistry.build` 仅将 `Ready` 包装为快照，`Invalid` 返回 `RegistryBuildResult.Failure`，不发布版本。
- 快照构造时对 `records` 及嵌套 `DeviceIdentity/DeviceEnvironmentFingerprint/EncoderIdentity/OutputSpec` 做防御性深拷贝，并用 `Collections.unmodifiableList` 冻结 `records` 与 `avcEncoders`。
- 测试夹具与生产入口分离：生产仅有 `build`；测试通过生产 `build` 构造合法夹具，不存在测试专用绕过入口。
- 规范化字节表示与黄金向量未改动（`RegistrySerializer` 未改）。

### N02：Registry 与验证查询上下文

- `RegistryVersionSource` 改为提供 `currentSnapshot: VerifiedOutputRegistry`（`current` 为同源派生属性），版本与 records 从同一不可变快照读取，避免 TOCTOU；同步更新过时注释。
- `CapabilityQueryCoordinator.resolve`：
  - 一次性从来源读取快照，`VerificationCacheKey.registryVersion = snapshot.version`；
  - 验证查询改为 `queryVerification(context: VerificationQueryContext)`，上下文携带 `key`、`registry`（同一快照）与 `declaration`（与 L1/本次解析一致的声明结果）；
  - 默认实现直接复用 `VerifiedRecordLookup.lookup(...)`，不重写匹配规则，Supported 编码器集合参与过滤；
  - 缓存写入前校验请求令牌与当前快照版本一致，Registry 更新/失效/ABA/旧请求返回均判 `Superseded` 且不污染缓存；
  - 保持两层 Key 字段语义与 `ExportPolicyResolver` 逻辑不变。
- 非 Ready 环境的 Unsupported 前置硬禁止：新增可选 `queryDeclarationWithoutEnvironment` 回调；提供时先判定 `Unsupported → Block`（先于 Pending 的 `ResolveThenDecide`），不缓存；未提供时保持原有环境状态解析。

### N03：Android 能力查询失败语义

- `AvcEncoderCapabilities.kt` 新增 `scanAvcSurfaceEncoders()` 与 `AvcSurfaceEncoder.hardwareAcceleratedOrNull()`，保留枚举失败（`enumerationFailed`）与单个编码器查询失败（`failedCodecNames`）；原 `avcSurfaceEncoders()` 导出路径行为不变。
- `CapabilityQueryEvaluator`：枚举失败/部分失败且无支持证据 → `QueryFailed`；有确切支持证据 → `Supported`（规范化编码器身份）；完整扫描且无支持 → `Unsupported`；不把异常/空列表直接当 `Unsupported`。
- `AndroidDeclarationCapabilityQuery`：在注入的后台调度器上执行；精确使用 width/height/fps；API < 29 无法可靠取得硬件属性 → `QueryFailed`（不猜测）；不编码、不把 Supported 等同于 VERIFIED。

## 2. Android 环境采集器

新增 `AndroidEnvironmentCollector`：

- `DeviceIdentity`：`Build.MANUFACTURER` / `Build.MODEL` / `Build.VERSION.SDK_INT`。
- 指纹字段：`Build.FINGERPRINT`（空白视作 null）、实际 Media3 版本 `MediaLibraryInfo.VERSION`、`CompositionPipelineVersion.CURRENT`（明确维护来源常量，当前 = 1）、AVC Surface 编码器身份集合。
- 复用 `DeviceEnvironmentResolutionMapper` 与 `EncoderIdentityNormalizer`（经 `EnvironmentResolutionEvaluator`）。
- 编码器枚举失败、任一编码器查询失败、API < 29 无法判定硬件属性 → `Incomplete`，不生成有效指纹、不复用 VERIFIED。
- 不使用硬编码假版本、随机值或当前时间作为环境身份。

## 3. Android API 兼容策略

- `minSdk = 28`；`MediaCodecInfo.isHardwareAccelerated` 自 API 29（Android 10）起可用。
- `AndroidApiCompatibility.canDetermineHardwareAcceleration(api) = api >= 29`（纯 Kotlin 可测）。
- API 28 行为：环境采集 → `Incomplete`；声明能力查询 → `QueryFailed`；不猜测硬件属性、不复用 VERIFIED。
- `MediaLibraryInfo.VERSION` 为 Media3 `@UnstableApi`，仅在采集器类内以 `@OptIn(markerClass = [UnstableApi::class])` 隔离使用，未扩散到其他层。

## 4. 正式 Registry 数据源

- `BuiltinVerifiedRegistrySource.builtIn()`：经 `VerifiedOutputRegistry.build(1, emptyList())` 生成合法空 Registry（contentHash = 已批准空向量 `dc57290c...62e8`）。
- 无审核通过的 VERIFIED 记录时 records 为空；不写入黄金向量、历史证据或 Bootstrap 结果。
- `from(RegistryBuildResult.Failure)` 直接抛 `IllegalStateException`，不以空 Registry / 假版本掩盖错误。

## 5. DI 与组件生命周期

新增 `di/CapabilityModule.kt`（`SingletonComponent`）：

| 绑定 | 作用域 | 说明 |
|---|---|---|
| `DeclarationCapabilityQuery` → `AndroidDeclarationCapabilityQuery` | `@Singleton` | 无状态适配器，注入 `@Named("capability")` 调度器 |
| `DeviceEnvironmentCollector` → `AndroidEnvironmentCollector` | `@Singleton` | 同上 |
| `@Named("capability") CoroutineDispatcher` | 提供 | `Dispatchers.IO`，MediaCodec 耗时查询不在主线程/不持锁 |
| `RegistryVersionSource` | `@Singleton` | `BuiltinVerifiedRegistrySource.builtIn()` |
| `CapabilityQueryCoordinator` | `@Singleton` | 内部创建 `InMemoryDeclarationCache`、`InMemoryVerificationCache`、`RequestGenerationTracker`，缓存不单独暴露给 Hilt，不能绕过协调器修改 |

- 单一协调器实例内 Mutex 保护短时状态（令牌、缓存读写、失效清除）；耗时查询在锁外执行。
- 多消费者共享同一请求令牌（单协调器）；过期结果以 `Superseded` 返回。
- 失效：`invalidateEnvironment()` 清两层并 bump 代；`invalidateRegistryVersion()` 清第二层并 bump 代；取消由协程取消 + 令牌校验保证不污染缓存。
- 未接入 `EditorViewModel`/UI（B-02-B 范围）。

## 6. 新增/修改文件

修改：

- `data/export/AvcEncoderCapabilities.kt`
- `domain/cache/CapabilityQueryCoordinator.kt`
- `domain/cache/RegistryVersionSource.kt`
- `domain/model/VerifiedOutputRegistry.kt`
- `domain/registry/RegistrySnapshotBuilder.kt`
- 测试：`domain/cache/CacheTestFixtures.kt`、`CapabilityQueryCoordinatorTest.kt`、`RequestGenerationTrackerTest.kt`、`domain/policy/VerifiedRecordLookupTest.kt`

新增（生产）：

- `domain/registry/RegistrySnapshotPreparation.kt`
- `domain/cache/VerificationQueryContext.kt`
- `domain/model/DeviceEnvironmentCollection.kt`
- `domain/repository/CapabilityQueries.kt`
- `data/capability/AndroidApiCompatibility.kt`
- `data/capability/CapabilityQueryEvaluator.kt`
- `data/capability/EnvironmentResolutionEvaluator.kt`
- `data/capability/AndroidDeclarationCapabilityQuery.kt`
- `data/capability/AndroidEnvironmentCollector.kt`
- `data/capability/BuiltinVerifiedRegistrySource.kt`
- `data/export/engine/CompositionPipelineVersion.kt`
- `di/CapabilityModule.kt`

新增（测试）：

- `test/.../domain/registry/RegistryImmutabilityTest.kt`
- `test/.../data/capability/CapabilityQueryEvaluatorTest.kt`
- `test/.../data/capability/EnvironmentResolutionEvaluatorTest.kt`
- `test/.../data/capability/BuiltinVerifiedRegistrySourceTest.kt`
- `androidTest/.../domain/registry/RegistrySerializationCrossPlatformTest.kt`
- `androidTest/.../data/capability/AndroidCapabilitySmokeTest.kt`

## 7. 已知缺口

1. 正式 Registry 仍为空（无审核通过的真机 VERIFIED 记录）；Bootstrap/认证不在本阶段。
2. 环境采集器不持久化环境；环境变化触发 `invalidateEnvironment()` 的接线由 B-02-B 调用方负责。
3. 非 Ready 环境的 `Unsupported` 前置需要调用方传入可选 `queryDeclarationWithoutEnvironment`；否则保持环境状态解析。
4. API 28 分支仅 JVM 单测覆盖，无 API 28 真机验证（NOT TESTED）。
5. Hilt 注入在真机运行时的 smoke 未直接走容器获取（仅编译期 Hilt 校验 + 直接实例化 smoke），标记未验证。
6. 多线程安全仅 JVM 并发测试 + Mutex/AtomicLong 设计，不等同于真实多线程形式化证明。
