# 10.4 v1.1 验收矩阵

720p / 1080p，真实背景、同源 LRC 和预览对照。边缘允许 2px，平坦色块每通道允许 24 级误差。输出时间误差最多一帧，音频起点检查一个 AAC 包内及解码内容同步。未测子项不能签收。

|门禁|必须核验|
|---|---|
|G1|交换顺序，背景、直播、顶层标记及画布解码取样|
|G2|有声/无声 × 保留/关闭，轨数、AAC、听感与同步|
|G3|非关键帧、B 帧、非整帧起点，首尾画面及音频偏移|
|G4|正负偏移、零偏移、历史行恢复、动画及同时间顺序|
|G5|横入竖、竖入横、Fit/Crop、偏心、邻接、旋转、贴边|
|G6|取消竞态、无进展、取消超时、杀进程、空间不足、编码失败与重试|
|G7|20/24/60/VFR/空洞到30，排序 PTS、帧数、时长、弹幕回调和画面|
|G8|B 空洞前中后画面、音频及 LRC，不删时间|
|G9|替换、清缓存、URI 权限、快照与终态释放|
|G10|MP4 全解码、Seek、ExoPlayer、剪映实导|
|G11|旧项目、带视频选纯弹幕、9.2 输出与取消|
|G12|1/5 分钟、完整 B 约423秒、长素材中段短片，两档分辨率|

## 真机复现

仅使用调试测试包。测试类位于 `app/src/androidTest/java/com/pockt48/lrc_to_cc_video/experiment/`。不带对应参数时 Assume 跳过。以下命令假设全新的门禁目录、已安装匹配的 debug 包，环境变量 B 指向已核验的 150125644 字节样本 B。测试夹具不可覆盖已有媒体，复跑换新 ID。运行前确认空间充足。保留所有产物在 files/g104，不发布相册。

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
pkg=com.pockt48.lrc_to_cc_video.debug
adb shell run-as "$pkg" mkdir files/g104
adb shell -T "run-as $pkg sh -c 'cat > files/g104/b.mp4'" < "$B"
run_gate_test() {
    test_class=$1
    shift
    adb shell am instrument -w -e class "com.pockt48.lrc_to_cc_video.experiment.$test_class" "$@" "$pkg.test/androidx.test.runner.AndroidJUnitRunner"
}
run_gate_test CompositionFixtureTest -e fixtures104 yes
run_gate_test CompositionGateTest#measureComposition -e gate104 gap -e startUs 135000000 -e durationMs 10000
run_gate_test CompositionOverlayTest -e compare104 gap -e startUs 135000000 -e gap yes
run_gate_test CompositionPlaybackTest#rendersBeforeAndAfterSeek -e play104 gap
adb exec-out run-as "$pkg" cat files/g104/gap-result.mp4 > gap.mp4
python3 docs/optimization/phase-10.4/verify.py gap.mp4 720 10000 --audio
python3 docs/optimization/phase-10.4/compare_b.py "$B" gap.mp4 --gap
```

**判定**。仪器化成功表示采集完成。必须另查 Gate104 日志、独立验片和预览比对。verify.py 用 ffprobe 逐包检查排序后展示时间（30fps 总偏差上限 100µs）、轨道起止和帧数，用 ffmpeg 全解码和首帧取样。失败返回非零。compare_b.py 需要 NumPy，仅适用本次 720p Crop 的 B 片段，默认起点 1012345µs，--gap 起点 135s。波形相关低、静音、重复画面均不能单凭最优匹配判同步。两脚本仅读取产物，媒体合成全部在手机运行。

|measureComposition 参数|覆盖|
|---|---|
|order=video / background / clock（默认）|两种叠放及透明时钟，统一蓝底红标|
|source=b / silent20 / silent24 / silent60|无声夹具重新打输入 PTS，24 带 90° 矩阵，非原生相机素材|
|height=720 / 1080，fit=yes，narrow=yes|Fit 或默认 Crop，窄竖区贴边。验片传 --layout fit 或 narrow|
|startUs=0，durationMs=60000 / 300000 / 423299|1、5 分钟和完整 B，默认片段 1012345µs 起 3000ms|
|keep=no，audioCopy=yes|移除音轨或额外诊断直通，默认存在原声时保留并允许转码|
|offsetMs=-250 / 0 / 250|与 CompositionOverlayTest 传相同值，默认 +250|
|cancelMs=2000，durationMs=60000|正常取消|
|stallMs=1600 或 stallMs=9000 加 expectBlocked=yes|启动前人为占用 Looper，注入时停滞阈值缩至 1s，取消仍等 5s。另一次进程调用 recoverAfterOwnerExit 传 recover104=原ID|
|source=disposable，unlinkFixture=yes|仅对单独准备的可丢弃副本，打开描述符后删除目录项|
|source=long，lrc=yes，startUs=2900123456，durationMs=6000|先放 A 的 long.ts 与 long.lrc，再用 CompositionPlaybackTest#prepareLongReplay 传 long104=yes，调用 10.2 生产 remux|
|hold=yes|视频 item 串 `Crop` → `FrameCache(2)` → `PreviousFrameEffect`，item 起点前移，输出 tick 取前驱帧，视频不 `setFrameRate(30)`。见 [06](06-aac-and-frame-poc.md)|
|singlePending=yes|仅 API 31+ 包装 `DefaultDecoderFactory`，覆盖 `getMaxPendingFrameCount()=1`，消除 0 起点启动丢帧|
|warm=yes|提前至少 500ms 找前一同步帧预滚；0 起点无预滚空间，不得启用|

`hold`、`singlePending` 可与 `audioCopy` 叠加，联合参数为 `audioCopy=yes hold=yes singlePending=yes`。联合组取帧复验用 `verify_hold.py`（按显示 PTS 选前驱画面，缩至 96×64 灰度并排除红标列，阈值 3）与 `verify_full_b.py`（全片流式逐帧）。`verify.py` 的轨道 duration 检查不能替代 `start_time + duration` 终点校验。

## 生产引擎复跑（P1 引擎内核）

`CompositionEngineTest` 直接调用生产 `Media3ExportEngine.encodeComposition`，用与 G5 相同的 B 样本核对区域几何与产物，因此不依赖 `experiment/` 的实验构造。夹具与命令：

```sh
pkg=com.pockt48.lrc_to_cc_video.debug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
# 夹具 files/g104/b.mp4 必须为 150125644 字节，产物 ID 每次新建
adb shell am instrument -w \
  -e class "com.pockt48.lrc_to_cc_video.data.export.engine.CompositionEngineTest" \
  -e compositionEngine c103 "$pkg.test/androidx.test.runner.AndroidJUnitRunner"
adb exec-out run-as "$pkg" cat files/g104/c103-left.txt
adb exec-out run-as "$pkg" cat files/g104/c103-right.txt
```

用例为左半区 `(0,0.125)-(0.5,0.875)` 与右下角 `(0.5,0.5)-(1,1)`，各取区域内 9 点、区域外 5～7 点，要求区域内无背景色、区域外全为背景色，并校验时长 3000±120ms、画布 1280×720、进度单调。

**锚点 Y 轴必须取反**。`StaticOverlaySettings.setBackgroundFrameAnchor` 按 NDC 解释，x 向右为正、y 向上为正，而区域边界是自上而下的像素坐标。原公式 `(top+bottom)/h - 1` 在右下区实测把画面画到 y=0…360（应为 y=360…720），x 方向正确。生产公式为 `anchorX = (left+right)/w - 1`、`anchorY = 1 - (top+bottom)/h`。冻结门禁只用垂直居中的区域，`anchorY` 恒为 0，故未暴露该缺陷。

## G6 / G9 可靠性补测

`Gate104ReliabilityTest` 用 `-e gate104r <id> -e case <name>` 驱动，`id` 需匹配 `[a-zA-Z0-9_]+` 且每次新建（`createNewFile()` 冲突即失败）。

```sh
pkg=com.pockt48.lrc_to_cc_video.debug
run() { adb shell am instrument -w -e class "com.pockt48.lrc_to_cc_video.experiment.Gate104ReliabilityTest" -e gate104r "$1" -e case "$2" "$pkg.test/androidx.test.runner.AndroidJUnitRunner"; }
run g61c encoderUnavailable -e encMode strict   # 关闭编码器回退，7680×4320 → 4001
run g62a outputUnwritable                       # 输出路径为目录 → EISDIR / 7001
run g63a killDuringWrite                        # 预期 instrumentation 中断；随后恢复
adb shell am instrument -w -e class "com.pockt48.lrc_to_cc_video.experiment.CompositionGateTest#recoverAfterOwnerExit" -e recover104 g63a "$pkg.test/androidx.test.runner.AndroidJUnitRunner"
run g64a concurrentCancel                       # 双线程同时 cancel
run g91a cacheCleanupKeepsLease                 # fd 租约 + 删除整个缓存目录
run g92a projectSwitch                          # 两素材交替导出
run g93a uriWithoutGrant                        # 未授权 content URI → 2005
run g94a templateReplacedMidTask -e durationMs 300000
```

判据：`encoderUnavailable` 必须出现 `ERROR_CODE_ENCODER_INIT_FAILED` 且 partial 0 字节已删；`outputUnwritable` 必须出现 `ERROR_CODE_MUXING_FAILED` 且目标仍为目录、无 result；`killDuringWrite` 恢复后 partial 与 png 必须消失且 journal 为 `interrupted`；`concurrentCancel` 必须两次 cancel 均返回、字节数停止增长、无 result；`cacheCleanupKeepsLease` 必须在源与缓存根均消失后仍导出成功；`projectSwitch` 两份产物分辨率必须不同且首份未被改写；`uriWithoutGrant` 必须得 `ERROR_CODE_IO_FILE_NOT_FOUND` 且无残片；`templateReplacedMidTask` 需在电脑端取 t≈0.5s/150s/299s 背景像素，必须保持原色。

**G6 编码器回退注意**：Media3 `DefaultEncoderFactory` 默认 `enableFallback`/`enableFormatFallback` 为 true。不关闭回退时，超规格尺寸与不可用 MIME 会被静默降级（实测 7680×4320 → 3840×2160 H.264，`video/av01` → HEVC），`encoderUnavailable` 无法注入且会「成功」。必须传 `encMode=strict`。

**G6 磁盘耗尽**：无 root 无法安全注入真实 ENOSPC，不填分区；以 `outputUnwritable` 的 EISDIR 作等价写入失败覆盖，真实 ENOSPC 记为未验证。

**G9 缓存清理**：以 `deleteRecursively` 删除 `cacheDir` 子目录等价模拟系统清理器，未触发真实 `onTrimMemory`/JobScheduler，记为限制。
