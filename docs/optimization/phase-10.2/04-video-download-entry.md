# Phase 10.2 · 视频 Tab 回放下载入口 — UI 接入设计（补充）

版本：v1（待评审）。仓库：Android `:app`。

配套权威文档（冲突时以权威文档为准，本补充只做 UI 接线的细化与纠偏）：

- `docs/optimization/phase-10.2/01-design.md`（v2.1，权威，尤其 §4.5 UI 改动、§5.3 状态与事件、§10 决策）
- `docs/optimization/phase-10.2/design/00-design-spec.md`（v2.1，高保真 UI 规范，尤其画板 04–11）

## 0. 背景与范围

Phase 10.2 的**下载/remux 引擎已实现并落地**（`data/replay/` 全套：解析、HLS 分片下载、拼接、FFmpeg remux、校验、登记、前台服务）。当前缺口是 **UI 层尚未接线**：编辑页「视频」Tab 仍只有本地相册导入，没有「下载回放视频」入口。

本补充只覆盖「编辑页视频 Tab 的回放下载入口、确认弹窗、进度卡、终态与 ViewModel 接线」这一块（对应 `01-design.md` §4.5 中尚未落地的部分）。不改动已实现的下载引擎、remux、登记与前台服务。

## 1. 现状差距（已 Read 核对）

### 1.1 已实现（Data 层，直接复用）

| 组件 | 位置 | 职责 |
|---|---|---|
| `Pocket48Replay.liveId` / `mediaUrl` | `data/lrc/Pocket48Replay.kt` | 分享链接 → `liveId`；`getLiveOne` → 媒体地址校验 |
| `ReplaySourceResolver.resolve(liveId)` | `data/replay/ReplaySourceResolver.kt` | `liveId` → `ReplayMediaSource`（标题/主播/播放列表） |
| `ReplayDownloadCoordinator` | `data/replay/ReplayDownloadCoordinator.kt` | 单任务状态机、进度、`submit(source)`、`cancel`、`restore()`、`state: StateFlow` |
| `ReplayDownloadService` | `data/replay/ReplayDownloadService.kt` | dataSync 前台服务 + 通知进度/取消 |
| `VideoAssets.adopt(file, displayName, sourceId)` | `domain/repository/VideoAssets.kt` | 登记下载产物为素材（access=File） |

### 1.2 未实现（本次范围）

- `EditorUiState` / `EditorUiEvent`：无任何回放下载相关状态与事件。
- `EditorViewModel`：未注入下载协调器，未解析当前回放链接，未订阅下载状态。
- `VideoAssetPanel`：空态只有「选择视频」，无下载入口/确认/进度/终态。
- `ReplayModule`：已绑定 `ReplayRemuxer`，但**没有**面向上层的 `ReplayDownloads` 契约与绑定。

### 1.3 与 01-design §5 的契约偏差（重要）

权威文档 §5.1/5.2 规划的 `ReplayInfo` / `ReplayVariant` / `ReplayDownloadRequest` / `VideoAssets.importDownloaded` 与最终落地代码不一致。实际落地契约为：

| 权威规划 | 实际落地 | 说明 |
|---|---|---|
| `ReplayInfo` + `ReplayVariant`（多清晰度） | `ReplayMediaSource`（单播放列表） | 真实样本为单码率 media playlist，无清晰度列表（U3） |
| `ReplayDownloadRequest(variantIndex, version, …)` | `submit(source: ReplayMediaSource)` | 任务 ID 由 `liveId` 派生，续传由分片复用实现 |
| `ReplayDownloadState.Running{Downloading,Remuxing,Verifying}` | `Working{…progress…}` + `ReplayDownloadStage{Preparing,Downloading,Assembling,Remuxing,Verifying,Publishing}` | 阶段更多，含 `Assembling` |
| `Paused` / `retryable` | 无（`Cancelled`/`Failed`/`Interrupted`） | 未做排队/断网自动暂停/失败细分 |
| `VideoAssets.importDownloaded` | `VideoAssets.adopt(file, displayName, sourceId)` | 已实现并绑定 |
| `sourceId = "replay-<liveId>-v<version>"` | `sourceId = "replay:<liveId>"`（版本由 `VideoAsset.version` 计数） | 与 `domain/model/VideoAsset.kt` 注释一致 |

本补充以**实际落地代码**为准，不要求回退到权威规划的旧契约。

## 2. 本次决策

- **入口位置**：视频 Tab 空态内联（本会话负责人确认）。下载按钮与「选择视频」并列，仅当当前项目来源为合法口袋48分享链接时显示/可用。
- **最小增量**：本次不改 `ImportScreen` 的链接输入语义，也不改草稿 `ProjectDraft`（不新增 `replay` 引用）。下载所需 `liveId` 在视频 Tab 内按需从 `currentSource`（`CommentSource.Link.address`）解析得到。
- 与权威设计的关系：权威 `01-design.md` 决策 4 的完整形态是「ImportScreen 粘贴链接 → resolve + 随解析下载 LRC → 建项 → 落视频 Tab 信息卡」。本补充是该完整形态的**可独立交付子集**（仅视频 Tab 下载接线），不阻断后续按权威设计补齐 ImportScreen/信息卡。

## 3. 交互流程（状态机）

```
视频 Tab 空态
  ├─ currentSource 非 Link / 非合法回放链接 → 仅「选择视频」（现状不变）
  └─ currentSource == CommentSource.Link 且 downloadable(address)
        [下载回放视频] 点击 → ResolveReplayVideo
             → 解析中(replayResolving)
             → 解析成功 → 确认弹窗(replaySource: 标题/主播)
                    ├─ 取消 → 回空态
                    └─ 开始下载 → 提交任务 → 进度卡(Working 各阶段)
                           ├─ 取消 → Cancelled → 可重试
                           ├─ 失败 → Failed → 可重试
                           ├─ 中断(进程被杀) → Interrupted → 可续传提示 + 重试
                           └─ 成功(Saved) → verify 素材 → 设为当前底片 → 正常 VideoCard
```

## 4. UI 设计

### 4.1 空态入口（改 `VideoAssetPanel.kt:153-186` `VideoEmptyCard`）

在现有「选择视频」按钮下方，新增 `OutlinedButton`「下载回放视频」，仅 `replayDownloadable` 时显示。其余布局（图标/标题/提示/隐私说明）不变。

### 4.2 解析中

`replayResolving` 时，空态卡片切换为 `CircularProgressIndicator` + 「正在解析回放链接…」。

### 4.3 确认弹窗（`replaySource != null`）

```
标题：下载回放视频
正文：直播标题、主播（replaySource.title / streamerName）
提示：将下载到本地素材库，并自动作为当前合成底片
按钮：[开始下载] / [取消]
```

### 4.4 下载进度卡（`replayDownload is Working`）

复用现有 `VideoCopyProgress`（`VideoAssetPanel.kt:216-246`）的进度条样式。阶段文案映射 `ReplayDownloadStage`：

| 阶段 | 文案 | 进度 |
|---|---|---|
| Preparing | 正在准备 | 不确定 |
| Downloading | 正在下载分片 x/y（`totalBytes` 非空时显示字节/百分比） | 总量未知则不确定 |
| Assembling | 正在拼接分片 | 不确定 |
| Remuxing | 正在封装 MP4 | `processedMediaUs / totalMediaUs` |
| Verifying | 正在校验视频 | 不确定 |
| Publishing | 正在保存素材 | 不确定 |

底部「取消下载」；`cancelling` 时禁用并显示「正在取消…」。

### 4.5 终态

- **Saved**：不额外弹提示，直接 `videos.verify(assetId)` 并切到现有 `VideoCard`（复用 `importVideo` 的后半段）。
- **Failed / Cancelled / Interrupted**：`WorkspaceMessage(error=true)` + 「重试」。`Interrupted(resumable=true)` 提示「已保留已下载分片，可继续」。

## 5. 域层契约

新增 `domain/repository/ReplayDownloads.kt`，保持 `UI → Domain ← Data`：

```kotlin
internal interface ReplayDownloads {
    /** 分享链接是否为合法可下载的回放链接（不触发网络）。 */
    fun downloadable(address: String): Boolean

    /** 解析链接 → 媒体来源（查 getLiveOne，网络）。 */
    suspend fun resolve(address: String): ReplayMediaSource

    /** 提交下载；内部启动前台服务。 */
    suspend fun submit(source: ReplayMediaSource)

    /** 取消进行中任务。 */
    fun cancel(id: String)

    /** 下载状态流；ViewModel 在 init 先 restore() 再订阅。 */
    val state: StateFlow<ReplayDownloadState>

    /** 进程重启后恢复上次任务。 */
    suspend fun restore()
}
```

Data 层新增 `ReplayDownloadsImpl`（`@Inject`：`ReplaySourceResolver` + `ReplayDownloadCoordinator` + `@ApplicationContext Context`），在 `ReplayModule` 用 `@Binds` 绑定。要点：

- `downloadable(address)`：`Pocket48Replay.liveId(address.toHttpUrlOrNull()) != null`。
- `resolve(address)`：解析 `liveId` 后委托 `ReplaySourceResolver.resolve(liveId)`。
- `submit(source)`：委托 `coordinator.submit(source) { id -> context.startService(ReplayDownloadService.intent(context, id)) }`。
- `cancel(id)`：`context.startService(ReplayDownloadService.cancelIntent(context, id))`。

## 6. UI 状态与事件

### 6.1 `EditorUiState` 新增字段

```kotlin
val replayDownloadable: Boolean = false,               // currentSource 派生
val replayResolving: Boolean = false,                  // 解析中
val replaySource: ReplayMediaSource? = null,           // 确认弹窗数据
val replayDownload: ReplayDownloadState = ReplayDownloadState.Idle,
val replayError: String? = null,                       // 解析/提交错误
```

### 6.2 `EditorUiEvent` 新增事件

```kotlin
data object ResolveReplayVideo : EditorUiEvent      // 点击「下载回放视频」→ 解析
data object ConfirmReplayDownload : EditorUiEvent   // 确认弹窗确认
data object DismissReplayConfirm : EditorUiEvent    // 关闭确认弹窗
data object CancelReplayDownload : EditorUiEvent    // 取消下载
data object DismissReplayResult : EditorUiEvent     // 关闭错误/结果提示
```

### 6.3 `EditorViewModel` 改动

- 构造器注入 `ReplayDownloads`。
- init 里 `replayDownloads.restore()` 后订阅 `state` 映射到 `replayDownload`。
- `replayDownloadable`：`currentSource is CommentSource.Link && replayDownloads.downloadable(address)`，在 `load()`/建项/删项时更新。
- `ResolveReplayVideo` → `resolve(address)` → `replaySource = source`；失败写 `replayError`。
- `ConfirmReplayDownload` → `submit(source)`。
- 收到 `Saved`：`videos.verify(assetId)` → `saveVideoReference(id)` → 更新 `video`/`exportMode`/`videoRangeConflict`（复用 `importVideo` 后半段）。

## 7. 字符串资源（`res/values/editor_workspace_strings.xml` 新增）

`video_download_replay`（下载回放视频）、`video_resolving_replay`、`video_download_confirm_title`、`video_download_confirm_hint`、`video_download_start`、`video_download_cancel`、各阶段文案（准备/下载/拼接/封装/校验/保存）、`video_download_retry`、`video_download_interrupted`、`video_download_error`。

## 8. 边界与异常

- 普通 LRC 链接 / 本地文件来源：不显示下载按钮。
- 解析失败（链接过期、无回放、无视频流、`review=false`）：`replayError` 展示，可重试。
- 已有任务在跑：`submit` 抛 `ReplayDownloadException` → 展示错误，不重复提交。
- 下载成功后素材 `sourceId = replay:<liveId>`，重复下载同场回放复用分片续传（引擎已支持）。
- 进程重启：`restore()` 还原 `Interrupted`，UI 提示可续传。

## 9. 验收清单（后续实现时）

- 合法回放链接显示入口、普通链接不显示；解析/确认/取消无副作用。
- 下载全阶段进度、取消、失败、断网/空间不足、进程重启续传。
- 成功后素材自动成为当前底片且可进入合成/导出。
- JVM 单测：`replayDownloadable` 派生逻辑、`ReplayDownloadsImpl.resolve` 的 liveId 解析与错误分支；ViewModel 用 Fake `ReplayDownloads` 验证事件 → 状态映射。
- 命令：`./gradlew :app:testDebugUnitTest :app:assembleDebug`、`./gradlew :app:lintDebug`。

## 10. 与权威设计的关系 / 后续

- 本补充是 `01-design.md` 决策 4 完整形态（ImportScreen 录播入口 + 视频 Tab 信息卡）的**可独立交付子集**，避免在最小增量中改 ImportScreen 与草稿结构。
- 后续若按权威设计补齐，需：`ImportScreen` 输入改录播链接语义、`ProjectDraft` 增 `replay` 引用、`EditorUiState.replayInfo` 信息卡（封面/主播/直播时间/清晰度）、建项落视频 Tab。本补充的 `ReplayDownloads` 契约与事件可直接复用。
