#!/usr/bin/env bash
# Build an independent test application without touching the stable package or its key.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build dist
stage=$(mktemp -d "$PWD/build/beta.XXXXXX")
trap 'rm -rf -- "$stage"' EXIT
cp -R app build-apk.sh "$stage/"
find "$stage/app/src/main" -type f \( -name '*.java' -o -name '*.xml' \) \
  -exec sed -i 's/com\.cristalteclado\.android/com.cristalteclado.beta/g' {} +
sed -i 's/>Cristal Teclado</>Cristal Teclado Beta</' "$stage/app/src/main/res/values/styles.xml"
sed -i 's/android:scheme="cristal-teclado"/android:scheme="cristal-teclado-beta"/; /android.permission.REQUEST_INSTALL_PACKAGES/d' \
  "$stage/app/src/main/AndroidManifest.xml"
unset CRISTAL_KEYSTORE CRISTAL_KEYSTORE_PASSWORD CRISTAL_KEY_ALIAS
key="$PWD/build/cristal-beta.jks"
if [[ ! -s "$key" ]]; then
    keytool -genkeypair -keystore "$key" -storetype PKCS12 -storepass android \
      -alias cristaldebug -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Cristal Teclado Beta"
fi
CRISTAL_KEYSTORE="$key" "$stage/build-apk.sh"
for apk in "$stage"/dist/*.apk; do
    cp "$apk" "dist/$(basename "$apk" .apk)-beta.apk"
done
