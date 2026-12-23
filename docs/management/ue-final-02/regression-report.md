# 构建、单测、Lint 与设备回归报告（最终）

- 执行日期：2026-12-23（Asia/Shanghai）
- 基线：`origin/main` @ `79c9475`，分支 `test/ue-final-02-real-ai-acceptance`
- 最终代码包含 3 项缺陷修复：DEF-01（确定性门禁 409 分类）、DEF-02（作品库新导出命名识别）、DEF-03（合并导出摘要数量）
- 设备：`DEVICE-API31-01`（HUAWEI NOH-AN00，Android API 31）
- 证据：[evidence/regression-host.txt](evidence/regression-host.txt)、`evidence/api31-*.txt`

## 1. 主机构建与静态检查（最终代码）

| 任务 | 结果 |
| --- | --- |
| `./gradlew :app:testDebugUnitTest` | **1144 tests / 0 failures / 0 errors / 0 skipped**（148 个测试类；新增 5 项测试：DEF-01 2 项 + DEF-02 2 项 + DEF-03 1 项） |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| `./gradlew :app:assembleDebugAndroidTest` | BUILD SUCCESSFUL |
| `./gradlew :app:lintDebug` | **0 error**（156 Warning + 1 Hint，均为既有告警） |
| `./gradlew :app:assembleAiInt -PaiIntProductionEnabled=true -PaiIntServerHost=api.snh48stats.top` | BUILD SUCCESSFUL；最终 APK 111,187,292 bytes，SHA-256 `011553d67f182ff80c51588fc36dcf09879b9b6a84164c76242aa935c6411221` |

整体命令一次执行 `BUILD SUCCESSFUL in 3m 56s`（137 tasks）。

## 2. 设备回归（最终代码，API31 真机）

测试包：`com.pockt48.lrc_to_cc_video.debug.test`（Debug/Fake，与 aiInt 隔离）；测试期间临时关闭动画/保持常亮/模拟 AC，测试后已恢复。

| 批次 | 测试类（用例数） | 用例数 | 结果 | 证据 |
| --- | --- | ---: | --- | --- |
| A 核心 UI | `AiPanelWorkflowTest`(15) + `UnifiedWorkspaceTest`(7) + `EditorImeLayoutTest`(13) + `ClipsPanelWorkflowTest`(18) + `TaskCenterScreenTest`(9) | 62 | **OK (62 tests)** | `evidence/api31-core-ui.txt` |
| B 恢复/IME/缓存 | `EditorImeLayoutTest`(13) + `ProjectDraftStoreRecoveryTest`(6) + `SharedReplayDownloadDeviceTest`(1) + `Ai02CacheAndAccountDeviceTest`(4) + `D3AiRecoveryUiTest`(2) | 26 | **OK (26 tests)** | `evidence/api31-recovery-ime.txt` |
| C 批量导出 | `AiClipBatchExportDeviceTest`(4) | 4 | **OK (4 tests)** | `evidence/api31-clip-batch-export.txt` |
| D AI 导出/UI/作品库 | `AiClipExportDeviceTest`(1) + `Ai03CloseoutDeviceTest`(1) + `AiServiceSettingsScreenTest`(2) + `D3ReviewFix390DpUiTest`(11) + `D3OrientationDeviceTest`(1) + `ExportHistoryScreenTest`(7) | 23 | **OK (23 tests)** | `evidence/api31-ai-export-ui.txt` |
| 合计 | — | **115** | **115 通过 / 0 失败 / 0 跳过** | — |

> 口径：115 为执行次数；批次 A/B 中 `EditorImeLayoutTest`(13) 重复，去重独立用例 102 项。

## 3. 真实设备手工/UI 验收（最终 aiInt 构建）

- 真实登录、能力展示、真实回放下载（165 分段）、346 条弹幕、本地播放、音频提取（6,891,211B/963,932ms）与 OSS 上传/核验通过（`real-upload.md`）。
- 真实任务：通过“核验原请求”复用原幂等键创建唯一真实任务并完成（18:43:31→18:45:30，result_version=2，3 条真实高光；`real-analysis.md`）。
- 真实结果审核/调整/拒绝、手动+AI 片段管理与持久化通过（`real-highlights.md`）。
- 真实结果导出：分片段（合成/原片剪辑）7 个 MP4 + 合并 1 个 MP4 全部探测/解码/抽帧核对通过（`real-export.md`、`media-probe-report.md`）。
- 作品库修复后实机验证：8 个作品（含 7 个本轮新导出）识别正确、可进入应用内预览（`evidence/gallery-after-fix.txt`、`screenshots/14-*`）。
- 强杀冷启动/重装（保留数据）后登录态、任务结果、审核状态、项目片段与作品库均恢复；操作记录无重复上传/创建。

## 4. 失败尝试与分类（最终代码回归均干净通过）

| 项 | 分类 | 处理 |
| --- | --- | --- |
| 早期批次 A 一次 `EditorImeLayoutTest#fullscreenRoundTripPreservesInputState` 偶发 IME 未弹出 | 设备/IME 时序偶发 | 单测重跑与完整类/批次重跑均 PASS；最终回归干净 62/62 |
| 早期将 AI 批量导出与 `am start MainActivity` 并发执行导致失败/冻结 | 测试夹具/运行方式干扰（HarmonyOS 冻结） | 纯 instrumentation 重跑 4/4 PASS；最终回归干净 |
| 首轮真实任务创建 409 `one_job_limit_reached` | 后端生产授权门禁（外部） | 服务恢复后同键核验重放成功创建唯一任务 |

## 5. 未执行项

| 项 | 状态 | 原因 |
| --- | --- | --- |
| OPPO PGFM10 / iQOO Neo 10 / API 35 / API 36 模拟器 | 本轮未连接/未启动 | 仅 API31 真机在线；沿用 UE-FINAL-01 历史证据并注明 commit |
| 真实服务故障主动注入（UNKNOWN 等） | 未执行 | 授权限定单任务，禁止在生产人为制造故障；由自动化测试覆盖 |
| 生产账本/BSS 实际扣费金额 | 未读取 | 客户端/本机无生产只读权限；待所有者核对 |
