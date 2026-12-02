# Driving the game unattended (the input channel that actually works)

No manual button presses are needed any more. This is the reliable path, and the two things that
make it work are both non-obvious.

## The two traps

1. **`adb shell input keyevent` does not drive this game.** It synthesises a down+up in the same
   millisecond, and the port samples the pad once per frame, so the press lands between frames and
   is discarded. This is the "scripted input cannot drive menus" entry in `docs/HANDOFF.md`.
2. **`sendevent` without `SYN_REPORT` is silently dropped.** Android's `InputReader` batches by
   sync event; a raw `EV_KEY`/`EV_ABS` write with no `EV_SYN SYN_REPORT` never reaches the app.
   This is the single reason raw injection "doesn't work" on Android.

## The device

```
add device 2: /dev/input/event9
  name: "Odin Controller"
  ABS_HAT0X  min -1 max 1      <- d-pad left/right
  ABS_HAT0Y  min -1 max 1      <- d-pad up/down
  ABS_X/Y    -32767..32767     <- sticks
  BTN_SOUTH (304)  BTN_EAST (305)  BTN_NORTH  BTN_WEST  BTN_TL/TR  BTN_START  BTN_SELECT
```

## The primitives

Every one of these is `event type, code, value`, then `0 0 0` (SYN_REPORT):

```sh
# d-pad up, held 600 ms
sendevent /dev/input/event9 3 17 -1; sendevent /dev/input/event9 0 0 0
sleep 0.6
sendevent /dev/input/event9 3 17 0;  sendevent /dev/input/event9 0 0 0

# A (BTN_SOUTH 304): confirm
sendevent /dev/input/event9 1 304 1; sendevent /dev/input/event9 0 0 0
sleep 0.15
sendevent /dev/input/event9 1 304 0; sendevent /dev/input/event9 0 0 0

# B (BTN_EAST 305): back
sendevent /dev/input/event9 1 305 1; sendevent /dev/input/event9 0 0 0
sleep 0.15
sendevent /dev/input/event9 1 305 0; sendevent /dev/input/event9 0 0 0
```

Codes: `3` = EV_ABS, `1` = EV_KEY, `0 0 0` = EV_SYN/SYN_REPORT.
`ABS_HAT0Y` = 17, `ABS_HAT0X` = 16.

## Verified end-to-end

From a cold launch to the overworld, unattended:

| Step | Action | Result |
| --- | --- | --- |
| 1 | `am start ... --ez launch-disc true` | title screen, `PRESS START` |
| 2 | BTN_SOUTH | main menu (STORY MODE / BATTLE MODE) |
| 3 | BTN_SOUTH | save-file select |
| 4 | BTN_SOUTH | "Is it okay to continue from here?" with **NO** highlighted |
| 5 | **d-pad up** (`ABS_HAT0Y -1` + SYN) | cursor moves to **YES** |
| 6 | BTN_SOUTH | loads the save |
| 7 | wait ~8 s | **overworld**, 275–282 draws/frame, 48,100 vertices/frame |

Confirm the cursor moved by comparing screenshot digests before/after, not by assuming the press
landed — that is how trap 1 was caught.

## What this measured

With the input channel reliable, the in-game numbers on the Thor are:

```
stats: 30 frames, 280.9 draws/frame, 48114 vertices/frame, 128.5 ms/frame total,
       1.1 ms/frame in sms_gx (textures 0.2, batches 0.5, copies 0.2, peeks 0.0, GPU waits 0.0)
GL calls/frame: glDrawElementsBaseVertex 285, glMapBufferRange 280, glUnmapBuffer 280, ...
```

`gxglthread-off` (GL on the game thread) drops `GPU waits` from 3.3 ms to 0.1 ms and changes the
total frame time by nothing. So the GL thread is not the problem.

**280 `glMapBufferRange` + 280 `glUnmapBuffer` per frame, one pair per draw, is the whole cost** —
about 128 ms of driver round-trip at ~88 µs per call, while the renderer's own code accounts for
1.1 ms. The fix is one map per frame, as `docs/android-port/02-perf-60fps.md` and
`08-ingame-perf-measured.md` both specify.

## File triggers the core reads

| Path (in `files/`) | Effect |
| --- | --- |
| `gxstats` | enables `SMS_GX_STATS=30` (per-frame stats) |
| `gxglthread-off` | runs GL on the game thread instead of its own |
| `input.script` | scripted pad input, **comma-separated** `start-end:hexbuttons[:x:y]` |

The `input.script` route works but is frame-timing sensitive; the `sendevent` route above is
deterministic and is what to use for unattended runs.
