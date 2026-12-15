# UX-03-03-B-01 Closeout：基础设施收尾验收报告

- 基线：`main @ 26751422bf17ec51908dcfde274c7a973044d602`（B-01-A/B/C 全部未提交改动保留）。
- 契约：`docs/optimization/ux-03-03-b/06-r2.1.1-errata-rev2.2.md`（Rev.2.2 Final Patch 3）。

## 1. 结论

**PASS（本轮针对性修复与收尾）**。发现并修复 3 处实际缺陷（见 §2），全部为纯 JVM 基础设施层；未重新设计领域模型，未改动 UI/ViewModel/Media3/FFmpeg/GL/生产导出链路，未 commit。

## 2. 核查结果与修复

| # | 主题 | 结论 | 处置 |
|---|---|---|---|
| P0-1 | 两层缓存一致性 | **实际缺陷**：L2 仅凭 `VerificationCacheKey` 命中即复用旧 `VerifiedMatchResult`，未校验其依赖的 `CapabilityQueryResult`（编码器集合） | 已修复 |
| P0-2 | 竞态原子性与并发安全 | **实际缺陷**：令牌用非同步 `Long`；令牌检查/缓存写入/失效清除非原子；失效操作不使在途请求过期 | 已修复 |
| P1-1 | 不可变性 | **部分缺陷**：缓存 Key 已做快照，但缓存值（`Supported.encoders`、`Ambiguous.candidates`）未做快照 | 已修复（缓存值快照） |
| P1-2 | 失败缓存恢复 | **实际缺陷**：`NotQueried`/`QueryFailed` 被缓存进 L1，导致无法重新查询 | 已修复 |
| §6 | Registry 序列化 | 保持 PROPOSAL，未实现正式 `contentHash` 计算器 | 见 `02-…` |

### 2.1 P0-1 两层缓存一致性（已修复）

- 问题证据：`CapabilityQueryCoordinator.resolve` 原实现 `verificationCache.get(key) ?: queryVerification(key)`，命中即复用，未比对声明查询结果。
- 修复：
  - 新增 `VerificationCacheEntry(match, declaration)`；`VerificationCache` 改存条目。
  - 新增 `DeclarationEquivalence`：对 `Supported.encoders` 排序去重后比较，顺序无关。
  - 协调器读 L2 时做 `equivalent(entry.declaration, currentDeclaration)` 校验；不一致则重新 `queryVerification`。
  - `Unsupported` 前置短路：声明为 `Unsupported` 时不查询/不写 L2，直接 Block。
- 保持两层 Key 结构不变（`VerificationCacheKey` 未加编码器字段）。

### 2.2 P0-2 竞态原子性（已修复）

- 修复：
  - `RequestGenerationTracker` 改用 `AtomicLong`，新增 `invalidate()`。
  - `CapabilityQueryCoordinator` 引入单一 `Mutex` 串行化短时操作；耗时查询在锁外执行。
  - `invalidateEnvironment()`/`invalidateRegistryVersion()` 改为 suspend，并在锁内 `clear` + `tracker.invalidate()`（使在途请求过期）。
  - 令牌检查 + 缓存写入合并为单次 `withLock` 临界区。
- 边界说明：本层单线程协程测试不等同于真实多线程安全证明；真实多线程接入 B-02 时需复核 Mutex 覆盖与缓存/版本源可见性。

### 2.3 P1-1 不可变性（部分修复）

- 已修复（缓存值边界）：
  - 协调器缓存 L1 时用 `DeclarationEquivalence.snapshot`（`Supported.encoders` 排序去重复制）。
  - 协调器缓存 L2 时对 `Ambiguous.candidates` 做 `toList()` 快照。
- 保留未改（模型层）：`DeviceEnvironmentFingerprint.avcEncoders`、`VerifiedOutputRecord.environment.avcEncoders` 仍为 `List` 引用（未做深拷贝），其生产来源（mapper/lookup 的 `sortedWith` 结果）已不可变；如需对模型本身强制深不可变，需重新评估 B-01-A/B 冻结模型，不在本轮范围。

### 2.4 P1-2 失败缓存恢复（已修复）

- `shouldCacheDeclaration`：仅 `Supported`/`Unsupported` 落 L1；`NotQueried`/`QueryFailed` 不缓存（下次重新查询）。
- `Superseded` 不缓存（原有保证，未改）。
- 未引入 TTL / 自动重试次数 / 持久化（契约未冻结，不擅自决定）。

## 3. 测试结果

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | SUCCESS：347 个测试，0 失败，0 错误，0 跳过（基线 336，本轮 +11） |
| `./gradlew :app:assembleDebug` | SUCCESS |
| `./gradlew :app:lintDebug` | SUCCESS；111 条均为既有 warning/note（110 warning + 1 note），0 error；未命中本轮改动/新增文件 |

本轮新增 11 个 `CapabilityQueryCoordinatorTest` 用例：依赖失效（Supported(A,B)→Supported(B)、Supported→Unsupported、QueryFailed→Supported、NotQueried→Supported、Ambiguous→Matched）、相同规范化不误失效、失败声明不缓存、取消不污染、Registry A→B→A、缓存值不可变快照（声明 + Ambiguous.candidates）。

## 4. 状态汇总

| 项目 | 状态 |
|---|---|
| 两层缓存一致性 | 已修复 + 测试通过 |
| 竞态原子性 | 已修复（Mutex/AtomicLong/invalidate）+ 测试通过 |
| 不可变性（缓存值） | 已修复 + 测试通过；模型层深不可变保留 |
| 失败缓存恢复 | 已修复 + 测试通过 |
| Registry 序列化 | PROPOSAL（未实现 contentHash） |
| 原有 336 项回归 | PASS |
| Debug 构建 / Lint | PASS |
| B-02/B-02.5/B-03 | 未实施（见 `03-b02-readiness-report.md`） |

## 5. Git 变更范围（本轮实际差异）

- 已跟踪修改：仍仅 `ProjectDraftStore.kt`（+25/-1）、`ProjectDrafts.kt`（+2），为 B-01-A 遗留。
- 本轮新增/修改的未跟踪文件（`git diff HEAD` 无法覆盖，以下为内容级清单）：
  - 新增：`domain/cache/VerificationCacheEntry.kt`、`domain/cache/DeclarationEquivalence.kt`
  - 修改：`domain/cache/RequestGenerationTracker.kt`、`domain/cache/VerificationCache.kt`、`domain/cache/InMemoryVerificationCache.kt`、`domain/cache/CapabilityQueryCoordinator.kt`、`domain/cache/CapabilityQueryCoordinatorTest.kt`
- 未修改 UI、ViewModel、Media3、FFmpeg、GL、CompositionPlan、ExportCoordinator、Gradle、Manifest、资源。
- `git diff --check HEAD` 无输出；未 commit / reset / clean / stash。

完整未跟踪文件清单与基线见 B-01-C 的 `08-git-diff-audit.md` 与本节 §5。
