# Issue #171 重复稳定性测试结果

- 脚本：[scripts/run_compose_regression.sh](scripts/run_compose_regression.sh)
- 测试包：`com.pockt48.lrc_to_cc_video.debug.test`（最终 `assembleDebug` + `assembleDebugAndroidTest` 产物）
- 每个测试方法每轮均在独立 instrumentation 进程中执行，无自动重试；逐轮日志由脚本记录，汇总见 `evidence/stability/`。
- 目标方法：
  - `U` = `com.pockt48.lrc_to_cc_video.ui.editor.UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen`
  - `G` = `com.pockt48.lrc_to_cc_video.ui.reviewfix.D3ReviewFix390DpUiTest#galleryReachableAt390DpAllFontScalesAndThemes`

## 1. 执行矩阵与汇总

| 环境 | 设备 | API | 方法 | 计划次数 | 通过 | 失败 | 成功率 | 单轮耗时范围 | 方法累计 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| A | `UE10_API28` | 28 | U | 10 | 10 | 0 | 100% | 12–17s | 145s |
| A | `UE10_API28` | 28 | G | 10 | 10 | 0 | 100% | 7–11s | 92s |
| B | `UE10_API36` | 36 | U | 10 | 10 | 0 | 100% | 14–20s | 161s |
| B | `UE10_API36` | 36 | G | 10 | 10 | 0 | 100% | 8–14s | 100s |
| C | NOH-AN00 | 31 | U | 5 | 5 | 0 | 100% | 10–11s | 52s |
| C | NOH-AN00 | 31 | G | 5 | 5 | 0 | 100% | 8s | 40s |
| 合计 | — | — | — | **50** | **50** | **0** | **100%** | — | 590s（脚本整体 elapsed：237s + 261s + 93s，含每轮前后设备交互开销） |

脚本汇总输出（原始文件见 [evidence/stability/api28-summary.txt](evidence/stability/api28-summary.txt)、[api36-summary.txt](evidence/stability/api36-summary.txt)、[api31-summary.txt](evidence/stability/api31-summary.txt)）：

```text
# API 28
summary: total=20 passed=20 failed=0 pass_rate=100.0% elapsed=237s

# API 36
summary: total=20 passed=20 failed=0 pass_rate=100.0% elapsed=261s

# API 31（NOH-AN00 真机）
summary: total=10 passed=10 failed=0 pass_rate=100.0% elapsed=93s
```

## 2. 逐轮结果

### API 28（`UE10_API28` / `emulator-5554`，10 轮/方法）

- U：round 1–10 全部 PASS（单轮 12–17s，含等待/收起 IME 的有界超时窗口与 3 次面板切换）。
- G：round 1–10 全部 PASS（单轮 7–11s）。

### API 36（`UE10_API36` / `emulator-5556`，10 轮/方法）

- U：round 1–10 全部 PASS（单轮 14–20s，包含软键盘弹出/收起与焦点恢复）。
- G：round 1–10 全部 PASS（单轮 8–14s）。

### API 31 真机（NOH-AN00 / `PQY5T20B19007228`，5 轮/方法）

- U：round 1–5 全部 PASS（单轮 10–11s）。
- G：round 1–5 全部 PASS（单轮 8s）。

## 3. 失败原因分析

- 无失败轮次。
- 各轮均使用新的 instrumentation 进程；未使用 `@Ignore`、固定延时重试或自动重试机制。
- 测试夹具中的等待均为有界状态等待：
  - `scrollContainerToNode` 最多 6 步语义 `ScrollBy`，每步校验滚动 offset 是否变化，无法继续滚动时立即带诊断信息失败；
  - `waitUntilNodeDisplayed` 默认 5s 超时；
  - `dismissSoftKeyboardIfShown` 仅在系统实际弹出 IME 时等待并收起（出现等待 1.5s、收起等待 3s，超时明确失败）；无 IME 的环境直接返回。

## 4. 复现与修复前后对比

| 方法 / 环境 | 修复前 | 修复后 |
| --- | --- | --- |
| U / API 28 | FAIL（`clip.offset.input` 不存在，Tab 点击未生效） | 10/10 PASS |
| U / API 36 | FAIL（「时间设置」不可见，面板高度塌缩） | 10/10 PASS |
| G / API 36 | FAIL（2.0 浅色条目未组合） | 10/10 PASS |
| U / G / API 31 真机 | 历史 UE-10 记录通过；轮次未留存 | 5/5 PASS（U）、5/5 PASS（G） |
