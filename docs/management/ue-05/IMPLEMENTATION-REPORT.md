# UE-05 / Issue #103 实施报告：将分析授权、后台进度和结果接入 AI 面板

- 需求：[Issue #103](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/103)（Epic #100）
- 分支：`codex/ue-05-ai-workspace-panel`
- 独立 worktree：`/Users/xli62/AndroidStudioProjects/Lrctoccvideo-ue05`
- 基线：`origin/main` `e831ff0`（已包含 UE-04 合并提交 `c317b1f`）
- 实现提交：`4915898`（文档与证据见后续 docs 提交）
- 范围：AI 面板内嵌素材准备、分析授权、后台进度、取消/重试、离线缓存、结果展示与高光/章节定位；复用既有 AI Coordinator / Repository / `AiWorkspaceViewModel` 与任务状态，不新建第二套 AI 任务状态，不修改播放器底层实现、导出引擎与生产后端。

## 1. 实现摘要

1. **面板状态模型（纯逻辑）**
   - 新增 `ui/editor/AiPanelState.kt`：`AiPanelStage` 覆盖 `Disabled / Expired / SignedOut / Unlinked / Unavailable / OtherActiveTask / SourceMissing / SourceUnavailable / SourceUnsupported / SourceLoading / SourceConfirm / Consent / Uploading / Running / UploadRecovery / Failed / Cancelled / SyncPending / Result / Partial / Offline / FailedResult / NoRecommendation / Ready`。
   - `resolveAiPanelStage(editor, ai)` 只做派生映射，无副作用；跨项目/账号/素材任务仍由 `resolveAiPanelTaskScope` 隔离，历史/离线结果优先于能力门禁，保证只读结果仍可查看。
   - 新增 `hasActiveAiWork()`：识别运行中任务、可恢复中断上传、创建中任务；其他项目存在活跃任务时返回 `OtherActiveTask`，既不展示其他项目内容，也不允许直接启动新分析覆盖在途任务。
   - 新增 `AiPanelHighlightCandidate` 与 `resolveAiPanelHighlightCandidates(editor, ai)`：为 UE-06 提供加入片段列表所需的只读高光候选（高光 ID、标题、理由、分类、分数、有效区间、原始区间、项目/任务/结果版本、素材 ID/指纹、审核状态与是否修改）；过滤已忽略、非法区间和不可用素材；不创建 `ProjectClip` 或 `EditList`。

2. **面板内嵌 AI 工作流**
   - 新增 `ui/editor/AiPanelWorkflow.kt`：复用现有 `AiCard / AiNotice / AiCheckboxRow / AiStepList / AiSteps / AiPrimaryButton / AiSecondaryButton / AiFakeBadge` 等组件实现：
     - **回放下载/解析态**：展示 `AiSourceLoad` 标题、详情、进度与取消/重试，切换面板不取消下载；
     - **素材确认态**：展示当前素材与时长，下一步进入授权；
     - **分析授权态**：明确展示音频（分析所需）、可选弹幕与昵称、原始视频不上传、网络与费用说明；默认不勾选同意与弹幕；未同意或提交中禁用确认；提交中按钮锁定防止重复点击；相同任务时弹出「发起新分析 / 复用已有任务」选择；禁止展示示例价格；
     - **上传/运行态**：展示本地上传或云端分析阶段、百分比/不确定进度、可继续编辑提示、取消上传/取消分析（含云端取消确认对话框）、同步错误与重试同步、Fake 模拟提示；
     - **本地失败/中断/取消态**：按任务状态展示原因与「重试恢复 / 恢复上传 / 重新提交」入口；
     - **失败/取消态**：展示错误、可重试模块重试、重新同步、查看任务进度与继续编辑；
     - **结果同步中态**：服务端已完成但结果尚未同步时提供「重新同步」而不是误报失败；
     - **结果态**：展示内容概览、高光与章节定位列表、部分失败/高光失败提示、失败但保留旧结果提示、离线缓存提示与重新同步、无有效推荐结果提示；保留「查看分析结果」进入完整 AI 工作台查看审核/批量导出等既有能力。
   - 既有 `AiPanelContent` 继续保留 `ai-panel-disabled / expired / signed-out / unlinked / unavailable / need-video / ready / task / result / error` 等测试标签与文案兼容，原 UE-03/UE-04 面板交互与测试保持通过。

3. **项目弹幕快照与提交上下文**
   - 新增 `domain/ai/AiProjectDanmaku.kt`：`buildProjectDanmakuSnapshot(comments, offsetMs)` 把当前项目原始留言转换为不可变 `AiDanmakuSnapshot`，沿用 `AiDanmakuRules` 只应用一次项目偏移，避免使用全局 Fake 示例弹幕。
   - `AiEvent.LinkSubmitted` 增加可选 `danmakuSnapshot`；`AiWorkspaceViewModel` 在回放下载期间用 `pendingLinkDanmakuSnapshot` 保留项目快照，下载完成后绑定授权；`prepareProjectAnalysis(asset, projectId, danmakuSnapshot)` 在本地视频路径绑定项目快照并直接进入授权页。
   - `canUploadDanmaku` / `buildRequest` 改用 `state.danmakuSnapshot`；账号切换/登出重置为运行时默认快照，避免跨账号/跨项目残留。

4. **后台任务、恢复与竞态保护**
   - `EditorScreen` 生命周期 effect 改为应用 `RESUMED` 期间统一调用 `aiWorkspace.onForeground(true/false)`，不再仅全屏 AI 页面轮询；工作台 AI 面板可展示后台进度，离开页面不取消任务。
   - `onForeground` 对任意非终态且有 `jobId` 的任务恢复同步与轮询，不再要求 `screen == Running`。
   - 进程重建恢复非终态任务且应用在前台时，补一次同步并恢复轮询（`resumeRestoredJobIfActive`）。
   - 显式选择新素材/开始新授权流程清理 SavedState 并写入 `ai_restore_disabled`，重启时不会回退恢复账号历史任务。
   - `prepareProjectAnalysis` 与 `startLinkDownload` 增加活跃任务保护；回放链接切换到新项目时清理旧任务/结果/轮询/保存记录，避免旧项目任务归属错乱；`applySelectedAsset` 取消在途回放 `sourceJob`。
   - `resolveAiPanelTaskScope` 对「回放链接项目尚无编辑器视频」的豁免增加严格校验：仅当 AI 素材 `sourceId == replay:<当前链接 liveId>` 时归属当前项目，避免旧素材任务泄漏；`SharedLink.liveIdInUrl` 提供 liveId 提取。

5. **面板回到工作台编辑**
   - `EditorScreen` 本地视频开始分析改为调用 `prepareProjectAnalysis`，不再跳转独立 AI 页面；回放链接下载与后续授权、进度、结果也留在工作台 AI 面板内。
   - `EditorWorkspaceScreen` 新增可选 `onAiEvent: ((AiEvent) -> Unit)?` 并透传到 `AiPanelCallbacks`；现有测试调用保持兼容。
   - 原有「查看分析结果 / 查看任务进度 / 继续编辑 / 服务设置」等入口仍可进入完整 AI 工作台（审核、批量导出、重新分析等既有能力）。

## 2. 关键技术决策

1. **单一派生状态，不建第二套任务状态**：面板只从 `EditorUiState` 与既有 `AiWorkspaceUiState` 派生展示阶段，所有提交/取消/重试/同步均转发既有 `AiEvent`，不重复实现上传、轮询、幂等键或任务持久化。
2. **打开即安全**：`AiPanelContent` 无 `LaunchedEffect`、无自动事件；`prepareProjectAnalysis` 只做本地素材/快照绑定与授权页路由，不调用 `submit`；只有 `ConfirmAnalysis` 在已勾选同意后才会进入既有 `AiAudioUploads.submit`。
3. **跨项目在途任务保护**：单账号单 VM 状态模型下，不静默覆盖其他项目的活跃任务；面板显示 `OtherActiveTask` 通用提示并阻止直接开始新分析，避免丢失进度与产生并行付费任务；切回原项目后继续展示原任务。
4. **项目弹幕快照不可变**：授权页确认的是点击「开始分析」时构建的项目快照；授权页停留期间修改留言/偏移不会自动改变已准备的快照，避免确认内容与实际提交内容不一致（详见已知限制）。
5. **回放链接项目严格绑定**：无编辑器视频时仅凭当前回放链接 liveId 与 AI 素材 `sourceId` 匹配才视为当前项目任务；普通项目移除原片仍按 `Other` 隔离。
6. **恢复可追踪**：SavedState 增加恢复禁用标记；恢复出的非终态任务自动补同步与轮询；结果同步中与失败但保留结果分别建模。
7. **面向 UE-06 的只读候选接口**：候选接口输出有效审核区间与来源身份，供 UE-06 建立 `ProjectClip` 与持久化，不在 UE-05 重复实现片段集合。

## 3. 修改文件清单

### 生产代码

| 文件 | 职责与改动 |
| --- | --- |
| `domain/ai/AiProjectDanmaku.kt`（新增） | 项目留言 → 不可变 `AiDanmakuSnapshot` 映射，沿用 `AiDanmakuRules` |
| `domain/model/SharedLink.kt` | 新增 `liveIdInUrl` 提取回放 liveId |
| `ui/ai/AiWorkspaceUiState.kt` | `LinkSubmitted` 增加可选 `danmakuSnapshot`；新增 `hasActiveAiWork()` |
| `ui/ai/AiWorkspaceViewModel.kt` | 新增面板授权准备方法；项目弹幕快照绑定与下发；回放链接快照保留；活跃任务保护；前台同步/恢复轮询；SavedState 恢复保护；回放切换与 sourceJob 清理 |
| `ui/ai/AiWorkspaceScreens.kt` | 将项目弹幕可用性、回放加载标题/详情/进度辅助函数开放为 internal 供面板复用 |
| `ui/editor/AiPanelState.kt`（新增） | 面板阶段解析、活跃任务判断、UE-06 高光候选接口 |
| `ui/editor/AiPanelWorkflow.kt`（新增） | 面板内嵌回放加载、素材确认、授权、上传/运行进度、恢复、失败/取消、同步中与结果展示 |
| `ui/editor/AiPanel.kt` | 接入阶段分发与新工作流；保留既有标签/文案；回放项目来源绑定校验 |
| `ui/editor/EditorWorkspaceScreen.kt` | 新增 `onAiEvent` 透传至 AI 面板回调 |
| `ui/editor/EditorScreen.kt` | 全局前台轮询；面板内准备授权；回放链接留在面板；项目弹幕快照传入 |
| `res/values/editor_workspace_strings.xml` | 新增授权、费用、进度、恢复、状态与提示文案；清理被替换的未使用文案 |

### 测试

| 文件 | 覆盖 |
| --- | --- |
| `test/.../domain/ai/AiProjectDanmakuTest.kt`（新增） | 项目快照保序/文本/偏移、空项目无假数据、偏移只应用一次 |
| `test/.../ui/editor/AiPanelStateTest.kt`（新增） | 全阶段映射、服务/会话/素材/授权/上传/运行/结果/部分失败/离线/无推荐/同步中/失败保留结果、跨项目活跃任务、历史结果门禁、UE-06 候选（有效区间、审核状态、过滤已忽略/非法/素材失效） |
| `test/.../ui/editor/AiPanelTaskScopeTest.kt` | 既有隔离回归 + 回放链接项目来源匹配/不匹配用例 |
| `test/.../ui/ai/AiWorkspaceViewModelTest.kt` | 面板准备不自动上传且提交项目快照；回放链接绑定项目快照；活跃任务阻止跨项目覆盖/并行下载；进程重建恢复运行中任务并补同步/轮询；清理 SavedState 后不恢复旧任务 |
| `androidTest/.../ui/editor/AiPanelWorkflowTest.kt`（新增，15 项） | 未登录/过期、无素材/不可用/无音轨、Ready 不自动提交、授权勾选/费用/重复点击锁定、新分析选择、上传进度/取消/恢复、运行进度/取消对话框、部分失败与重试锁定、结果/定位/空推荐、离线缓存恢复、失败/取消/同步中/失败保留结果、回放加载、跨项目活跃任务隔离与返回恢复、运行中切面板保持进度与播放位置、360dp 大字体可达性 |
| `androidTest/.../ui/editor/Ue05EvidenceTest.kt`（新增，7 项） | 脱敏证据截图：授权、上传进度、运行中、部分失败、结果与定位、无推荐结果、360dp 大字体授权 |

### 文档与证据（`docs/management/ue-05/`）

- `IMPLEMENTATION-REPORT.md`、`ACCEPTANCE-REPORT.md`、`REVIEW-REPORT.md`
- `evidence/screenshots-device/`：真机 PGFM10 脱敏夹具截图 7 张
- `evidence/test-results/summary.txt`：命令与实际结果汇总

## 4. 构建与自动化测试结果

| 检查 | 命令 | 结果 |
| --- | --- | --- |
| JVM 单元测试 | `./gradlew :app:testDebugUnitTest` | **126 类 / 905 用例全部通过**，0 失败/错误/跳过（基线 887 + 本轮 18） |
| Debug APK | `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| AndroidTest APK | `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| Lint | `./gradlew :app:lintDebug` | BUILD SUCCESSFUL，0 errors；报告 132 项均为既有警告级检查，本次修改文件无新增功能性告警（仅 `EditorScreen.kt` 既有 `InlinedApi`/`ModifierParameter`） |

真机（OPPO PGFM10，Android 16 / API 36）仪器化测试：

- `AiPanelWorkflowTest` **15/15 PASS**
- `Ue05EvidenceTest` **7/7 PASS**
- 既有核心回归：`UnifiedWorkspaceTest` 7、`EditorWorkspaceScreenTest` 11、`UnifiedPlaybackTimelineTest` 6、`AiWorkspaceScreenTest` 26，共 **50/50 PASS**
- 上述 6 类合计 **72/72 PASS**
- AI 缓存/账号/恢复设备测试：`Ai02WorkspaceDeviceTest`、`Ai02RecoveryDeviceTest`、`Ai02CacheAndAccountDeviceTest` 共 **10/10 PASS**
- 真机冷启动冒烟：Debug 包 `Status: ok`、`LaunchState: COLD`、`TotalTime: 460ms`，crash buffer 无记录；未清空应用数据或覆盖真实素材。

## 5. 已知风险与限制

- **单账号单任务模型**：同一时刻仅跟踪一个 AI 任务；其他项目存在活跃任务时，当前项目 AI 面板显示「其他项目有进行中的 AI 任务」并阻止发起新分析（避免丢弃进度或并行付费）；多任务并行需后续任务中心（#37）设计。
- **无编辑器视频的回放链接项目**：结果与摘要可在 AI 面板查看，但共享播放器定位需先在视频面板绑定回放素材；此时定位区按既有「原片不可用」规则禁用并提供前往视频面板入口。
- **项目弹幕快照为授权准备时的不可变快照**：在授权页停留期间修改留言或时间偏移不会更改已准备快照；如需新内容需重新开始授权。
- **负偏移弹幕边界**：沿用 `AiDanmakuRules`，偏移后早于 0 的弹幕会被过滤；编辑器预览会将负时间钳制到 0，存在既有口径差异，本轮未改动既有规则。
- **重试上传的本地防重入**：本地恢复按钮依赖既有上传协调器互斥/幂等保护与状态切换，未新增独立 `submitting` 状态；相关链路已在 Fake 测试覆盖，真实服务未执行。
- **测试覆盖**：小屏/大字体覆盖授权页；运行中/结果页在 360dp + 2x 字体下未逐项截图，依赖滚动容器与 Compose 可达性；硬编码中文文案仍部分存在于面板工作流组件（与既有 AI 页面风格一致），未全部迁入资源。
- **隐私**：新增代码未输出 Token、签名 URL 或用户敏感信息；所有真实网络/付费入口仍受既有 `serviceEnabled` / 能力门禁 / 授权确认约束。

## 6. 未验证事项（NOT TESTED）

- 真实在线 AI 服务登录、真实音频上传、ASR/LLM 调用、真实计费与真实历史任务同步：按任务要求未发起，全部验证基于 Fake 与夹具状态，标记 **NOT TESTED / 不适用**。
- 真实系统文件选择器与真实口袋48回放链接的完整手工下载/分析链路：仅由 Fake/夹具覆盖，标记 **NOT TESTED**。
- 真机物理旋转、TalkBack 语音走查、软键盘弹窗专项、真机手工修改留言后在授权页确认的行为：标记 **NOT TESTED**。
- 完整导出/相册发布流程：本阶段未修改导出引擎，未重跑完整 UI 导出，沿用 UE-03/UE-04 证据。

## 7. 后续阶段接入建议

- **UE-06（#104）**：直接调用 `resolveAiPanelHighlightCandidates(editor, ai)` 获取当前项目有效高光候选（含审核状态/修改后区间/素材来源），据此创建或更新 `ProjectClip` / `EditList`；不要读取 `AiPanelState` 内部展示阶段或重复计算区间。面板内「加入片段」可在后续通过新的显式回调接入，不修改现有 `AiPanelCallbacks` 语义。
- **UE-07（#105）**：AI 任务结果/离线状态仍由既有 Repository/快照提供；统一导出队列复用现有 `AiClipExportCoordinator` 兼容适配，不依赖面板 UI 状态。
- **任务中心（#37）**：如需同时跟踪多项目 AI 任务，应在 ViewModel/任务存储层扩展为按项目/任务 ID 的任务集合，而非在面板层绕过 `hasActiveAiWork` 保护。
