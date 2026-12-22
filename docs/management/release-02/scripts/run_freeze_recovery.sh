#!/usr/bin/env bash
# RELEASE-02 #129 HarmonyOS 熄屏冻结恢复外部编排脚本（仅用于独立测试设备）。
# 用法：scripts/run_freeze_recovery.sh [熄屏保持秒数，默认 300] [输出前缀，默认 /tmp/release02-freeze]
# 前置：已安装 debug APK 与 androidTest APK；设备已解锁并允许 USB 调试。
set -euo pipefail

FREEZE_SECONDS="${1:-300}"
OUT_PREFIX="${2:-/tmp/release02-freeze}"
PKG="com.pockt48.lrc_to_cc_video.debug"
TEST_PKG="${PKG}.test"
RUNNER="${TEST_PKG}/androidx.test.runner.AndroidJUnitRunner"
TEST_CLASS="com.pockt48.lrc_to_cc_video.data.export.Release02FreezeRecoveryDeviceTest#frozenScreenOffExportFailsSafelyAndAllowsRetry"

adb shell input keyevent 224
adb shell wm dismiss-keyguard
adb logcat -c
# 宿主机持续采集全量日志，避免测试结束后应用进程退出导致关键日志丢失。
adb logcat -v time > "${OUT_PREFIX}.host.logcat" 2>&1 &
LOGCAT_PID=$!
trap 'kill "$LOGCAT_PID" 2>/dev/null || true' EXIT

adb shell am instrument -w \
  -e class "$TEST_CLASS" \
  -e release02FreezeMode run \
  "$RUNNER" > "${OUT_PREFIX}.instrument" 2>&1 &
INSTR_PID=$!

# 等待测试实际触发熄屏（最多 90 秒）。
echo "waiting for screen off..."
SCREEN_OFF=0
for _ in $(seq 1 45); do
  if adb shell dumpsys power | grep -q 'mWakefulness=Asleep'; then
    SCREEN_OFF=1
    break
  fi
  sleep 2
done
if [ "$SCREEN_OFF" -ne 1 ]; then
  echo "ERROR: screen did not turn off within timeout" >&2
  adb shell input keyevent 224 >/dev/null 2>&1 || true
  adb shell am start -n "${PKG}/com.pockt48.lrc_to_cc_video.MainActivity" >/dev/null 2>&1 || true
  wait "$INSTR_PID" || true
  exit 1
fi

OFF_SEEN_AT="$(date +%s)"
echo "screen off detected; holding freeze window ${FREEZE_SECONDS}s..."
sleep "$FREEZE_SECONDS"

# 唤醒屏幕并把应用拉回前台（HarmonyOS 需前台 Activity 才会 UNFREEZE）。
adb shell input keyevent 224
adb shell wm dismiss-keyguard
adb shell am start -n "${PKG}/com.pockt48.lrc_to_cc_video.MainActivity" >/dev/null
WAKE_AT="$(date +%s)"

set +e
wait "$INSTR_PID"
INSTR_EXIT=$?
set -e
echo "instrument exit=$INSTR_EXIT freezeElapsed=$((WAKE_AT - OFF_SEEN_AT))s"
cat "${OUT_PREFIX}.instrument"

grep -E "Release02Stability|ExportCoordinator|ExportService|ExportWakeLock|SWAP_Scene.*pockt48|Force Released|muke:export" \
  "${OUT_PREFIX}.host.logcat" > "${OUT_PREFIX}.logcat" || true
echo "log saved to ${OUT_PREFIX}.logcat"
exit "$INSTR_EXIT"
