# RELEASE-05 高光审核、调整与片段导出验证

- 日期：2026-12-22
- 设备：OPPO PGFM10 / Android 16 / API 36（Debug + AndroidTest）
- 结论：**PASS**（OPPO 真机自动化：结果审核/编辑/调整/删除/持久化/单片段/批量/失败重试/取消/恢复 + 真实导出与相册发布；导出不重新触发收费分析）。

## 1. 本轮 OPPO 实际执行

| 测试类 | 用例数 | 覆盖 | 结果 |
| --- | ---: | --- | --- |
| `AiClipBatchExportDeviceTest` | 4 | 3 片段串行导出（最大并发=1、顺序、唯一文件名/任务 ID/相册记录、红闪与弹幕时间映射、H.264 960×540 + AAC、产物可读）、重复名称唯一命名、部分失败仅重试失败片段（已完成不重导、不覆盖）、取消当前片段且剩余标记 Cancelled 不发布 | OK（本轮 70 项批） |
| `AiClipExportDeviceTest` | 1 | 编辑后的单个高光片段端到端导出 | OK（本轮 70 项批） |
| `Ai03CloseoutDeviceTest` | 1 | 真实 ViewModel → 审核/编辑 → 冷启动恢复 → 批量导出队列 → 导出产物校验/相册发布/音视频首尾偏差/红闪与弹幕同步 | OK（单独运行 8.921s；见 OBS-R05-01 批跑顺序说明） |
| `AiWorkspaceScreenTest` / `AiPanelWorkflowTest` | 27 + 15 | 高光/章节展示、审核状态（通过/调整/删除）、定位时间轴、AI 面板/剪辑联动、来源与账号隔离 | OK（本轮） |
| `Ai02PreviewDeviceTest` | 7 | 真实 ExoPlayer 高光预览比例/旋转/布局 | OK（本轮） |
| `D3AiRecoveryUiTest` | 2 | 异常恢复/原请求核验/费用确认 UI | OK（本轮） |
| `Ai02WorkspaceDeviceTest` | 4 | 缓存缺失显式失败、不假造结果、上传恢复同任务、切号清空 | OK（本轮） |
| `Ai02CacheAndAccountDeviceTest` | 4 | 离线缓存、服务端完成不重复付费调用、账号隔离/重登恢复 | OK（本轮） |

共 **71 项** OPPO 真机 AI 设备测试通过（70 项批次 + `Ai03CloseoutDeviceTest` 独立复跑 1 项）。

## 2. 导出不重新触发收费分析

| 证据 | 结果 |
| --- | --- |
| 隔离矩阵 AI18（AI 片段重复导出） | 后端无片段导出接口；Android 仅复用结果快照，`httpCreateRequests=1`、`jobsAdded=0`、供应商调用 0 |
| 跨进程主链路已知 jobId 重进/结果读取 | 创建请求 0、供应商调用 0、jobs+0 |
| 真机设备端 E2E 重开恢复 | 重建 Repository 后读取本地快照，宿主 `provider_calls` 未增加（asr_submit/llm_summary/llm_highlight 各 1） |
| `AiClipBatchExportDeviceTest`（导出/重试/取消） | 仅调用导出服务/校验/相册发布；无 `/analysis-jobs` 创建或供应商调用（测试内无 AI API 调用） |

## 3. 媒体与产物

- 本轮 OPPO 设备端导出产物校验：H.264 960×540、AAC 原声、时长与剪辑范围一致、文件唯一命名、相册记录数=1、源红闪映射到输出 1033/2033/2533ms、弹幕偏移仅应用一次、音视频首尾偏差在容差内（`AiClipBatchExportDeviceTest`/`Ai03CloseoutDeviceTest` 断言全部通过；其媒体质量在 RELEASE-04 同机已用宿主机 ffmpeg 做全量解码复核，本轮未重复拉取产物）。
- 高光结果、审核与导出队列持久化：`FileAiHighlightReviewStore`、`FileAiClipQueueStore`；JVM `AiClipStoresTest`/`AiWorkspaceViewModelTest` 与设备恢复用例通过；测试结束清理已发布测试作品。

## 4. 未验证

- 真实后端分析结果在真机 UI 中逐项人工审核/导出（本轮真实后端 E2E 在数据层验证结果解析；UI 审核/导出由脚本化 API 的真机自动化验证）。
- 真实供应商高光质量与人工审核效率（Phase B）。
