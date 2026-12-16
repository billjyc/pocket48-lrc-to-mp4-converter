# 路线图

状态定义见 QUALITY_GATES.md；阶段数不是工作量百分比。

| 阶段 | 状态 | 依赖/说明 |
|---|---|---|
| Phase 1–9 | 历史实现记录待普查 | README/历史报告不足以证明全部验收 |
| Phase 10.2 | 有 remux 选型及构建配置证据 | 长回放证据待完整复核 |
| Phase 10.4/10.5 | 历史实施/回归记录待普查 | 长时、性能及兼容缺口 #5 |
| Phase 11 | 规划与实现状态待核实 | AI 等不进入当前 UX 范围 |
| UX-03-01/02 | 历史阶段完成记录待源码复核 | 保留历史结论 |
| UX-03-02.1 | 报告级附注通过 | 历史仪器化、迁移与设备限制 #5 |
| UX-03-03-A | 已有实施记录，待完整复核 | 顶栏入口 |
| UX-03-03-B-00 | 附注通过（交接记录） | 原 NOTES 待归档 |
| B-01-A/B/C/Closeout/D | 主体通过，接线附注 | main 0d86fdab 已含源码与报告 |
| B-02-A | 已完成，报告级附注通过（#1） | Android 查询、Registry 同源/不可变、DI |
| B-02-B | PASS WITH NOTES（#2，db54310a） | A 验收后，项目 FPS / ViewModel |
| B-02-C | PASS WITH NOTES（#2，531f620） | 业务门禁、执行前校验及 C-R01–04 关闭 |
| B-02.5 | 已关闭（#3） | A 实际查询就绪；独立 Bootstrap，不依赖 B-04 |
| B-03 | 已完成（#4） | B-02 已通过；UI/夹具与 B-02.5 独立推进 |
| B-04 | 已完成（#4；#18/#19 已关闭） | B-02 后；编码器捕获、产物验证 |
| B-05 | PASS WITH NOTES（#4 已关闭；5677c01 / cfa7f92） | B-03+B-04；真机联合验收及 Registry 审核 |
| UX-03-04 | 下一阶段，关键决策待批准 | 配置迁移，不改变待决契约 |
| UX-03-05 | PLANNED | UX-03-04 后最终回归及发布证据 |

## 交付里程碑（精益模式，2026-12-16 批准）

| 里程碑 | 包含原阶段 | 用户可见交付/退出条件 |
|---|---|---|
| M1 输出规格功能 | B-02.5 + B-03，独立部分可并行 | 顶栏规格浮层真实选择/确认/取消；首批四组候选设备证据。UI 夹具不等同实际标准档导出可用；只有获批准正式记录与实际导出证据才宣称对应规格可用。未通过或无证据组明确列出。 |
| M2 导出稳定性 | B-04 | 按冻结契约实现实际编码器捕获/核验与产物验证，必要失败恢复及已有导出回归。 |
| M3 联合验收 | B-05 | 多设备/规格/模式、长视频与关键用户路径联合回归，集中复核技术债及发布门禁；发布需用户批准。 |

下一步：UX-03-04 配置迁移（先核对和批准 PD-1 后续等产品决策），继而 UX-03-05 最终回归。B-05 阶段开发验收已关闭，不代表 M1 正式标准档可用或 M3 完整发布退出门禁满足。6 条 iQOO 最终构建候选仍待人工审核，正式 Registry 为空；#5 保留发布缺口，#22/#23 为独立 P2；不再增加 B-05 修订阶段。冻结契约不变。

## 需求池与风险

GitHub Issue 为任务状态来源，本文只保留索引和风险，不重复维护独立任务状态。

| Issue | 优先级（管理建议） | 内容 |
|---|---|---|
| [#1](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/1) | 已完成记录 | Android 能力/Registry/缓存接线；N01–03 |
| [#2](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/2) | 已关闭 | 项目 FPS/ViewModel 与业务门禁已验收（附注） |
| [#3](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/3) | 已关闭 | 独立 Bootstrap |
| [#4](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/4) | 已关闭（阶段开发验收） | B-03 浮层、B-04 验证、B-05 设备矩阵与非阻塞附注盘点 |
| [#5](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/5) | 独立 QA，OPEN | 历史回归、文档、长视频、正式发布证据 |
| [#20](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/20) / [#21](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/21) | 已关闭 | N1/N2 定向修复复验 |
| [#22](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/22) / [#23](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/23) | P2，OPEN | 极端自定义规格与取证工具发布行为 |

保留待决：PD-1 旧项目 FPS 迁移/新默认；PD-3 回退关闭阈值；QueryFailed/NotQueried + Matched、Ambiguous 人工裁决；编码器身份扩展；CFR/VFR 容差；实际编码器选择保证。以权威契约原文为准，不由此表裁决。

后续产品需求候选：直播高光、语音/字幕等需先核查已实现范围及优先级，不作为本轮批准范围。
