# UX-03-03-B-05 设备测试矩阵

- 初始验收基线：`1d2c6cc0f997591e3a66541df85d33d593ee2792`（第 1-6 节历史记录）
- 最终验收收尾基线：`5677c01d16d1fc7defa60d48223513ea720f04f0`（最终构建复验见第 7 节）
- 测试日期：2026-12-16
- 最终构建 APK：Debug `5195a120d081aedeafece7827f47ef5a4af18fff46a2d199a85c91b572f9c033`；AndroidTest `2828ce7b42638e6765d73dc535faf6108f1d765f72ee849c59d60553f86dfc8c`
- 证据根目录：`docs/optimization/ux-03-03-b-05/evidence/`
- 候选 Registry 记录：`docs/optimization/ux-03-03-b-05/candidate-registry-records.json`（旧构建候选已标注过期；最终构建候选待人工审核，未写入正式 Registry）
- 2026-12-19 补充：HUAWEI NOH-AN00 720p@30 PureDanmu/Composition 真机取证通过并纳入正式内置 Registry，见 `04-noh-an00-registry-approval-20261219.md`

## 1. 设备与环境

| 角色 | 设备 | 系统 / API | Build Fingerprint | AVC 编码器（实际枚举） | 状态 |
| --- | --- | --- | --- | --- | --- |
| 主测设备 | iQOO Neo 10（vivo V2463A / PD2463） | Android 17 / API 37 | `vivo/PD2463/PD2463:17/CP2A.260605.016_V000L1/261119012143:user/release-keys` | `c2.qti.avc.encoder`(HW)、`OMX.qcom.video.encoder.avc`(HW)、`c2.android.avc.encoder`(SW)、`OMX.google.h264.encoder`(SW) | 已测（中途 USB 断开一次） |
| 兼容设备 | HUAWEI NOH-AN00 | Android 12 / API 31 | `HUAWEI/NOH-AN00/HWNOH:12/HUAWEINOH-AN00/104.2.0.196C00:user/release-keys` | `OMX.hisi.video.encoder.avc`(HW)、`c2.android.avc.encoder`(SW)、`OMX.google.h264.encoder`(SW) | 已测 |
| 兼容设备 | OPPO PGFM10 | Android 16 / API 36 | — | — | NOT TESTED（本轮未连接） |
| 逻辑回归 | Pixel 模拟器 | — | — | — | NOT TESTED（本轮模拟器未启动成功；UI 逻辑回归由 NOH-AN00 完成） |

环境指纹（`media3Version=1.11.1`、`pipelineVersion=1`）来自真机取证结果 `result.json.environment`。

> iQOO 环境注意：该机 `cached_apps_freezer` 会在 instrumentation 进程没有前台可见 Activity 时冻结进程（`wchan=do_freezer_trap`，与 Phase 10.5 E5 记录一致）。
> 本轮长耗时性能用例通过 shell 在用例启动约 2.5s 后拉起 `MainActivity` 保持进程前台完成；这是测量环境规避，不改变被测导出逻辑。
> 该规避不适用于 Compose UI 测试（测试自身需要控制 Activity），iQOO 的 UI 用例在规避前全部挂起且随后设备断开，因此 iQOO UI 项记为 BLOCKED。

## 2. A. UI 与用户操作

| 验收项 | iQOO Neo 10 (API 37) | NOH-AN00 (API 31) | OPPO (API 36) | Pixel 模拟器 | 证据 |
| --- | --- | --- | --- | --- | --- |
| 输出规格浮层、分辨率/FPS 选择、加载/失败/待决五态 | BLOCKED（UI 仪器化挂起，未取得通过证据） | PASS（OutputSpecOverlayTest 9/9） | NOT TESTED | NOT TESTED | `evidence/device/noh-OutputSpecOverlayTest.log`、`ui-OutputSpecOverlayTest.log`（iQOO 挂起原始输出） |
| 能力状态与真实导出门禁、警告确认/取消/关闭 | BLOCKED（UI）；导出门禁逻辑见 B 组 | PASS（EditorCapabilityUiTest 2/2；OutputSpecOverlayTest 9/9） | NOT TESTED | NOT TESTED | `evidence/device/noh-EditorCapabilityUiTest.log` |
| 项目级 FPS 持久化与重启恢复 | BLOCKED（UI） | PASS（ProjectFrameRateViewModelPersistenceTest 5/5） | NOT TESTED | NOT TESTED | `evidence/device/noh-ProjectFrameRateViewModelPersistenceTest.log` |
| 自定义规格与比例变更确认 | BLOCKED（UI） | PASS（OutputSpecOverlayTest 9/9） | NOT TESTED | NOT TESTED | 同上 + `evidence/ui-screenshots-noh/` |
| 24/25 FPS 当前禁用策略 | 主机 JVM 通过；UI BLOCKED | PASS（JVM + UI 禁用态仍生效） | NOT TESTED | NOT TESTED | `ExportPolicyResolverTest.fpsGateBlocksUnmatched24And25AcrossQueryStatesAndSpecCategories`、`OutputSpecPresentationTest.frameRateGateDisables24And25UnlessCurrentSpecIsVerifiedAndAllowed`、`OutputSpecOverlayTest` |
| UI 状态截图（7 张） | 无（BLOCKED） | PASS（Ux03B03EvidenceTest 7/7） | NOT TESTED | NOT TESTED | `evidence/ui-screenshots-noh/01..07-*.png`、`evidence/device/noh-Ux03B03EvidenceTest.log` |

结论：UI 逻辑回归在 NOH-AN00（API 31）全部通过；主测设备 iQOO 的 UI 仪器化未取得通过证据（BLOCKED），不能视为通过。

## 3. B. 导出验证

说明：真机导出取证由新增的 `B05AcceptanceTest` 驱动生产引擎（Legacy / Media3 纯弹幕 / Media3 完整合成），并使用生产 `ExportArtifactVerifier.inspectContainer`、同参数 FFmpeg 完整解码与真实 `GalleryPublisher`；`ExportCoordinatorGateTest` / `ExportEncoderCaptureTest` 覆盖协调器路径 A/B 与门禁；测试夹具 Registry 仅用于门禁逻辑测试，未作为正式验证记录。每个取证单元原始 JSON 与 logcat 在 `evidence/perf/<cell>/`。

### 3.1 导出功能矩阵（真机）

| 验收项 | iQOO Neo 10 | NOH-AN00 | 证据 |
| --- | --- | --- | --- |
| Legacy 纯弹幕（720p@30） | PASS（路径 A/B；实际 `c2.qti.avc.encoder`；1/5/30 分钟均通过） | PASS（路径 A/B；实际 `OMX.hisi.video.encoder.avc`；1 分钟通过） | `perf/legacy-pure-720p30-path{A,B}`、`perf/perf-{1,5,30}m-legacy-pure-720p30`、`noh-legacy-pure-720p30-pathA`、`noh-perf-1m-pure-720p30` |
| Media3 纯弹幕（720p/1080p@30） | PASS（路径 A/B；1 分钟 720p/1080p 通过） | PASS（路径 A/B；1 分钟 720p 通过） | `perf/media3-pure-720p30-pathA`、`media3-pure-1080p30-pathB`、`perf-1m-pure-*`、`noh-media3-pure-*` |
| Media3 完整合成（720p/1080p@30） | PASS（有音轨/无音轨；路径 A/B；1/5/30 分钟；30 分钟 720p/1080p 均通过） | PASS（有音轨/无音轨；路径 A/B；1 分钟 720p 通过） | `perf/media3-comp-720p30-{audio,noaudio,pathA}*`、`perf/perf-{1,5,30}m-comp-*`、`noh-media3-comp-*` |
| 路径 A 指定编码器与实际身份核验 | PASS（Legacy 纯弹幕、Media3 纯弹幕、Media3 合成均指定并核验 `c2.qti.avc.encoder`） | PASS（指定并核验 `OMX.hisi.video.encoder.avc`） | `ExportEncoderCaptureTest` 6/6（两端）、`ExportCoordinatorGateTest` 20/20（两端）、B-05 路径 A 单元 |
| 路径 B 警告确认与实际编码器记录 | PASS（20/20 + 6/6 + B-05 实际编码器捕获） | PASS（20/20 + 6/6 + B-05 实际编码器捕获） | `evidence/device/noh-ExportCoordinatorGateTest.log`、`noh-ExportEncoderCaptureTest.log`、`export-*.log` |
| 不支持 / 待决规格禁止导出 | 主机 JVM PASS；真机导出门禁 PASS | PASS（JVM + 真机 GateTest 20/20） | `ExportPolicyResolverTest` 9/9、`ExportCoordinatorGateTest`、`CapabilityQueryCoordinatorTest` 34/34 |
| 480p（854x480@30） | PASS（`c2.qti.avc.encoder`，854x480） | **FAIL**（实际 `OMX.hisi` 输出 856x480，`video-width-mismatch:856:expected=854`，生产验证 fail-closed 阻断发布） | `perf/media3-pure-480p30-pathB/result.json`、`perf/noh-media3-pure-480p30-pathB/result.json` |
| 50 FPS（720p@50 纯弹幕） | PASS（`c2.qti`，1500/1500 帧） | PASS（`OMX.hisi`，1500/1500 帧） | `perf/media3-pure-720p50-pathB`、`noh-media3-pure-720p50-pathB` |
| 60 FPS（720p@60） | PASS（纯弹幕 3600/3600 帧；完整合成 3600/3600 帧） | PASS（纯弹幕 3600/3600 帧）；合成 60 FPS NOT TESTED | `perf/media3-{pure,comp}-720p60-pathB`、`noh-media3-pure-720p60-pathB` |
| VFR 源（`video/vfr_20fps.mp4`）完整合成 | PASS | PASS | `perf/media3-comp-vfr-720p30-pathB`、`noh-media3-comp-vfr-720p30-pathB`（含 `artifact.mp4`） |
| 旋转源（`video/rotation_90.mp4`）完整合成 | PASS | PASS | `perf/media3-comp-rotated-720p30-pathB`、`noh-media3-comp-rotated-720p30-pathB`（含 `artifact.mp4`） |
| 非整秒裁剪（650ms→1651ms，1001ms@30fps） | Legacy：`ExportClipTest` PASS（31 帧）；**Media3 纯弹幕/合成 FAIL**（实际 30 帧，期望 31，`video-frame-count-mismatch:actual=30:expected=31:missing=1:extra=0`） | 同左：Legacy PASS；**Media3 纯弹幕/合成 FAIL**（30/31） | `perf/media3-{pure,comp}-trim-nonint-720p30-pathB/result.json`、`perf/noh-media3-{pure,comp}-trim-nonint-720p30-pathB/result.json`、`evidence/device/noh-ExportClipTest.log` |
| 连续导出、任务取消、失败重试、临时文件清理 | 部分：B-05 29 个单元顺序执行均清理临时文件与相册行；协调器全量用例 **BLOCKED**（执行中设备 USB 断开，日志仅首个用例通过） | PASS：ExportCoordinatorEngineTest 14/14（含 `cancelsRunningExportAndLeavesNoResidue`、`cancelReachesTerminalStateWithinBudget` 请求 8ms/收口 408ms、`repeatedExportsKeepResourcesBounded`、恢复标记/清理、重复提交、并发音频等） | `evidence/device/noh-ExportCoordinatorEngineTest.log`、`noh-ExportCoordinatorEngineTest-logcat.txt`、`export-ExportCoordinatorEngineTest.log`（iQOO 中断原始输出） |
| 熄屏导出进度 | NOT TESTED（iQOO 环境冻结；未在规避条件下单独复测） | PASS（NOH 套件内含 `exportKeepsProgressingWhileScreenOff`） | 同上 |

### 3.2 仪器化回归汇总

| 测试类 | iQOO Neo 10 | NOH-AN00 | 证据 |
| --- | --- | --- | --- |
| OutputSpecOverlayTest | BLOCKED（挂起，无结果） | PASS 9/9 | `evidence/device/noh-OutputSpecOverlayTest.log` |
| EditorCapabilityUiTest | BLOCKED（挂起，无结果） | PASS 2/2 | `evidence/device/noh-EditorCapabilityUiTest.log` |
| ProjectFrameRateViewModelPersistenceTest | BLOCKED（挂起，无结果） | PASS 5/5 | `evidence/device/noh-ProjectFrameRateViewModelPersistenceTest.log` |
| Ux03B03EvidenceTest | BLOCKED（挂起，无结果） | PASS 7/7 | `evidence/device/noh-Ux03B03EvidenceTest.log`、`evidence/ui-screenshots-noh/` |
| ExportArtifactVerifierTest | PASS 8/8 | PASS 8/8 | `export-ExportArtifactVerifierTest.log`、`noh-ExportArtifactVerifierTest.log` |
| ExportEncoderCaptureTest | PASS 6/6 | PASS 6/6 | `export-ExportEncoderCaptureTest.log`、`noh-ExportEncoderCaptureTest.log` |
| ExportCoordinatorGateTest | PASS 20/20 | PASS 20/20 | `export-ExportCoordinatorGateTest.log`、`noh-ExportCoordinatorGateTest.log` |
| ExportClipTest | PASS 3/3 | PASS 3/3 | `export-ExportClipTest.log`、`noh-ExportClipTest.log` |
| CompositionMediaRegressionTest | PASS 2/2 | PASS 2/2 | `export-CompositionMediaRegressionTest.log`、`noh-CompositionMediaRegressionTest.log` |
| PureDanmuWithVideoTest | PASS 1/1 | PASS 1/1 | `export-PureDanmuWithVideoTest.log`、`noh-PureDanmuWithVideoTest.log` |
| VideoRegionExportTest | PASS 9/9 | PASS 9/9 | `export-VideoRegionExportTest.log`、`noh-VideoRegionExportTest.log` |
| VideoEngineTest | 未运行 | PASS 5/5 | `noh-VideoEngineTest.log` |
| ExportCoordinatorEngineTest | BLOCKED（设备断开，1/14 通过后中断） | PASS 14/14 | `export-ExportCoordinatorEngineTest.log`、`noh-ExportCoordinatorEngineTest.log` |
| ExportEngineParityTest | 未运行 | 9/10 方法完成通过，30 分钟方法在 240s 超时（NOT TESTED） | `noh-ExportEngineParityTest.log`（9 个 `.` 后超时） |
| B05AcceptanceTest 取证单元 | 27 PASS / 2 FAIL（共 29） | 14 PASS / 3 FAIL（共 17） | `evidence/perf/*/result.json` |

夹具 Registry 说明：`ExportCoordinatorGateTest` 的路径 A 夹具用例仅在设备存在夹具编码器时执行；本轮真机路径 A 证据来自 `ExportEncoderCaptureTest` 与 `B05AcceptanceTest` 使用设备实际编码器的核验，候选记录未引用夹具结果。

## 4. C. 产物质量

| 检查项 | iQOO Neo 10 | NOH-AN00 | 说明 / 证据 |
| --- | --- | --- | --- |
| 实际编码器、分辨率、MIME（H.264 MP4） | PASS | PASS | `result.json.encoder` / `container`；实际编码器见 B 组；生产容器验证通过（除 480p NOH 与非整秒裁剪 N1） |
| 实际 FPS、帧数、PTS、输出时长 | PASS（非裁剪场景） | PASS（非裁剪场景） | 30 分钟 720p/1080p 均 54000/54000 帧、`actualDurationUs=1799999900` vs `targetDurationUs=1800000000`（差值 -100us）；平均观测 FPS=30.000001；PTS 严格递增、无重复/非单调 |
| FFmpeg 完整解码 | PASS（所有通过单元） | PASS（所有通过单元） | `decode.command` 为生产同参数 `-v error -xerror -i <artifact> -f null -`；`decode.passed=true`，`reportedVideoFrames` 与帧数一致（见 result.json） |
| 有音轨 / 无音轨 | PASS（720p 有音轨/无音轨） | PASS（720p 有音轨/无音轨） | 无音轨单元 `audio=NONE` 验证通过（`media3-comp-720p30-noaudio-pathB`、`noh-media3-comp-720p30-noaudio-pathB`） |
| VFR 源 / 旋转源 | PASS | PASS | 完整合成 3 秒，容器验证与 FFmpeg 完整解码均通过；归档 `artifact.mp4` 见对应目录（NOH） |
| 同帧数但时间轴异常反例 | 逻辑回归 PASS（JVM）；真机独立反例 NOT TESTED | 逻辑回归 PASS（JVM）；真机独立反例 NOT TESTED | `ExportVerificationTest` 6/6、`BootstrapPtsInspectorTest` 4/4 覆盖重复/非单调/额外帧观察且不发明阈值；播放器级反例本轮未构造 |
| 非整秒裁剪 | **FAIL**（Media3 30/31 帧） | **FAIL**（Media3 30/31 帧） | 见 B 组缺陷 N1；Legacy 通过 |
| 相册播放及剪映导入（人工） | NOT TESTED | NOT TESTED | 已自动验证相册发布返回 URI 可读，随后删除测试记录；未进行人工播放与剪映导入 |
| CFR/VFR 语义与容差阈值 | PENDING | PENDING | 未自行设置数值门限；`container.frameRateTolerancePolicy=PENDING` |

## 5. D. 性能与稳定性

主测设备 iQOO Neo 10 完成 1 / 5 / 30 分钟组合；NOH-AN00 补充 1 分钟对照。完整统计见 `performance-summary.csv`。

### 5.1 iQOO Neo 10（720p/1080p@30；时间单位 ms；来源 `evidence/perf/perf-*/result.json`）

| 用例 | 规格/模式 | 编码 | Extractor 扫描 | FFmpeg 完整解码 | 相册发布 | 流水线总耗时 | 峰值 PSS | 电池温度/热状态 | 实际帧数 | 产物字节 |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | --- | --- | ---: |
| perf-1m-comp-720p30 | 720p@30 合成 | 5,028 | 464 | 766 | 66 | 6,356 | 205,366 KB | 30.7→31.1°C / 0→0 | 1800/1800 | 4,560,640 |
| perf-1m-comp-1080p30-r3 | 1080p@30 合成 | 6,858 | 479 | 1,266 | 45 | 8,677 | 292,559 KB | 31.2°C / 0 | 1800/1800 | 6,737,771 |
| perf-1m-pure-720p30 | 720p@30 纯弹幕(Media3) | 3,509 | 213 | 768 | 57 | 4,584 | 149,307 KB | 31.1°C / 0 | 1800/1800 | 4,585,614 |
| perf-1m-pure-1080p30-r3 | 1080p@30 纯弹幕(Media3) | 4,695 | 247 | 6,884* | 29 | 11,884* | 191,672 KB | 31.2°C / 0 | 1800/1800 | 6,687,151 |
| perf-1m-legacy-pure-720p30 | 720p@30 纯弹幕(Legacy) | 4,145 | 65 | 768 | 45 | 5,062 | 121,167 KB | 31.1°C / 0 | 1800/1800 | 3,153,690 |
| perf-5m-comp-720p30 | 720p@30 合成 | 21,495 | 2,781 | 3,774 | 70 | 28,149 | 273,011 KB | 31.2→32.4°C / 0→0 | 9000/9000 | 22,787,095 |
| perf-5m-comp-1080p30 | 1080p@30 合成 | 28,708 | 2,726 | 7,035 | 62 | 38,566 | 283,475 KB | 32.4→33.4°C / 0→1 | 9000/9000 | 34,587,679 |
| perf-5m-legacy-pure-720p30 | 720p@30 纯弹幕(Legacy) | 19,209 | 332 | 3,019 | 64 | 22,659 | 192,836 KB | 33.4°C / 1 | 9000/9000 | 16,923,218 |
| perf-30m-comp-720p30 | 720p@30 合成 | 109,878 | 13,797 | 26,579 | 222 | 150,516 | 302,593 KB | 34.6°C / 2 | 54000/54000 | 138,785,420 |
| perf-30m-comp-1080p30 | 1080p@30 合成 | 173,516 | 18,932 | 51,386 | 394 | 244,271 | 369,712 KB | 36.1→37.1°C / 2→3 | 54000/54000 | 210,105,349 |
| perf-30m-legacy-pure-720p30 | 720p@30 纯弹幕(Legacy) | 123,515 | 2,476 | 22,585 | 205 | 148,829 | 203,204 KB | 38.1°C / 2 | 54000/54000 | 102,960,159 |

\* `perf-1m-pure-1080p30-r3` 在拉起主界面前被 iQOO 冻结约 6s，`ffmpegFullDecode`/`pipelineWall` 包含冻结等待时间，不作为干净解码性能；该单元编码耗时 4,695ms 与其他 1080p 单元一致。干净 1080p 对照见 `perf-1m-comp-1080p30-r3`。

### 5.2 NOH-AN00 对照（1 分钟，720p@30）

| 用例 | 模式 | 编码 | 扫描 | FFmpeg 解码 | 发布 | 总耗时 | 峰值 PSS | 温度/热状态 | 帧数 |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | --- | --- |
| noh-perf-1m-comp-720p30 | 合成 | 15,659 | 1,056 | 2,040 | 162 | 18,986 | 252,043 KB | 27.0°C / 0 | 1800/1800 |
| noh-perf-1m-pure-720p30 | 纯弹幕(Media3) | 11,800 | 636 | 1,799 | 146 | 14,465 | 155,567 KB | 27.0°C / 0 | 1800/1800 |

### 5.3 稳定性与取消

- NOH-AN00 `ExportCoordinatorEngineTest` 14/14 通过：覆盖连续/重复导出资源有界、取消收口（日志实测 `requestMs=8`、`settledMs=408`、终态 `Cancelled`）、恢复时清理未完成相册记录、恢复标记中断、重复提交、并发音频播放、熄屏导出进度、通知进度、引擎默认/切换。
- iQOO 的协调器取消/恢复全量用例因设备断开**未完成（BLOCKED）**，不能据此认为 iQOO 通过；iQOO 的 B-05 顺序导出单元均记录 `cleanup.deleted=true` 与相册删除行数，但不等价于协调器取消收口验证。
- 所有通过单元临时文件 `cache/comments-<taskId>.mp4` 已删除，测试相册项已删除；NOH 4 份代表性原始产物保留在 `evidence/perf/noh-*/artifact.mp4`，SHA-256 与 `result.json.artifact.sha256` 一致。

## 6. E. 遗留问题与新增缺陷

见 `03-legacy-issues-review.md`。本轮新增需关注缺陷：

1. **N1（建议 P1）**：Media3 引擎非整秒裁剪（650ms→1651ms，1001ms@30fps）实际输出 30 帧而计划 31 帧；生产容器验证返回 `video-frame-count-mismatch`，导致 Media3 导出 fail-closed 阻断。iQOO（API 37 / c2.qti）与 NOH（API 31 / OMX.hisi）均复现；Legacy 通过。涉及 `Media3ExportEngine` 裁剪末帧对齐与验证器期望帧数语义。
2. **N2（建议 P1）**：NOH-AN00 上 854x480@30 Media3 纯弹幕导出，声明查询返回 `Supported(OMX.google.h264.encoder, c2.android.avc.encoder)`，实际 Media3 选择 `OMX.hisi.video.encoder.avc` 并输出 856x480，生产容器验证报 `video-width-mismatch:856:expected=854` 阻断发布；iQOO 同规格正常（854x480）。涉及引擎编码器选择未与声明可用编码器集合对齐 / 非 16 对齐宽度的设备兼容。
3. **N3（环境/流程 P2）**：iQOO `cached_apps_freezer` 会冻结无前台 Activity 的仪器化进程；本轮通过拉起 MainActivity 完成长耗时测量。UI 仪器化在主测设备因此未通过，需要在后续以可行环境或调整测试宿主方式补测。

## 7. 最终验收收尾复验（最终构建 `5677c01`，iQOO Neo 10 / Android 17 / API 37）

- 设备：vivo V2463A（iQOO Neo 10），Build fingerprint `vivo/PD2463/PD2463:17/CP2A.260605.016_V000L1/261119012143:user/release-keys`，Display ID `PD2463E_A_17.2.10.3.W10`，1080×2376。
- APK：Debug `5195a120d081aedeafece7827f47ef5a4af18fff46a2d199a85c91b572f9c033`；AndroidTest `2828ce7b42638e6765d73dc535faf6108f1d765f72ee849c59d60553f86dfc8c`。
- 门禁：JVM 546/0 fail；`assembleDebug`、`assembleDebugAndroidTest`、`lintDebug`（0 errors / 110 warnings / 1 hint）全部成功；CI run `49824205056`（`5677c01`）completed/success。

### 7.1 N1 非整秒裁剪（650ms→1651ms，1280×720@30，预期 31 帧）

| 项目 | 纯弹幕 | 完整合成 |
| --- | --- | --- |
| 任务 ID | final-iqoo-n1-pure | final-iqoo-n1-comp |
| 引擎/路径 | Media3 / B | Media3 / B |
| 实际帧数/预期 | 31/31 PASS | 31/31 PASS |
| 实际编码器 | c2.qti.avc.encoder | c2.qti.avc.encoder |
| PTS 首→末 (us) | 0 → 1,000,000 | 0 → 1,000,000 |
| 间隔分布 | 33333×20 / 33334×9 | 33333×20 / 33334×9 |
| 严格递增 / 重复 / 非单调 | true / 0 / 0 | true / 0 / 0 |
| target/actual 时长 (us) | 1,001,000 / 1,033,300 | 1,001,000 / 1,033,300 |
| 容器验证 / FFmpeg 完整解码 | 通过 / returnCode=0 | 通过 / returnCode=0 |
| 相册发布 / 临时文件清理 | 可读 / 已删除 | 可读 / 已删除 |
| 结论 | **PASS** | **PASS** |
| 证据 | `evidence/perf/final-iqoo-n1-pure/result.json` | `evidence/perf/final-iqoo-n1-comp/result.json` |

### 7.2 N2 规格与编码器身份（Media3 路径 B，2s，预期 60 帧）

| 用例 | 任务 ID | 规格/模式 | 实际输出/帧数 | 首→末 PTS (us) | 时长 actual/target (us) | 实际编码器 | 容器/FFmpeg 解码/发布/清理 | 结论 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 480p 纯弹幕 | final-iqoo-n2-480p-pure-B | 854×480@30 PureDanmu | 854×480，60/60 | 0→1,966,666 | 2,000,000 / 2,000,000 | c2.qti.avc.encoder | 通过 / 通过(0) / 可读 / 已删 | PASS |
| 480p 合成 | final-iqoo-n2-480p-comp-B | 854×480@30 Composition | 854×480，60/60 | 0→1,966,666 | 2,000,000 / 2,000,000 | c2.qti.avc.encoder | 通过 / 通过(0) / 可读 / 已删 | PASS |
| 720p 纯弹幕 | final-iqoo-n2-720p-pure-B | 1280×720@30 PureDanmu | 1280×720，60/60 | 0→1,966,666 | 2,000,000 / 2,000,000 | c2.qti.avc.encoder | 通过 / 通过(0) / 可读 / 已删 | PASS |
| 720p 合成 | final-iqoo-n2-720p-comp-B | 1280×720@30 Composition | 1280×720，60/60 | 0→1,966,666 | 2,000,000 / 2,000,000 | c2.qti.avc.encoder | 通过 / 通过(0) / 可读 / 已删 | PASS |
| 1080p 纯弹幕 | final-iqoo-n2-1080p-pure-B | 1920×1080@30 PureDanmu | 1920×1080，60/60 | 0→1,966,666 | 2,000,000 / 2,000,000 | c2.qti.avc.encoder | 通过 / 通过(0) / 可读 / 已删 | PASS |
| 1080p 合成 | final-iqoo-n2-1080p-comp-B | 1920×1080@30 Composition | 1920×1080，60/60 | 0→1,966,666 | 2,000,000 / 2,000,000 | c2.qti.avc.encoder | 通过 / 通过(0) / 可读 / 已删 | PASS |

产物字节/SHA：480p pure 417,188/`d1331dc1…`；480p comp 416,376/`45f48953…`；720p pure 425,884/`36c4b3fd…`；720p comp 423,986/`9f1609ee…`；1080p pure 440,643/`f84b8a51…`；1080p comp 438,465/`19ccc424…`。完整值见 `result.json.artifact.sha256`。

### 7.3 路径 A / 路径 B / 空候选与契约

| 检查 | 用例 | 结果 | 证据 |
| --- | --- | --- | --- |
| 路径 A Media3 纯弹幕 720p | final-iqoo-pathA-pure-720p | 期望/实际均 `c2.qti.avc.encoder`，60/60，PASS | `evidence/perf/final-iqoo-pathA-pure-720p/result.json` |
| 路径 A Media3 合成 720p | final-iqoo-pathA-comp-720p | 期望/实际均 `c2.qti.avc.encoder`，60/60，PASS | `evidence/perf/final-iqoo-pathA-comp-720p/result.json` |
| 路径 A Legacy 纯弹幕 720p | final-iqoo-pathA-legacy-720p | 期望/实际均 `c2.qti.avc.encoder`，60/60，PASS | `evidence/perf/final-iqoo-pathA-legacy-720p/result.json` |
| 路径 A 无回退 | final-iqoo-pathA-invalid-encoder | 期望 `does.not.exist.avc` → encode 阶段失败，无编码器/无产物/未发布/清理完成；未回退 | `evidence/perf/final-iqoo-pathA-invalid-encoder/result.json` |
| 路径 A/B 单元与门禁 | ExportEncoderCaptureTest 6/6、ExportCoordinatorGateTest 20/20 | PASS | `evidence/device/final-iqoo-ExportEncoderCaptureTest.log`、`final-iqoo-ExportCoordinatorGateTest.log` |
| 路径 B 无静默降级 | 6 组 N2 单元实际尺寸=请求尺寸、容器失败列表为空；格式回退关闭 | PASS | 同 7.2 |
| 路径 B 空编码器候选 | final-iqoo-pathB-empty-candidates-rate（1280×720@100000fps、16ms） | encode 阶段失败（Codec exception），bytes=0、未发布、临时文件已删；无降级 | `evidence/perf/final-iqoo-pathB-empty-candidates-rate/result.json` |
| QueryFailed 契约 | 设备侧自然触发无法构造（NOT TESTED）；JVM 契约测试通过 | `CapabilityQueryEvaluatorTest`、`ExportAuthorizationEvaluatorTest`、`ExportPolicyGateTest`、`VerifiedRecordLookupTest` 全量通过（JVM 546 tests） | `evidence/gradle/gradle-final-build-5677c01.log` |
| 空候选契约 | 完整扫描无支持编码器 → `Unsupported`；空完整扫描 `Unsupported` 非 `QueryFailed`（`CapabilityQueryEvaluatorTest`）；设备侧空候选 fail-closed 如上 | 符合既有契约 | 同左 |

### 7.4 主设备其他回归（最终构建 iQOO）

| 测试类 | 结果 | 证据 |
| --- | --- | --- |
| ExportCoordinatorEngineTest（关键路径/取消/恢复/连续导出/熄屏/并发音频等 14 用例） | **PASS 14/14**（79.8s，使用前台保持规避 vivo 冻结） | `evidence/device/final-iqoo-ExportCoordinatorEngineTest.log` |
| ExportCoordinatorGateTest | PASS 20/20 | `evidence/device/final-iqoo-ExportCoordinatorGateTest.log` |
| ExportEncoderCaptureTest | PASS 6/6 | `evidence/device/final-iqoo-ExportEncoderCaptureTest.log` |
| B05AcceptanceTest 最终构建单元 | 12 PASS（N1×2、N2×6、路径 A×3、带音轨产物×1）+ 3 预期 fail-closed/观察（路径 A 无效编码器、路径 B 空候选、2160×4096 自定义尺寸观察）；无阻塞性失败 | `evidence/perf/final-iqoo-*/result.json` |

### 7.5 人工项与额外观察

| 项目 | 结果 | 说明 |
| --- | --- | --- |
| 相册播放（人工） | MANUAL_REQUIRED | 自动验证发布 URI 可读并已删除测试相册行 |
| 音画表现（人工听感/同步） | MANUAL_REQUIRED | 自动：归档 `evidence/perf/final-iqoo-comp-audio-artifact/artifact.mp4`（SHA-256 `f5808e55…`）；主机 ffprobe 显示 video h264 1280×720 30fps 90 帧 3.000s + audio aac 130 帧 2.995s；主机 ffmpeg 完整解码退出 0 |
| 末帧表现（人工视觉） | MANUAL_REQUIRED | 自动：N1 31/31 帧、末帧 PTS 1,000,000us、严格递增、完整解码通过 |
| 剪映导入 | MANUAL_REQUIRED | 未执行 |
| 额外观察（未修复） | 2160×4096@30 自定义竖屏在 iQOO 实际输出 4096×2160，验证器 fail-closed 阻断（`final-iqoo-pathB-empty-candidates-portrait`） | 超出本轮标准规格复验范围，未修改生产代码 |

### 7.6 最终仍未验证

OPPO PGFM10（API 36）：NOT TESTED；Pixel 模拟器：NOT TESTED；NOH-AN00 最终构建：NOT TESTED（旧候选已过期）；iQOO UI 仪器化：沿用初始验收 BLOCKED；设备侧 QueryFailed 自然场景：NOT TESTED；人工相册播放/音画/末帧/剪映导入：MANUAL_REQUIRED；#16/#17 等 P2 未修复；正式 Registry 未写入，候选待人工审核。
