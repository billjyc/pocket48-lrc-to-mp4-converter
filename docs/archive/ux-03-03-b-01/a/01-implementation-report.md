# UX-03-03-B-01-A 实施报告

- 阶段：UX-03-03-B-01-A（领域模型与数据契约实现）。
- 基线：`main @ 26751422bf17ec51908dcfde274c7a973044d602`。
- 权威契约：`docs/optimization/ux-03-03-b/06-r2.1.1-errata-rev2.2.md`（Rev.2.2 Final Patch 3）。

## 1. 结论

PASS。

本轮只实现已冻结的领域模型、数据契约与纯 JVM 单元测试；未实现 ExportPolicyResolver、MediaCodec 探测、Registry SHA-256/规范化序列化，未改动导出执行路径、导出 UI 与产品决策。

## 2. 新增文件清单

生产代码（`app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/`）：

| 文件 | 类型 |
|---|---|
| `DeviceIdentity.kt` | `DeviceIdentity` |
| `EncoderIdentity.kt` | `EncoderIdentity` |
| `DeviceEnvironmentFingerprint.kt` | `DeviceEnvironmentFingerprint` |
| `ResolutionPreset.kt` | `ResolutionPreset` |
| `OutputSpec.kt` | `OutputSpec` |
| `OutputPresets.kt` | `OutputPresets` |
| `VerifiedOutputRecord.kt` | `VerifiedOutputRecord` |
| `RegistryVersion.kt` | `RegistryVersion` |
| `CapabilityQueryResult.kt` | `CapabilityQueryResult` |
| `CapabilityState.kt` | `CapabilityState` |
| `EnvironmentResolution.kt` | `EnvironmentResolution` |
| `VerifiedMatchResult.kt` | `VerifiedMatchResult` |
| `SpecCategory.kt` | `SpecCategory` |
| `ExportPolicy.kt` | `ExportPolicy` |
| `ExportPolicyResolution.kt` | `ExportPolicyResolution` |

生产代码（`data/settings/`）：`ProjectDraftStore.kt` 内新增纯函数 `parseFrameRateFps`。

测试代码（`app/src/test/java/com/pockt48/lrc_to_cc_video/`）：

| 文件 | 覆盖 |
|---|---|
| `domain/model/DeviceIdentityTest.kt` | 字段相等、设备区分 |
| `domain/model/EncoderIdentityTest.kt` | 两字段身份约束 |
| `domain/model/DeviceEnvironmentFingerprintTest.kt` | 指纹字段一致性 |
| `domain/model/OutputPresetsTest.kt` | 分辨率预设、帧率预设、OutputSpec |
| `domain/model/VerifiedOutputRecordTest.kt` | 记录字段一致性 |
| `domain/model/RegistryVersionTest.kt` | schemaVersion/contentHash 模型 |
| `domain/model/CapabilityQueryResultTest.kt` | 四态 |
| `domain/model/CapabilityStateTest.kt` | 五态 |
| `domain/model/EnvironmentResolutionTest.kt` | 三态 |
| `domain/model/VerifiedMatchResultTest.kt` | 五态 |
| `domain/model/ExportPolicyResolutionTest.kt` | Resolved/PendingDecision/ExportPolicy/SpecCategory |
| `domain/repository/ProjectDraftFrameRateTest.kt` | ProjectDraft.frameRateFps 独立性 |
| `data/settings/FrameRateJsonTest.kt` | parseFrameRateFps 严格类型解析（旧数据兼容） |

## 3. 修改文件清单

| 文件 | 修改内容 |
|---|---|
| `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/repository/ProjectDrafts.kt` | `ProjectDraft` 新增 `frameRateFps: Int? = null` |
| `app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/ProjectDraftStore.kt` | 新增 `parseFrameRateFps`；`restore()` 读取、`replace()` 写入项目级帧率 |

## 4. 关键技术决策

1. 全部模型放入 `domain/model/`，`internal` 可见性，纯 Kotlin，不依赖 Android / MediaCodec / Media3。
2. `ProjectDraft.frameRateFps` 采用 `Int? = null`：旧草稿无字段回落 null；写入时仅在非 null 时落盘（与既有 `exportMode` 一致）。
3. FPS 读取与业务校验分离：`parseFrameRateFps` 只做类型/范围解析（Int/Long 兼容，超范围与非整数拒绝），不混入预设集合/24-25 门禁等业务规则。
4. 未实现 `VerifiedOutputRegistry` 容器对象（属数据/仓储层，B-01-B/C 范畴），仅实现两条冻结数据模型 `VerifiedOutputRecord`、`RegistryVersion`。
5. `RegistryVersion.contentHash` 仅作为字符串字段保留，未实现任何哈希计算或规范化序列化（遵守 §4.7.3 Technical Contract Gap）。

## 5. 验证结果

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | SUCCESS（268 个 JVM 测试，0 失败，0 错误） |
| `./gradlew :app:assembleDebug` | SUCCESS |
| `./gradlew :app:lintDebug` | SUCCESS（无新增 lint 错误/警告，报告见 `app/build/reports/lint-results-debug.html`） |

## 6. 验收状态

- [x] 所有已冻结领域模型实现完成。
- [x] 未擅自增加字段或状态。
- [x] 未修改产品决策。
- [x] 纯 JVM 测试通过（本阶段新增 40 个用例）。
- [x] 原有测试无回归（全量 268 个通过）。
- [x] Debug 构建通过。
- [x] Lint 通过。
- [x] 生产导出路径未受影响（未改动 Media3ExportEngine / CompositionPlan / ExportCoordinator / 导出 UI）。
- [x] Registry 哈希实现保持暂缓。
- [x] B-01-B / B-01-C 未提前实施。

## 7. 尚未解决的问题

见 `05-known-gaps.md`。
