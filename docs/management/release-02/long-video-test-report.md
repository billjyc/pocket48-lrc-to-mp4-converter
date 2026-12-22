# 长视频真机压力测试报告

## 1. 设备与编码能力

| 项 | 值 |
|---|---|
| 设备 | HUAWEI NOH-AN00（HUAWEI） |
| 系统 | Android 12 / API 31，HarmonyOS 4.2（`SWAP_Scene` 后台冻结策略） |
| 测试包 | `com.pockt48.lrc_to_cc_video.debug`（真实 ExportService / Media3 / MediaCodec） |
| 实际视频编码器 | `OMX.hisi.video.encoder.avc`（硬件 AVC，日志 `encoderCapture ... actualVideo=OMX.hisi.video.encoder.avc source=media3`） |
| 设备 1080p60 能力 | **支持**（`OMX.hisi.video.encoder.avc:720p60=true:1080p60=true`；`c2.android.avc.encoder`/`OMX.google.h264.encoder` 仅 720p60） |
| 素材 | 本地合成夹具 `long_30m.mp4`（30 分钟 1920×1080@30，含 AAC 原声，每 150s 参考音）与 `drift_30s.mp4`（30s 640×360，原片合成/多片段）；未访问真实直播/用户素材 |
| 设备存储 | 测试前可用约 165GB；未做填满存储等破坏性操作 |

执行方式：`docs/management/release-02/scripts/run_release02_profiles.sh <profile> /tmp/release02-media`，内部用 instrumentation 参数 `-e release02Profile <profile>` 选择场景；测试先写入 MediaStore 相册再复制到应用外部证据目录并清理相册记录。长视频测试开始前通过 `Instrumentation.startActivitySync(MainActivity)` 保持应用前台（HarmonyOS 会冻结无可视 Activity 的进程）。

## 2. 测试矩阵与结果

| # | 时长 | 分辨率/帧率 | 场景/模式 | 系统状态 | 结果 | 导出耗时 | 速度(相对实时) | 帧数 | 输出大小 | 内存 PSS(起→止) | 说明 |
|---:|---|---|---|---|---|---:|---:|---:|---:|---|---|
| 1 | 30s | 720p30 | 纯弹幕（无音轨） | 前台 | **PASS** | 7.9s | 3.8× | 900 | 1.92MB | 77.7→96.4MB | 基础回归；0 黑帧；ffmpeg 全解码 OK |
| 2 | 3m | 1080p30 | 原片合成+保留原声+弹幕 | 前台 | **PASS** | 86.4s | 2.08× | 5,400 | 25.8MB | 未采样 | 音视频轨 180.001s；尾部轨长差 1.5ms；原声参考音对齐 |
| 3 | 10m | 1080p30 | 原片合成+保留原声+弹幕 | 前台 | **PASS** | 292.0s | 2.05× | 18,000 | 91.5MB | 未采样 | 容器 600.004s；尾部轨长差 4.1ms；参考音 90/240/390/540s 精确对应源 150/300/450/600s |
| 4 | 10m | 1080p30 | 纯弹幕 | 前台 | **PASS** | 278.4s | 2.15× | 18,000 | 80.2MB | 101.8→126.0MB | PTS 0..599.967s 单调，0 黑帧，全解码 OK |
| 5 | 10m | 1080p30 | 纯弹幕 | 返回桌面（后台） | **BLOCKED（OEM 冻结）** | — | — | — | — | — | HarmonyOS `SWAP_Scene FREEZE activity:null` 冻结进程并回收 WakeLock；同源根因见 harmonyos-investigation；等价安全恢复见 #6/#10 |
| 6 | 10m | 1080p30 | 纯弹幕（冻结安全收敛） | 熄屏 301s + 返回前台 | **PASS（安全收敛）** | — | — | — | — | — | 冻结超 180s 后 `Failed(Timeout)`、清理临时文件、无半成品发布、3s 重试 `Saved` 且可读（实际提交 30m720p 任务，同流程） |
| 7 | 30m | 720p30 | 纯弹幕 | 前台 | **PASS** | 485.3s | 3.71× | 54,000 | 156.5MB | 101.8→116.3MB | 容器 1800s，PTS 单调无重复，54,000 帧全解码 OK，0 黑帧 |
| 8 | 30m | 720p30 | 纯弹幕 | 熄屏持续导出 | **BLOCKED（OEM 冻结）** | — | — | — | — | — | 系统策略限制，无法公开 API 解决；已由 5 分钟熄屏冻结恢复（#6）验证安全收敛 |
| 9 | 30m | 1080p30 | 纯弹幕 | 前台 | **PASS** | 848.7s | 2.12× | 54,000 | 247.65MB | 102.2→130.1MB | 容器 1800s；PTS 0..1799.967s 单调；全解码 OK；0 黑帧；测试总时长 854.0s |
| 10 | 10m | 1080p60 | 纯弹幕 | 前台 | **PASS** | 558.6s | 1.07×（64.5fps 编码） | 36,000 | 139.9MB | 100.8→117.3MB | 设备支持 1080p60；PTS 0..599.983s 单调，全解码 OK，0 黑帧 |
| 11 | 3m→ 实际 9.5s | 720p30 | 多片段合并（4 段，含非连续/重叠/尾部）+原声+弹幕 | 前台 | **PASS** | 测试 14.5s 含 3 用例 | — | 285 | 0.87MB | — | `Ue07ProjectExportDeviceTest`；顺序 `[19,22)→[9,12)→[11,13)→[28.5,30)`，PTS 0..9.4667s 单调 |
| 12 | 3s | 720p30 | 多片段分别导出（2 个独立文件）+负偏移+原声 | 前台 | **PASS** | 同上 | — | 45×2 | 0.48/0.44MB | — | 独立文件名不覆盖，各自 PTS 0..1.4667s 单调 |
| 13 | 3s | 720p30 | 非整帧对齐合并（累计 91 帧） | 前台 | **PASS** | 同上 | — | 91 | 0.51MB | — | 视频 3.0333s / 音频 3.0186s，差 14.7ms ≤ 既有 150ms 容差 |
| 14 | 2s | 720p30 | 静音合成（`videoKeepAudio=false`） | 前台 | **PASS** | 设备测试子项 | — | 60 | — | — | `ExportArtifactVerifierTest#compositionArtifactPassesFullVerification` 容器/帧数/全解码通过，无音轨 |

> 说明：设备仪器化测试在每个 profile 结束后删除相册 URI，仅保留外部证据副本；长视频矩阵只运行前台/后台/熄屏场景，不进行过热、过度耗电或破坏性压力测试。系统状态「应用切换」「熄屏 15 分钟」未独立重复运行：HarmonyOS 在无可见 Activity/熄屏时行为相同（系统冻结），5 分钟熄屏冻结已超过 180s 卡死阈值并验证安全收敛。

## 3. 30 分钟 1080p30 长视频稳定性结果

- 结果：**PASS**（测试 `Release02ExportStabilityDeviceTest#matrixProfile -e release02Profile 30m1080p30_foreground`，instrumentation `OK (1 test)`，Total time 854.014s）。
- 起止时间：设备 epoch `1797874855673` → `1797875704355`，导出耗时 **848.681s**（约 14.1 分钟，2.12× 实时）；期间持续前台、无 ANR、无卡死、无重启。
- 任务 ID：`20261222-014055-747-34a85ca6-d065-4bbc-8a49-57c61cb31f9b`；编码器 `OMX.hisi.video.encoder.avc`（Media3）。
- 输出：1920×1080@30，54,000 帧，1800.000s，`247,652,720 B`（约 236MB），SHA-256 `566b7d5e0c67f2c1bf911a324b35c86f878741ce0d7406e811479ba005a6fb18`，保存到相册 `幕刻_20261222_014055_747_34a85ca6.mp4`，无音轨（纯弹幕）。
- 内存：PSS 102,216KB → 130,137KB（+27.9MB），Native 12,375KB → 23,786KB，Graphics 稳定 5,628KB；无 OOM。
- 诊断：心跳每 10s 正常，编码阶段 `progress` 单调至 99%，`stalled=false`，`lastErrorType=none`；Finalizing 解码/容器校验耗时约 89s，期间心跳保持，未被误判卡死。
- 宿主机媒体验证：`ffmpeg -v error -xerror -f null -` 完整解码 OK；`nb_read_frames=54000`；视频 PTS 0..1799.966600s，`backwards=0`、`duplicates=0`、`max_gap=0`；0 黑帧；首/尾帧 YAVG 172/169.604、MD5 不同；详见 [media-verification.md](media-verification.md) 第 3 节。

## 4. 熄屏/后台稳定性结论

- **前台长导出**：30s / 3m / 10m / 30m（720p/1080p）及 10m 1080p60 均稳定完成，无 ANR、无永久卡死、无半成品发布；30m 前台内存增长约 15～25MB。
- **熄屏/后台（HarmonyOS）**：系统 `SWAP_Scene FREEZE` 导致长时间熄屏/后台无法不间断完成，标记 **BLOCKED**；应用侧已保证：
  1. 冻结 < 180s：恢复前台后继续并完成（实测 65s 冻结，总 96.9s 完成）；
  2. 冻结 ≥ 180s：解冻后首次心跳识别冻结 gap，归类 `Failed(Timeout)`，清理临时文件、不发布半成品、释放 FGS/WakeLock；短导出重试验证 `Saved` 可读（301s 冻结实测 PASS）；
  3. 导出页/批量页对严格后台管理厂商显示公开提示，明确“保持前台/失败可重试/已保存作品不删除”。
- **通知取消与中断重开**：自动化测试与进程强杀恢复 PASS（见 [failure-recovery-report.md](failure-recovery-report.md)）。

## 5. 未测试/受限项

| 项 | 状态 | 原因 |
|---|---|---|
| 熄屏 15 分钟连续导出 | **BLOCKED** | 同熄屏 5 分钟系统冻结策略；不重复长时间耗电 |
| 10m 1080p30 后台不间断完成 | **BLOCKED** | 无可见 Activity 即 `FREEZE activity:null` |
| 其余厂商真机（OPPO/vivo/小米/荣耀等） | **NOT TESTED** | 仅有华为 HarmonyOS 真机；OEM 提示逻辑有 JVM 单测 |
| 10m 1080p60 于软件编码器设备 | **NOT TESTED** | 本机仅硬件 `OMX.hisi` 支持 1080p60；不支持设备会写 `NOT_TESTED(device 1080p60 encoder unsupported)` 并安全返回 |
