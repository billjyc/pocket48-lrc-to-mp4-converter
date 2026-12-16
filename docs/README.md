# 幕刻 · 文档导航

本目录按“当前工作优先、权威契约稳定、历史证据可追溯”管理。不要把所有历史文档一次性提供给 Agent。

## 现在开发，只读这些入口

1. [当前状态](management/CURRENT_STATUS.md)：先确定已完成事项和证据等级。
2. 当前：UX-03-03-B 已阶段验收（[#4](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/4)）；UX-03-04 已批准决策。用户确认 AI 前端保持 P1；依次完成 UX-03-04、UX-03-05 必要回归、UX-04、UX-05 阶段验收后才启动（含协议/Mock 实施）： [AI-01 #25](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/25) / [AI-02 #26](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/26)，再 [AI-03 #27](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/27)；UX-06 非阻塞优化可后移，正式发布门禁不跳过。[路线图](management/ROADMAP.md)。
3. [协作规范](management/AGENT_HANDOFF.md)：实施、测试、交付。
4. [工程与决策索引](management/PROJECT_CONTEXT.md)：只在任务需要时阅读对应权威契约。

## 目录分工

| 位置 | 用途 | 维护规则 |
|---|---|---|
| [management/](management/README.md) | 当前研发、路线图、质量与任务 | 只保留必要的管理文档，Issue 管任务 |
| [roadmap/muke-next/](roadmap/muke-next/) | V3 需求包、界面、API 规划 | TRAE 规则引用，按已批准需求取用 |
| [optimization/](optimization/) | 现行技术契约及仍有依赖/验收待办的阶段资料 | 不在此重复写管理文档 |
| [adr/](adr/) | 架构决策 | 保留已批准原文 |
| [ai-skills/](ai-skills/) | Skill 源文档与路由 | TRAE 规则引用，不迁移 |
| [archive/](archive/) | 已完成阶段与历史证据 | 仅在回归、考古或审计时读取 |
| [screenshots/](screenshots/) / [ui-walkthrough/](ui-walkthrough/) | 视觉与操作证据 | 保留引用路径 |
| [TRAE_CN_Model_Guide.md](TRAE_CN_Model_Guide.md) | 模型选择历史参考 | 不作为当前价格或可用性证明 |

## 当前权威契约（路径不变）

- [UX-03-03-B Final Patch 3](optimization/ux-03-03-b/06-r2.1.1-errata-rev2.2.md)。
- [Registry 稳定序列化规范（DECIDED）](optimization/ux-03-03-b-01-closeout/02-registry-serialization-final-proposal.md)。
- [R2.1.1 实施方案](optimization/ux-03-03-b/02-implementation-design-r2.1.1.md)（未被补丁覆盖的条款）。
- 现有 PD/D/PENDING/UNCONFIRMED 不因文档整理改变。

## 历史证据

- [B-01 A/B/C/Closeout/D 统一归档](archive/ux-03-03-b-01/README.md)：25 份原样报告，含旧路径映射及固定 Git SHA。
- [早期 Phase 归档](archive/)：原有目录及素材保留。
- [移动 UX 重设计](optimization/mobile-ux-redesign/README.md)、[UX-03-02.1](optimization/ux-03-02.1/README.md)、[UX-03-03](optimization/ux-03-03/README.md)：仍有后续 UI/回归参考价值。
- [Phase 10.2](optimization/phase-10.2/)、[Phase 10.5](optimization/phase-10.5/)：媒体链路与测试依赖，保留路径；尤其 `phase-10.5/fixtures/` 被 Gradle 使用。
- 其他 optimization 目录暂保留，历史 Phase 全量引用/状态普查未完成，不因名称推断废弃。

## 精简规则

新任务优先更新 Issue 和现有管理文档。常规任务一份简要交付记录，复杂阶段最多两份实施报告；验收后归档，冻结契约原路径不变。避免平行编写同一阶段的设计/总结/验收副本。旧文件迁移记录必须能定位原始提交，测试与构建依赖先核查。此次整理不改生产、测试、构建或正式契约；不是全量历史链接检查。
