# 07 · 视觉走查记录

> 用于真机截图与高保真稿逐屏对照；执行 UX 各阶段后填写。

## 重要声明

- 本轮（2026-12-13）**已确认当前模型支持视觉输入**，并实际识别了 UX-01 相关高保真稿：`design/screens/home.png`（品牌头 / Hero 卡 / 最近项目 / 我的模板 / 底部导航）；`import-link`、`import-loading`、`import-error`、首页最近项目状态、模板入口状态以 `screens.json` 与 `03-feature-migration.md` 的文字规格为准，未逐张识别。
- 真机已接入并完成 before / after 截图采集：`HUAWEI NOH-AN00`，Android 12（API 31），物理 1344×2772、density 560（1dp=3.5px）。
  - 360dp 档：`adb shell wm size 1260x2730`（1260/3.5 = 360dp，780dp 高）
  - 390dp 档：`adb shell wm size 1365x2772`（1365/3.5 = 390dp，792dp 高）
  - 深浅主题：应用内「设置 → 主题模式 → 浅色 / 深色」（应用默认 `Appearance.Dark`，不跟随系统，故 `cmd uimode night` 不会改变界面）。
- `before/` 截图取自改造前提交 `26ab063` 的独立 worktree 构建产物（`/tmp/muke-before`），已 `pm clear` 清空本地数据后采集；`after/` 取自本轮 `app-debug.apk`。

## 逐屏核对清单（真机截图 → 设计稿 ID）

| 设计稿 ID | 对应源码页面 | 核对项 | 结果 |
|---|---|---|---|
| home / import-link / import-loading / import-error | `ImportScreen` | 单入口、Hero 层级、最近项目、模板入口 | **已核对**（`after/home-360dp.png`、`after/home-390dp.png`、`after/home-360dp-light.png`）：单入口「导入直播链接」、Hero 卡 eyebrow/标题/副标题/全宽按钮、最近项目行 + 溢出菜单、我的模板空态 + 虚线「新建模板」卡、底部三 Tab 均与稿一致，无重叠/截断。差异见 D1/D2 |
| （状态补充）import 弹层 | `ImportScreen` 弹层 | 分享文案归一化、解析中、取消、失败 | **已核对**：`after/import-share-copy-360dp.png`（整段分享文案 → 单一 URL + 失败提示）、`after/import-loading-360dp.png`（「正在读取留言…」+ 进度 + 取消导入，控件禁用）、`after/import-cancelled-360dp.png`（取消后恢复可操作）、`before/import-error-360dp.png`（改造前失败态）。差异见 D3 |
| （状态补充）最近项目列表 | `ImportScreen` 最近项目 | 排序、打开不改序、重命名/删除 | **已核对**：`after/home-recent-360dp.png`、`after/home-recent-two-360dp.png`、`after/opened-recent-360dp.png`、`after/home-after-open-360dp.png`（打开 `127.0.0.1` 后返回，顺序不变）。差异见 D1 |
| style-presets / style-font / style-color / color-picker | 样式面板（待重构） | 三 Tab、共用颜色控件 | 待核对（UX-03） |
| video / video-empty / video-selected | `VideoAssetPanel` + 画布 | 素材卡 + 选中蓝线 | 待核对（UX-02） |
| canvas-bg / canvas-ratio / canvas-layout / danmu-region / region-precision / layout-advanced | 画面面板 | 背景/比例/弹幕布局 | 待核对（UX-02） |
| time-range / time-input / time-sync | 时间面板 | 导出区间/时间同步 | 待核对（UX-03） |
| export-pop / export-pure / export-advanced | 顶部导出浮层（待实现） | 无标题/完成/绿色右值、等距滑条 | 待核对（UX-03） |
| fullscreen | `FullscreenEditorPreview` | 支持编辑操作 | 待核对（UX-02） |
| works* / work-* | `ExportHistoryScreen` | 分组/搜索/详情/危险色 | 待核对（UX-04） |
| template* | `MyTemplatesScreen`/`CustomTemplateEditorScreen` | 区域/规格/预览 | 待核对（UX-04） |
| settings / theme / light-example / default-* / storage / clear-covers / about / guide | `AppSettingsScreen` | 默认样式/画面/导出共享 | 待核对（UX-05） |
| downloading / remuxing / download-* / export-* | `VideoAssetPanel`/`RenderTaskScreen` | 阶段/取消/成功 | 待核对（UX-02/UX-03） |

## 已知差异（UX-01 范围内未修）

- **D1 最近项目行无编辑时间副标题**：设计稿行内为「今天 14:26 · 16:9」，实现仍为「本地文件 / 网络链接」。本轮只落地 `lastEditedAt` 字段与排序，未改行内副标题（比例不属于最近记录字段）。真机截图：`after/home-recent-two-360dp.png`。
- **D2 名称不一致**：当前项目行显示「网络链接」，同源最近记录显示主机名「127.0.0.1」。二者来自不同状态（当前项目显示名 / 最近记录显示名），本轮未统一。
- **D3 导入失败提示未本地化**：失败时直接展示英文原始异常（如 `unexpected end of stream on ...`、`Failed to connect to /127.0.0.1:1`），未映射为中文可读文案。改造前即如此，非本轮引入。

## 适配核对

- 360dp（780dp 高）：首页内容在 `verticalScroll` 内完整展示，Hero 卡与最近项目、模板卡两列均未截断；底部导航三 Tab 文案可见。截图 `after/home-360dp.png`。
- 390dp（792dp 高）：间距与卡片宽度随 `WorkspaceWidth` 放宽，无拉伸变形。截图 `after/home-390dp.png`。
- 深浅主题：应用内切换「浅色」后整体配色正确（表面 `#F7F8F4` 系、Hero 卡浅绿、底部导航浅色），无深色残留；截图 `after/home-360dp-light.png`。
- 未执行：大字体 1.3/1.5/2.0、横屏/宽屏、TalkBack、短屏（<700dp 高）。

## 采集说明

- `before/`：`home-360dp.png`、`home-390dp.png`、`import-link-360dp.png`、`import-error-360dp.png`。
- `after/`：`home-360dp.png`、`home-390dp.png`、`home-360dp-light.png`、`import-link-360dp.png`、`import-share-copy-360dp.png`、`import-loading-360dp.png`、`import-cancelled-360dp.png`、`home-recent-360dp.png`、`home-recent-two-360dp.png`、`opened-recent-360dp.png`、`home-after-open-360dp.png`。
- 采集后已执行 `adb shell wm size reset` 与 `adb reverse --remove tcp:8234`，设备显示与端口转发恢复原状。
