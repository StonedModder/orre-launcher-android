#!/usr/bin/env bash
# Proves the second-screen panel on an emulator (or a real dual-screen device).
#
# Structural proof: dumpsys shows a window stack on a non-default display belonging to our
# package. Content proof: the app captures its own panel with PixelCopy (the host cannot screencap
# an emulator virtual display — `screencap -d` only accepts physical display ids) and the PNG is
# pulled and measured.
#
#   ./tools/dual-screen-check.sh [packageName]
#
# Defaults to the debug package (dev.stonedmodder.colosseum.debug).
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PKG="${1:-dev.stonedmodder.colosseum.debug}"
ADB="${ANDROID_HOME:-/home/deck/android/sdk}/platform-tools/adb"
OUT="$ROOT/docs/screenshots/dual"
OVERLAY="1240x1080/280"
REMOTE="/sdcard/Android/data/$PKG/files/panel.png"
fails=0

mkdir -p "$OUT"
note() { printf '%s\n' "$1"; }
fail() { printf 'FAIL: %s\n' "$1"; fails=$((fails + 1)); }
pass() { printf 'ok: %s\n' "$1"; }

if ! "$ADB" get-state >/dev/null 2>&1; then
  echo "No device/emulator attached." >&2
  exit 2
fi

second_display_id() {
  "$ADB" shell dumpsys display \
    | grep -oE 'displayId [0-9]+' | awk '{print $2}' | sort -un | awk '$1 != 0' | head -1
}

measure() { # measure <png> <label>
  if node "$ROOT/tools/png-brightness.mjs" "$1" > /tmp/colo-brightness.txt 2>&1; then
    cat /tmp/colo-brightness.txt
    local mean
    mean=$(sed -n 's/.*mean=\([0-9.]*\).*/\1/p' /tmp/colo-brightness.txt)
    if awk -v m="${mean:-0}" 'BEGIN { exit (m+0 > 6.0) ? 0 : 1 }'; then
      pass "$2 drew content (mean luma ${mean:-?})"
    else
      fail "$2 looks blank (mean luma ${mean:-?})"
    fi
  else
    fail "$2 is not a readable PNG"
  fi
}

note "== install and start =="
"$ADB" install -r "$ROOT/app/build/outputs/apk/debug/app-debug.apk" >/dev/null || { echo "install failed"; exit 2; }
"$ADB" shell am force-stop "$PKG"
CREATED_OVERLAY=0
if [ -z "$(second_display_id)" ]; then
  note "no second display yet; creating an overlay display"
  "$ADB" shell settings put global overlay_display_devices "$OVERLAY"
  CREATED_OVERLAY=1
  sleep 4
fi

SECOND="$(second_display_id)"
if [ -z "${SECOND:-}" ]; then
  fail "no secondary display available (overlay_display_devices may be blocked on this build)"
  exit 1
fi
pass "secondary display id=$SECOND"
"$ADB" shell dumpsys display | grep -oE '"Overlay #[0-9]+", displayId [0-9]+[^,]*, FLAG_[A-Z_, ]+' | sort -u | head -2

"$ADB" shell am start -W -n "$PKG/dev.stonedmodder.colosseum.MainActivity" | sed -n '1,5p'
sleep 4

note "== is the panel hosted on the second display? =="
DUMPSYS="$("$ADB" shell dumpsys window displays)"
printf '%s\n' "$DUMPSYS" | grep -E "mDisplayId=$SECOND" | head -3
printf '%s' "$DUMPSYS" | grep -q "mDisplayId=$SECOND" \
  && pass "a window stack exists on display $SECOND" \
  || fail "nothing is hosted on display $SECOND"
printf '%s' "$DUMPSYS" | grep -q "$PKG" \
  && pass "our package owns a window in the display list" \
  || fail "our package is not in the window list"
"$ADB" exec-out screencap -p > "$OUT/main-with-companion.png" 2>/dev/null

note "== panel content capture (PixelCopy from inside the app) =="
"$ADB" shell am force-stop "$PKG"
"$ADB" shell am start -n "$PKG/dev.stonedmodder.colosseum.MainActivity" --ez capture-companion true >/dev/null
sleep 7
if "$ADB" shell test -f "$REMOTE"; then
  "$ADB" pull "$REMOTE" "$OUT/companion-panel.png" >/dev/null 2>&1
  measure "$OUT/companion-panel.png" "companion panel"
else
  fail "the app did not write a panel capture (is the capture hook wired?)"
fi

note "== remove the display mid-session =="
if [ "$CREATED_OVERLAY" = "1" ]; then
  "$ADB" shell settings put global overlay_display_devices ""
  sleep 4
  NEW="$(second_display_id)"
  [ -z "$NEW" ] && pass "display removal handled (no secondary display left)" || fail "display $NEW survived removal"
else
  "$ADB" shell cmd display set-user-disabled "$SECOND" true 2>/dev/null \
    || note "this build offers no adb way to disable the display; only the overlay path proves removal"
  sleep 4
fi
"$ADB" shell pidof "$PKG" >/dev/null 2>&1 \
  && pass "app still alive after the second screen went away" \
  || fail "app died when the second screen was removed"
"$ADB" exec-out screencap -p > "$OUT/main-after-removal.png" 2>/dev/null

note "== bring it back =="
if [ "$CREATED_OVERLAY" = "1" ]; then
  "$ADB" shell settings put global overlay_display_devices "$OVERLAY"
  sleep 6
  "$ADB" shell am force-stop "$PKG"
  "$ADB" shell am start -n "$PKG/dev.stonedmodder.colosseum.MainActivity" --ez capture-companion true >/dev/null
  sleep 7
  if "$ADB" shell test -f "$REMOTE"; then
    "$ADB" pull "$REMOTE" "$OUT/companion-back.png" >/dev/null 2>&1
    measure "$OUT/companion-back.png" "companion panel after re-plugging"
  else
    fail "no capture after re-plugging"
  fi
  "$ADB" shell settings put global overlay_display_devices ""
else
  note "skipped: this run did not create the display"
fi

printf '\nscreenshots: %s\n' "$OUT"
printf '=== %d failed check(s) ===\n' "$fails"
exit "$fails"
