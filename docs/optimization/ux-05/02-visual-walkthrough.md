# UX-05 · 高保真视觉走查（2026-12-17）

## 结论

- 审查基线：`main@7782d6c036afb874793c8b9ac8ce9a877fb57eea`（实现 08bae22a）。本次是证据与源码审计，不是重新编译或真机操作。
- 功能实现/CI：此前 PASS WITH NOTES 保留；CI #75 success。**视觉一致性：FAIL（需整改）**。已确认结构级设计差异；不把功能存在等同于实现视觉/交互契约。
- 查阅最新 UX-05 全部 21 张真机截图，另外抽查 19 张较早阶段的首页、导入、工作台、输出及大字体截图；非相同构建的历史图仅作参考，不能据此断言当前版本行为。设计图库 90 张（85 主稿+5 适配稿），本次重点是有对应实际证据的代表页面，不是 90 张全覆盖。
- 原稿 [视觉决策](../mobile-ux-redesign/docs/01-review-and-decisions.md)、[UX 规范](../mobile-ux-redesign/docs/02-ux-spec.md)、[屏幕索引](../mobile-ux-redesign/docs/05-screen-index.md)；工作台后续规范 [UX-03-02.1](../ux-03-02.1/docs/02-design-spec.md) 及 B Final Patch / UX-03-04 PD-1 优先于旧图。设计示例图片/日期/留言、设备系统栏和浅色主题不能作为逐像素差分依据。
- [缺陷 #33](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/33) 关联 [阶段 #31](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/31)；正式发布证据 #5 独立。

## 1. 核心视觉对照

两列图片来自仓库原文件。尺寸是展示缩放，非 dp 实测；不同主题和输入素材不构成缺陷。

| 设计稿 | 真机实施图 | 观察 |
| --- | --- | --- |
| <img src="../mobile-ux-redesign/design/screens/template-edit.png" width="220" alt="模板编辑设计"> | <img src="evidence/screenshots/14-template-saved-save-as-visible.png" width="220" alt="模板编辑真机"> | V01：设计有区域/规格/预览 Tab 与顶栏保存；实际混合多个模式、精确调整、预览、分辨率和保存/另存为，顶栏为完成。 |
| <img src="../mobile-ux-redesign/design/screens/default-style.png" width="220" alt="默认样式设计"> | <img src="evidence/screenshots/05-default-style.png" width="220" alt="默认样式真机"> | V02：设计固定预览+二级 Tab；实际预设/字号/字体/色彩纵向滚动，底部保存。 |
| <img src="../mobile-ux-redesign/design/screens/templates-empty.png" width="220" alt="模板空态设计"> | <img src="evidence/screenshots/11-templates-empty-light.png" width="220" alt="模板空态真机"> | V03：设计居中说明和新建主按钮；实际只有顶部新建文字和一行空态。 |
| <img src="../mobile-ux-redesign/design/screens/templates.png" width="220" alt="模板库设计"> | <img src="evidence/screenshots/16-templates-after-save-as.png" width="220" alt="模板库真机"> | V03：设计大缩略图卡、新建卡与操作层级；实际小缩略图+操作文本列表。 |
| <img src="../mobile-ux-redesign/design/screens/default-color-picker.png" width="220" alt="颜色设计"> | <img src="evidence/screenshots/21-hex-input-keyboard-invalid.png" width="220" alt="颜色真机键盘"> | V04：色板/色相条 vs RGB 滑条/HEX。不同键盘状态不能比较可见高度，但源码确认无 HSV 控件。 |
| <img src="../mobile-ux-redesign/design/screens/works.png" width="220" alt="作品设计"> | <img src="evidence/screenshots/01-works-empty.png" width="220" alt="作品空态真机"> | V05：等宽绿色选中 Tab vs 蓝色小筛选 Chip；不同数据状态，不能以空页断言作品卡片缺失。 |
| <img src="../mobile-ux-redesign/design/screens/settings.png" width="220" alt="设置设计"> | <img src="evidence/screenshots/02-settings.png" width="220" alt="设置真机"> | 信息架构相近，实际额外分隔线、行高和导航样式略不同；不重做。 |

## 2. 确认的 UI 缺陷（P1，一次性收口）

| ID | 现象/源码定位 | 目标与验收 |
| --- | --- | --- |
| V01 | `CustomTemplateEditorScreen.kt` 117、154–238 行：顶栏完成触发 confirmApply；FlowRow 同时放选图、浏览/选区、精确、预览、保存、另存，规格/文字挤在其下，没有三区 Tab。画面边框白色而原稿弹幕区域绿色。 | 区域/规格/预览三 Tab；画布稳定，固定顶栏保存；另存为继续可访问（保存菜单或明确选项），应用为独立动作、列明影响；保留浏览缩放/区域拖动/精确/规格/预览、异常、旧模板与宽屏行为。不删除功能、不改变图片变换含义。 |
| V02 | `DefaultStyleScreen.kt` 120–169 行：底部保存/取消，直接调用未分区的 `DanmuStyleEditor`；工作台 `EditorWorkspaceScreen.kt` 306–311 行已使用二级 Tab 与分区组件。 | 复用同一 Tab 和编辑控件，预设/字体/颜色分区；示例预览可收起，未来项目作用域/显式保存/恢复出厂/未保存返回确认不变；顶栏仅主保存，低频恢复放菜单。 |
| V03 | `MyTemplatesScreen.kt` 62、117–200 行：小缩略图列表+三个文字动作；空态一行提示。 | 参照 templates/templates-empty，较大缩略图卡、明确新建主 CTA（空态居中或有数据时卡片入口）、使用/编辑/更多合理分组；保留缺图状态、使用/复制/重命名/删除确认、原图真实内容。小屏大字体可切单列。 |
| V04 | `VideoPictureInputs.kt` 125–196 行：WorkspaceColorDialog 只有 RGB 滑条、HEX 和最近颜色；无 HSV 色相/饱和度/明度选择。 | 复用单一对话框实现设计色板/色相选择、RGB 精确值与 HEX 同步；保留非法输入不生效、取消不提交、键盘避让、两种独立颜色及最近色。禁止改颜色模型、预设语义。 |
| V05 | `ExportHistoryScreen.kt` 116–125 行：直接 M3 FilterChip，实际深色选中蓝色，和工作台后续规范“普通选择使用绿色”不一致。 | 使用既有 WorkspaceTokens/统一 Tab 或分段选择（等宽、绿色+非颜色提示）；导航图标/选中胶囊统一语义。保留全部/生成中/已完成、搜索、无结果、失效记录不删以及危险操作。实际有数据列表/任务状态补截图，不硬造记录进入生产库。 |

## 3. 待决策及合理差异（不当作本次视觉修复强改）

| ID | 证据 | 处理建议 |
| --- | --- | --- |
| D1 | [默认画面](evidence/screenshots/03-default-picture.png) / [默认导出](evidence/screenshots/04-default-export.png) 对比 [default-canvas](../mobile-ux-redesign/design/screens/default-canvas.png) / [default-export](../mobile-ux-redesign/design/screens/default-export.png)：两页均显示比例+分辨率，保存方式不一致，设计使用比例卡和分辨率滑条。源码 AppSettingsScreen.kt 143–150。 | 这是已知真实设计偏差，建议同次 UI 收口确认是否拆入口（单一 size，不改持久化）；若后移必须明确签出。默认画面稿含图片模式，但当前默认背景为色值，是否新增图片默认需产品确认，不能为还原图新增存储。 |
| D2 | [模板应用](evidence/screenshots/17-template-apply-dialog.png) 真实截图是模板库快捷应用，不能证明编辑页完整应用；完整应用时间覆盖与旧稿冲突已在实施报告登记。 | 快捷路径保持现有项目尺寸/时间；完整应用的时间覆盖策略用户决定，视觉整改不能擅改契约。 |
| D3 | 作品稿有正在处理、完成、未完成多记录，当前截图仅为空态；缺乏有数据真机证据。源码/夹具已验证失效分组，任务日志只存最近任务。 | 失败/取消多条历史持久化是新数据需求，独立批准或后移。禁止假进度/假成功。 |
| 合法保留 | [默认导出图](../mobile-ux-redesign/design/screens/default-export.png) 的 FPS、[浮层图](../mobile-ux-redesign/design/screens/export-pop.png) 的原声/两模式；实际 [B-05 取证](../ux-03-03-b-05/evidence/ui-screenshots-noh/01-overlay-unverified-block.png)、[UX-03-05 恢复](../ux-03-05/evidence/device/cold-start-restored-60fps.png) 显示能力门禁和项目 FPS。 | 已批准 PD-1，禁止恢复全局 FPS；未验证/不支持禁用、材料不可用、真实模式和个性化比例依实际契约；不照旧稿往上加控件或绕过验证。 |
| 合法保留 | 模板/作品/首页的测试图片、设计图日期/人像/留言、品牌 M 图标、系统栏，浅色主题；模板区域 Fit/Crop 与真实项目视频 Fit/Crop 不可混为一谈。 | 保留真实品牌标识、真实素材、浅色主题与原生系统控件。模板图片裁剪若未实现且需变更渲染，提交产品决策，不为视觉修复重做链路。 |

## 4. P2 与历史页面抽查（收口后 UX-06）

- [设置](evidence/screenshots/02-settings.png)：结构相近。行距/箭头、分隔线、导航一致性可集中对齐，勿为像素级差异重写。
- [存储](evidence/screenshots/06-storage.png) 对比 [storage](../mobile-ux-redesign/design/screens/storage.png)：真实页面是可编辑目录字段+保存、清理封面文本按钮，稿为目录卡+更改目录+缓存组。统一信息层级，保留真实文件夹保存和权限，清缓存不删作品。
- [教程](evidence/screenshots/07-guide.png) 对比 [guide](../mobile-ux-redesign/design/screens/guide.png)：当前标题重复，只有背景模式选择与泛说明；源码 BackgroundGuide 无总览。恢复总览导入/编辑/导出/剪映导航，保留绿/蓝/纯色/图片的现有真实教程。
- [关于](evidence/screenshots/08-about.png) 对比 [about](../mobile-ux-redesign/design/screens/about.png)：实际紧凑品牌行，稿为居中品牌/版本；可在 UX-06 调整，不替换真实品牌图标。
- 历史 [首页](../mobile-ux-redesign/implementation/after/home-recent-two-360dp.png) / [导入](../mobile-ux-redesign/implementation/after/import-link-360dp.png)：首页结构近似，导入旧截图的 LRC 文案已在后续 UX-01 报告声明收口；不得依据旧图认定当前仍可直接导入 LRC。当前版本须同基线补图。
- 历史 [工作台样式](../ux-03-03/results/after-a/01-style-presets.png)、[字体](../ux-03-03/results/after-a/02-style-font.png)、[颜色](../ux-03-03/results/after-a/03-style-color.png)：结构较接近，控制面板卡片、激活下划线、四色工具栏和顶部导出均基本接近；保留后来确认的面板拖动及可滚动行为。[大字体](../ux-03-03/results/after-a/15-360dp-large-font.png) 允许改列数和滚动，未见到可支持当前结论的最后状态证据。
- 历史 [视频空态](../ux-03-03/results/after-a/04-video-empty.png)、[已导入](../ux-03-03/results/after-a/05-video-imported.png)、[背景](../ux-03-03/results/after-a/06-canvas-background.png)、[时间](../ux-03-03/results/after-a/07-time-range.png)、[导出结果](../ux-03-03/results/after-a/12-export-composition-result.png)：实际卡片、时间输入顺序、结果 CTA 与初稿有局部差异；新增真实素材元信息及原声操作可能合理，不能删功能。历史 UX-03-02.1 的比例/弹幕布局/时间同步图片早于顶栏及偏移重置落地，禁止依据旧图重新引入底部重复 CTA。对比当前基线同状态再判断。
- UX-05 [浅色设置](evidence/screenshots/09-settings-light.png)、[浅色作品](evidence/screenshots/10-works-light.png)、[大字设置](evidence/screenshots/18-settings-dark-font1.3.png)、[大字作品](evidence/screenshots/19-works-dark-font1.3.png)、[大字模板](evidence/screenshots/20-templates-dark-font1.3.png)：已观察到浅色、大字体适配，无本批可确认的遮挡阻塞；不能由此认定全局适配 PASS。缺 360/390 同状态、横屏、不同文字缩放及真实任务状态。

## 5. 一次性实施及验收（建议）

- 主任务 #31 继续 OPEN，优先 V01–V05 集中 UI 修复，不新增媒体阶段、不重复 B-05 全量矩阵；D1–D3 用户确认，UX-06 P2 后移。非阻塞视觉差异不需要像素级重复调试。
- 复用 WorkspaceTokens（深色 #15171B、#1D2025、#252A30、主色 #C9F66C；浅色相应语义），普通选中绿色，蓝色保留视频辅助线；正文约 14sp、次级 12–13sp、页标题 18–22sp、常用间距 8/12/16dp、卡片圆角 8–12dp、触控 ≥48dp（命中区域明确）。不新增主题系统；保存操作、错误语义和可访问性高于像素相似。
- 同一构建/主题/状态对照：模板空库/双模板/编辑三个 Tab/另存为/应用，默认样式三个 Tab/保存/取消/恢复出厂，颜色正常/非法 HEX/键盘，作品空/有数据/失效/生成中/搜索无结果；至少 390 与 360dp、正常与 1.3 字号、深浅色代表页、横屏及大字用例则按原全局门禁。
- 记录设备、SHA、实际窗口 dp 与字号、截图；同一素材/数据状态，样例可用 debug/test 夹具，不污染真实用户数据。每项标出 PASS/FAIL/NOT TESTED；不硬编码示例数据。
- JVM、assembleDebug、lintDebug、受影响 Compose 定向回归；保存/另存独立、取消/返回不改变数据、模板字段及项目隔离、原媒体路径不变。禁止改生产媒体链路、Registry、导出授权；禁止正式发布。源码/CI 已有证据复用；交付一份差异表和必要截图即可。
- 关闭视觉缺陷 #33 后，确认 D1–D3 后完成 #31，再按既定门禁启动 AI-01 #25 / AI-02 #26。现阶段不宣称已完成真机发布验收。
