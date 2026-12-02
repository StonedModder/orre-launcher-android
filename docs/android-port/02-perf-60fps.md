# 02 — Getting in-game from 7.6 fps to 60 fps (GLES3, Adreno 740)

Status: diagnostic plan, ends in a fix. Every claim is anchored to `port/ext/sms_gx/src/…:line`.
Vulkan is **out of scope for now** (glslang 15.0.0 crashes in a global constructor on this device —
see §9). The shipped renderer is GLES3 and that is what this document fixes.

Owner lane: planning only. No builds, no adb from this lane.

---

## 0. The one-paragraph version

The title screen runs at 60 fps / 16.7 ms with ~50 draws. In game it is 7.6 fps = **131 ms/frame**,
with 63 % of the samples inside the Adreno driver (`__memcpy_base_a55` 36.8 %, `ioctl` 16.8 %) and
only 5 % in `libsms_port.so`. That distribution is not a bandwidth problem and not a game-logic
problem: it is a **call-count problem**. The renderer emits roughly 30–50 GL calls per *batch*
(`drawBatch`, `gx_render.cpp:2788`), and batching degenerates to one batch per draw in game because
`onStateChange()` flushes on **every** BP register write (`gx_render.cpp:1510-1512`, called from
`gx_fifo.cpp:235,245,270,282`). Every one of those batches also maps and unmaps a VBO segment
(`gx_render.cpp:306-309` / `:296-303`), which forces the driver to submit and fence — one `ioctl`
per batch. Fix order is therefore: **(1) stop the per-batch map/unmap, (2) cut the per-batch call
count, (3) only then look at internal resolution**, because resolution changes EFB bandwidth, and
EFB bandwidth is *not* what is killing us (arithmetic in §7.2).

---

## 1. What the perf signature actually means

### 1.1 `__memcpy_base_a55` at 36.8 %

`memcpy` inside `libGLESv2_adreno.so` is called from the driver's own paths, never from our code
(our copies show up under `libsms_port.so`, which is only 5 %). The driver memcpy's on:

| driver path | what it copies | our caller |
| --- | --- | --- |
| `glMapBufferRange` / `glUnmapBuffer` on a buffer the GPU still reads | shadow copy in **and out** of the real allocation | `gx_render.cpp:306-309` (per batch, no persistent map), `:296-303` (GL-thread variant) |
| `glBufferSubData` / `glBufferData` | payload into a staging buffer | `gl_loader.cpp:168-179` proxies |
| `glTexImage2D` / `glTexSubImage2D` | decoded RGBA8 texels into staging | `gx_texture.cpp:877` (per mip level, per upload) |
| `glUniform*` | argument bytes into the command stream | `gx_render.cpp:1860-1975`, 14 `UNI()` sites |
| `glReadPixels` from a PBO | PBO → client memory | `gx_render.cpp:3541`, `:4031-4032` |
| `glBlitFramebuffer` / `glClear` on TBDR | tile store + resolve staging | `gx_render.cpp:3285`, `:3672`, `:3963` |

At 36.8 % of 131 ms that is ≈ **48 ms/frame of driver memcpy**. At roughly 1 µs per call's worth of
copy that is on the order of 40–50 thousand driver calls per frame. That is the number to confirm
with `draws/frame` (§6).

### 1.2 `ioctl` at 16.8 %

On Adreno every command-buffer submission, every fence wait, every buffer map that must serialise,
and every `eglSwapBuffers` is a `KGSL_*` ioctl. 16.8 % of 131 ms ≈ **22 ms/frame**. At ~15 µs per
submit that is ~**1 500 submissions per frame** — i.e. ~1 500 points per frame where the driver had
to flush. The only thing in our renderer that forces a flush that often is the per-batch
map/unmap pair (`gx_render.cpp:306-309`): the driver cannot let the CPU write a range the GPU is
still reading, so it submits and waits first.

**Consequence:** the two hot symbols are the *same* bug seen from two sides. Kill the per-batch
map/unmap and both fall together. That is why fix #1 in §5 is first and is the cheapest.

### 1.3 Why it is not bandwidth

See §7.2: even at 4x internal resolution with widescreen the entire per-frame EFB traffic is
~70 MB, which at 60 fps is 4.2 GB/s — about 6 % of a 68 GB/s LPDDR5X UMA. To burn 131 ms on
bandwidth alone the frame would have to move ~8 GB. Nothing in this renderer moves 8 GB per frame.
**Bandwidth is a secondary risk at 4x; call count is the primary one.**

### 1.4 Why it is not game logic

simpleperf already answers this: 5 % in `libsms_port.so`. The recompiled PPC game code lives in
`libsms_port.so`. It is not the problem, and no amount of PPC-side work will move a 63 % driver
share.

---

## 2. Inventory — every path that uploads or re-uploads data per draw or per frame

Line numbers are `port/ext/sms_gx/src/`. "per draw" means once per batch, and a batch is one draw
in game (§4.0).

### 2.1 Vertex + index + XF stream

| # | what | where | frequency |
| --- | --- | --- | --- |
| V1 | batch vertex bytes accumulate in `s_bdata` | `gx_render.cpp:1522` (`primitiveBegin`) | per primitive |
| V2 | display-list runs copied into the arena via `writeAt` | `gx_render.cpp:1651-1652` (`arenaUpload`) | per cached DL run |
| V3 | XF matrix block (2.9 KiB) re-marshalled when `s_xfDirty` | `gx_render.cpp:2838-2845` | per state change |
| V4 | **`appendAll` → `glMapBufferRange(UNSYNCHRONIZED|INVALIDATE_RANGE)` + `memcpy` + `glUnmapBuffer`** | `gx_render.cpp:306-309` | **per batch** |
| V5 | same, but through the GL thread: `glt::postData(block…)` then map/memcpy/unmap on the GL thread | `gx_render.cpp:291-303` | per batch |
| V6 | `glBindBufferRange(GL_UNIFORM_BUFFER, 0, …)` for the XF block | `gx_render.cpp:2853-2856` | per batch (when XF changed) |
| V7 | `glVertexAttribI4ui(14, …)` default matrix indices | `gx_render.cpp:2825` | per batch when the default matrix changed |
| V8 | 192 MiB single VBO allocated at init (`glBufferStorage` if available, else `glBufferData`) | `gx_render.cpp:1471`, `:208-224` | once |

### 2.2 Uniforms

| # | what | where | frequency |
| --- | --- | --- | --- |
| U1 | 14 cached `glUniform*` sites (TEV regs, konst, texscale, texsize, alpharef, fog, fogcolor, indmtx, efb, linewidth, proj, vfix, viewport, ambmat) | `gx_render.cpp:1876-1974`, macro at `:1863-1867` | per batch, minus what did not change |
| U2 | the same 14 again for the early-Z fallback program | `gx_render.cpp:2881` | per batch when `earlyZWritesRejected()` (`gx_shader.cpp:65-69`) |
| U3 | `glUseProgram` per batch | `gx_render.cpp:2792`, `:2880` | per batch |

The `UNI()` macro only uploads on change (`gx_render.cpp:1863-1867`), so a batch whose TEV state is
identical to the previous one is cheap. In game the TEV state changes *per object*, so in practice
most of the 14 fire every batch.

### 2.3 Textures

| # | what | where | frequency |
| --- | --- | --- | --- |
| T1 | `bindTextureMap` per used map, up to 8 | `gx_render.cpp:2805-2809` → `gx_texture.cpp:751` | per batch |
| T2 | full data hash of every used texture after `GXInvalidateTexAll` | `gx_texture.cpp:839-840` | per texture per frame |
| T3 | CPU decode + `glTexImage2D` per mip level on upload | `gx_texture.cpp:875-878` | per changed texture per frame |
| T4 | `glcBindTexture` / `glcBindSampler` (cached) | `gx_texture.cpp:764-765`, `gx_glcache.h:51,60` | per map per batch |

T2 is CPU-only (`hashBytes` lives in `libsms_port.so`) but it is charged to the `textures` counter
and it is O(bytes) per frame — a 2 MiB texture costs 2 MiB of hashing *every frame* the game calls
`GXInvalidateTexAll`. The stats line reports it as `KiB texture data hashed/frame`
(`gx_render.cpp:2011-2014`).

### 2.4 EFB copies, write-backs, peeks

| # | what | where | frequency |
| --- | --- | --- | --- |
| C1 | MSAA resolve blit of the copy region | `gx_render.cpp:3283-3285` | per copy when MSAA on |
| C2 | copy shader draw into the destination texture | `gx_render.cpp:3708-3728` | per copy |
| C3 | **`writeBackCopy`: encode pass + `glReadPixels` into a PBO** | `gx_render.cpp:3505-3541` | **per copy** |
| C4 | PBO fence + map + `memcpy` to CPU (GL thread) | `gx_render.cpp:3555-3577` | per copy, next frame |
| C5 | display copy: full-EFB blit into the XFB texture | `gx_render.cpp:3669-3672` | per frame |
| C6 | `peekSource`: full-EFB blit, **scaled EFB → 640×528** | `gx_render.cpp:3963` | per peek group per parity |
| C7 | `glReadPixels` of the whole 640×528 EFB into a PBO | `gx_render.cpp:4028-4032` | per peek group per parity |
| C8 | `glClientWaitSync` + `glMapBufferRange` of the previous parity | `gx_render.cpp:4043-4046` | per peek |
| C9 | `clearRect` after a copy-with-clear | `gx_render.cpp:3752` | per copy with clear |

`kPeekGroups = 8` (`gx_render.cpp:3869`) and `s_peek[2][8][2]` (`:3880`): a frame that peeks colour
and depth in 8 groups issues **8 full-EFB blits + 8 full-EFB readbacks of 1.29 MiB each** before
falling back to a synchronous read (`:4014` → `peekSync`).

### 2.5 Per-frame fixed costs

| # | what | where |
| --- | --- | --- |
| F1 | present: blit XFB → window + scaler pass | `gx_platform.cpp:1658` → `gx_render.cpp:1244-1256` |
| F2 | `statsFrame` / `hitchFrame` | `gx_render.cpp:1981`, `:2041` |
| F3 | `hiresEndFrame` (texture-pack upload budget) | `gx_hires.cpp:1681-1688` |
| F4 | shader warm-up / program cache | `gx_shader.cpp:1255-1274`, `:643` |
| F5 | GL-thread ring traffic: every GL call from the game thread is `reserve` + `memcpy` + `publish` into a 16 MiB ring | `gx_glthread.cpp:30,156-180`, proxies at `gl_loader.cpp:168-230` |

F5 is not the 63 %, but it is the reason a per-batch map/unmap costs **two** memcpys instead of one
(`gx_render.cpp:291-303`: block copy → ring copy → driver copy).

---

## 3. Why batching degenerates to one draw per batch in game

`onStateChange()` is:

```c
// gx_render.cpp:1510-1512
void onStateChange() {
    if (s_bidx.size || s_barenaIdx) flushBatch();
}
```

and `writeBP` calls it for **every** register whose value changed (`gx_fifo.cpp:281-284`), plus
explicitly for `BP_COPY_EXEC` (`:245`), `BP_LOADTLUT1` (`:270`) and TEV colour registers
(`:233-238`). GX games set TEV, blend, z-mode, scissor and matrix-index registers **between
consecutive draws** — that is how the hardware pipeline works. So the batch never accumulates more
than one draw in game. Confirmed by construction in `primitiveBegin` (`gx_render.cpp:1516-1524`),
which flushes on class/format change as well.

**Therefore `draws/frame` from the stats line is also `batches/frame` is also the multiplier on every
row of §2.** The title screen has 50; the number in game is the single most important unknown in
this whole document, and it is one `grep` away (§6.0).

---

## 4. Ranked candidate causes

Ranking assumes in-game draw counts in the 500–3 000 range (Colosseum's overworld draws hundreds of
objects with per-object TEV; battles more). Each row states the arithmetic so it can be falsified.

| rank | cause | per-unit cost model | at 1 500 draws/frame | falsified by |
| --- | --- | --- | --- | --- |
| **1** | per-batch `glMapBufferRange`+`glUnmapBuffer` (`gx_render.cpp:306-309`) forcing a driver submit | ~2 memcpys of the batch payload + 1 submit ioctl ≈ 15–40 µs | **22–60 ms** | `SMS_GX_PERSISTENT_MAP=1` changes nothing → persistent map was already active |
| **2** | per-batch call count itself: ~30–50 driver calls × ~1 µs driver-side | 30–50 µs | **45–75 ms** | `draws/frame` < 300 |
| **3** | EFB copies + write-back readbacks (`gx_render.cpp:3505-3541`) scaled by `s_scale²` | 16× at 4x vs 1x | 5–30 ms at 4x, 0.3–2 ms at 1x | `copies` ms does not drop when scale drops |
| **4** | peeks: 8 × (full-EFB blit + 1.29 MiB readback) (`gx_render.cpp:3963,4028`) | ~1–4 ms per group at 4x | 8–30 ms if the game peeks | `peeks` ms ≈ 0 |
| **5** | texture re-hash + re-decode + re-upload per frame (`gx_texture.cpp:839,875`) | O(bytes) CPU + O(bytes) upload | 2–15 ms | `textures` ms ≈ 0 and hashed KiB/frame ≈ 0 |
| **6** | 192 MiB VBO with no `glBufferStorage` (`gx_render.cpp:1471,223`) → driver-side allocation and shadow | one-off + per-map shadow | one-off stall, not steady state | first-frame hitch only |
| **7** | early-Z fallback doubling draws (`gx_render.cpp:2878-2907`) | ×2 draws for alpha-tested early-Z batches | 0–2× on those batches | `draws/frame` even, `batches` low, but time high on specific scenes |
| **8** | GL-thread ring traffic (`gx_glthread.cpp:156-180`) | ~100 ns per call + payload copy | 3–8 ms | `SMS_GX_GL_THREAD=0` makes it worse (see §5.6) |

Rank 1 and rank 2 are the same underlying disease and together are expected to account for most of
the 63 %. Ranks 3–5 are the reason the frame does not recover even if 1 and 2 are fixed, and they
are the ones that respond to resolution.

---

## 5. Fixes, in order, each with its one measurement

### 5.1 Fix 1 — one map per frame, not one per batch

**Where:** `gx_render.cpp:268-311` (`StreamBuffer::appendAll`), specifically the non-persistent
branches at `:290-305` (GL thread) and `:306-309` (direct).

**Why it is first:** it is the only change that attacks both hot symbols at once, and it is a
localised change to one function.

**What to do:**

1. Verify the persistent path is taken. `StreamBuffer::init` (`gx_render.cpp:208-224`) uses
   `glBufferStorage` + `glMapBufferRange(PERSISTENT|COHERENT)` when `glBufferStorage` is non-null.
   On Android `glBufferStorage` is in the *optional* list (`gl_funcs.h:87-89`), i.e. it is only
   present if the driver exposes `GL_EXT_buffer_storage`. **Adreno 740 does expose it**, so the
   persistent branch *should* be live — but the 36.8 % memcpy says otherwise. Add one `logmsg` in
   `init` after `:217` reporting `persistent != nullptr` and the returned pointer, and one at `:306`
   reporting which branch ran. This is a 2-line diagnostic, and it decides everything below.
2. If `persistent` is null on device: the fallback must not map per batch. Replace the per-batch
   `glMapBufferRange(UNSYNCHRONIZED|INVALIDATE_RANGE)` (`:306-309`) with **one** map held open for
   the whole frame — map at `beginFrame`, unmap at `GXPC_PresentXFB` (`gx_render.cpp:4075`) — and
   write batches into the mapping with plain `memcpy` (the code path at `:286-288` already does
   exactly this; it just needs `persistent` to be non-null).
3. If `glBufferStorage` truly is missing, use `glMapBufferRange(WRITE|INVALIDATE_BUFFER)` once per
   frame on a per-frame-sized buffer, and never map twice in a frame.
4. While there: the 128 MiB ring (`gx_render.cpp:1471`) with 4 segments (`:197`) is oversized for a
   phone. 8–16 MiB with the same 4-segment fencing is plenty (arithmetic in §7.3) and reduces the
   driver's allocation and its per-map shadow cost.

**Expected:** 20–50 ms/frame. This is the single biggest lever.

**The measurement:** `copies`/`batches` unchanged but **`GPU waits` drops by more than half** and
`ioctl` disappears from a fresh `simpleperf` top-5. Numerically: `stats:` line `GPU waits` field
(`gx_render.cpp:2002`) before vs after, same scene, same frame count. Acceptance: `GPU waits`
< 2.0 ms/frame at 1x internal resolution.

### 5.2 Fix 2 — cut the per-batch call count

**Where:** `drawBatch` (`gx_render.cpp:2788-2795`), `applyGlState` (`:1682-1745`), `uploadUniforms`
(`:1860-1975`).

Three concrete reductions, in order of value per line changed:

1. **Skip the redundant `glBindBufferRange`** at `:2853-2856`. It already guards on
   `g_glc.uniformBuffer == ~0u`; extend the guard to "same buffer *and* same offset" so a batch
   whose XF block did not move issues no bind at all.
2. **Fold the XF block into the same map as the vertices.** It already is (`pc[]` at `:2831-2850`),
   so the only remaining per-batch cost is `glBindBufferRange` — see (1).
3. **Do not re-upload uniforms that the shader does not read.** `UNI()` checks `sp->loc >= 0`
   (`:1866`) before the call, which is correct, but it still *computes and memcmps* every one of the
   14 values every batch (`:1869-1974`). That is CPU, in `libsms_port.so`, and shows up as `batches`
   time. Cache the *inputs* (`g.bp[]` words) rather than the outputs: if none of the 20-odd BP words
   feeding `uploadUniforms` changed since the last batch, skip the whole function. In game the
   per-object draws change TEV, so this helps less than it sounds — measure before investing.

**Expected:** 5–15 ms/frame (the `batches` counter, not the driver share).

**The measurement:** `batches` ms/frame in the stats line (`gx_render.cpp:2006`) plus
`GL calls/frame by entry point` (`gl_loader.cpp:39-57`). Acceptance: total GL calls/frame drops by
≥ 25 % with identical `draws/frame`.

### 5.3 Fix 3 — internal resolution

**Where:** `gx_render.cpp:68-70` (`s_scale`), set from `rendererInit` (`:1423-1424`) and
`efbRebuild` (`:1369-1397`); settings side at `gx_settings.cpp:168-172`.

**Do not touch this until `copies` and `peeks` are measured.** It is the *only* fix that costs image
quality, and §7.2 shows it cannot be the primary cause at 7.6 fps.

If `copies + peeks > 10 ms/frame`: drop to **1x** first (that is a 16× reduction in EFB pixels and
removes all doubt), confirm the frame time falls, then walk back up to the highest scale that still
holds 60 fps. Do not jump to 2x as a "compromise" — 2x is 4× the pixels of 1x and the point of this
step is to make the EFB path *provably* not the bottleneck.

**Expected:** at 4x→1x, `copies` and `peeks` fall by ~16×; `textures`, `batches`, and draw count are
unchanged. If total frame time barely moves, the cause was never resolution — go back to 5.1.

**The measurement:** the `copies` and `peeks` fields of the stats line at 4x vs 1x, same scene.
Acceptance: `copies + peeks < 3 ms/frame` at whatever scale ships.

### 5.4 Fix 4 — EFB write-back readback (only if `copies` is large)

**Where:** `writeBackCopy` (`gx_render.cpp:3498-3546`), gated by `copyWriteBackEnabled()`
(`:3321-3328`, env `SMS_GX_COPY_WRITEBACK`).

Every texture copy is also encoded and read back to RAM (`:3505`, `:3541`) because some games read
the copied bytes on the CPU. Colosseum's use of this is **unmeasured**. Test with
`SMS_GX_COPY_WRITEBACK=0`: if the picture is still correct, the copies never needed write-back and
the whole encode+readback chain is dead weight.

**Expected:** 3–20 ms/frame if the game copies a lot and never reads back.
**The measurement:** `copies` ms with the env var 0 vs 1, plus a visual A/B in a scene with shadow
or reflection effects. Acceptance: `copies` < 1.5 ms/frame.

### 5.5 Fix 5 — peeks (only if `peeks` is large)

**Where:** `peekRaw` (`gx_render.cpp:3994-4055`), `peekSource` (`:3955-3965`).

Each group costs a full-EFB blit *down* to 640×528 plus a 1.29 MiB readback, up to 8 groups per
frame (`:3869`). Two cheap wins:

1. `peekSource` blits the **whole** EFB for a 1-texel question. Blit only the requested texel's
   neighbourhood (the API at `:3994` already knows `x, y`; the group machinery at `:4017` batches by
   "same draw generation", which is why it blits everything).
2. Cap `kPeekGroups` at 2 (`:3869`) and let the rest go synchronous (`:4014`) — synchronous is
   cheaper than 8 full-screen blits.

**Expected:** 5–25 ms/frame if the game peeks per object.
**The measurement:** `peeks` ms/frame. Acceptance: `peeks` < 1 ms/frame.

### 5.6 Fix 6 — the GL thread (do not turn it off; measure it)

`SMS_GX_GL_THREAD=0` (`gx_glthread.cpp:136-146`) removes one memcpy per GL call and the ring
bookkeeping, but it also removes the overlap between game logic and driver work. On a device that
is 63 % driver-bound, that overlap is worth more than the memcpy. **Expect it to be slower.** Run it
once as a *diagnostic*, not as a fix: if turning it off makes the frame dramatically worse, the
driver is the serialised resource (confirms §1); if it makes it better, the ring is the problem.

**The measurement:** total ms/frame with `SMS_GX_GL_THREAD=0` vs default, and `GPU waits` in both.
`GPU waits` is defined as "waiting for the GL thread" when the thread is active
(`gx_render.cpp:4274-4281`), which makes it the cleanest signal of GL-thread saturation.

---

## 6. The decision tree: counter value → cause

### 6.0 Get the line first

```
adb shell touch /sdcard/Android/data/dev.stonedmodder.colosseum.debug/files/gxstats
adb logcat -d | grep "stats:"
```

`gxstats` sets `SMS_GX_STATS=30` (`gx_render.cpp:48-52`, checked at `:1986`), so one line every 30
display frames. The line is printed at `gx_render.cpp:2000-2015` and has this shape:

```
stats: N frames, X draws/frame, Y vertices/frame, C shader compiles, U texture uploads,
       T ms/frame total (slowest W), G ms/frame in sms_gx (textures A, batches B, copies D,
       peeks E, GPU waits F), S synchronous GPU reads/frame
stats: L GL calls/frame, F2 batch flushes/frame, K KiB texture data hashed/frame,
       I texture invalidations/frame, V ms/frame decoding vertices, Z ms/frame idle
```

The same numbers are available structurally through `GXPC_GetTimes` (`gx_render.cpp:4267-4286`),
which is a better hook for a test than parsing logcat.

### 6.1 The tree

```
1. Is total T > 60 ms?
   no  -> you are not in the slow state; re-measure (vsync-locked scenes read 16.7 ms and lie).
   yes -> go to 2.

2. Is X (draws/frame) > 500?
   yes -> the problem is call count. Fix 1 (§5.1) then Fix 2 (§5.2). Do not touch resolution.
   no  -> a small number of draws is costing 100 ms; go to 3.

3. Is Y/X (vertices per draw) > 2000?
   yes -> vertex volume is real; check V4/V5 map cost and whether the game is drawing huge
          batched geometry. Look at 'V ms/frame decoding vertices'.
   no  -> each draw is cheap in geometry and expensive in state. Go to 4.

4. Which ms/frame term dominates G?
   textures A -> T2/T3: texture re-hash and re-upload (gx_texture.cpp:839,875).
                 Cross-check 'K KiB texture data hashed/frame'. K/1024 MB per frame at 60fps
                 must stay under ~30 MB/s or it is the problem.
   batches  B -> drawBatch CPU: uniforms, state, stream writes. Fix 2.
   copies   D -> writeBackCopy / copy shader. Fix 4.
   peeks    E -> peek groups. Fix 5.
   GPU waits F-> the driver or the GL thread is the serialised resource. Fix 1.

5. Is T - G large (> 20 ms) with G small?
   yes -> the time is outside sms_gx: PPC game logic, HSD, or present.
          Check 'ms/frame idle' (Z) and the present split in GXPC_GetTimes
          (present g_presentSeconds, swap g_swapSeconds, gx_render.cpp:4282-4283).
   no  -> G is the whole frame; the tree above already named it.
```

### 6.2 The two numbers that discriminate hardest

- **`GL calls/frame`** (`gx_render.cpp:2011-2014`). Divide by `draws/frame`. If the quotient is
  **> 25**, per-draw call count is the cause and Fix 2 is on the critical path. If it is **< 10**,
  the calls are not the problem and the cost is in payload size (map/unmap, readbacks).
- **`GPU waits`** (`gx_render.cpp:2002`, defined at `:4274-4281`). This is *waiting for the GL
  thread*, which is *waiting for the driver*. If `GPU waits` ≈ 63 % of the frame, the driver is the
  serialised resource and §1.1/§1.2 are confirmed without needing simpleperf at all.

---

## 7. Buffer strategy for Adreno 740

### 7.1 The hardware facts that matter

- **Tile-based deferred**: geometry is binned, then shaded per tile. A `glBlitFramebuffer` or a
  framebuffer switch forces a tile store/load; a resolve is not free. Every EFB copy in §2.4 ends a
  render pass (`gx_render.cpp:3669` binds a new FBO). Keep copies batched: do all draws that read
  the EFB *after* the pass, which `efbReadFbo`'s `s_resolvedGen` guard already tries to do
  (`:3280-3282`).
- **UMA**: no separate VRAM. Every upload is a write to the same LPDDR5X the GPU reads from. A
  buffer written and then read costs twice.
- **Uncached mappings**: Adreno's `glMapBufferRange` on a buffer in use costs a shadow copy. This
  is the 36.8 %.

### 7.2 The bandwidth arithmetic (why resolution is secondary)

EFB pixels at 1x widescreen for a 1920×970 window: `s_efbW = 640 × (1920/970) × 0.75 ≈ 950`
(`gx_render.cpp:1336`), so 950×528 = 501 600 px.

| scale | EFB px | RGBA8 colour | + depth | display-copy traffic/frame |
| --- | --- | --- | --- | --- |
| 1x | 0.50 M | 1.9 MiB | 3.8 MiB | ~4 MB |
| 2x | 2.01 M | 7.7 MiB | 15.3 MiB | ~15 MB |
| 3x | 4.51 M | 17.2 MiB | 34.4 MiB | ~34 MB |
| 4x | 8.03 M | 30.6 MiB | 61.2 MiB | ~61 MB |

At 4x, one display copy moves ~61 MB (read + write of a 30.6 MiB image). At 60 fps that is
3.7 GB/s, ~5 % of a 68 GB/s LPDDR5X. Even with 5 texture copies and 8 peek groups on top, the frame
stays under ~10 GB/s. **131 ms cannot be bandwidth.** State this in the fix review so nobody
"optimises" resolution and calls it done.

### 7.3 What to build

**Recommendation: persistent-coherent ring, one map for the process lifetime, 4 segments, 8–16 MiB.**

- `glBufferStorage(GL_ARRAY_BUFFER, total, nullptr, MAP_WRITE|MAP_PERSISTENT|MAP_COHERENT)` then one
  `glMapBufferRange` for the whole buffer — exactly what `gx_render.cpp:213-218` already does. Keep
  the mapping; never unmap.
- Keep the 4-segment fencing (`gx_render.cpp:197,244-257`): a segment is only rewritten after its
  `glFenceSync` has passed. This is what makes persistent mapping safe without stalling.
- Shrink from 128 MiB (`:1471`) to 8–16 MiB. At 1x a frame's vertex + index + XF payload is
  ~2–6 MB (§7.4), so 16 MiB gives 2–8 frames of history, which is more than the fence depth needs.
- Keep the 64 MiB display-list arena (`:316`) only if DL caching actually hits; measure
  `arenaUpload` (`:1623`) calls per frame first. If it is near zero, drop the arena and save 64 MiB
  of address space and driver bookkeeping.

**If `GL_EXT_buffer_storage` is absent** (it should not be on Adreno 740, but verify):
one `glMapBufferRange(WRITE|INVALIDATE_BUFFER)` per frame over a buffer sized for the worst frame,
all batches written into that mapping, one `glUnmapBuffer` at present. **Never** the current
per-batch map/unmap.

**Bytes/frame budget at 60 fps:** the driver's staging writes plus the GPU's reads of the same data
should stay under **5 % of UMA** = ~3.4 GB/s = **~56 MB/frame** hard ceiling, and under **8 MB/frame**
for the vertex/index stream in practice, because each byte is written by the CPU, read by the GPU,
and (on a map) possibly shadowed — i.e. 2–3× traffic. 8 MB/frame at 2.5× amplification is 20 MB of
real traffic per frame, 1.2 GB/s at 60 fps. That is the number to hold.

### 7.4 What a frame's stream payload actually is

Colosseum in game: order 50 k–150 k vertices/frame at 24–32 B (position/normal/colour/2 UVs), i.e.
**1.4–4.8 MB**, plus indices at ~1.5× vertex count × 4 B = 0.3–0.9 MB, plus the XF block 2.9 KiB per
state change (`gx_render.cpp:2838-2845`, 736 u32). So **2–6 MB/frame**. That fits the 8 MB budget
with no change to the game side. If `vertices/frame` from the stats line says 500 k, the vertex
loader (`gx_fifo.cpp:927 decodeVertices`) is decoding more than the scene needs and *that* is worth
a separate look — but it would show as `V ms/frame decoding vertices`, not as driver memcpy.

---

## 8. Thermal and sustained behaviour (20 minutes)

Not measurable from this lane, but the plan must not be invalidated by it:

- A 60 fps target must hold at the **throttled** clock, not the burst clock. Acceptance is a
  20-minute run, not a 30-second one.
- Throttling on a TBDR/UMA part shows up first as **memory** clock reduction, which hurts exactly
  the EFB traffic in §7.2 — another reason to ship at the lowest scale that looks acceptable rather
  than the highest that fits.
- Instrument it: log `stats:` every 30 frames for 20 minutes and plot `ms/frame total`. A monotonic
  rise with flat `draws/frame` and flat `GL calls/frame` is thermal, not algorithmic. That
  distinction is the acceptance criterion for "we fixed it" vs "we moved the cliff".

---

## 9. Vulkan: whether to revisit, and what it would take

### 9.1 The blocker, restated

`glslang` 15.0.0 (fetched at `ext/sms_gx/CMakeLists.txt:242-243`) has namespace-scope
`std::unordered_map` objects in `Scan.cpp` (`KeywordMap` at :325, `ReservedSet` at :756). Their
global constructors run **before `main()`** and fault at address `0x2` on this device. A one-file
`std::unordered_map` `.so` with the identical link recipe loads fine, so this is glslang plus the
pinned-symbol interaction, not the linker.

### 9.2 Is glslang needed at runtime? Yes — verified

`glvk_shader.cpp:363-411` builds a `glslang::TShader`/`TProgram` and calls `GlslangToSpv` **at
runtime**, in `linkProgram`, on a worker thread (`:406-411`, `:611-613`). It is also used for the
clear-shader SPIR-V (`glvk_draw.cpp:14`, `compileGlsl`). Nothing is precompiled: the Vulkan backend
has no SPIR-V blobs in the tree (`find ext/sms_gx -name '*.spv'` is empty), and the pipeline cache it
persists is a *driver* cache keyed by device/driver UUID (`glvk_device.cpp:254-294`), not shader
source.

### 9.3 Could the shaders be baked? Partly — and the machinery already exists

The shaders are **generated from GX state**, not authored: `genVS`/`genFS` build GLSL from a
`ShaderKey` (`gx_shader.cpp:108-289`, `:169`, `:577-581`). The key space is finite and bounded —
`programKeyValid` (`gx_shader.cpp:689-693`) asserts `numTexGens ≤ 8`, `numStages ≤ 16`, `numInd ≤ 4`,
`numChans ≤ 3`. But it is not *enumerable statically*: which keys occur depends on what the game
does.

What already exists to make it enumerable:

- `recordKey(key)` (`gx_shader.cpp:1266`, table at `:850`) records every key the game actually uses.
- `GXPC_SetShaderKeys` (`gx_render.cpp:3818`) lets a *recorded list* be replayed, and
  `tools/gx/shader_keys.py` is the tool that produces that list.
- The program-binary cache (`gx_shader.cpp:643`, magic `SMSGXPB1`) persists exactly the set of
  programs the game built, keyed by `ProgramKey` (`:577-585`).

So a bake pipeline is concrete and cheap: **run the game once on desktop with key recording on →
emit the key list → for each key, generate GLSL and run glslang offline → ship a SPIR-V blob table
keyed by `ProgramKey` → at runtime look up the blob instead of compiling.** Unknown keys fall back
to... nothing, which is the catch: a key not in the table means a missing shader at runtime, and the
fallback would have to be a slow path or a crash.

### 9.4 Cheaper than baking: fix glslang's initialiser

Two lines in the fetched `Scan.cpp` (turn the two namespace-scope maps into function-local statics
behind an accessor) removes the global constructor and the crash, keeps runtime compilation, and
unblocks Vulkan in a day. That is a **patch to a third-party tarball**, which is why it was not the
first move — but it is strictly less work than a bake pipeline plus a missing-shader fallback, and it
does not need the key space to be enumerable.

### 9.5 Verdict

**Do not revisit Vulkan until the GLES3 frame is at 60 fps.** Two reasons:

1. Vulkan would not fix the current bug. §1 says the cost is per-call data volume and submission
   frequency. A Vulkan backend with the same one-draw-per-batch structure and the same per-batch
   buffer writes would show the same shape — `glvk_draw.cpp:794` (`vkCmdDrawIndexed` +
   `drawRecorded()` per draw) submits a segment every 200 draws (`glvk_device.cpp:1229`), which is
   *better* than one submit per batch, but the pipeline and descriptor work per draw
   (`glvk_draw.cpp:676 pushDescriptors`) would eat the gain at 1 500 draws.
2. Once GLES3 is at 60 fps, the remaining argument for Vulkan is CPU overhead per draw — and by then
   the draw count will have been reduced by Fix 2, which shrinks that argument too.

If it is revisited, the order is: **(a)** patch glslang's two initialisers, verify the `.so` loads;
**(b)** bring up `glvk` with `SMS_VK_PORTABILITY_TEST=1` (`glvk_device.cpp:1055-1061`) to exercise
the reduced-feature paths; **(c)** only if (a) is refused, do the offline SPIR-V bake from the
recorded key list.

---

## 10. Acceptance tests

Each test names the counter, the number, and how to produce it. All are run from the device with the
`gxstats` trigger (`§6.0`); none require a rebuild.

| # | claim being proven | measurement | pass |
| --- | --- | --- | --- |
| A1 | draw count is the multiplier | `draws/frame` and `GL calls/frame` from the stats line; quotient | quotient recorded; if > 25, Fix 2 is on the critical path |
| A2 | the driver is the serialised resource | `GPU waits` as a fraction of total ms | > 40 % before fixes, < 10 % after |
| A3 | per-batch map/unmap is the memcpy | `simpleperf` top-5 before/after Fix 1 | `__memcpy_base_a55` leaves the top 5 |
| A4 | submissions per frame collapse | `ioctl` share in `simpleperf` | < 5 % (from 16.8 %) |
| A5 | the persistent map is live | the 2-line log from §5.1 step 1 | `persistent != nullptr` logged |
| A6 | resolution is not the cause | `copies + peeks` ms at 4x vs 1x, same scene | if both < 3 ms at 1x and total is unchanged, A1/A2 own the frame |
| A7 | write-back is unnecessary | `SMS_GX_COPY_WRITEBACK=0` A/B, visual + `copies` ms | picture identical, `copies` < 1.5 ms |
| A8 | peeks are bounded | `peeks` ms with `kPeekGroups` 8 vs 2 | `peeks` < 1 ms |
| A9 | 60 fps in game | `stats:` total ms over 600 frames in the overworld | ≤ 16.6 ms mean, ≤ 20 ms slowest |
| A10 | 60 fps in a battle | same, battle scene | ≤ 16.6 ms mean |
| A11 | sustained | 20-minute run, `stats:` every 30 frames | mean ≤ 16.6 ms at minute 20, no monotonic rise |
| A12 | nothing regressed visually | side-by-side capture, title + overworld + battle | no missing lines/points vs current (see `ANDROID-GLES3-LIMITS.md` for the known-lossy set) |

A9 and A10 are the real acceptance; A1–A8 exist so that A9 is reached by fixing a known cause
rather than by guessing.

---

## 11. Known losses that are *not* perf (do not chase them here)

From `docs/ANDROID-GLES3-LIMITS.md`, still open and orthogonal to this plan: geometry-shader GX lines
draw nothing (`gx_shader.cpp:1069 genLineGS`), `glPointSize` is a stub, logic ops and LOD bias are
dropped, `glClipDistance` is unsupported. A12 must therefore compare against the *current* GLES3
output, not against desktop.

One of these is a perf risk in disguise: **lines**. If line draws are currently dropped, fixing them
(`ANDROID-GLES3-LIMITS.md` item 3, CPU-side quad expansion) adds draws. Budget for it: a scene with
many GX lines could add 10–20 % to `draws/frame`. Measure `draws/frame` in a scene with visible line
geometry *after* the line fix, not before.

---

## 12. Order of work, summarised

1. Get one `stats:` line in game. Nothing below is justified without it. (§6.0)
2. Read `draws/frame`, `GL calls/frame`, and `GPU waits`. (§6.1)
3. Log whether the persistent map is live. (§5.1 step 1)
4. Fix the per-batch map/unmap → one map per frame. (§5.1) — expect 20–50 ms.
5. Re-measure. If still > 30 ms, cut per-batch calls. (§5.2) — expect 5–15 ms.
6. Only then, resolution. (§5.3) — expect up to 16× on `copies`+`peeks`, which may be 0.
7. A9/A10/A11 as the gate. Vulkan stays parked. (§9.5)
