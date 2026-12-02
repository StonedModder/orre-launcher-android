# Handoff — native Colosseum port on Android, dual screen

Paste this into a fresh session. It is written to be self-contained: state, evidence, blockers, exact commands.

## Goal

Port the desktop Colosseum Launcher to a native Android app, with a real dual-screen companion on the
AYN Thor, a wide-screen toggle, and the game itself playable (native decompilation port, no emulator).
Must end playable, proven by execution, with screenshots in the repo.

## Repos and where things are

| What | Path | Remote / notes |
| --- | --- | --- |
| Android app | `/home/deck/workspace/colosseum-launcher-droid` | private `StonedModder/colosseum-launcher-droid`, branch `master` |
| Native port | `/home/deck/workspace/pkmn-colosseum-full` | the decomp+port tree; `build/` is git-ignored |
| Decomp | `/home/deck/workspace/pkmn-decomp` | at `c2684d5`; mirror is generated into the port's `build/mirror` |
| Perf build worktree | `/tmp/colo-perf` | git worktree at the last app commit, used when agents were editing the main tree |
| Discs | `/home/deck/workspace/discs/` | `Pokemon Colosseum (USA).iso`, GC6E01, 1,459,978,240 bytes |

Latest commits: app `23258e4`, port `f19669a`. Both trees are clean apart from ignored build output.

## Device

AYN Thor, Android 13, `abilist32 = armeabi-v7a,armeabi`. ADB serial `cb392988`.
Package `dev.stonedmodder.colosseum.debug`. Disc at `files/disc.iso` (internal) — the port boots that.

`SdlGameActivity` is **not exported**; start the game through the launcher:

```
adb shell am start -n dev.stonedmodder.colosseum.debug/dev.stonedmodder.colosseum.MainActivity --ez launch-disc true
```

## Build commands

Port (never set `COLO_ANDROID_EXE`; that produces a non-PIE ET_EXEC under a `.so` name):

```
NDK=/home/deck/android/sdk/ndk/29.0.14206865
TC=$NDK/toolchains/llvm/prebuilt/linux-x86_64
export DECOMP=/home/deck/workspace/pkmn-decomp COLO_TARGET=android COLO_ANDROID_ABI=armv7 \
  COLO_ANDROID_TC=$TC COLO_SMS_GX_LIB=/tmp/sms_gx_perf/libsms_gx.a \
  COLO_SDL_INC=$PWD/build/android-include COLO_CLANG=$TC/bin/clang \
  COLO_CLANG_INC=$TC/lib/clang/21/include COLO_ANDROID_SYSROOT=$TC/sysroot COLO_ANDROID_API=26 JOBS=6
ninja -C build && python3 tools/link.py      # -> build/libsms_port.so
```

App:

```
export JAVA_HOME=/home/deck/android/jdk ANDROID_HOME=/home/deck/android/sdk
./gradlew --no-daemon :app:assembleDebug
./gradlew --no-daemon :app:testDebugUnitTest          # 578 tests, 0 failures
./gradlew --no-daemon :app:testDebugUnitTest --rerun-tasks   # use this to trust a result
```

Renderer archive: `/tmp/sms_gx_perf/libsms_gx.a` is built from `ext/sms_gx` with one change — `logmsg`
now goes to logcat. The older `/home/deck/workspace/agents/build-a5/libsms_gx.a` does not have it and
its counters are invisible on device.

## What is verified working

- **The game boots and draws**: title screen at 1920x970, 60 fps (`frame presented: GXPC_FrameCount 60`),
  and the controller works on the Thor.
- **HSD classes register**: `12 registered, 0 failed`. This was the wall; see the `PROVIDE_HIDDEN` note.
- **Memory card is a real card**: 59-block `card-a.mcr`, boot block, two directory copies, two BATs,
  checksums, GCI import. Device log: `card: 1 file(s): pokemon_colosseum(48)`, `mount -> 0`, `check -> 0`,
  and the game says "The Memory Card in Slot A has been read!".
- **Companion**: 578 unit tests; animated party (bob, sliding HP, damage flash, pulsing chips, level-up),
  Map/Items/Session/Controls tabs (live-only), reopen affordance plus a process-level keeper so the panel
  cannot be lost, disc art, and the 4x4-tiled banner fix.
- **Live state**: `files/disc.iso.companion.json` carries real party/money/floor from the running game.

## Blockers, in priority order

1. **In-game frame rate (~7.6 fps measured; user reports ~2 fps).** Diagnosis is done, fix is not.
   `simpleperf` on the slow state: **63% inside the Adreno driver** (36.8% `__memcpy_base_a55`,
   16.8% `ioctl`), only **5%** in `libsms_port.so`. Title screen is a healthy 16.7 ms/frame with
   50 draws. So the cost is per-frame data volume into the GPU driver, not game logic.
   **Missing fact:** the in-game `stats:` line. Everything needed to print it is in place.
2. **A save the game accepts.** Sourced GCIs (GitHub, gc-saves.com) are rejected: CONTINUE appears, then
   the game says the card has no save. The card layer is proven correct, so the payload fails the game's
   own validation. A save the game writes itself is required.
3. **USB cable plug restarts the game** (user report). Not reproduced by HOME + relaunch (same pid,
   frame counter 5760 -> 5880 uninterrupted). Lifecycle + USB/power tracing is installed and waiting.
4. **Scripted input cannot drive menus.** A and START work; d-pad bits (0x0008 etc.), held stick and
   repeated presses all leave the cursor unmoved. A human must navigate menus.

## Debug hooks (all verified on device)

- **Renderer counters**: `adb shell touch /sdcard/Android/data/dev.stonedmodder.colosseum.debug/files/gxstats`
  sets `SMS_GX_STATS=30`. Also checks `/data/local/tmp/gxstats` (SELinux blocks that one on untrusted_app).
  Output: `stats: N frames, X draws/frame, Y vertices/frame, ... ms/frame (textures/batches/copies/peeks/GPU waits)`.
- **Scripted input**: `files/input.script`, entries `start-end:hexbuttons[:x:y]`, comma-separated.
  Buttons: LEFT 1, RIGHT 2, DOWN 4, UP 8, Z 0x10, R 0x20, L 0x40, A 0x100, B 0x200, X 0x400, Y 0x800, START 0x1000.
  Example: `echo 900-930:1000 > files/input.script` (START at read 900; reads ~31/s).
- **Card safety**: `card-a.mcr.bak` is written before every mount. Never delete `card-a.mcr` — it holds
  the player's save. If a fresh import is needed, move it aside instead.
- **Panel capture**: `--ez capture-companion true` writes `/sdcard/Android/data/<pkg>/files/panel.png`
  (launcher panel only). The in-game panel lives on display 4 and **cannot** be captured from the host;
  `adb exec-out screencap -d 4` fails.

## Next actions

1. **Get in-game and read one `stats:` line.** Have the player load a save (or start a new Story and
   save), leave it standing in the overworld or a battle, then:
   `adb logcat -d | grep "stats:"` — the ms split names the fix: vertices -> persistent buffer /
   cheaper submission; textures -> cache decoded textures; copies/peeks -> EFB readback path.
2. **Reproduce the USB restart** by plugging the cable, then read `adb logcat -d | grep "SdlGame lifecycle:"`.
   It logs onCreate (pid, restored), onResume/onPause/onStop/onDestroy, configuration changes, USB and
   power events.
3. **Adopt the chrome kit** (`ui/theme/CompanionChrome*.kt`, `ui/companion/chrome/ChromeSurfaces.kt`) in
   `CompanionPanel.kt`. It is built and tested but unused, so the panel still looks Material. Do this with
   a screenshot in hand.
4. Optional: get a real save into the card by letting the game write it, then never wipe the card again.

## Hard-won facts, do not rediscover

- **`PROVIDE_HIDDEN` for absolute data symbols** (`tools/link.py`). A plain assignment leaves an
  `R_ARM_GLOB_DAT`, and the loader writes retail address + module base (`0x8036C638 -> 0x33D6C638`), so
  game code writes to a heap address and MEM1 stays zero. Hidden binding resolves at link time. This is
  what unblocked HSD.
- **Duplicate `hsdInitClassInfo`**: `port_src/hsd_class_extra.c` re-includes a whole unit whose asm-era
  body is empty; under `--allow-multiple-definition` it won. Colliding symbols are renamed.
- **Disc banners are 4x4 tiles**, not rows (title strings at 0x1824 prove the image is 0x20..0x1820).
  Row-order decoding produces exactly the rainbow bands the user reported.
- **App must be 32-bit**: the decomp's structs are ILP32 and a 0x4C assert breaks on arm64. A 64-bit
  process cannot dlopen the core at all.
- **`-static-libstdc++` is mandatory**; Android ships no shared libc++.
- **Link compiler-rt builtins**; stubbing `__aeabi_*` turns float math and memcpy into `return 0` and
  corrupts the renderer's static initialisers.
- **gradle can report success from cache.** Verify with `--rerun-tasks` before believing a count.
- **`tools/asm_c/` is not compiled** — patches there are inert.
