# 07 · 视觉走查记录

> 用于真机截图与高保真稿逐屏对照；执行 UX 各阶段后填写。

## 重要声明

- 本轮（2026-12-13）**已确认当前模型支持视觉输入**，并实际识别了 UX-01 相关高保真稿：`design/screens/home.png`（品牌头 / Hero 卡 / 最近项目 / 我的模板 / 底部导航）；`import-link`、`import-loading`、`import-error`、首页最近项目状态、模板入口状态以 `screens.json` 与 `03-feature-migration.md` 的文字规格为准，未逐张识别。
- `adb devices` 当前返回空列表，**真机截图（before/after）未采集**；因此「结果」列凡涉及实际像素比对的项仍为「未核对」，不得视为已通过视觉验收。

## 逐屏核对清单（真机截图 → 设计稿 ID）

| 设计稿 ID | 对应源码页面 | 核对项 | 结果 |
|---|---|---|---|
| home / import-link / import-loading / import-error | `ImportScreen` | 单入口、Hero 层级、最近项目、模板入口 | 源码已实现：Hero 卡（eyebrow/标题/副标题/全宽「导入直播链接」）、最近项目倒序、模板 2 列 + 虚线新建卡、解析中/失败/取消/重试保留；**真机像素比对未执行**（无设备） |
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
- UX-01 代码层面：首页内容在 `verticalScroll` 中，`WorkspaceWidth` 控制内容宽度，模板卡用 `weight(1f)` + `aspectRatio(16/9)`，360dp 下两列可并排；上述断点**未在设备实测**。

## 采集说明

- `before/` 与 `after/` 目录待真机运行后填充截图，并在此表更新「结果」列。
- 本次 UX-01：`adb devices` 无设备，before/after 截图均未采集，已在本报告与 `UX-01-implementation-report.md` 标注。
