#!/usr/bin/env bash
# Captures BOTH of the device's screens and writes composites that read as one dual-screen device.
#
# The companion panel is captured from inside the app (PixelCopy) because the host cannot screencap
# an emulator's virtual display; the main window comes from `screencap`. Two layouts are written:
#
#   dual/stacked.png       top screen above bottom screen — the AYN Thor's real shape
#   dual/side-by-side.png  the same two panels left to right, for wide README banners
#
#   ./tools/dual-shot.sh [packageName] [name-prefix]
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PKG="${1:-dev.stonedmodder.colosseum.debug}"
NAME="${2:-}"                       # optional prefix, e.g. "wide-on-" / "wide-off-"
ADB="${ANDROID_HOME:-/home/deck/android/sdk}/platform-tools/adb"
OUT="$ROOT/docs/screenshots/dual"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

mkdir -p "$OUT"
command -v ffmpeg >/dev/null || { echo "ffmpeg is required" >&2; exit 2; }

echo "== main window =="
"$ADB" shell am force-stop "$PKG" >/dev/null
"$ADB" shell am start -n "$PKG/dev.stonedmodder.colosseum.MainActivity" ${3:-} >/dev/null
sleep 3
"$ADB" exec-out screencap -p > "$WORK/main.png" || exit 2
node "$ROOT/tools/png-brightness.mjs" "$WORK/main.png"

echo "== companion panel (PixelCopy inside the app) =="
"$ADB" shell am force-stop "$PKG"
"$ADB" shell am start -n "$PKG/dev.stonedmodder.colosseum.MainActivity" --ez capture-companion true >/dev/null
# The app posts the capture 2.5 s after launch; the panel needs to compose and draw a frame first.
sleep 9
REMOTE="/sdcard/Android/data/$PKG/files/panel.png"
if ! "$ADB" shell test -f "$REMOTE"; then
  echo "no panel capture: is a second display attached, and SecondScreenMode not OFF?" >&2
  exit 3
fi
"$ADB" pull "$REMOTE" "$WORK/panel.png" >/dev/null 2>&1
node "$ROOT/tools/png-brightness.mjs" "$WORK/panel.png"

echo "== compositing =="
# Stacked: both scaled to the same width so the two panels line up like a clamshell.
ffmpeg -v error -y -i "$WORK/main.png" -i "$WORK/panel.png" -filter_complex \
  "[0:v]scale=1200:-2[a];[1:v]scale=1200:-2[b];[a]pad=iw:ih+16:0:0:color=#05070C[a2];[a2][b]vstack=inputs=2" \
  -frames:v 1 "$OUT/${NAME}stacked.png"
# Side by side: matched height, a gutter between the screens.
ffmpeg -v error -y -i "$WORK/main.png" -i "$WORK/panel.png" -filter_complex \
  "[0:v]scale=-2:1080[a];[1:v]scale=-2:1080[b];[a]pad=iw+28:ih:0:0:color=#05070C[a2];[a2][b]hstack=inputs=2" \
  -frames:v 1 "$OUT/${NAME}side-by-side.png"

for file in "$OUT/${NAME}stacked.png" "$OUT/${NAME}side-by-side.png"; do
  ffprobe -v error -select_streams v:0 -show_entries stream=width,height -of csv=p=0 "$file" \
    | xargs -I{} echo "$(basename "$file"): {}"
  node "$ROOT/tools/png-brightness.mjs" "$file"
done
