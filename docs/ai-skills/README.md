# MuKe 专属 Skills 资源包

版本：1.0｜项目：幕刻（MuKe / Danmu Studio）

## 包含的六个专属 Skills

| Skill | 用途 | 典型任务 |
|---|---|---|
| `muke-video-rendering` | Android 视频渲染、弹幕合成、Media3/MediaCodec、时间轴与性能 | Phase 9.1/9.2、Phase 10 视频功能 |
| `muke-ai-workflow` | 手机音频提取、OSS 直传、ASR、LLM、高光识别和任务编排 | Phase 11.1～11.5 |
| `muke-android-ui` | Compose 页面、导航、设计系统、交互状态 | 新页面、编辑器、AI 工作台 |
| `muke-quality-assurance` | 自动化测试、媒体测试、性能基准和 Phase 验收 | 每个 Phase 的测试与交付 |
| `muke-oppo-install-automation` | OPPO/ColorOS 测试机安装验证自动绕过与确认页处理 | adb 安装 APK、真机 `connectedDebugAndroidTest` |
| `muke-vivo-install-automation` | vivo/iQOO 测试机安装拦截页自动点击、fast_freezer 规避与按方法隔离运行 | adb 安装 APK、真机 `connectedDebugAndroidTest`、`tools/vivo-device-test.sh` |

另含 TRAE CN 配置说明、Skill 路由表、智能体补充提示词和任务示例。

## TRAE CN 兼容性说明

Skill 使用便于迁移的 `SKILL.md` 格式（YAML frontmatter + Markdown 指令）。不同版本 TRAE CN 对项目级 Skill 的导入目录、自动发现和 frontmatter 支持可能不同。

1. 先检查当前 TRAE CN 版本的 Skills/自定义能力入口及官方说明。
2. 若支持本地或项目 Skill，按其实际要求导入 `skills/<name>/`。
3. 若不支持自动发现，将本资源包放入项目 `docs/ai-skills/`，并让 MuKe Developer 按 `SKILL_ROUTING.md` 读取对应文件。
4. 不要假设 `.trae/skills/` 是所有版本通用目录，也不要声称未验证的 Skill 已安装。

## 推荐放入项目的位置

```text
docs/ai-skills/
├── README.md
├── TRAE_CN_SETUP.md
├── SKILL_ROUTING.md
├── AGENT_PROMPT_APPEND.md
├── skills/
└── examples/
```

## 使用原则

- Rules：始终必须遵守的项目约束。
- Skills：特定任务的专业工作流程。
- Phase Requirements：当前阶段的具体范围和验收标准。
- AGENTS.md：项目 Agent 总入口。

冲突时以用户当前明确指令、最新确认的项目 Rules、当前 Phase 需求为准；Skill 不得扩大任务范围。

当前进度基线：Phase 9 已完成，Phase 9.1 尚未开始。当前下一项工作应按 Phase 9.1 需求开展 Media3 PoC；PoC 不等于批准替换生产引擎。
