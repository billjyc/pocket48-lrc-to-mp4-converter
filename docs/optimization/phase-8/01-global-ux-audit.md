# 01 · 现状审查

基线为 main 的 0274798。使用 Pixel 9 Pro XL Android 16 模拟器运行幕刻现版 APK，以同一份 5 条留言测试 LRC 观察一级页和导出结果。需求提到的七张截图未随文档附入，本轮以当前 APK 的运行情况核对。

| 优先级 | 现状及影响 | 源码与运行证据 |
| --- | --- | --- |
| P0 | 已支持粘贴、OpenDocument 和最近导入。两个新建入口在导入面板，当前项目混入最近列表，另外占用大监看区、参数行和固定主按钮。导入成功保留在原页，用户还需要找到编辑入口。 | [ImportScreen](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/ImportScreen.kt#L84) · [首页实拍](screenshots/baseline-home.jpg) |
| P0 | 样式和近期导入可以重载。内存中的文档、项目与预览位置没有端到端的进程恢复。现有通用样式持久化会剥离自定义背景。换来源时若没有显式默认值，存在沿用当前样式的兼容路径。 | [EditorViewModel 导入与保存](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModel.kt#L214) |
| P0 | 设置已分组，实际控件仍全部堆在一页。默认配置模型仅保存画幅、背景、昵称色和字号。主题即时保存，版本已经由 PackageManager 提供。 | [设置源码](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/settings/AppSettingsScreen.kt#L54) · [默认配置存储](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/AppPreferencesStore.kt) · [设置实拍](screenshots/baseline-settings.jpg) |
| P1 | 历史使用 LazyColumn，已有播放、分享、隐藏和删除。信息与操作垂直堆放，列表暴露含 UUID 的文件名。MediaStore 查询只识别旧命名，外部删除的作品会从结果消失。 | [历史列表](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/gallery/ExportHistoryScreen.kt#L54) · [MediaStore 查询](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/MediaStoreVideos.kt#L60) · [历史实拍](screenshots/baseline-history.jpg) |
| P1 | 封面读取真实媒体。API 29 及以上使用系统缩略图，API 28 取默认同步帧，都缺少代表性时点和跨列表缓存。结果页已有真实文件状态、内置与外部播放器及分享，不过操作同时平铺，教程为共用文案。结果模型缺少帧率和背景模式。 | [取帧](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/MediaStoreVideos.kt#L91) · [结果页](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/gallery/ExportResultScreen.kt#L111) · [结果实拍](screenshots/baseline-result.jpg) |
| P0 | 已有前台服务和单任务协调器，首页已有查看进度的文字入口。作品没有任务与终态入口。导入和导出受同一进行中守卫限制，项目样式可独立更新。已有最近一次任务日志，进程重建可认领已发布成片或标为中断。 | [任务页](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/RenderTaskScreen.kt#L43) · [协调器](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportCoordinator.kt#L45) · [当前任务页实拍](screenshots/baseline-task.jpg) · [导入和导出守卫](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorUiState.kt#L42) |
| P1 | 已用三入口和 Material 底栏，600 dp 起切换导航轨。工作台单独保存界面状态。一级区共用枚举路由，缺少按 Tab 恢复滚动及二级设置返回来源。 | [路由容器](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorScreen.kt#L109) · [导航](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/components/WorkspaceNavigation.kt) |
| P2 | 现版已显示「幕刻 / Danmu Studio」，启动和主题图标已更新。 | [品牌验收](../phase-7/02-implementation-and-verification.md) · [全局 Token](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/theme/WorkspaceTokens.kt) |

## 已有成果与保护范围

- Phase 4 的引擎改动位于 6487836。仓库没有独立 Phase 4 报告目录，以 README 验证及 Phase 5 回顾为基线，保护二分时间轴、有界缓存、重绘抑制、PTS 和编码排空。 [引擎基线](../phase-5/05-performance-benchmark.md)
- Phase 5 已有自定义背景、模板持久化、图片导入、矩形选区、Fit 与导出验证。模板会复制背景资源，目前返回完整 VideoStyle，项目侧需要明确合并同步字段。 [模板测试报告](../phase-5/06-test-report.md)
- Phase 6 已有五工具工作台与共享播放状态。沿用编辑、播放、全屏和选区，仅补上调用现有工作台和确认保存默认样式的入口。 [工作台实施](../phase-6/04-implementation-changelog.md)
- Phase 7 选定 A「刻线 M」，品牌资产作为现行视觉基线。 [幕刻品牌规范](../../../design/brand/brand-guidelines.md)
