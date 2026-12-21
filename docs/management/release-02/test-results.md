# 自动化测试与构建结果

## 1. 环境

- macOS（宿主机），JDK 25（JDK 20 运行 Gradle 9.6.0 守护进程由项目 wrapper 解析）、Android SDK `compileSdk/targetSdk=37`、本地校验使用 `$ANDROID_HOME/build-tools/36.0.0`（本机 37.0.0 目录无二进制）。
- 设备：HUAWEI NOH-AN00 / Android 12 / API 31 / HarmonyOS 4.2；Debug 测试包 `com.pockt48.lrc_to_cc_video.debug`。
- ffmpeg/ffprobe 8.1（宿主机媒体验证）。

## 2. 必须执行的 Gradle 门禁

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:lintRelease --console=plain
```

结果：**BUILD SUCCESSFUL in 2m 57s**（`GRADLE_EXIT=0`；含 Finalizing 校验进展上报修复后的最终复跑）。

| 项 | 结果 |
|---|---|
| `:app:assembleDebug` | PASS |
| `:app:assembleDebugAndroidTest` | PASS |
| `:app:testDebugUnitTest` | **PASS：132 个测试类 / 994 个用例，0 failures、0 errors、0 skipped**（含新增 `ExportStallDetectorTest` 8、`BackgroundExportAdvisoryTest` 2） |
| `:app:lintDebug` | **PASS：0 errors / 143 warnings / 1 hint**（未禁用检测器、未新增基线） |
| `:app:lintRelease` | **PASS：0 errors / 142 warnings / 1 hint** |
| `:app:testReleaseUnitTest` | **N/A**：当前工程 Gradle 任务列表未生成该任务（仅 `testDebugUnitTest`），未用其他任务冒充，已如实记录（与 `build-verification.md` 一致） |

未删除或弱化任何既有测试；未全局关闭 R8/Lint/安全限制。

## 3. Release 构建与签名门禁

| 场景 | 结果 |
|---|---|
| 无签名请求 `:app:assembleRelease` | FAIL（预期）：配置阶段明确提示签名缺失，未产包 |
| 部分环境变量 | FAIL（预期）：提示配置不完整 |
| keystore 文件不存在 | FAIL（预期）：提示文件不存在/不可读 |
| 最终源码临时测试签名 `:app:assembleRelease :app:bundleRelease -PmukeVersionCode=4 -PmukeVersionName=1.0.3-release02-test` | **BUILD SUCCESSFUL in 2m 33s**；`verify_release_artifacts.sh` 全部断言 PASS（详见 build-verification.md） |

## 4. 真机设备测试执行记录

| 测试 | 参数/说明 | 结果 | 耗时 |
|---|---|---|---:|
| `ExportWakeLockDeviceTest` + `ExportJournalTest` + `ExportArtifactVerifierTest` + `Phase105MediaSpecsDeviceTest` | 组合运行（4 类，19 用例） | **OK (19 tests)** | 8.8s |
| `ExportArtifactVerifierTest` + `ExportCoordinatorGateTest`（修复后复跑） | 20 用例（含校验进展回调 >0 断言） | **OK (20 tests)** | 9.7s |
| `ExportCoordinatorEngineTest` 恢复/取消/重复提交/缺失素材 6 用例组合 | 修复后复测两次 | **OK (6 tests)** | 11.2s |
| `ExportCoordinatorEngineTest#restoreDeletesPendingGalleryRecordLeftByKilledProcess,#restoreMarksActiveRecordAsInterrupted` | 恢复/清理 pending 记录 | **OK (2 tests)** | 0.28s |
| `Phase105ExportKillRecoveryDeviceTest`（phase1 强杀 → phase2 恢复） | `-e phase105KillPhase 1` → `Process.killProcess`；`-e phase105KillPhase 2` | **PASS**（阶段 2 `OK (1 test)`） | 2.2s |
| `Phase105ExportKillRecoveryDeviceTest`（reboot 变体，脚本 `run_reboot_recovery.sh`） | 阶段 1 `-e phase105KillMode reboot` + 整机 `adb reboot` → 开机后阶段 2 | **PASS**（阶段 2 `OK (1 test)`） | 2.1s |
| `AiClipRecoveryDeviceTest`（phase1 强杀 → phase2 恢复） | `-e ai03RecoveryPhase 1/2` | **PASS**（阶段 2 `OK (1 test)`，3 片段中仅重试未完成 2 段） | 6.4s |
| `Ue07ProjectExportDeviceTest` 合并/分别/非整帧对齐 | 3 用例 | **OK (3 tests)** | 14.5s |
| `Release02ExportStabilityDeviceTest#probe1080p60Capability` | 设备能力探测 | **PASS**：`supported1080p60=true`（OMX.hisi） | — |
| profile `30s720p30_front` | 纯弹幕基础（修复后回归复跑） | **OK (1 test)** | 8.6s（导出） |
| profile `3m1080p30_composition_audio` | 原片合成+原声 | **OK (1 test)** | 86.4s（导出） |
| profile `10m1080p30_composition_audio` | 原片合成+原声 | **OK (1 test)** | 292.0s（导出） |
| profile `10m1080p30_foreground` | 纯弹幕 10m 1080p | **OK (1 test)** | 283.0s（测试） |
| profile `30m720p30_foreground` | 纯弹幕 30m 720p | **OK (1 test)** | 485.3s（导出） |
| profile `10m1080p60_foreground` | 纯弹幕 10m 1080p60 | **OK (1 test)** | 563.5s（测试） |
| profile `30m1080p30_foreground` | 纯弹幕 30m 1080p | **OK (1 test)** | 854.0s（测试） |
| `Release02FreezeRecoveryDeviceTest#frozenScreenOffExportFailsSafelyAndAllowsRetry` | 脚本 `run_freeze_recovery.sh 300`，熄屏 301s 后唤醒 | **OK (1 test)** | 316.0s |

补充设备验证（非 instrumentation 自动化）：

| 项 | 结果 |
|---|---|
| Release 临时签名 v1 全新安装/启动/导入/720p30 合成导出/相册发布/通知权限（R8 生效） | PASS（见 build-verification.md 第 4 节与 screenshots/） |
| Release 临时签名 v1→v2 覆盖升级、`firstInstallTime` 保持、项目/作品保留 | PASS（仅临时签名机制验证，见 upgrade-report.md） |
| Release 导出文件宿主机 ffprobe/ffmpeg | PASS（30.000s、H.264 1280×720@30 900 帧、AAC 1292 帧、`ffmpeg_decode=OK`） |
| 最终源码临时签名 v4 APK/AAB | 静态签名/对齐/权限/Manifest/BuildConfig/ABI/哈希全部 PASS；未覆盖安装设备上的临时 v2（签名不同），运行主链路由 v2 冒烟与 Debug 真机测试覆盖 |

## 5. 测试过程观察与处理

1. `ExportCoordinatorEngineTest` 中恢复/取消/重复提交/缺失素材 6 个用例组合首次运行后曾出现 instrumentation 进程未自行退出的环境性挂起；在保持屏幕唤醒与主界面可见后复测两次均 `OK (6 tests)`（11.2s）干净退出，无需修改生产服务逻辑。生产 `ExportService` 在 30 分钟导出、冻结恢复、强杀测试中均正常 `stop` 并有 `PassThroughStats`/`AppBgModeMgr stop` 记录。
2. 首次 5 分钟熄屏冻结运行：生产卡死检测已正确归类 `Failed(Timeout)`，测试失败仅因断言用 `dumpsys power` 历史 ACQ 日志误判 WakeLock 仍持有；修正为只检查活跃 `Wake Locks:` 区段（同时脚本增加宿主机连续 logcat 采集）后复跑 `OK (1 test)`。
3. `ExportStallDetectorTest` 在加入心跳 gap 检测后旧用例未按 10s 心跳周期驱动时钟导致误判，已按真实运行方式（每 10s 心跳、进度/输出变化）修正测试；本轮补充 `verificationActivityKeepsSlowFinalizingAliveButDetectsTrueHang` 后 8/8 PASS，生产阈值与判定逻辑未放宽。
4. 本轮修复：长视频 Finalizing 全量解码校验在慢速设备上可能超过 180s，原检测器仅依据进度%/输出大小会误判卡死。已让 `ExportArtifactVerifier` 将容器扫描（每 1024 sample）与 FFmpeg 解码 `onProgress` 通过 `onActivity` 回传 `ExportStallDetector`，刷新活跃时间但不改对外进度；真正失去进展仍超时失败。已通过 JVM 单测、设备 `ExportArtifactVerifierTest` 回调断言与 30s 真机导出回归验证。

## 6. 未执行/未验证

- `testReleaseUnitTest`：工程无该任务（N/A）。
- GitHub Actions 远程实跑（缺正式 Secrets/人工授权）；本地已验证等效 Gradle/工具步骤。
- 真机 10m 1080p30 后台不间断 / 30m 熄屏不间断（OEM 冻结 BLOCKED）；15 分钟熄屏未重复执行。
- 其他厂商真机、真实满盘中途 ENOSPC、MediaStore insert/update 直接注入、Release 包剪映/分享/系统播放器/真实 AI 历史手工走查。
