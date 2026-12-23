# 测试矩阵与结果（Issue #177，第二轮整改后）

## 1. 设备/API 矩阵

| 环境 | 设备 | 系统 / API | 分辨率 | 方向 | 主题 | 字体 | IME | 测试 | 结果 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| A | `UE10_API28`（`DEVICE-API28-01`） | Android 9 / API 28 | 1080×2340 | 竖屏 + 横屏旋转 | 深/浅 | 1.0 / 1.3 / 2.0 | 真实系统软键盘 | `EditorImeLayoutTest` 13 项 + 10 类回归 102 项 | **PASS 13/13；102/102** |
| B | NOH-AN00（`DEVICE-API31-01`） | Android 12 / API 31 真机 | 1344×2772（约 384dp） | 竖屏 + 横屏旋转 | 深/浅 | 1.0 / 1.3 / 2.0 | 真实系统软键盘 | `EditorImeLayoutTest` 13 项 + 10 类回归 102 项 | **PASS 13/13；102/102** |
| C | `P4_API35` | Android 15 / API 35 | 1080×2400 | 竖屏 + 横屏旋转 | 深/浅 | 1.0 / 2.0 | 真实系统软键盘 | `EditorImeLayoutTest` 13 项 + 10 类回归 102 项 | **PASS 13/13；102/102** |
| D | `UE10_API36` | Android 16 / API 36，`-feature -Vulkan` | 1080×2340 | 竖屏 + 横屏旋转 | 深/浅 | 1.0 / 1.3 / 2.0 | 真实系统软键盘 | `EditorImeLayoutTest` 13 项 + 10 类回归 102 项 | **PASS 13/13；102/102** |

## 2. 关键专项验证

| 验证项 | 结果 | 证据 |
| --- | --- | --- |
| #176 合并后 API 36 `D3ReviewFix390DpUiTest#galleryReachable...` ×5 | PASS 5/5 | [evidence/d3-gallery-api36-repeat5.txt](evidence/d3-gallery-api36-repeat5.txt) |
| #176 合并后 API 28 `UnifiedWorkspaceTest#temporaryTiming...` ×5 | PASS 5/5 | [evidence/unified-workspace-api28-repeat5.txt](evidence/unified-workspace-api28-repeat5.txt) |
| API 36 滚动恢复测试 ×10 | PASS 10/10 | [evidence/api36-scroll-restore-repeat10.txt](evidence/api36-scroll-restore-repeat10.txt) |
| API 28 MediaStore 目标测试（全新安装）×5 | PASS 5/5 | [evidence/taskcenter-api28-repeat5.txt](evidence/taskcenter-api28-repeat5.txt) |
| API 28 完整 `TaskCenterScreenTest` | PASS 9/9 | [evidence/taskcenter-api28-full.txt](evidence/taskcenter-api28-full.txt) |
| 滚动恢复实测（API 28/35/36，字体 1.0/2.0） | PASS | [evidence/scroll-restoration-data-api28.txt](evidence/scroll-restoration-data-api28.txt)、[api35](evidence/scroll-restoration-data-api35.txt)、[api36](evidence/scroll-restoration-data-api36.txt) |

## 3. `EditorImeLayoutTest` 13 项

原有 11 项 + 新增 `dismissImePreservesParameterPanelScrollPosition`（字体 1.0）与 `dismissImePreservesParameterPanelScrollPositionAtLargeFont`（字体 2.0、360dp 宽）。

滚动恢复覆盖：主动滚动至非零位置、IME 实际弹出（`WindowInsets.ime > 0`）、非法值 `1..` 与错误提示可见、收起后位置保持且无重置/跳跃、输入值/焦点/错误态保持、改 `2.5` 解除错误、连续 2 次通过面板切换触发焦点恢复的 IME 往返。
