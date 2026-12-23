# D3-09 数据来源与保留规则清单（Issue #153）

- 审计基线：`main` @ `a61373b`（本轮只读审计，无生产代码改动）
- 参考设计：[README.md](README.md)、[TECH.md](TECH.md)、[UX.md](UX.md)
- 审计方法：逐项阅读生产源码、持久化编解码、Hilt 装配、Manifest/备份规则与相关单元测试/仪器化测试；不以类名或设计稿推断实际行为。
- 结论标注约定：**【代码已验证】** 直接来自当前源码；**【测试已验证】** 有现存自动化测试覆盖；**【设计建议】** 本轮评审建议，尚未实施；**【未验证】** 无代码或自动化证据；**【待所有者决策】** 需要产品/项目所有者确认。

## 1. 总体结论（代码已验证）

1. 当前没有 Room/SQLite/数据库。所有本地持久化均为 `AtomicFile` JSON、`DataStore Preferences`、`PreferenceDataStoreFactory` 或应用私有目录文件（`noBackupFilesDir`）。`android:allowBackup="false"`，`backup_rules.xml` 与 `data_extraction_rules.xml` 排除云备份及设备迁移。
2. D3 任务中心不是独立历史库，而是对现有来源的**只读聚合视图**：
   - `TaskCenterReadModel.observe()` 按当前 `AiAccountScope` 订阅设备级与账号级来源，切换账号递增 generation 并拒绝迟到切片。
   - 五个来源：`ReplayDownloads`、`SingleExport`、`ProjectBatches`、`AiTasks`、`AiClipExports`（`domain/task/TaskCenterModels.kt`、`data/task/TaskCenterDataSources.kt`、`di/TaskCenterModule.kt`）。
   - 设计稿 [TECH.md](TECH.md) 中的「noBackup 私有 Room 索引 v1」「每分区最近 30 天且最多 200 条」「显式退出清该账号索引」均**未落地**，仅为设计提案。
3. 各来源现有保留规则以「覆盖式单条/单项目/单任务」为主：
   - 回放下载只保留最近一条 journal 与一个可续工作目录；
   - 单次导出只保留 `last_export.json` 最近一条，且会被批量/AI 片段导出覆盖；
   - 项目批量导出每个项目只保留最近一批；
   - AI 上传任务、幂等日志、快照、绑定、审核、片段导出队列、重分析保护均按账号分目录无限累积，未发现任何批量清理调用点。
4. 当前不存在任何「自动清理终态历史」的任务或定时器；仅存在业务收敛清理（例如项目批量已确认终态后清理底层 task journal、AI 上传完成/取消后清理任务音频临时文件、回放成功删除分片、项目显式删除写 tombstone 并清理关联文件）。
5. 账号隔离已由 #146 完成并有测试覆盖；但任务中心两个 AI 来源的内存缓存 `cache[scopeKey]` 以及 `AiClipExportCoordinator.queues` 不会在退出登录时清空，仅靠内存生命周期结束回收（见 §4.6）。

## 2. 数据来源矩阵

> 作用域中的「设备」指不依赖 AI 账号的本机数据；「账号」指完整 `AiAccountScope(server.baseUrl, normalizedAccount)`，目录键为 `sha256(scope.key())`。  
> 「当前保留规则」以当前分支代码为准；「是否可清理」中的「不可自动清理」不等于禁止用户显式删除作品。

| 数据来源 | 稳定身份 | 作用域 | 终态类型 | 当前保留规则 | 是否可清理 | 清理风险 |
|---|---|---|---|---|---|---|
| 项目草稿 / 用户作品（`noBackupFilesDir/active-project/`：`project.json`、`<uuid>.json`、`<uuid>.lrc`、`backups/<id>.v1.json`、`migrations/<id>.json`、`tombstones/<id>.json`、`corrupt/`） | 项目 UUID（`ProjectDraft.id`）；旧记录按来源派生确定性 UUID，不按同名合并 | 设备 | 用户显式删除写 tombstone；损坏隔离到 `corrupt/`；v1 迁移中断可重放 | 无自动淘汰；归档记录与源文本长期保留；显式删除写 tombstone 并删除记录/源文本/归档/v1 备份/迁移日志；tombstone 写入后未见清理代码 | **不可自动清理**；仅用户显式删除 | 删草稿/源文本=直接丢失用户作品与必要关联；tombstone 被清理可能导致已删项目复活；损坏文件被删会丢失人工恢复证据 |
| 最近项目索引（`workspace_preferences` DataStore 的 `recent_lrc_sources`） | `source`（Link/File/VideoProject）+ 可选 `projectId` | 设备 | 用户移除最近项 / 随项目删除移除 | 无 `projectId` 的旧记录按 `RecentImportRules.Limit = 5` 截断；带 `projectId` 的记录不被数量上限丢弃；`repairIndex` 按稳定 ID 幂等校正 | 仅显式删除或随项目删除 | 删除索引不删作品本体，但会让入口消失；旧无 ID 记录自动合并只允许「同来源唯一候选」 |
| 视频素材登记表与私有副本（`video-assets/assets.json`、`video-assets/pending-delete.json`、`video-assets/<id>`、`video-thumbs/`、`background-images/`） | `VideoAsset.id`（UUID）；回放素材 `sourceId = replay:<liveId>` | 设备 | 登记/失效（URI 不可读标 Unavailable）；删除经 `remove()` 或 relink 切换为 URI 后延迟清理 | 无自动淘汰；显式 `remove()` 或 relink 清理；租约未归还会进入 pending-delete 并在下一次持锁读写时补删；删除项目不会删除素材登记或副本 | 仅显式移除 / relink 清理；**不可按任务历史自动清理** | 删除素材会让草稿、AI 上传记录与待恢复任务失去原片；pending-delete 若误删正在导出的副本会破坏导出 |
| 回放下载 journal（`last_replay_download.json`） | `id = replay-<liveId>` | 设备 | `active` / `saved` / `failed` / `cancelled`；重启后 `active` 按分片情况转为 `Interrupted` 或 `Idle` | 单文件单记录；每次提交覆盖上一条；成功/取消/失败写终态；`discard(id)` 清 journal 与工作目录；`restore()` 会 `pruneExcept` 其他目录 | 仅当前记录与显式 `discard`；**不可自动按时间/数量清理** | 覆盖或清理 journal 会丢失断点续传依据；失败/取消保留的分片可达 GB 级；`discard` 与正在运行任务互斥 |
| 回放分片工作目录（`replay-downloads/<taskId>/segments/*.ts`、`joined.ts`、`output.mp4`） | 任务目录名 `replay-<liveId>` | 设备 | 成功删除整个目录；失败/取消删除派生文件保留分片；启动 `restore()` 删除除保留任务外的孤儿目录 | 无时间/容量上限；保留对象取决于 journal 最近一条是否为 failed/cancelled；其余目录在 `restore()` 时回收 | 成功/孤儿可自动清理；失败/取消分片需用户 `discard` 或重新下载收敛 | 误删可续分片会导致「继续下载」失败；未清理的失败分片长期占用存储；分片与 journal 必须成对判断 |
| 单次导出 journal（`last_export.json`） | `ExportJournal.Record.id`（任务 ID） | 设备 | `saved` / `failed` / `cancelled` / `interrupted` / `active`（重启对账后收敛） | 单文件最近一条；任何导出（含项目批量、AI 片段）都会写 `last_export.json`；列表仅当最近记录为 `Single` 来源时展示；损坏时 `read()` 抛错，单次来源返回 `journal_unreadable` | 不主动清理；仅被下一次导出覆盖 | 覆盖后单次导出历史不可追溯；`active` 记录是未确认发布对账依据，清理前必须确认是否已发布；损坏时不能凭全局状态猜归属 |
| 导出任务旁路日志（`export-task-journal/<taskId>.json`） | 任务 ID（文件名安全化） | 设备 | 与 `Record.status` 相同 | `batchId != null` 时写入；项目批量在终态写盘成功、恢复对账成功或失败中止后调用 `clearTaskRecord(taskId)` 清理已确认项；AI 片段导出 `source = AiClip` 但未发现 task journal 写入/清理路径；无目录级孤儿清扫 | 项目批量已确认终态项可条件清理；**孤儿文件无清理机制** | 未确认发布/状态未知项若清理会失去对账依据；孤儿文件长期累积；清理必须在终态持久化之后 |
| 导出诊断心跳（`last_export_diagnostics.json`） | 最近一次导出 taskId | 设备 | 心跳/卡死诊断，非任务终态 | 单文件覆盖写；不参与任务中心历史 | 可清理/覆盖，但当前无清理调用 | 仅诊断用途；删除不影响作品，但会影响卡死复盘 |
| 项目批量导出队列（`project-exports/<safeProjectId|default>.json`） | `projectId`（或 `default`）+ `batchId`；子项 `itemId` | 设备（通过项目引用间接关联设备作品） | 批次 `active` / 停止；子项 `Pending` / `Running` / `Succeeded` / `Failed` / `Cancelled` / `Unknown` | 每项目单文件、最近一批覆盖上一批；`ProjectExportQueueStore.clear()` 存在但当前源码无调用点；项目删除不清理该文件；`readAll()` 全量枚举目录，损坏文件作为 errors 返回 | 已确认终态批次可条件清理；**未决 Unknown、运行中、项目仍被作品引用时不可自动清理** | 清理 Unknown 会丢失对账证据并可能重复导出/重复发布；项目删除后遗留队列会在任务中心成为孤儿行并带「打开项目」动作；覆盖会丢失上一批追溯 |
| AI 凭据（`ai/credentials.bin`，AES-GCM 加密） | 单文件内保存 `server + account + accessToken + expiresAtMs` | 设备文件，内容绑定单账号 | 登录成功写入；登出/过期/401/文件损坏或不可解密时清除 | 显式 logout、会话过期、401 失效与不可读凭据会 `clear()`；无自动保留期 | 失效/损坏可清除；**不能在存在未决核验任务时被自动清理策略提前删除** | 删除凭据会阻断未决创建/核验任务的原账号恢复；若用户在未决任务中被登出，需重新登录同一账号才能继续核验（现状即如此） |
| AI 上传任务记录（`ai/upload-tasks/<scopeHash>/<taskHash>.json`） | `taskId`（UUID）+ scope | 账号 | `Extracting` / `Extracted` / `Declaring` / `Uploading` / `Verified` / `CreatingJob` / `NeedsVerification` / `Interrupted` / `Completed` / `Failed` / `Cancelled` | 每任务一文件，按 taskId 覆盖更新；**未发现 `delete` 调用点**（仅接口/测试替身实现）；含冻结创建请求快照、来源 URI、内联弹幕，但不含令牌/OSS 签名 URL；损坏时 `list()` 返回整体 Unreadable，`load()` 返回 Unreadable | 已完成/取消/确定失败且无未决核验的记录可条件清理；`NeedsVerification`、`createOutcomeUnknown`、`CreatingJob` 未决、`Interrupted` 可恢复记录**不可自动清理** | 删除待核验记录会绕过「同键核验」保护，可能导致重复创建/重复计费或身份丢失；`list()` 任一损坏会让整个账号识别为不可读；长期累积占用存储且含用户弹幕/来源路径 |
| AI 幂等操作日志（`ai/operations/<scopeHash>/<journalKeyHash>.json`） | kind + operationId（journalKey） | 账号 | `Pending` / `Succeeded` / `Failed`；附带 `uncertain`、`dispatched` | 记录随操作 CAS 更新；明确失败的普通记录可能被 CAS 删除；Succeeded、uncertain、Pending 长期保留；无批量清理；损坏 fail-closed | `Failed` 且已确定可清理性低；`Pending`/`uncertain`/`Succeeded` 在保留期内不可自动清理 | 删除成功键会失去幂等重放保护；删除不确定记录会让系统生成新键重发，可能重复创建/计费；损坏记录必须保留并阻断新请求 |
| AI 任务快照（`ai/snapshots/<scopeHash>/<jobHash>.json`） | `jobId` + scope | 账号 | 云端状态枚举（含 Completed / Cancelled / Failed / PartialFailed 等）；附加 `resultSyncPending` | 每 job 单文件按 revision/version 规则覆盖；`listReadOnly` 逐文件读取并将损坏记入 errors；`load` 损坏按缓存缺失；无删除调用点 | 已完成终态且结果已持久/不再需要离线查看的快照可条件清理；存在待同步、待核验或未决结果时不可清理 | 删除会让离线结果不可见、任务中心行消失；若 resultSyncPending 或结果版本待收敛，删除后只能依赖服务端重新拉取；损坏按缺失处理，不能反过来推断任务失败 |
| AI 项目绑定（`ai/project-bindings/<scopeHash>/<taskHash|opHash>.json`） | `taskId` 或 `operationId` | 账号 | 绑定 `projectId`/`assetId`/`fingerprint`/`jobId`/`resultVersion`/`reviewRef` | 每操作/任务一文件；taskId 到达后合并删除同 operationId 的待确认文件；`deleteByTask` 存在但当前无调用点；绑定目录损坏逐条计入 errors；项目删除不清理绑定 | 已终态且无未决操作、对应项目仍可安全识别时可条件清理；待核验/待同步/项目仍关联记录不可自动清理 | 删除绑定会丢失任务→项目/资产的合法关联，导致无法恢复项目上下文或误关联新项目；不能按项目名猜测归属 |
| AI 高光审核记录（`ai/reviews/<scopeHash>/<jobHash>.json`） | `jobId` + scope | 账号 | 审核条目状态（未审/接受/拒绝/裁剪区间等） | 每 job 单文件覆盖保存；损坏 fail-closed 返回 Unreadable；无删除调用点 | 无未决审核、结果已被后续版本取代且用户不再追溯时可条件清理；待审/编辑中不可清理 | 删除会丢失用户人工审核结果与裁剪区间，可能造成付费重分析或重复审核；不能从云端结果倒推审核结论 |
| AI 片段导出队列（`ai/clip-exports/<scopeHash>/<jobHash>.json`） | `jobId` + scope；子项 `clipId` | 账号 | 子项 `Pending` / `Running` / `Succeeded` / `Failed` / `Cancelled`；队列 `active` / 停止；队列记录含 `loadError` | 每 job 单文件；每次重新开始/重试覆盖为最近队列；损坏返回 `Unreadable` 并在列表计入 errors；无删除调用点 | 已停止、无运行项、无未知发布且用户不再需要重试时可条件清理；运行中/未知结果/未处理失败项不可自动清理 | 删除会丢失失败重试、已成功 URI 与冻结片段快照；与作品 MediaStore 文件是两回事；覆盖会丢失上一次该 job 的导出追溯 |
| AI 重分析保护记录（`ai/reanalysis-guards/<scopeHash>/<jobHash>.json`） | `jobId` + scope | 账号 | 未确认/不确定重分析操作保护 | 每个 job 单文件；仅当 `operationId` 匹配时 `clearIfOperation` 删除；损坏/不可读抛异常并保留原文件（fail-closed）；无批量清理 | 仅匹配操作完成后清理；未确认/损坏记录**不可自动清理** | 删除保护会放行重复的付费重分析或覆盖旧结果；损坏时删除会失去「不确定操作」证据 |
| AI 上传临时音频（`ai/uploads/<scopeHash>/<taskHash>/<audioCacheKey>.m4a`） | scope + taskId + 源指纹/处理参数 hash | 账号 | 无独立终态，随上传任务阶段清理 | 完成（已有 jobId）/取消/部分失败时删除任务文件；可重试失败/中断/进程死亡可能保留；无启动时孤儿目录清扫 | 任务终态且不可恢复时可清；未决任务所需的已提取音频不可清 | 误删可恢复任务音频会造成重复提取；进程死亡残留可能长期占用空间；清理必须按 scope+taskId 精确删除 |
| 应用偏好与默认样式（`workspace_preferences`、`video_settings`、`custom_templates.preferences_pb`、`background-images/`） | 设备偏好键 / 模板 ID / 图片 ID | 设备 | 非任务历史；用户设置/模板 | 用户显式修改/删除；`BackgroundImageFiles` 启动时只清扫 `draft-` 前缀临时图；模板与项目背景不自动淘汰 | 仅用户显式清理/替换 | 误删会影响创作默认值、自定义模板或项目背景；不应纳入任务清理策略 |
| 相册成片（MediaStore Video） | MediaStore URI | 设备/系统相册 | 用户作品文件 | 发布后由相册管理；应用不主动删除；任务终态不删除文件 | **绝不可由任务清理自动删除** | 删除即删除用户成片；任务历史/来源记录只是引用，不是文件本体 |
| 任务中心内存态（`TaskCenterViewModel.uiState`、`AiAnalysisTaskSource.cache`、`AiClipExportTaskSource.cache`、`AiClipExportCoordinator.queues/scopeByKey`、`AiAudioUploadCoordinator._states/flows`） | 进程内对象/内存 Map | 混合 | 非持久化 | 账号切换时 ViewModel 净化 UiState、上传协调器清空 `_states/flows`；两个 AI 来源的 `cache[scopeKey]` 与剪辑导出 `queues` 未见退出清理；进程死亡即消失 | 可随退出清理（设计建议） | 不清理会造成旧账号行在内存中滞留（当前 UI 层有作用域过滤，未见跨账号展示）；清理时不得误删持久化未决记录 |

## 3. 各来源状态机与终态映射

### 3.1 回放下载（`ReplayDownloadCoordinator` / `ReplayDownloadJournal`）

- 状态：`Idle`、`Working`、`Saved`、`Failed`、`Cancelled`、`Interrupted`。
- 持久化：单条 journal，字段含 `id/liveId/playlistUrl/title/startedAtMs/downloadedBytes/segmentCount/completedSegments/assetId/status/message/segmentManifest`。
- 生命周期：提交即覆盖 journal 为 `active`；成功删除分片并写 `saved`；失败/取消删除派生大文件、保留分片；重启 `restore()` 对 `active` 且存在分片转 `Interrupted`，无分片清理目录转 `Idle`；失败/取消目录在下次 `restore()` 中保留，其余目录 `pruneExcept` 回收。
- 任务中心映射（`ReplayDownloadTaskSource`）：仅当前 `state` 一行；`Failed`/`Interrupted` 进 `Pending`；`Saved`/`Cancelled` 进 `Finished`；不读取历史多条。
- **代码已验证**：`ReplayDownloadJournal.kt`、`ReplayDownloadCoordinator.kt`、`ReplayDownloadFiles.kt`、`data/task/TaskCenterDataSources.kt`。
- **测试已验证**：`ReplayDownloadCoordinatorStartFailureTest`、`ReplayNetworkRecoveryTest`、仪器化 `ReplayResumeDeviceTest` / `RealHlsProcessDeathDeviceTest` 等覆盖恢复、失败回滚与续传证据。

### 3.2 单次导出（`ExportCoordinator` / `ExportJournal`）

- 状态：`Idle`、`Working`、`Saved`、`Failed`、`Cancelled`、`Interrupted`。
- 持久化：`last_export.json` 最近一条；`batchId != null` 时另写 `export-task-journal/<taskId>.json`；`ExportJournal.write()` 无论来源都会覆盖 `last_export.json`。
- 任务中心映射（`SingleExportTaskSource`）：只接受 `ExportSource.Single`（含旧版 `batchId/itemId` 兼容推导），忽略 `Working`；若实时终态任务 ID 与 journal 不一致、journal 缺失/损坏，则拒绝凭全局 `ExportState` 猜测归属；损坏返回 `journal_unreadable` 来源失败。
- **代码已验证**：`ExportJournal.kt`、`ExportCoordinator.kt`、`SingleExportTaskSource`。
- **测试已验证**：`TaskCenterDataSourcesTest.singleExportSourceShowsOnlyStoppedNonBatchRowsAndDistinguishesCorruptJournal`、`TaskCenterDataSourcesReviewFixTest.singleExportSourceUsesPersistedIdentityAndFailsClosedWithoutAuthoritativeJournal`、`exportSourceDecodeKeepsLegacyCompatibilityAndSafeUnknown`。

### 3.3 项目批量导出（`ProjectExportCoordinator` / `ProjectExportQueueStore`）

- 状态：批次运行/停止；子项 `Pending`、`Running`、`Succeeded`、`Failed`、`Cancelled`、`Unknown`。
- 持久化：每项目一个 `project-exports/<projectKey>.json`，保存冻结 `ProjectExportBatchSpec`（样式、时间线、片段、输出名等）与批次状态；新的 `start()` 直接 `store.save(record)` 覆盖同项目上一批；终态/恢复时对已确认项清理底层 task journal；`Unknown` 项保留底层日志用于继续对账。
- 任务中心映射（`ProjectBatchTaskSource`）：`readAll()` 枚举目录并合并实时停止批次；仅停止批次显示；`batch.projectId` 提供项目引用与「打开项目」动作，但没有校验项目是否仍存在。
- **代码已验证**：`ProjectExportQueueStore.kt`、`ProjectExportQueueCodec.kt`、`ProjectExportCoordinator.kt`、`ProjectBatchTaskSource`。
- **测试已验证**：`ProjectExportCoordinatorTest`（覆盖取消、恢复对账、未知项阻断重试、终态写盘失败保留日志、同项目切换等）、`TaskCenterDataSourcesTest.projectBatchSourceEnumeratesAllProjectsReadOnlyAndDistinguishesCorruptRecord`。

### 3.4 AI 上传与云端分析（`AiAudioUploadCoordinator` / `DefaultAiRepository` / 各 AI Store）

- 上传状态：`Working` / `Completed` / `Failed` / `Cancelled` / `Interrupted`；持久记录阶段含 `NeedsVerification`、`CreatingJob`、`createOutcomeUnknown`、`createAttempted`、`createRequestSnapshot`。
- 行归并：`AiTaskRowMapper` 以绑定 `taskId` / `operationId` / `jobId` 将上传记录与云端快照归并为一行；上传 `Completed` 但无快照显示「等待云端快照」而非成功；`NeedsVerification` / `createOutcomeUnknown` 只开放原页核验，不自动重试。
- 持久化：上传任务记录、操作日志、快照、绑定均按 scope 分目录；`AiAnalysisTaskSource` 在每次触发时 `listReadOnly` 全量扫描三类文件并合并。
- **代码已验证**：`AiTaskRowMapper.kt`、`AiAnalysisTaskSource`、`AiModule.kt`、`DefaultAiRepository.kt`、`FileAiStores.kt`、`AiProjectBindingStore.kt`、`AiUploadTaskStore.kt`。
- **测试已验证**：`AiTaskRowMapperTest`、`AiTaskRowMapperRecoveryTest`、`TaskCenterDataSourcesTest.aiAnalysisSourceMergesBindingAndKeepsAccountIsolationAndReadOnlyFailureFallback`、`TaskCenterDataSourcesReviewFixTest.aiAnalysisMergesBindingUpdateAndDeleteWithoutDuplicateRows`、`AiLocalStoresTest`、`AiProjectBindingStoreTest`、`AiUploadTaskStoreTest`、`AiAudioUploadCoordinatorTest`、`DefaultAiRepositoryTest`。

### 3.5 AI 片段导出（`AiClipExportCoordinator` / `FileAiClipQueueStore`）

- 队列：按 scope + jobId 保存最近一次片段队列；子项状态 `Pending` / `Running` / `Succeeded` / `Failed` / `Cancelled`；`active` 队列不进入任务中心，仅停止后显示。
- 持久化：每 job 单文件覆盖；保存完整片段快照（弹幕、样式、时间区间、冻结输出配置）；损坏返回 `Unreadable`。
- **代码已验证**：`AiClipExportCoordinator.kt`、`AiClipStores.kt`、`AiClipExportTaskSource`。
- **测试已验证**：`AiClipStoresTest`、`AiClipExportCoordinatorTest`、`TaskCenterDataSourcesTest.aiClipExportSourceReturnsOnlyStoppedQueuesAsBatchRowsWithChildren`、`TaskCenterDataSourcesReviewFixTest.aiClipSourceIsAccountScopedAndDoesNotDuplicateDeviceSingleExport`。

## 4. 账号隔离、A→B→A 与退出清理证据

### 4.1 作用域定义

- `AiAccountScope(server: AiServiceAddress, account)`；`normalizeAiAccount` 去首尾空白并转小写；`scope.key()` 为 `server.baseUrl + "\n" + account`；文件目录使用 `sha256Hex(scope.key())`。不同服务地址或账号即不同分区（`domain/ai/model/AiServiceAddress.kt`、`data/ai/store/FileAiStores.kt`、`data/ai/upload/AiUploadFiles.kt`）。

### 4.2 任务中心读模型与 ViewModel

- `TaskCenterReadModel.observe()`：`session.activeScope.distinctUntilChanged()` → 递增 generation → `flatMapLatest` 取消旧来源；聚合前校验切片 generation 与 owner；AI 切片要求 `aiScope != null && owner.scope == aiScope`。
- `TaskCenterViewModel`：会话变化时 `sanitizeForSession` 立即从缓存 UiState 移除旧账号 AI 行、错误与选择；切换/过期/退出清空 AI 详情选择；设备行保留；仅存在 UI 订阅时启动读取。
- **测试已验证**：`TaskCenterReadModelTest.accountSwitchClearsPreviousAccountImmediatelyAndRejectsLateResponses`、`logoutOrExpiredScopeClearsAiRowsButKeepsDeviceRows`、`TaskCenterViewModelTest.aToBToAQuickSwitchRejectsFirstASessionLateResultAndClearsDetailOnLogout`、`switchingAccountClearsOldAccountDetailAndKeepsDeviceRows`、`resubscribeAfterAccountSwitchDoesNotReplayOldAccountUiState`、`accountSwitchDuringFirstReadDiscardsOldScopeData` 等。

### 4.3 退出登录实际行为

- `DefaultAiRepository.logout()`：推进 `sessionEpoch`、`sessionState = LoggedOut`、清空 `activeToken` 与 capabilities、仅 `credentials.clear()`，随后尝试远端 logout；**不删除**任何 AI 任务记录、快照、绑定、审核、队列、幂等日志或重分析保护。
- `AiAudioUploadCoordinator`：会话 scope 变化时同步清空内存 `_states` 与 `flows`；不删除持久记录。
- `TaskCenterViewModel` / `ReadModel`：退出时立即撤下旧账号 AI 行与详情，保留设备行；重新登录同账号后可从持久记录恢复。
- **测试已验证**：`DefaultAiRepositoryTest.loginStoresCredentialsQueriesCapabilitiesAndLogoutClearsEverything`、`logoutClearsLocalCredentialsEvenWhenServerCallFails`、`AiAudioUploadCoordinatorTest.differentAccountTaskVisibilityAndLogoutAreIsolatedImmediately`、`TaskCenterViewModelTest` 相关用例、`Ai02CacheAndAccountDeviceTest.persistentAccountsAreIsolatedAndReloginRestoresOwnCache`（仪器化）。

### 4.4 A→B→A 与同名项目

- 任务行稳定键包含 owner（含完整 scope）与 kind/sourceId，不依赖标题；`TaskCenterAggregator` 按 `TaskKey` 去重；同名不同项目保持隔离（`TaskCenterAggregatorTest.sameTitleDifferentProjectsStayIsolatedAndBatchChildrenDeduplicate`）。
- 旧账号迟到回调由 generation + owner 双重拒绝；`AiWorkspaceViewModel`、`AiAudioUploadCoordinator`、`DefaultAiRepository` 另有各自会话代次/epoch 保护。
- 限制：真实后端账号系统与跨设备隔离未验证（见 [account-isolation.md](../../management/d3-04/account-isolation.md) 的声明）。

### 4.5 项目/账号关联边界

- 项目草稿、视频素材、回放、单次导出、项目批量导出为设备级数据，不按 AI 账号分区。
- AI 绑定记录含设备项目 ID，但记录本身按账号分区保存；这保证切换账号看不到旧账号 AI 任务，同时不修改其他账号数据。
- **风险**：项目删除流程（`EditorViewModel.deleteCurrentProject/deleteRecentProject`）只删草稿、最近索引、回放任务，不清理项目批量导出队列、AI 绑定、AI 片段队列与视频素材；项目批量队列文件在任务中心仍会被 `readAll()` 枚举（见 §5 差异）。

### 4.6 内存态未清点（设计建议）

- `AiAnalysisTaskSource.cache` 与 `AiClipExportTaskSource.cache` 以 `scope.key()` 为键持有上一个账号的行，直至进程结束；当前仅在查询时按 scope 取用，未见泄漏到其他账号 UI，但不符合「退出仅保留必要状态」的最小化原则。
- `AiClipExportCoordinator.queues` / `scopeByKey` 也按 scope+jobId 持有内存队列，未见会话切换清理。
- **设计建议**：未来实施清理时，在会话切换/退出时清空上述内存缓存与队列映射（不影响磁盘持久记录）；需新增测试断言。

## 5. 与设计稿的差异和已有风险（代码已验证）

| 编号 | 设计稿 / Issue 预期 | 当前实际 | 影响 | 处理建议 |
|---|---|---|---|---|
| G-01 | [TECH.md](TECH.md) 历史扩展建议本机 noBackup 私有 Room 索引 v1 | 无 Room/SQLite，任务中心为只读聚合现有 JSON/DataStore 来源 | 无法承诺完整终态历史；来源覆盖即丢失历史 | 本轮不实施；作为待所有者决策的独立实现项 |
| G-02 | [TECH.md](TECH.md) 建议每分区保留最近 30 天且最多 200 条 | 无任何清理期限或数量上限 | AI 任务记录/快照等长期累积；无容量依据 | 标记为待产品决策；本轮不建议直接套用 30/200 |
| G-03 | [TECH.md](TECH.md) 建议显式退出清理该账号索引 | 实际退出只清凭据与内存，保留全部账号持久数据 | 与「未决凭据/任务不得自动清理」边界存在潜在冲突（若未来对索引外数据执行） | 退出只清理内存/可重建索引，且豁免未决记录；持久记录默认隐藏不删除 |
| G-04 | 项目删除后任务中心不应出现不可用关联 | 项目批量队列文件未随项目删除清理，仍可被列表枚举并显示「打开项目」 | 孤儿任务行、打开已删项目失败 | 待批准后增加只读有效性标记或显式清理策略；不可直接删除 Unknown 记录 |
| G-05 | 任务来源应可追溯最近一次导出 | `ExportJournal.write()` 总会覆盖 `last_export.json`；项目批量/AI 片段导出覆盖后单次导出行被过滤 | 单次导出历史仅保留最近一次且可能被其他来源挤掉 | 属于既有设计取舍；完整历史需独立索引审批 |
| G-06 | 损坏记录应可与空记录区分 | 多数 Store 已区分缺失/损坏；但 `FileAiUploadTaskStore.list()` 任一记录损坏会使整个账号 list 返回 Unreadable；`FileAiSnapshotStore.load()` 损坏按缺失 | 损坏可能导致任务中心整源不可读或单行暂时缺失 | 保持 fail-closed；重建方案见清理与恢复文档 |
| G-07 | 退出应清理非必要内存 | AI 来源 `cache[scope]` 与剪辑导出 `queues` 未随退出清理 | 内存滞留旧账号行 | 纳入后续清理实现与测试矩阵 |
| G-08 | 删除作品不触发重做 | 项目删除不清理 AI 绑定/队列；任务中心仍可能显示对应 AI 任务，但绑定项目已不存在 | 打开项目/恢复上下文可能失败；不会自动重做 | 保持「不自动重做」；关联失效需显式展示与安全兜底 |

## 6. 本轮验证边界

- **代码已验证**：上述全部存储位置、单例/覆盖/删除调用点、账号分区键、任务中心只读聚合与退出行为。
- **测试已验证**：§2/§3/§4 列出的现有单元测试与仪器化测试名称均来自当前测试源码；本轮未重新执行 Gradle 测试（任务禁止修改生产代码，且本轮交付为设计评审文档）。
- **未验证**：真实后端多账号并发与真实服务端数据隔离、真实生产数据量分布、不同 Android 版本文件系统配额/行为、跨设备迁移（Manifest 已禁止备份与迁移）。
- **待所有者决策**：是否保留完整终态历史、保留期限/数量、退出是否清理历史索引、孤儿记录与项目删除关联策略、未来是否引入 Room 索引。


## 7. 术语澄清：登录凭据与未决任务恢复凭据

本文中的「未决凭据」统一指**未决任务的恢复/核验依据**，不指登录凭据文件。两者必须严格区分：

- **登录凭据**：`ai/credentials.bin`，保存当前会话所需的认证信息；用户显式登出、会话过期或认证失效时，按既有逻辑清除。
- **未决任务恢复/核验依据**：上传任务记录、冻结创建请求快照、幂等键及 `Pending/uncertain` 操作日志、待核验状态等。它们用于防止重复创建/重复计费并恢复原请求，登出、切换账号及历史清理均不得自动删除。

重新登录同一 `AiAccountScope` 后，应继续使用原任务身份与原幂等键进行核验；不得因登录凭据被清除而生成新任务或将未知结果改判为失败。
