# Issue #150 [D3-06] 回放下载与导出异常处理

## 已实现内容

### 回放下载联动

- `EditorViewModel` 将回放下载状态严格绑定当前项目来源（`currentReplayTaskId`），其他项目/其他回放的下载不会串入当前项目。
- 查看下载任务详情不替换当前底片、不切换当前项目：`TaskDetail` 的 `OpenSource / ResumeDownload` 仅在当前项目来源链接任务 ID 与任务一致时打开视频面板，否则提示“原回放项目不是当前项目”，不静默切换。
- `VideoAssetPanel` 在当前项目存在匹配的回放下载任务时显示“任务详情”（`video.replay-task-detail`），返回时保留项目编辑状态、播放头与暂停状态（不触发项目重载）。
- 下载完成后继续按原逻辑复用已下载素材；同一回放复用 `reusableAssetId` 缓存能力。

### 断点续传与重新解析

- 新增 `ReplayResumeRules` + `ReplayResumeEvidence`：必须同时满足
  1. 当前状态为 `Interrupted` 且 `resumable=true`；
  2. journal 任务 ID 与当前任务一致；
  3. journal 回放来源存在且 liveId 匹配当前项目回放；
  4. 分片文件名匹配合法索引（无前导零/非数字），索引唯一且小于 journal 分片总数；
  5. 每个 `.ts` 分片非空、长度为 188 字节整数倍，且每个 TS 包同步字节均为 `0x47`（遍历整个文件）；
  6. 权威 journal 清单存在同索引、同长度、同 SHA-256 的完成证据（`structureValid` 与 `integrityConfirmed` 均通过）。
- 新增 `ReplaySegmentInspector`（纯文件校验，可 JVM 测试）与 `ReplaySegmentManifest`（证据编解码/SHA-256）；下载器分片完成后回调协调器持久化分片证明。旧记录缺少权威清单或来源身份时保守不视为可信。
- **PR #157 最终定向修复（P1：HLS 分片来源身份）**：`ReplaySegmentProof` 增加 `urlFingerprint`（规范化完整 URL 含全部查询参数的 SHA-256，不持久化原始签名 URL）与 `mediaSequence`（解析 `#EXT-X-MEDIA-SEQUENCE`，缺省按 RFC 8216 为 0 + index）。`ReplaySegmentReuse.canReuse` 仅当索引、来源身份、media sequence、长度、SHA-256 与 TS 结构全部一致才复用；相同 index 但 URL/media sequence 变化时即使旧文件 SHA-256 仍匹配也拒绝复用并仅重下该分片。
- 分片 `.ts.part` 残片文件名绑定来源身份，播放列表变化不会错误续写旧残片；显式“重新下载”保留 journal 与已验证分片，按当前播放列表逐片复核，不再无条件清空整个任务；协调器按当前分片索引过滤过期证明并串行合并并发完成证明。
- `ReplayDownloadCoordinator.checkResumable` 读取权威状态 + journal + 分片证据后返回结论；`ReplayDownloads.checkResumable` 只读接口供 UI 调用，不触发网络解析或下载。
- 点击“继续下载”时 ViewModel 重新校验；协调器 `submit` 在检测到同任务 `Interrupted` 时再次校验，校验失败抛错并保留原分片；下载器仅复用与当前播放列表身份及权威证明匹配的现有分片，否则仅重新下载当前任务该分片。
- UI 状态：`Checking` 仅显示“正在检查分片…”且无操作按钮；`Available` 才显示“继续下载”；`NeedsReparse` 明确提示分片不可用并显示“重新下载”。
- 点击“继续下载”时再次执行 `checkResumable` 复核，只有通过才提交；不通过则切换为 `NeedsReparse`，不把重新下载描述为断点续传。
- “重新下载”先丢弃旧分片与 journal（显式用户动作），再走原 `resolveReplayVideo` 解析与确认流程；确认弹窗使用独立文案说明不会复用分片、不会替换当前底片、不会覆盖已有有效成片。

### 下载取消与竞态

- `EditorViewModel` 对 `CancelReplayDownload` 按任务 ID 去重（`replayCancelRequests`），状态为 `cancelling` 时忽略重复请求。
- `ReplayDownloadCoordinator` 的 `markCancelling` 幂等；`ReplayDownloadService.cancel(id)` 仅取消当前 active 且 id 一致的任务，已完成/已替换任务收到旧取消请求时直接忽略。
- 迟到状态按 `currentReplayTaskId` 隔离，不写入其他项目；下载完成与取消竞态以 coordinator 实际终态为准。
- 跨项目同名回放由任务 ID `replay-<liveId>` + 当前项目来源匹配双重约束。

### 导出异常恢复

- 任务详情为失败/中断的导出提供“前往原项目”（`OpenProject`）、“返回原流程核对”（`Recheck`）与符合条件的“前往原项目重试”（`Retry`），不直接调用导出协调器。
- 跨项目打开前弹出确认框（`d3_task_project_switch_title/message`），提示当前项目可能有未保存编辑、将保留当前草稿且不会自动导出；确认后通过既有 `OpenProjectTarget` 加载原项目。
- 原项目不存在时显示明确错误，不改变当前项目。
- `Unknown`（`export_result_unknown`）在 `TaskActionRules` 与 `TaskDetailScreen` 中禁止直接重试，仅允许核对/返回原流程；批量任务回到原项目后由既有 `ProjectExportBatchContent` 仅重试符合条件的未完成项。
- 重新导出仍必须走原前台导出入口与既有 `ExportForegroundSession` / `ExportAdmissionGate` / `ExportJournal` / `VerifiedOutputRegistry` / `ExportArtifactVerifier` 门禁，本批未绕过或放松任何门禁。

## 验收条件逐项结果

| 验收条件 | 结果 | 证据 |
| --- | --- | --- |
| 仅有效分片且可续传时显示继续，否则重新解析确认 | PASS | `ReplayResumeRulesTest`（5 类证据 + 分片损坏/丢失/截断）、`D3RecoveryUiTest` |
| 查看任务不替换底片、不切换项目 | PASS | `EditorScreen` 回放来源匹配校验；`replayNotCurrentMessage` 提示；未新增自动替换路径 |
| 返回保持播放头和暂停状态 | PASS | 任务详情打开不触发 `EditorViewModel` 项目重载；播放器暂停逻辑沿用 `EditorScreen` 离开 Style 页面暂停；真机回归通过 |
| 取消双击、目标被替换、完成抢先不误操作 | PASS | 取消请求按 ID 去重；`ReplayDownloadService.cancel` 仅作用于匹配 active ID；`ReplayDownloadCoordinator.markCancelling` 幂等 |
| 未知项仅核对；重做回原项目确认并进入前台导出 | PASS | `TaskActionRulesTest`、`D3CrossPageUiTest`、`ExportResultScreen`/任务详情无自动重导；原项目确认弹窗 |
| 批量部分成功重试与跨项目隔离 | PASS（既有+路由） | 任务详情跳原项目既有批次面板（`ProjectExportUiTest` 通过）；项目切换确认弹窗 |
| 下载中断/分片丢失/地址失效/重解析确认 | PASS（本地/规则/UI/真机） | `ReplayResumeRulesTest`、`D3RecoveryUiTest`、截图 `14_replay_reparse_required.png`；`ReplayResumeDeviceTest` 真机使用真实 journal/分片目录验证续传门禁、后续 TS 包损坏、完整包边界截断、非法索引、校验后文件变化及提交前复核 |
| P2-03 分片完整性保守策略 | PASS | 结构有效与完整性已确认字段分离；缺权威清单 `integrity_unconfirmed`；实际提交前协调器复核失败保留分片且不进入下载 |
| P1 最终审核：分片来源身份绑定 | PASS | `ReplaySegmentSourceIdentityTest`（10 项，含相同 index 不同 URL 且 SHA-256 相同拒绝复用、media sequence 变化拒绝、查询参数变化拒绝、历史 manifest 缺身份丢弃、单分片失效仅重下该片、并发完成不丢证明、残片身份隔离）；`HlsMediaPlaylistTest` 新增 3 项；`ReplayResumeDeviceTest` 并发证明合并真机通过 |
| 真实导出媒体校验 | PASS（继续验证） | `Ue07ProjectExportDeviceTest` 5 项真实导出，产物 ffprobe/ffmpeg 全量解码 OK、PTS 单调、0 黑段 |

## 剩余限制

- `checkResumable` 只校验本地权威 journal 与分片，不在进入详情时访问远端播放列表；远端链接失效时由原下载链路失败并落在 `Failed`，用户再走“重新下载”。这是为了避免查看任务产生网络请求。
- 真实回放源网络下载与远端链接失效注入尚未执行（NOT TESTED），需在 #152 中用可控服务补充。
