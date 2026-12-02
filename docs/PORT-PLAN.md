# colosseum-launcher-droid — port plan and scope

An Android port of [Colosseum Launcher](https://github.com/chasem-dev/colosseum-launcher)
(`chasem-dev/colosseum-launcher` @ `78a970f`, upstream v0.3.0). Private fork until the port is
finished and verified.

## What the desktop launcher is

An Electron app for Windows/macOS/Linux that downloads build tools, builds the *native PC port*
of Pokémon Colosseum from the player's own disc image, downloads a 2 GB HD texture pack, runs the
port, and manages the memory card. It also has a disc-backed 3D Pokédex, a team builder, an
online-room tab and a randomizer — all of which write into the built port's files.

## What Android can and cannot be

Three facts drive every scope decision:

1. **The PC port cannot be built or run on Android.** It is a CMake C++ program built with a
   host toolchain (clang/msvc, SDL, Vulkan/OpenGL) and it targets x86_64/aarch64 desktops. There
   is no Android backend upstream, and cross-compiling an unported engine is out of scope.
2. **GameCube games run on Android through an emulator.** Dolphin (and its forks) is the only
   practical target. So the launcher's job on Android is to *prepare and hand off*: pick and
   validate the disc, install the texture pack the emulator can use, manage saves, and launch.
3. **A dual-screen handheld is two Android displays.** The launcher is a companion experience:
   main window on the top display, live companion panel on the bottom one.

So this is a **port of the launcher's player-facing value**, not of its build pipeline. Every
desktop-only feature is either re-pointed at Android (disc → emulator, textures → emulator's
Custom Textures folder, saves → GCI library, Pokédex → the same disc parser) or is honestly
absent, and the UI says so instead of showing dead buttons.

## Feature matrix

| Desktop feature | Android port | Where |
| --- | --- | --- |
| Choose disc image (file dialog) | **SAF document picker**, persistable read grant, `.iso`/`.gcm`/`.ciso`/Dolphin formats, per-format guidance | Play screen, "Choose disc image" |
| Validate GC6E01 rev 0 | **Native Kotlin** header, FST, `dataEnd()`/`storedSize()`, trimmed-image detection, disc banner decode | `core/disc/DiscReader.kt` |
| Download setup files / build tools (551 MB) | **Removed** — nothing is built on Android. Screen explains it. | Play screen empty state |
| Build the port (CMake) | **Removed** — not possible. Guide explains the PC launcher for desktop. | Guide screen |
| HD textures (2 GB, SHA-256, resume) | **Kept**: streamed download with resume, SHA-256 verify, zip extract into app storage, "Open in Dolphin" path + copy instructions | Play screen → Textures |
| Play | **Handoff**: `ACTION_VIEW` intent to Dolphin with the disc, `FLAG_GRANT_READ_URI_PERMISSION`, or staged copy into a SAF folder Dolphin can browse; explicit "no emulator installed" path | Play screen, `core/launch/` |
| Graphics/display/controls settings | **Re-pointed**: emulator launch args, texture toggle, second-screen mode, theme, UI scale, staging folder | Settings |
| Saves: backup/restore/import `.gci`/export | **Kept**: GCI library, import from SAF, export to SAF, dated zip backups, restore, delete | Saves screen |
| Pokédex (3D, disc-backed) | **Kept, reused JS core** in an embedded WebView: species list, search, filters, HSD model + three.js | Pokédex screen |
| Team builder / randomizer | **Absent** — both patch the built PC port's files, which do not exist here. Listed in Guide as desktop-only. | Guide |
| Online rooms / netplay | **Absent** — the desktop feature ships parties into the PC port's netplay build. | Guide |
| Add to Steam, crash reports, auto-update, GC adapter, Discord presence | **Absent** (Android equivalents: Play Store-style sideload updates are out of scope) | — |
| Changelog / What's new | **Kept** — parsed from the same `changelog.json`, shown once per version | Settings → About |
| Controller navigation | **Kept** — D-pad/stick focus traversal, A select, B back | whole app |

## Screens (Compose, adaptive)

1. **Play** — disc card (banner art, title, ID, revision, size), texture pack card, emulator
   target, big **Play**. Empty state = "Choose disc image" + what to expect. Unsupported disc =
   exact reason + how to fix (convert RVZ/GCZ in Dolphin, CISO, Wii disc, trimmed image).
2. **Saves** — library list (name, game ID, size, date, SHA-256 prefix), import, export, backup
   all, restore, delete. Empty state explains `.gci` import from Dolphin.
3. **Pokédex** — search + filter list beside the 3D stage. Wide layouts: list left, stage right.
4. **Settings** — Appearance, Second screen, Launch, Textures, Storage, About (+ changelog).
5. **Guide** — one honest page: install Dolphin, point Custom Textures at the pack, import/export
   `.gci` saves, how the second screen behaves, what the desktop launcher does that this can't.

Navigation: `NavigationRail` at ≥ 600 dp width, `NavigationBar` below it, two-pane splitters at
≥ 840 dp. Everything respects insets and hinge (`FoldingFeature`) — no content under the hinge.

## Dual-screen mode (the headline feature)

Device class: AYN Thor (primary 1920×1080 6", secondary 1240×1080 3.92"), also AYANEO Pocket DS,
Surface Duo, and any device exposing a second `Display`.

**Behaviour**

- On start, `DisplayManager` is queried. A display qualifies when it is not the default display,
  is `FLAG_PRESENTATION`-capable (or public), has a sane size (≥ 320×320 dp) and is not a
  simulated overlay smaller than the main one. Policy lives in `SecondScreenPolicy.choose()` —
  pure, unit-tested.
- The panel is a `Presentation` hosting a Compose view. It survives display hot-plug (Thor's
  "dual screen" toggle) via `DisplayManager.DisplayListener`.
- Modes (`Settings.secondScreenMode`): **OFF**, **COMPANION** (tabs: Status / Saves / Log),
  **STATUS** (play panel only), **SAVES** (save grid only). Default: COMPANION.
- The panel is *live and two-way*: it reads the same `StateFlow`s as the main window and sends
  `CompanionCommand`s back (pick disc, launch, open saves, back up now). No duplicated state.
- **While an emulator is running**, the panel switches to its "playing" face: disc card, elapsed
  time, one-tap "Back up saves", texture pack status, controls cheat-sheet. This is why the panel
  is useful on a Thor rather than decorative.
- The main window must keep working when the second display disappears mid-session (mode → OFF,
  layout reflows to single-pane) and reappear.
- Single-display devices: nothing is created; on wide screens the same *content* appears as the
  right-hand pane of the adaptive layout, so the feature is not Thor-only.

**Why `Presentation` and not a second Activity:** no task/launch restrictions on secondary
displays across OEM skins, no manifest flags, correct lifecycle (dies with the activity), and it
is the API emulator front-ends use for this exact job. A fallback activity
(`CompanionActivity`, `setLaunchDisplayId`) ships behind a setting for devices whose public
display refuses a dialog window.

## File picker (Android-specific)

- `ActivityResultContracts.OpenDocument` with `arrayOf("application/octet-stream", "*/*")` plus a
  MIME hint list, because `.iso`/`.gcm`/`.ciso` have no registered MIME on Android.
- `takePersistableUriPermission(READ)` immediately; the URI survives reboots. Losing the grant
  (file deleted, provider gone) is detected on refresh and surfaced as "Disc image unavailable —
  choose it again", never a crash.
- Multi-select for save import (`OpenMultipleDocuments`) and export (`CreateDocument` with a
  suggested `NAME.gci`).
- Folder pickers (`OpenDocumentTree`) for the texture staging folder and the "folder Dolphin can
  read" staging target.
- No `READ_EXTERNAL_STORAGE`: everything goes through SAF, which is what Play requires and what
  the Thor's scoped-storage Android 13+ needs.

## Verification plan

Nothing here is claimed without evidence:

1. `./gradlew :app:assembleDebug :app:assembleRelease :app:testDebugUnitTest` green.
2. JVM unit tests: disc header/FST/`dataEnd` on synthetic images, CISO block mapping, GCI
   read/write round-trip, zip+resume download state machine, second-screen policy, settings
   migration, changelog parsing.
3. Instrumented tests on an Android 34 emulator: repository end-to-end with a pushed fixture ISO
   (persistable grant via `content://` provider), save import/export through a real
   `DocumentsProvider`, texture install from a local HTTP server.
4. Emulator screenshots of every screen at phone, wide (tablet 1280×800), and tall aspect, plus
   dark/light.
5. **Dual screen on the emulator**: `settings put global overlay_display_devices "1240x1080/280"`
   creates a real secondary display; `screencap -d <id>` proves the companion panel renders
   there. Also tested with the display removed at runtime.
6. WebView Pokédex: headless Chromium harness drives the same page against the Node shim and a
   fixture disc, with screenshots of a rendered model; the Kotlin `DiscBridge` is covered by an
   instrumented test.

## Repo layout / ownership

```
app/src/main/java/dev/stonedmodder/colosseum/
  core/            models + contracts (lead)
  core/disc/       DiscReader, banner decode (agent K)
  core/saves/      GciSave, SaveStore, backups (agent K)
  core/textures/   downloader, verifier, unzip (agent K)
  core/launch/     emulator discovery + intents (agent K)
  core/data/       SettingsStore, AppContainer, LauncherRepositoryImpl (agent K)
  ui/theme/        theme + tokens (lead)
  ui/main/         Play, Saves, Settings, Guide, shell (agent U)
  ui/pokedex/      Pokédex screen + WebView host (agent W)
  display/         SecondScreenPolicy, controller, CompanionActivity (agent D)
  ui/companion/    companion panel composables (agent D)
  pokedex/         DiscFileBridge JS interface (agent W)
web/               vendored upstream JS, host page, esbuild (agent W)
tools/             fixtures, emulator scripts (lead)
docs/              this file, BRIDGE.md, DUAL-SCREEN.md, PROGRESS.md
```

## Non-goals (explicit)

- Building or running the PC port on Android.
- Shipping the game, textures or saves.
- Bundling an emulator.
- Play Store distribution, auto-update, telemetry.
