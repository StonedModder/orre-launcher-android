# 01 — The build system, as built

The Android core (`libsms_port.so`) is built by the **desktop port's own build system**, not by a
separate Android build. `tools/cflags.py`, `tools/cc_unit.py`, `tools/befix.py`, `tools/gen_build.py`
and `tools/link.py` gained an `ANDROID` branch; `ext/sms_gx` gained an `if(ANDROID)` CMake block; the
rest of the pipeline is the desktop one. That is the whole design, and it is why this document can
mostly point at existing desktop stages and say "and here is where Android enters".

Anchors are `path:line` in `/var/home/ps5/workspace/port` (the port tree) and in
`patches/android/NNNN-*.patch` (the build-system port, `line` = the line in the patch file, which is
what a reader can actually open). Decomp anchors are in `/var/home/ps5/workspace/pkmn-colosseum` at
`c2684d5`.

**Read this first:** the patch set is *not* a complete record of the working build. Two changes the
build cannot do without — `-fPIC` at the lowering stage and `dso_local` stripping in `befix.py` — are
described in `docs/PROGRESS.md:416-421` as applied, but appear in **no** patch in
`patches/android/`. Section 7 lists every such gap. Everything else below is anchored to code that
exists.

---

## 1. The command sequence, stage by stage

### 1.1 The command, as run

From `docs/HANDOFF.md:36-46`:

```
NDK=/home/deck/android/sdk/ndk/29.0.14206865
TC=$NDK/toolchains/llvm/prebuilt/linux-x86_64
export DECOMP=/home/deck/workspace/pkmn-decomp COLO_TARGET=android COLO_ANDROID_ABI=armv7 \
  COLO_ANDROID_TC=$TC COLO_SMS_GX_LIB=/tmp/sms_gx_perf/libsms_gx.a \
  COLO_SDL_INC=$PWD/build/android-include COLO_CLANG=$TC/bin/clang \
  COLO_CLANG_INC=$TC/lib/clang/21/include COLO_ANDROID_SYSROOT=$TC/sysroot COLO_ANDROID_API=26 JOBS=6
ninja -C build && python3 tools/link.py      # -> build/libsms_port.so
```

with the standing warning at `docs/HANDOFF.md:36`: **never set `COLO_ANDROID_EXE`** — it now raises
(`patches/android/0014-duplicates-honest.patch:84-85`) rather than producing an `ET_EXEC` under a
`.so` name.

Note what is *not* in that command: `build.sh`. `build.sh` sources `tools/env.sh`
(`build.sh:15`), and `env.sh` has no Android branch — its `case "$(uname -s)"` only knows
`MINGW*`/`Darwin` (`tools/env.sh:4-5`) and its `COLO_CLANG` defaults are Windows/macOS only
(`tools/env.sh:21-32`, `38-48`). On an Android build the whole environment is supplied by hand, and
`ninja -C build` + `tools/link.py` are driven directly. The stages `build.sh` would have run —
`cflags.py`, `symbols.py`, `rels.py`, `units.py`, `decomp_patch.py apply`, `gen_build.py`
(`build.sh:18-28`) — must already have been run once with the same environment, because `ninja -C
build` only consumes `build/build.ninja` and the JSON it names.

### 1.2 Environment variables and where each one is read

| Variable | Read at | Effect |
| --- | --- | --- |
| `COLO_TARGET=android` | `tools/cflags.py:21-23`; `tools/link.py:30`; `tools/colo_base.py:39` | selects the `ANDROID` branch in all three; `ARM64` becomes `(ANDROID and ABI==arm64) or …` (`patches/android/0006:104`) |
| `COLO_ANDROID_ABI=armv7` | `tools/cflags.py` via `patches/android/0006:103`; `tools/link.py` via `0006:156` | picks the triple; default `armv7` |
| `COLO_ANDROID_TRIPLE` (derived) | `patches/android/0006:105` | `armv7a-linux-androideabi` or `aarch64-linux-android` |
| `COLO_ANDROID_TC` | `patches/android/0006:151-154` | the NDK `toolchains/llvm/prebuilt/<host>` dir; **required**, `SystemExit` if unset |
| `COLO_ANDROID_SYSROOT` | `patches/android/0001:68-71`, `0006:110-112` | **required**; `SystemExit` if unset. Becomes `--sysroot=` in the game flags |
| `COLO_ANDROID_API=26` | `tools/cc_unit.py:72-75` (via `0006:72-75`); `patches/android/0006:155-157` | appended to the triple in both LOWER/ASSEMBLE and the link's `TRIPLE` |
| `COLO_CLANG` | `tools/cflags.py:20` → `CLANG`, used by `cc_unit.py:59,64,116` | the IR and assembly compiler |
| `COLO_CLANG_INC` | `tools/cflags.py:42-50` → `CLANG_INC` | `-isystem` for clang's own headers (`cflags.py:61`) |
| `COLO_SMS_GX_LIB` | `patches/android/0013-gles3-link.patch:32-33` | replaces `build/sms_gx/libsms_gx.a` in `GX_LIBS` **and** turns glslang off |
| `COLO_SDL_INC` | `tools/link.py:88` | the `-I` for `SDL2/SDL.h` on the host objects |
| `DECOMP` | `tools/decomp_patch.py:21`; `tools/units.py:14` | the decomp checkout the mirror is cut from |
| `JOBS` | `build.sh:17` (`nproc`) | `ninja -j` |

`COLO_PORT` / `COLO_MIRROR` keep their desktop meaning (`tools/cflags.py:18-19`): `P` is the port
checkout, `M` is `build/mirror`, and the mirror is what clang compiles.

### 1.3 Stage by stage

**Stage 0 — mirror.** `python3 tools/decomp_patch.py apply` (`tools/decomp_patch.py:133-146`). Copies
the decomp's `src/`+`include/` (`:55-60`), copies the decomp's generated `build/<ID>/include` to
`geninclude` (`:96-97`), applies `patches/pkmn-colosseum-port.patch` then `patches/series/*.patch` in
numeric order (`:42-49`, `:105-113`) with `patch -p1 -s -F0 --binary` (`:108`). A stamp
(`:52`, `:135`) makes it a no-op when nothing changed, and `move_changes` (`:116-130`) keeps
unchanged files' timestamps so ninja does not rebuild the world. **This stage is target-agnostic** —
the same mirror feeds every target — which is why the patches in `patches/series/` do not have to
know about Android.

**Stage 1 — symbols.** `python3 tools/symbols.py <decomp>/config/GC6E01 build/syms_main.json`
(`build.sh:23`; parser at `tools/symbols.py:12-17`). Emits `{data, funcs, locals, ranges}`
(`:40`). `locals` is keyed by unit path below `src/` and is what `befix.py` uses to give a unit's
file-local statics their retail addresses (`tools/befix.py:40`).

**Stage 2 — unit list and ninja file.** `tools/units.py:51-61` reads `manifest.json` and keeps every
`.c`/`.cpp` except `src/game/data/`, `src/trk/`, `src/crt*` and the SDK except THP. `tools/gen_build.py`
then writes `build/build.ninja`: two rules (`ir`, `obj`, `:41-43`), one `build` edge per unit
(`:45-66`), plus `port_src/*.c` (`:69-79`) and a `phony game` aggregate (`:80`). Link order follows the
decomp's own object order (`:11-16`) so the first definition of a duplicated symbol wins — which is
exactly the behaviour section 5.3 has to live with.

**Stage 3 — per unit: IR.** `ninja` runs `cc_unit.py ir <src> <out>.be.ll <unit> <srcpath> <syms>`
(`tools/gen_build.py:41`). See section 2.

**Stage 4 — per unit: object.** `cc_unit.py obj <in>.be.ll <out>.o` (`tools/gen_build.py:43`).

**Stage 5 — `check_calls.py`.** `build.sh:31`. Reads every `.be.ll` in link order
(`tools/check_calls.py:56-69`) and fails the build on an argument-count, float-class, argument-order,
void-value, narrowing, widening or variadic mismatch (`:144-174`). On Android this matters more than on
x86: the checks are written against **System V** register classes, and armv7 AAPCS is close enough
that the same rules apply (integer and float in separate registers), so no Android-specific exception
exists — but the `variadic` rule (`:163-165`) keys off `tools/befix.py`'s `VARIADIC` table
(`befix.py:1013-1021`) which is the **arm64** table. On armv7 the game is compiled with the x32 IR
path (no `--arm64`), so `check_calls.py` sees unmodified x32 IR and behaves exactly as on Linux.

**Stage 6 — renderer.** `cmake -G Ninja -S ext/sms_gx -B build/sms_gx` with the NDK toolchain file and
`-DANDROID_ABI=armeabi-v7a -DANDROID_PLATFORM=android-26` (`docs/ANDROID-GLES3-LIMITS.md:10-15` for the
arm64 form; the armv7 form is the same with the ABI changed). `[351/351] libsms_gx.a`
(`docs/PROGRESS.md:209`). SDL2 is built as a static subproject inside that configure
(`patches/android/0005-sms-gx-sdl2-android.patch`, CMake hunk) — see section 4.

**Stage 7 — GBA core.** `cmake -G Ninja -S ext/gba_link -B build/gba_link` → `libcolo_gba.a` +
`libmgba.a` (`docs/PROGRESS.md:210`). One extra flag is required: `-DMARKDOWN=MARKDOWN-NOTFOUND`
(`docs/PROGRESS.md:216-217`) because mGBA's `CMakeLists.txt:1175` creates one custom target per README
and two READMEs collide (`add_custom_target cannot create target "README"`).

**Stage 8 — link.** `python3 tools/link.py` (`build.sh:41`). See section 5.

---

## 2. The per-unit pipeline, and every place a target enters

### 2.1 The two-step compile

`tools/cc_unit.py` is deliberately two commands so that a change to `befix.py` only re-runs the backend
for units whose rewritten IR actually changed (module docstring, `tools/cc_unit.py:1-9`; the
`install()` restat trick at `:96-102`).

**Step A — C to LLVM IR (target: x32, always).**

`tools/cc_unit.py:71-116`:

* `flags = list(GAME_CFLAGS)` (`:75`), plus `-x c++ -std=gnu++11` for `.cpp` and minus
  `-fgnu89-inline` (`:77-79`).
* `rel = os.path.relpath(src, M)` (`:81`) — the IR names no build folder.
* `cmd = CLANG + flags + extra + uflags + ['-MD', …]` (`:82`).
* `run(cmd + ['-S', '-emit-llvm', rel, '-o', b + '.ll'], cwd=M)` (`:116`).

The triple is inside `GAME_CFLAGS` and is **`--target=x86_64-linux-gnux32`** on every target
(`tools/cflags.py:61`). That is not an accident of history: x32 is ILP32, and the game's structures hold
32-bit pointers. The IR is therefore *always* 32-bit-pointer IR, whatever the host. **On Android the
patch deliberately keeps it** — `patches/android/0006-android-armv7-link.patch:116-120`:

```
+    # The IR stage keeps the x32 triple: befix rewrites that IR and the lowering stage emits the
+    # target's assembly (see cc_unit.py), exactly as the Apple arm64 path does. Only the sysroot and
+    # the platform defines change here, so 32-bit pointer layout is preserved into the IR.
+    GAME_CFLAGS = [f for f in GAME_CFLAGS if f not in ('-nostdinc',)]
+    GAME_CFLAGS += ['--sysroot=' + _sysroot, '-D__ANDROID__=1', '-DCOLO_ANDROID=1']
```

So `--target=x86_64-linux-gnux32` stays in the flag list, and only three things change: `-nostdinc` is
dropped (bionic's headers are used instead of clang's freestanding set), `--sysroot` is added, and two
platform defines are set. `patches/android/0001:72` had also removed the x32 triple outright; patch
`0006:113` reverted that, and the comment at `0006:116-118` is the reason.

**Where `-nostdinc` removal bites.** On the desktop the game compiles freestanding against clang's own
headers only (`tools/cflags.py:61`, `-nostdinc -isystem @INC@`). With `-nostdinc` gone the units see
bionic's `<string.h>`, `<stdlib.h>`, `<math.h>` and — because `port_include/stdarg.h` shadows the
system one at `-I` priority (`port_include/stdarg.h:4-8`, `typedef __builtin_va_list va_list`) — still
clang's own `va_list`. That shadow is load-bearing on armv7: bionic's `va_list` for arm is
`char*`-based (`__builtin_va_list` on AAPCS32 is a struct), and `befix.py` emits no va_list rewriting
at all on the non-arm64 path, so the two must agree. They do, because the port header wins.

**Step B — IR to target assembly (`LOWER`), and assembly to object (`ASSEMBLE`).**

`tools/cc_unit.py:17-21`:

```
LOWER    = ['--target=x86_64-linux-gnux32', '-fno-pic', '-O2', '-Wno-everything', '-S']
ASSEMBLE = ['--target=x86_64-linux-android…' ]           # see below
if ARM64:
    LOWER    = ['--target=arm64-apple-macos11.0-elf', '-fno-pic', '-O2', '-ffp-contract=off', …]
    ASSEMBLE = ['--target=arm64-apple-macos11.0-elf', '-c']
if ANDROID:                                              # patches/android/0006:72-75
    LOWER    = ['--target=' + ANDROID_TRIPLE + API, '-fno-pic', '-O2', '-ffp-contract=off', …]
    ASSEMBLE = ['--target=' + ANDROID_TRIPLE + API, '-c']
```

**This is where the target triple actually enters code generation**, and it is the single most
important line in the whole port. The IR was built for x32; the backend is asked to lower *that* IR to
`armv7a-linux-androideabi26`. LLVM allows this because the IR carries no target datalayout that
conflicts for the constructs the game uses — but the `-fno-pic` there is **wrong for Android** and must
be `-fPIC` (`docs/PROGRESS.md:416-417`): a `-fno-pic` unit references data with `R_ARM_ABS32`, which a
PIE cannot carry, while `-fPIC` emits `R_ARM_GOT_PREL`/`R_ARM_CALL`/`R_ARM_PREL31`. Patch `0006:72`
still says `-fno-pic`; see section 7, gap G1.

`obj` mode then runs:

* `run(CLANG + LOWER + [inp, '-o', b + '.s'])` (`tools/cc_unit.py:59`)
* `run(CLANG + ASSEMBLE + [b + '.s', '-o', out])` (`:64`)
* `if not ARM64 and not ANDROID: script('fix32s.py', [out])` (`:65`, patched at
  `patches/android/0006:84-86`).

`tools/fix32s.py` retypes `R_X86_64_32S` → `R_X86_64_32` (`tools/fix32s.py:1-6`, the type test at
`:20-21`) and asserts `ELF64` (`:10`). On an ARM object there is nothing for it to do and it would
assert; the Android branch skips it, and the comment at `patches/android/0006:84-86` says why.

**Step C — `befix.py`.** `tools/cc_unit.py:117-120`:

```
argv = [b + '.ll', out + '.tmp', '--unit', unit, '--syms', syms, '--srcpath', sp, '--report', report]
if WINDOWS: argv.append('--win64')
if ARM64:   argv.append('--arm64')
```

On armv7 `ARM64` is false (`patches/android/0006:104`: `ARM64 = (ANDROID and ABI == 'arm64') or …`), so
**`--arm64` is not passed and the x32 IR pass runs unmodified**. That is the correct choice and it is
worth being explicit about, because the opposite looks tempting: `--arm64` exists to rebase guest
addresses into a window above 4 GiB (`tools/befix.py:989-1012`, `COLO_BASE = 1 << 40`). A 32-bit ARM
process has guest addresses and host addresses in the same 4 GiB, so no rebasing is needed and none is
done — `host/colo.h:57` defines `COLO_BASE 0ull` for that case, and `G(a)` collapses to a cast
(`host/colo.h:61`). What the x32 pass does, per its docstring (`tools/befix.py:4-22`): byte-swaps every
load/store, turns retail-defined data into external references at retail addresses, re-emits the
remaining data big-endian with a `colo_fixups` pointer table, replaces function addresses with retail
addresses and routes indirect calls through `colo_fn`, and converts GX write-gather-pipe and MMIO
accesses to host calls.

**Step D — object.** `run(CLANG + ASSEMBLE + …)` as above; the `.be.ll` is the unit of caching
(`tools/cc_unit.py:105-123`), keyed on the preprocessed source (`:108-111`).

### 2.2 Every place a target triple, ABI, sysroot or libc assumption enters

| # | Site | What enters | Anchor |
| --- | --- | --- | --- |
| 1 | `GAME_CFLAGS` triple | `--target=x86_64-linux-gnux32`, ILP32 pointers | `tools/cflags.py:61` |
| 2 | `GAME_CFLAGS` freestanding set | `-nostdinc -isystem <clang inc>` — dropped on Android | `tools/cflags.py:61`; `patches/android/0006:119` |
| 3 | `GAME_CFLAGS` sysroot | `--sysroot=<NDK>/sysroot` — **only** on Android | `patches/android/0006:120` |
| 4 | `GAME_CFLAGS` platform defines | `-D__ANDROID__=1 -DCOLO_ANDROID=1` | `patches/android/0006:120` |
| 5 | `GAME_CFLAGS` include roots | `-I@M@/include -I@M@/geninclude -I@M@`, force-includes `port_include/colo_compat.h` + `colo_protos.h` | `tools/cflags.py:59` |
| 6 | `GAME_CFLAGS` codegen | `-fno-builtin -ffreestanding -fsigned-char -fwrapv -fno-delete-null-pointer-checks -O0 -Xclang -disable-O0-optnone -g0` | `tools/cflags.py:61-65` |
| 7 | `GAME_CFLAGS` float contraction | `-ffp-contract=off` when `ARM64` — i.e. **arm64 Android only**; on armv7 there is no FMA to contract, so the flag is absent and the omission is correct | `tools/cflags.py:73-74` |
| 8 | `GAME_CFLAGS` auto-var init | `-ftrivial-auto-var-init=zero` when `ARM64` — **absent on armv7**, which is the desktop x86 behaviour (`cflags.py:70-74` explains: x86 stack garbage is what the decomp's partial writes expect) | `tools/cflags.py:73-74` |
| 9 | `LOWER` triple | `armv7a-linux-androideabi26` — the code-generation target | `patches/android/0006:72` |
| 10 | `LOWER` PIC | `-fno-pic` (must be `-fPIC`; gap G1) | `patches/android/0006:72` |
| 11 | `ASSEMBLE` triple | same triple, `-c` | `patches/android/0006:75` |
| 12 | assembler/linker choice | `CLANG` is `$TC/bin/clang`, which drives the NDK's `ld.lld` | `docs/HANDOFF.md:43` |
| 13 | clang version gate | `#if __clang_major__ < 19 #error clang 19 or newer is needed` — NDK r26 (clang 17) fails here **by design** | `tools/cflags.py:78`, `:81`; `docs/PROGRESS.md:127` |
| 14 | `fix32s.py` | x86-64 relocation retyping, skipped on Android | `tools/cc_unit.py:65`; `patches/android/0006:86` |
| 15 | `u32`/`s32` spelling | on ILP32 hosts the retail `unsigned long` spelling was kept — Android is the exception and takes `unsigned int` so it agrees with `host/colo.h:19` (`typedef uint32_t u32`) | `patches/android/0006:44-48` |
| 16 | `check_calls.py` | System V register-class rules; armv7 AAPCS is compatible for these checks | `tools/check_calls.py:127`, `:167-173` |
| 17 | `befix.py` triple constant | `ARM64_TRIPLE = 'arm64-apple-macos11.0-elf'` — used only under `--arm64`, so never on armv7 | `tools/befix.py:1010` |
| 18 | `befix.py` `COLO_BASE` | now read from `tools/colo_base.py`; 8 GiB on Android, and `check_header()` fails the build if `host/colo.h` disagrees | `patches/android/0004:…` (befix hunk); `tools/colo_base.py` `COLO_BASE = 1 << 33 if ANDROID else 1 << 40` |
| 19 | host objects | `-fPIC` on Android instead of `-fno-pie` | `patches/android/0006:183` |
| 20 | host objects | compiled by `$TC/bin/clang`/`clang++` with `--target=… --sysroot=…` | `patches/android/0006:158-162` |
| 21 | host objects | `host/crash.c` excluded (x86 `REG_RAX` ucontext dump) | `patches/android/0006:170-173` |
| 22 | link | `-shared`, `-soname,libsms_port.so` | `patches/android/0014:93-94` |
| 23 | link | `-static-libstdc++` | `patches/android/0014:97-99` |
| 24 | link | `--defsym=main=SDL_main` | `patches/android/0008:141` |
| 25 | link | `-lEGL -lGLESv3 -lGLESv1_CM -lOpenSLES -llog -landroid -ldl -lm` | `patches/android/0014:95-96` |
| 26 | renderer | `-DANDROID_ABI=armeabi-v7a -DANDROID_PLATFORM=android-26`, `__ANDROID__` branches inside `sms_gx` | `docs/ANDROID-GLES3-LIMITS.md:11-14`; `patches/android/0016` |
| 27 | APK | `abiFilters += listOf("armeabi-v7a")` | `app/build.gradle.kts:17` |

Two of these deserve a sentence more.

**#8 is a silent behavioural difference.** On arm64 the port adds `-ftrivial-auto-var-init=zero`
because arm64 frames hold other things than x86's, and the decomp reads locals it never set
(`tools/cflags.py:70-74`). On armv7 the flag is not added, so a partially-filled `Vec` reads whatever
the ARM stack held — the same class of garbage as x86, which is what the decomp was written against.
This is a *decision*, not an omission, and it means armv7 is closer to retail than the arm64 path
would have been. Nothing in the patch set says so; it follows from `ARM64` being false.

**#3 is the only place bionic's headers enter the game units.** Everything else about the game build is
unchanged from the Linux build. That is why the per-unit risk surface is small: the units were always
compiled freestanding, and adding a sysroot only changes what `#include <string.h>` resolves to when a
unit reaches for it.

---

## 3. The patch set, one row per patch

`patches/android/` is the build-system port, in order. Each row is *file touched → what it changes →
the failure it fixed*. Note the two `0013-*` patches: they are independent and both numbered 0013.

| Patch | Files | Change | Failure it fixed |
| --- | --- | --- | --- |
| `0001-tools-android-target` | `tools/cc_unit.py`, `tools/cflags.py` | First `COLO_TARGET=android`: an `ANDROID` flag, an `aarch64-linux-android` triple in `LOWER`/`ASSEMBLE`, and `--sysroot` in place of `-nostdinc` (`:32-38`, `:66-75`) | Nothing compiled for Android at all. Smoke-tested only: emitted `ELF 64-bit LSB relocatable, ARM aarch64` |
| `0002-sms-gx-arm64-android-gles3` | `ext/sms_gx/src/gl_funcs.h`, `gl_gles3_compat.h`, `gl_gles3_typedefs.h`, `gl_loader.cpp`, `gx_glcache.h`, `gx_platform.cpp`, `gx_shader.cpp`, `gx_trace.cpp`, `tools/gen_gles_typedefs.py`, `ANDROID-GLES3.md` | `gl_funcs.h` includes `<GLES3/gl3.h>` + a compat header instead of `<GL/glcorearb.h>`; the 111-entry X-macro table's missing `PFNGL*PROC` typedefs are **generated** from the GLES headers; `gl_loader.cpp` installs shims for `glClearDepth`/`glDepthRange`/`glPointSize`/`glLogicOp`/`glBindFragDataLocation`/`glMultiDrawElementsBaseVertex`; EGL path asks for `EGL_OPENGL_ES_API` + ES3; `gx_trace.cpp` uses `_Unwind_Backtrace` instead of `<execinfo.h>` | Android has no `<GL/glcorearb.h>`, so the loader table could not compile; bionic has no `<execinfo.h>` |
| `0003-sms-gx-vulkan-arm64-android` | `gl_gles3_compat.h`, `src/vk/glvk_impl.h` | Routes the Vulkan backend's GL-type needs through the same compat header; adds `APIENTRY`/`GLAPI`, `GL_DEPTH_COMPONENT32`, `GL_CLAMP_TO_BORDER` | The Vulkan backend included `<GL/glcorearb.h>` directly and would not compile for Android. (Superseded in practice by `0013-gles3-link`: Vulkan is not what ships) |
| `0004-host-android-glue` | `host/android_main.c` (new), `host/colo.h`, `host/ctx_arm64.c/.h` (new), `host/gsthread.c`, `host/main.c`, `tools/befix.py`, `tools/colo_base.py` (new), `tools/link_macos.py` | Three POSIX-desktop things bionic/an app process lacks: **coroutines** (`macos.c`'s AAPCS64 switch moved to `ctx_arm64.c`, selected by `COLO_CTX`), **entry point** (`android_main.c`'s `main()` is `SDL_main`; disc from `COLO_DISC` or `SDL_AndroidGetInternalStoragePath()/disc.iso`; `main.c`'s boot becomes `colo_boot()`), and **`COLO_BASE` in one place** (`tools/colo_base.py`, 8 GiB on Android, with `check_header()` cross-checking `host/colo.h`) | `gsthread.c` took `ucontext` for anything but `_WIN32`/`__APPLE__` and bionic has no `getcontext`/`makecontext`/`swapcontext`; an app process has no `argv`/cwd; 1 TiB is not mappable in a 39-bit address space |
| `0005-sms-gx-sdl2-android` | `ext/sms_gx/CMakeLists.txt`, `ext/sms_gx/tools/fetch-sdl2.sh` (new), `.gitignore` | `SMS_GX_SDL2_BUNDLED` defaults **ON** on Android and OFF elsewhere; source order = `ext/SDL2` → `-DSMS_GX_SDL2_DIR` → pinned `file(DOWNLOAD … EXPECTED_HASH SHA256=03f9d7c1…)` of `release-2.32.10` → `-DSMS_GX_SDL2_ARCHIVE`; builds it static, tests off, `EXCLUDE_FROM_ALL`; `ext/SDL2/` and `ext/.cache/` gitignored | Android ships no SDL2, so the configure compiled the window layer out: no `SDL_CreateWindow`, no `SDL_Vulkan_CreateSurface` on the `ANativeWindow`, no menu/overlay sources |
| `0006-android-armv7-link` | `ext/port_headers/port_include/dolphin/types.h`, `tools/cc_unit.py`, `tools/cflags.py`, `tools/link.py` | The **re-aim to 32-bit**: `COLO_ANDROID_ABI` (default `armv7`), `ANDROID_TRIPLE`, `ARM64` only when ABI is arm64 (`:103-105`); the x32 IR triple kept (`:119-120`); `fix32s.py` skipped (`:86`); `link.py` gains `ANDROID`: NDK tools, PIC host objects, `-shared` → `build/libsms_port.so` (`:140-141`, `:150-162`, `:183`, `:213-215`); `host/crash.c` excluded; `u32` spelled `unsigned int` on Android (`:44-48`) | arm64 makes every pointer-bearing structure larger, so the decomp's own size assert refused to compile (section 4); `fix32s.py` asserts ELF64; `u32` as `unsigned long` vs `host/colo.h`'s `uint32_t` is a redefinition on ILP32 |
| `0007-armv7-coroutines-link` | `host/ctx_armv7.c` (new), `host/ctx_armv7.h` (new), `tools/link.py` | The AAPCS32 sibling of `ctx_arm64.c`: callee-saved `r4-r11, sp, lr`, a 40-byte frame so the first switch "returns" into `colo_ctx_start` with the function in `r4` and its argument in `r5` (`:94-130`); `colo_run_on_stack`/`colo_thread_exit` via `setjmp`/`longjmp`; `objcopy --globalize-symbol` for the renamed THP symbols; `-lEGL -lGLESv3 -lGLESv1_CM -lOpenSLES`; `COLO_ANDROID_EXE=1` fixed-address branch (`:194-204`) | `swapcontext`/`makecontext` do not exist in bionic, and `ctx_arm64.c` is aarch64-only; ARM keeps the renamed THP symbols **local** so `--keep-global-symbol` alone is not enough; SDL2's Android backend needs EGL/GLES/OpenSLES |
| `0008-android-crash-and-entry` | `host/android_crash.c` (new), `tools/link.py` | The crash hooks without the x86 register dump: `colo_ring_add*`, `colo_crash_*`, `__wrap_fn_800060F0`, reporting to logcat and `_exit(3)` (`:26-121`); `-Wl,--defsym=main=SDL_main`; THP rename globalized **by original name** (`:130-132`) | Excluding `crash.c` left `colo_ring_add*`/`colo_crash_*`/`__wrap_fn_800060F0` undefined; `<SDL.h>` renames `main` to `SDL_main` so the link must define `main`; `llvm-objcopy` applies `--globalize-symbol` *before* `--redefine-sym`, so globalizing `sms_THPInit` missed |
| `0009-android-imports-link` | `host/android_imports.c` (new) | The eleven symbols no game object defines: `sin`, `cos`, `fmod` (through `dlopen("libm.so")`+`dlsym` so they cannot recurse, `:55-83`), `memmove` written out (`:87-98`), `sprintf` via `vsnprintf` (`:100-107`), five `PSVEC*` routines, and a logging stub for `fn_800A1E54` (`:130-139`) | `syms.ld` aliases call sites to `sin`/`sprintf`/… but never defines them (desktop libc filled the gap); bionic exports them **versioned** (`sin@@LIBC`), so a plain `sin` never binds. Link went from 9 undefined to 0; 45,606,416-byte image |
| `0010-toolchain-stamp` | `tools/link.py` | A sha256 of `HOSTCC + HOST_FLAGS` in `build/host/.toolchain`; a change clears `build/host/*.o` (`:29-41`) | `cc()` caches host objects by mtime, so x86 objects survived a switch to armv7 and `ld.lld` rejected them as `incompatible with armelf_linux_eabi` — an error that reads like broken code |
| `0011-split-image` | `tools/split_image.py` (new) | Extracts the writable `PT_LOAD` segments of a linked image into `COLODAT1` blob + JSON manifest (`:20-123`); refuses a segment that is both `PF_W` and `PF_X` | Scaffolding for the code/data split in `docs/ANDROID-LOADER.md`. It also *proved* the image is not self-consistent: the script pins `lbl_8047A470` at `0x8047A470` while the segments start at `0x20807c00` — because game globals live in **MEM1**, which the host maps, not in the image (`docs/PROGRESS.md:512-530`) |
| `0013-drop-psvec-dupes` | `host/android_imports.c` | Drops the five `PSVEC*` bodies | `host/mtx.c` already defines all five; two bodies only coexisted because `--allow-multiple-definition` was on |
| `0013-gles3-link` | `tools/link.py` | `COLO_SMS_GX_LIB` selects the renderer archive and turns glslang off (`VULKAN = vulkan_built() and not COLO_SMS_GX_LIB`, `GX_LIBS = [COLO_SMS_GX_LIB or …]`) (`:32-33`) | glslang's static initialiser faults during `dlopen` on armv7 (a libc++ hash table read through a garbage pointer); the GLES3 renderer needs none of it — 0 undefined glslang symbols against the Vulkan build's 23; core drops 50 MB → 27 MB |
| `0014-duplicates-honest` | `host/android_imports.c`, `tools/link.py` | `COLO_ANDROID_EXE=1` becomes a hard error (`:84-85`); `--allow-multiple-definition` kept with the four duplicates named in the comment; `--no-as-needed`, `--defsym=main=SDL_main`, `-soname`, `-static-libstdc++` (`:93-99`) | The `ET_EXEC` shape can never run (Android requires PIE); `-static-libstdc++` because `dlopen` died with `library "libc++_shared.so" not found` |
| `0015-duplicate-definers` | `tools/link.py` | Corrects `0014`'s claim: the duplicates are **inside the game object set** — `GStextureGetGXformat` ×3, `fn_80012858` ×2, `fn_800D6A80` ×2, `colo_GSlogWrite` ×2 (`:34-46`) | The decomp's split step emits overlapping units for functions whose boundaries it is unsure about; dropping the 204 `*_candidate_*` objects does not settle it (it uncovers `pokemonGetSex`, `pokemonCheckRare`, `sinf`, `cosf`) |
| `0016-android-gles3` | `ext/sms_gx/src/*` (7 files), `CMakeLists.txt`, `tools/gen_gles_typedefs.py`, `tools/fetch-sdl2.sh`, `host/gsthread.c`, `.gitignore`, `ANDROID-GLES3.md` | Commits the GLES3 adaptations that had been sitting **uncommitted** in the port checkout: ES3 EGL contexts, loader shims, tracked-but-never-sent logic-op/depth-clamp/clip-distance state, geometry-shader line draws that render nothing (TODO), unwinder backtraces, and `gsthread.c` picking `ctx_armv7.h` on 32-bit Android (`:22-36`) | The one state that linked could not be reproduced from the repository; `gsthread.c` selected `ctx_arm64.h` for every Android build, which does not compile on armv7 |

### 3.1 What the patch order tells you

Patches `0001`–`0005` are the *first attempt* (arm64, Vulkan-shaped) and `0006` onward is the
correction. `0006` re-aims the ABI and keeps `0001`'s sysroot work; `0013-gles3-link` reverses
`0003`'s practical relevance; `0014` and `0015` are the same commit corrected twice, and the second
correction is a *factual* one about which objects define the duplicate symbols. Read `0014` and `0015`
together, and trust `0015`.

---

## 4. Why 32-bit is mandatory

### 4.1 The assert

`src/game/gs_pokemon_summary.c:178` in the decomp:

```c
typedef char SummaryPageEntry_size_check[sizeof(SummaryPageEntry) == 0x4C ? 1 : -1];
```

Under arm64 (LP64) the build stops at exactly this line (`docs/PROGRESS.md:165-171`):

```
build/mirror/src/game/gs_pokemon_summary.c:178:42: error:
  'SummaryPageEntry_size_check' declared as an array with a negative size
typedef char SummaryPageEntry_size_check[sizeof(SummaryPageEntry) == 0x4C ? 1 : -1];
```

The struct is `src/game/gs_pokemon_summary.c:163-176`: two pointers (`SummaryPageDrawFn drawPage`,
`void* drawHandler`) and five `SummaryMenuList` values, each of which holds a pointer
(`src/game/gs_pokemon_summary.c:157-160`). The `0x4C` layout is a *retail data layout*, and the game
reads these tables out of the DOL: the address of `sSummaryPageEntries` is a retail address and the
stride is baked into the game's own indexing. A larger struct is not a warning to silence — it is a
different data format.

It is the only such assert in the tree (`grep -rn "== 0x[0-9A-Fa-f]* ? 1 : -1" src` → 1 hit), which is
why the build gets as far as it does before dying: it is the first *structural* refusal, not the only
structural problem.

The same file, same flags, for 32-bit ARM:

```
armv7a-linux-androideabi26-clang -c … gs_pokemon_summary.c  →  exit 0
/tmp/sz32.o: ELF 32-bit LSB relocatable, ARM, EABI5
```

### 4.2 The device agrees

`adb shell getprop ro.product.cpu.abilist32` on the AYN Thor → `armeabi-v7a,armeabi`
(`docs/PROGRESS.md:182-184`); `abilist64` is `arm64-v8a`, Android 13 (`docs/HANDOFF.md:25`). So the
Thor runs 32-bit code, and `app/build.gradle.kts:17` ships only `armeabi-v7a`.

The app *must* be 32-bit for a second, harder reason: **a 64-bit process cannot `dlopen` a 32-bit
library at all.** `app/build.gradle.kts:12-16` records the symptom — Play died with "libsms_port.so was
not loaded" while the instrumented test (an armv7 process) ran it happily. Declaring the app 32-bit is
what makes the two agree. This is not a preference; it is the loader's rule.

### 4.3 What 32-bit costs, and where

* No `--arm64` in `befix.py`, so no `COLO_BASE` rebasing and no `-ftrivial-auto-var-init=zero`
  (section 2.2 #8). Guest addresses are host addresses.
* `COLO_BASE` is `0ull` (`host/colo.h:57`), so `G()`/`GA()` are casts (`host/colo.h:61`, `:73`).
  `tools/colo_base.py` still computes 8 GiB for `COLO_TARGET=android`, and `check_header()` will
  compare it against `host/colo.h` — which for a *32-bit* build is the `#else` branch and yields 0.
  **That check has not been exercised on armv7**; if it fires, the fix is to make `colo_base.py`'s
  Android value depend on the ABI, not on the target. Flagged as gap G4.
* ARM's `__builtin_va_list` is a struct, not a pointer; the game's x32 va_list code is what `befix.py`
  leaves alone on this path. `host/sdk.c`'s `colo_vsnprintf` takes a `void*` va (`host/colo.h:198`)
  and works because the port header shadows `<stdarg.h>` (`port_include/stdarg.h:4-8`).
* `-ffp-contract=off` is *not* passed (it is an `ARM64`-only flag, `tools/cflags.py:73-74`). armv7
  without VFPv4 has no FMA to contract, so this is correct by construction — but it means the
  protection is implicit, and a future `-mfpu=neon-vfpv4` would silently reintroduce contraction.

---

## 5. The link recipe

### 5.1 What `libsms_port.so` must contain

Everything, statically, except the platform:

* 1,632 game objects (`build/game_objs.json`, `docs/PROGRESS.md:207`) — the whole game, byte-swapped,
  big-endian data, retail addresses pinned.
* The host layer: every `host/*.c`/`*.cpp` except `crash.c` (`patches/android/0006:170-173`), plus
  `android_main.c`, `android_crash.c`, `android_imports.c`, `ctx_armv7.c`.
* The two THP decoders, with only `sms_THP*` global (`tools/link.py:119-136`; the Android branch adds
  `--globalize-symbol` at `patches/android/0007:174`).
* The GBA core, one object with only `colo_mgba_*` global (`tools/link.py:140-153`).
* `libsms_gx.a` — **linked whole**, so its self-registering constructors survive — and no glslang
  (`patches/android/0013-gles3-link:32-33`).
* `libSDL2.a`, statically, from `build/sms_gx/_sdl2-build/libSDL2.a` (`patches/android/0006:215`).
* `libc++` statically: `-static-libstdc++` (`patches/android/0014:97-99`).
* compiler-rt builtins: see 5.4.

Result, measured (`docs/PROGRESS.md:407`, `:425-431`):

```
build/libsms_port.so   ELF32  Type: DYN (Shared object file)  Machine: ARM   27 MB
0 TEXTREL   13,719 exported functions   3,335 ABS symbols
NEEDED: libEGL libGLESv3 libGLESv1_CM libOpenSLES liblog libandroid libdl libm libc
```

`0 TEXTREL` and `DYN` are the two things to check on every build; `needs only system libraries` is the
third.

### 5.2 Symbol visibility — the `PROVIDE_HIDDEN` rule

This is the fix that unblocked the game, and it is the single most important link fact
(`docs/HANDOFF.md:119-122`):

> **`PROVIDE_HIDDEN` for absolute data symbols** (`tools/link.py`). A plain assignment leaves an
> `R_ARM_GLOB_DAT`, and the loader writes retail address + module base (`0x8036C638 -> 0x33D6C638`), so
> game code writes to a heap address and MEM1 stays zero. Hidden binding resolves at link time. This is
> what unblocked HSD.

The generated script is `build/link/syms.ld`, written by `tools/link.py:352-360`: one line per data
symbol, `name = 0xADDR;`. On Android that assignment must be **`PROVIDE_HIDDEN(name = 0xADDR);`** so the
symbol is `SHN_ABS`+hidden and the dynamic linker creates **no relocation at all** for it. With a plain
assignment the symbol is a defined global, the linker emits `R_ARM_GLOB_DAT`, and at load time the
dynamic linker adds the module's base to the pinned retail address — `0x8036C638 + base` truncates to
`0x33D6C638` on 32 bits, and the game writes into a heap.

Symptom of getting it wrong: `12 registered, 0 failed` becomes `0 registered, 12 failed` in HSD's class
registration (`docs/PROGRESS.md:333-338`), because every class table it walks is a pinned address.

**This change is not in `patches/android/`.** The `syms.ld` writer is `tools/link.py:352-360` in the
port tree and still writes a plain assignment. See gap G2.

The second visibility rule: `-Wl,--allow-multiple-definition` is **load-bearing**
(`patches/android/0014:86-92`, corrected by `0015:34-46`). The duplicates are inside the game object
set, and which body wins is the link order from `tools/gen_build.py:11-16` (first object wins, as with
mwld). Four symbols:

| symbol | defined by |
| --- | --- |
| `GStextureGetGXformat` | `gs_texture_getters_exact_800EF3E0.o`, `gs_texture_candidate_800EF5FC.o`, `gs_texture_exact_800EFD14.o` |
| `fn_80012858` | `gs_range_candidate_80012858.o`, `gs_range_80011EA4.o` |
| `fn_800D6A80` | `gs_gfx_exact_800D6A00.o`, `gs_gfx_candidate_800D67BC.o` |
| `colo_GSlogWrite` | `gs_log.o`, `host/sdk.c.o` |

### 5.3 The exact link command

Composed in `tools/link.py` (`:479-495` for the desktop branch; the Android branch is
`patches/android/0014:93-99`), written to `build/link/cmd.rsp` and run as `HOSTCXX @cmd.rsp`:

```
$TC/bin/clang++ --target=armv7a-linux-androideabi26 --sysroot=$TC/sysroot \
  -shared -o build/libsms_port.so \
  -Wl,--allow-multiple-definition \
  -Wl,--no-as-needed \
  -Wl,--defsym=main=SDL_main \
  -Wl,-soname,libsms_port.so \
  <the ~1800-line -Wl,--wrap=... list>  (tools/link.py:424-452) \
  <host objs> <stubs.c.o fntab.c.o rels.c.o> <game objs> \
  <libsms_gx.a> <libSDL2.a> \
  build/link/syms.ld \
  -lEGL -lGLESv3 -lGLESv1_CM -lOpenSLES -llog -landroid -ldl -lm \
  -static-libstdc++
```

Flag by flag, and why each is there:

| Flag | Why | Anchor |
| --- | --- | --- |
| `-shared` | Android refuses non-PIE; the code must live in something `linker64` loads | `patches/android/0014:84-85` (the `ET_EXEC` branch now raises) |
| `-Wl,-soname,libsms_port.so` | the name `System.loadLibrary("sms_port")` resolves | `patches/android/0014:94` |
| `-Wl,--allow-multiple-definition` | the four duplicates in 5.2 | `patches/android/0015:34-46` |
| `-Wl,--no-as-needed` | keeps the GLES/EGL/OpenSLES `DT_NEEDED` entries even though the core references few of their symbols directly (SDL2's backend does) | `patches/android/0008:141` |
| `-Wl,--defsym=main=SDL_main` | `<SDL.h>` renames `main`; SDL's Java side looks up `SDL_main` | `patches/android/0008:8-9`, `:141`, `:148` |
| `-static-libstdc++` | Android ships no `libc++_shared.so`; without it `dlopen` fails | `patches/android/0014:97-99`; `docs/PROGRESS.md:428-429` |
| `-lEGL -lGLESv3 -lGLESv1_CM -lOpenSLES` | SDL2's Android backend (GL surface, audio) | `patches/android/0007:199`, `:203-204` |
| `-llog -landroid -ldl -lm` | logcat, `ANativeWindow`, `dlopen` for the libm shims, libm | `patches/android/0009:55-59` |
| `-static-libstdc++` + builtins | see 5.4 | `docs/HANDOFF.md:129-131` |

**No version script.** There is none, and there should not be one yet: 13,719 functions are exported
and the game's own code calls across unit boundaries by name after `befix.py` renamed file-locals to
`colo.<unit>.<name>` (hidden). A version script would have to enumerate the entire game; the only
symbols that *must* be globally visible are `SDL_main` (for SDL), `JNI_OnLoad` (if the app uses one),
and the `colo_*` host API.

**No `-Wl,--no-undefined`.** It cannot be used: `syms.ld` deliberately leaves the game's retail data
symbols *defined at absolute addresses* and the game's not-yet-ported functions to generated stubs
(`tools/link.py:369-373`), so "undefined" is the normal state of a partially-ported unit. The link is
`--allow-multiple-definition` and permissive by design.

**No `-Wl,--exclude-libs,ALL`.** Worth adding later: it would hide SDL2's and the GBA core's symbols.
Today `objcopy --keep-global-symbol` does that job for the GBA core (`tools/link.py:151`) and
`--globalize-symbol` + `--keep-global-symbol` for THP (`patches/android/0007:174`).

### 5.4 compiler-rt builtins — do not stub `__aeabi_*`

`docs/HANDOFF.md:130-131`: **Link compiler-rt builtins; stubbing `__aeabi_*` turns float math and
memcpy into `return 0` and corrupts the renderer's static initialisers.**

armv7 has no hardware 64-bit division, no `__aeabi_l2d`, no `__aeabi_f2lz` and friends. Those come from
`libclang_rt.builtins-arm-android.a`, which the NDK's `clang++` driver links **by default**. The
mistake to avoid is providing your own `__aeabi_*` stubs (or an empty `libgcc`), because the link then
succeeds with `return 0` bodies and every float conversion in the renderer silently yields zero — which
looks like a renderer bug, not a link bug.

There is nothing to add to the command line: `HOSTCXX` is `$TC/bin/clang++`
(`patches/android/0006:161`) and the driver adds the builtins. The rule is *negative* — do not
`-nostdlib`, do not `--start-group` an empty libgcc, do not define `__aeabi_*`.

### 5.5 The exact NEEDED list

```
libEGL.so  libGLESv3.so  libGLESv1_CM.so  libOpenSLES.so
liblog.so  libandroid.so  libdl.so  libm.so  libc.so
```

No `libc++_shared.so`, no `libSDL2.so`, no `libvulkan.so` (Vulkan is not built), no
`libGLESv2.so` (GLES3 comes through `libGLESv3`). Verify with:

```
$TC/bin/llvm-readelf -d build/libsms_port.so | grep NEEDED
$TC/bin/llvm-readelf -d build/libsms_port.so | grep -c TEXTREL     # must be 0
$TC/bin/llvm-readelf -h  build/libsms_port.so | grep -E 'Class|Type|Machine'
#   Class: ELF32   Type: DYN   Machine: ARM
```

---

## 6. SDL2 for Android from `ext/SDL2`

### 6.1 The CMake flags

The block is `patches/android/0005-sms-gx-sdl2-android.patch` (CMake hunk), gated on `ANDROID` so a
desktop configure never builds SDL2 in this tree. The effective invocation:

```
cmake -G Ninja -S ext/sms_gx -B build/sms_gx \
  -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake \
  -DANDROID_ABI=armeabi-v7a -DANDROID_PLATFORM=android-26 \
  -DCMAKE_BUILD_TYPE=RelWithDebInfo \
  -DSMS_GX_BUILD_TESTS=OFF -DSMS_GX_VULKAN=OFF \
  [-DSMS_GX_SDL2_DIR=<ext/SDL2>] [-DSMS_GX_SDL2_ARCHIVE=<tarball>]
```

What the block sets, forcibly, before `add_subdirectory`:

| Setting | Value | Why |
| --- | --- | --- |
| `SDL_SHARED` | `OFF` | one static archive, no `libSDL2.so` to ship |
| `SDL_STATIC` | `ON` | the link passes `build/sms_gx/_sdl2-build/libSDL2.a` directly (`patches/android/0006:215`) |
| `SDL_TEST` / `SDL_TESTS` | `OFF` | test binaries would not build for Android and are not needed |
| `SDL2_DISABLE_INSTALL` | `ON` | nothing installs; the build tree is the destination |
| subproject | `EXCLUDE_FROM_ALL` | `libsms_gx.a` pulls what it needs |
| `SMS_GX_SDL2_BUNDLED` | `ON` on Android, `OFF` elsewhere | the gate |
| source order | `ext/SDL2` → `-DSMS_GX_SDL2_DIR` → pinned tarball → `-DSMS_GX_SDL2_ARCHIVE` | offline builds |
| pin | `release-2.32.10`, sha256 `03f9d7c191a837525c9cda6406af2f2e48be02b5e7eb03d949cc9f1e9ca41c8b` | the 2.3x tag that compiles with NDK r29's clang 21 |

`SMS_GX_VULKAN=OFF` is the armv7 shipping choice: `patches/android/0013-gles3-link` explains that
glslang's static initialiser faults on armv7 during `dlopen`, and the GLES3 renderer needs no glslang.
`-DSMS_GX_VULKAN=ON` *does* build for armeabi-v7a (`docs/PROGRESS.md:209`) but is not what ships.

### 6.2 The Java glue requirement

SDL2's Android support is **half C, half Java**. The C side (`libSDL2.a`'s
`SDL_android.c`/`SDL_androidvideo.c`) calls back into Java through JNI, and it does so by looking up
classes in the **app's** class loader:

* `org.libsdl.app.SDLActivity` — the `Activity` that owns the surface, the input queue and the audio.
* `org.libsdl.app.SDL` — `loadLibrary`, the native-method table.
* `org.libsdl.app.SDLSurface`, `SDLAudioManager`, `SDLControllerManager` — the surface, audio and
  controller managers.

They are checked into this repo at `app/src/main/java/org/libsdl/app/`
(`SDL.java`, `SDLActivity.java`, `SDLAudioManager.java`, `SDLControllerManager.java`, `SDLSurface.java`),
and the game's own activity is `app/src/main/java/dev/stonedmodder/colosseum/SdlGameActivity.kt`.

Getting this wrong produces a specific, measured failure (`docs/PROGRESS.md:404`): SDL's `JNI_OnLoad`
throws `ClassNotFoundException` while doing `FindClass` for its Java classes — because the classes are
in the *app's* DEX and SDL is looking them up from the wrong loader, or because they are missing
entirely. The requirement is therefore: **the SDL Java classes must be in the APK**, and the activity
that starts the game must be SDL's (or a subclass of it), not a plain `Activity`.

Second measured consequence (`docs/PROGRESS.md:335-336`): the Play button once launched `GameActivity`
(the Compose surface that *loads* the core but never runs it). It must launch `SdlGameActivity`, which
is SDL's activity and calls `SDL_main`. `SdlGameActivity` is **not exported**
(`docs/HANDOFF.md:28-32`), so the launcher starts it with an explicit intent and `--ez launch-disc true`.

### 6.3 Can the port's `main()` be `SDL_main`?

**Yes, and it must be.** Two pieces:

1. `host/android_main.c` defines `int main(int argc, char** argv)` and includes `<SDL.h>`
   (`patches/android/0004`, android_main.c hunk). `<SDL_main.h>` renames `main` to `SDL_main` with a
   macro, so the compiled symbol is `SDL_main`. SDL's Java side then reaches it by name.
2. It calls `SDL_SetMainReady()` before anything else, and the comment explains why: *"SDL's activity
   sets the process up before it calls this; saying so is what lets SDL_Init run from a main() it did
   not wrap itself (SDL_MAIN_HANDLED's contract, and true here: the JNI side is SDL's, the window and
   the GL/Vulkan context are the renderer's)"*. It also does `setvbuf(stderr, NULL, _IONBF, 0)` so
   logcat gets each line as it happens, then `return colo_boot(0, NULL)`.

The link must then define `main` even though the object defines `SDL_main`:
`-Wl,--defsym=main=SDL_main` (`patches/android/0008:141`). Without it the link fails on `main` being
undefined, because `libSDL2.a`'s `SDL_android.c` references `main` (the symbol SDL looks up).

The desktop `main()` is not deleted: `host/main.c` keeps the boot sequence as `colo_boot()` and guards
`main()` with `#ifndef __ANDROID__` (`patches/android/0004`, main.c hunk). That is the right shape —
one boot path, four lines of platform glue.

**Disc discovery** is part of the same glue: `COLO_DISC` if set, else
`SDL_AndroidGetInternalStoragePath() + "/disc.iso"` (android_main.c hunk). The path only SDL knows is
the same `/data/user/0/<pkg>/files` the save code writes to, which is why the launcher's disc staging
and the core agree.

---

## 7. Rebuild time, and the fast incremental loop

### 7.1 Estimate

There is no wall-clock number recorded in the repo, and this document will not invent one. What the
repo does fix is the *shape* of the work:

* 1,632 game objects, 2,029 `.o` on disk (`docs/PROGRESS.md:207`).
* 351 `sms_gx` targets (`docs/PROGRESS.md:209`), of which the SDL2 subproject is the bulk.
* The GBA core: `libcolo_gba.a` + `libmgba.a` (`docs/PROGRESS.md:210`).
* The link itself is one `ld.lld` invocation over ~1,800 objects plus three static archives.

A cold build is therefore three compiles' worth of work: ~1,632 units × two clang invocations
(`cc_unit.py` runs clang twice per unit — `:59` and `:64`, plus the IR pass at `:116` when the
`--arm64`/`ANDROID` path is not cached), the renderer, the GBA core. On a 6-job desktop that is
tens of minutes; the link alone is minutes. **Treat "tens of minutes cold, minutes warm" as the
planning number and measure it on the target machine** rather than quoting a figure here.

### 7.2 The fast incremental loop

The build is already structured for this, and the structure is the point of `cc_unit.py` being two
commands (`tools/cc_unit.py:1-9`):

**One unit, end to end.** The unit's name in `build.ninja` is its path with `/`→`_`
(`tools/gen_build.py:57`), so:

```
ninja -C build obj/src/game/gs_pokemon_summary.o     # one unit: IR + befx + as
```

**One unit, IR only** (when you changed `befix.py` and want to see the rewrite):

```
ninja -C build build/obj/src/game/gs_pokemon_summary.be.ll
```

**Relink only** (when you changed `host/`, `ext/`, or the link recipe):

```
python3 tools/link.py
```

`link.py` recompiles host objects by mtime (`tools/link.py:99-107`) and the game objects are already
there; only `objcopy`-renaming, symbol reading, the generated `stubs.c`/`fntab.c`/`syms.ld` and the
final `ld.lld` run. That is the loop for most Android work, because most Android work is host or
renderer code.

**Rebuild the renderer only:**

```
ninja -C build/sms_gx
```

**Iterating on the shaders** is the one case where nothing in `sms_gx` needs rebuilding — they are
strings compiled at runtime by the driver, which is why the GLES3 port could be measured without
relinking (`ext/sms_gx/ANDROID-GLES3.md`).

**Two caching traps, both measured:**

1. `link.py`'s host-object cache is mtime-based and **cannot tell an x86 object from an armv7 one**.
   Switching targets without clearing `build/host` leaves objects `ld.lld` rejects as
   `incompatible with armelf_linux_eabi` — an error that reads like broken code. Patch `0010` fixes it
   with a toolchain stamp (`patches/android/0010:29-41`), and it prints
   `link: toolchain changed, cleared build/host` when it fires.
2. `COLO_UNIT_CACHE` (`tools/unit_cache.py`, `build.sh:9`) keys on the preprocessed source and the
   flags, so it is safe across targets — but only if `COLO_TARGET`/`COLO_ANDROID_ABI` are in the
   environment when the *IR* step runs. Sharing one cache dir between a Linux and an Android build
   without those set is how you get x86 IR "reused" for an armv7 link.

### 7.3 The verification loop (no adb)

```
python3 tools/check_calls.py                                     # every call vs every definition
$TC/bin/llvm-readelf -d build/libsms_port.so | grep -E 'NEEDED|TEXTREL'
$TC/bin/llvm-readelf -h build/libsms_port.so                     # ELF32 / DYN / ARM
$TC/bin/llvm-nm -D --defined-only build/libsms_port.so | wc -l   # ~13,719 exported
```

`check_calls.py` is the one gate that catches a real class of Android bug: an argument-count or
float/integer mismatch that the ARM register assignment tolerates silently at -O0 and then breaks when
a callee reads a register it was not given.

---

## 8. Reproducibility: what a clean machine must recreate

Everything in this section is a thing the repo does **not** contain, with what to do about it.

| # | Artifact | In the repo? | What to do | Script? |
| --- | --- | --- | --- | --- |
| G0 | `ext/SDL2` — 81 MB vendor checkout of SDL 2.32.10 | **No**, gitignored (`patches/android/0005`, `.gitignore` hunk: `ext/SDL2/`, `ext/.cache/`) | `ext/sms_gx/tools/fetch-sdl2.sh` downloads the pinned tarball, sha256-checks it and unpacks to `ext/SDL2` (`patches/android/0005`, fetch-sdl2.sh hunk: `TAG=release-2.32.10`, `SHA256=03f9d7c1…`, `dest=${root}/ext/SDL2`) | **Yes** — `fetch-sdl2.sh`. Note the brief's `tools/fetch-sdl2.sh` path is wrong: it is `ext/sms_gx/tools/fetch-sdl2.sh` |
| G1 | `-fPIC` in `cc_unit.py`'s `LOWER` | **No** — patch `0006:72` still says `-fno-pic`; `docs/PROGRESS.md:416-417` describes the change as applied | change `'-fno-pic'` → `'-fPIC'` in the `ANDROID` `LOWER` (`tools/cc_unit.py:19-21`, Android branch) | **No.** Manual, one line, and it must be re-done after every patch application |
| G2 | `PROVIDE_HIDDEN` in the generated `syms.ld` | **No** — `tools/link.py:352-360` still writes a plain `name = 0xADDR;` | emit `PROVIDE_HIDDEN(name = 0xADDR);` for the Android branch | **No.** This is the single highest-value missing change (section 5.2) |
| G3 | `dso_local` stripped from the post-`befix` IR | **No** — `tools/befix.py` emits `external global` without `dso_local` in `fix_global` (`:287-342` region) but the *policy* change is not in a patch; `docs/PROGRESS.md:418-421` describes it | after `befix.py`, remove `dso_local` from the rewritten IR before lowering, so a pinned symbol is reached through the GOT rather than by PC-relative `R_ARM_REL32` | **No.** `docs/ANDROID-LOADER.md:195-207` specifies it as "one policy line in befix.py" |
| G4 | `tools/colo_base.py` ABI-awareness | **No** — `COLO_BASE = 1 << 33 if ANDROID else 1 << 40` keys on target, not ABI; on armv7 `host/colo.h` yields 0, so `check_header()` (`patches/android/0004`, colo_base.py hunk) would raise | make the Android value depend on `COLO_ANDROID_ABI`, or skip the check when `ARM64` is false | **No** — and it may already fire |
| G5 | `/tmp/sms_gx_perf/libsms_gx.a` — the renderer archive with the `logmsg`→logcat change | **No**, outside the repo (`docs/HANDOFF.md:57-59`) | rebuild `ext/sms_gx` with that one change, or use `build/sms_gx/libsms_gx.a` and lose the on-device counters. `COLO_SMS_GX_LIB` selects which (`patches/android/0013-gles3-link:32-33`) | **No** |
| G6 | `build/android-include/` — the SDL2 include layout `link.py` expects (`COLO_SDL_INC`) | **No**, build output | populate from `ext/SDL2/include` so `#include <SDL2/SDL.h>` resolves (`tools/link.py:88`) | **No** |
| G7 | compiler-rt builtins on the link line | Implicit — the NDK `clang++` driver adds them | nothing to add; the risk is *adding* stubs. See 5.4 | n/a |
| G8 | `app/src/main/jniLibs/armeabi-v7a/libsms_port.so` | **No** — no `jniLibs` dir in the repo, no Gradle task stages it | `cp build/libsms_port.so app/src/main/jniLibs/armeabi-v7a/` before `assembleDebug` | **No.** Packaging is manual (`docs/PROGRESS.md:433` says "packaged into the APK", but nothing does it) |
| G9 | `ext/sms_gx/src/gl_gles3_typedefs.h` | **Yes**, checked in (`patches/android/0002` adds it) — but it is *generated* | re-run after editing `SMS_GX_GL_FUNCS`: `ext/sms_gx/tools/gen_gles_typedefs.py --gles-header …/GLES3/gl3.h --gles-header …/GLES3/gl32.h` | **Yes** — `gen_gles_typedefs.py` (the brief's `tools/gen_gles_typedefs.py` path is also wrong: it is `ext/sms_gx/tools/`) |
| G10 | the decomp and its `orig/GC6E01/main.dol` | **No** — `pkmn-decomp` is a separate checkout at `c2684d5`, and its `orig/` ships empty (`docs/PROGRESS.md:145`) | player's own disc → `tools/extract-disc.mjs`; SHA-1 `870e8b9693ca780782d80f22a6a4572d8ba9458f` must match `config/GC6E01/config.yml` | **Yes** — the extractor; the disc is not distributable |
| G11 | the patched port tools themselves | **Partly** — `patches/android/0001..0016` exist but do not include G1–G3 | apply all 16, then G1, G2, G3 by hand | **No** |
| G12 | `COLO_ANDROID_API` vs the APK's `minSdk` | Inconsistent: the build uses `26` (`docs/HANDOFF.md:44`), the app declares `minSdk = 30` (`app/build.gradle.kts:20`) | patch `0001:65` says the API "must match the APK's minSdk"; it does not. Either raise the build to 30 or lower minSdk — but know which symbols you are compiling against | **No** |

### 8.1 The honest summary of G1–G3

The three changes that make the difference between "links" and "runs" — `-fPIC`, `PROVIDE_HIDDEN`,
`dso_local` stripping — are **all described in prose and none of them is in a patch.** A clean machine
that applies `patches/android/0001..0016` gets a build that produces an `ELF32 DYN ARM` shared object
that will **link and then misbehave at load** (data symbols rebased by the loader, so HSD registers
nothing). Section 5.2 explains the symptom; `docs/PROGRESS.md:333-338` is the measurement.

Whoever writes the next patch should write `0017` and put all three in it.

---

## 9. Reference: the ordered command list

Full build, from a clean checkout, with the environment of `docs/HANDOFF.md:38-44` already exported
(`DECOMP`, `COLO_TARGET=android`, `COLO_ANDROID_ABI=armv7`, `COLO_ANDROID_TC`, `COLO_ANDROID_SYSROOT`,
`COLO_ANDROID_API=26`, `COLO_CLANG`, `COLO_CLANG_INC`, `COLO_SDL_INC`, `COLO_SMS_GX_LIB`, `JOBS`):

```sh
# 0. the port tools, patched (once per clean machine)
for p in patches/android/*.patch; do git -C ../port apply "$p"; done
#    then G1/G2/G3 by hand (section 8) -- without these the core loads and misbehaves

# 1. mirror + symbols + unit lists + ninja file   (build.sh:18-28, run by hand)
python3 tools/cflags.py                                  # toolchain gate: clang 19+
python3 tools/colo-tools/manifest.py "$DECOMP" manifest.json
python3 tools/symbols.py "$DECOMP/config/GC6E01" build/syms_main.json
python3 tools/rels.py
python3 tools/units.py
python3 tools/unit_cache.py id
python3 tools/decomp_patch.py apply
python3 tools/gen_build.py                               # writes build/build.ninja

# 2. the game
ninja -C build -j"$JOBS" game

# 3. every call against every definition
python3 tools/check_calls.py

# 4. the renderer (SDL2 comes with it, statically)
[ -f build/sms_gx/build.ninja ] || cmake -G Ninja -S ext/sms_gx -B build/sms_gx \
  -DCMAKE_TOOLCHAIN_FILE="$COLO_ANDROID_TC/../build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=armeabi-v7a -DANDROID_PLATFORM=android-26 \
  -DCMAKE_BUILD_TYPE=RelWithDebInfo -DSMS_GX_BUILD_TESTS=OFF -DSMS_GX_VULKAN=OFF
ninja -C build/sms_gx -j"$JOBS"

# 5. the GBA core
[ -f build/gba_link/build.ninja ] || cmake -G Ninja -S ext/gba_link -B build/gba_link \
  -DCMAKE_TOOLCHAIN_FILE="$COLO_ANDROID_TC/../build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=armeabi-v7a -DANDROID_PLATFORM=android-26 \
  -DCMAKE_BUILD_TYPE=Release -DMARKDOWN=MARKDOWN-NOTFOUND
ninja -C build/gba_link -j"$JOBS" colo_gba mgba

# 6. the core
python3 tools/link.py                                    # -> build/libsms_port.so

# 7. prove it is the right shape
"$COLO_ANDROID_TC/bin/llvm-readelf" -h build/libsms_port.so     # ELF32 DYN ARM
"$COLO_ANDROID_TC/bin/llvm-readelf" -d build/libsms_port.so | grep -E 'NEEDED|TEXTREL'
```

Note that `build.sh` is **not** used and step 1 is `build.sh:18-28` transcribed: `build.sh` would also
run `tools/env.sh` (`build.sh:15`), which has no Android branch, and would run the CMake steps with
`$@` aimed at macOS (`build.sh:33-40`).

Fast loop, once built:

```sh
ninja -C build obj/<unit>.o        # one unit: IR, befx, assembly
ninja -C build/sms_gx              # renderer
python3 tools/link.py              # relink only
python3 tools/check_calls.py       # the one gate worth running every time
```
