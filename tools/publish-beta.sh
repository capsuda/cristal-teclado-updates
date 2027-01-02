#!/usr/bin/env bash
# Publish only the beta feed. GitHub prerelease notes are managed separately.
set -euo pipefail
cd "$(dirname "$0")/.."
apk="$(realpath "${1:?Indica la APK beta}")"
tools="${ANDROID_BUILD_TOOLS:-${ANDROID_HOME:?Configura ANDROID_HOME}/build-tools/35.0.0}"
repo=capsuda/cristal-teclado-updates
base="https://raw.githubusercontent.com/$repo"
remote="https://github.com/$repo.git"
expected=7c3f21bc7d86f325797c10b6a31a75a27bb3712b65c77ae9ed5fa08921a4ba98
signers="$("$tools/apksigner" verify --print-certs "$apk")"
actual="$(sed -n 's/^Signer #[0-9]* certificate SHA-256 digest: //p' <<<"$signers")"
if [[ "$expected" != "$actual" ]]; then
    echo "La APK no está firmada con la clave beta original." >&2
    exit 1
fi
"$tools/zipalign" -c -p 4 "$apk"
metadata="$("$tools/aapt2" dump badging "$apk")"
first="${metadata%%$'\n'*}"
pattern="^package: name='com[.]cristalteclado[.]beta' versionCode='([0-9]+)' versionName='([0-9]+[.][0-9]+[.][0-9]+)'"
[[ "$first" =~ $pattern ]] || { echo "Paquete o versión incorrectos." >&2; exit 1; }
code="${BASH_REMATCH[1]}"
version="${BASH_REMATCH[2]}"
name="cristal-teclado-$version-beta.apk"
[[ "$(stat -c %s "$apk")" -le 83886080 ]] || exit 1
stage="$(mktemp -d)"
trap 'rm -rf -- "$stage"' EXIT
cp "$apk" "$stage/$name"
(cd "$stage" && sha256sum "$name" > SHA256SUMS)
previous=$(git ls-remote "$remote" refs/heads/beta-updates | cut -f1)
parents=()
last=17
if [[ -n "$previous" ]]; then
    git fetch --no-tags "$remote" refs/heads/beta-updates
    last=$(git show "$previous:latest.json" | python3 -c 'import json,sys; print(int(json.load(sys.stdin)["release"]["versionCode"]))')
    parents=(-p "$previous")
fi
((code > last)) || { echo "La versión beta debe superar el código $last." >&2; exit 1; }

# Build two isolated trees so the feed links to an immutable binary.
export GIT_INDEX_FILE="$stage/index"
git read-tree --empty
for item in "$name" SHA256SUMS; do
    git update-index --add --cacheinfo "100644,$(git hash-object -w "$stage/$item"),$item"
done
binary=$(git commit-tree "$(git write-tree)" -m "Cristal Teclado Beta $version from $(git rev-parse HEAD)")
url="$base/$binary/$name"
python3 - "$stage" "$code" "$version" "$url" "$base" <<'PY'
import json, sys
from pathlib import Path
folder, code, version, url, base = sys.argv[1:]
stage = Path(folder)
digest = (stage / 'SHA256SUMS').read_text().split()[0]
feed = dict(release=dict(versionCode=int(code), versionName=version, apkUrl=url, sha256=digest),
            profileUrl=base + '/main/ui-config.json')
(stage / 'latest.json').write_text(json.dumps(feed, indent=2) + '\n')
PY
git read-tree --empty
git update-index --add --cacheinfo "100644,$(git hash-object -w "$stage/latest.json"),latest.json"
feed=$(git commit-tree "$(git write-tree)" "${parents[@]}" -m "Offer beta $version")
cat "$stage/latest.json"
if [[ "${2:-}" == --publish ]]; then
    git push --atomic "$remote" "$binary:refs/heads/downloads/beta-$version" "$feed:refs/heads/beta-updates"
fi
