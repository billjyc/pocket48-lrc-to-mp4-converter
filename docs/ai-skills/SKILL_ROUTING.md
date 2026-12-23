# MuKe Skills 路由表

## 路由原则
每个任务通常选择 1～3 个相关 Skill。先读当前 Phase 需求，再读对应 Skill。Skill 不能覆盖用户指令、AGENTS.md、项目 Rules 或当前 Phase 验收标准。

| 任务 | 首选 Skill | 可选 Skill |
|---|---|---|
| Phase 9.1 Media3 PoC | `muke-video-rendering` | `muke-quality-assurance` |
| Media3 生产迁移决策 | `muke-video-rendering` | `muke-quality-assurance` |
| 渲染慢、卡顿、内存高 | `muke-video-rendering` | `muke-quality-assurance` |
| 视频图层、模板、合成 | `muke-video-rendering` | `muke-android-ui`、`muke-quality-assurance` |
| 本地视频导入/下载页面 | `muke-android-ui` | `muke-video-rendering` |
| 手机音频提取、OSS 上传 | `muke-ai-workflow` | `muke-quality-assurance` |
| FastAPI AI 任务 API | `muke-ai-workflow` | `muke-quality-assurance` |
| ASR、LLM 总结、高光识别 | `muke-ai-workflow` | `muke-quality-assurance` |
| AI 工作台页面 | `muke-android-ui` | `muke-ai-workflow`、`muke-quality-assurance` |
| 高光审核、批量导出 | `muke-video-rendering` | `muke-ai-workflow`、`muke-quality-assurance` |
| UI 改版 | `muke-android-ui` | `muke-quality-assurance` |
| Phase 验收和回归 | `muke-quality-assurance` | 对应领域 Skill |
| OPPO/ColorOS 真机安装 APK、安装弹窗阻塞 | `muke-oppo-install-automation` | `muke-quality-assurance` |
| vivo/iQOO 真机安装 APK、安全守护安装拦截页、仪器化用例按方法隔离运行（fast_freezer） | `muke-vivo-install-automation` | `muke-quality-assurance` |

## Phase 9.1 当前建议
1. `muke-video-rendering`：审计现有渲染器、Media3 API、PoC 实现。
2. `muke-quality-assurance`：建立性能基准、回归矩阵和验收证据。

Phase 9.1 不涉及 AI 分析，因此不需要 `muke-ai-workflow`。除非 PoC 必须增加实验 UI，否则也不需要 `muke-android-ui`。

## 避免过载
不要每个任务都加载全部 Skills；不要重复粘贴已加载内容；不要将 Skill 内容复制进 Rules 造成重复冲突；过时的 Skill 应更新并记录变更。
