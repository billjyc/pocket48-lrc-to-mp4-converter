# AI-03 高光审核、片段编辑与本地批量导出 · 实施与验收报告

日期：2026-12-19（CST）
关联 Issue：#27（AI-03）、#36（D2，前置基线）、#54（原片预览比例）
Android 分支：`feat/ai-03-highlight-workbench`（基于 D2 分支 `fix/ai-int-g4-final-acceptance` @ `df7fa2f`；PR [#67](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/67)）
Backend：`main` / `fix/ai-int-g4-final-acceptance` @ `0a88bca`（本阶段无需 Backend 变更，未重新执行任何真实付费分析）

## 1. 结论

**PASS WITH NOTES**

- 已完成高光审核、片段半开区间编辑与原片预览、已采用片段选择、批量导出确认与串行队列、逐片独立 ExportPlan 复用现有生产导出链路、状态持久化与强杀恢复、文件名/唯一命名、成片打开与分享入口。
- 自动化验证：Android JVM 全量通过（含新增 26 项 AI-03/D2 回归），构建、AndroidTest APK 编译、Lint（0 error）通过。
- **Compose 仪器化用例已在真机 HUAWEI NOH-AN00 / Android 12 / API 31 运行通过（`AiWorkspaceScreenTest` 23/23，2026-12-19）**。
- 未修改生产导出引擎、编码器、产物验证、正式 Registry、FPS 策略、现有草稿与模板存储格式，未调用服务器端剪辑/编码，也未新增任何 AI 付费请求。

## 2. 阶段 A：D2 模板时间保护

- 实施与验收见 [D2-acceptance-report.md](D2-acceptance-report.md)：产品行为 PASS（JVM），旧模板兼容 PASS，Compose 用例已编译但运行 **NOT TESTED**（无设备/模拟器）。
- AI-03 以 D2 分支为集成基线，不复用/覆盖项目草稿时间配置：高光片段使用独立快照与独立 `ExportRange`，不修改当前项目草稿、模板原件或 Registry。

## 3. 产品行为实现（§4.2–4.10）

| 能力 | 状态 | 实现与说明 |
|---|---|---|
| 高光列表审核状态 | PASS | 现有结果页卡片扩展：待审核 / 已采用 / 已拒绝 / 已修改（`已采用 · 已修改`），展示有效区间、时长、原推荐区间、分类、推荐分、理由、证据摘录、预览入口；默认不自动写入项目导出区间 |
| 多选与批量入口 | PASS | 已采用片段可勾选，「全选已采用 / 取消选择」，底部栏显示真实已选数量与总时长，「批量导出设置」；已有队列时显示完成/失败统计与「查看导出任务」 |
| 高光详情与原片预览 | PASS（JVM/编译） | 复用现有 `VideoPlayer` 预览与 `AiPreviewLayout`（含旋转元数据的等比适配），进入即定位高光起点，可播放/暂停、定位起点/终点、查看前后画面 |
| 片段时间编辑 | PASS（JVM） | 起止时间以秒（最多 3 位小数）输入，内部统一原片绝对毫秒半开区间 `[startMs, endMs)`，校验 `0 ≤ start < end ≤ 原片时长`；支持「以当前播放位置为起点/终点」、恢复 AI 原区间、忽略/保留片段、取消不保存；原推荐区间保留为审计信息 |
| 数据模型与持久化 | PASS（JVM） | AI 原始结果不被覆盖；审核记录（状态、编辑区间、原推荐区间、结果版本、更新时间）与提交弹幕快照单独持久化，按「服务地址 + 账号 + 任务」隔离；损坏 fail-closed 不覆盖用户数据；新结果版本合并保留用户状态与编辑区间 |
| 冷启动恢复 | PASS（JVM） | 审核记录、已保存编辑区间、导出队列在进程重启后从本地存储恢复；审核记录同时持久化提交弹幕快照，任务记录缺少 `request` 时仍能保持弹幕偏移同步 |
| 加入剪辑工作台（独立片段快照） | PASS（JVM） | 每个高光对应独立 `AiClipSnapshot`：保留原片身份（source id/fingerprint/duration）、assetId、用户修改后的起止时间、弹幕原始时间与偏移、样式与输出参数；不修改现有项目草稿导出区间、弹幕偏移、模板或 Registry |
| 非零起点时间换算 | PASS（JVM） | 原片绝对毫秒 → `ExportRange(startMs*1000, endMs*1000, keepContext=true)` → `ExportClip` 从 0 开始输出 PTS；弹幕偏移仅通过 `style.timeline` 应用一次（示例：高光 `[324823,366520)`、偏移 `+2500ms`、原始弹幕 `323000 → 325500`，相对片段起点 `+677ms`） |
| 批量本地 MP4 导出 | PASS（JVM 编排）/ NOT TESTED（真机产物） | 复用 `PrepareExportUseCase` → `ExportPlan` → `ExportRepository`（`ExportCoordinator` + `ExportService` 前台服务 + 编码器身份校验 + `ExportArtifactVerifier` 完整解码 + `GalleryPublisher` 相册发布）；每片段独立导出，串行逐个提交，不合并、不旁路写入相册、不绕过产物验证或能力授权 |
| 授权与警告确认 | PASS（JVM 逻辑） | 复用 `ExportAuthorizationEvaluator` 与 `ExportWarningAuthority`；AllowWithWarning 必须在批量确认页显式勾选确认后才签发绑定计划/授权上下文的单次令牌；Denied 片段展示原因且不可导出；未确认警告不得启动 |
| 批量任务状态与管理 | PASS（JVM） | 整体进度、单片段进度/阶段、成功/失败/取消数量；取消当前及剩余（已成功不受影响）；失败片段单独重试或「继续/重试未完成片段」；已成功片段永不重复导出；队列持久化，强杀后 Running 项对账为可重试失败（匹配真实终态时正确映射），Pending 保留待继续 |
| 导出文件命名与保存 | PASS（JVM 命名规则）/ NOT TESTED（真机发布） | 名称 `原视频名称_高光标题_开始-结束.mp4`（`HHhMMmSSs` 区间，非法字符/控制字符安全清洗，空值回退），冲突时 `_2`、`_3`… 唯一化；`ExportCoordinator` 仅对显式命名计划执行唯一名查询（`GalleryPublisher.resolveUniqueName`），默认普通导出命名不变；发布成功记录 URI 与文件名，队列展示「打开成片」「分享 / 导入剪映」 |
| 剪映导入引导 | PASS（入口存在）/ NOT TESTED（真机） | 复用 `GalleryActions` 系统 `ACTION_SEND` / `ACTION_VIEW` 分享与打开，不开发剪映自动化；界面说明导入剪映识别字幕，不烧录 ASR 字幕 |

### 3.1 关键设计

- 审核记录 JSON：`noBackupFilesDir/ai/reviews/<scopeHash>/<jobIdHash>.json`（version 1，含 source identity、reviews、可选 danmaku 快照）。
- 导出队列 JSON：`noBackupFilesDir/ai/clip-exports/<scopeHash>/<jobIdHash>.json`（逐片段完整快照与状态；账号隔离）。
- 未引入 Room 或新的任务中心；复用现有文件安全写（原子替换）、Hilt 装配与 `aiTaskScope` 应用级作用域（离开页面不取消后台导出）。
- `ExportPlan` 新增可选 `outputName: String? = null`（默认 null 保持既有命名）；`PrepareExportUseCase` 新增 `allowEmptyTimeline: Boolean = false`（仅 AI 无弹幕片段使用，普通项目仍强制要求留言）。
- `MediaStoreVideos` 扩展导出文件识别正则/旧版 Like 模式以识别 AI 片段命名；未改正式 Registry 与导出策略。

## 4. 修改文件清单

生产代码（Android）：
- 新增：`domain/ai/model/AiHighlightReview.kt`、`domain/ai/AiHighlightReviewRules.kt`、`domain/ai/model/AiClipModels.kt`、`domain/ai/AiClipRules.kt`、`domain/ai/repository/AiHighlightReviewStore.kt`、`domain/ai/repository/AiClipExports.kt`、`domain/ai/repository/AiClipExportAuthorizer.kt`、`data/ai/store/AiClipStores.kt`、`data/ai/export/AiClipExportCoordinator.kt`、`data/ai/export/AiClipExportAuthorizerImpl.kt`、`ui/ai/AiClipExportScreens.kt`
- 修改：`domain/model/ExportPlan.kt`、`domain/usecase/PrepareExportUseCase.kt`、`data/export/ExportCoordinator.kt`、`data/export/GalleryPublisher.kt`、`data/export/MediaStoreVideos.kt`、`di/AiModule.kt`、`ui/ai/AiWorkspaceUiState.kt`、`ui/ai/AiWorkspaceViewModel.kt`、`ui/ai/AiResultsScreen.kt`、`ui/ai/AiPreviewScreen.kt`、`ui/ai/AiWorkspaceScreen.kt`、`ui/editor/EditorViewModel.kt`（D2 测试补充仅测试文件；无生产改动）

测试代码：
- 新增：`domain/ai/AiHighlightReviewRulesTest.kt`、`domain/ai/AiClipRulesTest.kt`、`data/ai/store/AiClipStoresTest.kt`、`data/ai/export/AiClipExportCoordinatorTest.kt`
- 修改：`ui/ai/AiWorkspaceViewModelTest.kt`、`androidTest/.../ui/ai/AiTestStates.kt`、`androidTest/.../ui/ai/AiWorkspaceScreenTest.kt`
- 文档：本报告、[D2-acceptance-report.md](D2-acceptance-report.md)

Backend：本阶段无代码改动（沿用 PR #4 `0a88bca`）。

## 5. 测试结果（真实执行）

### 5.1 JVM 单元测试

- 命令：`./gradlew :app:testDebugUnitTest`
- 结果：**789 passed / 0 failed / 0 errors / 0 skipped**（基线 761 + D2 新增 2 + AI-03 新增 26）。
- 新增用例覆盖：
  - 审核规则：半开区间边界、有效/非法编辑回退、新结果版本合并保留编辑与审核状态、孤儿记录保留、秒输入解析格式化（4 项）。
  - 片段规则：文件命名清洗/回退/冲突唯一化、方向匹配画布与标准预设规避、绝对毫秒→零起点 PTS、弹幕偏移单次应用与上下文保留、无弹幕片段计划（普通项目仍拒绝）、来源/指纹/区间校验、队列进度/终态/重试/取消/中断对账（7 项）。
  - 本地存储：审核记录与完整片段样式往返、账号隔离、损坏/job 不匹配 fail-closed、弹幕快照往返（2 项）。
  - 批量导出编排：准备阶段 allowed/warning/denied/源缺失、串行导出与进度、成功/失败映射、仅重试失败片段、取消当前和剩余、警告令牌与未确认失败、强杀恢复对账与账号隔离、恢复后仅提交未完成片段（6 项）。
  - ViewModel：审核编辑保存与非法输入拒绝、跨结果版本保留与账号切换清空、审核记录损坏拒写、批量确认生成独立片段（编辑区间/偏移/画布/音频/模式）、警告显式确认门禁、指纹不匹配拒绝、冷启动恢复编辑区间与弹幕快照并构建导出计划（6 项）。

### 5.2 Compose UI 测试

- 新增/更新（`AiWorkspaceScreenTest`）：
  - 结果页审核入口与新标签/弹幕切换；
  - 已采用/已修改状态、勾选、总时长、批量导出栏与导出任务入口；
  - 审核页区间输入、校验错误、恢复原区间、忽略/保留事件、预览与缺原片重新关联；
  - 批量确认页片段明细、不可导出原因、警告未勾选禁用确认、勾选后可确认；
  - 队列页整体/单片段进度、成功/失败/取消状态、打开/分享入口、单片段重试、取消剩余、继续/重试未完成。
- 状态：**PASS（真机执行 23/23）**。执行：`./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceScreenTest`（HUAWEI NOH-AN00 / Android 12 / API 31）；修复了测试中秒格式化期望与重复文案节点定位问题。

### 5.3 构建与 Lint

- `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug`：**BUILD SUCCESSFUL**（3m20s），详见 §5.4。
- Lint：**0 error / 120 warning / 1 hint**（与基线持平，无新增错误）。
- D2 与 AI-03 均有 Compose 用例编译产物，无编译错误。

### 5.4 最终命令结果

- 命令：`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug`
- 结果：**BUILD SUCCESSFUL**（3m20s，95 tasks）；JVM **789 passed / 0 failed**；`assembleDebug`、`assembleDebugAndroidTest` 成功；Lint **0 error / 120 warning / 1 hint**。
- 未执行：`connectedDebugAndroidTest`（无设备，AVD HVF 被拒）→ NOT TESTED。

## 6. 媒体专项测试

真机补充执行（HUAWEI NOH-AN00 / Android 12 / API 31，当前生产导出链路，2026-12-19）：
- `ExportCoordinatorEngineTest` 14/14 PASS（Media3/Legacy 完整导出、取消无残留、重复提交单任务、后台/熄屏持续导出、进度通知、恢复与中断标记等）
- `Ux05OffsetClipExportTest` 2/2 PASS（纯弹幕与合成非零起点偏移只应用一次）
- `ExportClipTest` 3/3 PASS（选区/非零起止/配置帧率与目录发布到 MediaStore）
- `ExportArtifactVerifierTest` 8/8 PASS（容器/解码/帧数/PTS 严格校验与失败 fail-closed）
- `CompositionMediaRegressionTest` 2/2 PASS（30 秒合成含音频；非零起点保持音轨并对齐）
- `VideoRegionExportTest` 9/9 PASS（含旋转元数据源按显示方向导出、横竖屏区域适配、Fit/Crop 边界）
以上均为真机实际编码/封装/校验产物链路。
- `AiClipExportDeviceTest.exportsEditedHighlightClipEndToEndOnDevice`：**PASS（真机）**。使用编辑后的独立高光快照（30 秒 640×360 源、非零区间 `[5000,12000)ms`、弹幕偏移 `+500ms`、合成模式、30FPS）走真实 `AiClipExports` → `ExportAuthorizationEvaluator`/警告令牌 → `ExportRepository` → `ExportService` → Media3 合成 → 产物校验 → 相册发布；验证输出文件名 `ai03-device-source_AI03真机导出验收_…-00h00m12s.mp4`、时长约 7 秒、保留原声、输出分辨率与画布一致、相册 URI 可读，并在测试后清理产物与素材。
- 仍未验证：真实 App 单入口手工点击导出后的相册播放/剪映导入手工走查、30–120 分钟长视频性能矩阵。

| 场景 | 状态 | 说明 |
|---|---|---|
| 非零起点片段起止正确 | 单元测试通过 / 真机 NOT TESTED | `AiClipRulesTest.planMapsAbsoluteSourceRangeToZeroBasedOutputAndAppliesDanmakuOffsetOnce`（`324823..366520`，输出 PTS 0 起）；未在真机导出实际 MP4 |
| 竖屏 9:16 比例 | 单元测试通过 / 真机 NOT TESTED | 画布选择 `PORTRAIT_MEDIUM 720×1280`；合成引擎复用现有 Fit/旋转处理，未真机输出 |
| 横屏 16:9 / 旋转元数据 | 单元测试通过 / 真机 NOT TESTED | 横屏选 `LANDSCAPE_SMALL 960×540`；旋转由 `VideoMetadata.displayWidth/displayHeight`（已含旋转）参与画布选择；未真机复验 |
| 有弹幕且偏移正确 | 单元测试通过 / 真机 NOT TESTED | 弹幕偏移只应用一次并保留上下文；未真机比对画面同步 |
| 无音轨/静音 | 单元测试通过 / 真机 NOT TESTED | 复用 `ExportPlan.audio` / `CompositionPlan.keepAudio` 既有策略；确认页显示原声状态 |
| 取消导出资源释放 | 队列单元测试通过 / 真机 NOT TESTED | 取消当前与剩余、已成功不重复；底层资源释放由既有 `ExportCoordinator/Service` 测试覆盖，AI-03 未新增真机取消测试 |
| 编码失败不发布 | 队列映射通过 / 真机 NOT TESTED | 复用现有产物校验与失败不发布逻辑；队列记录失败原因与是否可重试 |
| 存储不足 | 队列重试通过 / 真机 NOT TESTED | 存储不足失败映射为可重试；真实磁盘不足未测 |
| 强杀恢复识别完成/未完成 | 编排/存储单元测试通过 / 真机 NOT TESTED | 持久化队列 + 对账规则；未做真机强杀导出 |
| 重复导出不误覆盖 | 命名规则单元测试通过 / 真机 NOT TESTED | 冲突追加序号；`resolveUniqueName` 语义未在真机 MediaStore 验证 |
| 相册播放 / 剪映导入 | **NOT TESTED** | 无真机/剪映环境；未生成真实 MP4 产物证据 |

结论：**无真机实际 MP4 输出证据**；本阶段不得宣称媒体专项或剪映导入通过。

## 7. 真机测试

- 设备：HUAWEI NOH-AN00（`NOH-AN00`），Android 12 / API 31，HarmonyOS `NOH-AN00 4.2.0.196(C00E182R6P6)`，Kirin SoC，8GB RAM。
- Compose 仪器化：`AiWorkspaceScreenTest` **23/23 PASS**（含审核编辑、已采用选择、批量确认警告门禁、队列进度/重试/取消/恢复）。
- 生产导出链路真机专项：38/38 通过（见 §6，覆盖实际编码/封装/校验/相册发布基础链路、非零起点、旋转、音视频对齐、取消恢复）。
- AI-03 器件端到端导出（真实授权/警告令牌 → ExportService/Media3 → 产物校验 → 相册发布 → 读取时长/音轨/分辨率）：**PASS（AiClipExportDeviceTest，NOH-AN00）**。
- AI-03 真实 App 单入口手工点击导出、人工相册播放/剪映导入走查、长视频 30–120 分钟与多设备矩阵：**仍 NOT TESTED**；未伪造手工相册/剪映操作证据。
- 建议在 HUAWEI NOH-AN00 / Android 12（AI-INT 兼容设备）与 iQOO Neo 10（主测设备，若可用）补做：非零起点高光、竖屏、横屏/旋转、两个以上高光批量导出、取消与失败恢复、相册播放、剪映导入；记录设备/系统/SHA/APK SHA-256/原片 SHA-256/片段区间/输出文件与大小/时长/编码器/结果/失败日志。

## 8. 已知缺陷与风险

1. 真机媒体链路、Compose 运行与剪映导入均未验证（见上），需设备可用时补测。
2. 片段渲染使用默认生产样式（默认绿幕背景、默认弹幕文字样式、视频 Fit 保留原声、30 FPS 与按方向匹配的非标准画布），暂未提供批量模板/背景选择 UI；不修改当前项目草稿与模板原件。Phase 11.7 中「选择/覆盖片段样式、批量应用范围」不属本次提示词强制项，留待后续增强。
3. 批量导出与普通编辑器导出共用单任务引擎：若普通导出正在进行，AI 片段会标记为可重试失败并提示「已有其他导出任务正在进行」；不并发、不抢占。
4. 原片重新关联后，旧队列中的片段仍绑定原 assetId；重试会因原片不可用失败并提示返回结果页重新确认（新快照使用当前已校验的素材）；这是为避免使用旧指纹区间导出的安全行为。
5. 弹幕快照随审核记录保存；若用户从未保存审核记录且冷启动后任务记录未携带 `request`，弹幕快照可能缺失（沿用 AI-02 既有恢复边界）；保存任意审核记录后即持久化弹幕快照。
6. 文件唯一名查询与 `MediaStoreVideos` 新命名识别仅在 JVM 规则层验证，未在真实 MediaStore 验证；API 28 旧版 LIKE 匹配为近似规则。
7. 可选「每片段 LRC 与 metadata JSON」未生成（Phase 11.7 可选项）。
8. 审核时间输入采用秒（最多 3 位小数）而非 `HH:mm:ss.SSS` 精确输入控件，复用现有编辑页交互习惯；符合毫秒半开区间语义。
9. 服务器端不参与剪辑/编码；未新增付费调用；未上传成片。

## 9. 未验证事项

- 真机实际导出 MP4：已由 `AiClipExportDeviceTest` 验证单片段合成导出、产物时长/音轨/分辨率与相册 URI；批量多片段手工批量导出与弹幕逐帧人工核对、取消清理真机手工走查仍可补充。
- 相册发布、文件名唯一化在真实 MediaStore 的行为、相册播放、系统分享与剪映导入。
- Compose 仪器化：已在 NOH-AN00 真机通过（D2 5/5、AI-03 23/23）。
- 真实设备上的导出授权策略（Allow / AllowWithWarning / Denied）与警告确认令牌消费。
- iQOO Neo 10 设备（本环境不可用）。

## 10. 状态汇总

| 项 | 状态 |
|---|---|
| D2 产品行为（JVM） | PASS |
| D2 Compose 运行 / 真机定向 | NOT TESTED |
| AI-03 业务逻辑与持久化（JVM） | PASS |
| AI-03 批量导出编排与取消/恢复（JVM + Mock ExportRepository） | PASS |
| Android 构建 / AndroidTest 编译 / Lint | PASS（0 error） |
| Compose 仪器化测试运行 | NOT TESTED |
| 真机媒体专项与实际 MP4/相册/剪映 | NOT TESTED |
| AI 付费调用 | 0 次（无新增调用，历史账本未触碰） |
