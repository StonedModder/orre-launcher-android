#!/usr/bin/env bash
# Pushes the generated fixtures into the debug app's private storage, where the debug-only
# FixtureDocumentsProvider serves them over content:// URIs. Run before the instrumented tests.
#
#   python3 tools/fixtures/make_fixtures.py /tmp/colo-fixtures
#   ./tools/push-fixtures.sh
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PKG="${1:-dev.stonedmodder.colosseum.debug}"
SRC="${2:-/tmp/colo-fixtures}"
ADB="${ANDROID_HOME:-/home/deck/android/sdk}/platform-tools/adb"

# The four fixtures the on-device tests read. The 1.35 GB ISO is deliberately not in this list:
# adb would transfer every hole. The CISO carries the same disc in 192 KB and exercises the block
# mapping; the truncated image and the save cover the two failure/success paths that matter.
FILES=(colosseum.ciso truncated.iso pokemon_colosseum.gci colo-upscale-4x-test.zip)

if [ ! -d "$SRC" ]; then
  echo "No fixtures in $SRC — run: python3 tools/fixtures/make_fixtures.py $SRC" >&2
  exit 2
fi

"$ADB" shell run-as "$PKG" mkdir -p files/fixtures || {
  echo "run-as failed: is $PKG the debug build and installed?" >&2
  exit 2
}

for name in "${FILES[@]}"; do
  if [ ! -f "$SRC/$name" ]; then
    echo "missing $SRC/$name" >&2
    continue
  fi
  "$ADB" push "$SRC/$name" "/data/local/tmp/$name" >/dev/null || exit 2
  # run-as reads through /data/local/tmp because the app's own directory is not writable by adb.
  "$ADB" shell run-as "$PKG" cp "/data/local/tmp/$name" "files/fixtures/$name" || exit 2
  "$ADB" shell rm -f "/data/local/tmp/$name"
  size=$("$ADB" shell run-as "$PKG" stat -c %s "files/fixtures/$name" | tr -d '\r')
  printf '%-28s %s bytes\n' "$name" "$size"
done

echo "fixtures ready for $PKG"
