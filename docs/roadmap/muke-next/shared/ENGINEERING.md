# 公共工程约束（所有需求适用）

## 开工与交付门禁
- 阅读 AGENTS.md、已有阶段报告、真实源码与测试；检查工作区并保护用户改动，不自动 stash/reset/clean，不改变 applicationId、签名、发布配置或数据库路径。建议每阶段独立 feature/experiment 分支，分批提交。
- 首轮只审计与方案：列出证据、差距、依赖、风险、预计文件、测试和回滚；有 UI 时提交实际设计稿，等待负责人确认。不得仅凭旧文档断言实现现状。
- 不擅自升级无关依赖、不为了架构而抽象、不重复实现已有功能。API 以固定版本实际编译和官方文档为准，UnstableApi 隔离；新依赖说明许可证、包体、系统兼容和维护成本。
- Android 可按需使用 `$android-kotlin-architecture`、`$android-architecture-review`、`$android-kotlin-compose`、`$compose-kotlin-agent-skills`、`$mobile-android-design`、`$ui-ux-pro-max`、`$design-system`、`$impeccable`、`$android-kotlin-testing`、`$android-testing-quality`、`$android-cli`；Python 使用实际可用的 FastAPI、Python、数据库、安全和测试 Skills。不存在则说明，不伪称使用。
- 每阶段报告建议放 `docs/optimization/phase-X/`：audit.md、design.md、test-report.md、acceptance.md；涉及性能附原始记录，涉及 UI 附真实截图，涉及输出附样片或可复现命令。状态区分通过/失败/未测/阻塞，不虚构真机数据。
- Android 按真实 Gradle 任务执行单元测试、lint、assembleDebug、设备测试；Python 按现有工具链执行测试、类型/静态检查及迁移回归。优先 iQOO Neo10；旧设备或模拟器按可用性验证。不得把 mock 当作真实云端验收。

## Android 约束
- 复用现有 Kotlin/Compose、状态管理、导航、导出任务、LRC 渲染和设计系统（石墨黑 #15171B、荧光绿 #C9F66C）。保留创作/作品/设置三一级入口；真实数据为空时给出明确空状态，不填充虚假数据。
- 单一时间轴、项目/模板/默认配置分层、导出不可变快照。UI 不直接执行 IO/编码。后台下载、上传、导出使用适合实际 targetSdk 的任务机制，支持进程恢复、通知、取消、失败重试及系统限制提示，不承诺系统强杀后任意任务自动继续。
- 不无条件复制 GB 级视频；流式处理、有界队列、磁盘预检查、清理仅属于当前任务的临时文件。禁止改写/删除用户原素材。导出 MediaStore 原子完成，失败不展示残片。
- 普通弹幕模式保持离线、原有背景/样式 B/I/U、模板、区间、上下文恢复及性能回归。

## 本期字幕范围门禁
- Phase 11.6 暂缓；不得新增 ASR 字幕图层、编辑器、样式、字幕区域、SRT 导入/导出、语音字幕烧录或空壳入口，也不得把它们作为 11.7 的依赖。保留现有 LRC 弹幕显示/样式及其他既有能力。
- 服务端 ASR 时间戳转录用于 LLM 分析、总结与高光证据，不作为手机渲染素材。手机可展示带时间戳的可选证据摘录并定位视频，但不要求完整转录页面。导出保留原声，交由剪映完成语音字幕识别与校对。

## Python / 生产安全约束
- 复用 Pocket48 Summarizer 的 FastAPI、DurableWorker、Repository、SQLite、DashScope、LLM、OSS；新移动端分析链路不经过旧媒体处理阶段。保留原 Web 路由和数据库兼容性，增量迁移和备份，不擅自部署或改生产配置。
- 共享 2C4G 服务器：默认新 AI 任务全局并发 1；队列有界、限流、网络超时、指数退避、有界批次/分页、短数据库事务；避免同步 SDK 阻塞事件循环，监控与现有任务的公平性。实测原业务繁忙和空闲情况下 API 延迟、RSS、CPU、磁盘及网络，不保证资源一定足够。禁止新流程拉取音频到服务器本地或执行 FFmpeg。
- HTTPS、鉴权、资源归属检查、最小权限、上传对象约束、日志脱敏；服务器保存云密钥，APK、文档、测试夹具、Git 不含真实密钥。任务结果、ASR 转录、弹幕为私人数据，禁止跨用户缓存命中或访问。明确云 ASR/LLM 数据传输和费用，需用户主动发起。
- ASR/LLM 的任务 ID、阶段输出、模型版本与请求标识持久化；失败可按阶段重试。外部 API 如不支持幂等，不能保证严格 exactly-once；提交超时进入待核对状态，避免盲目重复扣费。
- 私有 OSS 临时对象生命周期须覆盖最长 ASR 等待/重试窗口；终态及过期孤儿清理需可重试，不能误删其他任务或旧工作流对象。

## V3 页面草图
- UI 阶段参考 [页面索引](../ui/README.md)，按现有组件、安全区及可访问性调整，提交高保真稿待确认；PNG 和 HTML 均为静态设计示例，不是实际截图。不得提前实现跨阶段功能、复制示例数据或新增 ASR 字幕功能。
