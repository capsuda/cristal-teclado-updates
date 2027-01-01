#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
: "${sdk:?Configura ANDROID_HOME con la ruta al SDK de Android}"
platform="$sdk/platforms/android-35/android.jar"
tools="${ANDROID_BUILD_TOOLS:-$sdk/build-tools/35.0.0}"
src="app/src/main"
build="build"
dist="dist"

version="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' "$src/AndroidManifest.xml")"
mkdir -p "$build" "$dist"
rm -rf "$build/classes" "$build/dex" "$build/generated" "$build/resources"
mkdir -p "$build/classes" "$build/dex" "$build/generated"

"$tools/aapt2" compile --dir "$src/res" -o "$build/resources.zip"
"$tools/aapt2" link -I "$platform" --manifest "$src/AndroidManifest.xml" \
    --java "$build/generated" -A "$src/assets" -R "$build/resources.zip" --auto-add-overlay -o "$build/resources.apk"

mapfile -d '' java_sources < <(find "$src/java" "$build/generated" -name '*.java' -print0)
javac --release 17 -classpath "$platform" -d "$build/classes" "${java_sources[@]}"
jar --create --file "$build/classes.jar" -C "$build/classes" .
"$tools/d8" --min-api 24 --lib "$platform" --output "$build/dex" "$build/classes.jar"

cp "$build/resources.apk" "$build/unsigned.apk"
python3 - "$build/unsigned.apk" "$build/dex" <<'PYTHON'
import sys
import zipfile
from pathlib import Path

with zipfile.ZipFile(sys.argv[1], "a", compression=zipfile.ZIP_DEFLATED) as apk:
    for dex in sorted(Path(sys.argv[2]).glob("classes*.dex")):
        apk.write(dex, dex.name)
PYTHON

"$tools/zipalign" -f -p 4 "$build/unsigned.apk" "$build/aligned.apk"
keystore="${CRISTAL_KEYSTORE:-$build/cristal-debug.jks}"
key_alias="${CRISTAL_KEY_ALIAS:-cristaldebug}"
export CRISTAL_KEYSTORE_PASSWORD="${CRISTAL_KEYSTORE_PASSWORD:-android}"
if [[ ! -s "$keystore" ]]; then
    if [[ -n "${CRISTAL_KEYSTORE:-}" ]]; then
        printf 'No se encontró el almacén de firma: %s\n' "$keystore" >&2
        exit 1
    fi
    keytool -genkeypair -keystore "$keystore" -storetype PKCS12 \
        -storepass:env CRISTAL_KEYSTORE_PASSWORD -alias "$key_alias" \
        -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Cristal Teclado Debug"
fi
"$tools/apksigner" sign --ks "$keystore" --ks-key-alias "$key_alias" --ks-pass env:CRISTAL_KEYSTORE_PASSWORD \
    --out "$dist/cristal-teclado-$version.apk" "$build/aligned.apk"
"$tools/apksigner" verify --verbose "$dist/cristal-teclado-$version.apk"
