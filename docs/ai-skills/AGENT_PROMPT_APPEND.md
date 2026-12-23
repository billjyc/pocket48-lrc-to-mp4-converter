# MuKe Developer：Skills 使用补充指令

幕刻项目有六个专属 Skills。接到任务后，根据当前 Phase 和任务内容按需选择，通常每个任务使用 1～3 个，不要无差别加载全部 Skill。

Skills 位置以实际安装方式为准：
- TRAE CN 原生导入：使用 Skills 管理器中已导入的 Skill。
- 本项目已安装于工作区 `.trae/skills/<name>/SKILL.md`（当前版本已验证可加载）。
- 项目文档：`docs/ai-skills/skills/`。
- 路由规则：`docs/ai-skills/SKILL_ROUTING.md`。

可用 Skills：
1. `muke-video-rendering`：Android 视频渲染、弹幕合成、Media3/MediaCodec、时间轴和编码性能。
2. `muke-ai-workflow`：手机音频提取、OSS 直传、ASR/LLM API、高光识别和任务编排。
3. `muke-android-ui`：Compose UI、导航、设计系统、预览和交互状态。
4. `muke-quality-assurance`：单元测试、集成测试、媒体测试、性能基准和 Phase 验收。
5. `muke-oppo-install-automation`：在 OPPO/ColorOS 测试机上自动绕过安装验证弹窗、自动处理安装确认页，使 adb 安装与真机测试无需手动点击。
6. `muke-vivo-install-automation`：在 vivo/iQOO 测试机上自动点击「继续安装」等安全守护安装确认页，并规避 fast_freezer 冻结、按方法隔离运行真实导出/下载用例。

先阅读当前 Phase 需求，再读取相关 Skill。Skill 只提供专业工作流程，不得扩大当前 Phase 范围，不得覆盖项目 Rules 和用户已确认的产品决策。所有 API 必须按实际依赖版本和官方文档验证，不得编造测试结果或安装状态。
