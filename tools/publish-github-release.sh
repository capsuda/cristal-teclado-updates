#!/usr/bin/env bash
set -euo pipefail

project="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
apk="$(realpath -- "${1:?Indica la ruta de la APK firmada}")"
repo="${CRISTAL_UPDATE_REPO:-capsuda/cristal-teclado-updates}"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
: "${sdk:?Configura ANDROID_HOME con la ruta al SDK de Android}"
android_tools="${ANDROID_BUILD_TOOLS:-$sdk/build-tools/35.0.0}"

"$android_tools/apksigner" verify "$apk"
metadata="$("$android_tools/aapt2" dump badging "$apk")"
read -r version_code version_name < <(python3 - "$metadata" <<'PYTHON'
import re
import sys

first = sys.argv[1].splitlines()[0]
package = re.search(
    r"^package: name='com\.cristalteclado\.android' versionCode='([0-9]+)' versionName='([0-9]+\.[0-9]+\.[0-9]+)'",
    first,
)
if package is None:
    sys.exit("La APK debe pertenecer a Cristal Teclado y tener una versión numérica.")
print(*package.groups())
PYTHON
)
tag="v$version_name"
apk_name="cristal-teclado-$version_name.apk"

mkdir -p "$project/build"
stage="$(mktemp -d "$project/build/github-release.XXXXXX")"
trap 'rm -rf -- "$stage"' EXIT
cp -- "$apk" "$stage/$apk_name"

visibility="$(gh repo view "$repo" --json visibility --jq .visibility)"
if [[ "$visibility" != PUBLIC ]]; then
    printf 'El repositorio %s debe ser público para que Android acceda al índice.\n' "$repo" >&2
    exit 1
fi

latest_tag="$(gh release list --repo "$repo" --limit 100 --json tagName,isLatest --jq '.[] | select(.isLatest) | .tagName')"
if [[ -n "$latest_tag" ]]; then
    gh release download "$latest_tag" --repo "$repo" --pattern latest.json --output "$stage/previous.json"
fi

python3 - "$stage" "$apk_name" "$repo" "$tag" "$version_code" "$version_name" <<'PYTHON'
import hashlib
import json
import sys
from pathlib import Path

stage, name, repository, tag, code, version = sys.argv[1:]
stage = Path(stage)
previous = stage / "previous.json"
old_index = json.loads(previous.read_text()) if previous.is_file() else {}
if old_index and int(code) <= old_index["release"]["versionCode"]:
    sys.exit("El código de versión debe superar el de la publicación actual.")
apk = stage / name
if apk.stat().st_size > 80 * 1024 * 1024:
    sys.exit("La APK supera el límite de descarga de la app.")
digest = hashlib.sha256(apk.read_bytes()).hexdigest()
index = {
    "release": {
        "versionCode": int(code),
        "versionName": version,
        "apkUrl": f"https://github.com/{repository}/releases/download/{tag}/{name}",
        "sha256": digest,
    }
}
if "profile" in old_index:
    index["profile"] = old_index["profile"]
(stage / "latest.json").write_text(json.dumps(index, indent=2) + "\n")
PYTHON

if exists="$(gh release view "$tag" --repo "$repo" --json isDraft --jq .isDraft)"; then
    if [[ "$exists" != true ]]; then
        printf 'La versión %s ya está publicada.\n' "$tag" >&2
        exit 1
    fi
else
    default_branch="$(gh repo view "$repo" --json defaultBranchRef --jq .defaultBranchRef.name)"
    gh release create "$tag" --repo "$repo" --draft --target "$default_branch" \
        --title "Cristal Teclado $version_name" --notes "Actualización de Cristal Teclado para Android."
fi

gh release upload "$tag" "$stage/$apk_name" "$stage/latest.json" --repo "$repo" --clobber
gh release edit "$tag" --repo "$repo" --draft=false --latest=true
