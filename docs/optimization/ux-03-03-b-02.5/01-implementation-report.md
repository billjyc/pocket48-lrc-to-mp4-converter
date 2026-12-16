# UX-03-03-B-02.5 实施报告：独立 Bootstrap 真机验证

- 任务：UX-03-03-B-02.5（独立 Bootstrap 真机验证）。
- 开工功能基线：`main @ 531f620ad051d52240ec6c8588b275ebf246f637`（工作区干净）。
- 工作期间仓库被外部 fast-forward 到 `b8d9a83`（PR #10，仅修改 `docs/README.md`、`docs/management/CURRENT_STATUS.md`、`docs/management/ROADMAP.md`；`git diff 531f620..HEAD -- app` 为空）。本阶段实际构建的 app 源码与功能基线 `531f620` 一致；本轮未 commit / push / merge。
- 契约依据：AGENTS.md、管理文档、`docs/optimization/ux-03-03-b/06-r2.1.1-errata-rev2.2.md`（Rev.2.2 Final Patch 3）、R2.1.1 Bootstrap 与产物验证契约（`01-architecture-audit-r2.1.1.md` §5/§6、`02-implementation-design-r2.1.1.md` §5/§6、`04-decision-log-r2.1.1.md` D-040/D-041、`03-capability-matrix-r2.1.1.md` §6）、已批准 Registry 稳定序列化规范。
- 结论：独立于生产导出门禁的 debug-only Bootstrap 验证机制已完成；NOH-AN00 上 4 组目标规格/模式全部生成候选记录与产物，身份确认、容器/PTS/音轨检查与 FFmpeg 完整解码通过，状态仅为 `PENDING_HUMAN_REVIEW`，正式 Registry 保持空快照。

## 1. 实施目标与边界

目标：

1. 建立仅测试/Debug 可访问的独立 Bootstrap 测试入口，不依赖已有 VERIFIED 记录，不依赖 B-04 生产编码器捕获与发布前验证。
2. 查询指定规格 AVC 候选编码器，通过独立测试机制选择并请求目标编码器，捕获实际编码器身份并绑定唯一任务 ID。
3. 严格区分「请求编码器 / 实际使用编码器 / 经人工审核的 VERIFIED 编码器」。
4. 优先复用真实渲染与视频合成链路，生成测试 MP4 并完成产物检查（容器、MIME/宽高/帧率事实、Sample 读取、PTS 单调性/重复时间戳/帧间隔、音轨一致、FFmpeg 完整解码）。
5. 失败、取消、超时、身份无法确认或证据不完整时一律不认定候选合格，更不认定 VERIFIED；归档候选与失败证据，等待人工审核。

未做/禁止项：

- 未修改任何生产源码、生产导出门禁、冻结 `ExportPolicyResolver`、`ExportCoordinator`、`PrepareExportUseCase`、`Media3ExportEngine`、`Mp4Exporter`、编码器选择/回退、音视频同步、UI/ViewModel/Manifest/Gradle/资源。
- 未修改正式 `VerifiedOutputRegistry`，未生成或提升 VERIFIED；未提前实施 B-03/B-04。
- 未新增依赖；仅使用既有 Android/Media3/Guava（经 Media3 传递）/FFmpegKit 依赖。

## 2. 实际实现

新增代码全部位于 debug / androidTest / test 源集；release 包不包含 Bootstrap 入口与实现。

### 2.1 仅 Debug 可访问的独立入口

- `app/src/debug/java/com/pockt48/lrc_to_cc_video/debug/bootstrap/DebugBootstrapEntryPoint.kt`
  - `@EntryPoint @InstallIn(SingletonComponent::class)`，仅暴露 `DeviceEnvironmentCollector`、`DeclarationCapabilityQuery`、`FfmpegEngine`、`RegistryVersionSource`（只读快照）。
  - 不暴露或修改生产导出门禁、警告确认、Registry 写入或生产编码器捕获。
- 所有 Bootstrap 模型、管线、验证器与执行器均位于 `app/src/debug/.../debug/bootstrap/`；`app/src/androidTest/.../debug/bootstrap/BootstrapVerificationTest.kt` 仅通过该入口驱动。

### 2.2 候选编码器查询与确定性选择

- `BootstrapEncoderCatalog.kt`：
  - 复用生产 `DeclarationCapabilityQuery`（`AndroidDeclarationCapabilityQuery`）查询目标 `OutputSpec`，记录四态结果（`Supported(encoders)` / `Unsupported` / `QueryFailed` / `NotQueried`）；
  - 同口径调用既有 `scanAvcSurfaceEncoders()` 获取扫描诊断；候选选择仍以声明查询结果为准，不依赖 VERIFIED 记录；
  - 候选为空或声明非 `Supported` 时直接 Fail Closed，不进入编码。
- `BootstrapModels.kt` 中的 `selectBootstrapEncoder`：
  - 显式指定编码器名时仅在候选集合内匹配，否则 `REQUESTED_NOT_IN_CANDIDATES`；
  - 未指定时按「硬件编码器优先、同名硬件属性按 codecName 升序」确定性选择，不依赖 `MediaCodecList` 枚举顺序；
  - NOH-AN00 选择 `OMX.hisi.video.encoder.avc`（hardwareAccelerated=true）。

### 2.3 独立测试选择与捕获机制（不依赖 B-04）

- `BootstrapMedia3Pipeline.kt`：
  - **独立请求目标编码器**：实现 `EncoderSelector`，只返回请求的 `MediaCodecInfo`（按 `codecName` 精确匹配）；用 `DefaultEncoderFactory.Builder.setEnableFallback(false).setEnableFormatFallback(false)` 关闭回退与格式降级，避免静默换用其他编码器。
  - **独立捕获实际编码器**：包装 `Codec.EncoderFactory`，在 `createForVideoEncoding` / `createForAudioEncoding` 时捕获 Media3 `Codec.getName()`，记录 `taskId` 绑定日志，并写入 `BootstrapEncoderCapture(taskId, requestedCodecName, capturedVideoCodecName, capturedAudioCodecName, captureSource)`。
  - **复用真实渲染/合成链路**：
    - 复用生产 `ExportPlan`、`ExportClip`、`CommentRenderer`、`RenderTimeline`（经 `CommentRenderer`）、`CompositionPlan.of`、`PreviousFrameEffect`、`SinglePendingDecoderFactory`；
    - 与生产 `Media3ExportEngine` 保持一致的 Media3 Transformer 构造：`setVideoMimeType(VIDEO_H264)`、纯弹幕 `Presentation + OverlayEffect`、合成三路序列（透明时钟图片 → 视频副流（Crop/FrameCache/PreviousFrameEffect）→ 背景图）+ 直通 AAC 音轨、`setTransmuxAudio`、`VideoCompositorSettings` 锚点/缩放、API 31+ 单待解码资产加载器；
    - 说明：因 B-04 生产编码器注入点尚不存在且禁止修改生产引擎，Bootstrap 在 debug 源集独立组装同一套 Media3 Transformer 管线并注入测试选择/捕获工厂；生产 `Media3ExportEngine.kt` 未改动。不是裸 `MediaCodec` 测试。
  - 取消：`Transformer.cancel()` + 输出残片删除 + 临时背景图清理，使用 `NonCancellable` 保证清理完成。

### 2.4 产物验证（独立于 B-04 生产发布前验证）

- `BootstrapArtifactVerifier.kt`：
  1. **MediaExtractor 容器与全 Sample 扫描**：
     - 打开文件、轨道数量、视频/音频轨道数；
     - 视频 MIME 必须为 `video/avc`，宽高必须等于目标规格；
     - 读取视频/音频全部 Sample，记录 Sample 数、关键帧数、格式时长、`KEY_FRAME_RATE`（若存在）；
     - `BootstrapPtsInspector` 检查 PTS：单调性、重复时间戳、非单调计数、平均帧率、最小/最大/平均帧间隔；
     - 重复时间戳或非单调 PTS 判为失败；帧间隔只记录事实，`frameRateTolerancePolicy = "PENDING"`，不自定义 CFR/VFR 容差阈值；
     - 音轨与导出计划严格比对：`PureDanmu`/`NoTrack` 期望 0 音轨；`Original` 期望 1 条 `audio/mp4a-latm` 且 Sample 非空。
  2. **设备端 FFmpeg 完整解码**：
     - 复用生产 `FfmpegEngine` 执行 `ffmpeg -v error -i <file> -f null -`，显式记录 `decodeMode = full-decode-to-null`、`streamCopy = false`；
     - 先执行 `-version` 记录 FFmpeg 实际执行环境（on-device Android/API/ABI、依赖坐标、版本行、退出码、耗时）；
     - 解码记录完整命令、退出码、耗时、自报帧数/媒体时长、日志尾部、超时/取消与 Native 终止信息；
     - 超时或取消 Fail Closed，不视为通过。
  3. 容器/解码异常均转为结构化失败结果，不抛出未处理异常。

### 2.5 执行器、候选记录与人工审核门禁

- `BootstrapRunner.kt`：
  - 流程：环境采集 → 候选查询 → 选择/请求 → Bootstrap 管线编码（带编码超时） → 捕获身份绑定 taskId → 产物归档 → 临时目录清理与校验 → 容器/PTS/音轨/FFmpeg 完整解码 → 资格判定 → 写入 `record.json`；
  - 证据目录：debug 包外置文件目录 `Android/data/com.pockt48.lrc_to_cc_video.debug/files/bootstrap-evidence/<taskId>/`，包含 `record.json`（成功时另有 `artifact.mp4`）；
  - 唯一任务 ID：`bootstrap-<width>x<height>@<fps>-<mode>-<timestamp>-<counter>`，捕获记录与归档目录强绑定；
  - 临时资源：`cacheDir/bootstrap-temp/<taskId>/`，成功/失败/取消/超时后清理并检查无残留，写入 `tempCleanup`；
  - 状态：`PENDING_HUMAN_REVIEW`、`NOT_ELIGIBLE`、`CANCELLED`、`TIMEOUT`、`FAILED`、`UNSUPPORTED`；
  - 资格判定（`BootstrapEligibilityEvaluator`）必须同时满足：环境 Ready、声明 Supported、请求/实际编码器齐全且一致、捕获 taskId 与任务一致、编码成功、产物非空、容器/音频/PTS 通过、FFmpeg 解码通过、临时清理成功；任一不满足即 `eligibleForVerifiedReview=false`；
  - 记录结构显式区分：
    - `encoderIdentity.requested`（请求编码器）
    - `encoderIdentity.actual` + `encoderIdentity.actualCapture`（捕获实际编码器及任务 ID 绑定）
    - `encoderIdentity.verified = null`（从未自动生成 VERIFIED）
    - `verified = false`、`humanReview.reviewed = false`、`humanReview.status = PENDING_HUMAN_REVIEW | NOT_ELIGIBLE`
  - 记录包含设备身份、环境解析与完整环境指纹、Media3 版本、pipelineVersion、构建 SHA/工作区脏标记/APK SHA-256、输入夹具 SHA-256、输出规格、模式、候选/请求/实际编码器、编码摘要、产物检查、FFmpeg 环境与解码结果、失败证据、临时清理与 PENDING 备注。
- **不调用任何 Registry 构建/写入 API**；`BootstrapCandidateRecord` 不提供转换为 `VerifiedOutputRecord` 的路径。

### 2.6 固定短测试样本

- `BootstrapTestSamples.kt`：
  - PureDanmu：固定 3 条弹幕时间线（100/500/900ms）与固定绿底样式，不依赖外部素材；
  - Composition：固定使用测试 APK 内置 `video/sample_h264_aac.mp4`（320×240、30fps、2s、H.264/AAC，SHA-256 `aa6d91db...963b2`）；运行时计算并记录实际 SHA-256 与字节数；
  - 两种模式统一裁剪 1.5s（30fps，预计 45 帧），目标画布 1280×720 或 1920×1080；纯弹幕不含音轨，合成保留原声（AAC 直通）。

## 3. 修改文件清单

### 新增（全部未跟踪；无既有文件修改）

Debug 生产源集（仅 debug 构建包含，release 不含）：

- `app/src/debug/java/com/pockt48/lrc_to_cc_video/debug/bootstrap/DebugBootstrapEntryPoint.kt`
- `app/src/debug/java/com/pockt48/lrc_to_cc_video/debug/bootstrap/BootstrapModels.kt`
- `app/src/debug/java/com/pockt48/lrc_to_cc_video/debug/bootstrap/BootstrapEncoderCatalog.kt`
- `app/src/debug/java/com/pockt48/lrc_to_cc_video/debug/bootstrap/BootstrapTestSamples.kt`
- `app/src/debug/java/com/pockt48/lrc_to_cc_video/debug/bootstrap/BootstrapMedia3Pipeline.kt`
- `app/src/debug/java/com/pockt48/lrc_to_cc_video/debug/bootstrap/BootstrapArtifactVerifier.kt`
- `app/src/debug/java/com/pockt48/lrc_to_cc_video/debug/bootstrap/BootstrapRunner.kt`

测试：

- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/debug/bootstrap/BootstrapVerificationTest.kt`
- `app/src/test/java/com/pockt48/lrc_to_cc_video/debug/bootstrap/BootstrapEligibilityTest.kt`
- `app/src/test/java/com/pockt48/lrc_to_cc_video/debug/bootstrap/BootstrapPtsInspectorTest.kt`

文档与证据：

- `docs/optimization/ux-03-03-b-02.5/01-implementation-report.md`
- `docs/optimization/ux-03-03-b-02.5/02-test-and-acceptance-report.md`
- `docs/optimization/ux-03-03-b-02.5/evidence/`（原始记录/产物/仪器化输出/logcat/构建日志）

未修改：生产源码、Gradle、Manifest、资源、applicationId、签名配置、Registry 序列化/数据、`ExportPolicyResolver`、`ExportCoordinator`、`Media3ExportEngine`、`Mp4Exporter`、`ExportAuthorizationEvaluator`、`ExportWarningAuthority`。

## 4. 契约与禁止事项符合性

| 要求 | 实施证据 |
|---|---|
| 独立于生产导出门禁的测试机制 | 全部在 debug/androidTest/test 源集；生产文件零修改；独立 Hilt EntryPoint 仅 debug |
| 不依赖已有 VERIFIED 记录 / 不依赖 B-04 | 候选来自声明能力查询；测试断言正式 Registry 为空；未修改 `ExportCoordinator`/生产发布前验证 |
| 查询指定规格 AVC 候选 | `BootstrapEncoderCatalog` 复用生产声明查询 + 扫描诊断 |
| 独立选择并请求目标编码器 | 确定性选择；`RequestedVideoEncoderSelector` 只返回目标编码器；关闭 fallback/formatFallback |
| 捕获实际编码器并绑定唯一任务 ID | `CapturingEncoderFactory` 捕获 `Codec.getName()` 写入 `actualCapture.taskId`，与任务 ID 强校验 |
| 严格区分请求/实际/VERIFIED | 记录 `encoderIdentity.requested/actual/verified(null)`、`humanReview`；JVM 测试断言 `verified=false`、`verified=null` |
| 复用真实渲染与合成链路 | 复用 `ExportPlan`/`CommentRenderer`/`CompositionPlan`/`PreviousFrameEffect`/`SinglePendingDecoderFactory` 与生产一致 Media3 配置；非裸 MediaCodec |
| 生成测试 MP4 并完成产物检查 | 4 组 NOH-AN00 测试生成产物并完成容器/PTS/音轨/FFmpeg 完整解码检查 |
| 失败/取消/超时/证据不完整禁止 VERIFIED | 资格评估器 + 设备负向用例；状态 `FAILED/CANCELLED/TIMEOUT/NOT_ELIGIBLE` 均 `eligible=false` |
| 归档候选记录等待人工审核 | `record.json` + `artifact.mp4` 归档；`humanReview.reviewed=false`；未生成 VERIFIED |
| 不修改生产导出门禁/冻结 resolver/正式 Registry | 未修改相关文件；设备测试断言 Registry 空快照且哈希为批准的 `dc5729...` |
| 不提前 B-03/B-04/B-05 | 未实现输出规格浮层、生产编码器捕获/发布前验证或正式记录提升 |
| 不引入无关依赖或重构 | 无 Gradle 依赖变更；仅新增 debug/test 代码 |
| 不自动提交/推送/合并/发布 | 未执行任何 Git 写操作；当前 HEAD 变化来自外部 fast-forward |

## 5. Git 审核证据

```text
$ git branch --show-current
main
$ git rev-parse HEAD
b8d9a832998d1d5d317974951bff7d16b99318f0
$ git diff --stat 531f620ad051d52240ec6c8588b275ebf246f637..HEAD -- app
（空）
$ git diff --stat 531f620ad051d52240ec6c8588b275ebf246f637..HEAD
 docs/README.md                    |  2 +-
 docs/management/CURRENT_STATUS.md | 13 +++++++++----
 docs/management/ROADMAP.md        | 10 +++++-----
 3 files changed, 15 insertions(+), 10 deletions(-)
$ git status --short
?? app/src/androidTest/java/com/pockt48/lrc_to_cc_video/debug/
?? app/src/debug/java/com/pockt48/lrc_to_cc_video/debug/bootstrap/
?? app/src/test/java/com/pockt48/lrc_to_cc_video/debug/
?? docs/optimization/ux-03-03-b-02.5/
$ git diff --stat -- app
（空：无既有跟踪文件改动）
$ git diff --check
（空）
```

说明：`git status --short` 中的 `docs/management/*` 变化来自外部 fast-forward（PR #10），不属于本轮修改；功能基线为任务指定 `531f620`。设备证据记录的 `build.gitHeadSha` 为功能基线 `531f620`，并同时记录 `workingTreeDirty=true` 与最终 debug APK SHA-256 `af88e197ceafd80c24519b1e674f0bcdc9e708ce8147dcbb15bf30d7e913c863`。

## 6. 已知风险与限制

1. Bootstrap 管线在 debug 源集复用生产渲染/合成原语并保持与生产 `Media3ExportEngine` 相同的 Transformer/合成配置，但没有直接调用生产 `Media3ExportEngine` 类（因 B-04 之前无生产编码器注入点且禁止修改生产引擎）。若后续要求「逐字复用生产引擎类」，需在 B-04 引入最小可注入边界后再评估。
2. Bootstrap 未执行人工审核；`record.json` 只是候选/失败证据，不是 VERIFIED。正式 Registry 保持合法空快照。
3. 帧率容差/CFR/VFR 语义保持 `PENDING`，记录仅如实给出平均帧率与 PTS 间隔/重复/单调性事实，未设定通过阈值。
4. `BootstrapMedia3Pipeline` 中合成音频使用 `setTransmuxAudio(true)` 直通源 AAC，因此合成记录的 `capturedAudioCodecName = null`（无音频重编码器），音轨一致性由 MediaExtractor 轨道 MIME/Sample 校验确认。
5. 取消用例在编码启动钩子处取消，故取消记录无实际编码器捕获（符合预期，`eligible=false`）。
6. 仅验证 NOH-AN00 / Android 12 / API 31；API 28 与其他设备矩阵未验证。`Codec.getName()` 在本设备返回与请求一致的 `OMX.hisi.video.encoder.avc`，不构成对其他设备/系统版本的保证。
7. FFmpeg 全量解码耗时/资源对长视频的影响仍为 UNCONFIRMED（本轮仅 1.5s 短样本）。

## 7. 下一阶段依赖建议

1. 由人工审核 `evidence/bootstrap/01`～`04` 候选记录（含产物 MP4 与 FFmpeg 解码证据），决定是否/如何构建正式 VERIFIED 记录并随版本内置 Registry；本阶段不自动提升。
2. 审核通过后按既有限制推进 B-03（输出规格浮层/五态 UI 夹具）与 B-04（生产编码器捕获/发布前产物验证）；B-05 多设备矩阵沿用本阶段记录格式与证据字段。
3. 如需在多设备/API 28 上复用 Bootstrap，仅安装 debug APK 后重跑 `BootstrapVerificationTest` 并归档；不修改生产路径。
