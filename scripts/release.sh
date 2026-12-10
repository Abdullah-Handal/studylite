#!/usr/bin/env bash
# Build, sign and publish a StudyLite release on GitHub, with the update.json feed the app reads.
#
#   scripts/release.sh <notes-ar.txt> <notes-en.txt> [--min N]   new release (notes: UTF-8 files, one line per change)
#   scripts/release.sh force-min N                               raise minVersionCode of the latest release (forces updates)
#   DRY=1 scripts/release.sh ...                                 build + check dist/ only, publish nothing
#
# Needs: the release key (../studylite-keys/keystore.properties), gradle (GRADLE=...), gh logged in (GH=...),
# python, and sdk.dir in local.properties. Run from a clean tree that matches origin/main.
set -euo pipefail
cd "$(dirname "$0")/.."

REPO=Abdullah-Handal/studylite
# Every release must carry this signature, or installed copies can never update. Change it only with a new app id.
CERT=a2f744179b67074dab9af0c58bb61a3deb71f98b54876c603b1cb3617082ec84
GRADLE=${GRADLE:-gradle}
GH=${GH:-gh}
SDK=$(sed -n 's/^sdk\.dir=//p' local.properties | tr -d '\r' | sed 's/\\\\/\//g; s/\\:/:/g; s/\\/\//g')
BT=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
ext=""; [ -e "$BT/aapt2.exe" ] && ext=".exe"; bat=""; [ -e "$BT/apksigner.bat" ] && bat=".bat"
die() { echo "release: $*" >&2; exit 1; }

# Re-download the latest release through the public links and compare with the files we meant to publish.
check_published() { # <apk> <json>
  local t; t=$(mktemp -d)
  curl -fsSL -o "$t/update.json" "https://github.com/$REPO/releases/latest/download/update.json"
  cmp -s "$t/update.json" "$2" || die "published update.json differs from $2"
  if [ -n "$1" ]; then
    curl -fsSL -o "$t/StudyLite.apk" "https://github.com/$REPO/releases/latest/download/StudyLite.apk"
    cmp -s "$t/StudyLite.apk" "$1" || die "published StudyLite.apk differs from $1"
  fi
  rm -rf "$t"; echo "published files match"
}

if [ "${1:-}" = force-min ]; then
  min=${2:?usage: release.sh force-min N}
  t=$(mktemp -d)
  "$GH" release download -R "$REPO" -p update.json -D "$t"
  tag=$("$GH" release view -R "$REPO" --json tagName -q .tagName)
  python -I - "$t/update.json" "$min" <<'PY'
import json, sys
p, m = sys.argv[1], int(sys.argv[2])
o = json.loads(open(p, "rb").read().decode("utf-8"))
if m > o["versionCode"]: sys.exit(f"min {m} is above the latest versionCode {o['versionCode']}")
o["minVersionCode"] = m
open(p, "wb").write(json.dumps(o, ensure_ascii=False).encode("utf-8"))
PY
  [ -n "${DRY:-}" ] && { cat "$t/update.json"; echo; echo "DRY: not uploaded"; exit 0; }
  "$GH" release upload -R "$REPO" "$tag" "$t/update.json" --clobber
  check_published "" "$t/update.json"; rm -rf "$t"; exit 0
fi

[ $# -ge 2 ] || die "usage: release.sh <notes-ar.txt> <notes-en.txt> [--min N] | force-min N"
ar=$1; en=$2; min=1
[ "${3:-}" = --min ] && min=${4:?--min needs a number}
[ -s "$ar" ] && [ -s "$en" ] || die "notes files missing or empty"
[ -e ../studylite-keys/keystore.properties ] || die "no release key (../studylite-keys/keystore.properties)"
if [ -z "${DRY:-}" ]; then
  [ -z "$(git status --porcelain)" ] || die "uncommitted changes: commit first, the APK must match the source"
  git fetch -q origin
  [ "$(git rev-parse HEAD)" = "$(git rev-parse origin/main)" ] || die "HEAD is not origin/main: push first"
fi

"$GRADLE" --no-daemon -q assembleRelease
apk=app/build/outputs/apk/release/app-release.apk
"$BT/apksigner$bat" verify --min-sdk-version 21 "$apk" > /dev/null 2>&1 || die "APK is not signed"
got=$("$BT/apksigner$bat" verify --print-certs "$apk" 2>/dev/null | sed -n 's/^Signer #1 certificate SHA-256 digest: //p' | tr -d '\r')
[ "$got" = "$CERT" ] || die "APK signed with the wrong key ($got)"
badge=$("$BT/aapt2$ext" dump badging "$apk" | head -1)
code=$(sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p" <<<"$badge")
name=$(sed -n "s/.*versionName='\([^']*\)'.*/\1/p" <<<"$badge")
[ -n "$code" ] && [ -n "$name" ] || die "cannot read the version from the APK"
[ "$min" -le "$code" ] || die "--min $min is above versionCode $code"

mkdir -p dist; rm -f dist/StudyLite.apk dist/update.json dist/notes.md
cp "$apk" dist/StudyLite.apk
python -I - dist "$code" "$name" "$min" "https://github.com/$REPO/releases/download/v$name/StudyLite.apk" "$ar" "$en" <<'PY'
import hashlib, json, os, re, sys
d, code, name, mn, url, ar, en = sys.argv[1:]
apk = os.path.join(d, "StudyLite.apk"); data = open(apk, "rb").read()
note = lambda p: open(p, encoding="utf-8-sig").read().replace("\r\n", "\n").strip()
o = {"versionCode": int(code), "versionName": name, "minVersionCode": int(mn), "apk": url,
     "sha256": hashlib.sha256(data).hexdigest(), "size": len(data), "notes": {"ar": note(ar), "en": note(en)}}
raw = json.dumps(o, ensure_ascii=False).encode("utf-8")
open(os.path.join(d, "update.json"), "wb").write(raw)
# the app ignores a feed that does not start with "{" (a BOM or an HTML error page)
back = open(os.path.join(d, "update.json"), "rb").read()
assert back[:1] == b"{", "update.json must start with {"
b = json.loads(back.decode("utf-8"))
assert b["sha256"] == hashlib.sha256(open(apk, "rb").read()).hexdigest() and b["size"] == os.path.getsize(apk)
assert re.search("[؀-ۿ]", b["notes"]["ar"]), "Arabic notes lost their Arabic letters"
open(os.path.join(d, "notes.md"), "wb").write(f"{o['notes']['en']}\n\n{o['notes']['ar']}\n".encode("utf-8"))
print(f"dist/update.json: v{name} (code {code}, min {mn}), {len(data)} bytes, sha256 {o['sha256'][:12]}...")
PY

[ -n "${DRY:-}" ] && { echo "DRY: dist/ ready, nothing published"; exit 0; }
"$GH" release view -R "$REPO" "v$name" > /dev/null 2>&1 && die "release v$name already exists"
"$GH" release create -R "$REPO" "v$name" dist/StudyLite.apk dist/update.json \
  --target "$(git rev-parse HEAD)" --title "StudyLite $name" --notes-file dist/notes.md
check_published dist/StudyLite.apk dist/update.json
