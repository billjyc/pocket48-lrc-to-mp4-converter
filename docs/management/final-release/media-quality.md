# Gate 04：真实媒体质量与独立复验

- 审计基线：Android `main` `3247cb4`
- 独立复验证据：[evidence/media/media-reverify.txt](evidence/media/media-reverify.txt)（本次审计对 6 个代表产物重新执行 `ffprobe -count_frames`、`ffmpeg -nostdin -v error -xerror -f null -`、packet PTS 单调/重复检查）
- 历史/专项证据：RELEASE-01（NOH 性能矩阵与 30 分钟媒体）、RELEASE-04（OPPO 四类长视频 verify 文本）、RELEASE-06（临时测试签名 Release 6s 导出与校验）、D3-04（19 个真实 MP4 + Review Fix 01 14 个真实 HLS MP4）。

## 1. 本次独立复验结果（2026-12-22）

| 产物（来源/构建） | 大小 | 视频 | 音频 | 帧数/时长 | 全量解码 | PTS 检查 |
| --- | ---: | --- | --- | --- | --- | --- |
| `幕刻_20261222_194831_964_5b33206e.mp4`（**RELEASE-06 临时测试签名 Release**；当前生产代码同源，非正式） | 7,115,641 B | H.264 Constrained Baseline 1920×1080 yuv420p 30fps | AAC 48kHz 2ch 5.9947s | 180 帧 / 6.000s | exit 0，stderr 空 | video 180 pkts 0.000–5.9667（backwards=0, dup=0）；audio 282 pkts -0.0213–5.9733（backwards=0, dup=0） |
| `export-puredanmu-sample.mp4`（RELEASE-01 Debug 纯弹幕，sample.lrc） | 782,062 B | H.264 High 1920×1080 30fps | 无音轨（符合纯弹幕） | 750 帧 / 25.000s | exit 0 | 0–24.9667，backwards=0 dup=0 |
| `export-composition-5s.mp4`（RELEASE-01 Debug 原声合成） | 4,057,579 B | H.264 High 1920×1080 30fps | AAC 44.1kHz 2ch 5.016s | 150 帧 / 5.000s | exit 0 | video 0–4.9667；audio -0.0225–4.9930；backwards/dup=0 |
| `01-concat-composition-720p30.mp4`（UE100-B Debug 多片段合并） | 936,953 B | H.264 High 1280×720 30fps | AAC 44.1kHz 2ch 9.550s | 285 帧 / 9.500s | exit 0 | video 0–9.4667；audio -0.0363–9.5273；backwards/dup=0 |
| `04-pure-danmu-720p30.mp4`（UE100-B Debug 纯弹幕） | 423,547 B | H.264 High 1280×720 30fps | 无音轨 | 60 帧 / 2.000s | exit 0 | 0–1.9667，backwards=0 dup=0 |
| `scene-b/1.mp4`（AI-03 Debug AI 片段导出夹具） | 421,783 B | H.264 High 960×540 30fps | AAC 44.1kHz 2ch 2.995s | 90 帧 / 3.000s | exit 0 | video 0–2.9667；audio 0.0093–2.9815；backwards/dup=0 |

结论：抽检 6 个产物全部满足容器/编码规格、帧数精确、全量解码通过、PTS 单调无重复、音视频轨长差 < 20ms。**其中仅 1 个是 Release 构建（临时测试签名、6 秒 1080p30 原声合成），其余为 Debug/历史/夹具样品。**

## 2. 现有专项媒体证据复核（未重新生成）

| 场景 | 证据 | 结论 | 局限 |
| --- | --- | --- | --- |
| Release 临时测试签名 6s 1080p30 原声合成 | RELEASE-06 + 本次复验 | PASS（机制） | 非正式签名；仅 1 个 6s 样本；30s 纯弹幕/3m 原声/1080p60/多片段/下载素材/AI 片段未在 Release 构建验证 |
| OPPO Debug 长视频 30s 720p 纯弹幕、3m 1080p30 原声合成、10m 1080p30 纯弹幕、30m 720p30 纯弹幕 | RELEASE-04 `evidence/media/*.verify.txt`：30m 720p 54,000 帧 / 1799.999933s、10m 1080p 18,000 帧 / 599.999978s、backwards=0 dup=0、black>=0.1s=0、ffmpeg_decode=OK | PASS（Debug） | 30m 1080p 合成、1080p60、60/120/180 分钟未测；MP4 未入库（仅 verify 摘要） |
| HUAWEI NOH 30 分钟 720p/1080p 合成与纯弹幕 | RELEASE-01（1/5/30 分钟矩阵、ffmpeg 全解码、30 分钟 720p/1080p 压力夹具 12 标记音画同步最大偏差 0.078ms） | PASS WITH NOTES（Debug） | 30 分钟纯弹幕基准产物未留存（已披露）；当前 main 未重跑 |
| 10m 1080p60 纯弹幕 | RELEASE-02 历史（硬件 `OMX.hisi` 支持；36,000 帧、PTS 单调、全解码 OK、0 黑帧） | PASS（历史 Debug） | 当前 main 未复测；软件编码器设备 1080p60 NOT TESTED |
| 真实本地 HLS 下载/转封装/导出 | D3-04 H01–H14（14 个真实 MP4 全量解码/PTS/黑段通过）与 RELEASE-04 OPPO HLS 13+1 项 | PASS（Debug/历史） | 外部真实直播供应商链路 BLOCKED；H09 同 URL 替换边界保留 |
| AI 片段批量导出 | AI-03/RELEASE-04/05（夹具高光 4 场景、OPPO 真实设备 AI 批量 41 项批次） | PASS WITH NOTES（Debug/隔离） | 真实云端正例（多高光）未验证、真实付费片段导出未验 |
| 相册播放/剪映导入 | AI-CLOSEOUT/RELEASE-01 历史人工 PASS；RELEASE-04 相册发布/读取/权限恢复 PASS | 历史 PASS，当前 main 未重复人工 | 剪映二次导出 NOT TESTED |

## 3. 发布要求对照

- **正式签名 Release 实际产物**：无（#116 BLOCKED），无法验证正式包媒体输出。
- **Release 构建媒体矩阵**：仅临时测试签名 6s 代表性样本；要求中的 30s 纯弹幕、3m 原声、1080p60、多片段、下载素材、AI 片段未在 Release 构建逐项验证。
- **长视频**：当前生产代码有 OPPO 30m 720p / 10m 1080p 设备证据（Debug）；60/120/180 分钟、30m 1080p 合成与 1080p60 在当前生产代码 NOT TESTED。
- **真实媒体 vs 夹具/模拟**：本审计抽检包含 RELEASE-01 `sample.lrc` 纯弹幕、RELEASE-04/RELEASE-05 设备导出与 AI-03 夹具；外部真实直播回放下载未验证；未将夹具结果表述为真实云端推荐。

## 4. 判定：Gate 04 FAIL

独立抽检的代表性产物质量通过（含 1 个临时测试签名 Release 样本），但**不存在正式签名 Release 媒体产物**，且 Release 媒体矩阵与当前代码长视频/60fps 覆盖不完整。按规则不得以 Debug/临时签名证据直接判定正式 Release 媒体验收通过。
