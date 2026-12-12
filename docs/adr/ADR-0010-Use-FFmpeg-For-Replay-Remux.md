# ADR-0010：回放 remux 采用 FFmpeg Stream Copy

- 状态：已采纳（2026-12-11）
- 决策范围：Phase 10.2 的「本地 MPEG-TS → 可 seek MP4」封装环节
- 相关：`docs/optimization/phase-10.2/01-design.md`、`02-ffmpeg-remux-poc.md`、`03-production-acceptance.md`

## 1. 背景

口袋48 回放的 `playStreamPath` 是单码率 HLS media playlist，分片为 MPEG-TS（H.264 + AAC），
下载拼接后得到 `joined.ts`。Android 端需要把它变成**可 seek 的标准 MP4** 才能进入素材库、
预览（10.3）与合成导出（10.4）。

硬约束：

- 不做重新编码（画质/音频质量原样保留、耗时可接受、不在手机做转码）。
- 音画同步、非零起点、内容空洞必须保持原样；不得归一化或压实时间戳。
- 只能在手机本地完成，服务器不参与视频处理。
- 输出必须能被 MediaExtractor、ExoPlayer、剪映读取。

## 2. 备选方案与实测

同一素材（样本 B，423.2s / 154,888,500 字节，含一处约 4s 内容空洞）、同一真机环境实测：

| 方案 | 结果 | 结论 |
|---|---|---|
| Media3 Transformer transmux | `pre.ts`（135s）卡在 ~84s、`joined.ts` 卡死，且取消无效 | 不可用于 remux |
| MediaExtractor + MediaMuxer | `gap`(30s)/`pre`(135s)/`post`(258s) 通过；`joined`(423s) 卡在 ~98% | 不可作为生产主路线 |
| FFmpeg stream copy | 全部样本通过，423.2s 约 1.9s（~219×），帧数与 ffprobe 权威口径一致 | **采纳** |

说明与限制：

- Transformer 与 MediaExtractor 的两处卡死只观察到现象（CPU 时间停滞、无进展），**根因未定位**，
  不得表述为「已证实的死锁」。
- `≤264s` 是 MediaExtractor 路线当前实测的最大通过时长，不是验证过的可靠阈值。
- 321 段/423s 之外的长回放（30/60/97 分钟）已在生产实现上补测，180 分钟无真实样本。

## 3. 决策

1. **Phase 10.2 生产 remux = FFmpeg stream copy**，实现为 `FfmpegRemuxer`，
   命令由 `FfmpegRemuxCommand` 用参数数组构造：`-map 0:v:0 -map 0:a:0? -c copy -movflags +faststart`。
2. **不启用自动兜底**。MediaExtractor+MediaMuxer 保留为实验对照实现（`NativeMp4Remuxer`），
   不参与生产绑定。理由：兜底会把「确定性失败」变成「随机卡住」，且两者失败模式不同，
   自动切换无法保证不产生两份半成品。
3. **角色划分固定**：Remux = FFmpeg；Playback = Media3 ExoPlayer；Composition = Media3 Transformer
   或现有渲染引擎。三者互不替代。
4. 依赖坐标：`io.github.jamaismagic.ffmpeg:ffmpeg-kit-lts-min-16kb:6.1.4`
   （FFmpeg 核心 n6.1.4、NDK r27d、LGPL-3.0、min 包、16KB 页对齐）。
5. FFmpegKit 静态 API 只允许出现在 `FfmpegEngine` 中，其余代码通过 `ReplayRemuxer` 契约访问。

## 4. 后果

正面：

- 长回放 remux 从「不确定能否完成」变成「秒级完成」，且不触碰像素。
- 输出音视频帧粒度精确，时长与源墙钟一致。
- 16KB 页面与 2027 年 Play 政策要求对齐。

负面与风险：

- **APK 体积**：release 包 arm64+armv7 的 FFmpeg .so 合计 28,560,356 字节（未压缩存储）；
  完整四 ABI 的 debug 包为 61,241,664 字节。已通过 release ABI 过滤只保留 arm ABIs 控制体积。
- **维护依赖个人**：上游 FFmpegKit 已退休，当前使用个人维护 fork；安全更新不可预期。
- **LGPL-3.0 合规**：以动态库形式随 APK 分发，需要保留许可证、提供源码获取方式，
  并保证库可被替换（不得静态链接或混淆到不可替换）。
- **端到端耗时增加**：输出全量 sample 校验会额外读一遍文件（2.1GB 输入约 +40–60s），
  换取「不发布未通过校验的 MP4」。

## 5. 替换策略

- 所有 FFmpeg 调用集中在 `FfmpegEngine`（约 200 行）。替换发行版只需改这一处与依赖坐标。
- `ReplayRemuxer` 契约只描述「无重编码封装」，不暴露 FFmpeg 概念；换成 FFmpegKitNext
  自建包、或其他 muxer 时上层（下载/登记/UI）无需改动。
- 若未来出现更可靠的原生方案，保留 `ReplayRemuxer` 契约即可并行灰度，`engineName` 用于区分任务记录。

## 6. 尚未验证

- 180 分钟真实回放（无样本，仅样本 A 97 分钟）。
- 剪映导入兼容性（未在剪映实际导入验证）。
- FFmpeg 在异常输入（截断/损坏/无音轨）下的所有错误码映射。
- 社区 fork 的长期 CVE 响应能力；LGPL 合规文本的最终法务确认。
- 16KB 设备实机运行（当前设备为 4KB 页，仅验证了 ELF/APK 对齐与构建产物）。
