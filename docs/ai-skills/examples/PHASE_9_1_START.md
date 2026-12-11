# Phase 9.1 启动提示词

请执行幕刻 Phase 9.1：Media3 纯弹幕视频渲染技术验证。

先阅读当前 V3 需求包中的 README、shared/ENGINEERING.md、shared/CONTRACT.md、Phase9.1_Media3_PoC.md 和 benchmark.md。

使用：
- `muke-video-rendering`
- `muke-quality-assurance`

先检查 Git 工作区，审计现有渲染器及 Phase 9 时间区间能力，确认实际 Media3 依赖版本和 API，再实施独立 PoC。

保留现有生产渲染引擎。不要提前执行 Phase 9.2、Phase 10 或 Phase 11。不要新增 ASR 字幕功能。

本次授权独立 PoC 编码、构建和测试。涉及生产引擎替换、破坏性数据迁移或生产发布时先请求确认。测试数据必须真实记录；未执行的真机测试标记为待验证。

完成后提交实现报告、测试结果、性能数据、已知问题及 Phase 9.2 建议，然后停止。
