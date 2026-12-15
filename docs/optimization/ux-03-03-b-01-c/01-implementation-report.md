# UX-03-03-B-01-C 实施报告

- 阶段：UX-03-03-B-01-C（两层缓存、环境指纹与竞态保护）。
- 基线：`main @ 26751422bf17ec51908dcfde274c7a973044d602`（B-01-A/B 全部未提交改动已保留）。
- 冻结契约：`docs/optimization/ux-03-03-b/06-r2.1.1-errata-rev2.2.md`（Rev.2.2 Final Patch 3）及 01~04 R2.1.1 文档。

## 1. 结论

**PASS**（纯 JVM 数据与缓存基础设施范围）。未改动 UI、ViewModel、生产导出执行路径、Media3/FFmpeg/GL/CompositionPlan/ExportCoordinator；未 commit；未提前实施 B-02/B-02.5/B-03；未实现正式 `contentHash` 计算器或规范化序列化。

## 2. 开工前核查结果

### 2.1 环境完整性判断（§2.1）

核查发现 B-01-B 的 `DeviceEnvironmentResolutionMapper.resolve` 仅处理了「编码器身份冲突」，**遗漏**了冻结契约要求的另外三项完整性判断：

- `avcEncoders` 非空；
- `pipelineVersion > 0`；
- `buildFingerprint` 或 `media3Version` 至少其一非 null。

已在 B-01-A/B 授权范围内做最小修复：补充上述三项判断，任一不满足即返回 `EnvironmentResolution.Incomplete`，不生成有效指纹。并补充测试（见 `05-test-report.md`）。

### 2.2 待判定状态保护（§2.2）

- 保留 B-01-B `CapabilityStateMapper` 解释：`Supported + Ambiguous` 推导返回 `null`（待判定），未新增 `CapabilityState` 枚举值。
- 缓存不保存「是否允许导出」的布尔结论；协调器最终通过 `ExportPolicyResolver` 返回 `ExportPolicyResolution`，`PendingDecision` 语义完整保留，任何消费接口不得仅凭 `CapabilityState` 决定导出。
- 未新增状态、未把 Pending 降级为可执行策略。

### 2.3 Git 基线（§2.3）

- 分支 `main`，HEAD `26751422bf17ec51908dcfde274c7a973044d602`。
- 保留 B-01-A/B 全部修改；未 commit、reset、clean、stash。
- 完整证据见 `08-git-diff-audit.md`。

## 3. 实施内容

### 3.1 新增生产代码（`domain/cache/`）

| 文件 | 职责 |
|---|---|
| `DeclarationCacheKey.kt` | 第一层 Key：Device + Environment + OutputSpec，结构化值相等 + 编码器集合防御性快照 |
| `VerificationCacheKey.kt` | 第二层 Key：+ ExportMode + RegistryVersion，结构化值相等 + 防御性快照 |
| `DeclarationCache.kt` | 第一层缓存接口 |
| `VerificationCache.kt` | 第二层缓存接口 |
| `InMemoryDeclarationCache.kt` | 第一层内存实现 |
| `InMemoryVerificationCache.kt` | 第二层内存实现 |
| `RegistryVersionSource.kt` | 当前内置 Registry 版本来源接口 |
| `RequestGenerationTracker.kt` | 单调递增「最新请求」令牌，竞态保护原语 |
| `CapabilityResolution.kt` | 协调结果：`Resolved(policy, token)` / `Superseded` |
| `CapabilityQueryCoordinator.kt` | 串联两层缓存 + 版本来源 + 策略解析 + 竞态保护 |

### 3.2 修改已有文件

| 文件 | 修改 |
|---|---|
| `domain/policy/DeviceEnvironmentResolutionMapper.kt` | 补齐环境完整性判断（avcEncoders 非空、pipelineVersion>0、指纹/版本至少其一非 null） |

### 3.3 关键设计

1. **缓存键不使用字符串拼接**，全部为 `data class` 结构化值相等；构造时对 `DeviceEnvironmentFingerprint.avcEncoders` 做 `toList()` 防御性快照，外部可变列表后续修改不影响键的 `equals/hashCode`。
2. **L1 存 `CapabilityQueryResult`**（与 ExportMode/RegistryVersion 无关）；**L2 存 `VerifiedMatchResult`**（`Matched(record)` / `Ambiguous(candidates)` / `NotMatched` 等语义不丢失）。`CapabilityState` 与 `ExportPolicyResolution`（含 `PendingDecision`）由 L1+L2 输入实时推导，不将「允许导出」作为缓存结论。
3. **竞态保护**：每次 `resolve` 领取单调递增令牌；在任一 `await` 点之后若令牌已非最新，返回 `Superseded` 且不写缓存。RegistryVersion 在中途变化时同样判 `Superseded` 并丢弃验证结果。
4. **失效规则**：`invalidateEnvironment()` 清两层；`invalidateRegistryVersion()` 仅清第二层。
5. **非 Ready 环境不缓存**：`Pending`/`Incomplete` 直接解析，不触达缓存，不复用 VERIFIED。

## 4. 构建与测试结果

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | SUCCESS：336 个测试，0 失败，0 错误，0 跳过（基线 311，新增 25） |
| `./gradlew :app:assembleDebug` | SUCCESS |
| `./gradlew :app:lintDebug` | SUCCESS；111 条均为既有 warning/note（110 warning + 1 note），0 error，未命中本轮改动文件 |

## 5. 状态汇总

| 项目 | 状态 |
|---|---|
| 环境完整性判断 | PASS（含最小修复） |
| 两层缓存 Key（结构化、防御性快照） | PASS |
| 缓存接口与内存实现 | PASS |
| 缓存失效规则 | PASS |
| 异步竞态保护 | PASS |
| 待决/歧义语义不丢失 | PASS |
| 不完整环境不缓存 | PASS |
| 原有 311 项测试回归 | PASS |
| Debug 构建 / Lint | PASS |
| RegistryVersion.contentHash / 规范化序列化 | 未实施（Technical Contract Gap，仅输出 PROPOSAL） |
| 生产 MediaCodec 探测 / 编码器选择接线 | 未实施（禁止范围） |
| B-02 / B-02.5 / B-03 | 未实施（禁止范围） |
