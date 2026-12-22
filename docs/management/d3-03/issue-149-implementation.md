# Issue #149 [D3-05] 创作首页、作品库与成片页适配

## 已实现内容

### 首页任务动态

- 新增 `HomeTaskDynamicsSection`，直接消费任务中心同一份 `TaskCenterUiState`（首页进入时开启只读聚合订阅）。
- 最多展示两条活动/待处理任务，按中心排序优先待核对/待核验；相同任务按键去重。
- 展示真实状态、真实阶段与真实进度；进度未知/缺失时使用不确定进度指示，不伪造百分比。
- 卡片点击进入对应任务详情（来源记录为首页，返回回首页）；“查看全部”进入任务中心并可返回首页。
- 无活动/待处理任务时该区域整体隐藏；撤下首页原有单独导出摘要与重复 AI 任务卡（有 AI 任务动态时抑制 `AiHomeTasksSection` 任务卡，仅保留登录/服务停用引导）。
- 不提供后台视频导出卡片或自动业务提交。

### 作品库适配

- 常驻“任务中心”入口保留（空库也可进入；导出/AI 队列忙碌时禁用）。
- 撤下“生成中”筛选与运行中导出卡，筛选改为 `全部 / 已完成 / 文件失效`。
- 仅在“全部”且无搜索时展示最近独立导出的失败/取消/中断快捷卡；运行中不展示。
- 列表使用 `rememberLazyListState` 并在路由 `SaveableStateProvider` 中保存，返回后恢复搜索词、筛选与滚动锚点。
- 移除记录/删除文件仍由 `GalleryViewModel` 原有逻辑执行，不触发原项目重新导出；失效记录保留在仓库中，不自动删除。
- 详情文件状态使用 `checkTaskVideo`（IO 线程）区分可读、缺失、权限不足与暂时无法确认。

### ExportResultScreen 来源区分

`ResultOrigin` 三类来源：

| 来源 | 标题 | 自动播放 | 成功提示 | 返回 | 其他 |
| --- | --- | --- | --- | --- | --- |
| 新导出成功 NewExport | 成片结果 | 沿用原参数 | 显示“已保存” | 回首页/继续 | 保留原创作流程 |
| 作品库 Gallery | 作品详情 | 沿用原参数（历史入口为 true） | 不显示 | 返回作品库 | 保留分享/菜单 |
| 任务详情 TaskDetail | 成片结果 | 否，默认显示封面/播放按钮 | 不显示 | 返回任务详情 | 隐藏编辑指南；文件缺失提示且不触发重做 |

无效/缺失结果引用不提供重做入口；账号切换导致详情选择清空时立即离开成片结果页。

## 验收条件逐项结果

| 验收条件 | 结果 | 证据 |
| --- | --- | --- |
| 首页最多两条动态、复用中心排序并去重 | PASS | `TaskActionRulesTest.homeHighlights...`、`D3CrossPageUiTest.homeDynamics...`、截图 `11_home_task_dynamics.png` |
| 未知进度使用不确定进度、真实状态 | PASS | `HomeTaskDynamics` 使用 `LinearProgressIndicator` 无进度形式 + 未知文案；`TaskActionRulesTest` |
| 首页点击进入详情、进入完整任务中心、无任务隐藏 | PASS | `D3CrossPageUiTest`、`TaskCenterNavigationStateTest`（返回来源） |
| 账号退出/切换移除旧任务 | PASS | 复用 `TaskCenterViewModel` 会话净化；`TaskCenterViewModelTest` / `TaskCenterNavigationStateTest` |
| 空作品进入任务中心、保留常驻入口 | PASS | `ExportHistoryScreenTest.taskCenterEntryIsVisible...`、真机回归 114 项 |
| 清理“生成中”、提供文件失效筛选 | PASS | `ExportHistoryScreenTest`、`Ux05WorksEvidenceTest` |
| 文件状态区分与 IO 检查 | PASS（详情层） | `DetailResult` + `ExportResultScreen` 使用 `checkTaskVideo`；`TaskCenterScreenTest` 覆盖删除后不可用 |
| 返回恢复搜索/筛选/滚动/位置 | PASS | `ExportHistoryScreenTest.taskCenterRoundTrip...`（Compose 真机） |
| 重命名、分享、隐藏、删除回归 | PASS | 既有 `ExportHistoryScreenTest` + `Ux05WorksEvidenceTest` 均通过 |
| 从任务打开成片默认不播放、返回任务详情 | PASS | `D3CrossPageUiTest.taskOriginResult...`、截图 `12_task_detail_actions.png` |
| 失效引用不触发重做 | PASS | `TaskActionRulesTest`、`TaskDetailScreen` 仅提供 OpenResult/返回；缺失时无重做按钮 |
| Activity 重建后来源及返回恢复 | PASS（Compose 状态恢复） | 既有 `TaskCenterNavigationStateTest.stateRestoration...` + `rememberSaveable` 来源字段；真机旋转未单独重复本轮 |
| 快速切换底栏及连续返回 | PASS | 既有 `TaskCenterNavigationStateTest` 快速往返用例 |

## 剩余限制

- 文件失效筛选基于作品库目录中的 `available` 标记（目录由相册变更与打开详情时校验驱动），列表不批量扫描相册（沿用 #156 约定）。
- 从任务详情打开跨项目成片前不切换编辑器项目；项目切换仅在需要打开原项目时通过确认弹窗执行。
