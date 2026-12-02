# 00 — Architecture of the Android port, as built

This is a description of what exists in this repository and in the port checkout it builds, not a
proposal. Where the two disagree — and in three places they do — the disagreement is named in §8
rather than smoothed over.

**Provenance of the claims.** Three kinds of anchor appear below:

* `path:line` into this repository (`app/`, `patches/android/`, `docs/`), which is the app and its
  build history;
* `path:line` into the port at `/var/home/ps5/workspace/port` (upstream `d8abc432`), which is the
  source the patches apply to;
* `DOC.md:line` for a measurement recorded in `docs/PROGRESS.md` or `docs/HANDOFF.md`, because the
  command that produced it ran on the Thor and only its output is kept.

Anything without one of those three is an inference and is marked "inferred".

**What this document supersedes.** `docs/NATIVE-PORT.md` (written before any of it compiled),
`docs/ANDROID-LOADER.md` (the arm64 code/data split design, now dead: see §3), and
`docs/ANDROID-GLES3-LIMITS.md` (the renderer's build report, correct as far as it goes but written
before the shaders were actually ported). Where they still hold, they are cited; where they do not,
the correction is in §8.

---

## 0. One paragraph of context

The app is a Kotlin/Compose launcher that ships the game itself as a 27 MB `libsms_port.so`
(`PROGRESS.md:407`), built from the Colosseum decompilation for **32-bit ARM** and rendered through
`sms_gx` on **GLES 3**. It boots, draws the title screen at 60 fps on the AYN Thor, reads a real
memory card, and drives a second-screen companion on display 4. It does not yet play: in-game is
~7.6 fps with 63 % of the time inside the Adreno driver (`HANDOFF.md:76-79`), and no save the game
will accept has been produced (`HANDOFF.md:81-83`).

The single most consequential fact about the architecture is not in the code: **the ABI chose the
whole design**. §3.

---

## 1. Component map

| # | Component | Desktop implementation | Android implementation | Lane |
|---|---|---|---|---|
| 1 | Launcher UI | Electron, `src/main.js` (5,073 lines) + `src/renderer.js` (2,868) in `orre-launcher` | Kotlin + Compose, `app/src/main/java/dev/stonedmodder/colosseum/` (156 `.kt`) | launcher |
| 2 | Game core | `build/colosseum`, a fixed-address ELF | `libsms_port.so`, `ELF32 DYN ARM`, 27 MB | port |
| 3 | Window / activity | SDL2 desktop video | SDL2-android `SDLActivity`, subclassed | app |
| 4 | Renderer | `ext/sms_gx` on GL 3.3 core (or Vulkan, or Metal) | same library, GLES 3 through a shim loader | renderer |
| 5 | GBA core | mGBA via `ext/gba_link` | same, built for `armeabi-v7a` | port |
| 6 | Audio | MusyX mixed by `port_src/musyx_dsp.c`, played by SDL | same mixer, SDL's OpenSL ES backend | port |
| 7 | Memory card | files under `$XDG_DATA_HOME/colo-port/card-a` | same files under the app's `filesDir` | port |
| 8 | Disc access | `fopen` on a path (`host/dvd.c:92-102`) | SAF picker → staged `files/disc.iso` → `fopen` | launcher + port |
| 9 | Companion panel | — (no desktop equivalent) | `Presentation` on display 4 | launcher |
| 10 | Live state bridge | — | `<disc>.companion.json`, polled at 1 Hz | port + launcher |
| 11 | Online / coop relay | `host/online.c` (1,985), `host/mp_net.cpp` (1,554), `orre-launcher/src/coop-relay.js` | **not built** — see §6.3 | — |

### 1.1 Launcher UI (Kotlin/Compose)

The desktop launcher is 164 files: 44,809 lines of JavaScript plus 3,023 of HTML/CSS in
`orre-launcher/src`, of which 5,073 are `src/main.js` alone. The Android app is a rewrite, not a
port: `MainActivity.kt` is 644 lines and
holds the Compose host, the SAF pickers, the task/activity log and the `launch-disc` extra
(`MainActivity.kt:642`). The screens are `ui/main/` — `PlayScreen.kt` (282), `SavesScreen.kt` (302),
`SettingsScreen.kt` (82), `PokedexScreen.kt` (245), `GuideScreen.kt` (178), composed by
`AppShell.kt` (430).

The parts that were *not* rewritten are the parts that are pure data: disc parsing
(`core/disc/DiscReader.kt`, 577 lines), the `.gci` card format (`core/saves/GciSave.kt`, 310), the
banner decoder (`core/disc/DiscBanner.kt`, 137), and the 3D Pokédex, which runs the **upstream
JavaScript** in a WebView over a JS bridge (`pokedex/PokedexWebView.kt`, `pokedex/DiscFileBridge.kt`,
`web/`) rather than reimplementing HSD model parsing in Kotlin.

### 1.2 The game core

`libsms_port.so` is the whole port: 1,632 game objects (`PROGRESS.md:207`), the renderer, the GBA
core, the host layer and SDL2 statically linked, `ELF32 DYN ARM` with no text relocations and only
system libraries in `NEEDED` (`PROGRESS.md:425-428`). It exports `SDL_main`, `main` and
`JNI_OnLoad` (`PROGRESS.md:543`).

Its entry point is not `host/main.c`'s `main`. Patch `0004` adds `host/android_main.c`, whose
`main()` is renamed to `SDL_main` by `<SDL_main.h>`, calls `SDL_SetMainReady()` and then
`colo_boot(0, NULL)` — the boot sequence that `host/main.c` now exposes as a function so every
target runs the same one (`patches/android/0004-host-android-glue.patch:76-131`, and the rename of
`main` to `colo_boot` at `0004-host-android-glue.patch:452-466`).

The disc path is computed there too: `COLO_DISC` if set, else
`SDL_AndroidGetInternalStoragePath() + "/disc.iso"` (`0004-host-android-glue.patch:105-125`). That
is why the launcher must stage a *file*, not a `content://` URI (§1.8).

### 1.3 SDL2-android

Android ships no SDL2, so patch `0005` builds it from a pinned tarball — `release-2.32.10`, sha256
`03f9d7c1…` — as a static `EXCLUDE_FROM_ALL` subproject when `ANDROID` is set
(`patches/android/0005-sms-gx-sdl2-android.patch:1-40`). The desktop path never builds it.

The Java half is SDL's own `SDLActivity`, subclassed at `SdlGameActivity.kt:17`. That subclass is
deliberately tiny: `getLibraries()` returns `["sms_port"]`, `getMainSharedObject()` returns
`libsms_port.so`, `getMainFunction()` returns `SDL_main` (`SdlGameActivity.kt:20-24`). The comment
at `SdlGameActivity.kt:1-13` states the contract: SDL owns the thread, loads the libraries and calls
`SDL_main` on it.

Two consequences that bit during bring-up and are now facts of the design:

* SDL's Java classes must be in the APK, or `JNI_OnLoad` throws `ClassNotFoundException`
  (`PROGRESS.md:405`);
* `main` is `SDL_main` after the rename, so the link passes `--defsym=main=SDL_main`
  (`patches/android/0008-android-crash-and-entry.patch:1-12`).

### 1.4 The renderer: `sms_gx` on GLES 3

`sms_gx` is the GX/GD implementation from the Sunshine port: it encodes every GX API call into the
register writes the SDK would send and reads state only from that register file
(`ext/sms_gx/README.md:20-31`). On the desktop it emits GL 3.3 core through a hand-written loader
(`ext/sms_gx/src/gl_funcs.h`, an X-macro of 77 entry points).

On Android there is no `GL/glcorearb.h` and no `PFNGL*PROC` for the entry points GLES lacks, so
patch `0002` swaps the header for `<GLES3/gl3.h>` plus a compat header and a **generated** typedef
file (`patches/android/0002-sms-gx-arm64-android-gles3.patch:185-330`). `gl_loader.cpp` then installs
shims for the desktop-only calls (`0002…:364-464`), and `gx_platform.cpp` binds
`EGL_OPENGL_ES_API` with `EGL_OPENGL_ES3_BIT_KHR` because Android refuses `EGL_OPENGL_API`
(`patches/android/0016-android-gles3.patch:620-677`).

What that costs, in the renderer's own terms, is a fixed list. `glPointSize` is a no-op so GX points
draw one pixel; `glLogicOp` is a no-op so logic-op rendering is a plain copy; there is no geometry
stage so **GX line overlays draw nothing** (`0016…:678-700`); `GL_TEXTURE_LOD_BIAS` is rejected so
the internal-resolution compensation is lost; `GL_SAMPLES_PASSED` degrades to
`GL_ANY_SAMPLES_PASSED`. All of it is tabulated in `docs/ANDROID-GLES3-LIMITS.md:43-60`.

The Vulkan backend exists and compiles for Android (`patches/android/0003…`, 72 lines) but is **not
the shipped path**: glslang's static initialiser faults inside `call_constructors` during `dlopen`,
and the GLES3 backend needs no glslang at all — 0 undefined glslang symbols against Vulkan's 23
(`patches/android/0013-gles3-link.patch:1-12`, `PROGRESS.md:404`, `PROGRESS.md:443-450`). Selecting
the GLES3 archive drops the core from 50 MB to 27 MB (`PROGRESS.md:407` vs `:425`).

### 1.5 GBA core (mGBA)

`ext/gba_link` wraps mGBA for the game's GBA cable link: `colo_mgba_run`, `colo_mgba_audio`,
`colo_mgba_joybus`, `colo_mgba_ereader_card` (`host/gba.c:233-247`, `:336-343`). It builds for
`armeabi-v7a` as `libcolo_gba.a` + `libmgba.a` (`PROGRESS.md:210`). One build-system fix was needed
and is recorded: mGBA's `CMakeLists.txt:1175` creates a custom target per README and two collide, so
configure with `-DMARKDOWN=MARKDOWN-NOTFOUND` (`PROGRESS.md:217-219`).

The core is not on the critical path for a first frame — it is only exercised when the game opens a
GBA link — which is why it has no device measurement of its own yet.

### 1.6 Audio (MusyX)

The decomp's MusyX runs as game code; the DSP microcode's mixing is done on the host by
`port_src/musyx_dsp.c` (389 lines): ADPCM/PCM decoding from ARAM, the polyphase resampler,
envelopes, volume ramps, depop fades and the aux sends (`port_src/musyx_dsp.c:1-20`). The AI's 5 ms
blocks go to SDL through `host/audio.c:195-215`, which opens the device at its **own** rate and
resamples rather than letting SDL convert.

On Android this is SDL's OpenSL ES backend; the link passes `-lEGL -lGLESv3 -lGLESv1_CM -lOpenSLES`
for it (`PROGRESS.md:257`). No audio measurement has been recorded on the Thor — `PROGRESS.md:144`
lists audio as unverified, and it stays that way here.

### 1.7 Memory card

`host/card.c` (407 lines) keeps slot A as files: `card-a/NAME.dat` for the contents and `NAME.stat`
for the directory entry, with the 59-block layout, boot block, two directory copies, two BATs and
their checksums (`host/card.c:1-12`, `:198`). On device this is a real 59-block `card-a.mcr` and the
game says "The Memory Card in Slot A has been read!" (`HANDOFF.md:66-68`).

Two operational rules are part of the design, not folklore: `card-a.mcr.bak` is written before every
mount, and `card-a.mcr` is never deleted because it holds the player's save (`HANDOFF.md:97-98`).

### 1.8 Disc access

Desktop: `colo_disc_open` is `fopen(path, "rb")` plus `pread` (`host/dvd.c:92-102`). Android has no
working directory and no way to hand a `content://` URI to C, so the split is:

1. SAF picker → `DiscReader` validates the header, the FST and the size from the descriptor alone
   (`core/disc/DiscReader.kt`, 577 lines);
2. `DiscStager.stage()` copies it once into app storage as `files/disc.iso`
   (`core/disc/DiscStager.kt:102`, `core/data/LauncherRepositoryImpl.kt:59-60`);
3. the core opens that path (`0004-host-android-glue.patch:105-125`).

The launcher *adopts* `files/disc.iso` on refresh rather than only remembering SAF picks, because
the core boots that file and a picker-only view showed "NO DISC" while a disc was being played
(`PROGRESS.md:378-380`, `core/data/LauncherRepositoryImpl.kt:86`).

One decoder detail is worth keeping: the disc banner is stored in **4×4 tiles**, not rows; row-order
decoding produces exactly the rainbow bands that were reported (`PROGRESS.md:125-126`,
`core/disc/DiscBanner.kt`).

### 1.9 Companion panel (display 4)

The Thor exposes its lower panel as an ordinary `Display`: id **4**, native 1080×1240, override
1240×1080, 369 dpi, `FLAG_PRESENTATION | FLAG_TRUSTED | FLAG_SECURE` (`PROGRESS.md:364-367`). The
main panel is id 0, 1080×1920 (`PROGRESS.md:366`).

The panel is a `Presentation` owned by the launcher activity, not an activity of its own, so it
inherits the main window's lifecycle and dodges OEM background-launch restrictions
(`SecondScreenController.kt:53-57`, `docs/DUAL-SCREEN.md:10-13`). Selection is pure Kotlin in
`SecondScreenPolicy.choose()` (`SecondScreenPolicy.kt:206`): reject the default display, displays
that are off, and displays under 320 dp; then prefer presentation-capable, then largest, then lowest
id (`docs/DUAL-SCREEN.md:64-68`).

Because the game runs in a *different activity of the same process*, the panel needs an owner that
outlives the launcher window. That is `CompanionKeeper`, owned by `AppContainer` (created in
`Application.onCreate`), which starts `CompanionActivity` on the second display when nobody else
owns it (`display/CompanionKeeper.kt:22-40`).

`FLAG_SECURE` on that display is why `adb exec-out screencap -d 4` returns a zero-byte file; the app
captures itself with `PixelCopy` instead (`PROGRESS.md:369-371`, `HANDOFF.md:99-101`).

### 1.10 Live state bridge

The port owns game memory; the launcher only sees what the port publishes. That is a small JSON file
rewritten atomically about once a second:
`{"party":[{"species":196,"level":5,"hp":19,"maxHp":21,"status":0}],"money":3000,"map":"…"}`
(`core/companion/CompanionState.kt:1-14`).

The path is the interesting part. The port writes `<disc>.companion.json` beside the disc it booted
(`host/companion.c:201`, quoted at `CompanionState.kt:311-315`), and the app **cannot** export
`COLO_COMPANION` into SDL's process, so the fallback is `files/disc.iso.companion.json`
(`core/data/AppContainer.kt:62-72`). That was measured: relying on the variable alone left the panel
on "Waiting for the game" forever (`AppContainer.kt:68-70`).

The reader is defensive by construction — absent, empty and half-written all become states, never
guesses, and a missing number is never invented (`CompanionState.kt:14-20`,
`CompanionStateRepository.kt:29-60`). Polling is 1 Hz (`CompanionStateRepository.kt:163`).

---

## 2. The sixteen patches, in order

`patches/android/` is the port's Android history as a series against upstream `d8abc432`. Sixteen
files; the numbering is not clean (no `0012`, two `0013`s) and §8 explains why that matters.

| # | Patch | Lines | What it changes | Why it was needed |
|---|---|---|---|---|
| 0001 | `tools-android-target` | 81 | `COLO_TARGET=android` selects a bionic triple and the NDK sysroot instead of `-nostdinc` (`:12-30`) | the game's build had only linux/windows/mac targets |
| 0002 | `sms-gx-arm64-android-gles3` | 806 | `gl_funcs.h` takes `<GLES3/gl3.h>` + compat; generated typedefs; loader shims (`:185-464`) | Android has no `glcorearb.h` and no `PFNGL*PROC` for missing entry points |
| 0003 | `sms-gx-vulkan-arm64-android` | 72 | routes the Vulkan backend through the same compat header, adds two constants (`:12-40`) | it included `glcorearb.h` directly and could not compile |
| 0004 | `host-android-glue` | 611 | `host/android_main.c`, `SDL_main`, `colo_boot()`, `ctx_arm64.c`, `COLO_BASE` = 8 GiB for Android arm64 (`:76-180`) | an app process has no argv, no cwd and no `ucontext` |
| 0005 | `sms-gx-sdl2-android` | 229 | builds SDL2 2.32.10 static when `ANDROID`, sets `SMS_GX_HAVE_SDL2` (`:1-40`) | Android ships no SDL2, so the window layer compiled out |
| 0006 | `android-armv7-link` | 227 | `link.py` ANDROID branch: NDK clang, PIC host objects, `-shared` → `libsms_port.so`; skips `fix32s.py` and `crash.c`; `u32` = `unsigned int` (`:1-20`) | the desktop link emits a fixed-address executable Android will not load |
| 0007 | `armv7-coroutines-link` | 210 | `host/ctx_armv7.c` (AAPCS32 switch), globalizes THP symbols, links EGL/GLES/OpenSLES (`:1-12`) | bionic has no `swapcontext`; the only switch written was aarch64 |
| 0008 | `android-crash-and-entry` | 159 | `host/android_crash.c` (logcat + ring, no x86 registers), `--defsym=main=SDL_main` (`:1-12`) | excluding `crash.c` left `colo_crash_*` undefined |
| 0009 | `android-imports-link` | 143 | `host/android_imports.c`: `sin`/`cos`/`fmod` via `dlopen`, `memmove`/`sprintf` written out (`:1-12`) | bionic's symbols are versioned (`sin@@LIBC`), so the script's aliases bound to nothing |
| 0010 | `toolchain-stamp` | 47 | `cc()` cache keyed on a compiler+flags stamp; clears `build/host` on change (`:1-14`) | x86 host objects survived a switch to armv7 and `ld.lld` called them incompatible |
| 0011 | `split-image` | 126 | `tools/split_image.py`, extracts the writable half as a blob + manifest (`:1-12`) | the code/data split needed a blob to test the loader against; also exposed a layout mismatch |
| 0013a | `drop-psvec-dupes` | 60 | removes the duplicate `PSVEC*` bodies from `android_imports.c` (`:1-12`) | `host/mtx.c` already defines all five; `--allow-multiple-definition` hid it |
| 0013b | `gles3-link` | 39 | `COLO_SMS_GX_LIB` selects a renderer archive and turns glslang off (`:1-12`) | glslang's initialiser segfaults on armv7 during `dlopen` |
| 0014 | `duplicates-honest` | 105 | drops the never-needed `fn_800A1E54` stub; removes `--allow-multiple-definition`, finds four duplicates, restores the flag **with the definers named**; deletes the `COLO_ANDROID_EXE` branch (`:1-20`) | the flag had been claimed removed twice and had not been |
| 0015 | `duplicate-definers` | 52 | corrects the previous note: the four duplicates are inside the game object set, not renderer-vs-game (`:1-14`) | the decomp's split emits overlapping units; which body wins is per-symbol work not yet done |
| 0016 | `android-gles3` | 1,032 | commits the renderer's Android adaptations: ES3 EGL contexts, loader shims, state tracked-not-sent, unwinder backtraces, line-GS guard, `ANDROID-GLES3.md` (`:1-30`) | the one linkable state had been sitting uncommitted, so it could not be reproduced from the repo |

What the series *is*, read as a document: nine of the sixteen patches exist because Android's C
library, loader or ABI differs from glibc in a way that produces a misleading error. The last four
(0013a, 0013b, 0014, 0015) are corrections of the port's own claims, and they are the most useful
part of the history — each one replaced a confident wrong statement with a measurement
(`0014…:1-20`, `0015…:1-14`).

---

## 3. The ABI wall: why the app is 32-bit and cannot be otherwise

### 3.1 The measurement

The port compiles its units for an **ILP32** ABI. On the desktop that is
`x86_64-linux-gnux32` (`README.md:28-30`); on Apple silicon it is x32 IR lowered for arm64 with a
4 GiB base window (`README.md:190-205`). The reason is not taste: the decomp's structures hold
32-bit pointers, so a 64-bit build changes every layout that contains one.

The first structural assertion that fires on arm64 Android is in the game itself
(`PROGRESS.md:169-173`):

```
build/mirror/src/game/gs_pokemon_summary.c:178:42: error:
  'SummaryPageEntry_size_check' declared as an array with a negative size
typedef char SummaryPageEntry_size_check[sizeof(SummaryPageEntry) == 0x4C ? 1 : -1];
```

`SummaryPageEntry` holds **19 pointer fields**; at 8 bytes each the struct is 0x4C + 19×4 = larger,
the conditional goes negative, and the compiler refuses the file (`PROGRESS.md:175-176`). The same
file, same flags, for 32-bit ARM compiles clean: `armv7a-linux-androideabi26-clang -c … → exit 0`,
`ELF 32-bit LSB relocatable, ARM, EABI5` (`PROGRESS.md:178-181`).

The device supports it: `ro.product.cpu.abilist32` on the Thor is `armeabi-v7a,armeabi`
(`PROGRESS.md:183-185`).

### 3.2 What that decides

Because the core is 32-bit, **the whole app must be a 32-bit process**: a 64-bit process cannot
`dlopen` a 32-bit library at all. That is written into the build, with the reason inline
(`app/build.gradle.kts:11-17`):

```kotlin
// The game core is 32-bit by necessity: the decomp's structures are ILP32 (its own host
// target is x86_64-linux-gnux32) and a 0x4C-byte layout assert breaks under arm64. A
// 64-bit process cannot dlopen a 32-bit library at all, which is why Play died with
// "libsms_port.so was not loaded" while the instrumented test — an armv7 process — ran it
// happily. Declaring the app 32-bit is what makes the two agree.
ndk { abiFilters += listOf("armeabi-v7a") }
```

So `abiFilters` is exactly one ABI, `minSdk = 30`, `targetSdk = 34`, `compileSdk = 34`
(`app/build.gradle.kts:15-17`).

### 3.3 The three consequences that follow

1. **`COLO_BASE` is 0.** The address-window trick exists only for arm64 hosts
   (`host/colo.h:54-57`: the `#if` is `__APPLE__ && __aarch64__`, everything else gets `0ull`).
   Patch `0004` adds an Android-arm64 branch at 8 GiB with a long comment about 39-bit user address
   space (`0004-host-android-glue.patch:150-165`) — but that branch is `__ANDROID__ &&
   __aarch64__`, and the shipped build is neither. On armv7 `G(a)` is the identity, MEM1 is mapped
   at the literal guest addresses, and there is no window to be wrong about. **This is a
   simplification, not a limitation, and it is why the loader in §4 is small.**
2. **The 4–6 week code/data split is dead.** `docs/ANDROID-LOADER.md` exists to solve "game data at
   a fixed address, game code in a `.so`" for arm64, where a process cannot map below 4 GiB and 1 TiB
   needs 41 VA bits. On armv7 the process *is* 4 GiB: the game's addresses are its addresses. The
   document's own §0 estimate ("4–6 weeks") and §6's six steps describe work that the ABI decision
   removed. It is kept for the record and for the day a device drops 32-bit support
   (`PROGRESS.md:195-196`).
3. **The renderer and SDL2 must be 32-bit too**, which is why `libsms_gx.a` is built for
   `armeabi-v7a` with Vulkan, glslang and SDL2 all in the same ABI (`PROGRESS.md:209`).

### 3.4 The cost of the wall

The app cannot run on a 64-bit-only device, and Android is moving that way: Play requires 64-bit
for new apps, and some 2024+ SoCs ship `abilist32` empty. That is a product risk, not a technical
one, and it is recorded in §7 rather than hidden here.

---

## 4. The loader, as built

The "loader" is smaller than the design documents imply, because §3 removed its hardest half. What
remains is four things.

### 4.1 `PROVIDE_HIDDEN` for absolute data symbols

This is the fix that unblocked HSD class registration, and it is worth stating exactly
(`HANDOFF.md:119-122`):

> **`PROVIDE_HIDDEN` for absolute data symbols** (`tools/link.py`). A plain assignment leaves an
> `R_ARM_GLOB_DAT`, and the loader writes retail address + module base (`0x8036C638 -> 0x33D6C638`),
> so game code writes to a heap address and MEM1 stays zero. Hidden binding resolves at link time.
> This is what unblocked HSD.

The mechanism: the generated `syms.ld` pins each game data symbol to its retail address. Written as
a plain `sym = 0x8036C638;` the symbol is global, so the dynamic linker emits a `GLOB_DAT`
relocation and fills it with `S + load_bias`. Since `S` is already an absolute retail address and
the `.so` is loaded at some bias, the sum truncates to garbage — `0x33D6C638` is the address the
game was handed (`PROGRESS.md:335-338`). `PROVIDE_HIDDEN` makes the symbol hidden, the reference
resolves at link time, and **no relocation exists** for the loader to get wrong.

The measurement that proves it is the game's own log line: `12 registered, 0 failed`
(`HANDOFF.md:65`, `PROGRESS.md:338`).

### 4.2 MEM1 at three addresses

MEM1 is one 32 MiB shared object seen at three guest addresses, exactly as on the console and
exactly as on the desktop (`host/main.c:260-285`):

```
mmap(G(0x80000000), 0x02000000, RW, MAP_SHARED|MAP_FIXED_NOREPLACE, memfd, 0)   /* cached   */
mmap(G(0xC0000000), 0x02000000, RW, MAP_SHARED|MAP_FIXED_NOREPLACE, memfd, 0)   /* uncached */
mmap(G(0x00010000), 0x02000000-0x10000, RW, MAP_SHARED|MAP_FIXED_NOREPLACE, memfd, 0x10000) /* physical */
```

plus scratch pages at `0xCC000000` and `0xE0000000` (`host/main.c:286-287`). On armv7 `G()` is the
identity, so those are the literal addresses; the memfd is created by the `colo.h` wrapper
(`host/colo.h:26-29`, a raw `SYS_memfd_create` syscall — which is why the API-30 floor that
`ANDROID-LOADER.md:444-445` worries about does not apply: no libc symbol is used).

The first view is fatal if it fails (`colo_fatal("cannot map MEM1 at 0x80000000")`,
`host/main.c:273-274`); the other two only warn, because a game that loses its uncached alias runs
and a game that loses MEM1 does not.

`host/main.c:47-80` then loads the DOL's sections into that memory from the disc, so every global
the game names is at its retail address with its retail value — the property the whole port rests
on (`README.md:30-33`).

### 4.3 `-static-libstdc++`

Mandatory, not stylistic: Android ships no shared libc++, and the first packaged attempt died in
`dlopen` with `library "libc++_shared.so" not found` (`PROGRESS.md:430-431`, `HANDOFF.md:129`).

### 4.4 compiler-rt builtins

Also mandatory: stubbing `__aeabi_*` makes float math and `memcpy` return 0, which corrupts the
renderer's static initialisers (`HANDOFF.md:130-131`). The core links compiler-rt's builtins rather
than providing its own.

### 4.5 The two things the loader does *not* do, and why

* **It does not make memory executable.** The exec probe measured that an app cannot `mprotect(RX)`
  its own mappings — `memfd`, app-data file and a second mapping of a linker-loaded `.so` all refused
  `EACCES` (`PROGRESS.md:131`, `ANDROID-LOADER.md:74-79`) — while fixed `mmap(RW)` for *data* was
  accepted, even at 1 TiB (`PROGRESS.md:132`). That verdict is what forced "code as a real library";
  the ABI decision then made the data half trivial.
* **It does not run a child process.** `execve` of an app-owned binary *is* allowed on the Thor
  (`PROGRESS.md:582-600`), but only a PIE one — a fixed-address `ET_EXEC` is refused with "only
  support position-independent executables" (`PROGRESS.md:561-567`). And a child process has no
  Activity, which SDL's Android backend needs for its window. So the single-image route is closed
  twice over, for different reasons, and the `.so` shape is the only one that can *show* anything.

### 4.6 Loading, in the app

`NativePortLoader.load()` reads the ELF header immediately before `System.loadLibrary`, so a library
replaced on disk after install is refused with a sentence instead of an `UnsatisfiedLinkError` deep
inside the port (`core/launch/NativePortLoader.kt:23-46`). `ElfAbi.inspect` accepts `EM_ARM` (40) and
`EM_AARCH64` (0xB7) with the class and endianness that machine requires
(`core/install/ElfAbi.kt:41-44`), and rejects `EM_ARM` + `ELFCLASS64` as a `WrongClass`
(`ElfAbi.kt:24-25`).

Installed cores live under `files/native-core/cores/<id>/` with `port.json` and `active.json`
(`core/install/NativeCoreInstaller.kt:60-80`). A core whose `discId` does not match the staged disc
is refused **before** the activity starts (`core/launch/NativePortLauncher.kt:78-90`), so a mismatch
can never become a crash inside the port.

---

## 5. The performance wall

### 5.1 The numbers

Measured on the Thor with `simpleperf`, in-game (`HANDOFF.md:76-79`):

| Where the time goes | Share |
|---|---|
| Adreno driver, total | **63 %** |
| — `__memcpy_base_a55` | 36.8 % |
| — `ioctl` | 16.8 % |
| `libsms_port.so` (the game and renderer) | **5 %** |

and the contrast that makes it a data-volume problem rather than a logic problem: **the title screen
runs at 16.7 ms/frame with 50 draws** (`HANDOFF.md:78-79`), while in-game is ~7.6 fps with the user
reporting ~2 (`HANDOFF.md:76`). Same code, same driver, same resolution — 50× less content.

`__memcpy_base_a55` is the Cortex-A55's optimised `memcpy`, i.e. the driver copying buffers the
renderer handed it; `ioctl` is the kgsl submission path. Neither is the game.

### 5.2 What the renderer already measures

The renderer has the instrumentation to settle this, and it is one environment variable away
(`HANDOFF.md:91-93`). `SMS_GX_STATS=n` logs, every n frames
(`ext/sms_gx/src/gx_render.cpp:2000-2012`):

```
stats: N frames, X draws/frame, Y vertices/frame, C shader compiles, U texture uploads,
       T ms/frame total (slowest W), G ms/frame in sms_gx (textures a, batches b, copies c,
       peeks d, GPU waits e), S synchronous GPU reads/frame
stats: L GL calls/frame, F batch flushes/frame, K KiB texture data hashed/frame,
       I texture invalidations/frame, D ms/frame decoding vertices, P ms/frame idle
```

That split is the whole diagnosis. `textures` covers decode+upload, `batches` covers the vertex
stream flush, `copies`/`peeks` cover EFB readback, `GPU waits` covers fence stalls, and the second
line separates GL call count from data volume. **The missing fact is one in-game `stats:` line**
(`HANDOFF.md:80`); everything needed to print it is in place.

### 5.3 Ranked hypotheses

Ranked by how well each explains *63 % in the driver, 5 % in the game*, and by how cheaply it can be
confirmed.

**H1 — the per-frame vertex stream is copied several times (most likely).** The renderer batches
draws into one growable buffer and uploads it per frame through `glMapBufferRange`
(`gx_render.cpp:217`, `:234`, `:297-307`). On desktop that is a memcpy into a mapped buffer; on
Adreno, `glMapBufferRange` with a non-persistent buffer forces the driver to allocate or shadow a
staging buffer and copy into it, and each map/unmap pair is an `ioctl` on the kgsl device. That
single mechanism explains both hot symbols at once: `memcpy` for the copy, `ioctl` for the map and
the submit. The title screen's 50 draws fit in one small flush; a field scene's hundreds of draws
with thousands of vertices do not.
*Measurement:* the `stats:` line's `batches` ms/frame and `vertices/frame`, plus
`simpleperf record -g` on the memcpy to see whether the caller is the map path. If `batches` is
large and `copies`/`peeks` near zero, H1 is confirmed.

**H2 — EFB readback (copies and peeks) per frame.** The renderer reads the EFB with `glReadPixels`
in several places: the display copy path (`gx_render.cpp:3410`), the peek path with a PBO and a
`glClientWaitSync` fence (`:3474-3476`, `:3564-3567`), a 1×1 depth/RGBA peek (`:3930-3934`), and the
EFB encode path (`:4031-4045`). A readback is a pipeline flush plus a full-surface memcpy — at 4×
internal resolution the EFB is 2560×2112, so one full read is ~21 MB. If a game frame does this even
once, it dominates everything else.
*Measurement:* `copies`/`peeks`/`GPU waits` ms/frame and `synchronous GPU reads/frame` from the same
line; a `simpleperf` trace whose memcpy caller is `glReadPixels` confirms it.

**H3 — texture upload volume.** Textures are decoded, hashed for the cache key and uploaded
(`gx_render.cpp:856-915`; `g_statTexHashBytes` is reported as "KiB texture data hashed/frame"). The
title screen touches few textures; a field scene streams many, and with the 4× pack enabled each is
large. Hashing on the CPU would not show as driver time, but the upload would.
*Measurement:* `textures` ms/frame and `KiB texture data hashed/frame`; if hashing is high but
`textures` low, the cost is CPU-side and would appear in `libsms_port.so`, not at 63 % — which is
already evidence *against* H3 being the main term.

**H4 — draw-call count.** 50 draws/frame at the title is healthy; if the field is 800+, the `ioctl`
share could be submission overhead rather than buffer mapping.
*Measurement:* `draws/frame` and `GL calls/frame` from the stats line. This is the cheapest
hypothesis to kill: one number.

**H5 — 4× internal resolution and MSAA fill.** The EFB is `640×528 × s_scale`
(`ext/sms_gx/README.md:38-40`; `gx_render.cpp:65-70`), so 4× means 2560×2112 with MSAA on top, and
the present path downsamples with FSR/NIS (`gx_render.cpp:1246-1253`). Fill rate is a real cost on
an A7xx, but it would show as GPU time, not as driver-side `memcpy`.
*Measurement:* run the same scene at `SMS_GX_SCALE=1`; if fps barely moves, fill is not the wall.

### 5.4 What the ranking implies

H1 and H2 are the only hypotheses that put *bulk bytes* through the driver every frame, which is
what `__memcpy_base_a55` at 36.8 % means. Both have a cheap structural fix — a persistent mapped
buffer with explicit fences for H1, and keeping EFB copies on the GPU (render-to-texture instead of
readback) for H2 — and both are renderer work, not game work. That is consistent with the 5 % figure:
**the port's own code is not the problem, and optimising it would not help.**

The honest caveat: this ranking is inference from two symbol names and a frame-time contrast. It is
resolved by one `stats:` line, which is why that is the first item in §7.

---

## 6. Status: verified against open

### 6.1 Verified on the device

| Claim | Evidence |
|---|---|
| The core loads in the app's process | `System.loadLibrary("sms_port")` returns, `/proc/self/maps` shows it `r-xp` (`PROGRESS.md:384-397`) |
| HSD classes register | `12 registered, 0 failed` (`HANDOFF.md:65`) |
| The game boots and draws the title screen | 1920×970, `frame presented: GXPC_FrameCount 60` (`HANDOFF.md:63`); screenshot `docs/screenshots/thor/GAME-title-screen.png` |
| The controller works | pad detected as `Odin Controller` (`PROGRESS.md:342-344`, `HANDOFF.md:64`) |
| The memory card is a real card | 59-block `card-a.mcr`, `mount -> 0`, `check -> 0`, "The Memory Card in Slot A has been read!" (`HANDOFF.md:66-68`) |
| The second display is display 4 | 1240×1080, `FLAG_PRESENTATION|FLAG_SECURE` (`PROGRESS.md:364-367`) |
| The panel renders and captures itself | 1240×1080 via `PixelCopy` (`PROGRESS.md:346-353`) |
| Live state reaches the panel | `files/disc.iso.companion.json` carries party/money/floor (`HANDOFF.md:72`) |
| The app's tests pass | 578 unit tests, 0 failures (`HANDOFF.md:53`) |
| The core is 27 MB, needs only system libraries | `PROGRESS.md:407` |

### 6.2 The four blockers, verbatim

From `docs/HANDOFF.md:74-87`, unchanged, because paraphrase would lose the measurements:

> ## Blockers, in priority order
>
> 1. **In-game frame rate (~7.6 fps measured; user reports ~2 fps).** Diagnosis is done, fix is not.
>    `simpleperf` on the slow state: **63% inside the Adreno driver** (36.8% `__memcpy_base_a55`,
>    16.8% `ioctl`), only **5%** in `libsms_port.so`. Title screen is a healthy 16.7 ms/frame with
>    50 draws. So the cost is per-frame data volume into the GPU driver, not game logic.
>    **Missing fact:** the in-game `stats:` line. Everything needed to print it is in place.
> 2. **A save the game accepts.** Sourced GCIs (GitHub, gc-saves.com) are rejected: CONTINUE appears, then
>    the game says the card has no save. The card layer is proven correct, so the payload fails the game's
>    own validation. A save the game writes itself is required.
> 3. **USB cable plug restarts the game** (user report). Not reproduced by HOME + relaunch (same pid,
>    frame counter 5760 -> 5880 uninterrupted). Lifecycle + USB/power tracing is installed and waiting.
> 4. **Scripted input cannot drive menus.** A and START work; d-pad bits (0x0008 etc.), held stick and
>    repeated presses all leave the cursor unmoved. A human must navigate menus.

### 6.3 What is open but not on that list

| Open item | Where it stands |
|---|---|
| Audio on device | never measured (`PROGRESS.md:144`) |
| GBA link on device | builds for armv7 (`PROGRESS.md:210`), never run |
| The companion's chrome kit | built and tested, unused; the panel still looks Material (`HANDOFF.md:112-114`) |
| Wide-screen / layout toggle during play | a live bridge exists (`3ac7a41`), no measurement recorded |
| Dual-screen screenshots in the README | captured before the native-port correction, still show "Play in … Emulator" (`README.md:128-130`) |
| Save import from a real card | the format is proven (`PROGRESS.md:19-20`), the *game's* acceptance is blocker 2 |
| Online co-op / room relay | not built: no `online`/`coop` reference exists in `app/src/main/java`, and `README.md:56-58` lists "online rooms" as a desktop-only feature |

### 6.4 The one structural risk not in the blockers

**The shipped core is not reproducible from this repository.** `HANDOFF.md:57-59` says the renderer
archive must come from `/tmp/sms_gx_perf/libsms_gx.a`, "built from `ext/sms_gx` with one change —
`logmsg` now goes to logcat", and that the older archive in `agents/build-a5` has invisible counters.
But `patches/android/` contains **no** shader change: the 19 GLSL sources still say
`#version 330 core` in the port at `d8abc432` (`ext/sms_gx/src/gx_shader.cpp:106`), while
`docs/ANDROID-GLES3-LIMITS.md:96-100` lists the conversion as TODO. The title screen renders on the
device, so the conversion happened — in a working tree that is not in the patch series. Until that
diff is captured as patch `0017`, a clean checkout cannot rebuild the artifact that is being tested,
and every perf fix in §5 will be measured against a binary nobody can recreate. This is the first
thing to fix after blocker 1, and it is cheaper than it sounds: the change is `#version 300 es` plus
`precision highp float;` at 19 sites, one shared header each for the GX pair
(`ANDROID-GLES3-LIMITS.md:98-100`).

---

## 7. What follows from the status table

Not a roadmap — the order the blockers impose, with the test that would close each.

**S1 — capture the shader port as a patch (before any perf work).** Acceptance: a clean checkout of
the port at `d8abc432` + `patches/android/0001..0017` in order builds a `libsms_port.so` whose
SHA-256 matches the installed core's, and the app boots it to the title screen on the Thor.

**S2 — one in-game `stats:` line.** Acceptance: with `files/gxstats` present and the game standing
in the overworld, `adb logcat -d | grep "stats:"` prints both lines, and the `sms_gx` breakdown
(textures / batches / copies / peeks / GPU waits) sums to within 10 % of the total ms/frame. This
alone decides H1 vs H2 and is the cheapest measurement available (`HANDOFF.md:105-108`).

**S3 — the driver-side fix that S2 names.** Acceptance: the same standing position, measured the
same way, holds **≥ 30 fps** with `SMS_GX_SCALE=4`, and the driver's share of `simpleperf` samples
falls below 30 %. (30 fps, not 60: the title screen's 16.7 ms at 50 draws is the ceiling this GPU
has already demonstrated for a *light* frame, and nothing yet says a full field frame fits in
16.6 ms.)

**S4 — a save the game writes itself.** Acceptance: start a new Story on the Thor, save in-game,
force-stop, relaunch, CONTINUE, and the game returns to the saved position; `card-a.mcr`'s
`pokemon_colosseum(48)` entry's SHA-256 is unchanged across the relaunch. This closes blocker 2
without needing any sourced `.gci`.

**S5 — name the USB restart.** Acceptance: plug the cable with the game running, and
`adb logcat -d | grep "SdlGame lifecycle:"` shows which callback fired and in which pid. Today the
tracer exists and the event has not been reproduced (`HANDOFF.md:84-85`, `:109-111`).

**S6 — a scripted menu path.** Acceptance: `files/input.script` with `900-930:1000` (START) followed
by a d-pad sequence moves the title's cursor to a named item, proven by a screenshot diff. Blocker 4
is currently a statement that the pad bits do not reach the game (`HANDOFF.md:86-87`); whether that
is the scripted path or the pad path is itself unknown, and S6 distinguishes them.

---

## 8. Corrections this document makes to the existing docs

Listed because each one is a place where a reader of the old docs would be misled.

1. **`docs/NATIVE-PORT.md:44-48` says the installer requires `e_machine == 0xB7` (AArch64) and
   `abi` naming AArch64.** The code accepts `EM_ARM` (40) and `EM_AARCH64` and checks class against
   machine (`core/install/ElfAbi.kt:17`, `:41-44`). The doc describes the arm64 era.
2. **`docs/ANDROID-LOADER.md` is a dead design.** It is a careful 520-line document about splitting
   code from data for arm64, with a 4–6 week estimate (`ANDROID-LOADER.md:42-45`). The armv7 decision
   (§3) removed the problem it solves: `COLO_BASE` is 0, the process is 4 GiB, and the game's
   addresses are its own. Keep it as the plan for a 64-bit-only future; do not read it as current.
3. **`docs/ANDROID-GLES3-LIMITS.md` says "Nothing runs yet, and the GLSL has not been ported"**
   (`:4-6`) and lists 19 shader conversions as TODO (`:96-100`). The title screen runs, so the
   shaders were ported — but the port is not in `patches/android/`, which is §6.4's structural risk.
   The document's *table* of GLES3 gaps (`:43-60`) is still exactly right and is the best reference
   for what the renderer gives up.
4. **`patches/android/` numbering skips `0012` and contains two `0013`s** (`0013-drop-psvec-dupes`,
   `0013-gles3-link`). The series is therefore not applicable by `git am` in directory order without
   care, and the "sixteen patches" count only works if both `0013`s are counted. `0001`'s subject
   also still says arm64 (`0001-tools-android-target.patch:5-9`) while `0006` re-aims the triple to
   armv7 — the series is a history, not a clean set of independent changes.
5. **`docs/HANDOFF.md:15-19` points at `/home/deck/workspace/...` paths** that do not exist on this
   machine (`/var/home/ps5/workspace/{port,orre-launcher,pkmn-colosseum}` here). The repositories are
   the same; the paths in the handoff are stale.
6. **`README.md:9` still says "SDL2 + Vulkan on desktop; the same code builds for arm64
   Android"**, and `README.md:86` says the app "Requires Android 11 (API 30) or newer on a 64-bit
   device". Both are wrong for the shipped build: the target is **32-bit armeabi-v7a** and the
   renderer on device is **GLES3**, not Vulkan (`app/build.gradle.kts:15-17`,
   `patches/android/0013-gles3-link.patch:1-12`).

---

## 9. Reading order for someone picking this up

1. §3 (the ABI wall) — everything else follows from it.
2. `docs/HANDOFF.md:74-87` (the four blockers) and §6.2 above — that is the actual state.
3. §5.2-5.3 (the stats line and the hypotheses) — the next measurement.
4. `patches/android/0014` and `0015` — how the port's own claims have been corrected before, which
   is the standard this document is trying to hold itself to.
