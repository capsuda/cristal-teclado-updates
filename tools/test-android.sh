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
sdks=24,35
if [[ "${IME_ALL_SDKS:-0}" == 1 ]]; then
    sdks=24,25,26,27,28,29,30,31,32,33,34,35
    fetch_sdk 8.0.0_r4-robolectric-r1-i7 c55e2053f3ae35d617ce02b0ecd311c1f72fcd671eaff873fb203e106b2dc444b870677b71be546a062045fc0a473926bb1668bd43f9051176826aab3f732aab
    fetch_sdk 9-robolectric-4913185-2-i7 24687b9ea919eb20f5e27e47274f2aa711e98eb332d4769d34044a3b4952a71393831d0a3f61ba726dc8fe220673a76138c11a0716f304999e5b029146fe88eb
    fetch_sdk 10-robolectric-5803371-i7 d8907eec0646ae1b71ec306cc61449c76c61a7a08eaca44eb4aa30937cfcf5dcaf7d0938cbea76b3bd85a83646b012ff499faa11cea45e32df7aff62e791951f
    fetch_sdk 11-robolectric-6757853-i7 686c3d5faf7772795fc28f356baf9a92dcd89dedc2f7a16720ce4eb8d7b5ee5932500c623c3028355cc13a14c855210bcba796180681a01b0a7f2a276eb5303d
    fetch_sdk 12-robolectric-7732740-i7 1fe2738ae44f06ec77ddfd61a04ab80d6d070a7692724d983855157065b13d31a2dc98363846d7f6178e287b0a445a71adf4f6661e8443b21b4682b433ca5399
    fetch_sdk 13-robolectric-9030017-i7 0ffcb15c867dcfd87e57b6eef601067de84d23db0e818f8ea8a6035745482a144e91eb65a7f532dd9614ce27eba67204b117b7185058c2aac074dcb26e62acc9
    fetch_sdk 14-robolectric-10818077-i7 7cdc0b1306e7865f1acd25a363073149654caee5b8e278c5ae37ff4724185724eff39f0b0111800b521e640bb28698d9d2e655134a801569a0f07470e7b5f455
    fetch_sdk 7.1.0_r7-robolectric-r1-i7 3abd7f424180c3881b6c909582a8db52999d320e55bda767f5b0f08b7617ed038084d61a77a012285357920e21a47859e93f7158485a8fc812165b670a24fa29
    fetch_sdk 8.1.0-robolectric-4611349-i7 f6b923d67e9165f35592f1baa007f9c25906c2b81b1474ec4e20e2886f5e8bfe2893abaf08b35b8c9d480599620998c65177ef5d0e3b1b5bae89b55dad18e79b
    fetch_sdk 12.1-robolectric-8229987-i7 747d403cd1e80a898a9ffb917920ce094216312b3dabaa312410e100647102b4141d2fbd1efca32251308e713fd69dca72c0971f93f7d6f1247d19a13cbac4ef
fi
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
java -Xmx5g -Dime.seed="${IME_SEED:-314159}" -Dime.steps="${IME_STEPS:-300}" -Dime.editors="${IME_EDITORS:-20}" \
    -Drobolectric.enabledSdks="$sdks" -Drobolectric.offline=true -Drobolectric.dependency.dir=. -cp "$cp" org.junit.runner.JUnitCore com.cristalteclado.android.ImeTest
