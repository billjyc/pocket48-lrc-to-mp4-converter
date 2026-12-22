# P2-03 UI、权限及无障碍专项补验

设备：HUAWEI `NOH-AN00` / Android 12 / API 31 / HarmonyOS 4.2.0.196（1344×2772 @560dpi，默认宽度约 384dp；测试后恢复竖屏/字体 1.0）。

## 1. 390dp 独立夹具

测试类：`app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/reviewfix/D3ReviewFix390DpUiTest.kt`
夹具：独立 390×844dp 容器（按屏幕等比缩放密度以容纳 390dp 逻辑宽度），每个页面循环 **字体缩放 1.0 / 1.5 / 2.0 × 浅色 / 深色共 6 组**。

| 页面 | 测试方法 | 覆盖内容 | 结果 |
| --- | --- | --- | --- |
| 创作首页 | `creationHomeReachableAt390DpAllFontScalesAndThemes` | 超长项目标题/超长文件名；开始创作/我的模板可达可点击、触控高度≥44dp（生产主按钮 48/52dp） | PASS |
| 作品库 | `galleryReachableAt390DpAllFontScalesAndThemes`、`galleryEmptyStateAt390Dp` | 长作品名/失效作品/空状态、任务中心入口、搜索、筛选与列表可达 | PASS |
| 任务中心列表 | `taskCenterListReachableAt390DpAllFontScalesAndThemes`、`taskCenterEmptyStateAt390Dp` | 长任务标题、四筛选可点击、空状态 | PASS |
| 任务详情 | `taskDetailReachableAt390DpAllFontScalesAndThemes` | 长标题/长原因/子任务、滚动到达返回按钮 | PASS |
| 视频素材下载恢复 | `replayDownloadRecoveryAndRedownloadDialogAt390DpAllFontsThemes` | 不可续传三态、重新下载/知道了可达且不误显示继续下载 | PASS |
| 重新下载确认框 | `redownloadConfirmDialogAt390DpAllFontsThemes` | 弹窗标题/“不会自动替换”文案/确认与取消按钮可达 | PASS |
| 普通导出进度 | `exportProgressAndCancelDialogAt390DpAllFontsThemes` | 进度/取消按钮≥44dp、取消确认框可达 | PASS |
| 项目批量导出 | `projectBatchExportAt390DpAllFontsThemes` | 成功/失败项、长文件名、失败原因、可滚动到达 | PASS |
| AI 上传核验 | `aiUploadVerifyAndBatchExportAt390DpAllFontsThemes` | 未知提交核验按钮可滚动到达、可点击且触控高度≥44dp（本轮将恢复按钮设为 `heightIn(min=48.dp)`） | PASS |
| AI 批量导出 | 同上 | 队列摘要、已成功/失败片段、长标题/文件名、重试按钮与片段项可达 | PASS |

## 2. 横屏专项

- **真机真实旋转 + Activity 重建**：`D3OrientationDeviceTest.taskListAndDetailSurviveLandscapeRotationAndActivityRecreation`（真实 `MainActivity` 路由）
  - 任务中心列表 → 详情 → 请求横屏 → 详情与返回按钮仍可滚动到达 → 横屏 `scenario.recreate()` 后仍停留详情、标题/片段存在、无重复弹窗 → 恢复竖屏 → 返回列表 → 返回作品页；不重复提交/弹窗。**PASS**
- **844×390dp 横屏 Compose 矩阵**：`D3LandscapeFixturesReviewTest.allD3PagesRemainReachableInLandscapeAtFontScale1And2`
  - 覆盖任务中心列表、任务详情、下载恢复、重新下载确认框、导出进度、取消确认框、AI 上传核验、AI 批量导出；字体 1.0 / 2.0；主操作可通过滚动/底部栏到达。**PASS**
- 既有 `TaskCenterNavigationStateTest`（StateRestoration）、`TaskCenterNavigationDeviceTest`（重建/返回）保持通过。

## 3. 真实文件读取权限撤销与恢复

测试类：`D3PermissionAccessReviewTest.kt`
夹具：仅 Debug 构建的受控 `ReviewPermissionProvider`（`app/src/debug/.../ReviewPermissionProvider.kt` + debug Manifest `authority=${applicationId}.review-permission`，不导出、不进入 Release 包、不修改系统权限或正式应用权限）。测试结束恢复 `allowed=true`。

| 场景 | 验证方式 | 结果 |
| --- | --- | --- |
| MediaStore 文件存在且可读 | 真实 MediaStore 插入自有视频 → `checkTaskVideo=Readable` | PASS |
| 文件已被删除 | 删除真实 MediaStore 记录 → `Missing` | PASS |
| URI 读取权限失效 | 受控 Provider 真实抛 `SecurityException` → `checkTaskVideo=Denied` | PASS |
| 不存在的文件 | 受控 Provider 路径 `missing` 抛 `FileNotFoundException` → `Missing` | PASS |
| 权限重新授予 | `allowed=true` → 重新 `Readable` | PASS |
| 返回前台自动复核 | 详情页 `moveToState(STARTED→RESUMED)`：恢复后按钮出现；撤销后自动隐藏打开按钮并显示“没有读取此视频的权限，请检查相册访问权限。” | PASS |
| 点击打开前再次确认 | 按钮可见时撤销授权再点击 `taskcenter.result.open`：先复核，显示 Denied 文案且不触发打开 | PASS |
| 任务详情错误文案/按钮状态 | Denied 时无打开按钮；恢复授权后出现可打开按钮 | PASS |
| 边界 | 未撤销系统相册权限去读应用自有媒体（Android 版本对自有媒体访问规则不同）；使用受控 Provider 真实构造 `SecurityException`，且另测 MediaStore 删除 | 已说明 |

## 4. 分屏与临时失焦

- 真机支持多窗口/分屏；已用 `am start --windowingMode 3/4` 将 Debug 应用放入分屏主窗、系统设置放入副窗，并抓取 `dumpsys` 与截图证据：
  - `evidence/review-fix-01/device/split-screen-dumpsys.txt`：`RootTask #6 mode=split-screen-primary` 且 `MainActivity` 处于 `mResumedActivity`/visible；副窗系统设置可见；
  - `evidence/review-fix-01/screenshots/split-screen-main-settings.png`。
- 临时失焦/后台/取消/不重复提交规则：
  - `ExportForegroundSession` 明确区分 `onActivityPaused/onWindowFocusChanged`（临时失焦不判定取消，仅关闭准入）与 `onActivityStopped`（真实后台撤销运行资格），由既有 JVM `ExportForegroundSessionTest` + 本轮真机横屏/重建测试 + 既有 `Release02FreezeRecoveryDeviceTest`/`ExportCoordinatorEngineTest` 覆盖。
  - 取消确认框/重复提交在 `RenderTaskScreenTest`、`ProjectExportUiTest`、`D3AccessibilityReviewTest` 与真机旋转/重建测试中验证。
- **完整导出运行期间主动切换分屏/锁屏/旋转全组合**：未自动化执行（NOT TESTED），需人工在设备上按下方步骤操作；不阻塞已执行项，不影响 P2-03 其余结论。

## 5. TalkBack 与无障碍

设备配置（`evidence/review-fix-01/accessibility/device-accessibility-settings.txt`）：`accessibility_enabled=0`、`enabled_accessibility_services=`、`font_scale=1.0`，未启用任何第三方无障碍服务，也未安装 TalkBack。

- **Compose 语义自动化**：`D3AccessibilityReviewTest` 5 项 PASS：
  - 任务中心筛选：`全部` 选中态（Selected=true）、其余未选中、均角色 Checkbox/可点击；任务列表阅读顺序（进行中位于待处理之前）；标题不重复（1 个节点）。
  - 任务详情：缺失文件错误文案可见、不显示不可用的打开按钮、返回按钮可点击、不提供假重试/取消按钮。
  - 下载进度：进度语义 `ProgressBarRangeInfo` 存在、`取消下载` 可点击、“正在下载分片 5/10”语义正确；取消中“正在取消…”可读且按钮禁用。
  - 重新下载确认：模态 `isDialog()` 语义、确认/取消按钮名称与点击动作、文案“不会自动替换”存在。
  - 导出进度/取消确认：进度语义、`isDialog()`、确认/继续按钮可点击、取消后按钮禁用、失败错误文案与“用当前草稿重新生成”按钮可点击。
  - 主要操作触控高度：`assertHeightIsAtLeast(44.dp)`（生产主按钮 48/52dp）；本轮将 AI 恢复按钮增加 `heightIn(min=48.dp)`。
- **真实读屏服务验证**：NOT TESTED（设备未启用 TalkBack，未安装；按规范不擅自开启敏感无障碍服务）。
- **人工语音听审**：NOT TESTED。人工步骤与预期：
  1. 在设备安装/启用 TalkBack（由设备所有者操作），打开应用。
  2. 任务中心：焦点按 标题→筛选（全部/进行中/待处理/已结束，朗读选中态）→列表行顺序移动；行内容朗读任务标题、状态/进度/原因；不重复朗读。
  3. 任务详情：滚动到返回/缺失结果/操作区；缺失文件朗读“结果文件已删除或不可用，无法打开。”且无“打开结果”；返回后焦点回到原操作。
  4. 回放恢复/重新下载弹窗：弹窗打开后焦点限制在弹窗，朗读标题、说明、确认/取消；关闭后焦点回到触发行。
  5. 导出进度/取消确认：朗读进度阶段/百分比；取消确认可关闭/继续/确认；取消中重复点击被禁用且有状态文案。
  6. AI 上传核验：朗读“AI 提交结果未知”及费用确认文案；确认按钮可触达；无重复描述。

## 6. 测试结果

`evidence/review-fix-01/device/ui-review-fix-tests.log`：新增 5 个测试类共 **21 项全部 OK (21 tests)**（390dp 11 + 无障碍 5 + 横屏夹具 1 + 权限 3 + 真机旋转重建 1）。
