# UE100-E 统一创作工作台最终验收与问题收尾

- 开发分支：`trae/ue100-e-final-acceptance`
- 基线：`origin/main` 的 `ba0c70c`（PR #142、#143 已合并）
- 独立工作树：`/Users/jiayicong/StudioProjects/pocket48-ue100-e`
- 真机：HUAWEI NOH-AN00，Android 12（API 31），384×792 dp / 1344×2772 px @560 dpi
- 构建：Debug 包 `com.pockt48.lrc_to_cc_video.debug`，测试包 `com.pockt48.lrc_to_cc_video.debug.test`
- 测试原则：原有真实应用数据未清空；设备字体、旋转、无障碍服务测试后已恢复原设置（font_scale=1.0、自动旋转开启、屏幕朗读关闭）
- 数据边界：全部 AI 验收使用 Debug Fake / 本地受控夹具；未上传真实用户素材、未调用真实付费 AI、未使用真实直播 ID 下载真实回放

## 交付物索引

| 文档 | 内容 |
|---|---|
| [acceptance-report.md](acceptance-report.md) | 总体验收结论、实际修复缺陷与根因、Issue 关闭建议 |
| [ui-review.md](ui-review.md) | 页面/尺寸/主题/字体矩阵走查与视觉修复对照 |
| [workflow-r1.md](workflow-r1.md) | 普通用户完整工作流 R1（本地真实媒体链路） |
| [workflow-r2.md](workflow-r2.md) | AI 完整工作流 R2（模拟/Fake 与真实服务分离记录） |
| [workflow-r3.md](workflow-r3.md) | 跨入口、项目恢复与竞争场景 R3（A–H） |
| [accessibility-report.md](accessibility-report.md) | 无障碍、系统交互、键盘、旋转与字体缩放 |
| [issue-regression.md](issue-regression.md) | 历史 Issue #92、#94–#99 回归 |
| [test-results.md](test-results.md) | 构建、JVM、Lint、真机测试统计与命令记录 |
| [remaining-issues.md](remaining-issues.md) | 未验证事项、外部依赖阻塞与后续建议 |
| [screenshots/](screenshots/) | 按页面/尺寸/主题/字体命名的证据截图与修复前后对照 |
| [media-verification/](media-verification/) | 真机导出 MP4 的 ffprobe、全量解码与 PTS 连续性报告（不提交视频大文件） |

## 本轮核心改动

1. **导出失败信息可见性**：统一导出设置/批量面板关闭后，`projectExportError` 在工作台与渲染页均有明确展示；存在 `Unknown` 导出项时设置页显示原因并禁用提交。
2. **跨项目状态隔离与持久化失败回滚**：切换项目清理旧项目错误/反馈状态；样式、导出模式、项目帧率、视频引用持久化失败不再污染其他项目，帧率与导出模式失败时回滚界面乐观值并提示。
3. **UI 修复**：2.0 字体下片段区间时间不再拆行/截断；全屏播控与缩放提示在大字体下重排并修复浅色主题深色底上的按钮/错误文字对比度；顶栏字体缩放上限保护避免标题被挤成省略号；无封面占位不再被播放按钮遮挡；AI 高光大字体下操作按钮纵向排列避免文案被挤压。
4. **旧代码清理**：删除无生产/测试/深链调用的旧 `DraftMonitor` 与 `NicknameColorField`。
5. **验收测试补充**：新增 `Ue100eUiEvidenceTest`（18 项 UI 矩阵与可达性/排版断言），新增 3 项 JVM 回归、3 项导出 UI/渲染页回归。
