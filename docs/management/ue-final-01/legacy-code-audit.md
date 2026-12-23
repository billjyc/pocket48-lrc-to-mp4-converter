# 旧编辑入口与废弃代码审计清理（任务 C）

- 审计日期：2026-12-23
- 基线：`f3ab729`；清理提交：`ddd3033`（生产代码 9 文件 49 行删除）、`ec35868`（测试 1 文件 2 行删除）
- 审计范围：`app/src/main/java`（316 个 Kotlin 文件）、`app/src/test`、`app/src/androidTest`、资源与文档、AndroidManifest
- 方法：全仓符号引用计数、嵌套/局部声明扫描、资源与字符串扫描、Lint/AAR 构建交叉验证、Manifest 与导航结构审计、既有 `docs/management/ue10/evidence/old-entry-analysis.txt` 复核、Git 历史核对（UE100-C 已删旧页）

## 1. 结构性结论

| 检查项 | 结论 |
| --- | --- |
| 旧编辑页面 / 旧 AI 编辑页面 / 旧播放器页面 / 旧导出设置页面 | **不存在**。`WorkspacePage` 14 个页面全部被跳转引用；`PreviewScreen`、`OutputTool` 在 UE100-C 已删除且当前无残留；`WorkspacePage.Style` 内统一工作台 5 面板覆盖原「样式页+输出工具」 |
| 重复导航 Route | 无 Navigation-Compose 路由表；底部导航 3 入口（创作/作品/设置）；无重复路由 |
| 无调用的 Composable / ViewModel / 状态类 | 无 `@Composable` 页面或 ViewModel 无引用；6 个 ViewModel 全部被页面/入口使用 |
| 重复的导出 / 时间轴 / 素材下载逻辑 | 导出职责分离（`ExportCoordinator` 底层编码、`ProjectExportCoordinator` 多片段批处理、`AiClipExportCoordinator` AI 片段批量），非重复实现；同名顶层函数 4 组经核对为不同包/不同语义局部助手（`VideoThumbnail`、`closestHandle`、`handlePosition`、`taskStageLabel`），未合并 |
| 废弃资源 / 无引用字符串 | `res/values/strings.xml` 5 条字符串全部被引用；未发现无引用 drawable/raw/font；`ic_launcher` 保留 |
| TODO / FIXME / HACK | `app/src` 无真实 TODO/FIXME/HACK（仅 `ReleaseSecurityConfigTest` 断言中文字面量 `"TODO"`，非待办） |
| 失效测试夹具 | 测试辅助类均有引用；本轮删除 `EditorImeLayoutTest` 未使用局部变量 `expectedRestoredValue`（`ec35868`）；预置 `ExportKillProbeTest` 的 `@Ignore` 为需人工配合 `adb force-stop` 的手动探针（既有、带说明，非掩盖失败） |
| 已失效开发文档 | 未发现需删除的失效文档；历史阶段文档保留为追溯证据；发现 README 与 #116 状态不一致，记录于 `qa-gap-reconciliation.md`（本轮未改 README，避免范围外编辑） |
| 外部 Intent / Deep Link | Manifest 仅 `MAIN/LAUNCHER` 一个 Activity；无 scheme/host/VIEW/SEND/shortcuts/FileProvider；两个 Service `exported=false` → 无需保留外部深链兼容层 |
| 历史导航依赖 | `taskDetailReturn` / `taskCenterReturn`（`rememberSaveable`）、`EditorViewModel.pendingOpenTarget`、`ExportResultScreen` 的 `ResultOrigin.TaskDetail` 返回文案、`WorkspacePage.Settings` 的 `settingsParent` 保留 |

## 2. 清理清单（C-02）

### 2.1 A 类：确认无引用且无兼容用途（已删除）

| 文件 | 类/方法 | 原有用途 | 替代实现 | 引用关系 | 动态调用 | 涉及历史数据 | 可安全删除 | 删除风险 | 处理结果 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `ui/gallery/ExportHistoryScreen.kt` | 局部变量 `bareEmpty` | 早期空态隐藏搜索/筛选判断 | 无（已无使用，`showFilters`/空态逻辑独立） | 仅声明 | 否 | 否 | 是 | 极低 | 已删除 |
| `ui/ai/AiPresentation.kt` | `AiLabels.moduleState(AiModuleState)` | 模块状态文案（旧 UI） | `AiLabels.detailFor` / `stepFor` 等在用实现 | 全仓无引用 | 否 | 否 | 是 | 极低 | 已删除 |
| `ui/taskcenter/TaskCrossPage.kt` | `TaskActionRules.detailActionOf(TaskAction)` | 动作映射（旧反向映射） | 实际使用 `taskActionOf`；`TaskActionRulesTest` 仍覆盖 | 仅声明 | 否 | 否 | 是 | 极低；JVM 测试通过 | 已删除 |
| `ui/editor/OutputSpecPresentation.kt` | `outputCapabilityResolving(EditorUiState)` | 解析态判断（旧 UI） | `outputCapabilityNoticeOf` / `outputCapabilityStateLabelOf` | 仅声明 | 否 | 否 | 是 | 极低 | 已删除 |
| `ui/editor/AiPanel.kt` | `AiPanelCallbacks.onViewVideoAi`（默认 null 参数） | 旧 AI 面板入口回调 | 现有回调均已迁移（调用点无人传参） | 仅声明 | 否 | 否 | 是 | 低（内部 data class，调用点已核） | 已删除 |
| `ui/editor/EditorPlayback.kt` | `clearLocateError()` | 清除定位错误（旧调用点） | `toggle()`/新定位流程自行清理 `locateError` | 仅声明 | 否 | 否 | 是 | 极低 | 已删除 |
| `data/ai/contract/AiJson.kt` | `jsonText(Any?)` | JSON 序列化助手（未用） | `JSONObject/JSONArray.toString` 等在用 | 仅声明 | 否 | 否 | 是 | 极低 | 已删除 |
| `domain/ai/AiHighlightReviewRules.kt` | `secondsToMs(Float)` 及 `roundToLong` import | 浮点秒转毫秒（旧 UI） | `parseSecondsInput`（字符串输入）在用 | 仅声明 | 否 | 否 | 是 | 极低 | 已删除 |
| `domain/model/ProjectWorkspace.kt` | `VideoSelection.isManual` | 手动来源判断（旧调用点） | 调用点直接按枚举值判断 | 仅声明 | 否 | 否 | 是 | 低（序列化使用 `wire` 字段，已确认不受影响） | 已删除 |
| `androidTest/.../EditorImeLayoutTest.kt` | 局部变量 `expectedRestoredValue` | 早期断言草稿 | 断言直接使用 `cycleValue` | 仅赋值 | 否 | 否 | 是 | 极低 | 已删除（`ec35868`） |

合计：生产代码 9 个文件 49 行、测试 1 个文件 2 行；未删除任何文件。`git diff --check` 通过，JVM 1139 单测与设备回归通过。

### 2.2 B 类：仍有历史导航或数据兼容用途（保留）

| 路径 | 内容 | 保留理由 | 测试/保护 |
| --- | --- | --- | --- |
| `ui/editor/EditorScreen.kt` | `taskDetailReturn` / `taskCenterReturn` / `settingsParent` | 历史导航返回语义 | `TaskCenterScreenTest`、`D3ReviewFix390DpUiTest` |
| `ui/editor/EditorViewModel.kt` | `pendingOpenTarget` / `openTarget()` | 最近项目、作品库、AI 回填、任务结果统一打开请求，未就绪挂起待消费 | `EditorAiReturnRuleTest`、`ProjectDraftStoreRecoveryTest` 等 |
| `data/settings/ProjectDraftRecords.kt` / `ProjectDraftStore.kt` | `LEGACY_VERSION=1` → `CURRENT_VERSION=2` 迁移、tombstone、同名不同源绑定 | 历史项目反序列化与迁移、数据不丢失 | `ProjectDraftStoreRecoveryTest` 6/6、JVM `ProjectDraftStoreCompatTest` |
| `data/settings/AppPreferencesStore.kt` / `StyleStore.kt` | 旧偏好键（`export_frame_rate` 仅作迁移来源读取等） | 已保存设置迁移 | `AppPreferencesLegacyFrameRateTest` 3/3 |
| `data/settings/CustomTemplateStore.kt` | 模板兼容读取 | 已保存模板 | `CustomTemplateStoreCompatTest`（JVM） |
| `ui/gallery/ExportResultScreen.kt` | `ResultOrigin.TaskDetail` 返回文案 | 历史返回语义 | 既有 UI 测试 |
| `debug/AndroidManifest.xml` | `ComponentActivity adjustResize`、`READ_EXTERNAL_STORAGE maxSdkVersion=28` | 仅 Debug/测试环境 API 28 测试能力，不进入 Release | Release Manifest 未变更；`ReleaseSecurityConfigTest` |
| `MainActivity` / Hilt modules / `CommentsApplication` | Manifest 与 DI 装配入口 | 非“旧入口”，属应用运行必需 | 构建与设备运行 |
| AI 后端协议与三种实现（Fake/Production/Disabled）与 `aiInt` 门禁 | 未使用的历史工具示例? `Phase11Examples` 仍被 Fake/测试使用；`FakeAiRepository` 仅 Debug | 现有 AI 架构与测试支撑，仍需保留 | 1139 单测 + 设备 AI 用例 |

### 2.3 C 类：存在动态调用/潜在依赖或判断不明确（保留并记录）

| 项 | 原因 |
| --- | --- |
| `InMemory*Store`（AI/导出队列/任务） | 通过 Hilt DI 装配与测试使用，静态引用计数低但运行期必需 |
| 序列化/JSON 字段名（`ProjectDraftRecords`、`FrameRateJson` 等） | 运行期按字段名访问，外部不可见但属持久化契约；禁止删除/重命名 |
| `data/ai/upload/AiUploadFiles.kt` 的 `availableSpace` 默认参数 | 测试可注入，生产用于存储不足判断；非旧代码 |
| `ExportKillProbeTest`（`@Ignore`） | 需人工 `adb force-stop` 配合的手动探针测试，保留并保留说明；不作为自动结果 |

### 2.4 D 类：重复业务实现（未合并）

- `VideoThumbnail`（`VideoAssetPanel.kt` 与 `ExportHistoryScreen.kt`）：分别面向本地素材与作品库的不同输入/尺寸策略；
- `closestHandle` / `handlePosition`（`TemplateRegionCanvas.kt` 与 `VideoRegionEditor.kt`）：分别为模板画布与统一区域编辑的局部几何助手；
- `taskStageLabel`（`RenderTaskScreen.kt` 与 `TaskCenterScreen.kt`）：文案上下文不同。
- 结论：均非可直接合并的重复业务逻辑；按“最小必要复杂度”原则不重构。

## 3. 清理保护核对（C-03）

| 保护项 | 是否被误删 | 说明 |
| --- | --- | --- |
| 历史项目反序列化 / 迁移 / 墓碑 | 否 | 保留且有设备测试本轮通过 |
| 数据库 Migration / org.json 持久化 | 否 | 未触碰 |
| 保存的导航参数兼容 / Deep Link 兼容 | 否 | 无外部深链；内部返回语义保留 |
| WorkManager/前台服务已持久化任务依赖的 Worker/Service | 否 | `ExportService`、`ReplayDownloadService` 未改 |
| 反射/序列化访问的类型 | 否 | 未触碰序列化字段 |
| 历史导出结果读取能力 | 否 | `GalleryViewModel`/`MediaStore` 保留 |
| 文件格式兼容逻辑 | 否 | LRC/MP4/JSON 解析未改 |
| 仍在使用的 AI 后端协议 | 否 | `AiMobileApi`/`HttpAiMobileApi`/`JsonCodec` 未改契约 |
| MediaStore 访问逻辑 | 否 | 仅删除无引用的局部变量 |

## 4. 验证

- `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest`：成功，1139 单测通过（清理后）。
- `./gradlew :app:lintDebug`：成功，0 error；156 warning / 1 hint（无一项指向本轮修改文件）。
- 设备回归：API28 96、API36 128、API31 173（见 `device-matrix.md`）。
- `git diff --check`：通过。

## 5. 结论

- 当前 main 不存在旧编辑入口、无调用页面/ViewModel 或重复路由；`PreviewScreen`/`OutputTool` 已在此前删除且无残留。
- 本轮按 A 类删除 49 行已确认无引用的辅助代码与 2 行测试变量；兼容层与历史数据逻辑完整保留。
- 不进行范围外重构；历史文档保持不动。
