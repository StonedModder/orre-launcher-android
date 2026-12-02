#!/usr/bin/env bash
# Sets up the dual-screen scene and writes the two-panel composites.
#
# Requires an emulator booted with a real second display, e.g.:
#   emulator -avd colo34 -multidisplay 1,1240,1080,369,0 …
#
# The scene is: a chosen disc, the companion panel in COMPANION mode, and the disc's own art
# extracted (banner + palette + sprites). Only then is the capture meaningful, because the panel's
# backdrop is the whole point of the two-screen layout.
#
#   ./tools/dual-scene.sh [packageName] [name-prefix]
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PKG="${1:-dev.stonedmodder.colosseum.debug}"
PREFIX="${2:-}"
ADB="${ANDROID_HOME:-/home/deck/android/sdk}/platform-tools/adb"
DISC_URI="content://$PKG.fixtures/document/pokedex-disc.iso"

if ! "$ADB" get-state >/dev/null 2>&1; then
  echo "No device attached." >&2
  exit 2
fi

SECOND="$("$ADB" shell dumpsys display \
  | grep -oE 'displayId [0-9]+' | awk '{print $2}' | sort -un | awk '$1 != 0' | head -1)"
if [ -z "${SECOND:-}" ]; then
  echo "No second display: boot the emulator with -multidisplay 1,1240,1080,369,0" >&2
  exit 2
fi
echo "second display: $SECOND"

echo "== scene state =="
printf '{"secondScreenMode":"COMPANION","launchTarget":"dev.stonedmodder.fakeemulator","showLog":true}' \
  > /tmp/colo-scene.json
"$ADB" push /tmp/colo-scene.json /data/local/tmp/colo-scene.json >/dev/null
"$ADB" shell run-as "$PKG" cp /data/local/tmp/colo-scene.json files/settings.json || exit 2
printf '{"uri":"%s","displayName":"pokedex-disc.iso","format":"ISO"}' "$DISC_URI" > /tmp/colo-disc.json
"$ADB" push /tmp/colo-disc.json /data/local/tmp/colo-disc.json >/dev/null
"$ADB" shell run-as "$PKG" cp /data/local/tmp/colo-disc.json files/disc.json || exit 2

echo "== launch and let the art extract =="
"$ADB" shell am force-stop "$PKG"
# Drop the art cache: the scene is about showing freshly extracted art for this disc, and a cached
# result from an earlier fixture would hide a broken extraction.
"$ADB" shell run-as "$PKG" rm -rf files/art 2>/dev/null
"$ADB" shell am start -n "$PKG/dev.stonedmodder.colosseum.MainActivity" --es page PLAY >/dev/null
# The banner/palette/sprites are read once per disc; give the hidden WebView time to finish before
# the panel capture, or the backdrop is empty and the screenshot proves nothing.
sleep 18
echo "art files:"
"$ADB" shell run-as "$PKG" ls -la files/art 2>/dev/null | tail -6

"$ROOT/tools/dual-shot.sh" "$PKG" "$PREFIX"
