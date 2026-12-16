# UX-03-03-B-02.5 测试与验收报告：独立 Bootstrap 真机验证

- 任务：UX-03-03-B-02.5。
- 功能基线：`main @ 531f620ad051d52240ec6c8588b275ebf246f637`；工作期间外部 fast-forward 到 `b8d9a83`（仅 3 个管理文档更新，`app` 无差异）；本轮未 commit / push / merge。
- 证据等级：EXECUTED（JVM/构建/Lint）；DEVICE（HUAWEI NOH-AN00 / Android 12 / API 31 真机 Bootstrap 与生产回归）。
- 结论：JVM **532/532**（保留既有 519 + 新增 13）、`assembleDebug`、`assembleDebugAndroidTest`、`lintDebug`（111 既有 warning、0 error）全部通过；NOH-AN00 上 Bootstrap 9 项仪器化测试全部通过，4 组目标规格/模式均生成候选记录与产物并完成容器/PTS/音轨/FFmpeg 完整解码检查，状态均为 `PENDING_HUMAN_REVIEW`（`verified=false`）；负向用例（编码器不可用、取消、解码超时、损坏产物）全部 Fail Closed；正式 Registry 保持空快照。

## 1. 环境与设备

| 项 | 值 |
|---|---|
| 主机 | macOS，Gradle Wrapper，工程 `:app` |
| 设备 | HUAWEI NOH-AN00（序列号脱敏 `REDACTED_DEVICE`），Android 12 / API 31 |
| Build fingerprint | `HUAWEI/NOH-AN00/HWNOH:12/HUAWEINOH-AN00/104.2.0.196C00:user/release-keys` |
| Media3 | `1.11.1`（`MediaLibraryInfo.VERSION`） |
| pipelineVersion | `1`（`CompositionPipelineVersion.CURRENT`） |
| FFmpeg | 设备端 `ffmpeg-kit-lts-min-16kb:6.1.4`，`ffmpeg version n6.1.4`（`-version` 实测返回 0） |
| Debug APK | package `com.pockt48.lrc_to_cc_video.debug`，versionName `1.0` / versionCode `1`，SHA-256 `af88e197ceafd80c24519b1e674f0bcdc9e708ce8147dcbb15bf30d7e913c863` |
| 构建 SHA 记录 | 功能基线 `531f620...` + `workingTreeDirty=true`（当前仓库 HEAD `b8d9a83...` 相对基线无 `app` 变更） |

## 2. 构建、JVM 测试与 Lint（EXECUTED）

执行命令（工作目录仓库根）：

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

| 任务 | 结果 |
|---|---|
| `:app:testDebugUnitTest` | **BUILD SUCCESSFUL**；**532** 个测试，0 失败，0 错误，0 跳过 |
| `:app:assembleDebug` | BUILD SUCCESSFUL（含 Hilt 编译期图校验） |
| `:app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| `:app:lintDebug` | BUILD SUCCESSFUL；**111** 条既有 warning、0 error（与基线一致；新增代码未新增 warning） |

JVM 测试构成：既有 **519** 项全部保留且通过；新增 **13** 项：

| 测试类 | 新增数 | 覆盖内容 |
|---|---:|---|
| `debug.bootstrap.BootstrapEligibilityTest` | 9 | 全部检查通过仅产出待人工审核候选且 `verified=false` / `encoderIdentity.verified=null`；实际编码器与请求不一致不合格；捕获缺失/taskId 不匹配/身份无法解析不合格；容器/PTS/音轨/FFmpeg/清理/编码任一失败不合格；取消/超时不认定；环境未 Ready、声明不支持不认定；候选确定性选择与显式/未知请求；捕获名解析；音轨期望与导出计划一致（PureDanmu→无、Composition keepAudio→AAC、静音→无）；失败候选 `humanReview.status=NOT_ELIGIBLE` |
| `debug.bootstrap.BootstrapPtsInspectorTest` | 4 | 30fps 严格递增 PTS 的平均帧率/间隔事实与 `frameRateTolerancePolicy=PENDING`；重复时间戳检出并失败；非单调检出；空/单样本边界 |

（既有 519 项未删除、未跳过、未弱化；本阶段未修改任何既有测试文件或生产代码。）

## 3. Bootstrap 真机验证（DEVICE）

### 3.1 执行方式

Debug / androidTest APK 安装到 NOH-AN00 后，通过 instrumentation 执行 `com.pockt48.lrc_to_cc_video.debug.bootstrap.BootstrapVerificationTest`：

```sh
adb shell am instrument -w \
  -e class com.pockt48.lrc_to_cc_video.debug.bootstrap.BootstrapVerificationTest \
  -e gitSha 531f620ad051d52240ec6c8588b275ebf246f637 \
  -e workingTreeDirty true \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
```

结果：`OK (9 tests)`（原始输出与 logcat 见 `evidence/bootstrap/instrumentation.txt`、`evidence/bootstrap/logcat.txt`；设备序列号已脱敏）。

### 3.2 四组目标规格/模式结果

共同记录：

- 设备身份：`HUAWEI / NOH-AN00 / androidApi=31`；环境解析 `Ready`；
- 环境指纹：`buildFingerprint=HUAWEI/NOH-AN00/HWNOH:12/HUAWEINOH-AN00/104.2.0.196C00:user/release-keys`，AVC 编码器 `[OMX.google.h264.encoder:false, OMX.hisi.video.encoder.avc:true, c2.android.avc.encoder:false]`，`media3Version=1.11.1`，`pipelineVersion=1`；
- 声明查询：`Supported(encoders=[OMX.google.h264.encoder:false, OMX.hisi.video.encoder.avc:true, c2.android.avc.encoder:false])`；
- 固定样本：裁剪 1.5s、30fps（45 帧）；PureDanmu 为固定 3 条弹幕时间线；Composition 为 `video/sample_h264_aac.mp4`（SHA-256 `aa6d91db12c5ee6eab3005ee2f28d25bffb322111f5ba00f29baf0cfaae963b2`，32,663 bytes）；
- FFmpeg 完整解码命令：`ffmpeg -v error -i <artifact.mp4> -f null -`（`decodeMode=full-decode-to-null`、`streamCopy=false`），执行环境：on-device Android 31（`arm64-v8a,armeabi-v7a,armeabi`），`ffmpeg version n6.1.4`；
- 所有记录 `verified=false`、`encoderIdentity.verified=null`、`humanReview.reviewed=false`；帧率容差 `PENDING`。

| # | 规格 / 模式 | 任务 ID | 请求编码器 | 实际捕获编码器 | 容器/音轨/PTS | FFmpeg 完整解码 | 产物 | 临时清理 | 状态 / 人工审核 |
|---|---|---|---|---|---|---|---|---|---|
| 1 | 1280×720@30 PureDanmu | `bootstrap-1280x720@30-puredanmu-1797402067937-0` | `OMX.hisi.video.encoder.avc` (HW) | `OMX.hisi.video.encoder.avc` (HW) | 1 轨 `video/avc` 1280×720，45 samples，2 keyframes，时长 1,500,000µs；无音轨（符合计划）；PTS 0→1,466,666µs 严格递增，平均 30.000014fps，间隔 33,333–33,334µs，重复 0，非单调 0 | 通过，returnCode=0，253ms，ffmpeg 自报 45 帧 / 1,466,667µs | 504,564 bytes，SHA-256 `d340ab83c65b2239ebbb6c065c0b9c4d108710ea9938c4797af27ddb55d92e8f` | 通过（目录已删除、无残留） | `PENDING_HUMAN_REVIEW` / `eligibleForVerifiedReview=true` |
| 2 | 1280×720@30 Composition | `bootstrap-1280x720@30-composition-1797402069319-0` | `OMX.hisi.video.encoder.avc` (HW) | `OMX.hisi.video.encoder.avc` (HW) | 2 轨：`video/avc` 1280×720 + `audio/mp4a-latm` 64 samples（符合 Original/AAC 计划）；视频 45 samples，2 keyframes，1,500,000µs；PTS/帧率事实同 #1，重复 0，非单调 0 | 通过，returnCode=0，254ms，自报 45 帧 | 766,140 bytes，SHA-256 `275910ab38cf64f3f24dc189e8e131337fbe12777f45d5ddcf6bfc137bb601ae` | 通过 | `PENDING_HUMAN_REVIEW` / `true` |
| 3 | 1920×1080@30 PureDanmu | `bootstrap-1920x1080@30-puredanmu-1797402057650-0` | `OMX.hisi.video.encoder.avc` (HW) | `OMX.hisi.video.encoder.avc` (HW) | 1 轨 `video/avc` 1920×1080，45 samples，2 keyframes，1,500,000µs；无音轨（符合计划）；PTS 0→1,466,666µs 严格递增，平均 30.000014fps，间隔 33,333–33,334µs，重复 0，非单调 0 | 通过，returnCode=0，252ms，自报 45 帧 | 554,814 bytes，SHA-256 `de66dcd16f7772bd0b340d956864e8ecbb8033cdafbbb8ecc23ff1edda0662f1` | 通过 | `PENDING_HUMAN_REVIEW` / `true` |
| 4 | 1920×1080@30 Composition | `bootstrap-1920x1080@30-composition-1797402061701-0` | `OMX.hisi.video.encoder.avc` (HW) | `OMX.hisi.video.encoder.avc` (HW) | 2 轨：`video/avc` 1920×1080 + `audio/mp4a-latm` 64 samples（符合 Original/AAC 计划）；视频 45 samples，2 keyframes，1,500,000µs；PTS/帧率事实同上，重复 0，非单调 0 | 通过，returnCode=0，253ms，自报 45 帧 | 982,541 bytes，SHA-256 `4a1ecb2bb7c549a5e0117e6806aac4086feee81d6344f21f2221f138fcc359e1` | 通过 | `PENDING_HUMAN_REVIEW` / `true` |

编码耗时（记录值）：#1 569ms、#2 965ms、#3 1168ms、#4 1667ms（短样本，仅作事实记录，不构成性能基准）。

证据路径（每组含 `record.json` 与 `artifact.mp4`）：

- `evidence/bootstrap/01-1280x720-30-puredanmu/`
- `evidence/bootstrap/02-1280x720-30-composition/`
- `evidence/bootstrap/03-1920x1080-30-puredanmu/`
- `evidence/bootstrap/04-1920x1080-30-composition/`

### 3.3 失败/取消/超时/身份/损坏产物证据

| 用例 | 任务 ID / 证据 | 结果 |
|---|---|---|
| 请求不存在的编码器 | `bootstrap-1280x720@30-puredanmu-1797402067726-0`，`evidence/bootstrap/05-negative-requested-encoder-unavailable/record.json` | `status=FAILED`，`failureStage=encoder-selection`，`failures=[encoder-selection-failed:REQUESTED_NOT_IN_CANDIDATES]`；`requested=null`、`actual=null`、无产物；`eligibleForVerifiedReview=false`；临时目录清理成功（无残留）；`verified=false` |
| 编码取消 | `bootstrap-cancelled-1797402064315-0`，`evidence/bootstrap/06-negative-cancelled-encode/record.json` | `status=CANCELLED`，`failures=[cancelled]`，`actual=null`、无产物（`artifact` 不存在）；`eligibleForVerifiedReview=false`；临时目录清理成功；`verified=false` |
| 解码超时（1ms 注入） | `bootstrap-1280x720@30-puredanmu-1797402060436-0`，`evidence/bootstrap/07-negative-decode-timeout/record.json` | `status=TIMEOUT`，`failureStage=decode`；`fullDecode.timedOut=true`、`passed=false`、`returnCode=255`、`cancellationTerminated=true`（Native 取消等待 53ms）、`error=decode-timeout:1ms`；`eligibleForVerifiedReview=false`；产物已归档、临时目录清理成功；`verified=false` |
| 损坏产物验证 | `BootstrapVerificationTest.corruptArtifactFailsContainerAndFullDecodeVerification`，`evidence/bootstrap/logcat.txt` | 随机字节伪造 `.mp4`：容器 `containerPassed=false`（`container-open-failed`），FFmpeg 退出码 1（`moov atom not found`），`passed=false`；测试通过（断言被拒绝） |
| 正式 Registry 空快照 | `BootstrapVerificationTest.formalVerifiedRegistryRemainsEmptySnapshot` + 每次归档断言 | `records.isEmpty()`、`schemaVersion=1`、`contentHash=dc57290c71844032b4fe3dc9ab4c49b1e2d0a1bc32c6c51e464d31f8be9f62e8`（批准空 Registry 黄金向量）；Bootstrap 未写入 Registry |

## 4. 现有生产门禁与合法导出路径定向回归（DEVICE）

在最终 APK 上按顺序单独执行，全部通过：

| 回归项 | 命令目标 | 结果 | 证据 |
|---|---|---|---|
| 生产导出门禁 | `com.pockt48.lrc_to_cc_video.data.export.ExportCoordinatorGateTest` | `OK (17 tests)` | `evidence/regression/01-export-coordinator-gate/instrumentation.txt` + `logcat.txt` |
| 合法导出路径（Legacy） | `ExportCoordinatorEngineTest#legacyEngineCompletesFullExport` | `OK (1 test)` | `evidence/regression/02-legacy-engine-export/instrumentation.txt` + `logcat.txt` |
| 合法导出路径（Media3） | `ExportCoordinatorEngineTest#media3EngineCompletesFullExportWithSnapshot` | `OK (1 test)` | `evidence/regression/03-media3-engine-export/instrumentation.txt` + `logcat.txt` |

合计 3 轮 19 次用例执行，0 失败。说明：`connectedDebugAndroidTest` 会在结束后卸载调试包导致设备端证据被清除，因此设备证据通过 `adb install` + `am instrument` 执行并即时拉取归档；Gradle 构建任务仍按门禁单独执行（见 §2）。

## 5. 阶段验收对照

| 验收项 | 结果 | 说明/证据 |
|---|---|---|
| 仅测试/Debug 可访问的独立 Bootstrap 入口 | PASS | `DebugBootstrapEntryPoint` 与全部实现位于 debug 源集；androidTest 驱动；release 不包含 |
| 查询指定规格 AVC 候选编码器 | PASS | 复用生产声明查询；记录候选列表与声明结果 |
| 独立测试机制选择并请求目标编码器 | PASS | `RequestedVideoEncoderSelector` 只返回目标编码器 + 关闭 fallback/formatFallback；4 组实际编码器与请求一致 |
| 捕获实际编码器并绑定唯一任务 ID | PASS | `CapturingEncoderFactory` 捕获 `Codec.getName()`；`actualCapture.taskId` 与任务一致；JVM/设备测试断言 |
| 严格区分请求 / 实际 / 人工审核 VERIFIED | PASS | `encoderIdentity.requested/actual/verified(null)`、`verified=false`、`humanReview.reviewed=false`；Registry 空 |
| 优先复用真实渲染与合成链路（非裸 MediaCodec） | PASS（附注） | 复用生产 `ExportPlan`/`CommentRenderer`/`CompositionPlan`/`PreviousFrameEffect`/`SinglePendingDecoderFactory` 与生产一致 Media3 Transformer 构造；debug 独立注入捕获工厂；未修改生产 `Media3ExportEngine` |
| 生成测试 MP4 并完成产物检查 | PASS | 4/4 产物通过容器/MIME/宽高/帧率事实/全 Sample/PTS/音轨检查 |
| FFmpeg 真正完整解码（非 `-c copy`） | PASS | 设备端 `ffmpeg -v error -i <file> -f null -`；`streamCopy=false`；exit 0；记录环境、版本 n6.1.4、退出码、耗时、日志 |
| 音轨与导出计划一致 | PASS | PureDanmu 0 音轨（期望 NONE）；Composition 1 条 `audio/mp4a-latm`（期望 AAC） |
| 帧率/PTS 检查与 PENDING 约束 | PASS | 重复/非单调检查执行；帧间隔/平均帧率如实记录；`frameRateTolerancePolicy=PENDING`，未定义通过阈值 |
| 失败/取消/超时/身份不确认/证据不完整禁止 VERIFIED | PASS | 15 项资格判定规则 JVM 测试 + 设备负向记录均 `eligible=false`、`verified=false` |
| 临时资源清理 | PASS | 成功/失败/取消/超时记录 `tempCleanup.succeeded=true`、`leftovers=[]`；取消无残留产物 |
| 归档候选记录等待人工审核 | PASS | `record.json` + `artifact.mp4` 在 `evidence/bootstrap/01`～`07`；`humanReview.status=PENDING_HUMAN_REVIEW/NOT_ELIGIBLE` |
| 正式 Registry 保持空快照、不自动提升 VERIFIED | PASS | 设备断言空 records + 批准空哈希 + 每个记录 `verified=false` / `verified=null` |
| 不修改生产导出门禁 / 冻结 Resolver / Registry / 生产编码引擎/选择/回退/同步 | PASS | `git diff --stat -- app` 为空；仅新增 debug/androidTest/test 与 docs 文件 |
| 不提前 B-03 / B-04 / B-05 | PASS | 未实现 UI、生产编码器捕获、发布前验证或正式 Registry 记录 |
| 保留现有 519 项 JVM 回归 | PASS | 532 总数 = 519 既有 + 13 新增，0 失败/跳过 |
| 构建/Lint | PASS | `testDebugUnitTest` / `assembleDebug` / `assembleDebugAndroidTest` / `lintDebug` 全部成功；Lint 111 warning、0 error |
| 生产门禁与合法导出回归 | PASS | GateTest 17/17、Legacy 导出 1/1、Media3 导出 1/1 |
| API 28 真机 / 其他设备矩阵 | NOT TESTED | 本轮仅连接 NOH-AN00 / API 31 |
| 人工审核与正式 Registry 入册 | NOT EXECUTED | 本阶段只归档候选，等待人工审核；不得自动提升 |
| CFR/VFR 语义与容差阈值 | PENDING | 沿用既有 PENDING，未自定义阈值 |
| FFmpeg 长视频全量解码性能/资源 | UNCONFIRMED | 本轮仅 1.5s 固定短样本 |

## 6. 证据索引

```text
docs/optimization/ux-03-03-b-02.5/evidence/
├── bootstrap/
│   ├── 01-1280x720-30-puredanmu/{record.json, artifact.mp4}
│   ├── 02-1280x720-30-composition/{record.json, artifact.mp4}
│   ├── 03-1920x1080-30-puredanmu/{record.json, artifact.mp4}
│   ├── 04-1920x1080-30-composition/{record.json, artifact.mp4}
│   ├── 05-negative-requested-encoder-unavailable/record.json
│   ├── 06-negative-cancelled-encode/record.json
│   ├── 07-negative-decode-timeout/{record.json, artifact.mp4}
│   ├── instrumentation.txt
│   └── logcat.txt
├── regression/
│   ├── 01-export-coordinator-gate/{instrumentation.txt, logcat.txt}
│   ├── 02-legacy-engine-export/{instrumentation.txt, logcat.txt}
│   └── 03-media3-engine-export/{instrumentation.txt, logcat.txt}
└── jvm-build-gates.log
```

每组 `record.json` 均包含：设备身份、环境解析与环境指纹、构建 SHA/脏标记/APK SHA-256、Media3/pipelineVersion、输入夹具、输出规格、测试模式、唯一任务 ID、候选/请求/实际编码器、捕获绑定、容器/PTS/音轨检查、FFmpeg 完整解码、临时清理、失败证据与 PENDING 说明；失败/取消/超时记录不含伪造的产物或通过状态。设备序列号在文本证据中统一脱敏为 `REDACTED_DEVICE`。

## 7. Git 审核证据

- 分支 `main`；功能基线 `531f620ad051d52240ec6c8588b275ebf246f637`；当前 HEAD `b8d9a832998d1d5d317974951bff7d16b99318f0`（外部 fast-forward，仅 `docs/README.md`、`docs/management/CURRENT_STATUS.md`、`docs/management/ROADMAP.md` 有 3 文件改动，`git diff 531f620..HEAD -- app` 为空）。
- 本轮未 commit / push / merge；未修改既有跟踪文件（`git diff --stat -- app` 为空，`git diff --check` 无输出）。
- 新增文件清单见 `01-implementation-report.md` §3。

## 8. 未验证事项与后续建议

1. 人工审核尚未进行：`evidence/bootstrap/01`～`04` 仅为候选记录，正式 Registry 保持空快照；后续需人工确认是否及如何填写 VERIFIED 记录（不得由本阶段自动提升）。
2. API 28 真机（N07）与其他设备矩阵（iQOO Neo 10、OPPO PGFM10、Pixel）未测试；`Codec.getName()` 与 `MediaCodecInfo.name` 一致性只在 NOH-AN00/API31 实测一致，其他设备仍属 UNCONFIRMED。
3. CFR/VFR 产品语义与帧率容差阈值继续 PENDING；本阶段记录平均帧率与 PTS 间隔/重复/单调性事实，不做阈值判定。
4. FFmpeg 全量解码对长视频的耗时/资源影响仍 UNCONFIRMED；当前仅验证 1.5s 短样本。
5. Bootstrap 管线复用生产渲染/合成原语与同等 Media3 配置，但未字面调用生产 `Media3ExportEngine` 类（B-04 之前无生产编码器注入点且禁止修改生产引擎）；建议 B-04 落地后评估最小可注入边界与生产路径的联合验证。
6. 建议下一步：先由人工审核本阶段候选证据；审核通过后再进入 B-03/B-04；B-05 复用本阶段记录格式扩展到多设备矩阵。
