# Phase 11 AI 工作流启动提示词

执行用户指定的 Phase 11 需求。先阅读该 Phase 文档、shared/CONTRACT.md、shared/ENGINEERING.md 和 SKILL_ROUTING.md。

按任务使用：
- `muke-ai-workflow`
- `muke-quality-assurance`
- 涉及 Android 页面时再使用 `muke-android-ui`

严格遵守架构：
- Android 下载视频并提取音频。
- Android 直接上传音频到私有 OSS。
- FastAPI 负责上传授权、AI 任务编排、ASR、LLM 总结和高光识别。
- 服务端不下载视频、不提取音频、不剪辑、不编码、不合成视频。
- ASR 转录仅用于后台分析和高光识别。
- 暂不开发 ASR 字幕展示、编辑、SRT 导入导出或字幕烧录。
- 最终字幕由剪映识别并人工后期编辑。

先审计对应仓库的实际代码和 API，再实施当前 Phase，不提前完成后续阶段。
