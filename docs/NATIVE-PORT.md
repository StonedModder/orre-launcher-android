# The game is a native port, not an emulated disc

> **Status at 0.0.1:** the shipped ABI is **`armeabi-v7a`**. The arm64 notes further down were the
> earlier plan and are not the path that shipped; the decomp's structures are ILP32 and its own
> layout asserts break under arm64, so 32-bit is a requirement, not a preference. See
> `docs/PROGRESS.md` for the verified 0.0.1 state.

This file corrects an earlier version of this repository, which described the Play button as handing
the disc to a GameCube emulator. That was wrong. The upstream launcher
([`chasem-dev/colosseum-launcher`](https://github.com/chasem-dev/colosseum-launcher)) builds and runs
a **native program** compiled from the game's decompilation; no emulator is involved at any point.

The evidence, from the upstream launcher's own build script (`scripts/build-colosseum.sh`):

```sh
export COLO_PORT="$root" DECOMP="$root/deps/pkmn-colosseum" SMS_PORT="$root/deps/sms-pc-port"
if [ ! -f "$DECOMP/build.ninja" ]; then
    (cd "$DECOMP" && python3 configure.py > /dev/null)
fi
exec /bin/sh "$root/build.sh"
```

`configure.py` is a decompilation's build generator, and the port's README calls itself
"A native 64-bit x86-64 build … compiled from the pkmn-colosseum decompilation's C sources,
rendering through sms_gx".

## What that means for the Android app

| Job | Emulator model (wrong) | Native port model (what this app does) |
| --- | --- | --- |
| Validate the disc | Emulator's problem | The launcher reads the disc's own file system (`GC6E01`), checks the ID and revision, and decodes the banner. |
| Run the game | `ACTION_VIEW` to Dolphin | Start the port's own activity, which loads `libsms_port.so`. |
| Textures | Copy into the emulator's texture folder | Assemble the pack the port expects, in the launcher's own storage. |
| Saves | Emulator memory-card folder | Read and repair `.gci` memory-card saves, back them up, restore them. |
| Second screen | Nothing | A `Presentation` panel with the disc's art, the newest save's trainer line, one-tap backup, and the layout toggle. |

So the emulator discovery code is gone, and `Play` targets the native core. When the core is not
installed the launcher says exactly that — device ABI, the path it looked in, and what to install —
instead of telling the player to install a program the app does not use.

## Installing a core

Settings → **Native port** → **Install native core** opens the document picker for either a build's
`.zip` or the bare `libsms_port.so`. The picked file is copied into app storage and verified before
anything is kept:

1. A `.zip` must contain exactly one entry named `libsms_port.so` (any folder inside the archive);
   `port.json` beside it is optional.
2. The library's own ELF header is read: `0x7F 'E' 'L' 'F'`, `e_machine == 0xB7` (AArch64), 64-bit
   little-endian. A file is never trusted because of its name.
3. When `port.json` is present, `gameId` must be `GC6E01`, `abi` must name AArch64, and `buildId`
   becomes the core's identity. Without it, `sha256:<12 hex>` is used — still the file's own hash,
   never an invented version.

Verified cores live in `files/native-core/cores/<id>/` with a `port.json` and `active.json` naming
the one `Play` starts. Removing a core deletes its folder and, when it was active, the legacy flat
copy in `files/native-core/`, so discovery cannot fall back to a core the player removed. The loader
re-reads the ELF header immediately before `System.loadLibrary`, so a library replaced on disk after
install is refused with a sentence rather than an `UnsatisfiedLinkError` inside the port.

## Porting the port to Android

Verified on this machine (commands and outputs in `docs/PROGRESS.md`):

- The renderer `ext/sms_gx` **configures** for `arm64-v8a` with the NDK 26 toolchain and its EGL path
  (`-DSMS_GX_VULKAN=OFF`), with no source changes.
- Its first compile stop is one header: `src/gl_funcs.h:7` includes `GL/glcorearb.h`, which Android
  does not have. The file is a 224-line X-macro of 77 GL entry points, so an Android branch needs
  `<GLES3/gl3.h>` plus the `PFNGL*PROC` typedefs and a shim for each desktop-only call.
- The game sources build through `tools/cflags.py`, `tools/cc_unit.py` and `tools/link.py`. Those
  already carry a second target (`arm64-apple-macos11.0-elf`) selected by `ARM64`, which is the
  pattern an Android target follows — same three files, an `aarch64-linux-android` triple, the NDK
  sysroot instead of `-nostdinc`, and `host/android.c` as the sibling of `host/macos.c` and
  `host/win32.c`. **The toolchain must be clang 19 or newer**, and that is checked by the port itself
  (`tools/cflags.py`), so NDK r28+ is required: NDK r26 ships clang 17.0.2 and stops with
  `error: clang 19 or newer is needed`.

### Work order

0. **Run `tools/android-exec-probe` on the device first.** It answers the one question that decides
   the whole design: whether an Android app may execute memory it mapped itself. On Android 14
   (`targetSdk 34`) the answer is no — `memfd`, an app-data file, and a second mapping of a
   linker-loaded `.so` were all refused with `EACCES` — while fixed `mmap(RW)` for *data* was
   accepted, even at the port's 1 TiB base. So code must ship as a real library and data may keep
   its retail addresses.

1. `ext/sms_gx` compiles for arm64-Android (GLES3 typedefs, desktop-only call shims). **Done, with
   limits** — see `docs/ANDROID-GLES3-LIMITS.md`: it compiles, but 19 GLSL sources are still
   `#version 330`, GX line drawing has no GLES3 geometry stage (so lines draw nothing), and logic
   ops, point size and LOD bias are lost. Treat it as a fallback, not the path.
2. **Vulkan** is the path a first frame comes from, and it now builds for `arm64-v8a` too
   (`docs/PROGRESS.md`): the backend emulates the GL entry points, so it needed the same compat
   header, which also supplies the two desktop-only constants its sampler translation passes around.
3. Shaders: the renderer's GLSL is `#version 330`; GLES3 needs `#version 300 es` and precision
   qualifiers — 19 sources, listed with file:line in `docs/ANDROID-GLES3-LIMITS.md`. This is a
   rendering-correctness job, not a mechanical one, and **Vulkan's SPIR-V path sidesteps it**.
4. `host/android.c` — the OS glue, modelled on `host/macos.c`: asset paths from the app's internal
   storage, `ANativeWindow` hand-off, audio device, and the disc-in-the-APK question.
5. `tools/` gains an `android` target: NDK triple, sysroot, `-static-libstdc++`, and a
   `libsms_port.so` link.
6. A JNI entry (`android_main`) that runs the port's loop on its own thread, which the launcher's
   `GameActivity` starts.
7. Input: the port reads SDL controllers on desktop and GameCube adapters through `host/gc_adapter.cpp`;
   Android needs both a gamepad path and a touch overlay that synthesises the same pad state.
8. Second screen: the launcher's panel stays the composite surface while the game renders on display 0;
   wide-screen stays a runtime toggle.

Nothing in the list is speculative: each item names the file that already exists on the desktop side
it has to match.

### Coroutines: reuse the Apple arm64 code, do not use ucontext

`host/gsthread.c:19-27` picks `ucontext` for everything that is not Windows or macOS, and bionic has
no `getcontext`/`makecontext`/`swapcontext` at all (NDK 29's `sys/ucontext.h` declares the struct for
signal handlers and nothing else). The replacement is already written: `host/macos.c:108-213` holds an
arm64 `colo_ctx_swap` / `colo_ctx_make` / `call_on` / `colo_run_on_stack` path guarded by
`#ifdef __aarch64__`, and Android arm64 defines the same macro.

So the change is small but not free: widen `COLO_CTX` in `gsthread.c` to `__ANDROID__`, then give
Android that arm64 block — best by extracting it from `macos.c` into a shared `host/ctx_arm64.c`,
since the rest of `macos.c` is macOS-only. Extracting means touching the build's source lists
(`tools/gen_build.py`/`units.py`), which is why it is written down here rather than guessed at:
without the decomp build, a new translation unit cannot be proved to be picked up, and an unverified
new file is worse than a documented gap.

## What the launcher must hand the port

`host/dvd.c` opens the game with `fopen(path, "rb")`, and `host/bundle.c` can instead read the game's
files from a `COLOPAK1` trailer appended to the executable. A `content://` URI is neither, so the
launcher's job on Android is to make a **real path** the port can open:

1. The player picks their disc with the system picker (SAF).
2. The launcher copies it into app storage once, verifying the GameCube magic, the `GC6E01` id and
   the revision on the way through (it already parses the disc's file system for the Pokédex).
3. `Play` starts the port with that path.

That is also why the disc handling in this app is not emulator plumbing: on the desktop launcher the
same reader validates the disc before a build, and here it validates and stages before a run.

### The build needs the disc too

The decompilation's `orig/GC6E01/` ships empty (only `.gitkeep`) — `main.dol` is extracted from a
retail disc. So a from-source Android build needs the player's own disc at build time as well as at
run time, on a machine with the build tools. The app must say that plainly rather than implying a
build can happen on the phone.
