#!/usr/bin/env bash
set -euo pipefail

project="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
apk="$(realpath -- "${1:?Indica la ruta de la APK firmada}")"
repo="${CRISTAL_UPDATE_REPO:-capsuda/cristal-teclado-updates}"
sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
: "${sdk:?Configura ANDROID_HOME con la ruta al SDK de Android}"
android_tools="${ANDROID_BUILD_TOOLS:-$sdk/build-tools/35.0.0}"

certificates="$("$android_tools/apksigner" verify --print-certs "$apk")"
if [[ "$repo" == capsuda/cristal-teclado-updates ]]; then
    # Public SHA-256 certificate fingerprint from the signed v0.1.15 APK.
    expected=9ad67e2efb4fa8e82680686acccfe52488c93e6f666a7decaa0c978f23d9a603
    actual="$(sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p' <<<"$certificates")"
    if [[ "$actual" != "$expected" ]]; then
        echo "La firma no coincide con la versión estable. No se publicará la APK." >&2
        exit 1
    fi
fi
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

default_branch="$(gh repo view "$repo" --json defaultBranchRef --jq .defaultBranchRef.name)"
if [[ -z "$default_branch" ]]; then
    printf 'El repositorio %s requiere una rama inicial.\n' "$repo" >&2
    exit 1
fi
profile_url="$(gh api "repos/$repo/contents/ui-config.json" --jq .download_url)"
if [[ "$profile_url" != https://raw.githubusercontent.com/* ]]; then
    printf 'No se encontró ui-config.json en la rama predeterminada.\n' >&2
    exit 1
fi

latest_tag="$(gh release list --repo "$repo" --limit 100 --json tagName,isLatest --jq '.[] | select(.isLatest) | .tagName')"
if [[ -n "$latest_tag" ]]; then
    gh release download "$latest_tag" --repo "$repo" --pattern latest.json --output "$stage/previous.json"
fi

python3 - "$stage" "$apk_name" "$repo" "$tag" "$version_code" "$version_name" "$profile_url" <<'PYTHON'
import hashlib
import json
import sys
from pathlib import Path

stage, name, repository, tag, code, version, profile_url = sys.argv[1:]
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
    },
    "profileUrl": profile_url,
}
(stage / "latest.json").write_text(json.dumps(index, indent=2) + "\n")
PYTHON

if draft="$(gh release view "$tag" --repo "$repo" --json isDraft --jq .isDraft 2>/dev/null)"; then
    if [[ "$draft" != true ]]; then
        printf 'La versión %s ya está publicada.\n' "$tag" >&2
        exit 1
    fi
fi

release_branch="release-staging/$tag"
git_auth=(git -c credential.helper= -c "credential.helper=!gh auth git-credential")
"${git_auth[@]}" clone --depth 1 --branch "$default_branch"     "https://github.com/$repo.git" "$stage/repository"
cd -- "$stage/repository"
if "${git_auth[@]}" ls-remote --exit-code origin "refs/heads/$release_branch" >/dev/null; then
    "${git_auth[@]}" fetch --depth 1 origin "$release_branch"
    git switch --create "$release_branch" FETCH_HEAD
else
    git switch --create "$release_branch"
fi

mkdir -p release-files
cp -- "$stage/$apk_name" "$stage/latest.json" release-files/
git add -- release-files/"$apk_name" release-files/latest.json
if ! git diff --cached --quiet; then
    git commit -m "Stage Cristal Teclado $version_name for publication"
fi
"${git_auth[@]}" push origin "HEAD:refs/heads/$release_branch"
gh workflow run publish-release.yml --repo "$repo" --ref "$default_branch" -f "tag=$tag"
