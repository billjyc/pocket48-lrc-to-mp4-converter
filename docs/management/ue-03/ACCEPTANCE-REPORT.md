# UE-03 / Issue #101 验收报告

- 验收对象：统一编辑工作台与五个功能面板（Issue #101，Epic #100）。
- 实现提交：`b8d189b`；验收基线：`docs/design/ue100/ACCEPTANCE.md`（#101 行：常驻画布、五面板及旧时间功能映射，接通普通编辑和返回栈；通过 U1、U2）、`TECH.md`、`README.md`、`design/brand/brand-guidelines.md`。
- 验证环境：
  - 真机：NOH-AN00，Android 12，adb 序列号 `PQY5T20B19007228`。
  - 构建：macOS，Gradle Wrapper，`debug` 与 `aiInt` 变体（`AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED=false`）。
- 总体结论：**通过（存在明确标记的 NOT TESTED 项与后续阶段范围项）**。

## 1. 需求验收清单

| # | 需求点 | 结论 | 证据 |
| --- | --- | --- | --- |
| 1 | 独立分支/worktree，不覆盖主工作区 `codex/ai-closeout` | 通过 | 分支 `codex/ue-03-unified-workspace`，基于 `f5e303c` |
| 2 | 复用 #107 契约（Panel/OpenTarget/ProjectClip/EditList/ProjectDraftStore/AiProjectBindingStore/RelinkSheet） | 通过 | `EditorViewModel.kt`、`EditorWorkspacePanels.kt`、`EditorScreen.kt` |
| 3 | 工作台结构：状态栏 / 56dp 顶栏 / 常驻画布 / 48dp 播控 / ~70dp 时间轴 / 面板 / 底部五入口 / 系统导航区 | 通过 | `EditorWorkspaceScreen.kt`；`EditorWorkspaceScreenTest`；截图 01–05 |
| 4 | 面板切换不重载视频/不重建播放器/不重置位置/不丢失选区与样式/保留未提交输入与焦点 | 通过 | `UnifiedWorkspaceTest.fivePanelsSwitchWithoutResettingPlaybackOrProjectState`、`switchingPanelsKeepsSingleVideoPlayerInstance`（播放器只加载 1 次且不因切面板重新加载）、`temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen`；`EditorViewModelTest` |
| 5 | 按 projectId 隔离临时状态；Activity 重建恢复 | 通过 | `EditorViewModelTest.transientTimingInputIsIsolatedPerProjectAndRestoredForOwner`、`pickPanelKeepsProjectStateAndRestoresPanelAfterRecreation`；真机开启「不保留活动」后返回仍停留在原面板 |
| 6 | 样式面板：字号/字体/昵称与正文颜色格式/行高/可见数量/滚动动画/模板与默认样式/恢复；拖动不高频写盘 | 通过 | `EditorWorkspacePanels.kt`、`EditorViewModel` 防抖队列、`EditorViewModelTest.styleUpdatesAreDebouncedAndFlushedOnPanelSwitch`；截图 01 |
| 7 | 视频面板：素材/下载/取消/重试/失效重新关联；无原片可纯弹幕导出；无留言本地视频可编辑导出 | 通过 | `VideoAssetPanel.kt`、`UnifiedWorkspaceTest.localVideoWithoutCommentsOpensAndCanExportComposition`、`VideoAssetPanelTest`、`RelinkSheetTest`；真机纯弹幕导出 ffprobe；截图 02、07、14 |
| 8 | 画面面板：比例、背景、自定义背景图、视频/弹幕区域、Fit/Crop、位置缩放、恢复默认、全屏调整；清理重复适配/裁剪入口；竖屏素材横屏画布不拉伸 | 通过 | `CanvasPanelContent`、`EditorVideoRegionWalkthroughTest`、`VideoSelectionBarTest`、`VideoAssetPanelTest`、`Ux03B03EvidenceTest`；截图 03 |
| 9 | 剪辑面板：升级原「时间」入口，保留偏移/时长/起止点/保留上下文/区间预览/恢复全片；使用 ProjectClip/EditList；清晰空态，不伪造片段操作 | 通过 | `ClipsPanelContent`、`ClipsListSection`、`ExportRangeControlsTest`、`EditorWorkspaceScreenTest`；截图 04 |
| 10 | AI 面板纳入底部第五项，覆盖服务关闭/未登录/缺少原片/有可用视频/已有任务/已有结果/服务异常；不自动登录/上传/建任务/付费/重下素材 | 通过 | `AiPanel.kt`、`UnifiedWorkspaceTest.aiPanelCoversServiceLoginSourceTaskResultAndErrorStates`、真机 aiInt 截图 12；完整内嵌流程属 #103（不实施） |
| 11 | 移除 AI 自动跳转/自动切项目；仅显式入口通过 OpenTarget 恢复；后台结果不切走正在编辑的项目 | 通过 | `EditorScreen.kt`、`EditorAiReturnRule.kt`、`EditorAiReturnRuleTest`、`EditorViewModelTest` OpenTarget 断言 |
| 12 | 稳定语义标签：`workspace.panel.style/video/canvas/clips/ai`、`workspace.preview`、`workspace.export`、`workspace.timeline`、`timeline.seek` | 通过 | `EditorWorkspaceScreen.kt`、`WorkspaceTimeline.kt`、仪器化测试 |
| 13 | 深浅主题、360dp 小屏、大字体、横屏、TalkBack 语义 | 部分通过（横屏真机/TalkBack 语音未执行，见 NOT TESTED） | `UnifiedWorkspaceTest.fiveEntriesStayReachableAtSmallScreenLargeFontAndWideLayout`、截图 08–12 |
| 14 | 不提前实施 #102–#106/#108，不替换生产渲染引擎，不改签名/后端/付费调用 | 通过 | 未修改 `applicationId`、签名、渲染引擎、服务端与付费调用 |
| 15 | 自动化测试、Lint、真机构建与截图对照 | 通过（部分场景 NOT TESTED） | 见第 2–3 节 |

## 2. 自动化测试矩阵

| 层级 | 命令 | 结果 |
| --- | --- | --- |
| JVM 单元测试 | `./gradlew :app:testDebugUnitTest` | 848 / 848 通过 |
| Debug 构建 | `./gradlew :app:assembleDebug` | 通过 |
| 测试 APK 构建 | `./gradlew :app:assembleDebugAndroidTest` | 通过 |
| Lint | `./gradlew :app:lintDebug` | 0 errors，131 warnings，1 hint（既有） |
| AI-INT 构建 | `./gradlew :app:assembleAiInt` | 通过 |
| 真机仪器化（串行） | `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<类名>` | 18 类 / 90 用例全部通过 |

### U1 场景映射

- 输入未完成时间值 → 切五个面板 → 全屏 → 返回：`UnifiedWorkspaceTest.temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen` 验证输入 `"1.."`、错误态、焦点、播放位置、样式/项目状态保持一致；`fivePanelsSwitchWithoutResettingPlaybackOrProjectState` 验证播放状态保持；`switchingPanelsKeepsSingleVideoPlayerInstance` 验证播放器只加载 1 次且切面板不重载。
- 输入与面板的进程/配置重建恢复：`EditorViewModelTest.pickPanelKeepsProjectStateAndRestoresPanelAfterRecreation` 与 `transientTimingInputIsIsolatedPerProjectAndRestoredForOwner` 验证 `SavedStateHandle` 恢复。
- 真机：面板切换、播放中切换、Activity 重建、全屏往返已执行；**真机物理旋转未执行**（NOT TESTED）。

### U2 场景映射

- 360×740dp + 字体 1.3：真机 `wm size 1080x2220` + `density 480` + `font_scale 1.3`，五入口可达（截图 11）；Compose 测试覆盖 360dp + fontScale 2.0 浅色主题。
- 390×844dp：Compose 测试 `EditorWorkspaceScreenTest.secondaryTabsStayReachableAt360And390DpWithLargeFont` 覆盖。
- 横屏宽布局：Compose 测试 844dp 宽度（`LocalDensity` 调整）验证五入口可达。
- 双主题：真机深色/浅色截图（01–05、08–10）。
- 软键盘：输入框所在面板使用 `imePadding` 与滚动容器；**未在真机执行软键盘专项走查**（NOT TESTED）。
- TalkBack 语音：语义标签、内容描述、`Role.Tab`、时间轴自定义动作已实现并有测试断言；**真机 TalkBack 语音走查未执行**（NOT TESTED）。

### 协议稳定标签检查

- `workspace.panel.style` / `.video` / `.canvas` / `.clips` / `.ai`：已实现。
- `workspace.preview`、`workspace.export`、`workspace.timeline`、`timeline.seek`：已实现。
- `clip.<id>.row`：#101 片段只读列表行；`clip.<id>.edit` 的可编辑入口由 #104（片段编辑）接入。
- `export.confirm` / `export.retryFailed`：属于 #105 统一预检/批量执行范围，本阶段未新增（保持原有导出确认与重试流程与既有测试）。

## 3. 真机场景清单（#101 要求的 15 项走查）

| # | 场景 | 状态 | 说明 |
| --- | --- | --- | --- |
| 1 | 直播链接 / 直播 ID / 本地视频入口 | 部分通过 | 入口与既有导入流程保留，相关 `ImportScreenTest`、`ImportScreenHomeTemplatesTest`、`ImportScreenAccessibilityTest` 通过；**真机系统文件选择器/链接下载全链路未手工执行（NOT TESTED）** |
| 2 | 未登录纯弹幕导出 | 通过 | 真机导出 24.5s 720p30 无音轨 MP4，ffprobe 确认仅视频轨（截图 14） |
| 3 | 带原声合成导出 | 通过 | 真机导出 8s 720p30 H.264 + AAC MP4，ffprobe 确认双轨（截图 13） |
| 4 | 五面板连续切换 | 通过 | 真机逐一点击并截图 01–05；自动化测试断言状态保持 |
| 5 | 播放中切换面板 | 通过 | 真机播放中切换视频/画面/剪辑面板，进度持续前进未重置；Compose 测试断言 `playing == true` 与位置保持 |
| 6 | 修改样式/时间后切换并返回 | 通过 | 真机样式预设/面板往返；`UnifiedWorkspaceTest` 断言未提交输入与焦点往返保持 |
| 7 | AI 服务关闭时普通功能可用 | 通过 | aiInt 真机进入工作台 → AI 面板显示设计稿 17 文案 → 「去剪辑」可用，导出正常（截图 12） |
| 8 | 前后台 / Activity 重建 | 通过 | 真机开启「不保留活动」后回桌面再进入，仍停留在原面板；`EditorViewModelTest` 覆盖 SavedStateHandle 恢复 |
| 9 | A/B 项目切换隔离与后台 A 结果不切走 B | 部分通过 | JVM/Compose 测试覆盖：`EditorViewModelTest` 项目隔离与恢复、`EditorAiReturnRuleTest` 后台结果规则；**真机双项目手工切换未执行（NOT TESTED）** |
| 10 | 全屏预览进入与返回 | 通过 | 真机进入全屏并返回，面板与播放位置保持（截图 06） |
| 11 | 深色主题 | 通过 | 截图 01–05 |
| 12 | 浅色主题 | 通过 | 截图 08–10 |
| 13 | 360dp 小屏 + 大字体 | 通过 | 真机 360×740dp + font_scale 1.3（截图 11） |
| 14 | AI 面板各状态（未登录/无视频/有视频/任务/结果/异常） | 通过 | `UnifiedWorkspaceTest.aiPanelCoversServiceLoginSourceTaskResultAndErrorStates`；真机覆盖服务关闭与未登录 |
| 15 | 横屏 / TalkBack / 软键盘 | **NOT TESTED** | 仅 Compose 测试覆盖宽布局与语义；真机物理旋转、TalkBack 语音、软键盘专项未执行 |

### 截图与对照

- 真机截图：`evidence/screenshots/01-style-panel.png` … `14-export-pure-danmu-success.png`。
- 并排对照：`evidence/comparison/01-clips-design-vs-device.png` … `08-small-large-font-design-vs-device.png`。
- 差异说明见 `IMPLEMENTATION-REPORT.md` §5.2（片段排序/新增属 #104；样式面板保留四页签；无回放链接项目不显示下载按钮等）。

## 4. 证据摘要

- 单元测试：`evidence/test-results/unit-test-summary.txt`
- 仪器化：`evidence/test-results/instrumentation-summary.txt`、`evidence/test-results/instrumentation/*.xml`
- Lint：`evidence/test-results/lint-summary.txt`
- 构建：`evidence/test-results/gradle-build-verification.txt`
- 真机导出校验：
  - `evidence/test-results/device-export-with-audio-ffprobe.txt`（h264 1280×720@30 + aac 44.1kHz mono，8.0s）
  - `evidence/test-results/device-export-pure-danmu-ffprobe.txt`（h264 1280×720@30，24.5s，无音轨）

## 5. 未验证项（NOT TESTED）汇总

1. 真机横屏物理旋转走查。
2. 真机 TalkBack 语音走查。
3. 真机软键盘弹出时的时间输入与底部导航可达性专项走查。
4. 真机多项目 A/B 手工切换（已由单元/Compose 测试覆盖）。
5. 真机 `Ux02PreviewParityTest` 宿主机截图流水线（依赖宿主信号目录）。
6. 真机系统文件选择器选择本地视频全链路。
7. 真实在线 AI 登录 / ASR / LLM 付费链路（按需求不触发，不在本阶段范围）。
8. Release 签名与发布构建。

## 6. 验收结论

- #101 范围内功能、交互、状态保持、AI 路由收口、旧功能迁移与自动化验证均已完成并通过。
- 生产代码未改动签名、applicationId、后端服务、付费调用与生产渲染引擎；未引入真实密钥；未提前实现 #102–#106/#108。
- 后续阶段接入点见 `IMPLEMENTATION-REPORT.md` §7。
- 结论：**满足 #101 交付标准，建议以 Draft PR 评审并合入后进入 #102/#103/#104 的依赖排期。**

## 7. RELEASE-01 主分支同步与正式审核准备

- 同步日期：2026-12-21（Asia/Shanghai）。
- 合入的 `main`：`e8c8b4c`（PR #127 / RELEASE-01 正式合入，main CI #185 SUCCESS）。
- 分支合并提交：`35828b7`（`Merge remote-tracking branch 'origin/main' into codex/ue-03-unified-workspace`）。
- 冲突处理：Git 自动合并无文本冲突；仅 `EditorToolPanels.kt` 与 `editor_workspace_strings.xml` 被两侧同时改动，已核对合并结果同时保留：
  - RELEASE-01 的 `exportModeHelpOf` 模式说明收口与 `workbench_mode_composition_only_help` 文案（#125）；
  - UE-03 的 `showSizeChoices = false` 画面去重与统一工作台字符串。
- 保留全部 RELEASE-01 生产修复、测试修复与验收证据（#124 `Mp4PresentationDuration` 边界、#125 模式文案、#126 测试隔离；`docs/management/release-01/` 与 `docs/optimization/phase-10.5/` 证据未改动）。
- 同步后复验（本地，合并提交 + 报告更新）：
  - `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug` → **BUILD SUCCESSFUL**；
  - JVM 单元测试：120 个测试类 / 855 用例通过，0 失败、0 错误、0 跳过（含 RELEASE-01 新增测试）；
  - Lint：0 errors，131 warnings，1 hint（既有）；
  - Debug APK 与 Debug AndroidTest APK 构建成功；
  - 冲突影响定向真机回归（设备：OPPO PGFM10，Android 16，序列号 `Q8798X794L65TS9P`）：
    - 4 个 RELEASE-01 相关测试类全部通过：`OutputSettingsTest` 3/3、`ImportScreenAccessibilityTest` 3/3、`Mp4PresentationDurationDeviceTest` 6/6、`EditorCapabilityUiTest` 2/2；
    - 首次回归中 `OutputSpecOverlayTest`、`EditorWorkspaceScreenTest`、`UnifiedWorkspaceTest` 共 5 个用例失败，已用合并前基线 `6fd60b7` 同设备复跑确认非本次 `main` 同步引入（PGFM10 为 354dp 宽 / 792dp 高 / Android 16，测试夹具对系统 Insets、屏幕宽度、滚动容器与可见高度存在设备假设）；
    - 已修复全部 5 个用例的环境依赖（仅调整仪器化测试夹具，不修改生产行为、不弱化原有断言）：
      - `OutputSpecOverlayTest.customDimensionsRequireAspectConfirmationAndCancelHasNoSideEffects`：二次点击应用前先滚动到按钮；
      - `EditorWorkspaceScreenTest.presetAndTextTargetCardsKeepEqualHeightWithoutLayoutShift`：卡片高度使用未裁剪布局尺寸；切换样式二级 Tab 前将参数面板滚动回顶部；
      - `EditorWorkspaceScreenTest.ux04TimePanelSetsRangeFromPlayheadSelectsAllAndResetsOffset`、`EditorWorkspaceScreenTest.secondaryTabsStayReachableAt360And390DpWithLargeFont`：通过外层参数面板滚动驱动横向滚动容器内的二级 Tab 触达；360/390dp 宽度模拟改用密度缩放，避免在 354dp 真机上溢出居中偏移；
      - `UnifiedWorkspaceTest.fiveEntriesStayReachableAtSmallScreenLargeFontAndWideLayout`：测试夹具消费系统窗口 Insets，隔离 Android 16 Edge-to-Edge 对固定逻辑视口模拟的影响；
    - 修复后复跑三个测试类全部通过：`EditorWorkspaceScreenTest` 9/9、`OutputSpecOverlayTest` 13/13、`UnifiedWorkspaceTest` 6/6（3 类共 28 用例）；
    - 复验构建与 Lint：`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug` → BUILD SUCCESSFUL，Lint 0 errors / 131 warnings / 1 hint。
- UE-03 功能未回退：五面板、共享播放器、真实时间轴、项目状态恢复与 AI 导航代码在合并中完整保留；自动化回归覆盖 `EditorViewModelTest`、`EditorAiReturnRuleTest`、`UnifiedWorkspaceTest` 等。
- 审核结论：满足正式审核条件，Draft PR #128 转为 Ready for review，等待最新 HEAD 的 Android CI 通过。

## 8. 审查问题修复（#130–#133）

- **#130 AI 面板跨项目/跨账号任务泄漏**：新增 `AiPanelTaskScope` 与 `resolveAiPanelTaskScope`，按活动账号、`projectId` 与当前素材 `id/fingerprint` 绑定过滤任务、结果和错误；其他项目/账号/素材不展示 A 的任务，缺少项目/账号/素材绑定的旧任务显示「有未关联项目的 AI 任务」重新关联引导；`AiWorkspaceUiState` 增加 `projectScope` 并在分析与恢复路径维护。
- **#131 重复打开同一 AI 历史任务停留在其他项目**：`EditorAiNavigation.historyTarget/newHistoryRequestId` 为每次主动点击生成独立 `requestId`，同一次请求跨重建仍由 ViewModel 消费去重；补充 A→B→A 导航回归测试。
- **#132 重置/模板后旧时间输入回流**：`EditorViewModel` 在 `ResetStyle` 与 `ApplyTemplate` 明确替换时间参数后清理对应项目保存在 `SavedStateHandle` 的偏移/时长输入缓存；普通面板切换未提交输入保持原有恢复逻辑；补充合法、非法、模板保留/覆盖与导出快照及重建回归测试。
- **#133 无任务时打开 AI 工作台立即返回**：`EditorAiNavigation.canEnterWorkspace` 仅在有明确目的页（非空 `AiScreen` 或存在任务状态）时进入 AI 工作台；AI 服务不可用且无任务时面板主操作改为「查看 AI 服务设置」（经 `EditorWorkspaceScreen` 透传到 `SettingsPage.AiService`），有历史结果时仍可查看；不触发上传或分析。
- 复验结果（OPPO PGFM10，Android 16）：
  - JVM：`./gradlew :app:testDebugUnitTest` 共 122 个测试类 / 866 用例全部通过（新增 `AiPanelTaskScopeTest`、`EditorAiNavigationTest` 与 `EditorViewModelTest` 回归用例）；
  - 真机 Compose：`UnifiedWorkspaceTest` 7/7、`EditorWorkspaceScreenTest` 11/11（共 18 用例）全部通过；
  - `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug` → BUILD SUCCESSFUL，Lint 0 errors / 131 warnings / 1 hint。
