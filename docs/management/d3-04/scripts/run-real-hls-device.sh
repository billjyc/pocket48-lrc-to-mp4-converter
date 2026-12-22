#!/usr/bin/env bash
# P2-01 真实 HLS 媒体端到端设备验收一键脚本：
# 1) FFmpeg 生成真实 m3u8/MPEG-TS 夹具并推送到设备应用外部目录；
# 2) 安装 Debug/AndroidTest APK，运行 RealHlsMediaDeviceTest（H01–H14，除 H10）；
# 3) 两阶段运行 RealHlsProcessDeathDeviceTest（H10：adb am force-stop 真实强杀进程后恢复）；
# 4) 拉取真实产物，主机 ffprobe/ffmpeg 全量验证。
#
# 用法：bash docs/management/d3-04/scripts/run-real-hls-device.sh
# 环境变量：FIXTURE_DIR（默认 /tmp/pocket48-d3-04-real-hls）、EVIDENCE_DIR、PACKAGE
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
cd "$ROOT"
FIXTURE_DIR="${FIXTURE_DIR:-/tmp/pocket48-d3-04-real-hls}"
EVIDENCE_DIR="${EVIDENCE_DIR:-docs/management/d3-04/evidence/review-fix-01/real-hls}"
PACKAGE="${PACKAGE:-com.pockt48.lrc_to_cc_video.debug}"
RUNNER="${PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner"
DEVICE_FILES="/sdcard/Android/data/${PACKAGE}/files"
mkdir -p "$EVIDENCE_DIR" "$EVIDENCE_DIR/outputs"

echo "== 1. 生成并推送真实 HLS 夹具"
bash docs/management/d3-04/scripts/generate-real-hls-fixtures.sh "$FIXTURE_DIR" | tee "$EVIDENCE_DIR/fixtures-generation.log"
adb shell "rm -rf '$DEVICE_FILES/d304-real-hls' && mkdir -p '$DEVICE_FILES/d304-real-hls'"
adb push "$FIXTURE_DIR/." "$DEVICE_FILES/d304-real-hls/" >/dev/null
adb shell "rm -rf '$DEVICE_FILES/d304-real-hls-out' '$DEVICE_FILES/d304-real-hls-state'"

echo "== 2. 构建并安装 APK"
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --console=plain > "$EVIDENCE_DIR/build-install.log" 2>&1
adb install -r app/build/outputs/apk/debug/app-debug.apk >> "$EVIDENCE_DIR/build-install.log" 2>&1
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >> "$EVIDENCE_DIR/build-install.log" 2>&1
adb shell input keyevent KEYCODE_WAKEUP || true

echo "== 3. 运行 RealHlsMediaDeviceTest（H01–H09、H11–H14）"
adb logcat -G 32M 2>/dev/null || true
adb logcat -c
adb shell am instrument -w -r \
  -e class com.pockt48.lrc_to_cc_video.data.replay.RealHlsMediaDeviceTest \
  "$RUNNER" > "$EVIDENCE_DIR/real-hls-device-instrument.log" 2>&1
grep -E "OK \(|FAILURES|Tests run" "$EVIDENCE_DIR/real-hls-device-instrument.log"
adb logcat -d | grep -E "REAL_HLS_(STATS|OUTPUT)" > "$EVIDENCE_DIR/real-hls-stats.log"

echo "== 4. 运行 H10 真实进程强杀恢复两阶段"
adb logcat -c
adb shell "rm -rf '$DEVICE_FILES/d304-real-hls-state'"
(adb shell am instrument -w -r \
  -e class com.pockt48.lrc_to_cc_video.data.replay.RealHlsProcessDeathDeviceTest#h10Stage1StartPartialAndWaitForKill \
  -e d304H10Stage start "$RUNNER" > "$EVIDENCE_DIR/h10-stage1-start.log" 2>&1 &)
ready=""
for _ in $(seq 1 150); do
  ready="$(adb shell "cat '$DEVICE_FILES/d304-real-hls-state/h10-ready.txt' 2>/dev/null" | tr -d '\r')"
  [ -n "$ready" ] && break
  sleep 0.2
done
if [ -z "$ready" ]; then
  echo "H10 start 阶段未到达 ready 标记" >&2
  tail -30 "$EVIDENCE_DIR/h10-stage1-start.log" >&2
  exit 1
fi
echo "$ready"
adb shell am force-stop "$PACKAGE"
sleep 2
adb shell am instrument -w -r \
  -e class com.pockt48.lrc_to_cc_video.data.replay.RealHlsProcessDeathDeviceTest#h10Stage2ResumeAfterProcessDeath \
  -e d304H10Stage resume "$RUNNER" > "$EVIDENCE_DIR/h10-stage2-resume.log" 2>&1
grep -E "OK \(|FAILURES|Tests run" "$EVIDENCE_DIR/h10-stage2-resume.log"
adb logcat -d | grep -E "REAL_HLS_(STATS|OUTPUT|H10)" > "$EVIDENCE_DIR/h10-stats.log"

echo "== 5. 拉取真实产物并执行主机 ffprobe/ffmpeg 全量校验"
adb pull "$DEVICE_FILES/d304-real-hls-out/." "$EVIDENCE_DIR/outputs/" >/dev/null
bash docs/management/d3-04/scripts/verify-real-hls-outputs.sh "$EVIDENCE_DIR/outputs" \
  | tee "$EVIDENCE_DIR/host-ffprobe-ffmpeg-verify.log"
