# 回归测试与构建报告（Issue #177，第二轮整改后）

## 1. 10 类完整回归（含 `EditorImeLayoutTest` 13 项）

执行类：`EditorImeLayoutTest`（13）、`UnifiedWorkspaceTest`、`UnifiedPlaybackTimelineTest`、`ClipsPanelWorkflowTest`、`ProjectExportUiTest`、`AiPanelWorkflowTest`、`D3ReviewFix390DpUiTest`、`RenderTaskScreenTest`、`TaskCenterScreenTest`、`ExportHistoryScreenTest`，合计 **102 项**。

| 环境 | 执行数 | 通过 | 失败 | 跳过 | 结果 | 日志 |
| --- | --- | --- | --- | --- | --- | --- |
| API 28 | 102 | 102 | 0 | 0 | `OK (102 tests)` | [evidence/regression-api28-all-classes.txt](evidence/regression-api28-all-classes.txt) |
| API 31 真机 | 102 | 102 | 0 | 0 | `OK (102 tests)` | [evidence/regression-api31-all-classes.txt](evidence/regression-api31-all-classes.txt) |
| API 35 | 102 | 102 | 0 | 0 | `OK (102 tests)` | [evidence/regression-api35-all-classes.txt](evidence/regression-api35-all-classes.txt) |
| API 36 | 102 | 102 | 0 | 0 | `OK (102 tests)` | [evidence/regression-api36-all-classes.txt](evidence/regression-api36-all-classes.txt) |

所有回归均确认实际执行数量 > 0，无 `OK (0 tests)`、无异常退出/超时/跳过计为 PASS。

## 2. 专项稳定性与定向验证

| 验证项 | 结果 |
| --- | --- |
| API 36 `D3ReviewFix390DpUiTest#galleryReachable...` ×5（#176 合并后） | PASS 5/5 |
| API 28 `UnifiedWorkspaceTest#temporaryTiming...` ×5（#176 合并后） | PASS 5/5 |
| API 36 滚动恢复测试 ×10 | PASS 10/10 |
| API 28 MediaStore 目标测试（全新安装）×5 | PASS 5/5 |
| API 28 完整 `TaskCenterScreenTest` | PASS 9/9 |
| API 28/31/35/36 `EditorImeLayoutTest` 全量 | PASS 13/13 |
| API 36 关键输入流程重复 10 次（上一轮证据，未受本次改动影响） | PASS 10/10 |

## 3. 关键业务回归确认

- 画布比例/缩放、播放控制与时间轴：`UnifiedPlaybackTimelineTest`、`EditorImeLayoutTest` 通过。
- 五面板切换、全屏往返、焦点恢复、输入值/错误态保持：`UnifiedWorkspaceTest`、`EditorImeLayoutTest` 通过。
- 播放器生命周期：`repeatedImeTransitionsKeepSinglePlayer` 通过（3 次 IME 往返 `loads == 1`）。
- 导出配置与前台导出限制：`ProjectExportUiTest`、`RenderTaskScreenTest` 通过。
- AI 任务状态：`AiPanelWorkflowTest` 通过。
- 任务中心与历史项目：`TaskCenterScreenTest`（含 API 28 MediaStore 删除识别）与 `ExportHistoryScreenTest` 全部通过。
- 大字体无新布局回归：`largeFont/mediumFont` 与 `D3ReviewFix390DpUiTest` 通过。
- 未弹出键盘时原布局一致：`dismissImeRestoresPreviewAndPanelHeight` 精确恢复预览/时间轴/面板高度。

## 4. 标准构建与质量检查

- `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug`：`BUILD SUCCESSFUL`；单元测试 1139 项全部通过（0 failed / 0 error / 0 skipped）；Lint 0 error（156 warning、1 note，均为既有基线项）。
- Release Manifest 权限：`app/src/main/AndroidManifest.xml` 未修改；无 `MANAGE_EXTERNAL_STORAGE`；仅 debug Manifest 增加 `READ_EXTERNAL_STORAGE maxSdkVersion=28`。
- `git diff --check origin/main...HEAD`：PASS。
- GitHub Actions CI：`Android CI`（Unit tests, Lint and Debug APK）PASS。

## 5. 已知限制

- API 35 为模拟器验证，未接 API 35 真机；OPPO 未测。
- 其余见 [remaining-issues.md](remaining-issues.md)。
