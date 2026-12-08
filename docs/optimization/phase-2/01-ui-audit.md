# 01 · 现有 Android 界面审查

## 范围与基线

本轮审查对象是单模块 `:app` 的现有 Compose 界面。入口为 `MainActivity → EditorScreen → EditorContent`，在同一个纵向滚动页面展示导入、样式、预览、导出与结果。解析错误使用对话框，文件选择和分享交由 Android 系统界面。仓库当前只有一个应用入口，未发现应用内导航栈、独立历史页或设置页。 [MainActivity](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/MainActivity.kt#L23) · [EditorScreen](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorScreen.kt#L111)

检查使用 `main` 的 `6487836` 作为代码基线，前一轮编辑器与引擎改动已在 `4b27869` 和 `6487836` 中提交。原有 README 暂存改动和未跟踪的 `.codex/` 内容均保留。本阶段只交付文档与截图。

## 真机证据

使用已连接的 OPPO PGFM10、Android 16，安装版本为 1.0。物理画面为 1240 × 2772 px，密度为 560 dpi，理论窗口宽度约 354 dp，设备字体缩放为 0.9。使用本地样例导入 332 条留言，检查链接表单、样式展开、播放进度定位和两套实际外观。抓取深色截图后恢复手机原先的浅色设置。

| 证据 | 实际观察 |
|---|---|
| [主页 · 浅色](evidence/01-home-light.jpg) | 链接和本地文件入口在首屏，空链接时读取按钮禁用。空导入页同时出现上次的「已取消生成」，缺少任务归属。 |
| [导入后预览 · 浅色](evidence/02-preview-light.jpg) | 文件名、332 条留言和末条时间已显示。拖动至 00:06:40.637 后能看到留言。预览区域是独立的 1280×480 画布，缩在信息卡片内。生成按钮必须滚动到画布下方才能看到。 |
| [样式展开 · 深色](evidence/03-style-dark.jpg) | 跟随系统的暗色外观生效。模式、分辨率、滚动时长和多个 Slider 纵向连续排列，展开后预览被推到后面。 |
| [无效链接 · 浅色](evidence/04-link-error-light.jpg) | 提交无效链接后出现可理解的红色错误文字。字段边框仍是聚焦态，输入框与错误提示缺少明确关联。 |

本次截图是现有实现的证据。渲染中、导出成功、系统分享和取消的可用入口从源码及既有验证记录核对。平板、触控目标尺寸、TalkBack、字体放大以及跨设备对比度留给实现后的验收。 [既有验证记录](../../../README.md#验证记录)

## 七个目标页面的现状

| 区域 | 已实现 | 关键差距与优先级 |
|---|---|---|
| 首页 | HTTP(S) 输入、手动粘贴、本地选择、加载指示、文件名、条数、末条时间、解析错误对话框 | **P1** 缺独立快速开始动线、显式粘贴、导入来源的复用记录和下载百分比。正在读取时只能看到不定进度。失败会清掉当前文档，错误没有作为链接字段的支持文本绑定。 |
| 弹幕设置 | 背景绿／蓝、分辨率、滚动时长、数量、字号、最小行高、昵称颜色、偏移和总时长 | **P1** 多类参数集中在一块长表单。缺恢复默认、正文色、字体家族和位置。昵称颜色靠十六进制输入，缺色块反馈。当前「最小行高」对应画布 px，不能直接改名为「行距」。 |
| 实时预览 | 实际输出画布比例、共用渲染规则、播放／暂停、拖动时间轴、模拟抠图 | **P1** 默认停在第一条消息之前，用户容易把全色画布理解为未加载。缺明确回开头／重播控制、输出范围标记和快速回改参数入口。内容缩进卡片内，常见手机上可视文字较小。 |
| 视频渲染 | 有真实百分比和取消，区分正在生成、正在保存、已取消及中断。任务由前台 Service 持有 | **P0** 界面位于页尾。回到应用需要找进度，且状态模型没有可直接展示的初始化、封装、已编码时长和配置快照。现有百分比为编码样本进度，不能充当保存进度。 |
| 导出完成 | 显示已保存与名称，系统分享传递真实 content URI | **P0** 没有真实文件可用性检查、时长／尺寸／大小、应用内播放和重试。文件被移除时分享操作仍可出现。当前保存失败会清掉临时 MP4，缺仅重试保存的源文件。 [导出协调器](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportCoordinator.kt#L83) |
| 历史记录 | 导出日志仅保留最近一次任务，MediaStore 有已成功发布成片 | **P0** 没有历史索引、列表或缺失文件处理。不能用日志冒充多条生成历史，也不能仅凭名称扫描或删除设备视频。 |
| 应用设置 | Material 3 跟随系统的浅／深主题。Android 12+ 可以使用系统动态色。样式值通过 DataStore 保存 | **P1** 没有主题选择、全局默认和当前草稿的区分、关于／版本界面。帧率当前固定 30，保存目录固定于相册的 Movies/直播弹幕。 |

资料依据。 [EditorSections](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorSections.kt#L51) · [VideoPreview](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/VideoPreview.kt#L53) · [EditorUiState](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorUiState.kt#L9) · [VideoStyle](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/VideoStyle.kt#L11) · [ExportState](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/domain/model/ExportState.kt#L5) · [ExportJournal](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/ExportJournal.kt#L14) · [GalleryPublisher](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/GalleryPublisher.kt#L24)

## 横向审查

- **视觉层级与重复结构**。统一的 `Section` 把所有内容包进同级填充卡片。主页即使只有两个入口，也把主要任务、可选样式和上次导出结果表现成三个同等显眼的面。保留复用组件，但默认用标题、间距与分隔线分组。
- **状态与副作用**。顶层使用 `collectAsStateWithLifecycle()`，样式子树接收不可变字段，解析错误按行号提供稳定键。权限只由前台页面领取，播放器与预览计算都有生命周期约束。这些都应保留。随着路由增多，页面恢复状态应与任务终态分开验证。 [EditorScreen](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorScreen.kt#L43) · [VideoPreview](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/VideoPreview.kt#L53)
- **导航与单手操作**。顶部标题当前作为滚动正文存在。长设置展开后，预览、生成及取消会移出视窗。未来在当前工作步骤中固定一个底部主操作，系统 Back 返回上一步，导出在后台独立继续。
- **无障碍**。已有标准 Material 控件与文字标签。当前未验证焦点顺序与实际触控边界。密集预览中的绿幕和黄绿色昵称属于渲染内容，不能代表应用正文的对比度。应在产品 UI 中另外标识播放、选中、进度和错误。 [Compose 无障碍默认行为](https://developer.android.com/develop/ui/compose/accessibility/api-defaults)
- **适配**。现有页面用固定边距的全宽单列，不随窗口调整内容结构。后续对 320、360、411、600、840 dp、横屏和 1.3×／2.0× 字体做实际检查，截图基线只覆盖一台窄屏手机。
