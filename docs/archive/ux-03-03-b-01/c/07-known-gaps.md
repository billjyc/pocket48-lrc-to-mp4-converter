# UX-03-03-B-01-C 已知缺口与后续前置条件

## 1. 尚未冻结的技术契约

1. **Registry 稳定序列化字节表示**（§4.7.3 Technical Contract Gap）：`contentHash` 计算器与规范化序列化未实现、不可验收。候选方案见 `04-registry-serialization-proposal.md`（PROPOSAL）。
2. **CapabilityState 待判定组合**：`Supported + Ambiguous` 推导返回 `null`；`QueryFailed + Matched`、`NotQueried + Matched` 及三类 Ambiguous 的 `decisionId` 字符串仅 `ambiguous-encoder-match` 被契约冻结，另两个为自描述值（沿用 B-01-B）。
3. **排序细节**：`ExportMode` 比较契约未定义，实现用枚举名 UTF-16 字典序（对候选排序无影响，但影响未来 Registry 哈希前整表排序）。

## 2. 本轮未完成、归属后续阶段

| 事项 | 归属 / 说明 |
|---|---|
| 缓存线程安全（真实多线程并发） | 内存缓存单消费者设计；生产接线时补并发策略 |
| `contentHash` 计算器 + 规范化序列化 | 待 §4.7.3 序列化契约冻结 |
| 生产 MediaCodec 探测、编码器选择接线 | B-02 / B-02.5 |
| ViewModel/UI 接线（`Superseded` 信号消费、顶栏状态） | B-02 / B-03 |
| 业务执行层二次校验、导出前拦截 | 后续导出接线阶段 |
| 失败缓存期限 / 重试策略 / 持久化 | 未冻结，未擅自决定 |
| FPS 迁移与新项目默认值 | PD-1 后续，未处理 |

## 3. 未验证（NOT TESTED）

1. 生产真机 MediaCodec 探测与编码器选择。
2. 真实多线程下缓存并发安全。
3. Android `org.json` 文本解析整数字面量装箱行为（延续 B-01-B 的 UNCONFIRMED）。
4. 草稿端到端持久化（含 `frameRateFps`）真机仪器化验证（延续 B-01-A/B）。

## 4. B-02 / B-02.5 / B-03 前置条件

1. 冻结 Registry 序列化规范，确定 `contentHash` 输入与排序细节（含 §1.3 未规定项）。
2. 确认 `CapabilityState` 待判定组合与 `decisionId` 命名统一。
3. 确认 B-00/B-01 各阶段 NOTES 无新增约束（B-00 原文仍未取得）。
4. 决定缓存线程安全策略与真实异步调度器绑定。
5. 决定业务层二次校验与缓存/竞态的接线点，再接入导出路径。
