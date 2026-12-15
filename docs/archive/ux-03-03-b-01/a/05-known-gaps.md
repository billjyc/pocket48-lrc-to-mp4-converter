# UX-03-03-B-01-A 已知缺口与前置条件

## 1. B-00 验收报告未在仓库中发现

任务要求核对「本次 B-00 PASS WITH NOTES 的完整验收报告」，但仓库内 `docs/optimization/ux-03-03-b/` 仅含 6 份 R2.1.1 文档（01~06），未发现独立的 B-00 验收报告或 NOTES 清单。

处理：以冻结契约 `06-r2.1.1-errata-rev2.2.md`（Rev.2.2 Final Patch 3）为唯一权威依据实施；其 §10 明确「领域模型 / CapabilityState / CapabilityQueryResult / ExportPolicyResolution / Ambiguous 匹配模型 / RegistryVersion 数据模型均『可启动（无阻断）』」，故本阶段数据模型实现无阻断。

待办：若 B-00 报告 NOTES 存在额外约束，须人工回填核对，避免后续阶段遗漏。

## 2. Registry 稳定序列化字节表示缺口（Technical Contract Gap）

契约 §4.7.3 明确：`RegistryVersion.contentHash` 的规范化字节表示尚未定义（序列化格式、String 转义、字符编码、嵌套字段顺序、数值格式、null 编码均未定）。

本轮落实：

- `RegistryVersion` 仅实现 `schemaVersion + contentHash` 数据模型。
- 未实现 `contentHash` 计算器，未实现规范化序列化，未实现 SHA-256。
- 该缺口不阻断 B-01-A。

## 3. 尚未解决的问题（沿用契约 PENDING / UNCONFIRMED）

1. 旧项目 FPS 迁移策略、新项目默认 FPS、设置页是否保留「仅新建项目默认 FPS」（PD-1 后续）。
2. `QueryFailed + Matched` / `NotQueried + Matched` 的最终产品策略（`PendingDecision`）。
3. `EncoderIdentity` 是否需扩展能力签名字段（§6.3）。
4. 多编码器 `Ambiguous` 的人工裁决流程与交互（§4.6）。
5. Registry 稳定序列化字节表示（§4.7.3）。
6. Android AOSP `org.json` 对整数字面量是否恒以 `Integer` 表示（§5.2，需 B-01 真机实测）。

## 4. B-01-B 前置条件

B-01-A 已交付以下可复用基础：

- 全部领域模型（设备/编码器/环境/输出规格/Registry/能力状态/策略结果）。
- `ProjectDraft.frameRateFps` 及其持久化读写。
- `parseFrameRateFps` 严格类型解析。

B-01-B 开工前仍需：

1. 确认 B-00 报告 NOTES（若有）无新增约束。
2. 冻结 Registry 序列化字节表示契约（否则 `contentHash` 计算不可验收，见 §4.7.3）。
3. 明确 `EncoderIdentity` 扩展（§6.3）与 `Ambiguous` 裁决流程（§4.6）是否需要先裁决，避免 B-01-B 策略矩阵依赖未决项。
