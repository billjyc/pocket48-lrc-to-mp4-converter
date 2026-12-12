# Phase 10.3 视频图层与实时预览技术设计

版本 v1（待评审）。仓库 Android `:app`。依赖 Phase 9/9.2 工作台与渲染基础、Phase 10.1 本地视频素材层（已完成）；Phase 10.2 回放下载是素材来源之一，但 10.3 可先用相册素材开发，不阻塞。本方案只覆盖 10.3，不含 10.4 正式合成导出。

需求：`docs/roadmap/muke-next/requirements/Phase10.3_Video_Preview.md`；共享约束：`docs/roadmap/muke-next/shared/ENGINEERING.md`、`docs/roadmap/muke-next/shared/CONTRACT.md`；验收规格：`.trae/specs/design-replay-download-and-video-preview/spec.md`「10.3 技术设计文档」等 Requirement。

## 1. 功能需求边界

### 1.1 本期要做

1. 单视频图层：默认背景 → 单视频 → 弹幕三层叠放；视频区域编辑复用现有 `RegionCanvas` 手势（拖动、缩放、8 把手、框选），支持 Fit（完整显示）与 Crop（保持比例填满）两种适配。
2. 真实视频预览：ExoPlayer 播放本地素材，弹幕沿用 `CommentRenderer` 叠加上层；播放/暂停/seek，异步 seek 最新请求生效；修改样式/文字/区域/偏移不重建播放器。
3. 时间同步：逐字遵守 `CONTRACT.md:10` 映射公式；单一时间轴，复用既有 Time 面板；有视频时默认以视频时长为基准；LRC 提前结束按原规则保留留言，超出视频时提示。
4. 原声开关：默认开启（U6 默认值待确认，按默认开启呈现）；无音轨时禁用并说明；源区间与视频一致。
5. 视频图层字段落在 `VideoStyle`（区域、适配模式、原声开关），使自定义模板可携带；模板不绑定素材 URI/时间偏移/区间，应用模板不清除当前素材。
6. 辅助框：视频区域蓝色、弹幕区域绿色，仅编辑态显示，不导出。
7. 旧模板/旧草稿缺省兼容（新字段缺省 = 全屏 Fit + 原声开启）；纯弹幕模式零回归。
8. 有视频时正式合成导出入口禁用并说明（10.4 完成前）；纯弹幕导出不受影响。

### 1.2 本期不做（硬边界）

- 不实现正式视频合成导出（10.4）；不新增 ASR 字幕图层/区域/控件（Phase 11.6 暂缓）。
- 不做多轨编辑器，不新增第二套时间轴，不新增 `EditorTool` 工具项（在既有 Video/Canvas/Time 面板内扩展）。
- 不冻结末帧、不循环补齐；播放/预览不编码、不每帧读视频 Bitmap。
- 视频内容在区域内的自由平移/缩放为 P1，本期默认不做；编辑视口的双指缩放/平移直接复用 `PictureView`（`TemplateRegionCanvas.kt:37-47`，zoom 1..5）。
- 不修改 applicationId、签名配置；不破坏已有模板、草稿及历史作品；不做无关重构。

## 2. 现状审计结论（证据）

路径前缀 `SRC = app/src/main/java/com/pockt48/lrc_to_cc_video`。

| 关注点 | 现状（路径:行号） | 复用/改动 |
|---|---|---|
| 归一化几何 | `SRC/domain/model/NormalizedRect.kt:6`（init 校验 0..1 与最小边长）、:15 move、:21 resize、:29-32 MIN_SIDE/Default/Full、:34 fromEdges、:43 RegionHandle 8 把手 | 直接复用，视频区域用同一 `NormalizedRect` |
| 像素几何 | 同文件 :48 PictureBounds（fractionX/Y、contains）、:57 transform、:64 project（ceil 左上 floor 右下）、:70 fit、:80 PixelBounds | Fit/Crop 共享函数基于此实现 |
| 区域手势画布 | `SRC/ui/editor/TemplateRegionCanvas.kt:50` TemplateRegionCanvas → :64 RegionCanvas（bitmap 可空、背景可配）；:83-145 手势（双指 zoom 1..5、把手 24.dp、框选）；:146-175 遮罩+双描边+把手绘制 | 视频区域编辑直接复用；纯色先例 `SolidRegionScreen.kt:70-73`（bitmap=null） |
| 预览管线 | `SRC/ui/editor/StudioMonitor.kt:109` MonitorCanvas，:120-125 nativeCanvas 绘制 PreviewFrame；:49 rememberMonitorFrame（snapshotFlow conflate :63）；:72 rememberProjectMonitorFrame（:79 clip.comments） | 弹幕层保留；视频模式时间源改为播放器位置 |
| 预览契约 | `SRC/ui/editor/VideoPreview.kt:34-37` PreviewPainter、:39-41 PreviewFrame；装配 `SRC/MainActivity.kt:89-138` createPreview | 沿用装配层模式新增播放器句柄 |
| 播放时钟 | `SRC/ui/editor/EditorPlayback.kt:19` @Stable 位置容器；:80 RunEditorPlayback 用 withFrameNanos 墙钟推进（:92-99）+ repeatOnLifecycle(STARTED) :90 | 有视频时停用墙钟循环，改读播放器真实位置（见 3.3） |
| 弹幕渲染 | `SRC/data/export/CommentRenderer.kt:27` 类、:82 prepare、:95 draw、:204 TRANSPARENT | 视频模式以透明背景叠加，不改渲染器 |
| 预览/导出共用几何 | `SRC/domain/model/VideoStyle.kt:121` commentBounds；`SRC/data/export/engine/Media3ExportEngine.kt:74-77` 与 MainActivity.createPreview 同源构造 | 视频几何同样做成纯 Kotlin 共享函数，10.4 直接复用 |
| 工作台 | `SRC/ui/editor/EditorWorkspaceScreen.kt:74-79` EditorTool 顺序 Style→Video→Canvas→Time→Output；:81 PanelHeight；:86-101 签名；:170 wide≥700.dp；:172-177 monitorLimit；:186-188 面板内边距 16/16/20.dp、间距 12.dp；:290 WorkspaceMonitor；:309 WorkspaceTransport；:333 EditorTools（:339 heightIn min 60.dp）；:357 PanelHandle（48.dp 高 :362、18.dp 阈值 :372）；testTag :186/:299 | 不新增工具项；Monitor 内叠视频 Surface 层 |
| 设计令牌 | `SRC/ui/theme/WorkspaceTokens.kt:14-22` Spacing、:24-28 Shapes、:30-40 Typography、:42-44 ViewerMatte/Foreground/Secondary、:60 Dark primary=0xFFC9F66C、:62 secondary=0xFF82CFFF、:64 surface | 视频辅助框用 secondary 蓝，弹幕用 primary 绿 |
| 模型 | `SRC/domain/model/VideoStyle.kt:125-131` timeline 应用 offsetMs（clamp≥0，只一次）、:133-134 duration 返回 ms；`CustomVideoTemplate.kt:17-25` 模板只存 style | 视频字段必须加入 VideoStyle 才能被模板携带 |
| 草稿 | `SRC/domain/repository/ProjectDrafts.kt:6-16` ProjectDraft（:15 videoSourceId 为 10.1 新增）、:18-26 接口含 updateVideo/updatePosition | 不改契约，仅持久化增量字段 |
| 区间 | `SRC/domain/model/ExportRange.kt:3` ExportRange、:10 resolve、:22 ExportClip、:36 outputPtsUs（从零起算）、:38 projectTimeUs、:40 previewTimeUs、:46 comments | 时间映射直接基于此，不新增时间轴 |
| 区间冲突 | `SRC/ui/editor/EditorViewModel.kt:668-669` videoRangeConflict 仅查 endUs>videoDurationUs | 扩展为双向（startUs≥videoDurationUs 亦冲突） |
| 素材层（10.1） | `SRC/domain/model/VideoAsset.kt:10` VideoAsset、:21 Access{Uri,File,Unavailable}、:33 VideoMetadata（durationUs/displayWidth/displayHeight/rotationDegrees/hasAudio）、:54 supportedForComposition、:84 displayedSize；`SRC/domain/repository/VideoAssets.kt:6-25`（thumbnail 返回 ByteArray?）；`SRC/ui/editor/VideoAssetPanel.kt:59-106` | 预览输入即 VideoAsset；面板内扩展适配/原声/区域入口 |
| 持久化 | `SRC/data/settings/ProjectDraftStore.kt:91/:194` version=1、:38/:94/:137-141 video 字段、:209-225 encode、:227-247 decode（opt* 缺省）；`CustomTemplateStore.kt:198/:206` version=1、:209-223 encode、:225-247 decode | 增量可选字段，version 保持 1 |
| 依赖 | `gradle/libs.versions.toml:16` media3=1.11.1、:23-25 transformer/effect/common；transformer POM 声明 exoplayer/datasource 依赖（本地缓存 media3-transformer-1.11.1.pom:33/:66 实测） | exoplayer 已在 classpath，显式声明边际体积≈0 |
| 时间面板差异 | Phase 9 现有精确输入：`EditorToolPanels.kt:138-146` TimeTool、:149-168 SyncTool（:163 TimingField 偏移）、`ExportRangeControls.kt:58` 区间控件、:238 EndpointDialog（:248 调用 parseExportTimeUs，定义在 `ExportRange.kt:74`）；TimingField 定义 `CommentTextControls.kt:38`。**±0.1s/1s 步进按钮现状不存在** | 需求要求的 ±0.1s/1s 为既有面板内的小增量控件，非新时间轴（差异已按实际工程制定方案） |

## 3. 核心实现逻辑

### 3.1 图层与几何（纯 Kotlin 共享）

叠放顺序：默认背景（纯色/背景图，现有 Canvas 路径）→ 单视频 Surface → 弹幕 Canvas（透明背景）。

- 新增纯 Kotlin 函数 `videoContentBounds(region: PixelBounds, videoWidthPx, videoHeightPx, mode)`：Fit 取 `scale=min(rw/vw, rh/vh)` 居中（与 `PictureBounds.fit` 同语义，区域内留边露出背景）；Crop 取 `scale=max(...)` 居中填满，超出区域部分由 UI 层剪裁。预览与 10.4 导出共用，禁止各写一套。
- 示例：9:16 视频 Fit 于 1920×1080 全屏区域时宽约 607.5px——仅作示例，不硬编码；一切以 `videoContentBounds` 计算为准。**真实回放素材实测即 540×960（9:16 竖屏）@20fps**（10.2 §2.1），与默认 1280×480 横屏画布组合时 Fit 会左右留背景，属预期呈现。
- 旋转视频按 `VideoAsset.displayedSize`（`VideoAsset.kt:84-85`）取显示宽高；ExoPlayer 默认按容器 rotation 渲染（需真机验证，见 11）。
- 区域编辑：复用 `RegionCanvas(sourceWidth=displayWidth, sourceHeight=displayHeight, bitmap=缩略图或 null, background=ViewerMatte, region=style.videoRegion, ...)`，先例 `SolidRegionScreen.kt:70-73`。缩略图经 `VideoAssets.thumbnail`（ByteArray）解码，仅作编辑底图，不参与播放。
- 辅助框：视频区域蓝（Dark secondary 0xFF82CFFF）、弹幕区域绿（primary 0xFFC9F66C），仅在对应编辑态由 UI 叠加层绘制；不进入 `PreviewFrame.draw`，不进入导出 overlay，**辅助线不导出**。

### 3.2 预览引擎与 Surface 叠放

**依赖论证**：新增显式依赖 `androidx.media3:media3-exoplayer:1.11.1`。用途：本地 MP4 播放、精确 seek、音量控制。体积：exoplayer 及其 datasource/extractor 已作为 transformer 传递依赖在 classpath（POM 实测；本地缓存 AAR 实测 exoplayer 1,703,377 B、datasource 168,578 B、extractor 823,954 B），显式声明边际体积≈0；**不引入 media3-ui/media3-ui-compose**（本地无缓存、体积需实测，作为备选），自管 TextureView 体积最小。许可证 Apache-2.0。10.3 播放本地已 remux 的 MP4，不需要 media3-exoplayer-hls；remux 由 10.2 用 **FFmpeg stream copy** 产出（ADR-0010；MediaExtractor/MediaMuxer 仅作实验对照），因此 10.3 预览输入恒为标准可 seek MP4（含 `faststart`），与 Transformer 无关。包体论证沿用 Phase 9.2 口径：assembleRelease 前后 APK 差值（基线出处 `docs/optimization/phase-9.2/02-implementation-report.md:164-166`，+3,174,436 B），不用 AAR 体积冒充。

**UnstableApi 隔离**：`ExoPlayer`/`ExoPlayer.Builder` 类级 `@UnstableApi` 已实测确认；`PlayerView` 类级注解在 1.11.1 未能精确核实，按「部分成员 Unstable，统一 OptIn 隔离」处理。`@OptIn(UnstableApi::class)`（androidx.annotation.OptIn）只出现在 Data 播放器实现与装配层文件（先例 `Media3ExportEngine.kt:52`），不泄漏到 Domain。对外尽量以稳定接口 `androidx.media3.common.Player` 类型持有。

**叠放方案（U5，需真机验证）**：`Box { 视频层(AndroidView TextureView); MonitorCanvas(弹幕, 透明背景) }`。TextureView 处于常规 View 层级，z-order 由 Compose 绘制顺序决定，弹幕 Canvas 后绘制即叠于视频之上。官方仅间接指引「需要变换/Alpha 混合/非矩形剪裁时用 TextureView」，SurfaceView 独立窗口与 Compose Canvas 叠放的 z-order 可靠性官方未直接论述，故保守选 TextureView（代价：功耗略高）。备选：`media3-ui-compose` 的 `PlayerSurface(SURFACE_TYPE_TEXTURE_VIEW)`（生命周期感知绑定；API 细节需按官方文档核实）。Crop 模式 Surface 布局尺寸 = `videoContentBounds` 结果（可大于区域），用 Compose 剪裁到区域矩形；Fit 模式 Surface 居中于区域。

**播放器持有**：Data 层 `ExoVideoPlayer` 封装 ExoPlayer，主线程单线程访问；`open(access, startUs)` 建 MediaItem 并 prepare，替换素材用同一实例 setMediaItem+prepare，**修改样式/文字/区域/偏移只更新 UI 状态与几何，不重建播放器**。视频帧由解码器直出 Surface，不编码、不每帧读 Bitmap。弹幕层复用 `rememberMonitorFrame`，视频模式背景传 `CommentRenderer.TRANSPARENT`。

### 3.3 时间映射（核心，逐字遵守 CONTRACT.md:10）

> `projectTimeUs = exportStartUs + outputTimeUs`；`danmuSourceUs = projectTimeUs - danmuOffsetUs`。

- 播放器播放源文件，`player.currentPosition` 即源媒体时间 = `projectTimeUs`；`outputTimeUs = projectTimeUs - exportStartUs`（与 `ExportClip.projectTimeUs`，`ExportRange.kt:38` 互逆）。弹幕查表时间 `danmuSourceUs = projectTimeUs - danmuOffsetUs`。
- **偏移只应用一次**：沿用 `VideoStyle.timeline`（`VideoStyle.kt:125-131`，timeMs+offsetMs，clamp≥0）对留言平移一次，渲染器在 `projectTimeUs` 消费平移后时间线；播放器位置映射中不得再次减偏移。正偏移=延后（沿用 Phase 9）。
- 时钟对齐：有视频时停用 `RunEditorPlayback` 墙钟循环（`EditorPlayback.kt:80-102`），新增 UI 层 `RunVideoPlayback`：withFrameNanos 读播放器真实位置写入 `EditorPlayback.position`（同一 MutableLongState 容器，不新增第二套时间轴）；暂停/拖动 → `player.seekTo` → 立即以目标时间 `renderer.prepare` 恢复弹幕上下文。无视频时完全走原墙钟路径（零回归）。
- 异步 seek 最新请求生效：连续 seek 以最后一次为准（ExoPlayer seekTo 覆盖未完成 seek，真机验证）；UI 在 seek 未完成期间显示请求位置，完成后以播放器实际位置为准，避免跳变。
- 时长基准：有视频时默认 `projectDurationUs = videoDurationUs`；用户自定义 `durationMs>0` 仍按 Phase 9 语义优先。LRC 提前结束按原规则保留留言（不截断）；留言超出视频时长沿用 `hasCommentsBeyondDuration`（`EditorUiState.kt:63`）提示。
- 区间越界双向：`videoRangeConflict` 扩展为 `endUs>videoDurationUs` 或 `startUs>=videoDurationUs` 均冲突，横幅提示并阻止播放直至修复。
- 播放到 `exportEndUs` 即暂停（不循环、不冻结末帧补齐）；**不新增第二套时间轴**，时间面板复用 TimeTool/SyncTool/EndpointDialog，±0.1s/1s 步进为面板内新增小控件（现状缺失，见 2 差异行）。
- 原声取与视频相同源区间：同一播放器、同一 seek，无独立音频管线。

### 3.4 原声

- `style.videoKeepAudio: Boolean = true`（U6 默认值待确认，按默认开启呈现并标注）。
- 开关经 `Player.setVolume(1f/0f)` 生效（稳定 API）；`metadata.hasAudio=false` 时开关禁用并显示「素材无音轨」说明。
- 原声不改变时间映射；关闭原声不影响弹幕与视频同步。

### 3.5 模板与旧数据兼容

- `VideoStyle` 新增三字段（缺省 = 全屏 Fit + 原声开启）：`videoRegion: NormalizedRect = Full`、`videoFitMode: VideoFitMode = Fit`、`videoKeepAudio: Boolean = true`。纯弹幕模式不读取这些字段，行为不变。
- 模板只存 style（`CustomVideoTemplate.kt:17-25`），字段落在 VideoStyle 即被模板携带；`CustomTemplateStore` encode/decode 同步增量。模板不绑定素材 URI/时间偏移/区间：URI 在 `ProjectDraft.videoSourceId`（草稿侧），偏移/区间沿用 `ApplyTemplate(keepProjectTiming)` 现有语义保留项目值；应用模板不清除当前素材。
- 旧模板/旧草稿：decode 用 opt* 缺省回退（先例 `ProjectDraftStore.kt:237-240` solidRegion），新字段缺失 → 全屏 Fit + 原声开启；version 保持 1（纯增量可选字段，无迁移）。
- 既有观察（不在本期修复）：`CustomTemplateStore.encode:209-223` 目前未持久化 solidRegion，属历史行为，10.3 不改动。

### 3.6 生命周期与进程重启

- 生命周期感知：ON_STOP 暂停播放器；组件 dispose/ON_DESTROY 释放（DisposableEffect + LifecycleEventObserver）；回前台不自动续播，停在暂停态。
- 进程重启：草稿恢复 `videoSourceId` → `VideoAssets.verify` → 重建播放器并 seek 到 `previewPositionUs`（暂停态）；素材不可用走 7 表降级。播放器状态本身不持久化。

## 4. 模块划分

### 4.1 新增 Domain

- `SRC/domain/model/VideoLayer.kt`：`VideoFitMode` 枚举、`videoContentBounds(...)` 纯几何函数、`danmuSourceUs(projectTimeUs, offsetUs)` 纯映射函数。无 Android/Media3/Compose 依赖。

### 4.2 新增 Data

- `SRC/data/video/ExoVideoPlayer.kt`：ExoPlayer 封装，实现 UI 层 `VideoPlayer` 契约（见 5.2）；`@OptIn(UnstableApi::class)` 隔离于此；主线程访问，IO 不阻塞。

### 4.3 修改 Data

- `SRC/data/settings/ProjectDraftStore.kt`：encode（:209-225）/decode（:227-247）增量 videoRegion/videoFit/videoAudio 可选字段。
- `SRC/data/settings/CustomTemplateStore.kt`：encode（:209-223）/decode（:225-247）同步增量，模板携带视频字段。

### 4.4 修改 Domain

- `SRC/domain/model/VideoStyle.kt`：新增三字段（缺省兼容）；commentBounds/timeline/duration 不改。
- `ProjectDrafts`/`VideoAssets`/`ExportRange` 契约不改。

### 4.5 修改 UI

- `SRC/ui/editor/VideoPlayer.kt`（新增）：`VideoPlayer` 句柄接口 + `VideoPlayerStatus`（UI 层契约，先例 PreviewPainter）。
- `SRC/ui/editor/StudioMonitor.kt`：MonitorCanvas 支持透明背景弹幕层；新增视频模式帧源（播放器位置驱动）。
- `SRC/ui/editor/EditorPlayback.kt`：新增视频模式时钟桥接 `RunVideoPlayback`；墙钟循环在有视频时停用。
- `SRC/ui/editor/EditorWorkspaceScreen.kt`：WorkspaceMonitor（:290）内 Box 叠视频 Surface 层；签名新增播放器工厂参数（装配层注入，无视频为 null）。
- `SRC/ui/editor/VideoAssetPanel.kt`：扩展 Fit/Crop 选择、原声开关（无音轨禁用）、区域编辑入口。
- `SRC/ui/editor/VideoRegionScreen.kt`（新增）：复用 RegionCanvas 的视频区域编辑页（先例 SolidRegionScreen）。
- `SRC/ui/editor/EditorToolPanels.kt`：TimeTool/SyncTool/EndpointDialog 内新增 ±0.1s/1s 步进小控件。
- `SRC/ui/editor/EditorUiState.kt`、`EditorViewModel.kt`：新增状态/事件（见 5.3）；durationUs 视频基准；videoRangeConflict 双向。
- `SRC/MainActivity.kt`：装配 ExoVideoPlayer 工厂（Hilt 注入 Application）；`res/values/strings.xml` 新增文案。
- 辅助框叠加层（编辑态蓝/绿框）随 VideoRegionScreen/Canvas 面板实现。

### 4.6 测试

- 新增 `VideoLayerTest`（几何+映射）、`VideoRangeConflictTest`（双向）、持久化兼容测试；仪器化播放器生命周期/seek 测试；真机回归（见 9）。

## 5. 接口定义

### 5.1 Domain 模型（规划新增，尚未实现）

```kotlin
// domain/model/VideoLayer.kt（纯 Kotlin）
enum class VideoFitMode { Fit, Crop }

/** 视频内容在输出像素坐标中的矩形；Fit 居中留边，Crop 居中填满（超出区域由上层剪裁）。 */
fun videoContentBounds(
    region: PixelBounds, videoWidthPx: Int, videoHeightPx: Int, mode: VideoFitMode,
): PictureBounds

/** CONTRACT.md:10：danmuSourceUs = projectTimeUs - danmuOffsetUs（偏移只应用一次）。 */
fun danmuSourceUs(projectTimeUs: Long, danmuOffsetUs: Long): Long

// VideoStyle 增量字段（缺省 = 全屏 Fit + 原声开启）
val videoRegion: NormalizedRect = NormalizedRect.Full
val videoFitMode: VideoFitMode = VideoFitMode.Fit
val videoKeepAudio: Boolean = true
```

### 5.2 契约（规划新增，尚未实现）

```kotlin
// ui/editor/VideoPlayer.kt（UI 层契约，允许 Android Surface；先例 VideoPreview.kt:34-41）
interface VideoPlayer {
    val positionUs: StateFlow<Long>          // 源媒体时间 = projectTimeUs
    val status: StateFlow<VideoPlayerStatus>
    fun attach(surface: Surface)
    fun open(access: VideoAssetAccess, startUs: Long)  // 替换素材同实例重建 MediaItem
    fun play()
    fun pause()
    fun seek(projectTimeUs: Long)            // 最新请求生效
    fun setKeepAudio(enabled: Boolean)
    fun release()
}
enum class VideoPlayerStatus { Idle, Preparing, Ready, Playing, Paused, Ended, Error }
// Data 实现 data/video/ExoVideoPlayer.kt：@OptIn(UnstableApi::class)，
// 内部以 androidx.media3.common.Player 稳定接口持有；装配层 MainActivity 提供工厂。
```

### 5.3 UI 状态与事件（规划新增，尚未实现）

```kotlin
// EditorUiState 增量
val videoPlayerStatus: VideoPlayerStatus = VideoPlayerStatus.Idle
val videoPlayerError: String? = null
val videoSeekRequestUs: Long? = null  // 异步 seek 期间的乐观位置；收敛后 null（最新请求生效）
// durationUs：有可用视频时默认 videoDurationUs（durationMs>0 自定义仍优先）
// videoRangeConflict：双向越界（EditorViewModel.kt:668 扩展）
// compositionExportEnabled：派生属性，video != null 时为 false（10.4 交付前）；纯弹幕导出不受影响

// EditorUiEvent 增量（持久化样式变更走 ViewModel；播放控制沿用 EditorPlayback 本地模式）
data class VideoRegionChanged(val region: NormalizedRect) : EditorUiEvent
data class VideoFitModeChanged(val mode: VideoFitMode) : EditorUiEvent
data class VideoKeepAudioChanged(val enabled: Boolean) : EditorUiEvent
```

## 6. 数据结构与持久化

`project.json` 与模板 JSON 的 style 对象增量（均可选，version 保持 1）：

```json
{ "videoRegion": { "left": 0.0, "top": 0.0, "right": 1.0, "bottom": 1.0 },
  "videoFit": "Fit", "videoAudio": true }
```

- decode：`optJSONObject("videoRegion")` → `NormalizedRect.fromEdges` ?: Full；`optString("videoFit")` → 枚举 ?: Fit；`optBoolean("videoAudio", true)`。旧记录无字段 → 缺省，纯弹幕模式不受影响。
- 素材 URI 仍只在 `ProjectDraft.videoSourceId`（10.1），模板不存 URI/偏移/区间；播放器状态不持久化，位置沿用 `previewPositionUs`。
- 不新增文件/目录结构；草稿与导出配置隔离不变。

## 7. 异常处理方案

| 场景 | 检测点 | 处理 |
|---|---|---|
| 素材文件缺失 | VideoAssets.verify → Unavailable | 释放播放器；监视器回退背景+弹幕（模拟时钟）；面板显示重新授权/移除（VideoAssetPanel.kt:85-100 既有） |
| 权限丢失 | open/读取 SecurityException | 同上；走 10.1 persistable 重新授权流程，不静默吞异常 |
| 不支持编码 | supportedForComposition=false（VideoAsset.kt:54） | 预览仍可播放（解码能力≠合成能力）；格式警示（VideoAssetPanel.kt:102 既有）；合成入口禁用 |
| 无音轨 | metadata.hasAudio=false | 原声开关禁用+「素材无音轨」说明；setVolume(0f) |
| 区间越界（双向） | endUs>videoDurationUs 或 startUs≥videoDurationUs | videoRangeConflict 横幅；阻止播放直至修复；不截断素材 |
| seek 失败/播放错误 | PlaybackException → status=Error | videoPlayerError 显示原因+重试（重新 prepare）；弹幕层保持最后上下文 |
| 播放器初始化失败 | 解码器不可用/构建异常 | Error 状态+明确错误；降级模拟时钟纯弹幕预览（显式提示，非静默） |
| 进程重启 | 草稿恢复 + verify | 重建播放器，seek 至 previewPositionUs 暂停态；不自动续播 |
| 导出能力未完成 | 有视频且 10.4 未交付 | OutputTool 合成入口禁用+说明文案；纯弹幕导出正常 |
| 退后台/页面退出 | ON_STOP / dispose | 暂停；dispose 释放；不误取消需继续的后台任务（ENGINEERING 约束） |

## 8. 兼容性约束

- **纯弹幕模式零回归**：无视频时完全走现有 Canvas + EditorPlayback 墙钟路径，新字段不参与渲染；既有单测与 332 条样例断言不改动。
- 旧模板/旧草稿：opt* 缺省回退，version 保持 1；不破坏已保存配置与历史作品。
- minSdk 28 / targetSdk 37：TextureView、ExoPlayer 均满足；前台/权限要求沿用 10.1。
- Domain 层不含 Android/Media3/Compose 依赖；UnstableApi OptIn 仅在 Data/装配层，不泄漏到 Domain。
- 不修改 applicationId、签名；不替换生产渲染引擎（弹幕仍 CommentRenderer，导出仍 Media3 管线）。
- 新增依赖仅 media3-exoplayer 显式声明（边际体积≈0），须以 assembleRelease 差值实测复核。

## 9. 测试方案

### 9.1 JVM 单测

- `VideoLayerTest`：Fit/Crop 居中与比例（含 9:16@1920×1080≈607.5px 示例断言）、区域边界、最小区域、旋转显示宽高输入、与 PictureBounds.project 取整一致。
- 时间映射：12:30–18:00 区间内 12:40 留言（offset=0）对应输出 00:10；正偏移延后；偏移只应用一次（timeline 平移后不得二次减偏移）；`danmuSourceUs` 公式逐字断言。
- `videoRangeConflict` 双向越界、无视频 null 透传；durationUs 视频基准与 durationMs 优先。
- 持久化：旧 JSON（无新字段）decode 缺省 = 全屏 Fit+原声开启；新字段 round-trip；模板携带视频字段、应用模板不清素材（ViewModel Fake 测试）。

### 9.2 仪器化与真机

- 仪器化：ExoVideoPlayer open/play/pause/seek/release 生命周期；连续 seek 最新生效；setVolume；ON_STOP 暂停。
- 真机（U5 关键）：TextureView 上叠 Compose Canvas 的 z-order 与弹幕可见性；Crop 剪裁；真实视频+LRC 核对 `projectTimeUs/danmuSourceUs` 同步；暂停/拖动后弹幕上下文立即恢复。
- 真机回归：退后台/回前台、进程死亡恢复、撤销权限、替换/移除素材、无音轨禁用、纯弹幕模式全流程零回归；旋转视频渲染方向。
- 体积：assembleRelease 前后 APK 差值（沿用 9.2 口径），记录 media3-exoplayer 显式声明增量；若改用 media3-ui-compose 备选须另行实测。

## 10. 已确认的决策

1. **新增 media3-exoplayer + Surface 分层**：视频走独立 Surface，弹幕沿用现有 CommentRenderer 叠加上层；与 Phase 9.2 统一到 Media3 的技术栈一致（负责人本轮选定）。
2. **交付组织**：10.3 与 10.4 两阶段各自独立目录（负责人本轮选定）。

其余技术选型（TextureView 保守方案、自管 Surface 不引 media3-ui、VideoStyle 平铺三字段、version 保持 1）为本文档提案，待评审确认。

## 11. 风险与未验证项

- **U5 Surface 叠放 z-order**：SurfaceView 与 Compose Canvas 叠放可靠性官方未直接论述；TextureView 保守方案需真机验证（含 Crop 剪裁、全屏切换）。
- **U6 原声默认值**：按默认开启呈现，待负责人确认。
- **media3-ui / media3-ui-compose 体积**：本地无缓存，未实测；若启用备选须 assembleRelease 差值实测。
- **PlayerView 类级 UnstableApi 注解**：1.11.1 未能精确核实，按统一 OptIn 隔离处理。
- **media3-ui-compose PlayerSurface/ContentFrame API 细节**：需按官方文档核实后再启用备选。
- **ExoPlayer 旋转渲染与 VFR seek 精度**：默认按容器 rotation 渲染的行为与变帧率素材位置精度需真机验证。
- **时钟对齐取舍**：选定播放器位置驱动（真实时钟），EditorPlayback 保留为状态容器；墙钟与播放器时钟切换边界的抖动需真机观察。
- **需求差异**：±0.1s/1s 步进在 Phase 9 组件中不存在（现仅精确输入+拖拽），按既有面板内小增量实施，已报告。
- seekTo 覆盖未完成 seek 的语义按官方 Player 契约理解，需真机验证最新请求生效。
- **真实素材形态（已核实，非风险项但影响呈现）**：10.2 实测两条回放均为 **H.264 540×960 竖屏 @20fps + AAC-LC 44.1kHz**（10.2 §2.1）。默认画布 1280×480 横屏、30fps 导出，故真实素材在 Fit 下左右留背景（区域宽约为区域高的 0.56 倍），Crop 下裁掉上下大半；预览与导出均按 20fps 源在 30fps 时间轴上重采样，需真机核对运动平滑度。设计不以该分辨率硬编码，一切按 `videoContentBounds` 计算。
- **源素材内容空洞**：真实回放存在中途缺失段（样本 B 约 4 s，音画位置一致，10.2 §2.1），表现为该时段画面定格。属客观缺失，预览/导出均不裁剪、不重排时间轴，UI 不额外告警。
- **10.2 remux 路线（已实测，交叉引用）**：Transformer 对真实回放拼接 TS 的 transmux 长时卡死（10.2 §11 U4），10.2 的生产 remux 因此改为 **FFmpeg stream copy**（ADR-0010），产物为标准可 seek MP4 且已 `+faststart`。对 10.3 的约束：① 预览输入必须是该已校验的 MP4，不直接播放 TS 或 `.partial`；② remux 未完成前不得把素材标记为可预览；③ 内容空洞（样本 B 约 4 s）在预览中表现为该时段定格，不裁剪不重排，LRC 时间轴按墙钟对齐；④ 10.3 不承担任何 remux/转码职责，也不依赖 FFmpeg。相册素材（MP4）直接播放，不受影响。

## 12. 实施步骤

1. Domain：VideoLayer.kt（VideoFitMode/几何/映射）+ VideoStyle 三字段 + JVM 单测。
2. 持久化：ProjectDraftStore/CustomTemplateStore 增量字段 + 旧数据兼容测试。
3. Data：ExoVideoPlayer 封装 + Hilt 装配 + 仪器化生命周期/seek 测试。
4. UI：VideoPlayer 契约、Monitor 叠层、RunVideoPlayback 桥接、VideoAssetPanel 扩展、VideoRegionScreen、±0.1s/1s 步进、双向冲突与文案。
5. 真机验证：U5 z-order、同步、生命周期、权限、纯弹幕回归；assembleRelease 体积差值记录。
6. 评审 U6 与备选方案取舍后冻结设计，进入实施验收（spec「10.3 技术设计文档」Scenario）。
