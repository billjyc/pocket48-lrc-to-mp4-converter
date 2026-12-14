# 发给 TRAE CN：UX-03-02.1 总控提示词

当前任务是幕刻 Android App 的 UX-03-02 编辑工作台与二级 Tab 的增量视觉修正。请先读取 `docs/optimization/ux-03-02.1/README.md`、`docs/01-visual-review.md`、`docs/02-design-spec.md`、`docs/03-acceptance.md`（后面三个路径均相对该交付包根目录），查看 `design/index.html` 和 `design/now/` 对应稿件。若目录不同，请先定位，不要假设路径或重新生成设计。

仅执行我本次发送的子任务，范围 V01–V07。保留四个一级工具、3+3+2 二级 Tab、视频无二级 Tab、底部固定导出按钮及当前配置入口。`design/later/` 仅供后续参考，V08–V09 留给原 UX-03-03/04，V10–V15 留给 UX-04。不要提前迁移导出、重做颜色/时间交互或新增媒体能力。

先检查 git status、分支、现有项目规则和实际源码，复用 WorkspaceTokens 与现有组件。保护用户未提交代码、旧项目/模板、播放头、播放状态、视频素材、导出区间、NormalizedRect、CompositionPlan、预览导出共用几何、[startUs,endUs)、keepContext、原声和导出模式。不得修改 Media3/FFmpeg/MediaCodec/GL 同步、视频手势或媒体管线；若 V01 根因必须触碰媒体层，先提交证据与方案等待确认。不要把示例数据或设计稿当真实渲染结果。不得自动提交 Git。

按 `prompts/01-preview-audit.md` → `02-visual-fix.md` → `03-regression.md` 分次执行；可选 `04-visual-review.md`。本次只执行我附带的当前子任务，完成后输出修改清单、真实测试证据、未解决项和 Git Diff 摘要，然后停止。不要主动进入下一阶段。
