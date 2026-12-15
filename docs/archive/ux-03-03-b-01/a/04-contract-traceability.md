# UX-03-03-B-01-A 契约追溯

权威契约：`docs/optimization/ux-03-03-b/06-r2.1.1-errata-rev2.2.md`（Rev.2.2 Final Patch 3）。

| 实现模型 | 契约来源 | 关键约束落实 |
|---|---|---|
| `DeviceIdentity` | 02-R2.1.1 §1 | 三字段稳定标识 |
| `EncoderIdentity` | 02-R2.1.1 §1、§6 | 保持两字段，未新增身份字段 |
| `DeviceEnvironmentFingerprint` | 01-R2.1.1 §4.1、02-R2.1.1 §1 | `buildFingerprint?/avcEncoders/media3Version?/pipelineVersion` |
| `ResolutionPreset` | 02-R2.1.1 §1 | 三字段 |
| `OutputSpec` | 02-R2.1.1 §1 | `width/height/fps` |
| `OutputPresets` | 02-R2.1.1 §1 | `RESOLUTIONS` 与 `FRAME_RATES=[24,25,30,50,60]` 冻结 |
| `ProjectDraft.frameRateFps` | 02-R2.1.1 §1、D-022/D-035 | 项目级，`Int? = null` |
| `parseFrameRateFps` | Rev.2.2 §5.3/§5.4 | 类型/范围解析与业务校验分离 |
| `VerifiedOutputRecord` | Rev.2.2 §4.1 | 含 `environment`，不含 `registryVersion` |
| `RegistryVersion` | Rev.2.2 §4.1 | `schemaVersion + contentHash`，仅数据模型，不实现哈希 |
| `CapabilityQueryResult` | Rev.2.2 §3.1 | 四态，`Supported(encoders)` |
| `CapabilityState` | Rev.2.2 §3.1 | 五态枚举 |
| `EnvironmentResolution` | Rev.2.2 §3.4/§9.3 | `Pending/Incomplete/Ready(fingerprint)` |
| `VerifiedMatchResult` | Rev.2.2 §4.6.3 | 四态 + `Ambiguous(candidates)` |
| `SpecCategory` | Rev.2.2 §9.3 | 三值 |
| `ExportPolicy` | Rev.2.2 §3.6.2/§9.3 | 四值 |
| `ExportPolicyResolution` | Rev.2.2 §3.6.2 | `Resolved(policy)` / `PendingDecision(decisionId, reason)` |

## 明确未实现（本阶段禁止项）

- `ExportPolicyResolver`（§3.5/§9.1 伪码）——B-01-B。
- MediaCodec 探测 / 编码器选择——B-01-B。
- Registry SHA-256 与规范化序列化（§4.7.3 Technical Contract Gap）——B-01-C，待序列化规范冻结。
- `VerificationCacheKey`——B-01-B/C。
