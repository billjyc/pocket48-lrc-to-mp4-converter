# 构建、单测、Lint 与脚本自测报告

- 执行日期：2026-12-23
- 环境：macOS arm64，项目 Gradle Wrapper，Android SDK Platform 37.0
- 基线：`f3ab729`；清理提交：`ec35868`、`ddd3033`

## 1. 标准构建（清理前基线）

命令：

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug --console=plain
```

结果：

- `BUILD SUCCESSFUL in 9m 1s`（95 tasks executed）
- `:app:assembleDebug`：PASS
- `:app:assembleDebugAndroidTest`：PASS
- `:app:testDebugUnitTest`：147 个测试类 / **1139 tests / 0 failures / 0 errors / 0 skipped**
- `:app:lintDebug`：PASS，0 error，155 warning，1 hint
- 日志：`evidence/build-initial.log`

## 2. 清理后构建与单测

命令：

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest --console=plain
```

结果：

- `BUILD SUCCESSFUL in 1m 7s`（86 tasks: 20 executed / 66 up-to-date）
- 单元测试：147 类 / **1139 tests / 0 failures / 0 errors / 0 skipped**
- APK 产物：`app/build/outputs/apk/debug/app-debug.apk`（112,245,610 B）、`app-debug-androidTest.apk`（12,072,890 B）
- 日志：`evidence/build-after-cleanup.log`

## 3. 清理后 Lint

命令：

```sh
./gradlew :app:lintDebug --console=plain
```

结果：`BUILD SUCCESSFUL in 3m 28s`；**0 error / 156 warning / 1 hint**；核对 XML 报告，无一条 warning 指向本轮修改的 10 个文件（`AiJson.kt`、`AiHighlightReviewRules.kt`、`ProjectWorkspace.kt`、`AiPresentation.kt`、`AiPanel.kt`、`EditorPlayback.kt`、`OutputSpecPresentation.kt`、`ExportHistoryScreen.kt`、`TaskCrossPage.kt`、`EditorImeLayoutTest.kt`）。日志：`evidence/lint-after-cleanup.log`。

## 4. #171 回归脚本自测

命令：

```sh
bash docs/management/ue10-fix-171/scripts/test_compose_regression.sh
```

结果：`selftest summary: total=24 passed=24 failed=0`，exit=0。覆盖：单方法/整类 PASS、零测试 `OK (0 tests)`、单方法多执行、失败标记、`INSTRUMENTATION_FAILED`、进程崩溃、ClassNotFound、全跳过、空输出、部分日志、CRLF、成功与失败并存、runner 缺失、期望/实际不一致、adb 非零退出、超时、多目标多轮次、序列号脱敏。日志：`evidence/compose-script-selftest.txt`。

## 5. 设备测试汇总

详见 [device-matrix.md](device-matrix.md)：

- API 28 模拟器：96 次执行全部通过 / 0 失败（去重 86 个独立用例；含 10 次稳定性重复；另编解码类 BLOCKED，环境限制）
- API 36 模拟器：128 次有效执行全部通过 / 0 失败（去重 118 个独立用例；含 10 次稳定性重复；首次 IME 13 项为环境配置问题，已重跑通过，该次不计入）
- API 31 真机：173 次执行全部通过 / 0 失败（去重 140 个独立用例；批次 B 与 AI 批次重叠重复执行 33 次）
- 三环境合计：397 次执行（含 53 次重复执行）→ 各设备内去重后合计 344 项；同一用例在不同设备上分别计数。

## 6. 未验证/限制

- 未运行 `:app:connectedDebugAndroidTest` 全量（设备用例按需分批执行，见设备日志）；未运行 Release 构建/签名校验（本轮不涉及签名与发布配置；不修改 `applicationId`/签名）。
- 未连接 OPPO PGFM10 / iQOO Neo 10 / API 35 模拟器（历史证据标注见 `device-matrix.md` §6）。
- API 28 媒体类用例因模拟器编解码器不可用未执行（BLOCKED）。
