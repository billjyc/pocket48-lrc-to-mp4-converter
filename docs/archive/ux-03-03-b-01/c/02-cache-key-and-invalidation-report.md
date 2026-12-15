# UX-03-03-B-01-C 缓存键与失效规则报告

## 1. 两层缓存键

### 1.1 DeclarationCacheKey（第一层）

字段：`device: DeviceIdentity` + `environment: DeviceEnvironmentFingerprint` + `spec: OutputSpec`。

- 与 `ExportMode`、`RegistryVersion` 无关。
- `data class` 结构化值相等；`of(...)` 工厂在构造时对 `environment.avcEncoders` 做 `toList()` 防御性快照。
- 主构造器 `private` + `@ConsistentCopyVisibility`，`copy()` 与主构造器同可见性，避免暴露可绕过快照的复制路径。

### 1.2 VerificationCacheKey（第二层）

字段：`device` + `environment` + `spec` + `mode: ExportMode` + `registryVersion: RegistryVersion`。

- 相比第一层多 `ExportMode` 与 `RegistryVersion`。
- 同样使用结构化值相等与编码器集合防御性快照。

### 1.3 字段隔离性（已测试）

| 字段变化 | DeclarationCacheKey 变化 | VerificationCacheKey 变化 |
|---|---|---|
| device | 是 | 是 |
| environment（任一指纹字段） | 是 | 是 |
| spec（分辨率或 FPS） | 是 | 是 |
| mode | 不参与 | 是 |
| registryVersion | 不参与 | 是 |

## 2. 缓存接口

```kotlin
interface DeclarationCache {
    val size: Int
    fun get(key: DeclarationCacheKey): CapabilityQueryResult?
    fun put(key: DeclarationCacheKey, value: CapabilityQueryResult)
    fun clear()
}

interface VerificationCache {
    val size: Int
    fun get(key: VerificationCacheKey): VerifiedMatchResult?
    fun put(key: VerificationCacheKey, value: VerifiedMatchResult)
    fun clear()
}
```

- L1 存 `CapabilityQueryResult`；L2 存 `VerifiedMatchResult`（`Matched`/`Ambiguous`/`NotMatched` 等语义完整）。
- 内存实现基于 `LinkedHashMap`，单消费者、非线程安全；竞态由协调器串行化处理（生产接线时再评估线程安全，见 `07-known-gaps.md`）。

## 3. 失效规则与实现

| 规则 | 实现入口 | 行为 |
|---|---|---|
| 环境变化 → 两层失效 | `CapabilityQueryCoordinator.invalidateEnvironment()` | `declarationCache.clear()` + `verificationCache.clear()` |
| RegistryVersion 变化 → 仅第二层失效 | `CapabilityQueryCoordinator.invalidateRegistryVersion()` | `verificationCache.clear()`；L1 复用 |
| FPS / 分辨率变化 | 无显式失效 | 新 `OutputSpec` 产生新 Key，自然 miss |
| ExportMode 变化 | 无显式失效 | L1 Key 不含 mode → 命中；L2 Key 含 mode → 新 Key miss |
| 不同设备 | 无显式失效 | Key 含 device，天然隔离 |
| Pending / Incomplete | 协调器非 Ready 分支 | 不触达缓存、不复用 VERIFIED |

## 4. 测试覆盖

`CacheKeyTest`（7 用例）+ `CapabilityQueryCoordinatorTest`（11 用例）覆盖：

- 两层 Key 各字段相等性与隔离性；
- 编码器集合防御性快照（外部可变列表修改后 Key 不变）；
- 环境变化两层失效；
- RegistryVersion 变化仅第二层失效；
- FPS/分辨率/ExportMode 切换导致 Key miss（重查）；
- 不同设备隔离（Key 含 device）。

详见 `03-race-condition-test-report.md` 与 `05-test-report.md`。
