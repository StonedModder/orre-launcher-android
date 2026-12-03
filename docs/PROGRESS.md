# Progress log

Everything below was produced by a command in this repo or on this machine. Claims that were not
run are listed under "Not yet verified" instead of being assumed.

## Native companion — AYN Thor endgame gate

The native lower panel loaded [WES's US endgame save](https://gc-saves.com/container/150) in the isolated QA package. The retail Continue screen reported 48 snagged and 48 purified. All three tabs rendered live in Phenac City (room 119): two level-100 party members and 131 bag entries. The earlier blanket rejection was reproduced with a 99,999,999 balance, outside a parser-only seven-digit cap; the producer's wallet is a full unsigned 32-bit value.

- Physical panel evidence: `build/native-companion-qol/04-qol-field-bottom.png`, `08-bag-items-bottom.png`, `09b-map-{base,plus,drag,reset}-bottom.png`, `05-qol-menu-bottom.png`. Pocket switching and paging worked; map Reset restored the original art pixels after zooming/panning.
- R3 opened/closed the native menu, D-pad plus A changed the boost setting, and B returned to the companion. With the same game process running, manual 2× boost and the L+R toggle each raised guest retraces from about 60 to 120 per second and back. Native data remained populated.
- After restart, the core skipped the two startup movies, and `11-save-after-restart-top.png` shows SAVE removed from the game's menu when disabled (compare `10-save-before-restart-top.png`). Battle Animations, Quick Moves and Quick Status acknowledged changes and persisted them; full per-move battle behavior is not part of the field test. No XD, map waypoint, or in-bag item use is claimed.
- 647 JVM tests, both native companion tests, the portable options test, the ARMv7 link audit and both linked ARMv7 regression checks passed. The normal signed debug APK is `build/native-companion-qol/OrreLauncher-companion-debug.apk`. `verified-install.json` records exact package/core readback and original file preservation.

## 2026-12-02 — Orre Fulldex chrome (launcher rewrite)

Fulldex interaction model + palette applied to **this single-game Orre launcher only**. No SoulSilver
multi-ROM surface, no Fulldex C++/JSON layout port — Compose stays; Fulldex supplies intents and look.

| Change | Evidence |
| --- | --- |
| Theme: near-black `0B0B0C` / band `141416` / accent `E0242C` | `ui/theme/Theme.kt`; Thor screencap top bar RGB~(20,20,22), accent hairline red |
| Top bar: `ORRE LAUNCHER` + red 2 dp band line | UI dump text `ORRE LAUNCHER`; `build/orre-fulldex-chrome/01-boot.png` |
| Settings toggles: Off/On pills, A no-op, Set via pill | Gameplay dump shows `Off`/`On`; footer `A` → `Open`; unit tests |
| On pill writes `skipMovies` | Before On: Off pill red; after On tap: `game-settings.json` `settings.skipMovies True`, `COLO_SKIP_MOVIES 1` |
| SettingsRowsTest (Fulldex intents) | `./gradlew :app:testDebugUnitTest --tests …SettingsRowsTest` BUILD SUCCESSFUL, 36 tests |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` ~70 MB; installed on AYN Thor `192.168.69.59:40967` |

Device evidence dir: `build/orre-fulldex-chrome/` (`01-boot` … `04-skip-movies-on`, ui dumps, game-settings.json).

The native second screen is covered in the newer endgame gate above. Starting `MainActivity`
while a game is already running remains a separate open issue.

## 0.0.1 — current verified state (2026-12-02)

Measured on an AYN Thor (Adreno 740, Android 13, `armeabi-v7a`), on the exact core bundled in the
0.0.1 APK (`libsms_port.so` SHA-256 `8acf32f8359a7c953d51f16371e36f82fc9d552da8e68520df083a1b46e1ee6b`):

| Check | Result |
| --- | --- |
| Cold launcher intent → Play → `SdlGameActivity` → GLES3 → `CObjInfoInit` | PASS |
| Retail title composition (logo, PRESS START, four characters) presented | PASS, `docs/screenshots/thor/` |
| Title menu → Continue → floor `0x1`, Outskirt Stand rendered | PASS |
| Field frame rate | **59.8–60 FPS**, 280 draws/frame, 16.7–17.2 ms/frame |
| Steady-state shader compiles / texture uploads | 0 / 0 |
| Vertex stream | `glBufferStorage=yes persistent map ON (201326592 bytes)` |
| Program cache | `44 programs loaded, 0 skipped` from `files/cache/sms-port/` |
| Audio | output opens (32000 Hz, stereo, 512 frames); **audibility and quality confirmed by ear** |
| Memory card | Dolphin-format 512 KiB image, `tools/verify_card.py` VALID, save loads |

The four defects that took this from a black title to that number are written up in
`port/README.md`, with the tests that keep them closed.

Not yet verified: battles, long traversal, the movie chain and widescreen at 60 FPS have not been
re-measured at this build. The 2026-11-08 and 2026-11-2x entries below are the launcher's earlier
history and are kept as the record of how the launcher itself was built.

## 2026-11-08 — foundation

| Check | Command | Result |
| --- | --- | --- |
| Toolchain | `java -version` (JAVA_HOME=/home/deck/android/jdk) | Temurin 17.0.21 |
| Gradle/AGP | `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL, `app-debug.apk` 54,800,867 bytes |
| SDK | `ls $ANDROID_HOME/platforms` | android-34, build-tools 34.0.0, platform-tools 37.0.1 |
| Emulator image | `sdkmanager --install "system-images;android-34;google_apis;x86_64"` | installed (4.2 GB) |
| Emulator boot | `emulator -avd colo34 … -multidisplay 1,1240,1080,280,0` | Android 34, KVM, 2560×1600 @ 320 dpi |
| Second display | `adb shell dumpsys display` | `"Overlay #1", displayId 2, FLAG_PRESENTATION, 1240x1080, 280 dpi, state ON` |
| PNG measurement | `node tools/png-brightness.mjs <shot>` | `mean=17.10 width=1280 height=720` |
| Debug SAF provider | `./gradlew :app:compileDebugKotlin` | BUILD SUCCESSFUL |
| Instrumented SAF checks | `./gradlew :app:connectedDebugAndroidTest` | 4 tests, 0 failures on colo34 (Android 14): 256 KiB descriptor read, picker-visible metadata, grant handling, missing-document error |
| `.gci` fixture generator | `node tools/gci/make.mjs /tmp/wes.gci` then `node tools/gci/check.mjs /tmp/wes.gci` | upstream `convertGci()` ACCEPTED: trainer WES, party UMBREON…ABSOL, saves 3, damaged 0, data 393216 B |
| `.gci` redundancy path | corrupt one slot, then all three | 1 corrupt → ACCEPTED `damaged=1` (intact copy used); 3 corrupt → REJECTED "none of its three copies can be read" |

Findings that changed the plan:

- `adb screencap -d` only accepts **physical** display ids (`dumpsys SurfaceFlinger --display-id`
  lists one), so a virtual second display cannot be captured from the host. The companion panel
  captures itself with `PixelCopy`; the host proves hosting with `dumpsys window displays`.
- Emulator multi-display syntax is comma-separated (`-multidisplay 1,1240,1080,280,0`); the
  space-separated form exits with `invalid command-line parameter`.
- Upstream `.gci` saves are 48 blocks (`0x60000`) behind a `0x40` header, with three SHA-1
  scrambled slots (`src/gci-save.js`). A "valid" test fixture therefore has to implement the
  game's scramble; a header-only fixture is only good for rejection tests.

## Not yet verified

- The app's screens, picker, texture download, save import/export, launch handoff and Pokédex have
  not run on a device yet — they land with the four implementation branches.
- Dual-screen panel content on display 2 (needs the integration build and the PixelCopy hook).
- Wide-screen layouts at 1920×1080 / 2560×1600 (screenshots pending).

## Pokédex 3D stage on device: stall fixed, paint still missing

**Fixed.** The "JS thread is busy" reading was wrong. Attaching DevTools to the live page showed it
had finished all along:

```
{"phase":"ok","species":413,"national":196,"form":"espeon","frames":416,"models":1}
#stage class = "pokedex-stage ready", #pokedex-status hidden
Pokedex: showed #196 (espeon) in 94 ms
```

The page's last ColoHost event was `progress`, and the app's `PokedexController` only ever left
`LOADING` on a `ready` it posted for the *first* selection — so a finished model sat under a permanent
spinner. The page now posts `{type:"ready", national, form}` whenever a model is settled (including
"this species has no model"), and the controller has a 5 s watchdog for `stage:"model"` reads so a
wedged page cannot leave a spinner up forever. After the fix, on-device:

```
progress {"detail":"Reading Espeon…","stage":"model","national":196,"form":"espeon"}
Pokedex: showed #196 (espeon) in 49 ms: 1 shapes, 1 joints, 1 materials.
event: {"type":"ready","national":196,"form":"espeon"}
```

The harness gained 4 checks for this and now fails (28/31) if `settled()` is removed. 235 unit tests,
0 failures; harness 31/31.

**Still open: nothing from the page reaches the screen.** With the spinner gone, the stage area shows
only the WebView's own background `#2a0c1b`. Interrogating the live page over CDP proves the content is
laid out and visible:

```
stageClass "pokedex-stage ready", stageOpacity "1", stageVisibility "visible",
stageRect 374x200, canvas 748x400, bodyText "#196 Espeon Ice Poison … 413 Pokémon on this disc."
```

So the page is fine and the WebView is attached (`visible:true, 794x853`), yet no frame composites — not
even the page's header text. Forcing `LAYER_TYPE_SOFTWARE` produced **identical pixels** (mean luma
26.97 both ways), so it is not the hardware layer. This is a WebView renderer/compositing failure in
this emulator image (`com.google.android.webview 113.0.5672.136`, Android 34, SwiftShader), and it
needs one check on real hardware before anyone treats it as an app bug.

## 2026-11-08 — data layer and dual-screen merged, disc pipeline proven on device

Merged `feat/core` (120 tests) and `feat/dual` (21 tests); integrated tree: **141 unit tests, 0
failures**, `assembleDebug` green.

| Check | Command | Result |
| --- | --- | --- |
| On-device disc pipeline | `./gradlew :app:connectedDebugAndroidTest` | 8 tests **ran**, 0 skipped, 0 failures: CISO describe (GC6E01 rev 0, Latin-1 title, needed size), banner → 96×32 PNG, truncated image rejected with a reason, `.gci` imported through the repository (SHA-256 + summary), plus the 4 SAF plumbing tests |
| Fixture drift | `node tools/gci/check.mjs` | upstream parser still ACCEPTs the generated save |

Three defects found by running rather than reading, and fixed:

- The generated fixture wrote an ASCII title (`Pokemon Colosseum`); the real disc is Latin-1
  (`Pokémon`, 0xE9). The fixture now carries the real bytes, so Latin-1 decoding is tested.
- `targetContext.assets` does not contain instrumentation assets. Fixtures ship in the test APK and
  are read from `InstrumentationRegistry.getInstrumentation().context`, then staged into app
  storage for the provider.
- A first "8/8 green" run was actually **4 skipped**: AGP uninstalls the app after a run, so the
  pushed fixtures were gone and `assumeTrue` skipped the disc tests. Fixtures are now bundled as
  test assets and the gate asserts `skipped=0`.

## Review notes to enforce at merge

Early screenshot of the UI lane's harness build (`mean=47.73`, 2560×1600 host, 1240×1080 window):

- Content must be centred / fill the width at 1240×1080 and 2560×1600 — the harness left a large
  empty right band.
- The activity log drawer must be dismissible and must not permanently cover card footers; text
  under it was clipped mid-sentence.
- Body text and the primary install button read as disabled at that contrast; verify against the
  theme's `onSurfaceVariant` and raise it if the rendered result still looks muted.
- `PreviewData` log lines rendered `---:--:--`; sample data should carry plausible timestamps.

## 2026-11-09 (later) — the game is a native port, and what Android allows

Corrected the product model: the upstream launcher builds and runs a **native program**
(`scripts/build-colosseum.sh` runs the decompilation's `configure.py`, then the port's `build.sh`).
No emulator is involved, so the launcher's emulator discovery is gone and `Play` targets the native
core. Verified on the Android 14 emulator: the Play screen shows a **NATIVE PORT — Not installed**
card and never mentions an emulator (`docs/screenshots/thor/PLAY-native-port.png`).

| Check | Command | Result |
| --- | --- | --- |
| Launcher unit tests after the correction | `./gradlew :app:testDebugUnitTest` | **227 tests, 0 failures** (235 after the Pokédex fix merged) |
| Launcher debug build | `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| Renderer builds for arm64 Android | `cmake -DCMAKE_TOOLCHAIN_FILE=ndk…/android.toolchain.cmake -DANDROID_ABI=arm64-v8a -DSMS_GX_VULKAN=OFF` + `ninja` | **exit 0, 0 errors**; `libsms_gx.a`, objects `ELF 64-bit LSB relocatable, ARM aarch64` |
| **Vulkan** renderer builds for arm64 Android | same with `-DSMS_GX_VULKAN=ON` (NDK r29, clang 21) | **exit 0, 0 errors**; `libsms_gx.a` 28 MB in a build that reuses an existing glslang, **36.5 MB** when glslang is built in-tree (351 targets) — the size differs with the glslang path, not with the renderer |
| Vulkan **with SDL2 windows** for arm64 Android | `-DSMS_GX_VULKAN=ON` with the vendored `ext/SDL2`, clean build dir, re-run by the lead | **CFG=0, ninja EXIT=0, 0 errors**; 39 `SMS_GX_HAVE_SDL2` references in `build.ninja`; `libsms_gx.a` **30.8 MB** |
| Game build accepts an Android target | `COLO_TARGET=android … python3 -c "import cflags"` + three-stage compile | one target flag (`aarch64-linux-android26`), no `-nostdinc`; smoke object `ARM aarch64` |
| …but the **toolchain** must be clang 19+ | `python3 tools/cflags.py` with NDK 26 (`clang 17.0.2`) → then NDK 29 (`clang 21.0.0`) | r26 **fails by design** (`error: clang 19 or newer is needed`); r29 prints nothing and exits **0**, and its three-stage compile emits `ELF 64-bit LSB relocatable, ARM aarch64`. So r28+ is required. |
| **Can an app execute memory it mapped?** | `tools/android-exec-probe` on API 34, `targetSdk 34` | **No.** `memfd`, app-data file and a second mapping of a linker-loaded `.so` all refused `EACCES` |
| Can an app map **data** at a fixed address? | same run | **Yes**, at 16 GiB and at the port's 1 TiB `COLO_BASE`; write/read verified |

The last two rows are the architectural decision: the port's "map the whole game image and jump into
it" cannot work on Android, so **code must ship as a real linker-loaded library and data may keep its
retail addresses**. That is a redesign of the loader, not a build flag.

### Not yet verified

- The disc-dependent build: `pkmn-decomp/orig/GC6E01/` ships empty, so `main.dol` must come from the
  player's own disc. No end-to-end game build has been run.
- The probe on arm64 hardware (the 1 TiB mapping may not fit a 39-bit address space) — run
  `tools/android-exec-probe` on the Thor.
- Vulkan on Android end-to-end, audio, and the touch overlay.

## 2026-11-09 — the disc is in, and the ABI question answered itself

Your Thor's SD card ISOs were copied over USB (adb, 39.7 MB/s):

| File | Bytes | Header |
| --- | --- | --- |
| `Pokemon Colosseum (USA).iso` | 1,459,978,240 | `GC6E01`, magic `C2339F3D` |
| `Pokemon XD - Gale of Darkness (USA).iso` | 1,459,978,240 | `GXXE01` |

`tools/extract-disc.mjs` pulled the file system with `main.dol`; its **SHA-1 is
`870e8b9693ca780782d80f22a6a4572d8ba9458f`, exactly the hash `config/GC6E01/config.yml` pins**, so
this is the revision the decompilation targets. `configure.py` + `ninja pre-split` then split the DOL
into **2,256 objects** and unpacked the RELs from the FSYS archives (`common_rel.rel`, `M1_*.rel`, …).

Note for anyone repeating this: `disc.js` lowercases FST names (line 160) and this decomp spells files
`S1_shop_1F.fsys` *and* `s1_out.fsys`; the extractor therefore re-walks the FST preserving case, and
lowercase hardlink aliases exist for the names that differ only in case.

### arm64: the game core now builds, links and is packaged

**Updated 2026-12-03 — the blockers below are resolved.** The arm64 core builds and links, and the
launcher packages both ABIs.

| Was | Now |
|---|---|
| `va_armv7.rewrite_va_args` applied to every Android ABI | armv7 only; AAPCS64 gets `tools/va_arm64.py` |
| renderer/SDL2/mGBA were armeabi-v7a only | each has an `arm64-v8a` configure under `build/` |
| `LOAD align: 0x1000` | `0x4000` on both cores and both companions |
| launcher: `abiFilters += "armeabi-v7a"` | `listOf("armeabi-v7a", "arm64-v8a")` |
| runtime verification | **still none** — see below |

**Variadic arguments** were the real defect, and worse than "wrong steps". The units are compiled
to x86-64 IR and lowered for the target, so each `va_arg` is System V's five-block sequence reading
a `gp_offset` as a pointer. AAPCS64 has no such arrangement: it keeps integer and floating-point
arguments in two independent streams whose save areas sit at **no fixed offset** from each other —
in `GSlogVPrintf` the backend put the FP area *before* the GP one, so no single `reg_save_area`
base addresses both. And because the module declared x86's 16-byte `va_list` while the backend
writes AArch64's 32 bytes, `va_start` overran the alloca by 12 bytes and the last store landed on
the saved frame pointer:

```
stp x8, x9, [x29, #-24]   ; va_list at x29-24, a 16-byte alloca
str w8,    [x29]          ; 24 bytes past its start — saved x29
```

`tools/befix.py` now declares the real `{ptr,ptr,ptr,i32,i32}`, `tools/va_arm64.py` turns each site
into a helper call, and `host/colo_va.c` implements the two streams (`gr_offs`/`gr_top`,
`vr_offs`/`vr_top`, shared stack cursor). Verified on disassembly: `colo_va_gp` tests `gr_offs`,
reads `gr_top + gr_offs` advancing by 8, and `colo_va_fp` does the same from `vr_top` advancing by
16.

**The armv7 core is provably untouched.** `-z,max-page-size=16384` moves segment layout, so the
whole-file hash changes, but `.text` is **byte-identical** to the shipping binary across all
5,432,428 bytes (`llvm-objcopy -j .text` on both, `cmp` finds 0 differences).

```bash
# arm64 core
COLO_ANDROID_ABI=arm64 python3 -I tools/link.py
# arm64 renderer + SDL2 + mGBA (once, or when their sources change)
cmake -S ext/sms_gx -B build/sms_gx_android_arm64 \
  -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 \
  -DCMAKE_BUILD_TYPE=RelWithDebInfo -DSMS_GX_VULKAN=OFF -DSMS_GX_METAL=OFF \
  -DSMS_GX_SDL2_BUNDLED=ON -DSDL2_DISABLE_INSTALL=ON && cmake --build build/sms_gx_android_arm64 -j8
cmake -S ext/gba_link -B build/gba_link_arm64 \
  -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 && cmake --build build/gba_link_arm64 -j8
```

**A stale-object trap, measured twice.** `ninja` does not track `COLO_ANDROID_ABI`, so switching
ABIs leaves the *other* ABI's objects in place and the link fails with `incompatible with
armelf_linux_eabi` (or `aarch64linux`). Clear every ABI-sensitive tree first:

```bash
rm -rf build/obj/game build/obj/hsd build/obj/musyx build/obj/port build/obj/rel build/obj/dolphin
rm -f build/host/*.o
```

**Still not verified: arm64 at runtime.** Everything above is compilation, linking and static
inspection. No arm64 build has been installed or run on a device. The Thor was off-network during
this work, so the honest status is *built and packaged, unproven*. The specific risks left are the
39-bit address space on Android (the 1 TiB `COLO_BASE` used by native Apple silicon cannot fit; the
Android base is 8 GiB for that reason) and any latently 32-bit assumption in the host layer.

The port builds its 1,627 units for `x86_64-linux-gnux32` — an **ILP32** ABI — because the game's
structures hold 32-bit pointers. arm64 Android is LP64, and the original claim was that the first
structural assertion kills the build:

```
build/mirror/src/game/gs_pokemon_summary.c:178:42: error:
  'SummaryPageEntry_size_check' declared as an array with a negative size
typedef char SummaryPageEntry_size_check[sizeof(SummaryPageEntry) == 0x4C ? 1 : -1];
```

That assertion does **not** fire in the current tree (measured above). The struct does hold a host
function pointer (`SummaryPageDrawFn drawPage`) and a `void* drawHandler`, which is why it was
expected to break — but `sSummaryPageEntries` is a host-defined table, so it stays internally
consistent.

The Thor reports `ro.product.cpu.abilist32 = armeabi-v7a,armeabi` and `abilist64 = arm64-v8a`, so it
runs either. armeabi-v7a remains the ABI everything was verified in, and 32-bit pointers make the
retail layouts match by construction; arm64-v8a exists so 64-bit-only devices can install at all.
That is a statement about packaging, not about runtime verification — see "Still not verified"
above.

Consequences, in order:

1. `tools/cflags.py` / `tools/cc_unit.py`'s Android branch must emit `armv7a-linux-androideabi26`
   instead of `aarch64-linux-android26` (the patches in `patches/android/` were written for arm64 and
   need that one-line re-aim).
2. `ext/sms_gx` and SDL2 must be built for `armeabi-v7a` too (Vulkan exists on 32-bit Android).
3. The APK ships `abiFilters += "armeabi-v7a"` only; the launcher's ELF check currently insists on
   AArch64 and must accept ARM 32-bit (e_machine 40, ELFCLASS32) instead.
4. If a future device drops 32-bit support, the fallback is the code/data split in
   `docs/ANDROID-LOADER.md`, which is far more work than re-aiming the target.

Measured progress before the stop: `[53/3264]` targets, i.e. the build system, mirror, symbols and
unit compilation all work; it is the ABI that is wrong, not the plumbing.

### After re-aiming to armv7: the game, the renderer and the GBA core all compile

With `COLO_TARGET=android COLO_ANDROID_ABI=armv7` and NDK r29:

| Stage | Result |
| --- | --- |
| Game units | **1,632 objects** (`build/game_objs.json`), 2,029 `.o` on disk |
| RELs | unpacked and compiled with the game |
| Renderer `ext/sms_gx` | **`[351/351] libsms_gx.a`** — Vulkan, glslang and SDL2 all for `armeabi-v7a` |
| GBA core `ext/gba_link` | **`libcolo_gba.a` + `libmgba.a`** for `armeabi-v7a` |
| Host layer | **stops**: `host/audio.c:14: 'SDL2/SDL.h' file not found`, compiled by the host `gcc` |

Two small fixes were needed on the way, both real:

- `tools/fix32s.py` retypes **x86-64** relocation entries and asserts ELF64; it must not run for an
  Android object (`cc_unit.py` now skips it for `COLO_TARGET=android`).
- mgba's `CMakeLists.txt:1175` adds one custom target per README, and two READMEs collide
  (`add_custom_target cannot create target "README"`). Configure with
  `-DMARKDOWN=MARKDOWN-NOTFOUND`; the option only renders docs.

### The link path exists now; the coroutine is the last compile wall

`link.py` gained an ANDROID branch (patch `0006`): NDK clang and llvm tools, PIC host objects, the
SDL2 include layout the port expects, and `-shared` producing `libsms_port.so` instead of a
fixed-address executable. It also skips two x86-only passes on Android — `fix32s.py` (x86-64
relocations) and `host/crash.c` (x86 register state) — and spells dolphin's `u32` as `unsigned int`
so it agrees with `host/colo.h` on ILP32.

The link now reaches the linker with **1,632 game objects, 3,335 data symbols and 7,980 fntab
entries**, and stops on the last real portability item:

```
host/gsthread.c:125:5: error: call to undeclared function 'swapcontext'
host/gsthread.c:100: error: makecontext(&co->uc, ... (uintptr_t)co >> 32)
```

Bionic has no `getcontext`/`makecontext`/`swapcontext`, and the coroutine switch the host-glue lane
wrote (`host/ctx_arm64.c`) is **aarch64-only** — armv7 needs its own `colo_ctx_swap`/`colo_ctx_make`
in ARM assembly. That is the next piece of work, and it is well-defined: the existing
`host/macos.c:108-213` arm64 version is the template, and the ARM AAPCS register set (r4-r11, sp, lr)
is smaller than aarch64's.

What remains is the link step.**

### The ARM32 coroutine is written; the link now stops in the symbol script

`host/ctx_armv7.c` (patch `0007`) is the AAPCS32 sibling of the arm64 switch: same contract, smaller
callee-saved set (r4-r11, sp, lr), a 40-byte frame laid out so the first switch returns into
`colo_ctx_start` with the function in r4 and its argument in r5. `gsthread.c` now picks
`ctx_armv7.h` on 32-bit Android. Both compile for `armv7a-linux-androideabi26` (exit 0, ELF 32-bit
ARM).

Three more link fixes went in with it:

- the renamed THP symbols are **local** in an ARM object, so `objcopy --globalize-symbol` is needed
  for Android, not just `--keep-global-symbol`;
- SDL2's Android backend needs `-lEGL -lGLESv3 -lGLESv1_CM -lOpenSLES`, which the link now passes;
- `COLO_ANDROID_EXE=1` links a fixed-address `ET_EXEC` with `--image-base=0x20000000` (lld rejects
  `-Ttext-segment`), versus the default `-shared` shape.

With those, the link walks through THP, EGL, GLES and OpenSL and stops in the generated symbol
script:

```
build/link/syms.ld:5177: error: symbol not found: sin
build/link/syms.ld:5187: error: symbol not found: sprintf
```

`syms.ld` pins libc functions by name to retail addresses; bionic does not present them to the
linker that way. That is the next item — either a bionic-aware symbol script or an import shim for
the handful of libc functions the game calls through absolute addresses.

**The precise reason, checked:** bionic's symbols are *versioned*.

```
$ llvm-nm -D --defined-only sysroot/usr/lib/arm-linux-androideabi/26/libm.so | grep sin
00003766 T sin@@LIBC
$ …/libc.so | grep sprintf
0000cfbe T sprintf@@LIBC
```

The script's call-site aliases (`sin__c1420 = sin;`) reference the unversioned name, which bionic
never defines — only `sin@@LIBC`. Passing `-Wl,--no-as-needed` does not help, because this is a
version-binding problem, not a library-ordering one.

**Where the aliases come from.** `syms_main.json` lists `sin` among the game's *functions* (an
import), and the script emits three call-site aliases to it (`sin__c1420 = sin;`) while never
defining `sin` itself — because on desktop libc supplies it. It is therefore a missing-definition
problem for the import names only, not for the game's own symbols: most of the 689 alias targets
that the script never defines are game functions that the objects do define.

**Progress since:** the undefined set is down from nine symbols to exactly this class. The crash
hooks and the game's panic wrapper now exist for Android (`host/android_crash.c`, patch `0008`),
`main` is bound to `SDL_main` (SDL renames it), and the THP rename is globalized by its original
name because llvm-objcopy applies `--globalize-symbol` before `--redefine-sym`. What is left is the
libc imports only — `sin`, `sprintf`, `memmove` and their neighbours.

**The set is exactly 11 names**, enumerated by intersecting the script's alias targets with the
objects' own symbols: `sin`, `cos`, `fmod`, `memmove`, `sprintf` (libc), `PSVECAdd`,
`PSVECDistance`, `PSVECDotProduct`, `PSVECScale`, `PSVECSubtract` (Dolphin SDK math declared in
`dolphin/mtx.h`, used by `host/mtx.c`) and `fn_800A1E54` (a game function from a source outside the
compiled set).

**But completing that link would not produce something Android can run.** The `COLO_ANDROID_EXE=1`
shape is an `ET_EXEC`; the exec probe already measured that an app cannot execute memory it maps,
and Android will not `execve` a file the app wrote. So the 11 symbols are *necessary* but not
*sufficient* for the default `.so` shape, which still needs the code/data split.

### The renderer's Android adaptations are committed

They had been sitting uncommitted in the port checkout, which meant the one state that links could not
be reproduced from the repository. Patch `0016` captures them: GLES 3 headless EGL contexts (Android
refuses `EGL_OPENGL_API`), local shims for entry points GLES 3 lacks, colour-logic-op/depth-clamp/
clip-distance state tracked but never sent, geometry-shader line overlays that draw nothing (marked
TODO, because GLES 3 has no geometry stage), unwinder-based backtraces (bionic has no `execinfo.h`),
and the hand-written context switch on 32-bit ARM.

`ext/SDL2` is an 81 MB vendor checkout and is ignored; `tools/fetch-sdl2.sh` and
`tools/gen_gles_typedefs.py` are kept so it can be rebuilt.

### The game renders: the title screen, on the Thor, from the port

Captured at 1920x1080 while the core ran at 60 fps (`frame presented: GXPC_FrameCount 14220`):

  docs/screenshots/thor/GAME-title-screen.png

Pokemon Colosseum's own title screen — the Pokemon Colosseum logo, Wes and Rui, Umbreon and
Espeon, PRESS START, and the 2004 copyright line — drawn by the native port, not an emulator.

Getting there took three fixes, each measured first:

1. `port_src/hsd_class_extra.c` re-included the whole class unit, so under
   `-Wl,--allow-multiple-definition` the linker had a second, assembly-era `hsdInitClassInfo` — an
   empty function. Renaming the ten colliding symbols left one definition.
2. Absolute data symbols were reached through the GOT, and the dynamic linker added the module base
   to them: `0x8036C638 + 0xb3a00000` truncates to `0x33D6C638`, the bogus address the game was
   handed. They now bind at link time (`PROVIDE_HIDDEN` in the generated script), so no relocation
   exists. Log: `12 registered, 0 failed`.
3. The Play button launched `GameActivity` — the Compose surface that *loads* the core but never
   runs it. It now launches `SdlGameActivity`, which is SDL's own activity and calls `SDL_main`.

Input is the open question: `adb shell input keyevent` does not move past PRESS START, and the
attract demo cycles on its own, so the pad path (SDL_GameController, `Odin Controller` detected) has
not been exercised by a real press yet.

### The second screen now carries the disc, and the app agrees with the core

Captured from the real panel (1240x1080, display 4, via the app's own PixelCopy):

  Pokemon Colosseum · GC6E01 · rev 0 · Disc image · 1.4 GB · READY
  tabs Art / Status / Saves / Log, an active Play button
  SETUP: Disc = Disc image · 1.4 GB, Native port = shipped-1acde18-50d55a8130

Two things had to happen for that. The launcher adopted `files/disc.iso` (the file the core boots),
and it derives the core's build id from the library that actually shipped — the APK delivers
`libsms_port.so` and no metadata beside it, so the panel had been reporting "Native port not
installed" while the core sat in nativeLibraryDir. The id is computed from the library's size and
timestamp, not invented.

### Measured on the real AYN Thor: the second display, and why it looked empty

`dumpsys display` on the device:

| id | name | native | override | density | flags |
| --- | --- | --- | --- | --- | --- |
| 0 | Built-in Screen | 1080x1920 | 1920x1080 | - | - |
| **4** | **Screen-2** | 1080x1240 | **1240x1080** | **369** | **FLAG_PRESENTATION**, FLAG_TRUSTED, FLAG_SECURE |

So the physical second panel is display **4**, it is presentation-capable, and it is about
538x468 dp — phone-sized, not tablet-sized. `screencap -d 4` returns a **zero-byte file** because
that display carries FLAG_SECURE, which is exactly why the app's own PixelCopy capture exists.

Captured through that hook (1240x1080), the panel showed: a generic disc glyph, "No disc image",
"NO DISC", tabs Status/Saves/Log, a "Choose disc image" button, and a SETUP card reading
Disc: None / Textures: Not installed / Native port: Not installed / Saves: None yet. That is the
before picture for the panel work.

The cause of the empty state was not the panel: the launcher only knew discs picked through SAF,
while the native core boots `files/disc.iso`. `DiscReader.describeFile()` plus adoption of that
path in `refresh()` make the app see the disc it is actually booting.

### The core loads on the Thor

Measured, on the device, in the app's own process:

```
Starting 1 tests on AYN Thor - 13
Finished 1 tests on AYN Thor - 13
BUILD SUCCESSFUL

TEST-AYN Thor - 13-_app-.xml:  tests="1" failures="0" errors="0"
  testcase name="theGameSharedObjectLoadsOnThisDevice"
```

`System.loadLibrary("sms_port")` returns, `/proc/self/maps` shows the object mapped, and its code is
mapped `r-xp` — the thing an app cannot do for itself. Five things had to be true, four of them
found by failing:

| Requirement | Evidence it was needed |
| --- | --- |
| `-fPIC` on the game units | `R_ARM_ABS32` relocations a PIE cannot carry |
| `dso_local` stripped from the IR | `R_ARM_REL32` against an absolutely-pinned address |
| `-static-libstdc++` | `dlopen failed: library "libc++_shared.so" not found` |
| **GLES3 renderer, not Vulkan** | glslang's static initialiser faulted in `call_constructors` |
| SDL's Java classes in the APK | `JNI FindClass … ClassNotFoundException` in `JNI_OnLoad` |

The core is 27 MB, `ELF32 DYN ARM`, no text relocations, and needs only system libraries.

It still does not **run**: nothing calls into it yet, the GLES3 shaders are the port's unported ones
(`ext/sms_gx/ANDROID-GLES3.md`), and MEM1 is not mapped. Loading is the milestone, not booting.

### The core links as a loadable shared object, and dies in glslang's static initialiser

Two more changes, each measured on one unit before a full rebuild:

* **`-fPIC` at the lowering stage.** A `-fno-pic` unit references data with `R_ARM_ABS32`, which a
  PIE cannot carry. With `-fPIC` the same unit emits `R_ARM_GOT_PREL` / `R_ARM_CALL` / `R_ARM_PREL31`.
* **strip `dso_local` from the rewritten IR.** befix marks the game's symbols local, so clang lowers
  them to PC-relative `R_ARM_REL32` against an absolutely-pinned address — unresolvable in a PIE.
  Without the marker the access goes through the GOT, which the linker fills with the pinned value.

Result, verified:

```
build/libsms_port.so   ELF32  Type: DYN (Shared object file)  Machine: ARM   50 MB
0 TEXTREL   13,719 exported functions   3,335 ABS symbols
NEEDED: libEGL libGLESv3 libGLESv1_CM libOpenSLES liblog libandroid libdl libm libc
```

`-static-libstdc++` is required: the first packaged attempt died in `dlopen` with
`library "libc++_shared.so" not found`, because Android ships no shared libc++.

Packaged into the APK (`jniLibs/armeabi-v7a`) and run on the **AYN Thor**, the library loads and then
crashes inside a **global constructor**:

```
Fatal signal 11 (SIGSEGV), code 1 (SEGV_MAPERR), fault addr 0x2
#00 pc 00734cb4  …/lib/armeabi-v7a/libsms_port.so
#01 pc 0003010f  linker  soinfo::call_constructors()
#02 pc 000206a7  linker  do_dlopen()
```

`ndk-stack` names frame #00 as `_GLOBAL__sub_I_…` at 0x734cb4, and symbol boundaries put it between
`_GLOBAL__sub_I_Scan.cpp` (0x73499c) and `glslang::TInfoSinkBase::append` (0x7351d4) — so it is
**glslang 15.0.0's** initialiser for two namespace-scope containers:

```cpp
glslang/MachineIndependent/Scan.cpp:325  const std::unordered_map<const char*, int, str_hash, str_eq> KeywordMap {
glslang/MachineIndependent/Scan.cpp:756  const std::unordered_set<const char*, str_hash, str_eq> ReservedSet {
```

Registers from the tombstone: `Cause: null pointer dereference`, `fault addr 0x00000002`,
`r0 0x1bb r1 0x2 r2 0x60 r3 e7b00194 pc b4257cb4` — a read at offset 2 of a null pointer, inside the
constructor.

Checked and excluded: the hand-written `memmove`/`sprintf` in `host/android_imports.c` are correct
(the `memmove` handles overlap in both directions), and `-Wl,--allow-multiple-definition` was not in
play for this build. What remains is the C++ runtime environment these constructors run in, which needs a debugger
(`lldb-server`) rather than more inference.

**The link recipe is exonerated.** A one-file C++ shared object with nothing but a namespace-scope
`std::unordered_map` (`tools/probes/ctortest.cpp`), built with the same `-shared -fPIC
-static-libstdc++`, the same triple and the same API level, **loads cleanly on the Thor**
(`CtorProbeTest`, `BUILD SUCCESSFUL`). So the crash is not caused by how the core is linked; it is
glslang, or the interaction between glslang's initialiser and the core's 3,335 absolutely-pinned
symbols.

Two things learned while measuring that, both worth keeping:

* a library packaged uncompressed in the APK is mapped from the APK itself, so `/proc/self/maps`
  does not carry its name — a name-based assertion failed while the load had actually worked;
* `PSVEC*` was defined twice (`mtx.c` and the Android import shim); that copy is gone, and so is a
  stub for `fn_800A1E54` that was never needed — `host/sdk.c` defines it.
* `--allow-multiple-definition` was on the shared link and I twice claimed it had been removed. It
  had not: my first edit matched the `COLO_ANDROID_EXE` branch instead. Removing it from the shared
  branch revealed four genuine duplicates, and my first account of them was wrong again: they are
  **inside the game object set**, not between libraries.

  | symbol | defined by |
  | --- | --- |
  | `GStextureGetGXformat` | `gs_texture_getters_exact_800EF3E0.o`, `gs_texture_candidate_800EF5FC.o`, `gs_texture_exact_800EFD14.o` |
  | `fn_80012858` | `gs_range_candidate_80012858.o`, `gs_range_80011EA4.o` |
  | `fn_800D6A80` | `gs_gfx_exact_800D6A00.o`, `gs_gfx_candidate_800D67BC.o` |
  | `colo_GSlogWrite` | `gs_log.o`, `host/sdk.c.o` |

  The decomp's split step emits overlapping units for functions whose boundaries it is unsure about.
  Dropping the 204 `*_candidate_*` objects does not settle it — it merely uncovers `pokemonGetSex`,
  `pokemonCheckRare`, `sinf` and `cosf` — so which body should win is a per-symbol decision that has
  not been made. The flag stays, with the definers named in `tools/link.py`.
  **A mis-bound symbol remains a suspect for the glslang crash**, since nothing inside that
  dependency plausibly reaches a null pointer at offset 2.

An attempt to isolate it by loading the renderer alone (`libsms_gx.a` + SDL2 as its own `.so`) did
not converge: each missing symbol revealed another dependency — `port_cheat_*` globals, `sms_msl_*`
math shims, `DCFlushRange`, and finally `salAiGetDest`, which host code calls into the game for. The
partial link cannot be closed without stubbing the other half, so it does not isolate anything. The
probe and its `.so` were removed rather than left as a broken artifact; the conclusion is that the
crash must be diagnosed live, in the real core. Removing
`-Wl,--allow-multiple-definition` (which had been added to get the link through, and was not needed)
changed neither the frame nor the outcome, so this is not a mis-binding.

So: the object is accepted, mapped, and its constructors run — and one of them, before `main()` and
before MEM1 exists, dereferences something invalid. That is where the port stands.

### The segments split_image extracts are the host's; the game's data is MEM1

`tools/split_image.py` extracts the writable half of the linked image — 2 segments, 7,225,554 bytes,
at 0x2080_7c00 and 0x2082_6a68. The script separately pins game symbols at retail addresses
(`lbl_8047A470 = 0x8047A470`), which are **not** inside those segments.

That is not a layout bug, which is what I first wrote. `host/main.c:147-155` explains it:

```c
/* MEM1: one section seen at the cached (0x80000000) and uncached (0xC0000000) addresses and at
 * its physical addresses from 64 KiB ... */
MapViewOfFileEx(h, ..., 0x02000000, G(MEM1_BASE));        /* 0x80000000 */
MapViewOfFileEx(h, ..., 0x02000000, G(0xC0000000));
MapViewOfFileEx(h, ..., 0x02000000 - 0x10000, G(0x00010000));
```

The game's globals live in MEM1, which the host maps at three fixed addresses; the image's own
segments are the host's data. So there is no 1.6 GB discrepancy to fix — there is a **32 MiB region
the host must map at 0x80000000, 0xC0000000 and 0x00010000**, all read/write, on Android as on
Windows.

And the exec probe already measured that fixed read/write mappings are permitted (`0x400000000` and
`0x10000000000` both accepted, write and read back). So the loader's job on Android is:
PIE code image + those three fixed MEM1 views + copy the game's data in. Nothing about that is
unknown any more.

### The image links, and Android refuses to run it — for a different reason

The eleven missing symbols are supplied now (`host/android_imports.c`, patch `0009`): the five libc
names the script aliases but never defines (resolved through `dlopen` so they cannot recurse), the
five Dolphin `PSVEC*` routines the SDK ships as PowerPC assembly, and a logging stub for
`fn_800A1E54`, whose source is outside the compiled set.

Result — **and the type matters, because it is not a shared object**:

```
build/libsms_port.so: 45,606,416 bytes
ELF 32-bit LSB executable, ARM, EABI5 — Type: EXEC   (not DYN)
exports: SDL_main, main, JNI_OnLoad
NEEDED: libEGL, libGLESv3, libGLESv1_CM, libOpenSLES, liblog, libandroid, libdl, libm
```

That file is the fixed-address `ET_EXEC` shape; it links, but it is not loadable as a library. The
default `-shared` shape, run with `COLO_ANDROID_EXE` unset, **fails** — 20 relocations:

```
ld.lld: error: relocation R_ARM_ABS32 cannot be used against local symbol; recompile with -fPIC   (×7)
ld.lld: error: relocation R_ARM_ABS32 cannot be used against symbol 'lbl_8047BAC0'   (and others)
```

So "the game links" is true only of the shape Android refuses to run, and the shape Android would
load does not link. That is the split, stated as a linker error.

Pushed to the Thor and started in the app's context, it prints:

```
"./files/colo": error: Android 5.0 and later only support position-independent executables (-fPIE).
```

So the exec question is answered in two halves: **an app may exec a binary it owns** (tested,
`untrusted_app`), **but only a PIE one**. A fixed-address `ET_EXEC` cannot start at all, which
closes the single-image route for a different reason than the W^X verdict — not because exec is
forbidden, but because non-PIE is.

Three measurements now pin the design:

| Measurement | Result |
| --- | --- |
| `mprotect(RX)` on app-mapped memory | refused (`EACCES`), all three routes |
| `execve` of an app-owned binary | allowed, `untrusted_app`, exit 0 |
| `execve` of a **non-PIE** app-owned binary | **refused** — Android requires PIE |

Therefore the game's code must be position-independent (a `.so`, or a PIE executable) and the
fixed-address part can only be **data**, mapped read/write by a loader — which the first probe
showed is allowed. That is the code/data split in `docs/ANDROID-LOADER.md`, and it is now required
by measurement rather than by inference.

### Measured on the Thor: an app *can* exec its own binary

`ExecProbeTest` (`app/src/androidTest`) writes a static ARM ELF into `filesDir`, chmods it, runs it
through `ProcessBuilder` and asserts its output. On the device:

```
Starting 1 tests on AYN Thor - 13
Finished 1 tests on AYN Thor - 13      exit 0
```

It runs in the app's own process, so the SELinux domain is `untrusted_app` — the real one. (An
earlier `adb shell run-as` experiment also printed the line, but that context is `u:r:runas_app:s0`,
which is more permissive, so it was not evidence.)

**What this changes:** the game's fixed-address `ET_EXEC` *can* be started — as a child process,
from a file the app wrote. The code/data split is therefore not required in order to **run** the
game. It is still required to **show** it: a child process has no Activity, and SDL2's Android
backend needs one for its window and surface. So the open question moved from execution to
presentation.

**Therefore the next step is not another symbol:** it is the two probes `docs/ANDROID-LOADER.md`
already specifies — `execve` an `ET_EXEC` installed in `lib/armeabi-v7a/`, and `dlopen` a `.so` whose
`p_vaddr` is `0x20000000`. If either is permitted, the single-image route survives and those 11
symbols are the last item. If neither is, the split is mandatory and this link work becomes the
scaffolding it should be.

Two narrow fixes, either of which unblocks it: teach the generator to emit a version-aware alias
(`sin@LIBC`), or add a small `host/android_libc.c` with unversioned forwarders (`double sin(double)`)
that the aliases can bind to. Roughly 20 functions are involved, all visible in the script's
`__cNNNN` lines. `tools/link.py` has no Android branch: it compiles the host layer
with the desktop `gcc` (hence the missing SDL2 include) and links a fixed-address executable with
`-no-pie -Ttext-segment`. Android needs the host objects compiled by NDK clang with the SDL2 include
path, and a shared library (`-shared`, PIC) — and per `docs/ANDROID-LOADER.md` the fixed-address image
has to become a real `.so` plus a data blob, which is the larger piece of work that document scopes.

## 2026-11-09 — seven lanes, and what the loader really costs

Merged into `master`: disc staging (247 tests at the time), native-core install (265), touch pad
(299). Independent audit: `docs/AUDIT.md`. Loader design: `docs/ANDROID-LOADER.md`.

| Check | Command | Result |
| --- | --- | --- |
| Launcher after three merges | `./gradlew :app:testDebugUnitTest :app:assembleDebug` | **299 tests, 0 failures**, BUILD SUCCESSFUL |
| Touch pad on device | `connectedDebugAndroidTest` (TouchPadOverlayTest) | 4 tests on `colo34(AVD)` finished, screenshot `docs/screenshots/thor/TOUCH-PAD.png` 1920×1080 |
| Host glue compiles for Android | NDK r29 `aarch64-linux-android26-clang -c` on `ctx_arm64.c`, `gsthread.c`, `main.c`, `android_main.c` | **exit 0 each**, and exit 0 each on the Linux host target too |
| Loader skeleton | NDK r29, `-c` and `-shared` | **exit 0 both**, never executed |

**The loader is not a `-fPIC` away.** Measured: the objects the port produces today cannot be linked
`-shared` at all — `ld.lld` refuses `R_AARCH64_ADR_PREL_PG_HI21` against `g_retail` because
`syms_elf.ld` pins every game data symbol to an absolute address. `-fPIC` changes nothing (the
relocation lists are byte-identical) because `befix.py` marks every game symbol `dso_local`;
`-mcmodel=large` is refused too. Two routes do link: strip `dso_local` + `-fPIC`, or fold every game
address into an i64 immediate. Both touch how all 1,627 units are compiled, and both need window
addresses for decomp-owned data (string literals, statics, fixup tables) — estimate **4-6 weeks**.

**Next, before any of that:** two probes the W^X run did not cover — `execve` an `ET_EXEC` placed in
`lib/arm64-v8a`, and `dlopen` a `.so` whose `p_vaddr` is `0x20000000`. If either is allowed, the
single-image loader survives and this redesign is unnecessary. That is ~30 minutes with the existing
`tools/android-exec-probe` harness, and it is the cheapest decision available.

## 2026-11-09 — playable hand-off, live layout toggle, disc art

| Check | Command | Result |
| --- | --- | --- |
| Hand-off (intent + URI grant + third-party read) | `./tools/handoff-check.sh` — **script and claim retired**: the launcher no longer sends an `ACTION_VIEW` intent, so the check exits 3. The emulator hand-off it proved was replaced by the native core in `feat/native-core`; the evidence above belongs to the removed design. |
| Live layout toggle | `adb shell input keyevent 141` (F11) at 1920×1080 | app log: `Single pane (NARROW) — from F11.` then `Wide layout (WIDE) — from F11.`; screenshots in `docs/screenshots/wide/` |
| Unit tests after the wave | `./gradlew :app:testDebugUnitTest` | 206 tests, 0 failures |

Two defects fixed that had made the launcher unplayable on a device that *did* have an emulator:

- Discovery probed with a scheme-less `ACTION_VIEW` intent, so any emulator whose filter names a
  scheme (Dolphin's forks do) was invisible — the Play screen always said "No GameCube emulator is
  installed". It now probes with a `content://` URI and the octet-stream type.
- `<queries>` declared the same scheme-less shape, so package visibility hid third-party handlers
  as well.

Also in this wave: `AUTO` layout is single-pane whenever a companion panel is live (research D2), the
panel shows the newest save's trainer line, and the disc's banner/palette/sprites are extracted into
`filesDir/art` for the panel's backdrop and sprite strip.

## Orientation: both screens pinned landscape

The launcher and the game were rendering portrait on the Thor — display 0 reported 1080x1920 at
rotation 2, so the 4:3 title screen was letterboxed down the middle of the panel.

Cause: nothing asked for landscape. The manifest had no `screenOrientation`, and SDL's
`setOrientationBis` requests `FULL_USER` when it has no orientation hint, which defers to the
device's rotation lock. A manifest entry alone is not enough because SDL calls
`setRequestedOrientation()` after the activity exists and wins.

Fix, both halves:
- `screenOrientation="sensorLandscape"` on `MainActivity`, `SdlGameActivity` and `GameActivity`
  (the pre-launch value, and what the launcher UI uses).
- `SdlGameActivity.setOrientationBis` overridden to pin `SCREEN_ORIENTATION_SENSOR_LANDSCAPE`;
  `SDLActivity` documents that method as overridable, so this is the intended seam.

Verified on the Thor: display 0 override `real 1920x1080, app 1920x1865`, Screen-2
`real 1240x1080, app 1240x1185`, both landscape; game screenshot 1920x1080 with the title screen
filling the frame and no pillarboxing; launcher screenshot 1920x1080 with the rail on the left and
upright text.
