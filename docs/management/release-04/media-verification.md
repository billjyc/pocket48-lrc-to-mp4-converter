# RELEASE-04 真实媒体质量验证

- 验证日期：2026-12-22
- 设备：OPPO PGFM10 / Android 16 / API 36（MTK 平台，编码器 `c2.mtk.avc.encoder`）
- 宿主机工具：`/opt/homebrew/bin/ffmpeg`、`/opt/homebrew/bin/ffprobe`
- 脚本：`docs/management/release-02/scripts/verify_media.sh`（未改动验证阈值与门禁）
- 结论：**PASS**（本轮 4 个代表产物全部 FFmpeg 全量解码通过、帧数精确、PTS 单调、无重复/异常间隔、无黑段；AI 片段导出产物另经设备端逐帧像素/弹幕时间验证与 4 项批量设备用例通过）。

## 1. 本轮实际生成的产物与验证结果

| 产物（设备内拷贝，未入库） | 模式 | 规格 | 耗时（设备内导出） | 体积 | 帧数/时长 | 解码 | PTS 单调 | 重复/异常间隔 | 黑段 ≥0.1s | 音频 |
| --- | --- | --- | ---: | ---: | --- | --- | --- | --- | --- | --- |
| `30s720p30_front.mp4` | 纯弹幕（前台） | H.264 1280×720@30 | 9.164s | 2,247,805 B | 900 帧 / 30.000s | OK | backwards=0 | duplicates=0 / max_gap=0 | 0 | 无（符合纯弹幕契约） |
| `3m1080p30_composition_audio.mp4` | 完整合成 + 原声 | H.264 1920×1080@30 + AAC | 58.128s | 35,868,227 B | 5400 帧 / 180.001s | OK | 视频/音频 backwards=0 | duplicates=0 / max_gap=0 | 0 | AAC，7752 包，首尾 0.0004–179.978s，与视频尾部差 ≤ 2.3ms |
| `10m1080p30_foreground.mp4` | 纯弹幕（前台） | H.264 1920×1080@30 | 186.457s | 128,475,690 B | 18000 帧 / 599.9999s | OK | backwards=0 | duplicates=0 / max_gap=0 | 0 | 无 |
| `30m720p30_foreground.mp4` | 纯弹幕（前台） | H.264 1280×720@30 | 544.293s | 190,331,007 B | 54000 帧 / 1799.9999s | OK | backwards=0 | duplicates=0 / max_gap=0 | 0 | 无 |

- 验证文本：`evidence/media/*.verify.txt`。
- 另：`30s720p30_front` 产物字节 2,247,805、SHA-256 `9931f211...`；`3m` SHA-256 `d5925382...`；`10m` SHA-256 `3d2c3b74...`；`30m` SHA-256 `c8042c4b...`（完整值见各 `.verify.txt` 与 `evidence/performance/*.txt`）。
- 全部 4 个产物为 MP4 容器（`format_name=mov,mp4,m4a,3gp,3g2,mj2`），`stts/stss` 为标准恒定帧率 30fps（timebase 1/90000，delta 3000），关键帧间隔 1s。

## 2. AI 片段批量导出产物（设备端逐帧验证）

- `AiClipBatchExportDeviceTest`（OPPO 4/4 OK，28.027s）：
  - 3 个片段按顺序串行（最大并发 Running=1），全部成功，文件名唯一、导出任务 ID 唯一、相册记录数各 1；导出后测试清理已发布文件。
  - 每段产物 H.264 960×540 + AAC，时长 5s/5s/3s（与期望容差内），`getFrameAtTime` 元数据校验通过。
  - 逐帧像素/弹幕时间断言（改为随包 FFmpegKit 精确抽帧后）：首帧蓝底上下文；源红闪映射到输出 1033/2033/2533ms；弹幕在 2.0s 后出现且偏移只应用一次；均在 OPPO 通过。
  - 设备端导出副本经宿主机 ffmpeg 抽查（第一段）：`red frame 30 t=1.000s` 至 `frame 32 t=1.067s`，与源夹具 10.000–10.067s 红闪精确对应；弹幕像素在 2.2s 起出现。
- `Ai03CloseoutDeviceTest`（OPPO 1/1 OK，9.825s）：两个 AI 片段（真实 ViewModel→导出队列→ExportService→Media3→产物校验→相册发布）编辑后范围映射、红闪 233ms、弹幕偏移单次应用、音视频首尾偏差 ≤150ms/≤200ms 全部通过。
- 导出/日志/校验/门禁批次 41/41 OK（含 `ExportArtifactVerifierTest` 9 项、`Ue07ProjectExportDeviceTest` 7 项、`ExportJournalTest` 9 项、`ExportCoordinatorGateTest` 11 项、`ExportWakeLockDeviceTest` 1 项）。

## 3. 音频契约与门禁核对

| 项 | 结果 |
| --- | --- |
| 纯弹幕无音频 | PASS（30s/10m/30m 仅 `video/avc` 轨） |
| 原声合成保留音频 | PASS（3m 1080p30 AAC 48k 立体声，7752 包连续无回退，尾部漂移 ≤2.3ms） |
| 多片段合并/拼接边界 | PASS（`Ue07ProjectExportDeviceTest`/`ExportClipTest` 设备端合并与分别导出；历史 `media-verification` 记录片段顺序与边界；本轮未重复宿主机检查每个合并产物） |
| VerifiedOutputRegistry / ExportArtifactVerifier / 帧率与时间容差 / 24-25 FPS 门禁 | 未降低、未弱化；相关 JVM 1139 项与设备端 41 项通过 |
| 相册发布数量 | 每个产物唯一（导出批次与 AI 批次断言）；取消/失败不发布 |
| 异常黑段/冻帧 | 4 个代表产物 `black_segments_ge_0_1s=0`；帧间隔恒定 33.333ms |

## 4. 未验证

- 未对 30m 合成（原声）与 60/120/180 分钟产物做完整真机编码与 ffmpeg 全量解码（未生成）。
- 未在剪映/系统播放器做人工回放（见 `third-party-compatibility.md`）。
- `ColorOS Android 16 MediaMetadataRetriever.getFrameAtTime` 的设备 ROM 行为差异见 `defect-register.md` DEF-R04-01；不影响导出的实际时间戳与解码结果（已用宿主机 ffmpeg 与 FFmpegKit 双重复核）。
