# UI/UX 高保真最终验收

证据截图位于 [screenshots/](screenshots/)，文件名格式：`宽x高-主题-字体比例-页面[-状态].png`；修复前截图以 `before-` 前缀保留；真机截图以 `device-NOH-AN00-...` 命名。

## 1. 页面覆盖

| 任务要求页面 | 本轮截图 | 自动化断言 |
|---|---|---|
| 首页 / 最近项目 | `360x740-light-font13-home-recent-templates.png`、真机 `device-NOH-AN00-portrait-dark-font1-home.png` | 首页可点击节点均有朗读语义（`ImportScreenAccessibilityTest` 3/3）；最近项目与模板区块可达 |
| 导入页面 | `360x740-light-font13-import-sheet.png`、真机 `device-NOH-AN00-portrait-dark-font1-import-keyboard.png` | 软键盘弹出后输入框、粘贴、进入编辑器、导入本地视频全部可见 |
| 统一编辑工作台五面板 | `390x844-light-font1-panel-{style,video,canvas,clips,ai}.png`、`360x740-dark-font2-panel-{style,video,canvas,clips}.png`、`844x390-landscape-dark-panel-{clips,ai}.png` | 预览/时间轴/导出按钮/五入口每面板均 displayed，五入口 ≥48dp |
| 全屏预览 | `360x740-light-font2-fullscreen.png`、`844x390-landscape-dark-fullscreen.png` | 视图区/时间轴可达，播控时间单行，缩放/退出可达 |
| 直播回放下载页面 | `360x740-light-font13-ai-replay-download.png` | 估算总量标注「约」、取消下载、返回影响说明、下一步禁用 |
| AI 上传授权 | `390x844-light-font1-ai-consent.png`、`360x740-dark-font2-ai-consent.png` | 未勾选不可提交；必选音频与可选弹幕范围明确 |
| AI 分析进度 | `390x844-light-font1-ai-running.png`、`390x844-dark-font1-ai-progress.png` | 阶段进度与返回/取消入口可达 |
| AI 分析结果 | `390x844-light-font1-panel-ai.png`（工作台 AI 面板）、`390x844-dark-font1-ai-result.png`、`360x740-dark-font2-ai-result.png` | 高光/总结/弹幕切换，定位与审核入口可达 |
| 高光审核 | `390x844-dark-font1-ai-review.png` | 保留片段/忽略/时间调整/定位可达 |
| 片段编辑弹窗 | `360x740-dark-font2-clip-edit-dialog.png` | 标题、开始/结束时间、逐帧、播放头取值、取消/保存可达 |
| 导出配置 | `360x740-light-font13-export-settings.png` | 内容/范围/交付/摘要/开始按钮可达；错误与 Unknown 阻断可见 |
| 导出进度 | `390x844-light-font1-render-progress.png` | 百分比、阶段、取消确认可达 |
| 批量导出结果 | `360x740-dark-font13-batch-partial.png`、`360x740-dark-font13-batch-unknown.png` | 失败原因、单项/全部重试、Unknown 重新核对可达 |
| 历史作品 | `390x844-light-font1-history.png` | 搜索/筛选/作品卡片/操作菜单可达；无封面占位不遮挡 |
| 作品详情 | `390x844-light-font1-work-detail.png` | 返回首页、分享、外部播放、帧率与时长展示可达 |
| 模板管理 | `390x844-light-font1-templates-library.png` | 模板卡片、使用/编辑/模板操作、新建可达 |
| 设置页面 | `360x740-dark-font13-settings-home.png`、`360x740-light-font2-settings-picture.png` | 主题/默认样式/默认画面/默认导出/存储/AI 服务/向导/关于可达 |

## 2. 设备与显示矩阵

| 维度 | 覆盖方式 | 结果 |
|---|---|---|
| 360×740 dp | `Ue100eUiEvidenceTest` 固定逻辑画布，浅/深、字体 1.3/2.0 | PASS |
| 390×844 dp | 固定逻辑画布，浅/深、字体 1.0 | PASS |
| 横屏 844×390 dp | 固定逻辑画布，深色、面板/全屏 | PASS |
| 实际真机 384×792 dp | HUAWEI NOH-AN00，横竖屏 | PASS |
| 浅色/深色主题 | 测试矩阵双主题 + 真机深色 | PASS |
| 字体 1.0 / 1.3 / 2.0 | 各页面矩阵 | PASS（修复见下） |
| 软键盘弹出 | 真机导入弹层实际弹出 IME，截图检查 | PASS |
| 系统手势导航 | 设备原导航模式保持，真机横竖屏切换正常 | PASS |
| 屏幕旋转 | 真机强制横/竖屏切换后恢复原自动旋转设置 | PASS |

## 3. 走查发现与修复（含前后对照）

| 问题 | 修复前 | 修复后 | 修复要点 |
|---|---|---|---|
| 2.0 字体片段行时间拆行/裁切 | [before-360x740-dark-font2-panel-clips.png](screenshots/before-360x740-dark-font2-panel-clips.png) | [360x740-dark-font2-panel-clips.png](screenshots/360x740-dark-font2-panel-clips.png) | 标题行与单行时间分离，来源徽标移至操作 FlowRow，时间 `maxLines=1/softWrap=false` |
| 2.0 字体全屏播控溢出且浅色主题按钮对比度不足 | [before-360x740-light-font2-fullscreen.png](screenshots/before-360x740-light-font2-fullscreen.png) | [360x740-light-font2-fullscreen.png](screenshots/360x740-light-font2-fullscreen.png) | 大字体播控分两行；结束时间/总时长禁止拆行；深色底按钮改为 `ViewerAccent`，错误文本 `ViewerError` |
| 2.0 字体 AI 顶栏标题被挤成省略号、结果按钮文案换行 | [before-360x740-dark-font2-ai-consent.png](screenshots/before-360x740-dark-font2-ai-consent.png)、[before-360x740-dark-font2-ai-result.png](screenshots/before-360x740-dark-font2-ai-result.png) | [360x740-dark-font2-ai-consent.png](screenshots/360x740-dark-font2-ai-consent.png)、[360x740-dark-font2-ai-result.png](screenshots/360x740-dark-font2-ai-result.png) | 顶栏字体缩放上限 1.3；高光操作按钮大字体纵向全宽；Fake 徽标紧凑文本（保留完整 `contentDescription`） |
| 历史/详情无封面文案被播放按钮遮挡 | [before-390x844-light-font1-history.png](screenshots/before-390x844-light-font1-history.png)、[before-390x844-light-font1-work-detail.png](screenshots/before-390x844-light-font1-work-detail.png) | [390x844-light-font1-history.png](screenshots/390x844-light-font1-history.png)、[390x844-light-font1-work-detail.png](screenshots/390x844-light-font1-work-detail.png) | 存在播放覆盖层时不再绘制居中占位文本 |
| 导出失败错误在面板关闭后不可见 | —（状态/流程缺陷） | [390x844-light-font1-export-error-banner.png](screenshots/390x844-light-font1-export-error-banner.png)、[360x740-dark-font13-render-project-export-error.png](screenshots/360x740-dark-font13-render-project-export-error.png) | 工作台常驻错误条 + 渲染页错误条；Unknown 状态设置页阻断与说明 |

## 4. 设计语言与偏离说明

- 未更换品牌色、整体布局、字体层级、五入口导航与画布/时间轴视觉规范。
- 保护性偏离：`WorkspaceScaffold` 顶栏字体缩放上限设为 1.3（工作台自身顶栏与底部面板栏已有相同上限），避免固定 64dp TopAppBar 在 2.0 字体下裁切；正文与弹层仍完整遵循系统字体缩放。
- 测试夹具预览绘制器使用真实 `CommentRenderer` 与示例留言，截图中的素材/项目为脱敏夹具，不代表真实用户数据。
- 发现但未作为阻塞项的既有体验：AI 批量确认按钮在 390dp 宽度较长文案换行、AI 结果页“推荐分”在 2.0 字体下与分数纵向堆叠，均可读且可操作，未改变既有信息架构。
