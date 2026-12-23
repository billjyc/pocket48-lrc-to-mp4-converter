#!/usr/bin/env bash
# Issue #171 Compose 跨 Android 版本专项回归脚本。
#
# 用法：
#   docs/management/ue10-fix-171/scripts/run_compose_regression.sh \
#     -s <adb序列号> -r <重复次数> \
#     -t <全限定类名[#方法]> [-t <全限定类名[#方法]> ...] \
#     [-o <输出目录>] [--timeout 秒]
#
# 说明：
# - 每个目标（类或方法）独立执行 <重复次数> 轮，每轮启动独立 instrumentation 进程。
# - 逐轮输出 PASS/FAIL 与耗时；任意一轮失败都会保留完整日志并返回非零退出码。
# - 不使用自动重试；失败不会被后续成功覆盖。
# - 可通过环境变量覆盖：ADB（默认 adb）、TEST_PACKAGE（默认 debug 测试包）、RUNNER。
set -uo pipefail

ADB="${ADB:-adb}"
TEST_PACKAGE="${TEST_PACKAGE:-com.pockt48.lrc_to_cc_video.debug.test}"
RUNNER="${RUNNER:-${TEST_PACKAGE}/androidx.test.runner.AndroidJUnitRunner}"
DEFAULT_TIMEOUT=120

usage() {
  cat <<'EOF'
用法:
  run_compose_regression.sh -t <全限定类名[#方法]> [-t ...] [-r 重复次数] [-s adb序列号] [-o 输出目录] [--timeout 秒]

选项:
  -s, --serial <serial>   指定 adb 设备序列号；多设备时必须指定
  -r, --repeat <n>        每个目标重复次数，默认 1
  -t, --target <target>   测试目标：全限定类名或 全限定类名#方法名；可重复
  -o, --output-dir <dir>  保存逐轮日志与 summary.txt；省略时仅失败日志保存到当前目录
      --timeout <sec>     单轮 instrumentation 超时秒数，默认 120
  -h, --help              显示帮助
EOF
}

SERIAL=""
REPEAT=1
TIMEOUT="$DEFAULT_TIMEOUT"
OUT_DIR=""
TARGETS=()

while [ "$#" -gt 0 ]; do
  case "$1" in
    -s|--serial)
      shift
      [ "$#" -gt 0 ] || { echo "$1 需要参数" >&2; exit 2; }
      SERIAL="$1"
      ;;
    -r|--repeat)
      shift
      [ "$#" -gt 0 ] || { echo "$1 需要参数" >&2; exit 2; }
      REPEAT="$1"
      ;;
    -t|--target)
      shift
      [ "$#" -gt 0 ] || { echo "$1 需要参数" >&2; exit 2; }
      TARGETS+=("$1")
      ;;
    -o|--output-dir)
      shift
      [ "$#" -gt 0 ] || { echo "$1 需要参数" >&2; exit 2; }
      OUT_DIR="$1"
      ;;
    --timeout)
      shift
      [ "$#" -gt 0 ] || { echo "$1 需要参数" >&2; exit 2; }
      TIMEOUT="$1"
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "未知参数：$1" >&2
      usage >&2
      exit 2
      ;;
  esac
  shift
done

if [ "${#TARGETS[@]}" -eq 0 ]; then
  usage >&2
  exit 2
fi
case "$REPEAT" in
  ''|*[!0-9]*|0) echo "重复次数必须为正整数：$REPEAT" >&2; exit 2 ;;
esac
case "$TIMEOUT" in
  ''|*[!0-9]*|0) echo "超时秒数必须为正整数：$TIMEOUT" >&2; exit 2 ;;
esac

if ! command -v "$ADB" >/dev/null 2>&1; then
  echo "找不到 adb（可通过 ADB=/path/to/adb 指定）" >&2
  exit 69
fi

ADB_ARGS=()
if [ -n "$SERIAL" ]; then
  ADB_ARGS+=(-s "$SERIAL")
  state="$("$ADB" "${ADB_ARGS[@]}" get-state 2>&1 | tr -d '\r')"
  if [ "$state" != "device" ]; then
    echo "设备 ${SERIAL} 状态异常：${state}" >&2
    exit 69
  fi
else
  mapfile_count="$("$ADB" devices | awk 'NR>1 && $2=="device" {count++} END {print count+0}')"
  if [ "$mapfile_count" -eq 0 ]; then
    echo "没有可用的已连接设备；请检查 adb devices" >&2
    exit 69
  fi
  if [ "$mapfile_count" -gt 1 ]; then
    echo "检测到多台设备，请使用 -s 指定序列号：" >&2
    "$ADB" devices >&2
    exit 69
  fi
fi

mkdir -p "$OUT_DIR" 2>/dev/null || true
if [ -z "$OUT_DIR" ]; then
  FAILURE_DIR="compose-regression-failures-$(date +%Y%m%d-%H%M%S)"
  mkdir -p "$FAILURE_DIR"
else
  FAILURE_DIR="$OUT_DIR"
fi
SUMMARY_FILE="${OUT_DIR:+${OUT_DIR}/summary.txt}"

log_line() {
  echo "$1"
  if [ -n "$SUMMARY_FILE" ]; then
    echo "$1" >> "$SUMMARY_FILE"
  fi
}

# 执行单轮并判定 instrumentation 结果（非零返回表示失败/超时）。
run_round() {
  local target="$1" round="$2" safe="$3"
  local out rc pid start elapsed timed_out=0
  local log_path=""
  if [ -n "$OUT_DIR" ]; then
    log_path="${OUT_DIR}/${safe}_round${round}.log"
  else
    log_path="$(mktemp "${TMPDIR:-/tmp}/compose-regression.XXXXXX")"
  fi
  start="$(date +%s)"
  "$ADB" "${ADB_ARGS[@]}" shell am instrument -w -e class "$target" "$RUNNER" >"$log_path" 2>&1 &
  pid=$!
  while kill -0 "$pid" 2>/dev/null; do
    elapsed=$(( $(date +%s) - start ))
    if [ "$elapsed" -ge "$TIMEOUT" ]; then
      kill "$pid" 2>/dev/null || true
      wait "$pid" 2>/dev/null || true
      timed_out=1
      break
    fi
    sleep 1
  done
  if [ "$timed_out" -eq 0 ]; then
    wait "$pid"
    rc=$?
  else
    rc=124
  fi
  elapsed=$(( $(date +%s) - start ))

  local ok=0
  if [ "$timed_out" -eq 0 ] && [ "$rc" -eq 0 ] \
      && grep -qE '^OK \([0-9]+ tests?\)' "$log_path" \
      && ! grep -qE 'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=|INSTRUMENTATION_CODE: -1|Tests run: [0-9]+, +Failures: [1-9]' "$log_path"; then
    ok=1
  fi

  if [ "$ok" -eq 1 ]; then
    log_line "[${target}] round ${round}/${REPEAT} PASS (${elapsed}s)"
    if [ -z "$OUT_DIR" ]; then
      rm -f "$log_path"
    fi
    return 0
  fi

  if [ "$timed_out" -eq 1 ]; then
    log_line "[${target}] round ${round}/${REPEAT} TIMEOUT (${elapsed}s, limit ${TIMEOUT}s)"
    "$ADB" "${ADB_ARGS[@]}" shell am force-stop "${TEST_PACKAGE%.test}" >/dev/null 2>&1 || true
    "$ADB" "${ADB_ARGS[@]}" shell am force-stop "$TEST_PACKAGE" >/dev/null 2>&1 || true
  else
    log_line "[${target}] round ${round}/${REPEAT} FAIL (${elapsed}s, exit=${rc})"
  fi
  if [ -n "$FAILURE_DIR" ]; then
    local failed_copy="${FAILURE_DIR}/${safe}_round${round}.log"
    if [ "$log_path" != "$failed_copy" ]; then
      cp "$log_path" "$failed_copy" 2>/dev/null || true
      rm -f "$log_path"
    fi
    log_line "  log: ${failed_copy}"
    log_path="$failed_copy"
  fi
  sed 's/\r//g' "$log_path" 2>/dev/null | grep -vE '^\s*$' | tail -n 15 | sed 's/^/    /' || true
  return 1
}

if [ -n "$SUMMARY_FILE" ]; then
  : > "$SUMMARY_FILE"
fi
log_line "compose regression start: device=${SERIAL:-default} repeat=${REPEAT} timeout=${TIMEOUT}s"

total=0
passed=0
failed=0
started_all="$(date +%s)"

for target in "${TARGETS[@]}"; do
  safe="$(printf '%s' "$target" | tr '#.:,' '____' | tr -cd 'A-Za-z0-9_-')"
  round=1
  while [ "$round" -le "$REPEAT" ]; do
    total=$(( total + 1 ))
    if run_round "$target" "$round" "$safe"; then
      passed=$(( passed + 1 ))
    else
      failed=$(( failed + 1 ))
    fi
    round=$(( round + 1 ))
  done
done

elapsed_all=$(( $(date +%s) - started_all ))
rate="n/a"
if [ "$total" -gt 0 ]; then
  rate="$(awk -v p="$passed" -v t="$total" 'BEGIN { printf "%.1f%%", (p * 100.0) / t }')"
fi
log_line "summary: total=${total} passed=${passed} failed=${failed} pass_rate=${rate} elapsed=${elapsed_all}s"
if [ "$failed" -ne 0 ]; then
  exit 1
fi
exit 0
