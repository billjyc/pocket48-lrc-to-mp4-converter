# Phase 10.4 · 生产接入方案

状态：**P1–P4 已落地**（引擎内核、数据与状态、编排与校验、UI 均已合入 `main`）。本文记录接入路径、改动边界与各批实测证据，作为后续维护依据；剩余验证缺口集中在 §7。
依据：[01-design.md](01-design.md) v1.2 冻结构造 · [03-report.md](03-report.md) 门禁判定 · [06-aac-and-frame-poc.md](06-aac-and-frame-poc.md) 复验数据 · [02-gates.md](02-gates.md) 复现方式。
UI 依据：[design/00-design-spec.md](design/00-design-spec.md) V1.1 · [design/wireframes.html](design/wireframes.html)。

## 1. 冻结的生产合成构造

门禁冻结的唯一路径，接入时不得改动顺序与取帧规则：

1. **主时钟**：30fps 透明（或模板纯色）图片序列，`MediaItem.Builder().setImageDurationMs(plan.durationMs)`，`setFrameRate(30)`。承担输出时钟、帧率与帧数，不承担画面内容。
2. **视频副流**：单个 `EditedMediaItem`，裁剪区间 `[videoStartUs, endUs)`，效果链固定为 `Crop` → `FrameCache(2)` → `PreviousFrameEffect(offsetUs, durationUs)`。**禁止**对该 item 调用 `setFrameRate(30)`。
3. **背景**：不透明图片/纯色序列，位于视频之后叠加。
4. **弹幕**：`Composition` 级 `Effects(videoEffects = listOf(OverlayEffect(danmuOverlay)))`，最后应用。
5. **音频**：视频 item 走 `withAudioAndVideoFrom`，仅当 AAC 兼容时 `setTransmuxAudio(true)`；不兼容直接拒绝，不静默转码。
6. **解码器**：API 31+ 用 `Codec.DecoderFactory` 包装覆盖 `getMaxPendingFrameCount() = 1`。
7. **预滚**：非零起点时视频起点前移 ≥500ms 取前一同步帧，起点差只在视频 item 内扣除一次；0 起点不预滚。

## 2. 数据与状态模型

| 改动 | 位置 | 说明 |
|---|---|---|
| 新增 `ExportMode { Composition, PureDanmu }` | `domain/model/ExportMode.kt`（新） | 显式模式，不再由 `video != null` 派生 |
| `ExportPlan` 增 `video: VideoAsset?`、`mode: ExportMode` | `domain/model/ExportPlan.kt:3-20` | 现无任何视频素材字段；`clip`/`style`/`timeline` 保持 |
| `ExportState.Working` 增 `stage: ExportStage` | `domain/model/ExportState.kt:18-31` | 7 阶段：等待、准备素材、初始化引擎、合成编码、封装验证、保存相册、完成 |
| `ExportJournal.Record` 增 `mode` | `data/export/ExportJournal.kt:21-30` | 旧记录缺字段按 `video != null` 回落，与 `terminalState()` 同处兼容 |
| 废弃 `compositionExportEnabled` | `ui/editor/EditorUiState.kt:68-71` | 改为 `canExport` 依 `mode` 与素材可用性判定；有视频缺省 `Composition`，无视频仅 `PureDanmu` |
| `EditorUiEvent.ExportModeChanged(mode)` | `ui/editor/EditorUiState.kt` / `EditorViewModel.kt` | 切换不删素材、不改配置、不重置 `videoRegion`/`videoFitMode`，预览同步 |

拒绝条件直接复用已有 `VideoMetadata.supportedForComposition`（`domain/model/VideoAsset.kt:59-61`）：HDR、非 AVC 视频、非 AAC 音频一律拒绝并给出可操作提示，不做 tone-map，也不引入兼容开关。

## 3. 引擎层改动

改造 `data/export/engine/Media3ExportEngine.kt`（不新增第二个引擎，避免 `ExportEngineKind` 分叉与双份取消/清理逻辑）：

- `encode(...)`（`:58-105`）按 `plan.mode` 分支：`PureDanmu` 保持现有单流静态图实现不变；`Composition` 构建 `Composition.Builder(sequences)`。
- 现文件内**没有** `Composition`/`EditedMediaItemSequence`/`VideoCompositorSettings`/`setTransmuxAudio` 的构造（仅 import `Composition` 用于监听器签名），需按 `app/src/androidTest/.../experiment/CompositionGateTest.kt:208-274` 的已验证写法移植。
- 必须显式关闭编码器回退：`DefaultEncoderFactory` 默认回退会把超规格尺寸与不可用 MIME 静默降级（见 §7），与「仅 SDR AVC + 规格来自快照」冲突。
- 复用现有 `Presentation.createForWidthAndHeight(...)`（`:89-93`）、`DanmuOverlay`（`:241-258`）、`Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264)`（`:114-117`）、取消清理（`:143-153`）与进度轮询（`:107-154`、`:262-265`）。
- 进度：`Composition` 路径下 `getProgress` 可用，按 1..99 采用；不可用时才用 `renderedUs` 估算，规则不变。100 仅在验证与发布成功后发出。
- 新增 `data/export/engine/CompositionPlan.kt`：把 `ExportPlan` + `VideoAsset` 翻译为 sequences/effects/音频策略，保持纯函数、可 JVM 单测。

**需从 androidTest 迁入 main 的能力**（实验类保留作回归对照）：

| 来源 | 生产落点 |
|---|---|
| `experiment/PreviousFrameEffect.kt:14-103` | `data/export/engine/PreviousFrameEffect.kt` |
| `experiment/SinglePendingDecoderFactory.kt:13-26` | `data/export/engine/SinglePendingDecoderFactory.kt`（保留 `@RequiresApi(31)`） |
| `FrameCache` 使用方式（item 效果链） | 同 `CompositionPlan` |
| AAC 直通判定 | `CompositionPlan` + `VideoMetadata` |

## 4. 素材访问与任务编排

- `VideoAssetAccess`（`domain/model/VideoAsset.kt:26-35`）在提交时解析为 `File`/`Uri`，`Unavailable` 直接拒绝提交并提示重新导入。
- 任务 ID 锁定版本化文件租约；`ExportCoordinator`（`data/export/ExportCoordinator.kt:36-222`）现有 `submit`（`:71-110`）与 `restore`（`:55-69`）逻辑保留，新增：替换项目时新建版本、缓存清理跳过租约、失败/取消清残片（现有 `finishLocked` `:154-183` 已覆盖终态互斥）。
- 中断与重试：现有 `ExportState.Interrupted` + `restore()` 可用；`ExportService.onTimeout`（`:132-139`）保留。**不新增自动重试**，UI 侧仍为「用户再次触发导出」。
- `ExportJournal`（`:17-82`）记录 `mode` 与素材指纹，进程重建后据此判定能否从头重试；不可恢复阻塞才评估独立媒体进程（本期不做）。
- 前台服务类型、通知与取消动作（`ExportService.kt:72-78`、`:93-95`、`:126-130`）不改。
- P3 落地口径：租约以引用计数 + `video-assets/pending-delete.json` 磁盘记账实现，未引入独立版本目录；「替换项目时新建版本」由既有 `reauthorize` 递增 `version` 承担，租约期间的替换只出账、不删在用的私有副本。

## 5. UI 改动

| 界面 | 改动 | 现状锚点 |
|---|---|---|
| 导出确认页 | 7 步层级、模式分段控件、原声四态、快照规格、固定底部唯一主按钮 | `ui/editor/EditorToolPanels.kt:194-223` `OutputTool` |
| 音轨行 | 由只读「无音频」改为四态可交互（保留/关闭/无音轨/纯弹幕不展示） | `EditorToolPanels.kt:222`、`res/values/editor_workspace_strings.xml:63-64` |
| 导出按钮 | `canExport` 改为依 `mode`；纯弹幕路径回归必须保持 | `ui/editor/EditorWorkspaceScreen.kt:132-134,163-165` |
| 进度页 | 7 阶段步进器 + 9 状态（不确定进度、进度不可取、长时间无进展、取消中、取消超时、中断、失败、可重试） | `ui/editor/RenderTaskScreen.kt`（阶段映射需与新增 `ExportStage` 对齐） |
| 成功页 | 去重分享入口、剪映教程折叠且仅有音轨时展示、返回编辑/继续创作 | `ui/gallery/ExportResultScreen.kt:151` `ResultDetails` |
| 异常页 | 8 类独立状态并区分可重试 | 同上，新增错误分类映射 |

UI 规格以 [design/00-design-spec.md](design/00-design-spec.md) 为准，令牌不得新增色值。

## 6. 实施顺序

| 批次 | 内容 | 完成判据 |
|---|---|---|
| P1 引擎内核（已完成） | 迁入 `PreviousFrameEffect` / `SinglePendingDecoderFactory`；新增 `CompositionPlan`；`Media3ExportEngine` 支持 `Composition` | 纯弹幕路径回归全绿；生产引擎区域几何在真机复核 |
| P2 数据与状态（已完成） | `ExportMode`、`ExportPlan.video/mode`、`ExportState.stage`、`ExportJournal.mode`、废弃 `compositionExportEnabled` | JVM 单测覆盖派生、回落、拒绝策略 |
| P3 编排与校验（已完成） | 素材访问解析、租约、阶段上报、错误分类、中断恢复 | 取消无残片、阶段单调、重建后可显示终态 |
| P4 UI（已完成） | 确认页 7 步、音轨四态、进度 9 状态、成功页、异常 8 类 | Compose 语义节点测试 + 真机走查 |

每批独立可回滚：`ExportEngineSwitch`（`data/settings/ExportEngineSwitch.kt:22-34`）与 `ExportMode` 双开关可退回纯弹幕 + `Legacy` 路径。

### P4 实测证据（2026-12-12）

- **呈现层单点**：新增 `ui/editor/ExportPresentation.kt`，把「音轨四态」「失败八类」「进度三态」「阶段文案」从 Composable 里抽成纯函数，Compose 只做渲染。四者都是 `internal fun` + 纯 Kotlin，可脱离 Android 测。
- **确认页 7 步**：`OutputTool` 重写为固定顺序 —— 导出模式（`Choices` + 模式帮助文案）→ 分辨率 → 其他尺寸（折叠）→ 最终输出汇总（帧率 / `MP4 · H.264` / 音轨 / 时长）。`exportModeOptions.size <= 1` 时给 `workbench_mode_locked_help`，避免出现只有一项的分段控件。
- **音轨四态**：`audioStateOf(mode, video)` —— `PureDanmu` 恒为「无音轨（纯弹幕视频）」且不受素材可用性影响；`Composition` 下素材可用则按 `metadata.hasAudio` 给「保留原声 / 无音轨」，素材为空或失效给「音轨状态未知（视频素材已失效）」而不猜。
- **进度 9 状态**：`progressModeOf(stage, progress)` 把 `Waiting/Preparing/Initializing` 固定为不确定进度，`Encoding` 起有进度才画确定进度、`progress == 0` 走「进度暂不可用」；叠加 `ProgressNotices` 的两条兜底（`阶段+进度` 60s 不变 → 无进展提示、`cancelling` 10s 未落地 → 清理转后台提示）、`ExportState.Cancelled` 取消、`ExportState.Interrupted` 中断、`ExportState.Failed` 可重试/不可重试两种结尾，覆盖设计 §9 的 9 状态。
- **成功页**：`ExportResultScreen` 增可选 `note`，由 `EditorScreen` 用 `effectiveExportMode` + `video?.metadata?.hasAudio` 算出「音轨 · 保留原声 / 无音轨 / 无音轨（纯弹幕视频）」，素材不可读时不显示。`ExportState.Saved` 未加字段，成功页不反向依赖导出时刻的领域快照。
- **异常 8 类**：`presentationOf(kind)` 与 `ExportFailureKind` 八值一一对应，页面给「分类标题 + 处置说明 + 引擎原始消息」三层；`retryable == false`（`UnsupportedFormat` / `Encoder`）时底部按钮改为「返回编辑调整参数」而不是重试，避免同参数重跑。
- `./gradlew :app:testDebugUnitTest` 全绿：28 个测试类共 **152 项，0 失败**。新增 `ExportPresentationTest` 11 项（音轨四态含素材失效与纯弹幕豁免、四态文案互异、失败八类标题与说明互异、`retryable` 锁定、早段进度恒为不确定、`Encoding` 无进度归不可用、尾段只看上报进度、六阶段文案互异、取消覆盖阶段文案）。
- `./gradlew :app:lintDebug` 通过；`./gradlew :app:assembleDebug :app:assembleDebugAndroidTest` BUILD SUCCESSFUL。清理本轮变死的字符串 `workbench_start_export`、`workspace_preparing_encoder`、`workspace_result_mode`。
- **仪器化验证（Android 15 / API 35 模拟器 `P4_API35`，google_apis arm64，系统语言 zh-CN）**：
  - `-e package com.pockt48.lrc_to_cc_video.ui` → **OK (23 tests)**，覆盖 `EditorWorkspaceScreenTest`（主按钮随模式取文案 + 「导出模式」节点）、`RenderTaskScreenTest`、`OutputSettingsTest`、`ImportScreenTest`、`VideoAssetPanelTest` 等 11 个 UI 测试类。
  - `ExportCoordinatorEngineTest` → **OK (8 tests)**，模拟器软件编码下真实跑通 Media3 / Legacy 两条导出、取消清理、通知进度与进程中断恢复。
- **模拟器环境两个坑（记录以免误判为回归）**：
  - 默认 AVD 为 API 36.1 时，Espresso 3.5.1 依赖反射调用 `InputManager.getInstance()`，该方法在 Android 16 已移除，所有 Compose UI 用例在 `Espresso.onIdle` 直接抛 `NoSuchMethodException`。该问题已通过升级到 3.7.0 解决（见 §7），API 36 现已 `OK (23 tests)`。
  - `ImportScreenTest` 断言的「取消」来自 `android.R.string.cancel`，跟随系统语言；英文模拟器下取到 "Cancel" 导致失败，切换 `system_locales=zh-CN` 后 3 项全通。真机为中文系统，故此前未暴露。
- **P4 真机自动化已补测（NOH-AN00 / API 31，`zh-Hans-US`，2026-12-12）**：`-e package com.pockt48.lrc_to_cc_video.ui` → **OK (23 tests)**，44.855s，覆盖 11 个 UI 测试类。此前模拟器结论在真机复现一致。**仍需人工走查**的是模拟器与自动化都覆盖不了的三项：真机硬件编码下的进度节奏、GPU 渲染外观与模拟器的一致性、成功页音轨说明的实际视觉效果。这三项不阻塞逻辑验收，但未完成前不能声称 P4 端到端已验收。

### P3 实测证据（NOH-AN00 / API 31，2026-12-12）

- **素材租约**：`VideoAssets.lease(id)` 返回 `VideoLease`，内含引用计数与磁盘记账（`video-assets/pending-delete.json`）。租约期间 `remove` 只移除登记项并出账、不删私有副本与缩略图，`VideoLease.release()` 归还后补删；素材不可读时租约 `available = false` 且不占计数。进程死亡后未完成的清理由新实例首次持锁读写时的 `drainPendingLocked()` 补做。
- **合成与纯弹幕分流**：`ExportCoordinator.acquireLease` 只在 `Composition` 取租约，`PureDanmu` 完全不触素材（与 G11 反证一致）；素材缺失或失效时抛出可定位的中文提示。`engineFor` 对合成强制走 `Media3ExportEngine`，不受 `ExportEngineSwitch` 影响，纯弹幕仍尊重开关。
- **错误分类**：`domain/model/ExportFailure.kt` 的 `ExportFailureKind` 8 值对应设计 §11 异常页，`retryable` 仅对格式与编码器问题为 false。`data/export/ExportFailures.kt` 遍历 cause 链归并 `ExportException` 错误码、`SecurityException`、`OutOfMemoryError`；ENOSPC 只按消息文本（`ENOSPC` / `No space left`）判定，匹配不到归 `Unknown` 而不猜测。`ExportState.Failed.kind` 与 `ExportJournal.Record.failure` 一并持久化，中断重建后仍能显示失败类别。
- **阶段上报**：`updateProgress` 改为按 `ExportStage.ordinal` 单调推进（进度百分比继续 `maxOf`），阶段回退不再发生。
- **导出限制解除**：`EditorUiState.canExport` 移除「只允许纯弹幕」的临时条件，有可用视频时两种模式都可导出。
- `./gradlew :app:testDebugUnitTest` 全绿：27 个测试类共 **141 项，0 失败**。新增 `ExportFailuresTest` 10 项（错误码映射、cause 链包装、循环引用终止、ENOSPC 判定、可重试策略）；`EditorUiStateDurationTest` 6 项改为断言「视频可用后两种模式均可导出」。
- `./gradlew :app:lintDebug` 通过。`ExportFailures.kt` 读取 Media3 错误码需 `androidx.annotation.OptIn` + `UnstableApi`，用 kotlin 的 `OptIn` 会被 `UnsafeOptInUsageError` 拦下。
- **设备用例**：`VideoAssetStoreTest` `OK (9 tests)`，新增 3 项租约用例（租约期间移除不删副本、归还后补删；不可读素材 `available = false` 且不阻塞移除；新实例补删 pending-delete）；`ExportCoordinatorEngineTest` `OK (8 tests)`，覆盖取消无残片、通知进度单调、重建后终态、引擎快照固定。
- **设备权限前置**：首次跑 `notificationReportsRealProgressDuringExport` 失败，logcat 显示 `blockNotificationByPermission: appBanned=true`，即该 debug 包在设备上 `POST_NOTIFICATIONS` 为 `granted=false`、appop `ignore`；`pm grant` + `appops set --uid allow` 后该用例通过。属设备权限状态，不是代码回归。

### P2 实测证据（2026-12-12）

- `ExportMode`（`domain/model/ExportMode.kt`）：两值 `Composition` / `PureDanmu`，`allowedFor(video)` 与 `defaultFor(video)` 实现设计 §5 规则 1–2，`restore(name)` 对旧记录回落 `PureDanmu`。
- `ExportPlan` 增 `video` 与 `mode`（默认 `ExportMode.defaultFor(video)`），`init` 显式拒绝「合成但无可用素材」与「合成但非 SDR H.264/AAC」，纯弹幕不受格式限制。
- `ExportState.Working.stage`：`Waiting/Preparing/Initializing/Encoding/Finalizing/Saving` 六值对应设计 §9 的第 1–6 阶段，第 7 阶段「完成」由 `ExportState.Saved` 表达，不重复设终态值；`ExportCoordinator` 按真实推进点更新阶段（提交 → `Preparing`、编码开始 → `Initializing`、逐帧 → `Encoding`、编码结束 → `Finalizing`、发布相册前 → `Saving`），`RenderTaskScreen.taskStageLabel` 改由阶段驱动。
- `ExportJournal.Record.mode` 随快照写入，缺失或未知值回落 `PureDanmu`；`saveTerminal` 保留原 `mode` 与 `engine`。
- `EditorUiState` 移除 `compositionExportEnabled`，改为 `exportMode` + `effectiveExportMode` + `exportModeOptions`；`EditorUiEvent.ExportModeChanged` 在素材不可用时忽略。
- `PrepareExportUseCase` 接收 `video` 与 `mode`，导出的 `ExportPlan` 携带两者。
- `./gradlew :app:testDebugUnitTest` BUILD SUCCESSFUL：新增 `ExportModeTest` 9 项（派生、回落、拒绝、`PureDanmu` 不受格式限制）、`EditorUiStateDurationTest` 扩到 6 项（模式派生、切换后可导出、素材失效回落）。
- **临时约束（P3 已解除）**：P3 落地前 `canExport` 只允许 `PureDanmu`，避免有视频时静默产出纯弹幕成片。P3 接入租约与合成分支后该条件已删除，见下节。
- **设备用例（NOH-AN00 / API 31 实跑）**：`ExportJournalTest` `OK (6 tests)`（含新增 `writtenModeSurvivesRoundTrip`、`recordWithoutModeFallsBackToPureDanmu`、`unknownModeFallsBackToPureDanmu`）；`RenderTaskScreenTest` `OK (1 test)`；`PureDanmuWithVideoTest` `OK (1 test)`。
- **G11 已通过（含限制）**：`PureDanmuWithVideoTest` 用「AVC+AAC 元数据 + 不可打开的 content URI + `mode = PureDanmu`」构造计划，成片仅 1 条 `video/avc` 轨、无音轨、1280×720、时长 1880–2200ms、进度单调。素材不可读仍成功，反证纯弹幕路径既不读素材也不夹带视频与原声。限制：未用真实视频做逐帧比对；旧草稿迁移由 `ExportMode.restore` 单测覆盖，未做老版本真实草稿文件升级。

### P1 实测证据（NOH-AN00 / API 31，2026-12-12）

- `./gradlew :app:testDebugUnitTest` 全绿；新增 `CompositionPlanTest` 8 项，覆盖 Crop/Fit 缩放、锚点、预滚扣减、音频直通、HDR 与非 AVC 拒绝。
- `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest` BUILD SUCCESSFUL，两个 APK 已安装到真机。
- `CompositionEngineTest`（生产 `encodeComposition`，夹具 `files/g104/b.mp4` 150125644 字节）：左半区 `inside=0/9 outsideBackground=7/7`；右下角 `inside=0/9 outsideBackground=5/5`；时长 3000ms、画布 1280×720、进度单调。
- `ExportEngineParityTest` 10/10 通过（580s），含进度单调与取消清理，纯弹幕路径未受影响。
- **锚点 Y 轴取反**：`setBackgroundFrameAnchor` 的 y 向上为正，原公式把右下区画到上方。生产改为 `anchorY = 1 - (top+bottom)/h`，详见 [02-gates.md](02-gates.md#生产引擎复跑p1-引擎内核)。
- **进度单调**：合成路径 `Transformer.getProgress` 估算值会回落（实测 99→98），引擎侧改为与上一次取最大值后上报。
- 未复跑 `CompositionGateTest` 门禁：实验用例仍持有自己的 `PreviousFrameEffect` / `SinglePendingDecoderFactory` 副本，迁入 main 未改变门禁执行体，等价覆盖由 `CompositionEngineTest` 承担。


## 7. 风险与未验证项

- **G6 已补测通过（含限制）**：写入中杀进程恢复、双线程并发取消、输出不可写（EISDIR/7001）、编码器初始化失败（4001）均已验证。限制：真实 ENOSPC 无 root 不可注入，以 EISDIR 等价覆盖；真实 Native 死锁不可人工制造，保留 §5 的进程隔离预案但本期不实现。
- **G9 已补测通过（含限制）**：fd 租约下删除整个缓存目录仍可导出、项目切换素材不串、背景 PNG 中途替换不影响成片（t=0.5/150/299s 仍为原色）、无授权 URI 得 2005。限制：缓存清理为 `deleteRecursively` 等价模拟，未触发真实 `onTrimMemory`/JobScheduler；「provider 存在但未授权」的 `SecurityException` 分支未覆盖，接入时需补。
- **G11 已补测通过（含限制）**：`ExportMode`、`ExportPlan.mode`、`ExportJournal.mode`、`EditorUiState.exportMode` 已落地，`PureDanmuWithVideoTest` 在真机验证「带视频 + 显式 `PureDanmu` 的成片不含视频图层与音轨」。限制：未用真实视频逐帧比对；「provider 存在但未授权」等 UI 侧切换路径留给 P4 走查。
- **合成执行链路已接入（P3）**：`ExportPlan.composition` 时 `ExportCoordinator` 取素材租约并强制 `Media3ExportEngine`，`PureDanmu` 不触素材、仍可切 `Legacy`。风险：租约是进程内状态，进程被杀后靠 `pending-delete.json` 补偿，真机用「新实例读表」等价模拟，未做真实宕机注入；`ExportFailureKind` 的 `Encoder` 类目合并了编码/解码/封装错误，UI 侧目前只能给统一提示。
- **编码器回退必须关闭**：`DefaultEncoderFactory` 默认回退会静默降级（7680×4320 → 3840×2160、`video/av01` → HEVC）。生产须 `setEnableFallback(false)` + `setEnableFormatFallback(false)`，否则规格快照与 AVC-only 约束失效。
- **真实 LRC 与真实模板联合验收未做**：门禁与联合组全部使用「蓝色模板 + 红色覆盖标记 + 每 500ms 一条测试留言」，[03-report.md](03-report.md) 已注明「B 无配套真实 LRC 校验，测试文字不能替代同源预览验收」。这是 10.4 端到端最大的语义缺口：画面几何与音轨同步已被逐帧验证，但真实 LRC 排版、真实模板外观与预览一致性仍需一次真机端到端。
- **1080p 联合组已补测（2026-12-12，NOH-AN00 / API 31）**：`frames 12699 / max_MAE 3.168 / over_3 3`，AAC 18,169/18,169 全等、`max_pts_delta_us = 0`、PTS 最大网格误差 22µs。超限帧与 720p 联合组为完全相同三帧（5900/5901/5902），已确认是空洞内的预期前驱，与分辨率无关。`verify.py`/`verify_aac.py` 的非零退出仅来自源固有尾缺音（−197.685ms），按 10.5 豁免口径单独列示。数据见 [06-aac-and-frame-poc.md §D](06-aac-and-frame-poc.md#d-性能多轮中位数与-1080p-联合组逐帧复查待真机执行)。
- **素材限定**：只支持 SDR AVC + AAC。源本身缺音的时间轴按原 PTS 保留，不插静音，个别播放器可能不自动补静音。
- **性能（2026-12-12 真机补测）**：完整 B 720p 联合组 5 轮中位数 **138.078s（3.07 倍实时）**，极差 533ms、极差占比 0.386%，低于 5% 重跑线故该组有效；1080p 联合组单轮 **224.815s（1.88 倍实时）**；1080p 直通组单次 179.234s（2.36 倍实时，未做多轮）。口径仍限本机、本夹具、本弹幕密度，不得外推为容量承诺或跨机型对比。数据与判读见 [06-aac-and-frame-poc.md §D](06-aac-and-frame-poc.md#d-性能多轮中位数与-1080p-联合组逐帧复查待真机执行)。
- 剪映仅验证本地编辑入口导入与短时播放，未导出二次成片。
- **P4 与设计 §6 的偏差（有意为之）**：设计把「唯一主按钮」放在底部 `WorkspaceFooter`。编辑器底部栏是 `EditorTools` 工具栏（样式/视频/画面/时间/导出），替换会隐藏工具入口且需新增或改造 `EditorTool`，违反「不新增一级导航」。P4 改为**顶部主按钮文案随模式变化**（`开始合成导出` / `导出弹幕视频`），底部栏保持原功能。若后续要严格按设计收口，需先单独批准 `EditorTool` 改造。
- **P4 音轨是只读展示而非独立开关**：设计 §5 表格写「四态可交互（保留/关闭/无音轨/纯弹幕不展示）」。实际导出音轨由 `ExportMode` 唯一决定（合成保原声、纯弹幕无音轨），单独「关闭原声」需要给 `ExportMode`/`ExportPlan` 增加一个维度，超出 P4「只改 UI 与 ViewModel」的边界。当前按四态展示，不提供独立开关。
- **P4 成功页音轨说明不落 Domain**：`ExportState.Saved` 没有 mode 字段，成功页说明由 `EditorUiState` 现算；进程重建后若素材已不可读，说明行不显示而不是错报。
- **10.3 遗留六项已验证（模拟器 Pixel 9 Pro XL / API 36）**：真实 LRC + 真实 MP4 端到端、Surface 前后台与横竖屏重建、旋转素材渲染方向、VFR 定位精度、`release()` 重建语义均已实测通过，明细见 [../phase-10.3/02-implementation-report.md](../phase-10.3/02-implementation-report.md#7-未验证事项)；新增 `ExoVideoPlayerTest` 8 例（真实解码 + 设备截图取样）固化。补测中发现并修复一个真实缺陷：**暂停或播完后切回前台，视频层为整块黑屏**——新建输出面不会自动重绘当前帧，且 `seekTo` 到同一时间点是空操作；现由 `ExoVideoPlayer.bindSurface` 在非播放态重绑时错开 1ms 定位触发重绘。遗留边界：`PreviewScreen`（全屏预览）不接视频图层，属需求边界，未扩范围。
- **API 36 上的 UI 用例已验证可跑（依赖已升级）**：Espresso 3.5.1/3.6.1 反射调用 `InputManager.getInstance()`，Android 16 已移除该方法，所有 Compose UI 用例在 `Espresso.onIdle` 抛 `NoSuchMethodException`。已升级 `espresso-core` → 3.7.0、`androidx.test.ext:junit` → 1.3.0（commit `0b39b40`），API 36 模拟器上 `ui` 包 **OK (23 tests)**、JVM 单测 152 项、Lint 全通过。

## 8. 明确不做

不新增图层类型、不做通用多轨编辑、不烧录 ASR 字幕、不做 HDR tone-mapping、不切换原生 MediaCodec/EGL 路径、不用 FFmpeg 做完整合成、不改 applicationId 与签名、不破坏既有模板/草稿/纯弹幕导出。
