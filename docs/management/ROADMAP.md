# 路线图

状态定义见 QUALITY_GATES.md；阶段数不是工作量百分比。

| 阶段 | 状态 | 依赖/说明 |
|---|---|---|
| Phase 1–9 | 历史实现记录待普查 | README/历史报告不足以证明全部验收 |
| Phase 10.2 | 有 remux 选型及构建配置证据 | 长回放证据待完整复核 |
| Phase 10.4/10.5 | 历史实施/回归记录待普查 | 长时、性能及兼容缺口 #5 |
| Phase 11 后端 11.1–11.4 | 已实现主体及隔离云联调（f53bd3b） | 生产部署、实际能力及人工质量待确认；不重做 |
| Phase 11 Android AI-01 / AI-02 | P1，下一轮主线 #25/#26 | UX-05 阶段验收后启动；此前不开展协议/Mock 实施 |
| Phase 11 Android AI-03 | P1，#27 | 依赖 #25/#26 + 媒体合成与产物门禁 |
| Phase 11.6 | 暂缓 | ASR 仅分析，不实现本地字幕 |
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
| UX-03-04 | 已批准，待实施/验收 | PD-1 后续三项已批准，其他待决契约不变 |
| UX-03-05 | 必要回归 | 按既有质量门禁完成，先于 AI 启动 |
| UX-04/05 | AI 前置阶段 | 按既有范围实施与验收，UX-05 结束后启动 AI |
| UX-06 非关键 UI 优化 | 后移 | 不作为 AI 启动门禁；保留适用的阻塞整改与发布门禁 |

## 交付里程碑（精益模式，2026-12-16 批准）

| 里程碑 | 包含原阶段 | 用户可见交付/退出条件 |
|---|---|---|
| M1 输出规格功能 | B-02.5 + B-03，独立部分可并行 | 顶栏规格浮层真实选择/确认/取消；首批四组候选设备证据。UI 夹具不等同实际标准档导出可用；只有获批准正式记录与实际导出证据才宣称对应规格可用。未通过或无证据组明确列出。 |
| M2 导出稳定性 | B-04 | 按冻结契约实现实际编码器捕获/核验与产物验证，必要失败恢复及已有导出回归。 |
| M3 联合验收 | B-05 | 多设备/规格/模式、长视频与关键用户路径联合回归，集中复核技术债及发布门禁；发布需用户批准。 |

下一步（项目所有者确认，2026-12-16）：UX-03-04 → UX-03-05 必要回归 → UX-04 → UX-05 阶段验收 → AI-01 #25 + AI-02 #26（启动后 Mock 可独立并行；真实联调依赖后端部署实际 capabilities）→ AI-03 #27。P1 优先级保持，UX-05 验收前不提前实施 AI（含协议/Mock）。真实导出/持久化/授权门禁与 #5 发布证据不可跳过；UX-06 非阻塞优化与 P2 可后移。B-05 阶段验收已关闭，不代表 M1 正式标准档可用或 M3 完整发布退出门禁满足。6 条 iQOO 最终构建候选仍待人工审核，正式 Registry 为空。不得自动开通生产服务、付费分析、正式记录或正式发布。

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

已批准 PD-1 后续：合法项目 FPS 优先；缺失时继承可恢复的合法历史全局 FPS，否则 30 FPS；新项目默认 30 FPS；移除设置全局 FPS 编辑入口。保留待决：PD-3 回退关闭阈值；QueryFailed/NotQueried + Matched、Ambiguous 人工裁决；编码器身份扩展；CFR/VFR 容差；实际编码器选择保证。以权威契约原文为准，不由此表裁决。

AI 前端需求任务：[#25 音频及任务接入](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/25)、[#26 AI 工作台](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/26)、[#27 高光审核与本地批量导出](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/27)。后台接口快照及联调协议见 [Android 接入指南](../roadmap/muke-next/shared/PHASE11_ANDROID_GUIDE.md)。11.6 保持暂缓。
