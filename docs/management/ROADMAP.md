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
| B-02.5 | READY（#3） | A 实际查询就绪；独立 Bootstrap，不依赖 B-04 |
| B-03 | PLANNED（#4） | B-02 后；UI 夹具不依赖真实 VERIFIED |
| B-04 | PLANNED（#4） | B-02 后；编码器捕获、产物验证 |
| B-05 | PLANNED（#4） | B-03+B-04；真机联合验收及 Registry 审核 |
| UX-03-04/05 | PLANNED | 配置迁移（须决策）及最终回归 |

下一步执行 B-02.5 独立 Bootstrap；B-02-C 已源码复验附注通过，正式 Registry 仍空，当前未达到发布门禁。正式记录必须人工审核。后续 UI 与产品需求按既有契约拆分，不重开架构设计。

## 需求池与风险

GitHub Issue 为任务状态来源，本文只保留索引和风险，不重复维护独立任务状态。

| Issue | 优先级（管理建议） | 内容 |
|---|---|---|
| [#1](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/1) | 已完成记录 | Android 能力/Registry/缓存接线；N01–03 |
| [#2](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/2) | 已关闭 | 项目 FPS/ViewModel 与业务门禁已验收（附注） |
| [#3](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/3) | 当前 P0 | 独立 Bootstrap |
| [#4](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/4) | 后续 | 浮层、验证、设备矩阵 |
| [#5](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/5) | 独立 QA | 历史回归、文档、长视频 |

保留待决：PD-1 旧项目 FPS 迁移/新默认；PD-3 回退关闭阈值；QueryFailed/NotQueried + Matched、Ambiguous 人工裁决；编码器身份扩展；CFR/VFR 容差；实际编码器选择保证。以权威契约原文为准，不由此表裁决。

后续产品需求候选：直播高光、语音/字幕等需先核查已实现范围及优先级，不作为本轮批准范围。
