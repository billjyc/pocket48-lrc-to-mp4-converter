#!/usr/bin/env bash
# 构建带 GL sync object 释放补丁的 androidx.media3:media3-effect AAR。
#
# 用法：
#   tools/media3-effect-patch/build_patched_aar.sh               # 生产补丁版（仅 0001）
#   tools/media3-effect-patch/build_patched_aar.sh --diag        # 诊断版（计数 + 修复 + 每千帧日志）
#   tools/media3-effect-patch/build_patched_aar.sh --count-only  # 对照版（仅计数，不含修复）
#
# 产物（本地 maven 仓库，仅供 -Pmedia3EffectPatch=1|diag|count 使用）：
#   tools/media3-effect-patch/repo{,-diag,-count}/androidx/media3/media3-effect/1.11.1/media3-effect-1.11.1.aar
#
# `--count-only` 用来证明未修复的 1.11.1 确实每帧泄漏一个 GL fence：
# 它与生产补丁使用同一份源码与同一套编译参数，唯一差别是不含 deleteSyncObject。
#
# 不修改 Gradle 缓存中的任何原始 AAR。

set -euo pipefail

VERSION="1.11.1"
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
WORK="$SCRIPT_DIR/.work"
PATCH="$SCRIPT_DIR/patches/0001-delete-composition-input-sync-object.patch"
COUNT_PATCH="$SCRIPT_DIR/patches/0002a-diag-fence-counter-created.patch"
LOG_PATCH="$SCRIPT_DIR/patches/0002b-diag-fence-counter-log.patch"
MAVEN_BASE="https://dl.google.com/dl/android/maven2/androidx/media3"
GMAVEN_BASE="https://dl.google.com/dl/android/maven2"
SDK_DIR="$(sed -n 's/^sdk.dir=//p' "$SCRIPT_DIR/../../local.properties")"
ANDROID_JAR="$SDK_DIR/platforms/android-37.0/android.jar"

DIAG=0
COUNT_ONLY=0
for arg in "$@"; do
  case "$arg" in
    --diag) DIAG=1 ;;
    --count-only) COUNT_ONLY=1 ;;
    *) echo "未知参数：$arg" >&2; exit 2 ;;
  esac
done
# 三种变体各写各的本地仓库，避免诊断计数或未修复的 AAR 混入正式构建。
if [ "$DIAG" = "1" ]; then REPO="$SCRIPT_DIR/repo-diag"
elif [ "$COUNT_ONLY" = "1" ]; then REPO="$SCRIPT_DIR/repo-count"
else REPO="$SCRIPT_DIR/repo"; fi

mkdir -p "$WORK" "$REPO/androidx/media3/media3-effect/$VERSION"

fetch() {
  local url="$1" out="$2"
  if [ ! -s "$out" ]; then
    echo "下载 $(basename "$out")"
    curl -fsSL --max-time 180 -o "$out.part" "$url"
    mv "$out.part" "$out"
  fi
}

echo "== 1. 拉取 $VERSION 官方构件 =="
fetch "$MAVEN_BASE/media3-effect/$VERSION/media3-effect-$VERSION.aar" "$WORK/effect-$VERSION.aar"
fetch "$MAVEN_BASE/media3-effect/$VERSION/media3-effect-$VERSION-sources.jar" "$WORK/effect-$VERSION-sources.jar"
fetch "$MAVEN_BASE/media3-effect/$VERSION/media3-effect-$VERSION.pom" "$WORK/effect-$VERSION.pom"
fetch "$MAVEN_BASE/media3-common/$VERSION/media3-common-$VERSION.aar" "$WORK/common-$VERSION.aar"
fetch "$GMAVEN_BASE/androidx/annotation/annotation-jvm/1.9.1/annotation-jvm-1.9.1.jar" "$WORK/annotation-jvm-1.9.1.jar"
fetch "https://repo1.maven.org/maven2/com/google/guava/guava/33.4.0-jre/guava-33.4.0-jre.jar" "$WORK/guava.jar"
fetch "https://repo1.maven.org/maven2/org/checkerframework/checker-qual/3.43.0/checker-qual-3.43.0.jar" "$WORK/checker-qual.jar"

[ -f "$ANDROID_JAR" ] || { echo "缺少 android.jar：$ANDROID_JAR" >&2; exit 3; }

echo "== 2. 解压官方源码与 classes.jar =="
rm -rf "$WORK/src" "$WORK/effect-classes" "$WORK/common-classes" "$WORK/aar" "$WORK/out"
mkdir -p "$WORK/src" "$WORK/effect-classes" "$WORK/common-classes" "$WORK/aar" "$WORK/out"
(cd "$WORK/src" && unzip -qo "../effect-$VERSION-sources.jar")
(cd "$WORK/effect-classes" && unzip -qo "../effect-$VERSION.aar" classes.jar && mv classes.jar effect.jar)
(cd "$WORK/common-classes" && unzip -qo "../common-$VERSION.aar" classes.jar && mv classes.jar common.jar)

echo "== 3. 应用最小补丁 =="
SRC_FILE="$WORK/src/androidx/media3/effect/MultipleInputVideoGraph.java"
cp "$SRC_FILE" "$WORK/MultipleInputVideoGraph.orig.java"
TARGETS=("$SRC_FILE")
# 计数补丁先应用：它不依赖修复补丁，`--count-only` 需要单独落在未修复源码上。
if [ "$DIAG" = "1" ] || [ "$COUNT_ONLY" = "1" ]; then
  echo "== 3a. 应用诊断计数补丁 =="
  sed -n '/^--- a\/androidx/,$p' "$COUNT_PATCH" > "$WORK/0002a.patch"
  (cd "$WORK/src" && patch -p1 --no-backup-if-mismatch < "$WORK/0002a.patch")
  grep -q "sCompositionInputFenceCreated.incrementAndGet" "$WORK/src/androidx/media3/effect/TexIdTextureManager.java" || {
    echo "计数补丁未生效" >&2; exit 4;
  }
  TARGETS+=("$WORK/src/androidx/media3/effect/TexIdTextureManager.java")
fi
# `--count-only` 止步于此：保留官方未修复的 syncObject 丢弃行为作为对照。
if [ "$COUNT_ONLY" = "0" ]; then
  sed -n '/^--- a\/androidx/,$p' "$PATCH" > "$WORK/0001.patch"
  (cd "$WORK/src" && patch -p1 --no-backup-if-mismatch < "$WORK/0001.patch")
  grep -q "GlUtil.deleteSyncObject(syncObject)" "$SRC_FILE" || { echo "补丁未生效" >&2; exit 4; }
fi
if [ "$DIAG" = "1" ]; then
  echo "== 3b. 应用每千帧日志补丁 =="
  sed -n '/^--- a\/androidx/,$p' "$LOG_PATCH" > "$WORK/0002b.patch"
  (cd "$WORK/src" && patch -p1 --no-backup-if-mismatch < "$WORK/0002b.patch")
  grep -q "sCompositionInputFenceDeleted.incrementAndGet" "$SRC_FILE" || {
    echo "日志补丁未生效" >&2; exit 4;
  }
fi

echo "== 4. 仅编译变更的类 =="
CP="$WORK/effect-classes/effect.jar:$WORK/common-classes/common.jar:$WORK/guava.jar:$WORK/annotation-jvm-1.9.1.jar:$WORK/checker-qual.jar"
javac -nowarn -source 8 -target 8 -cp "$ANDROID_JAR:$CP" -d "$WORK/out" "${TARGETS[@]}"
ls "$WORK/out/androidx/media3/effect/MultipleInputVideoGraph.class" >/dev/null

echo "== 5. 重打包 AAR =="
(cd "$WORK/aar" && unzip -qo "../effect-$VERSION.aar")
cp "$WORK/aar/classes.jar" "$WORK/patched.jar"
(cd "$WORK/out" && zip -q -r "$WORK/patched.jar" androidx)
cp "$WORK/patched.jar" "$WORK/aar/classes.jar"
OUT_AAR="$REPO/androidx/media3/media3-effect/$VERSION/media3-effect-$VERSION.aar"
rm -f "$OUT_AAR"
(cd "$WORK/aar" && zip -q -X -r "$OUT_AAR" . -x "META-INF/*.SF" -x "META-INF/*.RSA" -x "META-INF/*.DSA")
cp "$WORK/effect-$VERSION.pom" "$REPO/androidx/media3/media3-effect/$VERSION/media3-effect-$VERSION.pom"
cp "$SCRIPT_DIR/LICENSE" "$REPO/androidx/media3/media3-effect/$VERSION/LICENSE"

echo "== 6. 校验字节码 =="
unzip -p "$OUT_AAR" classes.jar > "$WORK/verify.jar"
javap -p -c -cp "$WORK/verify.jar" androidx.media3.effect.MultipleInputVideoGraph > "$WORK/MultipleInputVideoGraph.javap.txt"
if [ "$COUNT_ONLY" = "1" ]; then
  # 对照版必须「不含」修复，否则无法证明泄漏归属。
  if grep -q "androidx/media3/common/util/GlUtil.deleteSyncObject" "$WORK/MultipleInputVideoGraph.javap.txt"; then
    echo "对照版意外包含 deleteSyncObject" >&2; exit 5;
  fi
else
  grep -q "androidx/media3/common/util/GlUtil.deleteSyncObject" "$WORK/MultipleInputVideoGraph.javap.txt" || {
    echo "字节码中未找到 deleteSyncObject 调用" >&2; exit 5;
  }
fi
if [ "$DIAG" = "1" ] || [ "$COUNT_ONLY" = "1" ]; then
  javap -p -c -cp "$WORK/verify.jar" androidx.media3.effect.TexIdTextureManager > "$WORK/TexIdTextureManager.javap.txt"
  grep -q "sCompositionInputFenceCreated" "$WORK/TexIdTextureManager.javap.txt" || { echo "诊断计数未编入字节码" >&2; exit 5; }
fi

echo "== 7. 台账 =="
{
  echo "media3-effect $VERSION patched (diag=$DIAG count_only=$COUNT_ONLY) $(date -u +%Y-%m-%dT%H:%M:%SZ)"
  echo "base aar       sha256: $(shasum -a 256 "$WORK/effect-$VERSION.aar" | cut -d' ' -f1)"
  echo "patched aar    sha256: $(shasum -a 256 "$OUT_AAR" | cut -d' ' -f1)"
  echo "sources jar    sha256: $(shasum -a 256 "$WORK/effect-$VERSION-sources.jar" | cut -d' ' -f1)"
  echo "patch 0001     sha256: $(shasum -a 256 "$PATCH" | cut -d' ' -f1)"
  [ "$DIAG" = "1" ] || [ "$COUNT_ONLY" = "1" ] && echo "patch 0002a    sha256: $(shasum -a 256 "$COUNT_PATCH" | cut -d' ' -f1)"
  [ "$DIAG" = "1" ] && echo "patch 0002b    sha256: $(shasum -a 256 "$LOG_PATCH" | cut -d' ' -f1)"
  echo "javac: $(javac -version 2>&1)"
} > "$REPO/BUILD-LEDGER.txt"
cat "$REPO/BUILD-LEDGER.txt"

echo "完成：$OUT_AAR"
