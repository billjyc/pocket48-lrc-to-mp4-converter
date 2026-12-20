# Phase 10.5：媒体性能、设备兼容与异常恢复发布验收报告

日期：2026-12-20（CST）
基线：`main` @ `25845d4739c7d089d412d01ded59eec38ff8dcfb`（Android）
验收分支：`codex/phase10-5-media-release-acceptance`
主设备：HUAWEI NOH-AN00 / Android 12 / API 31（HarmonyOS `NOH-AN00 4.2.0.196(C00E182R6P6)`）
证据目录：[evidence/phase10-5/](evidence/phase10-5/)

## 1. 最终结论

**NO-GO（不建议正式发布）**

- 主设备 NOH-AN00（Debug）已完成当前 main 的媒体正确性、异常恢复与性能矩阵取证，**未发现新的 P0/P1 媒体导出回归**；本轮未修改生产媒体代码。
- **正式签名 RC 阻塞（P0，BLOCKED）**：仓库无 release `signingConfig` / keystore / 签名环境变量，Release 仅产出**未签名** APK/AAB，`apksigner` 失败，`adb install` 报 `INSTALL_PARSE_FAILED_NO_CERTIFICATES`；无法执行正式签名 RC 安装、升级、Release 混淆运行时、Release 下媒体导出与 AI 入口验收（沿用并复现既有 REL-P0-01/02，新建 Issue #116）。按约束未创建或修改任何签名证书。
- **Release 发布安全配置未决（P1/P2）**：release 清单 `usesCleartextTraffic=true` 且 `network_security_config` 允许明文；`allowBackup=true` 且备份规则为占位模板（新建 Issue #117，沿用 REL-P1-04 / REL-P2-06）。
- **设备矩阵未完整**：iQOO Neo 10、OPPO PGFM10 未连接；Pixel API 36 模拟器因 `HVF error: HV_DENIED` 无法启动 → 均 NOT TESTED；仅 NOH-AN00 完成。
- **长时长覆盖**：当前 main 完成 1/5/30 分钟 720P 30FPS 多轮（各 3 轮）及 1080P 1 分钟单轮；**60/120/180 分钟未在本次 main 复测**（历史基线见 §4 备注），明确披露为 NOT TESTED。

| 验收项 | 结论 | 说明 |
|---|---|---|
| 主设备长视频性能（多轮） | PASS WITH NOTES | NOH-AN00 Debug：1m/5m/30m 720P 各 3 轮中位数；1080P 1m 1 轮；60/120/180m 本轮 NOT TESTED |
| 设备矩阵 | FAIL（不完整） | 仅 NOH-AN00 可测；iQOO Neo 10 / OPPO PGFM10 未连接、Pixel API 36 模拟器 HVF 失败 → NOT TESTED |
| 关键媒体规格（720P/1080P/竖屏/横屏/旋转/VFR/无音轨/AAC） | PASS | Debug main 真机产物 + ffprobe + 关键帧验证；HDR NOT TESTED（无 HDR 夹具，合成仅支持 SDR） |
| 媒体正确性（容器/轨道/时长/帧率/旋转/非零起点/音画同步/弹幕同步） | PASS | 见 §6，含 ffprobe、像素/音频标记与人工关键帧检查 |
| 异常恢复 | PASS WITH NOTES | 进程级强杀（真实 `Process.killProcess`）+ 设备重启、取消、断网、重复提交、损坏产物、资源释放 PASS；真实 ENOSPC / 相册权限撤销 / 导出中原片删除 NOT TESTED |
| 正式签名 RC 可构建、安装、升级 | FAIL / BLOCKED | APK/AAB 可构建但均未签名；安装失败；升级 NOT TESTED；等待所有者提供签名资料 |
| Release 混淆/资源处理（静态构建） | PASS WITH NOTES | R8、lintVitalRelease 通过、mapping 存在；R8 运行时启动与 Release 媒体导出因签名缺失 NOT TESTED |
| 正式构建下媒体导出与 AI 功能入口 | NOT TESTED / BLOCKED | 无法安装正式签名 RC；默认 Release `AI_PRODUCTION_ENABLED=false`、`AI_USE_FAKE=false` |
| 无未解决 P0/P1 | FAIL | P0 签名缺失（#116）、P1 Release 明文/备份配置（#117）未解决 |

## 2. 基线与测试构建

- Git 基线：Android `main` @ `25845d4739c7d089d412d01ded59eec38ff8dcfb`；CI run `50557888268` success。
- 本分支仅新增 Phase 10.5 验收测试（2 个文件）与文档/证据；生产代码零修改。
- Debug APK（与 `main` 树一致）：SHA-256 `7c74941ddbf03beec74e72f975eacbc93e2af1215c039af69863d33481f5b01b`（`com.pockt48.lrc_to_cc_video.debug`，versionName 1.0）。
- AndroidTest APK：最终包含 Phase 105 取证测试的版本 SHA-256 `4853b0aa2c038691138060c4904043f11f9a531252623bd5f6f55797e0afb056`（此前批次运行版本 `c02e86e3...` / `0c9f6240...`，仅测试代码迭代，Debug 被测 APK 不变；详见证据日志）。
- 设备与环境：见 [device-info.txt](evidence/phase10-5/device-info.txt)。
- 环境说明：设备后台且无可见前台界面时，HarmonyOS 会冻结 instrumentation 进程，导致 Media3 watchdog 报 `no output sample written in the last 10000 milliseconds`（非产品缺陷）。
  - 本阶段在性能矩阵使用 `run_matrix.py` 的“启动 3s 后拉起 MainActivity”策略；批量测试中一次后台冻结导致失败，前台拉起后单跑通过（见 [device-test-summary.txt](evidence/phase10-5/device-test-summary.txt)）。
  - 因此仅在拉起前台 Activity 条件下进行长测试，并在报告中保留原始失败行与重跑证据。

## 3. 设备矩阵

| 设备 | 系统 / API | SoC / ABI | 编码器（实测） | 状态 | 说明 |
|---|---|---|---|---|---|
| HUAWEI NOH-AN00 | Android 12 / API 31（HarmonyOS 4.2.0.196） | kirin9000 / arm64-v8a | 编码 OMX.hisi.video.encoder.avc；解码 OMX.hisi.video.decoder.avc | **PASS（Debug main）** | 媒体正确性、异常恢复、性能矩阵、关键帧/ffprobe 取证；正式签名 RC 无法安装 → NOT TESTED |
| iQOO Neo 10 | — | — | — | **NOT TESTED** | `adb devices` 未连接 |
| OPPO PGFM10 | — | — | — | **NOT TESTED** | `adb devices` 未连接 |
| Pixel API 36 模拟器 | 期望 API 36 | arm64-v8a | — | **NOT TESTED** | AVD `Pixel_9_Pro_XL`（android-36.1）启动：`HVF error: HV_DENIED` / `failed to initialize HVF: Invalid argument`（见 `device-info.txt`） |

设备基线：初始电量 90–91%，温度 27–28°C，Thermal Status 0，存储可用 166GB（使用 27%），屏幕 1344×2772 / 560dpi。

## 4. 性能矩阵（NOH-AN00 Debug，2026-12-20）

工具：`docs/optimization/phase-10.5/run_matrix.py` + `CompositionGateTest`（Media3 1.11.1 Transformer 合成 + CanvasOverlay 弹幕，1280×720 或 1920×1080 @30fps，AAC 直通）。
素材：仓库合成压力夹具 `long_30m.mp4`（540×960、30fps、AAC、30 分钟；实心背景 + 红闪 + 音频标记 + 弹幕时钟；非真实直播回放）。
矩阵配置：`/tmp/phase105-matrix.json`（已归档至证据 `matrix-config.json`）；CSV：`evidence/phase10-5/performance-matrix.csv`；原始运行日志：`evidence/phase10-5/logs/run-matrix.log`；每轮 stage/resource 日志包含在 CSV 中（`stage_log` / `resource_log` 字段）。

**全部 10 轮 `state=done`，失败率 0/10（0%）；所有轮次视频编码器/解码器均为 `OMX.hisi.video.encoder.avc` / `OMX.hisi.video.decoder.avc`（Media3 1.11.1）。**

| 批次 | 时长/规格 | 轮次耗时 ms | 中位耗时 ms | 实时倍率 | 输出帧/时长 | 输出大小 / 码率 | CPU%（采样范围） | 峰值 PSS / native / graphics / FD / 线程 | 热态 / 电量 / 温度 |
|---|---|---:|---:|---|---|---|---|---|---|
| 1m 720P | 60s / 1280×720@30 + AAC passthrough | 15,522 / 16,935 / 15,162 | **15,522** | 3.543–3.957× | 1,800 / 60,000.0ms | 4,647,043 B / 563,916 bps | 234.5–240.0 | 224,476–234,212KB / 32,124–32,524KB / 78,980–81,112KB / 214–219 / 60–62 | 0 / 100% / 28.0°C |
| 5m 720P | 300s / 1280×720@30 + AAC passthrough | 68,920 / 87,903 / 74,476 | **74,476** | 3.413–4.353× | 9,000 / 300,000.0ms | 22,986,970 B / 600,115 bps | 205.4–229.2 | 232,453–241,811KB / 32,176–32,988KB / 79,588–87,248KB / 216–218 / 60–61 | 0 / 100% / 28.0°C |
| 30m 720P | 1800s / 1280×720@30 + AAC passthrough | 472,263 / 398,064 / 388,294 | **398,064** | 3.811–4.636× | 54,000 / 1,799,999.9ms | 65,925,052 B / 281,855 bps | 208.1–224.4 | 247,140–250,400KB / 32,312–33,124KB / 85,568–89,960KB / 217–219 / 61 | 0 / 100% / 28.0–29.0°C |
| 1m 1080P | 60s / 1920×1080@30 + AAC passthrough | 25,207（单轮） | 25,207 | 2.380× | 1,800 / 60,000.0ms | 4,519,230 B / 546,874 bps | 195.6 | 306,902KB / 44,876KB / 142,920KB / 219 / 64 | 0 / 100% / 29.0°C |

- 每轮输出 SHA-256、完整 `stage_log` 与 1 秒粒度 `resource_log`（PSS/native/graphics/FD 分类/fence）见 `performance-matrix.csv`；30m 三轮输出大小与帧数一致，SHA 因编码非确定性各有差异（完整值在 CSV）。
- 失败率：10/10 成功；无超时、无 watchdog 中止。1m/5m/30m 的 `out_duration_ms` 均为请求时长（30m 为 1,799,999.9ms，误差 <1ms），帧数严格等于 `round(durationMs/1000×30)`。
- 内存/FD 趋势：30m 相对 5m 峰值 PSS 242MB→250MB、native 33MB→33MB、graphics 87MB→90MB、FD 216–219 基本有界；无随媒体时长线性增长迹象（单设备 Debug 实测，非泄漏证明）。
- 电量：测试期间设备通过 USB 供电，电量保持 100%，`current_now_ua=0`，**无法测得真实电池消耗**（标注为 NOT MEASURED，不以 100% 假充“0 耗电”）；温度 28–29°C、thermal status 0，温升 +1°C。
- CPU 为 ResourceSampler 采样 `cpu_pct`（相对单核归一，多线程编码约 2.0–2.4 核占用）。
- 稳定性注意：30m 第 1 轮 472s，第 2/3 轮 398s/388s；中位数采用 398,064ms，不用单轮最优作承诺。

- 统计口径：表中中位数只基于 `state=done` 的有效轮次；失败/超时轮次不静默丢弃，保留在 CSV。
- 多轮要求：1m / 5m / 30m 各 3 轮；1080P 1m 仅 1 轮（规格兼容/初步吞吐，不作为性能承诺）。
- **60/120/180 分钟**：本轮 **NOT TESTED**（受可用时间约束；仓库当前仅保留 30 分钟夹具，未重新生成 120/180 分钟样本）。历史基线（**非本轮、旧 main `7d83166` 等价 Debug、仅参考**，见 `docs/management/release/RELEASE-ACCEPTANCE-REPORT.md` §6）：60 分钟 791,316ms（4.549×）、120 分钟 1,597,132ms（4.508×），均为单轮；不并入本轮中位数或当前 main 结论。
- 1080P 长时（5/30 分钟）未测试；本轮 1080P 仅 1 分钟单轮。
- HDR：设备屏幕支持 HDR 显示类型 [2,3]，但本轮无可用 HDR 夹具，且合成仅支持 SDR H.264/AAC → **NOT TESTED**。
- 原始输出（每轮产物）未全部入库（30 分钟单文件约 63MB）；CSV 保存 out_bytes / out_sha256 / frames / out_duration_ms / bitrate 及资源采样；代表性产物与 ffprobe/关键帧见 §6。

## 5. 兼容性矩阵与自动化测试

| 规格 / 场景 | 证据 | 结果 |
|---|---|---|
| 720P 30FPS 输出 | `p105_danmu720.mp4`（1280×720@30 H.264 + AAC stereo，12.011s）；`CompositionMediaRegressionTest`（1280×720 30s + 原声，3s 非零起点）；`CustomBackgroundExportTest` 720p 区域裁剪 | PASS |
| 1080P 30FPS 输出 | `p105_1080.mp4`（1920×1080@30 H.264 High + AAC LC stereo，10.000s）；`CustomBackgroundExportTest` 1080p 区域裁剪；`ExportEngineParityTest` 横屏大尺寸 | PASS |
| 竖屏输出 | `p105_portrait720.mp4`（Media3 纯弹幕 2s：coded 1280×720 + rotation=90 → 显示 720×1280；30fps、60 帧、H.264；ffprobe 复核）；`VideoEngineTest.exportsPortraitH264WithTheSelectedOpaqueBackground`（旧引擎 540×960） | PASS |
| 横屏 / 宽弹幕 | `ExportEngineParityTest` VideoSize.MEDIUM/LANDSCAPE_MEDIUM/LANDSCAPE_LARGE 平价；`ExportClipTest`/`VideoRegionExportTest` | PASS |
| 旋转源 | `p105_rotated.mp4`（rotation=90 夹具 540×960，显示 960×540 → 输出 1280×720 H.264 + AAC mono，关键帧方向「绿顶/红底」正确）；`VideoRegionExportTest` 旋转显示方向；`Ux02RotatedPreviewTest`（历史/既有） | PASS |
| VFR 输入 | `p105_vfr.mp4`（`vfr_10s.mp4` 640×360 标称 24fps/avg 1440/43、12.5s → 输出 1280×720@30 CFR H.264 + AAC stereo，12.500s） | PASS |
| 无音轨输入 | `p105_noaudio.mp4`（`noaudio_10s.mp4` → 输出仅视频轨 H.264 1280×720@30，10.000s，无音轨） | PASS |
| AAC 音轨 | 上述多个产物均保留 AAC LC 44.1kHz stereo；`VideoFormatCompatibilityTest` 2/2（AAC 通过）；`CompositionMediaRegressionTest` 音轨直通 | PASS |
| MP3 音轨 | `VideoFormatCompatibilityTest.mp3AudioTrackIsImportedButRejectedByBothPlanGates` | PASS（导入允许，完整合成明确拒绝） |
| HDR | 无 HDR 夹具、合成仅支持 SDR（源校验拒绝 HDR） | NOT TESTED |

自动化测试结果（NOH-AN00，Debug main）：

| 测试批次 | 结果 | 备注 |
|---|---|---|
| `CommentRendererAuditTest` 4、`CompositionMediaRegressionTest` 2、`Ux05OffsetClipExportTest` 2、`CustomBackgroundExportTest` 2、`VideoRegionExportTest` 9、`PureDanmuWithVideoTest` 1、`ExportArtifactVerifierTest` 8、`ExportJournalTest` 6、`ExportEncoderCaptureTest` 6、`ExportCoordinatorEngineTest` 14、`ExportCoordinatorGateTest` 11 | **65/65 PASS** | 批量命令误写不存在类路径 `data.export.VideoFormatCompatibilityTest` 产生 1 个 ClassNotFoundException（非产品失败）；正确类随后单独通过 |
| `data.video.VideoFormatCompatibilityTest` 2、`VideoEngineTest` 5、`ExportClipTest` 3 | **10/10 PASS** | 使用正确包名重跑 |
| `ExportEngineParityTest` 选中 8 项 | **PASS** | 首轮 7/8 通过；`media3EngineMatchesLegacyAcrossSizes` 因后台冻结 watchdog 失败，前台拉起 Activity 后单跑 **PASS**（原始失败保留在 `device-correctness2.log`）；未重复执行 1/5/30 分钟方法（由性能矩阵覆盖） |
| `Phase105MediaSpecsDeviceTest` 竖屏取证 | **PASS** | 首次断言进度必须=100/必须 coded=720×1280 不成立，修正为契约范围（进度单调 0..100、显示尺寸按旋转计算）后通过；属于测试断言修正，非产品问题 |
| `Phase105ExportKillRecoveryDeviceTest` 真实强杀 | **PASS** | phase1 `Process crashed.`；phase2 恢复 `Interrupted` 且幂等、新导出 `Saved` 且 URI 可读 |
| `Phase105ExportKillRecoveryDeviceTest` 设备重启模式 | **PASS** | phase1 提交 120s 导出并在 Encoding progress≥3 时执行 `adb reboot`；重启后 `/proc/uptime=22.02s` 确认真实重启；phase2 全新进程 `restore()` 得到 `Interrupted(同一 taskId)` 且幂等，新导出 `Saved` 且 URI 可读；见 `reboot-test-summary.txt` 与 logs |
| Android main CI（`25845d4`） | success | run `50557888268`；JVM 787 项（同 SHA，前序阶段执行）通过 |

## 6. 视频产物验证（ffprobe + 关键帧）

所有产物使用 ffprobe 与关键帧人工检查，不以“文件存在”代替成功判定。原始 ffprobe 输出与 SHA-256 见 [media/](evidence/phase10-5/media/)、关键帧见 [keyframes/](evidence/phase10-5/keyframes/)。

| 验证点 | 结果 | 证据 |
|---|---|---|
| 1. MP4 容器正常 | PASS | 7 个产物 ffprobe 均可解析（`media-validation.txt`、各 `*.ffprobe.txt`） |
| 2. 视频流正常 | PASS | 全部 H.264 High yuv420p（1280×720 / 1920×1080 / 竖屏 coded 1280×720 rotation=90） |
| 3. 音轨正常 | PASS | 有音轨夹具输出 AAC LC（44.1kHz stereo / rotated 夹具 mono 与源一致）；noaudio 夹具输出确无音轨 |
| 4. 分辨率正确 | PASS | 720P、1080P、竖屏显示 720×1280（旋转元数据）均经 ffprobe/MediaExtractor 核对 |
| 5. 帧率正确 | PASS | 输出均 30/1 CFR；VFR 输入转 30fps；`ExportClipTest` 24fps 项目输出 24 帧/秒契约通过 |
| 6. 时长正确 | PASS | 产物时长 2.000/10.000/12.011/12.500/20.000s 与请求对齐；`ExportArtifactVerifierTest` 帧数/时长不变量通过 |
| 7. 旋转方向正确 | PASS | `p105_rotated.png` 视频区域为「绿顶/红底」；`VideoRegionExportTest` 旋转源导出通过 |
| 8. 非零起点正确 | PASS | `CompositionMediaRegressionTest` 5s→8s 输出 3s；`p105_danmu720` startUs=11s 时源 20.0s 事件映射到输出 9.0s |
| 9. 音画同步 | PASS | `p105_danmu720`：源 20.0s 红闪 → 输出帧 9.000/9.033/9.067s；同源 20.0s 音频标记 → PCM 峰值 9.030s（8.5s/9.5s 基线 RMS=0）；音视频轨道时长对齐（CompositionMediaRegressionTest） |
| 10. 弹幕与原片时间轴同步 | PASS | 关键帧人工检查：0.5s 显示「标记0/标记1」（起点前 10.25s 上下文，起点 11s）；9.06s 仍两行 + 红闪；9.7s 新增「标记2」（LRC 20.0s + offset 0.25s = 20.25s → 输出 9.25s），偏移仅应用一次；`Ux05OffsetClipExportTest` 通过 |

说明：
- 弹幕视觉检查基于真实导出 MP4 抽帧并人工查看（`danmu-0500.png`、`danmu-0906-pulse.png`、`danmu-0970-after.png`）；仅抽帧核对了本夹具的关键时间点，不是连续逐帧人工审阅。
- 竖屏产物采用 Media3 coded 1280×720 + rotation=90（显示 720×1280）；现代播放器/ffprobe 按显示方向解析。该行为与旧引擎 coded 720×1280 不同，记录为兼容性提示（未发现显示错误）。

## 7. 异常恢复矩阵

| 场景 | 结果 | 证据 / 说明 |
|---|---|---|
| 导出期间断网 | PASS | 飞行模式 `airplane_mode_on=1` 下导出 20s 720P 成功，产物 `p105_offline.mp4` 1280×720@30 + AAC stereo 20.000s；导出后飞行模式关闭（本应用导出为本地流程，不依赖网络） |
| 用户取消 | PASS | `ExportCoordinatorEngineTest.cancelsRunningExportAndLeavesNoResidue`、`cancelReachesTerminalStateWithinBudget`；`ExportEngineParityTest.media3EngineCancelLeavesNoOutput` 均通过（无残留文件/缓存） |
| 应用切后台 | PASS WITH NOTES | `exportKeepsProgressingWhileScreenOff`（熄屏期间前台服务导出持续推进并完成）+ `exportSurvivesConcurrentAudioPlayback` 通过；未通过 UI 手势另测“切到其他 App”场景，按熄屏/前台服务等价覆盖 |
| 应用进程强杀（真实进程级） | PASS | `Phase105ExportKillRecoveryDeviceTest`：120s 导出进入 Encoding progress≥3 时 `Process.killProcess`，`am instrument` 返回 `Process crashed.`；全新进程 `restore()` 得 `Interrupted(同一 taskId)` 且幂等，随后新导出 `Saved` 且相册 URI 可读，清理临时/已发布记录 |
| 设备重启（导出中断） | PASS | `Phase105ExportKillRecoveryDeviceTest` 重启模式：120s 导出进入 Encoding（progress≥3）后执行 `adb reboot`，重启后 `/proc/uptime=22.02s`；新进程 `restore()` 得到 `Interrupted(同一 taskId)` 且幂等，新导出 `Saved` 且相册 URI 可读；证据 [reboot-test-summary.txt](evidence/phase10-5/reboot-test-summary.txt) 与 `logs/phase105-reboot-phase1.log` / `phase105-reboot-phase2.log` |
| 存储空间不足 | NOT TESTED（真机） | 设备剩余 166GB；未做真实 ENOSPC 注入（风险不可控）；JVM `ExportFailuresTest` 覆盖 ENOSPC 分类与不发布逻辑，未重复替代真机结论 |
| 相册权限撤销 | NOT TESTED（真机） | Android 12 下发布自有 MediaStore 无需存储运行时权限；未撤销通知权限/模拟发布拒绝；JVM 失败分类覆盖 SecurityException/Permission |
| 重复点击导出 | PASS | `ExportCoordinatorEngineTest.duplicateSubmitKeepsSingleTaskThenAcceptsNewTask` 通过（单任务防重，结束后可接受新任务） |
| 导出失败后重试 | PASS WITH NOTES | 强杀恢复后重新提交导出成功；`ExportCoordinatorGateTest` 失败回滚不误删并发任务 Journal 通过；未单独做 UI 失败页重试点击真机用例 |
| 输出文件损坏 | PASS | `ExportArtifactVerifierTest` 8/8：错误规格、短/长/错帧率、不可读容器、流损坏、解码超时、取消均 fail-closed，不发布坏产物 |
| 原始素材被删除 | PASS WITH NOTES | `compositionSubmitRejectsUnavailableAssetAtEarliestStage`（提交时不可用被拒）通过；导出中通过租约/文件句柄持有源；未单独做“导出中途删除源文件”真机注入 |
| Media3 资源释放 | PASS | `repeatedExportsKeepResourcesBounded`（3 轮稳态 FD/线程/PSS 收敛）通过；取消路径 `transformer.cancel()` + `discardOutput` 后无残留；`ExportEngineParityTest` 取消无输出 |

半成品发布 / 文件覆盖 / 状态卡死 / 重复导出 / 误报成功：
- 半成品错误发布：`ExportCoordinator` 先写临时文件、产物校验通过后发布；强杀恢复为 `Interrupted`，不发布半成品（Phase105 强杀 + `restoreDeletesPendingGalleryRecordLeftByKilledProcess`）。
- 文件覆盖：默认输出名为秒级时间戳 + UUID，重名冲突走唯一命名；Cancel/失败清理不触碰已发布文件；重复提交拒绝第二个任务。
- 状态卡死：强杀后 `restore()` 置 `Interrupted` 并可接受新任务；取消到达终态；Journal 损坏/未知字段回落兼容。
- 资源泄漏：重复导出 3 轮热态 FD/线程/PSS 不增长；取消/失败释放编码器与临时文件。
- 误报成功：`ExportArtifactVerifier` 校验容器、视频/音频轨、帧数、时长、解码；不通过即 Failed。

## 8. 正式签名 RC 验收

| 检查项 | 结果 | 说明 |
|---|---|---|
| 1. Release 签名配置 | **FAIL / BLOCKED** | `app/build.gradle.kts` release 无 `signingConfig`；无 keystore/properties/环境变量 |
| 2. 签名证书指纹 | **FAIL / BLOCKED** | 无正式签名证书；`apksigner verify --print-certs` → DOES NOT VERIFY / Missing META-INF/MANIFEST.MF |
| 3. APK/AAB 正式构建 | PASS（未签名） | `assembleRelease`/`bundleRelease` BUILD SUCCESSFUL 4m50s；APK 44,453,982B SHA-256 `32033c5e...`；AAB 23,728,779B SHA-256 `acdb0ced...` |
| 4. 安装与升级 | **FAIL / BLOCKED** | 未签名 APK 安装失败 `INSTALL_PARSE_FAILED_NO_CERTIFICATES`；正式 RC 升级未测试 |
| 5. 权限配置 | PASS WITH NOTES | INTERNET、FOREGROUND_SERVICE、FOREGROUND_SERVICE_DATA_SYNC、FOREGROUND_SERVICE_MEDIA_PROCESSING、POST_NOTIFICATIONS、WRITE_EXTERNAL_STORAGE(maxSdk=28)；合并清单另含 ACCESS_NETWORK_STATE、WAKE_LOCK、DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION；未发现越权危险权限；正式 RC 安装后运行时权限行为未验证 |
| 6. 网络安全配置 | **FAIL** | Manifest `usesCleartextTraffic=true`；`network_security_config.xml` base-config 允许明文（Issue #117） |
| 7. 数据备份策略 | **FAIL** | `allowBackup=true`，backup/data_extraction rules 为占位模板，未排除草稿/偏好（Issue #117） |
| 8. Release 混淆与资源处理 | PASS WITH NOTES | R8 `minifyReleaseWithR8`、`lintVitalRelease` 通过；mapping 42MB，`GlUtil.deleteSyncObject` 9 处；资源优化/ABI 过滤为 arm64-v8a + armeabi-v7a；R8 运行时启动与 Release 媒体导出因未签名无法安装 → NOT TESTED |
| 9. 正式构建下的媒体导出 | **BLOCKED / NOT TESTED** | 正式签名 RC 缺失，无法安装验证；Debug main 等价媒体验证见 §4-§7 |
| 10. 正式构建下的 AI 功能入口 | **BLOCKED / NOT TESTED** | Release 默认 `AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED=false`、`AI_ALLOWED_HOST=""`；无法安装验证入口状态；需所有者明确正式构建参数 |

Release 审计原始证据：[release-build.log](evidence/phase10-5/release-build.log)、[release-artifacts-audit.txt](evidence/phase10-5/release-artifacts-audit.txt)、[release-config-audit.txt](evidence/phase10-5/release-config-audit.txt)。

## 9. 缺陷列表

| 级别 | ID / Issue | 描述 | 状态 |
|---|---|---|---|
| P0 | REL-P0-01 / [#116](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/116) | 正式签名资料缺失，无法生成可安装/升级的签名 RC；Phase 10.5 正式 RC 验收阻塞 | OPEN（BLOCKED，等待所有者提供签名资料） |
| P0 | REL-P0-02 | 正式签名 RC 上的安装/升级、R8 运行时、媒体导出与 AI 入口验收未完成（受 #116 阻塞） | OPEN（BLOCKED） |
| P1 | REL-P1-04 / [#117](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/117) | Release 清单允许明文流量（`usesCleartextTraffic=true` + network_security_config base true） | OPEN |
| P2 | REL-P2-06 / #117 | `allowBackup=true` 且备份/数据提取规则未显式排除草稿/偏好 | OPEN |
| P2 | REL-P2-02 | 真机 ENOSPC、相册权限撤销、导出中原片删除未注入；仅 JVM/既有等价测试覆盖 | OPEN（NOT TESTED 披露） |
| P2 | REL-P2-03 | 正式 RC 跨签名升级未演练（依赖正式签名） | OPEN（NOT TESTED） |
| P2 | 本报告 | 设备矩阵不完整：iQOO Neo 10 / OPPO PGFM10 未连接；Pixel API36 模拟器 `HVF error: HV_DENIED` | OPEN（NOT TESTED） |
| P3 | 本报告 | Media3 竖屏输出采用 coded 1280×720 + rotation=90（显示 720×1280），与旧引擎 coded 720×1280 不同；播放器按旋转显示正确，记录兼容性提示 | 记录 |
| 环境 | 本报告 | HarmonyOS 后台冻结 instrumentation 导致 Media3 watchdog 误报 `no output sample written in last 10000ms`；前台拉起 Activity 后不再复现，非产品缺陷 | 记录 |

未发现新的媒体导出逻辑 P0/P1 回归；本轮未修改生产代码或媒体引擎。既有发布报告中的 Backend/监控等非 Android 阻塞项不在本阶段范围内，未改动。

## 10. 原始测试数据与证据索引

- [device-info.txt](evidence/phase10-5/device-info.txt)：设备/SoC/ABI/编码器/电量/温度/存储/APK/未连接设备与模拟器失败日志。
- [device-test-summary.txt](evidence/phase10-5/device-test-summary.txt)：设备测试批次结果、环境冻结说明、重跑记录。
- [performance-matrix.csv](evidence/phase10-5/performance-matrix.csv) + [matrix-config.json](evidence/phase10-5/matrix-config.json) + [logs/run-matrix.log](evidence/phase10-5/logs/run-matrix.log)：每轮耗时、实时倍率、帧数、产物 sha/大小/码率、编码器、完整资源采样（CPU/PSS/native/graphics/FD/线程/热态/电量/温度）。
- [media/](evidence/phase10-5/media/)：7 个规格产物 MP4、逐个 ffprobe 文本、`media-validation.txt`、`sha256sums.txt`。
- [keyframes/](evidence/phase10-5/keyframes/)：弹幕 720P 0.5s/9.06s/9.7s 关键帧、1080P、VFR、无音轨、旋转、断网、竖屏关键帧 PNG。
- [logs/](evidence/phase10-5/logs/)：设备正确性批跑、格式/平价测试、竖屏取证、强杀 phase1/2、各 gate 导出与设备重启恢复日志。
- [release-build.log](evidence/phase10-5/release-build.log)、[release-artifacts-audit.txt](evidence/phase10-5/release-artifacts-audit.txt)、[release-config-audit.txt](evidence/phase10-5/release-config-audit.txt)：Release 构建、签名校验、包清单、ABI、R8 mapping、明文/备份配置。
- 生成脚本：`docs/optimization/phase-10.5/run_matrix.py`、`make_long_fixture.py`、`make_drift_fixture.py`（未修改）。
- 本轮真实付费 AI 调用：0 次；未访问生产数据/OSS/服务器；未自动发布/合并。

## 11. 未完成事项与限制

1. **正式签名资料缺失**：需所有者提供/授权 keystore、alias、口令与正式 Release 构建参数；在正式签名 RC 上重跑安装/升级、R8 启动、媒体导出、AI 功能入口与跨签名升级演练。
2. **设备矩阵**：iQOO Neo 10、OPPO PGFM10 未连接；Pixel API 36 模拟器因 HVF 无法启动；需在其他可用设备/环境中补测并核对 Media Codec 差异。
3. **长时长**：60/120/180 分钟 720P 未在本轮 main 复测；1080P 仅 1 分钟单轮；长时 1080P/竖屏/旋转/VFR/HDR 组合未测。
4. **异常注入**：真实 ENOSPC、相册发布权限拒绝/撤销、导出过程中源文件删除、导出中设备重启/断线恢复（若本轮未完成设备重启项将在此明确）；这些仅有 JVM 分类或等价设计/脚本覆盖。
5. **Release 安全配置**：明文流量与备份策略需修复或所有者书面接受（#117）。
6. **剪映/相册手工验证**：本阶段未重复执行剪映手工导入；本轮媒体产物仅做了本地 ffprobe/关键帧与既有相册发布测试，未在剪映里人工导入当前产物。
7. **性能承诺**：本报告仅报告单台 NOH-AN00 Debug 环境实测中位数/单轮结果，不代表其他设备或正式 RC 的性能承诺；合成夹具为压力样本，不是真实长直播回放。

## 12. 放行建议（最小路径）

1. 所有者提供正式签名资料并明确 Release 构建参数；修复或书面接受 `#117` 明文/备份配置。
2. 用正式签名构建 RC（APK/AAB），记录证书指纹与 SHA-256；完成安装/升级、R8 启动、Release 媒体导出与 AI 入口验证。
3. 在可用 iQOO Neo 10 / OPPO PGFM10 / Pixel API 36 或其他设备补跑关键规格与性能抽样；NOH-AN00 以正式 RC 复跑 1/5/30 分钟多轮与长时抽样。
4. 补做真实 ENOSPC/权限撤销/源删除等故障注入，或由所有者明确接受对应风险；复测 60/120 分钟（及可用 180 分钟）长视频。
5. 更新本报告与证据后重新申请发布审批。本轮结论保持 **NO-GO**。
