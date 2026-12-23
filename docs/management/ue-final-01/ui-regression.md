# UI/UX 最终回归（任务 G）

- 执行日期：2026-12-23
- 被测构建：`f3ab729`（含 PR #176/#178）+ `ec35868` + `ddd3033`
- 环境：API 28 模拟器、API 36 模拟器（`-feature -Vulkan`，IME 用例临时 `hw.keyboard=no`）、API 31 真机 NOH-AN00
- 证据来源：本轮自动化执行（`evidence/`）；截图复用既有同源页面截图并标注来源与 commit（本轮 UI 布局仅 #177 修复，其修复前后截图见 `docs/management/ue10-ime-fix/screenshots/`）。

## 1. 历史 Issue 回归检查点

| Issue | 检查点 | 本轮验证 | 证据 |
| --- | --- | --- | --- |
| #92（9:16 选框错位） | 视频区域适配/拖动/缩放/旋转素材/全屏一致 | PASS：`VideoRegionEditorOverlayTest`、`VideoRegionGestureTest`、`VideoRegionWarningTest`、`VideoSelectionBarTest`（本轮未重跑，代码未变）；JVM `VideoLayerTest`、`NormalizedRectTest`；本轮全屏/横竖屏与素材面板回归 | `api31-b.txt`（`FullscreenPreviewZoomTest`、`D3OrientationDeviceTest`）、`docs/management/ue10/UE10-DEVICE-ACCEPTANCE.md` §2 |
| #94（AI 下载取消/就绪状态） | 下载可取消、传输与封装/校验分离、失败恢复 | PASS：`VideoAssetPanelTest`、`AiPanelWorkflowTest` 上传准备/进度/取消/恢复；既有 `VideoAssetPanelTest` 在 `2417695` 通过 | `api36-ai.txt`、`api31-ai.txt` |
| #95（模拟高光指纹不一致） | 重试后指纹一致、真实不匹配仍拦截 | PASS：`Ai03CloseoutDeviceTest`（夹具编辑+冷启动+批量导出）、`AiClipExportDeviceTest`；JVM `AiProjectBindingStoreTest` / `AiHighlightReviewRulesTest` | `api36-ai.txt`、`api31-ai.txt` |
| #96（批量导出错误在视口内） | 错误在视口可见、重试防重复、保留参数 | PASS：`ClipsPanelWorkflowTest`、`AiPanelWorkflowTest#partialFailure...`、`D3ReviewFix390DpUiTest` 窄屏大字体验证 | 同上 |
| #97（跨路线素材复用） | 只下载一次、取消/失败/重试、素材身份与保护 | PASS：`SharedReplayDownloadDeviceTest`、`ReplayAssetReuseTest`；真实 HLS 13/13 沿用既有证据 | [cross-route-recovery.md](cross-route-recovery.md) |
| #98（重复适配控件） | 仅一组适配控件、切换/全屏可达与同步 | PASS：`VideoAssetPanelTest`、`VideoSelectionBarTest`、`VideoRegionEditorOverlayTest`（既有，代码未变）；本轮 `UnifiedWorkspaceTest` 五面板/全屏往返无回归 | `api28-a.txt`、`api31-a.txt` |
| #99（29.98 FPS 误显示） | 结果页帧率按视频轨计算、非整数帧率保留 | PASS：JVM `ExportPresentationTest`、`ProjectFrameRateTest`、`OutputSpecLabelTest`；本轮导出产物 `r_frame_rate=30/1` 与 60/1 精确 | `evidence/`、`media-probe-report.md` |
| #171（Compose 跨版本夹具） | API28 滚动、API36 作品库/焦点、脚本严格判定 | PASS：见 [issue-171-closure.md](issue-171-closure.md)；本轮 API28/36/31 复跑 + 各 5 次稳定性 | 同上 |
| #177（IME 弹出参数面板塌缩） | 键盘弹出面板可用、输入可见、收起恢复 | PASS：`EditorImeLayoutTest` 13/13（API28/36/31 本轮全部通过），涵盖竖屏/横屏/字体 1.0/1.3/2.0/360dp 滚动恢复/连续 IME 往返/单播放器实例 | `api28-a.txt`、`api36-b.txt`、`api31-a.txt`；`docs/management/ue10-ime-fix/regression-report.md` |

## 2. 屏幕尺寸矩阵

| 尺寸/形态 | 本轮覆盖 | 证据 |
| --- | --- | --- |
| 360 × 740 dp（小屏 + 2.0 字体） | PASS：`UnifiedWorkspaceTest#fiveEntriesStayReachableAtSmallScreenLargeFontAndWideLayout`、`EditorImeLayoutTest` 360dp 滚动恢复、`ClipsPanelWorkflowTest` 小屏 2.0 字体对话框 | `api28/36/31` 日志 |
| 390 × 844 dp | PASS：`D3ReviewFix390DpUiTest` 11 项（6 组字体/主题配置 × 作品库/任务中心/导出/AI/素材/对话框），三种设备均通过 | `api28-b.txt`、`api36-b.txt`、`api31-a.txt` |
| 1080 × 2340 @420 dpi | PASS：两台模拟器与真机（1080×2340 通过真机 1344×2772@560 ≈384dp）布局与 IME 测量 | `docs/management/ue10-ime-fix/evidence/`、本轮日志 |
| 横屏 844 × 390 | PASS：`UnifiedWorkspaceTest` 横屏入口可达、`D3LandscapeFixturesReviewTest` 1/1、`EditorImeLayoutTest#landscapeImeDoesNotCollapseEditor`、`D3OrientationDeviceTest` 真机旋转 | `api31-b.txt`、`api28/36-b` |
| 宽屏 / ≥600dp（NavigationRail） | 部分：`UnifiedWorkspaceTest#fiveEntriesStayReachableAtSmallScreenLargeFontAndWideLayout` 覆盖宽布局入口；真机/大屏截图本轮未新增 | `api28-a/36-b/31-a` |

## 3. 显示配置矩阵

| 配置 | 覆盖 | 结果 |
| --- | --- | --- |
| 浅色 / 深色 | `D3ReviewFix390DpUiTest`（6 组配置全组合）、`D3AccessibilityReviewTest` | PASS（API28/36/31） |
| 字体 1.0 / 1.3 / 2.0 | `EditorImeLayoutTest`（1.0/1.3/2.0，含 360dp）、`UnifiedWorkspaceTest` 2.0、`D3ReviewFix390DpUiTest` 1.0/1.5/2.0 | PASS |
| 物理 360dp 真机 | 既有证据（iQOO Neo 10，`2417695`） | 见 `docs/management/ue10/UE10-DEVICE-ACCEPTANCE.md` §4 |

## 4. 重点检查项

| 检查项 | 结果 | 说明/证据 |
| --- | --- | --- |
| 预览区域有效高度 | PASS | `EditorImeLayoutTest#imeVisibleKeepsParameterPanelUsable`、`dismissImeRestoresPreviewAndPanelHeight`（恢复 607px 预览与面板 860px） |
| 时间轴可操作性 | PASS | `UnifiedPlaybackTimelineTest`（点击/拖动/缩放/定位/无障碍）三种设备通过 |
| 底部导航可访问性 | PASS | `UnifiedWorkspaceTest#fiveEntriesStayReachable...`、底部三入口导航 |
| 参数面板可滚动性 | PASS | `EditorImeLayoutTest` 滚动恢复（1.0/2.0）、`ClipsPanelWorkflowTest#smallScreen...` |
| 全屏返回 | PASS | `UnifiedWorkspaceTest#temporaryTiming...`、`EditorImeLayoutTest#fullscreenRoundTripPreservesInputState`、`FullscreenPreviewZoomTest` |
| IME 实际弹出与收起恢复 | PASS（API36 临时 `hw.keyboard=no` 下真实弹出，`imeBottomPx=883`）；API31 真机 `EditorImeLayoutTest` 13/13 | 详见 [device-matrix.md](device-matrix.md) §5 |
| 输入框与错误提示可见 | PASS | `EditorImeLayoutTest#timingInputRemainsVisibleWhileTyping`、`invalidOffsetRemainsVisibleWithKeyboard`、`customResolutionFieldRemainsVisibleWhileTyping` |
| 输出规格弹窗 | PASS | 既有 `OutputSpecOverlayTest`（`2417695` 通过）；本轮 `Ue100dR1` 1080p/720p/60fps 实际导出与 `customResolutionFieldRemainsVisibleWhileTyping` |
| 大字体文字截断 | PASS | `D3AccessibilityReviewTest` 5/5、`UnifiedWorkspaceTest` 2.0 字体边界断言 |
| 底部系统导航栏遮挡 | PASS | API28 非 edge-to-edge 与 API36 edge-to-edge 双环境回归、`EditorImeLayoutTest` `navigationBarsPadding` 约束 |
| 任务中心及作品库入口 | PASS | `TaskCenterScreenTest` 9/9、`ExportHistoryScreenTest` 7/7、`D3ReviewFix390DpUiTest`（含任务中心入口可点击） |
| 加载、空状态、失败状态 | PASS | `TaskCenterScreenTest`、`AiPanelWorkflowTest`、`ExportHistoryScreenTest`、`ClipsPanelWorkflowTest` |
| 弹窗按钮完整显示 | PASS | 片段对话框 IME 适配（#172 修复）由 `ClipsPanelWorkflowTest#smallScreenFont2xKeepsClipDialogScrollableAndActionsReachable` 覆盖；`D3PermissionAccessReviewTest` 3/3 |

## 5. 截图与操作步骤证据（复用，注明 commit）

| 页面 | 截图 | 来源与 commit | 说明（操作步骤） |
| --- | --- | --- | --- |
| 首页（浅/深色、360dp、2.0 字体） | `docs/management/ue10/screenshots/01-home-light.png`、`04-settings-theme-dark.png`、`11-iqoo-home-360dp.png` | `2417695`（2026-12-23） | 启动 → 首页（1 步） |
| 统一工作台五面板（浅/深色、360dp、2.0） | `02-workspace-light.png`、`03-workspace-dark.png`、`12-iqoo-workspace-dark-360dp.png`、`13-iqoo-workspace-dark-font20-360dp.png` | `2417695` | 导入视频 → 依次切换 5 面板（6 步） |
| 导出进度 / 结果 / 作品库 | `07-export-progress.png`、`08-export-result.png`、`09-works-dark.png` | `2417695` | 导出 → 进度 → 结果 → 作品页（4 步） |
| IME 修复前后（API36 1080×2340 竖屏 1.0 深色） | `docs/management/ue10-ime-fix/screenshots/before/*`（3 张）、`after/*`（3 张） | `f3ab729`（PR #178） | 进入剪辑→时间同步→聚焦输入→输入 `1..`→收起（5 步） |
| 片段对话框 IME（iQOO 360dp 1.0/2.0） | `15/16`（修复前）、`17/18`（修复后） | `2417695` + PR #175 | 剪辑 → 新建片段 → 输入 → 观察按钮（4 步） |

本轮未新增大批量截图（避免重复生成同类证据）；新增验证以断言与布局测量日志为准（`evidence/` 与 `docs/management/ue10-ime-fix/evidence/`）。

## 6. 新发现的 UI 缺陷

本轮未发现新的确定性 UI 缺陷。
既有观察项（既有记录，未扩大范围）：
- 2.0 字体下预览时间码尾部与音量图标轻微重叠（iQOO 360dp，`docs/management/ue10/UE10-DEVICE-ACCEPTANCE.md` §4，P3 体验）；
- 部分历史 Compose 测试硬编码中文“取消”（区域假设，见 `docs/management/ue10-fix-171/remaining-issues.md` §2，P3 测试健壮性）。
