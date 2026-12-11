# Phase 4：Android 弹幕视频渲染性能专项优化

> 项目：Android 直播弹幕生成器
>
> 本轮目标：定位并解决视频渲染速度慢的问题，在保证视频质量、弹幕效果和设备兼容性的前提下，提升渲染效率。

---

# 一、项目现状

## 1.1 技术栈

- Kotlin
- Jetpack Compose
- Android 原生开发
- MediaCodec
- MediaMuxer
- LRC 弹幕解析
- MP4 视频生成

## 1.2 当前测试设备

主要测试设备：

- 设备：iQOO Neo10 标准版
- SoC：第三代骁龙 8
- GPU：Adreno 750
- 系统：以实际设备检测结果为准

## 1.3 当前渲染参数

| 参数 | 当前配置 |
|---|---|
| 视频时长 | 30 分钟 |
| 输出分辨率 | 1280×480 |
| 输出帧率 | 30 FPS |
| 视频编码 | H.264 / AVC（待确认实际编码器） |
| 输出格式 | MP4 |
| 背景模式 | 绿幕 / 蓝幕 |
| 弹幕来源 | LRC |

## 1.4 当前性能表现

30 分钟视频约需要 10 分钟完成渲染。

换算：

- 视频总帧数：54,000 帧。
- 当前渲染耗时：600 秒。
- 平均处理速度：约 90 FPS。
- 实时倍速：约 3 倍。

## 1.5 当前未知信息

目前还不确定：

1. 是否使用 Canvas 绘制。
2. 是否每帧创建 Bitmap。
3. 是否每帧重新进行文字测量。
4. 是否存在 RGB 转 YUV。
5. 是否使用 MediaCodec ByteBuffer 输入。
6. 是否使用 MediaCodec Surface 输入。
7. 是否使用 OpenGL ES。
8. 是否使用硬件 H.264 编码器。
9. 编码器输出是否存在阻塞。
10. MediaMuxer 是否成为性能瓶颈。

**重要：以上均为待检查事项，不得直接认定为现有代码的问题。**

---

# 二、本轮优化目标

本轮采用诊断优先、逐步优化的方式。

## 2.1 性能目标

| 指标 | 当前 | 期望目标 |
|---|---:|---:|
| 30 分钟视频渲染时间 | 约 10 分钟 | 5～7.5 分钟 |
| 平均处理速度 | 约 90 FPS | 120～180 FPS |
| 视频输出帧率 | 30 FPS | 保持 30 FPS |
| 输出分辨率 | 1280×480 | 保持不变 |
| 输出质量 | 当前质量 | 不降低 |

以上是阶段性目标，不是性能保证。

最终结果以 iQOO Neo10 真机测试数据为准。

## 2.2 核心原则

1. 不改变现有视频输出规格。
2. 不降低视频质量换取性能。
3. 不改变弹幕出现时间。
4. 不改变弹幕滚动速度。
5. 不改变文字排版和颜色。
6. 不改变 LRC 解析规则。
7. 不破坏现有后台渲染和取消机制。
8. 不影响 MP4 播放兼容性。
9. 不为了架构美观引入不必要的抽象。
10. 所有性能提升必须有测试数据证明。

---

# 三、第一阶段：现有渲染架构审计

## 3.1 执行目标

完整追踪当前视频渲染流程。

从用户点击生成 MP4 开始，直到文件成功保存。

需要找出真实调用链：

LRC 文件
→ LRC 解析
→ 弹幕时间轴
→ 弹幕布局
→ 文字绘制
→ 图像生成
→ MediaCodec 输入
→ MediaCodec 编码
→ MediaMuxer 封装
→ MP4 保存

## 3.2 源码检查范围

搜索以下 API 和实现：

### 视频编码

- MediaCodec.createEncoderByType
- MediaCodec.createByCodecName
- MediaCodec.configure
- MediaCodec.start
- MediaCodec.createInputSurface
- MediaCodec.dequeueInputBuffer
- MediaCodec.queueInputBuffer
- MediaCodec.dequeueOutputBuffer
- MediaCodec.Callback
- MediaCodec.BufferInfo

### 视频封装

- MediaMuxer
- addTrack
- start
- writeSampleData
- stop
- release

### 图像绘制

- Bitmap.createBitmap
- Bitmap.createScaledBitmap
- Canvas
- Paint
- TextPaint
- Surface
- SurfaceTexture

### GPU 绘制

- GLES20
- GLES30
- EGL14
- EGLContext
- EGLSurface
- glTexImage2D
- glTexSubImage2D
- glDrawArrays
- glReadPixels

### 图像数据

- ByteBuffer
- YUV
- RGB
- NV12
- NV21
- RGBA

## 3.3 必须回答的问题

1. 当前使用什么绘制方式？
2. 当前使用什么 MediaCodec 输入模式？
3. 实际使用的编码器名称是什么？
4. 编码器是否为硬件加速？
5. 是否每帧创建 Bitmap？
6. 是否每帧重新测量文字？
7. 是否每帧遍历全部弹幕？
8. 是否存在 RGB 到 YUV 转换？
9. 是否存在不必要的图像复制？
10. 编码器输入是否发生阻塞？
11. 编码器输出是否及时排空？
12. MediaMuxer 写入是否阻塞主渲染流程？
13. 是否存在无意义的 Thread.sleep？
14. 是否存在不必要的 GPU/CPU 同步？
15. 是否存在内存持续增长？

所有结论必须引用真实源码文件、类和方法。

## 3.4 输出报告

生成：

docs/optimization/phase-4/01-render-architecture-audit.md

包含：
- 当前渲染架构图。
- 实际调用链。
- 当前线程模型。
- 编码器输入模式。
- 编码器输出模式。
- 当前性能风险。
- 已确认问题。
- 待验证问题。

**第一阶段只审计，不修改核心代码。**

---

# 四、第二阶段：建立渲染性能监控

## 4.1 建立 RenderPerformanceMonitor

增加独立的渲染性能监控模块。

建议按实际架构拆分：

- RenderPerformanceMonitor
- RenderPerformanceReport
- RenderStageMetrics

不要求机械地创建所有类，应以当前项目结构为准。

## 4.2 统计指标

### 数据准备阶段

- LRC 解析耗时。
- 时间轴构建耗时。
- 弹幕排序耗时。
- 文字布局耗时。
- 纹理或 Bitmap 准备耗时。

### 绘制阶段

- 总绘制帧数。
- 平均绘制耗时。
- P50 绘制耗时。
- P95 绘制耗时。
- 纹理上传次数。
- Bitmap 创建次数。

### 编码阶段

- 编码器初始化耗时。
- 编码输入耗时。
- 编码输出等待耗时。
- 编码输出处理耗时。
- EOS 处理耗时。

### 封装阶段

- Muxer 初始化耗时。
- Track 创建耗时。
- Sample 写入累计耗时。
- 最终封装耗时。

### 系统状态

- 内存峰值。
- GC 次数。
- CPU 使用率。
- GPU 使用率（可获取时）。
- 设备温度（可获取时）。
- 热降频迹象。

## 4.3 统计实现要求

- 使用 SystemClock.elapsedRealtimeNanos() 等单调时钟。
- 不要每帧打印 Logcat。
- 不要在每帧进行文件写入。
- 不要让监控逻辑明显影响渲染性能。
- 对不可获取的数据明确标记 unavailable。
- 区分渲染耗时和编码耗时。
- 区分首次初始化和稳定运行阶段。

建议使用 Android Studio Profiler 和 Perfetto 辅助分析。

## 4.4 输出报告

生成：

docs/optimization/phase-4/02-performance-baseline.md

报告必须包含真实测试数据。

---

# 五、第三阶段：CPU 渲染低风险优化

在第一、第二阶段找到明确瓶颈后，优先实施低风险优化。

## 5.1 弹幕文字缓存

检查是否重复进行文字排版。

如果存在重复计算：

提前缓存：
- 昵称文字。
- 留言正文。
- 字体信息。
- 字体大小。
- 文字颜色。
- 文字宽度。
- 文字高度。
- 行高。
- 绘制所需的布局数据。

对于相同弹幕，不应在每一帧重复测量文字。

如果当前使用 Bitmap，评估是否可以复用已有 Bitmap。

如果未来采用 OpenGL，使用缓存纹理，避免重复栅格化和纹理上传。

## 5.2 弹幕时间轴预计算

渲染开始前完成：

- 弹幕排序。
- 出现时间。
- 结束时间。
- 轨道位置。
- 初始位置。
- 滚动速度。
- 目标位置。
- 文字布局。

渲染时只获取当前时间范围内的活动弹幕。

建议使用有序时间索引、双指针或活动队列，避免每帧遍历所有弹幕。

需要保证相同时间戳留言的原有稳定排序。

## 5.3 减少对象分配

检查：

- 是否重复创建 Paint。
- 是否重复创建 Rect。
- 是否重复创建 Path。
- 是否重复创建 Bitmap。
- 是否重复分配 ByteBuffer。
- 是否重复创建临时字符串。
- 是否存在无界缓存。

优先复用对象，并合理控制缓存大小。

## 5.4 输出要求

生成：

docs/optimization/phase-4/03-cpu-optimization.md

记录优化前后的耗时对比。

---

# 六、第四阶段：硬件编码器专项检查

## 6.1 编码器能力检测

使用 MediaCodecList 检查 H.264 编码器。

获取：

- Codec 名称。
- 是否为 Encoder。
- 是否为 Vendor Codec。
- 是否为 Hardware Accelerated。
- 是否为 Software Only。
- 支持的分辨率。
- 支持的帧率范围。
- 支持的颜色格式。
- 支持的编码配置。

Android API 29 及以上检查：

- MediaCodecInfo.isHardwareAccelerated()
- MediaCodecInfo.isSoftwareOnly()
- MediaCodecInfo.isVendor()
- VideoCapabilities.getSupportedPerformancePoints()

## 6.2 编码器选择

根据目标 MediaFormat 检查兼容性。

优先使用系统提供的编码器能力查询。

可以评估：

MediaCodecList.findEncoderForFormat(format)

不要硬编码特定 Qualcomm 编码器名称。

不要假设所有 Android 手机都有相同的硬件编码器。

硬件加速标志不能替代真实性能测试。

## 6.3 编码器输入输出

检查：

- 输入 Buffer 是否及时提交。
- 输出 Buffer 是否及时释放。
- 输出格式变化是否正确处理。
- EOS 是否正确处理。
- BufferInfo 的 offset 和 size 是否正确。
- PTS 是否单调递增。
- 是否存在不必要的等待和线程切换。

## 6.4 输出报告

生成：

docs/optimization/phase-4/04-codec-analysis.md

---

# 七、第五阶段：GPU 渲染架构评估

这是本轮最重要的技术升级方向，但必须建立在性能分析结果上。

如果当前 CPU 绘制、Bitmap 生成或 RGB/YUV 转换确实是主要瓶颈，优先考虑：

OpenGL ES 3.0 + EGL + MediaCodec Surface Input。

## 7.1 目标架构

LRC 数据
→ 时间轴预计算
→ 文字纹理缓存
→ OpenGL ES
→ EGL
→ MediaCodec.createInputSurface()
→ H.264 编码
→ MediaMuxer
→ MP4

## 7.2 GPU 渲染模块

根据项目现有结构考虑：

- GpuDanmuRenderer
- EglCore
- EglSurface
- DanmuTextureCache
- DanmuTimeline
- MediaCodecVideoEncoder

不要求机械照搬类名。

## 7.3 文字纹理缓存

每条弹幕只进行必要的一次文字栅格化。

将文字生成纹理后缓存。

渲染时只更新位置并绘制纹理。

避免：
- 每帧重新生成 Bitmap。
- 每帧重新上传全部文字纹理。
- 每帧重新测量文字。
- 不必要的 glReadPixels。
- 不必要的 CPU/GPU 同步。

需要根据弹幕数量和内存情况设计缓存淘汰策略。

## 7.4 GPU 绘制流程

每一帧：

1. 计算当前视频时间。
2. 查询当前活动弹幕。
3. 更新弹幕坐标。
4. 清除上一帧。
5. 绘制纯色背景。
6. 绘制当前弹幕纹理。
7. 设置 EGL Presentation Timestamp。
8. 提交到编码器输入 Surface。

## 7.5 时间戳

离线渲染必须采用确定性时间轴。

对于固定帧率：

PTS 应根据帧序号计算，而不是根据真实系统时间计算。

使用整数精度处理：

presentationTimeUs = frameIndex * 1_000_000 / fps

EGL Presentation Time 使用纳秒单位。

需要保证：
- PTS 单调递增。
- 不产生重复或异常时间戳。
- 不出现累计浮点误差。
- 视频最终时长准确。

不得使用屏幕刷新率作为离线渲染速度限制。

不得使用固定 Thread.sleep(33) 来控制离线渲染。

## 7.6 Surface 与编码器生命周期

严格处理：

- EGL 初始化。
- EGLContext。
- EGLSurface。
- 编码器输入 Surface。
- Surface 释放。
- EGL 线程绑定。
- 渲染线程退出。
- 编码器 EOS。
- 编码器释放。

任何异常或取消路径都必须释放资源。

## 7.7 编码输出处理

采用合理的编码器输出排空机制。

保证：
- 输出 Buffer 及时释放。
- Muxer 有明确的线程所有权。
- 写入顺序正确。
- 不存在无界队列。
- 不因渲染过快导致内存持续增长。
- 不因编码器输出处理不及时而阻塞整个流程。

## 7.8 输出报告

生成：

docs/optimization/phase-4/05-gpu-renderer-design.md

说明：
- 是否值得实施 GPU 迁移。
- 预期收益及其依据。
- 架构变化。
- 需要新增的模块。
- 兼容性风险。
- 实施工作量。

---

# 八、第六阶段：新旧渲染引擎对照测试

如果 GPU 方案值得实施，不要直接替换旧实现。

建立可切换的渲染引擎。

建议抽象：

VideoRenderer

具体实现：
- ExistingRenderer
- OptimizedCpuRenderer
- GpuRenderer

根据现有代码决定是否需要上述全部实现。

保留旧引擎作为兼容方案。

## 8.1 测试设备

首要测试设备：

iQOO Neo10 标准版。

后续尽量增加：
- 其他骁龙设备。
- 天玑设备。
- 中端 Android 设备。

## 8.2 测试视频

- 5 分钟。
- 10 分钟。
- 30 分钟。

## 8.3 固定条件

同一份 LRC 文件。

同一套弹幕参数。

同一分辨率。

同一 FPS。

同一编码参数。

相同设备温度和运行环境。

## 8.4 对比项目

| 指标 | 旧引擎 | CPU 优化 | GPU 引擎 |
|---|---|---|---|
| 总渲染耗时 | 实测 | 实测 | 实测 |
| 平均 FPS | 实测 | 实测 | 实测 |
| P95 帧耗时 | 实测 | 实测 | 实测 |
| 内存峰值 | 实测 | 实测 | 实测 |
| CPU 占用 | 实测 | 实测 | 实测 |
| GPU 占用 | 实测 | 实测 | 实测 |
| 编码耗时 | 实测 | 实测 | 实测 |
| 文件大小 | 实测 | 实测 | 实测 |

每组至少重复测试三次。

区分首次运行和连续运行。

测试过程中监控设备温度和热降频。

不能仅使用理论值判断哪种架构更快。

---

# 九、第七阶段：视频质量回归测试

所有优化必须保证输出效果一致。

检查：

- 弹幕数量。
- 留言顺序。
- 昵称内容。
- 正文内容。
- Emoji。
- 字体大小。
- 文字颜色。
- 弹幕位置。
- 弹幕出现时间。
- 滚动速度。
- 视频总时长。
- 视频分辨率。
- 视频帧率。
- MP4 播放兼容性。

特别检查：
- 第一条弹幕。
- 最后一条弹幕。
- 同时间戳弹幕。
- 长文本。
- Emoji。
- 高密度弹幕。
- 长时间视频。

还需要测试：
- 渲染取消。
- 编码器初始化失败。
- EGL 初始化失败。
- 磁盘空间不足。
- App 进入后台。
- 任务中断。
- 资源释放。

不能为了提升 FPS 而改变原有弹幕效果。

---

# 十、工程结构和 Git 安全

## 10.1 Git

建议建立分支：

optimize/render-performance

执行前：

1. 检查 Git 状态。
2. 保护现有未提交修改。
3. 不得自动清理用户文件。
4. 不得直接重置分支。

## 10.2 修改策略

- 性能监控独立提交。
- CPU 优化独立提交。
- 编码器优化独立提交。
- GPU 引擎独立提交。
- 质量回归测试独立提交。

不要将所有修改堆在一个 Commit 中。

## 10.3 兼容性

GPU 引擎应当可以独立启用和关闭。

当 EGL 或编码器能力不满足要求时，应能够回退到兼容方案。

不得让某一款手机的优化破坏其他 Android 设备。

---

# 十一、最终交付物

在项目中生成：

docs/optimization/phase-4/
├── 01-render-architecture-audit.md
├── 02-performance-baseline.md
├── 03-cpu-optimization.md
├── 04-codec-analysis.md
├── 05-gpu-renderer-design.md
├── 06-benchmark-comparison.md
├── 07-quality-regression.md
└── 08-final-report.md

每份报告必须依据实际源码、实际运行数据和真实测试结果。

没有执行的测试明确标记为未执行。

不允许编造性能数据。

---

# 十二、Codex 执行顺序与暂停要求

请严格分为两个主要阶段。

## 第一阶段：只诊断，不重构

执行：

1. Git 状态检查。
2. 项目架构检查。
3. 完整渲染链路追踪。
4. 当前编码器检测。
5. 性能监控方案设计。
6. 主要瓶颈分析。
7. CPU 优化方案。
8. GPU 迁移方案。
9. 兼容性和风险评估。

完成后暂停。

向项目负责人报告：

- 当前实际渲染方式。
- 实际 MediaCodec 输入模式。
- 实际编码器名称。
- 是否使用硬件编码。
- 是否存在 RGB/YUV 转换。
- 是否每帧创建 Bitmap。
- 当前最大性能瓶颈。
- 最值得先实施的三项优化。
- 是否建议使用 OpenGL ES。
- GPU 迁移预计需要修改哪些文件。
- 性能测试基线。

**第一阶段未经批准，不得修改核心渲染代码。**

## 第二阶段：根据确认方案逐步实施

获得批准后：

1. 建立性能监控。
2. 实施低风险 CPU 优化。
3. 重新测试。
4. 根据测试结果决定是否迁移 GPU。
5. 建立 GPU 引擎。
6. 对比新旧引擎。
7. 执行质量回归。
8. 生成最终报告。

每个阶段完成后汇报结果。

---

# 十三、最终验收标准

- [ ] 已查明实际渲染架构。
- [ ] 已查明 MediaCodec 输入模式。
- [ ] 已查明实际编码器。
- [ ] 已确认硬件编码状态。
- [ ] 已建立性能基线。
- [ ] 已找到主要性能瓶颈。
- [ ] 已完成低风险优化评估。
- [ ] 已完成 GPU 迁移可行性评估。
- [ ] 已进行新旧引擎对照测试（如实施 GPU 方案）。
- [ ] 视频质量没有下降。
- [ ] 弹幕时间同步正确。
- [ ] MP4 正常播放。
- [ ] 资源释放正确。
- [ ] 原有核心功能正常。
- [ ] Debug 构建成功。
- [ ] 测试结果真实且可复现。

最终目标：

让 Android 直播弹幕生成器在 iQOO Neo10 上获得更高的离线视频渲染效率，同时保持视频质量、弹幕效果和 Android 多设备兼容性。

不要为了追求架构升级而重写已经高效的代码。

以性能数据决定优化方向，以真机结果决定最终方案。