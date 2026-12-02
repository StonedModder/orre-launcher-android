# In-game performance, measured on the Thor (2026-12-01)

The game runs. This is the measurement of why it is slow, taken from the running process rather
than inferred from source.

## Setup

The working `libsms_port.so` from the old APK (`28,024,112` bytes, `ELF32 DYN ARM`, no TEXTREL,
exports `SDL_main` + `JNI_OnLoad`) was installed into the current app and booted with the disc and
the memory card in `files/`. It renders the title screen and, after CONTINUE, the Outskirt Stand
overworld.

## The numbers

| Scene | ms/frame | fps | draws/frame | vertices/frame | in sms_gx | GPU waits |
| --- | --- | --- | --- | --- | --- | --- |
| Title screen | 16.7 | **60** | 50 | 9,764 | 0.4 | 0.0 |
| Main menu | 16.7 | **60** | 52 | 9,772 | 0.3 | 0.0 |
| **Overworld** | **135.7** | **7.4** | **280** | **48,109** | **4.4** | **3.3** |

So the title screen is already at a locked 60 fps and the overworld is 18× slower, while the
renderer's own time only rises from 0.4 ms to 4.4 ms. **131 ms of the 135.7 ms frame is outside
the renderer's own code.**

## The cause, from the per-entry-point GL profile

```
stats: 1487 GL calls/frame, 281 batch flushes/frame
stats: GL calls/frame by entry point:
       glDrawElementsBaseVertex 285,
       glMapBufferRange 280, glUnmapBuffer 280,      <- one pair PER DRAW
       glBindBufferRange 185, glUniform4iv 110,
       glBindVertexArray 38, glUseProgram 36, glBindTexture 34, ...
```

**280 `glMapBufferRange` + 280 `glUnmapBuffer` per frame, against 280 draws.** One map/unmap pair
per draw. That is the whole problem, and it is exactly what
`docs/android-port/02-perf-60fps.md` predicted before the game was ever running.

At 131 ms of non-renderer time over ~1,487 GL calls, each GL call is costing about **88 µs**. A
desktop GL call is 1–5 µs. The map/unmap pair is what makes them expensive: on Adreno the driver
cannot hand the CPU a range the GPU may still read without copying and/or synchronising, so each
pair is a shadow copy plus a KGSL ioctl.

The persistent-mapped path that would avoid this is **not active**. The string
`SMS_GX_PERSISTENT_MAP` is present in the binary, but the fallback is running, which means
`glBufferStorage` is not available on this GLES3 driver path — it is in the renderer's *optional*
entry-point list, and Adreno does not expose it here.

## The fix

One map per frame instead of one per batch. Concretely, in `ext/sms_gx/src/gx_render.cpp`:

1. At frame start, `glMapBufferRange(GL_ARRAY_BUFFER, 0, ringSize,
   GL_MAP_WRITE_BIT | GL_MAP_UNSYNCHRONIZED_BIT | GL_MAP_INVALIDATE_BUFFER_BIT)` **once**.
2. During the frame, `appendAll`/`writeAt` `memcpy` into that pointer — the existing
   `persistent` branch already does exactly this; it just needs `persistent` to be non-null
   without requiring `glBufferStorage`.
3. Unmap at present.

The 4-segment fencing still guards correctness: a segment is only written once its fence has
passed, so holding the map open for a frame does not write memory the GPU is reading.

Expected: 560 driver round-trips per frame collapse to 2. At the measured 88 µs per call that is
the large majority of the 131 ms.

## Reproducing the measurement

```sh
adb shell run-as dev.stonedmodder.colosseum.debug touch files/gxstats   # enables SMS_GX_STATS=30
adb shell am start -n dev.stonedmodder.colosseum.debug/dev.stonedmodder.colosseum.MainActivity \
  --ez launch-disc true
adb logcat -d -s sms_gx | grep -E 'stats:|by entry point'
```

Input scripting works with the entries **comma-separated** (`docs/HANDOFF.md` says this; a
newline-separated file is silently ignored):

```sh
printf '60-900:1000,1100-1400:100,1500-2600:100,2700-4800:8,4900-5300:100' > /tmp/is.txt
adb push /tmp/is.txt /sdcard/is.txt && adb shell run-as <pkg> cp /sdcard/is.txt files/input.script
```

A d-pad hold needs a **long** window (1,000+ reads) to land across several frames; a short one is
swallowed by the read-burst behaviour analysed in `05-input-diagnosis.md`.

Two other file triggers exist in the binary: `files/gxstats` and `files/gxglthread-off`
(moves GL onto the game thread).
