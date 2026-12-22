# D3-04 验收矩阵

状态仅使用：`PASS` / `FAIL` / `BLOCKED` / `NOT TESTED` / `OUT OF SCOPE`。
标注「历史」表示沿用前一批次设备/真实环境证据，不计入本轮重新执行；其余为本轮实际执行。

## 一、#150 回放下载与恢复（A01–A28）

完整逐项证据见 [replay-network-recovery.md](replay-network-recovery.md)。

| 编号 | 场景 | 结果 | 本轮证据摘要 |
| --- | --- | --- | --- |
| A01 | 正常下载全部分片 | PASS | JVM 真实 HTTP + 真机真实 HTTP：每片 1 次、字节/内容一致、证明有效 |
| A02 | 约 30% 断网 | PASS | JVM 真实 HTTP（10 片第 3 片断流）；真机失败重试复用 |
| A03 | 约 70% 断网 | PASS | JVM 真实 HTTP（10 片第 7 片断流） |
| A04 | 进程终止后恢复 | PASS | 真机新协调器 + 真实 journal/分片恢复 `Interrupted` |
| A05 | 有效分片续传 | PASS | 真实 HTTP 零请求复用 + Range 残片续传 |
| A06 | 单片丢失 | PASS | JVM + 真机仅重下缺失分片 |
| A07 | 单片损坏 | PASS | JVM + 真机同步字节损坏拒绝复用并仅重下该片 |
| A08 | 单片截断 | PASS | JVM 长度/TS 结构/SHA 检测并重下 |
| A09 | manifest 缺失/损坏 | PASS | 真机缺来源身份/空清单保守判定不可续传 |
| A10 | 播放列表 403 | PASS | 真机播放列表 HTTP 403 失败且零分片请求 |
| A11 | 分片 403 | PASS | JVM + 真机 403 重试上限后失败无残留 |
| A12 | 404 / 410 | PASS | JVM 真实 HTTP 各自 3 次后失败无残留 |
| A13 | 429 / 5xx | PASS | JVM 429→503→200 重试成功；真机 503 失败保留已下载分片 |
| A14 | 连接/读取超时 | PASS（读取超时真实注入） | JVM 读超时 150ms 真实注入；连接超时共用同一配置，未单独黑洞注入 |
| A15 | 地址过期后重新解析 | PASS | 真机新播放列表 URL + 新签名参数；JVM UI 重新下载路径 |
| A16 | 同索引不同 URL | PASS | JVM 真实 HTTP + 来源身份单测（同 SHA 也拒绝） |
| A17 | Media Sequence 变化 | PASS | JVM 真实 HTTP 全部复用失效 |
| A18 | 分片数量变化 | PASS | JVM 清理过期分片；真机协调器过滤证明并复用剩余分片 |
| A19 | 查询参数变化 | PASS | JVM 真实 HTTP 仅重下变化分片 |
| A20 | 历史记录缺来源身份 | PASS | JVM + 真机解码丢弃条目并重下 |
| A21 | 并发分片完成 | PASS | JVM + 真机串行合并证明不丢失 |
| A22 | 取消双击 | PASS | JVM `EditorViewModelTest`；真机 `markCancelling` 幂等 |
| A23 | 完成与取消竞争 | PASS | 真机完成先到不被取消覆盖 |
| A24 | 目标被另一任务替换 | PASS | 真机运行中拒绝替换；旧取消不命中新任务 |
| A25 | 同一素材多项目引用 | PASS | 真机历史回归重跑：合并单一任务/复用素材 |
| A26 | 已下载文件被外部删除 | PASS | 真机分片外部删除仅补下；素材移除测试 |
| A27 | 存储空间不足 | PASS | 真机注入可用空间 0：网络前失败并提示 |
| A28 | 下载中快速切换项目 | PASS | JVM 项目隔离与 A→B→A 快速切换 |

## 二、#152 跨页验收 X1–X8

| 用例 | 原始验收要点 | 结果 | 本轮/历史证据（测试代码） |
| --- | --- | --- | --- |
| X1 · P1/P2 | 首页、作品、中心均不提供后台导出进度；点失败/中断卡直达详情；取消后从动态和当前导出卡消失，中心仍能从来源读到取消 | PASS | `ExportHistoryScreenTest.runningExportIsNotShownInGalleryAndFailedShortcutRemainsAvailable`、`TaskCenterScreenTest.detailShowsSourceChildrenUnknownFileDeletedAndNoFakeExportControls`、`D3CrossPageUiTest.homeDynamicsShowsOnlyTwoRowsAndOpensDetail`/`homeDynamicsHidesWithoutTasksAndShowsSingleTaskOnly`、`TaskCenterDataSourcesTest`（设备 128 项批次 + JVM） |
| X2 · P2/P7 | 空作品可进中心；搜索「安可」并切「已完成」→ 中心 → 成片 → 连续返回，搜索/筛选/锚点不丢；文件移除、权限失效、记录隐藏 | PASS（权限撤销真实注入：NOT TESTED） | `ExportHistoryScreenTest` 全套（空库入口、往返保留搜索筛选锚点、缺失分组）、`TaskCenterBackNavigationTest.detailBackRestoresFilterAndListAnchor`、`TaskCenterNavigationStateTest.stateRestorationKeepsFilterSelectionAndBackTarget`、`GalleryViewModelTest.resultBecomesUnavailableAfterFileIsRemoved`/`hidingAnEntryLeavesThePublishedVideoAvailable`；权限失效分支由 `TaskVideoAccess.Denied` + `result.video-denied` 代码审查确认，未在真机撤销系统权限 |
| X3 · P3/P8 | 视频面板 → 详情 → 取消下载 → 返回，卡片同步已取消，播放头不动；分片损坏不得显示有效续传；其他项目同名下载不可接管 | PASS | `D3RecoveryUiTest`（含新增 360dp/2.0 字体用例）、`EditorViewModelTest.cancelReplayDownloadDoubleClickIsDeduplicatedPerTask`/`replayDownloadIsIsolatedToTheCurrentProject`/`rapidReplayProjectSwitchKeepsDownloadCardBoundToCurrentProject`、`VideoAssetPanelTest`、`ReplayNetworkMatrixDeviceTest.interruptedTaskWithCorruptSegmentRequiresExplicitRedownloadAndReusesOthers` |
| X4 · P4 | 提交应答丢失 → 面板与独立页均显示核验 → 中心往返零新提交；退出、换号、服务关闭时无旧标题/旧操作 | PASS | `AiWorkspaceViewModelTest.unknownCreateOutcomeRestoresAndResumesWithoutDuplicateCreation`/`openingTaskFromCenterForKnownJobReusesLocalSnapshotWithoutNewAnalysisRequest`/`repeatedVerificationTimeoutsKeepUnknownOutcomeFrozenKeyAndOriginalRequest`、`D3AiRecoveryUiTest`、`AiPanelWorkflowTest`、`AiWorkspaceScreenTest`、`TaskCenterNavigationStateTest.logoutAndExpiryWhileAiDetailShowsImmediatelyClearsContentAndReturnsToList` |
| X5 · P5/P7 | 生成 → 返回 → 继续导出保持同一 ID；确认取消须等停机再退出；切桌面/锁屏后不继续编码，返回先核对不自动重做 | PASS（本轮真实锁屏/切后台见 C4 说明） | `RenderTaskScreenTest`、`ProjectExportUiTest`、`EditorViewModelTest`/`ExportForegroundSessionTest`/`ProjectExportCoordinatorTest`（JVM 全量）、`ExportCoordinatorEngineTest` 历史设备证据；真实进程冻结见 `export-lifecycle-acceptance.md` |
| X6 · P6 | 项目批次与 AI 片段运行中无法收起/离开，失去前台不启动下一项；队列停止 → 中心核对未知子项 → 返回统计更新；重复核对不重发编码；AI 队列不误用项目批次重试 | PASS | `ProjectExportUiTest`、`AiClipBatchExportDeviceTest`（4 项：串行/唯一命名/部分失败重试/取消不发布）、`ProjectExportCoordinatorTest`、`AiClipExportCoordinatorTest`、`TaskCenterDataSourcesTest`/`TaskCenterDataSourcesReviewFixTest`、`TaskCenterNavigationDeviceTest.seededStoppedBatchOpensDetailFromRealListAndReturnsWithBack` |
| X7 · P8 | 旋转、杀进程、快速双击、原项目删除、跨项目取消切换、AI 子页返回；无重复路由/提交/意外播放/静默换项目；系统返回与箭头一致 | PASS（真实杀进程沿用历史证据） | `TaskCenterNavigationStateTest`（直接详情返回来源、快速打开/返回、删除任务失效、重建恢复）、`TaskCenterBackNavigationTest`、`D3TaskFoundationDeviceTest`（旋转/重建）、`D3CrossPageUiTest.taskOriginResultDoesNotAutoPlayOrShowNewExportSuccess`、`EditorViewModelTest`/`AiWorkspaceViewModelTest`（JVM）；真实进程强杀恢复 `AiClipRecoveryDeviceTest` 为 11:50 上一批次设备证据 |
| X8 · 联动 | 导入中、权限弹窗、模板应用、全屏、AI 同意页、通知取消及 360 dp 大字模式；确认弹窗优先返回，任务列表不遮挡未提交输入 | PASS（人工 TalkBack 走查另见 E3） | 本轮设备回归含 `ImportScreenTest`、`MyTemplatesScreenTest`/`FullscreenPreviewZoomTest`（补充批次）、`AiWorkspaceScreenTest`、`AiPanelWorkflowTest`、`ProjectExportUiTest`、`TaskCenterScreenTest`（360dp/1.5/2.0 字体/浅色）、`D3RecoveryUiTest`（新增 360dp/2.0 字体）、`TaskCenterNavigationStateTest`、`D3AiRecoveryUiTest` |

## 三、专项 C 导出生命周期（摘要）

完整见 [export-lifecycle-acceptance.md](export-lifecycle-acceptance.md)。

| 组 | 覆盖 | 结果 |
| --- | --- | --- |
| C1 四类导出 | 单次/合并/分别/AI 片段 + Legacy/Media3/纯弹幕/带原声 | PASS（既有引擎矩阵 + 本轮 41 项导出设备测试 + 19 个真实 MP4） |
| C2 前台生命周期 | 正常、返回/取消确认、重复取消、权限、旋转/重建、临时失焦、切后台/锁屏、进程终止恢复、常亮与 WakeLock 释放 | PASS（JVM 会话/协调器 + Compose 进度页 + 真机 C4 冻结脚本，详见文档） |
| C3 关键阶段与发布临界点 | Preparing/Initializing/Encoding/Finalizing/Saving、MediaStore 提交点、Journal、批次切换、Unknown 对账、重复恢复 | PASS（`ProjectExportCoordinatorTest`/`ExportCoordinatorGateTest`/`ExportJournalTest` 等；详见文档） |
| C4 #129 HarmonyOS | 前台长导出、后台/锁屏、180s 冻结超时、临时失焦、Finalizing/Saving 卡死、手动重试、WakeLock/临时文件释放 | PASS（本轮重跑 `Release02FreezeRecoveryDeviceTest` 外部冻结脚本 + 既有最终状态设备用例；细分见文档） |

## 四、专项 D AI 幂等与防重复计费

完整矩阵见 [ai-idempotency-and-billing.md](ai-idempotency-and-billing.md)。零真实付费调用；D01–D25 中可直接在 Android 客户端/Mock 验证的项 PASS，真实供应商计费与后端生产契约验证 BLOCKED（范围禁止）。

## 五、专项 E UI/UX、无障碍与设备兼容

完整见 [ui-accessibility.md](ui-accessibility.md)。本轮设备回归覆盖 360dp + 1.5/2.0 字体、深浅色、长标题、空/错误/离线态、48dp 触控（Compose/代码审计）；横屏独立矩阵、人工 TalkBack 走查、真实键盘遮挡未逐项执行（NOT TESTED）。

## 六、专项 F 真实导出媒体质量

见 [media-verification.md](media-verification.md)：本轮 19 个 MP4 全量解码 OK、PTS 单调、0 黑段、无重复发布/半成品；历史强杀恢复 3 个 MP4 单独标注。

## 七、统计汇总

| 专项 | PASS | FAIL | BLOCKED | NOT TESTED | OUT OF SCOPE |
| --- | ---: | ---: | ---: | ---: | ---: |
| #150（A01–A28 + 附加要求） | 28 + 10 | 0 | 1（真实供应商链路） | 2（真实 OS 杀进程复跑、连接超时黑洞注入） | 0 |
| #152 X1–X8 | 8 | 0 | 0 | X2 权限撤销真实注入（子项） | 0 |
| 专项 C（C1–C4 组） | 4 | 0 | 0 | 详见导出文档 | 0 |
| 专项 D（D01–D25） | 25 项客户端/Mock 可验证 | 0 | 真实付费服务与生产库验证（按范围禁止） | 与真实供应商计费等价结论 | 0 |
| 专项 E | 已执行语义/尺寸/字体项 | 0 | 0 | 横屏全页、人工 TalkBack、真实键盘 | 0 |
| 专项 F | 19 MP4 本轮 + 3 历史 | 0 | 0 | 10m/30m 长视频本轮未重跑（历史基线） | 0 |

## 八、Review Fix 01（PR #158 审核整改）

完整整改表与证据索引见 [REVIEW-FIX-01.md](REVIEW-FIX-01.md)。

| 编号 | 场景 | 结果 | 本轮证据 |
| --- | --- | --- | --- |
| P1-01 | 下载服务启动失败回滚/重提/竞态/运行身份隔离 | **PASS** | `ReplayDownloadCoordinatorStartFailureTest` T01–T15（修复前 11/15 失败，修复后 15/15 通过）；JVM 1139 通过；既有设备回归通过 |
| P2-01 | 真实可解码 HLS 下载/恢复/remux/adopt/预览/导出 + 主机校验 | **PASS**（真实供应商外网 BLOCKED） | `RealHlsMediaDeviceTest` 13/13；`RealHlsProcessDeathDeviceTest` H10 强杀恢复；14 个真实 MP4 `ffprobe`/`ffmpeg` 全量 PASS（见 [real-hls-media-verification.md](real-hls-media-verification.md)） |
| P2-02 | Python 后端隔离环境、后端完整测试、AI01–AI20 模拟计费矩阵 | **PASS**（真实计费 BLOCKED，物理 Android↔本地 API 跨进程 NOT TESTED） | 775 passed/3 skipped/0 failed；AI 矩阵 21 行 PASS；真实供应商调用 0、付费 0 元（见 [backend-isolated-verification.md](backend-isolated-verification.md)） |
| P2-03 | 390dp 矩阵、横屏/重建、真实 URI 权限撤销恢复、分屏入口、Compose 无障碍 | **PASS WITH NOTES**（真实 TalkBack 人工听审/语音听审 NOT TESTED） | 新增 21 项设备/Compose 测试通过；分屏 dumpsys/截图；人工步骤记录（见 [ui-accessibility-review-fix.md](ui-accessibility-review-fix.md)） |
| EXTRA-01 | 重新下载与手动素材绑定一致性 | **PASS**（修复 P1 缺陷 D3-04-D05） | `EditorViewModelTest` 新增 6 项回归通过；行为与确认文案一致 |
