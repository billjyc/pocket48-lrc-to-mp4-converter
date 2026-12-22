# UE100-E 测试与构建结果

设备：HUAWEI NOH-AN00，Android 12（API 31），Debug 包 `com.pockt48.lrc_to_cc_video.debug`，测试包 `com.pockt48.lrc_to_cc_video.debug.test`。安装使用 `adb install -r` 覆盖，未卸载、未清空测试设备应用数据。

## 1. 构建、JVM 单元测试与 Lint

执行命令（仓库根目录）：

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
```

结果：**BUILD SUCCESSFUL**

| 项 | 结果 |
|---|---|
| `assembleDebug` | PASS |
| `assembleDebugAndroidTest` | PASS |
| `testDebugUnitTest` | **130 类 / 987 用例 PASS**，0 失败 / 0 错误 / 0 跳过（基线 984 + 本轮新增 3 项 `EditorViewModelTest` 回归） |
| `lintDebug` | **0 errors / 149 warnings / 1 hint**；本轮修改文件未新增 Lint 告警（`lint-results-debug.txt` 中无本分支新增/修改文件条目；未关闭或压制任何检测器） |

## 2. 本轮真机执行结果（去重统计）

| 批次/测试类 | 用例数 | 结果 | 覆盖 |
|---|---:|---|---|
| `Ue100eUiEvidenceTest`（新增） | 18 | PASS | 全页面 UI 矩阵、可达性、大字体排版/对比度、错误可见性、35+ 截图 |
| `Ue100dUiEvidenceTest` | 14 | PASS | 既有矩阵回归（避免本次 UI 结构调整回归） |
| `UnifiedWorkspaceTest` | 7 | PASS | 五面板/单播放器/输入保留/小屏大字体 |
| `ProjectExportUiTest` | 10 | PASS | 统一导出设置、合并确认、Unknown/错误可见（新增 2 项） |
| `AiPanelWorkflowTest` | 15 | PASS | AI 面板状态/授权/进度/部分失败/结果/隔离 |
| `FullscreenPreviewZoomTest` | 2 | PASS | 全屏缩放/平移/复位 |
| `RenderTaskScreenTest` | 2 | PASS | 渲染页常亮与导出错误可见（新增 1 项） |
| `ClipsPanelWorkflowTest` | 17 | PASS | 片段新建/编辑/校验/重排/去重/撤销/恢复/大字体 |
| `Ue100dR1ExportDeviceTest` | 3 | PASS | R1 1080p30 + 720p30 纯弹幕 + 720p60 真实导出 |
| `Ue07ProjectExportDeviceTest` | 7 | PASS | 合并/分别/原片/纯弹幕/长素材/非整帧/取消/重试真实导出 |
| `AiWorkspaceScreenTest` | 26 | PASS | AI 全页面状态/下载/授权/进度/结果/批次/错误 |
| `Ai02WorkspaceDeviceTest` | 4 | PASS | 离线缓存、上传恢复、Debug Fake 重试绑定、缺失缓存 |
| `Ai02PreviewDeviceTest` | 7 | PASS | AI 预览真实播放器适配/旋转/定位 |
| `Ai02CacheAndAccountDeviceTest` | 4 | PASS | 离线缓存、版本不回退、断网恢复、账号隔离 |
| `Ai03CloseoutDeviceTest` | 1 | PASS | 审核调整→冷启动恢复→真实批量导出 2 段→相册抽检 |
| `SharedReplayDownloadDeviceTest` | 1 | PASS | R3-A 受控 HLS 并发合并/只登记一次/失效重下 |
| `ReplayAssetReuseTest` | 1 | PASS | 有效回放素材复用/删除失效 |
| `ProjectDraftStoreTest` | 2 | PASS | 视频绑定选择持久化、旧记录兼容 |
| `ProjectDraftStoreRecoveryTest` | 6 | PASS | 旧 v1、多项目、同名不同来源、无 ID、损坏、高版本、三阶段迁移、片段元数据 |
| `Ue06EndToEndFlowTest` | 1 | PASS | 保存草稿→重开→端到端 |
| `UnifiedPlaybackTimelineTest` | 6 | PASS | 统一时间轴/定位/预览锚点/全屏位置 |
| `PlaybackLifecycleTest` | 1 | PASS | 后台播放暂停 |
| `RelinkSheetTest` | 2 | PASS | 素材失效恢复关联层 |
| `VideoRegionGestureTest` | 9 | PASS | #92 Fit/Crop/拖动/缩放/吸附/旋转 |
| `VideoRegionEditorOverlayTest` | 2 | PASS | 覆盖层命中与渲染一致 |
| `VideoRegionWarningTest` | 4 | PASS | 越界警告与恢复 |
| `VideoRegionExportTest` | 9 | PASS | 视频区域真实导出/预览一致性 |
| `VideoAssetPanelTest` | 9 | PASS | #98 视频面板与单一适配入口 |
| `VideoSelectionBarTest` | 1 | PASS | 选区操作条 |
| `CustomTemplateEditorScreenTest` | 7 | PASS | #99 模板百分比/模板编辑 |
| `Mp4PresentationDurationDeviceTest` | 6 | PASS | #99 展示时长与视频轨口径 |
| `VideoAssetStoreTest` | 10 | PASS | 视频素材导入/校验/租约/清理 |
| `ImportScreenAccessibilityTest` | 3 | PASS | 首页可点击节点语义 |
| `ExportHistoryScreenTest` | 5 | PASS | 历史作品筛选/失效记录/任务摘要/搜索 |
| **合计（去重）** | **222** | **PASS** | 0 失败 / 0 跳过 |

> 执行过程中部分测试类曾为验证修复单独复跑（如 `ClipsPanelWorkflowTest`、`Ue100eUiEvidenceTest` 子集、`ProjectExportUiTest` 等），上表按测试类去重统计，不重复计数；首次运行中 `Ai02CacheAndAccountDeviceTest` 因命令写错包名出现 1 个 initializationError，使用正确全限定类名 `com.pockt48.lrc_to_cc_video.data.ai.Ai02CacheAndAccountDeviceTest` 复跑 4/4 通过，原因为命令路径，不是产品失败。

## 3. 真机人工走查（NOH-AN00）

- 首页、设置页显示正常（深色，384×792dp）；截图见 `screenshots/device-NOH-AN00-*`。
- 导入弹层聚焦输入框弹出软键盘后，标题/输入框/粘贴/进入编辑器/导入本地视频全部可见、无遮挡。
- 横屏 844×390dp：底部导航切换为左侧栏，无内容截断。
- 字体 2.0：横屏首页与测试矩阵 360/390dp 页面可读可操作；发现并修复见 `ui-review.md`。
- 华为屏幕朗读服务启用→应用可运行并出现焦点高亮→测试后恢复无障碍服务为空、`accessibility_enabled=0`。
- 设备设置恢复：`font_scale=1.0`、`accelerometer_rotation=1`、`user_rotation=0`、`ROTATION_0`。

## 4. 媒体宿主机验证

见 [media-verification/ffprobe-summary.txt](media-verification/ffprobe-summary.txt) 与 [media-verification/pts-check.txt](media-verification/pts-check.txt)：11 个真机导出 MP4 全量 `ffprobe` 与 `ffmpeg -v error -xerror -f null -` 解码 11/11 成功；视频 PTS 全部单调、无重复帧。
