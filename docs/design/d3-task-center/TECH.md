# 技术设计 · 多来源任务视图

[需求](README.md) / [验收](UX.md)。以下为 Android 单模块增量方案，不需要修改 summarizer 服务或复制服务端状态机。

## 接入边界

在 EditorScreen 的作品分支接入独立页面和返回栈，向 ExportHistoryScreen 注入 onOpenTasks。Hilt 注入 TaskCenterViewModel，暴露单个只读 StateFlow，Compose 按生命周期订阅。仅保存筛选与不透明选择键，返回时重新校验身份。Domain 组合来源，Data 负责 I/O、来源订阅和凭据隔离。下面为拟增契约示意。

~~~kotlin
data class TaskKey(val owner: Owner, val kind: Kind, val sourceId: String)
data class TaskRow(
    val key: TaskKey, val projectId: String?, val stage: Stage,
    val bucket: Bucket, val progress: Progress?, val updatedAtMs: Long?,
    val freshness: Freshness, val reason: Reason?, val target: ResultRef?,
    val actions: Set<Action>, val version: Long
)
interface TaskSource {
    fun observe(context: ReadContext): Flow<SourceSlice>
    suspend fun execute(command: CheckedCommand): ActionResult
}
~~~

Owner 为 Device 或完整 AiAccountScope。sourceId 用结构化元组无歧义编码，禁止使用标题、URL 或列表位置。Stage 保存带来源类型的阶段，Bucket 只用于分组。Progress 区分精确、估算、计数与未知。SourceSlice 分为加载、可用、部分缺失和读取失败。version 为适配层行版本，不能替代服务端 revision。UI 只收到脱敏后的字符串资源参数和不透明目标键。

|现有来源（相对 app/src/main/java/com/pockt48/lrc_to_cc_video）|发现、去重与需补的能力|
|---|---|
|domain/repository/ReplayDownloads.kt|state 为单条，以下载 id 定位。同回放再次提交替换旧行，并用运行代次拒绝旧操作。仅 Interrupted 且 resumable 且分片和来源通过验证才进入原继续流程。cancel(id) 后等待状态流。|
|data/export/ExportCoordinator.kt、ExportJournal.kt|单次导出用任务 ID。仅展示可关联的快照；先建立批次子任务索引，批量和 AI 片段底层编码不再单列。归属未确认的底层任务暂不展示。|
|data/export/ProjectExportCoordinator.kt、ProjectExportQueueStore.kt|按项目 ID + batchId，子项加 itemId。state 只有当前视图，新增只读批量读取已知项目及默认槽最近记录的能力，合并实时更新。不能循环调用 restore 切换当前项目。将 load 的缺失和损坏分开返回。Unknown 走 recheck，未确认时封锁重做。|
|domain/ai/repository/AiAudioUploads.kt、AiProjectBindingStore.kt|states 按当前作用域过滤；用绑定的 taskId / operationId / jobId 建立别名，保留稳定行键。上传 Completed 仅说明交接，未得到云端快照时显示等待同步。|
|domain/ai/repository/AiRepository.kt|jobSnapshot 和 syncJob 按 jobId 读取。listPending 不代表全部历史，须在绑定存储补充按 scope 枚举已关联 job 的只读查询及变更通知。缺少绑定不猜测关联。复用前台同步，不为列表所有历史启动轮询。|
|domain/ai/repository/AiClipExports.kt|按 scope + jobId 读取最近队列，再按 clipId 展开。队列与分析分行。单例 cancel 无目标参数，中心只跳原页，直至支持原子校验目标。|

## 一次读取和操作

1. 由 session 生成递增会话代次。切换时同步清空旧视图、弹窗和导航事件，再 flatMapLatest 订阅新作用域。每个回调及渲染前校验代次和 owner，A→B→A 也丢弃迟到响应。无法证明归属则隐藏，设备级记录不得带出 AI 项目名。日志不输出路径、签名、令牌、请求正文或账号。
2. 应用原宿主负责幂等恢复一次；中心只观察。按来源独立捕获读取错误，继续传播 CancellationException。IO 调度器限并发读取，先发活动行，再补历史。合并时实时状态优先于旧磁盘读，云端按 AiJobSnapshotRules 合并 revision 与 resultVersion。resultSyncPending 单独提示，已有结果标明旧版。前台失联显示最后同步时间，禁止推断失败。
3. 来源依据能力生成动作。点击携带 key、version、会话代次、动作；按键互斥，在任务宿主锁内重读目标和阶段，过期返回 Stale 并刷新。无目标保护能力则跳原页重新选择。结果分 Accepted、Stale、Rejected、Unknown，Accepted 仅表示受理。取消中禁用重复点击，若完成先到则显示真实成功。超时后先读状态，禁止自动重发命令。
4. 进程重建遇到编码中断，先核对日志、发布记录和文件，确认未发布且不可续编才给从头重做入口。部分成功保留可用项，只对已确认失败项开放原重试流程。结果跳转再次检查 scope、项目、URI 读取权限或结果版本；离开未保存编辑上下文沿用原保护流程。
5. AI 创建应答丢失时保留 createOutcomeUnknown、原操作键与冻结请求。中心只导航到已绑定的核验页，不调用 submit、createJob、retryJob 或 reanalyzeHighlights。原流程按现有幂等协议核验，同键同请求，缺少凭据或快照则停止并提示。已知 jobId 只同步该任务。取消云端任务须有服务端能力及二次确认，不能承诺退费。中心首版通过原 AI 页处理。

## 历史扩展（单独审批）

若需覆盖被来源覆盖的终态，建议增加本机 noBackup 私有 Room 索引 v1。主键为 ownerPartition、kind、runId；runId 在来源接受一次运行时持久化，重试新建，恢复复用。字段仅存项目引用、来源引用、终态码、原因码、结束时间、结果引用和来源版本。按分区与结束时间降序建索引。无敏感载荷、媒体或请求副本。

来源先落终态及待索引标记，幂等 upsert 成功后清标记，重启补扫；未确认写入前不可覆盖唯一凭据。无法提供可靠交接的来源不承诺完整历史。旧数据仅回填身份与终态可靠的记录。建议每分区保留最近 30 天且最多 200 条，写后和冷启动清理，显式退出清该账号索引，切换仅隔离。只删索引，不删作品、来源日志、未决核验或计费凭据。索引损坏隔离后从可用来源重建并提示缺口。回滚关闭读取和写入，保留原任务机制。

## 跨页面接入（P1–P8）

对应 [页面改动清单与验收 X1–X8](PAGES.md)。首版无需重写导航框架。EditorScreen 的 WorkspacePage 增加 Tasks 和 TaskDetail，另设任务来源的结果模式。保持 WorkspaceDestination 三项不变。原 showTask 仅用于启动导出时进入 Render，禁止复用为统一入口。

### 共享数据与动作

- 在 Activity 范围内复用一份任务读模型。首页和作品仅订阅按权限过滤后的 TaskHighlights，活动或待处理的去重行、待处理导出引用和当前 AI 引用从同一次快照派生。历史按需读取。首页两个旧组件改为纯摘要与登录提示，不再各自计算数量。工作台保留自身状态与能力判定，只传出已验证的任务引用。
- 对齐单次导出身份。ExportState.Working 有 id 和可空 projectName，终态有 id，不能靠名字证明项目。若现有日志不能给出映射，提交处补最小的 taskId → projectId / batchId / itemId 关联，随原任务记录过期。缺少匹配时禁用跨页重做。批次和 AI 队列占用编码器时不发出额外的独立导出摘要。
- AiUploadTaskPhase.NeedsVerification 恢复后可能仅表现为 Interrupted(CreatingJob)。新增按 scope 和 taskId 读取的恢复类型（可继续、须核验、不可恢复、未知），从创建尝试记录、createOutcomeUnknown 和冻结请求可用性派生。不能从阶段名或 recoverable 单独推断。AiPanelWorkflow、AiTransferScreen 和中心共享判断，未知时先核对，禁止新键。已知 jobId 走只读同步。无 jobId 且协议需要同键重放时须在 AI 页明确说明可能完成原提交并由用户确认。查看本身永远不调用 RetryLocalUpload。
- ReplayDownloadState.Interrupted.resumable 为必要条件，分片检查由下载宿主提供。VideoAssetPanel 与详情复用同一恢复能力；原 resumeReplayDownload 对 false 直接返回，必须同步更换按钮和提示。只有原项目可执行 ResumeReplayDownload 或解析重下。
- 成片界面显式增加 ResultOrigin（新导出、作品库、任务详情），将当前 startPlayback 同时控制的播放、标题、底栏文案分开。任务来源不自动播放，不显示刚导出成功，返回按任务来源处理。GalleryViewModel 观察同一 URI 的变化；记录隐藏与源文件不可读分开建模。WorkFilter.Active 的保存值按名称兼容回退 All，避免按旧枚举下标落到文件失效。

### 路由与重建

|事件|宿主处理|
|---|---|
|OpenTasks(origin)|记录来源页和可选的项目、面板、原任务或批次引用，去重重复点击。列表与详情不挂底栏。沿用 routeState 保存首页、作品和工作台各自状态。|
|OpenDetail(key, origin)|记录是否经过列表；直接入口不构造隐藏列表。进入前验证 scope、任务代次和来源绑定，播放暂停。中心不触发下载接入或项目加载。|
|OpenTarget(key, action)|动作重新解析目标，禁止调用无参 ResumeTask 跳错分析。仅当前绑定一致才复用原 AI 页；其他任务须先能按 scope 和 ID 定向读取，否则留在详情并说明不可打开。跨项目确认后通过带唯一 requestId 的 OpenProjectTarget 定位，等项目与素材匹配后再展示目标面板，不自动提交。|
|Back|确认层 → 业务子页 → 详情 → 可选列表 → 来源。路由上下文优先于 HistoryResult 固定返回、renderFrom 和 AI 默认返回规则。若目标即来源则直接收束返回链。导出运行期间优先走取消确认，不压入中心路由。仅已停止的批次可作为中心来源，恢复时校验批次 ID。|
|恢复或失效|保存来源、筛选、列表锚点和不透明引用，禁止保存可执行命令、媒体 URI 或旧账号标题。冷启动先恢复会话与来源再解析引用。项目不匹配回首页，失效账号清除关联返回链，后台事件不覆盖当前 page。|

EditorScreen 中为 Style 保留现有 SaveableStateProvider 和暂停逻辑。为 AI 子流程在外层保存滚动位置，按会话代次隔离，并在离开账号时清理。新入口仅在无模态确认、无提交、无选择器请求时可用。若前台已有导入、模板应用或权限事务等待处理，先由原宿主完成再开放入口。不得让隐藏的 LaunchedEffect 消费另一条路由的目标。

## 导出必须在前台 · 实施约束

现有 ExportService.startForeground 管理服务与通知，不能证明用户仍停留在导出页面。保留编码器、服务、日志及发布核对机制，另加按运行 ID 绑定的前台条件。以下为拟实施方案。

1. 权限齐备并显示进度界面后，宿主确认 Activity 在前台、屏幕可交互且未锁定，才允许开始。项目批次及 AI 片段队列在首项前占用同一导出会话。权限回调迟到时重新检查，不在后台启动。保持屏幕常亮直到会话结束。
2. Activity 失去交互前台即关闭新帧、发布和下一项的准入；仅弹窗、配置重建等短暂切换不直接判定为用户取消。确认离开应用、进入后台或锁屏时撤销该次运行资格，先冻结调度再停止当前编码，释放资源。配置重建只允许同一运行身份重新绑定，无法保留编码上下文则中断。不能只依赖 Composable 销毁或服务通知。进程消失由日志核对兜底。
3. ExportService、ProjectExportCoordinator、AiClipExports 实现共用前台判断，覆盖准备、编码循环、保存前和队列切项。显式取消与系统中断分开持久化，禁止把后台中断直接落成用户取消。停止等待资源清理期间不开放新导出。迟到的回调不得停止新会话。
4. 已跨过发布提交点先对账。已发布项保留，未知项只开放核对。未发布且已清理的当前项标中断，未开始的保留未执行语义，须补齐来源模型及编解码兼容。返回前台不自动继续、重排或重试。用户确认后仅从头重做未完成项。通知取消仍可请求原宿主停止。

设备验收覆盖单次、合并、分别导出和 AI 片段。逐项测试切应用、锁屏、旋转、权限对话框、分屏失焦、发布临界点、进程重建及批次切项竞态，检查后台无新编码提交、无下一项启动、相册无重复文件。前台要求不改变下载服务或云端分析的运行策略。
