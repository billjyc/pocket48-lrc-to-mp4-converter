# Phase 10.2 · 口袋48直播视频手机下载 — 设计方案

版本：v2（待评审）。仓库：Android `:app`。依赖 Phase 10.1（已完成，素材层已就位）。本方案只覆盖 10.2 的**回放解析、手机下载与 remux 登记**，不实现视频图层/预览（10.3）、合成/编码（10.4）、音频提取/OSS/AI（11.x）。

> **v2 变更（负责人指令）**：创作入口改为**粘贴口袋48录播分享链接**，不再直接粘贴 LRC 链接。链接粘贴与解析发生在**创作首页（ImportScreen）的导入弹层**；解析成功并获取 LRC 后进入编辑页，**视频 Tab 自动加载录播信息**（标题/封面/主播/直播时间/清晰度/下载状态），用户无需在编辑页再次粘贴链接。相册导入保留为并列入口。
> **v2.1 变更（负责人指令）**：新建任务不提供本地文件导入（弹层移除「从文件导入」）；弹幕 LRC 随解析一起下载到本地，建项即弹幕就绪。最近项目与旧草稿（含纯 LRC 项目）仍可打开。

路径约定：`SRC = app/src/main/java/com/pockt48/lrc_to_cc_video`；后端 `BE = /Users/xli62/PycharmProjects/pocket48-summarizer/src/pocket48_summarizer`（本次不改动）。

---

## 1. 功能需求边界

### 1.1 本期要做

1. **创作首页**粘贴录播分享链接（两种形态均支持：`https://h5.48.cn/2019appshare/memberLiveShare/?id=<liveId>` 与 `…/memberLiveShare/index.html?id=<liveId>`）→ `liveId` 校验 → `getLiveOne` → 消费回放元数据（标题/直播时间/用户名/封面/回放 ID）与媒体地址 `playStreamPath`；同一响应复用现有链路随解析一起下载弹幕 LRC，建项即弹幕就绪，建立项目后进入编辑页。**编辑页视频 Tab 自动呈现录播信息卡**，不再要求用户手动粘贴链接解析。
2. 清晰度呈现：支持「单值」与「列表」两种形态（U3 未验证是否真有多清晰度）。
3. 下载前确认卡：预估大小（可为未知）、磁盘预检、Wi-Fi 优先提示；用户确认后才开始。
4. 前台服务下载：普通 MP4 流式落盘（Range/ETag 续传按实际协议能力）；HLS 自行下载分片到私有目录，有限并发。
5. 本地**无重编码 remux** 为可 seek 的标准 MP4（主路线 A2，见 §3.4），完成后真实校验。
6. 校验通过后走 10.1 登记：`sourceId = replay ID + 版本`（CONTRACT.md:12），`access = File`，进入统一素材库供 10.1/10.3/11.2 使用。
7. 真实进度（已下载字节；总量未知不伪造百分比）、暂停/取消、失败重试、进程重启后标记中断并允许手动续传/重试。
8. 平台或权限不支持下载时明确降级到相册导入（10.1 已有入口）。
9. 创作入口的 URL 输入**只接受录播分享链接**；**新建任务入口不再提供本地文件导入**（弹层「从文件导入」移除）；最近项目与旧草稿（含纯 LRC 项目）仍可打开；`LrcSource.fetch`、`Pocket48Replay.danmakuUrl` 能力保留。弹幕随解析一起下载落盘，建项即弹幕就绪（见 §8）。

### 1.2 本期不做（硬边界）

- 视频二进制不经腾讯云服务器、不上传 OSS；服务器不代理媒体分片。
- 不绕过 DRM、付费、授权或访问限制；只下载平台公开允许访问的回放（`review == true`）。
- 不调用 FFmpeg（手机与服务器均不）；不做通用视频下载器（仅口袋48回放与经样本验证的类型）。
- 不扩大到 10.3/10.4/11.x；不新增 ASR 字幕相关任何能力。
- 不新增后端 endpoint（决策 2）；不改 `applicationId`、签名、既有模板/草稿/历史作品。
- 不新增第三方运行时依赖（Media3 transformer/common 已有，OkHttp 已有）；不做重编码转码（确需转换须另行说明成本并获批准）。
- 不承诺系统强杀后任务自动继续（ENGINEERING.md:13）。

---

## 2. 现状审计结论（证据）

| 关注点 | 现状（已 Read 核对） | 复用/改动 |
|---|---|---|
| OkHttp | 4.12.0 硬编码 `app/build.gradle.kts:51`（不在 catalog）；单例 `SRC/di/EditorModule.kt:68-72` 仅 `callTimeout(30s)` | 大文件下载**不能沿用**该 callTimeout；新增 `@Named("download")` client（`newBuilder()` 派生，`callTimeout(0)` + 连接/读超时） |
| 协程桥接 | `SRC/data/lrc/LrcSource.kt:66-85` `readResponse`：`suspendCancellableCoroutine + enqueue + invokeOnCancellation{cancel()}`；:34-64 `fetchFile` 有 FilterInputStream 进度与周期性取消检查 | 复用该桥接模式于分片/MP4 下载；全仓库无 Range/断点续传/流式媒体落盘实现，均为新增 |
| 回放解析 | `SRC/data/lrc/Pocket48Replay.kt`：:20-31 `liveId` 仅接受 `h5.48.cn/2019appshare/memberLiveShare`（:21 路径全等校验，**`index.html` 形态现被拒绝，需扩展**）、id `[0-9]{6,30}`；:33-42 `lookupRequest` POST getLiveOne；:44-72 `danmakuUrl` 校验 success/status==200、liveId 一致、review==true，host 限 :18 `{source.48.cn, source3.48.cn}`；:15 响应上限 256KB | 复用 `liveId`/`lookupRequest`/校验骨架；**当前未消费任何视频流字段**，新增 `playStreamPath` 等解析与媒体 host 白名单 |
| 后端字段参考 | `BE/clients/pocket48.py:31-41` `PocketLiveContent`：`liveId/review/playStreamPath/msgFilePath/coverPath/title/ctime`(毫秒字符串)/`user{userId,userName}`；`BE/security.py:16` `MEDIA_HOSTS={"idol-vod.48.cn"}`；`BE/media/hls.py:94-107` 只取首个 variant（≤2层）、:117-122 要求 `#EXT-X-ENDLIST`、:141-147 分片 urljoin+host 白名单、:59-64 拒绝重定向，无签名/过期处理 | Android 现有 danmakuHosts 不含 `idol-vod.48.cn`，需**新增媒体 host 校验**；后端无 `/replays/resolve`（CONTRACT.md:29「如需」），本次不建 |
| 10.1 素材模型 | `SRC/domain/model/VideoAsset.kt`：:10-18 `VideoAsset(id,fingerprint,access,metadata,version)`；:21-30 `VideoAssetAccess{Uri,File,Unavailable}`；:33-62 `VideoMetadata`（:54-56 `supportedForComposition`）；:65-81 `VideoFingerprint.of` SHA-256 前 32hex | 全部复用，不改结构 |
| 10.1 素材契约 | `SRC/domain/repository/VideoAssets.kt:6-25` import/reauthorize/verify/remove/thumbnail；:27-33 `ImportVideoProgress{Inspecting,Copying}` | 新增下载登记入口与 `Downloading/Remuxing` 进度类型（§5.2） |
| 落盘模式 | `SRC/data/video/VideoAssetFiles.kt`：:26-31 副本/缩略图目录；:37-81 `copy`：磁盘预检（expected+256MB，:47/:151）→ `.partial` 流式写 + `ensureActive` + `fd.sync` → 原子 rename → 失败/取消清理；:83-98 writeThumbnail；:120-122 删除 | 复用整套模式于下载/remux 落盘；256MB 余量对「分片+remux 双份」可能不足（U7） |
| 元数据/登记 | `SRC/data/video/VideoMetadataReader.kt:26` `read(uri)`；`SRC/data/video/VideoAssetStore.kt:41-42` AtomicFile `video-assets/assets.json`(:41) + Mutex(:42)；encode :242-269 / decode :271-301（已支持 `file` access）；DI `EditorModule.kt:60-61` | 复用；`Uri.fromFile` 即可读私有 MP4 元数据，登记表 JSON 结构不变 |
| 导出任务宿主 | `SRC/data/export/ExportCoordinator.kt`：:55-69 `restore`（journal 恢复）、:71-110 `submit`（Mutex 单任务、journal 快照、拒绝重复）、:185-193 进度单调；`ExportService.kt`：:72-78 FGS 类型（35+ mediaProcessing / 29+ dataSync）、:90-117 ATOMIC job + NonCancellable 收尾、:126-130 取消、:132-139 `onTimeout`、:63 `START_NOT_STICKY` | 下载任务**镜像该机制**新建 Coordinator/Service/Journal，不改导出代码 |
| FGS 权限 | `app/src/main/AndroidManifest.xml:5-9` INTERNET/FOREGROUND_SERVICE/DATA_SYNC/MEDIA_PROCESSING/POST_NOTIFICATIONS 已声明；:38 导出服务 `dataSync|mediaProcessing` | 下载服务用 `dataSync`，权限已有；Wi-Fi 检测需 `ACCESS_NETWORK_STATE`（现无，实施期新增，普通权限） |
| Media3 | `gradle/libs.versions.toml:16` media3=1.11.1；transformer/effect/common 已引入（`app/build.gradle.kts:63-65`）；`SRC/data/export/engine/Media3ExportEngine.kt:115-117` 主线程 Builder、:124-132 静态图输入 `getProgress` 恒 100 已改用真实渲染位置、:143-153 取消清理、:177-180 线程约束注释 | remux 复用 Transformer 与既有主线程/取消/清理经验；**进度不依赖 `getProgress`** |
| 创作入口 | `SRC/ui/editor/ImportScreen.kt`：`StartCreationButton` :283-303 打开 `ModalBottomSheet`（:232-278「导入留言」）；`addressField` :356-379 现为 **LRC URL 输入**（`AddressChanged`/`ResolveAddress`）；「从文件导入」:259-266；`EditorScreen.kt:382-395` 装配，`onEdit` 进入 `WorkspacePage.Style` | **弹层 URL 输入改为录播分享链接**；解析+弹幕 LRC 下载成功后建立项目进入编辑页并落在视频 Tab；「从文件导入」入口（:259-266）移除；最近项目保留 |
| 草稿模型 | `SRC/domain/repository/ProjectDrafts.kt:6-16` `ProjectDraft`（`videoSourceId` :15）；无回放引用字段 | 规划新增 `replay` 引用（liveId + 分享链接），最近项目恢复时按需重新 resolve 刷新录播信息（§6） |
| UI | `SRC/ui/editor/EditorUiState.kt:27-32` video 字段、:92 `VideoPick`、:115-120 视频事件；`EditorWorkspaceScreen.kt:74-79` `EditorTool` Style→Video→Canvas→Time→Output；`SRC/ui/editor/VideoAssetPanel.kt:59` `VideoAssetPanel` 素材面板 | 录播信息卡（自动加载）与下载确认/任务卡放 **既有 Video 面板（VideoAssetPanel）内**，不新增工具项；链接输入只在创作首页弹层 |
| SDK | `app/build.gradle.kts:16-17` minSdk 28 / targetSdk 37 | 遵守 dataSync 时限与通知权限现状 |

Media3 官方已核实事实（设计前提，不得推翻）：Transformer 只承诺「远程渐进式流（MP4 等）」输入，**未声明支持 HLS/DASH**；transmux 为自动行为、无开关 API，输出 MIME 用 `Transformer.Builder.setVideoMimeType/setAudioMimeType`；`EditedMediaItem.Builder` 公开方法仅 build/setDurationUs/setEffects/setFlattenForSlowMotion/setFrameRate/setRemoveAudio/setRemoveVideo/setSpeed×2，**不存在任何 transmux 开关方法，禁止臆造**；`setMuxerFactory(Muxer.Factory)` 存在，默认 `DefaultMuxer.Factory` → `InAppMp4Muxer`（标准 MP4）；`setMaxDelayBetweenMuxerSamplesMs(C.TIME_UNSET)` 可移除远程输入缓冲超时；`getProgress` 状态 0/1/2/3，网络流输入下可靠性无官方承诺；`Transformer` 类级 `@UnstableApi`，用 `@OptIn(UnstableApi::class)`（androidx.annotation.OptIn）隔离；创建/start/addListener/cancel 必须在主线程。

## 3. 核心实现逻辑

### 3.1 端到端链路（标注复用/新增）

```text
【阶段一：创作首页 ImportScreen 导入弹层】
粘贴录播分享链接(两种形态：/?id=… 与 /index.html?id=…)
  → liveId 校验(复用 Pocket48Replay.liveId :20-31；/?id= 形态已支持，
    index.html?id= 形态现被 :21 路径全等校验拒绝，需小幅扩展，见 §4.3)
  → getLiveOne(复用 lookupRequest :33-42；同一响应，决策 2)
  → 解析回放信息(新增 replayInfo()：字段消费清单见下表)
  → 媒体地址校验(新增 mediaHosts={idol-vod.48.cn}，HTTPS/443/无凭据，参照 :66-68 骨架)
  → 弹幕下载(随解析一起：复用 danmakuUrl :44-72 + LrcSource.fetchFile :34-64，LRC 落盘本地)
  → 建立项目(携带 ReplayInfo 与 replay 引用) → 进入编辑页，落在视频 Tab
  （解析失败：弹层内错误提示 + 重试，见 §7；无本地导入降级）

【阶段二：编辑页视频 Tab（VideoAssetPanel）——自动加载，无需再粘贴链接】
录播信息卡(自动呈现：封面/标题/主播/直播时间/清晰度选择；U3 单值/列表两形态)
  → 下载前确认(新增：预估大小/磁盘预检/Wi-Fi 优先)
  → 用户确认 → DownloadService 前台任务(新增，镜像 ExportService)
  → MP4 流式下载 或 HLS 分片下载(新增)
  → 本地无重编码 remux 为可 seek MP4(新增，A2)
  → 完成后校验(新增，§3.7)
  → VideoMetadataReader.read + VideoAssetStore 登记(复用，access=File)
  → 素材卡展示(复用 VideoAssetPanel)
并列入口：相册导入(10.1 既有，不依赖回放链接)
```

录播信息的携带与刷新：`ReplayInfo` 随项目进入 `EditorUiState.replayInfo`；`ProjectDraft` 规划新增 `replay` 引用（liveId + 分享链接，§6）。打开最近项目/进程恢复时若 `replay != null` 且尚无已登记素材，**按需重新 resolve** 刷新信息卡（签名 URL 可能过期，U2）；刷新失败不阻断编辑，信息卡显示「刷新失败，重试」并保留相册导入。

`getLiveOne` 字段消费清单：

| 字段 | 现状 | 10.2 用途 |
|---|---|---|
| `success/status/content.liveId/content.review` | 已消费（Pocket48Replay.kt:55-61） | 复用同一校验 |
| `msgFilePath` | 已消费（:63-71） | 复用下载弹幕 LRC（随解析一起） |
| `playStreamPath` | **未消费** | 新增：媒体地址（推断为 HLS，U1 待真实响应核对） |
| `title` / `ctime`(毫秒字符串) / `user.userName` / `coverPath` | 未消费 | 新增：确认卡标题/直播时间/主播/封面；`displayName = "<title>_<userName>"`；ctime 仅展示，不参与时间轴 |

### 3.2 下载引擎（新增 `data/replay/`）

- 专用 client：`httpClient.newBuilder().callTimeout(0).connectTimeout(15s).readTimeout(30s).followRedirects(false).build()`，`@Named("download")` 提供；LRC/解析仍用现有 client，互不影响。
- **普通 MP4**：GET 流式写 `.partial`（复用 VideoAssetFiles 模式）；响应支持 `Accept-Ranges` 且 ETag/Last-Modified 一致时用 `Range: bytes=<已下载>-` 续传并校验 206 与 Content-Range；资源已变（ETag 不同/200 全量）则丢弃重下，不错误拼接。
- **HLS**：解析 playlist（`#EXTM3U` 头、`#EXT-X-ENDLIST` 必须存在=完整 VOD、`#EXTINF` 时长、`#EXT-X-MAP` init 片段、`#EXT-X-KEY`、`#EXT-X-DISCONTINUITY`、`#EXT-X-STREAM-INF` variant）；分片 URL urljoin + host 白名单 + HTTPS；拒绝重定向（对齐 BE/media/hls.py:59-64）。有限并发（默认 2，可配上限 3）逐分片下载为独立原子文件 `seg-NNNNN`，单分片失败指数退避重试 ≤3 次。
- **P0 拒绝形态**（明确报错并降级相册导入，不静默处理）：`#EXT-X-KEY`（AES-128 等加密）、`#EXT-X-DISCONTINUITY`、`#EXT-X-MEDIA` 分离音视频轨、非 `#EXT-X-ENDLIST` 直播流。是否存在这些形态需真实样本验证（U1）。
- 预估大小：MP4 用 Content-Length（HEAD 或首个 GET）；HLS 用 `Σ EXTINF × variant BANDWIDTH / 8` 标注「估算」；无 BANDWIDTH 则总量未知。不把估算值当校验依据。
- 安全：完整签名 URL 不写日志（U2），日志只记 host+path 摘要；TLS 仅 HTTPS。

### 3.3 任务宿主与状态机（镜像导出，不另造机制）

- `DownloadCoordinator`（@Singleton，Mutex 单任务）+ `DownloadService`（@AndroidEntryPoint）+ `DownloadJournal`（AtomicFile），机制对照 `ExportCoordinator.kt:55-110` 与 `ExportService.kt:59-139`：提交时写 journal 快照（任务 ID、replayId、版本、variant、预估字节）；重复提交拒绝并提示；`START_NOT_STICKY`；取消经通知 action / UI 事件 → `job.cancel()`，`NonCancellable` 收尾清理**仅本任务**临时文件。
- FGS 类型 `dataSync`（权限 Manifest:7 已有）；targetSdk 37 下 dataSync 有系统运行时限（Android 15+ 约 6 小时/24h，具体按版本行为**需真机验证**），`onTimeout` 参照 ExportService.kt:132-139 把任务转「中断可续传」而非失败丢数据。
- 状态机：`Queued → Downloading → Remuxing → Verifying → Completed`；分支 `Paused`（用户暂停/断网自动暂停）、`Failed(code, retryable)`、`Cancelled`、`Interrupted`（进程死亡/超时）。
- 进程重启：`restore()` 读 journal；`Downloading/Paused` 记录转 `Interrupted`，已落盘且大小校验通过的**整分片**保留，用户点「继续」后跳过已完成分片续传（MP4 按 Range 能力续传或重下）；`Remuxing/Verifying` 中断则删除半成品产物、保留分片，从 remux 重跑。**不承诺强杀后自动继续**（ENGINEERING.md:13）。
- Wi-Fi 优先：非 Wi-Fi 时确认卡显式提示流量风险，用户可坚持继续；下载中断网自动转 Paused 并保留进度。

### 3.4 remux 子路线对比（P0 = A2）

| | A1：Transformer 直接消费 HLS MediaItem | A2：自行下载分片 → 本地拼装 → remux（**推荐 P0**） |
|---|---|---|
| 做法 | `MediaItem.fromUri(m3u8)` 交给 Transformer 输出 MP4 | 分片落盘 → 拼成 Transformer 可读的本地单文件 → transmux |
| 官方支持 | **未承诺** HLS/DASH 输入（仅渐进式流），可行性未核实（U4） | 输入是本地文件；transmux 自动行为已核实 |
| 进度/续传 | 依赖 Media3 内部缓存，字节进度与分片续传不可控 | 自分片原子落盘，真实字节、可续传、可校验 |
| 结论 | 仅列为**待 PoC 的可选优化**；升级条件：真实 m3u8 样本 PoC 成功且进度/取消/过期行为可控 | P0 主路线（决策 1） |

A2 关键细节——「分片如何变成 Transformer 可读输入」（**全部需真实样本验证，不得臆断分片形态**）：

1. **TS 分片形态**：MPEG-TS 为 188 字节自同步包流；仅当各分片 PID/编码参数连续、无 DISCONTINUITY、无加密时，按序字节拼接为单个 `.ts` 才是合法输入。拼接前校验每分片首字节 0x47 同步与包对齐；`MediaItem.fromUri(file://…ts)` 交 Transformer，输入已是 H.264/AAC 时自动 transmux 到 `InAppMp4Muxer` 标准 MP4。风险：跨分片 PTS 回绕/不连续、PCR 跳变——用产物校验兜底（§3.7），异常即失败不静默。
2. **fMP4 分片形态**：`#EXT-X-MAP` init 片段 + 按序拼接 `moof/mdat` 得到单个 fragmented MP4 再输入。Transformer 对本地 fMP4 的读取**未见官方明确承诺，需按官方文档核实 + 样本 PoC**；init 片段缺失即失败。
3. **分离音视频轨 / PTS 连续化**：P0 不支持分离轨（拒绝降级）；PTS 问题不在下载层手工改写——若拼接输入导致产物时间戳异常，走**受控兜底**：`MediaExtractor` 逐 sample 读取 + `MediaMuxer` 写入（系统 API，无重编码），以首 sample 时间为 0 做单调化偏移，记录原始 PTS 证据。该兜底仅在校验失败且样本证实必要时启用，工作量与风险高于 Transformer 路径，列为 A2 的降级实现而非并行实现。
4. **禁止**：直接拼接任意 TS/fMP4 后改扩展名为 `.mp4` 冒充产物（需求明令禁止）；remux 必须真实经过 muxer 产出标准 MP4。
5. Transformer 配置（已核实 API）：主线程 `Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC).setMaxDelayBetweenMuxerSamplesMs(C.TIME_UNSET).build()`；默认 muxer 即 `InAppMp4Muxer`，无需 `setMuxerFactory`；`@OptIn(UnstableApi::class)` 隔离；取消/残片清理复用 Media3ExportEngine.kt:143-175 的 NonCancellable + 文件大小稳定轮询模式；**不使用 `getProgress`**（本项目已证实其不可靠，:124-132）。

### 3.5 进度模型（真实、不伪造）

- `Downloading(downloadedBytes, totalBytes: Long?)`：字节数为真实落盘累计（含已完成分片）；`totalBytes` 为 null（HLS 无 BANDWIDTH/长度未知）时 UI 显示不确定进度条 + 已下载字节/分片数，**不显示百分比**；估算总量需标注「估算」。
- `Remuxing` / `Verifying`：以真实阶段文案呈现（「合并分片」「封装 MP4」「校验」），不依赖 `getProgress`、不映射假百分比；可选展示已处理媒体时长（MediaExtractor sampleTime，若走兜底路径）。
- 同一任务内已下载字节单调不减（续传回退重下时按实际落盘重算并允许 UI 说明「资源已更新，重新下载」）。

### 3.6 落盘与磁盘安全

- 目录：`noBackupFilesDir/video-downloads/<taskId>/`（分片 + 拼接中间件 + `.partial` 产物）；终产物 rename 到 `noBackupFilesDir/video-assets/<sourceId>.mp4`（同一文件系统内 rename 原子；跨目录 rename 失败则回退流式复制+删除，仍走 `.partial` 模式）。
- 预检：下载前 `usableSpace ≥ 预估总字节 × 2 + 余量`（分片与 remux 产物双份；余量暂沿用 256MB 常量 VideoAssetFiles.kt:151，是否够为 U7）；总量未知时按已下载量动态复检，写前 `ensureActive`，不足即暂停并明确提示，不产生半成品。
- 每分片/产物：`.partial` 流式写 → `fd.sync` → 原子 rename → 失败/取消清理；清理仅删除本任务目录与 `.partial`，已登记素材与用户相册原文件不动（复用 VideoAssetFiles.kt:37-81 模式）。

### 3.7 完成后校验与登记

校验全过才登记，任一失败即任务 Failed 并清理产物：

1. `VideoMetadataReader.read(Uri.fromFile(...))`：seekable==true、durationUs>0、轨道 MIME（H.264/AAC）、`supportedForComposition`；不支持格式按 10.1 决策标记提示。
2. 时长核对：产物 durationUs 与 HLS `Σ EXTINF`（或 MP4 Content-Length 对应源）差异超阈值（暂定 ±2s 或 ±1%，实施期定）→ 失败。
3. 音画时长：有音轨时音频/视频轨时长差 ≤ 阈值；关键帧 seek：`MediaMetadataRetriever.getScaledFrameAtTime` 在 0/中点/尾部 `OPTION_CLOSEST_SYNC` 均能取帧。
4. 可读性：`MediaExtractor` 可遍历轨道读 sample；选定导出引擎（Media3 Transformer）对该文件可完成一次极短 transmux 探测（真实解码路径可读）。
5. 真实播放：仪器化/真机用系统播放器或 10.3 预览（未就绪时用 MediaPlayer 冒烟）人工核对画面声音。
6. LRC 时间对应：LRC 末条时间 ≤ 产物时长 + 容差；超界仅**警告**（沿用 10.1 越界提示语义），不阻断登记。
7. 登记：`sourceId = "replay-<liveId>-v<version>"`（replay ID + 版本，CONTRACT.md:12；同 liveId 重下 version+1，旧素材保留由用户移除）；fingerprint 复用 `VideoFingerprint.of`；`access = File`；缩略图复用 VideoAssetStore 私有路径分支（:161-201）。重复任务：同 liveId+version 已在下载 → 拒绝；已登记 → 提示「已存在，重新下载将新增版本」。

## 4. 模块划分

### 4.1 新增（Domain，纯 Kotlin）

```
domain/model/ReplayDownload.kt      # ReplayInfo、ReplayVariant、ReplayDownloadRequest、ReplayDownloadState
domain/repository/ReplayDownloads.kt # 解析 + 下载任务契约（StateFlow 状态、提交/暂停/续传/取消）
```

### 4.2 新增（Data，Android）

```
data/replay/ReplayResolver.kt       # getLiveOne 响应 → ReplayInfo（调用 Pocket48Replay 新增解析）
data/replay/HlsPlaylistParser.kt    # 纯文本解析（可 JVM 单测）：master/media、ENDLIST、KEY/MAP/DISCONTINUITY
data/replay/ReplayDownloader.kt     # MP4 流式/Range 续传 + HLS 有限并发分片下载（download client）
data/replay/ReplayRemuxer.kt        # 分片拼装 + Transformer transmux（含 MediaExtractor/MediaMuxer 兜底）
data/replay/DownloadJournal.kt      # AtomicFile 任务快照（镜像 ExportJournal）
data/replay/DownloadCoordinator.kt  # 单任务状态机/恢复（镜像 ExportCoordinator）
data/replay/DownloadService.kt      # dataSync 前台服务（镜像 ExportService）
```

### 4.3 修改（Data）

```
data/lrc/Pocket48Replay.kt          # 新增 replayInfo()/媒体 host 白名单；liveId 扩展接受 index.html 形态（其余校验不变）；lookupRequest/danmakuUrl 行为不变
data/video/VideoAssetStore.kt       # 实现 importDownloaded 登记入口
di/EditorModule.kt                  # @Named("download") OkHttpClient @Provides；ReplayDownloads @Binds
AndroidManifest.xml                 # DownloadService 声明（foregroundServiceType="dataSync"）+ ACCESS_NETWORK_STATE
```

### 4.4 修改（Domain）

```
domain/repository/VideoAssets.kt    # 新增 importDownloaded；ImportVideoProgress 增 Downloading/Remuxing/Verifying
```

### 4.5 修改（UI）

```
ui/editor/ImportScreen.kt           # 导入弹层 URL 输入改为录播分享链接（标题/占位/按钮/错误文案，strings 增量）；
                                    # 「解析并导入」语义改为解析录播：resolve → 随解析一起下载弹幕 LRC → 建立项目 → onEdit 进视频 Tab；
                                    # 解析中/失败态在弹层内呈现；「从文件导入」:259-266 移除（新建任务不能本地导入）；最近项目入口保留
ui/editor/EditorScreen.kt           # :382-395 装配调整：录播项目建立后 onEdit 落在视频 Tab（非 Style）
ui/editor/EditorUiState.kt          # 增弹层解析态与编辑页 replay/download 状态字段与事件（§5.3）
ui/editor/EditorViewModel.kt        # 弹层解析/建项、编辑页刷新/确认/暂停/续传/取消/重试事件处理，订阅任务 StateFlow
ui/editor/VideoAssetPanel.kt        # replayInfo != null 时自动加载录播信息卡（封面/标题/主播/直播时间/清晰度/下载状态），
                                    # 无链接输入控件；下载确认卡、任务卡同面板内（不新增 EditorTool）；相册导入并列保留
res/values/strings.xml              # 文案（弹层标题/占位/错误提示 + 信息卡/任务卡文案）
```

### 4.6 测试

```
app/src/test/.../data/replay/HlsPlaylistParserTest.kt      # 清单解析全形态
app/src/test/.../data/lrc/Pocket48ReplayInfoTest.kt        # 新字段解析/校验
app/src/test/.../data/replay/DownloadJournalTest.kt        # 快照/恢复/兼容
app/src/test/.../ui/editor/EditorViewModelReplayTest.kt    # 事件→状态
app/src/androidTest/.../data/replay/ReplayDownloadTest.kt  # 本地模拟 HTTP/HLS 样本端到端
```

## 5. 接口定义

本章的 `ReplayInfo`/`ReplayVariant`/`ReplayDownloadRequest`/`ReplayDownloadState`、`ReplayDownloads`、`VideoAssets.importDownloaded`、`ImportVideoProgress.Downloading|Remuxing|Verifying` 及 §5.3 新增 UI 字段/事件均为**规划新增契约，尚未实现**；既有接口以 §2 审计的真实源码为准（`VideoAssets.kt:6-25` 五个方法、`ImportVideoProgress{Inspecting,Copying}` :27-33、`EditorUiState.kt:27-32` video 字段与 :115-120 视频事件）。

### 5.1 Domain 模型

```kotlin
// domain/model/ReplayDownload.kt
internal data class ReplayInfo(
    val liveId: String,
    val title: String,
    val userName: String,
    val startedAtMs: Long,              // ctime 毫秒字符串解析；无效为 0，仅展示
    val coverUrl: String?,
    val variants: List<ReplayVariant>,  // U3：可能恒为单元素
    val danmakuUrl: String,
)

internal data class ReplayVariant(
    val label: String,                  // "1080p" / "默认"（单值形态）
    val widthPx: Int?, val heightPx: Int?,
    val bandwidthBps: Long?,            // 未知为 null → 总量未知
    val url: String,
    val kind: Kind,
) { enum class Kind { Mp4, Hls } }

internal data class ReplayDownloadRequest(
    val replay: ReplayInfo, val variantIndex: Int, val version: Int,
    val allowMobileNetwork: Boolean,
)

internal sealed interface ReplayDownloadState {
    data object Idle : ReplayDownloadState
    data class Running(
        val taskId: String, val replayId: String,
        val stage: Stage,
        val downloadedBytes: Long, val totalBytes: Long?,   // null = 未知，不伪造百分比
        val totalIsEstimate: Boolean,
        val segmentsDone: Int, val segmentsTotal: Int?,
        val pausing: Boolean,
    ) : ReplayDownloadState { enum class Stage { Downloading, Remuxing, Verifying } }
    data class Paused(val taskId: String, val downloadedBytes: Long, val totalBytes: Long?, val reason: String) : ReplayDownloadState
    data class Completed(val taskId: String, val assetId: String) : ReplayDownloadState
    data class Failed(val taskId: String, val code: String, val message: String, val retryable: Boolean) : ReplayDownloadState
    data class Cancelled(val taskId: String) : ReplayDownloadState
    data class Interrupted(val taskId: String, val downloadedBytes: Long, val resumable: Boolean) : ReplayDownloadState
}
```

### 5.2 Domain 仓库契约

```kotlin
// domain/repository/ReplayDownloads.kt（新增）
internal interface ReplayDownloads {
    /** 分享链接 → 回放信息（含媒体地址与清晰度形态）。 */
    suspend fun resolve(shareUrl: String): ReplayInfo
    val state: StateFlow<ReplayDownloadState>
    /** 提交下载；已有任务时拒绝。startService 由 UI 装配层传入（镜像导出提交模式）。 */
    suspend fun submit(request: ReplayDownloadRequest, startService: (String) -> Unit)
    suspend fun restore()               // 进程重启后读 journal，转 Interrupted/终态
    fun pause(taskId: String)
    fun resume(taskId: String, startService: (String) -> Unit)
    fun cancel(taskId: String)
    fun retry(taskId: String, startService: (String) -> Unit)
}

// domain/repository/VideoAssets.kt（增量：下载登记入口 + 进度类型）
internal interface VideoAssets {
    // …10.1 既有五个方法不变…
    /** 登记已下载并 remux 完成的私有 MP4。sourceId = "replay-<liveId>-v<version>"。 */
    suspend fun importDownloaded(
        path: String, sourceId: String,
        onProgress: (ImportVideoProgress) -> Unit = {},
    ): VideoAsset
}

internal sealed interface ImportVideoProgress {
    data object Inspecting : ImportVideoProgress                                          // 既有
    data class Copying(val copiedBytes: Long, val totalBytes: Long) : ImportVideoProgress   // 既有
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long?) : ImportVideoProgress  // 新增
    data object Remuxing : ImportVideoProgress                                              // 新增
    data object Verifying : ImportVideoProgress                                             // 新增
}
```

下载/封装进度由 `ReplayDownloads.state` 上报（任务宿主为 DownloadService）；`ImportVideoProgress` 扩展供 UI 用同一 `videoProgress` 通道渲染，登记阶段仍走 `Inspecting`。

### 5.3 UI 状态与事件

以下字段/事件均为**规划新增，尚未实现**：在既有 `EditorUiState.kt:27-32` 的 `video/videoLoading/videoProgress/videoError/videoRangeConflict/videoPick` 字段与 :115-120 视频事件（`PickVideo/VideoPicked/ReplaceVideo/RemoveVideo/ReauthorizeVideo/CancelVideoImport`）之外增量添加，既有字段与事件保持不变；下载进度复用既有 `videoProgress` 通道（§5.2）。状态分两处：**创作首页导入弹层（链接解析）**与**编辑页视频 Tab（信息卡与下载任务）**。

```kotlin
// EditorUiState 增 —— 创作首页导入弹层侧（规划新增字段）
val replayInput: String = "",           // 录播分享链接输入（替代原 address 的 LRC URL 语义）
val replayResolving: Boolean = false,   // 解析中：按钮转圈 + 禁用，无百分比
val replayResolveError: String? = null, // 解析失败：弹层内错误 + 重试

// EditorUiState 增 —— 编辑页视频 Tab 侧（规划新增字段）
val replayInfo: ReplayInfo? = null,     // 非 null 自动呈现录播信息卡；null（历史纯 LRC 项目）维持 10.1 空态
val replayRefreshing: Boolean = false,  // 恢复最近项目时按需重新 resolve（U2 签名刷新）
val replayError: String? = null,        // 信息卡刷新失败 / 下载失败提示
val replayVariantIndex: Int = 0,
val download: ReplayDownloadState = ReplayDownloadState.Idle,

// EditorUiEvent 增 —— 弹层侧（规划新增事件）
data class ReplayInputChanged(val value: String) : EditorUiEvent
data object ResolveReplay : EditorUiEvent
// ResolveReplay 成功路径：resolve → 随解析下载弹幕 LRC（danmakuUrl + LrcSource.fetchFile）→ 建立项目
// （携带 ReplayInfo 与 replay 引用）→ onEdit 落在视频 Tab；失败只更新 replayResolveError，不建立项目

// EditorUiEvent 增 —— 编辑页侧（规划新增事件）
data object RefreshReplayInfo : EditorUiEvent   // 恢复最近项目自动触发 / 信息卡刷新失败后手动重试
data class ReplayVariantSelected(val index: Int) : EditorUiEvent
data class ConfirmReplayDownload(val allowMobileNetwork: Boolean) : EditorUiEvent
data class PauseReplayDownload(val taskId: String) : EditorUiEvent
data class ResumeReplayDownload(val taskId: String) : EditorUiEvent
data class CancelReplayDownload(val taskId: String) : EditorUiEvent
data class RetryReplayDownload(val taskId: String) : EditorUiEvent
```

既有 `AddressChanged/ResolveAddress`（LRC URL 直接解析）与 `ImportFile`（本地文件导入）事件随入口改造移除；`ImportRecent` 最近项目事件不变。弹层解析取消复用既有 `CancelImport` 语义，不另造事件。

## 6. 数据结构与持久化

- 任务快照 `noBackupFilesDir/video-downloads/journal.json`（AtomicFile，单任务）：

```json
{ "version": 1, "task": {
    "id": "20261211-…-uuid", "replayId": "12345678", "assetVersion": 1,
    "variantUrl": "https://idol-vod.48.cn/…/index.m3u8", "kind": "hls",
    "status": "downloading", "downloadedBytes": 123456789, "totalBytes": null,
    "segmentsDone": 42, "segmentsTotal": 300, "allowMobileNetwork": false
} }
```

签名 URL 若存在（U2），journal 属应用私有目录可存全量，但**日志/异常消息只输出 host+path 摘要**；续传前重新 resolve 刷新地址。
- 分片目录 `video-downloads/<taskId>/seg-00001.ts…`、`init.mp4`、`joined.ts|.mp4`、`output.mp4.partial`；终产物 `video-assets/<sourceId>.mp4`。
- 素材登记 `video-assets/assets.json` **结构不变**（`file` access 已被 encode/decode 支持，VideoAssetStore.kt:249/:275）。
- 草稿 `project.json` **规划新增** `replay` 引用（v2）：`ProjectDraft`（ProjectDrafts.kt:6-16）增 `replay: ReplayReference? = null`，`ReplayReference(liveId, shareUrl)` 为 Domain 纯 Kotlin 模型，只存 liveId 与分享链接原文，**不含签名媒体 URL**；既有 `video: sourceId` 引用不变。encode/decode 对缺失 `replay` 缺省 null，旧草稿零迁移。打开最近项目时若 `replay != null` 且尚无已登记素材，按需重新 resolve 刷新信息卡（§3.1），刷新失败不阻断编辑。

## 7. 异常处理方案

| 场景 | 处理 |
|---|---|
| 弹层链接非法 / 非授权内容（review=false 等） | 弹层内错误提示 + 重试（无本地导入降级）；不建立项目 |
| 解析成功但弹幕 LRC 下载失败 | 弹层内错误 + 重试（复用既有弹幕获取失败语义）；不建立无弹幕项目 |
| 恢复项目时录播信息刷新失败 | 信息卡显示「刷新失败，重试」（RefreshReplayInfo）；不阻断弹幕编辑与相册导入 |
| 用户取消 | `job.cancel()` → 传播 CancellationException → NonCancellable 清理本任务目录；已登记素材不动 |
| 断网/网络抖动 | 单分片退避重试 ≤3；仍失败转 Paused 保留已落盘分片，网络恢复后用户续传 |
| 空间不足 | 下载前预检拦截（×2+余量）；下载中动态复检不足转 Paused 明确提示；不产生半成品 |
| URL 过期（403/410，U2） | 重新 resolve 刷新地址后重试一次；仍失败 → Failed(retryable)，提示重新解析链接 |
| 不支持格式（加密/分离轨/DISCONTINUITY/非 VOD） | P0 明确报错「该回放类型暂不支持」，引导降级相册导入；不静默降级处理 |
| 总量未知 | `totalBytes=null`，不确定进度条 + 真实字节/分片数；不伪造百分比 |
| 进程重启/系统强杀 | journal → Interrupted；整分片校验保留可续传；remux 半成品删除重跑；不自动继续 |
| 分片缺失/损坏 | 数量与大小校验；缺片重下 ≤3；仍缺 → Failed，不产出缺片产物 |
| remux 失败/产物校验失败 | 删除产物与中间件，Failed(retryable)；分片保留供重试；必要时走 MediaExtractor/MediaMuxer 兜底 |
| 重复任务 | 同任务运行中拒绝提交；同 liveId+version 已登记提示新增版本确认 |
| FGS 启动失败/超时 | 参照 ExportService.kt:79-88/:132-139：启动失败即 Failed；onTimeout 转 Interrupted 可续传 |
| LRC 时间超界 | 登记成功 + 警告提示（复用 10.1 越界语义），不阻断 |

## 8. 兼容性约束

1. 纯弹幕模式与既有普通 LRC 功能零回归：`LrcSource.fetch` 与 `Pocket48Replay.danmakuUrl` 行为不变（只新增函数）；下载 client 独立，不影响 30s callTimeout 的解析/LRC client。
2. 旧草稿/旧模板/历史作品兼容：`assets.json` 与模板结构不变；`project.json` 仅新增可选 `replay` 字段（缺失缺省 null，§6），旧草稿零迁移；新增素材只是 `file` 类型新条目，10.1 decode 已支持。
3. minSdk 28 / targetSdk 37（build.gradle.kts:16-17）：dataSync FGS 权限已声明（Manifest:7）；`ACCESS_NETWORK_STATE` 为实施期新增普通权限（无运行时弹窗）；POST_NOTIFICATIONS 运行时授权沿用导出既有申请流程。
4. 不新增运行时依赖：Media3 1.11.1 transformer/common、OkHttp 4.12.0 均已有；`@UnstableApi` 用 `@OptIn(UnstableApi::class)` 隔离在新 remux 组件内。
5. Domain 新模型纯 Kotlin；OkHttp/Media3/MediaExtractor/MediaMuxer 全部只在 Data 层；UI 不执行 IO/解析。
6. 不改 applicationId、签名、生产渲染引擎；导出链路（ExportCoordinator/Service）零改动。
7. **创作入口行为变更（v2/v2.1，有意变更而非回归）**：导入弹层不再接受直接粘贴 LRC 链接与本地文件导入（**新建任务唯一入口为录播分享链接**）；最近项目、旧草稿（含纯 LRC 项目）仍可打开使用；`LrcSource.fetch` 能力保留，仅入口形态变化。

## 9. 测试方案

### 9.1 JVM 单测

- `HlsPlaylistParser`：master 多 variant/单 variant、缺 ENDLIST、EXT-X-KEY/DISCONTINUITY/分离轨拒绝、EXT-X-MAP、相对 URL urljoin、host 白名单外拒绝、超长清单上限。
- `Pocket48Replay` 新解析：playStreamPath 缺失/非法 host/非 HTTPS、review=false、liveId 不一致、256KB 上限、ctime 非法字符串容错；既有 danmakuUrl 回归不变。
- 下载状态机：未知总量不产出百分比、进度单调、暂停/续传/取消/重试转移、重复提交拒绝、journal 旧记录兼容与 Interrupted 判定。
- `sourceId`/版本生成与重复登记判定；ViewModel 事件→状态（Fake ReplayDownloads + 可控调度器）。
- `liveId` 两种形态（`/?id=` 与 `/index.html?id=`）及非法变体（错误 host/路径/id、多余参数）解析测试。
- ViewModel 弹层 `ResolveReplay` 成功路径状态序列（解析中 → 下载弹幕 LRC → 建项 → 进视频 Tab）与失败路径（仅 replayResolveError，不建项）；恢复最近项目 `RefreshReplayInfo` 成功/失败状态。
- `ProjectDraft.replay` encode/decode：旧 JSON 缺字段缺省 null、新字段 round-trip 一致。

### 9.2 仪器化 / 真机（优先 iQOO Neo10）

- 本地模拟 HTTP/HLS 样本（可用与 OkHttp 同版本 4.12.0 的 `mockwebserver` 作为 **testImplementation**，实施期按依赖规范论证）：普通 MP4、TS 分片 HLS、fMP4+init HLS、断网/恢复、403 过期、空间不足、进程重启、取消清理、重复任务、缺片、加密/分离轨拒绝。
- 真实授权回放样本（**尚未取得，待验证**）：核对 U1–U3；记录实际网络字节数与本地耗时；确认服务器无媒体二进制中转、无 FFmpeg 调用。
- 产物校验：真实播放、音画时长、关键帧 seek、MediaExtractor 与 Media3 引擎可读、LRC 时间对应；产物供 10.1 素材卡/后续 10.3 使用。
- 回归：Phase 9 纯弹幕导出、10.1 相册导入全量回归。
- 命令：`./gradlew :app:testDebugUnitTest :app:assembleDebug`、`./gradlew :app:lintDebug`、连接设备后 `./gradlew :app:connectedDebugAndroidTest`。

## 10. 已确认的决策（负责人本轮选定）

1. **主路线 A2**：自行下载 HLS 分片到私有目录 → 本地无重编码 remux 为可 seek MP4 → 走 10.1 登记。不采用「Media3 下载缓存直接当素材」，不采用「本期只做解析」；A1 仅列为待 PoC 的可选优化。
2. **不新增后端 endpoint**：Android 直连 getLiveOne（复用 Pocket48Replay），同一响应取 `playStreamPath`；后端仓库本次不动（CONTRACT.md:29「实际接口按源码复用」）。
3. **交付组织**：10.2/10.3 各自独立目录，沿用 10.1 惯例（01-design.md + design/ 高保真稿）。
4. **创作入口改造（v2，负责人指令）**：导入弹层改为粘贴录播分享链接（不再直接粘贴 LRC 链接）；解析成功并随解析一起下载弹幕 LRC 后建立项目落在视频 Tab，录播信息卡自动加载；相册导入保留为并列入口。v2.1：新建任务不提供本地文件导入；弹幕 LRC 随解析一起下载到本地。

## 11. 风险与未验证项

| 编号 | 项 | 影响与处置 |
|---|---|---|
| U1 | `playStreamPath` 真实形态（HLS？MP4？TS/fMP4 分片？init/加密/分离轨是否存在） | 依后端字段推断为 HLS；**须真实授权响应+分片样本验证后才冻结 §3.2/§3.4 细节**，实施步骤 1 为门禁 |
| U2 | m3u8/分片 URL 是否带签名与过期参数 | 后端按无签名静态地址处理；若带签名则续传前必须重新 resolve 刷新，重试策略随之调整 |
| U3 | master 是否真有多清晰度 | 后端只取首个 variant 未保留列表；UI/模型按单值与列表两形态设计，样本验证后收敛 |
| U4 | Transformer HLS 输入支持度（A1） | 官方未承诺，未核实；仅 PoC 后再议，不进 P0 |
| U7 | 磁盘余量 256MB 是否够 | 分片+remux 双份空间已按 ×2 预检，但大文件+系统低存储场景需真机验证，必要时提高余量 |
| — | Transformer 对本地拼接 TS/fMP4 的可读性与 transmux 触发 | 本地 fMP4 输入无官方明确承诺，**需按官方文档核实 + 样本 PoC**；失败走 MediaExtractor/MediaMuxer 兜底 |
| — | 跨分片 PTS 连续性/回绕 | 拼接合法性依赖样本；产物时长/seek 校验兜底，异常即失败不静默 |
| — | targetSdk 37 dataSync 时限的具体系统行为 | onTimeout 已设计转 Interrupted；实际时限与 OEM 行为需真机验证 |
| — | AES-128 加密回放 | P0 明确不支持并降级相册；不做解密 |
| — | 真实授权回放样本未取得 | 本文所有协议细节标注「待样本验证」，不臆造；仪器化先用本地模拟样本 |

## 12. 实施步骤（评审通过后）

1. **样本 PoC（门禁）**：取真实授权回放，核对 U1/U2/U3；验证拼接 TS/fMP4 → Transformer transmux 可行性（U4 相关一并记录）；失败则先落地 MediaExtractor/MediaMuxer 兜底路线再续。
2. Domain：ReplayDownload 模型 + ReplayDownloads 契约 + VideoAssets/ImportVideoProgress 增量 + JVM 单测。
3. 解析层：Pocket48Replay 新字段/媒体 host + HlsPlaylistParser + 单测（含既有 LRC 回归）。
4. 下载层：download client + ReplayDownloader + DownloadJournal/Coordinator/Service + Manifest + 单测。
5. remux 与登记：ReplayRemuxer + 校验链 + VideoAssetStore.importDownloaded + 仪器化本地样本端到端。
6. UI：创作首页弹层改录播链接输入（含解析中/失败态）+ 视频 Tab 录播信息卡（自动加载）/下载确认卡/进度卡/失败态 + EditorUiState/ViewModel 事件 + strings；高保真稿先行（design/ 目录另行交付）。
7. 真机验收：§9.2 全场景 + Phase 9/10.1 回归 + lint/assembleDebug，记录真实字节与耗时，产出 test-report/acceptance。