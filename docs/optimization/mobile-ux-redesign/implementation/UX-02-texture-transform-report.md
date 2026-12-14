# UX-02-Patch-2：TextureView 固定视口与矩阵变换专项（PoC 未通过 · 历史记录）

> ⚠️ **历史记录，非最终结论。** 本文记录 Patch-2 的失败 PoC 与当时对根因的推断。其中 **§2 用 `onSurfaceTextureSizeChanged` 宽高证明 MediaCodec buffer 尺寸的解释已被证明有误**（该回调恒返回视图尺寸，不能作为生产者 buffer 几何的证据），Patch-3 已在 `UX-02-matrix-coordinate-report.md` §1 明确纠正。真正根因是 `setTransform` 的源坐标系取错（应为视图物理尺寸而非视频原始像素）；Patch-3 修正后四组全部通过，**不需要**本文 §7 建议的独立 GL 渲染器。本文的 ❌ 结论与 §7 建议均已作废。
>
> 日期：2026-12-14。本轮按「固定视口 + Matrix」验证 B（正常 Crop）与 C（严重越界 Crop）能否正确渲染；A、D 不回归。结论：**PoC 未通过**，B/C 的根因是 Media3/MediaCodec 把 SurfaceTexture 的 buffer 尺寸绑定到视图尺寸，`setDefaultBufferSize` 无法覆盖，需独立 GL 预览渲染器。

## 1. 结论

- A（正常 Fit）✅、D（部分越界 Fit）✅ 不回归。
- B（正常 Crop）❌ 仍存在纵向缩放误差：实测视频标记高度约 241px，期望 540px。
- C（严重越界 Crop）❌ 预览仍未渲染。
- 已排除：SurfaceView→TextureView 迁移、Compose `clipToBounds`、`requiredSize`、固定 buffer 的 TextureView 子类、`setTransform` Matrix —— 均无法改变结果。

## 2. 根因（带日志证据）

`onSurfaceTextureSizeChanged(width, height)`（SurfaceTexture 实际 buffer 尺寸）实测为**视图尺寸**，而非视频尺寸：

| 组 | 视图 V（物理 px） | 实测 buffer | 期望 buffer（视频 540×960） |
|---|---|---|---|
| A | 395×702 | （未在本次日志，初始） | 540×960 |
| B | 624×527 | **624×527** | 540×960 |
| C | 100×421 | **100×421** | 540×960 |
| D | 73×702 | **73×702** | 540×960 |

即：TextureView 会随自身尺寸把 SurfaceTexture 的 buffer 重设为视图尺寸，MediaCodec 据此把视频（540×960）按视图比例缩放。当 V 宽高比偏离视频宽高比时（B 的 624×527 ≈ 1.185，C 的 100×421 ≈ 0.238，均 ≠ 0.5625），视频被拉伸/压缩，Matrix 再按「视频 = 540×960」映射就错位。

关键验证：无论把 `SurfaceTexture.setDefaultBufferSize(540, 960)` 放在 `onSurfaceTextureAvailable`、`load()`（`prepare()` 之前）还是自定义 TextureView 的 `onSizeChanged` 里，日志都显示**不会触发第二次 `onSurfaceTextureSizeChanged(540×960)`**，即该调用对已连接解码器的 buffer 是 no-op。`setDefaultBufferSize` 只是默认值，生产者在 `native_window_set_buffers_geometry` 里锁定了真实几何。

## 3. 实际代码与 Matrix 参数

`VideoSurfaceLayer`（固定视口 + Matrix，见 `ui/editor/VideoSurfaceLayer.kt`）：

- 视口 = V（可见矩形），恒在画布合法范围内，视图边界裁剪。
- `matrix = setScale(D.width·p/W, D.height·p/H) + postTranslate((D.left−V.left)·p, (D.top−V.top)·p)`，其中 W×H = 视频显示尺寸 540×960，p = 画布物理宽/1280。

实测 Matrix 参数（物理 px，p≈0.975）：

| 组 | scaleX | scaleY | translateX | translateY |
|---|---|---|---|---|
| A | 0.73125 | 0.73125 | 0 | 0 |
| B | 1.1556 | 1.1556 | 0 | -291.4 |
| C | 1.3415 | 1.3415 | -624 | -433.3 |
| D | 0.73125 | 0.73125 | -322.2 | 0 |

## 4. 失败截图与像素检测

`after/parity/`（4 组同配置 16:9 1280×720，配置 JSON + 设备截图 + `pixel-bounds.json`）：

- B：`marker_bbox_1280x720 = [0,90,639,331]`，高 241px（期望 540px）；采样确认区域上半是绿色、下半是蓝背景，说明视频被压缩到区域上段。
- C：`marker_bbox_1280x720 = null`（画布内无红/绿/黄/青视频像素）。
- A：`[438,0,842,719]` ≈ 期望 `[437.5,0,842.5,720]`，误差 ≤1px。
- D：宽 79px ≈ 期望 74.5px。

## 5. 环境信息

- Media3 版本：`androidx.media3 1.11.1`（`gradle/libs.versions.toml`）。
- 设备：HUAWEI NOH-AN00，Android 12（SDK 31），`wm size 1344×2772`、density 560。
- 夹具：`region_marks.mp4`（540×960 竖屏，左红右绿上黄下青，2s）。

## 6. 无法解决的具体原因

TextureView 的 SurfaceTexture buffer 尺寸由视图尺寸决定，MediaCodec 通过 `native_window_set_buffers_geometry` 锁定该尺寸并对视频做视图比例缩放；`SurfaceTexture.setDefaultBufferSize` 是「默认值」，无法覆盖已连接的生产者。这与「Matrix 只负责把视频纹理映射到 D、视口缩小即裁剪」的目标冲突：视频在进入 Matrix 之前就已被按视图比例缩放/变形，Matrix 无法反向还原。

可行的最小修复是把视频渲染到一个**独立、buffer 尺寸固定为视频尺寸**的 SurfaceTexture（或 GL 纹理），再由 TextureView 展示，这已经超出「不引入 GL/ImageReader/新预览引擎」的本轮约束，属于独立的 GL 预览渲染器。

## 7. 建议

进入独立 GL 预览渲染器 PoC：用 `SurfaceTexture`（buffer=视频尺寸）+ `GL_TEXTURE_EXTERNAL_OES` 绘制到 Compose `Canvas`/`TextureView`，Matrix 只做内容映射；或评估 Media3 `CompositionPlayer`/`PlayerView` + 自定义 `AspectRatioFrameLayout` 的可行性。导出链路 `CompositionPlan` 不受影响，成片始终正确。
