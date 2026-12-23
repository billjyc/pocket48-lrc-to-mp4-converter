#!/usr/bin/env bash
# Issue #171 回归脚本的夹具级自测。
#
# 覆盖 instrumentation 输出解析（PASS/FAIL/零执行/单方法多执行/失败标记/跳过/空输出/部分日志/
# CRLF/成功与失败并存/runner 与用例缺失）以及脚本端到端行为（adb 非零退出、超时、设备序列号脱敏）。
# 不依赖真实设备或网络，适配 macOS Bash 3.2 与 Linux Bash。
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=run_compose_regression.sh
. "${SCRIPT_DIR}/run_compose_regression.sh"

TMP_ROOT="$(mktemp -d "${TMPDIR:-/tmp}/compose-regression-selftest.XXXXXX")"
cleanup() {
  rm -rf "$TMP_ROOT"
}
trap cleanup EXIT INT TERM

TOTAL=0
PASSED=0
FAILED=0

record() {
  local name="$1" ok="$2" detail="$3"
  TOTAL=$(( TOTAL + 1 ))
  if [ "$ok" -eq 1 ]; then
    PASSED=$(( PASSED + 1 ))
    printf 'PASS %s\n' "$name"
  else
    FAILED=$(( FAILED + 1 ))
    printf 'FAIL %s :: %s\n' "$name" "$detail"
  fi
}

# assert_parse <name> <kind> <expected-status> <executed> <passed> <failed> <skipped> <content>
assert_parse() {
  local name="$1" kind="$2" exp_status="$3" exp_executed="$4" exp_passed="$5" exp_failed="$6" exp_skipped="$7"
  local content="$8"
  local file="${TMP_ROOT}/${name}.log"
  printf '%s' "$content" > "$file"

  local line rc=0
  line="$(parse_instrumentation_result "$file" "$kind")" || rc=$?

  local status="" executed="" passed="" failed="" skipped="" reason=""
  IFS='|' read -r status executed passed failed skipped reason <<< "$line"

  local ok=1
  local detail=""
  if [ "$status" != "$exp_status" ]; then
    ok=0; detail="status=${status} expected=${exp_status}"
  elif [ "$executed" != "$exp_executed" ]; then
    ok=0; detail="executed=${executed} expected=${exp_executed}"
  elif [ "$passed" != "$exp_passed" ]; then
    ok=0; detail="passed=${passed} expected=${exp_passed}"
  elif [ "$failed" != "$exp_failed" ]; then
    ok=0; detail="failed=${failed} expected=${exp_failed}"
  elif [ "$skipped" != "$exp_skipped" ]; then
    ok=0; detail="skipped=${skipped} expected=${exp_skipped}"
  fi
  if [ "$ok" -eq 1 ]; then
    if [ "$exp_status" = "PASS" ] && [ "$rc" -ne 0 ]; then
      ok=0; detail="parse rc=${rc} expected 0"
    elif [ "$exp_status" != "PASS" ] && [ "$rc" -eq 0 ]; then
      ok=0; detail="parse rc=0 expected non-zero"
    fi
  fi
  if [ "$ok" -eq 0 ]; then
    detail="${detail}; line=${line}"
  fi
  record "$name" "$ok" "$detail"
}

# ---------- 解析器夹具 ----------

assert_parse "ok_single_method" "method" "PASS" 1 1 0 0 \
$'com.pkg.Test:\n.\nTime: 0.123\n\nOK (1 test)\n'

assert_parse "ok_full_class_25" "class" "PASS" 25 25 0 0 \
$'com.pkg.Test:\n.......\nTime: 8.1\n\nOK (25 tests)\n'

assert_parse "ok_zero_tests" "class" "FAIL" 0 0 0 0 \
$'com.pkg.Test:\nTime: 0.0\n\nOK (0 tests)\n'

assert_parse "method_target_but_two_tests" "method" "FAIL" 2 2 0 0 \
$'com.pkg.Test:\n..\nTime: 0.2\n\nOK (2 tests)\n'

assert_parse "failures_marker" "method" "FAIL" 1 0 1 0 \
$'com.pkg.Test:\nError in foo(com.pkg.Test)\nFAILURES!!!\nTests run: 1,  Failures: 1\n'

assert_parse "instrumentation_failed" "method" "FAIL" 1 0 1 0 \
$'INSTRUMENTATION_FAILED: com.pkg/com.pkg.test/androidx.test.runner.AndroidJUnitRunner\n'

assert_parse "process_crashed" "class" "FAIL" 1 0 1 0 \
$'Process crashed.\n'

assert_parse "short_msg_crashed" "class" "FAIL" 1 0 1 0 \
$'INSTRUMENTATION_RESULT: shortMsg=Process crashed.\n'

assert_parse "class_not_found" "class" "FAIL" 1 0 1 0 \
$'INSTRUMENTATION_STATUS: Error=java.lang.ClassNotFoundException: com.pkg.Missing\n'

assert_parse "all_tests_skipped" "class" "FAIL" 0 0 0 2 \
$'com.pkg.Test:\nTests run: 2,  Failures: 0,  Errors: 0,  Skipped: 2\n'

assert_parse "empty_output" "method" "FAIL" 0 0 0 0 ""

assert_parse "partial_execution_log" "method" "FAIL" 0 0 0 0 \
$'com.pkg.Test:\n.\nTime: 0.2\n'

assert_parse "crlf_ok_single" "method" "PASS" 1 1 0 0 \
$'com.pkg.Test:\r\n.\r\nTime: 0.1\r\n\r\nOK (1 test)\r\n'

assert_parse "mixed_success_and_failure" "method" "FAIL" 1 0 1 0 \
$'com.pkg.Test:\nOK (1 test)\nFAILURES!!!\nTests run: 1,  Failures: 1\n'

assert_parse "runner_missing" "method" "FAIL" 1 0 1 0 \
$'INSTRUMENTATION_STATUS: Error=Unable to find instrumentation info for: ComponentInfo{no.such.runner}\n'

assert_parse "test_not_found_expected_received" "method" "FAIL" 1 0 1 0 \
$'Test run failed to complete. Expected 1 tests, received 0\n'

assert_parse "tests_run_zero" "class" "FAIL" 0 0 0 0 \
$'Tests run: 0,  Failures: 0\n'

# ---------- 端到端脚本夹具（模拟 adb） ----------

FAKE_ADB="${TMP_ROOT}/fake-adb"
cat > "$FAKE_ADB" <<'FAKEADB'
#!/usr/bin/env bash
args="$*"
case "$args" in
  *"get-state"*) echo "device" ;;
  *"devices"*) printf 'List of devices attached\nFAKESERIAL0001\tdevice\n' ;;
  *"getprop ro.build.version.sdk"*) echo "36" ;;
  *"getprop ro.product.model"*) echo "FakeModel" ;;
  *"am instrument"*)
    if [ -n "${FAKE_ADB_SLEEP:-}" ]; then sleep "$FAKE_ADB_SLEEP"; fi
    if [ -n "${FAKE_ADB_OUTPUT:-}" ] && [ -f "${FAKE_ADB_OUTPUT}" ]; then cat "${FAKE_ADB_OUTPUT}"; fi
    exit "${FAKE_ADB_EXIT:-0}"
    ;;
  *"am force-stop"*) exit 0 ;;
  *) exit 0 ;;
esac
FAKEADB
chmod +x "$FAKE_ADB"

RUNNER_SCRIPT="${SCRIPT_DIR}/run_compose_regression.sh"
FAKE_SERIAL="FAKESERIAL0001"
DEVICE_ALIAS="DEVICE-FAKE-01"

make_fake_output() {
  local file="$1" content="$2"
  printf '%s' "$content" > "$file"
}

run_runner_case() {
  # 参数：<name> <standard-output-file> <expect-rc:0|nonzero> <expected-status-token> <extra-args...>
  local name="$1" out_file="$2" expect_mode="$3" token="$4"
  shift 4
  local out_dir="${TMP_ROOT}/${name}-out"
  mkdir -p "$out_dir"
  local runner_log="${TMP_ROOT}/${name}-runner.log"
  FAKE_ADB_OUTPUT="$out_file" ADB="$FAKE_ADB" bash "$RUNNER_SCRIPT" \
    -s "$FAKE_SERIAL" --device-alias "$DEVICE_ALIAS" -o "$out_dir" \
    -t 'com.pkg.Test#foo' "$@" > "$runner_log" 2>&1
  local rc=$?
  local ok=1 detail=""
  if [ "$expect_mode" = "zero" ] && [ "$rc" -ne 0 ]; then
    ok=0; detail="rc=${rc}, expected 0"
  elif [ "$expect_mode" = "nonzero" ] && [ "$rc" -eq 0 ]; then
    ok=0; detail="rc=0, expected non-zero"
  fi
  if [ "$ok" -eq 1 ] && ! grep -q "$token" "$out_dir/summary.txt" 2>/dev/null; then
    ok=0; detail="summary missing token: ${token}"
  fi
  if [ "$ok" -eq 1 ] && grep -q "$FAKE_SERIAL" "$out_dir/summary.txt" 2>/dev/null; then
    ok=0; detail="summary leaked serial"
  fi
  if [ "$ok" -eq 1 ]; then
    local log_file
    log_file="$(find "$out_dir" -name '*.log' | head -n 1)"
    if [ -n "$log_file" ] && grep -q "$FAKE_SERIAL" "$log_file" 2>/dev/null; then
      ok=0; detail="round log leaked serial: ${log_file}"
    fi
  fi
  if [ "$ok" -eq 0 ]; then
    detail="${detail}; runner_log=$(tr '\n' ' ' < "$runner_log" | cut -c1-240)"
  fi
  record "$name" "$ok" "$detail"
}

# 1. 正常通过（同时验证设备别名与序列号脱敏）
FAKE_OK="${TMP_ROOT}/fake_ok.txt"
make_fake_output "$FAKE_OK" \
$'com.pkg.Test:\n.\nTime: 0.1\nserial='${FAKE_SERIAL}$'\n\nOK (1 test)\n'
run_runner_case "runner_pass_redacts_serial" "$FAKE_OK" zero "PASS executed=1 passed=1 failed=0 skipped=0"
if ! grep -q "device=${DEVICE_ALIAS}" "${TMP_ROOT}/runner_pass_redacts_serial-out/summary.txt" 2>/dev/null; then
  record "runner_alias_in_summary" 0 "summary missing device alias ${DEVICE_ALIAS}"
else
  record "runner_alias_in_summary" 1 ""
fi

# 2. adb 非零退出码：即使输出 OK 也判定失败
FAKE_NONZERO="${TMP_ROOT}/fake_nonzero.txt"
make_fake_output "$FAKE_NONZERO" $'com.pkg.Test:\n.\nTime: 0.1\n\nOK (1 test)\n'
FAKE_ADB_EXIT=3 run_runner_case "runner_adb_nonzero_exit" "$FAKE_NONZERO" nonzero "FAIL"

# 3. 超时判定失败
FAKE_TIMEOUT="${TMP_ROOT}/fake_timeout.txt"
make_fake_output "$FAKE_TIMEOUT" $'com.pkg.Test:\n.\nTime: 0.1\n\nOK (1 test)\n'
FAKE_ADB_SLEEP=3 run_runner_case "runner_timeout" "$FAKE_TIMEOUT" nonzero "TIMEOUT" --timeout 1

# 4. 零执行输出端到端判定失败
FAKE_ZERO="${TMP_ROOT}/fake_zero.txt"
make_fake_output "$FAKE_ZERO" $'com.pkg.Test:\nTime: 0.0\n\nOK (0 tests)\n'
run_runner_case "runner_zero_tests" "$FAKE_ZERO" nonzero "FAIL executed=0 passed=0 failed=0 skipped=0"

# 5. 失败标记端到端判定失败
FAKE_FAIL="${TMP_ROOT}/fake_fail.txt"
make_fake_output "$FAKE_FAIL" \
$'com.pkg.Test:\nError in foo\nFAILURES!!!\nTests run: 1,  Failures: 1\n'
run_runner_case "runner_failures_marker" "$FAKE_FAIL" nonzero "FAIL executed=1 passed=0 failed=1 skipped=0"

# 6. 多目标与多轮次：每个目标都必须执行，不能被 stdin 吞掉或遗漏
MULTI_OUT="${TMP_ROOT}/runner_multi_target-out"
FAKE_MULTI="${TMP_ROOT}/fake_multi.txt"
make_fake_output "$FAKE_MULTI" $'com.pkg.Test:\n.\nTime: 0.1\n\nOK (1 test)\n'
FAKE_ADB_OUTPUT="$FAKE_MULTI" ADB="$FAKE_ADB" bash "$RUNNER_SCRIPT" \
  -s "$FAKE_SERIAL" --device-alias "$DEVICE_ALIAS" -r 2 -o "$MULTI_OUT" \
  -t 'com.pkg.Test#foo' -t 'com.pkg.Test#bar' >/dev/null 2>&1
multi_rc=$?
multi_ok=1
multi_detail=""
if [ "$multi_rc" -ne 0 ]; then
  multi_ok=0; multi_detail="rc=${multi_rc}"
fi
if [ "$multi_ok" -eq 1 ] && [ "$(grep -c 'round ' "$MULTI_OUT/summary.txt" 2>/dev/null)" -ne 4 ]; then
  multi_ok=0; multi_detail="expected 4 round lines"
fi
if [ "$multi_ok" -eq 1 ] && ! grep -q 'summary: total=4 passed=4 failed=0' "$MULTI_OUT/summary.txt" 2>/dev/null; then
  multi_ok=0; multi_detail="missing total=4 summary"
fi
if [ "$multi_ok" -eq 1 ] && ! grep -q 'Test#bar' "$MULTI_OUT/summary.txt" 2>/dev/null; then
  multi_ok=0; multi_detail="second target not executed"
fi
record "runner_multiple_targets_and_rounds" "$multi_ok" "$multi_detail"

printf '\nselftest summary: total=%d passed=%d failed=%d\n' "$TOTAL" "$PASSED" "$FAILED"
if [ "$FAILED" -ne 0 ]; then
  exit 1
fi
exit 0
