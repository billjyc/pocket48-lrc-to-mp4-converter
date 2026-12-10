# 预计修改文件与实施顺序

生产路径相对于 `app/src/main/java/com/pockt48/lrc_to_cc_video/`。每批采用独立提交或可回滚改动，设计确认后开始。

| 批次 | 预计文件 | 验证 |
| --- | --- | --- |
| 1 · 区间与时间映射 | 新增 `domain/model/ExportRange.kt` 及同包的映射实现，规模允许时放在同一文件；`domain/model/ExportPlan.kt`、`domain/usecase/PrepareExportUseCase.kt` | Long 微秒、合法范围、帧数、首帧 PTS、排除终点、完整旧流程。沿用 `VideoStyle` 已有偏移与有效时长规则。 |
| 2 · 草稿和面板 | `domain/repository/ProjectDrafts.kt`、`data/settings/ProjectDraftStore.kt`、`ui/editor/EditorUiState.kt`、`EditorViewModel.kt`、`EditorToolPanels.kt`，新增 `ExportRangeControls.kt`；`app/src/main/res/values/` 所需文案 | 单一只读 UI state；端点确认及区间持久化、复用原时间面板、选择全部、项目发生变化后的校验。现有模板、全局默认结构保持原样。 |
| 3 · 片段监看 | `ui/editor/EditorPlayback.kt`、`EditorScreen.kt`、`EditorWorkspaceScreen.kt`、`StudioMonitor.kt`、`FullscreenEditorPreview.kt`、`VideoPreview.kt`、`PreviewScreen.kt`、`MainActivity.kt` 按调用点调整；沿用 `RenderTimeline.kt`，仅在区间索引视图需要时小幅调整 `CommentRenderer.kt` | 普通／片段模式同一画面，长时精度、片段首末帧、Seek、全屏返回和旧模板预览。 |
| 4 · 导出接入 | `Mp4Exporter.kt` 仅在绘制与提交 Surface 处接入两种时间；`ExportCoordinator.kt` 保留完整任务快照，`EditorScreen.kt` 和 `RenderTaskScreen.kt` 展示区间与输出时长。必要时增量更新 `ExportState.kt` 与 `ExportJournal.kt` | 只生成选中区间，任务进度正确，图片复制后区间保持，后台取消和相册保存复用原流程。 |
| 5 · 回归 | `app/src/test/`、`app/src/androidTest/` 对应 Domain、Data、UI 测试；本目录验收记录及样片 | 单元测试、Debug APK、Lint、模拟器／可用真机、剪映、时长和性能证据。 |

保留编码器配置、Surface 与 EGL、帧进度队列、MediaMuxer、相册发布、安全区域及图片缓存。这里的 `Mp4Exporter` 改动只为给既有绘制传入项目时刻，并继续给既有提交传入输出时刻。应用 ID、签名、布局体系与导航边界照常。

## 风险与回归

| 风险 | 验证方式 |
| --- | --- |
| 偏移误用或负时间截断变更 | 正负偏移、多个事件夹到零、同一时间戳顺序、端点精确匹配；比较普通监看和导出。 |
| 片段首帧缺少动画或最后一帧越界 | 将全项目的 Canvas 指定时刻、片段 Canvas 首帧、实际 MP4 解码首帧对照。覆盖同刻事件、长文本、高密度、最后一条、无留言区间、低分辨率图片裁剪及上下文关闭。 |
| Float 精度、过短区间或溢出 | 对 240 分钟附近的毫秒差做断言；覆盖 33／34 ms、跨分钟／小时、完全无效、恰好终点和 1.001 秒等帧取整边界。 |
| 降级或恢复静默覆盖 | 测试旧草稿、时长变短、同源重载、新源替换、模板应用、异步存储顺序、暂停位置恢复和任务权限期间的快照。 |
| 页面状态和性能回退 | 360／393 dp、放大字体、键盘、TalkBack、左右手柄接近、全屏往返。比较相同片段起点在不同时间的首帧准备及布局创建次数，确认不存在前缀帧计算。 |
| 现有链路回归 | 完整时长导出、绿／蓝／纯色／图片、B/I/U、进度、后台取消、相册发布、MP4 播放和剪映导入。 |

[检验与性能口径](05-validation-plan.md)
