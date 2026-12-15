# 决策索引

优先使用用户明确批准的现行契约，不复制一份可漂移的决策表。

1. [Rev.2.2 Final Patch 3](../optimization/ux-03-03-b/06-r2.1.1-errata-rev2.2.md)：R2.1.1 冲突条款的最终冻结补丁。
2. [Registry 序列化批准规范](../optimization/ux-03-03-b-01-closeout/02-registry-serialization-final-proposal.md)：仅补足 §4.7.3，状态 DECIDED（2026-12-15），其余待决保留。
3. [R2.1.1 实施方案](../optimization/ux-03-03-b/02-implementation-design-r2.1.1.md)：未被补丁覆盖的实现与依赖；旧伪码不得覆盖 Final Patch。
4. R2.1.1 决策日志 D-001–D-042/PD-1–PD-6（同目录 04-decision-log-r2.1.1.md）；路径由现行契约引用，未在本轮独立全文复核。

关键索引：Unsupported 前置→环境→防御性匹配→24/25→通用矩阵；PendingDecision 不可执行；五态 CapabilityState 不等同最终权限；两层缓存键隔离；Bootstrap 不自动更新正式 Registry；兼容路径不认定 VERIFIED。

发现冲突时引用条款、记录事实和影响，ChatGPT 提出最小修订，用户批准涉及已冻结规则的改变。管理文档不能自行覆盖契约。
