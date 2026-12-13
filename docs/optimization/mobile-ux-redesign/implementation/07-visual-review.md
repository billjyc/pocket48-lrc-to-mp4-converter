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
| home / import-link / import-loading / import-error | `ImportScreen` | 单入口、Hero 层级、最近项目、模板入口 | **已核对**（`after/home-360dp.png`、`after/home-390dp.png`、`after/home-360dp-light.png`）：单入口「导入直播链接」、Hero 卡 eyebrow/标题/副标题/全宽按钮、最近项目行 + 溢出菜单、我的模板空态 + 虚线「新建模板」卡、底部三 Tab 均与稿一致，无重叠/截断。差异 D1/D2 已修复 |
| （状态补充）import 弹层 | `ImportScreen` 弹层 | 分享文案归一化、解析中、取消、失败 | **已核对**：`after/import-share-copy-360dp.png`（整段分享文案 → 单一 URL + 失败提示）、`after/import-loading-360dp.png`（「正在读取留言…」+ 进度 + 取消导入，控件禁用）、`after/import-cancelled-360dp.png`（取消后恢复可操作）、`before/import-error-360dp.png`（改造前失败态）、`after/import-error-360dp.png`（中文失败提示）。差异 D3 已修复 |
| （状态补充）最近项目列表 | `ImportScreen` 最近项目 | 排序、打开不改序、重命名/删除 | **已核对**：`after/home-recent-360dp.png`、`after/home-recent-two-360dp.png`、`after/opened-recent-360dp.png`、`after/home-after-open-360dp.png`（打开后返回，顺序不变）。差异 D1 已修复 |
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

## 视觉差异（D1/D2/D3 已修复，2026-12-13）

- **D1 最近项目行副标题**（已修复）：新增 `ProjectMetaText`，行内副标题为「今天/昨天 HH:mm · 比例」，缺失部分自动省略；旧记录无时间/比例时回退为来源类型文案。`RecentImport` 新增可选 `aspectLabel`，随最近记录持久化（JSON 可选字段，旧数据不受影响）；`RecentImportRules.touch` 支持「仅比例变化不推进编辑时间」。真机截图：`after/home-recent-360dp.png`（今天 20:27 · 16:9）、`after/home-recent-two-360dp.png`（20:28 / 20:27 两行）、`after/home-after-open-360dp.png`（打开后顺序不变、时间不刷新）。
- **D2 名称不一致**（已修复）：链接类项目的默认名称统一由 `LrcRepository` 生成「直播回放」，最近记录直接复用导入结果名称，不再使用 `URI.host`；当前项目行与最近行同名。截图同上。
- **D3 导入失败提示本地化**（已修复）：新增 `ImportFailure` 按异常类型映射中文文案（网络类 →「无法连接到链接，请检查网络后重试」、文件缺失 →「找不到该文件，请重新选择」、权限 →「没有读取该文件的权限」、其余 →「读取留言失败，请重试」）；若底层 `message` 已是中文（如「请输入完整的直播分享链接或 LRC 文件链接」「服务器返回 500」）则保留细节，不再展示英文原始异常。真机截图：`after/import-error-360dp.png`（连接被拒绝 → 中文提示）。

真机验证（2026-12-13，360dp）：导入 `first.lrc` → 单行「直播回放 / 今天 20:27 · 16:9」；再导入 `second.lrc` → 两行同名「直播回放」、时间分别为 20:28 / 20:27；打开最近项目返回后顺序与时间不变；停止本地 HTTP 服务后导入 → 「读取留言失败，请重试」；改用 `http://127.0.0.1:1/x.lrc` → 「无法连接到链接，请检查网络后重试」。

已知遗留（非视觉差异）：`ImportScreenTest.recentProjectMenuRenamesAndDeletesTheSelectedRow` 依赖设备上只存在本次流程产生的项目行，若手工试用留下同名记录会导致「「直播回放」的项目操作」多节点匹配失败；重跑前需 `pm clear` 或卸载应用。

## 适配核对

- 360dp（780dp 高）：首页内容在 `verticalScroll` 内完整展示，Hero 卡与最近项目、模板卡两列均未截断；底部导航三 Tab 文案可见。截图 `after/home-360dp.png`。
- 390dp（792dp 高）：间距与卡片宽度随 `WorkspaceWidth` 放宽，无拉伸变形。截图 `after/home-390dp.png`。
- 深浅主题：应用内切换「浅色」后整体配色正确（表面 `#F7F8F4` 系、Hero 卡浅绿、底部导航浅色），无深色残留；截图 `after/home-360dp-light.png`。
- 未执行：大字体 1.3/1.5/2.0、横屏/宽屏、TalkBack、短屏（<700dp 高）。

## 采集说明

- `before/`：`home-360dp.png`、`home-390dp.png`、`import-link-360dp.png`、`import-error-360dp.png`。
- `after/`：`home-360dp.png`、`home-390dp.png`、`home-360dp-light.png`、`import-link-360dp.png`、`import-share-copy-360dp.png`、`import-loading-360dp.png`、`import-cancelled-360dp.png`、`import-error-360dp.png`、`home-recent-360dp.png`、`home-recent-two-360dp.png`、`opened-recent-360dp.png`、`home-after-open-360dp.png`。其中 `home-recent-360dp.png`、`home-recent-two-360dp.png`、`home-after-open-360dp.png` 已按 D1/D2 修复后重新采集（2026-12-13）。
- 采集后已执行 `adb shell wm size reset` 与 `adb reverse --remove tcp:8234`，设备显示与端口转发恢复原状。
