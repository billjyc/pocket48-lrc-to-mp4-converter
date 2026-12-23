# UE10 真实媒体证据（#108）

- 主机工具：ffmpeg / ffprobe（/opt/homebrew/bin）
- 方法：设备导出 → `adb pull` → `ffprobe` 读流 → `ffmpeg -v error -xerror -i <f> -f null -` 全量解码
- 设备：NOH-AN00 / Android 12（API 31）与 iQOO Neo 10 / Android 17（API 37），构建 `main` @ `2417695`

## 1. 真机 UI 导出（完整合成 + 保留原声）

| 项 | 值 |
| --- | --- |
| 源 | `release02_drift_30s.mp4`（640×360 / 30s / AAC） |
| 设置 | 完整合成 / 全片 / 1920×1080 · 30 FPS / 保留原声 / 直播弹幕 |
| 相册文件 | `Movies/直播弹幕/幕刻_20261223_004915_010_0d3ce19b.mp4`（492,667 B） |
| SHA-256 | `552190c007ec5874146030035c6e020ade78f4bd0dd891ce4c41b275c4a83104` |
| 视频 | h264 1920×1080，30/1，900 帧，30.000s |
| 音频 | aac，29.977s |
| 解码 | `ffmpeg -xerror` exit=0 |

## 2. 生产管线导出矩阵（`Ue07ProjectExportDeviceTest` 7/7）

| 产物 | 规格 | 帧/时长 | 音频 | 解码 |
| --- | --- | --- | --- | --- |
| 01 多片段合并 | 1280×720@30 | 285 / 9.500s | AAC 9.461s | OK |
| 02 分别导出 ×2 | 1280×720@30 | 45 / 1.500s | AAC 1.509s、1.486s | OK |
| 03 1080p 原片 | 1920×1080@30 | 60 / 2.000s | AAC 1.997s | OK |
| 04 纯弹幕 | 1280×720@30 | 60 / 2.000s | **无音轨** | OK |
| 05 长视频中尾段合并 | 1280×720@30 | 120 / 4.000s | AAC 3.958s | OK |
| 06 非帧对齐合并 | 1280×720@30 | 91 / 3.033s | AAC 2.982s | OK |
| 08 失败后重试 | 1280×720@30 | 180 / 6.000s | AAC 5.978s | OK |
| 07 取消清理 | 不发布半成品，临时文件清理（无媒体产物） | — | — | 断言通过 |

## 3. 真实 HLS 端到端（13/13 + H10 两阶段）

- 夹具：ffmpeg 生成 1280×720@30/30s、1920×1080@30/60s、同规格变体，共 33.4 MB，设备内本地 HTTP
- 产物 14 个（含 H10 进程死亡恢复、H11 取消后重提、H13 编辑器预览、H14 用下载素材真实导出）
- 全部 `1280×720@30/1`（H14 导出为 `1280×480@30/1`、150 帧 / 5.013s），`h264/aac`，全量解码 OK
- H10 真实 `am force-stop` 后恢复：`reused=3, redownloaded=7, httpRequests=8`

完整逐项输出：[evidence/realhls-verification.txt](evidence/realhls-verification.txt)、[evidence/media-verification.txt](evidence/media-verification.txt)。

## 4. iQOO Neo 10 真机产物（Android 17 / API 37，Funtouch OS 17.0）

Ue07 7 个方法逐方法运行通过（共 7 个媒体文件 + 取消清理断言），8 个 MP4 拉取到主机后
`ffprobe` + `ffmpeg -v error -xerror -i <f> -f null -` 全量解码均通过：

| 产物 | 规格 | 帧/时长 | 音频 | 解码 |
| --- | --- | --- | --- | --- |
| 01 多片段合并 | 1280×720@30 | 285 / 9.530s | AAC 412 帧 | OK |
| 02 分别导出 ×2 | 1280×720@30 | 45 / 1.509s、45 / 1.500s | AAC 65 / 64 帧 | OK |
| 03 1080p 原片 | 1920×1080@30 | 60 / 2.000s | AAC 86 帧 | OK |
| 04 纯弹幕 | 1280×720@30 | 60 / 2.000s | **无音轨** | OK |
| 05 长视频中尾段合并 | 1280×720@30 | 120 / 4.027s | AAC 175 帧 | OK |
| 06 非帧对齐合并 | 1280×720@30 | 91 / 3.052s | AAC 133 帧 | OK |
| 08 失败后重试 | 1280×720@30 | 180 / 6.047s | AAC 262 帧 | OK |
| 07 取消清理 | 不发布半成品，临时文件清理（无媒体产物） | — | — | 断言通过 |

真实 HLS（`RealHlsMediaDeviceTest` 13/13）：夹具 42 文件推送设备 → 13 个输出文件拉取主机 →
`docs/management/d3-04/scripts/verify-real-hls-outputs.sh` 校验 **13 个通过 / 0 失败**：
- h01–h09、h11、h13、h14_downloaded_asset_only：`1280x720@30/1`、h264 + aac/48000、900 帧、30.037s
- h14_export_composition：`1280x480@30/1`、150 帧、5.013s
- 说明：iQOO 单 instrumentation 批次连续运行导出/下载用例时中途停滞，按方法拆分后全部通过（Issue #173）。

逐项输出：[evidence/vivo-execution.txt](evidence/vivo-execution.txt)。

## 5. 未覆盖

- 剪映实际导入、相册人工播放：**本轮未复跑**（历史人工证据存在），以 ffprobe + 全量解码替代
- 60/120/180 分钟长视频导出：未复测（沿用 RELEASE-02 范围）
- 硬件编解码差异：覆盖 NOH-AN00（Android 12 / API 31）与 iQOO Neo 10（Android 17 / API 37）两种设备
