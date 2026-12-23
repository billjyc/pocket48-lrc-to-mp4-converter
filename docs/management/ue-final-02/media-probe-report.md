# 媒体文件探测报告（任务 G-04）

- 执行日期：2026-12-23（Asia/Shanghai）
- 工具：主机 `ffprobe` / `ffmpeg`
- 设备：`DEVICE-API31-01`（HUAWEI NOH-AN00，API 31）
- 证据：[evidence/real-source-probe.json](evidence/real-source-probe.json)、[evidence/ordinary-export-probe.json](evidence/ordinary-export-probe.json)、[evidence/screenshots/05-ordinary-export-frame-4s.png](evidence/screenshots/05-ordinary-export-frame-4s.png)

## 1. 真实回放源文件（本地素材）

从 aiInt 应用私有目录读取的真实 16 分钟测试回放（匿名资产 `anon-2ca6e662f45bee44`）。

| 项 | 值 |
| --- | --- |
| 文件大小 | 337,432,684 bytes |
| 容器时长 | 964.063000 s |
| 容器码率 | 2,800,088 bps |
| 视频 | H.264（avc），540×960，`r_frame_rate=20/1` |
| 音频 | AAC，44100 Hz，2 ch |
| 轨道数 | 2（1 视频 + 1 音频） |
| 分段信息 | 165/165 分段完成，下载状态 `saved` |

## 2. 真实回放本地导出产物（普通路线完整合成，含原声）

导出设置：完整合成、指定区间 `[00:00:00.000, 00:00:08.000)`、1280×720·30 FPS、保留原声；弹幕样式使用修改后的“暖金奶油”预设。

| 项 | 值 |
| --- | --- |
| MediaStore 文件 | `幕刻_20261223_174251_882_a19b6b4d.mp4`（`Movies/直播弹幕/`） |
| 文件大小 | 4,212,152 bytes |
| 容器时长 | 8.004467 s |
| 容器码率 | 4,209,801 bps |
| 视频 | H.264，1280×720，30/1 fps，240 帧 |
| 音频 | AAC，44100 Hz，2 ch，343 帧 |
| 轨道数 | 2（1 视频 + 1 音频） |
| 完整解码 | `ffmpeg -v error -i <file> -f null -` → exit=0，无错误输出（evidence/ordinary-export-decode.txt） |
| 抽帧 | 0s / 4s / 7.9s 均成功；4s 帧与源视频画面一致，竖屏原视频等比居中于 16:9 背景，无异常裁切 |
| 时长核对 | 预期区间 8.000 s；容器实际 8.004467 s（30fps 帧边界取整 + 音轨尾部，偏差约 4.5 ms，符合既有导出策略） |

说明：弹幕首条时间戳约 7.809 s，处于 0–8 s 区间尾部；抽帧未捕获到完整弹幕滚动（预览与导出界面截图已显示弹幕叠加正常）。不将抽帧结果误判为弹幕缺失。

## 3. 真实 AI 高光片段导出

- **BLOCKED**：本轮真实分析任务未创建、无真实 AI 推荐片段；未生成真实 AI 高光导出产物，未用夹具产物冒充真实结果。
- 夹具高光导出由设备测试 `AiClipExportDeviceTest`(1)、`Ai03CloseoutDeviceTest`(1)、`AiClipBatchExportDeviceTest`(4) 验证（见 `regression-report.md`）。

## 4. 结论

- 真实回放素材规格与本地导出产物经主机 `ffprobe` + 完整解码 + 抽帧验证正确。
- 真实 AI 高光片段导出与多片段合并（基于真实 AI 结果）未完成，受服务端授权门禁阻塞。
