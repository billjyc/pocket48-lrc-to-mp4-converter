# Phase 10.1 本地视频导入与素材管理 Spec

仓库：Android `:app`。来源需求：[Phase10.1_Local_Video.md](../../../docs/roadmap/muke-next/requirements/Phase10.1_Local_Video.md)，设计依据：[01-design.md](../../../docs/optimization/phase-10.1/01-design.md)，UI 规范：[00-design-spec.md](../../../docs/optimization/phase-10.1/design/00-design-spec.md)。

## Why

Phase 10（视频图层合成）需要真实本地视频作为输入，但当前工作台仅支持纯弹幕素材，缺少「视频素材」这一稳定、可恢复、可访问的本地资源层。10.1 是 10.2（下载）、10.3（预览）、10.4（合成/编码）的共同前置：先建立统一素材入口与生命周期，后续阶段才能引用同一 `sourceId`，而不必各自处理相册 URI、权限和元数据。

## What Changes

- 新增领域模型 `VideoAsset` / `VideoAssetAccess` / `VideoMetadata`（Domain，纯 Kotlin）。
- 新增仓库契约 `VideoAssets`（Domain）及其 Data 实现 `VideoAssetStore`、`VideoMetadataReader`、`VideoAssetFiles`。
- `ProjectDraft` 新增可选引用字段 `videoSourceId: String?`（草稿与素材解耦，模板不存 URI）。
- `ProjectDraftStore` 的 `project.json` 新增 `"video"` 字段编解码，缺省 `null`，旧记录兼容（**非破坏性**）。
- `EditorUiState` 新增视频状态与 `EditorUiEvent` 新增视频事件；`EditorWorkspaceScreen.EditorTool` 新增 `Video` 工具（位于 `Style` 与 `Canvas` 之间），新增 `VideoAssetPanel`。
- 新增 Hilt 绑定 `VideoAssets → VideoAssetStore`。
- 新增单元测试与仪器化测试（见「测试验收标准」）。

无 **BREAKING** 变更：不迁移既有数据、不删除功能、不改变 `applicationId`/签名/既有模板/草稿/历史作品。

## Impact

- Affected specs：
  - Phase 9（已完成）——保留其区间语义与纯弹幕导出，本阶段仅做越界提示，不改变时长语义。
  - Phase 10.2 / 10.3 / 10.4（未开始）——依赖本阶段的 `sourceId`、`VideoAsset`、访问策略与元数据。
- Affected code（相对现状）：
  - 新增：`domain/model/VideoAsset.kt`、`domain/repository/VideoAssets.kt`、`data/video/VideoAssetStore.kt`、`data/video/VideoMetadataReader.kt`、`data/video/VideoAssetFiles.kt`、`ui/editor/VideoAssetPanel.kt`。
  - 修改：`domain/repository/ProjectDrafts.kt`、`data/settings/ProjectDraftStore.kt`、`data/di/*`、`ui/editor/EditorUiState.kt`、`ui/editor/EditorViewModel.kt`、`ui/editor/EditorScreen.kt`、`ui/editor/EditorWorkspaceScreen.kt`、`res/values/editor_workspace_strings.xml`。

## 目标与边界

### 本期要做

1. 复用现有编辑工作台，新增「导入直播视频」入口，用系统 Photo Picker（`PickVisualMedia.VideoOnly`）选择相册视频；取消选择无副作用。
2. 建立可恢复的本地视频素材：稳定来源 ID、素材指纹、URI/本地路径、访问有效性、版本。
3. 读取真实元数据：时长、旋转、可播放宽高、帧率（可能 VFR）、视频/音频 MIME、音轨有无、大小、HDR/SDR、可 seek 性。
4. 异步生成**有界**缩略图（不读整片到内存）。
5. 素材卡：缩略图、真实名称、时长、分辨率、音轨状态、大小；操作「更换」「移除」「重新授权」。
6. 素材与草稿解耦：草稿只记录 `sourceId` 引用；模板不存任何视频 URI。
7. 更换/移除视频时重新校验 Phase 9 区间与时长，不静默保留不匹配状态；移除后恢复纯弹幕模式。
8. 旧草稿（无视频字段）正常加载，不迁移既有数据。

### 本期不做（硬边界）

- 不实现视频下载（10.2）、视频图层渲染/预览引擎（10.3）、合成/编码/导出（10.4）、音频提取/OSS/AI（11.x）。
- 不引入 ExoPlayer/Media3 播放，不创建解码器；`MediaMetadataRetriever` + `MediaExtractor`（只读轨道元数据，不解码）属系统 API，不视为播放引擎。
- 不修改/删除/上传用户相册原文件。
- 不无条件复制 GB 级文件；复制仅作为「URI 无法跨重启授权或不可 seek」时的降级，且必须磁盘预检 + 进度 + 取消 + 失败清理。
- 不切换「有视频时以视频时长为主参考」的时长语义（属 10.3/10.4），本阶段只做区间越界提示。

## 依赖关系与交互接口

### 依赖

- Phase 9 已完成（`ExportRange`、时间映射、区间校验、纯弹幕导出）。
- 不依赖 Phase 9.2（引擎迁移与本阶段无冲突）。

### 领域模型

```kotlin
// domain/model/VideoAsset.kt
internal data class VideoAsset(
    val id: String,                    // 稳定来源 ID（相册导入用 UUID）
    val fingerprint: String,           // 元数据指纹，sha256 前 32 hex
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
    val displayWidth: Int,             // 旋转后
    val displayHeight: Int,            // 旋转后
    val frameRate: Float?,             // VFR 时估算或 null
    val containerMime: String?,
    val videoMime: String?,
    val audioMime: String?,            // 无音轨为 null
    val hasAudio: Boolean,
    val sizeBytes: Long,
    val hdr: Boolean,
    val seekable: Boolean,
    val modifiedMs: Long,
)
```

### 仓库契约

```kotlin
// domain/repository/VideoAssets.kt
internal interface VideoAssets {
    suspend fun import(uri: String, onProgress: (ImportVideoProgress) -> Unit = {}): VideoAsset
    suspend fun reauthorize(id: String, uri: String, onProgress: (ImportVideoProgress) -> Unit = {}): VideoAsset
    suspend fun verify(id: String): VideoAsset?
    suspend fun remove(id: String)
    suspend fun thumbnail(id: String, maxSidePx: Int): Bitmap?
}

internal sealed interface ImportVideoProgress {
    data object Inspecting : ImportVideoProgress
    data class Copying(val copiedBytes: Long, val totalBytes: Long) : ImportVideoProgress
}
```

### UI 状态与事件

```kotlin
// EditorUiState 增
val video: VideoAsset? = null,
val videoLoading: Boolean = false,
val videoProgress: ImportVideoProgress? = null,
val videoError: String? = null,
val videoRangeConflict: Boolean = false,

// EditorUiEvent 增
data object PickVideo : EditorUiEvent
data class VideoPicked(val uri: String) : EditorUiEvent
data object ReplaceVideo : EditorUiEvent
data object RemoveVideo : EditorUiEvent
data object ReauthorizeVideo : EditorUiEvent
data object CancelVideoImport : EditorUiEvent
```

### 持久化

- 素材登记表 `video-assets/assets.json`（AtomicFile），字段见 01-design.md §6.1。
- 草稿 `project.json` 增量字段 `"video": "uuid"`；缺省 → null → 纯弹幕模式（`optString("video").takeUnless { it.isBlank() }` 天然兼容旧记录）。

## 技术约束

1. 依赖方向 `UI → Domain ← Data`：Domain 纯 Kotlin，禁止 Android/Compose/MediaCodec/MediaStore；`MediaMetadataRetriever`/`MediaExtractor` 仅在 Data 层。
2. Hilt 构造器注入；接口绑定 `@Binds`。
3. IO 线程执行阻塞式 ContentResolver/文件 I/O；`MediaMetadataRetriever`/`MediaExtractor` 用完 `finally` release；bitmap recycle。
4. minSdk 28 / targetSdk 37：`PickVisualMedia.VideoOnly` 走 Activity Result；`getScaledFrameAtTime`（API 27+）；`METADATA_KEY_HAS_AUDIO/VIDEO`（API 29+）在 API 28 用 `MediaExtractor` 兜底。
5. 不新增第三方依赖；全部使用系统 API。
6. 不改变 `applicationId`、签名、既有模板/草稿/历史作品。
7. 协程取消须继续传播 `CancellationException`，不得包装为普通失败。

## 输入输出规范

| 项 | 规范 |
|---|---|
| 输入 | Photo Picker/SAF 返回的 `content://` URI 字符串 |
| 输入（重授权） | 已有 `VideoAsset.id` + 新 URI |
| 输出（成功） | 已登记 `VideoAsset`（含 id/fingerprint/access/metadata/version） |
| 输出（取消选择） | null，无副作用，状态不变 |
| 输出（失败） | 明确错误文案，不登记半成品，不产生临时残留 |
| 缩略图 | 最长边 ≤ 320px，JPEG 存 `video-thumbs/<sourceId>.jpg` |
| 指纹 | `sha256(displayName|sizeBytes|modifiedMs|durationUs|displayWidth|displayHeight)` 取前 32 hex |
| 副本 | `video-assets/<sourceId>.mp4`，临时文件流式写入，成功原子改名 |

## ADDED Requirements

### Requirement: 相册视频导入

系统 SHALL 提供「导入直播视频」入口，通过 `PickVisualMedia.VideoOnly` 选择视频并登记为 `VideoAsset`。

#### Scenario: 选择视频成功
- **WHEN** 用户在工作台「视频」面板点击「选择视频」
- **THEN** 系统启动系统 Photo Picker（VideoOnly 单选），选中返回 URI 后进入 `Inspecting` 状态并完成登记

#### Scenario: 取消选择
- **WHEN** 用户在 Photo Picker 中取消
- **THEN** 返回 null，工作台状态不变，无副作用

### Requirement: 访问策略判定

系统 SHALL 按优先级判定访问方式，不无条件复制 GB 级文件。

#### Scenario: URI 可直接引用
- **WHEN** URI 为 `content://media/...` 且可跨重启访问且可 seek（`getLength() >= 0`）
- **THEN** 仅存 URI（`VideoAssetAccess.Uri`），不复制

#### Scenario: 持久授权
- **WHEN** SAF 返回 URI 且 `takePersistableUriPermission` 成功
- **THEN** 存 URI（`VideoAssetAccess.Uri`），不复制

#### Scenario: 本地复制（降级）
- **WHEN** URI 不可 seek 或无法持久授权
- **THEN** 复制到 `video-assets/<sourceId>.mp4`；复制前磁盘预检（可用空间 ≥ 文件大小 + 安全余量），流式分块写临时文件，支持进度/取消，成功后原子改名，失败清理临时文件

#### Scenario: 不可用
- **WHEN** 无法读取或权限撤销
- **THEN** 标记 `Unavailable`，UI 提示重新授权/重新选择

#### Scenario: 云相册未下载
- **WHEN** `openAssetFileDescriptor` 失败或 `getLength() < 0`
- **THEN** 提示「请先将视频下载到本地」，不静默复制失败

### Requirement: 元数据读取

系统 SHALL 读取真实元数据（快速字段经 `ContentResolver.query`，精确字段经 `MediaMetadataRetriever`，轨道字段经 `MediaExtractor` 只读格式不解码）。

#### Scenario: 读取成功
- **WHEN** 视频可访问
- **THEN** `VideoMetadata` 字段齐备：durationUs、rotation、displayWidth/Height（按旋转 90/270 交换）、frameRate（VFR 估算）、containerMime、videoMime、audioMime、hasAudio、sizeBytes、hdr、seekable、modifiedMs

#### Scenario: 读取失败
- **WHEN** 文件损坏或格式无法解析
- **THEN** 导入失败，明确错误文案，不登记半成品

### Requirement: 有界缩略图

系统 SHALL 异步生成有界缩略图，不读整片到内存。

#### Scenario: 生成成功
- **WHEN** 缩略图生成请求发起
- **THEN** 用 `getScaledFrameAtTime(起点附近, OPTION_CLOSEST_SYNC, 目标宽, 目标高)`，最长边 ≤ 320px，JPEG 存 `video-thumbs/<sourceId>.jpg`

#### Scenario: 生成失败回退
- **WHEN** `getScaledFrameAtTime` 失败
- **THEN** 回退 `ContentResolver.loadThumbnail`（API 29+）；最终失败显示占位，不阻断导入

### Requirement: 素材卡展示与操作

系统 SHALL 在「视频」面板展示素材卡，并提供「更换」「移除」「重新授权」操作。

#### Scenario: 素材就绪
- **WHEN** `video != null` 且 access 为 Uri/File
- **THEN** 展示缩略图、真实名称、时长、分辨率、音轨状态、大小；URI 引用显示「引用相册文件，未复制」

#### Scenario: 更换视频
- **WHEN** 用户点击「更换视频」
- **THEN** 重新走 Picker，登记新素材，草稿引用切换；校验区间越界并提示

#### Scenario: 移除视频
- **WHEN** 用户点击「移除」
- **THEN** 解绑草稿引用，恢复纯弹幕模式；私有副本删除文件，相册原文件不动

#### Scenario: 重新授权
- **WHEN** URI 失效且用户点击「重新授权」
- **THEN** 重新走 Picker，用新 URI 更新登记表，`sourceId` 不变，指纹/版本重算

### Requirement: 失效检测

系统 SHALL 在打开前校验访问有效性。

#### Scenario: 检测到失效
- **WHEN** `persistedUriPermissions` / `openFileDescriptor` / MediaStore 查询确认 URI 失效或文件删除
- **THEN** 卡片显示「重新授权」（`access = Unavailable`），元数据降级展示

#### Scenario: 进程重启恢复
- **WHEN** 进程重启后重新打开工作台
- **THEN** 从 `assets.json` 恢复素材，调用 `verify()` 刷新有效性；失效转「重新授权」

### Requirement: 区间越界校验

系统 SHALL 在更换/移除/重新授权后重新校验 Phase 9 区间。

#### Scenario: 越界提示
- **WHEN** `exportRange.endUs > 视频 durationUs`
- **THEN** `videoRangeConflict = true`，显示警示横幅与具体数值，提示「调整时间区间」，不自动修改区间

#### Scenario: 移除后回归
- **WHEN** 视频被移除
- **THEN** 区间回归 LRC 时长语义，`videoRangeConflict` 消失

### Requirement: 旧草稿兼容

系统 SHALL 正常加载无 `video` 字段的旧草稿。

#### Scenario: 加载旧草稿
- **WHEN** `project.json` 无 `video` 字段
- **THEN** `videoSourceId = null`，呈现纯弹幕模式空状态，不迁移数据

### Requirement: 非 SDR H.264/AAC 格式处理

系统 SHALL 识别并标记非 SDR H.264/AAC 格式，允许导入但提示「合成支持待验证」。

#### Scenario: 格式待验证
- **WHEN** `hdr == true` 或 `videoMime != "video/avc"` 或 `audioMime ∉ {null, "audio/mp4a-latm"}`
- **THEN** 允许导入，素材卡显示信息横幅与格式 Chip，不静默转码、不阻断

### Requirement: 取消与清理

系统 SHALL 支持复制/读取取消，并清理临时产物。

#### Scenario: 取消复制
- **WHEN** 复制进行中用户点击「取消复制」
- **THEN** 传播 `CancellationException`，`finally` 清理临时文件，不产生半成品

## MODIFIED Requirements

### Requirement: ProjectDraft 增视频引用

`ProjectDraft` 新增 `videoSourceId: String? = null`；`ProjectDraftStore.encode/decode` 增加 `"video"` 字段，缺省 null，旧记录兼容，`version` 保持 1。

### Requirement: 工作台新增 Video 工具

`EditorTool` 枚举新增 `Video`（`Style` 后、`Canvas` 前），底部 Tab 顺序变为「样式 / 视频 / 画面 / 时间 / 导出」；新增 `VideoAssetPanel` 装配素材卡与各状态。

### Requirement: Hilt 绑定

Data DI 新增 `@Binds VideoAssets → VideoAssetStore`（以及必要的 `@Provides` 上下文/调度器依赖）。

## REMOVED Requirements

无。本期不删除任何现有功能。

## 异常处理逻辑

| 场景 | 处理 |
|---|---|
| 相册选择取消 | 返回 null，状态不变，无副作用 |
| URI 权限撤销 / 文件删除 | `verify()` 返回 null → 卡片显示「重新授权」 |
| 云相册未下载 / 不可 seek | 提示「请先将视频下载到本地」，不静默复制失败 |
| 损坏文件 / 元数据读取失败 | 导入失败，明确错误文案；不登记半成品 |
| 非 SDR H.264/AAC | 识别标记，允许导入，提示「合成支持待验证」；不静默转码 |
| GB 级文件 | 优先 URI 引用；必须复制时磁盘预检 + 进度 + 取消 + 失败清理 |
| 磁盘空间不足 | 复制前预检拦截，明确提示；不产生半成品 |
| 进程重启恢复 | 登记表持久化；重启后 `verify()` 刷新；失效转「重新授权」 |
| 更换视频区间越界 | `exportRange.endUs > 视频时长` → `videoRangeConflict=true`，提示重置/调整，不自动改语义 |
| 移除视频 | 解绑引用，恢复纯弹幕模式，区间回归 LRC 时长语义 |
| 复制/读取取消 | 传播 `CancellationException`，`finally` 清理临时文件 |

## 待确认项与假设前提

### 待确认项（需真机验证或负责人确认）

1. Photo Picker 返回 URI 的跨重启持久性在不同 OEM ROM 上可能不一致，需真机验证并据此调整「URI 引用 vs 复制」策略。
2. 磁盘预检的「安全余量」具体数值（如固定 256 MB 或文件大小的百分比）未定义，需在实现前确认。
3. VFR 帧率只能估算，`frameRate` 标注为估算值；精化留待 10.4。
4. 无音轨视频与 HDR 标记在 API 29+ 才完整可靠，API 28 使用降级字段，需真机验证降级路径。
5. 浅色主题（`WorkspaceLight`）为令牌自动映射，未单独出稿，若需浅色高保真稿需另行确认。
6. 云相册流式 URI 已确认本阶段不处理：此类 URI 导入时直接返回「请先将视频下载到本地」，不做流式复制；大文件专项以相册真实视频（58s/12.9MB）替代 GB 级验证。

### 假设前提

1. 相册中绝大多数本地视频满足「可 seek + 可持久授权」，走 URI 引用而非复制；副本为少数降级场景。
2. `sourceId` 相册导入用 `UUID.randomUUID()`；10.2 下载文件用 replay id + 版本，共用同一 `VideoAsset` 模型。
3. 真正的音频内容哈希 `audio_sha256` 由 11.2 音频提取时计算，本阶段 `fingerprint` 仅为元数据指纹，用于本地「文件是否变化」检测。
4. 媒体时间单位：内部统一 Long 微秒；API/展示边界按需转换一次。

## 测试验收标准

### 可量化验收条件

- 元数据读取：对真实 MP4（含旋转/无音轨/VFR/损坏样例）断言 `durationUs`、`rotationDegrees`、`displayWidth/Height`（旋转 90/270 交换）、`videoMime`、`audioMime`、`hasAudio`、`sizeBytes`、`seekable` 与样例事实一致。
- 缩略图：最长边 ≤ 320px；异步执行不 OOM；失败回退不阻断导入。
- 指纹：同参数稳定；任一输入字段变化导致指纹变化。
- 区间越界：`endUs > durationUs` 时 `resolve` 返回 null / `videoRangeConflict=true`。
- 磁盘预检：可用空间 < 文件大小 + 余量时拦截且不产生半成品。
- 复制：进度单调递增；取消后临时文件被清理；成功后副本可读。
- 兼容：无 `video` 字段的旧 JSON 解析为 `videoSourceId = null`。

### JVM 单元测试

- `VideoAssetTest`：模型/指纹稳定性与敏感性；旋转宽高交换。
- `ProjectDraftStoreCompatTest`：旧 JSON 无 `video` 字段兼容解析。
- 区间越界判定逻辑。

### 仪器化（真机）

- 真实 MP4 元数据准确性；缩略图有界/异步/不 OOM。
- Photo Picker URI 跨进程/重启持久性（需真机验证系统行为）。
- URI 失效 → 重新授权；移除后无残留。
- GB 级文件不复制、磁盘不足拦截、复制进度/取消/清理。
- 进程重启后素材恢复。
- 回归 Phase 9 纯弹幕导出（各背景模式、区间、B/I/U）。

### 构建与质量门禁

- `./gradlew :app:testDebugUnitTest :app:assembleDebug` 通过。
- `./gradlew :app:lintDebug` 通过。
- 连接设备后运行相关仪器化测试 `./gradlew :app:connectedDebugAndroidTest`。
