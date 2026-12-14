# 幕刻 · UX-03-02.1 视觉修正交付包

2026-12-14｜基于 9 张实际截图的增量修正，不替代原 UX-03 总控方案。

## 先看什么

- `design/index.html`：解压后用浏览器打开，逐屏对比原始截图、本轮修正稿、后续目标稿。
- `design/overview-now.jpg`：本轮九屏总览。
- `design/overview-later.jpg`：后续九屏总览。
- `docs/01-visual-review.md`：V01–V15 问题、处理范围、验收。
- `docs/02-design-spec.md`：组件、状态、逐屏规格和技术边界。
- `docs/03-acceptance.md`：实际测试及交付清单。

## 给 TRAE CN 的发送顺序

将整个解压目录放入项目 `docs/optimization/ux-03-02.1/`（建议路径，可按仓库规范调整）。不要将设计稿放进 app 运行时资源。每次只发送当前提示词；完成、检查报告和 Git Diff 后再继续。

| 次序 | 文档 | 模型（沿用用户已有自定义配置） |
|---|---|---|
| 1 | `prompts/01-preview-audit.md` | DeepSeek V4 Pro（复杂预览问题）；Flash 可先定位文件 |
| 2 | `prompts/02-visual-fix.md` | DeepSeek V4.1 Flash |
| 3 | `prompts/03-regression.md` | DeepSeek V4.1 Flash；复杂回归用 Pro |
| 可选 | `prompts/04-visual-review.md` | Qwen4-Max，仅集中视觉复核 |

`TRAE_START.md` 是可直接复制的总控提示词；首次发送总控+第 1 份即可，后续按顺序单独发送。模型名称沿用此前 TRAE CN 方案，未联网核验当前供应商模型 ID、价格、可用性或图片输入能力；不能识图的模型读取文档和源码，图片复核交给实际支持视觉输入的模型。

## 阶段边界

- 本轮仅 V01–V07：预览问题定位、默认值验证、二级 Tab、选中态、卡片尺寸及底部一级工具一致性。
- V08–V09 留给原 UX-03-03/04；V10–V15 留给 UX-04。不要一次实现后续目标稿。
- 本轮保留底部固定导出按钮和原配置入口；后续稿展示顶部导出迁移后的样子，不是本轮验收标准。
- 9 张原图、18 张主设计稿（9 本轮 + 9 后续），另有长面板滚动到底部的补充图；每张主稿有 HTML 源文件，共用 CSS。所有设计稿是静态 UI 示意，不是 Android 实现或可操作 App。画板 390×844 逻辑像素、PNG 780×1688。未模拟系统状态栏、IME、真机手势或真实视频渲染。
- 设计稿使用黑色 16:9 测试项目，1920×1080 只是示例输出尺寸；真实默认分辨率、字号档位、支持比例以项目为准。示意留言、密度、时长均不是测试证据，不可写入真实数据或导出。
- 本包只基于截图与此前 UX-03 提示词，不含 Compose 源码审计或真机执行结果。原截图可能来自旧项目，不证明新建默认值失败；预览为空的根因待查。

## 阶段状态

| 阶段 | 状态 | 产物 |
|---|---|---|
| A（V01、V02 预览审计与默认值核实） | 已完成 | `results/01-preview-audit.md`、`results/before/` |
| B（V03～V07 视觉修正） | 已完成，人工视觉审核通过 | `results/02-visual-fix.md`、`results/after-b/` |
| C（C01～C03、T01～T11 完整回归） | 已完成，人工审核通过 | `results/03-regression.md`、`results/after-c/` |
| D（最终验收与阶段收尾） | 已完成，**待人工审核** | `results/04-final-acceptance.md` |

当前结论：V01～V07、C01～C03 均为 PASS；T01～T11 为 9 项 PASS + 3 项 PASS_WITH_LIMITATION（T07、T08、T09），无 FAIL；V02.1 老用户默认值优先级为 DEFERRED。阶段 D 仅产出验收文档并更新本 README，未修改生产代码、未执行 Git 提交；**尚未批准进入 UX-03-03**，等待人工审核确认。
