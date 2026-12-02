# Android / arm64 port plan — Pokémon Colosseum native port (GC6E01)

Target repo: `/home/deck/workspace/pkmn-colosseum-full` (`git.softwareauralabs.com/chase/pokemon-colosseum`).
Renderer: `ext/sms_gx` (40,109 lines of `.cpp/.h/.inc` under `ext/sms_gx/src`).
Host layer: `host/` (11,420 lines across 37 files).

> **Correction noted.** The earlier target (`sms-pc-port-src`) is only the donor of `ext/sms_gx`
> (`sms-pc-port-src/platform/gx` == `pkmn-colosseum-full/ext/sms_gx/src`). All file:line citations
> below are from `pkmn-colosseum-full` unless a path says otherwise.

## 0. What this port actually is (the thing that decides the whole plan)

It is **not** an SDL/OpenGL application that happens to contain decompiled code. It is a
**console-memory-model runtime**: the decomp's C is compiled *natively to machine code*, and that
code runs against a 4 GiB window that mimics the GameCube's address space, with all game memory
kept big-endian and every pointer stored as a 32-bit word.

* `README.md:24-27` — "every game unit is compiled by clang for x86-64 with 32-bit pointers (the
  x32 data model), to LLVM IR. `tools/befix.py` then rewrites the IR: every load and store of a
  multi-byte value is byte-swapped (game memory stays big-endian), globals are mapped to their
  retail addresses, function pointers use retail addresses (indirect calls go through `colo_fn`, a
  table generated at link time), and hardware-register stores become calls."
* `host/colo.h:19, 39, 43-47` — `gptr` = `u32` guest address, `MEM1_BASE 0x80000000`, `COLO_BASE` = 1 TiB on
  arm64.
* `host/main.c:222-236` — MEM1 is `mmap`'d at `0x80000000` **and** at `0xC0000000` (uncached) **and**
  at `0x00010000` (physical view), plus scratch pages at `0xCC000000`/`0xE0000000`.
* `tools/cflags.py:51` — game units are compiled with `--target=x86_64-linux-gnux32 … -fno-pic
  -ffreestanding -nostdinc … -O0`; `tools/cc_unit.py:17-21` then lowers the fixed IR at `-O2` per
  target (`x86_64-linux-gnu`, `x86_64-w64-windows-gnu`, or `arm64-apple-macos11.0-elf`).
* Scale: **1,627** C units + 4 C++ + 11 hand-written assembly files (`tools/asm_c/`) + 25 REL
  modules, against a **61,576-line** decomp patch (`patches/pkmn-colosseum-port.patch`).

So an Android port is **an ABI/loader port**, not a windowing port. Three targets already exist
(Linux x32 ELF at a fixed address; Windows COFF at `0x20000000`; Apple-silicon arm64 ELF payload),
and the arm64 path is the template for Android — with two things that Apple allows and Android does not.

---

## A. `host/macos.c` and `host/win32.c`: every function, and which are OS-specific

Both files exist for the same reason, stated at `host/macos.c:1-2` and `host/win32.c:1-2`:
*"what Linux gives os.c, gsthread.c and main.c directly"*. The Linux build takes the plain POSIX
path everywhere; these two files supply the pieces Linux gets for free.

### `host/macos.c` (285 lines, `#ifdef __APPLE__` at line 21)

| Function | Lines | What it is | OS-specific? |
|---|---|---|---|
| `colo_macos_load_game(void)` | 52-105 | Maps the embedded ELF game image at its link address, fills the import slots, runs the image's constructors, reserves the low stack region first | **macOS-specific mechanism**, *concept is portable* — Android needs the same thing done differently (see Blocker) |
| `call_on(void* top, fn, arg)` (arm64) | 110-124 | Calls `fn` with `sp` switched to a low stack, `x19` keeps the old `sp` | **Arch-specific, not OS-specific** — reusable verbatim on Android arm64 |
| `call_on(...)` (x86_64) | 128-144 | Same, System V (`%rsp`/`%rbx`) | x86-only, irrelevant to Android arm64 |
| `run_setjmp`/`run_longjmp` + `t_run` | 146-156 | `_setjmp` on arm64 (clang has no `__builtin_setjmp` there) | Portable |
| `colo_run_on_stack(gptr, u32, fn, arg)` | 158-169 | Runs a function on a guest stack below 4 GiB and returns to the caller's stack | Portable (Android arm64 wants this exact file) |
| `colo_thread_exit(void)` | 171-175 | Leaves such a stack without unwinding | Portable |
| `colo_ctx_swap` / `colo_ctx_start` (arm64 asm) | 181-202 | Coroutine switch saving `x19-x30`, `d8-d15` | **Arch-specific, reusable on Android arm64** |
| `colo_ctx_make(ColoCtx*, …)` (arm64) | 204-213 | Builds a new context: `sp[0]=fn`, `sp[1]=arg`, `sp[11]=colo_ctx_start` as `x30` | Reusable |
| `colo_ctx_swap` / `colo_ctx_make` (x86_64) | 217-252 | Same for System V + `stmxcsr`/`fnstcw` | x86-only |
| `_colo_mem1_phys_reserve` (zerofill segment) | 256-263 | x86_64 only: reserves `__COLOLOW` so MEM1's physical view can be mapped | x86-only, macOS-specific |
| `colo_mmap_noreplace(addr, len, prot, flags, fd, off)` | 264-271 | `mmap` as a hint; reject any placement that is not exact (macOS has no `MAP_FIXED_NOREPLACE`) | **macOS-specific** — Android has `MAP_FIXED_NOREPLACE` |
| `colo_sleep_until(const struct timespec*)` | 275-284 | `clock_nanosleep` emulation (macOS has none) | **macOS-specific** — Android has `clock_nanosleep` |

Header: `host/macos.h:10-34` (declares exactly the above; `COLO_MEM1_PHYS_LO 0x00400000` at line 26
is x86_64-Mac only).

### `host/win32.c` (286 lines, `#ifdef _WIN32` at line 13)

| Function | Lines | What it is | OS-specific? |
|---|---|---|---|
| `colo_low_alloc(u32)` | 31-52 | Allocates the game's low memory out of `0x70000000..0x7FFE0000` with `VirtualAlloc` | **Windows-specific**; Linux/Android have the same job done by `host/os.c:128-147` |
| `low_reserve()` (constructor 101) | 53-56 | Reserves that region before anything else | Windows-specific |
| `call_on(...)` (Microsoft x64) | 69-83 | `rcx` arg, 32 bytes home space | x86-only |
| `colo_run_on_stack(...)` | 85-104 | Same as macOS **plus** TEB `StackBase`/`StackLimit` fix-up | Windows-specific (TEB) |
| `colo_thread_exit(void)` | 106-110 | `__builtin_longjmp`, never `ExitThread` (game code has no unwind tables) | Windows-specific |
| `colo_thread_create(...)` | 119-126 | pthread + switch to a low stack | **Windows-specific** (Linux: `os.c:38-42`) |
| `colo_ctx_swap`/`colo_ctx_start`/`colo_ctx_make` (x86 asm) | 131-176 | Coroutine switch incl. TEB bounds and `xmm6-15` | x86-only |
| `colo_sysv_memcpy/memmove/memset`, `colo_sysv_*` math (`F1`/`F2` lists) | 184-198 | The C-library calls the x86 backend emits itself, in System V + x32 sizes | x86-backend-specific |
| `colo_call16_win64` (asm) + `colo_vm_native_win64` | 207-256 | Calls a GS-VM native with 8 words + 8 floats under the MS x64 convention | Windows-specific (register-class problem) |
| `colo_sleep_until(...)` | 261-277 | High-resolution waitable timer | Windows-specific |
| `colo_win32_init(void)` | 280-285 | `timeBeginPeriod(1)`, unbuffered stderr | Windows-specific |

Header: `host/win32.h:10-24`.

**Shared (OS-independent) pieces that Android inherits unchanged:** `host/os.c` (GameCube threads,
interrupts, message queues on pthreads; `colo_low_alloc` at 128-147, thread creation at 38-42),
`host/dvd.c`, `host/card.c`, `host/audio.c` (SDL2), `host/vi.c`, `host/pad.cpp` (SDL2 game
controllers), `host/mtx.c`, `host/rel.c`, `host/thp.c`, `host/hdmodels.c`, `host/crash.c`.
So the *entire* per-OS surface for a fourth target is ~7 symbols plus one loader, not a
reimplementation.

---

## B. Every place `COLO_TARGET` is read (file:line)

| # | Site | What it does with it |
|---|---|---|
| 1 | `tools/env.sh:14` | `export COLO_TARGET=windows PYTHONUTF8=1` — the **only** place a non-default value is set |
| 2 | `tools/cflags.py:19` | `TARGET = os.environ.get('COLO_TARGET') or ('windows' if sys.platform in ('win32','cygwin','msys') else 'linux')`; then `WINDOWS = TARGET == 'windows'` (line 20) |
| 3 | `tools/link.py:27` | `WIN = (os.environ.get('COLO_TARGET') or ('windows' if sys.platform in (...) else 'linux')) == 'windows'` |
| 4 | `tools/unit_cache.py:86` | `digest(version.split(b'\n')[0], os.environ.get('COLO_TARGET') or sys.platform)` — in the cache key |
| 5 | `tools/cc_unit.py:7` | docstring only (the object format) |
| 6 | `tools/cflags.py:8` | docstring: "linux or windows" |

There is **no `android` value and no third branch anywhere**; `TARGET` is used as a boolean
(`WINDOWS`) in all three consumers. The target *architecture* is a separate, weaker knob:
`tools/cflags.py:21` `ARM64 = sys.platform == 'darwin' and os.environ.get('COLO_ARCH') == 'arm64'`,
which `tools/cc_unit.py:12` imports — so on an Android host `ARM64` is **False** and the build would
silently take the x32/x86 path. That single line is the main reason an Android branch cannot be
"just set `COLO_TARGET`".

Related gate, same problem: `tools/link.py:28` `MAC = not WIN and sys.platform == 'darwin'`, and
`tools/link.py:47` picks the ELF assembler target only inside `if MAC`.

---

## C. What `tools/env.sh` needs for an `android` branch

Facts an android branch must supply (each already exists for another target):

**1. Compiler.** Game units: clang 19+ (checked at `tools/cflags.py:68`
`#if __clang_major__ < 19`). Host code: `HOSTCC/HOSTCXX` come from `tools/link.py:50`
(`['gcc']`/`['g++']`), and would be the NDK's `aarch64-linux-android<api>-clang`. The NDK on this
machine: `/home/deck/android/sdk/ndk/26.3.11579264/toolchains/llvm/prebuilt/linux-x86_64`
(clang 17 — **below the port's clang-19 floor**, see "What I could not verify").

**2. Target triple.** Two different triples, which is the crux of the build:

* *IR stage* stays `--target=x86_64-linux-gnux32` (`tools/cflags.py:51`). This is deliberate: it is
  what gives 32-bit pointers and the x32 `va_list` the IR is written against. `befix.py` then
  rewrites the triple (`tools/befix.py:1199-1200`) and the data layout (`ARM64_LAYOUT`,
  `befix.py:959`) before the object is produced.
* *Lowering/assembly stage* on Apple silicon is `--target=arm64-apple-macos11.0-elf`
  (`tools/cc_unit.py:20-21`, `befix.py:958`). Android needs the same arm64 ABI with an ELF object:
  keeping `arm64-apple-macos11.0-elf` is the low-risk choice (the object is ELF either way, ld.lld
  links it), because `befix.py`'s arm64 pass has already been tuned to it. Changing it to
  `aarch64-linux-android` changes the variadic/`va_list` lowering, which `befix.py:1046-1059`
  hand-simulates.

**3. Sysroot.** `--sysroot=$NDK/toolchains/llvm/prebuilt/linux-x86_64/sysroot` and
`--target=aarch64-linux-android24` (or 26/29) for host code; game code needs `-nostdinc -isystem
<clang resource dir>/include` as today (`tools/cflags.py:50-55`), so the sysroot does **not** leak
into game units.

**4. SDL2.** `tools/link.py:82` chooses the SDL include dir per target:
`… if WIN else SDL_FW + '/Headers' if MAC else os.environ.get('COLO_SDL_INC') or '/usr/include/SDL2'`.
Android needs `COLO_SDL_INC` to point at an SDL2 built for `aarch64-linux-android` (only `SDL.h`,
`SDL_audio.h` usage: `host/audio.c:18`) and `-lSDL2` to resolve to `libSDL2.so` for Android at link
time. `ext/sms_gx` needs the same SDL2 through `find_package(SDL2)` or `SMS_SDL2_FRAMEWORK`
(`ext/sms_gx/CMakeLists.txt:106-110`).

**5. Vulkan.** Two switches, and they are independent:

* `SMS_GX_VULKAN=ON|OFF` (`ext/sms_gx/CMakeLists.txt:143`) — CMake also builds glslang
  (`tools/link.py:335-346` shows the three glslang `.a` files the Linux link adds, and
  `SMS_GX_VULKAN_BUILT` in the cache). For Android this is the *default* backend
  (`host/main.c:277` sets `SMS_GX_BACKEND=vulkan`), so "Vulkan off" is a deliberate downgrade.
* `SMS_GX_VULKAN=OFF` makes `link.py` skip `GX_LIBS`' glslang and print
  *"the game draws with OpenGL"* (`tools/link.py:346`) — i.e. Vulkan-off on Android forces the
  GLES3 work in section D.

**Concretely, the `env.sh` addition** (mirroring lines 13-27 and 28-44) needs: `COLO_TARGET=android`,
`COLO_CLANG` = NDK clang (pin ≥19), `COLO_CLANG_INC` = that clang's resource `include`,
`COLO_ARCH=aarch64`, `COLO_ANDROID_API=24`, `COLO_SYSROOT=$NDK/…/sysroot`, `COLO_SDL_INC`,
`COLO_HOSTCC/HOSTCXX`, and `COLO_ANDROID_NDK` for the CMake toolchain file — ~25 lines, plus a
matching `ANDROID` boolean in `cflags.py`/`link.py` (~10 lines) and an `ARM64` predicate that is not
`sys.platform == 'darwin'` (~2 lines).

---

## D. The renderer's GL requirements, as seen from `ext/sms_gx`

### D.1 What is asked for today

| What | Where |
|---|---|
| Desktop GL **3.3 core** attribute set (unconditional inside the SDL2 window path) | `ext/sms_gx/src/gx_platform.cpp:624-628` |
| `SDL_WINDOW_OPENGL` + `SDL_GL_CreateContext`, hard failure "OpenGL 3.3 core context failed" | `gx_platform.cpp:671-673`, `712-720` |
| Context moved to a dedicated GL thread via `SDL_GL_MakeCurrent` from another thread | `gx_platform.cpp:848-855` |
| Headless path: `EGL_OPENGL_API`, `EGL_OPENGL_BIT`, `EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT` 3.3 | `gx_platform.cpp:952-960` |
| GLSL `#version 330 core` shader sources | 18 sites in 4 files (below) |
| A single `getproc`-based loader for **111** entry points + 5 optional | `src/gl_funcs.h:9-85` (core), `87-89` (optional), `src/gl_loader.cpp:66-71` |
| No GLES awareness at all | `grep -rn "__ANDROID__" ext/sms_gx` → only `third_party/KHR/khrplatform.h:110`; there is no `SMS_GX_HAVE_GLES` |

`EGL/EGL_OPENGL_API` (`gx_platform.cpp:953`) does not exist as a working API on Android: EGL there
binds `EGL_OPENGL_ES_API`, and `eglCreateContext` with `EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT` fails.
So the existing EGL path is Linux/Mesa-only, and on Android the choice is **SDL2 + Vulkan**
(recommended, it is already the default backend) or **SDL2 + GLES3** (new work, section D.3).

### D.2 Quantified desktop-GL surface (the GLES3 gap)

Counted over `ext/sms_gx/src` (`.cpp/.h/.inc`), descriptor set = `glGenVertexArrays`,
`glBindVertexArray`, `glDrawElementsBaseVertex`, `glMultiDrawElementsBaseVertex`,
`glBindFragDataLocation`, `glClearDepth(`, `glDepthRange(`, `glPointSize(`, `glLineWidth(`,
`glLogicOp(`, `glTexStorage2D`, `glMapBufferRange`, `glTexImage2D`, `glCompressedTexImage2D`,
`glGenerateMipmap`, `glRenderbufferStorageMultisample`, `glFenceSync`, `glGetStringi`,
`glGetTexImage`, `#version 330`:

* **119** total occurrences in 9 files.
* **94** real call sites in **7** files (the other 25 are the loader table
  `src/gl_funcs.h:9-89` / `src/gl_loader.cpp`, and `src/vk/glvk_draw.cpp:1652-1661` + `src/vk/glvk_impl.h`, which are the
  Vulkan *emulation* of these very functions — proof the surface is already shimmied once).
* **18** `#version 330` lines in **4** files.

Top 5 files by density (files with ≥5 hits, hits per 1,000 lines):

| File | hits | lines | hits/kLOC |
|---|---|---|---|
| `ext/sms_gx/src/gx_mod_layer.cpp` | 9 | 329 | **27.4** |
| `ext/sms_gx/src/gx_render.cpp` | 57 | 3,947 | **14.4** |
| `ext/sms_gx/src/gx_texture.cpp` | 7 | 966 | **7.2** |
| `ext/sms_gx/src/gx_hires.cpp` | 12 | 1,838 | **6.5** |
| `ext/sms_gx/src/gx_shader.cpp` | 6 | 1,204 | **5.0** |

(`gx_hdr.cpp` 2 hits/992 lines = 2.0; `gx_glcache.h` 1/89 = 11.2, excluded for n<5.)

What specifically breaks under GLES 3.0 / 3.1 / 3.2:

| API | ES status | Sites |
|---|---|---|
| `glClearDepth` | **absent** (only `glClearDepthf`) | `gx_render.cpp:1312`, `gx_render.cpp:2841` |
| `glPointSize` | **absent** (point size is a VS output in ES) | `gx_render.cpp:1809` |
| `glLogicOp` | **absent from every GLES version** | `gx_render.cpp:1784` |
| `glBindFragDataLocation` | **absent** (ES uses `layout(location=)` on the FS output) | `gx_render.cpp:436`, `gx_shader.cpp:586`, `gx_hires.cpp:1624` |
| `glDrawElementsBaseVertex` | ES **3.2** only | `gx_render.cpp:2679, 2684, 2700` |
| `glMultiDrawElementsBaseVertex` | **absent from GLES 3.2** → must become a loop | `gx_render.cpp:2711` |
| `glDepthRange` | `glDepthRangef` only | in the loader table only today |
| `layout(early_fragment_tests)` | GLSL ES **3.10** + `GL_EXT_…`; already gated on extension presence, so it self-disables | `gx_shader.cpp:52`, `gx_shader.cpp:343` |
| `#version 330 core` | → `#version 300 es` **plus** `precision highp float; precision highp int;` in the FS header | `gx_shader.cpp:106`, `gx_shader.cpp:282`, + 16 more |
| `layout(std140) uniform XFBlock { uvec4 xf[184]; }` | OK in ES 3.0 (2,944 B block) | `gx_shader.cpp:107` |
| `gl_ClipDistance[0..1]` | OK in ES 3.0 (VS) | `gx_shader.cpp:190-191` |
| `glTexImage2D(…, GL_RGBA8, …)` | OK (sized internal format) | `gx_texture.cpp:609, 662, 699, 737, 828` |
| `GL_BGRA` as a read format | **invalid in ES** | `gx_hdr.cpp:601` |
| `glMapBufferRange`, `glFenceSync`, `glGetStringi`, `glRenderbufferStorageMultisample`, `glTexStorage2D`, `glGenerateMipmap` | core ES 3.0 | 15/12/8/7/3/8 hits |

And one structural point that makes all of the above mandatory-together: `gl::load()` treats **all
111** entry points as required (`gl_loader.cpp:66-71` logs `GL entry point missing: %s` and sets
`ok = false`), and `GXPC_Init` returns 0 on that (`gx_render.cpp:3328-3329`). So a GLES context does
not reach "some things are wrong" — it fails to initialise at all until the loader has a GLES branch.

Bottom line: **~94 call sites / 7 files + 18 shader version lines**. A GLES3 first frame is a
*bounded* job (a `SMS_GX_HAVE_GLES` block in `gl_loader.cpp` + 6–8 shims + a shader preamble
switch), **but it is strictly optional**: the Vulkan backend that ships by default
(`host/main.c:277`) never touches any of it, and `SDL_Vulkan_CreateSurface`
(`src/vk/glvk_device.cpp:940`) is the one call that Android's SDL2 implements natively
(`VK_KHR_android_surface`). The GL thread (`gx_platform.cpp:848-855`) exists for every backend and
needs no change: `vk/` and `mtl/` just start it with an empty bind lambda.

---

## E. Answers to the original question list, against this repo

### 1. Window / GL context creation — every site

| Site | Behind a macro? |
|---|---|
| `gx_platform.cpp:592` `bool openWindow(float, bool vulkan, bool metal)` | whole body under `#ifdef SMS_GX_HAVE_SDL2` (`gx_platform.cpp:41-52`, `170`) |
| `gx_platform.cpp:615` `SDL_Init(VIDEO|EVENTS|GAMECONTROLLER)` | SDL2 |
| `gx_platform.cpp:624-628` `SDL_GL_SetAttribute(3,3,CORE)` | SDL2, **unconditional inside** (guarded only by `!native`) |
| `gx_platform.cpp:671` `SDL_CreateWindow` | SDL2 |
| `gx_platform.cpp:712` `SDL_GL_CreateContext` | SDL2 |
| `gx_platform.cpp:866` `SDL_Vulkan_CreateSurface` (in `vk/glvk_device.cpp:940`) | `SMS_GX_HAVE_VULKAN` + SDL2 |
| `gx_platform.cpp:952-960` `eglBindAPI/eglChooseConfig/eglCreateContext` (3.3 **core**) | `#ifdef SMS_GX_HAVE_EGL` (line 947) |
| `gx_platform.cpp:969` `openHeadless` (EGL device / surfaceless) | `SMS_GX_HAVE_EGL` |
| `gx_platform.cpp:1004` `openHeadlessVulkan`, `1020` `openHeadlessMetal` | `SMS_GX_HAVE_VULKAN` / `SMS_GX_HAVE_METAL` |
| `ext/sms_gx/CMakeLists.txt:108 / 123 / 281 / 298` | set `SMS_GX_HAVE_SDL2 / _EGL / _VULKAN / _METAL` |

No GLX/WGL anywhere (the loader links no GL library at all: `src/gl_funcs.h:1-3`).

### 2. Desktop-only GL — see section D.2 (94 call sites, 7 files, 18 `#version 330`).

### 3. Files opened by path, and the asset root

There **is** a single root, and it is one variable plus one function:

* `host/main.c:179-187` `find_disc(void)` — decides where the game content comes from, in order:
  `getenv("COLO_DISC")` → bundled `disc.iso` (`colo_bundle_find`) → `rom/GC6E01.iso` →
  `rom/Pokemon Colosseum (USA).iso` → `../rom/…`.
* `host/main.c:197` `disc_path = argc > 1 && argv[1][0] != '-' ? argv[1] : find_disc();`
  → `colo_disc_open(disc_path)` (`main.c:198`).
* `host/dvd.c:61-69` `colo_disc_open()` is the only place a content file is `fopen`'d (
  `disc = fopen(path, "rb")`); everything else (DOL, REL, FST, textures, HD packs, movies) is read
  through `colo_disc_read` / `colo_fst_*` / `colo_bundle_pread`.
* `host/bundle.c:1-8, 32-50` — a standalone executable carries files appended to itself and reads
  them with `pread` **from its own path**; on Android the "executable" is the `.so`, so this needs
  `dladdr`-based re-aiming or a plain `COLO_DISC` path.

Everything else opened by path is *host-side optional content or debug*, not game assets:
`host/gba.c:369` (GBA BIOS/ROM), `host/hdmodels.c`, `host/hdfont.c` (compiled-in via `.incbin`),
`host/pad.cpp:461` (`gamecontrollerdb.txt`), `host/pad.cpp:13` + `host/settings*` (same dir),
`host/crash.c` (its own logs), `host/audio.c:22` (`COLO_AUDIO_WAV`), `host/test.c`.

Android mapping: `COLO_DISC` → a file under `SDL_AndroidGetInternalStoragePath()` (or a SAF-imported
copy), and `bundle` → disabled. That is a **1-file, ~30-line** change, because the root already
funnels through `colo_disc_open`.

### 4. Threading, JVM attach, fork/exec

* pthreads everywhere: `host/os.c:38-42` (`pthread_create`), `host/audio.c:24, 33`,
  `host/gba.c`, `host/os.c:840-861` (`colo_os_start`: boot thread + retrace thread + async thread).
* `std::thread` only inside the renderer: `ext/sms_gx/src/gx_glthread.cpp:10, 39`
  (`std::thread* s_thread`), with `std::mutex`/`std::condition_variable`.
* Coroutines: `ucontext` on Linux (`host/gsthread.c:27-30`, `typedef ucontext_t CoCtx`) and hand-written
  `colo_ctx_swap` on Windows/macOS (`gsthread.c:18-23`). **Bionic has no `ucontext` routines at all:**
  in NDK 26.3.11579264, `…/sysroot/usr/include/ucontext.h` is only `#include <sys/ucontext.h>`, and
  `sys/ucontext.h` declares the struct for signal handlers but **no** `getcontext`/`makecontext`/
  `swapcontext`/`setcontext`. So `host/gsthread.c`'s Linux path does not compile on Android; the
  `COLO_CTX` path (`gsthread.c:18-23`) plus `macos.c:181-213`'s arm64 `colo_ctx_swap`/`colo_ctx_make`
  is the fix, and it is already written.
* **No JVM / attach expectations anywhere** (`grep -rn "JNI\|JavaVM"` → nothing). If the app uses
  `NativeActivity`/`SDL_main`, no Java threads are needed at all.
* **fork/exec: yes, twice, both non-essential.** `host/main.c` has none; `platform/port_runtime.cpp`
  in the *donor* repo had `fork()+execvp()` for crash symbolisation, but this repo's `host/crash.c`
  does not (`grep fork host/` → 0 hits). The only process-spawning constructs here are
  `posix_spawn`-free: `grep -rn "fork(\|execv" host/` → none. Android-safe.

### 5. Input

* SDL2 game controllers, by name: `host/pad.cpp:175, 202, 209-240, 347-349` (`SDL_GameController*`,
  `SDL_GameControllerRumble`), mappings from `gamecontrollerdb.txt` (`pad.cpp:461`).
* Events arrive through the renderer: `host/pad.cpp:53` declares
  `sms_gx_set_event_callback(void (*cb)(const union SDL_Event*))`, registered at `pad.cpp:476`;
  sampled once per VI retrace (`host/vi.c:26` calls `colo_pad_sample()`).
* A second, optional path reads USB GameCube adapters with raw `ioctl`/`open`/`dlopen` — and it is
  **already Android-aware**: `host/gc_adapter.cpp:34`
  `#elif (defined(__linux__) && !defined(__ANDROID__)) || defined(__APPLE__)` guards `GCAD_POSIX`
  (`/dev/input`, `ioctl`, `libusb` via `dlopen` at line 732). On Android it compiles to nothing.
* **What a touch overlay must synthesise:** a gamepad, not keys. The cheapest correct route is
  SDL's virtual joystick (`SDL_JoystickAttachVirtual`), which makes `pad.cpp:221`
  `SDL_GameControllerOpen()` succeed and needs **zero** port changes; a Java `SurfaceView` overlay
  then just calls `SDL_JoystickSetVirtualAxis/Button`. The alternative (synthesising
  `sdl::CAXIS`/`CBUTTONDOWN` events into `on_event`) duplicates SDL's own mapping and is *not*
  recommended. Guard: `SDL_GameControllerAddMappingsFromFile` (`pad.cpp:461`) can fail silently on
  Android — bundle `gamecontrollerdb.txt` as an asset and pass its extracted path.

### 6. The decomp's `configure.py` and the target triple

The decomp checkout for *this* port is not present (`/home/deck/workspace/pkmn-colosseum-full/../pkmn-colosseum`
does not exist; only the sparse `/home/deck/workspace/pkmn-colosseum-src`, which *is* the Pokémon
Colosseum decomp and *does* have `configure.py`, 600,152 bytes). Checked against that file:

* It contains **no clang and no host triple at all**. The compiler is Metrowerks CodeWarrior for
  PowerPC, selected by config, not by a triple:

```python
# pokemon-colosseum/configure.py:412-435
# Base CodeWarrior flags, common to most GC games. Per-object overrides live in
# the libs/objects below. The byte-match linker is GC/1.2.5n (see ra/mwldeppc.exe).
config.linker_version = "GC/1.2.5n"

cflags_base = [
    "-nodefaults",
    "-proc gekko",
    "-align powerpc",
    "-enum int",
    "-fp hard",
    …
]
```

* `--compilers` only points at a *directory* of prebuilt mwcc binaries
  (`configure.py:69-72`, `config.compilers_path = args.compilers` at line 166, downloaded by tag
  from `config.compilers_tag = "20251118"` at line 153).
* Therefore: **`configure.py` neither hardcodes nor permits an arbitrary clang.** It is not part of
  the host build at all — the port only consumes its output (`config/GC6E01/**/symbols.txt` via
  `tools/rels.py:20`, and `orig/GC6E01/…`), and `build.sh:9-10` documents that the decomp must have
  had `ninja build.ninja` run once. The compiler that matters for Android is in
  `tools/cflags.py:51` and `tools/cc_unit.py:17-21`, and it is a *port* tool, not a decomp one.

---

## F. The 8 work items, in build order

Estimates are added/changed lines in this repo. "P0" = nothing builds/runs without it.

| # | Item | Files touched | Est. size | Why this order |
|---|---|---|---|---|
| **P0** | **Android target plumbing**: `COLO_TARGET=android` + a real `ARM64`/`AARCH64` predicate (not `sys.platform=='darwin'`), NDK clang (`COLO_CLANG`/`COLO_CLANG_INC`), `--target=aarch64-linux-android24` for the *lowering* stage while the IR stage keeps `x86_64-linux-gnux32`, `COLO_ARCH=aarch64`, sysroot/api, `COLO_SDL_INC`, `aarch64` in `unit_cache` keys | `tools/env.sh`, `tools/cflags.py:19-21`, `tools/cc_unit.py:12-21`, `tools/link.py:27-50,82`, `tools/unit_cache.py:86` | 5 files, **~220 lines** | Everything else is gated on the 1,627 units compiling and linking for arm64 |
| **P1** | **VA window**: make `COLO_BASE` an Android-legal constant (< 39-bit limit) instead of 1 TiB; keep `befix.py`'s `COLO_BASE`, `ARM64_LAYOUT`, and `link_macos.py`'s `--image-base` in lockstep; add the `#elif defined(__ANDROID__)&&defined(__aarch64__)` branch to `colo.h` | `host/colo.h:43-47`, `tools/befix.py:958-960`, `tools/link_macos.py:31,74` (→ generalise to `link_android.py`) | 3-4 files, **~25 lines** + one 40-line mmap probe | Decides every address in the image; must be settled before the loader is written |
| **P2** | **`host/android.c`**: the loader — reserve the low region, map the game image at `COLO_BASE+0x20000000` (from a file-backed or memfd mapping) and make its code executable, fill `colo_imp_tab`, run constructors, map MEM1 + its two mirrors, `colo_low_alloc` region, `colo_sleep_until` (`clock_nanosleep`), logcat `colo_log` | new `host/android.c`, `host/android.h`, `tools/link.py` (image packaging), `ext/sms_gx` link inputs | 1 new file **~520 lines**, 2 headers/edits | This is the blocker (section G); it is the gate to "any game code runs" |
| **P3** | **Coroutines / low stacks on arm64 Android**: define `COLO_CTX` for `__ANDROID__`, move `macos.c`'s arm64 `colo_ctx_swap`/`colo_ctx_make`/`call_on`/`colo_run_on_stack`/`colo_thread_exit` (`macos.c:110-213`) into `android.c`; the bionic `ucontext` path cannot be used (see below) | `host/gsthread.c:18-30` (3 lines), `host/android.c` (from P2) | **~140 lines** (mostly copied asm) | The whole GS engine + every OSThread depends on it; cheap, unblocks all game code |
| **P4** | **Entry point**: `main()` → `SDL_main` for Android (`SDL_SetMainReady`, `-lSDL2main`), drop `argv`/`rom/` probing, `find_disc()` from `SDL_AndroidGetInternalStoragePath()`, no `execinfo`/`backtrace` (API 33), no `prctl(PR_SET_PTRACER)`, stable-storage write for `card.c` | `host/main.c:8-26, 179-201, 260-299`, new `host/android_main.c` | **~150 lines** | Needed before the game can boot at all; independent of P2/P3 once they exist |
| **P5** | **Renderer for Android**: CMake toolchain for the NDK, `SMS_GX_VULKAN=ON` with glslang built for `aarch64-linux-android`, SDL2 for Android, `SMS_GX_METAL=OFF`, `SMS_GX_HAVE_EGL` unreachable (its `EGL_OPENGL_API`/core-3.3 context cannot exist on Android) | `ext/sms_gx/CMakeLists.txt:100-300`, new `cmake/android.toolchain.cmake`, `tools/link.py:335-346` | **~160 lines** | First frame comes from Vulkan; do not touch GL yet |
| **P6** | **Pad + touch overlay**: SDL virtual joystick (`SDL_JoystickAttachVirtual`) so `pad.cpp:221` opens a controller; Java/Kotlin overlay iOS-style triggers → virtual axes/buttons; bundle `gamecontrollerdb.txt` | `host/pad.cpp:440-480`, new `android/app/…/TouchPad.java` (outside this repo) | **~180 lines** (60 C, 120 Java) | Playable, not boot-blocking |
| **P7** | **Audio + saves + HD content paths**: SDL2 audio already builds on Android (`host/audio.c:18, 24, 33, 60`), so this is device-open timing/buffer tuning, `AAudio` if SDL's backend misbehaves, and `card.c`/`bundle.c` path root | `host/audio.c:100-180`, `host/card.c`, `host/bundle.c:32-60` | **~120 lines** | Last for a first frame; audio is the top "it works but feels wrong" item |
| **P8** *(optional)* | **GLES3 backend** if Vulkan must be dropped: `SMS_GX_HAVE_GLES`, ES30 loader block, 6 shims, shader preamble switch, `GL_BGRA` readback fix | `gl_loader.cpp`, `gl_funcs.h`, `gx_shader.cpp:106,282,586`, `gx_render.cpp:436,1312,1784,1809,2679-2711`, `gx_hires.cpp:1624`, `gx_hdr.cpp:601` | 7 files, **~380 lines** | Deliberately last: it is a large diff for a worse path than the one already shipped |

---

## G. The single hardest blocker

**The port executes its game code out of a memory image that it maps at a chosen address**
— and Android only lets an app execute code that the dynamic linker mapped from the APK's
`lib/<abi>/` directory.

Evidence that the fixed-address, self-mapped image *is* the architecture (not an implementation detail):

* `tools/link_macos.py:74` — the game is one ELF image with a **fixed** base:
  `LLD_FLAGS = ['--image-base=0x%X' % (BASE + 0x20000000), …]`, `BASE = 1 << 40` (line 31).
* `tools/link_macos.py:66-71` — every game **data** symbol is emitted at `BASE + <retail address>`
  into `syms_elf.ld`; the code addresses retail `0x80xxxxxx` and expects its globals there. The data
  cannot be relocated by a normal loader, so the image cannot become an ordinary `.so`.
* `host/macos.c:78-83` — `mmap` the image at `lo` (`PROT_READ|PROT_WRITE`), copy the segments in,
  then `host/macos.c:93-102`: `sys_icache_invalidate` + `mprotect(…, PROT_READ | PROT_EXEC)`.
* `host/colo.h:44` — `COLO_BASE 0x10000000000ull /* 1 TiB, far above what the system maps */`, and
  `host/main.c:242-245` maps MEM1 **mirrors** at `COLO_BASE ± …` — three more fixed addresses.
* Linux does the same thing with the linker instead of a blob: `tools/link.py:361`
  `g++ -no-pie -Wl,-Ttext-segment=0x20000000 … -Wl,--allow-multiple-definition`.

Why Android is different, in two independent ways:

1. **No fixed-address executable.** An APK's native code must be a `ET_DYN` shared object in
   `lib/arm64-v8a/`, mapped by `linker64` at a randomized base. `dlopen` will not honour
   `+0x20000000`. So the image has to be carried as data and mapped by hand — exactly what
   `macos.c` does — and that mapping is not file-backed from `lib/`.
2. **W^X.** Android 10+ (targetSdk ≥ 29) forbids making private/anonymous memory executable for app
   processes, and denies `execute` on files in the app's data directory. `macos.c:78-98`'s
   `mmap(anon, RW)` → `mprotect(RX)` is precisely the pattern that is refused.

Secondary but provable, and cheap to fix once (1) has a home:

* `COLO_BASE = 1 TiB` (`host/colo.h:44`, `tools/befix.py:960`) does not fit a 39-bit user VA
  (`0x10000000000` = 1,099,511,627,776 > `0x8000000000` = 549,755,813,888), which is what most
  arm64 Android kernels ship. Every candidate base from 4 GiB to 32 GiB does fit (the highest use is
  `BASE + 0x100000000 + 0x2000000`), so this is a constant change, not a redesign.

The two candidate mechanisms, in the order I would test them (neither is verifiable from source —
see H):

* **(a) file-backed image in `lib/`.** Ship the linked image as an extra `.so` in
  `lib/arm64-v8a/` so it is installed file-backed and executable, `dlopen` it for the mapping the
  linker makes, and then re-`mmap` the *same file* with `MAP_PRIVATE|MAP_FIXED` at
  `COLO_BASE+0x20000000`. Requires `p_vaddr` rewriting (or a `--image-base=0` image plus a fixed
  remap) and proves SELinux allows `file:execute`/`map` on an APK lib for a second mapping.
* **(b) `memfd` + `PROT_EXEC`.** `memfd_create` (API 30; `SYS_memfd_create` via `syscall` below
  that — the donor code already does this: `sms-pc-port-src/platform/port_runtime.cpp:219`) then
  `mmap` at the fixed address, copy, `mprotect(RX)`. This is the "dual mapping" trick ART's JIT uses.

**Decisive 40-line probe** (do this before writing P2): an NDK `aarch64` binary that
`memfd_create`s 64 KiB, writes `ret`, `mmap`s it at `COLO_BASE+0x20000000`, `mprotect`s RX, calls it;
then the same from a file in `getFilesDir()` and from a file in `lib/`. Whichever works decides
P2's shape. If both fail, the fallback is a **MegaWAD-style split**: link the game's *code* as a real
`.so` (address-independent, called through `colo_fn`, which already exists at
`tools/link.py:288-303`) and keep only *data* in the fixed window — that is a P1/P2 redesign worth
~800 lines and it invalidates `syms_elf.ld`'s "code and data together" assumption
(`link_macos.py:65-71`).

---

## H. What I could not verify

* **The Android W^X / SELinux verdict itself.** No device or emulator was available, and it is OS
  policy, not source. *(a)* and *(b)* in section G are both unverified; the probe above is the
  test. Everything else in G is quoted from this repo.
* **The decomp checkout.** `DECOMP` (default `../pkmn-colosseum`, `tools/env.sh:8`) does not exist
  next to `/home/deck/workspace/pkmn-colosseum-full`. The `configure.py` quotes in section E6 come
  from the sparse clone at `/home/deck/workspace/pkmn-colosseum-src` (same project, `configure.py`
  read directly). `build/mirror`, `build/units.json`, `build/syms_main.json`, `build/game_objs.json`
  and the 1,627-unit count derive from `tools/decomp_manifest.json.gz` + `tools/units.py`'s filters,
  not from a real build. **No build was executed** — the NDK's clang is 17 and the port requires
  clang ≥ 19 (`tools/cflags.py:68`), so `tools/cflags.py`'s self-check would fail here.
* **`arm64-apple-macos11.0-elf` vs Android's AAPCS64.** I did not verify that `befix.py`'s arm64
  pass (which hand-simulates the x32 `va_list` at `befix.py:1046-1059` and assumes Apple's
  "all variadic arguments on the stack") is correct when the *host* is built with the NDK's
  `aarch64-linux-android` compiler. The image and the host meet only through `colo_imp_tab`
  (`link_macos.py:80-87`) and `colo_fn`, so the risk is confined to variadic host calls
  (`OSReport`, `GSlogWrite`, `sprintf` — `befix.py:963-966`), but it is unverified.
* **Whether `SDL_PumpEvents`/`SDL_GL_SwapWindow` are safe from the port's non-main threads on
  Android.** On Linux they are: the boot thread is its own pthread (`host/os.c:856-861`, the
  `#else` branch), the renderer's GL thread is another (`gx_glthread.cpp:39`), and present happens
  on the game's thread. Only macOS forces the main thread (`host/os.c:853-861`). Android's SDL2
  backend may not tolerate this — untested.
* **Vulkan on Android end-to-end.** `SDL_Vulkan_CreateSurface` (`vk/glvk_device.cpp:940`) is
  Android-capable, but glslang for the NDK, swapchain/`VK_PRESENT_MODE` choices and the
  `SMS_GX_VULKAN_BUILT` cache probe (`tools/link.py:337-343`) were not exercised.
* **16 KB page size** (Android 15 requirement for new apps) vs the image's `-z max-page-size=0x4000`
  (`link_macos.py:74`, 4 KB) and `mprotect` block granularity in `macos.c:96-98` — not checked.
* **The gles3_occurrences count's exactness** depends on my descriptor set (section D.2). Counted
  with Python over `ext/sms_gx/src`: 119 raw, 94 call sites. A different descriptor set gives a
  different number; the per-file table is the auditable part.
* **Performance.** 1,627 units compiled `-O0` → `-O2` per target; no measurement of arm64 Android
  frame cost exists, and the port's own default is 4× internal resolution + 60 fps
  (`host/main.c:279`), which is a poor default for a phone.
