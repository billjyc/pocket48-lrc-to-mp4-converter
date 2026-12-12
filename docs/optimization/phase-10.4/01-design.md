# Phase 10.4 · 手机本地视频合成与 MP4 导出 技术设计

版本 v1.2（门禁通过，P1–P4 已接入）。仓库 Android `:app`。依赖 Phase 10.3（视频图层与预览）、Phase 9.2（Media3 生产导出引擎，已完成）。门禁判定见 [03-report.md](03-report.md)：12 项通过、0 项失败、0 项未验证（G6/G9/G11 已在三次修订中补测通过，均带限制说明）；生产接入方案见 [07-integration-plan.md](07-integration-plan.md)，P1–P4 已按该方案落地。本方案只覆盖 10.4 的**本地视频合成与导出**，不含 10.5 长视频压力、11.x AI。

需求：`docs/roadmap/muke-next/requirements/Phase10.4_Local_Composition.md`；共享约束：`docs/roadmap/muke-next/shared/ENGINEERING.md`、`shared/CONTRACT.md`；UI 参考：`docs/roadmap/muke-next/ui/screens/07-export-confirm.png`、`08-export-success.png`。

## 1. 功能需求边界

### 1.1 本期要做

1. 对单个本地直播视频，按 Phase 9 起止区间导出「背景模板 + 视频 + 动态弹幕 + 原始音轨」的 SDR H.264/AAC MP4。
2. 复用 10.3 的图层布局（`videoContentBounds` / `videoRegionBounds` / `danmuSourceUs`）、时间映射（`ExportClip` + CONTRACT.md:10）、样式与 9.1 已验证的弹幕绘制（`CommentRenderer`）。预览与导出使用同一几何与时序规则。
3. 一次视频解码管线（必要前缀解码）→ GPU 合成 → 一次视频编码 → MP4 封装。保留旧纯弹幕模式；导出模式清楚标识「纯弹幕素材」或「完整合成」。
4. 原声默认保留；静音（`videoKeepAudio=false`）与无音轨有明确策略；音频与视频同一源时间段。
5. 非零起点按 PTS 精确解码选帧（`ClippingConfiguration` 微秒级裁剪），不能只 seek 关键帧就宣称精确裁剪。
6. 固化不可变任务快照及素材访问生命周期；沿用现有后台任务、取消/失败清理、MediaStore 保存、真实缩略图、作品详情、分享与剪映兼容流程。输出成功必须可播放，失败不登记残片。

### 1.2 本期不做（硬边界）

- 不引入语音字幕样式、字幕层、AI、视频拼接、转场、滤镜；无需为暂缓的 11.6 预建接口/菜单/数据模型。
- 不把 ASR 字幕烧录到成片；输出保留原声供剪映识别字幕。
- 不做通用多轨编辑器；不做「背景/视频/弹幕」之外的图层类型。
- 不修改 applicationId、签名；不破坏已有模板、草稿、历史作品与纯弹幕模式。
- 长视频压力测试归 10.5，本阶段不宣称达到未实测的性能。

---

## 2. 现状审计结论（证据）

路径前缀 `SRC = app/src/main/java/com/pockt48/lrc_to_cc_video`。

| 关注点 | 现状（路径:行号） | 复用/改动 |
|---|---|---|
| 导出引擎接缝 | `SRC/data/export/engine/ExportEngine.kt`：`encode(file, plan, images, onProgress)` | 保持接口，扩展 `ExportPlan` 携带视频素材 |
| 弹幕绘制 | `SRC/data/export/CommentRenderer.kt`：`draw(canvas, timeUs, TRANSPARENT)`、`drawPrepared` | 直接复用，弹幕 overlay 透明背景 |
| 时间映射 | `SRC/domain/model/ExportRange.kt`：`ExportClip`（`outputPtsUs`/`projectTimeUs`/`previewTimeUs`/`comments`）、`parseExportTimeUs` | 直接复用，不加第二套时间轴 |
| 图层几何 | `SRC/domain/model/VideoLayer.kt`：`videoContentBounds`/`videoRegionBounds`/`danmuSourceUs` | 直接复用（10.3 已建） |
| 样式字段 | `SRC/domain/model/VideoStyle.kt`：`videoRegion`/`videoFitMode`/`videoKeepAudio`/`commentBounds` | 直接复用 |
| 素材模型 | `SRC/domain/model/VideoAsset.kt`：`VideoAssetAccess{Uri,File,Unavailable}`、`VideoMetadata`（durationUs/displayWidth/displayHeight/rotationDegrees/hasAudio/videoMime/audioMime/hdr） | 复用；导出前解析 access 为 Uri/File |

## 3. A1 的两个独立约束

以 Gradle 缓存 1.11.1 sources.jar 为准，参照 [官方 Composition 说明](https://developer.android.com/media/media3/transformer/multi-asset)。TransformerInternal 将 sequenceIndex 传给 VideoSampleExporter.getInput，MultipleInputVideoGraph.registerInput 注册 compositor 输入。DefaultVideoCompositor:143、302–324、357–395 以首个注册流为主，取主 PTS，副流选最近帧，等距取早帧。GL 程序倒序画，合成后处理 compositionEffects。注册时序需要实测，不把 index 当作主流保证。明确返回目标画布 Size。

对照视频在前、背景在前，另测透明 30fps 图片主时钟 + 视频 + 不透明背景，最终 OverlayEffect 画弹幕。视频 setFrameRate 只限上界。最近帧可能提前显示空洞后的内容。**构造顺序已于 10.4.1 冻结**为透明图片时钟 → 视频副流（含 `FrameCache` + `PreviousFrameEffect`）→ 不透明背景 → 顶层 OverlayEffect，G1/G3/G7/G8 联合通过。由于主时钟仍是图片序列，**不再需要 A2 单视频 + 自定义 GPU Effect 方案**：`VideoCompositorSettings` 无副流取帧规则入口的问题通过 item 级 Effect 绕过，无需单视频路径另证补帧时钟。B 原生 MediaCodec/EGL/Muxer 须另批。FFmpeg 只保留 10.2 stream copy，10.3 继续 ExoPlayer。

## 4. 接口和时间

- 显式 `ExportMode`：**有可用视频缺省 `COMPOSITION`、允许切换 `PURE_DANMU`；无视频仅 `PURE_DANMU`**。切换导出模式不删除素材、不修改项目配置、不重置 `videoRegion`/`videoFitMode`、不改变弹幕区域；预览同步反映所选模式。`COMPOSITION` 才显示原声开关。旧草稿缺字段按 `video != null` 回落（有视频→`COMPOSITION`，无视频→`PURE_DANMU`）。正式 UI 先评审 07/08 参考与页面设计。
- 仅接收已核验 SDR AVC、可选 AAC。HDR/HLG/Dolby Vision 提示“暂不支持该动态范围，请使用 SDR H.264 视频”，其他格式拒绝，未知色彩须核实。keep && hasAudio 才用 withAudioAndVideoFrom，否则 withVideoFrom，图片仅视频。允许 AAC 转码，不强制 transmux。
- 旋转后显示尺寸进入 videoRegionBounds 和 videoContentBounds。Fit 居中留背景，Crop 在 item 用 Crop 将 NDC 截到 ±区域尺寸/内容尺寸，再按裁后纹理实际尺寸缩放锚定。拒绝仅靠 anchor 限界。
- [startUs,endUs)，第 n 帧 PTS=floor(n×1000000/30)，项目时间=startUs+PTS。首帧目标为预览时刻有效帧（最大 PTS ≤ start，之前无帧才用区间内首帧），从关键帧前滚解码，按展示顺序比较。`ClippingConfiguration` 若丢失前驱须判失败。音频同区间检查 priming 和尾部。`VideoStyle.timeline` 仅平移一次，保留历史可见行。空洞目标保持上一帧、音频缺失留时长、弹幕继续，严禁压缩时间。

上述规则由 10.4.1 验证的具体机制实现（见 [06](06-aac-and-frame-poc.md)）：视频 item 效果链为 `Crop` → `FrameCache(2)` → `PreviousFrameEffect`。该 Effect 持有前驱与后继纹理，仅在输出 tick 严格早于后继时复制前驱，到达后继即换帧，收到 EOS 后只排空到左闭右开区间末端，并按释放回调限制在途纹理。**视频 item 不得调用 `setFrameRate(30)`**，否则会先删掉取帧所需的 60fps 帧；输出时钟由 30fps 透明图序列承担。`hold` 模式下视频 item 起点前移，非零起点再前移至少 500ms 找前一同步帧预滚（`warm`），两个起点差只在视频 item 内扣除一次；0 起点无预滚空间。API 31+ 需包装 `Codec.DecoderFactory` 覆盖 `getMaxPendingFrameCount() = 1`，否则启动阶段源 PTS 从 0 直接跳至 250ms 造成前几帧重复。

**编码器必须关闭回退**（G6 补测发现，见 [03](03-report.md)）：Media3 `DefaultEncoderFactory` 默认 `enableFallback` 与 `enableFormatFallback` 均为 true，超规格尺寸或不可用 MIME 会被静默降级——实测请求 7680×4320 输出 3840×2160 H.264、请求 `video/av01` 输出 HEVC，且均以成功返回。生产须显式 `setEnableFallback(false)` 与 `setEnableFormatFallback(false)`，否则「仅输出 SDR AVC」与「成片规格来自快照」两个约束都无法保证。

## 5. 生命周期和熔断

任务 ID 锁定版本化文件租约，替换项目另建版本，缓存清理跳过租约。持久读授权按引用计数，无法保证时先暂存。背景、字体、样式、留言固定快照。专用 HandlerThread 创建并串行调用 start/getProgress/cancel 和监听。独立线程记录单调时间、阶段、渲染 PTS 和字节变化，30s 停滞请求取消，5s 未返回隔离。终态互斥，取消先到禁止发布。正常停写后释放租约，校验通过才发布，失败取消清残片。未知写入状态保留租约与 partial，禁止重试和兜底。重启确认旧进程退出后标记中断，核对已发布文件及 pending 记录，再清理和允许从头重试。不可恢复阻塞必须评估独立媒体进程。

## 6. [门禁清单](02-gates.md)

所有正确性问题已关闭（见 [03-report.md](03-report.md) 判定表）。G6/G9/G11 已补测通过，限制条目见 03-report 对应行；接入 P1–P4 已落地，但 §1 的冻结构造仍是唯一允许路径，改动构造顺序或取帧规则须重新走门禁。剩余验证缺口（真机性能中位数、1080p 联合组逐帧复查、P4 真机走查、真实 LRC 与真实模板联合验收）见 [07-integration-plan.md](07-integration-plan.md) §7。

## 7. 后续变更边界（须另行评审）

|现有接缝|通过门禁后另行评审的改动|
|---|---|
|domain/model/ExportPlan、ExportRange|模式、时间范围、素材版本与元数据组成纯 Kotlin 快照。支持导入了视频的 PURE_DANMU，COMPOSITION 缺合法素材直接返回可定位错误|
|data/export/ExportCoordinator、ExportJournal|提交时固定引擎、模式和租约并拒绝重入。旧记录缺模式按 PURE_DANMU 解读，未知值拒绝执行。区分待发布、已发布与中断|
|data/export/engine/Media3ExportEngine|9.2 静态图保持原路径。候选合成实现经独立接缝选择，媒体类型、线程、编码器能力检查、几何转 Media3 类型都留在 Data|
|data/export/ExportService|继续按任务 ID 订阅，进度使用实际输出时间单调推进，封装和验证结束前不报成功。发布前复查取消。失败保留异常原因、阶段和资源状态|
|ui/editor/EditorUiState、EditorViewModel、EditorToolPanels|单一 UiState 派生原声选项可见性和可提交性。先提交页面设计，禁止以导入视频隐式改变用户选择|
|ui/editor/RenderTaskScreen、ui/gallery/ExportResultScreen|保留后台返回、取消、真实缩略图与分享。只登记已校验并成功发布的作品|

### 错误语义

输入损坏、权限失效、格式超范围、编码尺寸或速率不支持、空间不足在可检测的最早阶段拒绝。中途 ENOSPC、编码器退出、封装错误不得留下可见残片。普通失败在确认停写后可按新 ID 重试。取消单独终结。阻塞状态优先保护写入与租约，不能把线程中断或协程超时解释为取消完成。

### 本轮实测后的决策

[门禁报告](03-report.md)记录同一时钟的解码画面和波形。三序列只保留为测试对照。MultipleInputVideoGraph 在本版本直接构造 DefaultVideoCompositor，VideoCompositorSettings 仅暴露输出尺寸及图层设置，无法选择前驱帧。已弃用的 TimestampAdjustment 只映射时间，不增加画面。优先再评估可独立锁定前驱帧的输入适配；如果必须写自定义渲染，先对 A2 做最小验证，明确如何产生无新输入期间的 30Hz 绘制。禁止以改容器帧率、删时间或全局变速掩盖问题。
