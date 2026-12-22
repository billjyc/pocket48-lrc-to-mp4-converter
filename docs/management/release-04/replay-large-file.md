# RELEASE-04 真实回放下载与大文件稳定性

- 执行日期：2026-12-22
- 设备：OPPO PGFM10 / Android 16 / API 36 / ColorOS V16.0.0
- 构建：Debug `com.pockt48.lrc_to_cc_video.debug`（基线 `d83f805` + 本轮测试修改）
- 结论：本地真实可解码 HLS/HTTP 链路 **PASS**；外部真实直播供应商链路 **BLOCKED**（无已授权真实回放源）；H09 同 URL 内容原地替换为契约边界。

## 1. 测试素材与边界

- 真实可解码 HLS 夹具由 `docs/management/d3-04/scripts/generate-real-hls-fixtures.sh` 用 FFmpeg 生成，推送到设备应用外部目录 `d304-real-hls`：
  - `a_720p30_30s`：1280×720@30，H.264 + AAC 48k，30s，3s 分片，10 段（约 6.19 MB）
  - `b_1080p30_60s`：1920×1080@30，H.264 + AAC，60s，4s 分片，15 段（约 26.17 MB）
  - `c_720p30_30s_variant`：同索引不同画面/音调变体（H09 边界）
- 禁止读取个人账户凭据、不使用未授权用户素材、不向生产服务器上传测试视频；本轮未访问外部生产/供应商网络。
- 设备本地 HTTP 服务由测试内 `DeviceHlsHttpServer` 提供，网络故障（403/断流/延迟/损坏分片）通过受控 handler 注入，不影响设备上其他应用网络。

## 2. 真机执行结果

| 用例/批次 | 内容 | 结果 |
| --- | --- | --- |
| `RealHlsMediaDeviceTest`（13 项） | H01–H09、H11–H14：真实 m3u8/TS 下载、生产解析器、`ReplaySegmentDownloader`、生产 `FfmpegRemuxer`（stream copy）+ Mp4Probe 校验、`VideoAssetStore.adopt`、ExoPlayer 预览定位、`ExportService` 实际导出；含 403/断流/损坏分片/身份变化/取消重提/完成后不重复/同场素材复用 | **OK (13 tests)**，29.228s（H11 测试竞态修复后复跑） |
| `RealHlsProcessDeathDeviceTest` H10 两阶段 | stage1 下载前 3 段并写权威证明后等待外部 `adb am force-stop`；stage2 新进程读取真实 journal/分片，恢复为可续传 `Interrupted`，仅下载剩余分片并完成真实转封装与登记 | **OK (1 test)**（stage1 进程被真实强杀：`Process crashed`；stage2 通过） |
| `ReplayNetworkMatrixDeviceTest`（11 项，含于 21 类主回归） | 真实设备本地 HTTP 矩阵：断流 30%/70%、429/503 重试、403/404/410、读超时、缺失/截断/损坏分片、查询参数/media sequence 变化、Range 续传、异身份残片清理、并发合并、取消无残留 | **PASS**（主回归 129 项之一） |
| 主回归中的回放相关类 | `ReplayResumeDeviceTest` 3、`SharedReplayDownloadDeviceTest` 1、`ReplayAssetReuseTest` 1、`VideoAssetPanelTest` 9 等 | **PASS** |
| JVM 回放恢复测试 | `ReplayNetworkRecoveryTest`、`ReplayDownloadCoordinatorStartFailureTest` 等 147 类 / 1139 用例 | **PASS (0 failures)** |

## 3. 验收标准核对

| 验收点 | 结果 | 证据 |
| --- | --- | --- |
| 有效分片安全复用（来源身份 + 长度 + SHA-256 + TS 结构） | PASS | H11（修复后按 journal 权威证明断言）、H09/H12、`ReplayAssetReuse`、JVM `ReplayNetworkRecoveryTest` |
| 无效分片重新获取（截断/损坏/身份不符） | PASS | H02/H03/H05/H09、`ReplayNetworkMatrixDeviceTest` |
| 不重复登记同一有效素材 | PASS | H12 素材版本保持 1，`findReusableBySourceId` 命中同一素材；重复提交不启动服务、0 HTTP 请求 |
| 不静默替换用户手动选择的底片 | PASS | 既有 `VideoAssetPanelTest` / 主回归（手动绑定保护）；本轮未改该逻辑 |
| 下载服务启动失败后允许重新提交 | PASS | JVM `ReplayDownloadCoordinatorStartFailureTest` T01–T15（历史回归保持通过）；设备级真实 FGS 限制注入 NOT TESTED |
| 不存在永久 Working 状态 | PASS | 取消后落盘 `Cancelled`、强杀后恢复 `Interrupted`，可显式续传/重新解析 |
| 取消和失败保留符合规则的有效分片 | PASS | H11：取消后保留已落盘分片、无 `joined.ts`/`output.mp4` 残留；无证明的极窄窗口分片在恢复时安全重下 |
| 陈旧任务不影响新任务 | PASS | JVM 协调器用例 + H12 重复提交不重复执行 |
| 无不可回收临时文件 | PASS | 取消/失败后无派生产物；测试创建的任务与素材在 `@After` 清理 |
| 完整产物可播放、解码、实际导出 | PASS | H13 ExoPlayer 预览/seek；H14 使用下载素材实际导出；宿主机 FFprobe/FFmpeg 验证见 `media-verification.md` |

## 4. 大文件压力边界

- 本轮在真实设备以本地 HTTP/HLS 覆盖了 30s（6.2MB）与 60s（26.2MB）真实 H.264+AAC 分片、断流/损坏/身份校验/取消恢复/强杀恢复/预览/导出全链路；**未**对 100MB / 300MB / 500MB / 1GB 单文件做真实耗时压力（受本轮时间与避免污染设备存储约束）。
- 以 26MB/60s 1080p30 夹具线性外推，300MB 约 11 分钟 / 100MB 约 4 分钟级别素材；真实下载速度与外部 CDN 行为未测。
- 外部真实回放（供应商分享链接 → 评论解析 → 回放地址解析 → 分片下载 → 转封装 → 登记 → 预览 → 剪辑 → 导出 → 相册播放）：**BLOCKED**，未提供已授权真实回放源；不将本地夹具结果冒充外部供应商证据。后续补测命令见 `scripts/run_oppo_release04.sh` 首部说明与 `d3-04/scripts/run-real-hls-device.sh`。
- H09 边界：同一 URL 原地替换远端内容且缺少 ETag/版本号等权威证明时无法判定内容变化；本轮未宣称已解决。
