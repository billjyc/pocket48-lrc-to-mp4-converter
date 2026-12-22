# Issue #148 [D3-04] 任务中心列表、详情与返回导航 — 验收报告

- 基线：`origin/main` `71b782b`；分支：`fix/d3-02-export-stability-closeout`
- 结论：**满足关闭条件（PASS）**；依赖 #149～#151 的跨页面业务入口保持预留，不纳入本轮范围。

## 1. Issue #148 原始验收条件逐项对照

| 验收条件 | 实现情况 | 测试方法 | 实际结果 | 证据路径 | 状态 |
| --- | --- | --- | --- | --- | --- |
| 全部、进行中、待处理、已结束筛选可用；导出只展示已停止记录 | `TaskCenterFilter` 四筛选 + `TaskCenterRules.filter`；单次导出忽略 Working、项目批量仅停止批次、AI 片段仅停止队列、AI 上传/分析运行中不暴露为可用导出入口 | JVM：`TaskCenterViewModelTest.filtersUseRealBucketsAndAccountErrorsDoNotBecomeEmptyState`、`TaskCenterDataSourcesTest`/`TaskCenterDataSourcesReviewFixTest`；Compose：`TaskCenterBackNavigationTest` 点击“进行中”恢复列表；设备：`TaskCenterNavigationDeviceTest` 真实 Store 批次行 | 通过；筛选切换与列表过滤正确；运行中/批量/AI 子任务不重复展示 | `evidence/test-logs/d3-ui-final.log`、`jvm-unit-test-summary.txt` | PASS |
| 覆盖空态、离线、局部失败、失效文件、批次展开和真实进度 | 空态/筛选空态/加载/离线/账号过期/退出/来源失败/部分损坏/失效任务/文件删除 `available=false`/批次子任务逐项/真实阶段进度 | Compose：`TaskCenterScreenTest`（空态与来源失败区分、离线/过期、详情子任务/失效文件/未知、2.0 字体小屏）；`D3UiEvidenceCaptureTest` 10 张真机截图（含异常态、浅色小屏） | 通过；空态不被误报为来源失败；失效文件显示“结果文件已删除或不可用”；批次子项与真实阶段/进度可展开 | `evidence/screenshots/06~10`、`evidence/test-logs/d3-ui-final.log` | PASS（真实文件被删除的自动探测 NOT TESTED，见 `remaining-issues.md`） |
| Compose 验证系统返回、筛选锚点、直接进入详情和账号失效，不自动提交或切项目 | `EditorScreen` 支持 `TaskDetailReturn` 来源返回、详情期间账号失效清选择并返回列表；`TaskCenterViewModel` 只读、不调用 submit/retry/restore/sync；本轮修复任务中心快速返回残留 `pendingTaskDetail` 风险 | Compose：`TaskCenterBackNavigationTest`（筛选与滚动锚点恢复）、`TaskCenterNavigationStateTest`（直接进入详情返回来源页、快速进出、退出/过期清空详情并回列表、A→B→A 迟到回调、删除任务失效页、配置重建保持筛选/详情/返回）、`TaskCenterNavigationDeviceTest`（真实 MainActivity 作品→任务中心→详情→返回→作品）、`TaskCenterScreenTest`；JVM：`TaskCenterViewModelTest`、`TaskCenterReadModelTest`、`TaskCenterDataSourcesReviewFixTest` 只读断言 | 全部通过；未自动提交 AI、未自动切项目、未触发重试/付费操作 | `evidence/test-logs/d3-ui-final.log` | PASS |
| 作品页常驻入口、保持三项底栏、导出中不可进入 | 作品页 actions 常驻“任务中心”（空作品可见）；保持创作/作品/设置三项底栏；`exportBusy` 禁用入口 | Compose：`ExportHistoryScreenTest.taskCenterEntryIsVisibleEvenWhenWorksIsEmptyAndDisabledDuringExport`、`taskCenterRoundTripPreservesSearchFilterAndListAnchor`；设备：`TaskCenterNavigationDeviceTest.worksEntryOpensTaskCenterAndBackReturnsToWorks` | 通过；入口常驻、三底栏不变、导出中禁用 | `evidence/test-logs/d3-ui-final.log` | PASS |
| 不展示其他账号任务/缓存；不自动提交/切项目/重试/重复付费；只读架构 | 账号作用域净化缓存、generation/owner 过滤迟到切片；详情仅展示“下一步”说明，仅保留真实“打开成片”与返回 | JVM：`TaskCenterViewModelTest` 多组账号切换/重新订阅/退出/过期/旧响应迟到测试；Compose：`TaskCenterNavigationStateTest.logoutAndExpiry...`、`rapidAccountSwitchWithLateCallbacks...`；代码审查 | 通过；旧账号标题/URI 在所有中间状态与最终界面均不出现；设备任务保留 | `evidence/test-logs/d3-ui-final.log`、`integration-review.md` | PASS |
| 跨页面入口（#149～#151 依赖） | `EditorScreen.openTaskDetail(key)` 与来源返回机制已预留并验证；工作台/AI 页面实际按钮入口留给第三批 | Compose 测试入口 `TaskCenterNavigationStateTest.directOpenedDetailReturnsToSourcePageAndRapidOpenBackStaysConsistent` | 已有导航能力通过；实际跨页面产品按钮未新增（按范围限制） | 本报告 §2 | PASS（现有能力）/ 第三批范围 NOT IMPLEMENTED |

## 2. 导航与账号隔离专项（B2）结果

| 场景 | 验证方式 | 结果 | 状态 |
| --- | --- | --- | --- |
| 作品页进入任务中心，再返回作品页 | 真机 `TaskCenterNavigationDeviceTest.worksEntryOpensTaskCenterAndBackReturnsToWorks`（系统返回） | 通过；任务中心文案消失、作品页入口恢复 | PASS |
| 列表进入详情，返回后恢复筛选及滚动锚点 | Compose `TaskCenterBackNavigationTest.detailBackRestoresFilterAndListAnchor` | 通过；“进行中”筛选保持、滚动锚点恢复、已结束记录不出现 | PASS |
| 直接进入任务详情，返回原来源页面 | Compose `TaskCenterNavigationStateTest.directOpenedDetailReturnsToSourcePageAndRapidOpenBackStaysConsistent`（与 EditorScreen 相同 `taskDetailReturn` 规则） | 通过；返回“来源页面”而非任务中心列表 | PASS |
| 详情展示期间账号退出 | Compose `logoutAndExpiryWhileAiDetailShowsImmediatelyClearsContentAndReturnsToList`；JVM `TaskCenterViewModelTest` | 通过；旧 AI 详情/标题立即清除、回到任务中心列表、设备任务保留、显示退出提示 | PASS |
| 详情展示期间账号过期 | 同上（Expired 分支） | 通过；显示登录过期提示，旧 AI 内容不残留 | PASS |
| A → B → A 快速切换及旧账号迟到回调 | Compose `rapidAccountSwitchWithLateCallbacksNeverShowsForeignTasksAndKeepsDeviceRows`；JVM `accountFirstAndDelayedOldSnapshot...`、`aToBToAQuickSwitch...` | 通过；迟到 A/B 响应不显示，当前 A 新响应才进入界面，设备行保留 | PASS |
| 当前任务被删除或已失效 | Compose `deletedSelectedTaskShowsInvalidDetailAndBackReturnsToList`；`TaskCenterScreenTest.detailShowsAiSubmissionUnknownAndInvalidTaskState` | 通过；显示“任务已失效或不存在”，返回列表正常 | PASS |
| Activity 重建后筛选、选择及返回恢复 | Compose `stateRestorationKeepsFilterSelectionAndBackTarget`（`StateRestorationTester`）；真机 `D3TaskFoundationDeviceTest` Activity recreate | 通过；重建后仍停留详情，返回列表筛选与内容保持 | PASS |
| 快速连续进入详情和返回 | Compose `directOpenedDetail...` 循环 4 次进入/返回；本轮修复 `EditorScreen` 快速返回清 `pendingTaskDetail` | 通过；无残留 pending 抢页、无崩溃 | PASS |
| 导出运行时任务中心入口正确禁用 | Compose `ExportHistoryScreenTest.taskCenterEntryIsVisibleEvenWhenWorksIsEmptyAndDisabledDuringExport`；代码 `EditorScreen.exportBusy` | 通过；导出运行/批量/AI 队列期间入口 disabled | PASS |
| 真实任务中心列表→详情（真实 Store） | 真机 `TaskCenterNavigationDeviceTest.seededStoppedBatchOpensDetailFromRealListAndReturnsWithBack`（写入独立项目批次队列，真实读取 Store 展示→详情→返回→作品页） | 通过；真实项目批次任务标题、类型、子任务在详情可见 | PASS |

## 3. 已知限制

- 真实视频文件被用户在相册删除后的 `available` 自动探测仍未在只读来源中访问 MediaStore（沿用 D3 第一批边界），展示层已支持 `available=false`；见 `remaining-issues.md`。
- 批量/AI 进度页未展示“已耗时”（沿用第二批已知问题，不伪造数据）。
- 工作台/AI 页面的详情直达按钮属于 #149～#151，本轮未新增业务入口，仅验证既有导航接口与路由恢复。
