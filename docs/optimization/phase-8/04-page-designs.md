# 04 · 高保真设计稿

[打开可点击原型](prototype/index.html)。可用评审面板直接切页面、主题、360／393 dp 和 1.3 倍字体，也可沿底栏和操作按钮进入。需要在浏览器提供本地文件访问权限时，可从仓库根目录运行 `python3 -m http.server 18748 --directory docs/optimization/phase-8/prototype`，然后打开 http://localhost:18748/。

| 评审板 | 覆盖状态 |
| --- | --- |
| [创作首页](designs/home.jpg) | 有草稿、空项目、后台生成 |
| [作品管理](designs/works.jpg) | 真实视频缩略图、外部缺失、空作品、生成中、最近任务失败 |
| [设置与配置](designs/settings.jpg) | 设置首页、默认弹幕样式已修改、默认画面未修改、只读导出参数 |
| [模板与支持](designs/support.jpg) | 统一模板库、存储管理、模式教程、关于 |
| [导出与任务](designs/result.jpg) | 成功结果和实际文件规格、后台进度、失败、导出确认 |
| [浅色与小屏](designs/variants.jpg) | 浅色版创作、作品和设置，360 dp 与 393 dp，1.3 倍字体 |
| [关键操作](designs/flows.jpg) | 链接表单、失败重试、加载与取消、将项目样式设为默认 |
| [确认与缺失状态](designs/guard.jpg) | 即时主题、模板覆盖范围、取消确认、文件不可用 |

设计稿中的真实封面分别取自 Phase 6 的 1280×720 图片背景样片与 Phase 7 的 1280×480 绿幕样片，各 6.200 秒。原型直接播放这两段本地 MP4。原始图片背景来自同一份测试素材，品牌标识来自 Phase 7 SVG。作品别名、日期和进行中状态用于评审，真实状态的来源见[状态设计](05-state-and-task-design.md)。工作台和矩形区域编辑的去向在原型中明确交接，UI 样式以现有 Compose 页面为准。系统文件选择、权限和分享在原型用说明确认承接。

[现版 Android 运行基线](01-global-ux-audit.md)，与以上浏览器概念稿各有出处。
