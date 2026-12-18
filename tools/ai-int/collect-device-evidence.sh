#!/bin/bash
# Collect redacted device evidence for an AI-INT gate (G1-G4).
# Usage: collect-device-evidence.sh <gate: G1|G2|G3|G4> <output-dir> [apk-path]
# Writes device.txt (model, OS, build SHA, APK sha256) and, on Ctrl-C, a redacted logcat.
# Never prints tokens, passwords, signed URLs or environment variables.
set -euo pipefail
GATE="${1:?gate required (G1|G2|G3|G4)}"
OUT="${2:?output dir required}"
APK="${3:-}"
APP_ID="com.pockt48.lrc_to_cc_video.aiint"
HERE="$(cd "$(dirname "$0")" && pwd)"
case "$GATE" in G1|G2|G3|G4) ;; *) echo "invalid gate" >&2; exit 64 ;; esac
command -v adb >/dev/null || { echo "adb not found" >&2; exit 69; }
mkdir -p "$OUT"
prop() { adb shell getprop "$1" | tr -d '\r'; }
SHA="$(git -C "$HERE/../.." rev-parse HEAD 2>/dev/null || echo unknown)"
DIRTY="$(git -C "$HERE/../.." status --porcelain 2>/dev/null | wc -l | tr -d ' ')"
{
  echo "gate=$GATE"
  echo "captured_at_utc=$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  echo "device_model=$(prop ro.product.model)"
  echo "device_brand=$(prop ro.product.brand)"
  echo "android_release=$(prop ro.build.version.release)"
  echo "android_sdk=$(prop ro.build.version.sdk)"
  echo "os_build=$(prop ro.build.display.id)"
  echo "build_sha=$SHA"
  echo "worktree_dirty_files=$DIRTY"
  if [[ -n "$APK" ]]; then echo "apk_sha256=$(shasum -a 256 "$APK" | cut -d' ' -f1)"; fi
  echo "installed_version=$(adb shell dumpsys package "$APP_ID" | grep -m1 versionName | tr -d '\r ' || true)"
} > "$OUT/device.txt"
echo "wrote $OUT/device.txt"
adb logcat -c
PID=""
for _ in 1 2 3 4 5 6 7 8 9 10; do
  PID="$(adb shell pidof "$APP_ID" 2>/dev/null | tr -d '\r' || true)"
  [[ -n "$PID" ]] && break
  sleep 1
done
if [[ -z "$PID" ]]; then
  echo "start $APP_ID on the device first; capturing unfiltered logcat tagged to the app uid is not supported" >&2
  exit 70
fi
echo "capturing redacted logcat for pid $PID; press Ctrl-C to stop"
adb logcat --pid="$PID" -v threadtime | python3 "$HERE/redact_log.py" > "$OUT/logcat.redacted.txt"
