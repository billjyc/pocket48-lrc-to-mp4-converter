# #100 技术设计 · 幕刻 Android

目标路径为开始创作 → 直播链接、直播 ID 或本地视频 → 同一工作台 → 相册。普通用户全程可离线编辑已有素材，无登录依赖。#83、#97 与 1e010df 是已有基础。#101–105、#107–108 为首期，#106 单独交付。#37 全局任务中心、字幕、HDR、正式签名、服务部署另行安排。以下新增契约是实现提案。源码根为 app/src/main/java/com/pockt48/lrc_to_cc_video/。

## 1. 所有权与接线

| 现有入口 | 改造责任 | 必须保持 |
|---|---|---|
| ui/editor/EditorScreen.kt | 项目路由、系统权限和选择器、生命周期、全屏覆盖层。消费一次性 OpenTarget(projectId, panel, jobId?, requestId) | 首页、作品、模板、设置及分享返回栈 |
| ui/editor/EditorWorkspaceScreen.kt | 常驻顶栏、CanvasHost、Transport、Timeline、PanelHost、PanelBar。旧 TimeTab 的时长、偏移和区间归入剪辑下的「时间设置」，画面沿用布局编辑器 | 画布外层 keyed by projectId，切换面板不重建播放器 |
| EditorViewModel / EditorUiState | 项目、剪辑、选区、保存状态及导出确认的唯一写入口，使用只读 StateFlow | 既有样式、项目 FPS、模板时间保护、纯弹幕 |
| ui/ai/AiWorkspaceViewModel.kt | 保留登录、授权、上传、审核、重试和结果。抽出可嵌入 AiPanelContent，事件上送宿主定位、加入、重新关联 | 现有 API、服务开关、账号隔离及限制重复计费逻辑 |
| data/settings/ProjectDraftStore.kt | 扩展版本化草稿，支持按 ID 查询、激活、条件更新与索引修复 | project.json 活跃清单、归档 UUID.json、旧 UUID.lrc 和 sourceFile |
| data/ai/export/AiClipExportCoordinator.kt | 提取通用本地队列执行器，原 AiClipExports 作兼容适配 | ExportRepository、ExportCoordinator、ExportService、产物校验及 MediaStore 发布 |

保留单 :app、Hilt、Compose、Domain 纯 Kotlin。两个 ViewModel 由宿主分别收集，禁止相互注入。宿主向 AI 传不可变 ProjectContext，AI 回调带项目和素材版本，编辑器校验后处理。面板用 collectAsStateWithLifecycle，上传、下载、队列在各自任务所有者中继续。取消订阅只停止渲染和前台轮询。

**导航竞态。** 现有 EditorScreen 中监听 aiState.screen 切页和自动 OpenProject 的两个 effect 在新路径撤销。仅首页点击 AI 历史或用户主动切项目可以发 OpenTarget。等编辑器 ready 且可切换后消费，目标不存在进入 12，失败保留原项目。后台收到 A 的结果时 B 只显示可忽略的完成提示，不改变当前 projectId。保存 requestId 于 SavedStateHandle 并确认消费，旋转不重放。返回前台只恢复查询。旧深链经同一个路由适配器进入。

## 2. 数据契约与持久化

以下为新增字段示意，时间 Long 微秒。列表的物理顺序即导出顺序。片段只引用素材，避免保存位图、视频内容或整份留言。

```kotlin
data class ProjectContext(
    val projectId: String, val revision: Long,
    val assetId: String?, val assetVersion: Int?, val fingerprint: String?
)
data class ProjectClip(
    val id: String, val title: String, val range: ExportRange,
    val selected: Boolean, val assetId: String?, val fingerprint: String?,
    val recommendationRef: String?  // 账号私有记录的不透明引用
)
data class EditList(val revision: Long, val clips: List<ProjectClip>)
enum class Panel { Style, Video, Canvas, Clips, Ai }
enum class ExportContent { PureDanmu, Composition, SourceOnly }
enum class ExportScope { Full, Range, Selected }
enum class Delivery { Separate, Concatenate }
```

- ProjectDraft 主清单升级 v2，增加 revision、clips、可选 activeClipId。片段 endUs 必填，keepContext 随片段保存。空列表、已选集合为空合法。新增片段默认选中。源素材变化按 fingerprint 判定可用性，assetId 用于查找，version 用于判断快照过期。全片范围继续使用 endUs=null。默认样式和模板不能改写项目片段。
- 新增 ProjectEditRepository.read(id)、commit(id, expectedRevision, mutation) → Applied(snapshot) / Conflict(latest) / Missing / StorageFailure。与 ProjectDraftStore 共用一把 Mutex 和同一清单写入口。旧 updateStyle/updateVideo 等也在锁内读最新记录并只改对应字段，所有实质修改推进 revision，位置和浏览时间独立写且不使导出失效。冲突时仅在目标片段未变的情况下重放一次，删除、重排冲突要求重载。界面保存失败保留草稿输入和重试。后台线程处理 IO，CPU dispatcher 解析 LRC。
- 账号私有 AiProjectBindingStore 按规范化服务地址、账号、taskId 建索引，保存 projectId、assetId、fingerprint、jobId?、结果版本、review 引用。提交前保存本地操作 ID，获得 taskId 后写绑定，jobId 到达时补写。恢复时用任务存储核对，缺失响应按原操作 ID 查询，禁止自动创建新任务。复用 AiHighlightReviewStore 保存原建议区间、原高光 ID、用户调整区间和版本。普通草稿禁止写入 token、签名 URL、云端总结或其他账号推荐文案。把用户明确加入的区间作为本地编辑，默认本地名「片段 N」，同账号才解析 AI 标题和恢复推荐。退出清内存与 SavedState 私有字段，保留账号隔离的持久记录。
- 面板、选区、输入字符串、预览锚点按 projectId 保存于 SavedStateHandle 或 SaveableStateHolder。未保存输入单独记录基准 revision。样式拖动每帧预览，松手和切项目时刷新待写队列。按项目串行合并，避免全局 conflated channel 吞掉 A 的最后一次写入。剪辑增删排序即时提交。只在 commit 成功后标记已保存。
- 每次切换递增 generation。异步解析、验证、缩略图、下载完成在挂起后复核 projectId、generation、预期 assetId。新项目先读和校验快照，再归档旧清单、原子切换活跃清单、发布状态。任一失败保留可恢复的旧数据。提交阶段短且不可取消，解析、网络、媒体探测均可取消。

### #107 升级与恢复顺序

1. 首次打开按 version 解码。v1 缺 clips 默认为空、revision=0，保留样式、偏移、区间、原声、FPS、背景、播放位置、导出模式。复用 resolveRestoredProjectFrameRate。未知高版本只读并提示升级，损坏清单隔离并保留文件。首次成功写入才升级。
2. 优先 projectId。缺 ID 时只在原始文件 URI 或可信 liveId 且素材指纹匹配、候选唯一时绑定。旧本地视频用已有 draft.id 构造 VideoProject。名称相同不得合并。旧独立 AI 任务先按账号读取，再查绑定和指纹。冲突进入 12，用户选择已有项目或从可读原片创建新项目，保留原任务 ID 和审核记录。无原片时仍可查看已缓存的本账号结果。
3. 按项目写迁移日志 prepared → manifestCommitted → indexed。先以新文件名写 LRC/背景副本并同步，再 AtomicFile 更新清单，最后通过 DataStore.edit 幂等更新最近索引。重启逐条重放，仅修复未完成步骤。重复 ID 以活跃清单为准，归档存在同 ID 时比较 revision 后隔离旧副本。索引缺失从清单重建。已保存项目不受旧五条来源历史上限影响。无法找回此前版本已经删除的内容时提示重新导入。
4. 最近项目重命名及删除按 ID 处理。删除先写 tombstone，再移除索引和归档，避免重启复活。删除项目仅解除引用，AI 历史保留可重新关联。旧入口一轮兼容期内只转发事件。降级前保留 v1 备份和对应资源，回滚先关闭新入口，禁止旧写入器覆盖 v2。

## 3. 播放与剪辑

EditorPlayback 维护编辑位置，VideoPlayer.currentPositionUs() 为原片播放时唯一时钟，无视频使用单调帧时钟。每帧读位置留在播放器或绘制层，禁止逐帧更新整个 ViewModel。进入全屏先 detachSurface，再 attachSurface(TextureView)，同一实例、同一音轨、同一 position。仅宿主销毁 release。原片切换暂停，load 后等待 Ready 再 seek，丢弃旧 generation 回调。后台和音频焦点丢失暂停，停止时保存位置，恢复默认暂停。

| 输入 | 规则 | 校验样例 |
|---|---|---|
| 原片时间 | 项目零点等于原片零点。可访问时长取原片与弹幕有效时长较大值，输出时长按内容和用户设置独立校验 | 留言 29:47.565，原片 30:16，允许定位 30:10，尾部无新留言 |
| 留言偏移 | 只在 VideoStyle.timeline 应用一次。已偏移时间直接和 projectUs 比较。负值沿用旧过滤规则 | 10,000 ms 加 500 ms 在 10.500 秒出现，视频仍定位 10.500 秒 |
| 推荐区间 | API ms 转 Long µs，统一半开区间 [start,end)。先检查溢出、非负、顺序及来源边界 | 08:42–09:24 为 [522000000,564000000)，30 FPS 共 1260 帧 |
| 时间尺 | x = (timeUs − visibleStartUs) × widthPx / visibleDurationUs，逆变换后 clamp。双指缩放固定焦点，单指平移，拖头 seek 合并至每帧一次，松手精确定位 | 05:00–10:00 窗口，08:42 位于 74% |
| 帧边界 | 复用 ExportRange.resolve、minimumDurationUs、ExportClip.outputPtsUs、previewTimeUs 和 comments，end 不含；帧数向上取整 | 30 FPS 至少 33334 µs。start 前留言仅在 keepContext 时进入上下文 |

原片短于所选区间时，合成和原片剪辑展示「调整到原片末尾」或「重新关联」，未经确认不截断，不修改草稿。纯弹幕按设置时长。原片比留言长时，调整 PrepareExportUseCase 的自动时长计算，使编辑器、预检与实际计划使用同一 ProjectDurationPolicy。显式时长只约束输出，不限制浏览。

**事件协议。** PickPanel 只改面板。PreviewRange 首次记录位置、播放意图与选区，连续点击更新目标，播放到 end 停止，返回恢复首次锚点。新建以播放头开始，默认 10 秒并限制在合法范围，尾部不足一帧提示调整。精调支持键盘输入、拖动、前后逐帧，错误就地显示。SaveClip 校验后生成 UUID，CancelEdit 丢弃临时值。MoveClip 按 ID 移到目标 ID 前后，选择集合随 ID。RemoveClip 提供撤销。AddHighlight 以账号作用域、jobId、版本、highlightId 去重，同一推荐重复点击滚动定位，高光重分析只更新推荐列表。RestoreRecommendation 只重置所选片段。素材变化保留区间，失配标为待复核，导出前列出所有冲突。

## 4. AI 与共享素材

- 面板由 Disabled / SignedOut / NeedSource / Consent / Running / Partial / Ready / Offline / Failed 状态驱动。服务关闭展示 17，未登录显示登录入口，登录后回到原项目。无素材先到 13，授权页 07 必须明确音频、弹幕可选范围、目的与实际费用策略。弹幕默认关闭，只有能力允许且当前项目存在合法弹幕才可选。报价不可得时展示服务侧计费说明，禁止把样例金额写入生产。
- 仅显式 ConfirmAnalysis 调用现有 AiAudioUploads.submit。提交上下文含 projectId、assetId、指纹、不可变弹幕快照、账号作用域和 operationId。替换全局 runtime.danmakuSnapshot 的固定取值，使用本次项目快照，沿用 AiDanmakuRules。点击后锁定确认按钮，重复事件复用当前操作。任务状态以 observe(taskId) 与服务端查询为准，未知进度使用不定进度条。已提交时跳回编辑继续工作。
- 部分失败展示可用结果和失败阶段。网络超时先查询原任务，UNKNOWN 冻结新提交。上传续传用 resume(taskId)，付费重试与重新分析复用已有额度、授权及 AiReanalysisGuardStore 逻辑。过期会话重新登录后比对 scope，异账号拒绝恢复。离线标记缓存版本及时间，联机按 resultVersion 前进。中断后查询已有任务，不在恢复时重传音频。
- 回放先 reusableAssetId → verify → 复用；未命中按规范化 liveId 与 ReplayDownloadCoordinator 合并同场请求。编辑器和 AI 各自订阅任务，不因切面板取消下载。取消共享下载前说明影响。完成后只绑定仍等待该素材的项目，手动替换后旧回调失效。已移除的底片不能因历史 Saved 重放自动挂回。明确复用已有回放时重新建立绑定。
- 关联原片使用系统选择器。时长和名称只用于候选提示，必须校验既有指纹及媒体元数据。验证通过再事务更新引用，失败留在 12；不同原片走显式替换并复核片段。保留现有租约，清理必须覆盖所有活跃和归档草稿、账号任务、未完成队列及租约。引用不确定时保留。全局存储回收另行设计。

## 5. 统一导出

顶栏进入 09，默认沿用有效项目模式与上次区间；「导出所选」预选 Selected。单段直接进入设置，两段及以上默认分别导出。#106 开启后才可选合并。规格入口复用 OutputSpecOverlay，规格提交回写项目。显示区间数量、总时长、输出尺寸、FPS、音轨和文件数。空选择、非法 FPS、片段冲突、权限缺失分别给出操作，禁用提交并显示原因。设备诊断沿用当前直接导出策略。

| 内容 | 条件 | 渲染计划 |
|---|---|---|
| PureDanmu | 有可用留言，不要求视频或账号 | 现有纯弹幕引擎，背景和偏移生效，静音 |
| Composition | 可读且支持合成的原片，视频项目允许空留言 | 现有合成引擎，项目画布、视频区域、Fit/Crop、弹幕与原声设置 |
| SourceOnly | 有合规原片，所选区间在原片内 | 映射为 Composition，清空留言，背景与弹幕装饰关闭，原片按显示方向等比适应目标尺寸，保留原声选项。首版为重新编码，UI 明示比例不一致时留黑边 |

新增 BuildProjectExportUseCase，输入为 projectId、revision、素材标识和版本、内容、scope、delivery、按顺序排列的片段 ID 与区间、不可变 style、输出规格、音频策略及输出目录。输出 Valid(snapshot, plans) 或 Invalid(field, clipId?, reason)。复用 PrepareExportUseCase，单独校验 SourceOnly 空留言、全片时长及轨道。保留原有单段时长上限。导出请求使用真实有效的项目 FPS，权限回调后重验快照；编辑发生变化要求重新确认。对含背景图及素材的快照建立持久引用，队列结束时释放。执行期间的编辑只影响下一批。

### #105 队列与失败恢复

1. 单段沿用 ExportRepository。批量抽取独立 ProjectExportQueueStore，以 batchId 和 projectId 持久化，AI 来源附私有 scope 与 jobId。现有 AiClipQueueStore 依赖账号，保留旧队列读取和状态适配。手动片段不构造假账号或假 jobId。全应用共用一个编码器执行入口。
2. 批次持久化 Frozen → Queued → Running → Completed / Partial / Cancelled / Interrupted。逐项记录 itemId、顺序、实际 taskId、状态、失败原因、retryable、已发布 URI。提交前写 Starting 和稳定请求 ID，执行层接受后写回 taskId。取消在提交前后都检查，迟到 ID 立即 cancel。已成功项保持终态，批量百分比按总计划帧数加权，保存完成后才为 100%。
3. 重启时先恢复 ExportJournal，再按请求 ID 和 MediaStore 记录核对。现有单任务 Journal 需要扩展 batchId/itemId/requestId，入相册前持久化待发布 URI，发布后再写 Saved。若无法确认发布结果则进入需核对状态，避免重复写入。已中断项由用户从头重试。11 展示失败原因和受影响项，缺失素材走 12，重试仅处理可重试失败项，复用原快照并核验素材。
4. 合成中断或校验失败清理本次临时文件及未发布 URI。相册已有成功文件不参与回滚。所有相册写入沿用 ExportArtifactVerifier 和正式发布链路。切换账号隐藏旧账号任务详情，任务完成时禁止将结果写入新账号队列。

### #106 合并输出，独立开关

新增 ConcatenatedPlan 与分段渲染调度，单次打开输出编码器和 muxer，所有段统一尺寸、帧率、音频采样率和声道。按 UI 顺序解码，非连续片段 seek 到前一同步帧，丢弃区间起点前的解码帧；片段重叠按用户顺序重复。每段重建弹幕上下文，画面最后一帧保持至下一采样点。合并不直接拼接压缩文件。

设 Dᵢ 为第 i 段长度，Sᵢ 为之前长度之和，全局帧 n 的 PTS 为 floor(n × 1,000,000 / fps)。找唯一满足 Sᵢ ≤ PTS < Sᵢ+Dᵢ 的段，源时间为 startᵢ + PTS − Sᵢ。总帧数 ceil(sum(D) × fps / 1,000,000)，禁止逐段向上取整累加。音频解码至 PCM，按同一累计边界换算样本索引，统一重采样后单次 AAC 编码，缺轨段补静音，全部静音则省略音轨。处理编码延迟和尾部 padding。单段导出沿用旧实现。合并总时长超限时提示拆批。任何一段失败均不发布半成品，保留原顺序供整批重试。

## 6. 建议产品默认值与待确认点

以下为交接默认值，实施时可通过产品评审调整。手动新建 10 秒，AI 加入即默认选中，重叠按列表保留，原片剪辑按目标规格等比留边重新编码，普通批量默认分别输出。推荐区间与人工区间分别保存。未授权时不触发真实分析。首期隐藏合并功能，原型提前展示 #106 的目标状态。授权页报价、演示素材和示例输出参数均不得作为生产常量。
