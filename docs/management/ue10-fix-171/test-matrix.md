# Issue #171 跨 Android 版本测试矩阵

## 1. 设备矩阵

| 环境 | 名称 | 匿名设备标识 | 系统 / API | 架构 | 分辨率 | DPI | 可用宽度 | 边到边 | 语言 | 字体比例 | 主题 | 启动/状态 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| A | `UE10_API28` | `DEVICE-API28-01` | Android 9 / API 28 | arm64 | 1080×2340 | 420 | 411dp | 否（root 高 2151px） | zh-CN | 1.0 | 用例夹具覆盖深色；作品库覆盖浅/深色 | headless 模拟器，`-no-window -no-audio -no-boot-anim -no-snapshot-save` |
| B | `UE10_API36` | `DEVICE-API36-01` | Android 16 / API 36 | arm64 | 1080×2340 | 420 | 411dp | 是（root 高 2340px） | zh-CN | 1.0 | 用例夹具覆盖深色；作品库覆盖浅/深色 | headless 模拟器，同上并加 `-feature -Vulkan` |
| C | NOH-AN00 | `DEVICE-API31-01` | Android 12 / API 31 | arm64 | 1344×2772 | 560 | 384dp | 否 | zh-Hans-US | 1.0 | 用例夹具覆盖深色；作品库覆盖浅/深色 | 真机，未清除用户数据、未卸载正式包 |

与 Issue 指定的环境 A/B/C 一致；未发现额外命名差异（模拟器名称即为 `UE10_API28`、`UE10_API36`）。提交到仓库的日志、摘要与报告仅记录匿名标识；命令示例中的 `<APIxx_DEVICE_SERIAL>` 为真实 adb 序列号占位，不写入仓库。

## 2. 专项稳定性矩阵（每个测试方法独立重复）

| 环境 | 测试方法 | 目标轮次 | 实际轮次 | 结果 |
| --- | --- | --- | --- | --- |
| API 28 | `UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen` | 10 | 10 | PASS 10 / FAIL 0 |
| API 28 | `D3ReviewFix390DpUiTest#galleryReachableAt390DpAllFontScalesAndThemes` | 10 | 10 | PASS 10 / FAIL 0 |
| API 36 | `UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen` | 10 | 10 | PASS 10 / FAIL 0 |
| API 36 | `D3ReviewFix390DpUiTest#galleryReachableAt390DpAllFontScalesAndThemes` | 10 | 10 | PASS 10 / FAIL 0 |
| API 31 真机 | `UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen` | 5 | 5 | PASS 5 / FAIL 0 |
| API 31 真机 | `D3ReviewFix390DpUiTest#galleryReachableAt390DpAllFontScalesAndThemes` | 5 | 5 | PASS 5 / FAIL 0 |
| 合计 | — | 50 | 50 | PASS 50 / FAIL 0（100%） |

## 3. 完整测试类回归矩阵

| 环境 | 测试类 | 用例数 | 结果 |
| --- | --- | --- | --- |
| API 28 | `UnifiedWorkspaceTest` | 7 | PASS |
| API 28 | `D3ReviewFix390DpUiTest` | 11 | PASS |
| API 28 | `ExportHistoryScreenTest`（关联静态扫描回归） | 7 | PASS |
| API 28 合计 | 25 项 | 25 | OK (25 tests) |
| API 36 | `UnifiedWorkspaceTest` | 7 | PASS |
| API 36 | `D3ReviewFix390DpUiTest` | 11 | PASS |
| API 36 | `ExportHistoryScreenTest`（关联静态扫描回归） | 7 | PASS |
| API 36 合计 | 25 项 | 25 | OK (25 tests) |
| API 31 真机 | `UnifiedWorkspaceTest` | 7 | PASS |
| API 31 真机 | `D3ReviewFix390DpUiTest` | 11 | PASS |
| API 31 真机 合计 | 18 项 | 18 | OK (18 tests) |

## 4. 作品库配置矩阵（`galleryReachableAt390DpAllFontScalesAndThemes`）

390dp × 844dp 容器缩放夹具内覆盖以下 6 组配置，且每组都执行完整断言：

| 宽度 | 字体比例 | 主题 | 结果（API 28） | 结果（API 36） | 结果（API 31 真机） |
| --- | --- | --- | --- | --- | --- |
| 390dp | 1.0 | 浅色 | PASS | PASS | PASS |
| 390dp | 1.0 | 深色 | PASS | PASS | PASS |
| 390dp | 1.5 | 浅色 | PASS | PASS | PASS |
| 390dp | 1.5 | 深色 | PASS | PASS | PASS |
| 390dp | 2.0 | 浅色 | PASS | PASS | PASS |
| 390dp | 2.0 | 深色 | PASS | PASS | PASS |

每组配置验证项：
- 任务中心入口（`works-task-center` 可见、可点击）
- 搜索框（重置到列表顶部后存在且可见）
- 作品列表（`works-list` 存在）
- 正常作品（超长已完成文件名可见；所属卡片操作入口可见、可点击）
- 未完成任务区域（`works-incomplete-section` 存在且可见）
- 失效作品（超长失效文件名可见；所属卡片操作入口可见、可点击）
- 超长文件名保持原文，未缩短；作品数量与浅色主题未削减

## 5. 时间与焦点业务矩阵（`temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen`）

| 验证项 | API 28 | API 36 | API 31 真机 |
| --- | --- | --- | --- |
| 滚动后真实触控点击「时间同步」Tab | PASS | PASS | PASS |
| `clip.offset.input` 出现并可点击 | PASS | PASS | PASS |
| 输入未完成值 `"1.."`，`offsetInput="1.."`、`offsetError=true` | PASS | PASS | PASS |
| 切换 style / video / canvas / ai 面板，预览画布保持可见 | PASS | PASS | PASS |
| 返回剪辑面板后「时间设置」标题存在且可见 | PASS | PASS | PASS |
| 返回后面板滚动状态/输入内容 `"1.."` 保持 | PASS | PASS | PASS |
| 焦点恢复（`assertIsFocused`） | PASS | PASS | PASS |
| 错误状态保持（`offsetError=true`） | PASS | PASS | PASS |
| 进入/退出全屏预览后仍处于 `Panel.Clips` | PASS | PASS | PASS |
| 退出全屏后输入内容、焦点、错误状态保持 | PASS | PASS | PASS |
| 退出全屏后可继续编辑（改为 `"2.5"` 错误清除，再改回 `"1.."` 错误恢复） | PASS | PASS | PASS |
| 播放位置保持 `1_700_000L` | PASS | PASS | PASS |
