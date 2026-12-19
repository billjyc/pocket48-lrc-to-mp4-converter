# 路线图


## 当前 AI-INT G4 推进（2026-12-19，精简研发模式 V2）

- Backend PR #3（ONEJOB 与测试隔离修复）及 Android 文档 PR #64 均已合并。Backend 最新已审提交 `d4f298c`；Backend 合并提交 `e04fbcb`；Android 合并提交 `0e31432`。
- G4-B-ONEJOB 与测试隔离整改完成；证据为 Backend pytest 743 passed、0 failed、0 skipped，CI run 50430621595 success。此为代码/测试证据，不等于生产部署或真机 VERIFIED。
- **下一项直接交付：G4-B 单次真实联调**。取消独立 G4-B-OPS-PREFLIGHT 阶段；将必要检查合并到真实联调执行前的一张短 checklist，不再重复全项目审计或重跑未变更模块。
- 一次性硬门禁、CNY 5.00 预算、unknown 不重试、样本身份与 HTTPS/API/Worker 必要检查保留。主账号 OSS 凭据沿用所有者既有风险例外，不重复要求重新决策，但必须在执行摘要中明示其非最小权限状态。
- 真实 ASR/LLM、上传及创建任务仍须在执行前向所有者展示样本、范围、费用上限、风险和停止条件，并取得本次明确确认；此前授权不等于本轮自动执行。
- AI-03 剪辑联动、字幕及媒体导出架构不属于本次 G4-B 真实联调范围。

研发规则详见 [精简研发模式 V2](LEAN-DELIVERY-MODE-V2.md)。本节为当前有效状态，早期 G4 预检/阻塞记录保留为历史证据，不再作为重复创建准备阶段的依据。

状态定义见 QUALITY_GATES.md；阶段数不是工作量百分比。

| 阶段 | 状态 | 依赖/说明 |
|---|---|---|
| Phase 1–9 | 历史实现记录待普查 | README/历史报告不足以证明全部验收 |
| Phase 10.2 | 有 remux 选型及构建配置证据 | 长回放证据待完整复核 |
| Phase 10.4/10.5 | 历史实施/回归记录待普查 | 长时、性能及兼容缺口 #5 |
| Phase 11 后端 11.1–11.4 | 已实现主体及隔离云联调（f53bd3b） | 生产部署、实际能力及人工质量待确认；不重做 |
| Phase 11 Android AI-01 / AI-02 | P1，下一轮主线 #25/#26 | UX-05 #31/#33 已关闭，READY（含协议/Mock）；可并行 |
| Phase 11 Android AI-03 | P1，#27 | 依赖 #25/#26、D2 #36（剪辑联动前验收）+ 媒体合成与产物门禁 |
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
| UX-03-04 | PASS WITH NOTES（ea86eb7/7201af3/bbc261a3） | 源码审查、CI 成功；NOH 定向报告通过，iQOO 和联合回归转 #28 |
| UX-03-05 | PASS WITH NOTES（#28 已关闭；ee57b345/d953f962） | NOH 92/92、CI 成功；iQOO 与人工发布证据转 #5 |
| UX-04 | PASS WITH NOTES（#30 已关闭） | 联合回归见 UX-05；发布缺口 #5 |
| UX-05 | PASS WITH NOTES，#31/#33 已关闭 | PR #34 已合并；CI #77 success，D1–D3 已批准 |
| D2 模板时间保护 | P1 #36 | AI 剪辑联动前验收；不阻塞 AI-01/02 基础开发 |
| D3 统一任务中心 | P2 #37，后续 | AI 基础落地后规划；不单独扩建导出历史 |
| UX-06 非关键 UI 优化 | P2 #35 D1 后移 | 默认画面统一配置；不改变强制发布门禁 |

## 交付里程碑（精益模式，2026-12-16 批准）

| 里程碑 | 包含原阶段 | 用户可见交付/退出条件 |
|---|---|---|
| M1 输出规格功能 | B-02.5 + B-03，独立部分可并行 | 顶栏规格浮层真实选择/确认/取消；首批四组候选设备证据。UI 夹具不等同实际标准档导出可用；只有获批准正式记录与实际导出证据才宣称对应规格可用。未通过或无证据组明确列出。 |
| M2 导出稳定性 | B-04 | 按冻结契约实现实际编码器捕获/核验与产物验证，必要失败恢复及已有导出回归。 |
| M3 联合验收 | B-05 | 多设备/规格/模式、长视频与关键用户路径联合回归，集中复核技术债及发布门禁；发布需用户批准。 |

下一步（项目所有者最新确认）：UX-03-04 / UX-03-05 / UX-04 已阶段验收 → UX-05 #34 已合并关闭 → AI-01 #25 / AI-02 #26 → AI-03 #27（D2 #36 必须在实际剪辑联动前验收）。D3 #37 在 AI 基础后规划；D1 #35 UX-06。AI 保持 P1，UX-05 前不提前实施协议或 Mock；启动后可独立并行 Mock，真实联调依赖后端实际 capabilities。真实导出/持久化/授权门禁与 #5 发布证据不可跳过；UX-06 非阻塞优化与 P2 可后移。B-05 阶段验收已关闭，不代表 M1 正式标准档可用或 M3 完整发布退出门禁满足。6 条 iQOO 最终构建候选仍待人工审核，正式 Registry 为空。不得自动开通生产服务、付费分析、正式记录或正式发布。

## 2026-12-17 已批准产品决策
以 [决策索引](PROJECT_CONTEXT.md#ux-05-产品决策2026-12-17批准) 及 GitHub Issue 为准：[#35 D1](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/35)、[#36 D2](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/36)、[#37 D3](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/37)。审批不等同实施完成，不扩大在途任务、不自动发布。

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
