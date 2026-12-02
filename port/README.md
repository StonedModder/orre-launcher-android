# The Android core delta

The native core this launcher starts is the Pokémon Colosseum decompilation port
(`pkmn-colosseum` + `sms-pc-port`'s renderer), built for `armeabi-v7a`. That tree is not
shipped here — it needs `main.dol` from a retail disc to build, and it is not ours to
redistribute. This directory holds the part that *is* ours: the Android-specific fixes,
as patches against that tree plus the tests that prove them.

## Applying

From the port's checkout, with the build environment `tools/env.sh` describes:

```sh
patch -p1 -d build/mirror < port/patches/android-gsscratch-backing.patch
patch -p1 -d build/mirror < port/patches/android-preserve-bringup.patch
```

`android-preserve-bringup.patch` only matters for a tree that has been regenerated from
the decompilation: it restores eight fixes that had been living in the generated mirror
instead of in the patch series, and would otherwise be silently lost.

## The four defects that took the title from black to 60 FPS

Each one was measured on an AYN Thor (Adreno 740, Android 13, `armeabi-v7a`), and each
one hid the next.

### 1. The locked-cache address is not ours on Android

`GSscratchInit` set the scratch base to `0xE0000000`, the GameCube's locked cache, and
`GSgfxInit` wrote through the pointer it returned. On the console that address is L1
scratch; in an Android app process it is whatever the platform mapped there — on the
Thor, a read-only page of `framework.jar`. The write faulted:

```
crash: pc  libsms_port.so+0x3a5168 (GSgfxInit+0xc8)     str r2,[r1]  with r1=0xE0000000
```

The fix gives the 32 blocks a private backing store and aligns the base inside it,
because `befix.py` caps global alignment at 4 bytes. `GSscratchIsPtr` stops testing an
address segment (the pool no longer owns one) and tests the pool's own range.

`tools/test_armv7_scratch.py` runs the linked allocator with `0xE0000000` mapped
read-only, stores through the pointer it returns, and checks the neighbouring blocks.
It is red on the old core and green on the new one.

### 2. `glBufferStorage` is an EXT name on GLES

The renderer's vertex stream wants a persistently mapped buffer. Without one it maps and
unmaps per batch, and the driver submits a fence each time: the field profile showed
251–283 `glMapBufferRange` + `glUnmapBuffer` + 185 `glBindBufferRange` per frame, and
30% of all CPU samples in `__memcpy_base_a55` on the GL thread.

The loader asked `eglGetProcAddress("glBufferStorage")`, which is a GL 4.4 name. A probe
on the device (`probe-adreno-cache.c` in the evidence bundle) shows the plain name is
null and `glBufferStorageEXT` exists and gives a coherent map the GPU reads back
correctly. The lookup now falls back to the EXT name — **after** the optional-function
load, which had been overwriting it.

### 3. The program cache had no directory

The renderer keeps linked programs in `XDG_CACHE_HOME/sms-port/`, and an app process has
neither `XDG_CACHE_HOME` nor `HOME`. Every launch logged `shader warm-up: 849 known
programs, 0 cached` and recompiled what the previous run had already built. `main()` now
points `XDG_CACHE_HOME` at the app's own `files/cache` before the settings are applied,
so an explicit `SMS_GX_SHADER_CACHE` still wins. The second launch loads 44 programs from
disk.

### 4. The debug overlay's text buffer was byte-aligned

`overlayText` kept its quads in `static char buf[...]`. The quads are floats, and ARMv7's
`vstr` faults on an unaligned address, so the first time the overlay was opened on the
device it took a `SIGBUS` in `overlayText+0xe3`. A `uint32_t` array fixes the alignment.
The pad also had no way to open it — a handheld has no backtick key — so `L+R+Start`
toggles a compact FPS panel.

## Measured result

```
fps: 59.8 (retrace 16800)
stats: 120 frames, 280.6 draws/frame, 48107 vertices/frame, 0 shader compiles,
       0 texture uploads, 17.1 ms/frame total (slowest 33.4),
       1.6 ms/frame in sms_gx, 0.0 synchronous GPU reads/frame
stream: glBufferStorage=yes persistent map ON (201326592 bytes)
shader cache: 44 programs loaded, 0 skipped
```

Before: 6.1–7.0 FPS with 145–151 ms frames at the same 280 draws/frame.

## Still open

- Audio is opened (`32000 Hz, 2 channels, 512 frames`) but audibility is unverified.
- Battles, long traversal and the movie chain have not been re-measured at this build.
- The launcher still ships no core; the APK is built by repacking a built `libsms_port.so`
  into it.
