# RELEASE-04 UI、无障碍、横屏与输入法回归

- 执行日期：2026-12-22
- 设备：OPPO PGFM10 / Android 16 / API 36 / ColorOS V16.0.0（1240×2772 @560dpi，约 354dp 宽，默认字体缩放 0.9）
- 口径：Compose 自动化（在 OPPO 真机 instrumentation 运行）与 Android 无障碍节点/语义测试；真实 TalkBack 语音听审 **NOT TESTED**。

## 1. 本轮 OPPO 执行的 UI/无障碍/适配用例

| 测试类 | 用例数 | 内容 | 结果 |
| --- | ---: | --- | --- |
| `D3ReviewFix390DpUiTest` | 11 | 390dp 宽度 × 字体 1.0/1.5/2.0 × 浅/深色矩阵；关键操作可达、无截断/重叠 | OK |
| `D3AccessibilityReviewTest` | 5 | 控件角色、无障碍名称、选中状态、禁用原因、进度表达、对话框焦点/返回焦点恢复语义 | OK |
| `D3LandscapeFixturesReviewTest` | 1 | 844×390 横屏夹具 1.0/2.0 字体布局可达 | OK |
| `D3PermissionAccessReviewTest` | 3 | 相册权限撤销/恢复、真实 `SecurityException`/FileNotFound 与重新授权后状态 | OK |
| `D3OrientationDeviceTest` | 1 | 真机 MainActivity 旋转/重建/返回状态保持 | OK |
| 合计 | **21** | 日志：[oppo-ui-reviewfix.log](evidence/accessibility/oppo-ui-reviewfix.log) | **OK (21 tests) 42.499s** |

主回归 129 项中还包含：

- `TaskCenterScreenTest` 9（含 360dp/1.5/2.0 字体）、`TaskCenterBackNavigationTest` 1、`TaskCenterNavigationStateTest` 5、`TaskCenterNavigationDeviceTest` 2、`D3CrossPageUiTest` 4；
- `D3RecoveryUiTest` 3（含 360dp + 2.0 字体恢复操作可达）、`ImportScreenTest` 3、`VideoAssetPanelTest` 9、`ProjectExportUiTest` 12、`RenderTaskScreenTest` 4、`ExportHistoryScreenTest` 7、`Ux05WorksEvidenceTest` 4、`AiWorkspaceScreenTest` 27、`AiPanelWorkflowTest` 15、`AiHomeIntegrationTest` 4、`D3AiRecoveryUiTest` 2；
- 全部通过（129/129 OK）。

## 2. 覆盖矩阵与结论

| 维度 | 覆盖 | 结果 |
| --- | --- | --- |
| 360dp / 390dp / 设备默认（约 354dp） | 360dp 与 390dp Compose 夹具 + OPPO 物理约 354dp 真机执行 | PASS（Compose 自动化） |
| 字体 1.0 / 1.5 / 2.0 | 390dp 矩阵、横屏夹具、任务中心与恢复 UI 用例 | PASS（无关键内容裁切/按钮不可达） |
| 深色 / 浅色模式 | 390dp 矩阵全部覆盖浅/深色；真机系统主题切换未单独人工截图 | PASS（Compose）；真机主题人工 NOT TESTED |
| 横屏 | 844×390 夹具 + `D3OrientationDeviceTest` 真机旋转重建 | PASS；分屏组合 NOT TESTED |
| 触摸区域 48dp、按钮禁用原因、对话框焦点、返回焦点恢复 | 无障碍语义测试 | PASS |
| 状态栏/导航栏Insets、edge-to-edge | 真机各页面渲染通过；无系统导航遮挡由 Compose 测试与真机观测 | PASS（自动化）；人工遍历 NOT TESTED |
| 输入法专项（中文/英文/软键盘/横屏/大字体/切换焦点/返回键/重建恢复未提交输入） | 工作台使用 `adjustResize`；输入组件与对话框由 Compose/ViewModel 测试覆盖；OPPO 真机真实输入法弹窗操作 **NOT TESTED** | **NOT TESTED（人工）** |
| 失败/离线/空状态/长文本 | 任务中心与 AI/回放错误态 Compose 用例覆盖 | PASS（自动化） |
| TalkBack 语义/节点树 | `D3AccessibilityReviewTest` 语义自动化通过；**真实 TalkBack 服务运行与语音人工听审 NOT TESTED**（未开启第三方/系统敏感无障碍服务） | 部分 PASS / 人工 NOT TESTED |

## 3. 人工验收脚本（未执行项）

### 输入法（G3）

1. 创作页粘贴直播链接/输入直播 ID；工作台项目重命名、作品重命名、自定义模板名称、时间参数、AI 服务设置、任务中心搜索输入框分别测试。
2. 切换中文/英文输入法，弹出/收起软键盘，横屏输入、大字体 1.5/2.0，多次切换焦点，按键盘返回与页面返回，旋转重建后未提交输入保留。

### TalkBack（G4）

1. 开启系统 TalkBack；依次进入创作、工作台五面板、导出进度、取消确认、任务中心/详情、作品库、设置。
2. 核对朗读名称、控件角色、筛选选中状态、禁用原因、进度播报、错误提示、对话框焦点陷阱、返回后的焦点恢复；记录听审结果与截图。

## 4. 结论

- 自动化语义/布局/适配：**PASS**（OPPO 真机 21 项 + 主回归 129 项中相关用例）。
- 真实 TalkBack 语音听审、真实输入法交互、真机深浅主题/分屏人工遍历：**NOT TESTED**，不标记为通过。
