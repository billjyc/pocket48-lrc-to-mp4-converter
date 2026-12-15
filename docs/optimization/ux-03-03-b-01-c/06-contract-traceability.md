# UX-03-03-B-01-C 契约追溯

权威契约：`docs/optimization/ux-03-03-b/06-r2.1.1-errata-rev2.2.md`（Rev.2.2 Final Patch 3），辅以 01~04 R2.1.1 文档（尤其 01 §4、02 §3、04 D-038/D-039）。

## 1. 实现与契约对照

| 实现 | 契约条款 | 落实要点 |
|---|---|---|
| `DeviceEnvironmentResolutionMapper` 完整性判断 | 01-R2.1.1 §4、Rev.2.2 §3.4 | `avcEncoders` 非空、`pipelineVersion>0`、`buildFingerprint`/`media3Version` 至少其一非 null、编码器无冲突；否则 `Incomplete` |
| `DeclarationCacheKey` | 02-R2.1.1 §3（声明缓存 Key） | Device + Environment + OutputSpec；结构化值相等，不做字符串拼接 |
| `VerificationCacheKey` | 02-R2.1.1 §3（最终状态缓存 Key）+ D-038 | + ExportMode + RegistryVersion |
| `RegistryVersionSource` | Rev.2.2 §4.3、D-027/D-038 | 当前内置 Registry 版本来源接口；contentHash 计算暂缓 |
| 两层缓存接口/实现 | 02-R2.1.1 §3 | L1 存声明查询结果，L2 存验证匹配结果 |
| 缓存失效规则 | 02-R2.1.1 §3 | 环境变化两层失效；RegistryVersion 变化仅第二层；FPS/分辨率/模式走新 Key；环境 Pending/Incomplete 不缓存 |
| `RequestGenerationTracker` + `CapabilityQueryCoordinator` | 02-R2.1.1 §3「项目切换竞态」、§7 Loading 竞态 | 请求快照 + 过期结果判断；过期结果不覆盖当前状态、不污染缓存、旧 Unsupported 不阻断新规格 |
| 防御性快照 | 本阶段指令 §3.1 | 缓存键及快照中的集合避免外部可变集合修改破坏 Key |

## 2. 明确未实施（禁止项核对）

- 未实现正式 `RegistryVersion.contentHash` 计算器、规范化序列化、SHA-256。
- 未使用 `hashCode`/时间戳/随机值/固定假版本作为生产 `RegistryVersion`（仅测试夹具注入显式版本）。
- 未修改 UI、ViewModel、生产导出执行路径。
- 未实现 MediaCodec 实际探测及编码器选择接线。
- 未修改 Media3、FFmpeg、GL 同步、CompositionPlan、ExportCoordinator。
- 未处理 FPS 迁移与新项目默认值。
- 未提前实施 B-02、B-02.5、B-03。
- 未修改 PD-1~PD-6、D-001~D-042；未擅自裁决 PENDING/UNCONFIRMED。

## 3. Registry Technical Contract Gap 处理

- 仅实现 `RegistryVersion` 数据模型、结构化缓存 Key、`RegistryVersionSource` 接口、测试夹具注入与缓存失效/版本隔离测试。
- `contentHash` 计算器与规范化序列化保持**暂缓**。
- 已输出 `04-registry-serialization-proposal.md`，标记 PROPOSAL，不自动转 DECIDED、不实施。
