# 媒体验证记录（第三批继续验证）

- 设备：HUAWEI NOH-AN00 / Android 12 / API 31 / NOH-AN00 4.2.0.196
- 方式：真机执行 `Ue07ProjectExportDeviceTest`、`AiClipBatchExportDeviceTest`、`AiClipRecoveryDeviceTest` 生成真实 MP4，拉取后用 `docs/management/release-02/scripts/verify_media.sh` 执行 `ffprobe` + `ffmpeg -v error -xerror -f null -` 全量解码校验。
- 未提交 MP4 原始文件；仅保留脱敏校验文本与夹具元数据。

## 真实导出测试（7 项，OK）

| 测试 | 产物 | 关键结果 |
| --- | --- | --- |
| 合并导出（含重叠/顺序/时长/音轨） | `01-concat-composition-720p30.mp4` | H.264 1280×720@30，285 帧，PTS 单调无重复，音频 PTS 单调，全量解码 OK，0 黑段 |
| 分别导出（手动 + AI 片段，负偏移） | `02-separate-1-m1.mp4` / `02-separate-2-a1.mp4` | 各 45 帧，PTS 单调，全量解码 OK |
| 原片剪辑 1080p / 纯弹幕 720p | `03-source-only-1080p30.mp4` / `04-pure-danmu-720p30.mp4` | 1920×1080 / 1280×720，各 60 帧，纯弹幕无音轨，全量解码 OK |
| 失败后重试（合并） | `08-concat-retry-after-failure-720p30.mp4` | 180 帧，PTS 单调，全量解码 OK |
| 取消清理 | `07-concat-cancel-cleanup.txt` | 取消后不发布、无残留 |

## AI 片段导出（7 项，OK）

- 3 片段串行批量：`960×540@30`，150/150/90 帧，音频 215/215/129 包，PTS 单调，全量解码 OK，0 黑段。
- 部分失败只重试失败片段：首段/第三段 URI 不变，仅失败段重新发布；3 个产物全量解码 OK。
- 强杀恢复（phase1 进程崩溃为预期，phase2 OK）：恢复后已成功首段 URI 不变（无重复发布），未完成段重试成功；3 个产物全量解码 OK。

## 校验文件索引

- `ue07-*.verify.txt`（5 份真实导出校验）
- `aiclip-*.verify.txt`（6 份 AI 片段校验）
- `ai-recovery-*.verify.txt`（3 份强杀恢复产物校验）
- `01-concat-composition-720p30.txt`、`02-separate-batch.txt`、`03-04-variants-report.txt`、`07-concat-cancel-cleanup.txt`、`08-concat-retry-after-failure-720p30.txt`（设备端原始报告）
- `ai-scene-a-metadata.txt`、`ai-scene-b-metadata.txt`、`ai-scene-c-recovery-metadata.txt`（AI 片段设备端脱敏元数据）

## 未执行

- 10 分钟长视频与锁屏/后台冻结超时专项（沿用第二批基线，本批未重复）。
