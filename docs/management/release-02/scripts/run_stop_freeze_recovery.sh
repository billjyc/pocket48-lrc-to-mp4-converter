#!/usr/bin/env bash
# RELEASE-02 + D3：真实进程冻结超时（前台未撤销）外部编排脚本（仅用于独立测试设备）。
# 使用 run-as 以应用同一 uid 向目标进程发送 SIGSTOP/SIGCONT，模拟厂商冻结超过 180 秒阈值。
# 用法：scripts/run_stop_freeze_recovery.sh [冻结秒数，默认 200] [输出前缀，默认 /tmp/release02-stop-freeze]
# 前置：已安装 debug APK 与 androidTest APK；设备已解锁并允许 USB 调试。
set -euo pipefail

FREEZE_SECONDS="${1:-200}"
OUT_PREFIX="${2:-/tmp/release02-stop-freeze}"
PKG="com.pockt48.lrc_to_cc_video.debug"
TEST_PKG="${PKG}.test"
RUNNER="${TEST_PKG}/androidx.test.runner.AndroidJUnitRunner"
TEST_CLASS="com.pockt48.lrc_to_cc_video.data.export.Release02FreezeRecoveryDeviceTest#frozenProcessWhileForegroundTimesOutSafelyAndAllowsRetry"

ORIG_STAY_ON="$(adb shell settings get global stay_on_while_plugged_in | tr -d '\r')"
ORIG_SCREEN_OFF="$(adb shell settings get system screen_off_timeout | tr -d '\r')"
restore_device() {
  adb shell settings put global stay_on_while_plugged_in "${ORIG_STAY_ON}" >/dev/null 2>&1 || true
  adb shell settings put system screen_off_timeout "${ORIG_SCREEN_OFF}" >/dev/null 2>&1 || true
}
trap 'restore_device' EXIT

adb shell input keyevent 224 >/dev/null 2>&1 || true
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
# 冻结期间保持屏幕常亮（usb 插入时），测试结束恢复设备原设置。
adb shell settings put global stay_on_while_plugged_in 7 >/dev/null
adb shell settings put system screen_off_timeout 1800000 >/dev/null
adb logcat -c
adb logcat -v time > "${OUT_PREFIX}.host.logcat" 2>&1 &
LOGCAT_PID=$!
trap 'kill "$LOGCAT_PID" 2>/dev/null || true; restore_device' EXIT

adb shell am instrument -w \
  -e class "$TEST_CLASS" \
  -e release02FreezeMode stop \
  "$RUNNER" > "${OUT_PREFIX}.instrument" 2>&1 &
INSTR_PID=$!

echo "waiting for handoff pid..."
PID=""
for _ in $(seq 1 90); do
  PID="$(adb shell run-as "$PKG" cat files/release02-stop-handoff.txt 2>/dev/null | tr -d '\r' | awk '{print $2}' || true)"
  if [ -n "$PID" ]; then
    break
  fi
  sleep 2
done
if [ -z "$PID" ]; then
  echo "ERROR: handoff pid not found within timeout" >&2
  wait "$INSTR_PID" || true
  cat "${OUT_PREFIX}.instrument"
  exit 1
fi

echo "freezing pid=$PID for ${FREEZE_SECONDS}s via run-as SIGSTOP..."
adb shell run-as "$PKG" kill -STOP "$PID"
sleep "$FREEZE_SECONDS"
echo "resuming pid=$PID via run-as SIGCONT..."
adb shell run-as "$PKG" kill -CONT "$PID"

set +e
wait "$INSTR_PID"
INSTR_EXIT=$?
set -e
echo "instrument exit=$INSTR_EXIT"
cat "${OUT_PREFIX}.instrument"
grep -E "Release02Stability|ExportCoordinator|ExportService|ExportWakeLock|exportStalled|diagnostics|RELEASE02" \
  "${OUT_PREFIX}.host.logcat" > "${OUT_PREFIX}.logcat" || true
echo "log saved to ${OUT_PREFIX}.logcat"
exit "$INSTR_EXIT"
