#!/usr/bin/env bash
# RELEASE-05 Android 真机 ↔ 本地隔离后端真实跨进程零付费联调脚本（仅专用测试机）。
#
# 前置：
#   - 后端隔离工作树 /Users/xli62/PycharmProjects/pocket48-summarizer-release-05
#   - 隔离 venv（默认 /tmp/pocket48-release-05-python）+ 已安装 requirements.lock 与 -e 后端
#   - OPPO/ColorOS 测试机已连接并解锁；本脚本使用 tools/oppo-install-bypass.sh 安装 APK
#   - 宿主机 ffmpeg 可用（用于核对音频产物，不访问外部网络）
# 产物：
#   - $OUT_DIR/device-e2e.instrument.log
#   - $OUT_DIR/device-evidence.json（设备端写入）
#   - $OUT_DIR/host-summary.json（宿主读取隔离 SQLite/供应商调用计数）
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
BACKEND="${BACKEND_DIR:-/Users/xli62/PycharmProjects/pocket48-summarizer-release-05}"
PY="${PYTHON_BIN:-/tmp/pocket48-release-05-python/bin/python}"
export ANDROID_SERIAL="${ANDROID_SERIAL:-Q8798X794L65TS9P}"
PKG="com.pockt48.lrc_to_cc_video.debug"
RUNNER="${PKG}.test/androidx.test.runner.AndroidJUnitRunner"
OUT_DIR="${OUT_DIR:-/tmp/release05/device-e2e}"
API_PORT="${MOBILE_E2E_API_PORT:-18781}"
TLS_PORT="${MOBILE_E2E_TLS_PORT:-18780}"
SANDBOX="$(mktemp -d "${TMPDIR:-/tmp}/r05-device.XXXXXX")"
mkdir -p "$OUT_DIR"

export MOBILE_E2E_FAKE=1
export MOBILE_E2E_SANDBOX="$SANDBOX"
export MOBILE_E2E_API_PORT="$API_PORT"
export MOBILE_E2E_TLS_PORT="$TLS_PORT"
export POCKET48_ENV_FILE="$SANDBOX/empty.env"
: > "$POCKET48_ENV_FILE"

PIDS=()
cleanup() {
  for pid in "${PIDS[@]:-}"; do
    kill "$pid" 2>/dev/null || true
  done
  wait 2>/dev/null || true
  adb reverse --remove tcp:"$TLS_PORT" >/dev/null 2>&1 || true
}
trap cleanup EXIT

echo "== 1. 启动隔离 API / TLS 代理 / Worker（Fake 供应商，零外部网络）"
"$PY" "$BACKEND/scripts/mobile_e2e_fake/runtime.py" api > "$SANDBOX/api.log" 2>&1 &
PIDS+=("$!")
"$PY" "$BACKEND/scripts/mobile_e2e_fake/runtime.py" proxy > "$SANDBOX/proxy.log" 2>&1 &
PIDS+=("$!")
"$PY" "$BACKEND/scripts/mobile_e2e_fake/runtime.py" worker > "$SANDBOX/worker.log" 2>&1 &
PIDS+=("$!")

for _ in $(seq 1 120); do
  if curl -fsS "http://127.0.0.1:${API_PORT}/healthz" >/dev/null 2>&1; then break; fi
  sleep 0.25
done
curl -fsS "http://127.0.0.1:${API_PORT}/healthz" >/dev/null
for _ in $(seq 1 120); do
  if [ -f "$SANDBOX/tls/cert.pem" ] && [ -f "$SANDBOX/run/mobile-worker-ready" ]; then break; fi
  sleep 0.25
done
[ -f "$SANDBOX/tls/cert.pem" ]
[ -f "$SANDBOX/run/mobile-worker-ready" ]
echo "sandbox=$SANDBOX"

echo "== 2. 推送测试证书与受控本地媒体、建立 adb reverse"
adb reverse tcp:"$TLS_PORT" tcp:"$TLS_PORT"
DEVICE_DIR="/sdcard/Android/data/${PKG}/files/r05"
adb shell "mkdir -p '$DEVICE_DIR'"
adb push "$SANDBOX/tls/cert.pem" "$DEVICE_DIR/ca.pem" >/dev/null
adb push "$ROOT/app/src/androidTest/assets/video/drift_30s.mp4" "$DEVICE_DIR/source.mp4" >/dev/null
adb push "$ROOT/app/src/androidTest/assets/video/sample_no_audio.mp4" "$DEVICE_DIR/silent.mp4" >/dev/null

echo "== 3. 构建并安装 Debug / AndroidTest APK（OPPO 绕过安装）"
cd "$ROOT"
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --console=plain > "$OUT_DIR/build.log" 2>&1
bash tools/oppo-install-bypass.sh install \
  app/build/outputs/apk/debug/app-debug.apk \
  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

echo "== 4. 在真机执行真实后端端到端测试"
adb shell input keyevent 224 >/dev/null 2>&1 || true
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb logcat -G 32M >/dev/null 2>&1 || true
adb logcat -c
set +e
adb shell am instrument -w \
  -e class "com.pockt48.lrc_to_cc_video.data.ai.Release05BackendE2eDeviceTest#realBackendEndToEndOnDevice" \
  -e r05BaseUrl "https://127.0.0.1:${TLS_PORT}" \
  -e r05CaName "ca.pem" \
  -e r05SourceName "source.mp4" \
  -e r05NoAudioName "silent.mp4" \
  -e r05User "alice" -e r05Password "r05-alice-only-password" \
  -e r05UserB "bob" -e r05PasswordB "r05-bob-only-password" \
  "$RUNNER" 2>&1 | tee "$OUT_DIR/device-e2e.instrument.log"
INSTR_EXIT=${PIPESTATUS[0]}
set -e
adb pull "/sdcard/Android/data/${PKG}/files/r05-device-evidence.json" "$OUT_DIR/device-evidence.json" >/dev/null 2>&1 || true
adb logcat -d | grep -E "R05_E2E|Release05Backend" > "$OUT_DIR/device-e2e.logcat" || true

echo "== 5. 宿主核对隔离 SQLite / 预算账本 / 供应商调用计数"
"$PY" - "$SANDBOX" "$OUT_DIR/host-summary.json" <<'PY'
import json, sqlite3, sys
from pathlib import Path

sandbox = Path(sys.argv[1])
out = Path(sys.argv[2])
db = sqlite3.connect(str(sandbox / "data" / "mobile-e2e.sqlite3"))
db.row_factory = sqlite3.Row
jobs = [dict(r) for r in db.execute("SELECT id, state, owner_id, result_version FROM mobile_jobs")]
uploads = db.execute("SELECT COUNT(*) FROM mobile_uploads").fetchone()[0]
actions = db.execute(
    "SELECT operation, COUNT(*) c FROM mobile_actions GROUP BY operation"
).fetchall()
create_actions = next((r["c"] for r in actions if r["operation"] == "create"), 0)
action_rows = [dict(r) for r in actions]
gate = db.execute("SELECT state, job_id FROM mobile_g4b_authorization WHERE id=1").fetchone()
budget = db.execute("SELECT * FROM mobile_budget WHERE id=1").fetchone()
calls = [
    {
        "stage": r["stage"],
        "state": r["state"],
        "reserved_micros": r["reserved_micros"],
        "actual_micros": r["actual_micros"],
    }
    for r in db.execute("SELECT * FROM mobile_budget_calls ORDER BY stage")
]
counts = {}
counts_file = sandbox / "provider-counts.jsonl"
if counts_file.is_file():
    for line in counts_file.read_text(encoding="utf-8").splitlines():
        if line.strip():
            ev = json.loads(line)["event"]
            counts[ev] = counts.get(ev, 0) + 1
proxy = []
plog = sandbox / "proxy-log.jsonl"
if plog.is_file():
    for line in plog.read_text(encoding="utf-8").splitlines():
        if line.strip():
            entry = json.loads(line)
            proxy.append({"method": entry["method"], "path": entry["path"], "status": entry["status"]})
summary = {
    "jobs": jobs,
    "jobs_count": len(jobs),
    "uploads": uploads,
    "actions": action_rows,
    "create_actions": create_actions,
    "gate": dict(gate) if gate else None,
    "budget": dict(budget) if budget else None,
    "budget_calls": calls,
    "provider_calls": counts,
    "proxy_mobile_creates": sum(
        1 for p in proxy if p["method"] == "POST" and p["path"].endswith("/analysis-jobs")
    ),
    "proxy_requests": len(proxy),
}
out.write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
print(json.dumps(summary, ensure_ascii=False)[:1500])
PY

exit "$INSTR_EXIT"
