# UX-03-03-B-01-C 测试报告

## 1. 执行命令与结果

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | BUILD SUCCESSFUL；336 个测试，0 失败，0 错误，0 跳过 |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| `./gradlew :app:lintDebug` | BUILD SUCCESSFUL；111 条均为既有 warning/note（110 warning + 1 note），0 error；未命中本轮改动/新增文件 |

基线：B-01-B 结束 311 个 JVM 测试；本轮新增 25 个（新增 3 个测试类 21 个 + 扩展 `DeviceEnvironmentResolutionMapperTest` 4 个），合计 336 个，全部通过。既有测试未删除、未弱化、未跳过。

## 2. 新增/扩展测试清单

| 测试类 | 用例数 | 覆盖点 |
|---|---:|---|
| `domain/cache/CacheKeyTest` | 7 | 两层 Key 相等性、字段隔离性、编码器集合防御性快照 |
| `domain/cache/RequestGenerationTrackerTest` | 3 | 令牌单调递增、A→B→A、同规格重复请求区分 |
| `domain/cache/CapabilityQueryCoordinatorTest` | 11 | 两层失效规则、非 Ready 不缓存、乱序返回、旧 Unsupported 不阻断、A→B→A、同规格乱序、失效后不重污染、歧义/待决语义保持、RegistryVersion 中途变化 |
| `domain/policy/DeviceEnvironmentResolutionMapperTest`（扩展） | 6（+4） | 新增：空编码器、pipelineVersion≤0、指纹/版本均 null、任一非 null 满足完整性 |

合计新增 25 个用例。

## 3. 验收项对照

| # | 验收项 | 结果 |
|---|---|---|
| 1 | 两层 Key 各字段相等性与隔离性 | PASS（`CacheKeyTest`） |
| 2 | 环境完整性及编码器冲突 | PASS（`DeviceEnvironmentResolutionMapperTest`） |
| 3 | 编码器输入顺序变化后规范化一致 | PASS（既有 `DeviceEnvironmentResolutionMapperTest` + `EncoderIdentityNormalizerTest`） |
| 4 | 环境变化导致两层失效 | PASS（`environmentChangeInvalidatesBothCaches`） |
| 5 | RegistryVersion 变化仅影响第二层 | PASS（`registryVersionChangeInvalidatesOnlyVerificationCache`） |
| 6 | FPS/分辨率/ExportMode 切换 | PASS（`differentSpecOrModeMissesBothCacheLayers` + `CacheKeyTest`） |
| 7 | 异步查询乱序及 ABA 竞态 | PASS（`03-race-condition-test-report.md` 场景） |
| 8 | 缓存不丢失歧义及待决状态 | PASS（`cachePreservesAmbiguousAndPendingDecisionSemantics`） |
| 9 | 不完整环境不缓存、不复用 VERIFIED | PASS（`pendingAndIncompleteEnvironmentsAreNotCached`） |
| 10 | 原有 311 项测试完整回归 | PASS（336 全过，0 失败） |

## 4. NOT TESTED（未验证事项）

| 事项 | 状态 | 说明 |
|---|---|---|
| 生产 MediaCodec 实际探测 / 编码器选择接线 | 未实施 | 禁止范围 |
| ViewModel/UI 接线与真实异步并发 | 未实施 | 禁止范围；纯 JVM 用协程测试调度器验证 |
| 缓存线程安全（真实多线程） | 未验证 | 内存缓存单消费者设计；生产接线需补并发策略 |
| Registry contentHash / 序列化 | 未实施 | 序列化契约未冻结，仅输出 PROPOSAL |
