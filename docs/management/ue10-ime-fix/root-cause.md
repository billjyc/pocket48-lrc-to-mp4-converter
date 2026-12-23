# 根因分析

## 1. 复现环境与实际结果（修复前）

- 设备：`UE10_API36`（Android 16 / API 36，arm64，1080×2340 @420dpi，edge-to-edge，zh-CN，竖屏，字体 1.0，深色）
- 路径：统一编辑工作台 → 剪辑面板 → 时间同步 → 点击时间偏移输入框 → 弹出软键盘并输入 `1..`
- 生产组件 `EditorWorkspaceScreen` 探针测量（完整日志见 [evidence/baseline-api36-measurements.txt](evidence/baseline-api36-measurements.txt)）：

| 指标 | 修复前（IME 可见） | 修复前（键盘收起） |
| --- | --- | --- |
| `WindowInsets.ime.bottom` | 883px | 0 |
| 根布局 | 1080×2340 | 1080×2340 |
| 预览 `workspace.preview` | 1080×607 @ y=213 | 1080×607 |
| 时间轴 `workspace.timeline` | 1080×184 @ y=946 | 1080×184 |
| 底部面板栏 `editor-tool-bar` | y=2116..2277（被键盘遮挡） | y=2116..2277 |
| 参数面板 `editor-parameters` | **1080×0**（pos y=1233） | 1080×860 |
| 「时间设置」标题 | `boundsInRoot=[0,0,0,0]` | 可滚动显示 |
| 输入框 `clip.offset.input` | `boundsInRoot=[0,0,0,0]` | 可见且焦点保持 |

修复前截图：[screenshots/before/baseline-api36-1080x2340-portrait-1.0-dark-ime-ime-typed-error.png](screenshots/before/baseline-api36-1080x2340-portrait-1.0-dark-ime-ime-typed-error.png)

## 2. 根因

1. **固定高度子项占满 IME 压缩后的可用高度**：
   - `EditorWorkspaceScreen` 原实现把 `.imePadding()` 放在内容区 `BoxWithConstraints` 上，`Scaffold` 的顶栏与底部面板栏不使用 IME inset。
   - 竖屏 411dp 宽下预览固定上限 240dp（实际 16:9 约 231dp，607px），加播控条 48dp、时间轴 70dp 与顶/底栏后，软键盘弹出（883px ≈ 336dp）时 `imePadding()` 把内容区压到约 388dp；固定高度子项已超过预算，`weight(1f)` 的 `panelSurface` 仅得到约 40dp，而 `PanelHandle` 最小 48dp（126px）又占满该空间，导致 `editor-parameters` 高度为 0。
   - 结果：面板内标题、输入框、错误提示全部被裁剪；但输入框仍持有焦点，继续输入会落在不可见区域。

2. **横屏大键盘下剩余高度更小**：
   - `UE10_API36` 横屏 1080×1080? 实际 2340×1080 下软键盘 IME 高度 686px，键盘上方仅约 394px（150dp）；顶栏约 81dp + 底部面板栏约 61dp 后内容区只剩约 20px，面板必然为 0。
   - 修复前横屏探针：`panel size=983x0`，`input boundsInRoot=[0,0,0,0]`。

3. **非 edge-to-edge（API 28 / adjustResize）模式**：
   - 系统通过缩小窗口高度处理键盘；若测试宿主或页面只依赖 IME inset，则可能拿不到 inset 或重复计算。
   - 因此布局必须同时响应**实际测量到的高度约束**，不能只依赖 `imeVisible` 布尔值。

4. **焦点恢复与滚动竞争**：
   - 面板切换/全屏返回后输入框焦点恢复，随后系统弹出键盘并压缩布局；如果当前输入项位置未在下一帧重新滚入视口，仍可能被键盘或面板边界裁剪。
   - 修复前自动化用例只能通过主动收起键盘回避竞争，未解决真实输入中的可见性问题。

## 3. 修复后测量（API 36 竖屏，真实软键盘可见）

探针日志见 [evidence/fixed-api36-measurements.txt](evidence/fixed-api36-measurements.txt)：

| 指标 | 修复后（IME 可见） | 修复后（键盘收起） |
| --- | --- | --- |
| `WindowInsets.ime.bottom` | 883px | 0 |
| 预览 `workspace.preview` | 1080×380 @ y=213（压缩） | 1080×607（恢复） |
| 时间轴 `workspace.timeline` | 0 高度（保持组合） | 1080×184（恢复） |
| 底部面板栏 `editor-tool-bar` | y=1296..1457（紧贴键盘上方） | y=2116..2277（恢复） |
| 参数面板 `editor-parameters` | **1080×451** @ y=845 | 1080×860（恢复） |
| 输入框 `clip.offset.input` | `bounds=42,1029..1038,1254`（可见且未被键盘遮挡） | `bounds=42,1440..1038,1665`（可见） |
| 错误提示 | 与输入框同屏可见，`1..` 保留，错误文案显示 | 焦点/值/错误态保持 |

修复后截图：
- [screenshots/after/fixed-api36-1080x2340-portrait-1.0-dark-ime-ime-visible.png](screenshots/after/fixed-api36-1080x2340-portrait-1.0-dark-ime-ime-visible.png)
- [screenshots/after/fixed-api36-1080x2340-portrait-1.0-dark-ime-ime-typed-error.png](screenshots/after/fixed-api36-1080x2340-portrait-1.0-dark-ime-ime-typed-error.png)
- [screenshots/after/fixed-api36-1080x2340-portrait-1.0-dark-ime-ime-dismissed.png](screenshots/after/fixed-api36-1080x2340-portrait-1.0-dark-ime-ime-dismissed.png)

## 4. 生产复现说明

- 探针使用生产 `EditorWorkspaceScreen` 与生产主题、真实系统软键盘（`UiAutomation.takeScreenshot` 截图），未使用 mock 键盘。
- 修复前使用与 `origin/main`（`afbd5cd`）一致的基线代码构建；修复后使用本分支代码，在同一模拟器、同一测试数据与同一操作路径下对比。
