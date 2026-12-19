# NOH-AN00 B-05 真机取证与内置 Registry 批准记录（2026-12-19）

关联：UX-03-03-B-05、QUALITY_GATES 设备验证名单、AI-INT G3/G4 准备。  
本次仅新增 NOH-AN00 720p@30 PureDanmu / Composition 两条已审核真机记录；不开放 1080p、24/25/50/60 FPS 或其他设备。

## 1. 基线与环境

| 项 | 值 |
|---|---|
| 取证基线 | Android main `c4992854ec77b5bba0a870e57255a881319369bd`（Debug + AndroidTest APK 由该提交构建；本批准提交仅修改 Registry 记录与文档/测试断言，不改导出引擎） |
| 设备 | HUAWEI NOH-AN00（Android 12 / API 31，1344×2772；完整设备序列号不在仓库记录） |
| 系统 | HarmonyOS `NOH-AN00 4.2.0.196(C00E182R6P6)` |
| Build fingerprint | `HUAWEI/NOH-AN00/HWNOH:12/HUAWEINOH-AN00/104.2.0.196C00:user/release-keys` |
| 媒体环境 | Media3 `1.11.1`，`pipelineVersion=1` |
| AVC 编码器枚举 | `OMX.google.h264.encoder`(SW)、`OMX.hisi.video.encoder.avc`(HW)、`c2.android.avc.encoder`(SW) |
| 实际捕获编码器 | `OMX.hisi.video.encoder.avc`（hardwareAccelerated=true） |

## 2. 真机取证（真实设备、隔离本地夹具，无网络/模型调用）

命令模板（通过当前连接设备执行；b05Id 等参数如下）：

```sh
adb shell am instrument -w -r \
  -e class com.pockt48.lrc_to_cc_video.data.export.B05AcceptanceTest#runExportCell \
  -e b05Id <taskId> -e b05Width 1280 -e b05Height 720 -e b05Fps 30 \
  -e b05DurationMs 2000 -e b05Mode <puredanmu|composition> -e b05Engine media3 \
  -e b05Path B -e b05KeepAudio yes -e b05StartUs 0 \
  [-e b05Source drift_30s.mp4] -e b05ArchiveArtifact no -e b05SampleIntervalMs 1000 \
  -e b05EvidenceRef docs/optimization/ux-03-03-b-05/evidence/perf/<taskId>/result.json \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
```

| 项 | PureDanmu | Composition |
|---|---|---|
| taskId | `noh-main-720p30-pure-B` | `noh-main-720p30-comp-B` |
| 输入 | 1280×720@30，2000ms，startUs=0，keepAudio=yes，path B，时间线弹幕 | 同上，加 `drift_30s.mp4` 原片合成 |
| 结果 | **PASS**（`OK (1 test)`） | **PASS**（`OK (1 test)`） |
| generatedAtUtc | `2026-12-19T14:38:16.023Z` | `2026-12-19T14:38:07.128Z` |
| verifiedAtUtc | `2026-12-19T14:38:16.032Z` | `2026-12-19T14:38:07.138Z` |
| 容器验证 | passed=true | passed=true |
| FFmpeg 完整解码 | passed=true | passed=true |
| 相册发布可读 | true | true |
| 临时文件清理 | deleted=true | deleted=true |
| 结果文件 | `evidence/perf/noh-main-720p30-pure-B/result.json` | `evidence/perf/noh-main-720p30-comp-B/result.json` |
| result.json SHA-256 | `72377273f1da5b6cd0957b75d71eba39cd80e0f03686055cc390be6e172a358b` | `4e3afd7080c1903cc6425e7817ea1ab560aa65755b36d7de87d4271384bf981b` |
| 运行日志 | `run.log`、`logcat.txt` 同目录 | 同目录 |

说明：`candidateRegistryRecord` 中的 `status=PENDING_HUMAN_REVIEW` 是 B-05 用例默认输出；人工审核结果以本文件与内置 Registry 记录为准。

## 3. 人工审核结论（2026-12-19）

- 按项目所有者指示，将当前连接的 HUAWEI NOH-AN00 纳入验证名单，并在核对上述真实设备取证结果后批准加入内置 `BuiltinVerifiedRegistrySource`。
- 批准记录（共 2 条，均 1280×720@30，证据引用上表 result.json）：
  1. `ExportMode.PureDanmu`，`verifiedAtUtc=2026-12-19T14:38:16.032Z`
  2. `ExportMode.Composition`，`verifiedAtUtc=2026-12-19T14:38:07.138Z`
- 设备/环境匹配必须完全一致：`HUAWEI / NOH-AN00 / API 31`、上述 fingerprint/编码器列表、Media3 1.11.1、pipeline 1，实际编码器 `OMX.hisi.video.encoder.avc`(HW)。
- 未批准：1080p、24/25 FPS、50/60 FPS、其他设备/其他 fingerprint/其他编码器组合。
- 正式内置 Registry 更新后：记录数 **4**（vivo V2463A + HUAWEI NOH-AN00 各 2 条），schemaVersion 1，内容哈希 `1fab1b8ed39effb6b2cec84190970fda44848464a04186c4fc3671283d58b212`。

## 4. 代码与回归验证（批准提交）

- 修改：`BuiltinVerifiedRegistrySource.kt`（新增 NOH-AN00 设备/环境/编码器与 2 条记录）、`BuiltinVerifiedRegistrySourceTest.kt`、`CapabilityHiltInjectionTest.kt`、`BootstrapVerificationTest.kt`（新哈希/4 条/批准设备集合断言）。
- JVM：`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug --console=plain` → **BUILD SUCCESSFUL**；**796 tests / 0 failed / 0 skipped**；Lint **0 errors**（121 issues：120 warnings + 1 hint）。
- 当前 NOH-AN00 设备：运行 `CapabilityHiltInjectionTest` + `BootstrapVerificationTest` → **OK (11 tests)**；证据 `evidence/device/noh-registry-update-tests-20261219.log`。
- 未执行真实 ASR/LLM/OSS 调用；不涉及费用；未部署。
