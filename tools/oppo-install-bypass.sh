#!/usr/bin/env bash
# OPPO/ColorOS 测试机安装验证临时绕过脚本。
#
# 背景：在 OPPO/ColorOS 测试机上通过 adb 安装 debug / androidTest APK 时，
# com.oplus.appdetail 可能弹出「继续安装 → 未验证应用提醒 → 仍然安装 → 锁屏密码」
# 引导，阻塞自动化测试。本脚本临时禁用该组件并关闭安装预扫描，测试结束后恢复。
#
# 用法：
#   tools/oppo-install-bypass.sh status
#   tools/oppo-install-bypass.sh disable
#   tools/oppo-install-bypass.sh restore
#   tools/oppo-install-bypass.sh install [--keep-disabled] <apk>...
#
# 说明：
# - 仅用于专用测试设备；普通开发/使用设备请勿长期保持禁用状态。
# - `install` 默认在安装结束后自动恢复设备状态；添加 --keep-disabled 可连续安装多个 APK。
# - 多设备时设置 ANDROID_SERIAL，或通过 ADB 环境变量指定 adb 路径。
# - 仅修改 com.oplus.appdetail 与 oplus_customize_apk_prescan_switch，不修改 APK 或应用数据。
set -euo pipefail

ADB="${ADB:-adb}"
PACKAGE="com.oplus.appdetail"
PRESCAN_KEY="oplus_customize_apk_prescan_switch"

usage() {
  cat <<'EOF'
用法:
  oppo-install-bypass.sh status
  oppo-install-bypass.sh disable
  oppo-install-bypass.sh restore
  oppo-install-bypass.sh install [--keep-disabled] <apk>...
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

state_file() {
  local serial
  serial="$("$ADB" get-serialno 2>/dev/null | tr -d '\r' || true)"
  serial="${serial:-default}"
  serial="${serial//[^A-Za-z0-9._-]/_}"
  printf '%s/oppo-install-bypass-%s.prescan\n' "${TMPDIR:-/tmp}" "$serial"
}

has_bypass_package() {
  "$ADB" shell pm list packages "$PACKAGE" 2>/dev/null | tr -d '\r' | grep -qx "package:$PACKAGE"
}

disable_bypass() {
  if ! has_bypass_package; then
    echo "设备未安装 $PACKAGE，跳过 OPPO 安装验证绕过" >&2
    return 1
  fi

  local file current saved
  file="$(state_file)"
  if [ ! -f "$file" ]; then
    current="$("$ADB" shell settings get global "$PRESCAN_KEY" 2>/dev/null | tr -d '\r' || true)"
    case "$current" in
      ''|null) current=1 ;;
    esac
    printf '%s\n' "$current" > "$file"
  fi
  saved="$(head -n 1 "$file" | tr -d '\r')"

  "$ADB" shell pm disable-user --user 0 "$PACKAGE" >/dev/null
  "$ADB" shell settings put global "$PRESCAN_KEY" 0 >/dev/null
  echo "已临时禁用 $PACKAGE 并设置 $PRESCAN_KEY=0（原值 ${saved}）"
}

restore_bypass() {
  local file saved=1
  file="$(state_file)"
  if [ -f "$file" ]; then
    saved="$(head -n 1 "$file" | tr -d '\r')"
    case "$saved" in
      ''|null) saved=1 ;;
    esac
  fi

  if has_bypass_package; then
    "$ADB" shell pm enable --user 0 "$PACKAGE" >/dev/null || true
  fi
  "$ADB" shell settings put global "$PRESCAN_KEY" "$saved" >/dev/null
  rm -f "$file"
  echo "已恢复 $PACKAGE 启用状态与 $PRESCAN_KEY=$saved"
}

show_status() {
  local enabled prescan
  enabled="$("$ADB" shell dumpsys package "$PACKAGE" 2>/dev/null | tr -d '\r' | grep -m1 'enabled=' || true)"
  prescan="$("$ADB" shell settings get global "$PRESCAN_KEY" 2>/dev/null | tr -d '\r' || true)"
  echo "device=$("$ADB" get-serialno 2>/dev/null | tr -d '\r' || true)"
  echo "$PACKAGE: ${enabled:-not installed}"
  echo "$PRESCAN_KEY: ${prescan:-unknown}"
}

cmd="${1:-}"
case "$cmd" in
  status)
    require_adb
    show_status
    ;;
  disable)
    require_adb
    disable_bypass
    ;;
  restore)
    require_adb
    restore_bypass
    ;;
  install)
    shift
    require_adb
    keep_disabled=0
    apks=()
    while [ "$#" -gt 0 ]; do
      case "$1" in
        --keep-disabled) keep_disabled=1 ;;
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

    did_disable=0
    cleanup() {
      if [ "$did_disable" -eq 1 ] && [ "$keep_disabled" -eq 0 ]; then
        restore_bypass
      fi
    }
    trap cleanup EXIT

    if disable_bypass; then
      did_disable=1
    fi
    for apk in "${apks[@]}"; do
      if [ ! -f "$apk" ]; then
        echo "APK 不存在：$apk" >&2
        exit 2
      fi
      echo "安装 $apk"
      "$ADB" install -r -t "$apk"
    done
    if [ "$did_disable" -eq 1 ] && [ "$keep_disabled" -eq 1 ]; then
      echo "注意：--keep-disabled 已保留临时绕过状态，完成后请执行：$0 restore"
    fi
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
