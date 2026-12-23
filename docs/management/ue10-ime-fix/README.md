# UE-10 IME 布局修复：软键盘弹出后统一工作台参数面板塌缩

- Issue：[#177](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/177)
- 关联：[#100](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/100)、[#108](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/108)、[#171](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/171)
- 分支：`fix/editor-ime-viewport-collapse`
- 范围：统一工作台生产布局修复、IME 自动化回归测试与验收证据；不修改签名配置、依赖、AI 服务与导出引擎

## 1. 修复摘要

修复 Android 15/16 edge-to-edge 竖屏软键盘弹出后参数面板高度塌缩为 0、输入框不可见的问题，并兼容 Android 9 非 edge-to-edge / adjustResize 与横屏大键盘场景：

| 场景 | 修复前 | 修复后 |
| --- | --- | --- |
| API 36 竖屏（1080×2340@420，IME 883px） | `editor-parameters` 高度 0，输入框/标题 bounds 全 0，底部面板栏被键盘遮挡 | 预览从 607px 压缩到 380px，参数面板 1080×451px，输入框可见可编辑且错误提示可见，底部面板栏位于键盘上方 (y=1457) |
| API 36 横屏（IME 686px） | 内容区仅剩约 20px，面板高度 0 | 进入紧凑编辑模式，折叠顶栏/面板栏/拖动手柄与预览，参数面板保持可用高度，输入框可滚动可见 |
| API 28（非 edge-to-edge / adjustResize） | 窗口被键盘压缩后面板/输入框布局不稳定 | 按实际测量高度自适应压缩预览，面板与输入框保持可用 |
| 收起键盘 | — | 预览 607px、时间轴 184px、参数面板 860px 恢复，输入值/焦点/播放位置保持 |

## 2. 修改文件

- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorWorkspaceScreen.kt`：
  - 将 `imePadding()` 提升到 `Scaffold` 根布局，底部面板栏与顶栏位于键盘上方；IME 可见时不再重复叠加导航栏 padding；
  - 基于实际测量高度与 IME inset 计算 `compactEditing` / `compactImeChrome`，按预算压缩预览、隐藏时间轴/播控、保留参数面板最小可编辑高度；
  - 极小高度下临时折叠顶栏、底部面板栏与 `PanelHandle`，把高度让给当前编辑项；
  - 预览始终保留在组合中（高度可降至 0），时间轴通过高度参数保持组合，避免键盘切换导致播放器重建或时间轴状态丢失。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/WorkspaceTimeline.kt`：新增可选高度参数（默认 70dp），IME 紧凑模式下以 0 高度保留组合状态。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/ImeFocusSupport.kt`（新增）：`rememberImeAwareBringIntoView`，在输入框聚焦或 IME 可见状态变化后下一帧请求 `BringIntoView`，保持当前输入项与错误提示可见。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/CommentTextControls.kt`：`TimingField` 接入焦点感知自动滚动（时间偏移、时长共用）。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/OutputSpecOverlay.kt`：自定义分辨率输入行接入焦点感知自动滚动。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/ClipsEditorSection.kt`：片段编辑弹层的标题/开始/结束时间输入接入焦点感知自动滚动。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/ExportRangeControls.kt`：起止时间 EndpointDialog 输入接入焦点感知自动滚动。
- `app/src/debug/AndroidManifest.xml`：仅 debug 构建为 Compose 测试宿主 `ComponentActivity` 声明 `adjustResize`，与生产 `MainActivity` 一致，便于 API 28 非 edge-to-edge 验收；不进入 release 包。
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorImeLayoutTest.kt`（新增）：11 个真实软键盘可见期间的自动化测试。
- `docs/management/ue10-ime-fix/`（新增）：本目录验收资料。

## 3. 文档索引

- [root-cause.md](root-cause.md)：实际生产复现、布局测量数据与根因分析
- [layout-design.md](layout-design.md)：自适应布局设计与设计稿对照
- [test-matrix.md](test-matrix.md)：API 28 / 31 / 35 / 36、尺寸、方向、主题、字体矩阵
- [regression-report.md](regression-report.md)：完整回归、构建、单测与 Lint 结果
- [remaining-issues.md](remaining-issues.md)：剩余限制与未验证项
- [screenshots/before/](screenshots/before/)、[screenshots/after/](screenshots/after/)：API 36 修复前后截图
- [evidence/](evidence/)：布局测量、重复测试与回归日志

## 4. 结论

API 36 原始缺陷已复现并修复；API 28、API 31 真机、API 35、API 36 的 `EditorImeLayoutTest` 全部通过（API 28/36 11/11；API 31/35 完整 10/10 + 字体 1.3 单项 1/1），API 36 关键输入流程重复 10 次 10/10 通过；9 个关联回归测试类在 API 31 真机 89/89 通过，API 36/28 除依赖 #171（PR #176 未合并）及 API 28 MediaStore 权限的既有失败外均通过（详见 regression-report）。无生产签名/依赖/发布配置变更。建议 Code Review 通过后合并，并关闭 #177；对 #171 无回归影响。
