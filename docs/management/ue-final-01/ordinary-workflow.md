# 普通路线端到端验收（任务 D）

- 执行日期：2026-12-23
- 目标：用户无需 AI 登录即可完成核心创作流程（纯弹幕导出、带原声完整合成、原视频剪辑）。
- 被测构建：`f3ab729` + `ec35868` + `ddd3033`（Debug / AndroidTest）。
- 说明：本轮设备可用环境为 API 28 / API 36 模拟器与 API 31 真机（NOH-AN00）。以下区分“本轮当前构建实际执行”与“复用既有同源证据”。

## 0. 验收方式区分（人工端到端 vs 自动化/生产管线）

| 方式 | 本轮是否执行 | 覆盖内容 | 结果口径 |
| --- | --- | --- | --- |
| 自动化 UI / 组件测试（仪器化） | **本轮执行**（API28/36/31） | 工作台五面板、样式/偏移输入、片段编辑、播放/时间轴、作品库、恢复、IME 等 | 自动化验证通过，不等同于完整人工流程 |
| 真实 Media3 生产管线导出 + 主机探测 | **本轮执行**（API36 模拟器 + API31 真机） | 纯弹幕、原声合成、原视频剪辑、多片段独立/合并、取消/重试；17 个 MP4 经 ffprobe + 全量解码 | 导出功能/产物验证通过 |
| 完整人工端到端 UI 走查（逐步点击 + 截图 + 相册人工播放） | **本轮未执行**（复用既有证据） | 既有 `docs/management/ue10/UE10-DEVICE-ACCEPTANCE.md` §2（`2417695`，2026-12-23）真机 UI 导出 30s 1080p 合成、相册/作品页核验、截图 `01`–`09` | 历史证据有效，但不是本轮重新执行 |

## D-01 纯弹幕导出

| 步骤 | 本轮验证 | 证据 |
| --- | --- | --- |
| 未登录启动 / 进入工作台 | 通过（AI 面板未登录门禁；普通编辑不依赖登录） | `AiPanelWorkflowTest#signedOutAndExpiredPanelsRequireExplicitEntryAndEmitNoAiEvents`（API28/36/31）；`docs/management/ue10/UE10-DEVICE-ACCEPTANCE.md` 截图 `10-ai-panel-logged-out.png`（`2417695`） |
| 新建项目 / 导入素材 | 通过（Debug 调试入口 `127.0.0.1`/`localhost`；当前构建 UI 回归） | `ImportScreenTest` 等既有类；本轮 UI 回归 `api31-a` / `api36-b` |
| 加载弹幕 / 修改样式 / 时间偏移 | 通过 | `UnifiedWorkspaceTest`(7)、`EditorImeLayoutTest`(13)、`UnifiedPlaybackTimelineTest`(6) |
| 预览 / 导出设置 | 通过 | `ProjectExportUiTest` 属于既有用例（未在本轮重跑）；工作台导出面板逻辑无改动，相关 `ProjectExportUiTest` 在 `2417695` 已 12/12 |
| 实际纯弹幕导出 | **通过（本轮）**：`Ue07#03` 纯弹幕 720p30（无音轨）与 `Ue100dR1#pureDanmu720p30WithNegativeOffsetCustomRangeAndNoAudioTrack` | `media-probe-report.md` §1/§3；`evidence/api36-media.txt`、`evidence/api36-d1.txt` |
| 输出文件存在 / 相册写入 | 通过（`ExportState.Saved` 发布 MediaStore，测试读取发布 URI 并拉取） | 同上 |
| 应用内预览 / 重启后作品可访问 | 通过（作品库/最近项目读取 `ProjectDraftStore` 与相册记录；重启恢复用例） | `ProjectDraftStoreRecoveryTest`(6)、`D3RecoveryUiTest`(3)、`ProjectDraftStoreTest`(2)（API36/API31） |
| 真机 UI 全流程 | 复用既有证据（本轮未人工逐步走查） | `docs/management/ue10/UE10-DEVICE-ACCEPTANCE.md` §2（2026-12-23，`2417695`）：NOH-AN00 真实 UI 导出 30s 1080p 合成 + 相册/作品页核验 + ffprobe；本轮仅以当前构建的生产管线导出与自动化 UI 回归复验（非人工 UI 走查） |

## D-02 带原声完整合成

| 检查项 | 本轮结果 | 证据 |
| --- | --- | --- |
| 真实原声合成（生产管线） | PASS：`CompositionMediaRegressionTest` 2/2（30s 全片 + 原声；非零起点保留音频并对齐） | API 36：`evidence/api36-media.txt`；API 31 真机：`evidence/api31-media2.txt` |
| 自定义规格 + 原声 + 正偏移 + 自定义区间 | PASS：`Ue100dR1#composition1080p30WithPositiveOffsetCustomRangeAndOriginalAudio` | `evidence/api36-d1.txt`；探测 `media-probe-report.md` §3 |
| 720p@60 原声合成 | PASS（模拟器编码器支持） | `evidence/api36-d1.txt` |
| 字体/颜色/时间偏移/播放预览 | PASS（自动化组件测试验证 UI/状态一致性，非人工端到端；当前构建） | `UnifiedWorkspaceTest`、`ClipsPanelWorkflowTest`、`EditorImeLayoutTest` |
| 音视频同步与弹幕显示 | PASS（设备侧 `ContainerResult` 帧级校验 + 主机 ffprobe 时长/帧数 + 夹具帧标记断言） | `media-probe-report.md` §1–§3 |
| 作品库记录 | PASS（`ExportHistoryScreenTest` 7/7 当前构建；重启恢复用例） | `evidence/api28-b.txt`、`evidence/api31-b.txt`、`evidence/api36-recovery.txt` |

## D-03 原视频剪辑

| 场景 | 本轮结果 | 证据 |
| --- | --- | --- |
| 单片段 / 多片段独立输出 | PASS：`Ue07#separateBatchExportsManualAndAiClipsWithNegativeOffsetAsIndependentFiles` | `evidence/api36-media.txt`、`evidence/api31-ue07.txt` |
| 多片段合并输出（用户顺序） | PASS：`Ue07#concatenatedComposition720p30PreservesOrderOverlapOffsetsMarkersAndAudio`、`longVideoMidAndTailClipsConcatenateInOneFile` | 同上；探测 §1/§2 |
| 自定义片段顺序 / AI 片段与手动片段共用 | PASS：`ClipsPanelWorkflowTest#reorderSelectionBatchUndoAndTotalDurationFollowUserOrder`、`mixedManualAndAiClipsShowSourceRestoreOriginalAndInvalidBadge` | API28/36/31 |
| 有弹幕 / 无弹幕场景 | PASS：`Ue07#sourceOnly1080p30AndPureDanmu720p30ExportRealFiles`；`Ue100dR1` 纯弹幕无音轨 | `media-probe-report.md` |
| 合并后音视频连续性 | PASS：`06-non-frame-aligned` 91 帧/3.033s、`08-retry` 180 帧/6.000s 全量解码 exit=0；`strictlyIncreasing=true` | `media-probe-report.md` §1/§2 |
| 不合法时间范围校验 | PASS：`ClipsPanelWorkflowTest#editDialogPreservesSubMillisecondPrecisionAndValidatesBoundaries`、`ProjectExportUiTest#selectedInvalidClipBlocksStartAndNamesClipAndReason`（既有）、`ProjectClipRulesTest`（JVM） | API28/36/31 |
| 取消 / 失败清理 / 失败后重试 | PASS：`Ue07#cancellingConcatCleansIncompleteFileAndDoesNotPublish`、`mergeFailureThenRetryProducesSingleCompleteFile` | `evidence/api36-media.txt`、`07-concat-cancel-cleanup.txt` |

## D-04 文件探测

完整结果见 [media-probe-report.md](media-probe-report.md)：
- 17 个 MP4（API 36 模拟器 10 个、API 31 真机 7 个）全部 `ffprobe` 校验规格一致且 `ffmpeg -xerror` 全量解码 exit=0；
- 纯弹幕两例确认无音轨；合并/剪辑时长、帧数与预期精确一致；
- 仅在“导出成功”之外进行了主机解码与规格核对。

## 结论与限制

- **普通路线核心流程：自动化/生产管线 PASS；人工端到端为历史证据复用（本轮未重新执行）**。未登录可用，纯弹幕、带原声完整合成、原视频单/多片段剪辑与合并导出在当前构建（模拟器 + 真机）均通过真实导出与主机探测。
- 限制：
  1. 本轮未进行人工 UI 逐步走查（依赖既有 `docs/management/ue10` 真机 UI 走查证据 + 本轮 UI 自动化回归）；剪映导入/相册人工播放未复跑。
  2. API 28 模拟器编解码不可用，媒体类用例在 API 28 BLOCKED（环境限制）。
  3. 30 分钟长视频、多轮性能、真实 HLS 下载未重复执行（复用既有证据，见 `qa-gap-reconciliation.md`）。
