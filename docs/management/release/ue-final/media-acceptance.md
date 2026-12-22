# 视频媒体验收（最终 MP4 完整性）

- 验收基线：Android `main` @ `4b43a863b6de6403b632e083d8b341cc6fb6ece5`。
- 复用证据：D3-04 最终验收（19 个本轮真实导出 MP4）、Review Fix 01 真实 FFmpeg HLS 端到端（H01–H14，14 个 MP4）、RELEASE-01/RELEASE-02 与 Phase 10.5 长视频/历史证据。
- 验证工具：宿主机 `ffprobe`、`ffmpeg -v error -xerror -i <file> -f null -` 全量解码；仓库只保留脱敏 `.verify.txt` 与元数据，不提交 MP4 二进制。
- 本轮未重复执行设备导出：D3-04 证据产生于与 main 相同的代码提交（PR #158 合并后仅文档提交），且本轮未修改生产媒体代码；**历史/当前证据边界见下**。

## 1. D3-04 本轮真实导出产物（19 个）

来源：[media-verification.md](../../d3-04/media-verification.md)、`docs/management/d3-04/evidence/media-verification/`。

| 产物 | 规格 | 关键结果 |
| --- | --- | --- |
| `01-concat-composition-720p30`（多片段合并） | 1280×720@30，9.500s / 285 帧，AAC | 全量解码 OK；视频/音频回退 0/0；黑段 0；尾轨差 -3.039ms |
| `02-separate-1-m1`、`02-separate-2-a1`（分别导出） | 1280×720@30，各 1.500s / 45 帧 | 独立发布 2 URI；全量解码 OK；黑段 0 |
| `03-source-only-1080p30`（原片+原声） | 1920×1080@30，2.000s / 60 帧 | 全量解码 OK；PTS 无回退；黑段 0 |
| `04-pure-danmu-720p30`（纯弹幕） | 1280×720@30，2.000s / 60 帧，无音轨 | 全量解码 OK；无音轨符合纯弹幕预期 |
| `05-long-video-mid-tail-concat-720p30` | 1280×720@30，4.000s / 120 帧 | 中/尾段合并帧数/时长正确；黑段 0 |
| `06-non-frame-aligned-concat-720p30` | 1280×720@30，3.033s / 91 帧 | 非帧对齐累计帧正确；PTS 单调 |
| `08-concat-retry-after-failure-720p30` | 1280×720@30，6.000s / 180 帧 | 失败后重试成功；无重复发布 |
| `aiclip scene-a` 3 段 | 960×540@30，5s/5s/3s | 全量解码 OK；PTS 单调；黑段 0 |
| `aiclip scene-b` 重试 3 段 | 960×540@30，各 3s | 部分失败重试成功；每片独立 URI；无重复发布 |
| `aiclip unique-names` 1/2 | 960×540@30，各 2s | 同名唯一化；全量解码 OK |
| 取消/场景清理记录 | `07-concat-cancel-cleanup.txt`、`aiclip scene-c` | 取消后不发布、临时文件清理、`publishedMatches=[]` |

汇总：**19/19 `ffmpeg_decode=OK`；视频/音频 PTS 回退 0；视频重复时间戳 0；黑段（≥0.1s）0；音视频尾轨差绝对值 ≤18.6ms**（30fps 帧边界取整范围内）。

## 2. Review Fix 01 真实可解码 HLS 端到端（14 个 MP4）

来源：[real-hls-media-verification.md](../../d3-04/real-hls-media-verification.md)、`docs/management/d3-04/evidence/review-fix-01/real-hls/`。

| 编号 | 场景 | 结果 |
| --- | --- | --- |
| H01 | 真实 FFmpeg HLS（H.264/AAC）10 分片下载→remux | PASS，1280×720@30 / 900 帧 / 30.037s，全量解码 OK |
| H02/H03 | 30%/70% 中断后续传 | PASS，零重复请求复用已完成分片，产物校验通过 |
| H04/H05 | 单分片损坏/删除 | PASS，仅重下无效/缺失分片，产物通过 |
| H06/H07/H08 | 403 重解析、URL 过期重解析、查询参数变化 | PASS，来源身份/签名参数变化后按需重下，产物通过 |
| H09 | 同 URL 远端内容变化 | PARTIAL（契约边界）：无可信版本头时复用旧分片，需服务端 ETag/版本/签名清单 |
| H10 | 真实 `am force-stop` 进程强杀两阶段恢复 | PASS，只请求剩余 7 片，输出通过 |
| H11 | 取消后重新提交 | PASS，保留 3 片并复用 |
| H12 | 下载完成后重复提交/素材复用 | PASS，0 服务启动/0 HTTP，asset version=1，不重复登记 |
| H13 | 编辑器真实 ExoPlayer 预览 | PASS，Ready/duration=30.038s，seek 5s 定位准确 |
| H14 | 使用下载素材实际导出 | PASS，2,029,574 B，1280×480@30，150 帧，5.013s，全量解码 OK |

主机校验：14 个 MP4 全部 MP4 容器、H.264 视频、AAC 48kHz/2ch、分辨率/帧率/时长/帧数符合预期、音视频时长差 ≤0.2s、`ffmpeg` 全量解码无错误、视频 DTS 单调无回退。

## 3. 要求的媒体检查项汇总

| 检查项 | 状态 | 证据/说明 |
| --- | --- | --- |
| ffprobe 流信息检查 | PASS | 19 个 D3-04 产物 + 14 个真实 HLS MP4 均有 `ffprobe` 记录/`.verify.txt` |
| ffmpeg 完整解码 | PASS | 19/19 + 14/14 `ffmpeg -xerror -f null -` 无错误 |
| 音视频时长 | PASS | 容器/视频/音频时长与帧数/区间规格一致；长视频历史证据尾轨差 ≤4ms（RELEASE-02），本轮短片 ≤18.6ms |
| PTS 单调性 | PASS | 视频/音频 `backwards=0`、视频 `duplicates=0`；真实 HLS 视频 DTS 单调 |
| 黑帧及异常空段 | PASS | 本轮 19 个产物 `black_segments_ge_0_1s=0`；帧间隔无 >0.5s 空洞 |
| 音画同步 | PASS | 帧边界取整范围内（≤18.6ms）；AI-CLOSEOUT 闭环产物首末帧差 6–22ms；RELEASE-01 C20 30 分钟压力夹具标记最大偏差 0.078ms |
| 相册播放 | PASS（历史证据） | AI-CLOSEOUT（2026-12-20，HUAWEI NOH-AN00）华为相册详情/播放截图；RELEASE-01 F01–F03 MediaStore/相册核验；当前 main 未重复人工相册播放。相册发布数量/URI 断言见 D3-04 设备测试 |
| 剪映导入 | PASS（历史证据） | AI-CLOSEOUT 人工 `ACTION_SEND`→剪映 `com.lemon.lv/EditActivity` 显示 `00:04`；RELEASE-01 F01–F03 剪映识别 1080P/时长/原声；**剪映内二次导出/再导出 NOT TESTED** |
| 无重复发布/半成品 | PASS | 取消、失败重试、部分失败、H11/H12、Scene B/C 断言无重复 URI/无可见半成品；失败/取消清理临时文件 |
| 长视频（当前 main） | NOT TESTED | Phase 10.5 当前 main（更早提交）完成 1/5/30 分钟 720p 与 1080p 1 分钟；60/120/180 分钟未在当前 main 复测（RELEASE-02 历史有 30s/3m/10m/30m/10m 1080p60 等证据）；D3-04 未重复长视频导出 |

## 4. 结论

**PASS WITH NOTES（媒体完整性）**：当前代码对应的真实导出与真实 HLS 链路产物在容器、流信息、全量解码、时长、PTS、黑段、音画同步上全部通过，未发现新的媒体缺陷；但相册播放/剪映导入为历史人工证据、当前 main 未重复，长视频 60/120/180 分钟未在当前 main 重测，H09 存在已知契约边界。上述不阻断媒体门禁，按 notes 记录；最终发布结论仍为 **BLOCKED**（原因见 [release-gates.md](release-gates.md)）。
