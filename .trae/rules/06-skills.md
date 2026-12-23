---
alwaysApply: true
description: 幕刻专属 Skills 的项目级安装位置与按需路由规则。
---
# Skills 使用规范

## 安装位置

六个幕刻专属 Skill 已按 TRAE CN 项目级 Skill 目录安装，每个技能由同名目录下的 `SKILL.md` 提供：

- `.trae/skills/muke-video-rendering/SKILL.md`
- `.trae/skills/muke-ai-workflow/SKILL.md`
- `.trae/skills/muke-android-ui/SKILL.md`
- `.trae/skills/muke-quality-assurance/SKILL.md`
- `.trae/skills/muke-oppo-install-automation/SKILL.md`
- `.trae/skills/muke-vivo-install-automation/SKILL.md`

`docs/ai-skills/` 是同一套 Skill 的源文档包、路由表和配置说明。

## 选择规则

- 先读当前 Phase 需求，再按 `docs/ai-skills/SKILL_ROUTING.md` 选择 Skill。
- 每个任务通常只使用 1～3 个 Skill，不加载与本任务无关的 Skill。
- 进入渲染、AI、UI、测试等领域的任务时，先读对应 `SKILL.md` 再动手。
- Skill 只提供专业工作流程，不得扩大当前 Phase 范围，不得覆盖用户指令、`AGENTS.md`、`.trae/rules/` 及当前 Phase 验收标准。
- 不把 Skill 正文复制进 Rules 或 AGENTS.md，不重复粘贴已加载内容。
- 修改 Skill 内容时同步更新 `.trae/skills/` 与 `docs/ai-skills/skills/` 两处。

## 当前阶段

Phase 9 已完成，Phase 9.1（Media3 纯弹幕渲染 PoC）尚未开始，ASR 字幕集成暂不开发。

Phase 9.1 使用 `muke-video-rendering` 与 `muke-quality-assurance`；不涉及 AI 分析，不需要 `muke-ai-workflow`。
