#!/usr/bin/env bash
# vivo/iQOO 真机仪器化测试按方法隔离运行器。
#
# 背景（Issue #173）：vivo 的 fast_freezer 会在应用没有可见前台 Activity 时冻结后台进程。
# `am instrument` 启动时会重启被测进程（日志 `am_kill ... due to start instr`），因此提前拉起
# MainActivity 不能保持前台；无界面（headless）的导出/下载用例在单个 instrumentation 进程内连续
# 运行数秒后，进程会被 `fast_freezer` 冻结（事件 `am_app_frozen ... from fast_freezer`，全部线程
# 停在 `do_freezer_trap`），表现为用例中途停滞且无失败断言。把用例拆到独立的 instrumentation
# 进程（每个方法一个进程）后，单个方法可在冻结发生前完成，全部可稳定通过。
#
# 用法：
#   tools/vivo-device-test.sh status
#   tools/vivo-device-test.sh list <类名|全限定类名>
#   tools/vivo-device-test.sh run [--timeout 秒] <类名|全限定类名>[#方法]...
#
# 说明：
# - 默认测试 APK：com.pockt48.lrc_to_cc_video.debug（AndroidTest：.debug.test），可用
#   TEST_PACKAGE / TEST_APK_PACKAGE 覆盖。
# - 类名不带包名时，会在 app/src/androidTest/java 下按文件名与 package 自动解析全限定类名，
#   并从 @Test 注解解析测试方法；已指定 #方法 时不再展开。
# - 每个方法运行前会 force-stop 并短暂拉起 MainActivity，再执行单方法 instrumentation，
#   与 UI Compose 用例在 vivo 上的前台要求兼容；headless 用例的宿主进程仍会在 instrument
#   启动时重启，不会接入前台门禁。
# - 适用于单方法独立的用例；依赖同一进程内跨方法状态或需要人工强杀的两阶段用例
#   （如 RealHlsProcessDeathDeviceTest）请不要用本脚本拆分。
# - 多设备时通过 ANDROID_SERIAL 指定目标设备。
set -uo pipefail

ADB="${ADB:-adb}"
TEST_PACKAGE="${TEST_PACKAGE:-com.pockt48.lrc_to_cc_video.debug}"
TEST_APK_PACKAGE="${TEST_APK_PACKAGE:-${TEST_PACKAGE}.test}"
RUNNER="${TEST_APK_PACKAGE}/androidx.test.runner.AndroidJUnitRunner"
ACTIVITY_COMPONENT="${TEST_PACKAGE}/com.pockt48.lrc_to_cc_video.MainActivity"
SOURCE_ROOT="$(cd "$(dirname "$0")/.." && pwd)/app/src/androidTest/java"
DEFAULT_TIMEOUT=120

usage() {
  cat <<'EOF'
用法:
  vivo-device-test.sh status
  vivo-device-test.sh list <类名|全限定类名>
  vivo-device-test.sh run [--timeout 秒] <类名|全限定类名>[#方法]...
EOF
}

require_adb() {
  if ! command -v "$ADB" >/dev/null 2>&1; then
    echo "找不到 adb（可通过 ADB=/path/to/adb 指定）" >&2
    exit 69
  fi
  local state
  if ! state="$("$ADB" get-state 2>&1)"; then
    echo "没有可用的已连接设备；请检查 adb devices，多设备时设置 ANDROID_SERIAL：$state" >&2
    exit 69
  fi
  if [ "$(printf '%s' "$state" | tr -d '\r')" != "device" ]; then
    echo "设备状态异常：$state" >&2
    exit 69
  fi
}

prop() {
  "$ADB" shell getprop "$1" 2>/dev/null | tr -d '\r'
}

show_status() {
  local serial brand model os_name os_version sdk
  serial="$("$ADB" get-serialno 2>/dev/null | tr -d '\r')"
  brand="$(prop ro.product.brand)"
  model="$(prop ro.product.model)"
  os_name="$(prop ro.vivo.os.name)"
  os_version="$(prop ro.vivo.os.version)"
  sdk="$(prop ro.build.version.sdk)"
  echo "device=${serial}"
  echo "brand=${brand}"
  echo "model=${model}"
  echo "android_sdk=${sdk}"
  echo "vivo_os=${os_name:-unknown} ${os_version:-}"
  echo "test_runner=${RUNNER}"
  if "$ADB" shell pm list packages "$TEST_APK_PACKAGE" 2>/dev/null | tr -d '\r' | grep -qx "package:${TEST_APK_PACKAGE}"; then
    echo "test_apk=installed"
  else
    echo "test_apk=missing（请先安装 debug 与 androidTest APK）"
  fi
}

is_vivo() {
  case "$(prop ro.product.brand)$(prop ro.product.manufacturer)$(prop ro.vivo.os.name)" in
    *[vV]ivo*|*[iI][qQ][oO][oO]*|*Funtouch*|*OriginOS*) return 0 ;;
    *) return 1 ;;
  esac
}

# 解析类名到全限定类名；支持简单类名与全限定类名。
resolve_class() {
  python3 - "$SOURCE_ROOT" "$1" <<'PY'
import pathlib, re, sys

root = pathlib.Path(sys.argv[1])
query = sys.argv[2]
simple = query.rsplit(".", 1)[-1]
candidates = []
for path in sorted(root.rglob(simple + ".kt")):
    text = path.read_text(encoding="utf-8", errors="replace")
    m = re.search(r'^package\s+([\w.]+)', text, re.M)
    pkg = m.group(1) if m else ""
    fqcn = f"{pkg}.{simple}" if pkg else simple
    if fqcn == query or "." not in query:
        candidates.append((fqcn, path, text))
if not candidates:
    sys.exit(f"找不到测试类源码：{query}（可从 app/src/androidTest/java 中查询，或直接使用 全限定类名#方法）")
if len(candidates) > 1:
    names = ", ".join(c[0] for c in candidates)
    sys.exit(f"类名不唯一：{query} -> {names}；请使用全限定类名")
fqcn, path, text = candidates[0]
if fqcn != query and "." in query:
    sys.exit(f"类名不匹配：{query}（源码为 {fqcn}）")
methods = []
pattern = re.compile(r'@Test\b[^\n]*\n(?:[ \t]*@[^\n]*\n)*\s*fun\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(')
for m in pattern.finditer(text):
    name = m.group(1)
    if name not in methods:
        methods.append(name)
if not methods:
    sys.exit(f"测试类 {fqcn} 中没有解析到 @Test 方法：{path}")
print(fqcn)
for name in methods:
    print(name)
PY
}

run_single() {
  local fqcn="$1" method="$2" timeout_sec="$3"
  local start end elapsed rc out log
  out="$(mktemp "${TMPDIR:-/tmp}/vivo-test.XXXXXX")"
  "$ADB" shell am force-stop "$TEST_PACKAGE" >/dev/null 2>&1 || true
  "$ADB" shell am force-stop "$TEST_APK_PACKAGE" >/dev/null 2>&1 || true
  "$ADB" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
  "$ADB" shell am start -W -n "$ACTIVITY_COMPONENT" >/dev/null 2>&1 || true
  sleep 2
  start="$(date +%s)"
  "$ADB" shell am instrument -w -e class "${fqcn}#${method}" "$RUNNER" >"$out" 2>&1 &
  local pid=$!
  local timed_out=0
  while kill -0 "$pid" 2>/dev/null; do
    elapsed=$(( $(date +%s) - start ))
    if [ "$elapsed" -ge "$timeout_sec" ]; then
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
  end="$(date +%s)"
  elapsed=$(( end - start ))
  if [ "$timed_out" -eq 0 ] && [ "$rc" -eq 0 ] \
      && grep -q "OK (" "$out" \
      && ! grep -qE "FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=" "$out"; then
    echo "  PASS ${elapsed}s"
    rm -f "$out"
    return 0
  fi
  if [ "$timed_out" -eq 1 ]; then
    "$ADB" shell am force-stop "$TEST_PACKAGE" >/dev/null 2>&1 || true
    "$ADB" shell am force-stop "$TEST_APK_PACKAGE" >/dev/null 2>&1 || true
    echo "  TIMEOUT ${elapsed}s（超过 ${timeout_sec}s）"
  else
    echo "  FAIL ${elapsed}s"
  fi
  sed 's/\r//g' "$out" | grep -vE "^\s*$" | tail -n 12 | sed 's/^/    /'
  rm -f "$out"
  if [ "$timed_out" -eq 1 ]; then
    return 124
  fi
  return 1
}

cmd_list() {
  local target="$1"
  if [ -z "$target" ]; then
    usage >&2
    exit 2
  fi
  local class_part="${target%%#*}"
  local method_part=""
  case "$target" in
    *#*) method_part="${target#*#}" ;;
  esac
  local resolved
  if ! resolved="$(resolve_class "$class_part")"; then
    exit 1
  fi
  if [ -n "$method_part" ]; then
    echo "$(printf '%s\n' "$resolved" | head -n1)#${method_part}"
    return 0
  fi
  printf '%s\n' "$resolved" | tail -n +2 | sed "s|^|$(printf '%s' "$resolved" | head -n1)#|"
}

cmd_run() {
  local timeout_sec="$DEFAULT_TIMEOUT"
  local targets=()
  while [ "$#" -gt 0 ]; do
    case "$1" in
      --timeout)
        shift
        if [ "$#" -eq 0 ]; then
          echo "--timeout 需要秒数" >&2
          exit 2
        fi
        timeout_sec="$1"
        ;;
      -h|--help)
        usage
        exit 0
        ;;
      -*)
        echo "未知参数：$1" >&2
        usage >&2
        exit 2
        ;;
      *)
        targets+=("$1")
        ;;
    esac
    shift
  done
  if [ "${#targets[@]}" -eq 0 ]; then
    usage >&2
    exit 2
  fi
  if ! is_vivo; then
    echo "提示：当前设备不是 vivo/iQOO，按方法隔离运行仍可执行，但速度较慢。" >&2
  fi

  local cases=()
  local target class_part method_part resolved fqcn
  for target in "${targets[@]}"; do
    class_part="${target%%#*}"
    method_part=""
    case "$target" in
      *#*) method_part="${target#*#}" ;;
    esac
    if ! resolved="$(resolve_class "$class_part")"; then
      exit 1
    fi
    fqcn="$(printf '%s\n' "$resolved" | head -n1)"
    if [ -n "$method_part" ]; then
      cases+=("${fqcn}#${method_part}")
    else
      while IFS= read -r method; do
        [ -n "$method" ] && cases+=("${fqcn}#${method}")
      done < <(printf '%s\n' "$resolved" | tail -n +2)
    fi
  done

  local total="${#cases[@]}"
  local passed=0 failed=0 timed_out=0 index=0 started_all case_rc
  started_all="$(date +%s)"
  for case_entry in "${cases[@]}"; do
    index=$(( index + 1 ))
    fqcn="${case_entry%%#*}"
    method="${case_entry#*#}"
    printf '[%d/%d] %s#%s\n' "$index" "$total" "${fqcn##*.}" "$method"
    if run_single "$fqcn" "$method" "$timeout_sec"; then
      passed=$(( passed + 1 ))
    else
      case_rc=$?
      if [ "$case_rc" -eq 124 ]; then
        timed_out=$(( timed_out + 1 ))
      else
        failed=$(( failed + 1 ))
      fi
    fi
  done
  local total_elapsed=$(( $(date +%s) - started_all ))
  echo "汇总：${passed} 通过 / ${failed} 失败 / ${timed_out} 超时（共 ${total} 项，${total_elapsed}s）"
  if [ "$failed" -ne 0 ] || [ "$timed_out" -ne 0 ]; then
    exit 1
  fi
}

cmd="${1:-}"
case "$cmd" in
  status)
    require_adb
    show_status
    ;;
  list)
    shift
    cmd_list "${1:-}"
    ;;
  run)
    shift
    require_adb
    cmd_run "$@"
    ;;
  ""|-h|--help)
    usage
    [ -n "$cmd" ] || exit 2
    ;;
  *)
    echo "未知命令：$cmd" >&2
    usage >&2
    exit 2
    ;;
esac
