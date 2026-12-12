# Phase 10.2 · Android FFmpeg Remux 技术验证报告

版本 v2（2026-12-11，含勘误）。本文档是**PoC 阶段**的调研与三路线对比记录，不包含生产接入细节；生产接入与专项验收见 [03-production-acceptance.md](03-production-acceptance.md)，选型决策见 [ADR-0010](../../adr/ADR-0010-Use-FFmpeg-For-Replay-Remux.md)。

> **v2 勘误（用户指出，均已核实修正）**
> 1. `joined.ts`（423.2s）FFmpeg 耗时 1.931s，实时倍率是 **219×**，不是 549×。549 是「输出字节 / 耗时」误算得出的数字，不是倍率。
> 2. 「输出文件大小与桌面基线一致」**不能**证明字节级一致。v1 未做哈希校验，该结论已撤回；本轮改用 streamhash（编码后码流）与帧数/时长交叉校验，见 §5。
> 3. `≤264s` 只是当前实测样本的最大通过时长，**不是**经过验证的可靠时长阈值；不得当作产品承诺。
> 4. v1 的「FFmpeg pre.ts / post.ts 未测」属实；本轮已补测，见 §4。v1 §1 中「唯一稳定处理 423s」的表述仅指 423s 这一条样本，不外推到其他时长。
> 5. MediaExtractor+MediaMuxer 在 423s 卡死时的内部根因**尚未定位**，只能说「疑似 native 层阻塞/死锁」，不是已证实的死锁。
> 6. 依赖坐标 `ffmpeg-kit-lts-min-16kb:6.1.4` 中的 `6.1.4` 是 **FFmpegKit 包版本**；该包内置的 **FFmpeg 核心是 n6.1.4**（`Lavc60.31.102` / `Lavf60.16.100`）。两者数字相近但含义不同，不能互相替代说明。

## 1. 结论速览

- **Media3 Transformer transmux** 在真实长回放上不可靠：`pre.ts`（135s）卡在 ~84s；`joined.ts` 卡死；无法正常取消。
- **MediaExtractor + MediaMuxer**（系统 API 无重编码 remux）在 `gap`（30s）、`pre`（135s）、`post`（258s）通过，但 `joined.ts`（423s）卡在 ~98% 处。
- **FFmpeg stream copy** 在全部四段样本上通过，`joined.ts` 耗时 1.9–2.0s（~219×），视频 8,388 帧 / 音频 18,169 帧与 ffprobe 权威口径一致。

## 2. FFmpeg 集成路线调研

| 路线 | 维护状态 | 二进制/AAR | 许可证 | 16KB 页面 | 结论 |
|---|---|---|---|---|---|
| 原版 FFmpegKit（arthenica/ffmpeg-kit） | **已退休**（2026-07 归档） | 有（停止更新） | LGPL 3.0 / GPL | 不支持 | 不得作为生产依赖 |
| FFmpegKitNext（官方续作） | 活跃 | **source only**（需自建 Nix 工具链） | LGPL 3.0 / GPL | 视构建参数 | 需自维护工具链/签名/发布，成本高 |
| JamaisMagic/ffmpeg-kit-16KB（社区 fork） | 个人维护 | Maven Central AAR | LGPL-3.0（`--enable-version3`，无 `--enable-gpl`） | **支持** | PoC 采用；生产接入的风险评估见验收报告 §3 |

- **16KB 页面是硬性要求**：Google Play 自 2027-02-01 起，targetSdk 35+ 的更新必须支持 16KB 页面。项目 targetSdk 37。
- **min 包足够 remux**：stream copy 只需 libavformat 的 demux/mux；不含 x264/x265 等 GPL 编码器。
- PoC 坐标：`io.github.jamaismagic.ffmpeg:ffmpeg-kit-lts-min-16kb:6.1.4`。

## 3. PoC 实现（已进入生产，见验收报告）

- 生产实现：`app/src/main/java/com/pockt48/lrc_to_cc_video/data/replay/ffmpeg/`（`FfmpegEngine` / `FfmpegRemuxCommand` / `FfmpegRemuxer`）+ `data/replay/Mp4Probe.kt`。
- 实验对照实现：`data/replay/NativeMp4Remuxer.kt`（MediaExtractor + MediaMuxer），**不参与生产、不自动兜底**。
- 仪器化测试：`app/src/androidTest/.../experiment/FfmpegRemuxerProductionTest.kt`（生产路径）、`NativeMp4RemuxerTest.kt`（对照）。
- PoC 阶段的 `FfmpegRemuxPocTest.kt`（直接调 `FFmpegKit.execute`）已删除，由生产路径测试取代，避免业务测试散落 FFmpeg 静态调用。

## 4. 真机测试结果

环境：HUAWEI NOH-AN00，Android 12（API 31），arm64-v8a。

> 设备说明：上一轮 PoC 使用 vivo V2463A（Android 17）。本轮该设备未连接，全部测试改在 NOH-AN00 上执行；跨设备结论只作为方向性参考，不混用同一组数字。

样本（样本 B `liveId=1337961670523031552`，73 段，423.2s，拼接 154,888,500 字节，按片段字节边界切分）：

| 样本 | 时长 | Transformer transmux | MediaExtractor+MediaMuxer | FFmpeg stream copy |
|---|---|---|---|---|
| gap.ts | 29.8s | ✅ 通过（上一轮，vivo） | ✅ 2.3s（上一轮，vivo） | ✅ 0.98s（本轮中位） |
| pre.ts | 135.2s | ❌ 卡死 @~84s（上一轮，vivo） | ✅ 10.6s（上一轮，vivo） | ✅ 本轮通过 |
| post.ts | 258.1s | 未测 | ✅ 25.4s（上一轮，vivo） | ✅ 本轮通过 |
| joined.ts / b_full.ts | 423.2s | ❌ 卡死 @~121s（上一轮，vivo） | ❌ 卡死 @~414s（上一轮，vivo） | ✅ 1.9–2.0s（上一轮/本轮一致） |

关键指标（本轮，生产路径，含完整性校验）：

- `gap.ts`：中位 969ms（31×），输出 9,320,553 字节，视频 521 / 音频 1,233 samples。
- `b_full.ts`：中位 6,141ms（68×，其中 FFmpeg 本体约 2s，其余为输出全量 sample 校验），输出 150,125,644 字节，视频 8,388 / 音频 18,169 samples。
- `pre.ts` / `post.ts`：中位 2,395ms（57×）/ 4,338ms（59×），输出 48,394,310 / 92,357,203 字节。
- 非零起点：`gap.ts` 源起始 PTS 129.4s，输出 MP4 从 0 开始，并保留 4s 内容空洞。

完整指标（30/60/97 分钟长回放、CPU、内存、热状态）见 [03-production-acceptance.md](03-production-acceptance.md)。

## 5. 关键技术发现

1. **Transformer 卡死**：worker 停在 native transmux、主线程停在 `cancel()`、CPU 时间停滞。现象可复现，但**内部根因未定位**。
2. **MediaExtractor+MediaMuxer 也会卡**：`joined.ts` 长时间无进展，`wchan=0`、CPU ticks 停滞。`pre`+`post` 分段都能通过，说明与总处理量/总时长相关，而不是某个特定内容位置。**这是疑似 native 阻塞，不是已证实的死锁**；`≤264s` 只是当前样本的最大通过时长。
3. **音频 sample 粒度差异**：MediaExtractor 读 TS 的 AAC 会把多个 frame 合并为一个 sample（`b_full.ts` 源 18,169 帧 → 8,000 量级 sample），FFmpeg 输出的 MP4 每个 AAC frame 独立。对比帧数前必须统一口径。
4. **时长口径**：MediaExtractor 读 TS 的 `KEY_DURATION` 不含内容空洞（样本 B 少 ~3.8s）；FFmpeg 输出 MP4 按墙钟保留空洞。校验阈值必须容忍该差异。
5. **FFmpegKit 统计单位**：`Statistics.getTime()` 是**毫秒**（native 由微秒除以 1000），不是秒。生产代码据此换算微秒；用秒解析会把 30s 当成 29926s（本轮实测发现并修复）。
6. **字节级一致性仍未证实**：不同 FFmpeg 版本/平台封装的 MP4 头、编码器标识、box 顺序都可能不同。生产验收改用「码流哈希 + 轨道/sample 数 + 时长」三重交叉校验，见验收报告 §5。

## 6. 技术选型建议（已采纳）

- **Phase 10.2 生产 remux 引擎：FFmpeg stream copy**（`FfmpegRemuxer`）。命中需求「优先无需重新编码的兼容封装」。
- **MediaExtractor + MediaMuxer 仅保留为实验对照**，不启用自动兜底：它在 423s 上卡死，自动兜底会把「确定性失败」变成「随机卡住」。
- **不采用 Transformer transmux** 作为 remux；`Composition` 与 `Playback` 角色不变。
- **Phase 11.2**：本阶段不实现音频提取；FFmpeg 仅在「需要转码的音频提取」时才应考虑复用。

## 7. 剩余风险

见验收报告 §6（APK 体积、社区 fork 维护、LGPL 合规、长回放、剪映兼容、取消恢复）。

## 8. 交付物

- 调研与三路线对比：本文档。
- 生产接入 + 专项验收：[03-production-acceptance.md](03-production-acceptance.md)。
- 选型决策：[ADR-0010](../../adr/ADR-0010-Use-FFmpeg-For-Replay-Remux.md)。
- 代码：`data/replay/**`、`domain/model/ReplayRemux.kt`、`domain/repository/ReplayRemuxer.kt`、`di/ReplayModule.kt`。

Sources:
- [FFmpegKit（退休公告）](https://arthenica.github.io/ffmpeg-kit/)
- [FFmpegKitNext](https://arthenica.github.io/ffmpeg-kit-next/)
- [JamaisMagic/ffmpeg-kit-16KB](https://github.com/JamaisMagic/ffmpeg-kit-16KB)
- [Android 16KB 页面大小支持](https://developer.android.com/guide/practices/page-sizes)
