# UX-03-03-B-04 集中修复交付记录（#18 / #19 / #12）

- 基线 Commit：`98a9cd7e31d22d446b84f2be8209aafd86957269`
- 修复 Commit：`5bc7297`
- 范围：仅集中修复，不新增 Phase/B-05、不改 UI、不改 Verified Registry、不改 CFG/VFR 或帧率容差阈值、不重构 Legacy/Media3 引擎。

## 修改范围

### Issue #18 产物帧率及时间验证

- `ExportArtifactVerifier` 新增基于实际 sample/PTS 的结构化统计：平均 FPS、PTS 间隔分布（min/max/mean/分布计数）、首尾 PTS、预期/实际帧数、缺帧/多帧观测、目标/实际时长与差值；`frameRateTolerancePolicy` 固定为 `PENDING`。
- 移除未经批准的 50% 时长容差。
- 仅对已冻结确定性不变量 Fail Closed：文件可读非空、容器可打开、单视频轨、H.264、宽高匹配、sample 非空可读、重复/非单调 PTS、时长缺失或早于最后 PTS、实际帧数与计划 `ExportClip.frameCount` 不符（缺帧/多帧）、音轨数量与 MIME 一致。
- CFR/VFR 语义与帧率容差阈值保持 `PENDING`，统计结果只记录，不据此提升 VERIFIED 或自定阈值。

### Issue #19 Legacy 实际编码器身份

- `Mp4Exporter` 在创建并启动现有 `MediaCodec` 实例后，通过实例 `getName()` 捕获实际编码器名并返回；路径 A（`expectedCodecName != null`）只保留该已验证编码器作为候选，不可用或启动失败时直接失败，不回退其他编码器。
- `LegacyExportEngine` 将实际编码器名与当前 `taskId` 绑定返回；路径 A 由现有 `ExportEncoderVerification` 核验实际身份，路径 B 只记录实际身份（协调器结构化日志），不认定 VERIFIED。
- 保留 `ExportEngineSwitch` 与 PD-3 决策；未重写 Legacy 或 Media3 引擎实现。

### Issue #12 定向补测与 Bootstrap 同源风险

- 新增「容器可读但媒体流损坏」夹具构建：用 `MediaMuxer` 保留 AVC 配置、宽高、帧数与 PTS 轨迹，仅将视频 sample 负载替换为确定性损坏字节。
- 分别断言：`containerPassed == true`、`decodePassed == false`、`passed == false`、失败原因来自 FFmpeg 解码。
- 新增验证超时与取消测试：超时返回失败且 `timedOut=true`；调用方取消继续传播 `CancellationException`。
- 生产协调器 Fail Closed 证明：产物验证失败、编码器身份不匹配均不写成功 journal、不写入相册、不产生 `Saved` 状态，并清理 `cache/comments-<taskId>.mp4` 临时文件。
- 核对 Bootstrap 原验证路径：原命令缺少 `-xerror` 且仅凭退出码判定，存在同类风险；已补充 `-xerror` 并在 `BootstrapDecodeCheck.passed` 增加「无错误级日志」条件，新增 JVM 单测覆盖。

## 测试与构建结果

- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug`：通过；JVM 545/545 通过（含 `ExportVerificationTest` 6 项、`BootstrapDecodeCheckTest` 1 项）；Lint 0 errors / 110 warnings。
- 真机 HUAWEI NOH-AN00 / Android 12 / API 31 / 构建号 NOH-AN00 4.2.0.196(C00E182R6P6)：
  - `ExportArtifactVerifierTest` 8/8：正常产物完整验证、错规格、短/长/错帧率、损坏容器、容器可读但流损坏、超时、取消、合成产物完整验证。
  - `ExportEncoderCaptureTest` 6/6：Legacy 路径 A 捕获与核验、Legacy 路径 B 记录、路径 A 不可用编码器 Fail Closed、Media3 路径 A/B 捕获、不匹配核验失败。
  - `ExportCoordinatorGateTest` 20/20：含产物验证失败、编码器不匹配、Legacy 路径 A 真实导出并发布后清理临时文件。
  - `ExportCoordinatorEngineTest` 14/14（含 Legacy/Media3 生产导出回归）；`CompositionMediaRegressionTest` 2/2；`BootstrapVerificationTest` 9/9；`VideoEngineTest`、`ExportEngineParityTest`、`PureDanmuWithVideoTest`、`VideoRegionExportTest` 合计 25/25。
- 原始证据：`docs/optimization/ux-03-03-b-04/evidence/fix/`（含设备/系统/构建号/APK SHA-256、任务 ID、测试输入、实际产物统计与日志）。

## 未验证事项与说明

- CFR/VFR 产品语义及帧率容差阈值仍为 `PENDING`，未定义数值阈值。
- 仅真机 HUAWEI NOH-AN00 / Android 12 验证，其他设备与 Android 版本矩阵未验证。
- 正式 Verified Registry 仍为空（未修改）；路径 A 真机覆盖依赖设备夹具环境与 Legacy/Media3 捕获测试。
- FFmpeg 完整解码超时测试使用显式 `decodeTimeoutMs=1` 触发；生产路径默认未另设固定超时时长，仍由 `FfmpegEngine` 既有停滞看门狗保护。
- 未推送远端；GitHub CI 远程结果待推送后复核。
