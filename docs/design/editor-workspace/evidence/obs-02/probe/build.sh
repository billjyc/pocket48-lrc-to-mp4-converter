#!/bin/bash
# Build the standalone, no-frame probe outside the repository. Never install it automatically.
set -eu -o pipefail
: "${ANDROID_HOME:?Set ANDROID_HOME}"
: "${JAVA_HOME:?Set JAVA_HOME to a JDK 17 installation}"
src=$(cd "$(dirname "$0")" && pwd)
work=$(mktemp -d "${TMPDIR:-/tmp}/obs186-probe.XXXXXXXX")
cd "$work"
tools="$ANDROID_HOME/build-tools/35.0.0"
jar="$ANDROID_HOME/platforms/android-35/android.jar"
mkdir classes
"$JAVA_HOME/bin/javac" -source 8 -target 8 -bootclasspath "$jar" -d classes "$src/Probe.java"
"$tools/d8" --lib "$jar" --min-api 28 classes/com/pockt48/lrc_to_cc_video/obs186guard/*.class
"$tools/aapt" package -M "$src/AndroidManifest.xml" -I "$jar" -F unsigned.apk
"$tools/aapt" add unsigned.apk classes.dex
"$tools/zipalign" 4 unsigned.apk aligned.apk
export OBS_PROBE_PASS
OBS_PROBE_PASS=$(openssl rand -hex 16)
"$JAVA_HOME/bin/keytool" -genkeypair -keystore probe.p12 -storetype PKCS12 \
    -storepass:env OBS_PROBE_PASS -keypass:env OBS_PROBE_PASS \
    -dname "CN=Local Test" -alias probe -keyalg RSA -validity 5
"$tools/apksigner" sign --ks probe.p12 --ks-pass env:OBS_PROBE_PASS --out probe.apk aligned.apk
rm probe.p12
unset OBS_PROBE_PASS
"$tools/apksigner" verify probe.apk
"$tools/aapt" dump permissions probe.apk
"$tools/aapt" dump xmltree probe.apk AndroidManifest.xml | grep -E 'targetPackage|package='
printf 'APK %s/probe.apk\n' "$work"
