# 媒体验证报告说明

本目录为 UE100-E 本轮真机导出产物的宿主机验证结果（不提交 MP4 大文件）：

- `ffprobe-summary.txt`：对 11 个真机导出 MP4 的 `ffprobe` 轨道/编码/分辨率/FPS/时长/帧数输出与 `ffmpeg -v error -xerror -f null -` 全量解码结果（DECODE_OK 11 / DECODE_FAIL 0）。
- `pts-check.txt`：视频流逐包 PTS/DTS 连续性检查：全部单调递增、无重复帧，30fps 步长 33.333/33.334ms、60fps 步长 16.666/16.667ms。
- `r1-*.txt`、`*-composition*.txt`、`*-separate*.txt`、`*-source-only*.txt`、`*-pure-danmu*.txt`、`*-concat*.txt`：真机用例内部断言的首尾帧、标记同步、文件名/UTC/取消清理等证据文本。

真机：HUAWEI NOH-AN00 / Android 12（API 31）；测试类：`Ue100dR1ExportDeviceTest` 3/3、`Ue07ProjectExportDeviceTest` 7/7。
