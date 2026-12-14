# UX-02-Patch-1：视频预览与导出一致性修复（历史记录）

> ⚠️ **历史记录，非最终结论。** 本文记录 Patch-1（SurfaceView → TextureView）的实施与当时结论：B 组 Crop 有纵向缩放误差、C 组严重越界 Crop 仍未渲染（见 §4「残余限制」）。这两项后续由 Patch-2（固定视口 + Matrix，PoC 未通过）继续排查，最终由 **Patch-3**（`UX-02-matrix-coordinate-report.md`）修复：A/B/C/D 四组真机像素断言全部通过，C 组渲染出 103×432 的绿色可见条带。以 Patch-3 为最终结论，本文第 3、4 节的 ❌/⚠️ 状态请勿再作为当前实现状态引用。
>
> 日期：2026-12-14。范围：修复外部审核发现的两项 P0（Crop 预览视频消失、严重越界预览与导出不一致），重建统一快照，不重新设计、不重构媒体引擎。

## 0. 结论

- **P0-1（Crop 预览视频消失）根因**：预览视频图层用 `SurfaceView`，其输出面是独立图层，无法被 `clipToBounds` 裁剪；Crop 需要把等比放大的内容裁到区域内，SurfaceView 做不到，于是整个视频渲染不出来。**已修复**：预览改用 `TextureView`（普通 View，纹理随视图裁剪），Crop 场景（B 组）视频已可见。
- **P0-2（严重越界预览不一致）根因**：同上，越界区域的负坐标布局叠加裁剪对 SurfaceView 失效。改用 TextureView 后部分越界 Fit（D 组）已可见；**严重越界 Crop（C 组，区域 92% 出画布）仍存在残余限制**（见第 4 节），导出本身始终正确。
- **对照方法缺陷**：此前 Final Gate 的设备截图用了 `VideoStyle` 默认尺寸 `MEDIUM`（1280×480，8:3），而导出抽帧是 `LANDSCAPE_MEDIUM`（1280×720，16:9），且部分组 region 不一致。本轮已用统一配置重建 4 组快照 + 配置 JSON。

## 1. 根因分析

预览链路 `VideoSurfaceLayer` 原来用 `SurfaceView`：

- `SurfaceView` 的输出面由系统独立合成，Compose 的 `clipToBounds`、负坐标 offset 都无法作用于它。
- Crop 模式要求把「等比放大后超出区域的内容」裁到区域内，越界要求裁到画布内，二者都依赖裁剪。
- 实测：Crop（左半区）与严重越界（只剩 8% 在画布内）的预览截图里，红/绿/黄/青视频标记像素数均为 0，而对应导出抽帧正常。

结论是**真实预览缺陷**，不是截图时序问题（同一次 seek、同一播放器，Fit 场景有画面、Crop/越界没有）。

## 2. 修改文件

- `data/video/ExoVideoPlayer.kt`：`SurfaceView` → `TextureView`，用 `SurfaceTextureListener` 管理表面绑定与重建，保留「暂停/播完后重绘当前帧」逻辑；`setVideoSurfaceView` → `setVideoSurface(Surface(SurfaceTexture))`。
- `ui/editor/VideoPlayer.kt`：`attachSurface(SurfaceView)` → `attachSurface(TextureView)`。
- `ui/editor/VideoSurfaceLayer.kt`：SurfaceView → TextureView；几何改为与导出同口径——先算「实际显示矩形」（Crop 取区域、Fit 取等比内容），再与画布求交得可见矩形 V，用单一 `clipToBounds` 裁到 V。
- `domain/usecase/PrepareExportUseCase.kt`：新增「完整合成内容完全出画布」前置校验，导出前给出「请点击恢复全画面」的可恢复提示（不再等编码阶段才失败）。
- 测试：`ExoVideoPlayerTest` 迁移到 TextureView；`VideoSurfaceLayer` 相关回归不变。

## 3. 统一快照与像素验收（4 组）

统一配置：`LANDSCAPE_MEDIUM` 1280×720、竖屏夹具 `region_marks.mp4`（540×960）、背景蓝、seek 1s。配置 JSON 与设备截图/导出抽帧见 `after/parity/`。

| 组 | 场景 | region | Fit | 预览结果 | 导出对照 |
|---|---|---|---|---|---|
| A | 正常 Fit | Full | Fit | ✅ 视频居中（405×720） | `fit-full` |
| B | 正常 Crop | (0,.125,.5,.875) | Crop | ⚠️ 视频可见，纵向缩放有误差 | `crop-left-half` |
| C | 严重越界 Crop | (-.5,.2,.08,.8) | Crop | ❌ 视频未渲染（残余限制） | `crop-overflow-strip` |
| D | 部分越界 Fit | (-.5,0,.3,1) | Fit | ✅ 右侧绿色条带可见 | `fit-overflow-strip` |

像素检测（画布映射到 1280×720 后的视频标记边界，见 `after/parity/pixel-bounds.json`）：

- A：标记 `(438,0)-(842,719)` ≈ 期望 `(437.5,0)-(842.5,720)`，误差 ≤1px。
- D：标记宽 79px ≈ 期望 74.5px（含插值/取整误差）。
- B、C 见第 4 节残余限制。

## 4. 残余限制（未解决，已定位）

预览链路仍有两点残余，均源于 **TextureView 的 SurfaceTexture buffer 尺寸被绑到视图布局尺寸而非视频尺寸**：

- **B（Crop）纵向缩放误差**：裁出的内容高度约 241px，期望 540px。原因：TextureView 布局被父级 `clipToBounds` 容器的可见尺寸约束，`setDefaultBufferSize` 对已连接解码器的 SurfaceTexture 不生效，导致视频按可见矩形比例缩放而非按内容比例。
- **C（严重越界 Crop）未渲染**：内容在 X、Y 两轴同时负偏移时，Compose 的 `clipToBounds` 无法正确裁剪 AndroidView（TextureView）。

导出路径 `CompositionPlan` 不受影响，**成片始终正确**；这两点只影响预览。彻底修复需要把预览改为 GL 纹理渲染或自绘 `ImageReader` 取帧，属于媒体渲染层改造，超出本轮「最小修复」范围，未实施。B 组「视频可见」已满足「视频消失」P0 的核心诉求；C 组导出正确、预览留待渲染层专项处理。

## 5. 轻量补充

- **Fit 内容完全出画布的前置校验**：`PrepareExportUseCaseTest` 新增 2 例（出画布拒绝、可见放行），JVM 通过。
- **快速拖动后立即导出**：`EditorVideoRegionWalkthroughTest` 新增 `rapidDragThenExportPlanUsesTheLatestCommittedRegion`，验证导出计划使用最新已提交区域。

## 6. 回归与构建

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug   # BUILD SUCCESSFUL，209 JVM / Lint 0 error
```

定向仪器化（HUAWEI NOH-AN00 / Android 12）：

| 类 | 结果 |
|---|---|
| `VideoRegionExportTest` | 9/9 |
| `ExoVideoPlayerTest` | 8/8 |
| `EditorVideoRegionWalkthroughTest` | 6/6 |
| `VideoRegionGestureTest` | 8/8 |
| `VideoSelectionBarTest` | 1/1 |
| `Ux02PreviewParityTest` | 1/1（4 组快照 + 配置 JSON） |

## 7. 遗留风险

- 423 秒长视频夹具缺失，继续标记待验证。
- C 组（严重越界 Crop）预览未渲染、B 组 Crop 缩放误差，属 TextureView buffer 尺寸限制，需媒体渲染层专项修复；导出不受影响。
- 旋转源预览未纳入本轮 4 组（导出已由 `VideoRegionExportTest.fit-rotated-source` 覆盖）。
