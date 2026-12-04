# Changelog

## 0.0.6 — 2026-12-04

### Fixed

- **Diagnostics never saw Android native crashes.** The core's fault handler
  (`host/android_crash.c`) prints `crash: SIGSEGV (bad memory access) at 0x…: …`
  under tag `Colosseum`. The launcher only knew the desktop grammar
  (`crash: signal 11 at … pc=… in symbol+off`). Every real device crash therefore
  matched nothing, and the report said "No native crash" while logcat held a full
  register dump. Both grammars are accepted now, and multi-line Android blocks
  (fault + pc + regs) are joined into one record.
- **Crash cache.** The last crash block is written to
  `files/last-native-crash.logcat.txt` the moment Diagnostics (or a cold start)
  can still read it from logcat, so a later report still has it after process death
  and logcat rotation.
- **Empty event log after a crash is expected.** A native crash ends the process
  (`_exit`); the in-memory session log dies with it. The report now says so
  instead of looking like "the launcher logged nothing".

## 0.0.5 — 2026-12-04

### Fixed

- **The game died instantly on fresh installs, and Diagnostics lied about it.** The stager wrote
  the disc to `files/discs/<original-name>.iso`. The native core opens exactly one path:
  `files/disc.iso`. Those two never met, so `SDL_main` returned in ~100 ms, SDL called `finish()`,
  and the watchdog still reported "game-verified" because it had seen `onResume` before
  `onDestroy`. Field reports from a Samsung Galaxy S25 Ultra (Android 17) and a Retroid Pocket Duo
  (Android 16) both logged `resumed=true, destroyed=true, finishing=true` at 100 ms while the player
  saw nothing. The AYN Thor hid the bug because a development push had left a real `disc.iso`
  behind.
- **Placement:** before every start (and after every successful stage) the launcher now hard-links
  or copies the verified staged file to `files/disc.iso`, and sets `COLO_DISC` in-process as a
  second path the core already understands.
- **Watchdog dwell:** a resume must stay up for 500 ms before it counts as verified. A destroy
  inside that window is `game-died-on-start`, not success. Diagnostics no longer claims the game
  is running when the activity has already finished itself.

## 0.0.4 — 2026-12-04

You can now tell us when the game does not start. Settings → Diagnostics has one **Send report**
button that posts the whole report to the developer with no account, no sign-in, and nothing to
type. That was the gap: a player whose game silently failed had no way to say so, and "it just
doesn't launch" was all that reached us.

The launcher also stops pretending a launch worked. Pressing Play used to call `startActivity` and
report success the moment Android accepted the intent — which says nothing about whether the game
survived. It now waits for the game's window and reports one of three outcomes: verified, died on
start, or no window within the timeout. A failure is a visible message instead of a silent return to
the home screen.

### Added

- **Diagnostics page** — versions, device, display, disc identity, staged copy, native core, the
  settings that affect a launch, the last launch result, the last native crash, and the session log,
  as one text. Share and Copy work offline; Send report posts it directly.
- **Anonymous send** — the report goes out as a `.txt` attachment, so nothing is truncated. The
  destination is compiled into the build; the player is never asked for an account or a token.
- **Launch watchdog** — waits for the game window after Play and routes a failure back to the
  launcher with a reason instead of dropping the player on a dead home screen.
- **Log console is off by default.** It was on, which buried the actual UI under a debug pane on
  first run.

### Changed

- The launcher is rebuilt around the glass shell: a left rail (Games, ROMs, Saves, Settings, Guide,
  About), a tile grid, and a ROMs section. Playing the game is one obvious button instead of a page
  of diagnostics.
- Settings is a hub of five short pages — Gameplay, Display, Graphics, Controls, Audio — plus a
  "This build" group with About, What's new, Crash reports, and Diagnostics.
- Absolute file paths in a report are reduced to file names before it is assembled.

### Removed

- The old Play screen and its cards, the standalone diagnostics panels, and the pre-glass shell.
  They duplicated the home screen and were the main reason the app was hard to navigate.
- The GitHub-issue submit path. It required a GitHub account to report a bug about a launcher that
  would not start, which is a dead end for most players.

### Fixed

- The Settings "What's new" link pointed at a repository that is not this project.

## 0.0.3 — 2026-12-03

The game actually runs on arm64. Verified on an AYN Thor end to end: title screen, memory card read,
main menu, CONTINUE, and into the 3D overworld — playable with the pad, no crashes. Both ABIs were
run on hardware; the 32-bit core was forced with `pm install --abi armeabi-v7a` and reached the same
overworld.

### Fixed

- **The arm64 core died before boot.** `PORT_GAME_LO` was 0 on Android aarch64 instead of the 8 GiB
  `COLO_BASE`, so every 32-bit pointer store tripped `port_ptr_trap`.
- **Host addresses in 32-bit guest slots.** This was the whole class of remaining crashes: a host
  static or stack object whose address was narrowed to 32 bits, then rebased as `COLO_BASE | low32`
  and read outside MEM1. Affected the movie loader's thread stacks, the musyx macro/curve/keymap
  keys and sample record, the HSD `TevDesc`/`Chan`/`PEDesc`/`TexLODDesc` descriptors, the memory
  card SHA-1 buffers, and the GS scratch pool. All now live in MEM1's tail as guest addresses.
- **MEM1 tail layout is documented** in `host/colo.h`. The space above the game's arena is narrower
  than `MEM1_MAPPED_SIZE` suggests: REL modules load at `0x81800000`, so nothing may be placed
  there. The string pool and GS scratch pool were colliding with the guest statics.
- **The launcher crashed on process restore.** `ShellRoute.all` was an eager `val`, so nested
  `data object`s were still null while the enclosing class initialised. Now `by lazy`.
- **Both screens stay landscape.** SDL was requesting `FULL_USER`; the activities are pinned to
  `sensorLandscape`.

### Changed

- **Release builds no longer ship debug logging.** The per-call `maccmp`, `sndBSearch`,
  `dataGetSample`, `GSthreadCreate` and `OSCreateThread` traces are gone, along with the
  class-init chatter. Error-path diagnostics (`fn_80193828` null alloc, texture wrap-mode range,
  rejected render mode) are kept.

## 0.0.2 — 2026-12-03

The second screen becomes a real companion. Verified on an AYN Thor with a populated US Colosseum
save: Party, Bag and Map render from the player's own disc while the game runs on the upper screen.

### The companion

- **The lower panel is native now.** It was a Compose panel showing launcher facts; it is drawn by
  `liborre_companion.so` and reads the running game. 61 files of Compose companion UI and the art
  decoding that fed it are gone.
- **Party** — order, sprites, level, HP, current place and wallet.
- **Bag** — pocket filters, counts, scrolling and paging. Read-only: nothing is used or changed.
- **Map** — the disc's own Orre map with the current place and room, plus zoom, pan and reset.
- **A play-tool menu**, by touch or by **R3**: fast-forward and boost rate, L+R hold/toggle, movie
  skipping, battle animation rate, Quick Moves, Quick Status, an FPS counter and Save Anywhere.
  Settings persist through the same channel the Settings screen writes.
- **It never takes the controller.** The window is `FLAG_NOT_FOCUSABLE` and keys are claimed only
  while the menu is open, so gameplay input passes straight through.

### Fixed

- **"Live data unavailable" on all three tabs.** The companion rejected a valid save because floor
  and item tables live in the loaded REL area, above physical GameCube MEM1; its pointer guard used
  the 24 MiB physical size instead of the 32 MiB range the port actually maps.
- **A large wallet invalidated the whole record.** The parser capped money at seven digits, so an
  imported save with a 99,999,999 balance failed the record and blanked Party, Bag and Map.

### The launcher

- Fulldex-inspired chrome: near-black surfaces, one red accent, and its input model — A opens or
  activates, values change through visible pills, stepping clamps instead of wrapping.

### Known gaps

- **US Colosseum only** (`GC6E01` revision 0). XD is not supported by the companion.
- The Map shows where you are; it does not set a waypoint or travel.
- Battle animation rate, Quick Moves and Quick Status were verified to persist and apply their
  settings, not in a live battle.
- Signed with this project's release key, so switching from a `-debug` build needs an uninstall,
  which discards the app's internal storage (back up `card-a.mcr` and the staged disc first).

## 0.0.1 — 2026-12-02

First release that plays. Verified on an AYN Thor (Adreno 740, Android 13, `armeabi-v7a`):
retail title renders, Continue reaches the field, **59–60 FPS** at 280 draws/frame.

### The game

- **The retail title renders.** Logo, PRESS START and the four characters, on the normal
  icon → Play path. Previously the flow reached the title floor and its menus worked, but the
  composition was never drawn.
- **Continue reaches gameplay.** Title menu → Continue → floor `0x1` (Outskirt Stand), with the
  save loading from a Dolphin-format card.
- **60 FPS in the field**, up from 6.1–7.0 FPS at the same draw count. Three separate causes:
  - `GSscratchInit` wrote the GameCube locked cache at `0xE0000000`, which an Android app process
    has no claim on — on this device it is a read-only page of `framework.jar`, so the first
    graphics write faulted. The 32 scratch blocks now have a private, self-aligned backing store.
  - The renderer asked for `glBufferStorage`, a GL 4.4 name. GLES offers it only as
    `glBufferStorageEXT`, so every batch mapped and unmapped the vertex stream and the driver
    submitted a fence each time. The EXT name is now used when present.
  - The program cache had no directory: an app process has neither `HOME` nor `XDG_CACHE_HOME`, so
    every launch recompiled. It now lives under the app's own `files/cache`; the second launch
    loads 44 programs from disk.
- **Audio works** — 32000 Hz stereo, audibility and quality confirmed by ear.
- **A frame-rate overlay you can toggle on the device**: `L + R + Start` shows FPS, frame time and
  draw count; the chord is swallowed so the game never sees a stray Start. (The overlay's own text
  buffer was byte-aligned, which ARMv7 cannot store floats into — that crashed the first time it
  was opened and is fixed.)

### The launcher

- Settings now actually reach the core. The app writes `files/game-settings.json` on every launch
  (it previously persisted changes to DataStore only), the screen-shape key is written inside the
  `env` object the core parses, and a default value is no longer written as if the player chose it.
- Three compile errors fixed (key event field, nullable diagnostic, missing import).

### Known gaps

- Battles, long traversal, the movie chain and widescreen at 60 FPS are not re-measured at this
  build.
- The APK bundles a core built from the decompilation port. No game data ships: the core loads
  `main.dol` and all assets from a disc image you provide.
- Signed with this project's release key, so switching from a `-debug` build needs an uninstall,
  which discards the app's internal storage (back up `card-a.mcr` and the staged disc first).
