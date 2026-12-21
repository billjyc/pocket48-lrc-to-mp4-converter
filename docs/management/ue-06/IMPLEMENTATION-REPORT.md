# UE-06 / Issue #104 实施报告：手动剪辑与 AI 高光共用片段列表

- 需求：[Issue #104](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/104)（Epic #100；后续契约参考 #105、#106）
- 分支：`codex/ue-06-unified-clip-list`
- 独立 worktree：`/Users/xli62/AndroidStudioProjects/Lrctoccvideo-ue06`
- 基线：`origin/main` `e831ff0`（包含 UE-04 合并提交 `c317b1f`）
- 实现提交：`3b0b7d9`；审查修复提交：`5a4797b`；合并最新 main（含 UE-04/UE-05）并整合 AI 面板片段入口：`8d3b4e6`
- 范围：统一 `ProjectClip` / `EditList` 片段集合、手动片段 CRUD 与精确时间编辑、AI 高光加入与原始推荐隔离、排序/选择/撤销/总时长、草稿持久化与兼容、统一播放器定位预览、为 UE-07/UE-08 提供只读导出契约；未重构导出引擎、未修改播放器底层实现，未依赖未合并的 UE-05 分支。

## 1. ProjectClip 与 EditList 最终数据契约

```kotlin
enum class ClipOrigin(val wire: String) { Manual("manual"), AiHighlight("ai") }

data class ProjectClip(
    val id: String,                    // 稳定 UUID / 旧草稿已有 ID，永不以列表下标作身份
    val title: String,                 // 本地标题（AI 加入默认「片段 N」，不写入云端标题/总结）
    val range: ExportRange,            // 半开区间 [startUs, endUs)，endUs 必填；keepContext 随片段保存
    val selected: Boolean = true,      // 导出选择状态，与预览状态、排序独立
    val assetId: String? = null,       // 引用的共享素材 ID；纯弹幕片段可为 null
    val fingerprint: String? = null,   // 素材指纹，用于重新关联/素材变化后复核
    val recommendationRef: String? = null, // AI 推荐的不透明去重引用；手动为 null
    val origin: ClipOrigin = if (recommendationRef != null) AiHighlight else Manual,
    val originalRange: ExportRange? = null, // AI 原始推荐区间（只读审计与恢复推荐，编辑 range 不修改它）
    val sourceResultVersion: Long? = null,  // 加入时的 AI 结果版本（仅 AI 来源）
)

data class EditList(val revision: Long, val clips: List<ProjectClip>) // 物理顺序即导出顺序
```

- **来源**：`origin` 显式区分 `Manual` / `AiHighlight`；旧草稿缺少 `origin` 时按 `recommendationRef` 推导；显式 `Manual` 的 AI 元数据在解码时归一化为空（`originalRange/sourceResultVersion/recommendationRef`）。
- **选中**：每个片段独立 `selected`，新增默认选中；全选/全不选/单段切换只改选择，不改变顺序与区间。
- **排序**：物理列表顺序即用户编辑顺序；`MoveClip(clipId, anchorClipId, placeAfter)` 按稳定 ID 移动，选择集合随 ID、不随下标。
- **当前预览**：面板局部 `previewingClipId` + 共享 `EditorPlayback` 临时预览目标；与 `selected`（导出选择）和列表顺序严格区分；删除当前预览片段退出预览并恢复首次锚点。
- **草稿兼容**：`ProjectDraft` v2 保持 `revision / clips / activeClipId`；新增字段为可选写入；旧 v1 升级、缺少新字段的 v2 草稿均可读取；可选字段损坏安全忽略而不丢弃片段；不修改 `version` 常量，旧版本读取器可忽略未知可选字段。

## 2. 实现摘要

1. **Domain 规则 `domain/model/ProjectClipRules.kt`（新增）**
   - 区间校验：负起点、缺结束、零时长素材、结束不晚于开始、超出素材范围、不足 1 帧；最短时长复用 `ExportRange.minimumDurationUs`（30fps=33334µs、24fps=41667µs、25fps=40000µs、60fps=16667µs）。
   - 实际素材时长边界 `rangeDurationUs(video, fallback)`：存在原片元数据时以真实视频时长上限，避免输出时长或更长弹幕时间轴允许保存超出原片尾部的片段；无原片元数据时回落可访问时长。
   - 新建默认区间：从播放头开始、默认 10 秒并收紧到合法范围，尾部不足一帧自动收紧为最后一帧；零时长/不足一帧返回可读原因。
   - 逐帧微调 `nudgeEdge(Start/End, ±1)`：长整型防溢出，保持至少一帧与上下界。
   - 标题：本地默认「片段 N」，避免重复（gap 复用最小未占用编号）；空白输入回退已有标题或默认名。
   - 集合操作：`manualClip`、`aiClip`、`editedClip`（保留来源/原推荐/素材/选择/keepContext）、`restoredRecommendation`（仅 AI 片段且有合法原推荐）、`moveClip`、`withSelection`、`selectAll`、`clearSelection`、`clipUnchanged`。
   - 不透明引用 `recommendationRef(scopeKey, jobId, resultVersion, highlightId)`：长度前缀编码后确定性 UUID，不落盘账号/jobId/highlightId/云端标题明文；账号作用域/版本/高光变化即不同引用。
   - 导出契约 `buildContract(...)` / `ClipExportContract`：按用户顺序输出全部片段、有效片段区间、选中片段、`orderedSelected`、无效片段与选中无效原因、`selectedCount`、`totalSelectedDurationUs`；重叠与手动重复合法，不增额外限制；不改动/不静默删除片段。
2. **AI 接入独立接口 `ui/editor/ClipAiImport.kt`（新增）**
   - `resolveAiHighlightClip(ai, highlightId)`：校验 `resolveAiPanelTaskScope == CurrentProject`、结果与任务 `jobId` 一致、`result.sourceFingerprint` 与当前原片一致、完整素材 id/指纹/可用性、高光存在且未 `Rejected`、`AiHighlightReviewRules.effectiveRange`（采用审核后有效区间）与原始推荐区间都有效并落在原片范围；按凭证去重既有片段（返回现有片段 ID/标题）；产出可交给编辑器的 `AiClipImport`（含项目 ID、不透明推荐引用、有效/原始区间、结果版本、素材身份）。
   - 不改 AI 原始结果、review 记录或任务流程；不依赖 UE-05 分支新增类型。
3. **编辑器状态与 ViewModel**
   - `EditorUiState` 新增 `ClipFeedback`（按 projectId 隔离的成功/错误反馈）、`ClipUndo`（单级删除撤销）、`ClipOperationResult`（带 requestId 成功/失败/重复结果，供编辑弹层关闭或保留输入重试）；保留既有 `clips`、`activeClipId`、`revision`。
   - `EditorUiEvent` 新增：`SaveClip`、`MoveClip`、`RemoveClip`、`UndoRemoveClip`、`SetClipSelected`、`SelectAllClips`、`ClearClipSelection`、`RestoreRecommendation`、`AddAiClip`、`AckClipOperation`、`ClearClipFeedback`。
   - `EditorViewModel` 通过 `ProjectEditRepository.commit(id, expectedRevision, mutation)` 条件提交；`clipEditMutex` 串行片段操作，并与 `styleSaveMutex` 串行且先刷新待写样式，避免 revision 漂移；捕获项目 ID，结果返回前复核项目/草稿归属，切项目不串写；冲突时仅目标片段未变的重放一次，删除/重排不重放并重载最新草稿提示重试；存储失败/冲突保留输入可重试；新建与编辑显式区分，编辑已删除片段返回失败而不降级为新片段；AI 新增重复/冲突重放后同步权威 snapshot；恢复帧率迁移后同步磁盘权威 revision。
   - 草稿成功提交后 `state.revision/clips/activeClipId` 使用存储返回的权威 snapshot；失败/取消/冲突均不覆盖最新数据。
4. **片段面板交互 `ui/editor/ClipsEditorSection.kt`（新增）**
   - 空态保留「还没有片段」「查看 AI 高光」，新增「在播放头新建片段」；原片不可用/待重新关联禁止新建并显示原因；纯弹幕模式允许无素材片段。
   - 列表：按用户顺序显示序号、标题（点击标题编辑）、精确时间范围（列表秒级、编辑弹层毫秒级）、来源标识「AI/手动」、预览按钮、待复核原因徽标、编辑/上移/下移/删除（FlowRow 换行适配小屏大字体）、AI 修改后「恢复推荐」及无障碍描述；每条提供 HTML/语义测试标签 `clip.<id>.*`。
   - 顶部：片段数、已选数量、已选总时长（毫秒精度）、全选/全不选、含待调整片段提示；反馈横幅、删除撤销条在空列表时同样可见（最后一个片段删除也可撤销）；AI 面板加入成功切换剪辑面板，重复推荐给出行内反馈且不新增。
   - 编辑弹层：标题、开始/结束时间（`HH:mm:ss.mmm` 输入与显示、微秒存储）、上下帧、取当前播放位置、时长预览、AI 原始推荐范围提示；就地校验错误；未修改时间文本时保留精确微秒不丢精度；服务端失败后编辑/重试可恢复，不永久锁死；进程重建不恢复“正在保存”卡死状态；弹层输入通过 `SaveableStateHolder` 跨面板保持；编辑期间片段被删除则失败并保留提示，不创建替代片段。
   - 预览联动：复用 `resolveClipLocate` / `EditorPlayback.previewLocate` / `exitPreview` / 锚点恢复；点击失效片段只报错不覆盖当前有效预览；快速切换最后操作生效；删除当前预览片段退出预览恢复锚点；编辑当前预览片段即时刷新预览区间；从其他面板返回时不覆盖新定位目标（如 AI 高光）。
5. **AI 面板最小接入（公共文件最小改动）**
   - `AiPanelCallbacks` 新增可选 `onAddHighlight: ((AiHighlight) -> String?)?`；`AiPanelLocateSection` 在提供该回调时显示「加入片段」按钮（带语义描述），并显示行内反馈（成功/重复/无效）；默认 null 保持旧行为与旧测试兼容。
   - `EditorWorkspaceScreen` 用纯函数 `resolveAiHighlightClip` 解析并转发 `EditorUiEvent.AddAiClip`；成功后切到剪辑面板；重复/无效直接返回可读反馈并留在 AI 面板。
6. **草稿编解码与存储**
   - `ProjectDraftRecords.encodeClips/decodeClips` 增加可选 `origin/originalRange/sourceResultVersion` 编解码与手动归一化；旧草稿无字段兼容；损坏可选字段忽略。
   - `ProjectDraftStore.commit` 在 `mutated == latest` 时不再写盘推进 revision（包括冲突重放无变更）；`ProjectDraftRecordRules.clipUnchanged` 委托 Domain 规则，消除 UI 对 Data 层依赖。

## 3. 修改文件清单

### 生产代码

| 文件 | 职责与改动 |
| --- | --- |
| `domain/model/ProjectClipRules.kt`（新增） | 区间/时长/逐帧/标题/集合操作/AI 导入值对象/导出契约/不透明推荐引用/冲突重放判定 |
| `domain/model/ProjectWorkspace.kt` | `ClipOrigin` 与 `ProjectClip` 可选字段，旧构造默认兼容 |
| `data/settings/ProjectDraftRecords.kt` | 片段新字段编解码兼容、损坏可选字段忽略、手动归一化 |
| `data/settings/ProjectDraftStore.kt` | `commit` 对无变更（含冲突重放）不写盘不推进 revision |
| `ui/editor/ClipAiImport.kt`（新增） | UE-05 独立 AI 高光→片段解析接口 + 当前项目导出契约扩展 |
| `ui/editor/EditorUiState.kt` | 片段反馈/撤销/操作结果与片段编辑事件 |
| `ui/editor/EditorViewModel.kt` | 片段增删改排/选择/撤销/AI 加入/冲突重放/存储失败重试/串行锁/恢复迁移 revision 同步 |
| `ui/editor/ClipsEditorSection.kt`（新增） | 片段列表、空态、编辑弹层、排序/选择/撤销/反馈、预览联动与测试标签 |
| `ui/editor/EditorWorkspacePanels.kt` | 剪辑面板替换为 `ClipsEditorSection`，保留下方「时间设置」全部既有控件；移除旧只读列表 |
| `ui/editor/AiPanel.kt` | 可选 `onAddHighlight` 回调、加入按钮/行内反馈/无障碍描述 |
| `ui/editor/EditorWorkspaceScreen.kt` | 解析 AI 高光加入片段并转发事件/切面板 |
| `res/values/editor_workspace_strings.xml` | 新增片段操作、编辑弹层、AI 加入等文案，更新空态提示 |

### 测试

| 文件 | 覆盖 |
| --- | --- |
| `test/.../domain/model/ProjectClipRulesTest.kt`（新增，11 项） | 区间边界、1 帧最小、帧步长/非整数帧率、长视频溢出、默认新建/尾部/零时长、逐帧、标题去重、AI/手动原推荐隔离与恢复、按 ID 重排、选择保持、重叠/重复合法、导出契约顺序/总时长/无效原因、实际视频时长上限、不透明引用 |
| `test/.../ui/editor/ClipAiImportTest.kt`（新增，5 项） | 有效转换、审核修改区间与原区间保留、重复去重、拒绝 Rejected/非法区间/越界、项目/账号/素材/任务/指纹绑定校验、原片不可用 |
| `test/.../data/settings/ProjectDraftRecordRulesTest.kt` | 新字段往返、旧草稿缺字段推导、损坏可选字段忽略与手动归一化 |
| `test/.../ui/editor/EditorViewModelTest.kt` | 新建/冲突重放编辑/失败重试、CRUD/排序/选择/冲突重载/撤销、AI 去重/原区间保留/恢复/重新分析隔离/混排持久化/来源失败拒绝、编辑已删除片段失败、存储失败重试 |
| `androidTest/.../ui/editor/ClipsPanelWorkflowTest.kt`（新增，17 项） | 空态首建、连续新建、混合/AI 恢复/失效徽标、精确保留微秒与全部校验、尾部一帧、实际视频时长上限、排序/选择/撤销含删除最后片段、快速切换/编辑更新/删除当前预览、失效片段不覆盖预览、面板返回不覆盖新目标、面板/项目切换隔离、AI 加入一次/重复反馈、保存失败重试、弹层期间删除、不可用原片禁止新建、小屏大字体可达性 |
| `androidTest/.../ui/editor/Ue06EndToEndFlowTest.kt`（新增，1 项） | 真实 Store + 真实 `EditorViewModel` 全链路：UE-05 AI 结果 `resolveAiHighlightClip` → `AddAiClip` → 编辑保留原推荐区间 → 手动新建 → 按 ID 重排 → 选择 → 定位预览/终点停止/退出恢复锚点 → 保存 → 重新打开项目恢复顺序/选择/AI 元数据与导出契约；并验证跨项目/跨素材 AI 结果拒绝 |
| `androidTest/.../ui/editor/Ue06EvidenceTest.kt`（新增，5 项） | 空态、混合列表、编辑弹层、顺序/选择、360dp 大字体脱敏截图 |
| `androidTest/.../data/settings/ProjectDraftStoreRecoveryTest.kt` | 新增真实 Store 片段提交/手调/重排/选择/重启恢复与 AI 元数据持久化、无云端标题/总结写入断言 |
| `androidTest/.../ui/ai/AiTestStates.kt` | 夹具原片指纹与结果指纹对齐，保证 AI 加入片段校验通过 |

### 文档与证据（`docs/management/ue-06/`）

- `IMPLEMENTATION-REPORT.md`、`ACCEPTANCE-REPORT.md`、`REVIEW-REPORT.md`
- `evidence/screenshots-device/`：5 张真机脱敏截图
- `evidence/test-results/summary.txt`：命令与结果摘要

## 4. 构建与测试结果

| 检查 | 命令 | 结果 |
| --- | --- | --- |
| JVM 单元测试 | `./gradlew :app:testDebugUnitTest` | **931 用例全部通过**，0 失败/错误（基线 887 + 本轮 23 + 合并带入 UE-04/UE-05 21） |
| Debug APK | `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| AndroidTest APK | `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| Lint | `./gradlew :app:lintDebug` | BUILD SUCCESSFUL，0 errors；132 项均基线既有警告级检查，本次文件无新增功能性错误（已处理 LocalContext/自动装箱告警） |

真机（OPPO PGFM10，Android 16 / API 36）最终代码仪器化验证：

- 新增：`ClipsPanelWorkflowTest` **17/17**、`Ue06EvidenceTest` **5/5**
- 既有核心：`UnifiedWorkspaceTest` 7、`EditorWorkspaceScreenTest` 11、`UnifiedPlaybackTimelineTest` 6、`PlaybackLifecycleTest` 1、`ExportRangeControlsTest` 2、`FullscreenPreviewZoomTest` 2、`VideoAssetPanelTest` 9、`RelinkSheetTest` 2
- 草稿与 AI 回归：`ProjectDraftStoreRecoveryTest` 6、`ProjectDraftStoreTest` 1、`AiWorkspaceScreenTest` 26
- 合计 **95/95 PASS**（最终 `ClipsPanelWorkflowTest` + `UnifiedPlaybackTimelineTest` 在最后一次预览逻辑修复后复跑 23/23 PASS）
- **合并最新 main（含 UE-04/UE-05）后复验**：JVM **931/931 PASS**；构建/Lint 通过（0 errors，132 项基线警告）；真机 `ClipsPanelWorkflowTest` 17、`AiPanelWorkflowTest` 15、`Ue06EvidenceTest` 5、`UnifiedWorkspaceTest` 7、`EditorWorkspaceScreenTest` 11、`UnifiedPlaybackTimelineTest` 6、`ProjectDraftStoreRecoveryTest` 6 = **67/67 PASS**；`ExoVideoPlayerTest` 16、`PlaybackReviewRegressionTest` 15、`AiWorkspaceScreenTest` 26 = **57/57 PASS**（合并后真机合计 124/124 PASS）。
- **交付收尾补充验证**：新增真实 Store + 真实 ViewModel 端到端 `Ue06EndToEndFlowTest` 1/1 PASS；按类复跑 `ClipsPanelWorkflowTest` 17、`AiPanelWorkflowTest` 15、`UnifiedWorkspaceTest` 7、`EditorWorkspaceScreenTest` 11、`UnifiedPlaybackTimelineTest` 6、`ProjectDraftStoreRecoveryTest` 6、`PlaybackReviewRegressionTest` 15、`PlaybackLifecycleTest` 1、`RelinkSheetTest` 2、`VideoAssetPanelTest` 9、`ProjectDraftStoreTest` 1，连同端到端用例共 **91/91 PASS**；OPPO 安装校验绕过脚本已恢复设备状态。
- 真机冷启动未单独重跑（本轮未修改应用入口/启动流程）；所有截图来自真机夹具渲染。

## 5. 已知风险与限制

- **单级撤销**：`clipUndo` 仅保留最近一次删除，且按 TECH 协议在非删除类结构修改（编辑/排序/AI 新增/恢复推荐）后清空；切换项目时 UI 按 projectId 过滤，切回旧项目可能仍看到旧撤销条（不跨项目生效）。片段提交成功后未刷新最近项目排序（`touchRecentProject` 未接入）。
- **材料不可用/缺失**：存在原片引用但不可用（`state.video?.available == false` 或 `state.relink != null`）时禁止新建片段并提示重新关联；既有片段不删除，按契约显示「待复核」徽标并禁止预览/导出选择列为无效。纯弹幕（无原片引用）允许 `assetId=null` 片段。
- **真实原片时长边界**：新片段编辑/校验/AI 导入/导出契约以原片真实时长为界；既有 UE-04 `ProjectLocator.clipRange` 仍保留可访问时长语义以兼容既有测试/定位约定，面板层对契约判定无效的旧片段会直接报错阻止预览，导出契约列为无效。
- **编辑期间快照**：编辑弹层打开期间草稿被外部改删时，保存失败并保留输入/提示，不会覆盖或降级创建新片段；进程重建后未提交输入通过 SaveableState 保留、正在保存状态重置为可重试。
- **AI 批量添加**：采用逐条显式「加入片段」；未提供批量导入全部高光按钮（按正式事件协议 `AddHighlight` 处理，批量导出仍沿用既有 AI 批量队列）。
- **拖拽手势**：排序使用可访问的「上移/下移」按钮（TECH：拖动提供上移/下移操作），未实现自由拖拽手势。
- **字段隐私**：普通草稿仅保存本地标题、区间与不透明 `recommendationRef`，不保存云端标题、总结、jobId/highlightId 明文。

## 6. 未验证事项（NOT TESTED）

- 真实在线 AI 分析/付费、真实 AI 结果端到端加入（按零费用约束使用夹具/Fake 覆盖），标记 **NOT TESTED**。
- 真实设备横竖屏物理旋转、长视频（30 分钟+）实际素材端到端剪辑/导出播放回归：长视频边界由 JVM 夹具覆盖；真机使用 60s 夹具，完整长视频导出标记 **NOT TESTED**。
- 真机 TalkBack 语音手工走查、软键盘遮挡专项：已有语义描述与可点击测试，但未做人工语音/键盘专项，标记 **NOT TESTED**。
- 普通导出与现有 AI 批量导出引擎未改写；既有导出区间/渲染任务与 AI 批量测试回归通过，但未重新执行真机实际导出文件校验（沿用 UE-03/UE-04/AI-03 证据）。

## 7. 后续阶段契约

### UE-05 如何接入片段添加能力

1. 调用纯函数 `editorUiState.resolveAiHighlightClip(aiWorkspaceUiState, highlightId)`：
   - `Ready(import, defaultTitle)`：派发 `EditorUiEvent.AddAiClip(import)`（导入已含 `projectId/recommendationRef/effectiveRange/originalRange/sourceResultVersion/assetId/fingerprint`，ViewModel 会再次校验项目、素材、区间与重复）；
   - `Duplicate(existingClipId, existingClipTitle)`：可直接提示并按 ID 定位现有片段，不再次派发；
   - `Invalid(message)`：展示原因（项目/账号/素材/指纹/任务不一致、已忽略、区间非法、原片不可用）。
2. 面板 UI 可使用 `AiPanelCallbacks.onAddHighlight` 或自定义按钮；本阶段已在 `AiPanelCallbacks`/`AiPanelLocateSection` 提供可选回调与行内反馈，并默认 `null` 保持旧行为兼容。UE-05 合并后的内嵌面板可直接复用 `resolveAiHighlightClip` 与 `AddAiClip`，不需要依赖本阶段面板 UI。

### UE-07 / UE-08 如何获取导出片段

```kotlin
val contract = editorUiState.clipExportContract() // EditorUiState.clipExportContract() in ClipAiImport.kt
contract.projectId               // 当前项目
contract.orderedClips            // 全部片段（用户顺序）
contract.validClips              // 有效片段 + 精确 [startUs,endUs)/durationUs
contract.selectedClips           // 用户选中的片段（含无效项，供提示）
contract.orderedSelected         // 按用户顺序选中的有效片段（直接用于导出计划，已按真实视频时长/1帧/素材指纹校验）
contract.invalidSelected         // 选中片段的无效原因（导出前阻止并提示）
contract.invalidClips            // 全部无效片段及原因
contract.selectedCount
contract.totalSelectedDurationUs // 选中有效片段总时长（µs）
contract.hasSelected / contract.hasInvalidSelected
```

- UE-07：以 `orderedSelected` 生成分片导出计划；`hasInvalidSelected` 时禁用提交并展示 `invalidSelected` 原因；空选择合法但禁用提交；导出执行期间编辑只影响下一批（快照按 revision/配置冻结）。
- UE-08：按 `orderedSelected` 的列表顺序合并；重叠片段按用户顺序重复（契约保留全部选中片段，不自动合并/去重）；每段使用精确 `startUs/endUs` 与 `keepContext` 重建弹幕上下文；手动片段不构造假账号/jobId，AI 来源的账号隔离由既有 `AiProjectBindingStore`/审核记录承担。
