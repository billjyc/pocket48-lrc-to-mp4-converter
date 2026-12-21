#!/usr/bin/env bash
# 在独立测试设备上执行 RELEASE-02 长视频/后台/熄屏测试配置（Debug 测试包）。
# 用法：scripts/run_release02_profiles.sh <profile> [output_dir]
# profile 示例：30s720p30_front / 3m1080p30_composition_audio / 10m1080p30_composition_audio /
#               30m720p30_foreground / 30m1080p30_foreground / 10m1080p60_foreground
set -euo pipefail

PROFILE="${1:?usage: $0 <profile> [output_dir]}"
OUT_DIR="${2:-/tmp/release02-media}"
PKG="com.pockt48.lrc_to_cc_video.debug"
TEST_PKG="${PKG}.test"
RUNNER="${TEST_PKG}/androidx.test.runner.AndroidJUnitRunner"
TEST_CLASS="com.pockt48.lrc_to_cc_video.data.export.Release02ExportStabilityDeviceTest#matrixProfile"
EVIDENCE_DIR="/sdcard/Android/data/${PKG}/files/release-02-evidence"

mkdir -p "$OUT_DIR"
adb shell input keyevent 224
adb shell wm dismiss-keyguard

adb shell am instrument -w \
  -e class "$TEST_CLASS" \
  -e release02Profile "$PROFILE" \
  "$RUNNER" | tee "${OUT_DIR}/${PROFILE}.instrument.log"

adb pull "${EVIDENCE_DIR}/${PROFILE}.txt" "$OUT_DIR/" >/dev/null 2>&1 || true
adb pull "${EVIDENCE_DIR}/${PROFILE}.mp4" "$OUT_DIR/" >/dev/null 2>&1 || true
echo "artifacts pulled to $OUT_DIR"
