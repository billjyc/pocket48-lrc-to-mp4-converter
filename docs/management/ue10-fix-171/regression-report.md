# Issue #171 回归测试与构建报告

## 1. 标准构建检查

执行命令：

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
git diff --check
```

结果：

- `:app:assembleDebug`：PASS（UP-TO-DATE）
- `:app:assembleDebugAndroidTest`：PASS
- `:app:testDebugUnitTest`：PASS（147 个测试类，1139 个用例，0 失败 / 0 错误 / 0 跳过）
- `:app:lintDebug`：PASS（0 errors，156 warnings，1 hint；未命中本次修改的三个测试源码文件，无新增 Lint 错误）
- 构建总耗时：4m 6s，`BUILD SUCCESSFUL`
- `git diff --check`：PASS（无空白/冲突标记问题）

## 2. 完整测试类回归

说明：命令示例中的 `<APIxx_DEVICE_SERIAL>` 为真实 adb 序列号占位；提交的日志与报告仅记录匿名标识 `DEVICE-APIxx-01`。

### 2.1 API 28（`UE10_API28` / `DEVICE-API28-01`）

命令：

```sh
adb -s <API28_DEVICE_SERIAL> shell am instrument -w \
  -e class 'com.pockt48.lrc_to_cc_video.ui.editor.UnifiedWorkspaceTest,com.pockt48.lrc_to_cc_video.ui.reviewfix.D3ReviewFix390DpUiTest,com.pockt48.lrc_to_cc_video.ui.gallery.ExportHistoryScreenTest' \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
```

结果：`OK (25 tests)`（日志见 [evidence/regression-api28-target-classes.txt](evidence/regression-api28-target-classes.txt)）
- `UnifiedWorkspaceTest`：7/7 PASS
- `D3ReviewFix390DpUiTest`：11/11 PASS
- `ExportHistoryScreenTest`：7/7 PASS（静态扫描同类模式对照，未修改且通过）

### 2.2 API 36（`UE10_API36` / `DEVICE-API36-01`）

命令同 API 28（`-s <API36_DEVICE_SERIAL>`）。

结果：`OK (25 tests)`（日志见 [evidence/regression-api36-target-classes.txt](evidence/regression-api36-target-classes.txt)）
- `UnifiedWorkspaceTest`：7/7 PASS
- `D3ReviewFix390DpUiTest`：11/11 PASS
- `ExportHistoryScreenTest`：7/7 PASS

### 2.3 API 31 真机（NOH-AN00 / `DEVICE-API31-01`）

命令：

```sh
adb -s <API31_DEVICE_SERIAL> shell am instrument -w \
  -e class 'com.pockt48.lrc_to_cc_video.ui.editor.UnifiedWorkspaceTest,com.pockt48.lrc_to_cc_video.ui.reviewfix.D3ReviewFix390DpUiTest' \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
```

结果：`OK (18 tests)`（日志见 [evidence/regression-api31-target-classes.txt](evidence/regression-api31-target-classes.txt)）
- `UnifiedWorkspaceTest`：7/7 PASS
- `D3ReviewFix390DpUiTest`：11/11 PASS
- 未清除用户真实项目/素材，未卸载或覆盖正式包；仅安装 debug 与 androidTest 测试包（`install -r`）。

## 3. 重点确认项

| 确认项 | API 28 | API 36 | API 31 真机 |
| --- | --- | --- | --- |
| 时间同步 Tab 真实触控可达并进入面板 | PASS | PASS | PASS |
| 输入内容保持（`"1.."`） | PASS | PASS | PASS |
| 输入框焦点恢复 | PASS | PASS | PASS |
| 退出全屏后仍为 `Panel.Clips`，内容/焦点保持 | PASS | PASS | PASS |
| 时间设置标题与输入框滚动后实际可见 | PASS | PASS | PASS |
| 作品库滚动、未完成分区、正常/失效条目可达 | PASS | PASS | PASS |
| 大字体 1.0/1.5/2.0 × 浅色/深色 6 组配置 | PASS | PASS | PASS |
| 任务中心入口与作品操作入口可见、可点击 | PASS | PASS | PASS |
| 导出错误提示 / 取消确认框（同测试类回归） | PASS | PASS | PASS |
| 历史业务断言保留情况 | 全部保留，并补充错误态、可见性与可编辑性断言 | 同左 | 同左 |

## 4. 重复稳定性验证

见 [stability-results.md](stability-results.md)：目标 50 次重复执行全部通过（API 28 20/20、API 36 20/20、API 31 真机 10/10），无首轮失败或自动重试。

## 5. 测试夹具健壮性措施

- 所有新增辅助方法均：
  - 使用明确语义匹配器；
  - 有界等待（`maxSteps` / `timeoutMillis`），超时明确失败并输出 `viewport`、目标节点边界等诊断信息；
  - 不吞掉断言错误（`scrollLazyListToNode` 与 `waitUntilNodeDisplayed` 保留原始 `AssertionError`/`ComposeTimeoutException` 作为 cause）；
  - 不使用固定屏幕坐标、固定像素滚动距离或 `Thread.sleep`；
  - 不读写生产业务状态；不对全部测试强制重试。
- `UnifiedWorkspaceTest` 改为 `createAndroidComposeRule<ComponentActivity>()`，仅用于通过 `WindowInsetsCompat` 观察并收起软键盘，未改变 UI 断言强度。
- 所有原有业务断言均保留；仅在可见性断言前增加滚动/IME 稳定步骤，并补充：
  - 标题/输入框 `assertIsDisplayed()`；
  - 返回剪辑面板与退出全屏后的 `offsetError=true` 保持；
  - 退出全屏后再次编辑（`"2.5"` 清除错误、`"1.."` 恢复错误）；
  - 完成/失效作品卡片操作入口可见且可点击。

## 6. CI 状态

- PR：[#176](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/176)（Draft，目标分支 `main`）
- 审核整改前提交 `8712b8e` 的 GitHub Actions `Android CI`：**PASS**（run [51238196416](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/actions/runs/51238196416)，4m 48s；PR 流水线按仓库策略执行 JVM 单测与 Lint）
- 审核整改后提交的 CI 结果以 PR #176 最新检查页为准；本地等价检查（JVM 单测、Lint、Debug / AndroidTest APK 构建）已完成并记录于 [review-fixes.md](review-fixes.md)。
