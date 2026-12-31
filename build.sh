#!/bin/bash
# Builds and signs the APK without Android Studio. T = folder with aapt2_64, android-framework.jar, android-all.jar and the jadx jar (for D8).
set -e
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
cd "$(dirname "$0")"; T=${T:-/tmp/tools}; VER=${VER:-1.0}; CODE=${CODE:-1}
rm -rf build; mkdir -p build/gen build/cls build/dex
$T/aapt2_64 compile --dir res -o build/res.zip
$T/aapt2_64 link -A assets -0 ogg -0 webp -o build/base.apk -I $T/android-framework.jar --manifest AndroidManifest.xml --java build/gen \
  --min-sdk-version 21 --target-sdk-version 25 --version-code $CODE --version-name $VER build/res.zip
javac -nowarn --release 8 -cp $T/android-all.jar -d build/cls $(find src build/gen -name '*.java') 2>build/javac.log || { cat build/javac.log; exit 1; }
java -cp $T/jadx/lib/jadx-1.5.1-all.jar com.android.tools.r8.D8 --release --min-api 21 --lib $T/android-all.jar --lib $(dirname $(dirname $(readlink -f $(which javac)))) --output build/dex $(find build/cls -name '*.class')
cp build/base.apk build/u.apk; (cd build/dex && zip -q ../u.apk classes.dex)
zipalign -f 4 build/u.apk build/a.apk
KS=${KS:?Set KS to your signing key file}; : "${KS_PASS:?Set KS_PASS to its password}"; export KS_PASS
apksigner sign --ks $KS --ks-pass env:KS_PASS --min-sdk-version 21 --v1-signing-enabled true --v2-signing-enabled true --out build/DriveHome.apk build/a.apk
apksigner verify -v --min-sdk-version 21 build/DriveHome.apk | grep -E 'Verif'
ls -l build/DriveHome.apk
