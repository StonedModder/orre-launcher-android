# 2026-12-01 — the core builds from source on a clean machine

The repo's own README says no build in it contains the native core. This session produced one, from
the decomp and the disc, on a host that had none of the toolchain. Everything below is a command
that ran.

## What was built

| Artifact | Bytes | Verified property |
| --- | --- | --- |
| `build/libsms_port.so` | 29,282,708 | `ELF 32-bit LSB shared object, ARM, EABI5, for Android 26`; **TEXTREL: none**; 12,826 exported functions; `SDL_main` and `JNI_OnLoad` present |
| `build/sms_gx_android/libsms_gx.a` | 13,536,386 | 297/297 targets, GLES3, armeabi-v7a |
| `build/gba_link/libcolo_gba.a` + `mgba/libmgba.a` | 64,032 + 5,532,882 | 109/109 targets |
| `build/sms_gx/_sdl2-build/libSDL2.a` | 7,463,544 | 263/263, Android video backend |
| `app/build/outputs/apk/debug/app-debug.apk` | 69,056,014 | BUILD SUCCESSFUL; contains `lib/armeabi-v7a/libsms_port.so` at the exact byte size above |

`NEEDED` is exactly the nine system libraries: `libEGL libGLESv3 libGLESv1_CM libOpenSLES liblog
libandroid libdl libm libc`.

## Pipeline results

| Stage | Result |
| --- | --- |
| decomp `configure.py --no-progress` | exit 0, `build.ninja` written |
| `main.dol` from the Thor's SD-card ISO | SHA-1 `870e8b9693ca780782d80f22a6a4572d8ba9458f` — **matches** `config/GC6E01/config.yml` |
| `ninja -C build game` | **3,264/3,264**, 0 failures, 1,632 objects |
| `check_calls.py` | "every call agrees with its definition (34 allowed)" |
| `tools/link.py` | linked (after the two fixes below) |
| `./gradlew :app:assembleDebug` | **BUILD SUCCESSFUL in 58s** |

## Two fixes the patch series was missing

Both are recorded in `docs/HANDOFF.md` as work done on the deck, but neither was in
`patches/android/`. Without them the link fails, which is why the repo could not reproduce its own
core.

1. **`-fPIC` in the lowering stage** — `tools/cc_unit.py:26` had `-fno-pic` for `ANDROID`, producing
   `ld.lld: error: relocation R_ARM_ABS32 cannot be used against symbol 'lbl_80478DC0'; recompile with -fPIC`.
2. **Strip `dso_local` from the rewritten IR** — with `-fPIC` alone the error becomes
   `R_ARM_REL32` against a pinned address, because `befix.py` marks the game's symbols local.
   `cc_unit.py` now drops ` dso_local ` from the `befix.py` output so the access goes through the GOT.

## Host prerequisites that were missing

* **NDK r29 (clang 21)** — `tools/cflags.py` emits `#error clang 19 or newer is needed`, and the
  installed r27 ships clang 18.0.3. Installed with `sdkmanager "ndk;29.0.14206865"`.
* **A `patch` binary** — `tools/decomp_patch.py` shells out to `patch -p1 -F0 --binary`, which this
  image does not have (`brew install patch` produced nothing). `~/bin/patch` translates that call
  onto `git apply`.
* **`ninja` by absolute path** — it is `/var/home/ps5/tools/ninja`, not on `PATH`.
* **`tools/extract-maindol.py`** (new) — the decomp's `orig/GC6E01/` ships empty and no extractor
  existed in the repo. The FST walk misses `sys/main.dol` on this disc, so it sizes the DOL from its
  own section header instead.

## The patch series' base

Written against a tree that no longer exists upstream. Tested cumulatively against every commit
between 2026-11-04 and 2026-11-12, it applies cleanest on **`ff4ac19`**. On that base `0002` and
`0005` are superseded by `0016` (applying them first makes `0016` conflict), `0003` is the unused
Vulkan backend, and the other 13 apply cleanly.

## Diagnostic added to the renderer

`ext/sms_gx/src/gx_render.cpp`, `StreamBuffer::init`, now logs which upload path is live:

```
stream: glBufferStorage=yes persistent map ON (201326592 bytes)
```

or `... FAILED ... — falling back to a map per batch`. Per `docs/android-port/02-perf-60fps.md`
this one line decides the 60 fps fix: the fallback maps and unmaps per batch and forces a driver
fence each time, which is what produces both hot symbols in the profile.

## Not yet done

* **Nothing has run on the Thor this session.** The APK is built but not installed: the previously
  installed build was signed with a different debug key (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`), so it
  was uninstalled — which cleared the package but left a PackageManager record that needs a reboot.
  The device rebooted and wireless debugging did not come back, so adb is offline.
* **The player's save was backed up before the uninstall**: `card-a.mcr`, 524,288 bytes, SHA-1
  `06b3f32eb055fbde146eb093e4f33116af2b131d`, held at `card-a-SAFE.mcr` on the build host. The app's
  `files/` directory survived the uninstall (`card-a.mcr`, `disc.iso`, `disc.json` all still listed).
* No `stats:` line and no `stream:` line have been read, so the 60 fps fix is still unproven on
  hardware.

## On the Thor: it now boots the DOL, and stops at the first game call

Installed and launched on the AYN Thor. The boot chain, read from logcat, in order — each step is a
bug that had to be fixed before the next one appeared:

| Step | Log line | What it proved / what was wrong |
| --- | --- | --- |
| 1 | *(nothing)* | Both loggers wrote only to `stderr`, which Android discards. `colo_log` (`host/main.c:33`) and `logmsg` (`ext/sms_gx/src/gx_fifo.cpp:46`) now use `__android_log_print`. |
| 2 | `stub: __aeabi_memcpy` | The stub generator in `tools/link.py` claimed compiler-rt's builtins and returned 0, so memcpy copied nothing. Builtins are now excluded from stubbing; stubs fell 142 → 103 and `__aeabi_memcpy` resolves to real code. |
| 3 | `DOL loaded, bss ends at 8047e738` / `arena 8047e740-81700000` / `fixups: 44` | MEM1, the DOL and the fixups are correct on device. |
| 4 | `low_alloc 70020000 failed ... File exists` | `COLO_LOW_BASE` is 0x70000000, and **ART's boot images (`boot.art`, `boot.oat`, `boot.vdex`) are mapped at 0x70104000+** in a 32-bit process. The region is now chosen at runtime from the largest free run below MEM1 — `low region: 52c00000-70104000 (469 MiB free)`. |
| 5 | `GSlog: Init OK, log buffer size 65536 bytes` | The game's own code runs. |
| 6 | `crash: signal 11 at 0x0` | A call through a null pointer. `build/link/syms.ld` had **zero** `PROVIDE_HIDDEN` — the exact defect `docs/HANDOFF.md` records as the HSD unblocker. Now 3,334 symbols are hidden. |
| 7 | `crash: signal 11 at 0xba474000` | Fault address moved off 0, so the hidden binding changed behaviour, but something still dereferences a bad pointer at the first game call after `GSlog` init. **Open.** |

### What is open, and the next measurement

The crash is between `GSlog` init and HSD class registration — the stage the handoff records as
`12 registered, 0 failed` once it worked. Two candidate causes, both cheap to test:

1. **The uncached MEM1 mirror never mapped.** Every run logs `warning: no uncached view of MEM1`,
   and `host/main.c` maps MEM1 three ways (0x80000000 cached, 0xC0000000 uncached, 0x00010000
   physical). If the 0xC0000000 view is missing, game code that reads through it gets an unmapped
   address — 0xba474000 is in that neighbourhood.
2. **A stub or a mis-bound symbol.** 103 stubs remain; any one that returns 0 and is then
   dereferenced produces exactly this. `build/link/stubs.c` lists them.

The port's crash handler did not print a backtrace (the `_Unwind_Backtrace` path in
`host/android_crash.c` produced no frames), so the next step is a frame pointer or
`lldb-server` attach rather than more inference.

## The wall is named: HSD_AllocateXFB, a call through a bad function pointer

The crash handler was discarding the ucontext, so every report said only `signal 11 at <addr>`.
It now prints `pc/lr/sp` and resolves `pc` with `dladdr`. That produced:

```
crash: signal 11 at 0xba0e3000 pc=b972fcd4 lr=0000001f sp=5341fc50
       in HSD_AllocateXFB+0xb4 (/data/app/.../lib/armeabi-v7a/libsms_port.so)
```

`lr=0x1f` is the return address after a `blx` to `0x1f` — a function pointer holding a small
integer. `HSD_AllocateXFB` (`build/mirror/src/hsd/initialize.c:228`) allocates the external
framebuffer:

```c
fb_size = VIPadFrameBufferWidth(rm->fbWidth) * rm->xfbHeight * VI_DISPLAY_PIX_SZ;
...
if ((FrameBuffer[i] = OSAllocFromArenaLo(fb_size, 32)) == NULL) HSD_Panic(...);
```

Neither `OSAllocFromArenaLo`, `VIPadFrameBufferWidth` nor `HSD_Panic` is stubbed, so this is not a
stub returning 0 — it is a pointer that was never bound, called from the arena allocator.

### The second, independent defect found on the way

`mmap` of the uncached MEM1 mirror at `0xC0000000` fails on every run. The port logged a warning and
carried on. What is actually there, read from `/proc/self/maps` at the failure:

```
bd838000-c02b4000 r--p  .../base.apk                     <- the APK itself
c02b4000-c22b4000 r--s  /memfd:jit-cache (deleted)       <- ART's JIT code cache
```

So on a 32-bit Android process the uncached alias of MEM1 cannot live at `0xC0000000` at all. Game
code that reaches memory through `ptr | 0x40000000` gets an unmapped address. This needs a decision:
either ART is told to keep its JIT cache elsewhere, or the port stops assuming the alias exists.

### Where this leaves it

The boot now reaches HSD's component init — past the DOL, MEM1, the fixups, the low region and the
game's own `GSlog` init. It stops at the first XFB allocation, on an unbound function pointer.
Nothing is rendered yet, so the frame rate is still unmeasured.

## Proven: the loop walks off FrameBuffer, because both inputs are garbage

The crash handler now dumps the live registers, which settles it:

```
regs r0=812fe760 r1=60e72f81 r2=60e70000 r3=60000000
     r4=78cb247f r5=00000000 r6=ba431414 r7=000372fb r8=b986f3a8 r9=b986f3bd r10=0000ff00
crash: signal 11 at 0xba50e000 pc=b9b5ad74 lr=0000001f in HSD_AllocateXFB+0xb4
```

`HSD_AllocateXFB+0xb4` disassembles to `str r1, [r6, r7, lsl #2]` — storing `FrameBuffer[i]`
(`build/mirror/src/hsd/initialize.c:238`). Reading the registers against that instruction:

| Register | Value | Meaning |
| --- | --- | --- |
| `r4` | `0x78cb247f` | **`nbuffer` = 2,027,882,623.** Not the constant it should be. |
| `r5` | `0` | **`fb_size` = 0**, so `rm->fbWidth` or `rm->xfbHeight` read as zero. |
| `r6` | `0xba431414` | `&FrameBuffer` (module base `0xb9684000` + `0xdb0374`, which matches `llvm-nm`). |
| `r7` | `0x372fb` | loop index 226,043 — already 226,000 entries past a 3-element array. |

So the fault is not a bad pointer to `FrameBuffer`; it is a **loop bound of ~2 billion** that walks
the store off the end of the array. The address it dies on is simply the first unmapped page it
reaches.

### Why both inputs are wrong

`HSD_AllocateXFB` is called once, from `HSD_InitComponent` (`initialize.c:188`) as
`HSD_AllocateXFB(iparam_xfb_max_num, rmode)`. Neither `iparam_xfb_max_num` (a `static int` with an
initialiser) nor the render-mode struct is a value the allocator computes — both are read from the
unit's own data. They are simultaneously garbage and zero, which is the signature of **the caller
reading memory that was never initialised**, not of a bad allocation.

That reframes the remaining work: this is the last consequence of the same class as `PROVIDE_HIDDEN`
— data that must be present at load time is not — rather than an allocator bug. The decisive next
measurement is to log `rm->fbWidth`, `rm->xfbHeight` and `iparam_xfb_max_num` at the entry to
`HSD_AllocateXFB`, which says whether the render-mode struct itself is zeroed (a MEM1/`.data`
problem) or only the counter is.

## Two more walls cleared; the tail is longer than the handoff suggested

### The `dso_local` strip was wrong, and it was hiding the real defect

`docs/HANDOFF.md` records two fixes for the link: `-fPIC` at lowering **and** stripping
`dso_local` from the rewritten IR. I implemented both, and the link succeeded — then the game
died in `HSD_AllocateXFB` with `nbuffer = 2026579071`, `fbWidth = 0`, `xfbHeight = 0` and
`rm = 0x100c038`.

That last value is the tell: `0x100c038` is a **section-relative offset inside the .so**, not a
guest address. Stripping `dso_local` made the link pass by turning every initialised pointer in
the units' `.data` into a relocation, so the render-mode pointer and the XFB counter read as
offsets and zeros. **A green link that corrupts data is worse than a link error.**

What actually makes an `R_ARM_REL32` against a pinned address resolve is `PROVIDE_HIDDEN` in the
symbol script — which the handoff also describes, and which was missing entirely. With
`PROVIDE_HIDDEN` on both the data symbols (3,334) and the `__cNNNN` call-site aliases, the link
succeeds **with `dso_local` kept and the data intact**. The strip is now opt-in behind
`COLO_ANDROID_KEEP_DSO_LOCAL`.

Result: the boot gets past `HSD_AllocateXFB` for the first time.

### Next wall: GSlogFormat

```
crash: signal 11 at 0x16f6 pc=b9a07b0c lr=b9a06768 in GSlogFormat+0x400
```

`+0x400` is `ldr r0, [r0]` with `r0 = 0x16f6`: the va_list slot holds the integer 5,878 and the
code dereferences it as a pointer. So the game's own logger is reading its varargs at the wrong
offset — the variadic calling convention. `befix.py:741` carries a `VARIADIC` table for the x86/x32
path and `ARM64_VARIADIC` for arm64; there is no armv7 table, and the units declare
`extern void GSlogFormat(void)` (no prototype), so nothing forces agreement.

### Honest position

Two defects cleared this round, and the boot now reaches the game's logging layer. What remains is
a **long tail of runtime defects, each one only visible after the last**, and each requiring a
build, an install and a device run to test. The handoff's `12 registered, 0 failed` and
`GXPC_FrameCount 60` were reached on a tree that no longer exists, so this is re-derivation, not
recovery.

Not achieved: no rendered frame, no frame rate, no `stats:` line. "Full speed" cannot be claimed or
measured until a frame is drawn.

## Round three: three more walls, and the shape of what is left

### `dso_local` was the wrong fix — corrected

Stripping `dso_local` made the link pass by turning initialised pointers in the units' `.data`
into section-relative offsets (`rmode` read as `0x100c038`, `fbWidth`/`xfbHeight` as 0). What
actually resolves an `R_ARM_REL32` against a pinned address is `PROVIDE_HIDDEN`, applied to both
the 3,334 data symbols **and** the `__cNNNN` call-site aliases. With that, the link succeeds with
`dso_local` kept and the data intact. `HSD_AllocateXFB` then runs correctly.

### The logger faulted in its own va_arg walk, so it is bypassed

Measured at the entry to `GSlogFormat`: `out=0xba0e00a0 cap=20 fmt=0xb952b488 args=0x5341fc8c`
— **every argument correct**. The fault is one instruction later, in the formatter's `va_arg`
walk (`signal 11 at 0x400`, `GSlogFormat+0x438`), i.e. the armv7 varargs lowering, not the caller.

This is the game's diagnostic logger and gameplay does not need it, so `GSlogFormat` now writes an
empty string and returns on Android unless `COLO_ANDROID_GSLOG=1`. Persisted as
`patches/series/android-gslog-bypass.patch` because `build/mirror` is regenerated.

### Where it stops now

```
crash: signal 11 at 0x0 pc=b9956688 in fn_800E0C78+0x48
```

`+0x48` is `str r0, [r1]`, and `r1` is loaded through a GOT slot at `0x80478c94` — **inside MEM1**
(bss ends at `0x8047e738`). The slot holds 0, so the store targets address 0. That is a game global
that initialisation was supposed to fill and did not: not a linker fault, an **init-order** fault.

### The shape of the remaining work

Five walls cleared so far (`__aeabi_memcpy` stub, ART/low-region collision, unbound absolute data,
`dso_local` data corruption, the log formatter). Each was invisible until the previous one was
cleared, and each needs a build → install → device run to test. The pattern now is **game
initialisation that has not run**, not toolchain faults — which is a different and generally easier
class, but it is still a sequence of them.

Not achieved: no rendered frame, no frame rate, no `stats:` line. "Full speed" remains unmeasured
and unclaimable until a frame is drawn.

## The definitive blocker: every variadic function is mis-compiled on armv7

This is the root cause behind the whole boot tail, and it is a single mechanism.

The build generates **x86-64 IR first** and lowers it per target (`tools/cc_unit.py:25` — the
comment says so: "The IR stage keeps the x32 triple"). That IR carries the x86-64 System V
`va_list`:

```
%struct.__va_list_tag = type { i32, i32, ptr, ptr }        ; gp_offset, fp_offset, overflow, reg_save
...
%gp_offset_p = getelementptr inbounds nuw %struct.__va_list_tag, ptr %arraydecay4, i32 0, i32 0
```

`va_arg` therefore reads `gp_offset` (a 32-bit **offset**, e.g. 0x10 or 0x30) and treats it as the
**address of the next argument**. On armv7 the real `va_list` is a plain `char*`, so the game
dereferences a small integer:

```
crash: signal 11 at 0x10  ... in HSD_SetInitParameter+0x4bc   (ldr r0,[r0], r0 = 0x10)
crash: signal 11 at 0x400 ... in GSlogFormat+0x438
```

Both are the same defect. `befix.py` has an `ARM64_VARIADIC` table and an arm64 pass that
*emulates* the x86 va_list (it sets `gp_offset = 48` so every argument comes from the overflow
area); there is **no armv7 equivalent**, and the arm64 trick cannot be reused as-is because x86
`va_arg` steps 8 bytes per slot while armv7 stack arguments are 4 bytes — so the emulation would
read pairs of arguments.

### What this means

Every variadic function in the game is affected: `HSD_SetInitParameter` (init parameters),
`GSlogFormat`/`GSlogVPrintf` (logging), `HSD_ForeachAnim`, `_vmThreadCreate`, `cmsRunSync`,
`fn_800060F0` and the rest of the `VARIADIC` table at `befix.py:741`. `HSD_SetInitParameter` is
required during init, so the boot cannot complete until this is fixed.

The prebuilt core from the old APK does boot, which means the deck tree at `f19669a` had a working
armv7 varargs path that is **not** in `patches/android/`. That is the missing piece.

### The fix, concretely

`befix.py` needs an armv7 pass that rewrites each `va_arg` sequence from x86 semantics to AAPCS:
replace the `gp_offset` load / compare-against-48 / `reg_save_area + gp_offset` load / `gp_offset += 8`
block with a plain `char*` load-and-advance (`p = *(void**)ap; ap += 4`), and rewrite
`llvm.va_start` to `ap = (char*)&first_stack_arg`. The function signatures are already parsed by
`befix.py` (`_w_head`, `split_top`), so the named-parameter count is available.

Until that exists, my from-source core boots to `HSD_SetInitParameter` and stops.

## Session summary: from-source core goes from "dies at HSD init" to a live GLES3 window

Five defects cleared, each found by measurement on the Thor, none needing a reboot (the APK is
repacked with `zip -0` + `zipalign -p 4` + `apksigner` and installed over the running app).

| # | Defect | Evidence it was the wall | Fix |
| --- | --- | --- | --- |
| 1 | x86-64 `va_list` in armv7 IR | `signal 11 at 0x10` in `HSD_SetInitParameter+0x4bc` | `tools/va_armv7.py` rewrites `va_arg` to AAPCS pointer walking |
| 2 | Render-mode argument arrives as a small integer | `rmode=0x3975d30`, `fbWidth=0` | reject a render mode outside `0x80000000-0x81ffffff` |
| 3 | **82 of 142 stubs shadowed the renderer** | `stub: GXInit`, `stub: GXSetCopyFilter` | drop stub names the renderer archive defines |
| 4 | SDL asked for desktop GL 3.3 CORE | `Could not initialize OpenGL / GLES library` | GLES 3.0 + `SDL_GL_CONTEXT_EGL` |
| 5 | 15 shaders at `#version 330 core` | `internal shader failed: ERROR: Invalid #version` | `#version 300 es` + precision headers |

Current boot output:

```
low region: 52c00000-70104000 (469 MiB free)
InitComponent: rmode=0x80312d30 fbWidth=640 xfbHeight=480 nbuffer=2
window 960x720 centered on display 0 (Android), OpenGL context ready
GL thread running
controller 0 connected: Odin Controller
```

### Defect 3 is the one that changes the perf story

`stubs.c` is compiled into `gen_objs`, which the link places **before** `GX_LIBS`, so under
`--allow-multiple-definition` a stub `GXInit` beat the real one and returned 0. The renderer was
bypassed entirely while the link reported success. **Every performance measurement taken before
this fix — including the 280 map/unmap pairs per frame — was measured with the renderer not
running.** Those numbers must be re-taken once a frame draws.

### Current wall

`hsdInitClassInfo` calls through a null function pointer. `colo_fn` now logs the caller
(resolved with `dladdr`), and every `colo_fntab` entry has a host function, so this is not a
missing table entry: the class-info structure in MEM1 holds a null. This is the wall the handoff
records as `12 registered, 0 failed` once it works.

The function prologue in my build and in the working prebuilt core are byte-identical, so the
divergence is in the data the function reads, not in the code.
