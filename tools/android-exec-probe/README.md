# Exec probe — can an Android app run code it mapped itself?

The port links the whole game into one image at a fixed address, maps that image itself and jumps
into it. Android 10+ refuses executable memory that the app mapped, so the whole approach is
unproven on Android unless something asks. This app asks, and answers in logcat and on screen.

```sh
cd tools/android-exec-probe
JAVA_HOME=… ANDROID_HOME=… ./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n dev.stonedmodder.execprobe/.MainActivity
adb logcat -d -s ExecProbe
```

Builds `arm64-v8a` and `x86_64`. Run it on the actual handheld, not just an emulator: the verdict is
OS policy, and the arm64 result is the one that matters.

## Result on Android 14 (API 34), `targetSdk 34`, x86_64 emulator, 2026-11-09

TAG `ExecProbe`:

```
memfd:     mprotect(RX) refused: Permission denied
files-dir: mprotect(RX) refused: Permission denied
lib-dir:   mprotect(RX) refused: Permission denied
memfd=13 files=13 lib=13 (0 means the call ran)
data@1TiB(port COLO_BASE): RW at 0x10000000000 ok (wrote and read back 0x5a)
data@16GiB: RW at 0x400000000 ok (wrote and read back 0x5a)
data: 1TiB=0 16GiB=0
```

`13` is `EACCES`. Three independent routes, three refusals — including a **second** mapping of a
library the linker had already mapped executable. Android does not allow it, so:

- **Game code** cannot be a self-mapped blob. It has to be a real `ET_DYN` shared object in
  `lib/arm64-v8a/`, loaded by the linker, called through the port's existing `colo_fn` indirection.
- **Game data** is fine at a fixed address: a plain `mmap(MAP_FIXED, PROT_READ|PROT_WRITE)` was
  accepted even at the port's 1 TiB `COLO_BASE`, and no `mprotect` is needed because data never
  executes.

That is the design the port has to take on Android: **code in a real library, data in a fixed
window**. It is a bigger change than a build flag, and it is the honest reason this is an engine
port rather than a packaging job.

## What this does not prove

- The 1 TiB mapping on a real arm64 device, where the user address space is 39-bit by default
  (`0x8000000000`). It may fail there; the probe reports it either way, and the port's base can be
  lowered to 16 GiB (also measured, accepted).
- Behaviour on Android 15/16, where the rules and the page size (16 KB) change.
- Anything about Vulkan, audio, or input.
