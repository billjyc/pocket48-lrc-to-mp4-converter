# 设备矩阵与逐批测试记录

- 执行日期：2026-12-23
- 被测构建：本地 `assembleDebug` + `assembleDebugAndroidTest`，`versionName=1.0 / versionCode=1`，构建源码为 `f3ab729` + `ec35868` + `ddd3033`
- 应用包：`com.pockt48.lrc_to_cc_video.debug`；测试包：`com.pockt48.lrc_to_cc_video.debug.test`
- 全部日志见 `evidence/`，仅含匿名设备标识。

## 1. 环境

| 标识 | 设备 | 系统/API | 分辨率/DPI | 区域 | 说明 |
| --- | --- | --- | --- | --- | --- |
| `DEVICE-API28-01` | `UE10_API28` 模拟器 | Android 9 / API 28 | 1080×2340 @420 | zh-CN | `system-images;android-28;default;arm64-v8a`；编码器不可用（既有环境限制） |
| `DEVICE-API36-01` | `UE10_API36` 模拟器 | Android 16 / API 36 | 1080×2340 @420 | zh-CN | `system-images;android-36;google_apis;arm64-v8a`；启动加 `-feature -Vulkan` |
| `DEVICE-API31-01` | HUAWEI NOH-AN00 真机 | Android 12 / API 31（HarmonyOS 4.2.0.196） | 1344×2772 @560 | zh-Hans-US | 未清除用户数据；仅 `install -r -t` 覆盖测试包 |

本轮未连接：OPPO PGFM10、iQOO Neo 10、API 35 模拟器（`P4_API35` 未启动）。
API 35、iQOO Neo 10（API 37）结果引用既有证据（见 §6），并注明对应 commit。

## 2. API 28 模拟器（`DEVICE-API28-01`）

| 批次 | 测试类 | 用例数 | 结果 | 日志 |
| --- | --- | ---: | --- | --- |
| A | `UnifiedWorkspaceTest`(7) + `TaskCenterScreenTest`(9) + `EditorImeLayoutTest`(13) | 29 | `OK (29 tests)` | `evidence/api28-a.txt` |
| B | `UnifiedPlaybackTimelineTest`(6) + `ClipsPanelWorkflowTest`(18) + `AiPanelWorkflowTest`(15) + `ExportHistoryScreenTest`(7) + `D3ReviewFix390DpUiTest`(11) | 57 | `OK (57 tests)` | `evidence/api28-b.txt` |
| 稳定性 1 | `UnifiedWorkspaceTest#temporaryTimingInputAndFocusSurvivePanelSwitchesAndFullscreen` ×5 | 5 | PASS 5/5 | `evidence/stability-api28-unified.txt` |
| 稳定性 2 | `D3ReviewFix390DpUiTest#galleryReachableAt390DpAllFontScalesAndThemes` ×5 | 5 | PASS 5/5 | `evidence/stability-api28-gallery.txt` |
| 合计（执行次数） | — | 96 | 96 通过 / 0 失败 / 0 跳过 | — |

> 口径：96 为执行次数；其中包含 10 次稳定性重复执行（同一关键方法各重复 5 次，已在 A/B 批次中作为独立用例计过），去重后独立用例数为 **86**。

说明：API 28 模拟器 codec2 软件编解码器不可用（`Failed to find matching codec c2.android.avc.encoder, error 0x80000000`），导出/解码类用例在该镜像 **BLOCKED**（环境限制，应用 fail-closed），本轮未在 API 28 重跑媒体类用例；UI/存储/复用/AI-UI 类全部通过。

## 3. API 36 模拟器（`DEVICE-API36-01`）

| 批次 | 测试类 | 用例数 | 结果 | 日志 |
| --- | --- | ---: | --- | --- |
| A（首次） | `D3ReviewFix390DpUiTest`(11) + `UnifiedWorkspaceTest`(7) + `EditorImeLayoutTest`(13) | 31 | 18 通过 / 13 失败（IM 未弹出，环境） | 未保留（失败原因见 §5） |
| B | `EditorImeLayoutTest`(13) + `D3ReviewFix390DpUiTest`(11) + `UnifiedWorkspaceTest`(7) | 31 | `OK (31 tests)` | `evidence/api36-b.txt` |
| 媒体 | `Ue07ProjectExportDeviceTest`(7) + `CompositionMediaRegressionTest`(2) + `PureDanmuWithVideoTest`(1) + `ExportArtifactVerifierTest`(9) | 19 | `OK (19 tests)` | `evidence/api36-media.txt` |
| 导出 D-01/D-02 | `Ue100dR1ExportDeviceTest`(3) | 3 | `OK (3 tests)` | `evidence/api36-d1.txt` |
| AI/片段 | `AiPanelWorkflowTest`(15) + `ClipsPanelWorkflowTest`(18) + `Ue06EndToEndFlowTest`(1) + `AiServiceSettingsScreenTest`(2) + `AiClipExportDeviceTest`(1) + `Ai03CloseoutDeviceTest`(1) + `AiClipBatchExportDeviceTest`(4) | 42 | `OK (42 tests)` | `evidence/api36-ai.txt` |
| 恢复/复用 | `ProjectDraftStoreRecoveryTest`(6) + `ProjectDraftStoreTest`(2) + `ProjectDraftStoreFrameRateTest`(5) + `AppPreferencesLegacyFrameRateTest`(3) + `ReplayAssetReuseTest`(1) + `SharedReplayDownloadDeviceTest`(1) + `D3RecoveryUiTest`(3) + `D3AiRecoveryUiTest`(2) | 23 | `OK (23 tests)` | `evidence/api36-recovery.txt` |
| 稳定性 | 两个 #171 关键失败方法 ×5 | 10 | PASS 10/10 | `evidence/stability-api36.txt` |
| 合计（有效执行次数） | — | 128 | 128 通过 / 0 失败 / 0 跳过 | — |

> 口径：128 为有效执行次数；其中包含 10 次稳定性重复执行（两个关键方法各重复 5 次），去重后独立用例数为 **118**。首次因 `hw.keyboard=yes` 失败的 31 项运行（18 通过 / 13 环境失败）未计入。

## 4. API 31 真机（`DEVICE-API31-01`，NOH-AN00）

| 批次 | 测试类 | 用例数 | 结果 | 日志 |
| --- | --- | ---: | --- | --- |
| A | `UnifiedWorkspaceTest`(7) + `D3ReviewFix390DpUiTest`(11) + `EditorImeLayoutTest`(13) + `TaskCenterScreenTest`(9) | 40 | `OK (40 tests)` | `evidence/api31-a.txt` |
| B | `UnifiedPlaybackTimelineTest`(6) + `ClipsPanelWorkflowTest`(18) + `AiPanelWorkflowTest`(15) + `ExportHistoryScreenTest`(7) + `D3LandscapeFixturesReviewTest`(1) + `D3OrientationDeviceTest`(1) + `FullscreenPreviewZoomTest`(2) | 50 | `OK (50 tests)` | `evidence/api31-b.txt` |
| AI/片段 | 同 API 36 AI/片段 7 个类 | 42 | `OK (42 tests)` | `evidence/api31-ai.txt` |
| 恢复/复用/无障碍/权限 | 同 API 36 恢复/复用 8 个类 + `D3AccessibilityReviewTest`(5) + `D3PermissionAccessReviewTest`(3) | 31 | `OK (31 tests)` | `evidence/api31-recovery.txt` |
| 媒体 | `Ue07ProjectExportDeviceTest`(7) + `CompositionMediaRegressionTest`(2) + `PureDanmuWithVideoTest`(1) | 10 | `OK (7 tests)` + `OK (3 tests)` | `evidence/api31-ue07.txt`、`evidence/api31-media2.txt` |
| 合计（执行次数） | — | 173 | 173 通过 / 0 失败 / 0 跳过 | — |

> 口径：173 为执行次数；批次 B 与 AI 批次重复执行了 `AiPanelWorkflowTest`(15) 与 `ClipsPanelWorkflowTest`(18) 共 33 次，去重后独立用例数为 **140**。
>
> 三环境合计：**397 次执行**（含 53 次重复执行）→ 各设备内去重后合计 344 项。同一用例在不同设备上分别计数。

真机运行约定：
- 动画缩放置 0、`svc power stayon usb`、`dumpsys battery set ac 1`；
- Compose UI 用例不拉起宿主 Activity，避免抢焦点；
- 无 UI 编码用例（`CompositionMediaRegressionTest` + `PureDanmuWithVideoTest`、`Ue07` 单独批次）在 instrumentation 启动后执行 `am start MainActivity` 防 HarmonyOS 冻结；
- 未清除用户数据、未卸载已有正式包；仅 install -r 调试包与测试包。

**一次无效尝试说明**：首次 phone 媒体批次将 `CompositionMediaRegressionTest` 以 headless 方式运行，60 秒内无进展（HarmonyOS 后台冻结，符合 `harness-notes.txt` 已知现象），手动 `am force-stop` 终止后日志以 `Process crashed` 结束；该次失败不作为产品结果，也不计入测试统计；随后按正确前台约定重跑通过（`api31-media2.txt`）。

## 5. API 36 首次运行 13 项 IME 失败原因（环境配置）

- 现象：`EditorImeLayoutTest` 全部 13 项在 `waitForImeVisible()` 等待 6s 后失败，`WindowInsets.ime` 始终为 0。
- 原因：AVD `UE10_API36.avd/config.ini` 中 `hw.keyboard=yes`，系统不弹出软键盘；`EditorImeLayoutTest` 是真实 IME 断言，无法通过。
- 处理：备份配置 → 临时设置 `hw.keyboard=no` → 重启模拟器 → 重跑 `EditorImeLayoutTest`(13) + `D3ReviewFix390DpUiTest`(11) + `UnifiedWorkspaceTest`(7) 全部通过（`evidence/api36-b.txt`）→ 恢复 `hw.keyboard=yes`。
- 与 `docs/management/ue10-ime-fix/remaining-issues.md` 记录的既有验收约定一致，不构成产品缺陷。

## 6. 本轮未执行的设备与复用证据

| 设备/环境 | 本轮状态 | 已有证据（明确标注 commit/日期） |
| --- | --- | --- |
| OPPO PGFM10 真机 | NOT RUN（未连接） | `docs/management/final-release/`（2026-12-22，`3247cb4`）记录 OPPO 真机 246 项仪器化用例与长视频矩阵；**当前 main 未重跑** |
| iQOO Neo 10 真机 | NOT RUN（未连接） | `docs/management/ue10/UE10-DEVICE-ACCEPTANCE.md` §5.3（2026-12-23，`2417695`）：107 项通过、Ue07 8 产物与真实 HLS 13 产物主机校验通过 |
| API 35 模拟器 `P4_API35` | NOT RUN | `docs/management/ue10-ime-fix/test-matrix.md`（2026-12-22/23，`2417695` 同步 main 后）：`EditorImeLayoutTest` 13/13、10 类回归 102/102 |
| 真实 HLS 端到端 13 项 | NOT RUN（本轮以 `ReplayAssetReuseTest` + `SharedReplayDownloadDeviceTest` + `ProjectDraftStore*` 覆盖复用与恢复） | `docs/management/ue10/UE10-REAL-MEDIA-EVIDENCE.md` §3/§4（2026-12-23，`2417695`）：真机 13/13 + H10 进程死亡恢复 `reused=3, redownloaded=7` |

说明：`2417695` 之后合入的 PR #176（测试夹具）、#178（统一工作台 IME 布局）未修改下载、复用、媒体编码核心逻辑；本轮已在当前构建重跑受 #178 影响的 UI 回归与当前构建的真实导出探测。
