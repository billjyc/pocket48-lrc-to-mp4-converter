#!/usr/bin/env bash
# vivo / iQOO（Funtouch / OriginOS）测试机安装确认自动点击脚本。
#
# 背景：vivo/iQOO 测试机通过 adb 安装 APK 时，com.android.packageinstaller 的
# PackageInterceptActivity 会弹出「安全守护提示您 / 外部来源应用」，需点击「继续安装」
# 才会继续安装；不处理会让 adb install 与仪器化测试一直阻塞。
#
# 用法：
#   tools/vivo-install-automation.sh status
#   tools/vivo-install-automation.sh install [--timeout <秒>] <apk>...
#
# 说明：
# - 本脚本只轮询前台窗口、解析 uiautomator 语义树并点击安装确认按钮，不修改系统组件状态、
#   不修改 APK/签名/应用数据。
# - 仅用于专用测试设备；非 vivo 设备会跳过自动点击，直接执行普通 adb install。
# - 多设备时设置 ANDROID_SERIAL，或通过 ADB 环境变量指定 adb 路径。
set -uo pipefail

ADB="${ADB:-adb}"
DEFAULT_TIMEOUT=120
TMP_DIR="${TMPDIR:-/tmp}"

usage() {
  cat <<'EOF'
用法:
  vivo-install-automation.sh status
  vivo-install-automation.sh install [--timeout <秒>] <apk>...
  vivo-install-automation.sh watch --stop-file <路径>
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

serial_or_unknown() {
  local serial
  serial="$("$ADB" get-serialno 2>/dev/null | tr -d '\r' || true)"
  printf '%s' "${serial:-unknown}"
}

is_vivo() {
  local brand manufacturer os_version os_name product_model
  brand="$("$ADB" shell getprop ro.product.brand 2>/dev/null | tr -d '\r' || true)"
  manufacturer="$("$ADB" shell getprop ro.product.manufacturer 2>/dev/null | tr -d '\r' || true)"
  os_version="$("$ADB" shell getprop ro.vivo.os.version 2>/dev/null | tr -d '\r' || true)"
  os_name="$("$ADB" shell getprop ro.vivo.os.name 2>/dev/null | tr -d '\r' || true)"
  product_model="$("$ADB" shell getprop ro.vivo.product.model 2>/dev/null | tr -d '\r' || true)"
  case "$(printf '%s %s' "$brand" "$manufacturer" | tr '[:upper:]' '[:lower:]')" in
    *vivo*|*iqoo*) return 0 ;;
  esac
  [ -n "$os_version" ] || [ -n "$os_name" ] || [ -n "$product_model" ]
}

show_status() {
  echo "device=$(serial_or_unknown)"
  echo "brand=$("$ADB" shell getprop ro.product.brand 2>/dev/null | tr -d '\r' || true)"
  echo "model=$("$ADB" shell getprop ro.product.model 2>/dev/null | tr -d '\r' || true)"
  echo "vivo_os=$("$ADB" shell getprop ro.vivo.os.name 2>/dev/null | tr -d '\r' || true) $("$ADB" shell getprop ro.vivo.os.version 2>/dev/null | tr -d '\r' || true)"
  if is_vivo; then
    echo "install_automation=eligible（vivo/iQOO）"
  else
    echo "install_automation=skipped（非 vivo/iQOO 设备）"
  fi
}

# 输出语义树里可点击按钮的中心坐标：<label> <x> <y>
pick_button() {
  local xml="$1"
  python3 - "$xml" <<'PY'
import re
import sys

priority = [
    "继续安装", "仍然安装", "仍要安装", "安装", "确认安装",
    "完成", "确定", "知道了", "我知道了", "同意", "允许", "下一步",
]
path = sys.argv[1]
try:
    with open(path, "r", encoding="utf-8") as handle:
        tree = handle.read()
except OSError:
    sys.exit(1)

nodes = []
for match in re.finditer(r"<node[^>]*>", tree):
    node = match.group(0)
    text = re.search(r'text="([^"]*)"', node)
    desc = re.search(r'content-desc="([^"]*)"', node)
    bounds = re.search(r'bounds="([^"]*)"', node)
    if not bounds:
        continue
    nums = [int(n) for n in re.findall(r"-?\d+", bounds.group(1))]
    if len(nums) != 4:
        continue
    left, top, right, bottom = nums
    if right - left <= 0 or bottom - top <= 0:
        continue
    label = ((text.group(1) if text else "") or (desc.group(1) if desc else "")).strip()
    nodes.append((label, 'clickable="true"' in node, left, top, right, bottom))

for label in priority:
    for node_label, clickable, left, top, right, bottom in nodes:
        if clickable and node_label == label:
            print(label, (left + right) // 2, (top + bottom) // 2)
            sys.exit(0)
for label in priority:
    for node_label, clickable, left, top, right, bottom in nodes:
        if node_label == label:
            print(label, (left + right) // 2, (top + bottom) // 2)
            sys.exit(0)
sys.exit(1)
PY
}

wake_device() {
  "$ADB" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
}

current_focus() {
  "$ADB" shell dumpsys window 2>/dev/null | tr -d '\r' | grep -m1 mCurrentFocus || true
}

is_install_page() {
  case "$1" in
    *packageinstaller*|*PackageInstaller*|*PackageInterceptActivity*) return 0 ;;
    *com.vivo.safecenter*|*com.vivo.appfilter*|*com.bbk.appstore*|*com.vivo.vivoservice*) return 0 ;;
    *) return 1 ;;
  esac
}

is_lock_screen() {
  case "$1" in
    *ConfirmLockPassword*|*ConfirmLockPattern*|*KeyguardHost*|*com.android.keyguard*) return 0 ;;
    *) return 1 ;;
  esac
}

# 安装单个 APK；自动点击安装确认页。
install_one() {
  local apk="$1"
  local timeout_s="$2"
  if [ ! -f "$apk" ]; then
    echo "APK 不存在：$apk" >&2
    return 2
  fi

  local log xml install_pid start now focus
  log="$(mktemp "$TMP_DIR/vivo-install-XXXXXX.log")"
  xml="$(mktemp "$TMP_DIR/vivo-install-XXXXXX.xml")"

  echo "安装 $apk"
  "$ADB" install -r -t "$apk" >"$log" 2>&1 &
  install_pid=$!
  start=$(date +%s)

  local vivo
  if is_vivo; then vivo=1; else vivo=0; fi

  while kill -0 "$install_pid" 2>/dev/null; do
    now=$(date +%s)
    if [ $((now - start)) -ge "$timeout_s" ]; then
      echo "安装超时（${timeout_s}s）：$apk" >&2
      kill "$install_pid" 2>/dev/null || true
      wait "$install_pid" 2>/dev/null || true
      cat "$log" >&2
      rm -f "$log" "$xml"
      return 124
    fi
    if [ "$vivo" -ne 1 ]; then
      sleep 1
      continue
    fi
    focus="$(current_focus)"
    if is_lock_screen "$focus"; then
      echo "检测到锁屏/密码界面，无法自动完成安装：" >&2
      echo "  $focus" >&2
      echo "请由设备持有人解锁后重试。" >&2
      kill "$install_pid" 2>/dev/null || true
      wait "$install_pid" 2>/dev/null || true
      rm -f "$log" "$xml"
      return 77
    fi
    if is_install_page "$focus"; then
      wake_device
      "$ADB" shell uiautomator dump /sdcard/vivo-install-ui.xml >/dev/null 2>&1 || true
      "$ADB" exec-out cat /sdcard/vivo-install-ui.xml >"$xml" 2>/dev/null || true
      if coords="$(pick_button "$xml")"; then
        # shellcheck disable=SC2086
        set -- $coords
        echo "  点击安装确认：$1 ($2,$3)"
        "$ADB" shell input tap "$2" "$3" >/dev/null 2>&1 || true
        sleep 1
      else
        sleep 1
      fi
      continue
    fi
    sleep 0.7
  done

  wait "$install_pid"
  local code=$? result
  result="$(cat "$log")"
  rm -f "$log" "$xml"
  printf '%s\n' "$result"
  if [ "$code" -ne 0 ] || ! printf '%s' "$result" | grep -q "Success"; then
    return 1
  fi
  return 0
}

# 持续轮询前台安装确认页并自动点击，直到 --stop-file 指定的文件出现（用于 Gradle connected 测试期间）。
watch_install_pages() {
  local stop_file="${1:-}"
  if ! is_vivo; then
    return 0
  fi
  local xml focus coords
  xml="$(mktemp "$TMP_DIR/vivo-install-watch-XXXXXX.xml")"
  while :; do
    if [ -n "$stop_file" ] && [ -f "$stop_file" ]; then
      break
    fi
    focus="$(current_focus)"
    if is_install_page "$focus"; then
      wake_device
      "$ADB" shell uiautomator dump /sdcard/vivo-install-ui.xml >/dev/null 2>&1 || true
      "$ADB" exec-out cat /sdcard/vivo-install-ui.xml >"$xml" 2>/dev/null || true
      if coords="$(pick_button "$xml")"; then
        # shellcheck disable=SC2086
        set -- $coords
        echo "  点击安装确认：$1 ($2,$3)"
        "$ADB" shell input tap "$2" "$3" >/dev/null 2>&1 || true
        sleep 1
        continue
      fi
    fi
    sleep 0.5
  done
  rm -f "$xml"
}

cmd="${1:-}"
case "$cmd" in
  status)
    require_adb
    show_status
    ;;
  install)
    shift
    require_adb
    timeout_s="$DEFAULT_TIMEOUT"
    apks=()
    while [ "$#" -gt 0 ]; do
      case "$1" in
        --timeout)
          shift
          timeout_s="${1:-}"
          case "$timeout_s" in
            ''|*[!0-9]*) echo "--timeout 需要正整数秒" >&2; exit 2 ;;
          esac
          ;;
        -h|--help) usage; exit 0 ;;
        -*) echo "未知参数：$1" >&2; usage >&2; exit 2 ;;
        *) apks+=("$1") ;;
      esac
      shift
    done
    if [ "${#apks[@]}" -eq 0 ]; then
      usage >&2
      exit 2
    fi

    if is_vivo; then
      echo "设备 $(serial_or_unknown) 识别为 vivo/iQOO，安装时自动点击确认页"
    else
      echo "设备 $(serial_or_unknown) 非 vivo/iQOO，跳过安装确认自动点击"
    fi

    for apk in "${apks[@]}"; do
      install_one "$apk" "$timeout_s"
      code=$?
      if [ "$code" -ne 0 ]; then
        exit "$code"
      fi
    done
    echo "全部 APK 安装完成"
    ;;
  watch)
    shift
    require_adb
    stop_file=""
    while [ "$#" -gt 0 ]; do
      case "$1" in
        --stop-file)
          shift
          stop_file="${1:-}"
          if [ -z "$stop_file" ]; then
            echo "--stop-file 需要路径" >&2
            exit 2
          fi
          ;;
        -h|--help) usage; exit 0 ;;
        *) echo "未知参数：$1" >&2; usage >&2; exit 2 ;;
      esac
      shift
    done
    watch_install_pages "$stop_file"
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
