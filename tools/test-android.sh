#!/usr/bin/env bash
# Run after build-apk.sh. Requires JDK 17+, Maven, unzip and curl.
set -euo pipefail
cd "$(dirname "$0")/.."
project=$PWD
test -s build/resources.apk
mkdir -p build/robolectric/com/android/tools
cd build/robolectric
mvn "$@" -B -ntp -f "$project/tests/android/pom.xml" \
    org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies -DoutputDirectory="$PWD/lib"
fetch_sdk() {
    local v=$1 sha=$2
    local f=android-all-instrumented-$v.jar
    if [[ ! -s "$f" ]]; then
        curl -fsSL "https://repo.maven.apache.org/maven2/org/robolectric/android-all-instrumented/$v/$f" -o "$f.tmp"
        echo "$sha  $f.tmp" | sha512sum -c -
        mv "$f.tmp" "$f"
    fi
    echo "$sha  $f" | sha512sum -c -
}
fetch_sdk 7.0.0_r1-robolectric-r1-i7 0776aacfdcc10a0f11485b22016c04162697506b4c5b30678ca224cafc2550c1f4c0ab36a57f1ed899b1df02d5d8ee7d9130608dcf52173becd879a5689ad9a9
fetch_sdk 15-robolectric-12650502-i7 87bdd0341838f5f630e1ff412ab29cb2f06e0f8cb7751f14679d11b4ee6084873001f8f6a8581ae6e139fa7c9a654b632412827430f984ebecc3c2588674f7e7
cat >com/android/tools/test_config.properties <<CONFIG
android_resource_apk=$project/build/resources.apk
android_merged_manifest=$project/app/src/main/AndroidManifest.xml
android_custom_package=com.cristalteclado.android
android_merged_assets=$project/app/src/main/assets
android_merged_resources=$project/app/src/main/res
CONFIG
for aar in lib/*.aar; do unzip -p "$aar" classes.jar > "$aar.jar"; done
cp=".:lib/*:$project/build/classes:android-all-instrumented-15-robolectric-12650502-i7.jar"
javac --release 17 -cp "$ANDROID_HOME/platforms/android-35/android.jar:$cp" -d . "$project/tests/android/ImeTest.java"
java -Drobolectric.offline=true -Drobolectric.dependency.dir=. -cp "$cp" org.junit.runner.JUnitCore com.cristalteclado.android.ImeTest
