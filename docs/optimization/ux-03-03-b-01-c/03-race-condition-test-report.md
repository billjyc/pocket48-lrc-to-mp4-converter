# UX-03-03-B-01-C 竞态保护与测试报告

## 1. 机制

两个纯 Kotlin、可独立测试的组件：

- `RequestGenerationTracker`：单调递增令牌，`begin()` 领取新令牌，`isCurrent(token)` 判定是否仍为最新。
- `CapabilityQueryCoordinator.resolve(...)`：在每次异步 await 之后校验令牌，若已过期返回 `CapabilityResolution.Superseded` 且不写缓存。

测试使用 `kotlinx.coroutines.test.runTest` + `CompletableDeferred` + `runCurrent()` 确定性控制返回顺序，**不依赖 `Thread.sleep`**。

## 2. 覆盖场景

| 场景 | 测试方法 | 断言 |
|---|---|---|
| 项目/规格切换（不同 spec 乱序返回） | `staleDeclarationResultIsSupersededWhenNewerRequestCompletesFirst` | 后发请求 `Resolved`，先发请求 `Superseded` |
| 旧 Unsupported 不阻断当前不同规格 | `staleUnsupportedDoesNotBlockCurrentDifferentSpec` | 旧 `Unsupported` 结果为 `Superseded`，当前 `Supported+Matched` 为 `Allow` |
| A→B→A 快速切换 | `aToBToASwitchKeepsOnlyTheLatestARequestCurrent` | 仅第二次 A 为 `Resolved`，B 与第一次 A 均为 `Superseded` |
| 同规格重复请求乱序返回 | `sameSpecRepeatedRequestsOutOfOrderKeepOnlyTheLatest` | 后发同规格为 `Resolved`，先发为 `Superseded` |
| 旧请求在缓存失效后返回 | `staleResultReturnedAfterInvalidationDoesNotRepopulateCache` | 旧请求 `Superseded`，其 Key 未落缓存，当前 Key 已落缓存 |
| RegistryVersion 中途变化 | `registryVersionChangeMidFlightSupersedesTheStaleVerification` | 验证结果 `Superseded`，不落第二层，第一层声明结果保留 |
| 令牌单调递增 + 最新判定 | `RequestGenerationTrackerTest`（3 用例） | 令牌递增、A→B→A、同规格重复请求区分 |

## 3. 关键不变量

- 过期结果**不覆盖当前状态**：`Superseded` 结果不携带策略，调用方不得使用。
- 过期结果**不污染缓存**：所有缓存写入前均校验令牌（验证层还校验版本一致）。
- 旧 `Unsupported` **不阻断**当前不同规格请求：令牌过期即丢弃，且 Key 隔离（规格不同）。
- 非 Ready 环境**不缓存**：`Pending`/`Incomplete` 直接解析，`declarationCache.size == 0 && verificationCache.size == 0`。

## 4. 说明

- 竞态保护由协调器串行化完成，缓存本身非线程安全；生产接线到真实异步/多线程环境时需补充并发策略（见 `07-known-gaps.md`）。
- 本轮未接入 ViewModel/UI，`CapabilityResolution.Superseded` 是后续 UI 层应「忽略结果」的显式信号。
