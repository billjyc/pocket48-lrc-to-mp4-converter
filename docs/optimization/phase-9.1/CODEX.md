# 发送给 Codex 的指令

请阅读 `docs/optimization/phase-9.1/README.md`、`benchmark.md` 及架构图 `assets/architecture.svg`，执行 Phase 9.1：Media3 纯弹幕视频渲染技术验证。

先检查 AGENTS.md、实际源码及 Phase 8.1、Phase 9 实现，完成渲染架构审计、Media3 固定版本 API 调研、独立 PoC 设计、测试矩阵和预计修改文件清单，等待我确认后再写实验代码。

优先 CanvasOverlay/BitmapOverlay，性能不足再评估 TextureOverlay 或 GlEffect。复用现有弹幕布局、样式、缓存与时间映射，保留生产引擎，不开发直播视频合成，不重做 UI，不进行二次视频编码。

使用 iQOO Neo10 对比现有引擎与候选实现，所有结果必须真实，未测试注明。最终提出保留旧引擎、统一 Media3 或继续原生架构的有依据建议，未经批准不得迁移生产引擎。
