# UE 全量功能最终验收

- 验收基线：Android `main` @ `4b43a863b6de6403b632e083d8b341cc6fb6ece5`（PR #158 合并提交）。
- 验收方式：以 main 实际代码与可追溯证据为准；优先复用 D3-03/D3-04、AI-CLOSEOUT、RELEASE-01/02、UE-06/UE100 系列证据；本轮实际执行 Android CI #233 与本地 Gradle 门禁（JVM 1139 tests / 0 failures、assembleDebug、lintDebug 0 errors）。**本轮未修改生产代码，未新增功能研发**。
- 状态口径：`PASS` / `PASS WITH NOTES` / `FAIL` / `NOT TESTED` / `BLOCKED`；历史证据在证据列明确标注。

## 1. 首页、作品库和项目管理

| 验收项 | 状态 | 证据与说明 |
| --- | --- | --- |
| 首页入口及导航 | PASS | D3-03 #149 实施/验收（[issue-149](../../d3-03/issue-149-implementation.md)）；真机 `D3CrossPageUiTest`（首页动态无任务隐藏/单条任务/点击详情）；D3-04 主回归 128 项含跨页导航；`AiHomeIntegrationTest` |
| 作品库创建、编辑、删除 | PASS（历史+当前） | RELEASE-01 B07 真机作品历史/失效分组/详情播放/删除；`GalleryViewModelTest`、`ExportHistoryScreenTest`、`Ux05WorksEvidenceTest`（D3-04 主回归与 390dp 夹具）；UE100-E workflow 作品/项目创建编辑删除回归。当前 main 以 Compose/ViewModel 回归证据复用，未新增人工走查 |
| 项目与素材绑定 | PASS | D3-04 Review Fix 01 EXTRA-01：手动素材保护、显式重新下载不清除保护、可复用素材不静默替换、提交失败不改绑定（`EditorViewModelTest` 新增 6 项）；D3-03 素材上下文隔离（PR #157 P1-02）；UE100-E R3 |
| 旧项目兼容 | PASS WITH NOTES | `ProjectDraftStoreCompatTest`、`ProjectDraftStoreRecoveryTest` 6/6（旧 v1、多项目、同名不同来源、无 ID 派生、损坏隔离、高版本只读、三阶段迁移中断重试、tombstone、片段元数据，见 [ue100-e/test-results](../../ue100-e/test-results.md)）；edit-list 历史素材展示时长兼容（#124，C19，真机+JVM）；真实旧 APK 覆盖安装探针沿用 `ue100-d` 历史证据，**当前 main 未重新构建旧 APK 复跑** |
| 历史项目重新打开 | PASS | D3-03/UE100-E R3 F：`EditorViewModelTest.openTargetIsConsumedOnceAcrossRecreationAndMissingTargetKeepsCurrentProject`、`repeatedAiHistoryOpenWithFreshRequestIdsReturnsToTargetProject`、AI 任务与项目绑定恢复（[workflow-r3](../../ue100-e/workflow-r3.md)）；外部真实深链唤起 NOT TESTED |
| 搜索、筛选及状态恢复 | PASS | D3-04 X2/X7：`ExportHistoryScreenTest.taskCenterRoundTripPreservesSearchFilterAndListAnchor`（空库入口、搜索/筛选/锚点往返）、`TaskCenterNavigationStateTest.stateRestorationKeepsFilterSelectionAndBackTarget`、`TaskCenterBackNavigationTest.detailBackRestoresFilterAndListAnchor`；D3-03 issue-149 搜索/筛选恢复；权限失效真实系统撤销与键盘遮挡 NOT TESTED |
| 多项目切换和隔离 | PASS | D3-04 A28（下载中快速切换项目）、X6（项目批次/取消/重试隔离）、`EditorViewModelTest.replayDownloadIsIsolatedToTheCurrentProject`/`rapidReplayProjectSwitchKeepsDownloadCardBoundToCurrentProject`；`ProjectExportCoordinatorTest.cancelOtherProject...`/`retryOtherProject...`；UE100-E 跨项目状态清理与持久化失败回滚 |

补充：首页/作品库/成片页在 390dp、字体 1.0/1.5/2.0、浅色/深色与 844×390 横屏夹具下的可达性见 D3-04 Review Fix 01（21 项设备/Compose 测试）与 [ui-accessibility-review-fix.md](../../d3-04/ui-accessibility-review-fix.md)。

## 2. 回放下载与视频导出

复用 D3-04 最终验收与 Review Fix 01 证据（[d3-04/README](../../d3-04/README.md)、[acceptance-matrix](../../d3-04/acceptance-matrix.md)、[replay-network-recovery](../../d3-04/replay-network-recovery.md)、[export-lifecycle-acceptance](../../d3-04/export-lifecycle-acceptance.md)、[real-hls-media-verification](../../d3-04/real-hls-media-verification.md)）。

| 验收项 | 状态 | 证据与说明 |
| --- | --- | --- |
| 回放下载状态恢复 | PASS | A04 真机新协调器 + 真实 journal/分片恢复 `Interrupted`；H10 真实 `adb am force-stop` 两阶段强杀恢复，只请求剩余分片；Review Fix 01 P1-01 T08 保留有效分片并恢复为明确终态 |
| HLS 分片来源身份校验 | PASS WITH NOTES | A15–A20、H07/H08：完整 URL 指纹（含查询参数摘要）+ media sequence + 长度 + SHA-256 + TS 结构逐片校验，缺身份保守重下；PR #157 审核修复 P1 同账号/跨任务与来源身份；**H09 同 URL 远端内容变化无权威版本头时不可检测（契约边界，已披露）** |
| 断点续传 | PASS | A05 零请求复用 + Range 残片续传；H02 30% 中断仅请求剩余 7 片、H03 70% 中断仅请求剩余 3 片；真实 FFmpeg HLS 媒体 |
| 显式重新下载 | PASS | D3-04-D01 修复：`ReplayDownloads.redownload()` / `ReplayDownloadCoordinator.redownload()` 仅显式重下跳过硬门禁，下载器仍逐片 `canReuse` 校验；H04 损坏单分片只重下无效片；EditorViewModel 路径测试 |
| 失败与取消后的分片保留 | PASS | D3-04-D02 修复：失败/取消任务重启恢复保留有效分片并仅清理派生大文件；A22/A23/A24、H11 取消后重提复用 3 片；真实 H06 403 重解析 |
| 前台服务启动失败恢复 | PASS（JVM），设备注入 NOT TESTED | Review Fix 01 P1-01：`ReplayDownloadCoordinatorStartFailureTest` T01–T15（修复前 11/15 失败→修复后 15/15 通过），覆盖 FGS 限制/权限/IllegalState 异常回滚、attempt 运行身份隔离、并发取消、旧异常迟到、服务侧 `startForeground` 失败回执；详见 [service-start-failure-recovery.md](../../d3-04/service-start-failure-recovery.md)。真机系统 FGS 限制注入 NOT TESTED |
| 合并导出时间映射 | PASS | UE07 真机导出：多片段合并 01/05/06 帧数/时长/顺序符合累计区间；`ExportRange`/非零起点/非帧对齐/长视频中尾段测试；AI 批量 Scene A 高光时间轴与弹幕偏移映射（AI-CLOSEOUT §3） |
| ExportJournal | PASS | D3-04 C3 关键阶段/发布临界点；真机 `ExportJournalTest` 9 项；`ProjectExportCoordinatorTest`/`ExportCoordinatorGateTest` 异常与恢复对账 |
| 发布对账及未知状态处理 | PASS | C3/X1/X6：Unknown 对账、重复恢复、部分成功重试、去掉未知项；`TaskCenterDataSourcesTest`、`ExportJournalTest`、AI 片段 Scene B 部分失败重试、Scene C 强杀恢复（历史）；不重复发布半成品 |
| 最终 MP4 完整性 | PASS WITH NOTES | 见 [media-acceptance.md](media-acceptance.md)：D3-04 本轮 19 个 MP4 + Review Fix 01 14 个真实 HLS MP4 全部 `ffprobe`/`ffmpeg -xerror` 全量解码通过；相册人工播放/剪映导入为历史设备证据（AI-CLOSEOUT、RELEASE-01），当前 main 未重复人工走查 |

### 回放与导出的范围限制（不得视为 PASS）

- 真实回放供应商外网下载/播放列表切换：**BLOCKED**（无授权真实回放源/外网；以真实 FFmpeg 生成可解码媒体 + 本地真实 HTTP 完成链路验证）。
- H09 同 URL 内容替换：**PARTIAL（契约边界）**，需服务端 ETag/版本/签名清单才能检测。
- 真实系统 FGS 拒绝注入、真实 OS 强杀后的回放恢复（H10 已用真实 `force-stop` 覆盖下载；更复杂系统行为）、连接超时黑洞单独注入：分别标注 NOT TESTED / 见 D3-04 记录。
- 10/30 分钟长视频当前 main 未重跑（历史 Phase 10.5/RELEASE-02 有 1/5/30 分钟及 10 分钟 1080p60 等证据，60/120/180 分钟 NOT TESTED）。

## 3. AI 工作台

见 [ai-acceptance.md](ai-acceptance.md)。核心结论：Android 客户端/隔离后端幂等与账号隔离通过；真实付费能力关闭，真实云端多高光正例与企业计费流水 **NOT VERIFIED / BLOCKED**。

## 4. 结论

**PASS WITH NOTES（功能验收层面）**：main `4b43a86` 已覆盖首页/作品库/项目、回放下载恢复、导出与任务中心、AI 工作台全链路；未发现本轮需修改生产代码的新缺陷。未通过项集中在**正式 Release 签名与正式构建**、**目标设备矩阵完整性**、**真实付费供应商正例/计费**、**生产运维可核验性**，由发布门禁统一判定为 **BLOCKED**（见 [release-gates.md](release-gates.md) 与 [FINAL-RELEASE-READINESS.md](../FINAL-RELEASE-READINESS.md)）。
