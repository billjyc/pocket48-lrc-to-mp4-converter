# UX-03-03-B-01-B 契约追溯

权威契约：`docs/optimization/ux-03-03-b/06-r2.1.1-errata-rev2.2.md`（Rev.2.2 Final Patch 3），辅以 01~04 R2.1.1 文档与 `shared/CONTRACT.md`、`shared/ENGINEERING.md`。

## 1. 实现与契约对照

| 实现 | 契约条款 | 落实要点 |
|---|---|---|
| `ExportPolicyResolver.resolve` | §3.5.1、§9.1 | 顺序：Unsupported 前置硬禁止 → 环境状态 → 防御性 → 24/25 FPS 门禁 → 通用矩阵 |
| `ExportPolicyResolver` 通用矩阵 | §9.2、§3.3、§7.3 | 标准预设与历史/自定义差异；三种 Ambiguous 组合 → `PendingDecision`；`QueryFailed/NotQueried + Matched` → `PendingDecision` |
| `ExportPolicyResolver` FPS 门禁 | §3.5.1、§3.5.2、§3.5.3 C/E | `NotMatched → Block`；`Ambiguous → PendingDecision`；`Matched` 仅通过门禁；Custom 不绕过 |
| `ExportPolicyResolver` Unsupported | §3.5.1(1)、§3.5.2、§9.2 | 无条件 `Resolved(Block)`，覆盖 Pending/Incomplete/Ready、五类匹配结果、全部 FPS、三种类别 |
| `CapabilityStateMapper.derive` | §3.3、03-capability-matrix §1 | 四态查询 → 五态最终状态；Supported+无匹配/环境不匹配 → Unverified；Supported+Ambiguous 无冻结状态 → `null`（待判定） |
| `ExportPolicyResolution` 使用 | §3.6.2~§3.6.4 | `Resolved(policy)` 与 `PendingDecision(decisionId, reason)` 分离；不把 PENDING 转 Allow/AllowWithWarning/Block/ResolveThenDecide |
| `VerifiedRecordLookup.lookup` | §4.2、§4.3、§4.6.2、§4.6.4 | 五要素查找键（Device + Environment + Spec + Mode + RegistryVersion）；`encoder` 为载荷不参与键；`Supported(encoders)` 才过滤；0/1/多 → NotMatched/Matched/Ambiguous |
| `VerifiedOutputRegistry` | §4.1、§4.3 | 版本为整份 Registry 属性；不向 `VerifiedOutputRecord` 增加 `registryVersion` |
| `VerifiedRecordLookup` 版本检查 | §4.3.1~§4.3.4 | 快照版本 ≠ 当前版本 → `NotMatched`，旧记录不跨版本复用 |
| `EncoderIdentityNormalizer` | §6.1~§6.3 | 两字段身份；完全相同去重；同名不同硬件 → `Conflict`；稳定排序 `codecName → hardwareAccelerated` |
| `DeviceEnvironmentResolutionMapper` | §3.4、§6.2 | 规范化成功 → `Ready`；冲突 → `Incomplete` |
| `VerifiedOutputRecordOrder` | §4.6.6、§4.7.1 | `device → spec → mode → encoder → verifiedAtUtc → environment → evidenceRef`；nullable null 优先；String UTF-16；Boolean false<true；List 逐项比较；avcEncoders 规范化排序 |
| `parseFrameRateFps` warning 诊断 | §5.3、§5.4、§5.5、§5.6 | 严格类型解析 Int/Long；超范围/非整数拒绝并记录诊断日志；缺失/JSON null 不告警；不静默转 0/30；与业务校验分离 |

## 2. §13.2 验收清单（B-01-B 责任项）

| 条目 | 状态 | 证据 |
|---|---|---|
| 领域模型、状态枚举、查询结果与验证记录的数据结构符合契约 | PASS | B-01-A 模型 + 本轮 `VerifiedOutputRegistry`；`02-model-inventory` |
| `ExportPolicyResolver` 按 §3.5/§9.1 唯一顺序实现 | PASS | `ExportPolicyResolver.kt`；`ExportPolicyResolverTest` |
| 业务执行层另有必要的二次校验 | 未实施（不在 B-01-B 范围，导出路径禁止改动） | 仅记录于 `06-known-gaps.md` |
| §3.5.3 A 组 10 个防御性组合 | PASS | `defensiveEnvironmentMatchHandlingCoversAllFrameRatesBeforeTheFpsGate` |
| §3.5.3 D 组 3×5 组合 × 5 FPS × 3 类别 = 225 断言 | PASS | `unsupportedAlwaysReturnsBlockAcrossTheFullCrossMatrix` |
| §3.5.3 C/E 组 FPS 门禁、Custom、D-007/PD-6 | PASS | 对应测试方法 |
| §9.2 通用矩阵状态、规格类别与 Ambiguous 组合 | PASS | `generalMatrixMatchesSection92ForAllNonGatedFrameRates` |
| FPS 严格解析单元测试 | PASS | `FrameRateJsonTest`（11 用例） |
| `EncoderIdentity` 去重/冲突单元测试 | PASS | `EncoderIdentityNormalizerTest`（7 用例） |
| 缓存键与竞态保护单元测试 | 未实施（B-01-C） | 禁止提前实施 |
| `RegistryVersion` 数据模型 | 已完成（B-01-A） | `RegistryVersionTest` |
| 不实现、不验收 `contentHash` 序列化字节算法 | PASS（未实现） | 无 SHA-256/序列化代码 |
| 测试结果可追溯；本地验证不写入正式 Registry | PASS | 无 Registry 写入路径；`04-test-report.md` |

## 3. 本轮明确未实施的禁止项

- `ExportPolicyResolver` 之外的生产接线（UI、ViewModel、导出执行路径、业务层二次校验）。
- MediaCodec 实际探测、生产编码器选择（`EncoderSelector` / `CodecFactoryDecorator`）。
- Registry `contentHash` 计算、规范化序列化、SHA-256。
- `VerificationCacheKey`、缓存持久化、竞态保护（B-01-C）。
- 输出规格浮层、Bootstrap 流程、旧项目 FPS 迁移、新项目默认 FPS。
- 修改 `Media3ExportEngine`、`CompositionPlan`、`ExportCoordinator`、FFmpeg/GL 同步或既有导出语义。
- 修改产品决策（PD-1~PD-6、D-001~D-042）、枚举值或状态数量。
