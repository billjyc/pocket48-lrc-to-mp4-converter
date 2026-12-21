# 导出媒体验证记录

- 设备：HUAWEI NOH-AN00，Android 12（API 31）。
- 链路：真实 `DebugExportEntryPoint → ExportRepository → ExportService → Media3 编码 → ExportArtifactVerifier → MediaStore 发布`；AI 关闭验收片段另经 `ProjectExportCoordinator` 批量队列与相册发布。
- 宿主机工具：macOS `ffprobe` / `ffmpeg` 8.1.2；全量解码命令 `ffmpeg -v error -xerror -i <file> -f null -`；同步抽样使用宿主机 ffmpeg 解码 RGB 帧统计与 PCM RMS 峰值分析。
- 证据文件来自本轮真机运行（`Ue07ProjectExportDeviceTest`、`Ue100dR1ExportDeviceTest`、`Ai03CloseoutDeviceTest`）；**未将 MP4 提交仓库**，仅保留文本报告与截图。原始逐文件报告见 [media-verification-report.txt](media-verification-report.txt)。

## 1. 产物参数与完整解码（13 个 MP4）

| 文件 | 视频 | 音频 | 时长 / 帧数 | PTS / 解码 | 关键抽检 |
|---|---|---|---|---|---|
| `ai-closeout-evidence/clip-1.mp4` | H.264 960×540 30 fps | AAC 2ch 44.1 kHz | 4.000 s / 120 帧 | PTS 0–3.967 s，33.33 ms 步长，单调，完整解码 | AI 审核调整后片段，先蓝底后弹幕；时长/比例/音轨符合 |
| `ai-closeout-evidence/clip-2.mp4` | H.264 960×540 30 fps | AAC 2ch 44.1 kHz | 3.800 s / 114 帧 | PTS 0–3.767 s，33.33 ms，单调，完整解码 | AI 红闪片段；抽帧可见弹幕 |
| `ue100-b-export-evidence/01-concat-composition-720p30.mp4` | H.264 1280×720 30 fps | AAC 2ch 44.1 kHz | 9.500 s / 285 帧 | PTS 0–9.467 s，33.33 ms，单调，完整解码 | 四段合并重排/重叠/尾部：红闪与音频脉冲在 1.0 / 4.0 / 9.0 s 同时命中（见下） |
| `02-separate-1-m1.mp4` | H.264 1280×720 30 fps | AAC 2ch 44.1 kHz | 1.500 s / 45 帧 | 单调，完整解码 | 手动尾部片段：0.5 s 红闪 + 音频脉冲命中 |
| `02-separate-2-a1.mp4` | H.264 1280×720 30 fps | AAC 2ch 44.1 kHz | 1.500 s / 45 帧 | 单调，完整解码 | AI 调整片段负偏移：0.5 s 红闪 + 音频脉冲命中 |
| `03-source-only-1080p30.mp4` | H.264 1920×1080 30 fps | AAC 2ch 44.1 kHz | 2.000 s / 60 帧 | 单调，完整解码 | 首帧为源 10 s 红闪（2073600 红像素）；仅原片无弹幕 |
| `04-pure-danmu-720p30.mp4` | H.264 1280×720 30 fps | 无音轨 | 2.000 s / 60 帧 | 单调，完整解码 | 绿幕背景；0.75 s 弹幕可见；无音频轨 |
| `05-long-video-mid-tail-concat-720p30.mp4` | H.264 1280×720 30 fps | AAC 2ch 44.1 kHz | 4.000 s / 120 帧 | 单调，完整解码 | 30 分钟夹具中段+尾部合并 |
| `06-non-frame-aligned-concat-720p30.mp4` | H.264 1280×720 30 fps | AAC 2ch 44.1 kHz | 3.033 s / 91 帧 | PTS 0–3.000 s，33.33 ms，单调，完整解码 | 累计取整 91 帧（非 93）；设备测试断言容器/轨差 ≤150 ms（报告 3.033 s vs 2.982 s，差 51 ms） |
| `08-concat-retry-after-failure-720p30.mp4` | H.264 1280×720 30 fps | AAC 2ch 44.1 kHz | 6.000 s / 180 帧 | 单调，完整解码 | 首次 submit 故障后重试成功单文件 |
| `ue100-d-evidence/r1-composition-1080p30-positive-offset.mp4` | H.264 1920×1080 30 fps | AAC 2ch 44.1 kHz | 3.000 s / 90 帧 | PTS 0–2.967 s，33.33/33.34 ms，无重复/非单调，完整解码 | 区间 [9.5,12.5) s、+500 ms：红闪 0.5 s、弹幕 1.0 s、音频脉冲 0.5 s 命中 |
| `ue100-d-evidence/r1-composition-720p60.mp4` | H.264 1280×720 **60 fps**（r/avg=60/1） | AAC 2ch 44.1 kHz | 1.500 s / 90 帧 | PTS 0–1.483 s，16.67 ms 步长，无重复/非单调，完整解码 | 设备 `supports720p60=true`；首帧红闪、0.5 s 弹幕、0.0 s 音频脉冲命中 |
| `ue100-d-evidence/r1-pure-danmu-720p30-negative-offset.mp4` | H.264 1280×720 30 fps | 无音轨 | 2.000 s / 60 帧 | PTS 0–1.967 s，33.33/33.34 ms，单调，完整解码 | 区间 [0.5,2.5) s、-500 ms：绿幕，0.2 s 无弹幕，0.8 s 弹幕出现 |

## 2. 音画与弹幕同步抽检结果（宿主机 ffmpeg）

| 检查 | 结果 | 实测 |
|---|---|---|
| 1080p30 区间 [9.5,12.5) +500 ms 红闪出现在 0.5 s | PASS | 0.52 s 红像素 2,073,600；0.30 s 红像素 0 |
| 1080p30 +500 ms 弹幕出现在 1.0 s | PASS | 1.10 s 白色文字像素 602；0.52 s 为 0 |
| 1080p30 音频脉冲在 0.5 s | PASS | RMS@0.50 s = 20,982.2；RMS@0.25 s = 0.0 |
| 720p60 帧率与帧数 | PASS | 实测 60.000 fps、90 帧 |
| 720p60 首帧红闪 / 0.5 s 弹幕 / 0.0 s 音频脉冲 | PASS | 红像素 921,600；白像素 1,210；RMS@0.0 s = 18,423.4，@0.40 s = 0.0 |
| 720p30 纯弹幕 -500 ms：0.5 s 出现 | PASS | 0.80 s 白像素 1,364；0.20 s 为 0；绿背景 921,600，无音轨 |
| 合并 720p30 三个标记 1.0 / 4.0 / 9.0 s | PASS | 红像素 911,384 / 921,600 / 907,426；脉冲 RMS 14,075 / 11,487 / 13,111，基线 0.0 |
| 原片 1080p30 起点 10 s 红闪 | PASS | 0.02 s 红像素 2,073,600 |
| 纯弹幕 720p30 0.5 s 弹幕 + 绿幕 + 无音轨 | PASS | 白像素 1,194；绿像素 921,600；轨道仅视频 |
| 分别导出两份 0.5 s 红闪 + 音频脉冲 | PASS | m1 红 914,772 / RMS 17,915；a1 红 917,870 / RMS 20,982；基线 0.0 |

宿主机脚本总体结论：`OVERALL_HOST_VERIFICATION=PASS`。

## 3. 相册/系统播放器验证

- 将 `r1-composition-1080p30-positive-offset.mp4` 推送到 `/sdcard/Movies/UE100D/` 并经媒体扫描登记（MediaStore id 118638）。
- `adb shell am start -a android.intent.action.VIEW -d content://media/external/video/media/118638 -t video/mp4` 后由系统“华为视频” `com.huawei.himovie/...FullscreenActivity` 打开播放，画面中可见 1080p 蓝底视频区域与弹幕；截图保存为 [screenshots/gallery-system-player-playback.png](screenshots/gallery-system-player-playback.png)。
- 验证结束后已通过 MediaStore 删除本轮推送的临时记录与探针产生的合成相册条目；未影响用户既有文件。

## 4. 设备能力与限制

- NOH-AN00 列出的 AVC Surface 编码器均报告 `supports720p60=true`：`OMX.hisi.video.encoder.avc`、`c2.android.avc.encoder`、`OMX.google.h264.encoder`；实测 720p60 导出成功。
- 容器校验中 `frameRateTolerancePolicy=PENDING` 为项目既有策略状态，不表示失败；本轮新增产物实际帧率均严格符合目标（30/1、60/1），PTS 步长 33.33/33.34 ms 或 16.66/16.67 ms。
- 本轮产物均为合成标记夹具（`drift_30s.mp4` / `region_marks.mp4`）与模拟 AI 高光结果，不含真实用户素材；不含音频的纯弹幕文件已确认仅一条视频轨。
