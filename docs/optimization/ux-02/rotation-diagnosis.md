# UX-02 旋转源渲染缺陷 · 诊断报告

> 性质：**只读诊断**，未修改 `CompositionPlan`、`videoPreviewMatrix`、生产渲染逻辑与导出行为，未改动 TextureView 架构，未修改 UX-02 验收证据（`after/parity/*` 未变）。
>
> 唯一新增代码：`app/src/androidTest/java/com/pockt48/lrc_to_cc_video/diagnostics/RotationDiagnosticTest.kt`（仅 androidTest，采集完即止，不参与生产构建）。
>
> 本轮未触碰 `after/parity/*` 与既有测试；工作区中 `after/parity/*`、`VideoRegionEditor.kt` 等改动来自此前两轮已获批的任务（证据包重建、缺陷 1 手势修复），不属于本次诊断范围。
>
> 日期：2026-12-14。

## 1. 环境

| 项 | 值 |
|---|---|
| 设备 | HUAWEI NOH-AN00（HiSilicon） |
| Android | 12（SDK 31），`Build.MANUFACTURER=HUAWEI` |
| Media3 | **1.11.1**（`gradle/libs.versions.toml` 中 `media3 = "1.11.1"`，`debugRuntimeClasspath` 解析出的 `media3-exoplayer` / `media3-transformer` / `media3-common` 均为 1.11.1） |
| 应用包 | `com.pockt48.lrc_to_cc_video.debug` |

## 2. Media3 1.11.1 旋转处理审计

### 2.1 `Format.rotationDegrees` 如何到达 MediaCodec

对 `media3-exoplayer-1.11.1.aar` 中的 `androidx/media3/exoplayer/video/MediaCodecVideoRenderer.class` 做 `javap -p -c` 反编译，`getMediaFormat(Format, String, CodecMaxValues, float, boolean, int)` 构造解码器 `MediaFormat` 时执行：

```
63: aload 7
65: ldc "rotation-degrees"
68: aload 1
69: getfield Format.rotationDegrees
72: invokestatic MediaFormatUtil.maybeSetInteger:(Landroid/media/MediaFormat;Ljava/lang/String;I)V
```

同一方法中 `width` / `height` 取的是 `Format.width` / `Format.height`（**编码尺寸，未旋转**）。

结论：**Media3 把 `Format.rotationDegrees` 以 `rotation-degrees` 键写进解码器 `MediaFormat`，而宽高仍是编码尺寸。是否真正应用旋转完全取决于解码器。**

`MediaCodecVideoRenderer` 内不存在 `KEY_ROTATION` 常量引用，也没有对输出 Surface 施加旋转变换的代码（全类仅出现一次 `rotation-degrees` 字符串，即上述赋值）。

### 2.2 Media3 自身如何计算 VideoSize

同类的 `updateVideoSize(...)` 字节码显示：当 `Format.rotationDegrees == 90 || == 270` 时，交换宽高并取 `pixelWidthHeightRatio` 的倒数（`fconst_1; fload 6; fdiv`）。即 **Media3 上报的是旋转后的显示尺寸，与解码器实际输出无关**。

这解释了为什么应用侧 letterbox 宽度算对了、画面却错位：几何按「已旋转」计算，而纹理是否旋转由解码器决定。

### 2.3 预览与导出的旋转处理是两套独立链路

- 预览：`ExoVideoPlayer` → Media3 `MediaCodecVideoRenderer` → 应用自建 `TextureView` + `setTransform`（`VideoSurfaceLayer` + `videoPreviewMatrix`）。
- 导出：`CompositionPlan` 用同一套 `displayedSize()` 计算裁剪矩形与 `anchorX/anchorY`，由导出渲染器绘制。

两者只共享「显示尺寸」这一份元数据，旋转的落地方式互不复用——这是「预览与导出会同时错、且错法一致」的结构原因。

## 3. 解码器实测

### 3.1 选中解码器

`MediaCodecSelector.DEFAULT.getDecoderInfos("video/avc", false, false)`：

| 顺序 | 解码器 | 硬件 |
|---|---|---|
| 1（被选用） | `OMX.hisi.video.decoder.avc` | hw=true |
| 2（备用） | `c2.android.avc.decoder` | hw=false |

`MediaCodecList(REGULAR_CODECS)` 中对 720p H.264 `isSizeSupported(1280,720) == true`。

### 3.2 配置 `rotation-degrees` 后的输出格式（ByteBuffer 输出路径）

同一文件分别在 `applyRotation=false` / `true` 下用 `MediaCodec` 解码 2 帧：

| 素材 | 编码 | 容器 rotation | 配置 rotation=0 | 配置 rotation=270 |
|---|---|---|---|---|
| `gate_720p_normal.mp4` | 1280×720 | 0 | output 1280×720, crop 1280×720 | 同左（rotation=0） |
| `gate_720p_rot90.mp4` | 1280×720 | **270** | output **1280×720**, crop 1280×720 | output **1280×720**, crop 1280×720 |
| `gate_rot90.mp4`（25s） | 1280×720 | 270 | output 1280×720, crop 1280×720 | output 1280×720, crop 1280×720 |
| `rotation_90.mp4`（夹具） | 320×240 | 270 | output 320×240, crop 320×240 | output 320×240, crop 320×240 |
| `region_marks_rotated.mp4`（夹具） | 540×960 | 270 | output 544×960, crop 540×960 | output 544×960, crop 540×960 |

`gate_720p_normal` 与 `gate_720p_rot90` 是同一段内容、同一编码参数、仅容器 rotation 不同的受控对（均为 4934482 字节，`h264 High / 1280×720 / 30fps / yuv420p`；ffprobe 侧前者无 rotation、后者 `rotation=90`，Android 侧读作 270）。

**在 ByteBuffer 输出路径上，配置 `rotation-degrees=270` 前后输出格式完全不变，该解码器不执行旋转。**

### 3.3 Media3 侧读数

| 素材 | `player.videoFormat` | rotationDegrees | pixelWidthHeightRatio | `player.videoSize` |
|---|---|---|---|---|
| gate_720p_normal | 1280×720 | 0 | 1.0 | 0×0（未挂载输出 Surface） |
| gate_720p_rot90 | 1280×720 | 270 | 1.0 | 0×0（同上） |
| gate_rot90_25s | 1280×720 | 270 | 1.0 | 0×0（同上） |
| rotation_90.mp4 | 320×240 | 270 | 1.0 | 0×0（同上） |
| region_marks_rotated.mp4 | 540×960 | 270 | 1.0 | 0×0（同上） |

`videoSize` 为 0×0 是本次采集的局限：诊断用例没有给播放器挂输出 Surface，Media3 只在有渲染 Surface 后才填 `VideoSize`。`Format` 侧数据完整，且 `Format.rotationDegrees` 与容器一致。

### 3.4 容器与元数据

`MediaMetadataRetriever` 与 `MediaExtractor` 读数一致（`media3=unknown` 是反射取版本号失败，版本以 §1 的 Gradle 解析为准）：

| 素材 | retriever w×h | retriever rotation | extractor `rotation-degrees` | profile / level | csd-0 |
|---|---|---|---|---|---|
| gate_720p_normal | 1280×720 | 0 | -1（缺省） | 8 / 512 | 有 |
| gate_720p_rot90 | 1280×720 | 270 | 270 | 8 / 512 | 有 |
| gate_rot90_25s | 1280×720 | 270 | 270 | 8 / 512 | 有 |
| rotation_90.mp4 | 320×240 | 270 | 270 | 65536 / 256 | 有 |
| region_marks_rotated.mp4 | 540×960 | 270 | 270 | 65536 / 512 | 有 |

## 4. 渲染像素对照

统一采用 8:3 画布（1280×480 输出，屏幕 1296×486 物理像素）。竖屏源在 Fit 下的期望：内容宽 = 480 × 720/1280 = 270 输出像素 ≈ 画布宽 21.1%，高满 480。

### 4.1 rotation=0（`gate_720p_normal`，1.0s）

三行对照（预览画布 / 导出首帧 / ffmpeg 参考按 640×360 居中补边）：

- 预览：人物在左、蓝色弹幕板在右，内容占 x≈155..795（960 宽中的 640，即 66.7%），与 16:9 内容在 8:3 画布中的 Fit 结果一致。
- 导出：与预览同位置、同尺寸、同内容。
- ffmpeg：与上面两者一致（仅弹幕条数差 1，属时间抖动）。

**结论：rotation=0 时预览 = 导出 = ffmpeg，几何正确。**

对照图：`docs/optimization/ux-02/pixels-rotation0.png`（上=预览画布，中=导出首帧，下=ffmpeg 参考）。

### 4.2 rotation=90（`gate_rot90.mp4`，1.0s）

- 预览：画布全黑，仅在**底部**出现一条约 203×35 输出像素的纯蓝色条带；蓝色条带宽度正好等于竖屏内容的期望宽度（21.1%）。
- 导出：同样全黑，视频内容缺失（蓝条位于画布最下沿，几乎被裁掉）。
- ffmpeg（autorotate）：正确竖屏画面——蓝色弹幕板在上约 65%、人物在下约 35%，内容框 203×360 居中。

关键判读：参考帧的**顶部**是蓝色弹幕板，而 `-noautorotate` 解出的横屏帧顶部是米色墙面/时钟。预览与导出里出现的是**纯蓝条带**，说明到达 TextureView 的内容**已经带有翻转后的方向**（蓝板在顶部），只是整块内容被推到画布下方，仅露出顶部约 10%。

若内容未被旋转，画布底部露出的应是米色墙面而非蓝色，因此可排除「纹理完全未旋转」。

**横向几何正确（21.1% 宽），纵向位置错误（仅露出内容高度的约 9.7%）。**

对照图：`docs/optimization/ux-02/pixels-rotation90.png`（上=预览画布，中=导出首帧，下=ffmpeg autorotate 参考；参考帧按 203×360 居中摆放）。

> **本节判读已被 §10 修正（2026-12-14 UX-02-R1 补充诊断）**：这条 203×35 蓝色条带并非「内容被推下画布 90%」，而是「极窄 videoRegion + Crop」把画面裁成 8% 高条带的结果，已用受控复现证实。旋转本身在 Surface 路径上完全正确。

## 5. 根因判定

> **本节结论已被 §10 推翻（2026-12-14 UX-02-R1 补充诊断）**。§2/§3 的 Media3 与解码器审计仍然有效，但「分类 A、纵向偏移 90%」的判定被受控复现证明为**误判**：默认几何下旋转源渲染完全正确，缺陷现象由遗留的极窄 `videoRegion`（Crop）产生。请以 §10 为准。

**分类：A —— 旋转在显示链路中已生效，但应用侧几何（视口纵向位置 / 纹理映射）错误。**（已废弃）

依据链：

1. Media3 1.11.1 把 `rotationDegrees` 写入解码器 `MediaFormat`（§2.1，字节码证据），并以上报旋转后尺寸（§2.2）。
2. 该 HiSilicon 解码器在 **ByteBuffer 输出路径**上完全忽略 `rotation-degrees`（§3.2，输出格式不变），但 **Surface 输出路径**渲染出的内容带旋转（§4.2，蓝板出现在顶部）。两条路径行为不同，这是本缺陷容易被误判的原因。
3. 应用侧横向尺寸计算正确（内容宽 21.1% 匹配 §4.2 实测 203/960），说明 `displayedSize()` 的宽高交换、`videoContentBounds()` 的 Fit 计算都没问题；错误集中在纵向映射，量级约「内容高度的 90%」。
4. 预览与导出错误一致，指向二者共享的「显示尺寸 + 锚点」口径而非某一端的绘制实现。

最符合观测的模型：内容框 203×360 的位置正确，但纹理内容被纵向偏移约 0.9×360，导致只有顶部 10% 落在画布内。这与 `VideoSurfaceLayer` 中「视口尺寸取 `V`、矩阵以视图尺寸为源矩形做 FILL」这一假设在旋转源下不成立相符：一旦解码 buffer 的宽高比与视图宽高比不一致（旋转源必然如此），`videoPreviewMatrix` 的等比 FILL 会同时改变缩放与平移，平移量可达一个内容高度。

## 6. 建议的最小修复（未实施，已被 §10 替代）

> 本节基于 §5 的误判，**不成立**，保留仅为记录推理过程。§10 表明产品代码无需改动。

1. 在 `VideoAsset.metadata` 中补 `encodedWidth` / `encodedHeight`（当前只有显示尺寸），使「解码 buffer 尺寸」与「显示尺寸」可区分。
2. 给 `videoPreviewMatrix` 增加 `sourceSize`（解码 buffer 尺寸）与 `rotationDegrees`，把源矩形从「视图物理尺寸」改为真实 buffer 尺寸；旋转应按 90/270 交换宽高后做等比 FILL，而不是假定 identity。
3. 导出侧 `CompositionPlan` 的裁剪矩形与 `anchorX/anchorY` 复用同一套坐标，避免预览/导出再次分叉。
4. 若确认 Surface 路径下解码器已旋转（本机如此），则矩阵中**不应再叠加一次旋转**，只需修正源尺寸与平移基准；这一判断必须由第 7 节的 buffer 尺寸日志决定，不能靠推断。

不改 TextureView 架构，属于矩阵参数与元数据口径的修正。

## 7. 必需回归测试

1. **受控对固化为夹具**：把 `gate_720p_normal.mp4` / `gate_720p_rot90.mp4` 的 2–3 秒版本（各约 1–1.5MB）放进 `androidTest/assets/video/`，覆盖 720p 硬件解码路径（现有夹具仅 320×240 与 540×960）。
2. **几何断言**：旋转源在 Fit 下断言内容宽 = 画布高 × 720/1280（容差 ±3 输出像素）、内容框垂直居中、内容区亮像素占比 > 30%（现状接近 0）。
3. **预览/导出一致性**：断言导出首帧与同位置预览截图逐像素差在阈值内，把本轮的手工对照自动化。
4. **像素法复用**：用 A/B/C/D 标记色块的既有判定方法，在旋转源上跑 Fit / Crop / 四方向越界。
5. **双设备**：至少在两种不同解码器（本机 `OMX.hisi.video.decoder.avc`，另一台若走 `c2.android.avc.decoder` 软件路径）上各跑一遍——§3.2 已证明两条路径对 `rotation-degrees` 的处理不同。

## 8. 未解问题

1. **Surface 输出路径的真实输出格式未取到。** ByteBuffer 路径可读 `getOutputFormat()`，Surface 路径没有公开 API 直读；`SurfaceTextureListener.onSurfaceTextureSizeChanged` 返回的是视图尺寸，不能作为 buffer 尺寸（Patch-2 曾因此误判）。需要在 debug 构建中给 `MediaCodecAdapter` 加一次性日志，或在解码器 `configure` 后读取 `codec.getOutputFormat()` 并在首帧后再次读取，才能给出确定值。
2. **`TextureView` 布局尺寸与 `setTransform` 矩阵未记录。** `TextureView` 没有 public 的 `getTransform()`，`SurfaceTexture.getTransformMatrix()` 又只是采样变换（不足以证明旋转）。要量化「纵向偏移 90%」，需在 `VideoSurfaceLayer` 的 debug 分支打印 `AndroidView` 的 `layoutParams`/`boundsInWindow` 与 `videoPreviewMatrix` 的 scale/translate。
3. **`Media3 VideoSize` 实测为 0×0**，因诊断用例未挂 Surface；如需实测值，应在诊断用例中挂一个 `SurfaceTexture` 再读。
4. **ffmpeg 与 Android 的旋转符号相反**（ffprobe `rotation=90` ↔ Android `270`），跨工具比对时需换算，容易误判，建议在文档与用例中统一以 Android 口径为准。

## 9. 复现与数据留存

```sh
# 受控对（同一段内容，仅容器 rotation 不同）
ffmpeg -ss 300 -t 10 -i Gate1041-B720.mp4 -c copy gate_720p_normal.mp4
ffmpeg -ss 300 -t 10 -display_rotation 90 -i Gate1041-B720.mp4 -c copy gate_720p_rot90.mp4

# 采集诊断数据（androidTest，只读）
adb shell am instrument -w -e class 'com.pockt48.lrc_to_cc_video.diagnostics.RotationDiagnosticTest' \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
adb exec-out cat /sdcard/Android/data/com.pockt48.lrc_to_cc_video.debug/files/diag/report.txt
```

设备侧留存：`/sdcard/Android/data/<pkg>/files/diag/`（3 个 mp4 + `report.txt`）、`/sdcard/Movies/`（`gate_rot90.mp4`、`gate_720p_normal.mp4`、`gate_720p_rot90.mp4`）。主机侧对照图：预览/导出/ffmpeg 三行 stack（rotation=0 与 rotation=90 各一份）。

## 10. Surface & Matrix Verification

> 2026-12-14 UX-02-R1 补充诊断。验证链路：**生产 `VideoSurfaceLayer` + 生产 `ExoVideoPlayer`（Media3 1.11.1）+ 真实 `TextureView`**，真机 HUAWEI NOH-AN00 / Android 12（SDK 31）运行，而不是 ByteBuffer 或第三方播放器。
>
> 采集代码：`app/src/androidTest/java/com/pockt48/lrc_to_cc_video/diagnostics/RotationSurfaceMatrixTest.kt`（仅 androidTest）。报告文件：设备侧 `files/diag/surface-report.txt`、`files/diag/variants-report.txt`。

### 10.1 采集条件

- 画布 `VideoStyle.size = MEDIUM (1280×480)`、`videoRegion = Full`、`videoFitMode = Fit`（除 10.5 的对照实验外），预览 `canvasWidth = 360.dp`，密度 3.0 → 画布物理宽 1080 px，`physicalPerOutputPx = 0.84375`。
- 素材：`gate_720p_normal.mp4`、`gate_720p_rot90.mp4`、`gate_rot90.mp4`（均在 `files/diag/`）。
- 播放到稳定状态后（`TextureView.isAvailable = true` + 播放 1.5s）再读几何。

### 10.2 逐素材实测数据

| 项目 | gate_720p_normal | gate_720p_rot90 | gate_rot90 |
|---|---|---|---|
| 编码尺寸 | 1280×720 | 1280×720 | 1280×720 |
| 容器旋转（Android） | 0 | 270 | 270 |
| `VideoMetadata.displayWidth/Height`（应用口径） | 1280×720 | 720×1280 | 720×1280 |
| Media3 `Format` | 1280×720, rotationDegrees=**0**, pwhr=1.0, avc1.64001F | 1280×720, rotationDegrees=**270**, pwhr=1.0 | 同左 |
| Media3 `VideoSize`（挂 Surface 后） | **1280×720** | **720×1280** | **720×1280** |
| `onSurfaceSizeChanged` | 320×180 | 320×180 | 320×180 |
| TextureView 布局尺寸 | 720×405 | **228×405** | **228×405** |
| TextureView 左上角屏幕坐标 | (180, 120) | (426, 120) | (426, 120) |
| `TextureView.getTransform()` | identity | **identity** | **identity** |
| `SurfaceTexture.getTransformMatrix()` | `[1,0,0,0, 0,-1,0,0, 0,0,1,0, 0,1,0,1]` | `[0,1,0,0, 1,0,0,0, 0,0,1,0, 0,0,0,1]` | 同左 |
| `getBitmap()` 尺寸 / 非黑区域 | 720×405 / 全幅 | 228×405 / 全幅 `[0,0-226,404]` | 228×405 / 全幅 |

注：`gate_720p_normal` 的视图宽 720 而非期望 1080，是 androidTest 宿主容器（`Box` 宽度约束）造成的受限，与生产无关；旋转源视图宽度 228 = 270 × 0.84375 未受限，因此其数据与生产完全等价。

### 10.3 两类矩阵必须区分

- `SurfaceTexture.getTransformMatrix()`：**纹理采样变换**。rotation=0 时是标准 Y 翻转；rotation=270 时变成 **u/v 轴交换**（`[0,1,…;1,0,…]`）。这正是「解码器在 Surface 输出路径上把缓冲区旋转了 90°」的信号——它本身不构成最终像素方向的证明，但与 10.4 的像素证据一致。
- `TextureView.getTransform()`：**视图级变换**，是 `VideoSurfaceLayer` 调用 `setTransform(videoPreviewMatrix(...))` 的结果。Fit/Full 下三种素材全部是 **identity**，即：**不存在任何错误平移**。

### 10.4 实际像素（`TextureView.getBitmap()`，真实 Surface 输出）

- rotation=0（`surface-rot0-fit-full.png`）：人物在右、蓝板在左，内容铺满视图，与 ffmpeg 参考一致。
- rotation=270（`surface-rot90-fit-full.png`）：**画面是竖屏的**——蓝色弹幕板在上、人物在下（人脸正立），文字呈 90° 旋转，与 ffmpeg autorotate 参考完全一致，且铺满 228×405 视图。
- 结论：**Surface 输出已经应用旋转，纹理内容不需要应用侧再旋转一次。**

### 10.5 受控对照实验：「底部蓝条」是怎么出现的

同一 `gate_720p_rot90` 素材，仅改变 style（`files/diag/variants-report.txt`）：

| style | 视图尺寸 | TextureView matrix | 位图非黑区域 |
|---|---|---|---|
| Fit / Full | 228×405 | identity | 全幅 |
| Crop / Full | 1080×405 | scaleY=4.7407, translateY=−757.5 | 全幅 |
| **Crop / 窄条 region(0.375,0.92,0.583,1)** | **225×33** | scaleY=12.17, translateY=−183.8 | 全幅（内容为蓝色+少量纹理） |
| Fit / 窄条 region | 19×33 | identity | 全幅 |

`crop-thin-bottom` 得到的 **225×33** 视图，按 960 宽截图换算即 **200×29**——与 §4.2 记录的「约 203×35 纯蓝条带」在尺寸与位置上一致。像素内容见 `artifact-repro-crop-thin.png`：整条几乎全是蓝色，仅底部有一丝画面纹理，正是「画面被 8% 高的 Crop 视口裁在中段蓝色区域」的样子。

也就是说：§4.2 的现象**可以且只能**由「极窄 videoRegion + Crop」复现；Fit/Full 与 Crop/Full 都渲染正常。该窄条 region 正是缺陷 1 修复前手势测试留下的越界区域（当时已记录「草稿保存的 videoRegion 仍是贴底 8% 条带」）。

### 10.6 CompositionPlan 的对应值

默认 style（Fit / Full）：

```
plan[gate_720p_normal]: canvas=1280x480 crop=(-1.0, 1.0) - (1.0000002, -1.0) anchor=(0.0, 0.0)
plan[gate_720p_rot90 ]: canvas=1280x480 crop=(-1.0, 1.0) - (1.0, -1.0)        anchor=(0.0, 0.0)
plan[gate_rot90     ]: canvas=1280x480 crop=(-1.0, 1.0) - (1.0, -1.0)        anchor=(0.0, 0.0)
```

即：全帧、无偏移、锚点居中。**导出侧没有旋转相关的坐标偏移。**

窄条 style（Crop / 窄条 region）：

```
plan[thin-crop]: crop=(-1.0, 0.0822) - (1.0, -0.0822) anchor=(-0.0414, -0.9188)
```

即：横向全帧、纵向只保留 8.2% 高的条带，并锚定到画布底部（`anchorY = -0.919`）。这与 §4.2 导出行「只有画布最下沿一条内容」完全吻合——**预览与导出之所以同错，是因为它们忠实执行了同一个窄条 region，而不是共享了某个旋转缺陷。**

### 10.7 六个必答问题

1. **Surface 输出是否已经应用旋转？** 是。三重独立证据：Media3 `VideoSize` 上报 720×1280（旋转后显示尺寸）而 `Format` 仍是 1280×720；`SurfaceTexture` 采样矩阵由 Y 翻转变成 u/v 交换；`TextureView.getBitmap()` 取到的真实表面内容是竖屏、且与 ffmpeg autorotate 逐区域一致。
2. **实际有效源矩形是什么？** Fit/Full 下为**整帧**：显示尺寸 720×1280 → 等比缩放 0.375 得到内容矩形 270×480（输出像素），位置 (505, 0)，视图与内容同尺寸，矩阵 identity。Crop/Full 下为整帧按 cover 放大 1.778 倍（内容 1280×2276，视图只显示中间 480 高）。
3. **TextureView Matrix 是否存在错误平移？** 否。Fit/Full 下三种素材均为 identity；Crop/Full 下的 `scaleY=4.74 / translateY=−757.5` 是 Crop 的正确结果（=−898×0.84375 + 舍入）。
4. **CompositionPlan 是否存在相同的坐标偏移？** 否。默认 style 下 `crop=(-1,1)-(1,-1)`、`anchor=(0,0)`，全帧无偏移。
5. **预览与导出错误的共同根因是什么？** 不是旋转，而是**遗留的极窄 `videoRegion` + Crop 模式**：两者共用同一份 style 几何，因此同时把画面裁成画布底部 8% 高、20.8% 宽的条带，恰好落在源画面的纯蓝区域。§4.2 的「纵向偏移约 90%」是这一裁剪结果的视觉误读。
6. **最小修复需要改哪些文件及函数？** **产品代码不需要修复**——`videoPreviewMatrix`、`VideoSurfaceLayer`、`CompositionPlan` 在旋转源上的几何均正确。若要从产品层面防止此类现象再度被误判，可选的非渲染改动只有一项：在草稿/项目恢复时校验 `videoRegion` 是否退化（例如 `region.height < 0.1` 或面积远小于默认值），但这是产品决策，不属于本缺陷修复，本轮不实施。

### 10.8 本轮未能证实的事项

1. **§4.2 那次真机截图对应的 `videoRegion` 未被持久化**：`files/datastore/workspace_preferences.preferences_pb` 中只有 `work_catalog_v1`，不含 `videoRegion`。上述结论由「几何尺寸精确匹配（225×33 ↔ 200×30）＋像素内容匹配」推断，未直接读到当时的 session 值。
2. 因此仍建议补一次**端到端真机复核**：新建默认风格项目 → 导入 `gate_720p_rot90.mp4` → 截图 → 应看到居中的 270×480 竖屏画面。
3. `MediaCodec` Surface 路径的 `getOutputFormat()` 仍恒为 1280×720 / crop 1280×720 / 无 `rotation-degrees`（解码器不把它写回输出格式）；本轮在该用例中 `releaseOutputBuffer(index, false)` 未真正呈现帧，故那次 `SurfaceTexture` 矩阵保持 identity 属于预期，不能作为反证。
4. 软解 `c2.android.avc.decoder` 未在本机被选中，未做跨解码器对照。
