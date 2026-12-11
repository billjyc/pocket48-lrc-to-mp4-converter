# Phase 9.1：幕刻 — Media3 纯弹幕视频渲染技术验证

> 最新进度：Phase 9 已完成；Phase 9.1 尚未开始。本文件保留原 PoC 需求，执行时同时遵守 [公共工程约束](../shared/ENGINEERING.md) 与 [总路线图](../README.md)。

## 1. 目标与边界
评估 AndroidX Media3 Transformer 能否替代现有纯弹幕媒体处理管线，并为 Phase 10 单直播视频模板合成建立统一基础。本轮只做源码审计、独立 PoC、真机测试和选型报告，不替换正式生产引擎，不开发直播视频导入，不重做 UI。Phase 9.2 正式迁移及 Phase 10 均需另行确认。

保留 LRC 解析、时间索引、弹幕布局、文字样式、模板、归一化区域、配置隔离及后台任务机制。Media3 负责通用媒体处理，不代替弹幕业务渲染。不得预生成空白或弹幕 MP4 再二次编码。

## 2. 工程准备
- 阅读 AGENTS.md、Phase 4、5、6、8.1、9 文档及实际验收报告；未实现的功能如实标注，不假设已完成。
- 检查 Git 工作区，保护用户未提交修改；建议独立分支 `experiment/media3-danmu-renderer`。
- 根据实际安装情况使用 `$android-kotlin-architecture`、`$android-architecture-review`、`$android-kotlin-compose`、`$android-kotlin-testing`、`$android-testing-quality`、`$android-cli` 等相关 Skills；缺失时说明，不阻塞审计。
- 先提交审计及 PoC 设计，等待负责人确认后再添加实验代码。实验代码与正式导出入口隔离，依赖版本固定；不升级无关依赖。

## 3. 源码审计
逐项列出实际文件、类、方法、现有测试及风险：RenderEngine、MediaCodec 调度、MediaMuxer、Canvas/OpenGL ES、EGL/Surface、文字布局和缓存、背景加载、时间索引及 PTS、Phase 9 导出区间、后台任务及取消、资源释放。明确哪些代码可复用、哪些需适配、哪些应继续保留。记录当前 minSdk、targetSdk、Gradle、Kotlin 和媒体依赖版本。

## 4. 官方 API 调研
阅读并核实所选版本的实际 API、注解和限制：Transformer、MediaItem、EditedMediaItem、静态图像输入及持续时间、Effects、Presentation、OverlayEffect、CanvasOverlay、BitmapOverlay、TextureOverlay、GlEffect、GlShaderProgram。确认静态图像帧率、输出尺寸、时间戳语义、取消、进度及错误回调；对 UnstableApi 建立适配边界。不要根据示例猜测 API 签名。

参考入口（执行时核实）：
- https://developer.android.com/media/media3/transformer
- https://developer.android.com/media/media3/transformer/transformations
- https://developer.android.com/media/media3/transformer/composition
- https://developer.android.com/media/media3/transformer/demo-application
- https://github.com/androidx/media
- https://developer.android.com/reference/androidx/media3/effect/CanvasOverlay
- https://developer.android.com/reference/androidx/media3/effect/TextureOverlay
- https://developer.android.com/reference/androidx/media3/effect/GlEffect

## 5. 目标架构
![候选架构](assets/architecture.svg)

```mermaid
flowchart TD
  A[不可变项目配置快照] --> B[统一时间映射]
  B --> C[共享弹幕布局及绘制能力]
  D[静态背景图像输入] --> E[Media3 Effects]
  C --> E
  E --> F[Transformer 编码和封装]
  F --> G[纯弹幕 MP4]
```

现有引擎作为基线，PoC 作为独立候选。只共享业务模型、布局和渲染规则，不共享可变任务状态或未经验证的 GL 资源。未来可将直播视频输入接入同一媒体框架，但不在本轮实施。

## 6. 分级 PoC
### A：CanvasOverlay / BitmapOverlay
优先复用当前 Canvas 渲染能力。静态背景图像作为输入，指定持续时间及帧率，在逐帧回调中按照时间戳绘制透明弹幕。复用 Bitmap、Paint 与布局缓存；正确清除上一帧、处理透明度和裁剪。测量真实上传开销。确认所用版本对重复 Bitmap 对象的纹理刷新语义，防止内容变化却未上传。

### B：TextureOverlay
仅在 A 不达标或有明确收益时实施。评估文字纹理缓存，尽量只更新变化内容；验证 OverlayEffect 图层数量、混合、纹理所有权及释放规则。不得直接跨 EGL 上下文复用纹理 ID。

### C：GlEffect / GlShaderProgram
当 B 不能满足要求或现有 GPU 代码更适合时评估。复用文字纹理、布局及动画规则，明确输入输出纹理、GL 线程、上下文、FBO、背压、flush/EOS、取消和释放。不要每帧回读 GPU 数据。无需强制实现全部方案；达到门槛即停止无必要的复杂化。

## 7. 时间轴契约
内部统一 Long 微秒；导出区间 [startUs, endUs)，输出时间从零开始。对于静态图像输入，验证回调时间原点后按 `projectTimeUs = exportStartUs + outputTimeUs` 映射，LRC 偏移仅应用一次，沿用 Phase 9 的正负语义。非零起点恢复仍可见的留言、顺序、滚动位置及动画进度，不从零生成前置帧。帧数及末帧边界依据输出帧率量化，报告实际误差。不要把回调次数当作帧时间。

示例：12:30 至 18:00，输出 5:30；首帧读取项目 12:30 时刻。纯弹幕输出无音轨，除非现有明确需求另有规定。

## 8. API 伪代码（非可编译交付）
```kotlin
val item = MediaItem.Builder()
    .setUri(backgroundUri)
    .setImageDurationMs(exportDurationMs)
    .build()
val edited = EditedMediaItem.Builder(item)
    .setFrameRate(outputFps)
    .setEffects(Effects(emptyList(), listOf(
        Presentation.createForWidthAndHeight(width, height,
            Presentation.LAYOUT_SCALE_TO_FIT),
        OverlayEffect(listOf(danmuOverlay))
    )))
    .build()
val transformer = Transformer.Builder(context)
    .setVideoMimeType(MimeTypes.VIDEO_H264)
    .build()
transformer.start(edited, outputPath)
```
`danmuOverlay` 为幕刻自定义实现；背景适配方式须与现有行为一致，不强制 FIT；实际签名、毫秒量化、线程、回调、进度、取消、异常处理以固定版本验证结果为准。正式实现禁止以这段示例代替真实测试。

## 9. 功能验证
覆盖绿幕、蓝幕、纯色、自定义图片、任意既有区域及输出比例；中文、英文、混排、Emoji、长句、换行、裁剪、昵称/正文独立颜色及 B/I/U 任意组合；弹幕滚动与静态状态；完整与非零起点导出，保留上下文开关；H.264 MP4、30 FPS、无音轨；输出色彩空间、范围、绿幕/蓝幕抠像效果及压缩色差；背景旋转与尺寸适配；剪映实际导入。比较同一时刻现有预览、旧引擎输出及新引擎输出，不要求不同编码器产生逐字节相同文件。

## 10. 性能保护与资源管理
静态背景一次加载，布局与文字缓存有界；禁止逐帧创建全画布 Bitmap、重复解析 LRC、无必要的 CPU/GPU 回读或每帧重新栅格化相同文字。若 A 需要完整上传，记录实际代价而非隐藏。正确管理编码器、Transformer 线程、资源释放、取消、临时文件和异常。任务使用独立配置快照，不受后续设置、模板和草稿修改影响。保持现有后台导出行为；PoC 不改变生产路径。

## 11. 公平基准测试
设备 iQOO Neo10；先复测现有引擎，历史 1280×480/30 FPS/30 分钟约 10 分钟（约 90 输出 FPS）仅为历史参考，不是最新实测基线。统一 LRC、背景、区域、字体、字号、输出分辨率、帧率、目标码率及质量、编码格式和设备条件。

分辨率 1280×480、1280×720、1920×1080；时长 1、5、30 分钟；覆盖零起点及长素材非零起点。先用短样本筛选，再做长样本；对最终候选与基线至少重复三次短测，长测重复次数视设备条件记录。控制温度、充电状态、后台负载，记录实际 codec 名称和是否硬件实现、实际码率、帧数、时长、文件大小、总耗时、平均输出 FPS、内存峰值、CPU/GPU（可测时）、纹理上传和绘制耗时、热状态。不能取得的指标标 N/A 并说明。使用 [测试模板](benchmark.md)，不得编造数据。

## 12. 迁移门槛与决策
硬性门槛：功能完整、时间映射正确、30 分钟稳定、无明显画质退化、配置隔离、任务取消及资源释放、剪映兼容、旧引擎回归通过。性能优先达到基线；建议目标耗时回退不超过 5%，5%–10% 只有明确维护收益且负责人批准才接受，超过 10% 默认不迁移。内存和热状态不得明显恶化，具体阈值先依据基线约定。输出 FPS 和耗时须区分，不把视频播放帧率当作处理速度。

决策：A 保留纯弹幕旧引擎，Media3 仅用于 Phase 10；B 通过 Phase 9.2 逐步迁移至统一 Media3；C 继续扩展原生引擎。按性能、稳定性、画质、依赖体积、维护成本、API 稳定性及复用能力给出依据。迁移如获批准，应另立任务并保留回退路径；本轮不删除旧引擎。

## 13. 交付物及执行顺序
1. `01-current-renderer-audit.md`：源码证据与现有架构。
2. `02-media3-api-research.md`：版本、API 验证及限制。
3. `03-media3-poc-design.md`：方案、文件清单、资源和时间契约；此处先确认。
4. 独立 PoC、Debug 构建、测试代码及实际 MP4 样本。
5. `04-performance-benchmark.md`：基线与候选实测、原始日志。
6. `05-render-engine-selection.md`：选择依据、风险、后续计划。

最终报告列出未执行项及原因；没有真机时只交付可验证的代码与测试准备，不能声称通过真机测试。完成后等待负责人决定 Phase 9.2 或 Phase 10 的路线。
