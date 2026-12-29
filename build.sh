#!/bin/bash
# Just Shell 无 Gradle / 无 AndroidX 构建脚本
# 依赖：JDK 11+、Android SDK Build-Tools、android-35 android.jar、bash、zip、tools/ecj.jar
# 可用环境变量：
#   ANDROID_HOME / ANDROID_SDK_ROOT   Android SDK 根目录（默认 $HOME/android）
#   BUILD_TOOLS                      Build-Tools 目录（默认 $ANDROID_HOME/bt/android-14）
#   ANDROID_JAR                      android.jar 路径（默认 $ANDROID_HOME/pf/android-35/android.jar）
#   ECJ_JAR                          Eclipse ECJ 编译器 jar（默认 tools/ecj.jar）
#   KEYSTORE / KS_PASS / KEY_ALIAS / KEY_PASS  发布签名配置（默认生成本地 keystore/release.jks）
set -e

SDK=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android}}
BT=${BUILD_TOOLS:-$SDK/bt/android-14}
PLAT=${ANDROID_JAR:-$SDK/pf/android-35/android.jar}
ROOT=$(cd "$(dirname "$0")" && pwd)
APP=$ROOT/app/src/main
OUT=$ROOT/build
ECJ=${ECJ_JAR:-$ROOT/tools/ecj.jar}
KS=${KEYSTORE:-$ROOT/keystore/release.jks}
KEY_ALIAS=${KEY_ALIAS:-padmini}
KS_PASS=${KS_PASS:-justshell}
KEY_PASS=${KEY_PASS:-$KS_PASS}

for f in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$PLAT" "$ECJ"; do
  [ -e "$f" ] || { echo "缺少构建依赖: $f" >&2; exit 1; }
done

rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/classes" "$OUT/dex" "$OUT/gen"

echo "[1/6] aapt2 compile"
"$BT/aapt2" compile --dir "$APP/res" -o "$OUT/res"

echo "[2/6] aapt2 link"
"$BT/aapt2" link -o "$OUT/base.apk" \
  -I "$PLAT" \
  --manifest "$APP/AndroidManifest.xml" \
  --java "$OUT/gen" \
  --min-sdk-version 21 --target-sdk-version 33 \
  $(find "$OUT/res" -name '*.flat' | sort)

echo "[3/6] ecj compile"
find "$APP/java" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
java -jar "$ECJ" -source 8 -target 8 -bootclasspath "$PLAT" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "[4/6] d8"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --release --min-api 21 --lib "$PLAT" --output "$OUT/dex" $(cat "$OUT/classes.txt")

echo "[5/6] package"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT/dex" && zip -q -X "$OUT/unsigned.apk" classes.dex)
"$BT/zipalign" -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "[6/6] sign"
mkdir -p "$(dirname "$KS")"
if [ ! -f "$KS" ]; then
  echo "未找到签名密钥，生成新的本地密钥: $KS"
  keytool -genkeypair -keystore "$KS" -alias "$KEY_ALIAS" -keyalg RSA -keysize 2048 \
    -validity 20000 -storepass "$KS_PASS" -keypass "$KEY_PASS" \
    -dname "CN=Just Shell, O=Local, C=CN" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KS" --ks-key-alias "$KEY_ALIAS" \
  --ks-pass "pass:$KS_PASS" --key-pass "pass:$KEY_PASS" \
  --min-sdk-version 21 --v1-signing-enabled true --v2-signing-enabled true \
  --out "$ROOT/JustShell.apk" "$OUT/aligned.apk"

"$BT/apksigner" verify --print-certs "$ROOT/JustShell.apk" | head -5
echo "APK: $ROOT/JustShell.apk"
ls -la "$ROOT/JustShell.apk"
