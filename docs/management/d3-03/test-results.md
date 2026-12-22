# 自动化测试与构建结果

- 执行日期：2026-12-22（Asia/Shanghai）
- 基线：`origin/main` `066641c`；开发分支：`feature/d3-03-cross-page-integration`
- 设备：HUAWEI NOH-AN00 / Android 12 / API 31 / `NOH-AN00 4.2.0.196(C00E182R6P6)`

## 1. JVM 单元测试

命令：`./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain`

| 项 | 数值 |
| --- | ---: |
| 基线用例 | 1066 |
| 本轮新增 | 34 |
| 最终用例 | **1100** |
| 失败 / 错误 | **0** |
| 跳过 | **0** |

新增用例：

- `ui/taskcenter/TaskActionRulesTest.kt`（3）：首页动态排序/去重/上限、动作重校验与未知重试拒绝、子项动作校验
- `domain/ai/AiRecoveryRulesTest.kt`（4）：createOutcomeUnknown 确认与禁止重提、普通中断恢复、失败/取消分类、持久记录未知判定
- `domain/task/AiTaskRowMapperRecoveryTest.kt`（2）：未知创建行仅核验且带任务的真实身份、已知 jobId 行带结果且无新建动作
- `domain/model/ReplayResumeRulesTest.kt`（2）：续传规则证据组合、分片目录/空文件/截断/坏同步字节校验
- `ui/ai/AiWorkspaceViewModelTest.kt`（+8）：已知 jobId 从任务中心只读打开零新建、其他账号作用域拒绝；P1-01 迟到响应/快速切换/退出页面；P1-02 任务上下文隔离/无权威请求拒绝；PendingCreate 费用确认；P2-04 迟到确认/重复确认失效
- **PR #157 审核修复新增（相对 1079 基线新增 8 项）**：`AiWorkspaceViewModelTest` +6、`AiRecoveryRulesTest` +1（PendingCreate）、`ReplayResumeRulesTest` +1（清单编解码与完整性校验）
- **PR #157 最终定向修复新增（相对 1087 新增 13 项）**：`ReplaySegmentSourceIdentityTest` 10 项（来源身份/URL 指纹/media sequence/历史 manifest/单分片失效/并发证明/残片隔离）、`HlsMediaPlaylistTest` +3 项（media sequence 解析、缺省 0、非法序号拒绝）

修改的既有测试（不删除、不跳过、不弱化）：

- `ExportHistoryScreenTest`：按新需求更新为“运行中不展示、失败快捷卡可打开”
- `Ux05WorksEvidenceTest`：作品页运行中夹具改为验证不展示与文件失效筛选
- `TaskCenterScreenTest`：适配 `TaskDetailScreen` 新增参数
- `AiWorkspaceViewModelTest`：创建结果未知流程增加“先确认再核验”的断言
- `EditorViewModelTest`：Fake 回放仓储增加 `checkResumable` 实现

## 2. 构建与 Lint

| 命令 | 结果 |
| --- | --- |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| `./gradlew :app:lintDebug` | 0 errors，157 warnings，1 hint（与基线一致，无新增告警） |
| `./gradlew :app:lintRelease` | 0 errors，155 warnings，1 hint（与基线一致，无新增告警） |
| `git diff --check` | 通过（无空白错误） |

## 3. Compose / 真机定向回归

通过 `adb install` 安装 Debug 与 AndroidTest APK 后执行 AndroidJUnitRunner 定向批次：

命令（类列表见日志）：`adb shell am instrument -w -e class "..." com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner`

| 批次 | 用例数 | 结果 | 日志 |
| --- | ---: | --- | --- |
| 新增 + 受影响 UI 批次（D3CrossPageUiTest、D3RecoveryUiTest、D3AiRecoveryUiTest、ExportHistoryScreenTest、Ux05WorksEvidenceTest、AiHomeIntegrationTest） | 21 | OK (21 tests) | `evidence/test-logs/d3-03-focused-ui.log` |
| 最终回归批次（上述 + TaskCenter*、AiWorkspaceScreenTest、AiPanelWorkflowTest、VideoAssetPanelTest、ImportScreenTest、AiHomeIntegrationTest、D3TaskFoundationDeviceTest、RenderTaskScreenTest、ProjectExportUiTest、D3CrossPageEvidenceTest） | **114** | **OK (114 tests)** | `evidence/test-logs/d3-03-device-regression.log` |
| 继续验证：真实导出与 AI 片段导出（Ue07 5 项 + AiClipBatch 2 项） | **7** | **OK (7 tests)** | `evidence/test-logs/d3-03-real-export-device.log` |
| 继续验证：回放续传判定与共享下载（ReplayResumeDeviceTest + SharedReplayDownloadDeviceTest） | **2** | **OK (2 tests)** | `evidence/test-logs/d3-03-replay-device.log` |
| 继续验证：AI 片段强杀恢复（phase1 进程崩溃为预期，phase2 断言） | **1 + phase1** | **OK (1 test)** | `evidence/test-logs/d3-03-ai-recovery-phase1.log`、`d3-03-ai-recovery-phase2.log` |
| PR #157 审核修复后受影响真机回归（D3AiRecoveryUiTest、D3CrossPageUiTest、D3RecoveryUiTest、AiPanelWorkflowTest、VideoAssetPanelTest、AiWorkspaceScreenTest、D3CrossPageEvidenceTest、ReplayResumeDeviceTest、SharedReplayDownloadDeviceTest、D3TaskFoundationDeviceTest、TaskCenterNavigationStateTest、TaskCenterScreenTest） | **81** | **OK (81 tests)** | `evidence/test-logs/d3-03-review-fix-device.log` |
| PR #157 最终定向修复真机回归（ReplayResumeDeviceTest 3、SharedReplayDownloadDeviceTest 1、D3RecoveryUiTest 2、D3CrossPageUiTest 3、AiPanelWorkflowTest 15、AiWorkspaceScreenTest 27） | **51** | **OK (51 tests)** | `evidence/test-logs/d3-03-hls-identity-device.log` |

其中本轮新增真机测试 13 项：

- `D3CrossPageUiTest`（3）：任务详情动作派发与错误提示、首页最多两条与点击、任务来源成片不自动播放/不显示成功提示
- `D3RecoveryUiTest`（2）：回放中断检查中/可续/需重下三种状态与重下确认弹窗
- `D3AiRecoveryUiTest`（2）：创建未知核验按钮/确认弹窗/核验中；PendingCreate 费用确认弹窗
- `D3CrossPageEvidenceTest`（4）：真机截图采集（见下）
- `ReplayResumeDeviceTest`（2）：真实 journal/分片目录续传门禁、非法索引/后续 TS 包损坏/完整包边界截断/校验后变化、提交前复核不删分片

> 说明：一次通过 Gradle `connectedDebugAndroidTest -P...class=多类` 运行时只执行了首个测试类（3 项），因此改用 `adb shell am instrument` 直接传入完整类列表获得真实 114 项结果；未将 Gradle 单类结果作为完整回归证据。

## 4. 媒体验证

- 真机生成 5 个 Ue07 真实导出 MP4、6 个 AI 片段 MP4、3 个强杀恢复片段 MP4，使用 `verify_media.sh` 执行 ffprobe + `ffmpeg -v error -xerror -f null -` 全量解码。
- 全部产物：`ffmpeg_decode=OK`，视频/音频 PTS 无回退与重复，0 黑段；分辨率/帧率/帧数符合预期（详见 `evidence/media-verification/README.md` 与 `*.verify.txt`）。
- 强杀恢复：已成功首段 URI 不变，未完成段重试成功，无重复发布。

## 5. 证据

- 截图：`evidence/screenshots/11_home_task_dynamics.png`、`12_task_detail_actions.png`、`13_ai_verify_original_dialog.png`、`14_replay_reparse_required.png`
- 日志：`evidence/test-logs/d3-03-focused-ui.log`、`d3-03-device-regression.log`、`d3-03-real-export-device.log`、`d3-03-replay-device.log`、`d3-03-ai-recovery-phase1.log`、`d3-03-ai-recovery-phase2.log`、`jvm-unit-test-summary.txt`、`build-and-lint-summary.txt`
- 媒体校验：`evidence/media-verification/README.md` 与 `*.verify.txt`
- AI Mock 验证说明：`evidence/ai-mock-verification/README.md`
