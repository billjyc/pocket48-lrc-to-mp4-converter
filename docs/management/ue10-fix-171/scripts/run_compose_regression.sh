#!/usr/bin/env bash
# Issue #171 Compose 跨 Android 版本专项回归脚本。
#
# 用法：
#   docs/management/ue10-fix-171/scripts/run_compose_regression.sh \
#     -s <adb序列号> -r <重复次数> \
#     -t <全限定类名[#方法]> [-t <全限定类名[#方法]> ...] \
#     [-o <输出目录>] [--timeout 秒] [--device-alias 匿名标识]
#
# 说明：
# - 每个目标（类或方法）独立执行 <重复次数> 轮，每轮启动独立 instrumentation 进程。
# - 逐轮输出 PASS/FAIL、实际测试数量、成功/失败/跳过数量、耗时及退出码。
# - 严格解析 instrumentation 结果：零执行、失败标记、异常退出、超时、缺失摘要、全部跳过均判定失败。
# - 提交到日志、摘要与终端输出的设备标识使用匿名别名，不写入真实设备序列号。
# - 不使用自动重试；失败不会被后续成功覆盖。
# - 可通过环境变量覆盖：ADB（默认 adb）、TEST_PACKAGE（默认 debug 测试包）、RUNNER。
set -uo pipefail

ADB="${ADB:-adb}"
TEST_PACKAGE="${TEST_PACKAGE:-com.pockt48.lrc_to_cc_video.debug.test}"
RUNNER="${RUNNER:-${TEST_PACKAGE}/androidx.test.runner.AndroidJUnitRunner}"
DEFAULT_TIMEOUT=120
SERIAL=""

# 清理原因文本中的分隔符与控制字符，避免破坏结果行格式。
sanitize_reason() {
  printf '%s' "$1" | tr '|\r\n' '/  ' | cut -c1-200
}

# 解析 instrumentation 输出日志并输出：
#   STATUS|executed|passed|failed|skipped|reason
# 参数：<log_file> <method|class>
# 返回：PASS 返回 0，其余返回 1。
parse_instrumentation_result() {
  local log_file="$1"
  local kind="$2"
  local cleaned=""
  local failure_reason=""
  local ok_count=""
  local summary_line=""
  local summary_total=""
  local summary_failures=""
  local summary_errors=""
  local summary_skipped=""
  local standalone_skipped=""
  local executed=0 passed=0 failed=0 skipped=0 reason=""

  if [ ! -f "$log_file" ]; then
    echo "FAIL|0|0|0|0|log file missing"
    return 1
  fi
  if [ ! -s "$log_file" ]; then
    echo "FAIL|0|0|0|0|empty output"
    return 1
  fi

  # 统一处理 CRLF 与 LF。
  cleaned="$(tr -d '\r' < "$log_file")"

  # 失败标记优先于成功摘要：同时存在成功与失败标记时判定失败。
  failure_reason="$(printf '%s\n' "$cleaned" | grep -oE \
    'FAILURES!!!|INSTRUMENTATION_FAILED[^[:cntrl:]]*|INSTRUMENTATION_CODE: -1|shortMsg=[^[:cntrl:]]*|Process crashed|INSTRUMENTATION_STATUS: Error=[^[:cntrl:]]*|ClassNotFoundException[^[:cntrl:]]*|NoSuchMethodException[^[:cntrl:]]*|Unable to find (instrumentation|test)[^[:cntrl:]]*|Test run failed[^[:cntrl:]]*|Expected [0-9]+ tests?, received [0-9]+|Error in [^[:cntrl:]]*' \
    | head -n 1 || true)"

  ok_count="$(printf '%s\n' "$cleaned" | sed -E -n 's/^OK \(([0-9]+) tests?\)[[:space:]]*$/\1/p' | tail -n 1)"
  summary_line="$(printf '%s\n' "$cleaned" | awk '/^Tests run: [0-9]+/ { line=$0 } END { print line }')"
  standalone_skipped="$(printf '%s\n' "$cleaned" | sed -E -n 's/^(Skipped|Ignored): ([0-9]+)[[:space:]]*$/\2/p' | tail -n 1)"

  if [ -n "$summary_line" ]; then
    summary_total="$(printf '%s' "$summary_line" | sed -E -n 's/^Tests run: ([0-9]+).*/\1/p')"
    summary_failures="$(printf '%s' "$summary_line" | sed -E -n 's/.*Failures: ([0-9]+).*/\1/p')"
    summary_errors="$(printf '%s' "$summary_line" | sed -E -n 's/.*Errors: ([0-9]+).*/\1/p')"
    summary_skipped="$(printf '%s' "$summary_line" | sed -E -n 's/.*(Skipped|Ignored): ([0-9]+).*/\2/p')"
  fi
  if [ -z "$summary_skipped" ]; then
    summary_skipped="$standalone_skipped"
  fi
  [ -n "$summary_failures" ] || summary_failures=0
  [ -n "$summary_errors" ] || summary_errors=0
  [ -n "$summary_skipped" ] || summary_skipped=0

  if [ -n "$failure_reason" ]; then
    if [ -n "$summary_total" ] && [ "$summary_total" -gt 0 ]; then
      failed=$((summary_failures + summary_errors))
      if [ "$failed" -eq 0 ]; then
        failed=1
      fi
      skipped="$summary_skipped"
      if [ "$summary_total" -ge $((failed + skipped)) ]; then
        passed=$((summary_total - failed - skipped))
      else
        passed=0
      fi
    else
      passed=0
      failed=1
      skipped="$summary_skipped"
    fi
    executed=$((passed + failed))
    echo "FAIL|${executed}|${passed}|${failed}|${skipped}|$(sanitize_reason "$failure_reason")"
    return 1
  fi

  if [ -n "$summary_line" ]; then
    if [ -z "$summary_total" ] || [ "$summary_total" -le 0 ]; then
      echo "FAIL|0|0|0|${summary_skipped}|zero executed tests (Tests run: ${summary_total:-0})"
      return 1
    fi
    failed=$((summary_failures + summary_errors))
    skipped="$summary_skipped"
    if [ "$summary_total" -ge $((failed + skipped)) ]; then
      passed=$((summary_total - failed - skipped))
    else
      passed=0
    fi
    executed=$((passed + failed))
    if [ "$failed" -gt 0 ]; then
      echo "FAIL|${executed}|${passed}|${failed}|${skipped}|summary reports failures/errors"
      return 1
    fi
    if [ "$passed" -le 0 ]; then
      echo "FAIL|${executed}|0|0|${skipped}|all tests skipped or ignored"
      return 1
    fi
    if [ "$kind" = "method" ] && { [ "$executed" -ne 1 ] || [ "$skipped" -ne 0 ]; }; then
      echo "FAIL|${executed}|${passed}|${failed}|${skipped}|method target expected exactly 1 executed test, got executed=${executed} skipped=${skipped}"
      return 1
    fi
    echo "PASS|${executed}|${passed}|${failed}|${skipped}|"
    return 0
  fi

  if [ -n "$ok_count" ]; then
    if [ "$ok_count" -le 0 ]; then
      if [ "$summary_skipped" -gt 0 ]; then
        reason="zero executed tests (all skipped/ignored)"
      else
        reason="zero executed tests"
      fi
      echo "FAIL|0|0|0|${summary_skipped}|${reason}"
      return 1
    fi
    passed="$ok_count"
    executed="$ok_count"
    skipped="$summary_skipped"
    if [ "$kind" = "method" ] && { [ "$executed" -ne 1 ] || [ "$skipped" -ne 0 ]; }; then
      echo "FAIL|${executed}|${passed}|0|${skipped}|method target expected exactly 1 executed test, got executed=${executed} skipped=${skipped}"
      return 1
    fi
    echo "PASS|${executed}|${passed}|0|${skipped}|"
    return 0
  fi

  echo "FAIL|0|0|0|${summary_skipped}|missing valid instrumentation result summary"
  return 1
}

# 选择设备执行 adb 子命令；真实序列号仅用于设备选择，不写入日志。
adb_exec() {
  if [ -n "$SERIAL" ]; then
    "$ADB" -s "$SERIAL" "$@" </dev/null
  else
    "$ADB" "$@" </dev/null
  fi
}

redact_serial_in_file() {
  local file="$1"
  local serial="$2"
  local alias="$3"
  local tmp
  if [ -z "$serial" ] || [ ! -f "$file" ]; then
    return 0
  fi
  tmp="$(mktemp "${TMPDIR:-/tmp}/compose-regression-redact.XXXXXX")"
  awk -v old="$serial" -v new="$alias" '{ gsub(old, new); print }' "$file" > "$tmp"
  mv "$tmp" "$file"
}

usage() {
  cat <<'EOF'
用法:
  run_compose_regression.sh -t <全限定类名[#方法]> [-t ...] [-r 重复次数] [-s adb序列号] [-o 输出目录] [--device-alias 匿名标识] [--timeout 秒]

选项:
  -s, --serial <serial>       指定 adb 设备序列号；多设备时必须指定（不会写入日志/摘要）
  -r, --repeat <n>            每个目标重复次数，默认 1
  -t, --target <target>       测试目标：全限定类名或 全限定类名#方法名；可重复
  -o, --output-dir <dir>      保存逐轮日志与 summary.txt；省略时仅失败日志保存到当前目录
      --device-alias <alias>  日志与摘要中展示的匿名设备标识；省略时按 API/型号自动生成
      --timeout <sec>         单轮 instrumentation 超时秒数，默认 120
  -h, --help                  显示帮助
EOF
}

resolve_device_alias() {
  local alias_opt="$1"
  local sdk=""
  local model=""
  if [ -n "$alias_opt" ]; then
    printf '%s' "$alias_opt"
    return 0
  fi
  sdk="$(adb_exec shell getprop ro.build.version.sdk 2>/dev/null | tr -d '\r\n ')"
  model="$(adb_exec shell getprop ro.product.model 2>/dev/null | tr -d '\r\n ')"
  model="$(printf '%s' "$model" | tr -cd 'A-Za-z0-9_-')"
  if [ -n "$sdk" ]; then
    if [ -n "$model" ] && [ "${#model}" -le 24 ]; then
      printf 'DEVICE-API%s-%s' "$sdk" "$model"
    else
      printf 'DEVICE-API%s-01' "$sdk"
    fi
  else
    printf 'DEVICE-UNKNOWN-01'
  fi
}

main() {
  local REPEAT=1
  local TIMEOUT="$DEFAULT_TIMEOUT"
  local OUT_DIR=""
  local DEVICE_ALIAS_OPT=""
  local TARGETS_BLOB=""
  local TARGET_COUNT=0

  while [ "$#" -gt 0 ]; do
    case "$1" in
      -s|--serial)
        local opt="$1"; shift
        [ "$#" -gt 0 ] || { echo "${opt} 需要参数" >&2; exit 2; }
        SERIAL="$1"
        ;;
      -r|--repeat)
        local opt="$1"; shift
        [ "$#" -gt 0 ] || { echo "${opt} 需要参数" >&2; exit 2; }
        REPEAT="$1"
        ;;
      -t|--target)
        local opt="$1"; shift
        [ "$#" -gt 0 ] || { echo "${opt} 需要参数" >&2; exit 2; }
        TARGET_COUNT=$(( TARGET_COUNT + 1 ))
        if [ -n "$TARGETS_BLOB" ]; then
          TARGETS_BLOB="${TARGETS_BLOB}
$1"
        else
          TARGETS_BLOB="$1"
        fi
        ;;
      -o|--output-dir)
        local opt="$1"; shift
        [ "$#" -gt 0 ] || { echo "${opt} 需要参数" >&2; exit 2; }
        OUT_DIR="$1"
        ;;
      --device-alias)
        local opt="$1"; shift
        [ "$#" -gt 0 ] || { echo "${opt} 需要参数" >&2; exit 2; }
        DEVICE_ALIAS_OPT="$1"
        ;;
      --timeout)
        local opt="$1"; shift
        [ "$#" -gt 0 ] || { echo "${opt} 需要参数" >&2; exit 2; }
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

  if [ "$TARGET_COUNT" -eq 0 ]; then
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

  if [ -n "$SERIAL" ]; then
    local state
    state="$("$ADB" -s "$SERIAL" get-state 2>/dev/null | tr -d '\r')"
    if [ "$state" != "device" ]; then
      echo "指定设备不可用或状态异常（状态：${state:-unknown}）；请检查 adb devices" >&2
      exit 69
    fi
  else
    local device_count
    device_count="$("$ADB" devices 2>/dev/null | awk 'NR>1 && $2=="device" {count++} END {print count+0}')"
    if [ "$device_count" -eq 0 ]; then
      echo "没有可用的已连接设备；请检查 adb devices" >&2
      exit 69
    fi
    if [ "$device_count" -gt 1 ]; then
      echo "检测到多台设备，请使用 -s 指定目标设备（不会列出设备序列号）" >&2
      exit 69
    fi
  fi

  local ANON_DEVICE
  ANON_DEVICE="$(resolve_device_alias "$DEVICE_ALIAS_OPT")"

  mkdir -p "$OUT_DIR" 2>/dev/null || true
  local FAILURE_DIR
  if [ -z "$OUT_DIR" ]; then
    FAILURE_DIR="compose-regression-failures-$(date +%Y%m%d-%H%M%S)"
    mkdir -p "$FAILURE_DIR"
  else
    FAILURE_DIR="$OUT_DIR"
  fi
  local SUMMARY_FILE=""
  if [ -n "$OUT_DIR" ]; then
    SUMMARY_FILE="${OUT_DIR}/summary.txt"
    : > "$SUMMARY_FILE"
  fi

  log_line() {
    echo "$1"
    if [ -n "$SUMMARY_FILE" ]; then
      echo "$1" >> "$SUMMARY_FILE"
    fi
  }

  # 执行单轮并判定 instrumentation 结果（非零返回表示失败/超时）。
  run_round() {
    local target="$1" round="$2" safe="$3" kind="$4"
    local out rc pid start elapsed timed_out=0
    local log_path=""
    if [ -n "$OUT_DIR" ]; then
      log_path="${OUT_DIR}/${safe}_round${round}.log"
    else
      log_path="$(mktemp "${TMPDIR:-/tmp}/compose-regression.XXXXXX")"
    fi
    start="$(date +%s)"
    if [ -n "$SERIAL" ]; then
      "$ADB" -s "$SERIAL" shell am instrument -w -e class "$target" "$RUNNER" </dev/null >"$log_path" 2>&1 &
    else
      "$ADB" shell am instrument -w -e class "$target" "$RUNNER" </dev/null >"$log_path" 2>&1 &
    fi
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

    redact_serial_in_file "$log_path" "$SERIAL" "$ANON_DEVICE"

    local result_line status executed passed failed skipped reason parse_rc=0
    result_line="$(parse_instrumentation_result "$log_path" "$kind")" || parse_rc=$?
    status="${result_line%%|*}"
    local rest="${result_line#*|}"
    executed="${rest%%|*}"; rest="${rest#*|}"
    passed="${rest%%|*}"; rest="${rest#*|}"
    failed="${rest%%|*}"; rest="${rest#*|}"
    skipped="${rest%%|*}"; rest="${rest#*|}"
    reason="$rest"

    if [ "$timed_out" -eq 1 ]; then
      status="TIMEOUT"
      reason="exceeded timeout ${TIMEOUT}s"
    elif [ "$rc" -ne 0 ]; then
      status="FAIL"
      reason="adb exit=${rc}${reason:+; ${reason}}"
    elif [ "$parse_rc" -ne 0 ] || [ "$status" != "PASS" ]; then
      status="FAIL"
    fi

    local summary_text="[${ANON_DEVICE}] [${target}] round ${round}/${REPEAT} ${status} executed=${executed} passed=${passed} failed=${failed} skipped=${skipped} elapsed=${elapsed}s exit=${rc}"
    if [ "$status" = "PASS" ]; then
      log_line "$summary_text"
      if [ -z "$OUT_DIR" ]; then
        rm -f "$log_path"
      fi
      return 0
    fi

    summary_text="${summary_text} reason=$(sanitize_reason "$reason")"
    log_line "$summary_text"
    if [ "$timed_out" -eq 1 ]; then
      adb_exec shell am force-stop "${TEST_PACKAGE%.test}" >/dev/null 2>&1 || true
      adb_exec shell am force-stop "$TEST_PACKAGE" >/dev/null 2>&1 || true
    fi
    local failed_copy="${FAILURE_DIR}/${safe}_round${round}.log"
    if [ "$log_path" != "$failed_copy" ]; then
      cp "$log_path" "$failed_copy" 2>/dev/null || true
      rm -f "$log_path"
    fi
    log_line "  log: ${failed_copy}"
    sed 's/\r//g' "$failed_copy" 2>/dev/null | grep -vE '^[[:space:]]*$' | tail -n 15 | sed 's/^/    /' || true
    return 1
  }

  log_line "compose regression start: device=${ANON_DEVICE} repeat=${REPEAT} timeout=${TIMEOUT}s"

  local total=0 passed=0 failed=0
  local started_all
  started_all="$(date +%s)"
  local target safe kind round
  # 使用独立文件描述符读取目标列表，避免子进程继承 stdin 时吞掉后续目标。
  while IFS= read -r target <&3; do
    [ -n "$target" ] || continue
    safe="$(printf '%s' "$target" | tr '#.:,' '____' | tr -cd 'A-Za-z0-9_-')"
    case "$target" in
      *#*) kind="method" ;;
      *) kind="class" ;;
    esac
    round=1
    while [ "$round" -le "$REPEAT" ]; do
      total=$(( total + 1 ))
      if run_round "$target" "$round" "$safe" "$kind"; then
        passed=$(( passed + 1 ))
      else
        failed=$(( failed + 1 ))
      fi
      round=$(( round + 1 ))
    done
  done 3<<EOF
$TARGETS_BLOB
EOF

  local elapsed_all rate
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
}

if [ "${BASH_SOURCE[0]:-}" = "$0" ]; then
  main "$@"
fi
