# 03 · 原始 69 图 → 新 UI 功能迁移矩阵

所有旧截图均建立对应关系；若单张旧图对应多页，表示拆分或按状态迁移。映射不代表实际源码已验证；落地时必须追加代码级全字段与所有额外功能。

| 原图文件（reference/ui-walkthrough.zip） | 新画稿 ID |
|---|---|
| 01-home.png | [home](../design/screens/home.png) |
| 02-home-import-sheet.png | [import-link](../design/screens/import-link.png)、[import-loading](../design/screens/import-loading.png)、[import-error](../design/screens/import-error.png) |
| 03-home-project-menu.png | [home-menu](../design/screens/home-menu.png) |
| 04-home-project-rename.png | [home-rename](../design/screens/home-rename.png) |
| 05-home-project-delete.png | [home-delete](../design/screens/home-delete.png) |
| 06-guide-overview.png | [guide](../design/screens/guide.png) |
| 07-guide-green.png | [guide-green](../design/screens/guide-green.png)、[guide-bg](../design/screens/guide-bg.png) |
| 08-workspace-style.png | [style-presets](../design/screens/style-presets.png) |
| 09-workspace-style-scroll-1.png | [style-font](../design/screens/style-font.png) |
| 10-workspace-style-scroll-2.png | [style-color](../design/screens/style-color.png) |
| 11-workspace-style-scroll-3.png | [style-color](../design/screens/style-color.png) |
| 12-workspace-video.png | [video-empty](../design/screens/video-empty.png)、[video](../design/screens/video.png) |
| 13-workspace-video-download-confirm.png | [download-confirm](../design/screens/download-confirm.png) |
| 14-workspace-video-downloading.png | [downloading](../design/screens/downloading.png)、[remuxing](../design/screens/remuxing.png) |
| 15-workspace-video-download-cancelled.png | [download-cancelled](../design/screens/download-cancelled.png) |
| 16-workspace-video-panel-scroll.png | [video](../design/screens/video.png)、[download-cancelled](../design/screens/download-cancelled.png)、[download-error](../design/screens/download-error.png) |
| 17-workspace-canvas.png | [canvas-bg](../design/screens/canvas-bg.png)、[canvas-ratio](../design/screens/canvas-ratio.png) |
| 17b-workspace-region-adjust.png | [danmu-region](../design/screens/danmu-region.png)、[region-precision](../design/screens/region-precision.png) |
| 18-workspace-canvas-scroll-1.png | [canvas-layout](../design/screens/canvas-layout.png) |
| 19-workspace-canvas-scroll-2.png | [canvas-layout](../design/screens/canvas-layout.png) |
| 20-workspace-canvas-advanced.png | [layout-advanced](../design/screens/layout-advanced.png) |
| 21-workspace-time.png | [time-range](../design/screens/time-range.png) |
| 22-workspace-time-scroll.png | [time-range](../design/screens/time-range.png) |
| 23-workspace-time-end-dialog.png | [time-input](../design/screens/time-input.png) |
| 24-workspace-time-range-set.png | [time-range](../design/screens/time-range.png) |
| 25-workspace-export.png | [export-pop](../design/screens/export-pop.png)、[export-pure](../design/screens/export-pure.png)、[export-advanced](../design/screens/export-advanced.png) |
| 26-workspace-project-menu.png | [project-menu](../design/screens/project-menu.png) |
| 27-workspace-set-default-dialog.png | [set-default](../design/screens/set-default.png) |
| 28-fullscreen-preview.png | [fullscreen](../design/screens/fullscreen.png)、[video-selected](../design/screens/video-selected.png) |
| 29-export-confirm.png | [export-warning](../design/screens/export-warning.png)、[export-blocked](../design/screens/export-blocked.png)、[export-progress](../design/screens/export-progress.png) |
| 30-export-progress.png | [export-progress](../design/screens/export-progress.png) |
| 31-export-cancel-dialog.png | [export-cancel](../design/screens/export-cancel.png) |
| 32-export-cancelled.png | [export-cancelled](../design/screens/export-cancelled.png) |
| 33-export-result.png | [export-result](../design/screens/export-result.png) |
| 34-export-result-menu.png | [result-menu](../design/screens/result-menu.png) |
| 35-history-list.png | [works](../design/screens/works.png) |
| 36-history-list-scroll.png | [works-invalid](../design/screens/works-invalid.png)、[work-missing](../design/screens/work-missing.png) |
| 37-history-filter-running.png | [works-running](../design/screens/works-running.png) |
| 38-history-filter-done.png | [works-done](../design/screens/works-done.png) |
| 39-history-search-empty.png | [works-search](../design/screens/works-search.png) |
| 40-history-item-menu.png | [work-menu](../design/screens/work-menu.png) |
| 41-history-rename-dialog.png | [work-rename](../design/screens/work-rename.png) |
| 42-history-delete-dialog.png | [work-delete](../design/screens/work-delete.png) |
| 43-history-detail.png | [work-detail](../design/screens/work-detail.png) |
| 44-templates-empty.png | [templates-empty](../design/screens/templates-empty.png) |
| 45-templates-library.png | [templates](../design/screens/templates.png) |
| 46-template-item-menu.png | [template-menu](../design/screens/template-menu.png) |
| 47-template-delete-dialog.png | [template-delete](../design/screens/template-delete.png) |
| 48-template-editor-empty.png | [template-empty](../design/screens/template-empty.png) |
| 49-template-image-picker.png | [picker](../design/screens/picker.png) |
| 50-template-editor-loaded.png | [template-edit](../design/screens/template-edit.png)、[template-spec](../design/screens/template-spec.png) |
| 51-template-precision.png | [template-precision](../design/screens/template-precision.png) |
| 52-template-preview.png | [template-preview](../design/screens/template-preview.png) |
| 53-template-name-dialog.png | [template-name](../design/screens/template-name.png) |
| 54-template-apply-dialog.png | [template-apply](../design/screens/template-apply.png) |
| 55-template-discard-dialog.png | [template-discard](../design/screens/template-discard.png) |
| 56-workspace-template-picker.png | [template-picker](../design/screens/template-picker.png) |
| 57-settings.png | [settings](../design/screens/settings.png) |
| 58-settings-scroll.png | [settings](../design/screens/settings.png) |
| 59-settings-theme.png | [theme](../design/screens/theme.png)、[light-example](../design/screens/light-example.png) |
| 60-default-style-1.png | [default-style](../design/screens/default-style.png) |
| 61-default-style-2.png | [default-font](../design/screens/default-font.png)、[default-color](../design/screens/default-color.png) |
| 62-default-style-3.png | [default-color](../design/screens/default-color.png) |
| 63-default-style-color-dialog.png | [default-color-picker](../design/screens/default-color-picker.png) |
| 64-settings-default-picture.png | [default-canvas](../design/screens/default-canvas.png) |
| 65-settings-default-export.png | [default-export](../design/screens/default-export.png) |
| 66-settings-storage.png | [storage](../design/screens/storage.png) |
| 67-settings-clear-covers.png | [clear-covers](../design/screens/clear-covers.png) |
| 68-settings-about.png | [about](../design/screens/about.png) |

## 明确移除入口与功能保留

| 旧入口 | 新归属 / 保留行为 |
|---|---|
| LRC 留言单独导入 | 开始创作只链接；保留 LRC 解析、既有项目数据与渲染兼容 |
| 视频展示区域单独页面（用户新增要求，原截图未展示完整导入后页面） | 预览选中/直接拖动缩放/全屏、Fit/Crop/重置；底层 region 保留 |
| 独立导出工具及固定底部按钮 | 顶栏导出及参数浮层；所有输出字段留存 |
| 重复正常导出确认 | 校验后直接开始；异常提示不取消 |
| 昵称正文重复控制组 | 共享控件与独立字段 |
| 默认画面/默认导出重复输出规格 | 共享配置；画面管比例，导出管输出尺寸与fps |
| 独立精确调整 | 弹幕及模板保留百分比/像素精确调整；视频不再提供坐标设置入口 |
| 原历史无效任务记录 | 未完成分组，不自动删除 |
| 原教程与恢复默认等未单独画出的子状态 | 按源码保留并补充稿；不删除 |

默认样式预览场景、恢复默认、复制/另存模板、存储目录与权限、所有原有比例/输出尺寸、源视频 Fit/Crop、原生分享/打开及实际系统选择器等须在代码审计明确保留。示例稿中的数值和选项不是完整业务枚举。
