# 真机验收记录

## 设备信息

- 型号：HUAWEI `NOH-AN00`
- 系统：Android 12 / API 31 / `NOH-AN00 4.2.0.196(C00E182R6P6)`（HarmonyOS / EMUI 14.2.0）
- 应用包：Debug `com.pockt48.lrc_to_cc_video.debug`（与 AndroidTest 包一起通过 adb 安装）
- 状态：设备解锁亮屏，测试前后未修改字体/主题/旋转等系统设置；测试后保留设备原有系统设置

## 验证范围

### 已执行（PASS）

- 首页任务动态区域：最多两条、待核对优先、点击与“查看全部”入口（`D3CrossPageUiTest.homeDynamics...`）
- 任务详情动作：动作派发、宿主错误提示、未知发布结果不出现直接重试（`D3CrossPageUiTest.taskDetail...`）
- 任务来源成片：显示任务来源提示、返回任务详情、不显示“已保存/回首页”、不自动播放（`D3CrossPageUiTest.taskOriginResult...`）
- 作品库：失效记录保留与分组、文件失效筛选、空库入口、搜索/筛选/滚动锚点恢复、运行中不显示（`ExportHistoryScreenTest`、`Ux05WorksEvidenceTest`）
- 回放恢复 UI：检查中/可续/需重下三态、重新下载确认弹窗（`D3RecoveryUiTest`）
- AI 核验 UI：未知创建显示核验按钮、确认弹窗、确认后事件与核验中文案（`D3AiRecoveryUiTest`）
- 任务中心列表/详情/返回/状态恢复/账号隔离/导航（`TaskCenter*` 全套）
- AI 工作台全量 Compose 页面（`AiWorkspaceScreenTest` 27 项）、AI 面板工作流（`AiPanelWorkflowTest` 15 项）、AI 首页集成（`AiHomeIntegrationTest` 4 项）
- 视频素材面板（`VideoAssetPanelTest`）、导入首页（`ImportScreenTest`）、前台导出（`RenderTaskScreenTest`）、批量导出面板（`ProjectExportUiTest`）、第一批任务基础（`D3TaskFoundationDeviceTest`）

汇总：最终定向回归 **114 项全部通过**（日志 `evidence/test-logs/d3-03-device-regression.log`）。

### 真机截图（生产 Composable + 测试夹具状态）

| 文件 | 内容 |
| --- | --- |
| `evidence/screenshots/11_home_task_dynamics.png` | 首页任务动态（待核对优先、真实状态、进度） |
| `evidence/screenshots/12_task_detail_actions.png` | 任务详情动作区（未知发布结果仅核对/打开原流程） |
| `evidence/screenshots/13_ai_verify_original_dialog.png` | AI 创建结果未知的核验确认弹窗（含费用说明） |
| `evidence/screenshots/14_replay_reparse_required.png` | 回放中断且分片不可用时的“重新下载”状态 |

截图由 `D3CrossPageEvidenceTest` 在真机渲染生产 Composable 后使用 `UiAutomation.takeScreenshot()` 获取，并通过 MediaStore 保存后拉取；夹具仅存在于 androidTest，不写入生产代码。

## 未执行 / 受限事项（NOT TESTED / BLOCKED）

| 项 | 状态 | 说明 |
| --- | --- | --- |
| 真实本地视频导入与导出全链路 + ffprobe/ffmpeg 校验 | NOT TESTED | 本轮未新增真实导出媒体；沿用第二批已验证导出引擎与媒体基线 |
| 真实回放网络下载/断点续传/远端链接失效注入 | NOT TESTED | 需真实回放源或可控 Mock 服务；本轮仅验证本地规则与 UI |
| 真实 AI 服务联调（登录/上传/云端分析） | BLOCKED（按范围禁止） | 不调用真实付费 ASR/LLM；使用 Fake/Mock 与 JVM 计数 |
| 进程强杀后 AI 任务恢复 | NOT TESTED（本批） | 沿用既有 AI 恢复设备测试与 JVM 恢复测试；本轮未重复设备强杀 |
| TalkBack 全页面人工走查 / 360dp+200% 字体 | 部分覆盖 | 既有 `TaskCenterScreenTest` 2.0 字体/360dp 用例通过；本轮新增页面未逐一人工 TalkBack |
| 其他 OEM 后台策略 | NOT TESTED | 仅 HUAWEI NOH-AN00 验证 |

测试后未删除用户已有项目/素材/成片；仅运行测试夹具与截图采集。
