# Issue #171 剩余问题与未验证事项

## 1. 新发现的生产缺陷（未在本 PR 修复）

### NEW-01：API 35/36 edge-to-edge 竖屏弹出软键盘时，统一工作台参数面板高度塌缩为 0

- 严重级别：P2（新系统版本竖屏输入场景，输入框不可见；收起键盘后可恢复）
- 发现环境：`UE10_API36`（Android 16 / API 36，1080×2340 @420dpi，edge-to-edge），zh-CN
- 复现步骤（使用生产组件 `EditorWorkspaceScreen`，测试夹具与生产同一布局代码）：
  1. 进入统一编辑工作台剪辑面板，切换到「时间同步」二级 Tab；
  2. 点击「时间偏移（秒）」输入框并触发文本输入，使系统软键盘弹出；
  3. 观察 `WindowInsets.ime` 与 `editor-parameters` 语义节点边界。
- 证据（完整日志见 [evidence/probe-api36-ime-layout.txt](evidence/probe-api36-ime-layout.txt)）：
  - 软键盘显示时 `imeBottomPx = 883`（1080×2340 @420dpi，约 336dp）；
  - 内容区 `BoxWithConstraints(...imePadding())` 可用高度被压缩后，竖屏固定高度的预览（607px）、播控条、时间轴等已占满剩余高度，带 `weight(1f)` 的参数面板 `editor-parameters` 尺寸变为 `1080 x 0`；
  - 面板内「时间设置」、输入框的 `boundsInRoot` 均为 `[0,0,0,0]`；底部面板栏位于 `y=2116..2277`，被键盘区域遮挡；
  - 收起软键盘（`WindowInsetsControllerCompat.hide(ime)`）后，IME inset 归 0，面板恢复 `1080 x 860`，输入框重新可见且焦点保持。
- 根因分析：
  - `EditorWorkspaceScreen.kt` 中 `BoxWithConstraints(Modifier.fillMaxSize().padding(insets).imePadding())` 在竖屏下按固定 `previewLimit`（默认 240dp）和播控/时间轴高度布局；`imePadding()` 压缩可用高度时没有同步收缩或隐藏预览区，导致权重面板分配高度为 0。
  - `EditorWorkspaceScreen` 的 `Scaffold.bottomBar`（`EditorPanelBar`）未处理 IME inset，键盘弹出时被系统 IME 覆盖。
- 影响范围：Android 15/16 edge-to-edge 为主的竖屏设备，在剪辑面板输入框（时间偏移、时长等）输入时出现。API 28 模拟器与 NOH-AN00（Android 12 非 edge-to-edge；自动化测试环境未弹出软键盘）未触发。
- 建议：另建产品 Issue，评估在 IME 可见或可用高度不足时收缩/隐藏预览与时间轴（或调整面板最小高度与滚动策略），并为 `bottomBar` 增加 IME inset 处理；需走 UI 设计评审，不在 Issue #171（P3 测试夹具）范围内修改。
- 本次测试处理：测试夹具显式等待并收起软键盘后再做可见性/滚动断言，验证状态、焦点与可编辑性；不通过降低断言掩盖该布局行为。

## 2. 其他测试静态扫描记录（未修改）

按 Issue 第十一节扫描 `app/src/androidTest/` 下列文件：

| 文件 | 发现 | 处理 |
| --- | --- | --- |
| `UnifiedWorkspaceTest` | 目标方法：二级 Tab 嵌套滚动、IME 驱动面板塌缩/焦点恢复竞争 | 已修复 |
| `D3ReviewFix390DpUiTest` | 目标方法：`LazyColumn` 未组合条目直接 `performScrollTo`；跨配置滚动位置未重置；系统「取消」文案硬编码 | 已修复（`取消` 改用 `Context.getString(android.R.string.cancel)`） |
| `UnifiedPlaybackTimelineTest` | `performScrollTo()` 均作用于参数面板单一纵向滚动容器或对话框；时间轴 `performTouchInput { click(Offset(...)) }` 为目标节点内部相对比例，非固定屏幕坐标 | 未复现失败，未修改 |
| `ClipsPanelWorkflowTest` | `performScrollTo()` 均作用于参数面板/对话框单一滚动容器 | 未复现失败，未修改 |
| `AiPanelWorkflowTest` | `performScrollTo()` 均作用于参数面板单一滚动容器 | 未复现失败，未修改 |
| `ProjectExportUiTest` | `performScrollTo()` 作用于导出弹层纵向滚动容器；`export.batch.scrim` 的 `click(Offset(8f, 8f))` 为节点内相对坐标，用于点击遮罩角落 | 未复现失败，未修改 |
| `ExportHistoryScreenTest` | 第 49–50 行对 `LazyColumn` 条目使用 `performScrollTo()`，属于同类潜在假设；当前仅 2 条作品、默认字体，条目已被组合，在 API 28/36 能通过。另有 `onAllNodesWithContentDescription("作品操作")[1]` 依赖节点顺序 | 记录为潜在风险，未修改（避免扩大 PR 范围） |
| `TaskCenterScreenTest` | 懒加载/滚动均使用 `performScrollToNode`，`assertExists` 用于已组合的详情项 | 未发现同类问题 |
| `RenderTaskScreenTest` | 以 `assertExists` 验证对话框与文案，无懒加载滚动假设 | 未发现同类问题 |
| 其他测试文件 | `WorkspaceColorDialogTest`、`D3AccessibilityReviewTest`、`ImportScreenTest`、`EditorWorkspaceScreenTest`、`CustomTemplateEditorScreenTest` 仍使用硬编码中文系统文案「取消」（生产使用 `android.R.string.cancel`） | 记录为区域设置风险，未修改 |

## 3. 语言环境说明

- 应用 `values/` 字符串仅有中文默认资源；大量既有 Compose 测试依赖中文界面文案。因此本仓库的 androidTest 仍要求在 **zh-CN** 区域设置下运行（模拟器 `UE10_API28` / `UE10_API36` 已为 zh-CN；NOH-AN00 为 zh-Hans-US）。
- 本次修改涉及的断言优先使用稳定 `testTag` 与运行期 `Context.getString(...)`（如 `clips-time-settings` 文案、全屏/返回/作品操作 contentDescription、`android.R.string.cancel`）。
- 未为了让测试通过而修改任何设备的系统语言或区域设置。

## 4. 环境限制与未验证事项

| 项目 | 状态 | 说明 |
| --- | --- | --- |
| OPPO PGFM10 真机 | NOT TESTED | 当前环境未连接该设备；Issue #171 要求的 API 31 真机由 NOH-AN00 覆盖 |
| API 28 模拟器编解码器 | BLOCKED（非本 Issue 范围） | `UE10_API28` 已知 `Failed to find matching codec c2.android.avc.encoder, error 0x80000000`，导出/解码类用例在该镜像 BLOCKED；本 Issue 的 Compose 用例不依赖编解码器 |
| API 36 Vulkan | 已规避 | 无 `-feature -Vulkan` 时模拟器可能异常退出；本次统一使用 `-feature -Vulkan -no-window` 启动并稳定完成测试 |
| 真实付费 AI 服务 | NOT TESTED / 授权范围外 | 本次仅运行离线 Compose 夹具，未调用真实 AI 服务 |
| 软键盘实际弹出差异 | 已记录 | API 28 模拟器与 NOH-AN00 在自动化夹具中未弹出软键盘（`imeBottomPx=0`）；API 36 模拟器会弹出（`imeBottomPx=883`），因此 NEW-01 仅在该环境直接复现 |
| 截图证据 | 未提供 | 失败证据为 instrumented 输出、语义树节点边界与 WindowInsets 探针日志；如需截图可在真机/带窗口模拟器补充 |
