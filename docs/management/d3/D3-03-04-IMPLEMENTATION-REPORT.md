# D3 第二批实施报告（#147 / #148）

- 任务：GitHub #37「D3 统一任务中心与任务历史」第二批
  - #147 [D3-03] 前台导出进度页和取消交互
  - #148 [D3-04] 任务中心列表、详情与返回导航
- 依赖：第一批 #145 [D3-01] 前台导出会话与中断对账、#146 [D3-02] 统一任务只读模型与账号隔离（已完成并保留工作区修改）
- 范围约束：仅实施 #147 / #148；未新增历史数据库；未修改 Python 后端；未提前实施 #149/#150/#151；未关闭 Issue；未执行 Git Commit / Push / 建 PR。
- 环境：工作区 `pocket48-lrc-to-mp4-converter`，分支 `feature/ue100-b-export-integration`；真机 `NOH-AN00 / Android 12`。

## 1. 实施范围

### 1.1 D3-03 前台导出 UI

覆盖全部四类导出路径：

1. 单次导出：`RenderTaskScreen` + `EditorScreen` 导出确认。
2. 合并导出：`ProjectExportSheet` 合并确认 + 单次导出进度页。
3. 多片段分别导出：`ProjectExportBatchContent` + `EditorWorkspaceScreen` 批量面板。
4. AI 片段导出：`AiClipExportScreens` 批量确认页与串行队列页。

统一约束：

- 导出开始前提示“导出时请保持幕刻在前台，切换应用或锁屏会中断导出。”
- 导出运行中保持屏幕常亮；终态、离开页面或加载同态结果时恢复 `keepScreenOn`。
- 运行中禁止返回首页、进入任务中心、最小化/切回编辑器、通过遮罩或返回键收起批量面板、点击被遮挡编辑器控件、切换底部面板或启动其他导出。
- 系统返回、顶部返回、取消按钮均进入取消确认；保留“继续导出”；确认后只派发一次取消，等待真实停止回执，期间禁用重复取消，不提前退出或伪造成功。
- 批量取消确认明确提示“已保存的片段会保留”；成功片段始终保留结果入口且运行中禁用打开/分享，避免离开前台中断导出。
- 导出中断/待核对/发布结果未知沿用第一批会话与对账状态真实展示；不自动恢复编码、不自动重新导出/重试。

### 1.2 D3-04 统一任务中心

- 新增 `ui/taskcenter/`：任务列表、详情、ViewModel、UiState/UiEvent 与展示映射。
- 在作品页顶部增加常驻“任务中心”入口（空作品时也显示）；导出运行/批量面板运行/AI 队列运行期间禁用，不能进入。
- 保持创作、作品、设置三个底部导航，不新增第四个底栏。
- 列表筛选：全部 / 进行中 / 待处理 / 已结束；排序：待核对/待核验优先 → 进行中 → 其他待处理 → 已结束，同组按有效更新时间倒序，稳定排序；进度/版本心跳不改变排序。
- 列表展示类型图标、任务名称、真实阶段、真实状态、进度/数量、必要失败原因、可用更新时间、离线/过期标记。
- 详情覆盖回放下载、AI 音频提取与上传、云端 AI 分析、单次视频导出、项目批量导出、AI 片段导出；批量任务逐项展示子项。
- 覆盖空态、筛选空态、加载中、单来源失败、部分记录缺失、离线、登录过期、退出账号、任务失效、结果文件删除（`available=false`）、发布结果未知、AI 提交结果未知；读取失败不显示为“暂无任务记录”。
- 任务中心不提供无行为按钮：仅保留真实的“打开成片”（复用 `GalleryActions.openVideo`）与返回操作；其他跨页面能力以“下一步”说明展示，不自动重试、不重提 AI、不付费重试、不未经确认重导。
- 导航与状态：`WorkspacePage.TaskCenter / TaskDetail`、系统返回与顶部返回一致、防重复打开、配置重建不重提业务任务、切换账号/退出立即清除旧账号详情和导航目标、任务完成不抢页。

## 2. 修改文件清单

### 生产代码（本批新增）

- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/ExportForegroundUi.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/taskcenter/TaskCenterUiState.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/taskcenter/TaskCenterUiEvent.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/taskcenter/TaskCenterViewModel.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/taskcenter/TaskCenterScreen.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/taskcenter/TaskDetailScreen.kt`
- `app/src/main/res/values/d3_strings.xml`

### 生产代码（本批修改）

- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/RenderTaskScreen.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/ProjectExportSheet.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreen.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorScreen.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/ai/AiClipExportScreens.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/gallery/ExportHistoryScreen.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/task/TaskCenterModels.kt`（新增只读 `TaskCenterAccountSession` 接口）
- `app/src/main/java/com/pockt48/lrc_to_cc_video/di/TaskCenterModule.kt`（新增账号会话只读提供者）
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/task/TaskCenterDataSources.kt`（项目批量行从 `ProjectExportBatchSpec` 带入真实项目名/来源名作为 title，不改变只读与恢复边界）
- `app/src/main/java/com/pockt48/lrc_to_cc_video/MainActivity.kt`（装配 `TaskCenterViewModel` 并传入 `EditorScreen`）

### 测试

- 新增：
  - `app/src/test/java/com/pockt48/lrc_to_cc_video/ui/taskcenter/TaskCenterViewModelTest.kt`
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/taskcenter/TaskCenterScreenTest.kt`
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/taskcenter/TaskCenterNavigationDeviceTest.kt`
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/taskcenter/TaskCenterBackNavigationTest.kt`
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/evidence/D3UiEvidenceCaptureTest.kt`
- 修改：
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/RenderTaskScreenTest.kt`
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/ProjectExportUiTest.kt`
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/gallery/ExportHistoryScreenTest.kt`
  - `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/ai/AiWorkspaceScreenTest.kt`

### 文档 / 证据

- `docs/management/d3/D3-03-04-IMPLEMENTATION-REPORT.md`
- `docs/management/d3/evidence/D3-03-04/`（11 张真机截图）

> 第一批 #145/#146 的新增与修改文件保持未提交状态并原样保留，本批仅在其上做必要集成。

## 3. 第一批接口使用情况

| 第一批接口/机制 | 本批使用方式 | 说明 |
| --- | --- | --- |
| `ExportForegroundSession` | 继续由 `MainActivity` 生命周期/屏幕广播驱动；`EditorScreen` 通过 `onExportProgressSurfaceVisible` 上报进度界面就绪 | 本批未改变会话核心；UI 运行中全部保持前台与进度界面可见，防止 `awaitEncodingStart/awaitContinue` 失败中断 |
| `ExportState.Working/Failed/Cancelled/Interrupted/Saved` | 单次/合并导出进度、取消、终态与中断展示 | 中断文案使用本批新增 `d3_export_interrupted`，手动重试仍保留 |
| `ProjectExportBatch` / `ProjectExportItemStatus` / 取消与重试事件 | `ProjectExportBatchContent` 展示真实批次、逐项状态、Unknown 待核对与成功结果 | 未新增第二套批次管理器；仍通过 `EditorUiEvent.CancelProjectExport/RetryProjectExportItem/RecheckProjectExportItem` 回到现有协调器 |
| `AiClipExportQueue` / `AiClipExportUi` / `AiEvent.CancelBatchExport` | AI 队列页展示真实串行进度、当前片段、规格、逐项结果与取消确认 | 未直接调用协调器，仅派发既有事件 |
| `TaskCenterReadModel.observe()` / `TaskCenterSnapshot` | `TaskCenterViewModel` 通过 `WhileSubscribed` 订阅只读流 | 未在任务中心调用 submit/restore/retry/upload/encode/同步 |
| `TaskCenterSource` / `TaskSourceSlice` / `TaskSourceFailure` | 展示各来源任务、单来源失败、部分损坏与离线状态 | 读取失败与空态严格区分 |
| `TaskSummary` 模型（`TaskRow/TaskChild/TaskAction/TaskResultRef/...`） | 列表、详情、子任务、结果引用、下一步映射 | 只读消费，不改写领域状态 |
| `TaskCenterModule` | 新增 `TaskCenterAccountSession`（仅暴露 `AiRepository.session` 流） | 用于账号过期/退出提示、旧账号详情清理；不触发账号操作 |
| `TaskCenterSession` / 聚合器代次隔离 | 沿用现有按生成代次与账号作用域过滤迟到切片 | 切换账号后旧 AI 行与旧详情不残留 |
| 第一批设备测试与 Store 只读方法 | 保留并回归通过；`ProjectBatchTaskSource` 仅复用 `store.readAll()` 并在行上补充真实项目名 | 未触发 `load/restore/save` |

未发现影响本批开发的阻塞性第一批缺陷。发现的集成小缺口：`ProjectBatchTaskSource` 原先 `title=null`，本批在不改变只读架构的前提下从记录 `spec.projectName/sourceName` 填入真实标题，避免列表只显示泛化类型名。

## 4. 导出前台交互实现

### 4.1 共用能力（`ExportForegroundUi.kt`）

- `KeepScreenOn(active)`：仅在 active 时设置 `view.keepScreenOn=true`，退出/终态恢复原值。
- `ExportForegroundNotice()`：统一展示前台提示文案并带测试 tag。
- `ExportCancelDialog(...)`：统一取消确认弹窗，含“继续导出”、确认按钮 enabled 控制，供单次/批量/AI 复用。

### 4.2 单次 / 合并导出

- 入口提示：单次确认弹窗、统一导出设置、合并确认均展示前台提示；进度页准备/运行中持续展示。
- 进度页：保留真实阶段 headline、项目名、按阶段展示真实百分比/不确定进度、输出规格、区间/时长、已耗时与停滞/取消超时提示。
- 运行中：移除 ActiveTask 的“返回首页”入口；顶部返回和系统返回改为取消确认；准备阶段同样拦截返回。
- 取消：确认后设置本地 `cancelRequested` 并调用既有 `CancelExport`，按钮切换“正在停止导出…”并禁用，直到真实终态到达；不提前清空/退出。
- 终态：`Working` 结束后自动释放屏幕常亮；Saved 进入既有 `ExportResultScreen` 保留查看/分享/返回/回首页；失败/取消/中断保留原有重试与返回逻辑。

### 4.3 项目批量导出面板

- 面板运行中：`KeepScreenOn(batch.active)`；展示前台提示、当前片段（第 N / M 个 · 标题）、整体完成数、进度条与输出规格（当前项目规格）；逐项显示阶段、进度、失败原因与结果入口。
- 防收起：隐藏顶部关闭与底部“返回工作台”；遮罩点击运行中为空操作；面板内 BackHandler 打开取消确认；外层 BackHandler 运行中不派发 `DismissProjectExport`。
- 防穿透：遮罩覆盖编辑区；同时锁定顶部返回、输出规格按钮、导出按钮和底部面板切换项；运行中禁用逐项打开/重试/核对与全部重试。
- 取消：确认弹窗明确“已保存的片段会保留”；确认后只调用一次 `CancelProjectExport`，禁用重复取消，等待批次真实停止；成功后逐项结果与“打开成片”保持可用。
- 批量停止后入口恢复：`EditorScreen` 的 `exportBusy` 包含单次/批量/AI 运行态，作品页任务中心入口在此期间禁用。

### 4.4 AI 片段导出

- 确认页：导出前展示前台提示。
- 队列页：运行中 `KeepScreenOn`；展示前台提示、当前片段、整体完成数、当前片段规格、阶段与逐项进度/结果；失败片段仍可排回队列（不启动并行任务），但运行中禁用成功项的“打开成片/分享 / 导入剪映”，避免离开前台导致中断。
- 返回：顶部返回与系统返回运行中均打开取消确认，不直接回到结果页；取消确认派发一次 `CancelBatchExport` 后禁用重复取消，等待 `queue.active=false` 的真实终态；终态后恢复查看/分享/重试与返回结果。
- 移除“后台受限可继续运行”的旧提示，改为前台提示 + 真实结果保留说明。

### 4.5 切后台/锁屏与未知状态

- 复用第一批前台会话：切后台/锁屏/进程中断由会话撤销编码资格；返回时展示真实中断/失败/待核对；
- 单次中断显示“导出已中断，未完成的输出不会保存…”；
- 批量/Unknown 项只显示“重新核对状态”，不自动重试/重新导出；批次中断未执行项保留可重试失败原因；
- AI 队列中断由协调器落为可重试失败并展示真实消息；
- 仅在应用前台展示导出交互，未将 HTML 评审工具（模拟切后台、场景选择、重置、明暗开关）写入生产代码。

## 5. 任务中心页面与导航结构

### 5.1 页面与状态

- `TaskCenterUiState.kt`：`TaskCenterFilter`、`TaskCenterAccountUi`、`TaskCenterRowStatus`、`TaskSortGroup`、`TaskCenterUiState`、`TaskCenterRules`。
- `TaskCenterViewModel.kt`：`@HiltViewModel`，仅注入 `TaskCenterReadModel` 与 `TaskCenterAccountSession`；`combine` 聚合快照/筛选/选择/账号；账号会话变化立即清空 AI 详情选择；有效选择还会按当前 Active 作用域二次过滤，避免旧账号详情闪现。
- `TaskCenterScreen.kt`：顶部说明“仅显示本机仍有记录的任务”、筛选区、加载/离线/账号/来源错误/空态/筛选空态、列表行；行使用 `WorkspaceGlyph` 类型图标与状态 pill。
- `TaskDetailScreen.kt`：标题/类型/状态、来源、归属、阶段、状态、进度、更新时间、新鲜度、原因说明、下一步、结果引用、子任务逐项卡片；仅支持真实“打开成片”和返回。无效/已清除任务显示“任务已失效或不存在”。

### 5.2 入口与路由

- 作品页 `ExportHistoryScreen` 的 `WorkspaceScaffold.actions` 增加“任务中心”按钮；空作品状态仍显示；导出忙碌时 `enabled=false` 并带无障碍说明。
- `EditorScreen` 新增 `WorkspacePage.TaskCenter`、`WorkspacePage.TaskDetail`；`routeState` 使用独立 key（`TaskCenter` / `TaskDetail`），进入任务中心时保留作品页搜索词、筛选和 LazyColumn 锚点。
- 任务列表从 `History` 进入，返回回 `History`；详情支持 `taskDetailReturn` 记录来源页，后续可从工作台直接打开详情并返回来源；`openTaskDetail` 防止在详情页重复路由，ViewModel 对相同 key 去重。
- 底部导航继续使用 `WorkspaceNavigation` 三项目；任务中心列表页复用作品 destination 的导航壳，详情页不展示底栏。
- 系统返回与顶部返回统一走 `EditorScreen.back`：详情清理选择并返回来源/列表；列表返回作品页。

### 5.3 账号与状态恢复

- 切换账号/过期/退出时：`TaskCenterViewModel` 清理旧 AI 选择；`EditorScreen` 观察到 `selectedKey == null` 时立即离开旧详情并重置 `taskDetailReturn`。
- 配置重建：页面/选择状态由 Activity 级 ViewModel 与 `rememberSaveable` 维持；不重提导出/AI 任务，任务中心只读。
- 任务完成更新仅刷新列表/详情数据，不触发页面跳转或抢占当前页面。

## 6. 真实数据接入情况

- 列表/详情完全来自 `TaskCenterReadModel` 聚合的第一批真实只读来源：
  - 回放下载：`ReplayDownloadTaskSource`
  - 单次导出：`SingleExportTaskSource`（仅停止后记录、忽略批量/AI 子任务）
  - 项目批量导出：`ProjectBatchTaskSource`（只读枚举全部项目，不调用 restore；本批补充真实项目名）
  - AI 上传/云端分析：`AiAnalysisTaskSource` + `AiTaskRowMapper`
  - AI 片段导出：`AiClipExportTaskSource`（仅停止后队列）
- 账号状态来自 `AiRepository.session` 的只读映射；日志/批次队列/绑定/快照/片段队列损坏以 `TaskSourceFailure` 透出，不伪装为空。
- 结果引用仅使用任务模型真实字段；打开成片仅在已保存视频 URI 存在且未标记不可用时可用，失败给出内联错误。
- 未向生产代码写入 HTML 示例数据；截图测试夹具仅存在于 `androidTest`。
- 未新增历史数据库、未新增重复任务管理器。

## 7. UI 设计稿一致性对照

对照 `docs/design/d3-task-center/`（`foreground.png`、`board.png`、`processing.png`、`recovery.png`、`flows.html`）：

| 设计要点 | 实现 |
| --- | --- |
| 前台导出顶部提示、大百分比/进度条/阶段/耗时 | 单次导出一致；批量/AI 展示前台提示、当前片段、整体计数、进度、阶段与规格 |
| 批量列表已保存/导出中/等待中与逐项结果 | `ProjectExportBatchContent` 真实状态卡片，保留打开成片入口 |
| AI 队列串行卡与取消 | `AiClipQueueScreen` 串行状态、当前片段、失败重试与取消确认 |
| 作品顶部任务中心入口、筛选、说明文案 | 作品页 top action + 三项底栏 + “仅显示本机仍有记录的任务” |
| 列表待核对/待核验优先、类型图标、状态与摘要 | `TaskCenterRules` + `WorkspaceGlyph` + 状态 pill；无 Emoji |
| 详情字段、步骤/下一步、批量逐项 | `TaskDetailScreen` 字段化展示与子任务卡片 |
| 恢复/异常态（离线、登录失效、部分损坏） | 任务中心提示区 + 列表保留可读项；不显示为“无任务” |
| 明暗主题、小屏/大字体、20dp 边距、48/52dp 触控 | 沿用 `WorkspaceTokens`/`WorkspaceWidth`/`WorkspacePrimaryButton`/`Choices`；测试覆盖浅色、360dp、1.2~1.5 倍字体 |
| 评审工具不进入正式应用 | 未实现场景选择、模拟后台、重置、明暗开关等评审控件 |

## 8. GitHub Issue 验收条件逐项结果

### #147 [D3-03] 前台导出进度页和取消交互

| 验收条件 | 结果 | 证据/说明 |
| --- | --- | --- |
| 四类导出全程常亮，无首页/任务中心/收起/遮罩穿透入口 | 通过 | `KeepScreenOn` 覆盖单次/批量/AI；批量锁定遮罩、顶部返回/规格/导出与底部面板；测试 `RenderTaskScreenTest`、`ProjectExportUiTest`、`AiWorkspaceScreenTest`、`ExportHistoryScreenTest` |
| 系统返回/取消需确认，可继续导出，停止等待真实回执，批量保留成功项 | 通过 | 统一 `ExportCancelDialog`；确认后禁用重复取消等待终态；批量取消提示保留成功片段且成功结果入口保留；测试覆盖顶部返回/取消/系统返回/继续导出/重复取消 |
| Compose 覆盖旋转、权限回调、取消竞态、回前台核对、终态释放常亮 | 通过（分层覆盖） | 本批新增终态释放常亮、取消竞态/等待停止、返回确认、遮罩防穿透等 Compose 测试；旋转/权限回调/回前台核对沿用并回归第一批 `ExportForegroundSessionTest`、`EditorViewModelTest`、`EditorViewModel`/`ProjectExportCoordinator` 测试与真机 `D3TaskFoundationDeviceTest`（MainActivity 生命周期/重建） |
| 禁止自动恢复编码/导出与 HTML 评审工具进入生产 | 通过 | 无自动重启逻辑；仅复用第一批会话；未加入评审工具 |
| 真机截图覆盖单次/批量/AI/取消确认/中断 | 通过 | `01`~`05` 截图 |

### #148 [D3-04] 任务中心列表、详情、返回导航

| 验收条件 | 结果 | 证据/说明 |
| --- | --- | --- |
| 全部/进行中/待处理/已结束筛选可用；导出只展示已停止记录 | 通过 | `TaskCenterRules.filter` + ViewModel/单元测试；第一批来源本身只输出停止后导出批次/队列与单次记录 |
| 待核对/待核验优先排序、有效更新时间倒序、心跳不跳动 | 通过 | `TaskCenterRules.order` 与 `TaskCenterViewModelTest` 心跳用例 |
| 覆盖空态、离线、局部失败、失效文件、批次展开、真实进度 | 通过（模型/UI 层；真实文件删除探测见已知问题） | `TaskCenterScreenTest` 覆盖空态与来源失败区分、离线/过期、批量逐项、失效文件 `available=false`、未知状态；真实数据来自第一批只读来源 |
| Compose 验证系统返回、筛选锚点、直接进入详情、账号失效、不自动提交/切项目 | 通过（直接进入详情入口预留见下文） | `TaskCenterBackNavigationTest` 验证筛选与列表锚点恢复；`TaskCenterNavigationDeviceTest` 验证真实 MainActivity 入口与系统返回；`TaskCenterViewModelTest` 验证账号切换清详情；`TaskCenterScreenTest` 验证失效详情；无自动提交/切项目逻辑；工作台直接打开详情的路由接口已预留，UI 入口留给第三批 |
| 作品页空态入口、保持三项底栏、导出中不可进入 | 通过 | `ExportHistoryScreenTest`、`TaskCenterNavigationDeviceTest`；`EditorScreen` 以 `exportBusy` 禁用入口 |
| 不新增无行为按钮/不伪造 Toast 成功/不自动重试/不付费重试 | 通过 | 详情仅“打开成片”与返回；其余仅展示下一步说明；无任何自动业务调用 |
| 真机截图覆盖列表/详情/空态/异常/浅色小屏 | 通过 | `06`~`10` 截图 |

## 9. 自动化测试及构建结果

### 9.1 命令与结果

| 命令 | 结果 |
| --- | --- |
| `./gradlew :app:testDebugUnitTest` | 通过：136 个测试类 / 1004 个用例，0 失败（包含第一批回归） |
| `./gradlew :app:assembleDebug` | 通过 |
| `./gradlew :app:assembleDebugAndroidTest` | 通过 |
| `./gradlew :app:lintDebug` | 通过：0 errors，144 warnings，1 hint（无新增 Lint error） |
| `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=...` | 通过，详见 9.2 |

> 说明：一次最终校验命令曾遇到 Gradle daemon JVM 崩溃（`Gradle build daemon disappeared unexpectedly`），删除崩溃日志并重启 daemon 后重新执行全部命令成功；最终结果以重启后的 `gradle_exit=0` 为准。

### 9.2 设备仪器化测试（NOH-AN00 / Android 12）

| 测试类 | 用例数 | 结果 |
| --- | --- | --- |
| `RenderTaskScreenTest` | 2 | 全通过 |
| `TaskCenterScreenTest` | 7 | 全通过 |
| `ExportHistoryScreenTest` | 7 | 全通过 |
| `ProjectExportUiTest` | 9 | 全通过 |
| `AiWorkspaceScreenTest` | 27 | 全通过 |
| `TaskCenterNavigationDeviceTest` | 1 | 通过 |
| `TaskCenterBackNavigationTest` | 1 | 通过 |
| `D3TaskFoundationDeviceTest`（第一批回归） | 2 | 通过 |
| `D3UiEvidenceCaptureTest`（截图采集） | 10 | 通过 |
| 合计 | **66** | **全通过** |

关键覆盖点：

- 导出中无法返回首页/任务中心、顶部与系统返回取消确认、继续导出任务身份不变、确认后禁用重复取消；
- 批量弹层遮罩点击/返回键不收起、遮罩不穿透、顶部/底部编辑器控件锁定、成功片段保留且运行中禁用打开；
- 导出中断提示（`05` 截图）与终态释放屏幕常亮；
- 任务中心筛选、排序、详情、子任务、空态/读取失败区分、离线/过期/部分损坏、失效任务；
- 账号切换清空旧详情（单元测试）、作品页空态入口、作品页往返保留搜索/筛选/列表锚点、任务中心详情往返保留筛选/锚点；
- 浅色主题、360dp 宽度与大字体（1.2~1.5 倍）布局可达。

## 10. 真机验证证据

位置：`docs/management/d3/evidence/D3-03-04/`

截图由仪器化测试 `D3UiEvidenceCaptureTest` 在真机上运行真实生产 Composable，并使用 `UiAutomation.takeScreenshot()` 截取系统屏幕（含对话框窗口）保存，不是设计稿或 HTML 截图。

| 文件 | 内容 |
| --- | --- |
| `01_single_export_progress.png` | 单次导出进度（前台提示、阶段、42%、耗时、规格、取消导出） |
| `02_project_batch_progress.png` | 项目批量导出进度（整体 1/3、当前第 2/3 片段、输出规格、逐项状态、锁定顶部与底栏） |
| `03_ai_clip_export_progress.png` | AI 片段导出进度（当前片段、整体完成数、规格、逐项状态、前台提示） |
| `04_cancel_confirm.png` | 单次导出取消确认弹窗（继续导出 / 取消导出） |
| `05_export_interrupted.png` | 导出中断终态提示 |
| `06_task_center_list.png` | 任务中心列表（待核对/待核验优先、进行中、待处理、已结束、图标/状态/进度/原因/更新时间） |
| `07_task_detail.png` | 任务详情（来源/归属/阶段/状态/进度/原因/下一步/批量逐项/打开成片） |
| `08_empty_state.png` | 任务中心空态 |
| `09_error_state.png` | 异常状态（离线、登录过期、部分记录损坏、来源读取失败，仍有可读记录） |
| `10_light_narrow_list.png` | 浅色主题 + 360dp 窄屏 + 大字体列表 |
| `10_light_narrow_detail.png` | 浅色主题 + 360dp 窄屏 + 大字体详情 |

未调用真实付费 AI 服务进行测试。

## 11. 已知问题与未验证事项

1. **批量/AI 已耗时**：单次导出显示真实已耗时（来自 `ExportState.Working.startedAtMs`）；第一批 `ProjectExportBatch` 与 `AiClipExportQueue` 未持久化批次/队列开始时间，因此批量与 AI 进度页未展示“已耗时”，避免本地猜测或伪造。批量输出规格使用当前项目真实规格展示；AI 展示当前片段规格。若需全流程耗时，建议后续在批次/队列快照增加开始时间字段。
2. **结果文件失效探测**：任务模型 `TaskResultRef.available=false` 的展示与测试已覆盖，但第一批设备来源对视频/片段结果目前多为 `available=null`，未主动查询 MediaStore 判断用户是否删除成片；真实文件被删除时任务中心可能仅显示原结果引用。第三批或后续可在只读来源注入文件可读性探测。
3. **工作台直接打开任务详情**：`EditorScreen` 已提供 `openTaskDetail(key)` + `taskDetailReturn` 返回来源机制，但本批按范围未新增工作台/AI/作品中的跨页面入口，需第三批 #149~#151 接入。
4. **任务中心跨页面操作**：重试、重新核对、恢复、取消、核验提交等跨页面操作按本批边界仅展示真实状态与下一步说明，不提供假按钮；需第三批与各业务宿主联动。
5. **旋转/配置重建与权限回调**：本批新增测试覆盖 UI 侧运行限制与取消竞态；旋转重建、权限回调、回前台核对主要沿用第一批既有测试与 `D3TaskFoundationDeviceTest` 回归，未为四类导出逐一新增逐流程真机旋转测试。
6. **AI 截图中的 Fake 标记**：`03` 截图使用 Debug 构建与测试夹具状态，显示“模拟数据 · Fake”徽标；Release 关闭 Fake，不会向用户展示该状态。
7. **Lint 警告**：当前 0 error，144 warning（含既有资源/旧代码警告），未为通过构建压制或修改无关检查。
8. **未验证**：未对所有第一批/历史设备测试做全量 `connectedDebugAndroidTest` 全跑，仅执行了本批相关类、第一批任务基础回归与既有导出 UI 回归；未进行真实付费 AI 端到端调用。

## 12. 第三批 #149 / #150 / #151 接入说明

本批已准备的类型安全接口与约束：

1. **筛选与选择事件**：`TaskCenterUiEvent` 已定义 `SelectFilter/OpenTask/CloseTask`；后续业务动作应新增明确事件或从任务中心向外派发路由，不要在 UI 直接调用协调器。
2. **详情来源返回**：`EditorScreen.openTaskDetail(key)` 会自动记录当前来源页到 `taskDetailReturn`，关闭详情返回来源；第三批可从工作台（`Style`）、AI 工作台等直接调用，无需改导航框架。重复打开由页内保护与 ViewModel selection 去重。
3. **跨页面业务联动**：建议为 `TaskAction` 继续只读描述，由宿主页面（项目工作台、AI 工作台、回放下载入口）执行真实操作并在返回后由 `TaskCenterReadModel` 自动刷新；任务中心不新增写接口，不自动重试、不自动重新提交付费 AI、不绕过确认直接重导。
4. **账号隔离**：第三批任何详情级弹窗/操作状态都应按 `AiAccountScope` 隔离或在账号变化时随 `selectedKey` 清空；`TaskCenterViewModel` 已提供旧账号选择清理基础。
5. **失效与未知**：可继续复用 `TaskResultRef.available` 与 `TaskAction.Recheck/VerifyRequest`；若第三批接入文件探测或开始时间，建议扩展第一批只读来源字段并在 `TaskCenterScreenTest`/`TaskCenterViewModelTest` 增补用例。
6. **避免重复任务管理**：统一任务中心继续只读消费现有业务 Store/协调器，不创建第二套导出或历史任务管理器。
