# 回归测试与构建报告（Issue #177）

## 1. IME 专项回归（`EditorImeLayoutTest`）

| 环境 | 实际执行 | 结果 | 证据 |
| --- | --- | --- | --- |
| API 28 `UE10_API28` | 11 项 | **PASS 11/11** | [evidence/editor-ime-layout-api28.txt](evidence/editor-ime-layout-api28.txt) |
| API 31 真机 NOH-AN00 | 10 项 + 字体 1.3 单项 | **PASS 10/10 + 1/1** | [evidence/editor-ime-layout-api31.txt](evidence/editor-ime-layout-api31.txt)、[editor-ime-layout-api31-font1.3.txt](evidence/editor-ime-layout-api31-font1.3.txt) |
| API 35 `P4_API35` | 10 项 + 字体 1.3 单项 | **PASS 10/10 + 1/1** | [evidence/editor-ime-layout-api35.txt](evidence/editor-ime-layout-api35.txt)、[editor-ime-layout-api35-font1.3.txt](evidence/editor-ime-layout-api35-font1.3.txt) |
| API 36 `UE10_API36` | 11 项 | **PASS 11/11** | [evidence/editor-ime-layout-api36.txt](evidence/editor-ime-layout-api36.txt) |
| API 36 关键输入流程重复 10 次 | `invalidOffsetRemainsVisibleWithKeyboard` ×10 | **PASS 10/10** | [evidence/api36-key-flow-repeat10.txt](evidence/api36-key-flow-repeat10.txt) |
| API 36 360×740dp（`wm size 945x1942`） | 4 个核心测试 | **PASS 4/4** | [evidence/editor-ime-layout-api36-360x740dp.txt](evidence/editor-ime-layout-api36-360x740dp.txt) |
| API 36 390×844dp（`wm size 1024x2216`） | 4 个核心测试 | **PASS 4/4** | [evidence/editor-ime-layout-api36-390x844dp.txt](evidence/editor-ime-layout-api36-390x844dp.txt) |

## 2. 关联测试类完整回归（B-09 列表）

执行类：`UnifiedWorkspaceTest`、`UnifiedPlaybackTimelineTest`、`ClipsPanelWorkflowTest`、`ProjectExportUiTest`、`AiPanelWorkflowTest`、`D3ReviewFix390DpUiTest`、`RenderTaskScreenTest`、`TaskCenterScreenTest`、`ExportHistoryScreenTest`（共 89 项）。

| 环境 | 结果 | 说明 |
| --- | --- | --- |
| API 31 真机 NOH-AN00 | **OK (89 tests)** | 全部通过，无 IME/布局回归 |
| API 36 `UE10_API36` | 88/89 通过，1 项失败 | 失败项为 `D3ReviewFix390DpUiTest#galleryReachableAt390DpAllFontScalesAndThemes`：本分支基于 `origin/main` 创建，PR #176（Issue #171）的测试夹具修复尚未合并；该失败是已知 #171 基线问题，不是本次 IME 布局修改引入的回归。其余 88 项全部通过（含 `UnifiedWorkspaceTest`、`ClipsPanelWorkflowTest`、`ProjectExportUiTest`、`AiPanelWorkflowTest`、`UnifiedPlaybackTimelineTest`、`RenderTaskScreenTest`、`TaskCenterScreenTest`、`ExportHistoryScreenTest`）。 |
| API 28 `UE10_API28` | 87/89 通过，2 项失败 | (1) `UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen` 为已知 #171 旧夹具问题（PR #176 修复，本分支未合并）；(2) `TaskCenterScreenTest#deletedMediaStoreResultIsDetectedWithoutOpeningAPlayer` 在 API 28 上插入 MediaStore 需要 `WRITE_EXTERNAL_STORAGE` 权限（既有测试环境权限限制，与本 Issue 无关）。其余 87 项全部通过。 |

日志：
- API 36：[evidence/regression-api36-all-classes.txt](evidence/regression-api36-all-classes.txt)
- API 31：[evidence/regression-api31-all-classes.txt](evidence/regression-api31-all-classes.txt)
- API 28：[evidence/regression-api28-all-classes.txt](evidence/regression-api28-all-classes.txt)

说明：本分支按 B-01 从 `origin/main` 创建，未复制 PR #176 的测试辅助代码；PR #176 合并后重跑即可消除 #171 相关的 1–2 项已知失败。

## 3. 关键业务回归确认

| 确认项 | 结果 | 依据 |
| --- | --- | --- |
| 画布比例与缩放 | PASS | `UnifiedWorkspaceTest`、`Ux`/既有测试类、`EditorImeLayoutTest` 预览压缩保持比例 |
| 播放/暂停/时间轴定位 | PASS | `UnifiedPlaybackTimelineTest`（6 项）、`repeatedImeTransitionsKeepSinglePlayer` 时间位置保持 |
| 五面板切换 | PASS | `UnifiedWorkspaceTest`、`panelSwitchPreservesTimingInputAndFocus` |
| 播放器生命周期 | PASS | `repeatedImeTransitionsKeepSinglePlayer`：3 次 IME 往返 `loads == 1` |
| 导出配置与前台导出限制 | PASS | `ProjectExportUiTest`、`RenderTaskScreenTest` |
| AI 任务状态 | PASS | `AiPanelWorkflowTest` |
| 任务中心入口 | PASS | `TaskCenterScreenTest`（API 31/API 36 通过；API 28 仅 1 项 MediaStore 权限环境失败） |
| 历史项目恢复 | PASS | `ExportHistoryScreenTest`、`UnifiedWorkspaceTest` 相关用例 |
| 大字体无新布局回归 | PASS | `D3ReviewFix390DpUiTest` 除 #171 已知用例及字体矩阵外通过；`largeFont/mediumFont` IME 测试通过 |
| 键盘未弹出时原布局一致 | PASS | `dismissImeRestoresPreviewAndPanelHeight` 精确恢复预览 607px/时间轴 184px/面板 860px；正常模式代码路径保持不变 |

## 4. 标准构建检查

执行：`./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug`

- `:app:assembleDebug` / `:app:assembleDebugAndroidTest`：PASS
- `:app:testDebugUnitTest`：PASS（1139 项，0 失败 / 0 错误）
- `:app:lintDebug`：PASS（0 errors，156 warnings，1 hint；既有告警，无新增 Lint 错误）
- `git diff --check origin/main...HEAD`：PASS
- GitHub Actions CI：见最终 Draft PR 检查页。

## 5. 已知失败与阻塞归类

- API 36 `D3ReviewFix390DpUiTest#galleryReachableAt390DpAllFontScalesAndThemes`：依赖 Issue #171 / PR #176 合并（本分支未重复提交该修复）。
- API 28 `UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen`：同上，依赖 #171 / PR #176。
- API 28 `TaskCenterScreenTest#deletedMediaStoreResultIsDetectedWithoutOpeningAPlayer`：API 28 MediaStore 写入权限限制（既有测试环境问题），非 IME 布局回归。
