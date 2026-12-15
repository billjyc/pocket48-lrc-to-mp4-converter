# UX-03-03-B-01-A 测试报告

## 1. 执行命令与结果

```text
./gradlew :app:testDebugUnitTest
```

- 结果：SUCCESS。
- 全量 JVM 测试：268 个，0 失败，0 错误。
- 本阶段新增 JVM 测试：40 个，全部通过。

## 2. 新增测试清单

| 测试类 | 用例数 | 覆盖点 |
|---|---:|---|
| `DeviceIdentityTest` | 2 | 字段相等性、不同设备区分 |
| `EncoderIdentityTest` | 3 | 两字段身份、同 codecName 不同硬件属性区分 |
| `DeviceEnvironmentFingerprintTest` | 3 | 字段一致性、nullable 字段、任一字段变化即区分 |
| `OutputPresetsTest` | 3 | 分辨率预设、帧率预设、OutputSpec 字段 |
| `VerifiedOutputRecordTest` | 2 | 记录字段一致性、载荷变化 |
| `RegistryVersionTest` | 3 | schemaVersion/contentHash 模型、版本区分 |
| `CapabilityQueryResultTest` | 3 | 四态、对象态区分、Supported 载荷 |
| `CapabilityStateTest` | 1 | 五态 |
| `EnvironmentResolutionTest` | 2 | 三态、Ready 载荷 |
| `VerifiedMatchResultTest` | 3 | 五态、Matched/Ambiguous 载荷、状态区分 |
| `ExportPolicyResolutionTest` | 6 | ExportPolicy 四值、SpecCategory 三值、Resolved/PendingDecision、不静默转换 |
| `ProjectDraftFrameRateTest` | 3 | 项目级 FPS 默认 null、独立承载、与 OutputPreferences 独立 |
| `FrameRateJsonTest` | 6 | parseFrameRateFps 严格类型解析（缺失/JSON null/Int/Long/超范围/非整数） |

合计：40 个。

## 3. 未覆盖项（按本阶段范围有意排除）

- 完整 `ExportPolicyResolver` 策略矩阵（属 B-01-B）。
- Registry SHA-256 / 规范化序列化（属 B-01-B/C，且序列化契约仍为 Technical Contract Gap）。
- `Ambiguous.candidates` 稳定排序器（属 B-01-B）。
- `EncoderIdentity` 去重/冲突规则（属 B-01-B）。
- `ProjectDraftStore` 的端到端持久化（需 Android 仪器化，非纯 JVM）。

## 4. 回归

- 既有测试未做删除、弱化或跳过，全量 `testDebugUnitTest` 通过。
