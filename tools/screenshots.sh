#!/usr/bin/env bash
# Captures every screen at every layout class this app claims to support.
#
# Pages are selected with an intent extra (`--es page PLAY|SAVES|POKEDEX|SETTINGS|GUIDE`) so the
# capture never depends on tapping coordinates.
#
#   ./tools/screenshots.sh [packageName] [remote-pull-all]
#
# Output: docs/screenshots/<config>/<page>.png plus a summary of the mean luma of each shot, so a
# black or crashed frame is visible in the log instead of being archived as evidence.
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PKG="${1:-dev.stonedmodder.colosseum.debug}"
ADB="${ANDROID_HOME:-/home/deck/android/sdk}/platform-tools/adb"
OUT="$ROOT/docs/screenshots"
APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
PAGES=(PLAY SAVES POKEDEX SETTINGS GUIDE)

# name|width|height|density  — the geometries the port is designed for.
CONFIGS=(
  "thor|1920|1080|340"
  "phone-portrait|1080|2400|420"
  "phone-landscape|2400|1080|420"
  "tablet|2560|1600|320"
)

if ! "$ADB" get-state >/dev/null 2>&1; then
  echo "No device/emulator attached." >&2
  exit 2
fi

"$ADB" install -r "$APK" >/dev/null || { echo "install failed"; exit 2; }

for config in "${CONFIGS[@]}"; do
  IFS='|' read -r name width height density <<< "$config"
  dir="$OUT/$name"
  mkdir -p "$dir"
  echo "== $name (${width}x${height} @ ${density}dpi) =="
  "$ADB" shell wm size "${width}x${height}" >/dev/null
  "$ADB" shell wm density "$density" >/dev/null
  # A rotation-aware AppCompat/Compose activity picks the new bounds up on relaunch.
  sleep 2
  for page in "${PAGES[@]}"; do
    "$ADB" shell am force-stop "$PKG"
    "$ADB" shell am start -n "$PKG/dev.stonedmodder.colosseum.MainActivity" --es page "$page" >/dev/null
    sleep 3
    "$ADB" exec-out screencap -p > "$dir/$page.png"
    if node "$ROOT/tools/png-brightness.mjs" "$dir/$page.png" > /tmp/colo-shot.txt 2>&1; then
      printf '  %-9s %s\n' "$page" "$(cat /tmp/colo-shot.txt)"
    else
      printf '  %-9s UNREADABLE\n' "$page"
    fi
  done
done

# The touch pad is only on screen while a game runs, which an emulator without the native core
# never reaches; the debug preview draws the same overlay over an empty surface. One screen, not a
# page, so it is captured once at the Thor's geometry. Debug builds only (the extra is ignored by
# a release build).
if [[ "$PKG" == *.debug ]]; then
  echo "== thor: TOUCH-PAD (debug preview) =="
  # A simulated second screen (Developer options → Simulate secondary displays) is composited into
  # the top-left corner of the capture and is not part of this app's UI.
  "$ADB" shell settings delete global overlay_display_devices >/dev/null 2>&1
  "$ADB" shell wm size 1920x1080 >/dev/null
  "$ADB" shell wm density 340 >/dev/null
  "$ADB" shell am force-stop "$PKG"
  "$ADB" shell am start -n "$PKG/dev.stonedmodder.colosseum.MainActivity" \
    --ez preview-touch-pad true >/dev/null
  sleep 4
  "$ADB" exec-out screencap -p > "$OUT/thor/TOUCH-PAD.png"
  node "$ROOT/tools/png-brightness.mjs" "$OUT/thor/TOUCH-PAD.png" 2>&1 | sed 's/^/  /'
else
  echo "== thor: TOUCH-PAD skipped (no debug preview in $PKG) =="
fi

echo "== restoring the device =="
"$ADB" shell wm size reset >/dev/null
"$ADB" shell wm density reset >/dev/null
"$ADB" shell am force-stop "$PKG"
echo "screenshots written under $OUT"
