# B-02 / B-02.5 就绪情况报告

> 本报告仅做就绪核查，不提前实施 B-02、B-02.5、B-03、B-04，不修改 UI/ViewModel/生产导出路径。

## 1. 就绪项逐项核查

| # | 能力 | 状态 | 现有文件/实现 | 缺口与后续归属 |
|---|---|---|---|---|
| 1 | 实际设备声明能力查询接口及实现 | **已具备（部分）** | `data/export/AvcEncoderCapabilities.kt`：`avcSurfaceEncoders()`（MediaCodecList 枚举）+ `AvcSurfaceEncoder.supports(w,h,fps)` | 尚未投影为 `CapabilityQueryResult`（需在 B-02 新增从 `AvcSurfaceEncoder` → `EncoderIdentity`/`CapabilityQueryResult.Supported` 的映射） |
| 2 | 环境指纹采集接口 | **缺失** | 仅 `domain/policy/DeviceEnvironmentResolutionMapper`（纯函数）；无 `data/` 采集器读取 `Build.FINGERPRINT`、Media3 版本、pipelineVersion | B-02 新增环境采集器，接入 mapper |
| 3 | Registry 数据与版本一致快照来源 | **缺失** | 仅 `domain/model/VerifiedOutputRegistry`（数据模型）+ `domain/cache/RegistryVersionSource`（接口）；无生产实现与内置记录 | B-02 提供 `RegistryVersionSource` 实现 + 内置 `VerifiedOutputRegistry`；`contentHash` 仍待序列化契约冻结 |
| 4 | `CapabilityQueryCoordinator` 的 DI 绑定条件 | **缺失** | `di/EditorModule.kt` 无 `CapabilityQueryCoordinator`/`DeclarationCache`/`VerificationCache`/`RegistryVersionSource` 绑定 | B-02 在 `EditorModule` 或新增 `di/` 模块提供 `@Provides/@Binds` |
| 5 | ViewModel 消费 `Superseded`/`PendingDecision`/`token` 接线 | **缺失** | `ui/editor/EditorUiState.kt`、`EditorViewModel.kt` 无能力策略字段/事件 | B-02/B-03 在 ViewModel/UiState 增加 `CapabilityResolution`（含 token）消费，并在应用前再校验 `isCurrent(token)` 与项目快照 |
| 6 | 编码器选择接线 | **缺失** | 未找到 `EncoderSelector`/`CapturingEncoderFactory` 生产接线（契约 UNCONFIRMED 是否保证指定编码器被采用） | B-02/B-02.5 独立测试捕获机制，不依赖 B-04 |
| 7 | 纯弹幕回退关闭量化门槛 | 未冻结 | PD-3 PENDING | 不在 B-02，继续 PENDING |

## 2. 关键结论

- 领域层（B-01-A/B/C）已冻结：模型、策略解析、匹配、规范化、两层缓存、竞态保护均已就绪且纯 JVM 测试通过。
- 数据/装配层仍有缺口：环境采集、声明查询投影、Registry 版本/数据源、DI 绑定、ViewModel 消费均未实现，属 B-02/B-03。
- 声明能力查询的底层枚举（`avcSurfaceEncoders`）已存在，B-02 只需做投影与缓存接入，无需重写 MediaCodec 枚举。

## 3. 阻塞项（B-02 开工前）

1. **Registry 序列化契约未冻结**（§4.7.3）：`RegistryVersion.contentHash` 计算器不可实现/验收。若 B-02 需要真实版本快照，需先批准 `02-registry-serialization-final-proposal.md` 或明确用测试夹具版本。
2. **B-00/B-01 各阶段 NOTES 原文未取得**：需人工补归档后核对是否新增约束。
3. **`decisionId` 命名**：`query-failed-matched`/`not-queried-matched` 为自描述值，非契约冻结字符串，需确认。
4. **`EncoderIdentity` 扩展（§6.3）与 `Ambiguous` 裁决流程（§4.6）** 未裁决，可能影响 B-02 多编码器场景交互。
5. **真实多线程并发安全**：B-01-C 的 Mutex/AtomicLong 属纯 JVM 串行化证明，生产多线程接入需复核。

## 4. B-02 / B-02.5 实施边界（建议，不提前执行）

- **B-02**：新增环境采集器（`data/`）→ `DeviceEnvironmentResolutionMapper`；新增 `AvcSurfaceEncoder` → `CapabilityQueryResult` 投影；提供 `RegistryVersionSource`/`VerifiedOutputRegistry` 数据源；DI 绑定缓存与协调器；`VerificationCacheKey` 版本来源与 `VerifiedRecordLookup` 共用同一版本。
- **B-02.5**：独立 Bootstrap 路径，用独立测试捕获机制（`Codec.getName()` 绑定任务 ID），**不依赖 B-04 生产 `CodecFactoryDecorator`、不依赖已有 VERIFIED 记录**。
- **B-03**：五态 UI 用测试夹具覆盖，不依赖正式 Registry 记录；消费 `CapabilityResolution` 前再校验 token 与项目快照。

## 5. 明确未实施

- 未修改 UI、ViewModel、Media3、FFmpeg、GL 同步、CompositionPlan、ExportCoordinator、生产导出链路。
- 未实现正式 `contentHash` 计算器 / 规范化序列化。
- 未处理旧项目 FPS 迁移与新项目默认 FPS。
- 未裁决 PENDING / UNCONFIRMED。
- 未提前实施 B-02 / B-02.5 / B-03 / B-04。
