# Changelog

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
