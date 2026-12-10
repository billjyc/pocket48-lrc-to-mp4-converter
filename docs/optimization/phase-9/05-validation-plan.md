# 设计阶段验证与实施后验收

设计评审采用 Phase 8.1 的 42 项 JVM 和 17 项 Android 仪器化结果作为基线。实施后的构建、导出样片和设备结果见[实装与验收](06-implementation-and-evidence.md)。

## 实施后采集

- 从仓库根运行 `./gradlew :app:testDebugUnitTest :app:assembleDebug`、`./gradlew :app:lintDebug` 及可用设备的 `./gradlew :app:connectedDebugAndroidTest`。
- 同机以 iQOO Neo10 优先，固定样本、画布、帧率、样式和背景，分别导出完整片段、非零起点的 1／5 分钟片段，并增加相同时长、靠近开始／中段／尾部的对照。每档至少三次，记录首帧、编码至封装、相册保存耗时、实际 FPS、峰值 PSS、帧数、时长、编码器和热状态。各片段的工作量用实际帧数和画面复杂度解释。
- 通过 FFprobe 或 MediaExtractor 验证首帧 PTS 为 0，PTS 单调、帧数及容器时长符合映射，视频 H.264 单轨且无音频。采集首帧与末帧；对齐源采样网格的案例对照完整视频，非对齐案例对照同时刻的原 Canvas。Blink 评审画面不用于渲染验证。
- 对照四种背景、B/I/U、图片选区、同一时间戳、无留言区间、最后一条、负偏移、暂停及 Seek、草稿恢复、后台取消和失败清理。真机检查剪映导入及可播放，单独记录局限。

[时间映射](02-time-mapping.md) · [修改清单](04-implementation-plan.md)

## 设计阶段结果

- Chrome 渲染七张 412 × 950 CSS px 评审图。检查双端选择、将当前位置设为端点、非法结束值、毫秒输入、终点跟随、片段 Seek、上下文开关、恢复完整区间和导出确认。
- 检查 360 px／1.3 倍与 393 px／2 倍字体下的时间面板宽度及端点触控高度。Native Compose 的 TalkBack、IME、触控及适配仍纳入后续验收。
- 用独立脚本在 30 FPS 验证 100,004 个时长输入的取整及反查帧边界，含 1.001 秒、5 分 30 秒及 4 小时以上的自动片尾边界。此项验证只覆盖公式。
