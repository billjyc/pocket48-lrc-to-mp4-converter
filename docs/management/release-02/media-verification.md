# 导出媒体质量验证报告

- 验证环境：macOS 宿主机 `ffmpeg 8.1` / `ffprobe 8.1`；脚本 [scripts/verify_media.sh](scripts/verify_media.sh)。
- 原始验证输出目录：[media-verification/](media-verification/)。所有 MP4 由 HUAWEI NOH-AN00 / Android 12 / API 31 上的 Debug 生产链路（ExportService + Media3 + `OMX.hisi.video.encoder.avc`）真实导出；媒体大文件不提交仓库，仓库保留脱敏文本摘要与抽样证据。
- 未修改既有帧率容差、容器校验与 `ExportArtifactVerifier` 门槛（`PENDING` 容差策略保持原样）；`ffmpeg -v error -xerror -i input -f null -` 对每个文件执行完整解码。

## 1. 验证汇总

| 文件 / 场景 | 容器/编码 | 分辨率@FPS | 视频轨 | 音频轨 | 音视频尾部轨长差 | 完整解码 | 黑帧≥0.1s | 首/尾帧 YAVG | 首/尾帧 MD5 不同 |
|---|---|---|---|---:|---:|---|---:|---|---|
| `30s720p30_front` 纯弹幕 | MP4 / H.264 High yuv420p | 1280×720@30 | 900 帧 / 30.000s | 无音轨 | — | OK | 0 | 172 / 169.783 | 是 |
| `3m1080p30_composition_audio` 合成+原声 | MP4 / H.264 + AAC LC 44.1k 双声道 | 1920×1080@30 | 5,400 帧 / 180.000s | 7,752 包 / 180.001s | **+1.100ms** | OK | 0 | 131.307 / 131.341 | 是 |
| `10m1080p30_composition_audio` 合成+原声 | 同上 | 1920×1080@30 | 18,000 帧 / 600.000s | 25,840 包 / 600.004s | **+3.651ms** | OK | 0 | 131.307 / 131.402 | 是 |
| `10m1080p30_foreground` 纯弹幕 | MP4 / H.264 High | 1920×1080@30 | 18,000 帧 / 600.000s | 无音轨 | — | OK | 0 | 172 / 169.628 | 是 |
| `10m1080p60_foreground` 纯弹幕 | MP4 / H.264 High | 1920×1080@60 | 36,000 帧 / 600.000s | 无音轨 | — | OK | 0 | 172 / 169.625 | 是 |
| `30m720p30_foreground` 纯弹幕 | MP4 / H.264 High | 1280×720@30 | 54,000 帧 / 1800.000s | 无音轨 | — | OK | 0 | 172 / 169.628 | 是 |
| `30m1080p30_foreground` 纯弹幕 | MP4 / H.264 High yuv420p | 1920×1080@30 | 54,000 帧 / 1800.000s | 无音轨 | — | OK | 0 | 172 / 169.604 | 是 |
| `01-concat-composition-720p30` 4 段合并 | MP4 / H.264 + AAC | 1280×720@30 | 285 帧 / 9.500s | 409 包 / 9.461s | **-3.039ms** | OK | 0 | 33.578 / 63.656 | 是 |
| `02-separate-1-m1` 分别导出-手动片段 | MP4 / H.264 + AAC | 1280×720@30 | 45 帧 / 1.500s | 65 包 / 1.509s | +9.297ms | OK | 0 | 32.554 / 33.061 | 是 |
| `02-separate-2-a1` 分别导出-AI 负偏移片段 | MP4 / H.264 + AAC | 1280×720@30 | 45 帧 / 1.500s | 64 包 / 1.486s | -13.923ms | OK | 0 | 32.000 / 32.554 | 是 |
| `06-non-frame-aligned-concat-720p30` 非整帧合并 | MP4 / H.264 + AAC | 1280×720@30 | 91 帧 / 3.033s | 130 包 / 2.982s | -14.739ms | OK | 0 | 32.000 / 32.000* | 否* |

\* `06` 两帧采样均为纯蓝背景占位帧（该产物仅 3.03s，未落在闪帧/弹幕时刻），时间戳与帧数由容器/解码断言覆盖；其余文件首尾帧画面签名不同，无静帧。

关键点：

- **时间戳单调性**：所有文件视频包 `backwards=0`、`duplicates=0`、`max_gap=0.000000`；视频 PTS 从 0 开始，末帧 PTS 等于 `(帧数-1)/fps`。有音轨文件音频包 `backwards=0`、`max_gap=0.000000`。
- **帧数与帧率**：`nb_read_frames` 与 `nb_frames` 完全一致（900 / 5,400 / 18,000 / 36,000 / 54,000 / …），平均帧率 30 或 60fps；30m 720p 与 10m 1080p 的 `avg_frame_rate=810000000/26999999≈30.0000007` 来自百万分之一级 PTS 舍入，与既有容器容差一致。
- **长视频尾部漂移**：30m 720p 与 30m 1080p30 无音轨视频轨 span 均为 1799.999933s、末帧 PTS 1799.9666s，无尾部丢帧/截断；10m 1080p30 合成音频静态轨长差 +3.651ms（占 600s 的 0.0006%），10m 1080p60 视频 600.000s 完整 36,000 帧。
- **黑帧/异常静帧**：使用 `blackdetect=d=0.1:pix_th=0.05`（真实纯黑 Y≈16 仍可检出；避免把 BT.709 纯蓝背景 Y≈32 误判为黑帧），所有产物 `black_segments_ge_0_1s=0`；首尾帧 YAVG 与 MD5 复核无异常静帧。
- **音频连续性与音画同步（合成原声）**：`3m`/`10m` 合成音频源夹具参考音位于源视频 0/150/300/450/600s；输出区间 60s–240s 参考音位于输出 ~90.026s，600s 区间（60s–660s）参考音位于 90.026 / 240.026 / 390.026 / 540.026s，与 `源时间-60s` 偏差 ≤26ms（小于一帧 AAC 21.3ms + 容器起始 0.4ms），无丢失/错位；`silencedetect` 与 `volumedetect` 输出见 [media-verification/composition-audio-continuity.txt](media-verification/composition-audio-continuity.txt)（最大音量 -6.1dB，音轨连续无解码错误）。
- **弹幕偏移与画面变化**：30s 纯弹幕多时间点抽样 YAVG 由 172 → 169.784、逐点 MD5 全部不同（[30s720p30_front.danmu-samples.txt](media-verification/30s720p30_front.danmu-samples.txt)），说明弹幕随时间正确进入/移动而非静帧；纯弹幕与合成弹幕时间轴/偏移规则由 JVM 测试（`ProjectExportPlannerTest`、`ExportModeTest`、`VideoStyle` 时间线测试）与设备 `Ue07ProjectExportDeviceTest` 断言（组合/负偏移只应用一次）覆盖。
- **多片段顺序与边界**：`01-concat` 覆盖 `[19,22)→[9,12)→[11,13) 重叠→[28.5,30) 尾部`，设备容器断言 `expectedFrameCount=285`、`actual=285`、`lastPtsUs=9466666`、`targetDurationUs=9500000` 精确匹配；`06` 验证非整帧对齐累计 91 帧、音视频轨差 14.7ms ≤ 既有 150ms 容差；分别导出两文件 PTS/时长各自独立且文件名唯一。宿主机 ffprobe 复核与历史 `docs/management/ue100-b/evidence/media/ffprobe-verification.txt` 的片段顺序/红闪/边界逐帧结论一致。
- **静音合成**：`ExportArtifactVerifierTest#compositionArtifactPassesFullVerification`（本轮设备 PASS）以 `videoKeepAudio=false` 导出 2s 720p30 合成，60 帧容器/时间戳/全解码通过，无音轨。

## 2. 复现命令

```sh
# 单文件验证（输出脱敏文本摘要）
bash docs/management/release-02/scripts/verify_media.sh <input.mp4> docs/management/release-02/media-verification <name>

# 完整解码（脚本内部同样执行）
ffmpeg -v error -xerror -i <input.mp4> -f null -
```

## 3. 30 分钟 1080p30 媒体验证

- 文件：`30m1080p30_foreground.mp4`，247,652,720 B（236.2 MiB），SHA-256 `566b7d5e0c67f2c1bf911a324b35c86f878741ce0d7406e811479ba005a6fb18`。
- 格式：MP4（`mov,mp4,m4a,3gp,3g2,mj2`），H.264 High yuv420p，1920×1080，`r_frame_rate=30/1`，`avg_frame_rate=810000000/26999999≈30.0000007`，容器/视频轨时长 1799.999933s，码率约 1.10 Mbps，无音轨。
- 帧数与解码：`nb_frames=54000`、`nb_read_frames=54000`；`ffmpeg -v error -xerror -f null -` → `ffmpeg_decode=OK`。
- 时间戳：视频包 54,000，首帧 PTS 0.000000s，末帧 PTS 1799.966600s，`backwards=0`、`duplicates=0`、`max_gap=0.000000`；尾部无丢帧/漂移（末帧 + 1/30s = 1799.999933s 精确等于容器时长）。
- 画面：`black_segments_ge_0_1s=0`；首帧 YAVG=172 / 末帧 YAVG=169.604；首帧 MD5 `ab758b392f7efea1606bff8a2cd2bf00` 与末帧 MD5 `387327670d31575d7a34b33c16359e7a` 不同，无异常静帧。
- 原始摘要：[media-verification/30m1080p30_foreground.verify.txt](media-verification/30m1080p30_foreground.verify.txt)。

## 4. 验证边界

- 宿主机逐帧像素级弹幕文字比对不在本脚本范围（依赖 OCR）；弹幕时间偏移由领域单测与设备测试的渲染时刻/像素检测断言覆盖，本报告补充抽样帧变化证据。
- 不同 GPU/编码器可能产生不同码率与压缩噪声，但容器/时间戳/帧数/解码门槛一致；本轮未放宽任何既有验收门槛。
- 大体积 MP4 证据保留在隔离测试设备与本地 `/tmp/release02-media`，未提交仓库；本报告中的 SHA-256 可用于复核原文件。
