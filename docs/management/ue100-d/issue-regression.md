# 历史问题专项回归（#92、#94–#99）

真机：HUAWEI NOH-AN00，Android 12（API 31），Debug 构建。全部验收条件以 GitHub Issue 原始描述为准；本轮均为自动化/模拟/夹具验证，未调用真实付费服务、未下载真实数百 MB 直播回放。

| Issue | 原始问题摘要 | 复验结果 | 本轮证据与备注 |
|---|---|---|---|
| #92 | 16:9 画布载入 9:16 直播回放，Fit 模式下编辑框仍为 16:9，左右留白也触发拖动，选框与控制点错位 | PASS | 真机 `VideoRegionGestureTest` 9/9、`VideoRegionEditorOverlayTest` 2/2、`VideoRegionWarningTest` 4/4、`VideoRegionExportTest` 9/9 全部通过；覆盖 Fit/Crop 共用渲染矩形、拖动/角点/双指/复位、旋转素材、普通与全屏编辑一致、重开项目与预览/导出一致 |
| #94 | AI 回放下载：按钮语义不明确、下载中无法直接取消、封装/校验仍显示 100%、下一步过早启用 | PASS（自动化/模拟） | 真机 `AiWorkspaceScreenTest.sourceDownloadShowsEstimatedTotalSeparateStagesCancelAndRetryWithPreservedLink` 通过：开始前下载语义、已知/估算总量（“约”）、下载中取消与返回影响提示、传输/封装/校验独立状态与不确定进度、就绪后才启用下一步、保留链接重试；JVM `AiWorkspaceViewModelTest.replayDownloadCanBeCancelledKeepsLinkForRetryAndSeparatesTransferFromVerificationStages` 通过。未重复真实 638 MB 回放下载人工走查 |
| #94（用户补充项） | 设置摘要、全屏缩放等体验问题 | PASS（自动化） | JVM `AiServiceSettingsSummaryTest` 4 项全部通过（能力组合摘要、重分析未开放状态、门禁派生）；真机 `FullscreenPreviewZoomTest` 2/2 通过（横/竖画布双指缩放、平移、复位，不改变播放状态） |
| #95 | Debug Fake 模拟高光重试后原片指纹与来源不一致，真实回放无法完成本地切片导出 | PASS | JVM `AiWorkspaceViewModelTest.debugRetryUsesInputAssetMetadataAndAllowsBatchExport`（重试沿用输入素材元数据，指纹一致，可批量导出；真实来源不匹配仍被拦截由 `batchExportRejectsFingerprintMismatchAndMissingSource` 覆盖）；真机 `Ai02WorkspaceDeviceTest.debugFakeRetryBindsSubmittedAssetMetadataAndAllowsBatchExport` 通过；`Ai03CloseoutDeviceTest` 用同一真实夹具导出两段 960×540 H.264+AAC MP4，宿主机 ffprobe/ffmpeg 校验时长/比例/音轨/解码通过 |
| #96 | 高光批量导出失败仅在页顶反馈，底部点击后看似无响应，且“已保留片段”与导出状态混淆 | PASS | 真机 `AiWorkspaceScreenTest.batchExportFailureStaysVisibleAtListBottomOnSmallLargeFontScreen`（320×560、1.3 字体、6 条高光、滚动到底部触发，固定栏上方展示“无法开始批量导出”+失败原因+重新关联/返回审核入口，并断言可点击）与 `batchExportPreparingDisablesRetryAndHidesStaleError` 通过；JVM `batchExportFailureKeepsSelectionClearsStaleHintsAndRecoversAfterRelink`、`batchExportMissingSourceRequiresRelinkAndSelectionChangeClearsError` 通过（清理过期提示、保留勾选/参数、阻断重复提交） |
| #97 | 同场直播约 638 MB 回放被编辑与 AI 重复下载；需共享素材索引、下载与缓存 | PASS（可控测试服务） | 真机 `SharedReplayDownloadDeviceTest` 1/1：本地拦截 HLS 播放列表/分片，两入口并发 submit 只启动 1 个任务、完整链路只登记 1 次素材、完成后再次 submit 不重下、失效后允许重新下载；`ReplayAssetReuseTest` 1/1 验证复用/删除失效；JVM `EditorViewModelTest`、`AiWorkspaceViewModelTest.inFlightReplayDownloadStartedByEditorIsSharedWithoutSecondTaskOrRegistration` 覆盖替换保护、切项目与重启。真实网络环境未执行 |
| #98 | 画布下方与视频面板同屏出现两组“完整显示/裁剪填满”控件 | PASS | 真机 `VideoAssetPanelTest` 9/9、`VideoSelectionBarTest` 1/1 通过；源码检查统一适配控件仅在 Canvas 面板 `CanvasPanelContent` 渲染一组 `video_fit_title`，视频面板保留素材选择/替换/移除与 `VideoSelectionBar`，无重复适配入口；小屏/大字体/全屏入口由 `Ue100dUiEvidenceTest` 与 `UnifiedWorkspaceTest` 覆盖 |
| #99 | 结果页/作品详情把实际 30 FPS 视频显示为 29.98 FPS；模板百分号与帧率统计 | PASS | JVM `VideoFrameRateTest` 2 项通过（600 帧 / 20,000,000 µs = 30.0；600 帧 / 20,020,000 µs 保留 29.97003；无效值返回 null）；`MediaStoreVideos.readVideoFrameRate` 使用视频轨 `KEY_DURATION` + 视频帧数计算平均帧率，不再使用含音频尾部的容器时长；真机 `CustomTemplateEditorScreenTest` 7/7 通过（含 `precisionDialogKeepsImagePercentLabelWhenSwitchingUnits` 模板百分号标签回归）；`Mp4PresentationDurationDeviceTest` 6/6 通过（展示时长约束） |

## 未在历史 Issue 回归中执行的部分

- #94 的真实 638 MB 下载在真实网络/系统通知栏上的手工复验；
- #97 的真实直播双入口下载；
- #99 在系统相册作品详情页对真实导出文件逐字核对“30 FPS”（本轮通过单测、源码与导出产物帧率/时长验证，未录屏核对结果页文本）。
