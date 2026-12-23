# TRAE CN 配置与安装指南

## 建议配置

先保留一个主智能体：`MuKe Developer`。暂时不需要为六个 Skill 分别创建六个智能体。

## 导入方式

### TRAE CN 支持本地/项目 Skills 时
分别导入：
- `skills/muke-video-rendering/`
- `skills/muke-ai-workflow/`
- `skills/muke-android-ui/`
- `skills/muke-quality-assurance/`
- `skills/muke-oppo-install-automation/`
- `skills/muke-vivo-install-automation/`

按当前版本实际 UI 和官方说明操作。

### 不支持项目 Skills 时
将整个资源包放入项目 `docs/ai-skills/`，在 MuKe Developer 提示词中加入 `AGENT_PROMPT_APPEND.md` 的内容。任务开始时按 `SKILL_ROUTING.md` 读取对应 `SKILL.md`。此时它们是项目级 Agent 指令文档，不应称为已原生安装。

## 本机已验证情况（2026-12-11）

当前 TRAE CN 支持项目级 Skills，安装目录为工作区根目录下的 `.trae/skills/<name>/SKILL.md`。

已安装 Skill：

| Skill | 安装路径 |
|---|---|
| `muke-video-rendering` | `.trae/skills/muke-video-rendering/SKILL.md` |
| `muke-ai-workflow` | `.trae/skills/muke-ai-workflow/SKILL.md` |
| `muke-android-ui` | `.trae/skills/muke-android-ui/SKILL.md` |
| `muke-quality-assurance` | `.trae/skills/muke-quality-assurance/SKILL.md` |
| `muke-oppo-install-automation` | `.trae/skills/muke-oppo-install-automation/SKILL.md` |
| `muke-vivo-install-automation` | `.trae/skills/muke-vivo-install-automation/SKILL.md` |

- 已验证：原有四个 Skill 均可被 Skill 工具按名称加载，`SKILL.md` frontmatter（`name` + `description`）解析正常。
- `muke-oppo-install-automation` 于 2026-12-21 新增到 `.trae/skills/`；需在新会话或重新加载项目 Skills 后验证 Skill 工具发现，当前已按相同格式同步到 `docs/ai-skills/skills/`。
- `muke-vivo-install-automation` 于 2026-12-23 新增到 `.trae/skills/` 并同步到 `docs/ai-skills/skills/`；配套脚本 `tools/vivo-install-automation.sh` 已在 iQOO Neo 10（V2463A / Android 17 / Funtouch 17.0）实测通过；`tools/vivo-device-test.sh` 用于按方法隔离运行 headless 用例以规避 vivo fast_freezer（Issue #173）。
- 已新增 `.trae/rules/06-skills.md` 承载按需路由规则，使智能体根据任务选择 1～3 个 Skill。
- `docs/ai-skills/skills/` 保留为源文档包；修改 Skill 内容时需同步 `.trae/skills/`。
- 若需全局可用，也可复制到用户级 `~/.trae-cn/skills/<name>/`，但本项目不要求。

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
分别报告六个 Skill 的名称、description、实际可读取位置和触发条件。
不要修改代码，不要声称未验证的 Skill 已安装成功。
然后根据 SKILL_ROUTING.md 判断 Phase 9.1 应使用哪些 Skill，并说明原因。
```
