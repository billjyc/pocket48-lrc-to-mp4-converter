# UX-02 视频直接编辑 实施报告

> 日期：2026-12-13。以本轮源码与测试结果为准；不重复已完成的几何算法与越界策略（见 03/05）。

## 1. 实现摘要

- 视频图层在预览画布内直接编辑：点击选中、蓝色选中框、四角控制点、单指拖动、双指等比缩放、边角等比缩放、中心/边缘吸附、点空白取消选中。
- 选中后显示上下文条：画面适配（完整显示 / 裁剪填满）、恢复全画面、取消选中。
- 全屏预览复用同一套选中与变换逻辑，与工作台共享 `EditorUiState.style.videoRegion`。
- 删除旧 `VideoRegionScreen` 独立页面及 `VideoAssetPanel` 的「视频展示区域」入口；`videoRegion`/`videoFitMode` 数据模型、几何转换函数、旧项目与模板兼容全部保留。
- 所有辅助线、控制点、选中框仅存在于编辑层，绝不进入导出结果（`MonitorCanvas` 的 `overlay` 插槽只在预览叠加，导出走 `CompositionPlan`）。

## 2. 修改文件清单

新增：

- `domain/model/VideoRegionTransform.kt`：`RegionSnap` + `RegionSnapper`（中心/边缘吸附 + 辅助线）。
- `ui/editor/VideoRegionEditor.kt`：`VideoRegionEditorOverlay`（选中框、四角手柄、吸附线、手势层）。
- `androidTest/.../VideoRegionEditorOverlayTest.kt`：点击选中 / 点空白取消选中。
- `androidTest/.../VideoSelectionBarTest.kt`：适配切换 / 恢复全画面 / 取消选中。

修改：

- `domain/model/NormalizedRect.kt`：新增 `scaleUniform`、`scaleFromCorner`；引入 `kotlin.math.hypot`。
- `ui/editor/VideoSurfaceLayer.kt`：新增 `region: NormalizedRect` 参数，视频按临时区域实时预览。
- `ui/editor/StudioMonitor.kt`：`MonitorCanvas` 新增 `overlay` 插槽（渲染在最上层）。
- `ui/editor/EditorWorkspaceScreen.kt`：`WorkspaceMonitor` 接入选中态、临时区域、编辑暂停/恢复与 `VideoSelectionBar`；移除 `showVideoRegion` 与 `VideoRegionScreen` 调用；`VideoAssetPanel` 移除 `onEditVideoRegion`。
- `ui/editor/VideoAssetPanel.kt`：移除 `onEditVideoRegion` 参数与「视频展示区域」按钮。
- `ui/editor/FullscreenEditorPreview.kt`：接入视频图层 + 选中覆盖层 + 选中上下文条，复用同一编辑逻辑。
- `ui/editor/EditorScreen.kt`：全屏预览传入 `videoPlayer` 与 `model::onEvent`。
- `res/values/editor_workspace_strings.xml`：新增 `video_region_deselect`；删除废弃的 `video_region_entry/canvas/hint/fit_title`。

删除：

- `ui/editor/VideoRegionScreen.kt`、`androidTest/.../VideoRegionScreenTest.kt`（能力由画布交互 + `VideoSelectionBarTest` 覆盖）。

测试新增/变更：

- `domain/model/NormalizedRectTest`：`uniformScaleKeepsTheFocalPointAndPreservesAspectRatio`、`uniformScaleClampsToTheMinimumSideAndKeepsAReachableEdge`、`cornerScaleKeepsTheOppositeCornerFixedAndPreservesAspectRatio`、`snapperAlignsCenterAndEdgesAndReturnsGuides`。
- `data/export/engine/CompositionPlanTest.overflowRegionBuildsAPlanWhoseAnchorMayLeaveTheNormalizedRange`：固化越界区域 anchor 可超出 ±1 的口径。
- `VideoAssetPanelTest.displayControlsChangeFitModeAndAudio`：由「打开区域页」迁移为面板内适配/原声断言（区域编辑已上移到画布）。

## 3. 关键技术决策

- **手势只改临时状态、松手提交一次**：`gestureRegion`（`remember`）在手势中经 `onRegionPreview` 实时覆盖视频图层，松手经 `onRegionCommit` 一次性 `StyleChanged(videoRegion=...)` 落盘；不在每次 pointer move 写草稿。
- **播放器不重建**：改样式不重建播放器（`LaunchedEffect(player, asset?.id)` 只按素材标识重载）；拖动只改 `NormalizedRect` 并触发 `VideoSurfaceLayer` 重组合，SurfaceView 复用。
- **编辑暂停/恢复**：手势开始且正在播放时 `playback.pause()`，松手提交后若原为播放态则 `playback.toggle(durationUs)` 恢复。
- **几何纯函数复用**：`NormalizedRect.pan`（越界平移）+ 新增 `scaleUniform`/`scaleFromCorner`（等比缩放，锚点不动，保留最小边长与 8% 可触达边缘）；吸附用 `RegionSnapper`（中心 0.5 + 四边 0/1）。
- **坐标口径**：画布 dp → 归一化坐标统一 `px / canvasSize`；视频图层用 `dpPerOutputPx = canvasWidth / outputWidth` 与导出同一 `videoContentBounds`/`videoRegionBounds`。
- **删除旧页面顺序**：先实现画布手势并验证（Fit/Crop/重置/区域调整均有新入口），再删除 `VideoRegionScreen` 与测试，迁移其覆盖。

## 4. 构建与测试结果

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug   # BUILD SUCCESSFUL，201 JVM 测试 0 失败
./gradlew :app:lintDebug                              # 见「未验证事项」（clean 后重跑）
```

真机仪器化（HUAWEI NOH-AN00 / Android 12，逐个类定向执行）：

| 测试类 | 结果 |
|---|---|
| `VideoRegionEditorOverlayTest` | 2 / 2 |
| `VideoSelectionBarTest` | 1 / 1 |
| `VideoAssetPanelTest` | 9 / 9 |
| `EditorWorkspaceScreenTest` | 1 / 1 |
| `ImportScreenTest` | 3 / 3 |
| `ImportScreenAccessibilityTest` | 3 / 3 |

## 5. 已知风险 / 未验证事项

- **越界视频区域的导出锚点**：`CompositionPlan.of` 对向左/向上大幅越界的区域会产生 `overlayAnchorX/Y` 超出 [-1,1]（已由 `CompositionPlanTest.overflowRegionBuildsAPlanWhoseAnchorMayLeaveTheNormalizedRange` 固化口径）。Media3 `StaticOverlaySettings.setBackgroundFrameAnchor` 对越界 anchor 的实际处理**未在真机导出验证**，不假设其支持所有越界坐标。最小兼容方案（如必要时）：在 `CompositionPlan` 将 anchor 钳制到 [-1,1] 并配合 crop 表达可见部分，需真机抽帧对比后再定；本轮未改动媒体引擎。
- **真机截图证据未采集**：视频未选中 / 选中 / 拖动后 / 缩放后 / 局部越界 / Fit/Crop / 重置 / 全屏 / 草稿恢复 / 预览与导出对照，均未在本轮采集（仅 Compose 语义测试验证了选中与选中条）。需在真机用带明显边界的测试视频补拍。
- **多指手势未真机验证**：双指缩放 / 边角拖动 / 单指切换双指 / 手势取消，仅有几何 JVM 测试 + 点击语义测试，未在真机用多点触控走查。
- **真实导出**：未用测试素材实际导出并 ffprobe 抽帧对比预览与输出位置/裁剪边界（需合法测试视频 + 完整导出流程）。

## 6. 验收清单

- [x] 点击视频选中、蓝色边框、四角控制点（`VideoRegionEditorOverlay`）
- [x] 单指拖动、双指等比缩放、边角等比调整（`scaleUniform`/`scaleFromCorner`/`pan` + JVM 测试）
- [x] 中心/边缘吸附辅助线（`RegionSnapper` + JVM 测试）
- [x] 点空白取消选中、选中后 Fit/Crop/重置/取消选中（`VideoSelectionBar` + 测试）
- [x] 辅助线/控制点/选中框仅编辑层，不进导出
- [x] 手势临时状态 + 松手合并提交一次；编辑暂停/恢复
- [x] 复用 8% 可触达区域约束，未改变越界策略
- [x] 全屏预览复用同一选中与变换逻辑
- [x] 删除 `VideoRegionScreen` 及入口，测试已迁移（`VideoSelectionBarTest`）
- [ ] 真机多点触控与画面位置一致性证据（未采集）
- [ ] 越界区域真实导出验证（未执行）

## 7. 下一阶段依赖建议

- UX-03「工作台 + 导出浮层」可开工；建议先补 UX-02 的真机多点触控走查与越界导出抽帧对比（需合法测试视频与完整导出流程），避免把越界 anchor 的未验证风险带入后续。
- 全量 `connectedDebugAndroidTest` 仍存在既有 29 个环境失败（媒体/导出夹具、通知权限、既有断言），与本轮无关；补跑前需把设备侧夹具推到 `cacheDir/smoke/` 与 `files/g104/`。
