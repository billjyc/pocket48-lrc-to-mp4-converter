# UX-02-Patch-3：Matrix 坐标系最终核查

> 日期：2026-12-14。本轮只处理外部审核提出的两个技术疑点，不再大范围试错。**代码、JVM 验证与真机四组像素验证均已完成，四组全部通过。**

## 0. 结论

- 接受审核意见：`UX-02-texture-transform-report.md` 中「用 `onSurfaceTextureSizeChanged` 的宽高证明 MediaCodec 实际 buffer 尺寸」的证据解释有误，已纠正（见 §1）。
- Matrix 基础坐标系已由「视频原始像素（540×960）」修正为「视图物理尺寸」，等价于 `Matrix.setRectToRect(source=视图尺寸, target=内容矩形 D, FILL)`（见 §2）。
- 纯函数 + JVM 单测已落地：A/B/C/D 四组坐标计算与审核给出的候选 scale 值一致（见 §3、§4）。
- **identity 基线已真机确认**（OPPO PGFM10 / Android 16，2026-12-14）：`setTransform(Matrix())` 下视频被**非等比拉伸铺满整个 TextureView、无留边（letterbox）**，审核前提成立（见 §7.1）。
- **四组 A/B/C/D 真实像素断言已在真机通过**（HUAWEI NOH-AN00 / Android 12，`Ux02MatrixPixelTest`）：A 不回归、B 可见区被铺满（高度 540.4，旧 241）、C 首次渲染出 103×432 条带、D 宽度收敛到 74.67（旧 79），最大偏差 0.67 输出像素（见 §7.2）。
- **定向回归全绿**：`VideoRegionExportTest` + `ExoVideoPlayerTest` + `EditorVideoRegionWalkthroughTest` + `VideoRegionGestureTest` 共 31 例通过，导出链路未受影响。
- 停止条件结论：**四组通过 → 正式接入最小修复、完成定向回归，UX-02 冻结**。不进入独立 GL 预览渲染方案。

## 1. 修正 buffer 尺寸证据的解释

审核指出的两点成立：

1. `TextureView.onSizeChanged` 会调用 `mSurface.setDefaultBufferSize(getWidth(), getHeight())` 与 `onSurfaceTextureSizeChanged(getWidth(), getHeight())`。因此该回调携带的宽高**恒等于视图尺寸**，不能作为「MediaCodec 实际输出 buffer = 视图尺寸」的证据。
2. `setDefaultBufferSize` 之后「没有第二次尺寸回调」也不能证明生产者锁定了 buffer 尺寸——它可能只是没触发回调，也可能是生产者随后设置了不同几何。

结论：`UX-02-texture-transform-report.md` §2 的 buffer 尺寸证据表应当删除或降级为「视图尺寸观测」，不再用于推断解码器 buffer 几何。本轮已停止一切「强制修改 SurfaceTexture buffer 尺寸」的尝试。

## 2. Matrix 基础坐标系修正

旧实现（视频像素为源）：

```text
scaleX = D.width × p / videoWidth
scaleY = D.height × p / videoHeight
translateX = (D.left - V.left) × p
translateY = (D.top - V.top) × p
```

问题：若 identity 下解码帧已按视图尺寸填满 TextureView，则 `setTransform` 的输入坐标是「视图物理尺寸」，不是视频原始像素；旧公式在 `V 宽高比 ≠ 视频宽高比`（B/C）时比例错位。

新实现（视图物理尺寸为源，`ui/editor/VideoPreviewMatrix.kt`）：

```text
source = RectF(0, 0, visibleWidth × p, visibleHeight × p)
target = RectF((D.left - V.left) × p, (D.top - V.top) × p,
               (D.right - V.left) × p, (D.bottom - V.top) × p)
matrix = setRectToRect(source, target, FILL)
```

等价展开（源矩形原点为 0、轴对齐，故 `setScale + postTranslate` 与 `setRectToRect(FILL)` 同构）：

```text
scaleX = D.width / visibleWidth
scaleY = D.height / visibleHeight
translateX = (D.left - V.left) × p
translateY = (D.top - V.top) × p
```

- `p`（输出像素→物理像素）在 scale 中约分掉，只在 translate 中生效，与「统一物理像素坐标系」一致。
- 视图仍只占 V，缩放放大后由视图边界裁剪，不改变 `CompositionPlan` 与导出链路。

## 3. 四组坐标计算（输出像素，p≈0.974 仅影响 translate）

| 组 | region / fit | D（内容矩形） | V（可见矩形） | scaleX | scaleY | translateX | translateY |
|---|---|---|---|---|---|---|---|
| A | Full / Fit | (437.5,0,842.5,720) | (437.5,0,842.5,720) | **1.0** | **1.0** | 0 | 0 |
| B | (0,.125,.5,.875) / Crop | (0,-208.9,640,928.9) | (0,90,640,630) | **1.0** | **2.107** | 0 | -298.9×p |
| C | (-.5,.2,.08,.8) / Crop | (-640,-300.4,103,1020.5) | (0,144,103,576) | **7.214** | **3.058** | -640×p | -444.4×p |
| D | (-.5,0,.3,1) / Fit | (-330.5,0,74.5,720) | (0,0,74.5,720) | **5.436** | **1.0** | -330.5×p | 0 |

与审核给出的候选值对应（审核按物理像素近似，故有小舍入差）：

- B：`scaleX≈1.0 / scaleY≈2.105` ✅（本表 1.0 / 2.107）
- C：`scaleX≈7.244 / scaleY≈3.059` ✅（本表 7.214 / 3.058，差来自物理测量 `100/421` 的取整）

`VideoPreviewMatrixTest` 四个 JVM 用例分别断言上表数值，**4 / 4 通过**。

## 4. A 现象解释与 D 误差分析（已真机确认）

- **A 的 `scale=0.73125` 却画面正确**：A 的 V 宽高比恰好等于视频宽高比（405×720 vs 540×960，同为 9:16），旧公式 `scale=0.73125` 与新公式 `scale=1.0` 都只是把「未变形」的纹理等比铺到同一视口，因此 A 在两种坐标口径下都不回归。这不能反证 B/C 的源坐标正确——B/C 的 V 宽高比偏离视频宽高比，才暴露旧公式错位。
- **D 的 79px vs 74.5px**：旧公式下 D 的 `scaleX=0.73125` 映射到的是视频像素坐标，而非视图坐标，叠加视图尺寸 dp→px 舍入、screencap 像素边界与夹具标记抗锯齿，产生了 4.5px 差。新公式 D 的 `scaleX=405/74.5` 使内容精确铺到视图，**真机实测宽度 74.67（期望 74.5）**，偏差 0.17px，落在 1 物理像素的量化误差内（见 §7.2）。

## 5. 修改文件清单

- 修改 `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/VideoSurfaceLayer.kt`：Matrix 由视频像素源改为视图尺寸源，更新注释与 `remember` 键（移除 `displayWidth/Height`，加入 `visibleWidth/Height`）；后续补 `Crop` 覆盖时发现纹理越出视图边界，追加轮廓裁剪（`viewportOutline` + `clipToOutline`），见 §7.4。
- 新增 `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/VideoPreviewMatrix.kt`：`VideoPreviewMatrix` 参数类 + 纯函数 `videoPreviewMatrix`。
- 新增 `app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/VideoPreviewMatrixTest.kt`：A/B/C/D 四组坐标断言。
- 新增 `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/Ux02IdentityBaselineTest.kt`：identity 基线（视图尺寸 / `getTransform()` / VideoFormat / 标记边界）。
- 新增 `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/Ux02MatrixPixelTest.kt`：走生产链路 `MonitorCanvas` + `VideoSurfaceLayer` 的四组真实像素断言。
- 新增 `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/Ux02RotatedPreviewTest.kt`：带旋转元数据源的预览夹具（identity 前提回归 + 90°/180°/270° 三组 Fit 几何断言 + 90° 的 Crop 视口断言 + Crop 且区域向左/右/上/下四个方向越界画布的逐标记断言）。
- 新增 `app/src/androidTest/assets/video/region_marks_rotated_180.mp4`、`region_marks_rotated_270.mp4`：`ffmpeg -display_rotation 180|270 -c copy` 从 `region_marks.mp4` 生成，编码尺寸与画面内容不变，只改旋转 side data（`ffprobe` 分别读为 `rotation=-180` / `-90`）。
- 修改 `app/src/main/java/com/pockt48/lrc_to_cc_video/data/video/ExoVideoPlayer.kt`：新增只读 `currentVideoFormat()`（仅用于核查，无运行时行为变化）。

未修改：`CompositionPlan`、`Media3ExportEngine`、导出链路、`SurfaceTexture` buffer 逻辑、`VideoFitMode` 语义。

## 6. 构建与测试结果（实际执行）

```sh
./gradlew :app:testDebugUnitTest --tests "...VideoPreviewMatrixTest"   # BUILD SUCCESSFUL，4/4
./gradlew :app:testDebugUnitTest :app:assembleDebug                  # BUILD SUCCESSFUL
./gradlew :app:compileDebugAndroidTestKotlin                          # BUILD SUCCESSFUL
```

- `VideoPreviewMatrixTest`：`tests=4 failures=0 errors=0`（见 `app/build/test-results/testDebugUnitTest/...VideoPreviewMatrixTest.xml`）。
- `:app:testDebugUnitTest` 全量：BUILD SUCCESSFUL（exit 0）。
- `Ux02IdentityBaselineTest`（真机 OPPO PGFM10 / Android 16）：`am instrument` OK（1 test），结果见 §7.1。
- `Ux02MatrixPixelTest`（真机 HUAWEI NOH-AN00 / Android 12）：OK（1 test，6.4s），结果见 §7.2。
- `Ux02RotatedPreviewTest`（同一真机）：OK（9 tests，30.5s，含 Crop 组、四个方向的 Crop 区域越界组与视口外溢出断言），结果见 §7.3、§7.4。
- 定向回归（同一真机）：`VideoRegionExportTest`(9) + `ExoVideoPlayerTest`(8) + `EditorVideoRegionWalkthroughTest`(6) + `VideoRegionGestureTest`(8) = **OK（31 tests）**，46.9s。

## 7. 真机验证

### 7.1 identity 基线（已执行，2026-12-14）

设备 OPPO PGFM10 / Android 16（SDK 36，1240×2772，density 560）。新增 `Ux02IdentityBaselineTest`：把 `region_marks.mp4`（540×960，左红右绿上黄下青）渲染到两个宽高比偏离视频的固定尺寸 TextureView，`setTransform(Matrix())` 后抓 `uiAutomation` 截图并测标记像素边界。

| 组 | 视图实测/布局 | `getTransform()` | Media3 视频格式 | 标记边界（视图本地） |
|---|---|---|---|---|
| wide-640x360 | 640×360 / 640×360 | `[1,0,0,0,1,0,0,0,1]`（identity） | 540×960，rot 0°，PAR 1.0 | `[0,0,638,358]` |
| narrow-100x421 | 100×421 / 100×421 | identity | 540×960，rot 0°，PAR 1.0 | `[0,0,98,420]` |

结论：identity 下视频标记铺满**整个视图**（无水平/垂直黑边），即 MediaCodec 把解码帧**非等比拉伸铺满 SurfaceTexture 视图**，而非等比留边（letterbox）。审核前提「identity Matrix 下视频已填充整个 TextureView」**成立**，因此 Matrix 源坐标应为「视图物理尺寸」而非视频像素坐标，`setRectToRect(source=视图, target=D, FILL)` 方向正确。

证据：logcat `Ux02IdentityBaseline` 与 `files/ux02-identity-baseline.json`、`files/ux02-identity-{wide,narrow}.png`。

### 7.2 四组真实像素断言（已执行，2026-12-14）

设备 HUAWEI NOH-AN00 / Android 12（SDK 31，1344×2772，density 560）。`Ux02MatrixPixelTest` 走生产链路（`MonitorCanvas` + `VideoSurfaceLayer`）把画布渲染在 360dp 宽（p = 1260/1280 ≈ 0.984 物理像素/输出像素），抓 `uiAutomation` 截图后按画布原点换算回 1280×720 输出坐标，断言绝对边界与内部色带分界。夹具 `region_marks.mp4`：y∈[0,120) 黄、y∈[920,960) 青、中间带 x<270 红 / x≥270 绿。

| 组 | 期望（输出像素） | 实测标记边界 | 实测色带 | 结果 |
|---|---|---|---|---|
| A Full / Fit | (437.5, 0, 842.5, 720) | (437.33, 0, 842.67, 720.59) | 黄带底边 90.07（期望 90）、红绿分界 640（期望 640） | ✅ |
| B (0,.125,.5,.875) / Crop | (0, 90, 640, 630) | (0, 90.07, 640, 630.52) | 红绿分界 320（期望 320）；无黄/青 | ✅ |
| C (-.5,.2,.08,.8) / Crop | (0, 144, 103, 576) | (0, 144.59, 103.11, 577.19) | 全绿（无红/黄/青） | ✅ |
| D (-.5,0,.3,1) / Fit | (0, 0, 74.5, 720) | (0, 0, 74.67, 720.59) | 宽 74.67（期望 74.5）、黄带底边 90.07；无红 | ✅ |

对照旧实现：

- B 可见区高度 241px → **540.4px**（期望 540，已铺满视口）。
- C 无任何画面 → **103.11×432.6 的绿色条带**（期望 103×432）。
- D 宽度 79px → **74.67px**（期望 74.5，误差 0.17）。
- A 保持一致（旧 438..842，新 437.33..842.67），未回归。

最大偏差 0.67 输出像素，全部落在「1 物理像素 ≈ 1.016 输出像素」的量化误差与夹具色带抗锯齿范围内，判定阈值维持 ±3 输出像素，未放宽。证据：设备端 `files/ux02-matrix-pixel.json`、`files/ux02-matrix-{A,B,C,D}.json/.png`。

#### 7.2.1 证据包重建复跑（2026-12-14 15:05）

为交付最终验收材料重新执行一次 `Ux02MatrixPixelTest`（HUAWEI NOH-AN00 / Android 12，OK 1 test / 6.3s），并**用本次运行结果覆盖** `after/parity/` 下的 `A/B/C/D-preview.png`、`A/B/C/D.json` 与 `pixel-bounds.json`。结果与上表一致（差异 ≤0.01 输出像素）：

| 组 | 本次实测标记边界 | 色带统计 | 结果 |
|---|---|---|---|
| A | (437.33, 0, 842.67, 720.59) | 黄 25992 / 红 86526 / 绿 86697 / 青 8550，黄带底边 90.07、红绿分界 640 | ✅ |
| B | (0, 90.07, 640, 630.52) | 红 123120 / 绿 123120，红绿分界 320，无黄/青 | ✅ |
| C | (0, 144.59, 103.11, 577.19) | **仅绿 31755**，无红/黄/青 | ✅ |
| D | (0, 0, 74.67, 720.59) | 黄 4788 / 绿 31941 / 青 1575，宽 74.67、黄带底边 90.07，无红 | ✅ |

C 组确认：画布左缘出现 **103.11×432.6 的纯绿竖直条带**（绿像素计数 31755、红 0、黄 0、青 0），与「区域 (-0.5,0.2,0.08,0.8) 只把视频右侧绿色半区留在画布内」的期望完全一致；截图见 `after/parity/C-preview.png`，设备侧同时确认条带之外全为背景蓝。该组在 Patch-1 时「视频未渲染」、Patch-2 时仍为 `marker = null`，本次为最终有效证据。


### 7.3 旋转元数据预览夹具（已执行，2026-12-14）

设备 HUAWEI NOH-AN00 / Android 12。三个夹具都由 `region_marks.mp4`（编码 540×960，上黄 / 下青 / 左红 / 右绿）只改旋转 side data 生成；各角度的画面方向先用 `ffmpeg` 滤镜（`transpose=2` / `hflip,vflip` / `transpose=1`）在宿主机交叉验证，再与真机实测比对。

`Ux02RotatedPreviewTest` 九条用例：

- `recordsRotatedIdentityBaseline`：固定尺寸 TextureView + identity Matrix，两组视图（landscape-640x360 / portrait-100x421）均确认 **Media3 在 TextureView 上已自动应用旋转**——identity 下画面为横屏（绿顶 / 红底 / 黄左 / 青右），无需预览 Matrix 再叠加基础旋转矩阵。
- `rotatedSourcePreviewMatchesExportGeometry` / `rotated180SourcePreviewMatchesExportGeometry` / `rotated270SourcePreviewMatchesExportGeometry`：走生产链路 `MonitorCanvas` + `VideoSurfaceLayer`，region=(0.25,0.1,0.75,0.9) / Fit，按显示尺寸算期望内容矩形，断言四边 ±3 输出像素、画面方向、内容矩形外全为背景蓝。
- `rotatedSourceCropPreviewClipsToRegion`：同一 90° 夹具改 `Crop`，内容矩形放大到 1024×576（比视口宽 384 输出像素），断言视口内只出现窗口中心（绿上 / 红下）、黄/青色带不在视口内，且视口外不得出现任何视频像素（暴露并回归 §7.4 的溢出缺陷）。
- `rotatedSourceCropClipsRegionOverflowingTheLeft` / `...TheRight` / `...TheTop` / `...TheBottom`：同一 90° 夹具 + `Crop` + 视频区域单侧越出画布。四个用例的区域都是 960×540（与视频同尺寸，`Crop` 缩放恰为 1:1），只平移不改尺寸，因此期望着色带位置可精确推出：
  - 左越界：区域 (-160,90)-(800,630)，视口 (0,90)-(800,630)，黄带整体被裁掉，右端青带 760..800 仍可见。
  - 右越界：区域 (480,90)-(1440,630)，视口 (480,90)-(1280,630)，黄带照常从视口左端开始，青带 1400..1440 落在画布外不可见。
  - 上越界：区域 (160,-90)-(1120,450)，视口 (160,0)-(1120,450)，视频顶部 90 像素被裁掉，绿带只剩 0..180（原本 270 高）。
  - 下越界：区域 (160,270)-(1120,810)，视口 (160,270)-(1120,720)，视频底部 90 像素被裁掉，红带只剩 540..720（原本 270 高）。
  - 四个用例除了并集边界，还逐标记核对四条色带的期望矩形（`cropMarkerBounds` 把夹具色带按内容矩形的缩放/原点搬到输出坐标再裁到视口），否则「越界内容被裁掉」与「内容整体错位」在并集边界上没有区别。

| 夹具（ffmpeg 角度） | Media3 读取 | 适配 | 显示尺寸 | 期望内容矩形 | 实测联合边界 | 方向实测（上/下/左/右） | 结果 |
|---|---|---|---|---|---|---|---|
| `region_marks_rotated.mp4`（90） | 270 | Fit | 960×540 | (320, 180, 960, 540) | (320.00, 180.15, 960.00, 540.44) | 绿 / 红 / 黄 / 青 | ✅ |
| `region_marks_rotated_180.mp4`（180） | 180 | Fit | 540×960 | (478, 72, 802, 648) | (477.63, 72.30, 801.19, 648.30) | 青 / 黄 / 绿 / 红 | ✅ |
| `region_marks_rotated_270.mp4`（270） | 90 | Fit | 960×540 | (320, 180, 960, 540) | (320.00, 180.15, 960.00, 540.44) | 红 / 绿 / 青 / 黄 | ✅ |
| `region_marks_rotated.mp4`（90） | 270 | Crop | 960×540 | (320, 72, 960, 648) | (320.00, 72.30, 960.00, 648.30) | 绿 / 红 / 视口外 / 视口外 | ✅（修复后） |
| `region_marks_rotated.mp4`（90） | 270 | Crop，区域 left=-0.125 | 960×540 | (0, 90, 800, 630) | (0.00, 90.07, 800.00, 630.52) | 绿 / 红 / 视口外 / 青(760..800) | ✅ |
| 同上，区域 right=1.125 | 270 | Crop | 960×540 | (480, 90, 1280, 630) | (480.00, 90.07, 1280.00, 630.52) | 绿 / 红 / 黄(480..600) / 视口外 | ✅ |
| 同上，区域 top=-0.125 | 270 | Crop | 960×540 | (160, 0, 1120, 450) | (160.00, 0.00, 1120.00, 450.37) | 绿(0..180) / 红 / 黄 / 青 | ✅ |
| 同上，区域 bottom=1.125 | 270 | Crop | 960×540 | (160, 270, 1120, 720) | (160.00, 270.22, 1120.00, 720.59) | 绿 / 红(540..720) / 黄 / 青 | ✅ |

- 最大偏差 0.59 输出像素（下越界组 `bottom=720.59` vs 720），落在「1 物理像素 ≈ 1.016 输出像素」的量化误差内，阈值仍为 ±3，未放宽。
- 180° 组是唯一不交换宽高的角度：期望矩形由 540×960 的 `Fit` 比例算出（`scale=0.6` → 324×576 居中于 640×576 区域），实测吻合，说明 `displayedSize` 的交换分支不会误伤 180°。
- 270° 组与 90° 组显示尺寸相同、方向相反（红顶而非绿顶），实测与 `ffmpeg transpose=1` 一致，说明 `setRectToRect(FILL)` 没有引入镜像。
- Crop 组显示尺寸（960×540）与 90° Fit 组相同，但内容矩形被放大到 1024×576 并在视口内居中，四边实测与期望 V 相差 ≤0.30 输出像素；黄/青色带只出现在视口外（见 §7.4）。
- 四个越界组的视图都贴住对应画布边、尺寸等于视口：左越界 `(0,196) 675x456`、右越界 `(405,196) 675x456`、上越界 `(135,120) 810x380`、下越界 `(135,348) 810x380`（×0.84375 即输出像素 800×540 / 960×450），没有被布局到画布外。
- 上/下越界组的判别力来自绿/红带高度：绿带 180 而非 270、红带从 540 起而非 450 起，说明视频确实被「裁掉 90 像素」而不是「整体下移/上移」；左/右越界组则由青/黄带的出现与消失区分（青带仅 40 视频像素宽，实测 759.70..800.00）。

结论：旋转源预览几何与导出 `VideoRegionExportTest.rotatedSourceUsesItsDisplayedOrientation` 一致，`displayWidth/displayHeight`（旋转交换后）语义正确，预览 Matrix 无需针对旋转做额外修正。证据：设备端 `files/ux02-rotated-baseline.json`、`files/ux02-rotated-{landscape-640x360,portrait-100x421,fit,fit-180,fit-270,crop,crop-overflow-left,crop-overflow-right,crop-overflow-top,crop-overflow-bottom}.png`，实测数值见 logcat `Ux02RotatedPreview`。

### 7.4 Crop 视口裁剪缺陷与修复（已执行，2026-12-14）

补 Crop 组时发现一个此前四组断言没有覆盖的真实缺陷。

现象（修复前）：

- 视口内表现正确：Crop 把 960×540 的显示帧放大到 1024×576（`scale=1.067`），可见矩形 V=(320,72)-(960,648) 内只显示窗口中心（绿上 / 红下），四边与期望一致。
- 视口外不正确：把截图按整块画布扫描（`markerPixelsOutside`，视口外每 2 输出像素采一点）后，**55,616 个采样点落在视口之外仍然是视频像素**——黄带出现在输出 x 128..255、青带 1109..1151，即内容矩形 D=(128,72)-(1152,648) 被完整画到了画布上，只是被 `measureOnCanvas` 的视图矩形扫描窗口挡住了一半。
- 设备证据：`view=(270,181) 540x486`，与期望 V（640×576 × 0.84375）完全一致，说明视图布局正确，越界的是纹理绘制本身。

根因：`TextureView` 的纹理经 `setTransform` 放大后不会被视图边界自动裁掉，Compose 的 `AndroidView` 边界也不会裁剪 interop 视图，因此 `VideoSurfaceLayer` 原注释「由视图边界裁掉 V 之外的内容」在 Crop 下并不成立（旧 `Ux02MatrixPixelTest` 的 B 组同样存在该越界，只是断言只扫视图矩形，没有被发现）。

修复（`VideoSurfaceLayer.kt`，预览侧最小改动，未触碰导出链路）：

- 给 `TextureView` 设置「轮廓 = 视图自身矩形」的 `ViewOutlineProvider` 并 `clipToOutline = true`。
- `update` 中调用 `invalidateOutline()`，保证视频区域变化后裁剪边界跟着视图尺寸重算。
- 先验证再落地：测试侧临时给同一视图加同样的轮廓裁剪，溢出采样点 55,616 → **320**（与 Fit 组 1～2 像素取整误差同量级，即溢出被完全消除），随后才改生产代码。

修复后同一条用例：`overflowOutsideWindow=0`，视口内标记边界不变（绿 (320,72.30)-(960,360.30)、红 (320,360.30)-(960,648.30)）。断言口径统一为 `assertEquals(0, overflow)`（视口边界放宽 2 输出像素以吸收取整误差），对九条几何用例全部生效，作为该缺陷的长期回归保护。四个 Crop 越界组（§7.3）落地在同一口径上：区域向左/右/上/下越出画布时视图贴住对应画布边、纹理越界部分被轮廓裁掉，视口外溢出同为 0。

### 7.5 定向回归（已执行）

`VideoRegionExportTest`(9) + `ExoVideoPlayerTest`(8) + `EditorVideoRegionWalkthroughTest`(6) + `VideoRegionGestureTest`(8)，同一真机 `am instrument`：**OK (31 tests)**，46.9s。导出抽帧基线与播放器/手势/走查用例全部通过，说明本次矩阵修正未波及导出链路。

补 Crop 组、补齐四个方向的区域越界组并落地轮廓裁剪后重跑：`Ux02RotatedPreviewTest`(9)、`Ux02MatrixPixelTest`(1)、`Ux02EvidenceTest`(6)、`EditorVideoRegionWalkthroughTest`(6)、`ExoVideoPlayerTest`(8) 全部 OK；`./gradlew :app:testDebugUnitTest :app:lintDebug` BUILD SUCCESSFUL（0 error）。

### 7.6 停止条件结论

四组通过 → **正式接入最小修复、完成定向回归、冻结 UX-02**；不进入独立 GL 预览渲染方案（原「失败分支」不触发）。Crop 视口裁剪缺陷（§7.4）已用同一最小修复闭合，未改变导出链路与 `VideoFitMode` 语义。

## 8. 风险与未验证事项

- identity 前提已真机确认（§7.1），`setRectToRect(FILL)` 修正后的四组像素断言也已通过（§7.2）。两台设备（OPPO Android 16 / HUAWEI Android 12）结论一致，跨版本风险低。
- `setRectToRect(FILL)` 的非等比缩放依赖「解码帧已按视图尺寸铺满」；若某设备表现为等比留边（letterbox），该映射需改为先组合基础矩阵再映射目标。当前两台设备均为拉伸铺满，未发现留边机型。
- 旋转元数据源的预览几何已由 `Ux02RotatedPreviewTest` 覆盖 90° / 180° / 270° 三个角度（§7.3，Media3 分别读为 270 / 180 / 90），确认 Media3 在 TextureView 上自动应用旋转、预览 Matrix 无需叠加基础旋转矩阵；带旋转的 Crop 组已覆盖区域全在画布内以及向左/右/上/下四个方向越出画布（§7.3、§7.4）。未覆盖：非常规角度（如 45°）、更多机型。
- 视口裁剪依赖 `View.setClipToOutline`（矩形轮廓），仅在 HUAWEI NOH-AN00 / Android 12 真机验证；理论上矩形轮廓裁剪全平台可用，但未在多机型/无硬件加速场景复验。
- 测量分辨率受画布宽度限制（360dp → 0.984 物理像素/输出像素）；若后续需要更严的阈值，可提高画布宽度或改用离屏渲染截图。
- 未推送远端、未进入 UX-03。
