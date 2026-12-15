# 幕刻 · 移动端 UX 重设计交付包

2026-12-13 / 设计基线 v1.0 / 供 TRAE CN、开发及验收使用

本包汇总此前视觉走查、用户逐轮确认的改动与新交互设计。范围覆盖原走查涉及的创作、编辑、下载、导出、作品、模板、设置与帮助，不是新增 AI 工作区的需求包。

**阅读顺序**
1. `docs/01-review-and-decisions.md`：原始问题、明确要求、建议与待确认项。
2. `docs/02-ux-spec.md`：全量交互及页面布局规范。
3. `docs/03-feature-migration.md`：原 69 张截图逐一映射至新稿；旧功能迁移清单。
4. `docs/04-implementation-and-acceptance.md`：实现约束、测试矩阵、任务拆分及验收门槛。
5. `docs/05-screen-index.md`：85 个页面/状态索引。
6. `TRAE_START.md`：可直接复制给 TRAE CN 的启动提示词。

**查看设计**：解压后用浏览器打开 `design/index.html`（全部 PNG 画廊）或 `design/prototype.html`（可交互 HTML）。无需网络或 npm。主稿 390×844 逻辑尺寸、780×1688 PNG；另有 360×800 和大字体参考 5 张。浅色主题另有一个状态稿。HTML/CSS/JS 是可编辑设计源，不是 Compose 工程。若本机限制 file://，在解压目录运行 `python3 -m http.server 8080` 后访问 `http://localhost:8080/design/index.html`。

原始证据完整保留在仓库 `docs/ui-walkthrough/`（69 PNG 与原 index，与本包同源）；`reference/phase10.4-design-spec.md` 保留既有设计约束。全部数据、人物插画、缩略图、任务进度、日期和时间均为设计示例；没有接入真实媒体或服务。原型实现部分交互：页面跳转、二级 Tab 记忆、导出浮层覆盖、分辨率/帧率选择、样式色板、视频示意图层单指/鼠标拖动与滚轮缩放。其他动作、弹窗、任务、系统选择器、精确输入、全屏和模板为状态演示，并非端到端业务。真实双指、边角变换、保存持久化、完整能力以及系统权限需在 Android 实现验证。

优先级：最新用户明确要求 > 本包最终规格 > 历史走查建议。若源码显示已有额外功能，必须追加映射，不得以画稿缺失为由删除。未检查实际 Compose/媒体源代码，未安装 APK、未进行真机验证。本包仅设计交付，不宣称实现完成。`docs/render-check.json` 是浏览器渲染检查，不是 Android 测试报告。
