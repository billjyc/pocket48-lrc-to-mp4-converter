# UX-03-03-B-05 多设备联合验收报告

- 初始验收基线：`main@1d2c6cc0f997591e3a66541df85d33d593ee2792`
- 最终验收收尾基线：`main@5677c01d16d1fc7defa60d48223513ea720f04f0`
- 验收日期：2026-12-16（初始验收与最终收尾同日完成）
- 关联 Issue：#4、#5、#20、#21
- 产物：本报告、[设备测试矩阵](02-device-test-matrix.md)、[遗留问题复核](03-legacy-issues-review.md)、`candidate-registry-records.json`、`performance-summary.csv` 与 `evidence/` 原始日志/结果/产物。

## 0. 最终验收收尾（最终构建 5677c01，iQOO Neo 10）

> 第 1-10 节为初始验收（`1d2c6cc`）记录，保留作为历史证据；最终构建复验结果与提交结论以本节为准。

### 0.1 构建、设备与 CI

| 项目 | 记录 |
| --- | --- |
| Git Commit | `5677c01d16d1fc7defa60d48223513ea720f04f0`（main；N1/N2 修复内容：`CompositionPlan` 帧尾时长、`Media3ExportEngine` 精确 `setDurationUs` 与路径 B 精确规格候选、`EncoderCaptureFactory.AllowedVideoEncoderSelector`） |
| Debug APK SHA-256 | `5195a120d081aedeafece7827f47ef5a4af18fff46a2d199a85c91b572f9c033` |
| AndroidTest APK SHA-256 | `2828ce7b42638e6765d73dc535faf6108f1d765f72ee849c59d60553f86dfc8c` |
| 设备 | iQOO Neo 10（vivo V2463A / PD2463） |
| 系统 | Android 17 / API 37；Build fingerprint `vivo/PD2463/PD2463:17/CP2A.260605.016_V000L1/261119012143:user/release-keys`；Display ID `PD2463E_A_17.2.10.3.W10`；屏幕 1080×2376 |
| 环境指纹（取证 JSON） | `media3Version=1.11.1`、`pipelineVersion=1`、AVC 编码器 4 个（`c2.qti.avc.encoder` HW、`OMX.qcom.video.encoder.avc` HW、`c2.android.avc.encoder` SW、`OMX.google.h264.encoder` SW） |
| 门禁（最终构建） | `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --rerun-tasks` → **BUILD SUCCESSFUL**（3m50s，95 tasks executed）；JVM **546 tests / 0 failures / 0 errors / 0 skipped**；Lint **0 errors / 110 warnings / 1 hint** |
| GitHub Actions（最终构建） | run `49824205056`（commit `5677c01`）→ **completed / success**；https://github.com/billjyc/pocket48-lrc-to-mp4-converter/actions/runs/49824205056 |

说明：本轮未修改任何生产代码（仅文档、候选记录与证据新增/更新）；未改动正式 `VerifiedOutputRegistry`（保持为空）；未修改冻结的 CFR/VFR 容差（`frameRateTolerancePolicy=PENDING`）。

### 0.2 N1 非整秒裁剪回归（最终构建，iQOO）

输入：`650ms→1651ms`（`durationMs=1001`），1280×720@30，Media3 引擎，路径 B；合成使用 `drift_30s.mp4`，keepAudio=true；预期 `plan.frameCount=31`。

| 用例 | 模式 | 任务 ID | 实际帧数/预期 | PTS（首→末） | 间隔分布 | target/actual 时长 (us) | 实际编码器 | 容器验证 | FFmpeg 完整解码 | 相册发布/清理 | 结论 | 证据 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 纯弹幕 | PureDanmu | final-iqoo-n1-pure | 31/31 | 0→1,000,000 | 33333×20 / 33334×9 | 1,001,000 / 1,033,300 | c2.qti.avc.encoder | 通过（无失败） | 通过（returnCode=0） | 可读 / 临时文件已删 | **PASS** | `evidence/perf/final-iqoo-n1-pure/result.json` |
| 视频合成 | Composition | final-iqoo-n1-comp | 31/31 | 0→1,000,000 | 33333×20 / 33334×9 | 1,001,000 / 1,033,300 | c2.qti.avc.encoder | 通过（无失败） | 通过（returnCode=0） | 可读 / 临时文件已删 | **PASS** | `evidence/perf/final-iqoo-n1-comp/result.json` |

结论：N1 在最终构建 iQOO 上纯弹幕与完整合成均 31/31 帧通过；PTS 严格递增（`strictlyIncreasing=true`，重复/非单调均为 0）。`actualDurationUs` 大于 `targetDurationUs` 系末帧结束时长口径，验证器按既有规则通过，容差策略保持 PENDING，未修改。

### 0.3 N2 编码器规格回归（最终构建，iQOO）

均使用 Media3 路径 B，1280×720/分别 480p、720p、1080p@30，时长 2s（预期 60 帧）。全部 `container.failures=[]`、FFmpeg 完整解码 `returnCode=0 passed=true`、相册发布可读、临时文件已删除，实际编码器均为 `c2.qti.avc.encoder`。

| 规格 | 模式 | 任务 ID | 实际输出/帧数 | PTS（首→末） | 时长 actual/target (us) | 产物字节 / SHA-256 | 结论 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 854×480@30 | PureDanmu | final-iqoo-n2-480p-pure-B | 854×480，60/60 | 0→1,966,666 | 2,000,000 / 2,000,000 | 417,188 / `d1331dc1…` | PASS |
| 854×480@30 | Composition | final-iqoo-n2-480p-comp-B | 854×480，60/60 | 0→1,966,666 | 2,000,000 / 2,000,000 | 416,376 / `45f48953…` | PASS |
| 1280×720@30 | PureDanmu | final-iqoo-n2-720p-pure-B | 1280×720，60/60 | 0→1,966,666 | 2,000,000 / 2,000,000 | 425,884 / `36c4b3fd…` | PASS |
| 1280×720@30 | Composition | final-iqoo-n2-720p-comp-B | 1280×720，60/60 | 0→1,966,666 | 2,000,000 / 2,000,000 | 423,986 / `9f1609ee…` | PASS |
| 1920×1080@30 | PureDanmu | final-iqoo-n2-1080p-pure-B | 1920×1080，60/60 | 0→1,966,666 | 2,000,000 / 2,000,000 | 440,643 / `f84b8a51…` | PASS |
| 1920×1080@30 | Composition | final-iqoo-n2-1080p-comp-B | 1920×1080，60/60 | 0→1,966,666 | 2,000,000 / 2,000,000 | 438,465 / `19ccc424…` | PASS |

输入：720p/1080p 合成为 `assets/video/drift_30s.mp4` + 3s 片段（keepAudio=true）；纯弹幕为内置绿幕。完整 SHA-256 与全部字段见各 `result.json`。

### 0.4 路径 A 不回退 / 路径 B 不静默降级 / 空候选与 QueryFailed 契约

**路径 A（最终构建，iQOO）**

| 用例 | 任务 ID | 期望编码器 | 实际编码器 | 结果 |
| --- | --- | --- | --- | --- |
| Media3 纯弹幕 720p@30 | final-iqoo-pathA-pure-720p | c2.qti.avc.encoder | c2.qti.avc.encoder | PASS（60/60，容器/解码/发布均通过） |
| Media3 完整合成 720p@30 | final-iqoo-pathA-comp-720p | c2.qti.avc.encoder | c2.qti.avc.encoder | PASS（60/60，容器/解码/发布均通过） |
| Legacy 纯弹幕 720p@30 | final-iqoo-pathA-legacy-720p | c2.qti.avc.encoder | c2.qti.avc.encoder | PASS（60/60，容器/解码/发布均通过） |
| 不存在的期望编码器 | final-iqoo-pathA-invalid-encoder | does.not.exist.avc | 无（未创建编码器） | **FAIL·encode 阶段 fail-closed**：`IllegalStateException: 视频生成失败：Codec exception…`；无产物（bytes=0）、未发布、临时文件已清理；未回退到 c2.qti 或其他编码器 |

另：`ExportEncoderCaptureTest` 在最终构建 iQOO 通过 **6/6**（含 `forcedVerifiedEncoderIsCapturedWithMatchingIdentity`、`legacyPathACapturesMatchingRequestedEncoderBoundToTask`、`legacyPathAWithUnavailableVerifiedEncoderFailsBeforeEncoding`、`mismatchedCaptureFailsVerification` 等），`ExportCoordinatorGateTest` 通过 **20/20**。证据：`evidence/device/final-iqoo-ExportEncoderCaptureTest.log`、`final-iqoo-ExportCoordinatorGateTest.log`。

**路径 B 不静默降级（最终构建，iQOO）**

- N2 六组单元全部输出与请求规格一致（无自动对齐/降分辨率），且路径 B 已关闭 `enableFormatFallback`。
- 空编码器候选复现：请求极端帧率 100000 FPS（1280×720、16ms、预期 1600 帧，`100000 × 0.016 = 1600`），规格扫描无精确支持编码器候选 → 任务 `final-iqoo-pathB-empty-candidates-rate` 在 **encode 阶段失败**（`IllegalStateException: 视频生成失败：Codec exception…`），`artifact.bytes=0`、未发布、临时文件已清理（`cleanup.deleted=true`），未降级到其他帧率/分辨率。结论 **符合 fail-closed 契约**。原始证据 JSON `evidence/perf/final-iqoo-pathB-empty-candidates-rate/result.json` 中 `input.expectedFrames=1600` 正确；此前报告误记为 2 帧，已更正。

**QueryFailed 与空候选契约核对**

- `CapabilityQueryEvaluator`（JVM 全量通过，546 tests）：枚举失败或部分失败且无支持证据 → `QueryFailed`（不是 `Unsupported`）；存在明确支持证据时即使有部分失败仍 `Supported`；完整扫描无支持编码器 → `Unsupported`；空完整扫描 → `Unsupported` 而非 `QueryFailed`（`CapabilityQueryEvaluatorTest.emptyCompleteScanIsUnsupportedNotQueryFailed`、`enumerationFailureIsQueryFailedNotUnsupported`、`failedEncoderQueryWithoutSupportEvidenceIsQueryFailed`、`partialFailureWithDefiniteSupportEvidenceIsSupported`、`completeScanWithoutSupportingEncoderIsUnsupported`）。
- 授权判定（`ExportAuthorizationEvaluatorTest` / `ExportPolicyGateTest` / `VerifiedRecordLookupTest`，JVM 全量通过）：`QueryFailed` 且无匹配记录时标准/自定义规格均为 `AllowWithWarning` 需用户确认（`queryFailedWithoutMatchAllowsWithWarningForStandardAndCustom`）；`QueryFailed` 且已有匹配记录→`PendingDecision` 拒绝导出（`pendingDecisionAndAmbiguousMatchesDenyExecution`）；未就绪环境优先级高于 `QueryFailed` 并拒绝（`nonReadyEnvironmentsFollowEnvironmentRules`）；`QueryFailed/NotQueried` 不伪装编码器列表，单条记录→`Matched`、多条→`Ambiguous`（`queryFailedDoesNotPretendToHaveAnEncoderList`）；仅 `Allow`/`AllowWithWarning` 允许执行，`Block`/`PendingDecision` 拒绝（`onlyAllowAndAllowWithWarningPermitExecution`）。
- 设备侧无法自然构造 `QueryFailed`（无故障编码器且实际枚举成功），该场景结论来自代码审计 + 上述 JVM 契约测试；设备侧 `QueryFailed` 行为 **NOT TESTED**。空编码器候选已在设备侧以路径 A 不存在编码器与路径 B 极端帧率两组 fail-closed 用例验证。

### 0.5 主设备 Coordinator 关键路径回归（最终构建，iQOO）

- `ExportCoordinatorEngineTest`：**14/14 PASS**（79.801s），含媒体3/Legacy 完整导出、取消与无残留、进度通知、恢复清理、引擎默认、取消预算、重复提交、重复导出资源有界、熄屏进度、并发音频播放等。
- 环境说明：iQOO 系统冻结（vivo 侧 freezer，`wchan=do_freezer_trap`，即使 `settings global cached_apps_freezer=disabled` 仍存在）会冻结无前台 Activity 的 instrumentation 进程；本轮沿用既有测试环境规避：instrument 启动约 2.5s 后由 shell `am start MainActivity` 保持进程前台。此为测试环境规避，不改变被测代码与断言，不伪造结果。
- 证据：`evidence/device/final-iqoo-ExportCoordinatorEngineTest.log`（`.launcher.txt` 与 `-logcat.txt` 同目录）。

### 0.6 人工项（MANUAL_REQUIRED）与自动化可验证部分

| 项目 | 自动化可验证结果 | 人工结果 |
| --- | --- | --- |
| 相册播放 | B-05 单元均经真实 `GalleryPublisher` 发布后删除；`publish.saved=true`、`readable=true`、删除行数 1 | **MANUAL_REQUIRED**（未在相册中人工播放） |
| 音画表现 | 归档产物 `final-iqoo-comp-audio-artifact`（720p@30、3s、keepAudio；90/90 帧、容器验证通过、FFmpeg 完整解码通过）；主机 `ffprobe`：video h264 1280×720 30fps 90 帧 3.000s，audio aac 130 帧 2.995s；主机 `ffmpeg -v error -xerror … -f null -` 退出码 0；产物 SHA-256 `f5808e55…` | **MANUAL_REQUIRED**（人工听感/音画同步确认未执行） |
| 末帧表现 | N1 已自动验证 31/31 帧、末帧 PTS=1,000,000us、PTS 严格递增、完整解码通过 | **MANUAL_REQUIRED**（末帧视觉确认未执行） |
| 剪映导入 | 无 | **MANUAL_REQUIRED**（未执行） |

### 0.7 候选 Registry 更新

- `candidate-registry-records.json` 中旧构建（`1d2c6cc`）的 14 条候选已移入 `expiredCandidates`，逐条标注 `evidenceStatus=STALE_BUILD_EVIDENCE`、`evidenceStale=true` 与过期原因，不再作为最终构建候选。
- `candidates` 更新为最终构建（`5677c01`，Debug APK `5195a120…`）的 6 条 iQOO 候选：4 条 720p/1080p@30 primary + 2 条 480p@30 supplemental；全部 `reviewStatus=PENDING_HUMAN_REVIEW`、`verified=false`，携带 `build.commit/apkSha256/androidTestApkSha256` 与证据快照（帧数、PTS、编码器、解码、发布、清理、容差 PENDING），并附带路径 A/N1/带音轨产物等附加证据引用。
- 未写入正式 `VerifiedOutputRegistry`；不得自动标记 VERIFIED。

### 0.8 额外观察（未纳入本轮修复）

- 自定义尺寸 `2160×4096@30`（应用合法自定义范围、纯弹幕路径 B）在 iQOO 上实际输出 `4096×2160`，生产容器验证以 `video-width-mismatch:4096:expected=2160` / `video-height-mismatch:2160:expected=4096` fail-closed 阻断发布（未产生错误发布产物）。该场景不属于本轮要求的 480p/720p/1080p 标准规格复验，未修复，建议后续评估。证据：`evidence/perf/final-iqoo-pathB-empty-candidates-portrait/result.json`。

### 0.9 最终尚未验证事项

- OPPO PGFM10 / Android 16 / API 36：NOT TESTED（未连接）。
- Pixel 模拟器：NOT TESTED（未启动）。
- NOH-AN00 最终构建（`5677c01`）：NOT TESTED_ON_FINAL_BUILD（旧构建与修复中间构建证据不作为最终构建候选）。
- iQOO UI 仪器化（输出规格浮层等 23 用例）：沿用初始验收结论 BLOCKED，本轮收尾未复跑。
- 设备侧 `QueryFailed` 自然场景：NOT TESTED（仅 JVM 契约与代码审计）。
- 人工相册播放、人工音画确认、末帧视觉确认、剪映导入：MANUAL_REQUIRED。
- 24/25 FPS 验证记录与正式 Registry 审批：开放（#16/#17 等 P2 未顺带修复）。

## 1. 初始验收结论摘要（1d2c6cc，历史）

本轮以测试、兼容性验证、性能评估与发布证据收集为主，**未修改生产代码、未新增产品功能、未改动正式 Registry（保持为空）**。

- PASS：NOH-AN00（API 31）UI 逻辑回归 23/23、导出功能/门禁/产物验证套件、协调器端到端与取消/恢复套件 14/14；iQOO Neo 10（API 37）导出门禁/路径/产物/裁剪/Legacy 套件与 29 个 B-05 取证单元中 27 个通过（含 1/5/30 分钟 720p/1080p 合成与 Legacy 纯弹幕）。
- FAIL（新发现，已修复并待全设备回归）：N1 Media3 非整秒裁剪 30/31 帧，验证器 fail-closed 阻断；N2 NOH 854x480 实际输出 856 宽被验证器阻断。修复后 NOH 验证 N1 为 31/31 帧、N2 为 854x480 且选择 `c2.android.avc.encoder`，NOH 导出回归套件与协调器 14/14 通过；iQOO 修复后复测为 NOT TESTED（设备未连接）。
- BLOCKED：iQOO UI 仪器化（后台冻结挂起，未取得通过证据）；iQOO `ExportCoordinatorEngineTest`（执行中设备 USB 断开，仅首用例通过）。
- NOT TESTED：OPPO PGFM10（未连接）、Pixel 模拟器（未启动成功）、NOH `ExportEngineParityTest` 30 分钟用例、人工相册播放与剪映导入、iQOO 熄屏导出复测、真机独立"等帧数错时长"反例。
- 候选 Registry：整理 14 条候选记录（8 条 720p/1080p@30 主测组合 + 6 条 480p/50/60 补充），全部 `PENDING_HUMAN_REVIEW` / `verified=false`，**不自动写入正式 Registry，也不得视为正式验证记录**。CFR/VFR 容差保持 PENDING，未自行设置阈值。

## 2. 实现摘要

- 新增 `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/B05AcceptanceTest.kt`：仅由 instrumentation 参数驱动的真机取证用例。
  - 驱动真实生产引擎：`LegacyExportEngine`、`Media3ExportEngine`（纯弹幕与完整合成，支持有/无音轨、VFR/旋转源、裁剪、50/60 FPS）。
  - 使用生产 `ExportArtifactVerifier.inspectContainer` 做容器/规格/编码器/PTS 验证；使用与生产一致的设备端 FFmpeg 命令 `-v error -xerror -i <artifact> -f null -` 与 `ExportDecodeEvaluator` 做完整解码验证；为拆分阶段耗时，未调用会重复解码的 `verify` 整包（完整 `verify` 由 `ExportArtifactVerifierTest` 覆盖）。
  - 使用真实 `GalleryPublisher` 发布并删除相册记录；采样 PSS/fd/线程/热状态/电池温度；记录临时文件清理与实际编码器捕获。
  - 异常时仍写入 `result.json` 并保留阶段与错误；不写入正式 Registry，只输出候选记录 JSON。
  - 未设置任何帧率容差数值，直接透传 `frameRateTolerancePolicy=PENDING`。
- 新增验收文档与原始证据（见第 3 节文件清单）。

## 3. 修改文件清单

### 3.1 代码（仅测试代码，无生产代码变更）

- 新增：`app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/B05AcceptanceTest.kt`

### 3.1.1 N1/N2 修复改动（在 B-05 验收后按用户指令实施）

- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/CompositionPlan.kt`：新增 `frameCount` / `presentationEndUs` / `outputDurationMs`。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/Media3ExportEngine.kt`：纯弹幕与合成的图片/时钟输入设置 `setDurationUs(presentationEndUs)` 与覆盖帧尾的毫秒时长；路径 B 使用精确规格可用编码器候选并关闭格式回退。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/EncoderCaptureFactory.kt`：新增 `AllowedVideoEncoderSelector`（按给定顺序、仅返回允许的候选）。
- `app/src/test/java/com/pockt48/lrc_to_cc_video/data/export/engine/CompositionPlanTest.kt`：新增非整秒裁剪帧尾时长与整数时长对照单测。
- 修复回归证据：`evidence/perf/fix-noh-*`、`evidence/device/fix-noh-*`、`evidence/gradle/gradle-fix-n1-n2.log`。

### 3.2 验收交付文档

- 新增：`docs/optimization/ux-03-03-b-05/01-acceptance-report.md`
- 新增：`docs/optimization/ux-03-03-b-05/02-device-test-matrix.md`
- 新增：`docs/optimization/ux-03-03-b-05/03-legacy-issues-review.md`
- 新增：`docs/optimization/ux-03-03-b-05/candidate-registry-records.json`
- 新增：`docs/optimization/ux-03-03-b-05/performance-summary.csv`

### 3.3 原始证据（`docs/optimization/ux-03-03-b-05/evidence/`）

- `gradle/`：`gate-summary.txt`、`gradle-final-rerun.log`、初始同基线门禁日志。
- `device/`：iQOO 与 NOH 的所有仪器化测试原始 log 与关键 logcat（含 iQOO UI 挂起/协调器中断原始输出）。
- `perf/<cell>/`：46 个有效取证单元（iQOO 29 + NOH 17）的 `result.json`、`run.log`、`logcat.txt`；NOH 4 份代表性 `artifact.mp4` 及其 SHA-256；4 个冻结环境失败尝试目录（空 result 或超时日志，不计入验收通过统计）。
- `ui-screenshots-noh/`：NOH `Ux03B03EvidenceTest` 生成的 7 张 UI 状态截图。

未修改 `applicationId`、签名、`VerifiedOutputRegistry`、数据迁移逻辑或生产导出引擎。

## 4. 关键技术决策

1. **性能阶段拆分方式**：生产 `verify` 将容器扫描与 FFmpeg 完整解码串行执行，无法拆分两段耗时；取证用例复用生产 `inspectContainer` 与同参数 FFmpeg 命令及 `ExportDecodeEvaluator`，分别计时，避免对 30 分钟产物重复解码。
2. **候选记录隔离**：只在 `result.json` 内生成 `candidateRegistryRecord`（带 `status=PENDING_HUMAN_REVIEW`、`verified=false`），再由脚本汇总为独立候选文件；正式 `VerifiedOutputRegistry` 未被读写。夹具 Registry 仅用于门禁逻辑测试，不作为候选依据。
3. **iQOO 冻结环境规避**：iQOO `cached_apps_freezer` 会冻结无前台 Activity 的 instrumentation 进程（实测 `wchan=do_freezer_trap`）。长耗时导出通过 shell 在测试启动约 2.5s 后 `am start MainActivity` 保持进程前台；此为测量环境规避，不改变被测逻辑，已在报告中注明。该规避无法用于 Compose UI 测试。
4. **不自行定义时间轴容差**：保持 `frameRateTolerancePolicy=PENDING`；N1 的判定沿用现有生产 `plan.frameCount` 期望语义，未调整阈值。

## 5. 门禁与构建验证

| 项目 | 命令 / 运行 | 结果 |
| --- | --- | --- |
| JVM + assembleDebug + assembleDebugAndroidTest + lintDebug（最终重跑） | `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --rerun-tasks` | **BUILD SUCCESSFUL**（4m1s，95 tasks executed） |
| JVM 单元测试 | 同上（75 个 XML） | **545 tests，0 failures，0 errors，0 skipped** |
| Lint | 同上 | **0 errors，110 warnings，1 hint**（与基线一致） |
| GitHub Actions（main） | run `49770190696` | **completed / success**，commit `1d2c6cc` |
| Debug APK SHA-256 | `app/build/outputs/apk/debug/app-debug.apk` | `aa2fea44f0cede6f49cd112b16c5856ad8d1be781b31e2d725270702db19c9bb` |
| Device-tested AndroidTest APK SHA-256 | 安装到 iQOO/NOH 的测试包 | `02cb8d8c74363f6ae65d8f2818437fc885a9f62c5304ec4e5fc89910f7713bc4` |
| Final-gate rebuilt AndroidTest APK SHA-256 | 同一源码树重跑产出 | `2828ce7b42638e6765d73dc535faf6108f1d765f72ee849c59d60553f86dfc8c` |
| 原始日志 | `evidence/gradle/gradle-final-rerun.log`、`gate-summary.txt` | 已归档 |

Android 仪器化测试结果（详见设备矩阵）：

| 测试组 | iQOO Neo 10（Android 17 / API 37） | NOH-AN00（Android 12 / API 31） |
| --- | --- | --- |
| UI（Overlay/能力/项目 FPS/证据截图，共 23 用例） | BLOCKED（挂起，未取得通过证据） | PASS 23/23 |
| 导出功能/门禁/校验/裁剪/合成/视频区域（7 类 49 用例 + VideoEngineTest） | PASS 49/49（VideoEngineTest 未运行） | PASS 54/54（含 VideoEngineTest 5） |
| ExportCoordinatorEngineTest（14 用例） | BLOCKED（设备断开，仅首用例通过） | PASS 14/14 |
| ExportEngineParityTest（10 用例） | 未运行 | 9/10 方法完成通过，30 分钟方法超时未完成（NOT TESTED） |
| B05AcceptanceTest 取证单元 | 27 PASS / 2 FAIL | 14 PASS / 3 FAIL |

## 6. 性能与稳定性摘要

完整字段见 `performance-summary.csv`，设备分组表见 `02-device-test-matrix.md`。

iQOO Neo 10（720p/1080p@30，单位 ms）：

| 时长/用例 | 编码 | 扫描 | FFmpeg 解码 | 相册发布 | 总耗时 | 峰值 PSS | 温度/热状态 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | --- |
| 1m 合成 720p | 5,028 | 464 | 766 | 66 | 6,356 | 205 MB | 30.7→31.1°C / 0→0 |
| 1m 合成 1080p | 6,858 | 479 | 1,266 | 45 | 8,677 | 293 MB | 31.2°C / 0 |
| 1m 纯弹幕 720p（Media3） | 3,509 | 213 | 768 | 57 | 4,584 | 149 MB | 31.1°C / 0 |
| 1m 纯弹幕 720p（Legacy） | 4,145 | 65 | 768 | 45 | 5,062 | 121 MB | 31.1°C / 0 |
| 5m 合成 720p | 21,495 | 2,781 | 3,774 | 70 | 28,149 | 273 MB | 31.2→32.4°C / 0→0 |
| 5m 合成 1080p | 28,708 | 2,726 | 7,035 | 62 | 38,566 | 283 MB | 32.4→33.4°C / 0→1 |
| 5m 纯弹幕 720p（Legacy） | 19,209 | 332 | 3,019 | 64 | 22,659 | 193 MB | 33.4°C / 1 |
| 30m 合成 720p | 109,878 | 13,797 | 26,579 | 222 | 150,516 | 303 MB | 34.6°C / 2 |
| 30m 合成 1080p | 173,516 | 18,932 | 51,386 | 394 | 244,271 | 370 MB | 36.1→37.1°C / 2→3 |
| 30m 纯弹幕 720p（Legacy） | 123,515 | 2,476 | 22,585 | 205 | 148,829 | 203 MB | 38.1°C / 2 |

- NOH-AN00 1 分钟对照（720p@30）：合成编码 15,659ms / 总 18,986ms / 峰值 252MB；纯弹幕编码 11,800ms / 总 14,465ms / 峰值 156MB。
- 30 分钟 720p/1080p 与 Legacy 单元均 **54000/54000 帧**、FFmpeg 完整解码通过、`actualDurationUs=1799999900`（目标 `1800000000`，差值 -100us）、平均观测 FPS≈30.000001、PTS 严格递增。
- 取消/恢复（NOH）：`cancelReachesTerminalStateWithinBudget` 实测 `requestMs=8`、`settledMs=408`，终态 `Cancelled`；`ExportCoordinatorEngineTest` 14/14 覆盖重复导出资源有界、取消清理、恢复标记/清理、重复提交、并发音频与熄屏进度。
- 说明：iQOO `perf-1m-pure-1080p30-r3` 的解码/总耗时包含约 6s 进程冻结等待，不作为干净性能值；1080p 干净对照见同表 1m 合成 1080p。
- iQOO 的取消/恢复全量用例因设备断开 BLOCKED，不能视为通过。

## 7. 已知风险与新发现缺陷

1. **N1（建议 P1）Media3 非整秒裁剪缺帧导致导出失败**：650ms→1651ms（1001ms@30fps）期望 31 帧，Media3 纯弹幕/合成实际 30 帧；iQOO 与 NOH 均复现，Legacy 通过。**已修复**：`CompositionPlan` 帧尾时长口径 + `EditedMediaItem.setDurationUs(presentationEndUs)`；NOH 复测纯弹幕/合成均 31/31 帧通过；iQOO 待复测。
2. **N2（建议 P1）NOH 480p 宽度对齐不兼容**：854x480@30 实际选择 `OMX.hisi.video.encoder.avc` 输出 856x480；声明查询仅列出软件编码器；生产验证 fail-closed 阻断。iQOO 同规格通过。**已修复**：路径 B 使用与 Legacy 同口径的精确规格编码器候选集合（`AllowedVideoEncoderSelector`，硬件优先、关闭格式回退）；NOH 复测选 `c2.android.avc.encoder` 输出 854x480、60/60 帧通过；iQOO 待复测。
3. **N3（环境 P2）iQOO 后台冻结**：无前台 Activity 的 instrumentation 进程会被 `cached_apps_freezer` 冻结；本轮以拉起 MainActivity 规避，UI 项仍 BLOCKED。
4. 主测设备 iQOO 的 UI 与取消/恢复证据缺失，候选记录尚未经过 iQOO UI 人工回归与协调器端到端复核。
5. OPPO PGFM10（API 36）与 Pixel 模拟器未验证；Android 16/API 36 兼容性仍无真机证据。
6. 正式 Registry 为空，标准规格在正式环境仍受空 Registry 门禁约束；候选记录需人工审核并按指纹校验后另行处理。
7. CFR/VFR 容差、24/25 FPS 选择策略（#16）与滑条点击禁用档缺陷（#17）保持开放，未自行决策。

## 8. 未验证事项

- OPPO PGFM10 / Android 16 / API 36 全部项目。
- Pixel 模拟器逻辑回归（启动失败）与 API 36 模拟器回归。
- iQOO UI 仪器化（输出规格浮层、分辨率/FPS 选择、能力状态、警告确认/取消/关闭、项目 FPS 持久化与重启恢复、自定义规格/比例、24/25 禁用 UI 态）。
- iQOO 协调器取消/恢复/重复导出全量、熄屏导出。
- NOH `ExportEngineParityTest` 30 分钟用例。
- 相册人工播放、剪映导入（有真机条件时）。
- 真机独立"同帧数但时间轴异常"反例构造与观察（仅有 JVM PTS 校验逻辑覆盖）。
- 24/25 FPS 真实验证记录与正式 Registry 审批。

## 9. 验收清单

- [x] 记录设备型号、系统版本、Git 基线、APK SHA-256、输入与任务 ID、原始结果/日志，并明确 PASS/FAIL/BLOCKED/NOT TESTED。
- [x] 完成 JVM 545、assembleDebug、assembleDebugAndroidTest、lintDebug 并核对 GitHub Actions（main commit `1d2c6cc` 的 run `49770190696` success）。
- [x] NOH-AN00 完成 UI 逻辑回归与导出门禁/路径/产物/协调器全套回归。
- [x] iQOO Neo 10 完成导出路径 A/B、产物校验、FFmpeg 完整解码、1/5/30 分钟性能测试及稳定性/清理采样。
- [x] 覆盖 480p、720p、1080p、50/60 FPS、Legacy/Media3 纯弹幕、Media3 完整合成、有/无音轨、VFR/旋转源、非整秒裁剪。
- [x] 整理候选 Registry 记录（14 条）且未写入正式 Registry；未将测试夹具作为正式验证记录。
- [x] 复核并登记 #13/#14/#16/#17/#5。
- [ ] 主测 iQOO UI 证据补齐（BLOCKED）。
- [ ] OPPO PGFM10、Pixel 模拟器覆盖补齐（NOT TESTED）。
- [ ] N1/N2 缺陷决策与修复（建议 P1，待审核/后续任务规划）。
- [ ] 相册人工播放/剪映导入与真机时间轴反例（NOT TESTED）。

## 10. 下一阶段依赖建议

1. 由人工/ChatGPT 审核本报告与候选记录，决定是否修复 N1、N2 后再进入后续发布/Registry 审核。
2. 补测：连接 iQOO 时使用前台保持/可靠测试宿主补齐 UI 与协调器取消套件；连接 OPPO PGFM10（API 36）与可用的 Pixel 模拟器补齐设备矩阵。
3. 明确 N1 的期望语义（Media3 裁剪末帧对齐/期望帧数规则）与 N2 的编码器选择策略（是否严格限制在声明可用编码器集合），不在 B-05 内擅自修改生产引擎或设置容差阈值。
4. 确认 #17 是否需要在 B-05 收尾修复（当前按任务指令仅登记 P2）；如需修复，再补充禁用档位点击回归测试。
5. 正式 Registry 审批前，复核候选记录的设备环境指纹与发布构建一致性；禁止自动写入正式 Registry。
