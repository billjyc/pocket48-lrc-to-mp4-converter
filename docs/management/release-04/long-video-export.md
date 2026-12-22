# RELEASE-04 长视频导出与性能稳定性

- 执行日期：2026-12-22
- 设备：OPPO PGFM10 / Android 16 / API 36 / ColorOS V16.0.0（MTK 平台，12GB RAM，约 140GiB 可用存储，`c2.mtk.avc.encoder`）
- 构建：Debug（基线 `d83f805` + 本轮测试修改）；`engine=Media3`（`Release02ExportStabilityDeviceTest` 显式写入）
- 测试入口：`adb shell am instrument -w -e class com.pockt48.lrc_to_cc_video.data.export.Release02ExportStabilityDeviceTest#matrixProfile -e release02Profile <profile> com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner`
- 结论：OPPO 前台长视频 **C01/C02/C03/C04 PASS**；C05（30m 1080p 合成）及 60/120/180 分钟、1080p60 **NOT TESTED**（超本轮执行预算，不为通过测试修改产品上限）。

## 1. 矩阵实际执行结果（OPPO）

| 编号 | 时长 | 分辨率/帧率 | 场景 | 实际执行 | 导出耗时（设备内） | 实时倍率 | 输出大小 | 帧数 | 结果 |
| --- | --- | --- | --- | --- | ---: | ---: | ---: | ---: | --- |
| C01 | 30s | 720p@30 | 纯弹幕前台冒烟 | PASS | **9.164s** | 3.27× | 2.25 MB | 900 | PASS |
| C02 | 3m | 1080p@30 | 完整合成 + 原声 | PASS（测试总耗时 61.6s） | **58.128s** | 3.10× | 35.87 MB | 5,400 | PASS |
| C03 | 10m | 1080p@30 | 纯弹幕持续编码前台 | PASS（测试总耗时 189.6s） | **186.457s** | 3.22× | 128.48 MB | 18,000 | PASS |
| C04 | 30m | 720p@30 | 纯弹幕长时间运行前台 | PASS（测试总耗时 547.7s） | **544.293s** | 3.31× | 190.33 MB | 54,000 | PASS |
| C05 | 30m | 1080p@30 | 完整合成 | 未执行 | — | — | — | — | NOT TESTED |
| C06 | 60m | 720p@30 | 长回放 | 未执行 | — | — | — | — | NOT TESTED |
| C07 | 60m | 1080p@30 | 长时间合成 | 未执行 | — | — | — | — | NOT TESTED |
| C08 | 120m | 720p@30 | 超长素材 | 未执行 | — | — | — | — | NOT TESTED |
| C09 | 180m | 720p@30 | 极长时间轴 | 未执行 | — | — | — | — | NOT TESTED |
| C10/C11 | 3m/10m | 1080p@60 | 高帧率 | 未执行（本轮未跑 `probe1080p60Capability`） | — | — | — | — | NOT TESTED |
| C12/C13 | 多片段 | 720p/1080p@30 | 分别/合并导出 | PASS（`Ue07ProjectExportDeviceTest` 7、`ExportClipTest`、`ExportArtifactVerifierTest` 9 等 41 项） | 见日志 | — | — | — | PASS |
| C14 | AI 片段 | 720p/960×540 | Fake AI 批量导出 | PASS（`AiClipBatchExportDeviceTest` 4、`Ai03CloseoutDeviceTest` 1） | — | — | — | — | PASS |

- 每个 profile 的设备端摘要：`evidence/performance/30s720p30_front.txt`、`3m1080p30_composition_audio.txt`、`10m1080p30_foreground.txt`、`30m720p30_foreground.txt`。
- 设备端日志：`evidence/test-logs/oppo-profile-30s.log`、`oppo-profile-3m-composition.log`、`oppo-profile-10m.log`、`oppo-profile-30m.log`。
- 产品时长上限保持 240 分钟（`VideoStyle`）；超长/上限边界的帧数、PTS、尾段计算由 JVM 1139 项中的既有 20/60/240 分钟用例覆盖，未因测试修改上限。

## 2. 性能监控（高频采样 5s）

采样脚本：每 5s 采样 `dumpsys meminfo`、`dumpsys battery`、`dumpsys thermalservice`、`df -k /data`、`pidof`；按各 profile 导出时间窗口裁剪后的 CSV 归档为 `evidence/performance/perf-3m-clean.csv`、`perf-10m-clean.csv`、`perf-30m-clean.csv`。

| 场景 | 采样点数 | PSS 起始 → 峰值 → 终态 | Java Heap 峰值 | Native Heap 起→峰→终 | 电池温度峰值 | Thermal Status | `/data` 剩余变化 |
| --- | ---: | --- | ---: | --- | --- | --- | --- |
| C02 3m 1080p 合成 | 11 | 147.6 → **370.7** → 221.7 MB | 50.5 MB | 40.3 → 116.9 → 110.2 MB | 35.2°C | 0（None） | -34.5 MB |
| C03 10m 1080p 纯弹幕 | 35 | 192.4 → **240.7** → 210.9 MB | 27.5 MB | 40.9 → 105.2 → 105.2 MB | 36.5°C | 0 | -123.2 MB |
| C04 30m 720p 纯弹幕 | 100 | 118.8 → **205.2** → 137.4 MB | 34.6 MB | 21.4 → 76.4 → 25.2 MB | 36.9°C | 0 | -365.5 MB |

- 设备内摘要（更准确反映导出前后进程内测量）：
  - 30s：PSS 116,967 → 140,199 kB；Native 21,457 → 28,712 kB；输出 2.25MB；
  - 3m（合成 profile 未写 memoryStart/End，以外部 5s 采样为准）：PSS 峰值 370,702 kB（含测试与系统进程瞬时），终态回落；输出 35.87MB；
  - 10m：PSS 116,049 → 134,252 kB；Native 21,478 → 25,492 kB；输出 128.48MB；
  - 30m：PSS 117,035 → 136,720 kB；Native 21,382 → 25,457 kB；输出 190.33MB。
- 温度全程 ≤ 36.9°C，Thermal Status 全程 0（None），无热限制、无 OOM、无 ANR、无进程异常退出。
- 导出结束后应用进程被测试框架回收（采样 PID 消失），未发现残留前台服务或 WakeLock（`wakeLockObserved=false` 在纯弹幕前台 profile 的采样口径下；导出期间常亮/持锁由 `ExportWakeLockDeviceTest` 真机验证，终态释放）。
- 磁盘剩余充足（全程剩余 > 146GB）；临时文件大小在导出结束时清理（证据目录中的拷贝为测试主动复制以做校验）。
- 编码器：`c2.mtk.avc.encoder`（OMX.MTK.VIDEO.ENCODER.AVC）；输出帧率恒定 30fps、帧间隔 33.333ms。
- 速度趋势：30s→3m→10m 实时倍率稳定在 3.1–3.3×，30m 无编码速度严重下降。

## 3. 多轮连续导出（C4）

- 本轮在同一测试设备/多次独立 instrumentation 进程内实际完成：30s、3m、10m、30m 及导出批 41 项（多片段分别/合并、AI 批量 3 段、取消、失败重试、校验）等多次导出；内存峰值未随 30m 长导出持续增长（终态低于峰值），无结果文件损坏。
- 同一应用进程内“连续 10 次短视频 / 连续 5 次原声合成 / 多批次片段”专项脚本未单独编排，记为 **NOT TESTED**（历史 RELEASE-01 D05 3 轮 FD/线程/PSS 有界回归仍为历史证据，不计入本轮）。

## 4. 性能与稳定性结论

- 前台 30s/3m/10m/30m 导出全部成功，产物经宿主机 ffmpeg 全量解码验证（见 `media-verification.md`）。
- 无内存持续增长、无热限制、无 OOM/ANR/崩溃、无编码速度衰减迹象。
- 后台/锁屏场景本轮未在 ColorOS 上单独注入；项目策略与提示为仅前台导出，切后台/锁屏安全中断。华为/iQOO 及 60 分钟以上真机编码仍需后续专项补测。
