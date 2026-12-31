#!/bin/bash
# Runs the tests against simulated Android 9 and 14. Needs build.sh to have run first.
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
cd "$(dirname "$0")/.."; T=${T:-/tmp/tools}; B=$PWD/build; mkdir -p $B/tcls/com/android/tools
printf "android_merged_manifest=$PWD/AndroidManifest.xml\nandroid_resource_apk=$B/base.apk\nandroid_custom_package=app.drivehome.launcher\n" > $B/tcls/com/android/tools/test_config.properties
CP="$B/tcls:$B/cls:$T/stubs/cls:$T/rtlibs/*"
javac -nowarn -cp "$CP:$T/android-all.jar" -d $B/tcls test/AppTest.java 2>&1 | grep -A3 error && exit 1
C=$B/certs; mkdir -p $C # a trusted and an untrusted authority, each with a site certificate
for n in ca other; do openssl req -x509 -newkey rsa:2048 -nodes -keyout $C/$n.key -out $C/$n.pem -days 30 -subj "/CN=$n" 2>/dev/null; done
for p in "good ca" "bad other"; do set -- $p; openssl req -newkey rsa:2048 -nodes -keyout $C/$1.key -out $C/$1.csr -subj "/CN=$1.test" 2>/dev/null; openssl x509 -req -in $C/$1.csr -CA $C/$2.pem -CAkey $C/$2.key -CAcreateserial -days 20 -out $C/$1.pem 2>/dev/null; done
java -Dcerts=$C -Xmx3g -Dshots=$B/shots -Drobolectric.offline=true -Drobolectric.dependency.dir=$T/sdk --add-opens java.base/java.lang=ALL-UNNAMED --add-opens java.base/java.util=ALL-UNNAMED --add-opens java.base/java.io=ALL-UNNAMED --add-opens java.base/java.net=ALL-UNNAMED --add-opens java.base/java.nio=ALL-UNNAMED --add-opens java.base/jdk.internal.access=ALL-UNNAMED -cp "$CP:$T/android-all.jar" org.junit.runner.JUnitCore app.drivehome.launcher.AppTest
