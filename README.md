<!-- unleashedapi -->
<p align="center">
  <a href="https://unleashedapi.com/?utm_source=github&utm_medium=readme&utm_campaign=stonedmodder&utm_content=orre-launcher-android">
    <img src="https://raw.githubusercontent.com/StonedModder/unleashedapi/main/assets/banner-slim.png" alt="Made with UnleashedAPI — uncensored openAI compatible API. Free to start." width="100%">
  </a><br>
  <a href="https://unleashedapi.com/?utm_source=github&utm_medium=readme&utm_campaign=stonedmodder&utm_content=orre-launcher-android"><strong>Made with UnleashedAPI</strong></a> — uncensored openAI compatible models. Free to start, no prompt logging.<br>
  <sub>Orre Launcher for Android was made with <a href="https://unleashedapi.com/?utm_source=github&utm_medium=readme&utm_campaign=stonedmodder&utm_content=orre-launcher-android">UnleashedAPI</a>.</sub>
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

**0.0.1** is attached to the [release](https://github.com/StonedModder/orre-launcher-android/releases)
as `orre-launcher-android-0.0.1-armeabi-v7a.apk`. It is signed with this project's release key, so
installing it over a build signed with a different key (including the `-debug` build) needs an
uninstall first — and that discards the app's internal storage, which is where the staged disc copy
and `card-a.mcr` live. Back those up before switching.

```bash
adb install -r orre-launcher-android-0.0.1-armeabi-v7a.apk
```

To build it yourself:

```bash
export JAVA_HOME=/path/to/jdk17 ANDROID_HOME=/path/to/android-sdk
export ORRE_KEYSTORE=/path/to/release.jks ORRE_KEY_ALIAS=orre \
       ORRE_KEYSTORE_PASSWORD=… ORRE_KEY_PASSWORD=…        # omitted: signs with the debug key
./gradlew :app:assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
```

Requires Android 11 (API 30) or newer on a 64-bit device that also runs 32-bit code
(`armeabi-v7a`, which every 64-bit ARM Android device does). Playing needs a build that includes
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

## Evidence

Every claim here is meant to be checkable from the repo:

- **Native core** — unit tests discover an installed core, report each missing reason, accept a
  core with no disc id, and refuse a core whose reported disc id does not match the disc. The
  loader tests prove a missing `libsms_port.so` becomes a diagnostic carrying the ABI and expected
  path, not an exception.
- **Layout** — `docs/screenshots/wide/wide-vs-single.png`: the same window in both frames, produced
  by pressing F11, with the app's own log recording each transition.
- **Dual screen** — `docs/screenshots/dual/stacked.png` (the Thor's clamshell shape) and
  `side-by-side.png`, composited by `tools/dual-shot.sh` from a live main window plus the panel
  capturing itself with `PixelCopy`. **These two were captured before the native-port correction**
  and still show the old "Play in … Emulator" wording: they are proof that the two-display capture
  path works, not of the current copy. Re-shooting them is an open item in `docs/PROGRESS.md`.
- **Disc, saves, textures** — `./gradlew :app:connectedDebugAndroidTest` on an Android 34 emulator:
  CISO validation, banner decode, truncated-image rejection, `.gci` import, SAF read/metadata/grant.
- **Unit behaviour** — `./gradlew :app:testDebugUnitTest` and `node web/test/run.mjs` for the
  Pokédex parser and stage.

`docs/PROGRESS.md` records what was run, what it printed, and what is still open.

## Licence

MIT, as the upstream launcher. Upstream copyright belongs to the Colosseum Launcher contributors;
see `LICENSE` and `NOTICE`.
