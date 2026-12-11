# Phase 10.1 · 本地视频导入与素材管理 — 设计方案

版本：v1（待评审）。仓库：Android `:app`。依赖 Phase 9（已完成）；不依赖 9.2（9.2 已切换默认引擎，与本阶段无冲突）。

本方案只覆盖 Phase 10.1 的**素材导入与管理**，不实现下载（10.2）、视频图层/预览（10.3）、合成/编码（10.4）、音频提取/OSS/AI（11.x）。

---

## 1. 功能需求边界

### 1.1 本期要做

1. 复用现有编辑工作台，新增「导入直播视频」入口，用系统 Photo Picker（`PickVisualMedia.VideoOnly`）选择相册视频；取消选择无副作用。
2. 建立可恢复的本地视频素材：稳定来源 ID、素材指纹、URI/本地路径、访问有效性、版本。
3. 读取真实元数据：时长、旋转、可播放宽高、帧率（可能 VFR）、视频/音频 MIME、音轨有无、大小、HDR/SDR、可 seek 性。
4. 异步生成**有界**缩略图（不读整片到内存）。
5. 素材卡：缩略图、真实名称、时长、分辨率、音轨状态、大小；操作「更换」「移除」「重新授权」。
6. 素材与草稿解耦：草稿只记录 `sourceId` 引用；模板不存任何视频 URI。
7. 更换/移除视频时重新校验 Phase 9 区间与时长，不静默保留不匹配的状态；移除后恢复纯弹幕模式。
8. 旧草稿（无视频字段）正常加载，不迁移既有数据。

### 1.2 本期不做（硬边界）

- 不实现视频下载（10.2）、视频图层渲染/预览引擎（10.3）、合成/编码/导出（10.4）、音频提取/OSS/AI（11.x）。
- 不引入 ExoPlayer/Media3 播放，不创建解码器。`MediaMetadataRetriever` + `MediaExtractor`（只读轨道元数据，不解码）属于系统 API，不视为播放引擎。
- 不修改/删除/上传用户相册原文件。
- 不改变 `applicationId`、签名、既有模板/草稿/历史作品。
- 不无条件复制 GB 级文件；复制仅作为「URI 无法跨重启授权或不可 seek」时的降级，且必须磁盘预检 + 进度 + 取消 + 失败清理。
- 不切换「有视频时以视频时长为主参考」的时长语义——该语义属 10.3/10.4 合成阶段，本阶段只做区间越界提示。

---

## 2. 现状审计结论（证据）

| 关注点 | 现状 | 复用/改动 |
|---|---|---|
| 架构分层 | `UI → Domain ← Data`，Hilt 构造器注入，单 `StateFlow<EditorUiState>` | 沿用 |
| 草稿模型 | `domain/repository/ProjectDrafts.kt` 的 `ProjectDraft(id, imported, style, source, baseline, previewPositionUs, exportRange)` | 新增 `videoSourceId: String?` |
| 草稿持久化 | `data/settings/ProjectDraftStore.kt`，AtomicFile `active-project/project.json`（`version=1`）+ LRC 文件 | 新增 `"video"` 字段，缺省 null，旧记录兼容 |
| 区间模型 | `domain/model/ExportRange.kt`，`resolve(projectDurationUs, fps)`；`projectDurationUs` 来自 `VideoStyle.duration(timeline)` | 保留，仅做越界校验 |
| 图片导入参考 | `data/image/BackgroundImageFiles.kt`：Content URI → 私有目录，维度校验、ImageDecoder、`sweep` 清理 | 作为素材导入/副本管理的模式参考 |
| 元数据/缩略图参考 | `data/export/MediaStoreVideos.kt`：`resolver.query` 读 MediaStore 字段、`MediaMetadataRetriever` 读帧率、`getScaledFrameAtTime` 缩略图、`openFileDescriptor` 查可访问性 | 抽取为可复用能力 |
| URI 持久授权检查 | `data/settings/RecentImportStore.kt`：`context.contentResolver.persistedUriPermissions` | 复用检查方式 |
| Photo Picker | `ui/editor/EditorScreen.kt`：`rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia())` | 新增 `VideoOnly` launcher |
| 工作台工具 | `ui/editor/EditorWorkspaceScreen.kt`：`enum EditorTool { Style, Canvas, Time, Output }` | 新增 `Video` 工具 |

---

## 3. 核心实现逻辑

### 3.1 素材生命周期

```text
相册选择(Photo Picker VideoOnly)
  → 取 Content URI
  → 尝试持久授权(takePersistableUriPermission，SAF 场景)
  → 打开/探测可 seek 性与元数据
  → 判定访问策略(URI 引用 or 本地复制)
  → 生成 sourceId + 指纹 + 缩略图
  → 写入素材登记表(VideoAssetStore)
  → 草稿记录 sourceId 引用
  → 工作台展示素材卡
```

- **更换**：重新走 picker，登记新素材，草稿引用切换；校验区间越界并提示。
- **移除**：解绑草稿引用，恢复纯弹幕模式；若为私有副本则删除副本文件；相册原文件不动。
- **重新授权**：URI 失效时重新走 picker，用新 URI 更新登记表（sourceId 保持不变，指纹/版本更新）。
- **失效检测**：打开前用 `persistedUriPermissions` / `openFileDescriptor` / MediaStore 查询校验；失效则在卡片上显示「重新授权」。

### 3.2 访问策略（不无条件复制）

判定优先级：

1. **URI 引用**（首选）：`content://media/...` 且可跨重启访问（`persistedUriPermissions` 命中或 MediaStore 长期 URI），且可 seek（`openAssetFileDescriptor` 的 `getLength() >= 0`）→ 仅存 URI，不复制。
2. **持久授权**：SAF 返回的 URI 且 `takePersistableUriPermission` 成功 → 存 URI。
3. **本地复制**（降级）：URI 不可 seek（云相册未下载/流式 URI）或无法持久授权时 → 复制到私有目录 `video-assets/<sourceId>.mp4`。复制前磁盘预检（可用空间 ≥ 文件大小 + 安全余量），流式分块写临时文件，支持进度/取消，成功后原子改名，失败清理临时文件。
4. **不可用**：无法读取或权限撤销 → 标记 `Unavailable`，UI 提示重新授权/重新选择。

云相册未下载：`openAssetFileDescriptor` 失败或 `getLength() < 0` → 提示「请先将视频下载到本地」。

### 3.3 元数据读取（Data 层，IO 线程）

- 快速字段（不打开文件）：`ContentResolver.query` 读 `DISPLAY_NAME / SIZE / DURATION / WIDTH / HEIGHT / DATE_MODIFIED`。
- 精确字段（`MediaMetadataRetriever`，用完即 release）：
  - `METADATA_KEY_DURATION` → 时长（优先于 MediaStore 的 DURATION，更准）
  - `METADATA_KEY_VIDEO_ROTATION` → 旋转
  - `METADATA_KEY_VIDEO_WIDTH / HEIGHT` → 编码宽高
  - `METADATA_KEY_CAPTURE_FRAMERATE` 或 `VIDEO_FRAME_COUNT / duration` → 帧率（VFR 时标注为估算）
  - `METADATA_KEY_MIMETYPE` → 容器 MIME
- 轨道字段（`MediaExtractor`，只读轨道格式，不解码）：
  - 遍历 track，读 `MediaFormat`：视频轨 mime（`video/avc` 等）、音频轨 mime（`audio/mp4a-latm` 等）、`hasAudio`、`KEY_COLOR_TRANSFER`（HDR 标记，API 29+）
  - 设置数据源失败 = 不可 seek 的直接证据
- **可播放宽高** = 编码宽高按旋转 90/270 交换后得到；用于展示与后续图层布局。

### 3.4 缩略图（有界、异步）

- `MediaMetadataRetriever.getScaledFrameAtTime(起点附近, OPTION_CLOSEST_SYNC, 目标宽, 目标高)`，最长边 ≤ 320px。
- 压缩为 JPEG 存私有目录 `video-thumbs/<sourceId>.jpg`；失败回退 `ContentResolver.loadThumbnail`（API 29+）。
- 全程 IO 线程，不读整片，`finally` release retriever + recycle bitmap。

### 3.5 素材指纹与版本

- `sourceId`：相册导入用 `UUID.randomUUID()`（下载文件在 10.2 用 replay id + 版本）。
- `fingerprint`：**元数据指纹**（非内容哈希）：
  `sha256(displayName | sizeBytes | modifiedMs | durationUs | displayWidth | displayHeight)` 取前 32 hex。
  用途：本地检测「文件是否变化」。真正的音频内容哈希 `audio_sha256` 由 11.2 音频提取时计算，本阶段不实现。
- `version`：每次「重新授权」或「文件变化」递增。

---

## 4. 模块划分

### 4.1 新增（Domain，纯 Kotlin）

```
domain/model/VideoAsset.kt          # VideoAsset、VideoAssetAccess、VideoMetadata、VideoAssetId
domain/repository/VideoAssets.kt    # 素材仓库契约 + 导入进度/结果模型
```

### 4.2 新增（Data，Android）

```
data/video/VideoAssetStore.kt       # 素材登记表实现（AtomicFile JSON + 缩略图/副本目录）
data/video/VideoMetadataReader.kt   # MediaMetadataRetriever + MediaExtractor 封装
data/video/VideoAssetFiles.kt       # 缩略图/副本文件读写、磁盘预检、流式复制
```

### 4.3 修改（Data）

```
data/settings/ProjectDraftStore.kt  # project.json 增 "video" 字段编解码
data/di/*                           # Hilt 绑定 VideoAssets → VideoAssetStore（若新增 @Binds）
```

### 4.4 修改（Domain）

```
domain/repository/ProjectDrafts.kt  # ProjectDraft 增 videoSourceId
```

### 4.5 修改（UI）

```
ui/editor/EditorUiState.kt          # 增 video 状态 + VideoUiEvent
ui/editor/EditorViewModel.kt        # 增素材导入/更换/移除/重授权事件处理
ui/editor/EditorScreen.kt           # 增 videoPicker launcher + 事件回调
ui/editor/EditorWorkspaceScreen.kt  # EditorTool 增 Video，装配素材卡
ui/editor/VideoAssetPanel.kt(新)    # 素材卡 Composable（缩略图/名称/时长/分辨率/音轨/大小 + 操作）
res/values/strings.xml              # 文案
```

### 4.6 测试

```
app/src/test/.../domain/model/VideoAssetTest.kt            # 模型/指纹/旋转宽高
app/src/test/.../data/settings/ProjectDraftStoreCompatTest.kt  # 旧 JSON 无 video 字段兼容
app/src/androidTest/.../data/video/VideoAssetStoreTest.kt  # 真实 MP4 元数据/缩略图/授权/失效/恢复
```

---

## 5. 接口定义

### 5.1 Domain 模型

```kotlin
// domain/model/VideoAsset.kt
internal data class VideoAsset(
    val id: String,                    // 稳定来源 ID
    val fingerprint: String,           // 元数据指纹（见 3.5）
    val access: VideoAssetAccess,
    val metadata: VideoMetadata,
    val version: Int = 1,
)

internal sealed interface VideoAssetAccess {
    data class Uri(val uri: String) : VideoAssetAccess        // 相册内容 URI（已持久授权）
    data class File(val path: String) : VideoAssetAccess      // 私有副本绝对路径
    data object Unavailable : VideoAssetAccess                // 失效，需重新授权
}

internal data class VideoMetadata(
    val durationUs: Long,
    val rotationDegrees: Int,
    val displayWidth: Int,             // 可播放宽（旋转后）
    val displayHeight: Int,            // 可播放高（旋转后）
    val frameRate: Float?,             // VFR 时可为估算或 null
    val containerMime: String?,        // 如 video/mp4
    val videoMime: String?,            // 如 video/avc
    val audioMime: String?,            // 如 audio/mp4a-latm；无音轨为 null
    val hasAudio: Boolean,
    val sizeBytes: Long,
    val hdr: Boolean,
    val seekable: Boolean,
    val modifiedMs: Long,
)
```

### 5.2 Domain 仓库契约

```kotlin
// domain/repository/VideoAssets.kt
internal interface VideoAssets {
    /** 导入并登记。uri 为 Photo Picker/SAF 返回的字符串。 */
    suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit = {}): VideoAsset

    /** 重新授权：用新 uri 更新同一 sourceId 的访问方式，指纹/版本重算。 */
    suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit = {}): VideoAsset

    /** 校验并返回最新访问有效性；失效返回 null。 */
    suspend fun verify(id: String): VideoAsset?

    /** 移除素材：解绑引用；私有副本删除，相册原文件不动。 */
    suspend fun remove(id: String)

    /** 载入有界缩略图。 */
    suspend fun thumbnail(id: String, maxSidePx: Int): Bitmap?
}

internal sealed interface ImportVideoProgress {
    data object Inspecting : ImportVideoProgress
    data class Copying(val copiedBytes: Long, val totalBytes: Long) : ImportVideoProgress
}
```

### 5.3 UI 状态与事件

```kotlin
// EditorUiState 增
val video: VideoAsset? = null,
val videoLoading: Boolean = false,        // 导入/验证中
val videoProgress: ImportVideoProgress? = null,
val videoError: String? = null,
val videoRangeConflict: Boolean = false,  // 区间超出视频时长

// EditorUiEvent 增
data object PickVideo : EditorUiEvent
data class VideoPicked(val uri: String) : EditorUiEvent
data object ReplaceVideo : EditorUiEvent
data object RemoveVideo : EditorUiEvent
data object ReauthorizeVideo : EditorUiEvent
data class CancelVideoImport : EditorUiEvent
```

---

## 6. 数据结构 / 持久化

### 6.1 素材登记表 `video-assets/assets.json`（AtomicFile）

```json
{
  "version": 1,
  "assets": [
    {
      "id": "uuid",
      "fingerprint": "32hex",
      "version": 1,
      "access": {"type": "uri", "uri": "content://..."},
      "metadata": {
        "durationUs": 123000000, "rotation": 90,
        "displayWidth": 1920, "displayHeight": 1080,
        "frameRate": 29.97, "containerMime": "video/mp4",
        "videoMime": "video/avc", "audioMime": "audio/mp4a-latm",
        "hasAudio": true, "sizeBytes": 123456789,
        "hdr": false, "seekable": true, "modifiedMs": 1700000000000
      }
    }
  ]
}
```

### 6.2 草稿 `project.json` 增量字段

```json
{ "version": 1, "id": "...", "video": "uuid", "..." }
```

- `video` 缺省 → null → 纯弹幕模式。
- 旧草稿无该字段：`optString("video").takeUnless { it.isBlank() }` 天然兼容。

---

## 7. 异常处理方案

| 场景 | 处理 |
|---|---|
| 相册选择取消 | 无副作用，返回 null，状态不变 |
| URI 权限撤销 / 文件删除 | `verify()` 返回 null → 卡片显示「重新授权」 |
| 云相册未下载 / 不可 seek | 提示「请先将视频下载到本地」，不静默复制失败 |
| 损坏文件 / 元数据读取失败 | 导入失败，明确错误文案；不登记半成品 |
| 不支持格式（非 SDR H.264/AAC） | 首版：识别并标记，允许导入但卡片提示「合成支持待验证」；不静默转码 |
| GB 级文件 | 优先 URI 引用不复制；必须复制时磁盘预检 + 进度 + 取消 + 失败清理 |
| 磁盘空间不足 | 复制前预检拦截，明确提示；不产生半成品 |
| 进程重启恢复 | 素材登记表持久化；重启后 `verify()` 刷新有效性；失效转「重新授权」 |
| 更换视频区间越界 | `exportRange.endUs > 视频时长` → `videoRangeConflict=true`，提示用户重置或调整，不自动改语义 |
| 移除视频 | 解绑引用，恢复纯弹幕模式，区间回归 LRC 时长语义 |
| 复制/读取取消 | 传播 `CancellationException`，`finally` 清理临时文件 |

---

## 8. 兼容性约束

1. 旧草稿无 `video` 字段 → null，纯弹幕模式正常加载（`ProjectDraftStore.decode` 兼容）。
2. Phase 9 区间导出语义与纯弹幕模式完全保留，不加任何默认视频参数。
3. 模板 `CustomVideoTemplate` 不新增视频字段（模板只存背景/样式/区域）。
4. minSdk 28 / targetSdk 37：
   - `PickVisualMedia.VideoOnly` 通过 Activity Result API（`androidx.activity.compose` 已有）；
   - `takePersistableUriPermission` 仅 SAF 场景调用（API 19+，无碍）；
   - `MediaMetadataRetriever.getScaledFrameAtTime`（API 27+，无碍）；
   - `METADATA_KEY_HAS_AUDIO/VIDEO`（API 29+）在 API 28 用 `MediaExtractor` 兜底。
5. 不新增第三方依赖；`MediaMetadataRetriever` / `MediaExtractor` / `MediaStore` 均为系统 API。
6. Domain 层不含 Android/MediaCodec/Compose 依赖；`MediaMetadataRetriever`/`MediaExtractor` 仅在 Data 层。

---

## 9. 测试方案

### 9.1 JVM 单测

- `VideoAsset` 指纹稳定性与变化敏感性；旋转 90/270 时 displayWidth/Height 交换。
- `ProjectDraftStore` 旧 JSON（无 `video` 字段）解析为 `videoSourceId = null`。
- 区间越界判定逻辑。

### 9.2 仪器化（真机）

- 真实 MP4（含旋转/无音轨/VFR/损坏样例）元数据读取准确性。
- 缩略图有界、异步、不 OOM。
- Photo Picker URI 跨进程/重启持久性（**需真机验证系统行为**）。
- URI 失效 → 重新授权流程；移除后无残留。
- GB 级文件不复制、磁盘不足拦截、复制进度/取消/清理。
- 进程重启后素材恢复。

---

## 10. 已确认的决策（负责人评审通过）

1. **UI 入口**：新增 `EditorTool.Video` 作为第 5 个工作台工具（位于 Style 与 Canvas 之间），面板内放素材卡/导入入口。
2. **移除语义**：相册素材「移除」= 解绑草稿引用（不删相册原文件、不删登记条目）；私有副本「移除」= 解绑 + 删副本文件。
3. **非 SDR H.264/AAC 格式**：识别并标记、允许导入但提示「合成支持待验证」，不静默转码、不阻断导入。
4. **引入 `MediaExtractor`**：仅在 Data 层用于读取轨道 MIME/音轨/HDR（只读元数据，不解码、不渲染）。

---

## 11. 风险与未验证项

- Photo Picker 返回 URI 的跨重启持久性在不同 OEM ROM 上可能不一致，需真机验证并据此调整「URI 引用 vs 复制」策略。
- VFR 帧率只能估算，`frameRate` 标注为估算值，合成阶段（10.4）再精化。
- `MediaExtractor` 对云相册流式 URI 可能抛异常，需将其作为「不可 seek」证据而非崩溃。
- 无音轨视频（`audioMime == null`）与 HDR 标记仅在 API 29+ 完整可靠，API 28 用降级字段。

---

## 12. 实施步骤（评审通过后）

1. Domain 模型 + 契约 + 单测。
2. Data：`VideoAssetStore` + `VideoMetadataReader` + `VideoAssetFiles` + Hilt 绑定。
3. 草稿字段扩展 + 兼容测试。
4. UI：`VideoAssetPanel` + `EditorTool.Video` + picker + ViewModel 事件。
5. 仪器化测试 + 真机回归（含 Phase 9 纯弹幕回归）。
