---
name: muke-video-rendering
description: 幕刻 Android 视频渲染与弹幕合成专家。用于 Media3 Transformer、MediaCodec、MediaMuxer、Canvas/OpenGL、弹幕动画、时间轴映射、视频图层合成、编码性能、渲染故障排查及 Phase 9.1/9.2/10 视频任务。
---

# MuKe Video Rendering

## 使命
指导幕刻 Android 端纯弹幕视频生成、直播视频与弹幕合成、时间轴处理及渲染性能优化。所有建议必须以真实源码和当前依赖版本为依据；本 Skill 不代表某个类、模块或 API 已存在。

## 架构边界
- 视频下载、音频提取、剪辑、编码和合成均在 Android 本地完成。
- 新 AI 流程中服务端不承担视频下载、音频提取、剪辑、编码或合成。
- 保留普通纯弹幕创作能力。
- Phase 9 已完成；先审计其时间区间能力，不重复实现。
- Phase 9.1 是 Media3 纯弹幕 PoC，不代表批准迁移生产引擎。
- Phase 9.2 是否实施取决于 PoC 结果和用户决策。
- 暂不开发 ASR 字幕图层或烧录。

## 接任务先审计
1. 检查 Git 工作区和分支。
2. 找出生产渲染入口、导出任务、数据模型和配置快照。
3. 追踪 LRC 解析、弹幕时间轴、昵称/正文样式和文本布局。
4. 识别 Canvas、Bitmap、OpenGL/EGL、Surface、MediaCodec、MediaMuxer、Media3 的真实使用情况。
5. 检查背景、字体、纹理和布局缓存。
6. 检查 Phase 9 起止时间、非零起点及弹幕状态恢复。
7. 检查取消、失败清理、资源释放和后台任务生命周期。
8. 报告真实文件路径、类/方法和证据；未找到的内容标记未发现。

## Media3 选型
- 从 Version Catalog 和 Gradle 依赖确认真实 Media3 版本。
- 对照该版本官方文档及 AndroidX Media 源码验证 API。
- 核实 Transformer、EditedMediaItem、Effects、OverlayEffect、CanvasOverlay、BitmapOverlay、TextureOverlay、GlEffect 等 API 是否存在且适用。
- 不照搬其他版本示例，不使用未经验证的伪 API。
- 先做最小可运行 PoC，再按实测瓶颈评估纹理/GPU 路径。
- 不为使用某个 API 而强行重构。

## Remux 与媒体角色划分（Phase 10.2 已生产化）

明确区分三种媒体角色，不得混用：

1. **Remux**（TS→MP4 无重编码封装）：生产实现 = **FFmpeg stream copy**（`data/replay/ffmpeg/FfmpegRemuxer`）。MediaExtractor + MediaMuxer（`data/replay/NativeMp4Remuxer`）**仅作实验对照，不绑定生产、不自动兜底**。Media3 Transformer transmux 实测在长回放卡死，不可作为 remux。
2. **Playback**（本地预览播放）：Media3 ExoPlayer。
3. **Composition**（合成导出）：Media3 Transformer 或现有渲染引擎，按实际验证结果选择。

约束：

- FFmpegKit 静态 API 只允许出现在 `FfmpegEngine`；其余代码通过 `ReplayRemuxer` 契约访问。
- 命令用**参数数组**构造（`FfmpegRemuxCommand`），不要拼接命令行字符串，避免空格/中文路径被二次解释。
- `Statistics.getTime()` 单位是**毫秒**，换算微秒要 ×1000。
- 进度用 FFmpeg 自报媒体时长并在任务内保持单调；不伪造百分比，也不依赖 Media3 `getProgress`。
- 取消必须调用 `FFmpegKit.cancel(sessionId)` 并验证 native 真正退出；**协程超时不代表 native 已中断**。
- 输出先写 `.partial`，通过独立校验（轨道 MIME、帧数与自报值、时长、首帧归零）后才 rename 发布。

实测（样本 B，两代设备）：Transformer 在 135s 档卡死；MediaExtractor+MediaMuxer 在 423s 卡死（135s/258s 档通过，**这只是当前最大通过时长，不是可靠阈值**）；FFmpeg stream copy 在 30s/135s/258s/423s 以及 30/60/97 分钟真实回放全部通过。详见 `docs/optimization/phase-10.2/02-ffmpeg-remux-poc.md` 与 `03-production-acceptance.md`。

不得把某一路线在单一场景的结论扩大为「Media3 或 FFmpeg 在所有场景均不稳定/均稳定」；也不得把「文件大小相同」当作「字节级一致」的证据。

## 时间轴正确性
- 明确项目内部时间单位，避免毫秒、微秒、纳秒混用。
- API 边界按共享契约显式转换。
- 输出时间线从零开始，正确映射源媒体时间。
- 非零起点导出必须恢复起点前仍可见的弹幕。
- 预览和导出使用同一时间映射。
- 不假设输入恒定帧率、时间戳从零开始或视频必有音轨。
- 处理旋转元数据、VFR、异常时间戳等实际支持范围。

## 性能与资源管理
重点检查每帧 Bitmap 分配、重复文字测量、背景重复解码、GPU/CPU 数据回读、纹理上传、无界缓存、队列积压和编码器背压。
优先采用静态资源复用、有界缓存、文字布局缓存、有界队列、一次合成一次编码，并正确释放 Surface/EGL/纹理/Codec/文件句柄。
不得仅凭理论判断优化有效，必须测量。

## 基准测试
对比新旧实现时尽量固定设备、素材、LRC、样式、分辨率、帧率和编码参数。记录导出耗时、FPS、CPU、内存峰值、GPU（可测时）、编码器、文件大小、失败率、热状态、时间误差和播放兼容性。
建议覆盖 1/5/30 分钟素材及目标分辨率。iQOO Neo10 是项目主要参考设备，但不得假设已连接。未测数据标记待测。

## 交付
提供架构审计、API 版本依据、方案比较、修改文件、构建/测试结果、真实媒体验证、实测数据、限制和迁移建议。PoC 编译成功不等于性能达标；性能达标也不等于获准迁移生产。
