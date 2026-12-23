# Android 客户端真实登录（任务 C）

- 执行日期：2026-12-23 17:31–17:42 CST
- 设备：`DEVICE-API31-01`（HUAWEI NOH-AN00，Android API 31）
- 构建：aiInt（`com.pockt48.lrc_to_cc_video.aiint`，`AI_USE_FAKE=false`，允许主机 `api.snh48stats.top`）
- 证据：[evidence/real-login-and-persistence.txt](evidence/real-login-and-persistence.txt)、[evidence/backend-capabilities-redacted.json](evidence/backend-capabilities-redacted.json)、`evidence/screenshots/`

## C-01 Android UI 真实登录

| 步骤 | 实际结果 |
| --- | --- |
| 启动 aiInt 应用 | 进入首页（创作） |
| 首页登录入口 | “分析任务”卡片显示“登录后查看本账号任务 / 登录” |
| 进入登录页 | 标题“登录分析服务”，字段：服务器地址 / 用户名 / 密码 |
| 配置服务地址 | 输入 `https://api.snh48stats.top`（字段校验为 HTTPS，规范化协议与路径） |
| 输入测试账号 | 使用所有者提供的测试账号（证据中脱敏为 `<TEST_ACCOUNT>`，未记录密码） |
| 执行登录 | 点击“登录”，返回首页；分析任务卡片变为“暂无分析任务”，不再显示登录按钮 |
| 登录状态 | 设置 → AI 服务地址与账号显示“已登录 · `<TEST_ACCOUNT>`”“服务地址 https://api.snh48stats.top” |
| 能力加载 | 设置页显示“服务能力：上传、分析、高光可用（重新推荐未开放）”，与生产 `GET /capabilities`（`upload/analysis/highlights=true`、`features=[inline_danmaku,highlights]`，不含 `highlight_reanalysis`）一致 |
| 登录加载/成功状态 | 登录页提交后成功跳转，无错误提示、无内部异常泄漏 |

## C-02 登录状态持久化

| 场景 | 实际结果 |
| --- | --- |
| 切换工作台面板（样式↔AI） | 登录态与 AI 任务状态保持 |
| 返回首页 | 首页显示已登录态（暂无分析任务）与最近项目 |
| 再次打开项目 | 最近项目可恢复，AI 面板仍显示已登录账号下的待核验任务 |
| 强制退出应用后重新启动（`am force-stop` + 冷启动） | 仍为已登录态，未回到登录页；待核验 AI 任务与项目草稿均恢复 |
| 进程重建（强杀后冷启动） | 与上一项同路径验证，项目样式/导出区间/播放位置/任务绑定恢复 |
| Activity 重建（旋转/重建） | 由本轮 API31 设备回归 `D3OrientationDeviceTest`(1) 覆盖通过（见 `regression-report.md`）；真实登录态下强杀冷启动已验证 |

## C-03 登录异常处理

真实生产服务未执行错误密码/压力测试（遵循授权边界）。相关异常路径由现有自动化测试与本轮回归覆盖：

- 密码错误 / 401 / 403 / 429 / 超时 / 断网 / 5xx / 无效 JSON / 版本不兼容：`AiPanelWorkflowTest`、`AiServiceSettingsScreenTest`、`HttpAiMobileApiTest`、`DefaultAiRepositoryTest`、`AiWorkspaceViewModelTest`（见 `regression-report.md`）。
- 401 会话过期清除凭据并要求重新登录；同账号重新登录后恢复待处理操作；不同账号任务/凭据隔离：`DefaultAiRepositoryTest`、`AiSessionJournalAndConsistencyTest`、`Ai02CacheAndAccountDeviceTest` 等。
- 未发现内部异常信息透传、自动重复提交或本地编辑数据丢失。

## 结论

Android 客户端真实服务登录与能力展示 PASS；会话在切换面板、返回首页、Activity/进程重建后按产品设计恢复。真实上传链路的下一步见 `real-upload.md`。
