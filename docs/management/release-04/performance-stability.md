# RELEASE-04 性能与稳定性记录

- 执行日期：2026-12-22
- 设备：OPPO PGFM10 / Android 16 / API 36 / ColorOS V16.0.0（12GB RAM / MTK / `c2.mtk.avc.encoder` / 约 140GiB 可用）
- 采样方式：导出期间每 5s 通过 adb 采集 `dumpsys meminfo <pid>`（TOTAL PSS、Java Heap、Native Heap）、`dumpsys battery`（temperature，0.1°C）、`dumpsys thermalservice`（Thermal Status）、`df -k /data`。
- 原始数据：`evidence/performance/perf-3m-clean.csv`（11 点，18:10:01–18:11:05）、`perf-10m-clean.csv`（35 点，18:11:10–18:14:20）、`perf-30m-clean.csv`（100 点，18:14:33–18:23:45）；设备端摘要 `evidence/performance/*.txt`。

## 1. 采样总览（按导出时间窗口裁剪）

| 场景 | 导出耗时 | 实时倍率 | 输出 | 外部采样 PSS 起→峰→终 | Java 峰值 | Native 起→峰→终 | 电池温度峰值 | Thermal Status | `/data` 剩余变化 |
| --- | ---: | ---: | ---: | --- | ---: | --- | --- | --- | --- |
| 30s 720p30 纯弹幕 | 9.164s | 3.27× | 2.25 MB | 未采集（冒烟） | — | — | — | — | — |
| 3m 1080p30 合成+原声 | 58.128s | 3.10× | 35.87 MB | 147,592 → **370,702** → 221,655 kB | 50,540 kB | 40,304 → 116,908 → 110,188 kB | 35.2°C | 0（None） | -34.5 MB |
| 10m 1080p30 纯弹幕 | 186.457s | 3.22× | 128.48 MB | 192,440 → **240,678** → 210,856 kB | 27,540 kB | 40,888 → 105,172 → 105,172 kB | 36.5°C | 0 | -123.2 MB |
| 30m 720p30 纯弹幕 | 544.293s | 3.31× | 190.33 MB | 118,750 → **205,237** → 137,379 kB | 34,584 kB | 21,380 → 76,380 → 25,248 kB | 36.9°C | 0 | -365.5 MB |

- 说明：外部采样通过 `pidof` 定位调试包进程，包含 instrumentation 测试框架与测试自身内存，因此 3m 合成场景峰值最高（解码 + 编码 + 音频混合 + 测试校验）；30m 长导出峰值 205MB、终态 137MB，无持续增长。
- 3m/10m/30m 合成或长视频的设备端 summary 记录：30s PSS 116,967 → 140,199 kB（Native 21,457 → 28,712）；3m summary 未记录 memoryStart/End（以外部采样为准）；10m PSS 116,049 → 134,252 kB（Native 21,478 → 25,492）；30m PSS 117,035 → 136,720 kB（Native 21,382 → 25,457）。设备端 summary 在导出前后采样，排除测试框架干扰后数值更低。
- `/data` 变化与产物体积量级一致（3m 35.9MB；10m 128.5MB；30m 190.3MB 输出 + 同体积证据拷贝 ≈ 380MB），导出结束后无异常空间占用残留。
- 全程 Thermal Status = 0（None），电池温度 ≤ 36.9°C，无热限制、无 OOM、无 ANR、无进程异常退出；输出帧率恒定 30fps。
- 速度趋势：30s→3m→10m→30m 实时倍率稳定在 3.10–3.31×，30m 未出现编码速度严重下降。
- 导出结束后采样 PID 消失，无残留测试进程；导出期间常亮/持锁与终态释放由 `ExportWakeLockDeviceTest`（真机 OK）和 `ExportJournalTest`/`ExportCoordinatorGateTest` 覆盖。

## 2. 编码器与产物质量

- 编码器：`c2.mtk.avc.encoder`（Alias `OMX.MTK.VIDEO.ENCODER.AVC`）；输出 H.264 Main/High 级别的常规 H.264 码流（具体 profile 见 verify txt），MP4 容器标准 `stts/stss`（30fps 恒定，media timescale 90000，delta 3000）。
- 4 个代表产物全部通过宿主机 `ffmpeg -v error -xerror -f null -` 全量解码、PTS 单调、帧数精确、无黑段，详见 [media-verification.md](media-verification.md)。

## 3. 资源清理与未验证

- MediaStore 中调试测试遗留的 `ai03-batch-*` 视频已清理（查询为 0）；调试包私有外部目录保留的 4 个大 MP4 拷贝（约 356MB，位于 `Android/data/com.pockt48.lrc_to_cc_video.debug/files/`）仅用于本机复核，未入库、不在相册；可在测试结束后清理调试包数据。
- 未采集：GC 次数/停顿、文件描述符趋势、GPU 使用率、编码器内部队列状态（可用 perfetto/simpleperf 补测）。
- 未执行：同一进程连续 10 次短视频 / 连续 5 次原声合成 / 多批次片段的专项趋势脚本（**NOT TESTED**）。
- 未执行：60/120/180 分钟、1080p60、30m 1080p 合成的真机完整编码（**NOT TESTED**）。
- 未执行：华为 NOH-AN00、iQOO Neo 10 的性能与温控（**NOT TESTED**）。
