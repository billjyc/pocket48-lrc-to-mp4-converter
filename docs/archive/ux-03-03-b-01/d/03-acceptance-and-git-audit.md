# UX-03-03-B-01-D 验收与 Git 审计

## 1. 验收门禁对照（契约 §4）

| 门禁 | 状态 | 证据 |
|---|---|---|
| 负责人明确批准本文，记录日期/路径/版本 | PASS | `02-registry-serialization-final-proposal.md` 已转 DECIDED，批准记录 2026-12-15 |
| 只实现规范化/校验/序列化/哈希/快照最小代码 | PASS | 仅 `domain/registry/` + `VerifiedOutputRegistry.build` |
| JVM 逐字节比较 §2 文本与 SHA-256；非法样本仅测内部序列化且正式入口拒绝 | PASS | `RegistrySerializerTest` + `RegistrySnapshotBuilderTest` |
| §3 拒绝与行为向量全部覆盖 + tie-breaker/UTF-16/数值/null/前缀/排列/多轮 | PASS | 见 `02-golden-vector-test-report.md` |
| 参与哈希字段的单字段变化/字节级验证；等价变化不要求哈希变化 | PASS | 2.2/2.5/2.8/2.9；R09/R02 |
| 返回快照与原始输入隔离、版本与 records 同源、缓存版本隔离与失效竞态 | PASS（隔离/同源/失效已测）；真实多线程未宣称通过 | `publishedSnapshotIsIsolatedFromMutableInput` + B-01-C 竞态测试 |
| 回归 347 项 + 新增，执行三命令记录实际结果 | PASS | 见 §2 |
| Android/JVM 跨平台字节一致性 | NOT TESTED | 需 Android 运行时验证，未执行不标 PASS |
| Git 变更证明含基线/前后状态/未跟踪清单/内容差异；不 commit | PASS | 见 §3 |

## 2. 测试与构建实际结果

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | BUILD SUCCESSFUL；374 个测试，0 失败，0 错误，0 跳过 |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| `./gradlew :app:lintDebug` | BUILD SUCCESSFUL；111 条均为既有 warning/note（110 warning + 1 note），0 error，未命中本轮改动文件 |

本轮新增 27 个测试：`RegistrySerializerTest`（10）、`RegistrySnapshotBuilderTest`（17）。

## 3. Git 变更范围

```text
$ git branch --show-current
main
$ git rev-parse HEAD
26751422bf17ec51908dcfde274c7a973044d602
$ git diff --stat HEAD
 .../data/settings/ProjectDraftStore.kt             | 25 +++++++++++++++++++++-
 .../domain/repository/ProjectDrafts.kt             |  2 ++
 2 files changed, 26 insertions(+), 1 deletion(-)
$ git diff --check HEAD
（无输出）
```

### 3.1 本轮新增/修改文件（内容级，因均为未跟踪文件，`git diff HEAD` 不覆盖）

生产代码：

- 新增 `domain/registry/RegistryBuildResult.kt`
- 新增 `domain/registry/RegistryValidationException.kt`
- 新增 `domain/registry/RegistrySerializer.kt`
- 新增 `domain/registry/RegistrySnapshotBuilder.kt`
- 修改 `domain/model/VerifiedOutputRegistry.kt`（新增 `build` companion）

测试代码：

- 新增 `domain/registry/RegistryTestFixtures.kt`
- 新增 `domain/registry/RegistrySerializerTest.kt`
- 新增 `domain/registry/RegistrySnapshotBuilderTest.kt`

文档：

- 修改 `docs/optimization/ux-03-03-b-01-closeout/02-registry-serialization-final-proposal.md`（PROPOSAL → DECIDED + 批准记录）
- 新增 `docs/optimization/ux-03-03-b-01-d/`（本目录三份报告）

### 3.2 禁止范围核对

- 未修改 UI、ViewModel、Media3、FFmpeg、GL 同步、CompositionPlan、ExportCoordinator、生产导出路径。
- 未修改 PD-1~PD-6、D-001~D-042、其他 PENDING/UNCONFIRMED。
- 未提前实施 B-02、B-02.5、B-03。
- 未修改 `app/build.gradle.kts`、`gradle/libs.versions.toml`、Manifest、资源。
- 未 commit / reset / clean / stash；B-01-A/B/C 未提交改动保留。

## 4. NOT TESTED / 待批准

1. **Android/JVM 跨平台字节一致性**：`MessageDigest SHA-256`、String UTF-16 码元语义与 UTF-8 编码需在 Android 运行时验证，本轮仅 JVM。
2. 真机 VERIFIED 证据：样例数据均为合成夹具，不构成真机 VERIFIED；Bootstrap 结果不自动写入正式 Registry（沿用契约）。
