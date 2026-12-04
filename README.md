<!-- unleashedapi -->
<p align="center">
  <a href="https://unleashedapi.com/?utm_source=github&utm_medium=readme&utm_campaign=stonedmodder&utm_content=orre-launcher-android">
    <img src="docs/media/made-with-unleashedapi.png" alt="Built with UnleashedAPI — uncensored, OpenAI-compatible models. Free to start, no prompt logging. Scan the code or visit unleashedapi.com." width="100%">
  </a><br>
  <a href="https://unleashedapi.com/?utm_source=github&utm_medium=readme&utm_campaign=stonedmodder&utm_content=orre-launcher-android"><strong>Made with UnleashedAPI</strong></a> — uncensored openAI compatible models. Free to start, no prompt logging.<br>
  <sub>Orre Launcher for Android was made with <a href="https://unleashedapi.com/?utm_source=github&utm_medium=readme&utm_campaign=stonedmodder&utm_content=orre-launcher-android">UnleashedAPI</a>.</sub>
</p>

<p align="center">
  <img src="docs/media/hero-banner.png" alt="Orre Launcher for Android — Pokémon Colosseum running natively on an AYN Thor, with the Orre Companion panel on the bottom screen." width="100%">
</p>

# Orre Launcher for Android

An Android port of [Colosseum Launcher](https://github.com/chasem-dev/colosseum-launcher), the
desktop launcher for the native PC port of **Pokémon Colosseum**. It keeps the parts of that
launcher that make sense on a handheld and rebuilds them natively, with a second-screen panel for
dual-screen devices such as the **AYN Thor**.

**This is not an emulator front-end.** The game is a decompilation-based native port
(SDL2 + Vulkan on desktop; the same code builds for Android, see `docs/NATIVE-PORT.md`).
The launcher validates your disc, stages a copy the port can open by path, installs the texture
pack, manages memory-card saves, and installs and starts a native core. There is no GameCube
emulator anywhere in the path.

**Verified on an AYN Thor (Adreno 740, Android 13, `armeabi-v7a`):** the retail title renders,
Continue reaches the field, and the field holds **59–60 FPS** at 280 draws/frame with no shader
compiles in steady state. The four defects that stood between a black title and that number —
the locked-cache write, the `EXT_buffer_storage` lookup, the missing program-cache directory and
an unaligned overlay buffer — are written up with their measurements in `port/README.md`.

**The core is not in this repository.** `libsms_port.so` is built from the decompilation port and
needs `main.dol` from a retail disc, so it cannot be shipped here; `Play` reports a missing core
until you install one. What is here is the launcher plus the Android-specific core delta as
patches and tests (`port/`).

**Bring your own disc.** The app ships no game, no textures and no saves. It works with a disc
image you made from your own North American Pokémon Colosseum disc (GC6E01, revision 0).

This is an unofficial fan project, not affiliated with Nintendo, Creatures, GAME FREAK or The
Pokémon Company. The launcher it ports is MIT-licensed; this port keeps that licence and credits
the original authors.

## Trailer

<p align="center">
  <a href="docs/media/orre-launcher-thor.mp4">
    <img src="docs/media/trailer-poster.png" alt="Play the trailer — 37 seconds, captured on an AYN Thor." width="100%">
  </a>
</p>

37 seconds, 1920×1080, no sound. Every frame is a capture off a real AYN Thor over ADB —
the top display and the bottom panel were recorded at the same time, so the panel you see
beside the game is the panel that was running with it. The title card, the end card and the
captions are the only drawn images. Source file:
[`docs/media/orre-launcher-thor.mp4`](docs/media/orre-launcher-thor.mp4).

## What it does on Android

The desktop launcher *builds* the PC port. Android cannot compile it on-device, and this app does
not pretend to. It does the jobs that still exist on a handheld, then hands control to a port that
was built for the device:

- **Choose your disc with Android's own file picker.** The image is read through SAF, never
  copied, and the read grant survives reboots. The app validates the header, file system table and
  disc size itself, and tells you exactly what is wrong when a file is not the right disc — a Wii
  disc, a compressed image that must be converted back to ISO, a trimmed image, a damaged CISO.
- **Install the 4× HD texture pack** the desktop build uses: about 2 GB, resumable, verified
  against the published SHA-256, unpacked inside the app, with the exact folder the native port
  reads custom textures from.
- **Start the native port** with one button. The port ships as `libsms_port.so` plus a small
  `files/native-core/port.json` that names its build id (and, when it is tied to a release, the
  disc it was built for). If that core is absent, the app says which file is missing and which ABI
  it looked for — it never tells you to install an emulator.
- **Keep memory-card saves in one place.** Import a `.gci` from a memory-card tool, export one
  back, back them all up as a dated zip, restore, delete. Every file is SHA-256 fingerprinted.
- **Browse the 3D Pokédex from your own disc** — the same species table, HSD models and
  animations the desktop launcher shows, running in an embedded WebView over the upstream parsing
  code instead of a risky re-implementation.
- **Dual screen.** On an AYN Thor (or any device with a second display) the bottom panel becomes a
  live companion drawn by native code: your party, the bag, the disc's own Orre map, and a play-tool
  menu for fast-forward, movie skipping, battle speed, Quick Moves and Save Anywhere. It reads the
  running game and never takes controller focus away from it. See
  [docs/DUAL-SCREEN.md](docs/DUAL-SCREEN.md) and [docs/NATIVE-COMPANION.md](docs/NATIVE-COMPANION.md).
- **Wide screens.** A two-column Play screen at ≥ 840 dp, a navigation rail from 600 dp, and a
  bottom bar below that. Nothing is drawn under a hinge or cutout.

What this build does **not** do, and says so in the app: emulate GameCube hardware, build the port
on the phone itself, team-builder/randomizer patches (they write into a built port), online rooms,
Add to Steam, automatic updates. Those remain desktop-launcher features or need a core that this
build does not carry.

## Feature checklist

What works today on an AYN Thor, and what does not. Nothing in the "not yet" column is
scheduled; it is there so the list is honest about the gap between this build and the desktop
launcher.

<p align="center">
  <img src="docs/media/feature-matrix.png" alt="Feature checklist: 17 supported, 2 partial, 5 not yet." width="100%">
</p>

The three that get asked about most: **Pokémon XD is not supported**, the bag panel is
**display-only** (you cannot use an item from the second screen), and the Orre map is
**view-only** (there is no tap-to-travel). The panel reads the running game; it does not
drive it.

## Screenshots from an AYN Thor

Captured over ADB from the real device with the native port running — not the emulator set
in [`docs/screenshots/thor/`](docs/screenshots/thor/). Each display was grabbed at its own
physical id, so the bottom panel is the panel the game was actually driving. See
[`docs/screenshots/README.md`](docs/screenshots/README.md) for the capture method.

| | |
| --- | --- |
| <img src="docs/screenshots/thor-native/COMPANION-party.png" alt="Party panel: Espeon and Umbreon at level 100, Phenac City, wallet." width="420"> | <img src="docs/screenshots/thor-native/COMPANION-bag.png" alt="Bag panel: all pockets, 131 items, paged." width="420"> |
| **Party** — sprites, levels, HP, location and wallet | **Bag** — every pocket, 131 items, paged |
| <img src="docs/screenshots/thor-native/COMPANION-map.png" alt="Orre region map with zoom controls." width="420"> | <img src="docs/screenshots/thor-native/COMPANION-menu.png" alt="Play Tools: fast-forward, boost rate, L+R button, skip movies, battle animations, quick moves, quick status, show FPS, save anywhere." width="420"> |
| **Map** — the disc's own Orre map, with zoom | **Play Tools** — the whole menu, as it ships |

<p align="center">
  <img src="docs/screenshots/thor-native/LAUNCHER-both-screens.png" alt="Both Thor screens side by side: the launcher on top, the companion on the bottom." width="100%">
</p>

Also in that folder: [`GAME-title.png`](docs/screenshots/thor-native/GAME-title.png) and
[`GAME-field.png`](docs/screenshots/thor-native/GAME-field.png) (the retail title and the
field at speed), [`LAUNCHER-top.png`](docs/screenshots/thor-native/LAUNCHER-top.png) and
[`LAUNCHER-bottom.png`](docs/screenshots/thor-native/LAUNCHER-bottom.png) (both displays
before Play), and
[`COMPANION-launcher.png`](docs/screenshots/thor-native/COMPANION-launcher.png) (the panel's
idle state).

## The native core

The launcher treats the port as a normal, testable part of the app rather than a nullable path:

- `NativeCore.Installed(path, buildId, discId)` — the library is present and its metadata
  identifies it.
- `NativeCore.Missing(reason)` — no library, no metadata, unreadable metadata, or no build id.
  Each reason has one player-facing sentence.
- `GameActivity` calls `System.loadLibrary("sms_port")` when the core is installed and draws a
  diagnostic (device ABI, expected library path, what to install) when it is not. It does not
  crash.
- A core whose metadata names a different disc is refused before the activity starts.

The app never invents a build id. If `files/native-core/port.json` is absent, the core is
`Missing`, not "probably fine".

## Install

**0.0.4** is attached to the [release](https://github.com/StonedModder/orre-launcher-android/releases)
as `orre-launcher-0.0.4.apk`, one universal APK carrying both the 64-bit and 32-bit core. It is
signed with this project's release key, so installing it over a build signed with a different key
(including the `-debug` build) needs an uninstall first — and that discards the app's internal
storage, which is where the staged disc copy and `card-a.mcr` live. Back those up before switching.

```bash
adb install -r orre-launcher-0.0.4.apk
```

If the game does not start, open **Settings → Diagnostics** and press **Send report**. It posts the
report to the developer with no account and no sign-in. **Share** and **Copy** do the same thing
offline if you would rather send it yourself.

To build it yourself:

```bash
export JAVA_HOME=/path/to/jdk17 ANDROID_HOME=/path/to/android-sdk
export ORRE_KEYSTORE=/path/to/release.jks ORRE_KEY_ALIAS=orre \
       ORRE_KEYSTORE_PASSWORD=… ORRE_KEY_PASSWORD=…        # omitted: signs with the debug key
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Requires Android 11 (API 30) or newer **on a device whose Android build still provides 32-bit ARM
(`armeabi-v7a`)**. That is the hard requirement and it excludes a lot of current hardware: the game
core is a 32-bit (ILP32) build, because the retail structures hold 32-bit pointers
([docs/NATIVE-PORT.md](docs/NATIVE-PORT.md)), so this APK contains no `arm64-v8a` code and cannot be
installed on a 64-bit-only device. Arm dropped 32-bit cores with the Cortex-X4/A720 generation, so
every Snapdragon 8 Gen 3 and later — including Samsung's Galaxy S24 series and newer — refuses this
APK at install time with an instant "App not installed" (`INSTALL_FAILED_NO_MATCHING_ABIS`).

Check before downloading:

```bash
adb shell getprop ro.product.cpu.abilist32    # must list armeabi-v7a; empty means 64-bit only
```

Without a terminal, look for `armeabi-v7a` in any "supported ABIs" system-info app. The AYN Thor and
other dual-screen handhelds report `armeabi-v7a,armeabi` and work; current Samsung flagships do not.
An arm64 build is a data-layout port, not a build flag — see the note in `docs/PROGRESS.md`.

Playing needs a build that includes
the native port (`libsms_port.so` in `app/src/main/jniLibs/armeabi-v7a/`, plus its `port.json`
metadata); without it the app explains exactly what is missing. The core is not committed — it is
built from the decompilation port, which needs `main.dol` from a disc you own.

## Build

```bash
export JAVA_HOME=/home/deck/android/jdk ANDROID_HOME=/home/deck/android/sdk
./gradlew :app:assembleDebug        # app
npm --prefix web install && npm --prefix web run build   # Pokédex assets (already committed)
./tools/verify.sh                   # build + unit tests + release + asset checks
./tools/verify.sh --device          # plus instrumented tests on an attached device
./tools/dual-screen-check.sh        # second-display proof on an emulator/device
```

The Pokédex WebView bundle is committed under `app/src/main/assets/pokedex/`, so a clean checkout
builds without Node. Rebuilding it requires Node 20+ and records the upstream file hashes in
`web/upstream-lock.json`, which a unit test verifies.

## Layout

| Path | What |
| --- | --- |
| `app/src/main/java/dev/stonedmodder/colosseum/core/` | models, contracts, disc/save/texture/native-core logic, app container |
| `.../ui/main/` | adaptive shell, Play, Saves, Settings, Guide |
| `.../display/`, `app/src/main/cpp/` | second-screen policy, controller, native companion |
| `.../pokedex/` | `DiscBridge` JS interface and the Compose WebView host |
| `web/` | vendored upstream JS parsing modules, host page, esbuild, headless tests |
| `port/` | the Android core delta: patches against the port tree, the tests that prove them, and the write-up of the four defects that took the title from black to 60 FPS |
| `docs/` | port plan, bridge contract, dual-screen design, progress log |
| `docs/media/` | trailer, hero banner, feature checklist |
| `docs/screenshots/thor-native/` | captures off a real AYN Thor with the native port running |

## Evidence

Every claim here is meant to be checkable from the repo:

- **Native core** — unit tests discover an installed core, report each missing reason, accept a
  core with no disc id, and refuse a core whose reported disc id does not match the disc. The
  loader tests prove a missing `libsms_port.so` becomes a diagnostic carrying the ABI and expected
  path, not an exception.
- **Layout** — `docs/screenshots/wide/wide-vs-single.png`: the same window in both frames, produced
  by pressing F11, with the app's own log recording each transition.
- **Dual screen, on the device** — `docs/screenshots/thor-native/` and
  `docs/media/orre-launcher-thor.mp4` are captures off a real AYN Thor with the native port
  running, taken per physical display id, so the game and the panel in any one frame were live
  together. The companion values are checkable against the app's own log line
  (`Posted 1240x1080: … party=2 items=131 fps=60 hz=60`), which is what the party and bag
  panels in those shots show.
- **Dual screen, on the emulator** — `docs/screenshots/dual/stacked.png` and `side-by-side.png`,
  composited by `tools/dual-shot.sh` from a live main window plus the panel capturing itself with
  `PixelCopy`. **These two were captured before the native-port correction** and still show the
  old "Play in … Emulator" wording: they prove the two-display capture path works on an emulator,
  not the current copy. The `thor-native/` set above is the one to read for current copy;
  re-shooting the emulator pair is still an open item in `docs/PROGRESS.md`.
- **Disc, saves, textures** — `./gradlew :app:connectedDebugAndroidTest` on an Android 34 emulator:
  CISO validation, banner decode, truncated-image rejection, `.gci` import, SAF read/metadata/grant.
- **Unit behaviour** — `./gradlew :app:testDebugUnitTest` and `node web/test/run.mjs` for the
  Pokédex parser and stage.

`docs/PROGRESS.md` records what was run, what it printed, and what is still open.

## Licence

MIT, as the upstream launcher. Upstream copyright belongs to the Colosseum Launcher contributors;
see `LICENSE` and `NOTICE`.
