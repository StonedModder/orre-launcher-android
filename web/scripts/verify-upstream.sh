#!/bin/sh
# Re-hash the vendored upstream files against web/upstream-lock.json.
#
# Every file in web/upstream/ is a byte-for-byte copy of
# chasem-dev/colosseum-launcher @ 78a970f (src/). If this script fails, either a copy was edited
# (it must not be: the whole point of vendoring is that the parser stays the one the desktop app
# ships) or the lock was hand-edited. Fix the copy first, never the hash.
#
# Usage: sh scripts/verify-upstream.sh
# Exit: 0 when every file matches, 1 on any mismatch, missing file or missing lock.
#
# POSIX sh only, no jq: the lock is a flat "name": "sha256" map.

set -eu

here=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
root=$(CDPATH= cd -- "$here/.." && pwd)
lock="$root/upstream-lock.json"

if [ ! -f "$lock" ]; then
  echo "FAIL  no lock file at $lock" >&2
  exit 1
fi

commit=$(sed -n 's/.*"commit": *"\([0-9a-f]*\)".*/\1/p' "$lock" | head -n 1)
echo "verifying web/upstream/ against colosseum-launcher @ ${commit:-unknown}"

# The hashes sit under "files" (upstream sources) and "three.files" (the three.js pin). Both are
# flat maps of "name": "hash", so one extraction loop covers them.
expected_names=$(sed -n 's/^ *"\([A-Za-z0-9._-]*\.js\)": *"[0-9a-f]\{64\}".*/\1/p' "$lock")

fail=0
checked=0
for name in $expected_names; do
  expected=$(sed -n "s/^ *\"$name\": *\"\([0-9a-f]\{64\}\)\".*/\1/p" "$lock" | head -n 1)

  case "$name" in
    three.module.js|three.core.js) file="$root/node_modules/three/build/$name" ;;
    *)                             file="$root/upstream/$name" ;;
  esac

  if [ ! -f "$file" ]; then
    echo "FAIL  $name: missing ($file)" >&2
    fail=1
    continue
  fi

  actual=$(sha256sum "$file" | cut -d' ' -f1)
  if [ "$actual" = "$expected" ]; then
    echo "ok    $name  $actual"
  else
    echo "FAIL  $name" >&2
    echo "      expected $expected" >&2
    echo "      actual   $actual" >&2
    fail=1
  fi
  checked=$((checked + 1))
done

if [ "$checked" -eq 0 ]; then
  echo "FAIL  no hashes found in $lock" >&2
  exit 1
fi

if [ "$fail" -ne 0 ]; then
  echo "upstream verification FAILED" >&2
  exit 1
fi

echo "upstream verification passed: $checked files match the lock"
