# P2-01 真实可播放 HLS 媒体端到端验证

## 1. 测试媒体（FFmpeg 生成，不入库二进制）

生成脚本：`docs/management/d3-04/scripts/generate-real-hls-fixtures.sh`
默认输出目录：`/tmp/pocket48-d3-04-real-hls`（只提交脚本，不提交 MP4/TS 目录）。
运行记录：`docs/management/d3-04/evidence/review-fix-01/real-hls/fixtures-generation.log`。

FFmpeg 命令核心参数（脚本内完整可重放）：
- 视频：`-f lavfi -i testsrc2=size=WxH:rate=30:duration=D`，`libx264 -preset veryfast -profile:v main -pix_fmt yuv420p -g 60 -keyint_min 60 -sc_threshold 0`
- 音频：`-f lavfi -i sine=frequency=F:sample_rate=48000:duration=D`，`-c:a aac -b:a 128k -ar 48000 -ac 2`
- 封装：`-f hls -hls_time T -hls_list_size 0 -hls_playlist_type vod -hls_flags independent_segments`

| 夹具 | 参数 | 分片 | 大小 | 用途 |
| --- | --- | --- | --- | --- |
| `a_720p30_30s` | 1280×720@30fps H.264 + AAC 48kHz/2ch，30s，hls_time=3 | 10 | 6,191,780 B | H01–H14 主链路/预览/导出 |
| `b_1080p30_60s` | 1920×1080@30fps H.264 + AAC 48kHz/2ch，60s，hls_time=4 | 15 | 26,170,540 B | 按需求生成的 60s 1080p 夹具；脚本 ffprobe 记录，未额外跑设备下载 |
| `c_720p30_30s_variant` | 1280×720@30fps，hue=120、880Hz，30s | 10 | 6,190,464 B | H09 同索引同 URL 远端内容变化对照 |
| 每个目录 `info.properties` | 脚本用 `ffprobe` 回填真实首分片参数（宽高/帧率/编码/采样率/分片数/字节） | — | — | 断言与证据 |

## 2. 真实网络与生产链路

- 设备端 `DeviceHlsHttpServer`（真实 `ServerSocket`，本机 127.0.0.1）通过拦截器由生产白名单 `https://idol-vod.48.cn/...` 改写到本地 HTTP；**生产 host/HTTPS 白名单校验未被绕过或放宽**。
- 全链路：真实 FFmpeg m3u8/MPEG-TS → 本地真实 HTTP → 生产 `HlsMediaPlaylist` 解析 → 生产 `ReplaySegmentDownloader`（并发/重试/Range/身份证明）→ 生产 `FfmpegRemuxer`（`ffmpeg -c copy` + `Mp4Probe` 校验）→ 生产 `VideoAssetStore.adopt` 登记 → `ExoVideoPlayer` 真实解码预览 / 真实 `ExportService` + Media3 合成导出。
- 夹具推送到设备应用外部目录 `Android/data/com.pockt48.lrc_to_cc_video.debug/files/d304-real-hls`；输出拉回 `evidence/review-fix-01/real-hls/outputs/` 后由主机校验。

## 3. H01–H14 结果

测试类：
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/replay/RealHlsMediaDeviceTest.kt`（13 项）
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/replay/RealHlsProcessDeathDeviceTest.kt`（H10 两阶段）

| 编号 | 场景 | 结果 | 关键证据/统计 |
| --- | --- | --- | --- |
| H01 | 完整真实 HLS 下载并转封装成功 | PASS | 10 分片各请求 1 次，HTTP 11 次，传输 6,192,211 B；输出 5,939,922 B；H.264/AAC、1280×720@30、900 帧、30.037s；`h01_720p30_30s.mp4` |
| H02 | 下载约 30% 后中断再恢复 | PASS | 真实下载前 3 分片（3 请求，2,061,232 B）后中断为 Interrupted；恢复仅请求剩余 7 片（含播放列表 8 请求，4,130,979 B），3 片零请求复用；输出校验通过 |
| H03 | 下载约 70% 后中断再恢复 | PASS | 真实下载前 7 分片（7 请求，4,550,164 B）；恢复 3 片 + 播放列表 4 请求，1,642,047 B，7 片复用；通过 |
| H04 | 单个分片损坏后仅重下无效片 | PASS | 破坏 2.ts；严格提交被门禁拒绝，显式重新下载只重下 `{2,5,6,7,8,9}`（6 请求，3,714,183 B），复用 `{0,1,3,4}` 零请求；通过 |
| H05 | 单个分片删除后恢复 | PASS | 删除 4.ts；只重下 `{4,5,6,7,8,9}`（6 请求，3,720,575 B），复用 4 片；通过 |
| H06 | 播放列表返回 403 后重新解析 | PASS | 首次失败消息含 403、零分片请求、Journal FAILED；重新解析成功：播放列表 1 次 + 10 分片，6,192,211 B；通过 |
| H07 | 分片 URL 失效后重新解析 | PASS | 旧 token 部分下载（4 片）后，新 token 播放列表来源身份全部变化；全 10 片按 `token=v2` 重下（11 请求，6,192,301 B）；通过 |
| H08 | 分片 URL 查询参数变化 | PASS | 仅索引 2 改为 `token=v2`；恢复只请求 `{2,5,6,7,8,9}`（7 请求，3,714,273 B），2 使用新 token、5 保留旧 token；`{0,1,3,4}` 零请求；通过 |
| H09 | 相同索引但分片媒体内容变化 | PASS（契约边界） | 同 URL 无权威版本头时 6 个已完成分片被复用，仅下载 `{6,7,8,9}`；证明当前契约**不能检测同 URL 内容替换**，需服务端 ETag/版本/签名清单；可检测变化为 URL/查询参数/mediaSequence/分片数量（H07/H08 与既有 A17/A18） |
| H10 | 下载进程真实终止后重启恢复 | PASS | 设备 `adb am force-stop` 真实强杀：stage1 完成 3 片写 ready 标记后被杀；新进程 stage2 restore=Interrupted、resumable；只请求 `{3..9}`（8 请求，4,130,979 B），3 片零请求复用；输出校验通过；日志 `h10-stage1-start.log`/`h10-stage2-resume.log`/`h10-stats.log` |
| H11 | 用户取消后重新提交 | PASS | 真实取消后状态 Cancelled、Journal CANCELLED、保留已确认 3 片、无 joined/output；重提后 3 片复用、仅请求剩余 7 片（8 请求，4,130,979 B）；通过 |
| H12 | 下载完成后重复提交及素材复用 | PASS | 再次 submit：0 次服务启动、0 HTTP 请求、Journal SAVED、复用同一 assetId、version=1、文件内容未改；无重复素材登记 |
| H13 | 下载完成后编辑器真实预览 | PASS | `ExoVideoPlayer` 加载登记素材进入 Ready，duration=30,038,000us，seek 5s 定位 5,000,000us；输出 `h13_editor_preview.mp4` |
| H14 | 使用下载素材完成一次实际视频导出 | PASS | 真实 `DebugExportEntryPoint` → `ExportRepository` → `ExportService` → Media3 合成导出 Saved；输出 `h14_export_composition.mp4` 2,029,574 B、1280×480@30、150 帧、5.013s；清理相册记录/恢复 Journal/引擎 |

## 4. 主机产物验证（ffprobe + ffmpeg 全量解码）

脚本：`verify-real-hls-outputs.sh`；结果：`evidence/review-fix-01/real-hls/host-ffprobe-ffmpeg-verify.log`。

- 14 个 MP4 全部 PASS：容器 MP4、视频 H.264、音频 AAC 48000Hz/2ch、分辨率/帧率/时长/帧数符合预期、音视频时长差 ≤0.2s、`ffmpeg -v error -f null -` 全量解码无错误、视频 DTS 单调无回退。
- 13 个下载/remux/预览产物：1280×720@30、900 帧、30.037s、5,939,922 B（H09 为 5,939,943 B 因部分分片来自 variant）；
- H14 导出产物：1280×480@30、150 帧、5.013s、2,029,574 B。
- 每个文件旁生成 `.verify.txt`（含 ffprobe JSON）；未发现重复素材登记（H12 asset version=1）、未发现意外替换。

## 5. 测试层级区分

- **原有模拟 TS 结构测试**：`ReplayNetworkMatrixDeviceTest`、`ReplayResumeDeviceTest`、`ReplayNetworkRecoveryTest` 仍保留，继续验证 HTTP 错误/Range/身份/复用规则；不代表真实可解码媒体。
- **真实可解码媒体本地 HTTP 测试**：本文件 `RealHlsMediaDeviceTest` + `RealHlsProcessDeathDeviceTest`，使用真实 FFmpeg 生成媒体与真实 remux/adopt/预览/导出，主机 ffprobe/ffmpeg 验证。
- **外部真实回放供应商测试**：**BLOCKED**（无授权真实回放源/外网访问）；不伪装为已通过。

## 6. 复现命令

```sh
# 生成夹具 + 推送 + 构建安装 + H01–H14 + H10 两阶段强杀 + 拉取 + 主机校验
bash docs/management/d3-04/scripts/run-real-hls-device.sh
```
