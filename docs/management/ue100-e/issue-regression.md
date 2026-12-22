# 历史 Issue 最终回归（#92、#94–#99）

真机：HUAWEI NOH-AN00，Android 12（API 31），Debug 构建。所有结果为本轮 2026-12-21 重新执行；未调用真实付费服务、未下载真实数百 MB 直播回放。Issue 原始验收条件见 GitHub。

| Issue | 原始验收条件 | 本轮结果 | 本轮证据 |
|---|---|---|---|
| #92 播放画面选框/手势错位 | Fit 实际内容矩形、拖动/角点/双指/吸附/重置后跟随、普通与全屏一致、旋转素材、Fit/Crop、重开项目与预览导出一致 | **PASS** | `VideoRegionGestureTest` 9/9、`VideoRegionEditorOverlayTest` 2/2、`VideoRegionWarningTest` 4/4、`VideoRegionExportTest` 9/9 全部通过（65 项历史回归批次中）；渲染层与覆盖层共用显示矩形 |
| #94 回放下载体验 | 开始前明确下载含义/已知大小/估算标「约」；下载中可取消并说明返回影响、保留链接重试；封装/校验独立状态；就绪才启用下一步；失败原因与恢复 | **PASS（自动化/可控服务）** | `AiWorkspaceScreenTest` 26/26（含 `sourceDownloadShowsEstimatedTotalSeparateStagesCancelAndRetryWithPreservedLink`）；`AiWorkspaceViewModelTest` 取消/重试/分阶段用例；`Ue100eUiEvidenceTest` 下载页截图；**真实 638 MB 下载手工复验 NOT TESTED** |
| #94 用户补充项（设置摘要/全屏缩放） | 设置摘要展示能力组合与门禁；全屏双指缩放/平移/复位不改变播放状态 | **PASS** | `AiServiceSettingsSummaryTest`（JVM）；`FullscreenPreviewZoomTest` 2/2 真机复跑通过；`Ue100eUiEvidenceTest` 全屏 2.0 字体/横屏截图 |
| #95 Debug 重试后指纹不一致 | 模拟重试沿用输入素材元数据；真实来源不匹配仍拦截；校验输出 | **PASS** | JVM `AiWorkspaceViewModelTest.debugRetryUsesInputAssetMetadataAndAllowsBatchExport`、`batchExportRejectsFingerprintMismatchAndMissingSource`；设备 `Ai02WorkspaceDeviceTest` 4/4；`Ai03CloseoutDeviceTest` 真实夹具批量导出；R1 媒体表 02/08 产物 ffprobe/解码通过 |
| #96 批量导出失败提示不可见 | 失败原因在当前视口可见并提供入口；重试防重复提交并清理过期提示；小屏/大字体/多条高光 | **PASS** | `AiWorkspaceScreenTest` 26/26（`batchExportFailureStaysVisibleAtListBottomOnSmallLargeFontScreen` 等）；`AiPanelWorkflowTest` 15/15；JVM `batchExportFailureKeepsSelectionClearsStaleHintsAndRecoversAfterRelink` 等 |
| #97 跨入口重复下载 | 先编辑后分析/反向都只下载一次；取消失败重试清理；替换核对指纹；未用视频不下载 | **PASS（本地可控 HLS）** | `SharedReplayDownloadDeviceTest` 1/1、`ReplayAssetReuseTest` 1/1、`ProjectDraftStoreTest` 2/2；JVM `inFlightReplayDownloadStartedByEditorIsSharedWithoutSecondTaskOrRegistration`、`linkProjectReusesExistingReplayAssetWithoutDownloadingAgain`；**真实网络双入口 NOT TESTED** |
| #98 重复适配控件 | 视频页仅一组适配控件，保留恢复全画面/取消选中；切换/全屏入口同步；小屏大字体可操作 | **PASS** | `VideoAssetPanelTest` 9/9、`VideoSelectionBarTest` 1/1、`Ue100eUiEvidenceTest` 视频/画面面板 2.0 字体截图；源码唯一适配入口在 Canvas 面板 |
| #99 帧率显示 29.98 与实际 30 | 视频轨时间范围+帧数平均帧率、保留真实非整数、容器时长兼容、无音轨/音频稍长/VFR 回归 | **PASS** | JVM `VideoFrameRateTest` 全量通过；真机 `Mp4PresentationDurationDeviceTest` 6/6；`Ue100eUiEvidenceTest` 作品详情显示 29.97 FPS（真实非整数保留）；本轮 R1 产物 ffprobe 30/1、60/1 精确；**系统相册作品详情逐字核对 NOT TESTED（未重复录屏）** |

## 补充说明

- 全部 65 项历史/相关设备回归在同一真机批次通过，命令与类列表见 [test-results.md](test-results.md)。
- #92、#94–#99 在当前 GitHub 状态已为 CLOSED；本轮未关闭/重开 Issue。
- 未验证的真实大文件下载、真实直播、系统相册逐字核对与剪映二次编辑仍列在 [remaining-issues.md](remaining-issues.md)。
