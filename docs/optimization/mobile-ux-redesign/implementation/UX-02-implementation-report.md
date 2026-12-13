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
- `ui/editor/EditorWorkspaceScreen.kt`：`WorkspaceMonitor` 接入选中态、临时区域、编辑暂停/恢复与 `VideoSelectionBar`；移除 `showVideoRegion` 与 `VideoRegionScreen` 调用；`VideoAssetPanel` 移除 `onEditVideoRegion`。真机走查补丁：`VideoRegionEditorOverlay` 补 `Modifier.fillMaxSize()`（见第 5 节）。
- `ui/editor/VideoAssetPanel.kt`：移除 `onEditVideoRegion` 参数与「视频展示区域」按钮。
- `ui/editor/FullscreenEditorPreview.kt`：接入视频图层 + 选中覆盖层 + 选中上下文条，复用同一编辑逻辑；同样补 `Modifier.fillMaxSize()`。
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
./gradlew :app:lintDebug                              # BUILD SUCCESSFUL，0 error（见 06）
```

真机仪器化（HUAWEI NOH-AN00 / Android 12，`wm size 1344x2772`、`wm density 560`，约 384dp 宽）：

| 测试类 | 结果 | 覆盖 |
|---|---|---|
| `VideoRegionEditorOverlayTest` | 2 / 2 | 点击选中 / 点空白取消选中 |
| `VideoSelectionBarTest` | 1 / 1 | 适配切换 / 恢复全画面 / 取消选中 |
| `VideoRegionGestureTest` | 8 / 8 | 单指拖动、双指外扩/内收、边角等比、单指→双指切换、`cancel()`、边界吸附、越界保留 8% 可触达边缘 |
| `Ux02EvidenceTest` | 6 / 6 | 未选中 / 选中 / 拖动 / 缩放 / 越界 / Fit-Crop 上下文条截图 |
| `VideoRegionExportTest` | 6 / 6 | 全画幅 Fit/Crop、左半 Crop、下中 Fit、轻微越界导出、严重越界被拒 |
| `EditorVideoRegionWalkthroughTest` | 4 / 4 | 切换工具页后仍可编辑、拖动暂停/松手恢复、全屏调整后回工作台保留区域与播放进度、草稿恢复区域作为编辑基准 |
| `ExoVideoPlayerTest` | 8 / 8 | 播放器基线（含 `reattachingTheSurfaceRendersTheFrameAtTheNewPosition`） |
| `VideoAssetPanelTest` | 9 / 9 | 面板内适配 / 原声 |
| `EditorWorkspaceScreenTest` | 1 / 1 | 监视器可见 + 工具切换保留播放 |
| `ImportScreenTest` / `ImportScreenAccessibilityTest` | 3 / 3、3 / 3 | UX-01 回归 |

导出抽帧几何对照（`VideoRegionExportTest`，夹具 540×960、画布 1280×720、背景 `VideoStyle.BLUE`）：

| 场景 | 区域（输出像素） | 可见内容矩形 | 矩形内背景色采样 | 矩形外背景色采样 |
|---|---|---|---|---|
| `crop-left-half` | (0, 90, 640, 630) | (0, 90, 640, 540) | 0 / 9 | 7 / 7 |
| `fit-lower-center` | (320, 360, 960, 720) | (538.75, 360, 202.5, 360) | 0 / 9 | 7 / 7 |
| `crop-slight-overflow`（left = -0.05） | (-64, 90, 640, 630) | 裁剪到画布后可见左条带 | 0 / 9 | 7 / 7 |

即「预览按 `videoContentBounds` 算出的位置/尺寸/裁剪边界」与「实际导出抽帧」一致，ffprobe 只用于核验规格（1280×720 / 30fps / H.264 / 2s），画面位置由上述抽帧判定。

## 5. 本轮真机验证发现并修复的缺陷

- **编辑浮层在工作台与全屏预览里尺寸为 0**：两处调用 `VideoRegionEditorOverlay` 时都没传 `modifier`，`Box` 默认 `wrapContent` 且无子节点 → 0×0。表现是选中框画不出、手势也收不到，等于 UX-02 在真实入口不可用（组件级测试都显式传了 `fillMaxSize`，因此没暴露）。
  - 修复：`EditorWorkspaceScreen.kt`、`FullscreenEditorPreview.kt` 两处调用点补 `Modifier.fillMaxSize()`。
  - 验证：新增 `EditorVideoRegionWalkthroughTest` 后 4 / 4 通过，`VideoRegionGestureTest` 8 / 8、`Ux02EvidenceTest` 6 / 6 回归通过。

## 6. 已知风险 / 未验证事项

- **越界视频区域的导出（已实测，结论与预判不同）**：Media3 `StaticOverlaySettings.Builder.setBackgroundFrameAnchor(x, y)` 只接受 `[-1, 1]`，越界直接抛 `IllegalArgumentException`（`StaticOverlaySettings.java:69`）。真机实测 `NormalizedRect(-0.5f, 0.2f, 0.08f, 0.8f)` 触发 `IllegalArgumentException → VideoFrameProcessingException → ExportException: Video frame processing error`，导出失败（调用点 `Media3ExportEngine.kt:350`），该行为已固化为 `VideoRegionExportTest.overflowingRegionIsRejectedByTheCompositionEngine`。
  - 容忍上限：anchor 仍在 `[-1,1]` 内的轻微越界（如 left = -0.05）可正常导出，抽帧几何正确。
  - 最小兼容方案（**本轮未实施**，涉及媒体合成语义，需批准）：导出前把 `CompositionPlan` 的 anchor 钳制到 `[-1,1]`，可见部分交给 `Crop`/`setScale` 表达；或把「必然越界」的区域在提交时限制为锚点可达范围并在选择条提示。当前 UI 允许拖出越界，越界超过锚点上限时导出会失败而不是产出错误画面。
- **预览视频画面本身不在 Compose 截图里**：`SurfaceView` 内容不参与 `captureToImage`，因此选中/拖动/缩放类截图只有选中框与参数条；画面位置一致性由导出抽帧对照承担。
- **未验证**：横竖源视频旋转、进程死亡恢复后的区域状态、裁剪填满下极窄区域的取景、`RegionSnapper` 在触摸屏低精度下的手感主观评价。

## 7. 验收清单

- [x] 点击视频选中、蓝色边框、四角控制点（`VideoRegionEditorOverlay`）
- [x] 单指拖动、双指等比缩放、边角等比调整（真机 `VideoRegionGestureTest` 8 / 8 + JVM 测试）
- [x] 中心/边缘吸附辅助线（`RegionSnapper` + JVM 测试 + 真机边界吸附用例）
- [x] 点空白取消选中、选中后 Fit/Crop/重置/取消选中（`VideoSelectionBar` + 测试）
- [x] 辅助线/控制点/选中框仅编辑层，不进导出
- [x] 手势临时状态 + 松手合并提交一次；编辑暂停/恢复（真机 `draggingPausesPlaybackAndResumesOnRelease`）
- [x] 复用 8% 可触达区域约束，未改变越界策略（真机 `draggingBeyondTheCanvasKeepsAReachableEdgeAndClampsToIt`）
- [x] 全屏预览复用同一选中与变换逻辑（真机 `fullscreenEditingKeepsRegionAndPlaybackPositionOnReturn`）
- [x] 切换工具页后画布仍可编辑（真机 `switchingToolsKeepsTheVideoEditableOnTheCanvas`）
- [x] 草稿恢复的区域作为后续编辑基准（真机 `restoredDraftRegionIsTheBaseForFurtherEdits` + `ProjectDraftStoreTest`）
- [x] 删除 `VideoRegionScreen` 及入口，测试已迁移（`VideoSelectionBarTest`）
- [x] 真机多点触控与画面位置一致性证据（8 张 `after/` 截图 + 3 组导出抽帧）
- [x] 越界区域真实导出验证（已实测：锚点上限 `[-1,1]`，超限失败并固化用例）
- [x] 修复工作台/全屏编辑浮层 0 尺寸缺陷

## 8. 证据文件

`docs/optimization/mobile-ux-redesign/implementation/after/`

- `video-unselected.png`、`video-selected.png`、`video-dragged.png`、`video-scaled.png`、`video-overflow.png`、`video-fit-crop-bar.png`（1248×702，画布区域 Compose 截图）
- `fullscreen-video-adjusted.png`（全屏预览内拖动后）、`draft-restored-video-region.png`（草稿恢复区域选中态）
- `export-crop-left-half.png`、`export-fit-lower-center.png`（1280×720，真实导出抽帧）

## 9. 下一阶段依赖建议

- UX-03「工作台 + 导出浮层」可开工。
- 越界 anchor 的最小兼容方案建议在进入导出相关 Phase 前定稿：当前「越界到锚点不可达时导出失败」对小比例越界可用，但用户拖出画布后直接导出会失败，需要在提交层或导出层做一次收敛。

