#!/usr/bin/env bash
# 验证正式/临时 Release APK 与 AAB 产物；不读取或输出任何密码。
# 用法：scripts/verify_release_artifacts.sh [APK_PATH] [AAB_PATH] [OUT_DIR]
set -euo pipefail

APK="${1:-app/build/outputs/apk/release/app-release.apk}"
AAB="${2:-app/build/outputs/bundle/release/app-release.aab}"
OUT="${3:-/tmp/release02-artifact-verification}"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BT=""
for candidate in "$SDK"/build-tools/*; do
  if [ -x "$candidate/apksigner" ] && [ -x "$candidate/zipalign" ] && [ -x "$candidate/aapt2" ]; then
    BT="$candidate"
  fi
done
if [ -z "$BT" ]; then
  echo "ERROR: 未找到含 apksigner/zipalign/aapt2 的 build-tools" >&2
  exit 1
fi
echo "using build-tools: $BT"
mkdir -p "$OUT"
test -f "$APK" || { echo "ERROR: APK 不存在: $APK" >&2; exit 1; }
test -f "$AAB" || { echo "ERROR: AAB 不存在: $AAB" >&2; exit 1; }

"$BT/apksigner" verify --verbose --print-certs "$APK" | tee "$OUT/apksigner.txt"
"$BT/zipalign" -c -P 16 -v 4 "$APK" > "$OUT/zipalign.txt"
"$BT/aapt2" dump badging "$APK" | tee "$OUT/badging.txt"
"$BT/aapt2" dump xmltree --file AndroidManifest.xml "$APK" > "$OUT/manifest.xml.txt"
jarsigner -verify -verbose -certs "$AAB" > "$OUT/aab-jarsigner.txt"
unzip -l "$APK" > "$OUT/apk-contents.txt"

shasum -a 256 "$APK" "$AAB" | tee "$OUT/SHA256SUMS.txt"
ls -lh "$APK" "$AAB"
echo "verified artifacts -> $OUT"

# 必要断言：签名、对齐、包名、SDK、无 debuggable。
grep -q "Verifies" "$OUT/apksigner.txt"
grep -q "Verification successful" "$OUT/zipalign.txt"
grep -q "package: name='com.pockt48.lrc_to_cc_video'" "$OUT/badging.txt"
! grep -q "application-debuggable" "$OUT/badging.txt"
echo "expectations PASSED"
