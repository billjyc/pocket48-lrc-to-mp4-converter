# 独立自审记录

## 审查范围

本批全部生产与测试改动：`TaskCrossPage`、`TaskDetailScreen`、`HomeTaskDynamics`、`EditorScreen`、`ExportHistoryScreen`、`ExportResultScreen`、`EditorViewModel`、`ReplayDownload*`、`AiRecoveryRules`、`AiTaskRowMapper`、`AiWorkspaceViewModel`、`AiPanelWorkflow`、`AiWorkspaceScreens`、`AiRecoveryDialog` 及对应测试与资源。

## 自审清单与结论

| 检查项 | 结果 | 说明 |
| --- | --- | --- |
| 是否存在重复任务来源 | 否 | 首页直接复用 `TaskCenterReadModel` 聚合结果；未新增来源 |
| 是否存在重复业务状态机 | 否 | 仅新增只读规则（`TaskActionRules`/`ReplayResumeRules`/`AiRecoveryRules`），业务状态仍由原协调器持有 |
| 是否绕过前台导出限制 | 否 | 未修改导出协调器/准入；重新导出需回原项目前台流程 |
| 卡死检测是否失效 | 未涉及 | 未修改 `ExportStallDetector`/前台会话 |
| 旧任务是否污染新任务 | 已防护 | 回放取消按任务 ID 去重；迟到状态按 `currentReplayTaskId` 过滤；任务动作执行前按权威版本/动作重新校验 |
| 是否存在跨项目误操作 | 已防护 | 跨项目打开项目需确认；查看回放任务仅匹配当前项目；AI 任务携带 projectId 不自动切换项目 |
| 是否存在账号数据泄露 | 已防护 | `TaskCenterViewModel` 既有净化；`OpenTaskFromCenter` 拒绝其他账号；离开详情/成片页清理 UA |
| 是否存在自动上传或重复计费 | 已防护 | 所有跨页路径不调用 submit/createJob/retryJob；未知创建仅打开确认弹窗；确认后才 `resume` 同键同请求 |
| 是否存在 Unknown 直接重试 | 已防护 | `TaskActionRules` 拒绝 Unknown Retry；详情 UI 过滤未知重试按钮；AI 未知走核验 |
| 恢复时是否覆盖用户编辑 | 未涉及 | 未修改项目恢复/样式/片段保存逻辑；项目切换保留当前草稿 |
| 已成功文件重复发布 | 未涉及 | 未修改发布/对账；任务视图只读 |
| Compose 重组重复触发业务动作 | 已检查 | LaunchedEffect 仅观察状态并更新导航；按钮点击才派发动作；无 Composable 直接业务调用 |
| 导航返回状态丢失 | 已检查 | `taskCenterReturn`/`taskDetailReturn`/`taskResultUri`/`pendingOpenProjectId` 使用 `rememberSaveable`；测试覆盖快速往返 |
| 仅测试模拟宿主遗漏真实页面 | 已检查 | 真实页面 Compose/设备测试覆盖；`TaskDetailScreen` 无 `TestHost` 复制的导航逻辑 |
| 测试结果与报告一致 | 已核对 | 114 项真机结果来自 `adb am instrument` 实际输出；JVM 1079 来自测试 XML 计数 |

## 自审发现与整改

1. **Lint 本地资源读取错误（P1 门禁）**：`EditorScreen` 在 `LaunchedEffect` 中调用 `context.getString` 触发 `LocalContextGetResourceValueCall` error。
   - 已整改：提前用 `stringResource` 取值，门禁恢复 0 errors。
2. **Lint 新增未使用资源（P2 门禁）**：新增/替换后产生 12 条 `UnusedResources` 告警。
   - 已整改：复用既有 `phase8_all_works`、`phase8_completed_works`、`ux05_incomplete_hint`、`video_download_interrupted_hint` 等资源；删除不再使用的新增/旧资源；Debug/Release 告警数恢复到基线 157/155。
3. **AI 可重试失败按钮缺失（P1 功能回归）**：`AiRecoveryRules` 初版对 `RetryableFailure` 的 `canResumeUpload` 为 false，导致 AI 面板/Transfer 的“重试恢复”按钮消失，真机回归发现 2 项失败。
   - 已整改：`RetryableFailure` 标记 `canResumeUpload=true`；复跑 `AiPanelWorkflowTest` + `AiWorkspaceScreenTest` 42 项通过，并纳入最终 114 项回归。
4. **AI 失败待核验行同时暴露 Retry（P1 一致性）**：`AiTaskRowMapper` 的 Failed 分支对 `create_pending_verification` 同时添加 Retry 与 VerifyRequest。
   - 已整改：`needsVerification` 优先，仅添加 `VerifyRequest`，原因码归一为 `create_outcome_unknown`，禁止直接重试。
5. **真机测试统计误计（证据一致性）**：首次 Gradle `connectedDebugAndroidTest` 多类参数只执行首类 3 项。
   - 已整改：改用 `adb shell am instrument` 完整类列表，获得真实 114 项通过日志，并保留该日志作为证据。
6. **Compose 新测试选择器歧义（P2 测试问题）**：`重新下载`/`核验原请求` 文案在弹窗与按钮重复导致多节点断言失败。
   - 已整改：测试改为断言弹窗确认 tag 与唯一说明文案，复跑通过。

## PR #157 独立审核问题修复（第二轮自审）

| 审核项 | 发现 | 修复 | 验证 |
| --- | --- | --- | --- |
| P1-01 同账号任务异步隔离 | 仅 scope/scopeEpoch 无法区分同账号连续打开任务，迟到 A 响应可能覆盖 B | `ActionContext` 增导航代次；打开/退出/切换推进代次并取消旧页面读取/同步/确认；snapshot/uploadState/asset/review/clipQueue/extras/guard/poll 写入前重新校验 | `openingTaskDropsLateResponseFromPreviousTaskAndSupportsRapidTaskSwitch`、`leavingTaskPageBeforeResponseDropsLateReadAndClearsConfirmation` |
| P1-02 请求/素材上下文隔离 | 打开新任务保留旧 source/project/lastRequest；已取消任务可能用旧请求重提；缺少上传完成未创建分析的确认 | 打开前清空任务上下文与 saved job；从权威 record/binding 恢复；`lastRequestTaskId` 绑定任务；无权威请求拒绝重提；新增 `PendingCreate` 费用确认 | `switchingFromTaskAToCancelledTaskB...`、`cancelledTaskWithoutAuthoritativeRequestRefusesResubmit`、`pendingCreateRequiresExplicitCostConfirmation...` |
| P2-03 回放续传分片校验 | 只校验首字节与结构长度，缺权威完整性信息仍可续传；执行前未重复校验 | 合法索引文件名/范围；全量 TS 包同步字节；journal 分片长度+SHA-256 证据；区分结构与完整性；点击续传与协调器 submit 双重校验；下载器仅复用证据匹配分片 | `ReplayResumeRulesTest`、`ReplayResumeDeviceTest`（含后续包损坏/完整包边界截断/非法索引/校验后变化/提交前复核） |
| P2-04 确认绑定任务身份 | `showVerifyOriginalDialog` 布尔状态在切换任务后迟到确认可能触发当前任务恢复 | `RecoveryConfirmation` 绑定 epoch+scope+taskId+navigation+kind；切换/退出/登出失效；确认前复核状态；同步消费令牌防双击；账号/任务隔离 | `verifyConfirmationInvalidAfterTaskSwitchAndDoubleConfirmOnlyRunsOnce`、`D3AiRecoveryUiTest` |

- 根因修复：`ReplayDownloadCoordinator.submit` 写新 journal 时曾会清空既有 `segmentManifest`，已改为同任务同来源时保留 `downloadedBytes/segmentCount/completedSegments/segmentManifest`，并在执行真正续传前再次校验。
- 根因修复：`ensureJobExtras` 原独立协程未随导航取消，已改用可取消 `extrasJob` 并在 `clipExports.restore` 前后重新校验导航代次与 jobId。
- 根因修复：实际提交续传失败时 ViewModel 将 `replayResume` 置回 `NeedsReparse`，避免 UI 仍显示“继续下载”。

## PR #157 最终定向审核修复（第三轮自审）

| 审核项 | 根因 | 修复 | 验证 |
| --- | --- | --- | --- |
| P1 HLS 分片来源身份未绑定 | 证明仅含 index/长度/SHA-256，只能证明本地文件未变，播放列表变化后同 index 不同媒体 URL 会被错误复用 | 证明新增 `urlFingerprint`（规范化完整 URL 含全部查询参数的 SHA-256，不持久化原始 URL）与 `mediaSequence`；`HlsMediaPlaylist` 解析 `#EXT-X-MEDIA-SEQUENCE`；`ReplaySegmentReuse.canReuse` 同时校验索引/来源身份/media sequence/长度/SHA-256/TS 结构；旧 manifest 缺来源身份解码丢弃不复用 | `ReplaySegmentSourceIdentityTest`（10 项）、`HlsMediaPlaylistTest`（+3）、`ReplayResumeDeviceTest`（并发证明） |
| 单分片身份变化错误清空任务 | 显式重下流程先 `discard` 整个任务目录；历史证明与单分片校验缺少逐片复用决策 | 重下不再清空任务目录/journal，按当前播放列表逐片校验复用；下载器仅删除并重下失效分片，保留其他验证通过分片；协调器按当前索引过滤过期证明 | `singleSegmentIdentityChangeOnlyRedownloadsThatSegment`、`interruptedRecoveryReusesOnlyConfirmedSegments...`、`ReplayResumeDeviceTest` |
| 并发/持久化与残片续写 | 残片名仅含 index，播放列表变化可能 Range 续写旧残片；并发证明依赖 `proofMutex` 串行合并 | 残片文件名绑定 URL 指纹 + media sequence，身份变化清理同 index 旧残片；分片改名后再持久化证明；`proofMutex` 串行读改写 journal | `partialFragmentIsBoundToSourceIdentity...`、`concurrentSegmentCompletionsDoNotLoseProofs`、`ReplayResumeDeviceTest.concurrentSegmentProofsAreMergedWithoutLosingOtherProofs` |

- 修复 `ReplayDownloadCoordinator.runPipeline`：播放列表变化时过滤已不在当前播放列表内的旧证明并更新 journal，避免 `completedSegments` 与旧身份残留。
- 修复下载器进度种子：仅已确认可复用的分片计入起始进度，避免待重下分片重复计数。
- 未修改 AI 工作台导航/确认/素材隔离逻辑，未引入新依赖。

## 结论

未发现剩余 P0/P1 缺陷；P2 问题已在本批范围内整改。PR #157 独立审核四项问题及最终 HLS 来源身份 P1 均已修复并通过 JVM（1100 项）、真机回归（81 + 51 项）、构建与 Lint 门禁。仍存在的外部验证限制记录在 `remaining-issues.md`，未将未执行项标记为 PASS。
