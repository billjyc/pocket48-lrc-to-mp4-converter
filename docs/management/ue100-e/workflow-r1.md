# R1 普通用户完整工作流验收

## 1. 执行范围与边界

- 真机：HUAWEI NOH-AN00，Android 12（API 31），Debug 构建。
- 本轮使用受控真实媒体夹具（`app/src/androidTest/assets/video/` 等 synth 视频）走生产链路：`DebugExportEntryPoint → ExportRepository → ExportService → Media3ExportEngine → ExportArtifactVerifier → MediaStore 发布`。
- **真实有效直播 ID → 未登录导入 → 下载真实数百 MB 回放 → 导出的连续链路：NOT TESTED**（未获得可公开测试的真实直播 ID 与大文件下载授权，不伪造通过）。已用受控本地 HLS 服务在 R3 验证下载协调/复用/取消逻辑，用真实夹具验证编码/导出/相册链路。

## 2. 本轮真机测试结果

| 测试类 | 用例数 | 结果 | 覆盖 |
|---|---:|---|---|
| `Ue100dR1ExportDeviceTest` | 3 | PASS | 1080p30 合成（正偏移 +500ms、自定义区间、原声）、720p30 纯弹幕（负偏移 -500ms、无音轨）、设备能力查询 `supports720p60=true` 后真实 720p60 合成导出 |
| `Ue07ProjectExportDeviceTest` | 7 | PASS | 720p30 合并、手动/AI 分别导出、1080p30 原片剪辑、720p30 纯弹幕、长素材中尾段合并、非整帧对齐合并 91 帧、取消清理、失败重试 |
| 合计 | 10 | PASS | 覆盖 720p/1080p、30/60 FPS、正/负偏移、完整/自定义区间、纯弹幕/视频合成、原声开/关、Fit/Crop（视频区域导出由 `VideoRegionExportTest` 9/9 覆盖） |

## 3. 导出文件宿主机验证（本轮实际执行）

对真机生成的 11 个 MP4 执行：

```sh
ffprobe -v error -show_entries format=duration,format_name,size:stream=index,codec_type,codec_name,width,height,r_frame_rate,avg_frame_rate,nb_frames,duration,channels,sample_rate -of default=noprint_wrappers=1 <file>
ffmpeg -v error -xerror -i <file> -f null -
```

完整输出见 [media-verification/ffprobe-summary.txt](media-verification/ffprobe-summary.txt) 与 [media-verification/pts-check.txt](media-verification/pts-check.txt)。摘要：

| 文件 | 内容 | 视频 | 音频 | 帧数/时长 | 解码 | PTS 连续性 |
|---|---|---|---|---|---|---|
| `r1-composition-1080p30-positive-offset.mp4` | 1080p30 合成 +500ms 自定义区间 | H.264 1920×1080@30 | AAC 44.1k 2ch | 90 帧 / 3.000s | OK | 单调无重复，步长 33.333/33.334ms |
| `r1-pure-danmu-720p30-negative-offset.mp4` | 720p30 纯弹幕 -500ms | H.264 1280×720@30 | 无音轨 | 60 帧 / 2.000s | OK | 单调无重复 |
| `r1-composition-720p60.mp4` | 720p60 合成 | H.264 1280×720@60 | AAC 44.1k 2ch | 90 帧 / 1.500s | OK | 单调无重复，步长 16.666/16.667ms |
| `01-concat-composition-720p30.mp4` | 4 段合并（非连续/重叠/重排/尾部，手动+AI 混合） | 1280×720@30 | AAC | 285 帧 / 9.500s | OK | 单调无重复 |
| `02-separate-1-m1.mp4` / `02-separate-2-a1.mp4` | 手动/AI 分别导出 | 1280×720@30 | AAC | 各 45 帧 / 1.500s | OK | 单调无重复 |
| `03-source-only-1080p30.mp4` | 原片剪辑 1080p30 | 1920×1080@30 | AAC | 60 帧 / 2.000s | OK | 单调无重复 |
| `04-pure-danmu-720p30.mp4` | 纯弹幕 720p30 | 1280×720@30 | 无音轨 | 60 帧 / 2.000s | OK | 单调无重复 |
| `05-long-video-mid-tail-concat-720p30.mp4` | 30 分钟素材中段+尾部合并 | 1280×720@30 | AAC | 120 帧 / 4.000s | OK | 单调无重复 |
| `06-non-frame-aligned-concat-720p30.mp4` | 非整帧累计取整 3 段 | 1280×720@30 | AAC | 91 帧 / 3.020s | OK | 单调无重复 |
| `08-concat-retry-after-failure-720p30.mp4` | 合并失败后重试成功 | 1280×720@30 | AAC | 180 帧 / 6.000s | OK | 单调无重复 |

- 全部 11 个文件 `ffmpeg -v error -xerror -f null -` 返回 0（DECODE_OK 11 / DECODE_FAIL 0）。
- 全部视频流 PTS 严格单调、无重复帧；30fps 步长 33.333/33.334ms，60fps 步长 16.666/16.667ms。
- 设备端用例内部同时断言了首尾帧标记、弹幕出现时间、音频脉冲/Crop/Fit 映射与相册发布；本轮重新执行 10/10 通过。
- 前序阶段已记录系统相册播放器播放与剪映导入证据（见 `docs/management/ue100-d/screenshots/gallery-system-player-playback.png`、`docs/management/ue100-b/acceptance-report.md`）；本轮未重复做人工系统播放器/剪映二次编辑，标记为未重复验证。

## 4. 完整工作流 R1 对照

| 步骤 | 结果 | 证据 |
|---|---|---|
| 未登录启动 | PASS | 普通路线无需账号；`UnifiedWorkspaceTest`、真机首页未登录可进入创作 |
| 输入直播 ID / 导入留言 | PASS（本地可控注入）；真实直播 ID NOT TESTED | Debug 测试本地地址注入与真实 LRC 解析 JVM/仪器测试；真机导入弹层交互与 IME 走查截图 |
| 调整弹幕样式 / 时间偏移 | PASS | `Ue100eUiEvidenceTest` 样式/剪辑面板；JVM 偏移与时间线用例；R1 导出 ±500ms 通过 |
| 预览 | PASS | 真实 `CommentRenderer` 预览矩阵截图；`UnifiedPlaybackTimelineTest` 6/6 |
| 导出纯弹幕 | PASS | `r1-pure-danmu-720p30-negative-offset.mp4` + `04-pure-danmu` |
| 下载直播回放 | PASS（受控 HLS）；真实网络 NOT TESTED | `SharedReplayDownloadDeviceTest`、`ReplayAssetReuseTest` |
| 设置视频画面（Fit/Crop/拖动/缩放/旋转） | PASS | `VideoRegionGestureTest` 9/9、`VideoRegionEditorOverlayTest` 2/2、`VideoRegionWarningTest` 4/4、`VideoRegionExportTest` 9/9 |
| 保留原声 / 静音 | PASS | 合成导出含 AAC；纯弹幕无音轨；`Ue100dR1ExportDeviceTest` 与 `Ue07ProjectExportDeviceTest` |
| 合成导出 | PASS | 1080p30/720p30/720p60 产物与 ffprobe 表 |
| 相册播放 / 返回项目继续编辑 | PASS（发布与项目恢复）；系统播放器本轮未重测 | `Ue100dR1ExportDeviceTest` MediaStore 发布；`ExportHistoryScreenTest` 5/5；`Ue06EndToEndFlowTest` 保存重开 |
