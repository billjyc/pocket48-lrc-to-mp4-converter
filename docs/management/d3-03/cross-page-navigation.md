# 跨页面导航与返回关系

## 页面与返回图

```text
创作首页 (Home)
  ├─ 任务动态卡片 ──► 任务详情 (TaskDetail) ──返回──► 创作首页
  ├─ 查看全部 ──────► 任务中心 (TaskCenter) ──返回──► 创作首页
  └─ 开始创作 ──────► 工作台 (Style)

作品页 (History)
  ├─ 任务中心 ──────► 任务中心 (TaskCenter) ──返回──► 作品页（保留搜索/筛选/滚动）
  ├─ 导出失败/中断卡 ─► 任务详情 (TaskDetail) ──返回──► 作品页
  └─ 成片 ──────────► 成片结果 (HistoryResult, origin=Gallery) ──返回──► 作品页

任务中心 (TaskCenter)
  └─ 任务行 ────────► 任务详情 (TaskDetail) ──返回──► 任务中心（保留筛选/锚点）

任务详情 (TaskDetail)
  ├─ 打开成片/片段 ─► 成片结果 (TaskResult, origin=TaskDetail) ──返回──► 任务详情
  ├─ 查看分析结果 ──► AI 工作台 (Ai, Results/Partial/Running) ──返回──► 任务详情(来源)
  ├─ 前往核验原请求 ► AI 工作台 (Ai, Transfer + 核验确认) ──返回──► 任务详情(来源)
  ├─ 打开 AI 工作台 ► AI 工作台 (Ai, 上传/运行/队列页)
  ├─ 前往原项目 ────► 切换确认弹窗 ──确认──► 工作台 (Style)（加载原项目）
  └─ 查看回放任务 ──► 工作台视频面板 (Style, Panel.Video)（仅当前项目回放匹配时）

工作台视频面板 (Panel.Video)
  └─ 当前回放“任务详情” ─► 任务详情 (TaskDetail) ──返回──► 工作台（保留编辑状态/播放头/暂停）
```

## 宿主路由实现

- `EditorScreen` 保存页面状态：`page`、`taskCenterReturn`、`taskDetailReturn`、`taskResultUri`、`pendingOpenProjectId`。
- 只有从列表进入详情才显示/返回任务中心；从首页或作品页或工作台直接进入详情时返回原来源页。
- 任务详情打开 AI 页面时保留 `taskDetailReturn`，不自动打开编辑项目；退出 AI 页面后按原逻辑回到工作台/首页，不抢占其他路由。
- 项目切换确认弹窗 `task.project-switch.confirm`：确认后通过已有 `EditorUiEvent.OpenProjectTarget` 加载目标项目；项目加载成功后才切入 `Style`，失败则留在详情并展示错误。
- 账号变化/退出：任务中心立即清空旧账号选择；`EditorScreen` 观察到 `shouldLeaveDetail` 时立即离开详情/成片页并清理返回目标，避免旧账号信息残留。
- 配置重建：页面、返回来源、结果 URI 与待加载项目 ID 使用 `rememberSaveable`；任务中心选择与筛选由 Activity 级 ViewModel 保存。

## 不自动执行原则

- 打开任务中心、任务详情、成片结果或 AI 页面均不调用导出、上传、创建分析、重试、取消或重新推荐。
- 任务详情动作只包含引用与动作类型；宿主执行前按当前权威行重新校验（`TaskActionRules.allows`）。
- 未知结果（`export_result_unknown` / `create_outcome_unknown`）禁止直接重试；AI 原请求核验需二次确认。
- 跨项目操作必须经用户明确确认；AI 页面不会因任务记录中的 `projectId` 静默切换当前编辑项目。
