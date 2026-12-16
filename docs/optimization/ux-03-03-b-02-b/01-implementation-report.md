# UX-03-03-B-02-B 实施报告

- 任务：UX-03-03-B-02-B（项目级 FPS、草稿持久化与 ViewModel 能力接线）。
- 开工基线：`main @ 7785793b495c2a6ff1a14743c2d903534b63c701`（工作区干净）。
- 契约依据：`docs/optimization/ux-03-03-b/06-r2.1.1-errata-rev2.2.md`（Rev.2.2 Final Patch 3）、已批准 Registry 稳定序列化规范、R2.1.1 未被补丁覆盖条款、B-02-A 实施/验收报告。
- 结论：实施完成；JVM / assembleDebug / lintDebug 通过；Android 定向真机测试（NOH-AN00 / API 31）29 项通过并已按轮次归档证据；详见 `02-test-and-acceptance-report.md`。

> 基线说明：任务输入以 B-02-A 报告 404 项 JVM 测试为参考基线。实际开工时本地 `main` 已包含 B-02-A 提交 `1ae504f` 及既有 B-02-B 提交 `35c9993`（原 ViewModel/UI 接线），因此本轮开工实测 JVM 基线为 **426**（426 - 404 = 22，来自既有 `EditorCapabilityViewModelTest` 11、`CapabilityPresentationTest` 9、`SpecCategoryClassifierTest` 2），本轮新增 20 项后为 **446**。本轮未重复实施 B-02-A，也未改动任何冻结契约或 Registry 黄金向量。

## 1. 实施目标与范围

本阶段在既有 B-02-A 能力查询体系与既有 ViewModel 接线上完成：

1. 项目级 FPS 数据流（PD-1 / D-035）：以既有 `ProjectDraft.frameRateFps: Int?` 为唯一项目级字段，贯穿状态、查询上下文、导出参数与 UI 展示读取。
2. 草稿持久化完善：独立读写 `frameRateFps` 的 `updateFrameRate`，保留严格 JSON 类型解析与业务校验分离，并补齐 Android 内置 `org.json` 运行时验证。
3. ViewModel 能力查询上下文补全：项目身份 + 请求代际纳入结果接收与生命周期控制上下文；FPS/分辨率/ExportMode/项目切换均可正确触发或以缓存复用查询。
4. 关闭 B-02-A 遗留风险：N04（Unsupported 前置硬禁止应用层接线）、N05（真实 Hilt 容器注入验证）、N06（环境/Registry 变化与缓存失效接线）、N08（定向测试证据逐轮归档）。
5. 本阶段不实现 FPS 选择 UI、输出规格浮层、Generate/ExportCoordinator 执行前门禁（B-02-C/B-03/B-04/B-05）。

## 2. 项目级 FPS 数据流

- 唯一模型：继续复用 `ProjectDraft.frameRateFps: Int? = null`（未新增第二套模型/字段）。
- `EditorUiState` 新增独立的 `frameRateFps: Int?`（项目显式记录；`null` 表示历史草稿未记录/尚未选择）与 `projectId: String?`；新增 `effectiveFrameRateFps = frameRateFps ?: output.frameRateFps`：
  - 显式项目级 FPS 优先，全局 `OutputPreferences.frameRateFps` 仅作为未初始化项目的既有兼容回落，不覆盖已保存项目 FPS；
  - `outputSpec`、`clip`、导出区间合法性、预览/工作台显示、导出确认文案均改读 `effectiveFrameRateFps`；
  - `PrepareExportUseCase` 新增可选参数 `frameRateFps: Int = output.frameRateFps`，由 ViewModel 传入 `effectiveFrameRateFps`，导出帧率与查询规格保持一致；不改变 `OutputPreferences` 的既有约束与语义。
- ViewModel 路径核对与处理：
  - 恢复草稿：`state.projectId = draft.id`、`state.frameRateFps = draft.frameRateFps`；不把 `null` 回填为 30，不触发写入。
  - 新建项目（切换来源/首次导入）：新草稿 `frameRateFps = null`，状态 `frameRateFps = null`，不继承上一项目帧率，不写入未决的新项目默认值；生效值沿用既有全局回落路径。
  - 同来源重载：保留当前项目 `frameRateFps` 与 `projectId`。
  - 删除当前项目：重置 `projectId = null`、`frameRateFps = null`。
  - 样式、模板、画布/分辨率、文本、偏移/时长、导出区间、视频素材、回放下载、导出模式等非 FPS 修改：`EditorUiState.copy` 与草稿 `read-modify-write` 均保留原 `frameRateFps`。
  - 新增 `EditorUiEvent.FrameRateChanged`：业务合法值限定为冻结契约 `OutputPresets.FRAME_RATES`（24/25/30/50/60），非法值（如 29）在业务层拒绝且不落盘、不重查；本阶段未新增任何 UI 入口。
  - 全局设置（`preferences.output`）变化时，若项目已显式保存 FPS，则 `effectiveFrameRateFps` 不变，能力查询也不会被重新触发。
  - 能力查询触发键为 `(projectId, style.size, effectiveFrameRateFps, effectiveExportMode)`；分辨率/FPS/ExportMode/项目切换均会得到一致的查询快照。

## 3. 草稿读写与恢复方案

- `ProjectDrafts` / `ProjectDraftStore` 新增 `updateFrameRate(id, frameRateFps: Int?)`：按项目 ID 校验当前草稿，只有值变化才写盘；`null` 移除字段保持未初始化语义，不自动回填默认值。
- 提取纯函数 `JSONObject.storeFrameRateFps(...)` 供 `replace` 与 `updateFrameRate` 复用；`parseFrameRateFps` 保持严格两层语义：
  - 第一层类型解析：缺失/JSON null → null（无诊断）；Int → 原值；Int 范围 Long → 安全转 Int；超 Int 范围 Long/BigInteger/Double/字符串/布尔/对象/数组 → null 并记录诊断 warning（不泄露用户内容）；
  - 第二层业务校验：合法整数（如 29）原样保留在数据层，由业务层判定不在 `OutputPresets.FRAME_RATES`，不与类型错误混淆；
  - 单个 FPS 字段异常不影响草稿其余字段读取；草稿 Schema 仍为 version 1，未升级。
- 未执行历史草稿 FPS 迁移；未改变 24/25 FPS 既有允许策略。

## 4. ViewModel 能力接线与 N04/N05/N06/N08

- `CapabilityQueryCoordinator` 仍为唯一 Singleton（Mutex、请求令牌、两层缓存、Registry 同源快照）：
  - `EditorViewModel` 仅通过现有构造函数注入 `DeviceEnvironmentCollector`、`DeclarationCapabilityQuery`、`CapabilityQueryCoordinator`，未创建第二套 Registry/缓存/协调器，未重复实现 `ExportPolicyResolver`/`VerifiedRecordLookup`。
  - `EditorCapabilityState` 新增 `projectId`；发布结果前同时校验本地代际与当前 `projectId`，旧项目/旧规格/已取消请求不会覆盖当前状态；耗时 MediaCodec 查询由注入的 `@Named("capability")` 后台调度器执行，协调器在 Mutex 外执行查询。
  - 查询 Key（`DeclarationCacheKey` / `VerificationCacheKey`）未改动；`projectId` 与请求代际仅作为结果接收与生命周期控制上下文。
- N04：保留 `queryDeclarationWithoutEnvironment` 接线；ViewModel 在非 Ready 环境传入直接声明查询。`ExportPolicyResolver` 顺序为 Unsupported 前置硬禁止 → 环境状态 → 防御性匹配 → 24/25 FPS 门禁 → 通用矩阵。测试覆盖 Pending/Incomplete/Ready + Unsupported → Block、非 Ready 无 Unsupported 按环境状态、QueryFailed 不降级为 Unsupported、旧规格 Unsupported 不污染当前规格。
- N05：`CapabilityHiltInjectionTest` 保留原有容器单例/正式 Registry/共享缓存断言，并新增真实 Hilt ViewModel 注入测试：通过 `MainActivity` 的 Hilt `ViewModelProvider.Factory` 获取 `EditorViewModel`，等待真实设备能力解析完成，断言 `state.outputSpec == capability.spec`、`projectId` 一致，且发布结果 `requestToken` 等于容器内单例协调器 `currentToken()`，证明 ViewModel 使用正式能力依赖与同一共享缓存协调体系。
- N06：环境刷新触发点为 ViewModel 初始化与 `EditorScreen` `ON_RESUME`（无轮询/持久化/远程更新）；环境变化调用 `invalidateEnvironment()`（两层失效），环境不变但 Registry 版本变化调用 `invalidateRegistryVersion()`（仅验证层失效）；查询期间环境变化/项目切换由取消旧 Job + 代际/项目校验 + 协调器令牌保证旧结果不覆盖新状态、不复用旧环境 VERIFIED。
- N08：每个定向 Android 测试类执行后立即将 `TEST-NOH-AN00 - 12.xml` 与对应 `NOH-AN00 - 12/`（含 `logcat-*.txt`）复制到 `docs/optimization/ux-03-03-b-02-b/evidence/<轮次>/`，互不覆盖。

## 5. 实际修改文件

生产代码（已跟踪修改）：

- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/repository/ProjectDrafts.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/ProjectDraftStore.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/domain/usecase/PrepareExportUseCase.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorUiState.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorCapabilityState.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModel.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorScreen.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/ExportRangeControls.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorToolPanels.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/PreviewScreen.kt`
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/CustomTemplateEditorScreen.kt`

测试：

- 修改：`test/.../data/settings/FrameRateJsonTest.kt`、`test/.../domain/cache/CapabilityQueryCoordinatorTest.kt`、`test/.../ui/editor/EditorCapabilityViewModelTest.kt`、`test/.../ui/editor/EditorViewModelTest.kt`、`androidTest/.../di/CapabilityHiltInjectionTest.kt`
- 新增（未跟踪）：`androidTest/.../data/settings/FrameRateJsonAndroidTest.kt`、`androidTest/.../data/settings/ProjectDraftStoreFrameRateTest.kt`

证据与报告：

- `docs/optimization/ux-03-03-b-02-b/evidence/01-frame-rate-json-android/` ～ `08-editor-workspace-regression/`
- 本报告与 `02-test-and-acceptance-report.md`。

## 6. 冻结契约符合性

| 契约/要求 | 实施证据 |
|---|---|
| PD-1 / D-035：`ProjectDraft.frameRateFps`；`EditorUiState.frameRateFps` 独立；`OutputPreferences` 降级为新建默认回落 | 复用既有字段；`EditorUiState.frameRateFps` 独立；`effectiveFrameRateFps = frameRateFps ?: output.frameRateFps` |
| 不擅自裁决 PENDING（旧草稿迁移、新项目默认 FPS、设置页是否保留默认 FPS） | 无迁移代码；恢复 `null` 保持 `null` 且不写回；新项目 `frameRateFps = null`；`OutputPreferences` / 设置页未改 |
| Final Patch 3 §5：数据类型解析与业务校验分离；严格类型表 | `parseFrameRateFps` 严格保留；JVM + Android `org.json` 实测（Int/Long 边界/字符串/小数/指数/布尔/对象/数组/缺失/null） |
| 24/25 FPS 策略不由解析层删除/替换 | 解析层原样返回 24/25/29 等整数；业务层使用冻结 `OutputPresets.FRAME_RATES` 判定 |
| 不改变缓存 Key 结构；项目身份/代际不进入底层设备能力缓存 Key | `DeclarationCacheKey`/`VerificationCacheKey` 未修改；`projectId`/代际仅在 `EditorCapabilityState` 与本地代际保护 |
| 状态模型保持四态/五态/ExportPolicyResolution | 全套领域模型未修改；`EditorCapabilityState` 仅透出领域结果 |
| 空 Registry 不伪造 Available/VERIFIED | 空 Registry 下 Supported + NotMatched → Unverified/Block；`Available` 仅来自 `Matched` |
| Unsupported 前置硬禁止优先级 | 协调器 + `ExportPolicyResolver`（未改顺序）；新增 Ready + Unsupported、旧规格 Unsupported 不污染测试 |
| 复用正式依赖、不重复实现策略/匹配 | 构造器注入现有 Hilt 单例；未修改 `ExportPolicyResolver`/`VerifiedRecordLookup`/Registry 序列化 |
| 不修改生产导出链路/Media3/FFmpeg/GL/CompositionPlan/ExportCoordinator | 未触碰上述文件；仅 `PrepareExportUseCase` 增加带默认值的 `frameRateFps` 参数并保持既有默认行为 |

## 7. 保留的 PENDING 与 UNCONFIRMED

- PENDING（未裁决）：
  1. PD-1 后续：旧项目从全局 FPS 迁移策略；新项目初始 FPS 默认值；设置页是否保留「仅新建项目默认 FPS」。
  2. PD-3 后续：关闭纯弹幕回退的量化验证门槛。
  3. Bootstrap 交互细节；CFR/VFR 产品语义与帧率容差阈值；五态查询实现绑定。
  4. `QueryFailed + Matched`、`NotQueried + Matched` 最终产品策略（实现保持 `PendingDecision`）。
  5. `EncoderIdentity` 字段扩展、多编码器 `Ambiguous` 人工裁决流程。
- UNCONFIRMED（保持）：Android AOSP `org.json` 在其它系统版本的整数装箱行为（本轮实测 NOH-AN00 API 31：整数字面量为 `Integer`，超 Int 为 `Long`，超 Long 为 `Double`）；`EncoderSelector` 实际采用保证；FFmpeg 完整解码行为；`Mp4Probe` VFR 帧率可靠性；`pipelineVersion` 变化影响范围等。
- NOT TESTED：API 28 真机兼容性（N07 继续保留）；N09 `pipelineVersion` 维护机制仅有明确常量来源；N10 完整源码 Diff 独立审核待后续人工/ChatGPT 审核。

## 8. Git 变更证据

### 8.1 开工基线（执行记录）

```text
$ git branch --show-current
main
$ git rev-parse HEAD
7785793b495c2a6ff1a14743c2d903534b63c701
$ git status --short
（空，工作区干净）
$ git diff --stat
（空）
$ git diff --check
（空）
```

### 8.2 交付状态（未 commit / push / merge）

当前分支：`main`；HEAD 仍为 `7785793b495c2a6ff1a14743c2d903534b63c701`（本轮未执行 commit/push/merge）。

`git status --short`：

```text
 M app/src/androidTest/java/com/pockt48/lrc_to_cc_video/di/CapabilityHiltInjectionTest.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/data/settings/ProjectDraftStore.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/domain/repository/ProjectDrafts.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/domain/usecase/PrepareExportUseCase.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/CustomTemplateEditorScreen.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorCapabilityState.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorScreen.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorToolPanels.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorUiState.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModel.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/ExportRangeControls.kt
 M app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/PreviewScreen.kt
 M app/src/test/java/com/pockt48/lrc_to_cc_video/data/settings/FrameRateJsonTest.kt
 M app/src/test/java/com/pockt48/lrc_to_cc_video/domain/cache/CapabilityQueryCoordinatorTest.kt
 M app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorCapabilityViewModelTest.kt
 M app/src/test/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorViewModelTest.kt
 M docs/optimization/ux-03-03-b-02-b/01-implementation-report.md
 M docs/optimization/ux-03-03-b-02-b/02-test-and-acceptance-report.md
?? app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/settings/FrameRateJsonAndroidTest.kt
?? app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/settings/ProjectDraftStoreFrameRateTest.kt
?? docs/optimization/ux-03-03-b-02-b/evidence/
```

源码差异（`git diff --stat -- app`）：

```text
 app/src/androidTest/.../di/CapabilityHiltInjectionTest.kt     |  65 +++++
 .../data/settings/ProjectDraftStore.kt                        |  17 +-
 .../domain/repository/ProjectDrafts.kt                        |   2 +
 .../domain/usecase/PrepareExportUseCase.kt                    |   5 +-
 .../ui/editor/CustomTemplateEditorScreen.kt                   |   2 +-
 .../ui/editor/EditorCapabilityState.kt                        |   2 +
 .../ui/editor/EditorScreen.kt                                 |   2 +-
 .../ui/editor/EditorToolPanels.kt                             |   4 +-
 .../ui/editor/EditorUiState.kt                                |  17 +-
 .../ui/editor/EditorViewModel.kt                              |  68 +++-
 .../ui/editor/ExportRangeControls.kt                          |   4 +-
 .../ui/editor/PreviewScreen.kt                                |   2 +-
 .../data/settings/FrameRateJsonTest.kt                        |  43 ++++
 .../domain/cache/CapabilityQueryCoordinatorTest.kt            |  23 ++
 .../ui/editor/EditorCapabilityViewModelTest.kt                | 286 ++++++++++++++++++-
 .../ui/editor/EditorViewModelTest.kt                          |  81 +++++-
 16 files changed, 599 insertions(+), 24 deletions(-)
```

`git diff --check`：无输出（无空白/格式错误）。

区分 B-02-A 与 B-02-B 的差异证据：开工基线 HEAD `7785793` 已包含 B-02-A 提交 `1ae504f` 与既有 B-02-B 提交 `35c9993`；本轮全部源码差异均为相对 `7785793` 的工作区未提交变更（`git diff -- app` 与上述未跟踪新文件），未修改 B-02-A 的 Registry/序列化/能力查询适配文件。

## 9. 未修改生产导出链路的证明

- 未修改：`data/export/**`（`Mp4Exporter`、`Media3ExportEngine`、`LegacyExportEngine`、`ExportCoordinator`、`CompositionPlan`、`ExportService`、`ExportJournal`、`AvcEncoderCapabilities` 等）、`domain/model/ExportPlan.kt`、`ExportRange.kt`、`ExportPolicyResolver.kt`、`VerifiedRecordLookup.kt`、`RegistrySerializer.kt`、`RegistrySnapshotBuilder.kt`、`VerifiedOutputRegistry.kt`、`CompositionPipelineVersion.kt`、`di/CapabilityModule.kt`、`Gradle/Manifest/version catalog/资源文件`。
- 生产导出行为变化仅限：`EditorViewModel` 调用 `PrepareExportUseCase` 时传入项目生效帧率（默认参数保持原调用行为），以及 `PrepareExportUseCase` 新增 `require(frameRateFps > 0)` 防御非法值。
- 未新增/修改 Generate 最终业务门禁、ExportCoordinator 执行前校验、Media3 编码器选择或纯弹幕回退路径（属 B-02-C/B-04/B-05）。
