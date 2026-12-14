# UX-02 视频直接编辑 实施报告

> 日期：2026-12-13。以本轮源码与测试结果为准；不重复已完成的几何算法与越界策略（见 03/05）。
> 最终补充验收（Fit 越界专项、设备级预览/导出对照、媒体回归、草稿/手势补充）见 `UX-02-final-gate.md`。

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
- `data/export/engine/CompositionPlan.kt`：越界区域改为「先裁到画布内再构图」，锚点始终落在 `[-1,1]`，越界条带由非对称 `Crop` 表达；新增锚点与缩放的不变量校验；区域完全落在画布外时抛明确的 `IllegalArgumentException`。`Media3ExportEngine` 未改动。
- `ui/editor/VideoSurfaceLayer.kt`：新增 `region: NormalizedRect` 参数，视频按临时区域实时预览；后续补 `Crop` 像素覆盖时发现纹理越出视图边界，追加「轮廓 = 视图矩形」的 `clipToOutline` 裁剪（见第 5 节）。
- `ui/editor/StudioMonitor.kt`：`MonitorCanvas` 新增 `overlay` 插槽（渲染在最上层）。
- `ui/editor/EditorWorkspaceScreen.kt`：`WorkspaceMonitor` 接入选中态、临时区域、编辑暂停/恢复与 `VideoSelectionBar`；移除 `showVideoRegion` 与 `VideoRegionScreen` 调用；`VideoAssetPanel` 移除 `onEditVideoRegion`。真机走查补丁：`VideoRegionEditorOverlay` 补 `Modifier.fillMaxSize()`（见第 5 节）。
- `ui/editor/VideoAssetPanel.kt`：移除 `onEditVideoRegion` 参数与「视频展示区域」按钮。
- `androidTest/assets/video/region_marks_rotated.mp4`：新增旋转夹具（编码 540×960 + `rotation=90`，显示 960×540），由 `ffmpeg -display_rotation 90 -c copy` 从 `region_marks.mp4` 生成。
- `androidTest/assets/video/region_marks_rotated_180.mp4` / `region_marks_rotated_270.mp4`：同一方式生成的 180°/270° 旋转夹具（显示 540×960 / 960×540），用于 `Ux02RotatedPreviewTest` 的角度覆盖。
- `ui/editor/FullscreenEditorPreview.kt`：接入视频图层 + 选中覆盖层 + 选中上下文条，复用同一编辑逻辑；同样补 `Modifier.fillMaxSize()`。
- `ui/editor/EditorScreen.kt`：全屏预览传入 `videoPlayer` 与 `model::onEvent`。
- `res/values/editor_workspace_strings.xml`：新增 `video_region_deselect`；删除废弃的 `video_region_entry/canvas/hint/fit_title`。

删除：

- `ui/editor/VideoRegionScreen.kt`、`androidTest/.../VideoRegionScreenTest.kt`（能力由画布交互 + `VideoSelectionBarTest` 覆盖）。

测试新增/变更：

- `domain/model/NormalizedRectTest`：`uniformScaleKeepsTheFocalPointAndPreservesAspectRatio`、`uniformScaleClampsToTheMinimumSideAndKeepsAReachableEdge`、`cornerScaleKeepsTheOppositeCornerFixedAndPreservesAspectRatio`、`snapperAlignsCenterAndEdgesAndReturnsGuides`。
- `data/export/engine/CompositionPlanTest`：`overflowRegionIsClippedToTheCanvasSoTheAnchorStaysInRange`（越界区域裁到画布内，断言锚点、非对称 crop 与缩放）、`rejectsRegionsThatFallCompletelyOutsideTheCanvas`（区域完全出画布抛异常）；无越界用例的既有断言未修改。
- `VideoAssetPanelTest.displayControlsChangeFitModeAndAudio`：由「打开区域页」迁移为面板内适配/原声断言（区域编辑已上移到画布）。

## 3. 关键技术决策

- **手势只改临时状态、松手提交一次**：`gestureRegion`（`remember`）在手势中经 `onRegionPreview` 实时覆盖视频图层，松手经 `onRegionCommit` 一次性 `StyleChanged(videoRegion=...)` 落盘；不在每次 pointer move 写草稿。
- **播放器不重建**：改样式不重建播放器（`LaunchedEffect(player, asset?.id)` 只按素材标识重载）；拖动只改 `NormalizedRect` 并触发 `VideoSurfaceLayer` 重组合，SurfaceView 复用。
- **编辑暂停/恢复**：手势开始且正在播放时 `playback.pause()`，松手提交后若原为播放态则 `playback.toggle(durationUs)` 恢复。
- **几何纯函数复用**：`NormalizedRect.pan`（越界平移）+ 新增 `scaleUniform`/`scaleFromCorner`（等比缩放，锚点不动，保留最小边长与 8% 可触达边缘）；吸附用 `RegionSnapper`（中心 0.5 + 四边 0/1）。
- **越界区域不改导出语义，只改构图口径**：`CompositionPlan` 先把「实际显示矩形」与画布求交得到可见矩形 V，再以 V 相对内容矩形的位置算非对称 `Crop` 边界、以 V 中心算 `setBackgroundFrameAnchor`、以 `V尺寸 / 裁剪像素` 算 `setScale`。无越界时该式严格退化为旧实现（左右/上下边界互为相反数、锚点为区域中心），既有导出行为与已签收抽帧不变；越界时画布外像素本就不进输出，裁掉不改变可见结果，却让锚点留在 `[-1,1]`。
- **坐标口径**：画布 dp → 归一化坐标统一 `px / canvasSize`；视频图层用 `dpPerOutputPx = canvasWidth / outputWidth` 与导出同一 `videoContentBounds`/`videoRegionBounds`。
- **删除旧页面顺序**：先实现画布手势并验证（Fit/Crop/重置/区域调整均有新入口），再删除 `VideoRegionScreen` 与测试，迁移其覆盖。

## 4. 构建与测试结果

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug   # BUILD SUCCESSFUL，202 JVM 测试 0 失败
./gradlew :app:lintDebug                              # BUILD SUCCESSFUL，0 error / 108 warning / 1 hint（见 06）
```

真机仪器化（HUAWEI NOH-AN00 / Android 12，`wm size 1344x2772`、`wm density 560`，约 384dp 宽）：

| 测试类 | 结果 | 覆盖 |
|---|---|---|
| `VideoRegionEditorOverlayTest` | 2 / 2 | 点击选中 / 点空白取消选中 |
| `VideoSelectionBarTest` | 1 / 1 | 适配切换 / 恢复全画面 / 取消选中 |
| `VideoRegionGestureTest` | 8 / 8 | 单指拖动、双指外扩/内收、边角等比、单指→双指切换、`cancel()`、边界吸附、越界保留 8% 可触达边缘 |
| `Ux02EvidenceTest` | 6 / 6 | 未选中 / 选中 / 拖动 / 缩放 / 越界 / Fit-Crop 上下文条截图 |
| `VideoRegionExportTest` | 9 / 9 | 全画幅 Fit/Crop、左半 Crop、下中 Fit、轻微越界导出、严重越界只输出可见条带、旋转源、Fit 内容部分越界、原生横屏源 |
| `ProjectDraftStoreTest` | 1 / 1 | 越界 `videoRegion` + `VideoFitMode.Crop` 由新实例从磁盘重读后原样恢复 |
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
| `crop-overflow-strip`（right = 0.08，只剩 8% 在画布内） | (-640, 144, 103, 576) | 可见 `(0, 144, 103, 432)` | 0 / 9 | 7 / 7 |
| `fit-rotated-source`（源 960×540 显示、`rotation=90`） | (320, 72, 960, 648) | 内容 `(320, 180, 640, 360)` | 0 / 9 | 8 / 8 |

即「预览按 `videoContentBounds` 算出的位置/尺寸/裁剪边界」与「实际导出抽帧」一致，ffprobe 只用于核验规格（1280×720 / 30fps / H.264 / 2s），画面位置由上述抽帧判定。

## 5. 本轮真机验证发现并修复的缺陷

- **编辑浮层在工作台与全屏预览里尺寸为 0**：两处调用 `VideoRegionEditorOverlay` 时都没传 `modifier`，`Box` 默认 `wrapContent` 且无子节点 → 0×0。表现是选中框画不出、手势也收不到，等于 UX-02 在真实入口不可用（组件级测试都显式传了 `fillMaxSize`，因此没暴露）。
  - 修复：`EditorWorkspaceScreen.kt`、`FullscreenEditorPreview.kt` 两处调用点补 `Modifier.fillMaxSize()`。
  - 验证：新增 `EditorVideoRegionWalkthroughTest` 后 4 / 4 通过，`VideoRegionGestureTest` 8 / 8、`Ux02EvidenceTest` 6 / 6 回归通过。
- **越界视频区域导致导出整次失败**：Media3 `StaticOverlaySettings.Builder.setBackgroundFrameAnchor(x, y)` 只接受 `[-1, 1]`（`StaticOverlaySettings.java:69`），`NormalizedRect(-0.5f, 0.2f, 0.08f, 0.8f)` 的原始锚点 `< -1`，抛 `IllegalArgumentException → VideoFrameProcessingException → ExportException: Video frame processing error`（`Media3ExportEngine.kt:350`）。UI 允许把视频拖出画布，于是「能编辑出来却导不出」。
  - 修复（`CompositionPlan.of`，纯 Kotlin）：把「实际显示矩形」（Crop 取区域、Fit 取等比内容）与画布、内容矩形求交得到可见矩形 V；`Crop` 四个边界按 V 在内容矩形中的位置逐个求 NDC（支持非对称，得到左侧或上侧被裁掉的条带）、`overlayAnchor` 取 V 中心、`scale` 取 `V尺寸 / 裁剪像素尺寸`。锚点因此恒在 `[-1,1]`，`Media3ExportEngine` 与导出时间语义均未改动。
  - 边界：区域完全落在画布外时抛 `IllegalArgumentException("视频区域完全落在画布之外，无法导出")`，不再进入编码流程。
  - 验证：`VideoRegionExportTest` 7 / 7 通过，`crop-overflow-strip` 抽帧为 `(0,144)-(103,432)` 的左侧窄条带（与「区域向左越界、只剩右端在画布内」一致）；`CompositionPlanTest` 覆盖越界与非越界两类口径；无越界的既有导出断言与抽帧结果均未变化。
- **Crop 预览把视频画到视频区域之外**（2026-12-14，补旋转源 Crop 像素覆盖时发现）：`TextureView` 的纹理经 `setTransform` 放大后不会被视图边界自动裁掉，Compose 的 `AndroidView` 边界也不裁 interop 视图，于是 Crop 下内容矩形（如 1024×576）整块画到画布上，只有视口（640×576）内的部分才是用户选中的画面。设备证据：`view=(270,181) 540x486` 与实际期望视口完全一致，越界来自纹理绘制；整块画布采样发现 55,616 个视口外采样点仍是视频像素。旧的四组像素断言只扫描视图矩形，因此一直是假通过（当时的 `after/` 走查截图又不含视频像素，肉眼也看不到）。
  - 修复（`VideoSurfaceLayer.kt`，仅预览侧）：给 `TextureView` 设置「轮廓 = 视图自身矩形」的 `ViewOutlineProvider` 并 `clipToOutline = true`；`update` 中调用 `invalidateOutline()` 让裁剪边界跟随区域尺寸重算。
  - 验证：先在测试侧临时施加同一裁剪，溢出采样点 55,616 → 320（与 Fit 组取整噪声同量级），再落生产代码；修复后 `Ux02RotatedPreviewTest` 9 / 9 通过且 `overflowOutsideWindow=0`（含新增的「Crop + 区域向左/右/上/下越出画布」四组：视口贴住对应画布边、越界条带被裁掉，且逐标记核对四条色带的期望矩形），`Ux02MatrixPixelTest`(1)、`Ux02EvidenceTest`(6)、`EditorVideoRegionWalkthroughTest`(6)、`ExoVideoPlayerTest`(8) 全部回归通过。

## 6. 已知风险 / 未验证事项

- **越界视频区域的导出（已修复）**：`CompositionPlan` 先把显示矩形裁到画布内再构图，锚点恒在 `[-1,1]`，越界条带由非对称 `Crop` 表达（详见第 5 节）。剩余限制：区域完全落在画布外时导出直接失败（给出明确错误信息）；被裁掉的画布外像素不进入输出是预期行为，与预览一致。
- **预览视频画面本身不在 Compose 截图里**：`SurfaceView` 内容不参与 `captureToImage`，因此选中/拖动/缩放类截图只有选中框与参数条；画面位置一致性由导出抽帧对照与 `Ux02MatrixPixelTest` / `Ux02RotatedPreviewTest` 的设备级像素断言承担（后者用正视图像素采样，正是靠它才发现第 5 节的 Crop 溢出）。
- **视口裁剪依赖 `View.setClipToOutline`**：仅在 HUAWEI NOH-AN00 / Android 12 真机验证；矩形轮廓裁剪理论全平台可用，但未在多机型复验。
- **仍为主观/人工项**：`RegionSnapper` 在真实触摸屏低精度下的吸附手感（阈值 1.5% 画布宽）无法自动化，仅由真机走查主观确认，未做量化调研。
- **进程死亡后的恢复范围**：`ProjectDraftStoreTest` 已用新建 store 实例从磁盘重读，验证越界 `videoRegion`、`VideoFitMode.Crop`、`videoKeepAudio`、`ExportRange` 与播放位置在冷启动等价场景下原样恢复；但未做「真机 `adb shell am kill` 后手动冷启动」的手工链路验证。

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
- [x] 真机多点触控与画面位置一致性证据（8 张 `after/` 截图 + 5 组导出抽帧）
- [x] 越界区域真实导出验证（`crop-overflow-strip` 只输出画布内条带，`VideoRegionExportTest` 9 / 9）
- [x] 旋转源按显示方向构图（`fit-rotated-source`，源 `rotation=90`）
- [x] 修复工作台/全屏编辑浮层 0 尺寸缺陷
- [x] 修复越界 `videoRegion` 触发 `setBackgroundFrameAnchor` 异常导致导出失败
- [x] 修复 Crop 预览把视频画到视频区域之外（`clipToOutline` 轮廓裁剪 + 视口外零溢出回归断言，含区域向左/右/上/下越出画布的视口裁剪与逐标记用例）

## 8. 证据文件

`docs/optimization/mobile-ux-redesign/implementation/after/`

- `video-unselected.png`、`video-selected.png`、`video-dragged.png`、`video-scaled.png`、`video-overflow.png`、`video-fit-crop-bar.png`（1248×702，画布区域 Compose 截图）
- `fullscreen-video-adjusted.png`（全屏预览内拖动后）、`draft-restored-video-region.png`（草稿恢复区域选中态）
- `export-crop-left-half.png`、`export-fit-lower-center.png`、`export-crop-overflow-strip.png`、`export-fit-rotated-source.png`（1280×720，真实导出抽帧）
- `preview-rotated-fit-360dp.png`、`preview-rotated-crop-360dp.png`、`preview-rotated-crop-overflow-left-360dp.png`、`-right-`、`-top-`、`-bottom-`（1344×2772 设备整屏截图，含纹理像素）：旋转源 90° 的 Fit / Crop / Crop 区域四方向越界预览。Crop 组可见视频被收在 320..960 输出像素的视口内，区域外为背景蓝（修复前该组会把黄/青色带画到 x=128..255 与 1109..1151）；左越界组视口为 (0,90)-(800,630)、右越界组 (480,90)-(1280,630)、上越界组 (160,0)-(1120,450)、下越界组 (160,270)-(1120,720)，均贴住对应画布边，越出条带不可见，视口外为背景蓝。

## 9. 下一阶段依赖建议

- UX-03「工作台 + 导出浮层」可开工。
- 越界导出已收敛到 `CompositionPlan`（纯 Kotlin、有 JVM 测试），后续若调整区域交互或新增模板，只需复用同一构图口径，不必再在 UI 层限制拖动范围。

