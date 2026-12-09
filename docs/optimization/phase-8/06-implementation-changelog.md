# 06 · 实施顺序与拟修改文件

阶段 A 交付源码审查、原型、设计稿与模拟器基线。以下是审批后拟开展的独立提交。路径相对生产包 app/src/main/java/com/pockt48/lrc_to_cc_video/。

| 批次 | 主要文件 | 变更和验收点 |
| --- | --- | --- |
| 1 · 一级导航 | ui/components/WorkspaceNavigation.kt、WorkspaceComponents.kt、ui/editor/EditorScreen.kt、res/values 相关文案 | 创作／作品／设置的标题与选中样式，保持原导航轨阈值。按一级页保存滚动和二级来源，关键系统返回验证通过。 |
| 2 · 创作与草稿 | ui/editor/ImportScreen.kt、EditorUiState.kt、EditorViewModel.kt、EditorScreen.kt、EditorSections.kt，拟新增与草稿真实读写契约对应的 Domain 类型及 data/settings 草稿实现，必要时更新 di/EditorModule.kt 和 data/image/BackgroundImageFiles.kt 的所有权 | 两种导入入口、确认替换、取消、恢复与代表帧、共享模板入口。模板应用从项目边界合并同步参数。独立模板页与选区保持现有流程。 |
| 3 · 作品 | ui/gallery/ExportHistoryScreen.kt、GalleryViewModel.kt、GalleryActions.kt、domain/model/GalleryVideo.kt、domain/repository/GalleryVideos.kt、data/export/MediaStoreVideos.kt，按需新增有界封面缓存 | 稳定的作品标识、紧凑列表、搜索筛选、真实封面、别名、缺失、隐藏及权限删除。旧名、所有权与系统操作契约回归通过。 |
| 4 · 设置 | ui/settings/AppSettingsScreen.kt、AppSettingsViewModel.kt、domain/model/AppPreferences.kt、data/settings/AppPreferencesStore.kt、EditorScreen.kt | 设置二级页、即时主题、保存与取消作用域。复用颜色、尺寸和字体控件。当前样式设为默认只增加一个路由入口，保留 EditorWorkspaceScreen.kt 的工作台结构。 |
| 5 · 结果及后台 | ui/gallery/ExportResultScreen.kt、ui/editor/RenderTaskScreen.kt、EditorScreen.kt、相关文案，如保存真实输出元数据或文件名，则增量修改 ExportState.kt、ExportJournal.kt、ExportCoordinator.kt、GalleryPublisher.kt | 当前任务快照、同 ID 多入口、取消确认、真实 MediaStore 结果与分模式教程。只调整协调和发布边界。品牌文件名需与旧格式识别同批验证。 |
| 6 · 回归及效率 | app/src/test、app/src/androidTest 对应包，README 使用说明及本阶段测试报告 | 在 P0／P1 验证稳定后补手动恢复提示、改名和缓存入口。先确认测试与真机记录再推进网格、批量等可选能力。 |

以现有 Android 项目、签名、包名及存储标识为交付边界。MediaCodec、MediaMuxer、EGL、绘制、LRC 解析、时间戳、质量与裁剪算法保留原实现。遇到结构差异时优先复用已有契约，文件清单随实际落地收敛。

## 回滚顺序

单独提交可按依赖逆序回滚。默认配置继续兼容旧字段，草稿和别名使用独立增量存储。作品发布启用新文件名前先单独合入双格式识别。回滚新命名时保留双格式读取和删除，避免新作品在旧列表消失。回滚保留用户的媒体和模板。
