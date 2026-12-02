# 05 — Scripted input cannot drive menus: root cause

Blocker 4 in `docs/HANDOFF.md` (line 86). Status: **diagnosed, not fixed**. Nothing in this
document was measured on the device; every claim is anchored to source, and the two claims that
need a device are listed in §7.

Trees read: `pkmn-colosseum` (decomp, the game's own input and menu code), `port` (the native port's
`host/`), `colo-droid` (docs only — the `input.script` reader is not in this repo, see §7.1).

---

## 1. TL;DR

The script is not wrong, the mapping is not wrong, and the game is not ignoring the D-pad. The
**script's timeline is counted in pad reads, and a pad read is not a frame.**

`PADRead` is called from the game's SI sampling callback, which the port runs once per *retrace*
inside `colo_poll()` — and retraces arrive **in bursts**, several at a time, when the game thread
finally polls. The game itself samples the pad once per *frame* (`GSinputRead` copies
`latched` → `current`), and only that single copy is visible to the menu code. Every read in a
burst but the last is thrown away.

Consequences, all of which match the reported symptoms:

* A scripted window of *N* reads covers *N / reads-per-frame* frames. In-game the game runs at
  7.6 fps while reads advance at ~31/s → **~4 reads per frame**, so the default 6-read hold is
  ~1.5 frames, and a burst can swallow a whole window.
* A press is a **snapshot**, never a latch. A press that begins and ends between two frames is
  invisible: nothing in the port remembers "this was down since you last looked".
* A direction or a stick needs to be *present at the sampling instant* and (for repeats) *stay*
  present across several frames. A one-frame blip gives exactly one cursor step, or none — which
  reads as "the cursor did not move". A (0x100) and START (0x1000) only need one frame, and their
  tests used long windows, which is why they appear to work.
* Because the read:frame ratio depends on how the game polls, **the same script lands at a
  different game moment on every run** — which is exactly the flakiness being reported.

Fix: accumulate the script's output across a frame and hold it for two frames, keyed on
`GXPC_FrameCount()` (§4).

---

## 2. The pipeline, end to end

| # | Step | Where |
| --- | --- | --- |
| 1 | 59.94 Hz timer thread raises a retrace, **uncapped** (`retrace_pending++`) | `port/host/os.c:475-481` (`colo_retrace_tick`), thread at `os.c:859-882` |
| 2 | Pending retraces are drained **in a loop, back to back**, at the game thread's next poll | `port/host/os.c:322-341` (`deliver_locked`, `while (retrace_pending) { … colo_vi_retrace_locked(); }`) |
| 3 | Each retrace calls the pad sampler | `port/host/vi.c:47` → `colo_pad_sample()` |
| 4 | …which calls the game's SI sampling callback | `port/host/sdk.c:216-218` (`pad_sampling_cb`, set by `PADSetSamplingCallback`) |
| 5 | The callback reads all four ports and latches the result | `pkmn-colosseum/src/game/input/input.c:320-368` (`inputPadCallback`): `PADRead(status)` at :327, `memcpy(&pad->latched, s, sizeof(PADStatus))` at :349 |
| 6 | `PADRead` is the port's: script → pad state → guest `PADStatus[4]` | `port/host/pad.cpp:902-1090`; script merge at :942-945; write at :1031-1039 |
| 7 | The script's read counter advances **here**, once per read | `port/host/testpad.c:140` (`reads++` in `colo_test_pad`) |
| 8 | The script's window test is in reads | `port/host/testpad.c:117` (`reads >= e->from && reads < e->to`) |
| 9 | Once per **frame**, the game copies `latched` → `current` | `pkmn-colosseum/src/game/input/input.c:435-462` (`GSinputRead`), `memcpy(&pad->current, &pad->latched, …)` at :451 |
| 10 | Buttons come from `current` only | `input.c:535-542` (`fn_800F7BC4` → `pad->current.button`) |
| 11 | Menu reads the stick from `current` too | `input.c:563-585` (`GSinputGetLeftStickXData/YData`, `filtered == 0` → `pad->current.stickX/Y`) |
| 12 | Menu turns pad bits + stick into menu bits | `src/game/menu.c:1065-1113` (`_menuGetGcKeyInfo`) |
| 13 | Menu turns menu bits into `pressed` / `repeat` / `held` | `src/game/menu.c:1119-1215` (`_menuUpdateKeyInfo`) |
| 14 | Cursor moves on `repeatKeys` | `src/game/menu_r50_80102F38_o3.c:119` (`keys = windowGetKeyInfo()->repeatKeys`) |

`MenuKeyInfo` is `{u16 keys, previousKeys, pressedKeys, repeatKeys, heldKeys; s8 repeatTimer[16];}`
(`src/game/window_exact_801054B8.c:21-28`).

So the chain is: **script read → `latched` (every retrace) → `current` (once per frame) → menu.**
Step 9 is where everything that is not the last read of a burst dies.

### The arithmetic

* `reads` advances once per `PADRead` (step 7), and `PADRead` runs once per delivered retrace
  (steps 1-6).
* Measured on the Thor: **~31 reads/s** (`docs/HANDOFF.md:96`) while in-game frames take ~130 ms
  (**7.6 fps**, `HANDOFF.md:76-79`).
* 31 / 7.6 ≈ **4.1 reads per frame**. A read is therefore ~32 ms of game time, and one frame's
  sample keeps exactly one of every ~4 reads.
* The default hold is **6 reads** (`port/host/testpad.c:70`, `COLO_INPUT_HOLD`), i.e. ~1.5 frames
  — and if those 6 reads are delivered as one burst inside a single `colo_poll()`, they cover
  **0 frames**: `latched` is overwritten 6 times and `GSinputRead` copies the last one.
* On the title screen the same script is ~8× longer in frames (60 fps), which is why a script
  tuned there behaves differently in-game.

There is no latch anywhere between steps 5 and 9, and none in `pad.cpp`: the port has no notion of
"this button was down at some point since the last frame". On the console it does not need one,
because the SI samples at 60 Hz and the game reads at 60 Hz — 1:1. Here it is ~4:1 with the 4
arriving together.

---

## 3. Why an edge survives and a level does not

Both an edge and a level need one visible frame; the difference is what one visible frame buys.

| Input | One visible frame gives | Reads as |
| --- | --- | --- |
| A (0x100), START (0x1000) | one `pressed` bit → confirm / advance | "A works" |
| D-pad direction (0x1..0x8) | one `repeatKeys` bit → one cursor step | "the cursor didn't move" (one item in a list, easy to miss) |
| Held stick | a few px of movement, then nothing | "the cursor didn't move" |
| Repeat (hold to scroll) | nothing — needs 2+ consecutive frames | "repeated presses do nothing" |

Two further things make directions and the stick worse than buttons, and both are real:

1. **The stick has a floor of ~43.** `_menuGetGcKeyInfo` thresholds the stick at `0x20` = 32
   (`menu.c:1081-1082`), but it reads `pad->current.stickX/Y`, which `inputClampSticks` has
   already put through a ±10 dead zone and clamped to a circle of radius 56 *in place*
   (`src/game/input/input.c:172-191`, mode 2, set by `GSinputSetClamping(i, 2)` at
   `src/game/main.c:602`). So a scripted `:40` arrives as 30 and never crosses 32; `:100` arrives
   as 56 and does. Scripts must send ±100, not ±40.
2. **`inputSmoothStick` is a 7-frame ramp** (`GSinputSetSmoothingRate(i, 7)`, `main.c:603`;
   filter at `input.c:196-251`). It only advances the filtered value while the target keeps
   moving, so a 1-2 frame pulse never reaches the filtered stick at all. Anything reading
   `GSinputGetLeftStick*Data(id, 1)` (the field camera, `pda_*`) sees nothing.

---

## 4. The fix

One place, ~20 lines: make the script's output **sticky across a frame**, keyed on the frame
counter the port already has (`GXPC_FrameCount()`, `port/ext/sms_gx/include/sms_gx/gx_pc.h:54`,
"display copies so far"). Hold each frame's accumulation for the frame it was seen in **and the
one after**, so it cannot matter whether `GSinputRead` runs before or after the present.

### 4.1 `host/testpad.c` — accumulate and hold

Add near the top of the file:

```c
/* The game samples the pad once per frame (GSinputRead copies latched -> current), but PADRead
 * runs once per retrace and those retraces arrive in bursts at the game thread's poll. A scripted
 * press shorter than one frame therefore falls between two samples: the frame copies `latched`
 * after the burst that already overwrote it. So what the script says is held for the frame it was
 * seen in and the one after, whatever the window's length. */
extern unsigned int GXPC_FrameCount(void);   /* sms_gx: display copies so far */
```

and in `colo_test_pad` (`host/testpad.c:121-145`), replace the tail

```c
    reads++;
    *buttons = 0; *x = 0; *y = 0; colo_test_cx = colo_test_cy = 0;
    if (colo_test_step_before) colo_test_step_before();
    if (script_pad(buttons, x, y)) return 1;
    return colo_test_step_input ? colo_test_step_input(buttons, x, y) : 0;
```

with

```c
    reads++;
    *buttons = 0; *x = 0; *y = 0; colo_test_cx = colo_test_cy = 0;
    if (colo_test_step_before) colo_test_step_before();
    int matched = script_pad(buttons, x, y);
    if (!matched && colo_test_step_input) matched = colo_test_step_input(buttons, x, y);

    /* hold this frame's and last frame's, so a press cannot fall between two samples */
    static u32 frame = 0xFFFFFFFFu;
    static u16 cur_b, prev_b; static s8 cur_x, cur_y, prev_x, prev_y;
    const u32 now = GXPC_FrameCount();
    if (now != frame) {
        frame = now;
        prev_b = cur_b; prev_x = cur_x; prev_y = cur_y;
        cur_b = 0; cur_x = cur_y = 0;
    }
    cur_b |= *buttons;
    if (*x || *y) { cur_x = *x; cur_y = *y; }
    *buttons |= (u16)(cur_b | prev_b);
    if (!*x && !*y) { *x = cur_x ? cur_x : prev_x; *y = cur_y ? cur_y : prev_y; }
    return matched || *buttons || *x || *y;
```

`colo_test_pad2` (`host/testpad.c:150-169`) wants the same treatment for player 2.

Nothing in `pad.cpp` changes: it already ORs the script into the port-0 state
(`host/pad.cpp:942-945`) and writes it to the guest `PADStatus` (`:1031-1039`).

### 4.2 Make the window a frame count, not a read count

With §4.1 a window only has to cover **one frame**. Two things make that predictable:

* Set `COLO_INPUT_HOLD` (default 6 reads, `testpad.c:70`) to at least `2 × reads-per-frame`
  (≈ 8-10 in-game) for any script that must be robust, or
* express the window in frames: `from = f * reads_per_frame`, `to = from + hold`, with
  `reads_per_frame` measured once at startup from `GXPC_FrameCount()` and `colo_test_reads`
  (one log line gives it: `reads / frames`).

A cheap and strictly better variant: on the first read of each frame, if the previous frame saw
**no** input and the current entry is still inside its window, re-assert it. That turns a
read-window into a frame-window without changing any script file.

### 4.3 Script hygiene that follows from §3

* Stick values must be ±100 (anything under ±43 never crosses the menu's 0x20 threshold after the
  ±10 dead zone).
* A hold that must scroll needs ≥ 3 frames of window, i.e. ≥ 12 reads in-game.
* Do not press L+R in a script unless fast-forward is wanted: `pad.cpp:968-996` strips both and
  the game sees neither.

---

## 5. Proving it without guessing

The instruments already exist; three commands decide between "sampling" and "menu".

1. **Did the bit reach the game?** `COLO_DEBUG_MENU=1` makes `host/test.c:62-70` log
   `buttons(1) = 0008 @<retrace>` whenever `fn_800F7BC4(1)` changes. Script a 30-read UP.
   * No line → the press never became a visible frame: §4 is the fix.
   * A line but no cursor movement → the fault is downstream (`repeatKeys` / `keyPort`), and §3.1
     is the thing to look at.
2. **What is the read:frame ratio?** `COLO_DEBUG_PAD=1` (`pad.cpp:1028-1029`) logs every change of
   port 0's state with its buttons and stick; adding `GXPC_FrameCount()` to that one `colo_log`
   gives reads and frames in the same line, which turns §2's ~4.1 estimate into a measurement.
3. **Burst size.** Log `colo_test_reads` in `colo_pad_sample` (`sdk.c:218`) and the gap between
   successive `GXPC_FrameCount()` values: N reads at one frame number = one burst.

---

## 6. Ruled out (checked, not the cause)

* **Bit layout.** `pad.cpp:115-118` (`BTN_LEFT 1 … BTN_START 0x1000`) matches the game's
  `PAD_BUTTON_*`, and `_menuGetGcKeyInfo` maps them correctly: 0x8→0x1 (up), 0x4→0x2, 0x1→0x4,
  0x2→0x8, 0x100→0x10, 0x1000→0x800 (`menu.c:1100-1111`).
* **`PADStatus` offsets.** The port writes button at +0, stickX +2, stickY +3, err +10
  (`pad.cpp:1031-1039`); the game's callback negates offsets 3 and 5 and copies 12 bytes
  (`input.c:347-349`). Consistent.
* **Connection.** Port 0 always reports `PAD_ERR_NONE` (`pad.cpp:457`, `connected = s.any || kb`,
  and `kb` is true for port 0), so `GSinputIsConnected(1)` is true — and A working proves it.
* **`GXPC_GameInputBlocked()`.** The script is applied *after* the blocked zeroing
  (`pad.cpp:929` then `:942`), so a renderer menu cannot swallow it.
* **Fast-forward stripping.** Only `TRIG_L|TRIG_R` are cleared (`pad.cpp:993-996`).
* **Window-open race.** `menuDaemon` updates the keys before it moves the cursor in the same frame
  (`menu_r50_80102014_prefix.c:472` then `:583`), so a press seen on a frame does reach
  `menuCursorNormal` that frame.
* **Repeat timer.** `repeatTimer` starts at 15 and is decremented by `GSgetFrameStep()`
  (`menu.c:1194`), which at 7.6 fps is ~8, so a *held* direction repeats every frame — the repeat
  logic is not the blocker, the visibility is.

---

## 7. Unverified assumptions

1. **The `input.script` reader is not in any tree here.** It exists only on the build machine
   (`/home/deck/workspace/pkmn-colosseum-full`); `colo-droid` has no code for it and
   `patches/android/*` never mention `input.script` or `COLO_INPUT`. This analysis assumes it is
   the documented one-line bridge to the existing reader — `setenv("COLO_INPUT_FILE",
   "<internal>/input.script", 1)` in `host/android_main.c` — because the entry syntax in
   `HANDOFF.md:94-96` is byte-for-byte `host/testpad.c`'s (`%u-%u:%x:%d:%d`, `:93-97`).
   **Check in one command:** `grep -n "input.script" host/android_main.c host/*.c` in the port
   tree on the build machine. If the reader is a separate implementation, §4.1 must be applied
   there instead, and its `reads` counter must be reconciled with `colo_test_reads`.
2. **`GSinputRead` has a per-frame caller that the decomp has not recovered.** In the C tree it is
   called only from `src/game/movie.c:264` and `src/game/main_tail.c:116` (a rumble task), yet a
   human's controller works, so a per-frame call exists in an asm-era stub. If it ever turns out
   to run *more* than once per frame, the menu's own `previousKeys` (`menu.c:1184-1185`) still
   makes a single-frame press work, so §4.1 stays correct — but the frame anchor should then be
   that call, not `GXPC_FrameCount`.
3. **The ~4.1 reads-per-frame figure** is derived from two separately measured numbers (31 reads/s,
   7.6 fps), not from a single instrumented run. §5.2/§5.3 measure it directly.
4. **Burst size is inferred** from `deliver_locked` draining `retrace_pending` in a loop
   (`os.c:332-336`) plus the uncapped increment in `colo_retrace_tick` (`os.c:475-481`); no log
   in this repo prints it.
