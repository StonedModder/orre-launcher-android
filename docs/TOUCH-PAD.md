# Touch pad: on-screen GameCube pad and its file contract

The launcher hosts a native port that expects a GameCube pad. On a dual-screen handheld with no
controller attached (the AYN Thor this port targets), the pad has to be on the glass. This document
covers the overlay, the state model behind it, and the file the native side reads.

Code:

| Piece | File |
| --- | --- |
| State, button bits, deadzone/clamp maths | `app/src/main/java/dev/stonedmodder/colosseum/input/PadState.kt` |
| Bridge contract, wire format, file writer | `app/src/main/java/dev/stonedmodder/colosseum/input/TouchPadBridge.kt` |
| Geometry and hit testing | `app/src/main/java/dev/stonedmodder/colosseum/ui/input/PadLayout.kt` |
| The composable | `app/src/main/java/dev/stonedmodder/colosseum/ui/input/TouchPadOverlay.kt` |
| Host | `GameActivity` (the surface the native port draws into) |

## When it is shown

Only while a game is running. `GameActivity` draws the overlay in the `PortBoot.Running` branch,
which is the branch where the native core loaded and owns the surface. Every other branch — the
diagnostic that explains a missing core, the launcher itself — draws no pad at all, so nothing sits
on top of the UI or steals a tap from it.

Debug builds add one exception, `--ez preview-touch-pad true` (or Settings → *Developer — debug
builds only* → *Preview touch pad*), which draws the same overlay over an empty black surface with
a banner saying no game is running. That is how `docs/screenshots/thor/TOUCH-PAD.png` was captured,
because the emulator cannot load the port.

## The controls

Left analogue stick, A/B/X/Y, L/R, Z, Start and a four-arm D-pad. The layout is two anchor tables
(landscape and portrait) expressed as fractions of the window; every radius is a fraction of the
short edge, so the pad scales with the display instead of stretching.

Hit testing is a pure function of the window size (`PadLayout.hitTest`), and it answers in a fixed
priority order — face buttons, D-pad, shoulders/Start, stick last — so the stick's large circle can
never swallow a button press. Every control's centre is asserted to hit itself and to sit inside
the window, at 1920×1080 and at 1080×2400.

## Multi-touch

Each pointer is claimed by the control it landed on, on the frame it goes down, and keeps that
control until it lifts:

* a thumb on the stick and a thumb on A work at the same time, in either order;
* a finger that slides off a button keeps it held (a real pad does not release on a slip);
* a finger that slides between buttons never takes over the other finger's control;
* a claimed touch is consumed, so it cannot also reach the surface underneath.

## The model

```kotlin
data class PadState(val stickX: Float = 0f, val stickY: Float = 0f, val buttons: Int = 0)
```

* Axes are `-1..1` with **+x right and +y up** — the console's convention, not Android's screen
  coordinates. The overlay converts at the boundary.
* `buttons` is a bitmask (below). `PadState.Empty` is the released state, and a released stick is
  exactly `0f` on both axes, so "nothing held" compares equal to `PadState.Empty`.

`PadMapping.stick(rawX, rawY)` is the only producer of axis values, in this order:

1. **clamp** each axis to `-1..1`;
2. **deadzone** `0.18` on the *magnitude* (not per axis — a per-axis deadzone axis-locks diagonals);
   inside it the result is exactly `(0, 0)`;
3. **re-scale** the remainder back to `0..1`, so leaving the deadzone is continuous;
4. take the **direction as a unit vector** first, so a full diagonal has magnitude 1.0
   (0.707 on each axis) and a corner is not "twice as far" as an edge.

A non-finite reading (NaN, ±Infinity) is treated as centred rather than poisoning the state.

## Button bit values

Contract, not implementation detail: these exact numbers go on the wire. They are written out
explicitly in `PadButton` so an enum reorder cannot silently remap a button.

| Button | Bit | Decimal |
| --- | --- | --- |
| A | `0x0001` | 1 |
| B | `0x0002` | 2 |
| X | `0x0004` | 4 |
| Y | `0x0008` | 8 |
| L | `0x0010` | 16 |
| R | `0x0020` | 32 |
| Z | `0x0040` | 64 |
| Start | `0x0080` | 128 |
| D-pad up | `0x0100` | 256 |
| D-pad down | `0x0200` | 512 |
| D-pad left | `0x0400` | 1024 |
| D-pad right | `0x0800` | 2048 |

`0x0FFF` is "everything held". Bits above `0x0800` are not used and are masked off on the wire.

## The bridge contract

```kotlin
interface TouchPadBridge {
    fun push(state: PadState)
}
```

The overlay knows nothing about files. `JsonLineTouchPadBridge(java.io.File)` is the implementation
shipped today; a test double, a JNI writer or a socket can replace it without touching the
composable.

## File format

Path: `files/touchpad/pad.jsonl` under the app's private files directory, i.e.

```
/data/user/0/dev.stonedmodder.colosseum.debug/files/touchpad/pad.jsonl
```

(the release package drops the `.debug` suffix). Created on first push, together with its directory.

One line per state, UTF-8, newline-terminated, replaced on every change:

```json
{"v":1,"x":0.000,"y":0.000,"btn":0,"t":1700000000000}
```

| Field | Type | Meaning |
| --- | --- | --- |
| `v` | int | Format version. `1` today. A reader must reject anything it does not know. |
| `x` | fixed-point number, 3 decimals | Stick X, `-1.000`..`1.000`, +right |
| `y` | fixed-point number, 3 decimals | Stick Y, `-1.000`..`1.000`, **+up** |
| `btn` | int | Button bitmask, decimal |
| `t` | int | Milliseconds since the Unix epoch when the state was produced |

Rules a reader can rely on:

* **The file always holds exactly one complete line**, and it is the *current* state, not a
  history. The writer puts the new line in `pad.jsonl.tmp` and renames it over the target, so a
  reader never opens a half-written file (rename is atomic within one filesystem).
* Numbers are written with `Locale.ROOT`, so a device set to a comma-decimal language writes
  `0.500`, not `0,500`.
* `-0.000` is never written; a rounded-to-zero axis is `0.000`.
* The writer never throws into the UI: a failed write is swallowed and retried on the next change.
* On leaving the surface the overlay pushes `PadState.Empty` once, so a button cannot stay held in
  the file after the game screen closes.

A minimal reader (C, polling):

```c
FILE *f = fopen("/data/.../files/touchpad/pad.jsonl", "r");
char line[160];
if (f && fgets(line, sizeof line, f)) {
    int v, btn; long long t;
    double x, y;
    if (sscanf(line, "{\"v\":%d,\"x\":%lf,\"y\":%lf,\"btn\":%d,\"t\":%lld}", &v, &x, &y, &btn, &t) == 5 && v == 1) {
        /* x, y in -1..1; btn per the table above */
    }
}
if (f) fclose(f);
```

`sscanf` with that literal format is deliberately strict about field order: the writer emits the
fields in exactly that order, and a future version that adds a field bumps `v`.

## Tests

JVM (`app/src/test/java/dev/stonedmodder/colosseum/`):

* `input/PadMappingTest.kt` — deadzone, clamp, diagonal normalisation, direction preservation,
  released stick being exactly zero, NaN handling, every button bit, mask combination, set/clear.
* `input/TouchPadWireTest.kt` — exact line bytes, three-decimal formatting, negative zero, decimal
  bitmask, out-of-range clamping, JSON parse-back, file replacement, directory creation, no stray
  temp file.
* `ui/input/PadLayoutTest.kt` — every control reachable and inside the window at both orientations,
  empty space not a control, the A button not inside the stick, stick direction and saturation,
  knob placement.

Run them with:

```
JAVA_HOME=/home/deck/android/jdk ANDROID_HOME=/home/deck/android/sdk \
  ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Instrumented (`app/src/androidTest/.../ui/input/TouchPadOverlayTest.kt`): four tests that drive the
composable through Compose's own pointer pipeline with two simultaneous pointers — stick + A in one
state, A + B combining in the mask without dropping the first finger, a finger dragged off a button
keeping it until it lifts, and a release ending in `PadState.Empty`. This is what proves the
multi-touch wiring; the JVM tests cannot inject pointers.

```
JAVA_HOME=/home/deck/android/jdk ANDROID_HOME=/home/deck/android/sdk \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=dev.stonedmodder.colosseum.ui.input.TouchPadOverlayTest
```

## Screenshot

`docs/screenshots/thor/TOUCH-PAD.png` — 1920×1080, mean luma 6.60 (checked with
`node tools/png-brightness.mjs`), captured from the running debug app on the emulator through the
debug preview. The pad is drawn over black because no game is running: the emulator has no
`libsms_port.so`, and the diagnostic strip along the **bottom edge** says so in one line, with the
live state and the bridge's path. The strip is outside every hit area, so the screenshot shows the
control layout itself rather than the diagnostics.

```
adb -s emulator-5554 shell settings delete global overlay_display_devices   # no second-screen inset
adb -s emulator-5554 shell wm size 1920x1080
adb -s emulator-5554 shell wm density 340
adb -s emulator-5554 shell am force-stop dev.stonedmodder.colosseum.debug
adb -s emulator-5554 shell am start -n dev.stonedmodder.colosseum.debug/dev.stonedmodder.colosseum.MainActivity \
  --ez preview-touch-pad true
adb -s emulator-5554 exec-out screencap -p > docs/screenshots/thor/TOUCH-PAD.png
```

The same run also exercises the touch path for real: holding a finger at the A button's centre
(`adb shell input swipe 1661 729 1661 729 5000`, i.e. a 5 s press at that point) makes the bridge
file read `{"v":1,"x":0.000,"y":0.000,"btn":1,…}`, and letting go leaves `"btn":0`.

What the image proves: the composable composes, the geometry lands where the tests say it does,
and the full set — stick, D-pad, A/B/X/Y, L, R, Z, Start — fits a 1920×1080 window without overlap.

### What is not proven

* The overlay over **live native frames**. There is no core on the emulator, so the surface
  underneath is black by design.
* **Real fingers on the Thor.** Multi-touch is proven by the instrumented test's synthetic
  two-pointer gestures, not by a hand on the hardware; the emulator's `input` tool only injects one
  pointer at a time.
* Latency and comfort in the hand, which need the actual device.
