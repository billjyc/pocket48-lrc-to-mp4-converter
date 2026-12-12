# Phase 10.2 · 回放下载「完整形态」设计

版本：v1（待评审）。配套：

- 权威设计：`01-design.md`（v2.1，尤其决策 4）
- 已落地子集：`04-video-download-entry.md`（视频 Tab 空态内联入口，2026-12-12 真机 E2E 通过）
- 本文件：在子集之上补齐「录播入口 + 回放信息卡 + 草稿回放引用 + 任务隔离/恢复」的完整形态

## 0. 关系与范围

「子集」只做视频 Tab 内联下载：在编辑页按需从 `currentSource` 解析 `liveId`，不改变导入入口与草稿结构。真机已端到端验证通过。

「完整形态」把回放信息前移到导入阶段并持久化到草稿，使编辑页能显示回放信息卡（封面/标题/主播/直播时间/清晰度），并把下载任务与当前项目绑定。本文件只做设计，代码分步实施。

## 1. 已落地与 E2E 结论（2026-12-12）

已验证（真实短回放 `1338557969588883456`，8:19）：视频 Tab 内联「下载回放视频」→ 真实解析 → 确认 → 前台服务下载 → FFmpeg remux → 校验 → 登记 → 自动挂载为合成底片；磁盘 `assets.json` 与 `last_replay_download.json` 一致。

E2E 中发现的问题（本设计需处理）：

| 问题 | 现状 | 完整形态处理 |
|---|---|---|
| remux `.partial` 未清理 | 中断后残留 1.5–1.9GB | 已在 `ReplayDownloadFiles.deleteDerived` 修复 |
| 下载状态全局共享 | 别的项目的中断卡片会串到当前项目视频 Tab | 按项目/`liveId` 过滤任务状态 |
| 续传显示「已下载 0 B」 | 续传只统计本次新增字节 | 用已有分片累计字节初始化进度 |
| 编辑页需从链接反解 `liveId` | 子集在视频 Tab 现场解析 | 导入阶段解析并持久化 `ReplayInfo` |
| 进程被杀后重启无续传入口 | `restore()` 可还原 `Interrupted`，但全局串台 | 绑定到当前项目并可见「继续」 |

## 2. 完整形态目标

1. **导入即录播**：导入页粘贴口袋48回放分享链接 → 解析 `ReplayInfo` → 同步读取弹幕（LRC）→ 建项目 → 落编辑页视频 Tab。
2. **回放信息卡**：视频 Tab 显示封面、标题、主播、直播开始时间；主按钮「下载回放视频」，次按钮「从相册导入」。
3. **草稿持久化**：`ProjectDraft` 保存 `ReplayInfo`；重新打开项目不重复解析。
4. **任务隔离**：下载状态按 `taskId = replay-<liveId>` 与当前项目回放绑定；无关项目不显示他人任务卡片。
5. **可靠恢复**：进程重启后，当前项目显示「下载已中断 · 继续」；继续走分片复用；失败/取消可重试；成功自动挂载。
6. **清理**：成功删除工作目录；失败/取消/中断保留分片、删除派生产物（含 remux `.partial`）。

## 3. 数据与状态模型

### 3.1 Domain

```kotlin
// domain/model/ReplayInfo.kt（新增）
internal data class ReplayInfo(
    val liveId: String,
    val title: String,
    val streamerName: String,
    val startedAtMs: Long,
    val playlistUrl: String,        // 已解析的 media playlist
    val coverUrl: String?,          // 封面（可空，取 getLiveOne 字段）
    val displayName: String,        // 标题_主播
)
```

`ReplaySourceResolver.resolve(liveId)` 现有返回 `ReplayMediaSource`；完整形态将其升级/包装为含 `coverUrl` 的 `ReplayInfo`（或在 `ReplayMediaSource` 增 `coverUrl` 字段，保持单一模型）。倾向：**复用 `ReplayMediaSource` 并新增 `coverUrl: String? = null`**，避免两套模型。

### 3.2 ProjectDraft

```kotlin
// data/settings/ProjectDraftStore.kt 的 ProjectDraft
val replay: ReplayInfo? = null   // 新增；旧草稿缺省 null
```

加载草稿时：`replay != null` → 直接填充编辑页信息卡；`replay == null` 且 `source is Link` → 兼容走子集逻辑（视频 Tab 现场解析）。

### 3.3 EditorUiState

```kotlin
val replayInfo: ReplayInfo? = null,              // 信息卡数据
val replayDownloadable: Boolean = false,         // 保留：currentSource/回放可下载
// replayDownload 改为「与当前项目相关」的视图状态
val replayDownload: ReplayDownloadState = ReplayDownloadState.Idle,
```

关键：`replayDownload` 的映射规则从「直接镜像全局 `state`」改为「仅当 `state` 属于当前项目时才映射」。判定：

```kotlin
fun visibleState(global: ReplayDownloadState, current: ReplayInfo?): ReplayDownloadState =
    when (global) {
        is Working -> if (current != null && global.source.liveId == current.liveId) global else Idle
        is Saved/Failed/Cancelled/Interrupted -> if (current != null && global.id == taskId(current.liveId)) global else Idle
        Idle -> Idle
    }
```

进一步：`Saved` 自动挂载只在 `awaitingReplayAsset`（本项目发起）时执行；`restore()` 的 `Interrupted` 只在匹配当前项目时显示。

## 4. 页面与交互

### 4.1 ImportScreen（导入即录播）

- 输入框语义改为「直播分享链接或 LRC 地址」，保持不变；点击「读取链接」：
  1. 若为口袋48回放链接 → `resolve(link)` 得 `ReplayMediaSource(+cover)` → 同时 `LrcSource.fetch(link)` 读取弹幕。
  2. 解析失败（无回放/`review=false`/无视频流）→ 链接错误提示，但仍允许以「纯弹幕」继续（仅 LRC）。
  3. 成功 → 建 `ProjectDraft(replay=…)` → 自动进入编辑页视频 Tab。
- 新增：解析中的信息预览（标题/主播/封面）可选，非必需。

### 4.2 视频 Tab 回放信息卡

```
[封面 16:9]
标题（如 唠会_BEJ48-李祉瑶）
主播 · 直播开始时间
[ 下载回放视频 ]（主）   [ 从相册导入 ]（次）
隐私说明
```

- `replayInfo == null`：沿用现有空态（选择视频 + 下载回放视频，子集行为）。
- `Working`：进度卡（阶段/字节/分片/百分比 + 取消）。
- `Saved`：自动切到视频卡片（现有 `VideoCard`）。
- `Failed/Cancelled/Interrupted`：信息卡下方结果卡（标题与重试），`Interrupted` 文案「已保留分片，继续会断点续传」。

### 4.3 进度显示修正

续传时用工作目录已有分片总字节初始化 `downloadedBytes`，避免「已下载 0 B」。

## 5. 恢复 / 清理 / 隔离

- 启动：ViewModel `init` 先 `restore()` 再订阅；`restore()` 已可把 ACTIVE 任务还原为 `Interrupted`。
- 隔离：见 §3.3 的 `visibleState`；不相关项目不显示。
- 清理：成功 `deleteTask`；失败/取消/中断 `deleteDerived`（已含 remux `.partial`）；剩余超出保留期的孤儿任务目录可在下次启动或设置页提供「清理下载缓存」。
- 前台服务：保持 dataSync FGS；进程被杀后靠 journal + 分片续传恢复。

## 6. 兼容与迁移

- 旧草稿无 `replay`：不回填、不迁移；打开时 `replayInfo=null`，走子集行为（链接来源仍可现场解析下载）。
- `sourceId` 维持 `replay:<liveId>`，版本由 `VideoAsset.version` 计数；重复下载复用分片并新增版本，不覆盖旧素材。
- 不改 applicationId / 签名 / 已有模板与历史作品。

## 7. 实施拆分（建议顺序）

1. **P1 任务隔离**（小改动、价值高）：引入 `visibleState` 过滤 + 续传字节修正；补单测。解决 E2E 发现的串台。
2. **P2 回放信息持久化**：`ReplayMediaSource` 增 `coverUrl`；`ProjectDraft.replay`；导入时解析并落草稿。
3. **P3 信息卡 UI**：视频 Tab 信息卡 + 主/次按钮；`replayInfo` 驱动。
4. **P4 恢复体验**：当前项目「继续」入口、孤儿任务清理。
5. **P5 可选**：导入页解析预览、清晰度选择（当前真实样本为单码率 media playlist，暂无多清晰度）。

## 8. 验收

- 导入回放链接 → 自动落视频 Tab 信息卡（封面/标题/主播/时间）。
- 关闭重开项目，信息卡仍在（草稿持久化）。
- 下载全阶段进度/取消/失败/中断；中断后「继续」断点续传；成功自动挂载。
- 任务隔离：A 项目的中断/进度不显示在 B 项目。
- 失败/中断后无 `.partial` 残留（≤ 分片保留空间）。
- 真机端到端：短回放 + 长回放各一次，输出可播放、元数据正确、可进入合成导出。
- `./gradlew :app:testDebugUnitTest :app:assembleDebug`、`:app:lintDebug` 通过。

## 9. 风险

- 长回放（1.5–2GB）在 remux 期间对前台稳定性要求高；进程被杀依赖 journal+分片恢复，需真机验证「继续」体验。
- 封面字段在 `getLiveOne` 中的可用性/URL 鉴权需实测；缺失时信息卡降级为纯文字。
- 设备厂商后台管控可能杀死 FGS；需在真实机型上验证任务续存。
- 信息卡与现有空态并存时的状态分支较多，需以 `EditorUiState` 单一真源 + `visibleState` 规则收敛。

## 10. P4 后续补充与第二轮真机验证（2026-12-12）

第一轮真机验证（短回放 `1338557969588883456`）暴露两处覆盖缺口，本轮补齐：

1. **首页列表删除也释放分片**：`deleteRecentProject` 删除非当前项目的最近记录时，若其 `taskId` 与当前项目不同，调用 `ReplayDownloads.discard`。当前项目正在使用的任务不释放。
2. **启动回收孤儿目录**：`ReplayDownloadCoordinator.restore()` 增加 `ReplayDownloadFiles.pruneExcept(keepTaskId)`，只保留 journal 跟踪的任务目录；快照丢失、旧版本残留、已放弃的目录一律删除（此类目录没有任何续传入口）。

第二轮真机验证（长回放 `1338565085405974528`，1:12:51 / 1.5GB / 731 分片）：

- 断点续传：38 分片中断后「继续下载」跳过下载阶段，直接拼接 → remux → 校验 → 登记 → 自动挂载，任务目录删除。
- 长回放稳定性：下载、拼接、remux、校验、登记全程同一进程（`pid` 未变化），此前「remux 期间进程重启」未复现。
- 跨 `liveId` 任务隔离：A 项目处于「下载已中断」时，B 项目视频 Tab 不显示该卡片。
- 孤儿回收：手工创建 `replay-orphan-test/` 后重启进程，目录被删除；journal 跟踪的任务目录在重启后保留。
- 终态核对：`last_replay_download.json` 为 `saved`、731/731、`assetId=a9c3f60c…`；`assets.json` 记 `sourceId=replay:1338565085405974528`、`durationUs=4371019000`、`sizeBytes=1526755645`、`video/avc + audio/mp4a-latm`、`seekable=true`。

### 10.1 首页删除路径的真机验证步骤

真机上多个最近项目的标题可能相同（都由链接派生），无法靠肉眼区分「哪一行是哪场回放」，因此用预置现场 + 目录观测的方式验证：

1. `adb shell am force-stop <包名>`，在 `no_backup/replay-downloads/replay-<liveId>/segments/` 造一个分片，并写一份 `status=active` 的 `last_replay_download.json`，指向该 `liveId`。
2. 启动应用：`restore()` 应保留该任务目录（journal 跟踪）并进入 `Interrupted`，即排除「孤儿回收误删」的干扰。
3. 保持当前项目为**另一场回放**（`active-project/project.json` 的 `source` 与步骤 1 的 `liveId` 不同）。
4. 在首页逐个点项目行右侧「…→删除」，每删一行检查 `no_backup/replay-downloads/` 与 `last_replay_download.json`。
   - 删掉其他回放的行：目标目录与快照必须原样保留（防误删）。
   - 删掉步骤 1 那场回放的行：目录被删除，快照被清空（`discard` 生效）。
5. 首页顶部还有一行「当前项目」（有草稿时才出现），删除它会先弹「草稿和编辑设置将被删除」确认框，走 `DeleteCurrentProject` 链路，同样释放分片；「最近项目」行则直接走 `DeleteRecentProject` 且不弹框。

2026-12-12 实测结论：删除「最近项目」中「唠会」一行后 `replay-downloads/` 变空、`last_replay_download.json` 消失；删除其他行时目标目录未被误删；删除顶部「当前项目」行走确认框链路。


