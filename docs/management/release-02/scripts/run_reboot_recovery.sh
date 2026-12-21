#!/usr/bin/env bash
# RELEASE-02 设备整机重启恢复编排（Phase105 reboot 变体，仅用于独立测试设备）。
# 用法：scripts/run_reboot_recovery.sh [输出前缀，默认 /tmp/release02-reboot]
# 前置：已安装 debug APK 与 androidTest APK；设备无锁屏密码并允许 USB 调试。
set -euo pipefail

OUT_PREFIX="${1:-/tmp/release02-reboot}"
PKG="com.pockt48.lrc_to_cc_video.debug"
RUNNER="${PKG}.test/androidx.test.runner.AndroidJUnitRunner"
PHASE1="com.pockt48.lrc_to_cc_video.data.export.Phase105ExportKillRecoveryDeviceTest#phase1SubmitLongExportAndKillProcess"
PHASE2="com.pockt48.lrc_to_cc_video.data.export.Phase105ExportKillRecoveryDeviceTest#phase2RestoreMarksInterruptedAndAllowsNewExport"

adb shell input keyevent 224 >/dev/null 2>&1 || true
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb shell am start -n "${PKG}/com.pockt48.lrc_to_cc_video.MainActivity" >/dev/null
sleep 2

adb shell am instrument -w \
  -e class "$PHASE1" \
  -e phase105KillPhase 1 \
  -e phase105KillMode reboot \
  "$RUNNER" > "${OUT_PREFIX}.phase1.log" 2>&1 &
INSTR_PID=$!

HANDOFF=0
for _ in $(seq 1 60); do
  if adb shell run-as "$PKG" test -f files/phase105-export-kill-handoff.txt 2>/dev/null; then
    HANDOFF=1
    break
  fi
  sleep 1
done
if [ "$HANDOFF" -ne 1 ]; then
  echo "ERROR: 阶段 1 未在预期时间内写入 handoff，放弃重启" >&2
  wait "$INSTR_PID" || true
  exit 1
fi

echo "handoff present, rebooting device..."
adb reboot || true
sleep 3
adb wait-for-device
for _ in $(seq 1 150); do
  if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
    break
  fi
  sleep 2
done
sleep 8
adb shell input keyevent 224 >/dev/null 2>&1 || true
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb shell am start -n "${PKG}/com.pockt48.lrc_to_cc_video.MainActivity" >/dev/null
sleep 3

adb shell am instrument -w \
  -e class "$PHASE2" \
  -e phase105KillPhase 2 \
  "$RUNNER" > "${OUT_PREFIX}.phase2.log" 2>&1
echo "--- phase2 result ---"
cat "${OUT_PREFIX}.phase2.log"
adb pull "/sdcard/Android/data/${PKG}/files/phase105-acceptance/process-kill-recovery.txt" \
  "${OUT_PREFIX}.evidence.txt" >/dev/null 2>&1 || true
echo "evidence saved to ${OUT_PREFIX}.evidence.txt"
