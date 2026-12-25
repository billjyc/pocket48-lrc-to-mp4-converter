# 直播关联证据

标识和指纹仅列前缀。创建时间取自任务资料，不能代替直播日期。三条 live_id 均据既有生产核查为 NULL，本次结果接口未返回此字段。三条 projectId、标题及开播日期均未知。Job 1 有用户指定的直播号，Job 2、3 的直播号未知。

|任务 / 创建时间|jobId|生产 sourceId|有记录的 assetId|时长 ms|指纹|来源与评级|
|---|---|---|---|---:|---|---|
|1 · 12-23 20:26:54|job_bdf42dd5|ef754c4d|未证实|8871734|1b028361a9|B，用户指定 134224…0640 并确认时长|
|2 · 12-23 18:43:32|job_3530abbb|15143821|未证实|964063|e6e4275b3d|B，用户指定 134224…0640 并确认时长|
|3 · 12-20 19:46:50|job_cfe18c57|260f1883|260f1883|241604|04b93874ee|C，相册 muke…4min.mp4，原片 12…mp4|

## Job 1 补充核查

用户明确提供直播 ID（报告仅保留首六尾四位）。使用完整十进制字符串查询生产 by-live，返回的直播号一致，状态 not_found，job_id 为空。该结果只表明当前账号未查到对应任务，无法判断直播号本身是否正确。两仓已跟踪 docs 与本机临时 ai04 日志未命中完整直播号。用户随后确认该直播原视频时长为 02:27:51.734，与生产结果 8871734 ms 一致。按人工确认的直播号和时长评为 B 级。未独立测量原视频，仍缺 asset.id 到直播号的直接证据，不列入回填清单。

## Job 3 的证据边界

Android docs/management/ai-int/evidence/g3-g4-real-20261220 下 app-upload-task.json 的完整 job_id、source_id 命中，asset_id 与生产 source_id 完全一致。生产完整指纹在该文件、app-snapshot.json、app-operations.json、backend-readonly-evidence.json 均命中。G3-G4-real-device-acceptance-report.md 记录从已有回放截取 02:00–06:00 再导入相册。按报告指定 MediaStore 行复核文件名及 241604 ms 一致。未找到原直播标识，片段起点也不同，不能套用整场时间轴。

## Android 源码核对

- data/ai/upload/AiAudioUploadCoordinator.kt 261–263、1277–1280 将 availableAsset.id 和 fingerprint 用于任务，liveId 单独来自请求。生产 source_id 不能直接解析为直播号。
- data/video/VideoAssetStore.kt 使用 noBackupFilesDir/video-assets/assets.json。指纹由文件名、大小、修改时间、时长和尺寸等元数据生成，不能单独证明直播来源。
- data/replay/ReplayDownloadCoordinator.kt 455 注册 replay:<liveId>。ReplayDownloadJournal.kt 的 last_replay_download.json 可含 liveId、assetId、标题及开播时间，仅代表最近记录。
- data/settings/ProjectDraftStore.kt 使用 active-project/project.json 和按 UUID 存放的草稿，可保存 replay.liveId。AiProjectBindingStore.kt 202–225 存 project_id、asset_id、可选 job_id、live_id。
- di/AiModule.kt 143–193、280–290 将快照、操作、审核、绑定、上传及任务分别放在 no_backup/ai 下 snapshots、operations、reviews、project-bindings、uploads、upload-tasks。FileAiStores.kt 按作用域及哈希文件名存储，文件名搜索不足以排除命中。
- EditorScreen.kt 113、308–320 使用 AiPanelState.kt 的回放信息、分享链接或素材来源。AiWorkspaceViewModel.kt 995 起校验直播上下文，2480 起可从绑定或素材恢复。现有逻辑无法从孤立 UUID 推断直播。
