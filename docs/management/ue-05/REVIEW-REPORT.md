# UE-05 / Issue #103 独立审查与修复记录

- 审查对象：`codex/ue-05-ai-workspace-panel`（基线 `e831ff0`，实现提交 `4915898` + 后续修复）
- 审查方式：独立只读子 Agent 静态审查未提交改动与相关现有代码，重点检查重复上传/计费、项目/账号/素材绑定、异步竞态、隐私门禁、后台恢复、AI 高光定位与 UE-06 接口；实施者修复后补充测试并全量回归。
- 审查结论：**未发现 P0 级问题**；首轮发现 P1×2、P2×7、P3 若干，确认有效的问题均已修复并补充回归测试。

## 1. 独立审查发现与处理

| 级别 | 位置 | 问题 | 处理 | 状态 |
| --- | --- | --- | --- | --- |
| P1 | `AiWorkspaceViewModel.kt` `prepareProjectAnalysis` / `startLinkDownload` | 切换项目 A 有活跃任务时，在 B 发起新分析会无条件 `applySelectedAsset` 清空 A 的任务跟踪/保存记录，A 上传或云端仍可能继续运行并计费，同时产生并行付费任务 | 新增 `AiWorkspaceUiState.hasActiveAiWork()` 与 `AiPanelStage.OtherActiveTask`：不展示其他项目内容，并阻止直接开始新分析/回放下载；VM 两入口增加活跃任务守卫；跨项目启动回放时先清理旧任务/结果/轮询/保存记录；补充 JVM `activeTaskGuardPreventsCrossProjectOverwriteAndParallelTask` 与面板 `foreignProjectTaskIsHidden...` 回归 | **已修复** |
| P1 | `EditorScreen.kt` / `AiWorkspaceViewModel.startLinkDownload/adoptDownloadedAsset` | 回放链接项目未绑定项目弹幕快照，生产环境授权页无法选择弹幕（`runtime.danmakuSnapshot=null`），Fake 环境可能误用全局示例快照 | `AiEvent.LinkSubmitted` 增加 `danmakuSnapshot`；`EditorScreen` 传入 `buildProjectDanmakuSnapshot`；`AiWorkspaceViewModel` 用 `pendingLinkDanmakuSnapshot` 跨下载保留并在下载完成后绑定授权；补充 JVM `linkDownloadBindsProjectDanmakuSnapshotAndSubmitsProjectSnapshot` | **已修复** |
| P2 | `AiPanel.kt` `resolveAiPanelTaskScope` | 回放链接项目无编辑器视频豁免未校验素材来源，可能把旧素材/旧链接任务展示为当前项目结果并输出给候选接口 | 豁免要求 `boundAsset.sourceId == "replay:<当前链接 liveId>"`，新增 `SharedLink.liveIdInUrl`；补充来源匹配/不匹配测试 | **已修复** |
| P2 | `AiWorkspaceViewModel.kt` 恢复路径 | 进程重建时 `onForeground(true)` 可能早于异步恢复且 `jobId=null`，恢复出运行中任务后不会自动同步/轮询 | 恢复快照/恢复完成任务后调用 `resumeRestoredJobIfActive`，前台时立即同步并恢复轮询；补充 JVM `processRecreationRestoresRunningJobAndResumesSyncAndPolling` | **已修复** |
| P2 | `AiPanelState.kt` / `AiPanelWorkflow.kt` | `Completed + result=null` 误报「分析未完成」且无同步入口；`Failed` 但保留旧结果被显示为「已完成」且无失败提示 | 新增 `SyncPending` 与 `FailedResult` 阶段；同步中提供「重新同步」；失败保留结果时状态徽标显示失败并提供重试；补充状态单测与面板 `syncPendingAndFailedWithResultOfferRecoveryWithoutCreatingNewTask` | **已修复** |
| P2 | `AiWorkspaceViewModel.kt` SavedState 恢复 | 面板准备授权后清理 SavedState，但重启仍可能回退恢复账号最近上传任务/旧项目 | `clearSavedJob(disableRestore)` 写入 `ai_restore_disabled` 标记（显式新素材/新流程为 true，登出清理为 false 保持既有账号历史兼容）；恢复时遇到标记直接跳过；补充 JVM `clearedSavedJobDoesNotFallbackRestoreOldAccountTaskAfterRecreation` | **已修复** |
| P2 | `AiWorkspaceViewModel.kt` `applySelectedAsset` | 未取消在途回放解析 `sourceJob`，切换素材后仍可能后台解析/提交下载 | `applySelectedAsset` 取消并清空 `sourceJob`，同时清理 `pendingLink*`；回放下载/切换相关既有测试回归通过 | **已修复（代码与回归；未新增单独竞态用例）** |
| P2 | `AiWorkspaceViewModel.startLinkDownload` | 新项目回放链接覆盖 `projectId/projectScope` 但保留旧项目任务/结果，可能归属错乱 | 启动回放下载前先执行活跃任务守卫；切换项目时清理旧任务/结果/审核/导出队列/保存状态；补充活跃任务守卫与回放快照测试 | **已修复** |
| P2 | `AiPanelState.kt` UE-06 候选接口 | 未过滤 `Rejected` 高光、未暴露审核状态/修改标记、未校验素材可用性 | 候选增加 `reviewStatus`/`edited` 字段；过滤 `Rejected`、非法区间及源/编辑器素材不可用；补充候选过滤/状态/失效素材测试 | **已修复** |
| P3 | `AiPanelWorkflow.kt` / `AiPanel.kt` | 非法区间提示在结果正文与定位区重复展示 | 移除结果正文重复提示，仅保留定位区提示 | **已修复** |
| P3 | `AiPanelWorkflow.kt` 取消分析按钮 | 取消云端按钮错误依赖 `gate.canAnalyze`，能力受限时无法取消运行中任务 | 取消按钮不再依赖新建分析能力，仅受 `cancelling` 与事件回调可用性约束 | **已修复** |
| P3 | `AiPanelWorkflow.kt` 回放错误重试文案 | 复用「重新同步」文案语义不符 | 新增 `ai_panel_source_retry`「重试下载」 | **已修复** |
| P3 | `AiPanelWorkflow.kt` / `AiPanelState.kt` | 死代码分支（`fakeSimulation` 不可达、`SourceConfirm` 无音轨不可达）与新增/旧未使用字符串 | 移除不可达分支；清理未使用字符串资源，Lint 回到基线 132 项 | **已修复** |
| P3 | `AiPanelWorkflow.kt` 部分文案硬编码、装饰符号/进度无语义、小屏仅覆盖授权页、负偏移弹幕与快照时点 | 本地化/可访问性/测试覆盖的改进项 | 保留为已知改进项并在实施报告记录；核心可访问性（触控高度、风险错误文案、定位禁用提示）已有覆盖 | **接受（记录）** |

## 2. 复审核对点

- **打开面板不触发网络/付费**：`AiPanelContent` 无副作用；`AiPanelWorkflowTest` 所有初始态断言事件为空；VM `panelPrepare...` 与回放快照测试断言未同意时 `uploads.states` 为空。
- **重复提交/重复计费**：`confirmAnalysis`/`confirmSource`/`submitUpload`/`RetryHighlights`/`confirmCancelJob` 既有防重入与幂等键逻辑未弱化；面板按钮在 `submitting/retrying/cancelling` 期间禁用；新分析选择对话框保持显式选择。真实服务未触发，无法做真实账单验证（NOT TESTED）。
- **项目/账号/素材隔离**：`resolveAiPanelTaskScope` 保持活动账号、项目、素材身份校验；回放链接豁免增加 liveId/sourceId 严格匹配；其他项目活跃任务仅显示通用 `OtherActiveTask` 提示，不泄露项目名/素材/结果。
- **异步竞态**：项目切换、面板切换、回放下载→素材→授权→提交、账号切换、进程重建、前后台同步均补充用例；`onForeground` 幂等并只由应用生命周期驱动，无 Compose 重组触发的重复轮询。
- **高光定位与 UE-04**：`AiPanelLocateSection` 标签与回调保持不变，`UnifiedPlaybackTimelineTest` 6/6 在最终代码上通过；素材不可用禁用与锚点恢复行为不变。
- **UE-06 接口**：只读候选结构包含有效区间、原始区间、任务/结果/素材身份与审核状态，过滤已忽略与失效素材；不依赖展示层内部细节，不重复定义 `ProjectClip`/`EditList`。
- **隐私**：新增代码无日志输出凭据/URL/用户敏感信息；生产服务门禁与 `runtime.danmakuSnapshot` 默认行为保留。

## 3. 修复后验证

- JVM：`./gradlew :app:testDebugUnitTest` → **126 类 / 905 用例全部通过**。
- 构建/Lint：`./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug` → BUILD SUCCESSFUL；Lint 0 errors，132 项均为既有警告级检查。
- 真机（OPPO PGFM10，Android 16）：
  - 新增 `AiPanelWorkflowTest` 15/15、`Ue05EvidenceTest` 7/7；
  - 既有核心 `UnifiedWorkspaceTest` 7/7、`EditorWorkspaceScreenTest` 11/11、`UnifiedPlaybackTimelineTest` 6/6、`AiWorkspaceScreenTest` 26/26；
  - 上述合计 **72/72 PASS**；
  - `Ai02WorkspaceDeviceTest` + `Ai02RecoveryDeviceTest` + `Ai02CacheAndAccountDeviceTest` **10/10 PASS**；
  - Debug 冷启动冒烟 COLD 460ms，无 crash。

## 4. 剩余风险

- 真实在线 AI 登录/上传/ASR/LLM/计费以及真实回放下载未执行（按零费用约束），标记 NOT TESTED；付费路径安全性依赖既有协调器幂等与门禁测试。
- 单账号单任务模型下通过 `OtherActiveTask` 阻止并行新分析；若未来需要多项目并行任务，应在任务中心（#37）扩展。
- 部分 P3 改进项（全面本地化资源、进度可访问性语义、更多小屏/大字体结果页截图、负偏移弹幕统一口径）已记录，留待后续迭代。
- 独立审查为静态审查，未自行运行 Gradle/设备测试；上述验证由实施者在修复后实际执行。
