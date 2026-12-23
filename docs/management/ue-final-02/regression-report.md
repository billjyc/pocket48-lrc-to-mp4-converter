# 构建、单测、Lint 与设备回归报告

- 执行日期：2026-12-23（Asia/Shanghai）
- 基线：`origin/main` @ `79c9475`，分支 `test/ue-final-02-real-ai-acceptance`
- 本轮代码修复：`fix(ai)` 确定性授权门禁 409 分类（见 `billing-safety.md` §4）
- 设备：`DEVICE-API31-01`（HUAWEI NOH-AN00，Android API 31）

## 1. 主机构建与静态检查

| 任务 | 命令 | 结果 |
| --- | --- | --- |
| JVM 单元测试 | `./gradlew :app:testDebugUnitTest` | **1141 tests / 0 failures / 0 errors / 0 skipped**（147 个测试类；较基线 1139 +2 项本轮新增测试） |
| Debug APK | `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| AndroidTest APK | `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| Lint | `./gradlew :app:lintDebug` | **0 error**；157 项警告/提示（156 warning + 1 hint，均为既有告警级别，无 error） |
| aiInt 真实联调 APK | `./gradlew :app:assembleAiInt -PaiIntProductionEnabled=true -PaiIntServerHost=api.snh48stats.top` | BUILD SUCCESSFUL |

> 说明：首次后台运行被 2 分钟命令超时在 lint 阶段中断；随后以前台完整命令重跑，全部任务 `BUILD SUCCESSFUL`（137 tasks，2m32s）。最终单元测试统计来自重跑后的完整结果。

Lint 报告：`app/build/reports/lint-results-debug.xml`（已脱敏不提交构建产物）。

## 2. 设备回归（API31 真机）

测试包：`com.pockt48.lrc_to_cc_video.debug.test`（Debug 构建，`AI_USE_FAKE=true`，与 aiInt 隔离）；测试期间临时将动画缩放置 0、`svc power stayon usb`、电池 AC 模拟，测试后已恢复（动画缩放 1、`stayon false`、`battery reset`）。

| 批次 | 测试类（用例数） | 用例数 | 结果 | 证据 |
| --- | --- | ---: | --- | --- |
| A 核心 UI | `AiPanelWorkflowTest`(15) + `UnifiedWorkspaceTest`(7) + `EditorImeLayoutTest`(13) + `ClipsPanelWorkflowTest`(18) + `TaskCenterScreenTest`(9) | 62 | **OK (62 tests)** | `evidence/api31-core-ui.txt` |
| B 恢复/IME/账号缓存 | `EditorImeLayoutTest`(13) + `ProjectDraftStoreRecoveryTest`(6) + `SharedReplayDownloadDeviceTest`(1) + `Ai02CacheAndAccountDeviceTest`(4) + `D3AiRecoveryUiTest`(2) | 26 | **OK (26 tests)** | `evidence/api31-recovery-ime.txt` |
| C 批量导出 | `AiClipBatchExportDeviceTest`(4) | 4 | **OK (4 tests)** | `evidence/api31-clip-batch-export.txt` |
| D AI 导出/UI | `AiClipExportDeviceTest`(1) + `Ai03CloseoutDeviceTest`(1) + `AiServiceSettingsScreenTest`(2) + `D3ReviewFix390DpUiTest`(11) + `D3OrientationDeviceTest`(1) | 16 | **OK (16 tests)** | `evidence/api31-ai-export-ui.txt` |
| 合计 | — | **108** | **108 通过 / 0 失败 / 0 跳过** | — |

> 口径：108 为执行次数；批次 A 与 B 中 `EditorImeLayoutTest`(13) 重复执行一次，去重后独立用例 95 项。

## 3. 失败项分类与处理（本报告不隐去首次失败尝试）

| 失败/异常 | 分类 | 处理 |
| --- | --- | --- |
| 批次 A 首次运行 `EditorImeLayoutTest#fullscreenRoundTripPreservesInputState` 失败：软键盘未弹出（`WindowInsets.ime` 为 0） | 设备/测试环境偶发（IME 可见性时序） | 单独重跑该用例 PASS；随后完整 `EditorImeLayoutTest` 13/13 PASS；再重跑完整批次 A 62/62 PASS。未改产品代码 |
| 首次运行 AI 批量导出 + 同时 `am start MainActivity` 时 `AiClipBatchExportDeviceTest#partialFailure...` 失败且后续测试被冻结等待 | 测试夹具/运行方式干扰（HarmonyOS 焦点与后台冻结；并发拉起宿主 Activity 干扰媒体导出） | 停止 instrumentation，单独重跑该用例 PASS（8.41s）；再以纯 instrumentation 方式重跑整个 `AiClipBatchExportDeviceTest` 4/4 PASS（25.9s）。不作为产品缺陷 |
| 本机后台 Gradle 命令被 2 分钟超时中断于 lint 阶段 | 执行环境（命令超时配置） | 以前台长超时命令重跑，全部 BUILD SUCCESSFUL |

## 4. 未执行的测试与原因

| 项 | 状态 | 原因 |
| --- | --- | --- |
| 真实服务 AI 全链路设备测试 | BLOCKED | 生产一次性授权门禁拒绝（409 `one_job_limit_reached`） |
| OPPO PGFM10 / iQOO Neo 10 / API 28 / API 36 模拟器 | 本轮未连接/未启动 | 仅 API31 真机在线；沿用 UE-FINAL-01 历史证据并注明 commit，不冒充本轮执行 |
| 无设备环境下的脚本自测 | 本轮未重跑 | 未修改回归脚本 |

## 5. 结论

主机构建、1141 项 JVM 单测、Lint（0 error）与 API31 真机 108 项设备回归全部通过；本轮真实服务登录、能力、下载、弹幕、音频提取、OSS 上传验证通过，真实分析任务因生产授权门禁阻塞。
