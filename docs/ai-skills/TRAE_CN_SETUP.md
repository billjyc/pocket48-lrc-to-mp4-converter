# TRAE CN 配置与安装指南

## 建议配置

先保留一个主智能体：`MuKe Developer`。暂时不需要为四个 Skill 分别创建四个智能体。

## 导入方式

### TRAE CN 支持本地/项目 Skills 时
分别导入：
- `skills/muke-video-rendering/`
- `skills/muke-ai-workflow/`
- `skills/muke-android-ui/`
- `skills/muke-quality-assurance/`

按当前版本实际 UI 和官方说明操作。

### 不支持项目 Skills 时
将整个资源包放入项目 `docs/ai-skills/`，在 MuKe Developer 提示词中加入 `AGENT_PROMPT_APPEND.md` 的内容。任务开始时按 `SKILL_ROUTING.md` 读取对应 `SKILL.md`。此时它们是项目级 Agent 指令文档，不应称为已原生安装。

## 主智能体工具建议
- 工作区文件读取、搜索和编辑
- 终端命令执行
- Gradle 构建与测试
- Git 状态查看
- 必要时查询官方技术文档

删除、重置、密钥、生产服务器和生产部署操作应保留人工审批。

## 安装验证提示词

```text
请检查幕刻专属 Skills 是否已正确导入，或是否能从项目文档读取。
分别报告四个 Skill 的名称、description、实际可读取位置和触发条件。
不要修改代码，不要声称未验证的 Skill 已安装成功。
然后根据 SKILL_ROUTING.md 判断 Phase 9.1 应使用哪些 Skill，并说明原因。
```
