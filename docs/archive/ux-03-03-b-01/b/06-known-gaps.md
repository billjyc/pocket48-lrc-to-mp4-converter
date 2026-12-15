# UX-03-03-B-01-B 已知缺口与后续前置条件

## 1. B-00 审核报告原文不可取得

- 交接指令给出的结论：B-00 审核为 **PASS WITH NOTES**。
- 仓库检索：`docs/optimization/ux-03-03-b/` 仅含 R2.1.1 契约文档（01~06），未发现独立 B-00 验收报告原文及 NOTES 清单。
- 处理：不伪造 NOTES 内容，归档时明确标记「原文不可取得」；B-01-B 以 Rev.2.2 Final Patch 3 为唯一冻结契约实施，未发现阻断项。
- 后续：人工补归档 B-00 报告原文后，需回填核对 NOTES 是否对本阶段或 B-01-C 有新增约束。

## 2. Registry 序列化与 contentHash（Technical Contract Gap）

- 契约 §4.7.3 明确规范化字节表示未冻结（序列化格式、String 转义、字符编码、嵌套字段顺序、数值格式、null 编码）。
- 本轮遵守：
  - 未实现 `RegistryVersion.contentHash` 计算器；
  - 未实现规范化序列化；
  - 未实现 SHA-256；
  - `VerifiedOutputRegistry.version` 由调用方提供，不自动计算。
- 不阻塞策略解析器与匹配实现；但 B-01-C 若涉及 `contentHash` 缓存键，必须先冻结序列化契约。

## 3. CapabilityState 与「待判定」组合

- `CapabilityStateMapper.derive(Supported, Ambiguous)` 返回 `null`：五态枚举无「待判定」值，`null` 表示契约 §9.2 标记的待判定，不静默映射为 `Available`/`Unverified`。
- 契约 §3.3 双维度表写「NotQueried/QueryFailed 任意 → NotQueried/QueryFailed」，而 §9.2 对 `QueryFailed + Matched`、`NotQueried + Matched`、三类 Ambiguous 的 CapabilityState 列标记「待判定」。
  - 实现策略：状态推导按 §3.3 基础表（仅 Ambiguous 无值返回 null）；`ExportPolicyResolver` 不依赖推导结果，对上述组合直接返回 `PendingDecision`，不会把 PENDING 产品策略落为已决定策略。
  - 该解释已记录，若后续技术负责人给出不同裁决需同步调整映射与测试。

## 4. Decision ID 命名

- 契约冻结：`Ambiguous → decisionId = "ambiguous-encoder-match"`（§4.6.3）。
- 契约未固定 `QueryFailed + Matched`、`NotQueried + Matched` 的 `decisionId` 字符串；本轮使用自描述值 `"query-failed-matched"`、`"not-queried-matched"`。若后续有统一命名规范，需同步修改常量与测试。

## 5. 排序细节中契约未规定的部分

- `ExportMode` 比较契约未定义；实现对 `mode.name` 使用 UTF-16 字典序（确定性、与输入顺序无关）。
- `DeviceIdentity` 字段比较顺序采用声明顺序 `manufacturer → model → androidApi`；`OutputSpec` 采用 `width → height → fps`。
- 对 `Ambiguous.candidates` 无影响（同一查找键下这些字段相同），但会影响未来 Registry 哈希序列化前的整表排序，需在序列化契约冻结时一并确认。

## 6. 尚未裁决的产品/技术缺口（沿用契约 §11）

1. 旧项目 FPS 迁移、新项目默认 FPS、设置页是否保留「仅新建项目默认 FPS」。
2. `QueryFailed + Matched` / `NotQueried + Matched` 最终产品策略（当前统一 `PendingDecision`）。
3. `EncoderIdentity` 是否扩展能力签名字段（当前保持两字段）。
4. 多编码器 `Ambiguous` 的人工裁决流程与交互。
5. Registry 稳定序列化字节表示（见 §2）。
6. 五态查询实现绑定（DI/具体查询实现）。

## 7. 本轮未完成、属于后续阶段的事项

| 事项 | 归属 / 说明 |
|---|---|
| `VerificationCacheKey`、声明缓存与最终状态缓存、竞态保护 | B-01-C（本轮禁止） |
| 业务执行层二次校验、导出前拦截 | 后续导出接线阶段（本轮禁止改导出路径） |
| MediaCodec 实际探测、编码器选择 | 后续阶段（本轮禁止） |
| 输出规格浮层、ViewModel 状态接线 | 后续阶段（本轮禁止） |
| FPS 业务合法性校验器 | 本轮仅做严格类型解析；业务校验独立于解析，未实现 |
| 缓存持久化 | 后续阶段（本轮禁止） |

## 8. NOT TESTED / UNCONFIRMED

1. Android AOSP `org.json` 对文本解析整数字面量是否恒以 `Integer` 表示（契约 §5.2 / §12.9）——需真机/模拟器实测。
2. `ProjectDraftStore` 草稿端到端持久化（含 `frameRateFps` 在 `replace`/`rename`/`updateStyle`/`updateVideo`/`updateExportMode`/`updatePosition` 后的保留）——仅完成代码审计与纯 JVM 解析测试，真机仪器化验证未执行。
3. 真机编码器探测与导出验证——不在本轮范围。

## 9. B-01-C 前置条件

1. 冻结 Registry 规范化字节表示契约，确定 `contentHash` 算法输入与排序细节（含 §5 未规定项），否则不得实现/验收 `contentHash`。
2. 明确 `VerificationCacheKey` 结构，并复用同一 `RegistryVersion` 来源。
3. 确认 B-00 NOTES 原文无新增约束。
4. 确认 `CapabilityState` 待判定组合与 `decisionId` 命名是否需要统一调整。
5. 决定业务层二次校验与缓存/竞态的归属阶段，再接入导出路径。
