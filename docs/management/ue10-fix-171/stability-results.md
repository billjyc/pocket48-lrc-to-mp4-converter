# Issue #171 重复稳定性测试结果（审核整改后）

- 脚本：[scripts/run_compose_regression.sh](scripts/run_compose_regression.sh)（已修复零执行误判与多目标遗漏问题）
- 自测脚本：[scripts/test_compose_regression.sh](scripts/test_compose_regression.sh)，24/24 场景通过（见 [evidence/script-selftest.txt](evidence/script-selftest.txt)）
- 测试包：`com.pockt48.lrc_to_cc_video.debug.test`（最终 `assembleDebug` + `assembleDebugAndroidTest` 产物）
- 每个测试方法每轮均在独立 instrumentation 进程中执行，无自动重试；逐轮日志由脚本记录并输出统计字段。
- 设备匿名标识：`DEVICE-API28-01`、`DEVICE-API36-01`、`DEVICE-API31-01`（真实序列号不写入仓库）。
- 目标方法：
  - `U` = `com.pockt48.lrc_to_cc_video.ui.editor.UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen`
  - `G` = `com.pockt48.lrc_to_cc_video.ui.reviewfix.D3ReviewFix390DpUiTest#galleryReachableAt390DpAllFontScalesAndThemes`

## 1. 执行矩阵与汇总

| 环境 | 设备匿名标识 | API | 方法 | 计划次数 | 通过 | 失败 | 跳过 | 成功率 | 单轮耗时 | 方法累计 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| A | `DEVICE-API28-01` | 28 | U | 10 | 10 | 0 | 0 | 100% | 14–24s | 183s |
| A | `DEVICE-API28-01` | 28 | G | 10 | 10 | 0 | 0 | 100% | 7–12s | 87s |
| B | `DEVICE-API36-01` | 36 | U | 10 | 10 | 0 | 0 | 100% | 14–32s | 216s |
| B | `DEVICE-API36-01` | 36 | G | 10 | 10 | 0 | 0 | 100% | 7–9s | 85s |
| C | `DEVICE-API31-01` | 31 | U | 5 | 5 | 0 | 0 | 100% | 10–11s | 52s |
| C | `DEVICE-API31-01` | 31 | G | 5 | 5 | 0 | 0 | 100% | 8–9s | 42s |
| 合计 | — | — | — | **50** | **50** | **0** | **0** | **100%** | — | 665s（脚本 elapsed：271s + 303s + 96s） |

脚本逐轮输出字段包含：匿名设备标识、目标（类#方法）、轮次、`executed`、`passed`、`failed`、`skipped`、`elapsed`、`exit`。例如：

```text
[DEVICE-API36-01] [com.pockt48.lrc_to_cc_video.ui.editor.UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen] round 10/10 PASS executed=1 passed=1 failed=0 skipped=0 elapsed=16s exit=0
```

共同汇总（原始文件见 [evidence/stability/api28-summary.txt](evidence/stability/api28-summary.txt)、[api36-summary.txt](evidence/stability/api36-summary.txt)、[api31-summary.txt](evidence/stability/api31-summary.txt)）：

```text
# API 28
summary: total=20 passed=20 failed=0 pass_rate=100.0% elapsed=271s

# API 36
summary: total=20 passed=20 failed=0 pass_rate=100.0% elapsed=303s

# API 31（DEVICE-API31-01 真机）
summary: total=10 passed=10 failed=0 pass_rate=100.0% elapsed=96s
```

## 2. 整改过程中发现并修复的测试时序问题

修复脚本后首次重跑（脚本已能正确识别失败并返回非零退出码）在 API 36 的 `U` 第 6 轮出现 1 次失败：

- 现象：`scrollContainerToNode` 检测到 `editor-parameters` viewport 为 `[0,0,0,0]`。
- 根因：全屏返回后的焦点恢复异步拉起软键盘；原夹具 `dismissSoftKeyboardIfShown` 的 IME 出现等待窗口为 1.5s，在负载较低的模拟器上足够，但在重跑阶段（同时存在构建/多设备负载）IME 在等待窗口之后才出现，导致滚动时面板再次塌缩。
- 修复：新增 `waitUntilNodeFocused` 确认焦点恢复已执行后再等待/收起 IME，并将 IME 出现等待窗口提高到 3.5s（仍为有界状态等待，无固定 sleep、无自动重试）；测试断言未弱化。
- 验证：修复后重新执行完整 50 次矩阵，全部通过（本文件第 1 节结果）。首轮失败日志与修复过程保留于审核整改记录，未丢弃失败信息。

## 3. 失败原因分析

- 最终矩阵无失败轮次、无跳过轮次。
- 各轮均使用新的 instrumentation 进程；未使用 `@Ignore`、固定延时重试或自动重试机制。
- 解析器对零执行（`OK (0 tests)`）、单方法多执行、失败标记、异常退出、超时、缺失摘要、全部跳过、CRLF 与混合成功/失败标记均判定失败，并有脚本级夹具测试覆盖。
