# 测试矩阵与结果（Issue #177）

## 1. 设备/API 矩阵

| 环境 | 设备 | 系统 / API | 分辨率 | 密度 | 方向 | 主题 | 字体 | IME 状态 | 测试 | 结果 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| A | `UE10_API28`（`DEVICE-API28-01`） | Android 9 / API 28，非 edge-to-edge 旧版本兼容（测试宿主 adjustResize + 生产同款 edge-to-edge 配置） | 1080×2340 | 420 dpi | 竖屏 + 横屏旋转 | 深/浅 | 1.0 / 1.3 / 2.0 | 真实系统软键盘 | `EditorImeLayoutTest` 11 项 | **PASS 11/11** |
| B | NOH-AN00（`DEVICE-API31-01`） | Android 12 / API 31，真机 | 1344×2772（约 384dp） | 560 dpi | 竖屏 + 横屏旋转 | 深/浅 | 1.0 / 2.0 | 真实系统软键盘（百度输入法） | `EditorImeLayoutTest` | **PASS 10/10**（新增 1.3 单项见下） |
| C | `P4_API35`（`DEVICE-API35-01`） | Android 15 / API 35，edge-to-edge 模拟器 | 1080×2400 | 420 dpi | 竖屏 + 横屏旋转 | 深/浅 | 1.0 / 2.0 | 真实系统软键盘（Gboard） | `EditorImeLayoutTest` | **PASS 10/10**（新增 1.3 单项见下） |
| D | `UE10_API36`（`DEVICE-API36-01`） | Android 16 / API 36，edge-to-edge 模拟器，`-feature -Vulkan` | 1080×2340 | 420 dpi | 竖屏 + 横屏旋转 | 深/浅 | 1.0 / 1.3 / 2.0 | 真实系统软键盘（Gboard） | `EditorImeLayoutTest` 11 项 | **PASS 11/11**（见 evidence） |

说明：
- API 35 在独立 `P4_API35` 模拟器实际执行，未由 API 36 结果推断；API 35 未做真机验证（NOT TESTED）。
- API 28 原 AVD 配置 `hw.keyboard=yes`，`show_ime_with_hard_keyboard=1`；为验证真实软件键盘，验收期间临时将 `UE10_API28` 的 `hw.keyboard` 调整为 `no`（备份原配置）并同步调整输入法设置；验收后已恢复原 AVD 配置（`hw.keyboard=yes`）与系统设置（`show_ime_with_hard_keyboard=1`）。最终 API 28 测试在上述恢复后配置的软件键盘环境下通过 11/11。
- 所有核心断言均在 `WindowInsets.ime > 0` 且真实软键盘显示的窗口内执行；`waitForImeVisible` 超时会导致测试明确失败，不会记录为通过。

## 2. 显示矩阵

| 配置 | 验证方式 | API 28 | API 31 真机 | API 35 | API 36 |
| --- | --- | --- | --- | --- | --- |
| 1080×2340 @420dpi | 设备实际分辨率运行完整 `EditorImeLayoutTest` | PASS | — | — | PASS |
| 1080×2400 @420dpi | API 35 实际分辨率 | — | — | PASS | — |
| 1344×2772 @560dpi（约 384dp） | API 31 真机 | — | PASS | — | — |
| 360×740 dp | API 36 `wm size 945x1942` 临时切换 + 4 个核心测试 | — | — | — | PASS 4/4 |
| 390×844 dp | API 36 `wm size 1024x2216` 临时切换 + 4 个核心测试 | — | — | — | PASS 4/4 |
| 横屏（2340×1080 / 2400×1080） | `landscapeImeDoesNotCollapseEditor` 实际旋转 + 真实软键盘 | PASS | PASS | PASS | PASS |
| 浅色主题 | `dismissImeRestoresPreviewAndPanelHeight` / `largeFontImeKeepsFocusedFieldReachable` / `mediumFont...` / `landscape...` 使用浅色 | PASS | PASS | PASS | PASS |
| 深色主题 | 其余测试与截图使用深色 | PASS | PASS | PASS | PASS |
| 字体比例 1.0 | 默认完整测试 | PASS | PASS | PASS | PASS |
| 字体比例 1.3 | `mediumFontImeKeepsFocusedFieldReachable` | PASS | PASS（单项） | PASS（单项） | PASS（单项） |
| 字体比例 2.0 | `largeFontImeKeepsFocusedFieldReachable`（360dp 窄宽 + 浅色） | PASS | PASS | PASS | PASS |

## 3. 自动化测试列表（`EditorImeLayoutTest`，11 项）

| 方法 | 验证重点 | 结果 |
| --- | --- | --- |
| `imeVisibleKeepsParameterPanelUsable` | IME 可见时面板高度 > 0、输入框非零可视、底部面板栏不遮挡 | PASS |
| `timingInputRemainsVisibleWhileTyping` | 输入 `-1.25` 时保持焦点/可见/值更新 | PASS |
| `invalidOffsetRemainsVisibleWithKeyboard` | `1..` 错误态、错误提示可见、改 `2.5` 解除 | PASS |
| `dismissImeRestoresPreviewAndPanelHeight` | 收起键盘后预览/时间轴/面板高度精确恢复，值/焦点/错误保持 | PASS |
| `panelSwitchPreservesTimingInputAndFocus` | 键盘可见时通过底部面板栏切面板，返回后焦点恢复、IME 重新出现、值保持 | PASS |
| `fullscreenRoundTripPreservesInputState` | 全屏往返后输入/焦点/错误态/播放位置保持，IME 可重新出现 | PASS |
| `largeFontImeKeepsFocusedFieldReachable` | 360dp + 浅色 + 字体 2.0 下输入框与面板可用 | PASS |
| `mediumFontImeKeepsFocusedFieldReachable` | 390dp + 浅色 + 字体 1.3 + 错误提示可见 | PASS |
| `landscapeImeDoesNotCollapseEditor` | 实际横屏 + 大键盘不塌缩，输入框可编辑 | PASS |
| `repeatedImeTransitionsKeepSinglePlayer` | 3 次 IME 往返（含面板切换焦点恢复）仅 1 次播放器加载，时间位置保持 | PASS |
| `customResolutionFieldRemainsVisibleWhileTyping` | 输出规格浮层自定义分辨率输入在 IME 下可见可编辑 | PASS |

## 4. API 36 关键输入流程重复 10 次

方法：`EditorImeLayoutTest#invalidOffsetRemainsVisibleWithKeyboard`，独立进程执行 10 轮（原始记录 [evidence/api36-key-flow-repeat10.txt](evidence/api36-key-flow-repeat10.txt)）：

- 10/10 PASS，0 次失焦、0 次布局塌缩，单轮 6–9s。

## 5. 原始缺陷前后截图

- 修复前（API 36，1080×2340，竖屏，字体 1.0，深色，IME 可见）：见 `screenshots/before/`（`*-ime-visible.png`、`*-ime-typed-error.png`、`*-ime-dismissed.png`）
- 修复后（同环境）：见 `screenshots/after/`（同名 `fixed-*`）
- 截图以命名包含 API Level、屏幕尺寸、方向、字体比例、主题、IME 状态；不含用户素材与隐私信息。
