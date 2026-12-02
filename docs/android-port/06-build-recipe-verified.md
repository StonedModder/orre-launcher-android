# Android core build — verified recipe

Produced on the Hermes host (Bazzite, 16 cores) on 2026-12-01. Every number below is from a real
run, not a plan.

## Result

```
build/libsms_port.so   29,282,708 bytes
ELF 32-bit LSB shared object, ARM, EABI5, for Android 26, built by NDK r29
TEXTREL: none
NEEDED: libEGL libGLESv3 libGLESv1_CM libOpenSLES liblog libandroid libdl libm libc
exports: 12,826 functions, including SDL_main and JNI_OnLoad
```

## Prerequisites the host did not have

| Need | Why | How it was fixed |
| --- | --- | --- |
| NDK r29 (clang 21) | `tools/cflags.py` emits `#error clang 19 or newer is needed`; r27 ships clang 18.0.3 and fails by design | `sdkmanager "ndk;29.0.14206865"` |
| a `patch` binary | `tools/decomp_patch.py` shells out to `patch -p1 -F0 --binary`; this image has none, and `brew install patch` produced nothing | `~/bin/patch`, a shim translating that call onto `git apply` |
| `ninja` on PATH | the binary is `/var/home/ps5/tools/ninja` itself, not a directory | call it by absolute path |
| `main.dol` | the decomp's `orig/GC6E01/` ships empty | `tools/extract-maindol.py` (this repo), which sizes the DOL from its own section header |

`main.dol` SHA-1 must be `870e8b9693ca780782d80f22a6a4572d8ba9458f`; the extractor prints it.

## The patch series does not apply to current upstream

The 16 patches in `patches/android/` were written against a tree that no longer exists upstream.
Tested cumulatively against every commit between 2026-11-04 and 2026-11-12, the series applies
cleanest on **`ff4ac19`**. On that base:

* `0002` and `0005` are **superseded by `0016`** — applying them first makes `0016` conflict. Skip both.
* `0003` is the Vulkan backend, which is unused (glslang crashes in a global constructor on device).
* The other 13 apply cleanly.

## Two fixes the series was missing

Both are recorded in `docs/HANDOFF.md` as things that were made to work on the deck, but neither is
in the patch files. Without them the link fails.

### 1. `-fPIC` in the lowering stage

`tools/cc_unit.py` line 26 had `-fno-pic` for `ANDROID`. With it, every unit emits `R_ARM_ABS32`
against pinned data, and `ld.lld` refuses:

```
ld.lld: error: relocation R_ARM_ABS32 cannot be used against symbol 'lbl_80478DC0'; recompile with -fPIC
```

### 2. Strip `dso_local` from the rewritten IR

With `-fPIC` alone the error changes to `R_ARM_REL32`, because `befix.py` marks the game's symbols
local and clang then lowers them PC-relative against an absolutely-pinned address:

```
ld.lld: error: relocation R_ARM_REL32 cannot be used against symbol 'lbl_8047A278'; recompile with -fPIC
```

`cc_unit.py` now rewrites the `befix.py` output to drop ` dso_local `, so the access goes through
the GOT and the linker fills it with the pinned value.

## Command sequence (verified)

```sh
cd port-android                     # worktree at ff4ac19 + patches minus 0002/0005
NDK=/var/home/ps5/android-sdk/ndk/29.0.14206865
TC=$NDK/toolchains/llvm/prebuilt/linux-x86_64
export DECOMP=/var/home/ps5/workspace/pkmn-colosseum
export COLO_TARGET=android COLO_ANDROID_ABI=armv7 COLO_ANDROID_TC=$TC
export COLO_CLANG=$TC/bin/clang COLO_CLANG_INC=$TC/lib/clang/21/include
export COLO_ANDROID_SYSROOT=$TC/sysroot COLO_ANDROID_API=26
export COLO_SMS_GX_LIB=$PWD/build/sms_gx_android/libsms_gx.a
export COLO_SDL_INC=$PWD/build/android-include      # contains SDL2/SDL.h

# decomp once
(cd $DECOMP && python3 configure.py --no-progress)

# pipeline
python3 -I tools/cflags.py
python3 -I tools/colo-tools/manifest.py $DECOMP $PWD/manifest.json > /dev/null
python3 -I tools/symbols.py $DECOMP/config/GC6E01 build/syms_main.json
python3 -I tools/rels.py
python3 -I tools/units.py
python3 -I tools/decomp_patch.py apply          # needs the patch shim
python3 -I tools/gen_build.py
/var/home/ps5/tools/ninja -C build -j6 game     # 3,245/3,245, 1,632 objects
python3 -I tools/check_calls.py

# the three static libs
cmake -G Ninja -S ext/sms_gx -B build/sms_gx_android \
  -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake \
  -DANDROID_ABI=armeabi-v7a -DANDROID_PLATFORM=android-26 \
  -DCMAKE_BUILD_TYPE=RelWithDebInfo -DSMS_GX_BUILD_TESTS=OFF -DSMS_GX_VULKAN=OFF
/var/home/ps5/tools/ninja -C build/sms_gx_android -j6          # 297/297

cmake -G Ninja -S ext/gba_link -B build/gba_link \
  -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake \
  -DANDROID_ABI=armeabi-v7a -DANDROID_PLATFORM=android-26 \
  -DCMAKE_BUILD_TYPE=Release -DMARKDOWN=MARKDOWN-NOTFOUND
/var/home/ps5/tools/ninja -C build/gba_link -j6 colo_gba mgba  # 109/109

cmake -G Ninja -S ext/SDL2 -B build/sms_gx/_sdl2-build \
  -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake \
  -DANDROID_ABI=armeabi-v7a -DANDROID_PLATFORM=android-26 -DCMAKE_BUILD_TYPE=Release \
  -DSDL_SHARED=OFF -DSDL_STATIC=ON -DSDL_TEST=OFF
/var/home/ps5/tools/ninja -C build/sms_gx/_sdl2-build -j6 SDL2-static   # 263/263

python3 -I tools/link.py                        # -> build/libsms_port.so
```

`ext/SDL2` must be vendored first: `bash ext/sms_gx/tools/fetch-sdl2.sh` (release-2.32.10, pinned
SHA-256).

`COLO_SDL_INC` must be a directory that **contains** `SDL2/`, because the port includes both
`<SDL.h>` and `<SDL2/SDL.h>`.

## Diagnostic added

`ext/sms_gx/src/gx_render.cpp` (`StreamBuffer::init`) now logs whether the persistent-mapped upload
path is live:

```
stream: glBufferStorage=yes persistent map ON (201326592 bytes)
```

or `... FAILED ... — falling back to a map per batch`. This one line decides the 60 fps fix: the
fallback maps and unmaps per batch and forces a driver fence each time, which is what
`docs/android-port/02-perf-60fps.md` identifies as the cause of both hot symbols.
