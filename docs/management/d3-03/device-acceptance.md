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

汇总：最终定向回归 **114 项全部通过**（日志 `evidence/test-logs/d3-03-device-regression.log`）；PR #157 审核修复后受影响真机回归 **81 项全部通过**（日志 `evidence/test-logs/d3-03-review-fix-device.log`）。

### PR #157 独立审核修复后验证（PASS）

- P1-01：同账号 A→B 迟到响应丢弃、A→B→A 快速切换、退出页面迟到读取清理（JVM 可控延迟测试）
- P1-02：打开 A 切换已取消 B 不继承项目/素材/请求；B 缺少权威请求拒绝重提；PendingCreate 费用确认但复用原幂等键（JVM）
- P2-03：`ReplayResumeDeviceTest` 真机验证合法索引、逐 TS 包同步字节、完整包边界截断、后续包损坏、校验后分片变化、提交前复核不删除分片（真机）
- P2-04：任务切换/退出页面/登出后旧确认失效、双击确认仅恢复一次（JVM + Compose）
- 最终 HLS 来源身份修复：`ReplayResumeDeviceTest` 并发分片证明合并（3 项）+ 受影响 UI/AI 回归共 **51 项通过**（日志 `d3-03-hls-identity-device.log`）；真实外网播放列表切换联调仍 NOT TESTED

### 继续验证（PASS）

- **真实本地导出 + ffprobe/ffmpeg**：`Ue07ProjectExportDeviceTest` 5 项（合并、分别、原片/纯弹幕、失败重试、取消清理）通过；产物全量解码 OK、PTS 单调、0 黑段（`evidence/media-verification/`）。
- **AI 片段真实导出**：`AiClipBatchExportDeviceTest` 2 项（3 片段串行、部分失败仅重试失败段）通过；6 个 MP4 全量解码 OK。
- **回放续传判定与共享下载**：`ReplayResumeDeviceTest` + `SharedReplayDownloadDeviceTest` 2 项通过；使用真实 journal/分片目录验证状态、来源与分片完整性门禁。
- **AI 片段进程强杀恢复**：`AiClipRecoveryDeviceTest` phase1 进程崩溃（预期）→ phase2 OK (1 test)；恢复后已成功首段 URI 不变、未完成段重试成功，3 个产物全量解码 OK。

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
| 真实本地视频导入与导出全链路 + ffprobe/ffmpeg 校验 | PASS（继续验证） | 5 个 Ue07 真实导出 MP4 + 6 个 AI 片段 MP4 全量解码 OK、PTS 单调、0 黑段 |
| 真实回放网络下载/断点续传/远端链接失效注入 | 部分验证 | 真机验证本地 journal/分片续传判定与共享下载并发；真实回放源网络下载与远端链接失效注入仍 NOT TESTED |
| 真实 AI 服务联调（登录/上传/云端分析） | BLOCKED（按范围禁止） | 不调用真实付费 ASR/LLM；使用 Fake/Mock 与 JVM 计数 |
| 进程强杀后 AI 任务恢复 | PASS（继续验证） | phase1 进程崩溃（预期）→ phase2 OK；已成功首段不重复发布，未完成段重试成功 |
| TalkBack 全页面人工走查 / 360dp+200% 字体 | 部分覆盖 | 既有 `TaskCenterScreenTest` 2.0 字体/360dp 用例通过；本轮新增页面未逐一人工 TalkBack |
| 其他 OEM 后台策略 | NOT TESTED | 仅 HUAWEI NOH-AN00 验证 |

测试后未删除用户已有项目/素材/成片；仅运行测试夹具与截图采集。
