# 媒体文件探测报告（D-04）

- 执行日期：2026-12-23
- 主机工具：`ffprobe` / `ffmpeg`（`<HOMEBREW_PREFIX>/bin`），方法：`ffprobe` 读取流信息 + `ffmpeg -v error -xerror -i <f> -f null -` 全量解码（exit=0 表示无解码错误）
- 被测构建：`f3ab729` + `ec35868` + `ddd3033`（本地 Debug + AndroidTest APK）
- 素材来源与授权：全部使用仓库 `app/src/androidTest/assets/video/` 下的项目自制合成夹具 `drift_30s.mp4`（640×360 / 30s / H.264+AAC）与 `long_30m.mp4`（项目自生成 30 分钟素材），来源为项目自身测试资产，无第三方版权或用户隐私内容。导出验证后未将大体积视频提交到仓库。
- 产出路径（设备内，仅用于拉取核验）：`/sdcard/Android/data/com.pockt48.lrc_to_cc_video.debug/files/ue100-b-export-evidence/`、`.../ue100-d-evidence/`

## 1. API 36 模拟器（`DEVICE-API36-01`）`Ue07ProjectExportDeviceTest` 7/7

| 产物 | 规格 | 视频帧数/时长 | 音频 | 解码 |
| --- | --- | --- | --- | --- |
| `01-concat-composition-720p30.mp4` | H.264 1280×720@30 | 285 帧 / 9.500s | AAC 9.551s | exit=0 |
| `02-separate-1-m1.mp4` | H.264 1280×720@30 | 45 帧 / 1.500s | AAC 1.509s | exit=0 |
| `02-separate-2-a1.mp4` | H.264 1280×720@30 | 45 帧 / 1.500s | AAC 1.486s | exit=0 |
| `03-source-only-1080p30.mp4` | H.264 1920×1080@30 | 60 帧 / 2.000s | AAC 1.997s | exit=0 |
| `04-pure-danmu-720p30.mp4` | H.264 1280×720@30 | 60 帧 / 2.000s | **无音轨** | exit=0 |
| `05-long-video-mid-tail-concat-720p30.mp4` | H.264 1280×720@30 | 120 帧 / 4.000s | AAC 4.039s | exit=0 |
| `06-non-frame-aligned-concat-720p30.mp4` | H.264 1280×720@30 | 91 帧 / 3.033s | AAC 3.063s | exit=0 |
| `08-concat-retry-after-failure-720p30.mp4` | H.264 1280×720@30 | 180 帧 / 6.000s | AAC 6.050s | exit=0 |

`07` 为取消清理断言（`07-concat-cancel-cleanup.txt`：`tempExistsAfter=false`、`journalUri=''`、`publishedMatches=[]`），无媒体产物，符合“取消后不发布半成品”。

## 2. API 31 真机 NOH-AN00（`DEVICE-API31-01`）`Ue07ProjectExportDeviceTest` 7/7

| 产物 | 规格 | 视频帧数/时长 | 音频 | 解码 |
| --- | --- | --- | --- | --- |
| `01-concat-composition-720p30.mp4` | H.264 1280×720@30 | 285 帧 / 9.500s | AAC 9.461s | exit=0 |
| `02-separate-1-m1.mp4` | H.264 1280×720@30 | 45 帧 / 1.500s | AAC 1.509s | exit=0 |
| `02-separate-2-a1.mp4` | H.264 1280×720@30 | 45 帧 / 1.500s | AAC 1.486s | exit=0 |
| `03-source-only-1080p30.mp4` | H.264 1920×1080@30 | 60 帧 / 2.000s | AAC 1.997s | exit=0 |
| `04-pure-danmu-720p30.mp4` | H.264 1280×720@30 | 60 帧 / 2.000s | **无音轨** | exit=0 |
| `05-long-video-mid-tail-concat-720p30.mp4` | H.264 1280×720@30 | 120 帧 / 4.000s | AAC 3.958s | exit=0 |
| `06-non-frame-aligned-concat-720p30.mp4` | H.264 1280×720@30 | 91 帧 / 3.033s | AAC 2.982s | exit=0 |
| `08-concat-retry-after-failure-720p30.mp4` | H.264 1280×720@30 | 180 帧 / 6.000s | AAC 5.978s | exit=0 |

设备侧元数据（`01-concat-composition-720p30.txt` 摘录）：`sampleCount=285`、`firstPtsUs=0`、`lastPtsUs=9466666`、`averageFps=30.000`、`strictlyIncreasing=true`、`duplicateTimestampCount=0`、`missingFrameCount=0`、`targetDurationUs=9500000`、`actualDurationUs=9500000`；`verification=container+e2e+metadata`。

## 3. API 36 模拟器 `Ue100dR1ExportDeviceTest` 3/3（纯弹幕 / 原声合成 / 自定义规格）

| 产物 | 场景 | 规格 | 帧数/时长 | 音频 | 解码 |
| --- | --- | --- | --- | --- | --- |
| `r1-composition-1080p30-positive-offset.mp4` | 完整合成 + 原声 + 正偏移 + 自定义区间 | H.264 1920×1080@30 | 90 帧 / 3.000s | AAC 2.995s | exit=0 |
| `r1-pure-danmu-720p30-negative-offset.mp4` | 纯弹幕 + 负偏移 + 自定义区间 | H.264 1280×720@30 | 60 帧 / 2.000s | **无音轨** | exit=0 |
| `r1-composition-720p60.mp4` | 720p@60 合成（模拟器编码器支持） | H.264 1280×720@60 | 90 帧 / 1.500s | AAC 1.509s | exit=0 |

设备侧断言补充（报告文本）：1080p30 产物 `flashAt0.5s / danmakuAt1.0s / audioPulseAt0.5s`；纯弹幕 `danmakuAt0.5s`、`hasAudio=null`；720p60 `strictlyIncreasing=true`、`intervalDistribution={16666=30, 16667=59}`。

## 4. 结论

- 本轮共 17 个真实 MP4 产物（API 36 10 个 + API 31 真机 7 个）经主机 `ffprobe` 与 `ffmpeg -xerror` 全量解码全部通过，没有仅凭 UI “导出成功” 判定。
- 分辨率、帧率、帧数与时长与导出规格一致；纯弹幕输出确实无音频轨道；多片段合并顺序与累计帧数正确；取消清理无半成品。
- 设备侧 `ContainerResult` 校验与主机探测结果一致（无重复/非单调 PTS、无缺帧）。
- 既有历史长视频证据（30 分钟合成见 `docs/management/release/`、`ue10-ime-fix` 等）未在本轮重复执行，见 [qa-gap-reconciliation.md](qa-gap-reconciliation.md)。
