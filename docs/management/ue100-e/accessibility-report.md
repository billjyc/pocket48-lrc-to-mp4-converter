# 无障碍与系统交互验收

## 1. 自动化语义与触控目标

| 项 | 结果 | 证据 |
|---|---|---|
| 工作台所有可点击节点具备朗读文本 | PASS | `Ue100eUiEvidenceTest.assertWorkspaceReachable` + 全页面矩阵；`Ue100dUiEvidenceTest` 14/14 同样断言；`ImportScreenAccessibilityTest` 3/3 |
| 五面板入口高度 ≥48dp | PASS | `workspace.panel.*.assertHeightIsAtLeast(48.dp)` 在多尺寸/字体矩阵中逐面板断言 |
| 图标按钮语义 | PASS | 返回、播放/暂停、原声/静音、全屏、片段定位/编辑/删除/上移/下移/恢复 AI、导出、刷新等均设置 `contentDescription` 或可见文本；`Ue100eUiEvidenceTest` 可点击节点无空语义断言 |
| 选中状态播报 | PASS | 面板入口使用 `selectable(role=Tab, selected)`；复选框/选择卡片/时间轴视口状态均有 `stateDescription` 或选中语义；`AiPanelWorkflowTest`/`ClipsPanelWorkflowTest` 语义测试通过 |
| 时间轴自定义无障碍操作 | PASS | `WorkspaceTimeline` 提供前 1 秒/后 1 秒/上一帧/下一帧 `CustomAccessibilityAction` 并带窗口 `stateDescription` |
| 进度/错误可感知 | PASS | 渲染/批量/AI 进度、失败原因与重试按钮均有文本语义；本轮修复导出错误在面板关闭后不可见、Unknown 阻断提示 |
| 48dp 触控目标 | PASS（核心操作） | 主按钮 52dp/紧凑按钮扩展 48dp；面板入口 ≥48dp、弹出层主要操作可达；Checkbox/IconButton 使用 Material 默认最小触控区 |

## 2. 真机系统交互

设备：HUAWEI NOH-AN00，Android 12（API 31）。测试前原设置：`font_scale=1.0`、系统深色 `no`（应用内深色偏好保持原样）、自动旋转 `accelerometer_rotation=1`、导航模式 `100`、无障碍服务未启用。

| 项 | 操作与结果 | 截图 |
|---|---|---|
| 首页与设置页真机显示 | 打开 Debug 应用首页与设置页，菜单层级与底部导航无遮挡 | `device-NOH-AN00-portrait-dark-font1-home.png`、`device-NOH-AN00-portrait-dark-font1-settings.png` |
| 软键盘弹出 | 创作 → 开始创作 → 聚焦直播链接输入框，弹出输入法；弹层自动上移，标题、说明、输入框、粘贴、进入编辑器、导入本地视频全部高于键盘可见，无遮挡 | `device-NOH-AN00-portrait-dark-font1-import-keyboard.png` |
| 横屏 | 临时固定横屏 844×390 dp：底部导航自动转为左侧导航栏，首页内容与操作完整显示 | `device-NOH-AN00-landscape-dark-font1-home.png` |
| 字体 2.0 | 临时系统字体 2.0：横屏首页文本放大且不截断，可操作；字体矩阵由 Compose 测试在 360/390/844 尺寸上覆盖 | `device-NOH-AN00-landscape-dark-font2-home.png`、`screenshots/*font2*.png` |
| 系统返回手势/按键 | 真机返回按键退出导入弹层、返回首页正常；`EditorWorkspaceScreen`/`FullscreenEditorPreview` 返回层级由 `BackHandler` 与真机测试覆盖 | — |
| 屏幕朗读（华为屏幕朗读，TalkBack 类） | 临时启用 `com.bjbyhd.screenreader_huawei/.ScreenReaderService`，重启应用后服务成功绑定，首页出现屏幕朗读提示与首焦点高亮；随后删除无障碍服务设置并恢复 `accessibility_enabled=0`，确认 `Bound services` 为空 | `device-NOH-AN00-portrait-dark-font1-screenreader-focus.png`、`...-focus-2.png` |
| 屏幕旋转与设置恢复 | 测试后恢复 `font_scale=1.0`、`accelerometer_rotation=1`、`user_rotation=0`，`mCurrentRotation=ROTATION_0` | — |

## 3. 未完成/限制

- **TalkBack/屏幕朗读语音内容与完整焦点顺序人工听审：NOT TESTED**。本轮确认了屏幕朗读服务可绑定、应用不崩溃且出现焦点高亮，但无法由自动化听审语音播报内容、朗读语言和双指滑动逐项顺序；发布前需人工逐页走查：
  - 预期顺序：返回 → 项目 → 规格 → 导出 → 预览 → 播控 → 时间尺 → 面板 → 导航；
  - 片段项应朗读片段名/来源/区间/序号/是否选中；
  - 时间尺提供前 1 秒/后 1 秒/逐帧操作。
- 软键盘真机验证使用导入弹层；片段编辑弹层的时间输入/保存/取消在 2.0 字体下由 Compose 测试（`Ue100eUiEvidenceTest`、`ClipsPanelWorkflowTest`）验证可达，未在真机实际弹出键盘截图。
- 未验证的其他机型/系统版本见 `remaining-issues.md`。
