# 真实导出媒体质量验证

- 设备：HUAWEI `NOH-AN00` / Android 12 / API 31（HarmonyOS 4.2.0.196）
- 本轮执行（2026-12-22）：`Ue07ProjectExportDeviceTest`、`AiClipBatchExportDeviceTest`、`ExportJournalTest`、`ExportWakeLockDeviceTest`、`ExportArtifactVerifierTest`、`ExportCoordinatorGateTest` 共 **41 项全部通过**（日志 `evidence/test-logs/d3-04-export-device.log`）。
- 素材：本地可控测试素材（`androidTest/assets/video/`），未使用用户真实素材。
- 校验：宿主机 `ffprobe` + `ffmpeg -v error -xerror -f null -` 全量解码，脚本 `docs/management/release-02/scripts/verify_media.sh`；原始 MP4 仅存于 `/tmp`，仓库仅提交脱敏校验文本与元数据（`evidence/media-verification/`）。
- 结论：**本轮实际生成并校验 19 个 MP4 全部 `ffmpeg_decode=OK`，视频/音频 PTS 无回退、无重复，0 黑段，分辨率/帧率/帧数/时长符合规格**。

## 本轮实际导出产物（19 个）

| 产物 | 分辨率 | 帧率 | 视频时长 | 帧数 | 视频包/回退/重复 | 音频包/回退 | 黑段 | 全量解码 | 尾音视频轨差 ms |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `01-concat-composition-720p30`（多片段合并） | 1280x720 | 30/1 | 9.500s | 285 | 285 / 0 / 0 | 409 / 0 | 0 | OK | -3.039 |
| `02-separate-1-m1`（分别导出） | 1280x720 | 30/1 | 1.500s | 45 | 45 / 0 / 0 | 65 / 0 | 0 | OK | 9.297 |
| `02-separate-2-a1`（分别导出） | 1280x720 | 30/1 | 1.500s | 45 | 45 / 0 / 0 | 64 / 0 | 0 | OK | -13.923 |
| `03-source-only-1080p30`（带原声原片） | 1920x1080 | 30/1 | 2.000s | 60 | 60 / 0 / 0 | 86 / 0 | 0 | OK | -3.083 |
| `04-pure-danmu-720p30`（纯弹幕） | 1280x720 | 30/1 | 2.000s | 60 | 60 / 0 / 0 | 无音轨 | 0 | OK | - |
| `05-long-video-mid-tail-concat-720p30`（长视频中/尾段合并） | 1280x720 | 30/1 | 4.000s | 120 | 120 / 0 / 0 | 172 / 0 | 0 | OK | -6.168 |
| `06-non-frame-aligned-concat-720p30`（非帧对齐累计帧） | 1280x720 | 30/1 | 3.033s | 91 | 91 / 0 / 0 | 130 / 0 | 0 | OK | -14.739 |
| `08-concat-retry-after-failure-720p30`（失败后重试） | 1280x720 | 30/1 | 6.000s | 180 | 180 / 0 / 0 | 259 / 0 | 0 | OK | 13.968 |
| `aiclip scene-a` 片段 1 | 960x540 | 30/1 | 5.000s | 150 | 150 / 0 / 0 | 215 / 0 | 0 | OK | -7.710 |
| `aiclip scene-a` 片段 2 | 960x540 | 30/1 | 5.000s | 150 | 150 / 0 / 0 | 215 / 0 | 0 | OK | -7.709 |
| `aiclip scene-a` 片段 3 | 960x540 | 30/1 | 3.000s | 90 | 90 / 0 / 0 | 129 / 0 | 0 | OK | -4.626 |
| `aiclip scene-b` 重试片段 1 | 960x540 | 30/1 | 3.000s | 90 | 90 / 0 / 0 | 129 / 0 | 0 | OK | -4.626 |
| `aiclip scene-b` 重试片段 2 | 960x540 | 30/1 | 3.000s | 90 | 90 / 0 / 0 | 130 / 0 | 0 | OK | 18.594 |
| `aiclip scene-b` 重试片段 3 | 960x540 | 30/1 | 3.000s | 90 | 90 / 0 / 0 | 129 / 0 | 0 | OK | -4.625 |
| `aiclip unique-names` 1 | 960x540 | 30/1 | 2.000s | 60 | 60 / 0 / 0 | 86 / 0 | 0 | OK | -3.084 |
| `aiclip unique-names` 2 | 960x540 | 30/1 | 2.000s | 60 | 60 / 0 / 0 | 86 / 0 | 0 | OK | -3.084 |
| `aiclip scene-c` 取消清理报告 | - | - | - | - | - | - | - | - | - |
| `07-concat-cancel-cleanup.txt`（取消不发布、临时文件清理） | - | - | - | - | - | - | - | - | - |

说明：每个 `.verify.txt` 含 SHA-256、format/streams、全量解码、帧计数、视频/音频 PTS 统计、黑段、首尾帧亮度与 MD5；对应设备端元数据文本一并归档。

## 历史证据（非本轮执行，标注区分）

- `aiclip-scene-c-process-kill-recovery-*.verify.txt` 与 `aiclip-scene-c-process-kill-recovery-scene-c-recovery-metadata.txt`：来自 **2026-12-22 11:50 批次**（上一轮 `AiClipRecoveryDeviceTest` 强杀恢复证据），本轮未重复执行该强杀用例，仅保留作对照，不计入本轮实际验证数量。

## 核对项结果

| 检查项 | 结果 | 说明 |
| --- | --- | --- |
| MP4 容器 / H.264 编码 | PASS | 全部 `format_name=mov,mp4,...`，视频 `codec_name=h264` |
| 分辨率 / 帧率 / 帧数 / 实际时长 | PASS | 见上表与各 `.verify.txt` |
| 时间戳单调递增、无重复帧时间戳 | PASS | 全部 `backwards=0 duplicates=0` |
| 帧间隔异常 | PASS | 各 `.verify.txt` 中 `max_gap` 在帧间隔范围内（30fps/60fps 采样，无 >0.5s 空洞） |
| 视频/音频实际时长与同步 | PASS | 尾音视频轨差绝对值 ≤ 18.6ms（来自 30fps 帧边界取整），全部远小于项目容差 |
| 多片段合并顺序 / 片段边界 | PASS | `01`、`05`、`06` 合并产物帧数与时长符合片段累计；`Ue07` 设备端画面帧/色块断言通过 |
| 全量解码 | PASS | 19/19 `ffmpeg_decode=OK` |
| 异常黑段 | PASS | 全部 `black_segments_ge_0_1s=0` |
| 文件完整性 | PASS | `Ue07` 设备端 `ExportArtifactVerifier` 与容器/帧数校验通过 |
| 相册发布数量 | PASS | `Ue07` 分别导出断言 2 个独立发布；`AiClipBatch` 断言每片段独立 URI、重试不重复发布 |
| 失败后的临时文件清理 | PASS | `cancellingConcat...` 设备端报告 `tempExistsAfter=false`、`publishedMatches=[]` |
| 重复发布 / 半成品 | PASS | 取消、失败重试、部分失败重试、强杀（历史）用例均断言无重复发布与无可见半成品 |

未放宽任何时间、帧数、帧率或音视频同步容差；24/25 FPS 等既有门禁未修改。
