# Phase 10.2 · 口袋48直播视频手机下载 — 设计方案

版本：v2（待评审）。仓库：Android `:app`。依赖 Phase 10.1（已完成，素材层已就位）。本方案只覆盖 10.2 的**回放解析、手机下载与 remux 登记**，不实现视频图层/预览（10.3）、合成/编码（10.4）、音频提取/OSS/AI（11.x）。

> **v2 变更（负责人指令）**：创作入口改为**粘贴口袋48录播分享链接**，不再直接粘贴 LRC 链接。链接粘贴与解析发生在**创作首页（ImportScreen）的导入弹层**；解析成功并获取 LRC 后进入编辑页，**视频 Tab 自动加载录播信息**（标题/封面/主播/直播时间/清晰度/下载状态），用户无需在编辑页再次粘贴链接。相册导入保留为并列入口。
> **v2.2 变更（真实样本核实）**：取得 2 条合法回放（样本 A `1327018188228857856` 大视频、样本 B `1337961670523031552` 小视频）并端到端实测，U1/U2/U3 由「待验证」转为「已核实」，详见 §2.1；据此修正 `#EXT-X-DISCONTINUITY` 拒绝条件、新增「禁止归一化 PTS」硬约束（真实样本存在中途内容空洞）、修正 HLS 预估算法与 `coverPath` 基址。
> **v2.1 变更（负责人指令）**：新建任务不提供本地文件导入（弹层不提供「从文件导入」入口）；弹幕 LRC 随解析一起下载到本地，建项即弹幕就绪。最近项目与旧草稿（含纯 LRC 项目）仍可打开。

路径约定：`SRC = app/src/main/java/com/pockt48/lrc_to_cc_video`；后端 `BE = /Users/xli62/PycharmProjects/pocket48-summarizer/src/pocket48_summarizer`（本次不改动）。

---

## 1. 功能需求边界

### 1.1 本期要做

1. **创作首页**粘贴录播分享链接（两种形态均支持：`https://h5.48.cn/2019appshare/memberLiveShare/?id=<liveId>` 与 `…/memberLiveShare/index.html?id=<liveId>`）→ `liveId` 校验 → `getLiveOne` → 消费回放元数据（标题/直播时间/用户名/封面/回放 ID）与媒体地址 `playStreamPath`；同一响应复用现有链路随解析一起下载弹幕 LRC，建项即弹幕就绪，建立项目后进入编辑页。**编辑页视频 Tab 自动呈现录播信息卡**，不再要求用户手动粘贴链接解析。
2. 清晰度呈现：支持「单值」与「列表」两种形态（真实样本为单值，§2.1；模型保留列表以兼容多码率）。
3. 下载前确认卡：预估大小（可为未知）、磁盘预检、Wi-Fi 优先提示；用户确认后才开始。
4. 前台服务下载：普通 MP4 流式落盘（Range/ETag 续传按实际协议能力）；HLS 自行下载分片到私有目录，有限并发。
5. 本地**无重编码 remux** 为可 seek 的标准 MP4（主路线 A2，见 §3.4），完成后真实校验。
6. 校验通过后走 10.1 登记：`sourceId = replay ID + 版本`（CONTRACT.md:12），`access = File`，进入统一素材库供 10.1/10.3/11.2 使用。
7. 真实进度（已下载字节；总量未知不伪造百分比）、暂停/取消、失败重试、进程重启后标记中断并允许手动续传/重试。
8. 平台或权限不支持下载时明确降级到相册导入（10.1 已有入口）。
9. 创作入口的 URL 输入**只接受录播分享链接**；**新建任务入口不提供本地文件导入**（弹层不提供该入口）；最近项目与旧草稿（含纯 LRC 项目）仍可打开；`LrcSource.fetch`、`Pocket48Replay.danmakuUrl` 能力保留。弹幕随解析一起下载落盘，建项即弹幕就绪（见 §8）。

### 1.2 本期不做（硬边界）

- 视频二进制不经腾讯云服务器、不上传 OSS；服务器不代理媒体分片。
- 不绕过 DRM、付费、授权或访问限制；只下载平台公开允许访问的回放（`review == true`）。
- 服务器不调用 FFmpeg、不代理媒体分片；**手机端 remux 使用 FFmpeg stream copy**（不重编码，ADR-0010）。不做通用视频下载器（仅口袋48回放与经样本验证的类型）。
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
| 回放解析 | `SRC/data/lrc/Pocket48Replay.kt`：:20-31 `liveId` 校验 `h5.48.cn`（:21）、路径（:16 `sharePaths` 含 `…/memberLiveShare/` 与 `…/index.html`，:23 前缀校验，**两种分享形态均已支持**）、id `[0-9]{6,30}`（:17）；:33-42 `lookupRequest` POST getLiveOne；:44-72 `danmakuUrl` 校验 success/status==200、liveId 一致、review==true，host 限 :18 `{source.48.cn, source3.48.cn}`；:15 响应上限 256KB | 复用 `liveId`/`lookupRequest`/校验骨架；**当前未消费任何视频流字段**，新增 `playStreamPath` 等解析与媒体 host 白名单 |
| 后端字段参考 | `BE/clients/pocket48.py:31-41` `PocketLiveContent`：`liveId/review/playStreamPath/msgFilePath/coverPath/title/ctime`(毫秒字符串)/`user{userId,userName}`；`BE/security.py:16` `MEDIA_HOSTS={"idol-vod.48.cn"}`；`BE/media/hls.py:94-107` 只取首个 variant（≤2层）、:117-122 要求 `#EXT-X-ENDLIST`、:141-147 分片 urljoin+host 白名单、:59-64 拒绝重定向，无签名/过期处理 | Android 现有 danmakuHosts 不含 `idol-vod.48.cn`，需**新增媒体 host 校验**；后端无 `/replays/resolve`（CONTRACT.md:29「如需」），本次不建 |
| 10.1 素材模型 | `SRC/domain/model/VideoAsset.kt`：:10-18 `VideoAsset(id,fingerprint,access,metadata,version)`；:21-30 `VideoAssetAccess{Uri,File,Unavailable}`；:33-62 `VideoMetadata`（:54-56 `supportedForComposition`）；:65-81 `VideoFingerprint.of` SHA-256 前 32hex | 全部复用，不改结构 |
| 10.1 素材契约 | `SRC/domain/repository/VideoAssets.kt:6-25` import/reauthorize/verify/remove/thumbnail；:27-33 `ImportVideoProgress{Inspecting,Copying}` | 新增下载登记入口与 `Downloading/Remuxing` 进度类型（§5.2） |
| 落盘模式 | `SRC/data/video/VideoAssetFiles.kt`：:26-31 副本/缩略图目录；:37-81 `copy`：磁盘预检（expected+256MB，:47/:151）→ `.partial` 流式写 + `ensureActive` + `fd.sync` → 原子 rename → 失败/取消清理；:83-98 writeThumbnail；:120-122 删除 | 复用整套模式于下载/remux 落盘；256MB 余量对「分片+remux 双份」可能不足（U7） |
| 元数据/登记 | `SRC/data/video/VideoMetadataReader.kt:26` `read(uri)`；`SRC/data/video/VideoAssetStore.kt:41-42` AtomicFile `video-assets/assets.json`(:41) + Mutex(:42)；encode :242-269 / decode :271-301（已支持 `file` access）；DI `EditorModule.kt:60-61` | 复用；`Uri.fromFile` 即可读私有 MP4 元数据，登记表 JSON 结构不变 |
| 导出任务宿主 | `SRC/data/export/ExportCoordinator.kt`：:55-69 `restore`（journal 恢复）、:71-110 `submit`（Mutex 单任务、journal 快照、拒绝重复）、:185-193 进度单调；`ExportService.kt`：:72-78 FGS 类型（35+ mediaProcessing / 29+ dataSync）、:90-117 ATOMIC job + NonCancellable 收尾、:126-130 取消、:132-139 `onTimeout`、:63 `START_NOT_STICKY` | 下载任务**镜像该机制**新建 Coordinator/Service/Journal，不改导出代码 |
| FGS 权限 | `app/src/main/AndroidManifest.xml:5-9` INTERNET/FOREGROUND_SERVICE/DATA_SYNC/MEDIA_PROCESSING/POST_NOTIFICATIONS 已声明；:38 导出服务 `dataSync|mediaProcessing` | 下载服务用 `dataSync`，权限已有；Wi-Fi 检测需 `ACCESS_NETWORK_STATE`（现无，实施期新增，普通权限） |
| Media3 | `gradle/libs.versions.toml:16` media3=1.11.1；transformer/effect/common 已引入（`app/build.gradle.kts:63-65`）；`SRC/data/export/engine/Media3ExportEngine.kt:115-117` 主线程 Builder、:124-132 静态图输入 `getProgress` 恒 100 已改用真实渲染位置、:143-153 取消清理、:177-180 线程约束注释 | remux 复用 Transformer 与既有主线程/取消/清理经验；**进度不依赖 `getProgress`** |
| 创作入口 | `SRC/ui/editor/ImportScreen.kt`：`StartCreationButton` :283-303 打开 `ModalBottomSheet`（:232-278「导入留言」）；URL 输入 `OutlinedTextField` :238-264（事件 `AddressChanged` :95）；主按钮「读取链接」:265-267 触发 `ImportLink` :96；弹层现状**没有**本地文件导入入口；`EditorScreen.kt:382-395` 装配，`onEdit` 进入 `WorkspacePage.Style` | **弹层 URL 输入改为录播分享链接**；解析+弹幕 LRC 下载成功后建立项目进入编辑页并落在视频 Tab；不新增本地文件导入（v2.1）；最近项目保留 |
| 草稿模型 | `SRC/domain/repository/ProjectDrafts.kt:6-16` `ProjectDraft`（`videoSourceId` :15）；无回放引用字段 | 规划新增 `replay` 引用（liveId + 分享链接），最近项目恢复时按需重新 resolve 刷新录播信息（§6） |
| UI | `SRC/ui/editor/EditorUiState.kt:27-32` video 字段、:92 `VideoPick`、:115-120 视频事件；`EditorWorkspaceScreen.kt:74-79` `EditorTool` Style→Video→Canvas→Time→Output；`SRC/ui/editor/VideoAssetPanel.kt:59` `VideoAssetPanel` 素材面板 | 录播信息卡（自动加载）与下载确认/任务卡放 **既有 Video 面板（VideoAssetPanel）内**，不新增工具项；链接输入只在创作首页弹层 |
| SDK | `app/build.gradle.kts:16-17` minSdk 28 / targetSdk 37 | 遵守 dataSync 时限与通知权限现状 |

Media3 官方已核实事实（设计前提，不得推翻）：Transformer 只承诺「远程渐进式流（MP4 等）」输入，**未声明支持 HLS/DASH**；transmux 为自动行为、无开关 API，输出 MIME 用 `Transformer.Builder.setVideoMimeType/setAudioMimeType`；`EditedMediaItem.Builder` 公开方法仅 build/setDurationUs/setEffects/setFlattenForSlowMotion/setFrameRate/setRemoveAudio/setRemoveVideo/setSpeed×2，**不存在任何 transmux 开关方法，禁止臆造**；`setMuxerFactory(Muxer.Factory)` 存在，默认 `DefaultMuxer.Factory` → `InAppMp4Muxer`（标准 MP4）；`setMaxDelayBetweenMuxerSamplesMs(C.TIME_UNSET)` 可移除远程输入缓冲超时；`getProgress` 状态 0/1/2/3，网络流输入下可靠性无官方承诺；`Transformer` 类级 `@UnstableApi`，用 `@OptIn(UnstableApi::class)`（androidx.annotation.OptIn）隔离；创建/start/addListener/cancel 必须在主线程。

## 3. 核心实现逻辑

### 3.1 端到端链路（标注复用/新增）

```text
【阶段一：创作首页 ImportScreen 导入弹层】
粘贴录播分享链接(两种形态：/?id=… 与 /index.html?id=…)
  → liveId 校验(直接复用 Pocket48Replay.liveId :20-31：:16 sharePaths 已含
    …/memberLiveShare/ 与 …/index.html，两种形态均已支持，无需扩展；见 §4.3)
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
| `playStreamPath` | **未消费** | 新增：媒体地址。**已用真实样本核实（§2.1）为 HLS media playlist** |
| `title` / `ctime`(毫秒字符串) / `user.userName` / `coverPath` | 未消费 | 新增：确认卡标题/直播时间/主播/封面；`displayName = "<title>_<userName>"`；ctime 仅展示，不参与时间轴。**`coverPath` 是根相对路径**（形如 `/2026/1110/xxx.jpg`），须拼 `https://source.48.cn`（实测 200 image/jpeg）；拼到其他 host 无效（idol-vod 返回 478、pocketapi 404） |

### 2.1 真实样本实测记录（2026-12-11）

两条真实回放，`curl` 直连（无登录态、无 Referer、无签名）实测。**样本 A** = 大视频（`liveId=1327018188228857856`，1:36:57）；**样本 B** = 小视频（`liveId=1337961670523031552`，7:03，用于快速验证）。

| 项 | 样本 A 实测 | 样本 B 实测 | 对设计的影响 |
|---|---|---|---|
| 链接形态 | `…/memberLiveShare/?id=` 通过 `Pocket48Replay.liveId` 全部校验（:16 `sharePaths` 含该路径；`index.html` 形态亦在集合内） | 同 A | U1 相关：**两种分享形态均合法，无需扩展 liveId** |
| 响应字段 | `success=true`、`status=200`、`review=true`、`ctime="1794315391464"`（毫秒字符串）、`title`、`user.userName` | `review=true`、`title="嘿嘿"`、`user="BEJ48-温舒涵"`、`ctime="1796924520428"` | 消费清单按 §3.2 实现；`ctime` 仅展示 |
| `msgFilePath` | `source.48.cn/…​.lrc`，200、65,528 字节、1,334 行 | 200、2,206 字节、37 行，首条 `[00:00:16.854]`、末条 `[00:07:00.173]` | host 在 `danmakuHosts` 内；规模远低于上限 |
| `playStreamPath` | `idol-vod.48.cn/…m3u8`，200、87,692 字节、995 段 | 200、6,629 字节、73 段 | 需新增媒体 host 白名单 |
| playlist 类型 | 单码率 media playlist，**无 `#EXT-X-STREAM-INF`** | 同 A（另有 `#EXT-X-ALLOW-CACHE:NO`） | **无清晰度列表 → U3 收敛为单值形态** |
| 加密 / 分离轨 / init | 无 `#EXT-X-KEY`/`#EXT-X-MEDIA`/`#EXT-X-MAP` | 同 A | 无需解密、无分离音轨、分片为 MPEG-TS（A2 路线 1） |
| 编码参数 | 首段实测 H.264 High L3.1 **540×960（9:16 竖屏）@20fps** + AAC-LC 44.1kHz 立体声 | 与 A 完全一致（74 段拼接后仍单 program） | 素材**竖屏 20fps**，与默认 1280×480 横屏画布/30fps 不同 → 10.3 以 Fit 居中呈现（见 10.3 §3.1） |
| 完整性 | 有 `#EXT-X-ENDLIST` | 有 `#EXT-X-ENDLIST` | 完整 VOD，可下载 |
| `#EXT-X-DISCONTINUITY` | 仅 1 次，位于**首条 `#EXTINF` 之前** | 同 A（`:5`） | **不得把「出现 DISCONTINUITY」判为拒绝条件**，否则误杀合法回放 |
| 分片 URL | 根相对 `/fragments/z1.asia-snh48-4.…ts`，无签名/无过期，`accept-ranges: bytes`，裸 GET 200 | 同 A | urljoin 必须基于 **host 根**，不能基于 m3u8 所在目录 |
| 规模 | 995 段、5,817.23 s、抽样 2.88–3.11 Mbps | 73 段、423.2 s、实测 154,888,500 字节（147.7 MiB） | 估算约 2.16 GB / 148 MB；确认卡预估与实测量级一致 |

**样本 B 的端到端验证（本地用 `ffprobe`/`ffmpeg` 复算，仅作验证工具，不进入 App 依赖）**：

1. 73 分片逐一校验首字节 `0x47` 且长度整除 188 → **73/73 通过**；按序拼接为 154,888,500 字节单 `.ts`。
2. 拼接产物 `ffprobe`：单一 PROGRAM，H.264 High 540×960@20fps + AAC-LC 44.1kHz stereo，时长 423.299 s，与 `Σ EXTINF` 423.2 s 差 0.1 s（0.02%）。
3. `-c copy` 无损转封装为 MP4 成功（150,125,644 字节、8,388 视频帧 / 18,169 音频帧、时长 423.299 s），**说明拼接产物是标准可封装输入**（等价于 MediaMuxer 路径的可行性）。Media3 Transformer 侧真机实测结论见 §11 U4：**长时 transmux 卡死**，故 remux 不走 Transformer。
4. 全量解码 `-f null -` 无解码错误（仅 2 条 `dts 非单调` 的 muxer 提示，出现在起始 B 帧重排处，非解码失败）。

**关键发现：真实回放中存在中途内容空洞。** 样本 B 在 137.2–142.2 s 处视频 PTS 出现 5 处前向跳变（合计约 4.0 s），音频在 142.181 s 处有 1.03 s 空洞；对应分片 `#24` `EXTINF=5.85 s` 但实测内容 5.67 s、体积 985 KB（其余约 2.16 MB）。两条轨道**空洞位置一致且 PTS 继续按墙钟前进**，即时间轴未压缩，只是缺失内容。由此确定：

- **禁止归一化/重排 PTS**（例如"去掉空洞把时间轴压实"）：LRC 弹幕时间以墙钟对齐，压实会让空洞之后的全部弹幕错位约 4 s。拼接必须逐段原样追加、保留 PTS 跳变。
- 预览/导出遇空洞表现为**该时段画面定格**，属源素材客观缺失，不是缺陷；不得自动裁掉，也不因此判任务失败。
- 因此 §3.2 的降级判据改为「跨段出现 **PTS 回退**（非前向跳变）或编码参数/分辨率变化」才降级；前向空洞仅记录日志与校验报告。


### 3.2 下载引擎（新增 `data/replay/`）

- 专用 client：`httpClient.newBuilder().callTimeout(0).connectTimeout(15s).readTimeout(30s).followRedirects(false).build()`，`@Named("download")` 提供；LRC/解析仍用现有 client，互不影响。
- **普通 MP4**：GET 流式写 `.partial`（复用 VideoAssetFiles 模式）；响应支持 `Accept-Ranges` 且 ETag/Last-Modified 一致时用 `Range: bytes=<已下载>-` 续传并校验 206 与 Content-Range；资源已变（ETag 不同/200 全量）则丢弃重下，不错误拼接。
- **HLS**：解析 playlist（`#EXTM3U` 头、`#EXT-X-ENDLIST` 必须存在=完整 VOD、`#EXTINF` 时长、`#EXT-X-MAP` init 片段、`#EXT-X-KEY`、`#EXT-X-DISCONTINUITY`、`#EXT-X-STREAM-INF` variant）；分片 URL urljoin + host 白名单 + HTTPS；拒绝重定向（对齐 BE/media/hls.py:59-64）。有限并发（默认 2，可配上限 3）逐分片下载为独立原子文件 `seg-NNNNN`，单分片失败指数退避重试 ≤3 次。
- **P0 拒绝形态**（明确报错并降级相册导入，不静默处理）：`#EXT-X-KEY`（AES-128 等加密）、`#EXT-X-MEDIA` 分离音视频轨、非 `#EXT-X-ENDLIST` 直播流。`#EXT-X-DISCONTINUITY` **不作为拒绝条件**——两条真实样本（§2.1）均仅有 1 次且在首段前；改为「出现**跨段 PTS 回退**或编码参数/分辨率变化」才降级，前向内容空洞（真实存在，样本 B 约 4 s）只记录不降级，由产物校验（§3.7）兜底。
- 预估大小：MP4 用 Content-Length（HEAD 或首个 GET）；HLS 优先用 `Σ EXTINF × variant BANDWIDTH / 8`，但**实测 `playStreamPath` 是单码率 media playlist，无 BANDWIDTH**，故采用「HEAD 抽样 3–5 个分片取平均码率 × 总时长」，标注「估算」；无任何长度信息则总量未知。不把估算值当校验依据。
- 安全：完整签名 URL 不写日志（U2），日志只记 host+path 摘要；TLS 仅 HTTPS。

### 3.3 任务宿主与状态机（镜像导出，不另造机制）

- `DownloadCoordinator`（@Singleton，Mutex 单任务）+ `DownloadService`（@AndroidEntryPoint）+ `DownloadJournal`（AtomicFile），机制对照 `ExportCoordinator.kt:55-110` 与 `ExportService.kt:59-139`：提交时写 journal 快照（任务 ID、replayId、版本、variant、预估字节）；重复提交拒绝并提示；`START_NOT_STICKY`；取消经通知 action / UI 事件 → `job.cancel()`，`NonCancellable` 收尾清理**仅本任务**临时文件。
- FGS 类型 `dataSync`（权限 Manifest:7 已有）；targetSdk 37 下 dataSync 有系统运行时限（Android 15+ 约 6 小时/24h，具体按版本行为**需真机验证**），`onTimeout` 参照 ExportService.kt:132-139 把任务转「中断可续传」而非失败丢数据。
- 状态机：`Queued → Downloading → Remuxing → Verifying → Completed`；分支 `Paused`（用户暂停/断网自动暂停）、`Failed(code, retryable)`、`Cancelled`、`Interrupted`（进程死亡/超时）。
  - **实际实现（下载层）**：阶段为 `Preparing → Downloading → Assembling → Remuxing → Verifying → Publishing`（多出 `Assembling`：分片拼 TS），状态为 `Working/Saved/Failed/Cancelled/Interrupted`；**未实现 `Queued` 与 `Paused`**（不做排队与断网自动暂停，取消后重新提交即从已有分片续传），`retryable` 也未细分——失败一律可重新提交。
- 进程重启：`restore()` 读 journal；`Downloading/Paused` 记录转 `Interrupted`，已落盘且大小校验通过的**整分片**保留，用户点「继续」后跳过已完成分片续传（MP4 按 Range 能力续传或重下）；`Remuxing/Verifying` 中断则删除半成品产物、保留分片，从 remux 重跑。**不承诺强杀后自动继续**（ENGINEERING.md:13）。
- Wi-Fi 优先：非 Wi-Fi 时确认卡显式提示流量风险，用户可坚持继续；下载中断网自动转 Paused 并保留进度。

### 3.4 remux 子路线对比（P0 = A2）

| | A1：Transformer 直接消费 HLS MediaItem | A2：自行下载分片 → 本地拼装 → remux（**推荐 P0**） |
|---|---|---|
| 做法 | `MediaItem.fromUri(m3u8)` 交给 Transformer 输出 MP4 | 分片落盘 → 拼成本地单个 TS → remux 为可 seek MP4 |
| 官方支持 | **未承诺** HLS/DASH 输入（仅渐进式流），可行性未核实（U4） | 输入是本地文件；remux 用 FFmpeg stream copy（U8 实测唯一稳定） |
| 进度/续传 | 依赖 Media3 内部缓存，字节进度与分片续传不可控 | 自分片原子落盘，真实字节、可续传、可校验 |
| 结论 | 仅列为**待 PoC 的可选优化**；升级条件：真实 m3u8 样本 PoC 成功且进度/取消/过期行为可控 | P0 主路线（决策 1） |

A2 关键细节——「分片如何变成 Transformer 可读输入」（**全部需真实样本验证，不得臆断分片形态**）：

1. **TS 分片形态（两条真实样本均为此形态，§2.1）**：MPEG-TS 为 188 字节自同步包流；按序**流式追加**写入同一个 `.ts`（995 段 / 约 2.16 GB，禁止整文件读入内存）。拼接前逐段校验首字节 0x47 与 188 字节对齐（样本 B 73/73 通过）；各分片须 PID/编码参数一致且无加密。首条 `#EXTINF` 之前的 `#EXT-X-DISCONTINUITY` 可忽略（两条样本实测均存在且合法）。**必须原样保留各段原 PTS，不做归一化/压实**——真实样本存在中途内容空洞（样本 B 约 4 s），PTS 按墙钟继续前进，压缩时间轴会让其后全部弹幕错位（§2.1）。仅当出现**跨段 PTS 回退**、编码参数或分辨率变化时降级。`MediaItem.fromUri(file://…ts)` 交 Transformer，输入已是 H.264/AAC 时自动 transmux 到 `InAppMp4Muxer` 标准 MP4。**（冒烟实测否决，见 §11 U4：Transformer 对本地拼接 TS 长时 transmux 卡死且卡死位置非确定性、与内容空洞无关，不得作为 P0 remux 实现。）** 风险：跨分片 PTS 回绕、PCR 跳变——用产物校验兜底（§3.7），异常即失败不静默。
2. **fMP4 分片形态**：`#EXT-X-MAP` init 片段 + 按序拼接 `moof/mdat` 得到单个 fragmented MP4 再输入。Transformer 对本地 fMP4 的读取**未见官方明确承诺，需按官方文档核实 + 样本 PoC**；init 片段缺失即失败。
3. **分离音视频轨 / PTS 连续化**：P0 不支持分离轨（拒绝降级）；PTS 问题不在下载层手工改写。A2 的 remux 实现（已落地，见 §3.4.1）：**主路线 FFmpeg stream copy**（`FfmpegRemuxer`，U8 实测唯一稳定处理 423s 及更长回放），`MediaExtractor + MediaMuxer`（`NativeMp4Remuxer`，以首 sample 时间为 0 做全局偏移、记录原始 PTS 证据）**仅保留为实验对照，不启用自动兜底**——它在 423s 上卡死，自动兜底会把确定性失败变成随机卡住。两者均保留禁止归一化/压实 PTS 的约束。
4. **禁止**：直接拼接任意 TS/fMP4 后改扩展名为 `.mp4` 冒充产物（需求明令禁止）；remux 必须真实经过 muxer 产出标准 MP4。
5. Transformer 配置（已核实 API）：主线程 `Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC).setMaxDelayBetweenMuxerSamplesMs(C.TIME_UNSET).build()`；默认 muxer 即 `InAppMp4Muxer`，无需 `setMuxerFactory`；`@OptIn(UnstableApi::class)` 隔离；取消/残片清理复用 Media3ExportEngine.kt:143-175 的 NonCancellable + 文件大小稳定轮询模式；**不使用 `getProgress`**（本项目已证实其不可靠，:124-132）。

### 3.4.1 生产 remux 实现（已落地）

| 组件 | 位置 | 职责 |
|---|---|---|
| `ReplayRemuxer` | `domain/repository/ReplayRemuxer.kt` | 无重编码封装契约，不暴露 FFmpeg 概念 |
| `RemuxProgress` / `RemuxResult` / `RemuxException` | `domain/model/ReplayRemux.kt` | 阶段进度（含单调 `fraction`）、结果、错误 |
| `FfmpegEngine` | `data/replay/ffmpeg/FfmpegEngine.kt` | **唯一** FFmpegKit 适配层：参数数组执行、进度轮询、取消诊断、无进展看门狗、日志尾部 |
| `FfmpegRemuxCommand` | `data/replay/ffmpeg/FfmpegRemuxCommand.kt` | 纯 Kotlin 组装参数：`-map 0:v:0 -map 0:a:0? -c copy -movflags +faststart` |
| `FfmpegRemuxer` | `data/replay/ffmpeg/FfmpegRemuxer.kt` | 生产 remux：磁盘预检 → 探测 → 执行 → 校验 → 原子发布 |
| `Mp4Probe` | `data/replay/Mp4Probe.kt` | 输入容器探测与输出全量 sample 校验（MediaExtractor，不依赖 FFmpeg） |
| `NativeMp4Remuxer` | `data/replay/NativeMp4Remuxer.kt` | 实验对照实现，**不绑定生产、不自动兜底** |

不变量：

- **进度**：取 FFmpeg 自报的已处理媒体时长（`Statistics.getTime()`，单位毫秒）换算微秒；同一任务内单调，总时长为源标称时长，超出时 `fraction` 截断到 1。不显示伪造百分比。
- **取消**：协程取消 → `FFmpegKit.cancel(sessionId)` → 等待 native 真正退出并记录耗时与返回码；随后删除 `*.partial`。**协程超时不等于 native 可强制中断**，诊断数据写入日志供验收。
- **无进展看门狗**：120s 内没有任何媒体时间推进即主动取消并报错，避免任务永久挂起。
- **发布**：先写 `<target>.partial`，`Mp4Probe.verify` 通过后才删除旧产物并 `renameTo`；失败/取消删除 `.partial`，**不把不完整 MP4 标记为完成**。
- **校验**：输出必须可被 MediaExtractor 打开、轨道 MIME 与源一致、视频帧数与 FFmpeg 自报值一致（容差 2 帧或 0.1%）、时长与自报媒体时长差 ≤3s、首帧从 0 开始。全量扫描输出的代价约为再读一遍文件（2.1GB 输入约 +40–60s）。
- **磁盘**：要求可用空间 ≥ 源文件大小 + 64MB（源与产物同时存在）。
- **重启恢复**：新任务开始前清理同名 `.partial`；分片与任务 journal 的恢复已由下载层实现（`ReplayDownloadCoordinator.restore()` + `ReplayDownloadJournal`）：`Remuxing/Verifying` 中断删除派生产物、保留分片，重跑即续传。
- **不支持编码**：只接受 H.264 + AAC，其余抛 `RemuxException`，不静默降级。

### 3.5 进度模型（真实、不伪造）

- `Downloading(downloadedBytes, totalBytes: Long?)`：字节数为真实落盘累计（含已完成分片）；`totalBytes` 为 null（HLS 无 BANDWIDTH/长度未知）时 UI 显示不确定进度条 + 已下载字节/分片数，**不显示百分比**；估算总量需标注「估算」。
- `Remuxing` / `Verifying`：以真实阶段文案呈现（「合并分片」「封装 MP4」「校验」）；`Remuxing` 的进度来自 FFmpeg 自报的已处理媒体时长（毫秒 → 微秒），不依赖 Media3 `getProgress`、不映射假百分比。
- 同一任务内已下载字节单调不减（续传回退重下时按实际落盘重算并允许 UI 说明「资源已更新，重新下载」）。

### 3.6 落盘与磁盘安全

- 目录：`noBackupFilesDir/video-downloads/<taskId>/`（分片 + 拼接中间件 + `.partial` 产物）；终产物 rename 到 `noBackupFilesDir/video-assets/<sourceId>.mp4`（同一文件系统内 rename 原子；跨目录 rename 失败则回退流式复制+删除，仍走 `.partial` 模式）。
- 预检：下载前 `usableSpace ≥ 预估总字节 × 2 + 余量`（分片与 remux 产物双份；余量暂沿用 256MB 常量 VideoAssetFiles.kt:151，是否够为 U7）；总量未知时按已下载量动态复检，写前 `ensureActive`，不足即暂停并明确提示，不产生半成品。
- 每分片/产物：`.partial` 流式写 → `fd.sync` → 原子 rename → 失败/取消清理；清理仅删除本任务目录与 `.partial`，已登记素材与用户相册原文件不动（复用 VideoAssetFiles.kt:37-81 模式）。

### 3.7 完成后校验与登记

校验全过才登记，任一失败即任务 Failed 并清理产物：

1. `VideoMetadataReader.read(Uri.fromFile(...))`：seekable==true、durationUs>0、轨道 MIME（H.264/AAC）、`supportedForComposition`；不支持格式按 10.1 决策标记提示。
2. 时长核对：产物 durationUs 与 HLS `Σ EXTINF`（或 MP4 Content-Length 对应源）差异超阈值（暂定 ±2s 或 ±1%，实施期定）→ 失败。样本 B 实测差 0.1 s / 0.02%，阈值可覆盖容差；**源素材内容空洞不计入差异**（空洞仍占据时间轴）。
3. 音画时长：有音轨时音频/视频轨时长差 ≤ 阈值；关键帧 seek：`MediaMetadataRetriever.getScaledFrameAtTime` 在 0/中点/尾部 `OPTION_CLOSEST_SYNC` 均能取帧。
4. 可读性：`MediaExtractor` 可遍历轨道读 sample；**不用 Transformer transmux 做探测**（U4 已实测长输入卡死），改由 ExoPlayer（10.3 预览）或 MediaExtractor 读取验证。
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

> 实现状态（下载层已落地）：下表前 10 项已实现，文件名以本表为准（比初版规划更细，视频/封装侧另拆
> `hls/` 子包）。**未实现**项在行尾标注。

```
data/replay/ReplaySourceResolver.kt  # getLiveOne → ReplayMediaSource（调用 Pocket48Replay.content/mediaUrl）
data/replay/hls/HlsMediaPlaylist.kt  # 纯 Kotlin 清单解析：拒绝 master/KEY/MAP/无 ENDLIST（JVM 单测）
data/replay/hls/ReplaySegmentDownloader.kt # 有限并发分片下载 + `.part` 续传 + Range + 重试
data/replay/hls/SegmentProgressTracker.kt  # 字节计数与总量估算（未知时 totalBytes=null，不伪造百分比）
data/replay/hls/ReplayHttp.kt        # Call 取消绑定 + 小体积文本拉取（播放列表）
data/replay/ReplayDownloadFiles.kt   # 工作目录/拼接（.partial→fsync→rename）/磁盘预检/清理
data/replay/ReplayDownloadJournal.kt # AtomicFile 任务快照（镜像 ExportJournal）
data/replay/ReplayDownloadCoordinator.kt # 单任务状态机/进度/恢复（镜像 ExportCoordinator）
data/replay/ReplayDownloadService.kt # dataSync 前台服务 + 通知取消（镜像 ExportService）
data/replay/ffmpeg/FfmpegEngine.kt  # FFmpegKit 适配层（唯一静态 API 调用点）
data/replay/ffmpeg/FfmpegRemuxer.kt # 生产 remux：预检 → 执行 → 校验 → 原子发布
data/replay/ffmpeg/FfmpegRemuxCommand.kt # 纯 Kotlin 参数数组组装（可 JVM 单测）
data/replay/Mp4Probe.kt             # 输入探测 + 输出全量 sample 校验
data/replay/NativeMp4Remuxer.kt     # 实验对照（MediaExtractor+MediaMuxer），不绑定生产
domain/repository/ReplayDownloads.kt # 面向上层的任务契约 —未实现（下载层内部由 Coordinator 直接暴露，
                                     # 待 10.3 UI 接入时再抽接口，避免当前出现空转抽象）
```

### 4.3 修改（Data）

```
data/lrc/Pocket48Replay.kt          # 新增 content()/mediaUrl()（媒体 host 白名单 idol-vod.48.cn）；
                                    # liveId/lookupRequest/danmakuUrl 行为不变（danmakuUrl 改为复用 content()）
data/video/VideoAssetStore.kt       # 实现 VideoAssets.adopt()：私有目录 rename 登记 + readFile 元数据 + 缩略图 + sourceId 版本计数
data/video/VideoMetadataReader.kt   # 新增 readFile()：本地文件走 path 版 MediaMetadataRetriever/MediaExtractor
data/video/VideoAssetFiles.kt       # 新增 ensureCopiesDirectory()
domain/model/VideoAsset.kt          # 新增 sourceId（`replay:<liveId>`，配合 version 表达同一场回放的多次下载）
di/EditorModule.kt                  # @Named("download") OkHttpClient（关闭 callTimeout，保留连接/读超时）
AndroidManifest.xml                 # ReplayDownloadService 声明（foregroundServiceType="dataSync"）
res/values/strings.xml              # 回放下载通知 channel/title
```

### 4.4 修改（Domain）

```
domain/repository/VideoAssets.kt    # 新增 importDownloaded；ImportVideoProgress 增 Downloading/Remuxing/Verifying
```

### 4.5 修改（UI）

```
ui/editor/ImportScreen.kt           # 导入弹层 URL 输入改为录播分享链接（标题/占位/按钮/错误文案，strings 增量）；
                                    # 「解析并导入」语义改为解析录播：resolve → 随解析一起下载弹幕 LRC → 建立项目 → onEdit 进视频 Tab；
                                    # 解析中/失败态在弹层内呈现；弹层不提供本地文件导入（现工程亦无该入口）；最近项目入口保留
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

既有 `AddressChanged`（:95）/`ImportLink`（:96）随入口改造改名为 `ReplayInputChanged`/`ResolveReplay`；工程中不存在 `ResolveAddress`/`ImportFile`（无需移除）；`ImportRecent`（:98）最近项目事件不变。弹层解析取消复用既有 `CancelImport`（:97）语义，不另造事件。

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
- 真实授权回放样本：**已取得 1 条并核实协议形态（§2.1，2026-12-11）**；仍须补测：不同主播/不同年份场次、加密场次、多码率场次，以及手机侧实际网络字节数与本地耗时；确认服务器无媒体二进制中转、无 FFmpeg 调用（设计已满足，无后端改动）。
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
| U1 | `playStreamPath` 真实形态（HLS？MP4？TS/fMP4 分片？init/加密/分离轨是否存在） | **已用 2 条真实回放核实（§2.1）**：单码率 HLS media playlist + MPEG-TS 分片，无 `#EXT-X-KEY`/`#EXT-X-MEDIA`/`#EXT-X-MAP`，含 `#EXT-X-ENDLIST`；样本 B 已 73 段全量拼接并验证可无损转封装。其余场次仍可能不同（尤其加密/多码率场次），实施保留三种拒绝形态兜底 |
| U2 | m3u8/分片 URL 是否带签名与过期参数 | **已核实无签名、无过期参数**（裸 GET 200，`accept-ranges: bytes`）；仍保留「403/410 → 重新 resolve 后重试一次」策略，不依赖签名结论 |
| U3 | master 是否真有多清晰度 | **已核实为单值形态**（media playlist 无 `#EXT-X-STREAM-INF`）；`variants` 保留列表以兼容未来多码率，UI 默认单值 Chip |
| U4 | Transformer HLS 输入支持度（A1）与本地拼接 TS transmux | **已真机实测（样本 B，2026-12-11）**：① A1 无法判定——当前依赖树不含 `media3-exoplayer-hls`，`Class.forName` 检测后跳过；② **A2 的 Transformer 本地拼接 TS transmux 长时卡死**（`joined.ts` 423s 卡死在输出 43MB/~121s，`pre.ts` 129.5s 卡死在输出 30.8MB/~84s；`gap.ts` 29.9s 含 4s 空洞却 1.5s 完成）——卡死位置非确定性、与内容空洞无关，worker 卡 native transmux、主线程卡 `cancel()`、CPU 时间停滞。**结论：Transformer transmux 不可依赖**（三路线最终选型见 U8） |
| U8 | remux 引擎三路线对比（Transformer / MediaExtractor+MediaMuxer / FFmpeg） | **已真机实测（样本 B 四分段，见 `02-ffmpeg-remux-poc.md`）**：Transformer 在 `pre.ts` 卡死；MediaExtractor+MediaMuxer 在 `pre`/`post` 通过，但 `joined.ts`（423s）卡死在约 98% 处（CPU 时间停滞，**根因未定位**）；FFmpeg stream copy 四段全部通过（423.2s 约 1.9s，≈219× 实时；输出 150,125,644 字节与桌面基线**同大小**，但字节级一致未证实）。结论：**remux 主路线 = FFmpeg stream copy**（ADR-0010），MediaExtractor+MediaMuxer 仅作实验对照，**不启用自动兜底** |
| U7 | 磁盘余量 256MB 是否够 | 分片+remux 双份空间已按 ×2 预检，但大文件+系统低存储场景需真机验证，必要时提高余量 |
| — | Transformer 对本地拼接 TS/fMP4 的可读性与 transmux 触发 | **拼接 TS 已实测：短输入（29.9s）可 transmux 完成，长输入（≥129s）卡死**（U4）；本地 fMP4 输入仍无官方承诺。**remux 落地 MediaExtractor/MediaMuxer 兜底**，Transformer transmux 不作为 P0 依赖 |
| — | 跨分片 PTS 连续性/回绕 | 拼接合法性依赖样本；产物时长/seek 校验兜底，异常即失败不静默 |
| — | targetSdk 37 dataSync 时限的具体系统行为 | onTimeout 已设计转 Interrupted；实际时限与 OEM 行为需真机验证 |
| — | AES-128 加密回放 | P0 明确不支持并降级相册；不做解密 |
| — | 真实授权回放样本多样性 | 已核实 1 条（§2.1）；加密场次/多码率场次未覆盖，按 P0 拒绝形态降级，不臆造协议 |

## 12. 实施步骤（评审通过后）

1. **样本 PoC（门禁，已完成）**：U1/U2/U3 已用真实回放核实（§2.1）；U4/U8 已真机实测三路线——**Transformer 卡死、MediaExtractor+MediaMuxer 在 423s 卡死、FFmpeg stream copy 全部通过**（`02-ffmpeg-remux-poc.md`）。FFmpeg 生产接入与专项验收见 `03-production-acceptance.md`：release APK 因 FFmpeg 增加 28,560,356 字节（arm64+armv7），`zipalign -P 16` 校验通过，依赖审计与剩余风险见 ADR-0010。
2. Domain：ReplayDownload 模型 + ReplayDownloads 契约 + VideoAssets/ImportVideoProgress 增量 + JVM 单测。
3. 解析层：Pocket48Replay 新字段/媒体 host + HlsPlaylistParser + 单测（含既有 LRC 回归）。
4. 下载层：download client + ReplayDownloader + DownloadJournal/Coordinator/Service + Manifest + 单测。
5. remux 与登记：ReplayRemuxer + 校验链 + VideoAssetStore.importDownloaded + 仪器化本地样本端到端。
6. UI：创作首页弹层改录播链接输入（含解析中/失败态）+ 视频 Tab 录播信息卡（自动加载）/下载确认卡/进度卡/失败态 + EditorUiState/ViewModel 事件 + strings；高保真稿先行（design/ 目录另行交付）。
7. 真机验收：§9.2 全场景 + Phase 9/10.1 回归 + lint/assembleDebug，记录真实字节与耗时，产出 test-report/acceptance。