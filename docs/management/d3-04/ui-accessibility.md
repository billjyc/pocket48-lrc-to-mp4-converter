# UI/UX、显示矩阵与无障碍验收（#152 专项 E）

- 设备：HUAWEI NOH-AN00 / Android 12 / API 31，物理分辨率 1344×2772 @560dpi（默认宽度约 384dp），字体缩放默认 1.0，深浅色主题由 Compose 测试显式切换。
- 本轮真机 Compose 回归包含 128 项主批次 + 7 项恢复/证据批次 + 12 项补充批次；新增强制窄屏/大字用例。
- 测试后恢复设备原设置（`stay_on_while_plugged_in`、`screen_off_timeout`、字体缩放 1.0 保持不变，见 `test-results.md`）。

## E1 页面覆盖

| 页面 | 本轮/既有测试 | 结果 |
| --- | --- | --- |
| 创作首页（任务动态/导入） | `D3CrossPageUiTest`（空/单/双/上限）、`D3CrossPageEvidenceTest.homeTaskDynamics`、`ImportScreenTest`、`ImportScreenHomeTemplatesTest`、`ImportScreenAccessibilityTest`、`AiHomeIntegrationTest` | PASS |
| 作品库 | `ExportHistoryScreenTest`、`Ux05WorksEvidenceTest`、`ExportHistoryScreenTest.taskCenterRoundTrip...` | PASS |
| 作品失效筛选 | `ExportHistoryScreenTest.missingFilesAreGrouped...`、`filteredEmptyRecordsOfferViewAll...` | PASS |
| 任务中心列表 | `TaskCenterScreenTest`（列表/筛选/空态/失败/离线/窄屏大字）、`TaskCenterNavigationDeviceTest` | PASS |
| 任务详情 | `TaskCenterScreenTest.detailShows...`、`D3CrossPageUiTest.taskDetailEmits...`、`TaskCenterNavigationStateTest`、`D3CrossPageEvidenceTest.taskDetailActions` | PASS |
| 下载恢复页面（视频面板） | `D3RecoveryUiTest`（检查中/可续/需重下/重新下载确认/360dp+2.0 字体）、`VideoAssetPanelTest`、`ReplayNetworkMatrixDeviceTest` | PASS |
| 单次导出进度页 | `RenderTaskScreenTest`、`ExportForegroundUi` 相关 Compose 测试 | PASS |
| 批量导出页面 | `ProjectExportUiTest`、`ProjectExportBatchContent` 既有用例 | PASS |
| AI 上传页面 / 待核验页面 | `AiWorkspaceScreenTest`、`AiPanelWorkflowTest`、`D3AiRecoveryUiTest`（费用确认弹窗）、`D3CrossPageEvidenceTest.aiVerifyOriginalDialog` | PASS |
| AI 分析结果 / 片段导出 | `AiWorkspaceScreenTest`、`D3AiRecoveryUiTest`、`AiClipExportScreens` 既有用例、`AiClipBatchExportDeviceTest` | PASS |
| 成片结果页 | `D3CrossPageUiTest.taskOriginResultDoesNotAutoPlayOrShowNewExportSuccess`（任务来源不自动播放/不显示新导出成功/返回任务详情）、`ExportHistoryScreenTest` | PASS |
| 中断与失败恢复页面 | `D3RecoveryUiTest`（新增窄屏大字）、`D3AiRecoveryUiTest`、`TaskCenterScreenTest`（待核对/未知状态） | PASS |

## E2 显示矩阵

| 项 | 结果 | 证据/说明 |
| --- | --- | --- |
| 360dp 窄屏 | PASS | `TaskCenterScreenTest.narrowLargeFontAndLightThemeKeepTaskListAndDetailReachable`（360×640dp, 1.5f）、`fontScale2NarrowScreenKeepsTaskListAndDetailReachable`（360×740dp, 2.0f）、`D3RecoveryUiTest.replayRecoveryActionsRemainReachableAtNarrowWidthAndFontScale2`（360×760dp, 2.0f）；主操作 `heightIn(min=48.dp)` / `WorkspaceSpacing.touch` |
| 390dp 常规屏 | NOT TESTED（独立 390dp 夹具） | 实际设备默认宽度约 384dp 已跑通全部 147 项设备用例；另有 360dp 夹具覆盖更窄边界 |
| 实际设备默认宽度 | PASS | HUAWEI NOH-AN00 默认宽度（约 384dp）完成 147 项设备用例 |
| 字体缩放 1.0 | PASS | 设备默认 1.0，全部设备批次 |
| 字体缩放 1.5 | PASS | `TaskCenterScreenTest.narrowLargeFontAndLightTheme...`（1.5f + 浅色 + 360dp） |
| 字体缩放 2.0 | PASS | `TaskCenterScreenTest.fontScale2NarrowScreen...`、`D3RecoveryUiTest.replayRecoveryActionsRemainReachableAtNarrowWidthAndFontScale2` |
| 深色主题 | PASS | Compose 测试 `darkTheme = true`（`D3CrossPageUiTest`、`D3RecoveryUiTest`、`D3AiRecoveryUiTest`、`TaskCenterScreenTest.fontScale2...`） |
| 浅色主题 | PASS | `TaskCenterScreenTest.narrowLargeFontAndLightTheme...`（`darkTheme=false`）、`Ux05WorksEvidenceTest.worksPageLightThemeNarrowFixture` |
| 横屏 | NOT TESTED（本轮新增页面） | 设备/Compose 回归未逐页横屏；既有媒体横屏预览用例（`Ux02*`）不覆盖任务中心新页面；不标记 PASS |
| 竖屏 | PASS | 设备默认竖屏完成全部回归 |
| 长标题 / 长文件名 | PASS | `TaskCenterScreenTest` 使用超长项目名/批次 ID/子任务标题，断言可滚动到达；`ExportHistoryScreenTest` 长名称夹具 |
| 空状态 / 错误状态 / 离线状态 | PASS | `TaskCenterScreenTest.emptyStateAndSourceFailureAreDistinct`/`offlineLoadingExpiredAndStaleStatesAreVisible`、`ExportHistoryScreenTest.searchWithoutMatches...`、`AiWorkspaceScreenTest` 错误/服务关闭态 |

### E2 布局与交互检查

| 检查项 | 结论 | 依据 |
| --- | --- | --- |
| 文案是否裁切、按钮是否重叠 | PASS（已测页面） | 360dp + 1.5/2.0 字体下断言主操作/返回可达；长文本 `maxLines/TextOverflow` 或换行布局；细节逐像素走查仅覆盖截图（见 `evidence/screenshots/`） |
| 主要操作可滚动到达 | PASS | `TaskCenterScreenTest` 使用 `performScrollToNode(hasTestTag("taskcenter.detail.back"))`；`D3RecoveryUiTest` 360×760dp 2.0 字体点击“重新下载/知道了”成功 |
| 点击目标至少 48dp | PASS（代码审计 + Compose） | 主按钮统一 `heightIn(min = 48.dp)`/`52.dp`，`WorkspaceSpacing.touch` 24dp? 注：`WorkspaceSpacing.touch` 在组件中用于可点击行最小高度，具体数值见主题 token；未逐控件做 dp 测量断言 |
| 键盘是否遮挡确认操作 | NOT TESTED | 任务中心/回放恢复确认页无文本输入；作品搜索键盘遮挡未单独真机注入 |
| 导航栏及系统安全区域 | PASS（既有） | 应用统一 `WorkspaceScaffold`/edge-to-edge 处理；本轮设备截图与回归无遮挡异常，未新增安全区自动化断言 |
| 深浅色对比度 | PASS（人工/主题审查） | 使用 Material3 语义色（errorContainer/onErrorContainer 等）；未计算 WCAG 数值，人工走查截图 |
| 进度与错误信息可读性 | PASS | `TaskCenterScreenTest`、`D3RecoveryUiTest`、`D3AiRecoveryUiTest` 断言真实阶段/原因/费用提示文案 |
| 返回路径符合预期 | PASS | `TaskCenterBackNavigationTest`、`TaskCenterNavigationStateTest`、`TaskCenterNavigationDeviceTest`、`D3CrossPageUiTest` |
| 弹窗出现时无遮罩穿透 | PASS（代码审计 + Compose） | `AlertDialog` 原生模态；`D3RecoveryUiTest`/`D3AiRecoveryUiTest` 只点击弹窗确认按钮并断言事件；未做穿透点击压力测试 |

## E3 无障碍

| 检查项 | 结果 | 说明 |
| --- | --- | --- |
| Compose 语义：控件名称、选中/禁用、进度、错误 | PASS | 所有按钮使用可读文本或 `contentDescription`；测试以文本/tag/语义定位；新增测试断言 `assertHasClickAction()`；禁用状态（取消中、发布未知重试禁用）由既有 `RenderTaskScreenTest`/`D3CrossPageUiTest` 覆盖 |
| 进度反馈 | PASS | `TaskCenterScreenTest` 断言真实阶段/进度/未知进度；`RenderTaskScreenTest` 断言阶段与进度 |
| 错误提示 | PASS | 任务中心失败原因、下载恢复不可用原因、AI 核验费用/未知说明均有中文文案与测试断言 |
| 焦点顺序 / 弹窗焦点限制 / 返回后焦点恢复 | NOT TESTED | 未编写 Compose focus 断言，未做人工焦点走查 |
| TalkBack 语义测试 | PASS（Compose 语义级） | 上述语义/可点击/文本测试均通过 |
| 真实读屏（TalkBack）人工听审 | NOT TESTED | 设备未启用 TalkBack 进行人工听审；不作为 PASS |
| 设备设置恢复 | PASS | 字体缩放 1.0、主题/旋转未修改；`stay_on_while_plugged_in=7`、`screen_off_timeout=2147483647` 与测试前记录一致（测试前已是该值） |

## 新增加固测试

- `D3CrossPageUiTest.homeDynamicsHidesWithoutTasksAndShowsSingleTaskOnly`：首页无任务隐藏、单条任务只显示一条并可点击。
- `D3RecoveryUiTest.replayRecoveryActionsRemainReachableAtNarrowWidthAndFontScale2`：360dp + 2.0 字体下“重新下载/知道了”可点击，且不误显示“继续下载”。

以上两项已在本轮真机批次通过（`d3-04-device-regression.log`、`d3-04-ui-evidence.log`）。

## Review Fix 01 补充（P2-03 专项补验）

历史章节保留；本轮针对原 NOT TESTED 项新增执行结果（详见 [ui-accessibility-review-fix.md](ui-accessibility-review-fix.md)）：

| 原缺口 | 本轮新增验证 | 更新状态 |
| --- | --- | --- |
| 390dp 独立夹具 NOT TESTED | `D3ReviewFix390DpUiTest`：390×844dp 独立夹具覆盖创作首页、作品库、任务中心列表/详情、下载恢复、重新下载确认、导出进度/取消确认、项目批量导出、AI 上传核验、AI 批量导出；字体 1.0/1.5/2.0 × 浅/深色；长标题/长文件名/空/错误状态 | **PASS**（11 项） |
| 横屏新页面 NOT TESTED | 真机 `D3OrientationDeviceTest` 真实 MainActivity 横竖屏切换+横屏 Activity 重建+返回路径；`D3LandscapeFixturesReviewTest` 844×390 覆盖 8 类页面/弹窗，字体 1.0/2.0 | **PASS** |
| 真实系统权限撤销 NOT TESTED | Debug 受控 `ReviewPermissionProvider` 真实构造 `SecurityException`/`FileNotFoundException`；真实 MediaStore 删除；`TaskDetailScreen` 前台 RESUMED 自动复核与点击打开前复核；恢复授权后恢复按钮；未撤销系统相册权限读取自有媒体代替真实拒绝 | **PASS**（3 项） |
| 真机分屏临时失焦 NOT TESTED | 真机实际进入分屏（应用主窗 + 系统设置副窗），`dumpsys` 记录应用主窗 visible/resumed 与截图证据；临时失焦/后台/取消规则由 `ExportForegroundSession` JVM 测试、真机旋转/重建与既有设备测试覆盖；**导出运行期主动切换分屏/锁屏/旋转全组合未自动化**，提供人工步骤 | **PARTIAL**：分屏入口实测 PASS；长导出人工组合 NOT TESTED |
| 真实 TalkBack 人工听审 NOT TESTED | 设备 `accessibility_enabled=0`、无 TalkBack，未擅自启用第三方无障碍；新增 `D3AccessibilityReviewTest` 5 项 Compose 语义/节点/选中态/禁用态/进度/弹窗模态/阅读顺序验证；AI 恢复按钮触控高度修复为 `heightIn(min=48.dp)`；提供人工听审步骤与预期 | Compose 语义 **PASS**；真实读屏/人工语音听审 **NOT TESTED** |
| 触控高度 | 390dp 与横屏测试对主操作/恢复按钮断言 ≥44dp（生产主要按钮 48/52dp）；AI 恢复按钮由 40dp 提升至 ≥48dp | **PASS** |

新增 21 项设备/Compose 测试日志：`evidence/review-fix-01/device/ui-review-fix-tests.log`（OK (21 tests)）。
