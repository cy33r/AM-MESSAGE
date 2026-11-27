#!/bin/bash
# Builds a signed AM MESSAGE APK without Gradle, using only the Android SDK command-line tools.
#
# Environment variables:
#   ANDROID_HOME   Android SDK folder (needs platforms/android-36 and build-tools/36.1.0)
#   BT / JAR       (optional) override build-tools folder / android.jar path
#   VERSION        (optional) e.g. 2.1.0 — overrides versionName/versionCode in the manifest
#   KEYSTORE, KS_PASS, KEY_ALIAS   signing key (if KEYSTORE is unset, a throwaway debug key is used)
set -euo pipefail
cd "$(dirname "$0")"
BT=${BT:-$ANDROID_HOME/build-tools/36.1.0}
JAR=${JAR:-$ANDROID_HOME/platforms/android-36/android.jar}
OUT=build

rm -rf $OUT && mkdir -p $OUT/res $OUT/gen $OUT/classes $OUT/dex
cp AndroidManifest.xml $OUT/AndroidManifest.xml
if [ -n "${VERSION:-}" ]; then
  V=${VERSION#v}
  IFS=. read -r MA MI PA <<< "$V"
  CODE=$(( ${MA:-0} * 10000 + ${MI:-0} * 100 + ${PA:-0} ))
  sed -i -E "s/android:versionCode=\"[0-9]+\"/android:versionCode=\"$CODE\"/; s/android:versionName=\"[^\"]+\"/android:versionName=\"$V\"/" $OUT/AndroidManifest.xml
fi

"$BT/aapt2" compile --dir res -o $OUT/res/res.zip
"$BT/aapt2" link -o $OUT/base.apk -I "$JAR" --manifest $OUT/AndroidManifest.xml -A assets \
  --java $OUT/gen $OUT/res/res.zip --auto-add-overlay
javac -nowarn -Xlint:none --release 17 -encoding UTF-8 -cp "$JAR" -d $OUT/classes \
  $(find src $OUT/gen -name '*.java') 2>&1 | grep -v -e JAVA_TOOL -e '^Note:' || true
test -f $OUT/classes/ir/smsguard/MainActivity.class
"$BT/d8" --release --min-api 30 --lib "$JAR" --output $OUT/dex $(find $OUT/classes -name '*.class')
cp $OUT/base.apk $OUT/unsigned.apk
(cd $OUT/dex && zip -q -j ../unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 $OUT/unsigned.apk $OUT/aligned.apk

if [ -z "${KEYSTORE:-}" ]; then
  KEYSTORE=$OUT/debug.jks; export KS_PASS=android; KEY_ALIAS=debug
  keytool -genkeypair -keystore $KEYSTORE -storepass $KS_PASS -keypass $KS_PASS -alias $KEY_ALIAS \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=AM MESSAGE debug" >/dev/null 2>&1
  echo "WARNING: signed with a throwaway debug key (set KEYSTORE for release builds)"
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass env:KS_PASS --ks-key-alias "$KEY_ALIAS" \
  --out $OUT/AM-MESSAGE.apk $OUT/aligned.apk
"$BT/apksigner" verify --print-certs $OUT/AM-MESSAGE.apk | grep -i "SHA-256"
"$BT/aapt2" dump badging $OUT/AM-MESSAGE.apk | head -1 || true
