# 07 · 视觉走查记录

> 用于真机截图与高保真稿逐屏对照；执行 UX 各阶段后填写。

## 重要声明

本轮（2026-12-13）为源码审计与计划阶段，**未读取/识别任何 PNG 设计稿**（当前环境未做视觉比对）。以下「需视觉核对」清单供后续（具备视觉输入或真机截图）逐屏比对，**不得假装已识别图片**。

## 逐屏核对清单（真机截图 → 设计稿 ID）

| 设计稿 ID | 对应源码页面 | 核对项 | 结果 |
|---|---|---|---|
| home / import-link / import-loading / import-error | `ImportScreen` | 单入口、最近项目、模板入口 | 待核对 |
| style-presets / style-font / style-color / color-picker | 样式面板（待重构） | 三 Tab、共用颜色控件 | 待核对 |
| video / video-empty / video-selected | `VideoAssetPanel` + 画布 | 素材卡 + 选中蓝线 | 待核对 |
| canvas-bg / canvas-ratio / canvas-layout / danmu-region / region-precision / layout-advanced | 画面面板 | 背景/比例/弹幕布局 | 待核对 |
| time-range / time-input / time-sync | 时间面板 | 导出区间/时间同步 | 待核对 |
| export-pop / export-pure / export-advanced | 顶部导出浮层（待实现） | 无标题/完成/绿色右值、等距滑条 | 待核对 |
| fullscreen | `FullscreenEditorPreview` | 支持编辑操作 | 待核对 |
| works* / work-* | `ExportHistoryScreen` | 分组/搜索/详情/危险色 | 待核对 |
| template* | `MyTemplatesScreen`/`CustomTemplateEditorScreen` | 区域/规格/预览 | 待核对 |
| settings / theme / light-example / default-* / storage / clear-covers / about / guide | `AppSettingsScreen` | 默认样式/画面/导出共享 | 待核对 |
| downloading / remuxing / download-* / export-* | `VideoAssetPanel`/`RenderTaskScreen` | 阶段/取消/成功 | 待核对 |

## 适配核对

- 360×800、390×844、短屏、大字体 1.3/1.5/2.0、深浅色、横屏/宽屏、键盘、系统返回、TalkBack。

## 采集说明

- `before/` 与 `after/` 目录待真机运行后填充截图，并在此表更新「结果」列。
