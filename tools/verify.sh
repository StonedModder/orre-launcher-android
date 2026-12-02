#!/usr/bin/env bash
# The gate for this port. Everything it prints is real: it runs the Kotlin build, the JVM unit
# tests, the web build, and (when a device or emulator is attached) the instrumented tests.
#
#   ./tools/verify.sh              build + unit tests + web build
#   ./tools/verify.sh --device     additionally install and run instrumented tests + screenshots
#
# Exit status is the number of failed gates, so `if ./tools/verify.sh; then` is meaningful.
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT" || exit 99

export JAVA_HOME="${JAVA_HOME:-/home/deck/android/jdk}"
export ANDROID_HOME="${ANDROID_HOME:-/home/deck/android/sdk}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"
ADB="$ANDROID_HOME/platform-tools/adb"
GRADLE_ARGS=(--no-daemon --max-workers=4 -Dorg.gradle.jvmargs=-Xmx3g -XX:MaxMetaspaceSize=768m)

fails=0
step() { printf '\n=== %s ===\n' "$1"; }
fail() { printf 'FAIL: %s\n' "$1"; fails=$((fails + 1)); }
pass() { printf 'ok: %s\n' "$1"; }

step "web bundle (esbuild)"
if [ -d web ]; then
  if (cd web && npm run --silent build); then pass "web build"; else fail "web build"; fi
else
  echo "skip: no web/ directory"
fi

step "kotlin: assembleDebug + unit tests"
if ./gradlew "${GRADLE_ARGS[@]}" :app:assembleDebug :app:testDebugUnitTest; then
  pass "gradle build + unit tests"
else
  fail "gradle build + unit tests"
fi

step "kotlin: assembleRelease (signed with the debug key, sideload build)"
if ./gradlew "${GRADLE_ARGS[@]}" :app:assembleRelease; then
  pass "release build"
else
  fail "release build"
fi

step "apk contents"
APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
if [ -f "$APK" ]; then
  size=$(stat -c%s "$APK")
  echo "debug apk: $APK ($size bytes)"
  unzip -l "$APK" | grep -q 'assets/pokedex/pokedex-stage.js' \
    && pass "pokedex assets packaged" || fail "pokedex assets missing from apk"
else
  fail "debug apk missing"
fi

step "unit test report"
REPORT_DIR="$ROOT/app/build/test-results/testDebugUnitTest"
if compgen -G "$REPORT_DIR/*.xml" > /dev/null; then
  python3 - "$REPORT_DIR" <<'PY'
import glob, sys, xml.etree.ElementTree as ET
tests = failures = errors = skipped = 0
for path in glob.glob(sys.argv[1] + '/*.xml'):
    root = ET.parse(path).getroot()
    tests += int(root.get('tests', 0))
    failures += int(root.get('failures', 0))
    errors += int(root.get('errors', 0))
    skipped += int(root.get('skipped', 0))
print(f"tests={tests} failures={failures} errors={errors} skipped={skipped}")
sys.exit(1 if failures or errors else 0)
PY
  [ $? -eq 0 ] && pass "unit tests" || fail "unit tests"
else
  fail "no unit test results"
fi

if [ "${1:-}" = "--device" ]; then
  step "device"
  if ! "$ADB" get-state >/dev/null 2>&1; then
    fail "no device attached"
  else
    "$ADB" shell getprop ro.build.version.sdk
    if ./gradlew "${GRADLE_ARGS[@]}" :app:connectedDebugAndroidTest; then
      pass "instrumented tests"
    else
      fail "instrumented tests"
    fi
  fi
fi

printf '\n=== %d failed gate(s) ===\n' "$fails"
exit "$fails"
