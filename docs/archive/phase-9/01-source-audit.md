# Phase 9 · 源码审计

基线为 `1cbf1f6`。Phase 4 的二分查找和编码进度来自 `6487836`，Phase 5–8.1 的图片合成、固定监看、品牌、草稿和文字格式均在该基线上。实际源文档和画面见 [Phase 5 渲染](../phase-5/04-renderer-integration.md)、[Phase 6 时间工具](../phase-6/evidence/06-after-time.jpg)、[Phase 7 交付](../phase-7/02-implementation-and-verification.md)、[Phase 8 状态设计](../phase-8/05-state-and-task-design.md) 和 [Phase 8.1 验收](../phase-8.1/09-integration-test-report.md)。

| 环节 | 源码现状与影响 |
| --- | --- |
| LRC 及偏移 | `Lrc` 将原始事件解析成有序毫秒记录。 `VideoStyle.timeline` 加上 `offsetMs` 并把负结果夹到 0，保留原顺序。 `EditorViewModel.computeTimeline` 已生成偏移后的项目事件。导出计划接收这份事件，片段映射须避免再计算一次偏移。 |
| 原有效时长 | `VideoStyle.duration` 优先用手动总时长，否则取偏移后末条时间加三秒。 `TimeTool` 当前负责自动／自定义总时长和同步偏移。 `EditorUiState.canExport` 要求有有效 LRC，`PrepareExportUseCase` 另校验首条在有效时长内以及时长上限、文字和布局配置。 |
| 预览及精度 | `EditorScreen`、`RunEditorPlayback`、`EditorWorkspaceScreen.WorkspaceMonitor` 及 `FullscreenEditorPreview` 共用播放控制。 `EditorPlayback` 当前持有 Float 毫秒值，长项目在解析精确端点时会损失精度。 `StudioMonitor.rememberMonitorFrame` 用串行、合并的帧请求更新同一监看，Phase 8.1 文字变更仍复用会话。 |
| 上下文 | `RenderTimeline.window` 对当前时刻和当前时刻减动画窗口各做一次二分查找，使用原始行位置计算同刻事件的有序入场及替换。 `CommentRenderer.forEachPlacement` 只准备近期有界的文字布局，已有 64 条 LRU。直接在项目时间调用该逻辑即可恢复首帧，无需逐帧模拟前缀。 |
| 帧和封装 | `ExportPlan.frameCount` 当前按毫秒时长向上取整，`presentationTimeUs(frame)` 从零开始。 `Mp4Exporter.render` 同一个时间值既给绘制又给 `EncoderSurface.submit`；新增非零起点后，绘制用项目时间，Surface 仍用输出时间。 `drain` 按总帧数计进度并用 `presentationEndUs` 写 EOS。 |
| 草稿与模板 | `ProjectDraftStore` 用 AtomicFile 和草稿 ID 持久化当前样式、导入基线、原始输入与预览位置。位置字段为 `position`（毫秒）。 `CustomTemplateStore` 单独保存样式及资源；全局默认由 `AppPreferencesStore` 管理。区间字段放在草稿根级，模板与默认可继续只读各自已有的数据。 |
| 提交和后台 | `EditorViewModel.requestExport` 在权限请求前冻结 `ExportPlan`。`ExportCoordinator.submit` 复制任务图片时当前通过位置参数手动构建一份新计划，必须显式保留区间和上下文。服务、互斥、取消、文件发布、失败清理和日志恢复均已有实现。进程死亡后的未完成编码按当前行为显示中断。 |
| 首页与结果 | 创作首页的生成和工作台生成共用模型，但当前确认框的时长来自整个项目。任务页读取计划时长，结果页读取相册文件真实规格。确认框与任务页须按选择展示；结果页继续使用媒体实际时长。 |

[领域时钟](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/ExportPlan.kt) · [项目时间](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/VideoStyle.kt) · [索引](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/RenderTimeline.kt) · [播放控制](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorPlayback.kt) · [导出循环](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/Mp4Exporter.kt)
