# Phase 9.1 · 现有渲染管线源码审计

> 交付物 1（`01-current-renderer-audit.md`）。审计对象为仓库当前 `main` 分支真实源码，基线提交 `8c0a9b9`。
> 未修改任何生产文件；本阶段实验代码位于 `app/src/androidTest/`。

## 1. 工具链与依赖版本（实测）

| 项 | 实际值 | 来源 |
|---|---|---|
| compileSdk / targetSdk | 37 / 37 | `app/build.gradle.kts` |
| minSdk | 28 | 同上 |
| AGP | 9.4.0 | `gradle/libs.versions.toml` |
| Kotlin | 2.2.10 | 同上 |
| Compose BOM | 2026.02.01 | 同上 |
| Hilt / KSP | 2.59.2 / 2.3.10 | 同上 |
| Java 源码级别 | 11 | `compileOptions` |
| 构建 JDK | 21.0.2 | 本机 `java -version` |
| 媒体依赖 | 仅系统 `android.media.*`、`android.opengl.*` | 全仓库无 `media3` 依赖 |

结论：**当前项目没有任何 Media3 依赖**，生产管线为平台 API 自研实现。

## 2. 渲染调用链（真实文件与方法）

```text
EditorViewModel（ui/editor）
  → PrepareExportUseCase.（domain/usecase/PrepareExportUseCase.kt）
  → ExportPlan（domain/model/ExportPlan.kt）
  → ExportCoordinator.submit / encodeAndPublish（data/export/ExportCoordinator.kt）
  → ExportService（前台服务，data/export/ExportService.kt）
  → Mp4Exporter.encode → encodeOnWorker（data/export/Mp4Exporter.kt）
      ├─ createEncoder()          MediaCodec + createInputSurface()
      ├─ EncoderSurface           EGL14 + GLES20 上传与绘制
      ├─ CommentRenderer          Canvas/StaticLayout 弹幕绘制
      └─ drain()                  MediaMuxer 封装（独立协程）
```

## 3. 关键实现事实

### 3.1 编码器与输入模式

- `Mp4Exporter.createEncoder()`（`Mp4Exporter.kt:218`）：`MediaCodec.createByCodecName()` 遍历 `avcSurfaceEncoders()`，按 API 29+ `isHardwareAccelerated` 优先排序；`COLOR_FormatSurface`，`KEY_BIT_RATE = width * height * 4`，I 帧间隔 2 秒，`KEY_MAX_B_FRAMES = 0`（API 29+）。
- 输入模式为 **Surface 输入**（`codec.createInputSurface()`），**不存在 RGB→YUV 软转换**，也没有 ByteBuffer 输入路径。
- 编码器能力筛选见 `AvcEncoderCapabilities.kt`：`areSizeAndRateSupported()` 与宽高对齐校验。

### 3.2 GPU 与绘制

- `EncoderSurface`（`EncoderSurface.kt`）：EGL14 + GLES20，单个 RGBA 纹理全屏 quad；`eglPresentationTimeANDROID(timeUs * 1000)` 设置帧时间；`eglSwapBuffers()` 提交。
- 文字仍由 **CPU Canvas** 栅格化到一张图层 `Bitmap`，再通过 `GLUtils.texSubImage2D` 整层上传。即：**GPU 只负责合成，文字布局与栅格化在 CPU**。
- 自定义背景为独立全尺寸纹理，只上传一次（`setBackground`），随后按区域 quad + `GL_ONE / GL_ONE_MINUS_SRC_ALPHA` 混合绘制。

### 3.3 弹幕布局与重绘策略

- `RenderTimeline`（`RenderTimeline.kt`）：二分查找 `lastAt()`，`window()` 计算稳定行/入场行；`needsRedraw()` 只在“有新行处于入场动画窗口”时返回 true。
- `Mp4Exporter.render()` 依据 `needsRedraw` 决定是否重绘；不重绘时 `surface.submit(null, pts)` 复用上一帧纹理，**避免重复栅格化相同文字**。
- `CommentRenderer`：`LruCache<Int, StaticLayout>(64)` 缓存文字布局；`BreakIterator` 按字素裁剪超长文本；昵称/正文独立颜色与 B/I/U 通过 Span 实现。

### 3.4 时间轴与 PTS

- PTS 由帧序号确定性推导：`ExportClip.outputPtsUs(frame) = frame * 1_000_000 / fps`；项目时间 `projectTimeUs = startUs + outputPtsUs(frame)`（`ExportRange.kt:36-38`）。
- 不使用系统时间或 `Thread.sleep` 控制帧率；`LockSupport.parkNanos` 仅用于编码背压。
- 帧数 `frameCount = ceil(durationUs * fps / 1_000_000)`，末帧边界 `presentationEndUs = outputPtsUs(frameCount)`。

### 3.5 Phase 9 导出区间

- `ExportRange(startUs, endUs, keepContext)` → `resolve()` 校验 `0 <= start < end <= duration` 与最短一帧时长；非法返回 null。
- `ExportClip.comments()`：`keepContext = true` 时包含起始点之前仍可见的留言；否则二分下界裁剪。
- 正负偏移沿用 `VideoStyle.timeline()` 的 `offsetMs` 语义（`coerceAtLeast(0)`），全流程只应用一次。

### 3.6 后台任务、取消与资源释放

- `ExportService`：前台服务（API 35 `mediaProcessing`、API 29+ `dataSync`），`onTimeout` 处理超时，通知栏取消。
- `Mp4Exporter`：`supervisorScope` + 独立 IO 协程负责 drain 与 muxer；写端独占输出缓冲与 muxer；`finally` 中 `NonCancellable` 执行 `cancelAndJoin`。
- 取消/异常路径均通过 `withCleanup` / `tryCleanup` 释放 Codec、Surface、EGL Context、Muxer、Bitmap。
- 背压：`EncoderProgress.MAX_IN_FLIGHT = 32`；停滞检测 `STALL_TIMEOUT_NS = 15s`；每 120 帧检查可用空间 `>= 16MB`。

### 3.7 内存特征

- 常驻大对象仅两处：全尺寸背景 `Bitmap`（仅自定义背景时）与一帧尺寸的弹幕图层 `Bitmap`；**不缓存任何视频帧**。
- 文字布局缓存上限 64 条。

## 4. 现有测试覆盖

- JVM 单元测试：13 个测试类、**58 个用例**（本次实测全通过）。
- 仪器化测试：15 个文件，含 `ExportClipTest`（区间与区域）、`VideoEngineTest`（PTS/预览一致性）、`ExportClipBenchmarkTest`（分段计时）。
- 与 Phase 9.1 直接相关的可复用断言：`VideoEngineTest` 的 PTS 误差 ≤ 12us、预览与解码字形一致性；`ExportClipTest` 的区域与首/末帧校验。

## 5. 可复用 / 需适配 / 应保留

| 分类 | 内容 | 说明 |
|---|---|---|
| 直接复用 | LRC 解析与 `VideoStyle.timeline()`、`RenderTimeline`、`CommentRenderer`、`ExportClip` 时间映射 | 与渲染后端无关 |
| 需适配 | `CommentRenderer` 的 Canvas 边界（区域裁剪 + 平移）、画布每帧清屏语义 | Media3 `CanvasOverlay` 复用同一 Bitmap |
| 应保留 | 生产 `Mp4Exporter` + `EncoderSurface` + `ExportService` 全链路 | 本阶段不替换、不删除 |

## 6. 风险与未决项

- **无真机、无模拟器**：本轮 `adb devices` 为空，Media3 PoC 只能做到编译验证，无法提供设备帧率/耗时数据。
- 现有引擎的性能结论来自历史记录（1280×480 / 30 FPS / 30 分钟约 10 分钟），**未在本轮复测**。
- `EncoderSurface` 使用 `GL_NEAREST` 采样，Media3 默认线性过滤可能带来细微视觉差异，需在选型报告中对比。
