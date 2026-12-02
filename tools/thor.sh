#!/usr/bin/env bash
#
# thor.sh — one command per debug iteration on the attached AYN Thor.
#
# The loop this replaces was hand-typed, and two of its steps produced false conclusions:
# `connectedDebugAndroidTest` uninstalls the debug app and takes the staged 1.46 GB disc with it,
# and a logcat reader started after the launch misses the crash the launch was meant to show.
# So this script installs with `adb install -r` (data survives), starts logcat *before* the
# activity, and never invokes the connected test task.
#
# The native core is not this script's job: it assumes libsms_port.so is already in
# app/src/main/jniLibs/armeabi-v7a/ and only assembles the APK around it.
#
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

# ┌───────────────────────────────────────────────────────────────────────────────────────────┐
# │ THE DISC — edit this path, or export THOR_ISO.                                             │
# │ It is copied to the app's files/disc.iso, which is where the port looks for it.            │
# └───────────────────────────────────────────────────────────────────────────────────────────┘
ISO_PATH="${THOR_ISO:-/home/deck/workspace/discs/Pokemon Colosseum (USA).iso}"

PKG="${THOR_PKG:-dev.stonedmodder.colosseum.debug}"
GAME_ACTIVITY="$PKG/dev.stonedmodder.colosseum.SdlGameActivity"
TEST_CLASS="${THOR_TEST_CLASS:-dev.stonedmodder.colosseum.SdlBootTest}"
TEST_RUNNER="$PKG.test/androidx.test.runner.AndroidJUnitRunner"
APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
TEST_APK="$ROOT/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
CORE_SO="$ROOT/app/src/main/jniLibs/armeabi-v7a/libsms_port.so"

STATE="$ROOT/tools/.thor"
TMP_DISC="/data/local/tmp/thor-disc.iso"
WAIT_SECONDS="${THOR_WAIT:-30}"
LAUNCH_MODE="${THOR_LAUNCH:-auto}"

ANDROID_HOME="${ANDROID_HOME:-/home/deck/android/sdk}"
JAVA_HOME="${JAVA_HOME:-/home/deck/android/jdk}"
ADB="${THOR_ADB:-$ANDROID_HOME/platform-tools/adb}"
SERIAL="${ANDROID_SERIAL:-}"

# The port logs under the tag `colo`; its crash handler logs under `Colosseum` and then _exit(3)s.
# These patterns are matched against `logcat -v threadtime`, where the tag sits between spaces.
PORT_PATTERN='(^|[[:space:]])colo[[:space:]]*:'
CRASH_PATTERN='(^|[[:space:]])Colosseum[[:space:]]*:|Fatal signal|Abort message|backtrace:|(^|[[:space:]])DEBUG[[:space:]]*:|#0[0-9] pc'

LOGFILE=""
LOGCAT_PID=""
INSTRUMENT_PID=""
ROUTE=""
VERSION=""

# ---------------------------------------------------------------------------------------------
# Output and failure
# ---------------------------------------------------------------------------------------------

say()  { printf '\n==> %s\n' "$*"; }
note() { printf '    %s\n' "$*"; }
die()  { printf '\nERROR: %s\n' "$*" >&2; exit 2; }

cleanup() {
  if [[ -n "${INSTRUMENT_PID:-}" ]]; then
    kill "$INSTRUMENT_PID" 2>/dev/null || true
    wait "$INSTRUMENT_PID" 2>/dev/null || true
  fi
  if [[ -n "${LOGCAT_PID:-}" ]]; then
    kill "$LOGCAT_PID" 2>/dev/null || true
    wait "$LOGCAT_PID" 2>/dev/null || true
  fi
}
trap cleanup EXIT

# ---------------------------------------------------------------------------------------------
# Device and app
# ---------------------------------------------------------------------------------------------

adbx() {
  if [[ -n "$SERIAL" ]]; then
    "$ADB" -s "$SERIAL" "$@"
  else
    "$ADB" "$@"
  fi
}

require_device() {
  [[ -x "$ADB" ]] || die "adb not found at $ADB (set ANDROID_HOME or THOR_ADB)"
  local state
  state="$(adbx get-state 2>&1 | tr -d '\r')" || die "adb could not talk to a device: $state"
  [[ "$state" == "device" ]] || die "device state is '$state', not 'device' — unlock the Thor, or set ANDROID_SERIAL"
}

serial_now() {
  if [[ -n "$SERIAL" ]]; then
    printf '%s' "$SERIAL"
  else
    adbx get-serialno 2>/dev/null | tr -d '\r'
  fi
}

app_installed() {
  local path
  path="$(adbx shell pm path "$PKG" 2>/dev/null | tr -d '\r' || true)"
  [[ "$path" == package:* ]]
}

require_app() {
  app_installed || die "$PKG is not installed on this device — install the debug build, or run ./tools/thor.sh run"
}

# Sets VERSION from the package dump; prints the app line. Returns 1 when not installed.
print_app() {
  if ! app_installed; then
    note "app:     $PKG — NOT INSTALLED"
    return 1
  fi
  local dump name code
  dump="$(adbx shell dumpsys package "$PKG" 2>/dev/null | tr -d '\r' || true)"
  name="${dump#*versionName=}"
  if [[ "$name" == "$dump" ]]; then name=""; fi
  name="${name%%$'\n'*}"
  name="${name%% *}"
  code="${dump#*versionCode=}"
  if [[ "$code" == "$dump" ]]; then code=""; fi
  code="${code%% *}"
  code="${code%%$'\n'*}"
  VERSION="${name:-?} (${code:-?})"
  note "app:     $PKG $VERSION"
}

print_device() {
  local model release sdk
  model="$(adbx shell getprop ro.product.model 2>/dev/null | tr -d '\r' || true)"
  release="$(adbx shell getprop ro.build.version.release 2>/dev/null | tr -d '\r' || true)"
  sdk="$(adbx shell getprop ro.build.version.sdk 2>/dev/null | tr -d '\r' || true)"
  say "device"
  note "serial:  $(serial_now)"
  note "model:   ${model:-unknown}"
  note "android: ${release:-unknown} (SDK ${sdk:-unknown})"
}

# ---------------------------------------------------------------------------------------------
# The disc
# ---------------------------------------------------------------------------------------------

disc_bytes() {
  adbx shell run-as "$PKG" stat -c %s files/disc.iso 2>/dev/null | tr -d '\r'
}

stage_disc() {
  require_app
  [[ -f "$ISO_PATH" ]] || die "disc image not found: $ISO_PATH — set THOR_ISO or edit ISO_PATH at the top of this script"

  local size
  size="$(stat -c %s "$ISO_PATH")"
  say "staging the disc"
  note "source: $ISO_PATH ($size bytes)"
  note "target: $PKG:files/disc.iso"
  note "pushing through /data/local/tmp; 1.4 GB over USB takes a little while"

  adbx push "$ISO_PATH" "$TMP_DISC" >/dev/null || die "adb push failed"
  adbx shell run-as "$PKG" mkdir -p files || die "run-as failed — is this the debuggable debug build?"
  adbx shell run-as "$PKG" cp "$TMP_DISC" files/disc.iso || die "run-as cp to files/disc.iso failed"
  adbx shell rm -f "$TMP_DISC" >/dev/null 2>&1 || true

  local remote
  remote="$(disc_bytes || true)"
  [[ "$remote" == "$size" ]] || die "staged disc is ${remote:-missing} bytes, expected $size"
  note "verified: files/disc.iso is $remote bytes"
}

ensure_disc() {
  local want="" have=""
  if [[ -f "$ISO_PATH" ]]; then want="$(stat -c %s "$ISO_PATH")"; fi
  have="$(disc_bytes || true)"

  if [[ -n "$want" && "$have" == "$want" ]]; then
    note "disc already staged: files/disc.iso ($have bytes)"
    return 0
  fi
  if [[ ! -f "$ISO_PATH" ]]; then
    if [[ -n "$have" ]]; then
      say "disc"
      note "host image is missing; keeping the copy already on the device ($have bytes)"
      return 0
    fi
    die "no disc on the device and no image at $ISO_PATH"
  fi
  say "disc"
  if [[ -n "$have" ]]; then
    note "staged copy is ${have} bytes, host image is $want — re-staging"
  else
    note "files/disc.iso is missing — staging it now"
  fi
  stage_disc
}

# ---------------------------------------------------------------------------------------------
# Build, install, launch
# ---------------------------------------------------------------------------------------------

build_apk() {
  say "building the APK (the native core is assumed to be in jniLibs already)"
  if [[ ! -f "$CORE_SO" ]]; then
    note "WARNING: $CORE_SO is missing; this APK will not contain a game core"
  fi
  ( cd "$ROOT" && JAVA_HOME="$JAVA_HOME" ANDROID_HOME="$ANDROID_HOME" \
      ./gradlew --console=plain :app:assembleDebug ) || die "gradle :app:assembleDebug failed"
  [[ -f "$APK" ]] || die "the build reported success but $APK is missing"
}

install_apk() {
  say "installing with adb install -r (app data and the staged disc survive)"
  local out
  out="$(adbx install -r "$APK" 2>&1)" || die "adb install failed: $out"
  grep -q "Success" <<< "$out" || die "adb install did not report Success: $out"
  require_app
}

build_test_apk() {
  say "building the instrumentation APK"
  ( cd "$ROOT" && JAVA_HOME="$JAVA_HOME" ANDROID_HOME="$ANDROID_HOME" \
      ./gradlew --console=plain :app:assembleDebugAndroidTest ) || die "gradle :app:assembleDebugAndroidTest failed"
  [[ -f "$TEST_APK" ]] || die "the test build reported success but $TEST_APK is missing"
  local out
  out="$(adbx install -r "$TEST_APK" 2>&1)" || die "installing the test APK failed: $out"
  grep -q "Success" <<< "$out" || die "the test APK install did not report Success: $out"
}

start_launch() {
  local name="$1"
  case "$name" in
    am)
      local out rc=0
      out="$(adbx shell am start -W -n "$GAME_ACTIVITY" 2>&1)" || rc=$?
      printf '%s\n' "$out" | sed 's/^/    /'
      if [[ "$rc" -eq 0 ]] && grep -q "Starting:" <<< "$out" &&
         ! grep -qiE 'Error|Exception|Permission Denial' <<< "$out"; then
        ROUTE="am start"
        return 0
      fi
      note "am start was refused (the game activity is not exported)"
      return 1
      ;;
    runas)
      local out rc=0
      out="$(adbx shell run-as "$PKG" /system/bin/am start -W -n "$GAME_ACTIVITY" 2>&1)" || rc=$?
      printf '%s\n' "$out" | sed 's/^/    /'
      if [[ "$rc" -eq 0 ]] && grep -q "Starting:" <<< "$out" &&
         ! grep -qiE 'Error|Exception|Permission Denial' <<< "$out"; then
        ROUTE="run-as am start"
        return 0
      fi
      note "starting as the app's uid was refused too"
      return 1
      ;;
    instrument)
      build_test_apk
      say "launching through instrumentation ($TEST_CLASS)"
      note "the test starts the activity itself, then closes it after its hold"
      adbx shell am instrument -w -r -e class "$TEST_CLASS" "$TEST_RUNNER" \
        > "$RUN_DIR/instrument.txt" 2>&1 &
      INSTRUMENT_PID=$!
      ROUTE="instrumentation ($TEST_CLASS)"
      return 0
      ;;
    *)
      die "unknown launch mode '$name' (use auto, am, runas or instrument)"
      ;;
  esac
}

launch_game() {
  say "launching the game activity"
  case "$LAUNCH_MODE" in
    am)         start_launch am || die "am start could not launch $GAME_ACTIVITY" ;;
    runas)      start_launch runas || die "run-as am start could not launch $GAME_ACTIVITY" ;;
    instrument) start_launch instrument ;;
    auto)
      if start_launch am; then
        :
      elif start_launch runas; then
        :
      else
        start_launch instrument
      fi
      ;;
    *) die "unknown THOR_LAUNCH='$LAUNCH_MODE' (use auto, am, runas or instrument)" ;;
  esac
  note "route: $ROUTE"
}

# ---------------------------------------------------------------------------------------------
# Logcat
# ---------------------------------------------------------------------------------------------

start_logcat() {
  LOGFILE="$RUN_DIR/logcat.txt"
  say "starting logcat capture before anything launches"
  adbx logcat -c >/dev/null 2>&1 || true
  adbx logcat -v threadtime > "$LOGFILE" 2>&1 &
  LOGCAT_PID=$!
  # Give the reader a moment to attach; a line emitted before this would be lost evidence.
  sleep 0.5
  kill -0 "$LOGCAT_PID" 2>/dev/null || die "logcat exited immediately — nothing would be captured"
  note "capturing to $LOGFILE"
}

port_lines() { grep -E "$PORT_PATTERN" "$1" 2>/dev/null || true; }
crash_lines() { grep -E "$CRASH_PATTERN" "$1" 2>/dev/null || true; }

report() {
  local nport ncrash
  nport="$(grep -cE "$PORT_PATTERN" "$LOGFILE" 2>/dev/null || true)"
  ncrash="$(grep -cE "$CRASH_PATTERN" "$LOGFILE" 2>/dev/null || true)"

  say "port log (tag colo) — ${nport:-0} line(s)"
  if [[ "${nport:-0}" != "0" ]]; then
    port_lines "$LOGFILE" | tail -n 200 | sed 's/^/    /'
  else
    note "(none)"
  fi

  if [[ "${ncrash:-0}" != "0" ]]; then
    say "crash / caller evidence — ${ncrash} line(s)"
    crash_lines "$LOGFILE" | tail -n 120 | sed 's/^/    /'
  else
    note "no crash or tombstone lines"
  fi
}

wait_for_port() {
  local started=$SECONDS
  local deadline=$(( started + WAIT_SECONDS ))
  say "waiting up to ${WAIT_SECONDS}s for the first 'colo' line"
  while (( SECONDS < deadline )); do
    if grep -qE "$PORT_PATTERN" "$LOGFILE" 2>/dev/null; then
      return 0
    fi
    # Instrumentation holds the activity for a fixed time and then closes it: stop when it ends.
    if [[ -n "${INSTRUMENT_PID:-}" ]] && ! kill -0 "$INSTRUMENT_PID" 2>/dev/null; then
      sleep 0.5
      if grep -qE "$PORT_PATTERN" "$LOGFILE" 2>/dev/null; then return 0; fi
      note "instrumentation finished without a 'colo' line"
      return 1
    fi
    # The crash handler logs before _exit(3); if that is all we get, do not burn the whole timeout.
    if (( SECONDS - started >= 3 )) &&
       grep -qE '(^|[[:space:]])Colosseum[[:space:]]*:|Fatal signal' "$LOGFILE" 2>/dev/null; then
      note "the app reported a crash before logging 'colo'"
      return 1
    fi
    sleep 0.5
  done
  return 1
}

# ---------------------------------------------------------------------------------------------
# Screenshot
# ---------------------------------------------------------------------------------------------

take_screenshot() {
  local out="$1" tmp="$1.part" magic
  mkdir -p "$(dirname "$out")"
  say "screenshot -> $out"
  if ! adbx exec-out screencap -p > "$tmp" 2>/dev/null; then
    rm -f "$tmp"
    note "screencap failed"
    return 1
  fi
  magic="$(od -An -tx1 -N4 "$tmp" 2>/dev/null | tr -d ' \n' || true)"
  if [[ "$magic" != "89504e47" ]]; then
    note "screencap did not return a PNG (${magic:-empty}); keeping nothing"
    rm -f "$tmp"
    return 1
  fi
  mv "$tmp" "$out"
  return 0
}

# ---------------------------------------------------------------------------------------------
# Commands
# ---------------------------------------------------------------------------------------------

cmd_run() {
  require_device

  local serial
  serial="$(serial_now)"
  say "run on $serial"
  print_device
  print_app || true
  local version_before="$VERSION"

  build_apk
  install_apk

  say "installed"
  print_app || die "$PKG disappeared right after install"
  if [[ -n "$version_before" && "$VERSION" != "$version_before" ]]; then
    note "(was $version_before before this build)"
  fi
  local core_note="MISSING"
  if [[ -f "$CORE_SO" ]]; then core_note="$(stat -c %s "$CORE_SO") bytes"; fi
  note "core: $(basename "$CORE_SO") ($core_note)"

  ensure_disc

  local base="$STATE/runs/$(date +%Y%m%d-%H%M%S)" n=1
  RUN_DIR="$base"
  while [[ -e "$RUN_DIR" ]]; do
    RUN_DIR="$base-$n"
    n=$(( n + 1 ))
  done
  mkdir -p "$RUN_DIR"
  printf '%s\n' "$RUN_DIR" > "$STATE/last"

  start_logcat

  say "forcing a clean start"
  adbx shell am force-stop "$PKG" >/dev/null 2>&1 || true
  adbx shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true

  launch_game

  {
    printf 'at=%s\n' "$(date -Is)"
    printf 'serial=%s\n' "$serial"
    printf 'package=%s\n' "$PKG"
    printf 'version=%s\n' "$VERSION"
    printf 'route=%s\n' "$ROUTE"
    printf 'iso=%s\n' "$ISO_PATH"
    printf 'disc_bytes=%s\n' "$(disc_bytes || true)"
    printf 'apk=%s\n' "$APK"
  } > "$RUN_DIR/meta.txt"

  if wait_for_port; then
    note "the port logged"
    sleep 1
    take_screenshot "$RUN_DIR/screenshot.png" || true
    report
    say "artifacts: $RUN_DIR"
    note "next: ./tools/thor.sh log   ./tools/thor.sh shot shot.png"
  else
    take_screenshot "$RUN_DIR/screenshot.png" || true
    report
    if [[ -f "$RUN_DIR/instrument.txt" ]]; then
      say "instrumentation output (tail)"
      tail -n 40 "$RUN_DIR/instrument.txt" | sed 's/^/    /' || true
    fi
    say "artifacts: $RUN_DIR"
    die "no 'colo' log line within ${WAIT_SECONDS}s — the port never logged (evidence above)"
  fi
}

cmd_log() {
  local last
  last="$(cat "$STATE/last" 2>/dev/null || true)"
  [[ -n "$last" ]] || die "no run recorded yet — run ./tools/thor.sh run"
  LOGFILE="$last/logcat.txt"
  [[ -f "$LOGFILE" ]] || die "the last run has no logcat file: $LOGFILE"

  say "last run"
  note "directory: $last"
  if [[ -f "$last/meta.txt" ]]; then
    sed 's/^/    /' "$last/meta.txt"
  fi
  report
  if ! grep -qE "$PORT_PATTERN" "$LOGFILE" 2>/dev/null; then
    die "that run logged no 'colo' lines (see the crash evidence above)"
  fi
}

cmd_shot() {
  [[ $# -ge 1 && -n "$1" ]] || die "usage: $0 shot <file.png>"
  require_device
  take_screenshot "$1" || die "screenshot failed"
}

cmd_disc() {
  require_device
  require_app
  stage_disc
}

usage() {
  cat <<EOF
thor.sh — one command per iteration on the AYN Thor.

  ./tools/thor.sh run              assemble, install -r, stage the disc, capture logcat,
                                   launch the game, wait, print port/crash lines + a screenshot
  ./tools/thor.sh log              port (tag colo) and crash lines from the last run
  ./tools/thor.sh shot <file.png>  screenshot from the device
  ./tools/thor.sh disc             stage the disc into the app's files/disc.iso
  ./tools/thor.sh --help

The disc:
  ISO_PATH (editable at the top of this script), default:
    $ISO_PATH

Environment overrides:
  THOR_ISO        disc image path
  THOR_PKG        package name (default: dev.stonedmodder.colosseum.debug)
  THOR_WAIT       seconds to wait for the first 'colo' line (default: 30)
  THOR_LAUNCH     auto | am | runas | instrument   (default: auto)
  THOR_TEST_CLASS instrumentation class (default: dev.stonedmodder.colosseum.SdlBootTest)
  THOR_ADB        path to adb
  ANDROID_SERIAL  device serial when more than one device is attached

How it keeps evidence:
  * installs with "adb install -r", so app data and the staged 1.46 GB disc survive
  * never runs connectedDebugAndroidTest (it uninstalls the debug app and deletes the disc)
  * starts logcat before the activity, so a crash cannot erase the lines that explain it
  * fails loudly when the app is missing, the disc is missing, or no 'colo' line appears

Artifacts: tools/.thor/runs/<timestamp>/{logcat.txt,screenshot.png,meta.txt}
EOF
}

main() {
  local cmd="${1:-}"
  case "$cmd" in
    run)      shift; cmd_run "$@" ;;
    log)      shift; cmd_log "$@" ;;
    shot)     shift; cmd_shot "$@" ;;
    disc)     shift; cmd_disc "$@" ;;
    help|-h|--help) usage ;;
    "")       usage; exit 2 ;;
    *)        printf 'unknown command: %s\n\n' "$cmd" >&2; usage >&2; exit 2 ;;
  esac
}

main "$@"
