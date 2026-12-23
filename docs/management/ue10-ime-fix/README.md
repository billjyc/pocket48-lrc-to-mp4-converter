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
  - 将 `imePadding()` 提升到 `Scaffold` 根布局，底部面板栏与顶栏位于键盘上方；底部面板栏始终保留 `navigationBarsPadding()`，避免 IME 收起时视口高度瞬变导致滚动位置被提前 clamp；
  - 基于实际测量高度与 IME inset 计算 `compactEditing` / `compactImeChrome`，按预算压缩预览、隐藏时间轴/播控、保留参数面板最小可编辑高度；
  - 极小高度下临时折叠顶栏、底部面板栏与 `PanelHandle`，把高度让给当前编辑项；
  - 预览始终保留在组合中（高度可降至 0），时间轴通过高度参数保持组合，避免键盘切换导致播放器重建或时间轴状态丢失。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/WorkspaceTimeline.kt`：新增可选高度参数（默认 70dp），IME 紧凑模式下以 0 高度保留组合状态。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/ImeFocusSupport.kt`（新增）：`rememberImeAwareBringIntoView`，仅在输入框首次/重新聚焦或 IME 刚弹出后的下一帧请求 `BringIntoView`，保持当前输入项与错误提示可见；IME 收起恢复布局时不追加滚动，避免滚动跳跃。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/CommentTextControls.kt`：`TimingField` 接入焦点感知自动滚动（时间偏移、时长共用）。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/OutputSpecOverlay.kt`：自定义分辨率输入行接入焦点感知自动滚动。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/ClipsEditorSection.kt`：片段编辑弹层的标题/开始/结束时间输入接入焦点感知自动滚动。
- `app/src/main/java/com/pockt48/lrc_to_cc_video/ui/editor/ExportRangeControls.kt`：起止时间 EndpointDialog 输入接入焦点感知自动滚动。
- `app/src/debug/AndroidManifest.xml`：仅 debug 构建为 Compose 测试宿主 `ComponentActivity` 声明 `adjustResize`，与生产 `MainActivity` 一致，便于 API 28 非 edge-to-edge 验收；不进入 release 包。
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/editor/EditorImeLayoutTest.kt`（新增）：13 个真实软键盘可见期间的自动化测试（含 2 个滚动位置恢复测试）。
- `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/ui/taskcenter/TaskCenterScreenTest.kt`：API <=28 测试级存储权限规则（UiAutomation 授予 READ/WRITE，不依赖人工操作）。
- `app/src/debug/AndroidManifest.xml`（仅 debug）：为 API 28 MediaStore 测试补充 `READ_EXTERNAL_STORAGE maxSdkVersion=28`；不进入 release。
- `docs/management/ue10-ime-fix/`（新增）：本目录验收资料。

## 3. 文档索引

- [root-cause.md](root-cause.md)：实际生产复现、布局测量数据与根因分析
- [layout-design.md](layout-design.md)：自适应布局设计与设计稿对照
- [test-matrix.md](test-matrix.md)：API 28 / 31 / 35 / 36、尺寸、方向、主题、字体矩阵
- [regression-report.md](regression-report.md)：完整回归、构建、单测与 Lint 结果
- [remaining-issues.md](remaining-issues.md)：剩余限制与未验证项
- [review-fixes-round2.md](review-fixes-round2.md)：同步 main、滚动位置恢复与 API 28 MediaStore 权限整改记录
- [screenshots/before/](screenshots/before/)、[screenshots/after/](screenshots/after/)：API 36 修复前后截图
- [evidence/](evidence/)：布局测量、重复测试与回归日志

## 4. 结论

API 36 原始缺陷已复现并修复；同步最新 main（含 PR #176）后，API 28、API 31 真机、API 35、API 36 的 `EditorImeLayoutTest` 各 13/13 通过，10 类完整回归各 `OK (102 tests)` 通过；滚动恢复专项在 API 28/35/36 均通过，API 36 独立重复 10/10 通过；API 28 全新安装 MediaStore 目标测试 5/5、完整 `TaskCenterScreenTest` 9/9 通过；#176 合并后 API 36 D3 gallery 5/5、API 28 UnifiedWorkspace timing 5/5 通过。无生产签名/依赖/发布配置变更，Release Manifest 权限未新增。建议 Code Review 通过后合并，并关闭 #177。
