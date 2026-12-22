# Gate 12：全量测试、构建、Lint 与 CI 结果

- 审计日期：2026-12-22（Asia/Shanghai）
- Android 基线：`docs/final-release-audit` 工作树，基于 `origin/main` `3247cb4`；构建使用 JDK 25.0.3（与 CI 配置一致）
- Backend 基线：detached worktree `/tmp/final-audit/backend-main`，`origin/main` `f6ba90f`；Python 3.12.12 隔离 venv + `PYTHONPATH=src`（未修改主工作区）
- 原始日志：[evidence/tests/](evidence/tests/)

## 1. Android 独立执行结果

| 命令 | 结果 | 统计/产物 | 日志 |
| --- | --- | --- | --- |
| `./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain --max-workers=2` | **BUILD SUCCESSFUL in 1m 47s**（33 tasks executed） | **147 个测试类 / 1139 tests / 0 failures / 0 errors / 0 skipped**（测试耗时 22.1s） | [android-jvm.log](evidence/tests/android-jvm.log) |
| `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --console=plain --max-workers=2` | **BUILD SUCCESSFUL in 46s** | `app-debug.apk` 112,035,804 B；`app-debug-androidTest.apk` 11,978,662 B | [android-assemble.log](evidence/tests/android-assemble.log) |
| `./gradlew :app:lintDebug :app:lintRelease --console=plain --max-workers=2`（JDK 25） | **BUILD SUCCESSFUL in 4m 53s** | Lint Debug **0 errors / 155 warnings / 1 hint**；Lint Release **0 errors / 153 warnings / 1 hint** | [android-lint.log](evidence/tests/android-lint.log)、[lint-debug-summary.txt](evidence/tests/lint-debug-summary.txt)、[lint-release-summary.txt](evidence/tests/lint-release-summary.txt) |
| `./gradlew :app:assembleRelease :app:bundleRelease --console=plain` | **BUILD FAILED in 1s**（预期签名门禁） | `正式 Release 签名资料缺失，已阻止打包…`；无未签名/Debug 回退产物 | [release-signing-gate.log](evidence/tests/release-signing-gate.log) |
| `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` | 成功 | 840 行解析树；252 个 module:version 组合供 OSV 查询 | [android-deps-release.txt](evidence/deps/android-deps-release.txt) |

说明：

- 本轮未新增/删除/跳过任何 JVM 用例，与 RELEASE-01/04/05/06 的 147/1139/0 基线一致。
- Lint 警告数为 155/153（JDK 25）；RELEASE-05 记录 156/154（JDK 环境差异），均 0 error、无新增有效错误；告警为既有依赖/配置/代码风格提示。
- 本机首次用 JDK 21.0.2 运行 Lint 时 Gradle daemon JVM 在 C1 编译器线程崩溃（`Internal Error (assembler_aarch64.hpp:264) ... Field too big for insn`，非应用代码失败），改用与 CI 一致的 Temurin 25.0.3 后 0 errors 成功；见 [defect-register.md](defect-register.md) FINAL-NOTE-001。
- 设备仪器化测试（AndroidTest APK）**本轮未连接设备重跑**；采用 L2 证据：D3-04（NOH 当前 main）、RELEASE-04（OPPO 当前生产代码 246 项）、RELEASE-05（OPPO AI E2E）、RELEASE-06（API31 AVD 临时签名 Release 冒烟）。`assembleDebugAndroidTest` 构建通过。
- 正式 Release 构建被签名门禁阻止（#116），未执行 R8/正式签名产物运行时；临时测试签名产物验证见 [release-artifacts.md](release-artifacts.md)。

## 2. Backend 独立执行结果

| 命令 | 结果 | 统计 | 日志 |
| --- | --- | --- | --- |
| `PATH=<venv>/bin:$PATH PYTHONPATH=src python -m pytest -q`（`f6ba90f`） | **EXIT=0** | **775 passed / 3 skipped / 0 failed / 2 warnings in 106.10s** | [backend-pytest.log](evidence/tests/backend-pytest.log) |

说明：3 skipped 为既有跳过用例（与 RELEASE-05 775/3/0 一致，本轮未新增跳过）；2 warnings 为 Starlette testclient 与 oss2 `utcnow()` 弃用提示。RELEASE-03 分支（PR #8，未合并）自测 851 passed/3 skipped，不纳入 main 基线测试结果。

## 3. GitHub Actions（已关联当前 main SHA）

| 仓库/提交 | Workflow/Run | 结果 |
| --- | --- | --- |
| Android `3247cb4`（main） | Android CI run `51055525813` | **success**（2026-12-22T12:18:30Z） |
| Backend `f6ba90f`（main） | CI run `51046134234` | **success**（2026-12-22T11:29:40Z） |
| Android PR #162 head `4a81d9e` | Android CI run `51060709306` | success（PR 未合并） |
| Backend PR #8 head `fa1afbb` | CI run `51060684322` | success（PR 未合并） |

无正式 Release 工作流运行（`release-signing` Environment/Secrets 未配置）。证据：[evidence/ci/ci-status.txt](evidence/ci/ci-status.txt)。

## 4. 媒体独立复验

对 6 个代表性 MP4 执行 ffprobe（`-count_frames`）+ 全量解码 + PTS 单调/重复检查：全部 exit 0、PTS backwards=0、duplicates=0、帧数/时长符合规格（1 个临时测试签名 Release 6s 1080p30 原声合成 + 5 个 Debug/历史/夹具样品）。详见 [media-quality.md](media-quality.md) 与 [evidence/media/media-reverify.txt](evidence/media/media-reverify.txt)。

## 5. 依赖安全扫描

- Android 解析树 252 个 module:version 组合 → OSV 命中 Guava（最终解析 33.3.1-android）1 项 GHSA。
- Backend 42 个锁定包 → OSV 命中 Pillow 12.3.0（44 GHSA）、urllib3 2.7.0（3 GHSA）、certifi 2026.7.22（1 GHSA）。
- 详见 [dependency-review.md](dependency-review.md)、[evidence/deps/osv-summary.txt](evidence/deps/osv-summary.txt)。

## 6. 验收测试统计汇总

| 项 | 数量/结果 |
| --- | --- |
| JVM 单元测试（本轮独立复跑） | 1139 passed / 0 failed / 0 error / 0 skipped |
| Python 测试（本轮独立复跑） | 775 passed / 3 skipped / 0 failed |
| Android 设备测试（证据复用） | D3-04 NOH 187 + 21 + 63；RELEASE-04 OPPO 246；RELEASE-05 OPPO AI 70+1+1；RELEASE-06 API31 AVD 冒烟 |
| Lint | Debug 0 errors / 155 warnings / 1 hint；Release 0 errors / 153 warnings / 1 hint |
| 构建 | 本轮 `assembleDebug`、`assembleDebugAndroidTest` 成功；正式 `assembleRelease`/`bundleRelease` 被签名门禁拒绝 |
| CI | main 双仓 success（当前 SHA）；PR #162/#8 success 但未合并 |
| 真实媒体（独立抽检） | 6/6 全量解码 OK、PTS 单调；仅 1 个临时测试签名 Release 样本，无正式 RC 媒体 |
| 真实 AI 付费 | 0 次调用 / 0 元（未授权）；零付费隔离与真机跨进程证据见 RELEASE-05 |
| 安装升级 | 正式 BLOCKED；临时测试签名 API31 模拟器机制验证 PASS（非正式） |
