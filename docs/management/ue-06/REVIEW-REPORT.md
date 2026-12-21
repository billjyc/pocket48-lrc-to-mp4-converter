# UE-06 / Issue #104 独立审查与修复记录

- 审查对象：`codex/ue-06-unified-clip-list`（基线 `e831ff0`，提交 `3b0b7d9` + `5a4797b`；合并最新 main `8d3b4e6` 后保持 AI 面板 `onAddHighlight` 最大兼容）
- 审查方式：独立只读子 Agent 静态审查未提交改动与相关源码，重点检查数据丢失、时间精度、排序、持久化、跨项目污染、预览状态和导出兼容性；实施者修复后补充测试并全量回归。
- 首轮结论：未发现 P0；发现 P1×5、P2×8、P3 若干。确认有效的 P1/P2 已修复并补充回归（见下表）。

## 1. 审查发现与处理

| 级别 | 位置 | 问题 | 处理 | 状态 |
| --- | --- | --- | --- | --- |
| P1 | `ClipsEditorSection.kt` | 保存失败后 `serverError` 永久进入 `canSave` 门槛，编辑/重试无法保存 | `serverError` 不再阻止保存；任何标题/时间/逐帧/取播放位置修改都会清除过期错误；补充 UI `editSaveFailureKeepsDialogAndAllowsRetryAfterEditing` | **已修复** |
| P1 | `ClipsEditorSection.kt` | 删除最后一个片段后空态分支不渲染撤销条与反馈，撤销不可达 | 将 `clipFeedback` / `clipUndo` 移到空态与列表共同区域；新增 `deletingLastClipStillShowsUndoAndRestoresIt` | **已修复** |
| P1 | `ClipsEditorSection.kt` / `EditorViewModel.saveClip` | 编辑中片段被删除后保存会以空 ID 降级成新的手动片段，丢失 AI 来源/选择等；直接未知非空 ID 也会重建 | 非空 ID 一律视为编辑，目标缺失返回“片段不存在”并保留弹层；UI 在发送前检测目标缺失直接提示，不发送 SaveClip；新增 VM `editingDeletedClipFails...` 与 UI `editingClipDeletedWhileDialogOpenFails...` | **已修复** |
| P1 | `EditorViewModel` / `ClipsEditorSection` | 原片不可用/重新关联中仍可新建无 `assetId/fingerprint` 片段；后续换片会被误判有效 | 存在原片引用但不可用（`video.available == false` 或 `relink != null`）时禁用新建并显示原因，VM 二次拒绝；纯弹幕模式仍允许无素材片段；新增 UI `unavailableVideoBlocksNewClip...` | **已修复** |
| P1 | `ProjectClipRules` 及所有调用方 | 片段上限使用可访问时长（可为更长输出/留言），允许保存超出真实原片尾部区间 | 新增 `rangeDurationUs(video, fallback)`：有原片元数据时按真实视频时长校验/默认区间/恢复推荐/契约/AI 导入，无元数据才回落；新增 JVM `rangeLimitUsesActualVideoDuration...`、UI `newClipRangeUsesActualVideoDuration...`；面板预览遇到契约无效片段直接报错不定位 | **已修复** |
| P2 | `EditorViewModel` / `ProjectDraftStore` | 恢复帧率迁移与样式保存并发可能令 `state.revision` 与磁盘漂移，首次严格片段操作出现假冲突 | 恢复迁移后读取 Store 权威 revision；片段操作持有 `styleSaveMutex` 并先用无嵌套锁的 `flushPendingStyleEditsLocked` 刷新样式，再捕获 `base.revision`；保持条件提交权威 snapshot | **已修复** |
| P2 | `ProjectDraftStore.commit` / `EditorViewModel.addAiClip` | 冲突重放无变更仍写盘推进 revision；AI 重复分支未同步 snapshot；冲突后标题可能重名 | `commit` 对 `mutated == latest` 一律返回 `Applied(latest)` 不写盘；AI 重复分支同步 snapshot revision/clips/activeClipId；标题在 `apply(latest)` 内基于最新列表计算；RecordDrafts Fake 同步修正 | **已修复** |
| P2 | `ClipsEditorSection` 返回面板预览 | 切面板返回时恢复 `previewingClipId` 且 `applied` 为空，会重置并覆盖面板切换期间的新预览目标（如 AI 高光） | 增加首次组合初始化判定：仅当播放器当前仍预览同一片段（标签与区间一致）才保持高亮，否则清理局部状态不调用定位；新增 UI `returningToClipsPanelDoesNotOverrideNewPreviewTarget` | **已修复** |
| P2 | `ClipsEditorSection` 失效片段预览 | 点击失效片段时局部高亮切到失效片段，但播放器保留旧有效预览，状态不一致 | 点击时先按契约问题拦截；无效片段直接 `reportLocateError`，不更新高亮也不调用定位；有效片段仍预校验；新增 UI `invalidClipPreviewKeepsCurrentValidPreviewAndShowsError` | **已修复** |
| P2 | `ClipsEditorSection` 进程重建 | `editSaving/editRequestId` 被 Saveable 持久化，保存中进程死亡会恢复成永久“正在保存…”禁用弹层 | 两字段改为 `remember`（不跨进程重建持久化）；重建后保持输入可重试 | **已修复** |
| P2 | `ClipAiImport` / `EditorViewModel.addAiClip` | 未校验 `result.sourceFingerprint` 与当前原片指纹；VM 不再校验项目归属 | `resolveAiHighlightClip` 增加结果指纹校验；`AiClipImport` 增加 `projectId`，VM 二次校验项目匹配；补充 `ClipAiImportTest` 匹配/不匹配与指纹不匹配用例 | **已修复** |
| P2 | `EditorViewModel` 分层 | ViewModel 直接 import `data.settings.ProjectDraftRecordRules` | `clipUnchanged` 移入 Domain `ProjectClipRules`，Data 规则委托 Domain，ViewModel 仅依赖 Domain；移除 data import | **已修复** |
| P2 | `ClipsEditorSection` 编辑弹层时间按钮 | 3 个按钮单行大字体可能溢出裁切 | 两组时间按钮改用 `FlowRow` 自动换行；小屏大字体测试断言两组「取当前播放位置」可达 | **已修复** |
| P3 | `AiPanel.kt` 加入反馈/按钮 | 反馈未按结果版本重置；仅传 `onAddHighlight` 时定位区不渲染；加入按钮缺少描述 | `addFeedback` 以结果 jobId/resultVersion 重建；渲染条件纳入 `onAddHighlight`；加入按钮新增带高亮标题的语义描述 | **已修复** |
| P3 | `ProjectClipRules` 引用拼接/撤销/解码归一化 | `|` 拼接潜在歧义；Manual 片段保留 AI 字段；恢复按钮比较包含 keepContext | 改用长度前缀规范化输入；解码时 Manual 清除所有 AI 元数据；`restoreRecommendation` 严格要求 `isAiHighlight`；恢复比较仅按起止时间 | **已修复** |
| P3 | 旧 `ClipsListSection` 死代码 / 注释错位 / `Role` 未用 | 重复 UI 实现、KDoc 块错位 | 删除旧只读列表与无用导入；修正 `ProjectClip`/`ClipOrigin` KDoc 顺序 | **已修复** |
| P3 | 单级撤销/项目切换/最近项目 | 非删除操作清空撤销；切项目旧撤销按 projectId 过滤但切回旧项目仍可见；片段提交未刷新最近项目排序；拖拽手势未实现 | 已在实施报告记录为已知限制；撤销按 TECH 单级删除语义，不跨项目生效；排序以可访问上移/下移实现 | **接受（记录）** |
| P3 | 测试盲区 | Compose 测试用状态模拟器，未连接真实 ViewModel；部分极端并发未覆盖 | 补充真实 VM 片段 CRUD/冲突/失败重试/编辑已删/AI 去重与 Store 重启恢复测试 + 新增 8 个 UI 回归，并新增真实 Store + 真实 ViewModel 全链路 `Ue06EndToEndFlowTest`；完全真实 VM+Compose 同屏自动化与真实长视频导出列为已知未验证项 | **部分接受（记录）** |

## 2. 复审确认的关键点

- **数据安全**：条件提交、冲突不重放删除/重排、编辑已删除片段失败、存储失败保留输入与重试、失败不改草稿；旧草稿与损坏可选字段不丢片段。
- **时间精度与边界**：毫秒输入/微秒存储、未修改文本时零漂移、逐帧 ceil(1e6/fps)、长视频溢出保护、真实视频时长上限、尾部一帧与零时长提示。
- **排序与身份**：稳定 UUID/既有 ID，不使用下标；移动/选择/恢复/删除按 ID；选择随 ID；用户顺序持久化并在导出契约 `orderedSelected` 返回。
- **AI 隔离**：仅当前账号/项目/原片/任务/指纹一致且非 Rejected、有效区间合法的推荐可加入；审核后有效区间与原始推荐区间分离；手动编辑不改原始区间；重复加入不新增；AI 标题/总结不落盘。
- **预览状态**：与共享 `EditorPlayback` 复用；快速切换最后一次生效；失效片段不污染；删除当前预览退出并恢复锚点；面板返回不覆盖新目标；未创建新播放器。
- **导出兼容**：`clipExportContract` 只读输出完整片段数据；未改现有导出引擎与纯弹幕/样式保存流程；UE-05/UE-07/UE-08 接口清晰独立。

## 3. 修复后验证

- JVM：`./gradlew :app:testDebugUnitTest` → **931 用例全部通过**（合并 main 后，含 UE-04/UE-05 回归）。
- 构建/Lint：`assembleDebug`、`assembleDebugAndroidTest`、`lintDebug` 通过；Lint 0 errors，132 项均为基线既有警告级检查。
- 真机（OPPO PGFM10，Android 16）：新增 `ClipsPanelWorkflowTest` 17/17、`Ue06EvidenceTest` 5/5；核心/存储/AI 回归共 **95/95 PASS**（最后预览逻辑修复后复跑 23/23 PASS）；合并 main 后 `ClipsPanelWorkflowTest`/`AiPanelWorkflowTest` 等 67 + `ExoVideoPlayerTest`/`PlaybackReviewRegressionTest`/`AiWorkspaceScreenTest` 57 = **124/124 PASS**。
- 交付收尾补充真实 Store + 真实 ViewModel 端到端 `Ue06EndToEndFlowTest` 1/1 PASS（AI 推荐→加入→编辑→排序→预览→保存→重开）；按类复跑片段/工作台/草稿/播放器错误恢复/素材重新关联/跨项目隔离共 **91/91 PASS**。
- 证据：`docs/management/ue-06/evidence/`（5 张真机夹具截图 + 结果摘要）。

## 4. 剩余风险

- 单级撤销与最近项目排序刷新未扩展（非本阶段核心验收，已在实施报告记录）。
- `ProjectLocator.clipRange` 保留旧可访问时长定位语义以兼容既有 UE-04 测试；片段面板与导出契约按真实原片时长校验并阻止无效片段预览/选中导出。
- Compose UI 测试多为状态模拟器，真实 `EditorViewModel` 行为由 JVM/Store 测试独立覆盖；未构建全链路真实 ViewModel+Compose 自动化。
- 真实 AI 付费链路、真实长视频手工导出、物理旋转/TalkBack 人工走查按约束未执行（NOT TESTED）。
- 独立审查为静态只读审查；上述验证由实施者在修复后实际执行。
