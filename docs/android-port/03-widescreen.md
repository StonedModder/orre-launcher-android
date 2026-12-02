# 03 — Widescreen: the game's native support, and the app's wide layouts

Status: audit + specification. Every claim is anchored to `file:line` in one of the two trees:

- **port** = `/var/home/ps5/workspace/port` (the desktop decomp+port tree; the Android build applies
  `colo-droid/patches/android/*.patch` into a mirror of it)
- **app** = `/var/home/ps5/workspace/colo-droid` (Kotlin/Compose launcher, 32-bit armeabi-v7a)

The document has two halves, because "widescreen" is two separate features that happen to share a
name:

- **Part A** — the *game's* picture. The native port already implements widescreen
  (`host/widescreen.c`, `host/gx_glue.cpp`, `ext/sms_gx/src/gx_render.cpp`). What is missing is a
  way for the Android app to tell it what shape to draw.
- **Part B** — the *app's* own layouts and the companion panel on the second display. These exist
  and are tested, but were sized against assumptions the Thor's real geometry breaks.

---

## 0. Measured facts this document is built on

| Fact | Value | Evidence |
| --- | --- | --- |
| Top panel | id 0, 1080×1920, override **1920×1080** | brief; `docs/DUAL-SCREEN.md:8` |
| Bottom panel | id 4, "Screen-2", 1080×1240, override **1240×1080** | brief; `docs/DUAL-SCREEN.md:8` |
| Density | 369 dpi | brief |
| Display flags | bottom carries `FLAG_PRESENTATION` and `FLAG_SECURE` | brief; `SecondScreenController.kt:56` |
| Host capture of the bottom panel | `screencap -d 4` returns a **0-byte** file (FLAG_SECURE) | brief; `docs/HANDOFF.md:99-101` |
| Bottom-panel capture that works | `PixelCopy` on the panel's own window | `SecondScreenController.kt:282-330` |
| App ABI | `armeabi-v7a` only (ILP32 struct layouts) | `docs/PROGRESS.md:164-196` |
| Renderer | GLES3, 32-bit, `libsms_gx.a` | `docs/HANDOFF.md:57-59` |
| Game boots at 1920×970, 60 fps | title screen | `docs/HANDOFF.md:63` |

dp arithmetic at density 369 (factor `160/369 = 0.43360`):

| Panel | px | dp | WidthClass (`Foundation.kt:50-54`) |
| --- | --- | --- | --- |
| Top, landscape | 1920×1080 | **832.5 × 468.3 dp** | **MEDIUM** (600–839): rail, one content column |
| Bottom, landscape | 1240×1080 | **537.6 × 468.3 dp** | **COMPACT** (< 600): bottom bar, one pane |

Both panels are `heightDp = 468`, so `LocalDenseLayout` is **true** on both
(`Foundation.kt:59-62`, `AppShell.kt:132`).

---

# Part A — the game's native widescreen

## A.1 The model in one paragraph

The renderer draws into an EFB that is `640 * wide` game pixels across and 528 lines tall, where
`wide` is "display width over 4:3". The game keeps working in 640-wide coordinates; every draw,
copy, scissor and peek is mapped into the wider EFB by one per-draw transform chosen in
`drawXMapExact()` (port `ext/sms_gx/src/gx_render.cpp:2391-2467`). The 3D camera is widened on the
game's side (port `host/mtx.c:198-222`), 2D that spans the frame is stretched, 2D artwork is
centred, and 2D the game laid out at the 4:3 frame's edges is carried out to the wide frame's edges
(`extendToSides`/`extendSheet`/`extendTiles`/`extendBackdrop`, `gx_render.cpp:2600`, `2959`,
`3063`, `3202`). Presentation letterboxes that EFB into the window at
`aspect = 4/3 * efbW/640` (`gx_render.cpp:4085-4099`).

`wide` is **never** an aspect ratio. It is always `display_aspect / (4/3)`: `1.0` is 4:3 with no
widening, `16:9` is `1.3333`. Two call sites spell this out — `host/gx_glue.cpp:44` multiplies by
`3.0f/4.0f`, and the settings menu builds its list in the same units
(`ext/sms_gx/src/gx_settings_extra.cpp:88-104`).

## A.2 Data flow

```
COLO_WIDESCREEN ──► colo_platform_init()          port/host/gx_glue.cpp:38-45
                      ├─ GXPC_SetWidescreenAuto(1)      ("auto")        :42
                      └─ GXPC_SetWidescreen(a/b*3/4)                   :44
                             └─ s_wide = max(1.0, v)   gx_render.cpp:4258-4261
                                    │
  rendererInit() ───────────────────┴─► setWide(s_wide)   gx_render.cpp:1434 → 1352-1363
                                            s_efbW    = efbWidthFor(wide)   1336
                                            s_ox      = (s_efbW-640)/2      1355
                                            s_stretch = s_efbW/640          1356
                                            s_hudEdges= s_hudWanted && s_efbW!=640   1357
                                    │
  per draw ──► drawXMapExact() (a,b,clip)  gx_render.cpp:2391-2467
               extendToSides/Sheet/Tiles/Backdrop   2600/2959/3063/3202
                                    │
  GXPC_PresentXFB ──────────────────┴─► letterbox or fill   gx_render.cpp:4075-4099
```

`GXPC_SetWidescreen` is **inert once the EFB exists** — `if (s_ready) return;`
(`gx_render.cpp:4259`). It must run before the context is created. Runtime changes go through
`rendererSetWide()` (`gx_render.cpp:1403`).

## A.3 Every env var that touches widescreen

| Var | Values actually accepted | Read at | What it does |
| --- | --- | --- | --- |
| `COLO_WIDESCREEN` | `auto`, or `W:H` via `sscanf("%f:%f")` — `16:9`, `21:9`, `4:3`, `16:10`, `1.148:1` all parse; floats allowed | port `host/gx_glue.cpp:38-45` (renderer), `host/widescreen.c:37-38` (game side) | `W/H * 0.75` → `GXPC_SetWidescreen`. `auto` also calls `GXPC_SetWidescreenAuto(1)` and seeds 16:9 |
| `COLO_WIDESCREEN_HUD` | the exact string `center`; anything else (including empty) = edges | port `host/widescreen.c:112-114` | Keeps the HUD windows the game parks at the 4:3 frame's edges in the **centre** instead. Only meaningful while `widened()` |
| `COLO_WIDESCREEN_EDGES` | comma-separated **hex** window ids, ≤32, e.g. `37,38,40,41` | port `host/widescreen.c:174-190` (XD only) | Test aid: replaces the built-in edge-window list |
| `COLO_WIDESCREEN_LOG` | presence test only | port `host/widescreen.c:221-234` (XD only) | Logs each window id the first time one of its sprites is drawn at a new place, with layer id and position — how the id list was found |
| `COLO_TEST_SHADOW_SIZE` | `WxH`, e.g. `640x480` | port `host/widescreen.c:93-99` | Test aid: draws every shadow at that size |
| `COLO_SHADOW_NARROW` | `0` disables; anything else / unset enables | port `host/widescreen.c:96-100` | Turns the 640→632 shadow narrowing off |
| `SMS_WIDESCREEN_HUD` | `edges`; anything else = off | port `ext/sms_gx/src/gx_render.cpp:1433` | Renderer-side HUD-pane mover (outer thirds → edges, `gx_render.cpp:138-163`, `4154-4210`). The Sunshine-lineage path; these two games use the edge anchor instead |
| `SMS_ASPECT` | `stretch`, `integer`; anything else = keep | port `gx_render.cpp:1098` | Presentation policy, consumed at `gx_render.cpp:4088-4097` |
| `SMS_GX_DEBUG_XMAP` | presence test | port `gx_render.cpp:2471-2483` | Logs each distinct viewport/projection and its `(a,b,clip)` |
| `COLO_FPS` | `60`, `30`, `120` | port `host/vi.c:9-17,28` | `120` halves the VI step (the timer ticks twice per retrace). Both Thor panels are 120 Hz |

Defaults: `run.sh:14` exports `COLO_WIDESCREEN=auto`; a bundled standalone exe sets `auto` itself
if unset (`host/main.c:330`); `run.cmd:9` likewise. **In an Android app process none of these run**
— see A.7.

## A.4 `host/gx_glue.cpp` — the only place the env var becomes a number

```
33  /* COLO_WIDESCREEN=16:9 (or 16:10, 21:9, ...): a wider picture. ... auto is as wide as the
36   * window, whatever its shape ...; the window opens at 16:9 */
38  if (const char* w = getenv("COLO_WIDESCREEN")) {
39      float a = 0, b = 0;
40      if (!strcmp(w, "auto")) { a = 16; b = 9; GXPC_SetWidescreenAuto(1); }
44      if ((a > 0 || sscanf(w, "%f:%f", &a, &b) == 2) && a > 0 && b > 0)
            GXPC_SetWidescreen(a / b * 3.0f / 4.0f);
45  }
```

Three consequences that matter on a fixed-shape device:

- **`auto` is not "unset".** It sets `s_wide = 1.3333` *and* turns on window following. On Android
  the "window" is the surface's shape, so `auto` resolves to the panel's aspect — desirable on the
  top panel, wrong on the bottom one (A.8).
- **Unparseable or absent → 4:3.** No call at all; `s_wide` stays `1.0f` (`gx_render.cpp:86`), EFB
  stays 640 wide. This is the state a freshly started app process is in, and the reason
  `WideScreenRuntime.kt:112-115` exists.
- **Once-only.** See A.2.

## A.5 `host/widescreen.c` — the game-side fixes, completely

Read the header comment (`widescreen.c:1-26`) first: it is the specification the code implements.

**`widened()` (`widescreen.c:32-41`)** — the gate everything hangs off:

```
37  const char* e = getenv("COLO_WIDESCREEN");
38  w = e && (!strcmp(e, "auto") || (sscanf(e, "%f:%f", &a, &b) == 2
                                     && b > 0 && a / b > 4.0f / 3.0f + 0.01f));
```

Note the asymmetry with `gx_glue.cpp`: this asks "is the picture *actually* wider than 4:3", with a
1 % dead band, and treats `auto` as unconditionally true. The answer is cached in a `static int` on
first call and never re-read (`widescreen.c:34-39`).

What it guards:

| Fix | Where | Why |
| --- | --- | --- |
| `gfxWorldToScreen` remap | `widescreen.c:44-52` | The game projects through its 4:3 camera onto 640 columns and `fn_80191118` culls past `-100..740`; on a wide frame models vanished at the sides. The shown position is scaled back into 640 columns |
| Heat haze | `widescreen.c:54-79` | The distortion effect copies the whole 640×480 scene and ripples a quad over it; `_distortionEffectUpdateMatrices` maps the quad by projecting through the 4:3 camera. While it runs, `__wrap_gfxProjectPoint` reports columns of the *wide* copy scaled back to 640 |
| Shadow size | `widescreen.c:83-102` | A shadow is drawn into a corner and copied out as a texture. Battles ask for 640×480 — the whole GameCube frame width — which the renderer treats as scene and widens, so the shadow came out squeezed with unfilled sides and the battle floor went black outside a wedge. Any shadow asked for `>= 640` is drawn at **632** (`widescreen.c:100`) |
| HUD at the edges | `widescreen.c:104-154` (Colosseum), `155-243` (XD) | See A.9 |
| XD cameras in menu windows | `widescreen.c:245-284` | A `menuModel` camera draws into a 4:3 part of the screen; `C_MTXPerspective` must not widen it (`colo_xd_camera_in_part`, `mtx.c:210`) |
| XD PC box page turn | `widescreen.c:286-294` | `colo_xd_wide_right()` = `320 + (efbW+1)/2`, XD's 2D right edge; used by `patches/series-xd/623-xd-pc-box-widescreen.patch` |

**Edge anchor, Colosseum (`widescreen.c:118-154`).** The game records its frame's drawing and
plays it back later, so "which window is being drawn" is gone by the time it reaches GX. The port
appends its own command **92** around the edge windows (`edge_anchor`, `widescreen.c:128-140`;
replayed by `gfxPlayCommands`, `tools/manual_fixes.py`), which calls `GXPC_SetEdgeAnchor2D` when
the buffer runs (`host/gx_glue.cpp:104`, `ext/sms_gx/src/gx_fifo.cpp:219-242`). Window ids
(`widescreen.c:123-126`): `0x45-0x4A` battle status panels, `0xF1-0xF4` Poké Ball rows, `0xFF`
target arrows, `0x13` title portraits, `0x41`/`0x109` field menu.

**Edge anchor, XD (`widescreen.c:155-243`).** XD records each layer into a FIFO the GPU runs later,
so the mark goes into the FIFO of the layer the sprite draws on (`mark()`,
`widescreen.c:210-214`). Default ids (`widescreen.c:183`): `0x37,0x38,0x40,0x41` battle panels,
`0x42-0x45` ball rows, `0x57,0x58` field menu, `0xDB`/`0x64` save name+playtime, `0x97` field
notices, `0xC1` Miror Radar. `has_fifo()` (`widescreen.c:204-208`) refuses to mark a layer whose
current pass has no FIFO — forcing one made `SetupFifo` wait forever (`widescreen.c:199-203`).

## A.6 The mapping, in numbers

`efbWidthFor` / `setWide` (`gx_render.cpp:1335-1336`, `1350-1363`):

```
efbWidthFor(wide) = wide > 1.0 ? (int(640*wide + 1) & ~1) : 640    // even width
s_ox      = (efbW - 640) / 2
s_stretch = efbW / 640
```

| `wide` | aspect | `s_efbW` | `s_ox` | `s_stretch` | note |
| --- | --- | --- | --- | --- | --- |
| 1.000 | 4:3 | 640 | 0 | 1.000 | original |
| 1.148 | (n/a) | 640 | 0 | 1.000 | **clamped** — see A.8 |
| 1.200 | 16:10 | 768 | 64 | 1.200 | |
| 1.333 | 16:9 | **854** | 107 | 1.334 | the Thor's top panel |
| 1.750 | 21:9 | **1120** | 240 | 1.750 | |
| 3.000 | 4:1 | 1920 | 640 | 3.000 | `auto`'s cap |

`fitScale()` (`gx_render.cpp:1341-1348`) drops the internal resolution multiple if `efbW * scale`
would exceed the GPU's max texture/viewport — relevant on a 32-bit GLES3 Adreno.

Per-draw outcome, in the order `drawXMapExact()` decides it (`gx_render.cpp:2391-2467`):

1. `s_stretch2D` and a fade drawing → stretch the whole frame (`a = s_stretch`).
2. `s_wide2D` → 4:3 scale, centred (`b = s_ox`); the map screen's path.
3. Viewport not full width → centred at `b = centredOffset(cx)`.
4. Full-width ortho: artwork stays centred (`b = s_ox`), fades/masks/alpha-only and screen copies
   are stretched (`gx_render.cpp:2440-2466`). "Artwork" = stage-0's texture is a real image ≥32×32
   that is not an EFB copy (`gx_render.cpp:2451-2459`).
5. Full-width perspective: stretched, `clip = 1/s_stretch` when the game did not widen that
   projection — and if `s_edgeAnchor2D` is on and the draw lies wholly on one side of centre,
   pushed to that edge by `b = ±s_ox` (`gx_render.cpp:2429-2437`).

2D background extension, all keyed off `s_efbW != 640`:

- `extendToSides()` (`gx_render.cpp:2600-…`) — quads and lines touching an edge of the 4:3 frame
  are continued to the wide frame's edge, positions and UVs alike. Colosseum's runs only on frames
  that drew the menu backdrop gradient (`s_menuBackdrop`, `gx_render.cpp:2497`, `2659`); XD sets
  `GXPC_SetEdgeFill2D(1)` at init (`host/gx_glue.cpp:49`) so every frame qualifies. A quad counts as
  settled after 4 frames so sliding pieces leave no streak (`heldInPlace`, `gx_render.cpp:2566-2581`;
  XD relaxes it to "appeared in place", `2572-2576`).
- `extendSheet()` (`gx_render.cpp:2949-2974`) — one translucent quad over the frame (Colosseum's
  sandstorm, XD's weather sheets); skipped if its texture clamps or it draws the frame back.
- `extendTiles()` (`gx_render.cpp:3063`).
- `extendBackdrop()` (`gx_render.cpp:3202-3208`) — a frame-sized opaque backdrop
  (`frameSizedBackdrop()`, `gx_render.cpp:2342-2355`: 4–16 verts, opaque, depth-written, 640×480
  image) has its colours carried out to the sides.

Presentation (`gx_render.cpp:4075-4099`):

```
4085  float aspect = 4.0f/3.0f * float(s_efbW) / float(EFB_W);
4087  const float off = winW / (winH * aspect);
4088  const bool fill = s_post.aspect == 1 || (s_post.aspect == 0 && off > 0.995f && off < 1.005f);
4094  if (s_post.aspect == 2 && ...) { snap to whole multiples of 480 }
4098  int ox = (winW - vw) / 2, oy = (winH - vh) / 2;
```

The 0.5 % band is why the top panel is clean: `1920 / (1080 * 1.77917) = 0.99922` → filled, no bars.

## A.7 How the setting reaches the core today — and why it does not

This is the single most important finding in Part A. **Nothing in the app currently tells the core
what width to draw.**

**What exists (app side).** A complete, tested runtime bridge:

- `WideScreen.nativePermille(mode, wDp, hDp)` (`WideScreen.kt:126-141`) turns the mode into
  thousandths of 4:3: `NARROW → 1000`, `WIDE → 1333`, `AUTO → round(750 * wDp / hDp)`, clamped
  `coerceIn(1000, 3000)` (`WideScreen.kt:140`).
- `WideScreenNative.setPermille()` (`WideScreenRuntime.kt:41-62`) calls one `external fun
  nativeSetWidth(permille: Int)` (`WideScreenRuntime.kt:61`) and swallows `UnsatisfiedLinkError` /
  `NoSuchMethodError` / `SecurityException` into `false`.
- `WideScreenBridge` (`WideScreenRuntime.kt:85-116`) memoises the last **confirmed** value and skips
  duplicates; `pushOnStart` resets the memo so a new core gets the value again
  (`WideScreenRuntime.kt:145-148`).
- `AppShell` pushes on every settings/size change (`AppShell.kt:125-131`).
- Tests: 11 in `WideScreenBridgeTest.kt`, 13 in `WideScreenTest.kt`, 8 in
  `WideScreenPictureTest.kt`.

**What does not exist (core side).** The symbol the bridge calls is
`Java_dev_stonedmodder_colosseum_ui_main_WideScreenNative_nativeSetWidth`. Grepping both trees for
`nativeSetWidth`, `Java_dev_` and `JNIEXPORT` finds **nothing in the port and nothing in
`patches/android/`**. The port exports no JNI symbols at all (its Android entry point is
`SDL_main` in `host/android_main.c`, which exists only inside
`patches/android/0004-host-android-glue.patch:76-111`). So today every push returns
`WideScreenOutcome.Unavailable` and the game draws 4:3 whatever the chip says. That is a silent
failure by design (`WideScreenRuntime.kt:22-25`), which is right for an old core and wrong for
shipping: it means no screenshot in the repo proves the picture ever widened.

**Why not an env var before `dlopen`.** The obvious mechanism — `setenv("COLO_WIDESCREEN", …)`
before `System.loadLibrary("sms_port")` — is *technically* available, because the game runs in the
same process as the launcher (no `android:process` in `AndroidManifest.xml:21-59`; `SdlGameActivity`
is an `SDLActivity` in-process, `SdlGameActivity.kt:24-30`). But the repo has already measured that
env-var export does not work for the one variable it tried:

> "Measured: the app cannot export `COLO_COMPANION` into SDL's process, so relying on the variable
> alone left the panel on 'Waiting for the game' forever." — `AppContainer.kt:69-70`

The working contract that replaced it is a **file both sides agree on without being told**
(`CompanionStatePath.portDefaultFor`, `CompanionState.kt:310-315`: `<disc>.companion.json` beside
the disc). That is the pattern this repo trusts, and it is the pattern widescreen should follow for
the *initial* value, with the JNI setter for live changes.

**Recommended mechanism, in priority order.**

1. **Implement the JNI setter the app already calls.** Add to the port (or to a new
   `patches/android/00xx-host-android-widescreen.patch`):

   ```c
   /* host/widescreen.c, under #ifdef __ANDROID__ */
   JNIEXPORT void JNICALL
   Java_dev_stonedmodder_colosseum_ui_main_WideScreenNative_nativeSetWidth(JNIEnv* env, jclass c, jint permille)
   {
       extern void colo_widescreen_request(float wide);   /* stores; applied at the frame boundary */
       colo_widescreen_request((float)permille / 1000.0f);
   }
   ```

   with `colo_widescreen_request` writing an atomic that the GL thread picks up beside
   `followWindowShape()` (`gx_platform.cpp:1588-1611`) and applies via `rendererSetWide()`
   (`gx_render.cpp:1403`) — exactly the code path `followWindowShape` already uses, including its
   "same EFB, do nothing" check (`gx_platform.cpp:1605`). This keeps the contract
   `WideScreenRuntime.kt:56-61` documents ("stores on the calling thread, applies at the next frame
   boundary") and needs no new app-side code.
2. **Seed the initial width from a file**, so the very first frame is already right rather than
   4:3-for-one-frame: `files/widescreen.txt` beside `settings.json` (`AppContainer.kt:53`), read in
   `host/android_main.c` before `colo_platform_init()`. One line, the same `W:H` string
   `COLO_WIDESCREEN` takes, so there is one parser (`host/gx_glue.cpp:44`) and no second convention.
3. **Do not** rely on `setenv` alone. It may work in-process; the repo has one measured case where
   it did not, and a preset that silently does nothing is worse than a preset that is one frame late.

The app-side change is then small: `WideScreenRuntime.pushOnStart` is already called by the game
surface (`AppShell.kt:123-131`), so once the symbol exists the picture follows the chip with no new
wiring.

## A.8 The presets the app must expose, and the exact strings

The renderer's own settings list is `{1.0, 1.2, 1.3333, 1.75}` plus whatever is in force, labelled
`Original (4 by 3)`, `16 by 10`, `16 by 9`, `21 by 9` (`gx_settings_extra.cpp:88-104`), applied at
the next area boundary (`gx_settings_extra.cpp:353-362`). The Android preset list must be a
different list, because it has to be expressible **before the core starts** and because two of its
entries are about the *panel*, not the game.

| Preset (UI) | `COLO_WIDESCREEN` / file line | `permille` for the JNI | `wide` | `s_efbW` | Top 1920×1080 | Bottom 1240×1080 |
| --- | --- | --- | --- | --- | --- | --- |
| **4:3** | `4:3` | 1000 | 1.0000 | 640 | pillarbox 240 px/side | letterbox 75 px top/bottom |
| **16:9** | `16:9` | 1333 | 1.3333 | 854 | **fills exactly** | letterbox 191 px top/bottom |
| **21:9** | `21:9` | 1750 | 1.7500 | 1120 | letterbox 128 px top/bottom | letterbox 274 px top/bottom |
| **Fill** | `auto` | `750*wDp/hDp` (clamped) | window | — | = 16:9, 854 | **collapses to 4:3**, 640 |
| **1.148 (panel native)** | `4:3` + host cover-crop | 1000 | 1.0000 | 640 | n/a | **fills, crops 100 px/side** |

Derivations, so the numbers can be re-checked:

- Top panel, 4:3: 1080-tall 4:3 is 1440 wide in a 1920 panel → `(1920-1440)/2 = 240` px per side.
- Top panel, 16:9: 854-wide EFB at aspect 1.77917 → `1920/(1080*1.77917) = 0.99922`, inside the
  0.5 % band (`gx_render.cpp:4088`) → filled.
- Top panel, 21:9: `1920/1.75 = 1097` tall in 1080 → `(1080-1097)/2 = -8.5`… i.e. **height** is the
  constraint: a 21:9 picture in a 16:9 panel is letterboxed to `1920 × 1080` with **128–129 px bars
  top and bottom** (`1920/2.3333 = 822.9` tall → `(1080-823)/2 = 128.5`).
- Bottom panel, 4:3: 1240-wide 4:3 is 930 tall → **75 px** bars.
- Bottom panel, 16:9: 1240-wide 16:9 is 697.5 tall → **191 px** bars.
- Bottom panel, 21:9: 1240/2.3333 = 531 tall → **274 px** bars.
- Bottom panel, 1.148 fill from 4:3: 1080-tall 4:3 is 1440 wide, crop to 1240 → **100 px per side**,
  keeping 86.11 % of the frame.

**The bottom panel's native 1.148:1 is not expressible as a `COLO_WIDESCREEN` value, and must not
be offered as one.** Four independent clamps make `wide = 0.8611` impossible:

- `GXPC_SetWidescreen`: `s_wide = widthOver43 > 1.0f ? widthOver43 : 1.0f`
  (`gx_render.cpp:4260`);
- `efbWidthFor`: returns 640 for anything ≤ 1.0 (`gx_render.cpp:1336`);
- `followWindowShape`: `want = max(1.0f, min(3.0f, w/h * 0.75f))` (`gx_platform.cpp:1604`);
- `widened()`: requires `a/b > 4/3 + 0.01` (`host/widescreen.c:38`).

So "Fill" on the bottom panel does two different things depending on which display the game is on,
and the app must be explicit about it:

- **Game on the top panel, Fill** → `auto` → 16:9 → fills. Correct, no special case.
- **Game on the bottom panel, Fill** → `auto` clamps to 4:3 and letterboxes with 75 px bars. If the
  player asked to fill, the honest implementations are (a) `4:3` plus a compositor cover-crop in the
  SurfaceView's scale matrix, or (b) name the preset "4:3 with bars" on that panel. **Never**
  `SMS_ASPECT=stretch` for this: stretching a 4:3 EFB into a 1.148 surface is a 16 % vertical
  stretch of every sprite and shadow.

## A.9 What breaks at 1.148, and whether `COLO_WIDESCREEN_HUD=center` is right there

`host/widescreen.c` names its own failure modes; each is a fixed bug and therefore a live
constraint.

1. **Shadows** (`widescreen.c:8-13`, `83-102`). A battle shadow is drawn 640×480 and copied out as a
   texture; the renderer takes a 640-wide depth-written draw as scene and widens it, so the shadow
   landed squeezed in the middle of its copy with unfilled sides, and the floor shaded by that copy
   went black outside a wedge. The fix narrows any `>= 640` shadow to 632 (`widescreen.c:100`). At
   21:9 the copy is 1120 wide and the 632-wide shadow is 56 % of it; at 4:1 it is 33 %. **At 1.148
   nothing breaks at all** — `widened()` is false, `s_efbW == 640`, `s_ox == 0`, and none of this
   code runs. That is the paradox of the bottom panel: it is *narrower* than 4:3, so it is the one
   case with zero widescreen risk and zero widescreen benefit.
2. **Heat haze** (`widescreen.c:54-79`). The scene is drawn twice and copied out whole, then a quad
   ripples that copy back. `_distortionEffectUpdateMatrices` maps the quad by projecting through the
   4:3 camera onto 640 columns and dividing by 640; on a wide frame the quad stands `s_ox` further
   right and the copy is wider, so the scene inside came out stretched about the middle **with a
   hard edge where the quad ended**. Fixed by rewriting the projected columns while that function
   runs. The wider the frame, the further that hard edge sits from centre.
3. **2D backgrounds** (`gx_render.cpp:2489-2504`). Colosseum's menus are a gradient quad across the
   whole 4:3 frame with sprites on top and bars that stop at its edges. Only frames that drew the
   gradient are extended, and the extension carries colours "on as they were changing" and repeats
   the last column. At 21:9 that is 240 px per side bridged from a 640-wide source: fine for a flat
   colour or a repeating texture, a visible flat band for a stretched gradient.
4. **Menu panels and bars** (`gx_render.cpp:2539-2545`). A quad sliding in crosses the edge on the
   way and streaks if continued too early; the 4-frame settle is the fix, and the streak distance is
   `s_ox`.
5. **Weather sheets** (`gx_render.cpp:2956-2958`, `2972`, `3001-3002`). XD's sandstorm and Sunny Day
   tint are sized for the 4:3 view; they are carried out only if the texture repeats both ways, and
   only for one quad over the frame's whole height. A clamped texture leaves a seam at ±`s_ox`.
6. **Models vanishing at the sides** (`widescreen.c:20-24`). `gfxWorldToScreen` projects onto 640
   columns and the bound test culls past `-100..740`; the renderer shows more than 640. The wrap is
   `#if !COLO_XD` (`widescreen.c:44`).
7. **HUD** (`widescreen.c:15-18`). Panels/arrows/portraits to the edges, everything else in the 4:3
   middle — a decision, with `COLO_WIDESCREEN_HUD=center` as the escape hatch.

**`COLO_WIDESCREEN_HUD=center` at 1.148:1 — yes, and it is not a matter of taste.** Three reasons:

- At 1.148 the game is a 4:3 picture. `hud_edges()` returns 0 anyway (`widescreen.c:113`), so the
  variable is inert — but if the app implements 1.148 as *cover-crop* (A.8), the outer 100 px of the
  frame on each side is exactly what the crop removes, and that is where the edge-anchored panels
  live (`gx_render.cpp:2429-2437` pushes them to `b = ±s_ox`). Setting `center` is what guarantees
  no panel is half-cropped if the render width is ever raised on that panel.
- The bottom panel is 1080 px tall at arm's length on a 3.92" screen; the eye pairs a status panel
  with its Pokémon by proximity, and at 1.148 there is no horizontal slack to spend.
- It is free: the value only changes where seven window ids are drawn, not the picture.

Per-preset recommendation:

| Preset | `COLO_WIDESCREEN_HUD` | Why |
| --- | --- | --- |
| 4:3 | `center` (inert) | consistent, and correct if cover-cropped |
| 16:9 top | **unset → edges** | 107 px of extra frame per side; this is how the games look on a 16:9 TV |
| 16:9 bottom (191 px bars) | `center` | the picture is only 697 px tall; bars already frame it |
| 21:9 | `center` | 240 px/side puts a panel ~40 % of a panel-width from what it labels |
| Fill (top = 16:9) | edges | same as 16:9 |
| 1.148 fill (bottom, cropped) | **`center`** | the crop removes exactly the edges the panels would occupy |

Because `hud_edges()` caches in a `static` (`widescreen.c:110-114`), this is a **start-of-process**
decision: the app must set it before the core loads, and the settings screen must say "restart".

---

# Part B — the app's own wide layouts and the companion panel

## B.1 What the WideScreen code actually is

Three files, and the brief's names are slightly off — there is no `WideScreenPicture.kt`,
`WideScreenBridge.kt` or `core/data/WideScreenSettings.kt`:

| Piece | File | What it decides |
| --- | --- | --- |
| Mode → width class | `ui/main/WideScreen.kt:30-42` (`resolve`), `52-65` (`toggled`), `71-75` (`next`), `78-89` (labels) | Which launcher frame to draw |
| Mode → game picture | `ui/main/WideScreen.kt:99-141` (`WIDE_OVER_43`, `picture`, `nativePermille`) | Thousandths of 4:3 for the core |
| Bridge + JNI face | `ui/main/WideScreenRuntime.kt:29-32` (`WideScreenSink`), `41-62` (`WideScreenNative`), `85-116` (`WideScreenBridge`), `124-148` (`WideScreenRuntime`) | Whether and when to push |
| Setting | `core/Models.kt:184-193` (`WideScreenMode`), `212` (`Settings.wideScreen`), persisted to `files/settings.json` (`AppContainer.kt:53`) | The player's choice |
| Frame buckets | `ui/main/components/Foundation.kt:43-56` | COMPACT / MEDIUM / EXPANDED at 600/840 dp |
| Call site | `ui/main/AppShell.kt:112-118` (frame), `125-131` (push) | |

The design is sound and unusual in a good way: `resolve` maps the override onto the *existing*
width classes rather than bespoke branches (`WideScreen.kt:24-29`), and `AUTO` deliberately resolves
to COMPACT when a companion panel is live, so the panel is the second surface instead of the window
splitting twice (`WideScreen.kt:35-39`).

## B.2 The audit against the real panels: three concrete gaps

**Gap 1 — the top panel in landscape is MEDIUM, not EXPANDED.** 1920 px at 369 dpi is **832.5 dp**,
which is below the 840 dp threshold (`Foundation.kt:51`). So on the Thor's own top panel:

- `hasRail` is true (MEDIUM ≥ 600) — the rail appears, good;
- `expandedPlay` is false (`AppShell.kt:133`), so **the two-column Play layout never appears on the
  Thor's top screen**, and `contentMaxWidth` stays at `Dimens.maxContentWidth = 760.dp`
  (`Theme.kt:121`) instead of 1040 dp (`AppShell.kt:136`).

`docs/DUAL-SCREEN.md:85-97` describes "≥ 840 dp — rail plus a two-column Play screen" as if the Thor
reached it. It does not, by 7.5 dp. Two honest fixes, and the choice is a product decision, not a
bug fix: lower the EXPANDED threshold to 800 dp (a 1920×1080 16:9 window at any density ≥ 346 dpi
then qualifies), or accept one column on the top panel and rely on the companion panel for the
second surface. The second is defensible — a two-column Play beside a live companion *is* saying
everything twice, which is exactly what `WideScreen.kt:35-39` argues — but then the doc must say so.

**Gap 2 — the bottom panel is COMPACT at 537.6 dp, and nothing accounts for it.** 1240 px at 369 dpi
is 537.6 dp: bottom bar, one pane, `LocalDenseLayout` true (468 dp tall). If the launcher itself is
ever moved to the bottom display (the Thor's per-app *Screen Launch*, or `CompanionActivity` hosting
the full UI), it gets the phone layout on a 4.4" 1.148:1 panel. That is not wrong, but it is
untested: `docs/DUAL-SCREEN.md:92-94` promises "landscape phone (`heightDp < 480`) — rail stays,
vertical padding compresses", and `heightDp = 468` is inside that promise while `widthDp = 538`
gives COMPACT — **no rail**. The two rules in that paragraph contradict each other at exactly the
Thor's bottom-panel geometry. Pick one and assert it in `WideScreenTest`.

**Gap 3 — `WideScreenMode` cannot express "16:9" or "21:9".** The enum is
`AUTO | WIDE | NARROW` (`Models.kt:184-193`), and `nativePermille` maps them to
`{window, 1333, 1000}` (`WideScreen.kt:126-141`). So:

- there is **no way to ask for 21:9**, even though `WideScreen.kt:100-114` documents 21:9 as a
  supported shape and the renderer supports it to 3.0;
- there is **no way to ask for 1.148 fill** at all;
- `WIDE` is hard-wired to 16:9, so on the top panel `AUTO` and `WIDE` are the same picture
  (`WideScreen.kt:107-111` says so).

The presets in A.8 need a fourth state. The minimal change that keeps every existing test meaningful
is a separate `picturePreset` setting (default `FOLLOW_LAYOUT`, i.e. today's behaviour), with
`nativePermille` reading it first. That keeps `WideScreen.resolve` untouched and adds one pure
function to test.

## B.3 The companion panel: what it shows, in-game vs in the launcher

**Ownership.** Two different hosts, and this is the part that decides whether anything is visible
during play:

| When | Host | Evidence |
| --- | --- | --- |
| Launcher in front | `Presentation` dialog owned by `MainActivity` via `SecondScreenController` | `SecondScreenController.kt:431-476`, `624-639` |
| Game running (launcher stopped) | `CompanionActivity` on the second display, launched by `CompanionKeeper` | `CompanionKeeper.kt:22-59`, `CompanionActivity.kt:50-60` |

`CompanionKeeper` exists precisely because a `Presentation` dies with its owner
(`CompanionKeeper.kt:25-29`), and it stands down while the launcher is visible
(`CompanionKeeper.kt:38-41`).

**Content that exists today** (`CompanionLivePlan.kt:23-99`): six party rows with disc sprite,
nickname-or-species, level, HP bar, status chip, fainted flag (`:39-66`), plus a headline, a detail
line, money and map (`:78-99`). Live tabs are Map / Items / Session / Controls
(`ui/companion/live/tabs/`), fed from `files/disc.iso.companion.json`
(`AppContainer.kt:65-77`). In the launcher the panel additionally shows disc art, saves and a log
(`docs/DUAL-SCREEN.md:40-60`).

**Gaps for the in-game case:**

1. **No `FLAG_NOT_FOCUSABLE`.** `CompanionActivity.kt:116-127` adds `FLAG_LAYOUT_IN_SCREEN` and hides
   system bars, and `SecondScreenController.kt:440-451` does the same for the dialog — neither marks
   the window non-focusable. A window on display 4 that takes focus takes the *pad* with it: the
   Thor's controller events go to the focused window, and `docs/TOUCH-PAD.md:50-56` already notes
   the game consumes keys in its own activity. During play the companion must be
   `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE` (the panel is a view, not a controller — the one
   exception is the deliberate "Back up now" tap, which needs touch but not focus).
2. **No in-game capture.** `--ez capture-companion true` writes `panel.png` from `MainActivity`
   (`MainActivity.kt:555-562`), i.e. only for the launcher-hosted dialog. The in-game panel is hosted
   by `CompanionActivity`, which has no PixelCopy hook, and `screencap -d 4` returns 0 bytes because
   of `FLAG_SECURE`. **There is currently no way to produce evidence of the in-game panel.** This is
   a test-matrix blocker (see the matrix's bottom-only and dual rows).
3. **No "the game owns the top screen" signal.** The panel's live face is driven by the JSON file,
   which is right, but there is no state that says "the top screen has given something up". The
   research note at `docs/DUAL-SCREEN-RESEARCH.md:127-131` calls this out as the pattern worth
   copying ("the top screen *gives something up* when the panel takes over"). With widescreen the
   natural version is: when the companion shows the party, the top picture can drop the battle
   status panels by `COLO_WIDESCREEN_HUD=center`… which is the opposite of what it does. Worth
   noting as an open design question, not a bug.

**What the panel must show, per state** (specification):

| State | Bottom panel | Source | Why |
| --- | --- | --- | --- |
| Launcher, disc not chosen | Header + Status/Saves/Log | `docs/DUAL-SCREEN.md:33-38` | existing, works |
| Launcher, game starting | Status face + task progress | `CompanionStatus.kt` | existing |
| Game running, field | **Live party face**: 6 rows, money, map name | `CompanionLivePlan.kt:78-99` | at 538×468 dp the panel fits header + 6 rows at ~55 dp each |
| Game running, battle | Same face; HP bars are the point | `CompanionState.live` | the panel is more useful than the game's own party screen during a battle |
| Game paused | Saves face with one-tap **Back up now** | `docs/DUAL-SCREEN.md:57-60` | saves without leaving the game |
| Game exited | back to Status | `CompanionKeeper` presence rules | existing |

The capacity question is arithmetic: 468 dp of height, minus a header (~56 dp) and a tab row
(~48 dp) leaves ~360 dp for six rows = 60 dp each. `planCompanionLive(..., capacity)` already takes
a capacity parameter (`CompanionLivePlan.kt:105-110`), so the panel can ask for 6 and degrade to 5
if the header grows. That is the only layout change the real geometry forces.

---

# Test matrix

Three display configurations × three aspects. Each row names **which display** the game is on,
**how** to capture it, and **what proves the row passed**. Numbers come from A.8 and are
pixel-countable.

Capture rules, from measured facts:

- **Top panel (display 0)**: `adb exec-out screencap -p -d 0 > top.png` works (physical display).
- **Bottom panel (display 4)**: `screencap` returns a **0-byte** file (`FLAG_SECURE`,
  `docs/HANDOFF.md:99-101`). Evidence must come from `PixelCopy`
  (`SecondScreenController.kt:282-330`). For the in-game case that hook does not exist yet — see
  Part B gap 2; until it does, bottom-only and dual rows are **unprovable** and must be marked so
  rather than assumed.
- **The picture inside the game window** is also checkable without pixels:
  `logcat | grep "widescreen: EFB"` prints `EFB 854x528` (`gx_render.cpp:1435`) — the cheapest
  proof that the preset reached the core at all.

| # | Config | Preset | Set | Capture | Proof |
| --- | --- | --- | --- | --- | --- |
| 1 | top-only | 4:3 | `COLO_WIDESCREEN=4:3` (or permille 1000) | `screencap -d 0` | **240 px** black bars each side; `EFB 640x528` in logcat; HUD in the middle third |
| 2 | top-only | 16:9 | `16:9` / 1333 | `screencap -d 0` | **zero** black columns; `EFB 854x528`; battle panels at the frame edges (`gx_render.cpp:2429-2437`) |
| 3 | top-only | 1.148 fill | not offered — assert the UI hides it | `screencap -d 0` | the preset list on a 16:9 panel contains no 1.148 entry; the renderer cannot express `wide < 1.0` (`gx_render.cpp:4260`) |
| 4 | bottom-only | 4:3 | `4:3`, `SMS_ASPECT=keep` | PixelCopy (`SecondScreenController.kt:311-330`) | **75 px** bars top and bottom; `EFB 640x528` |
| 5 | bottom-only | 16:9 | `16:9` | PixelCopy | **191 px** bars top and bottom; `EFB 854x528`; no horizontal crop |
| 6 | bottom-only | 1.148 fill | `4:3` + compositor crop | PixelCopy | no bars; 86.11 % of the frame width visible; with `COLO_WIDESCREEN_HUD=center` every panel is inside it |
| 7 | dual | 4:3 | `4:3`, `COLO_WIDESCREEN_HUD=center` | `screencap -d 0` + PixelCopy | top as #1; bottom is the **party face**, not a copy of the top (check a unique element: the money line, `CompanionLivePlan.kt:90-98`) |
| 8 | dual | 16:9 | `16:9`, HUD edges | same | top as #2; bottom party face; top and bottom disagree in content — proof the panel is a view, not a mirror |
| 9 | dual | 1.148 fill | `4:3` + crop, HUD `center` | same | no bars on either; the crop removes background only |

Cross-cutting checks, every row:

- **Frame rate**: `COLO_FPS_LOG=1` (`host/vi.c:39-44`) reports ~120 in all nine; a dual row at 60
  means the second surface is serialising on its own vsync.
- **Input**: pads and the touch overlay still reach the game in every dual row. A row where they do
  not is the missing `FLAG_NOT_FOCUSABLE` (Part B gap 1).
- **The bridge actually took the value**: `WideScreenRuntime.sent` is non-null and the logcat `EFB`
  line matches the preset. Today this fails for every row, because the JNI symbol does not exist
  (A.7) — so **rows 2, 5, 6, 8 and 9 are currently red for that one reason**, and fixing it is a
  ~20-line patch, not a feature.
- **HUD policy**: capture each row twice, `COLO_WIDESCREEN_HUD=center` and unset. The pair must
  differ only in the windows at `widescreen.c:123-126` / `183`.
- **Shadows / heat haze**: a battle on Realgam Tower's floors 0x3B–0x3D (`widescreen.c:83-85`) and
  Sweet Scent's swirl (`widescreen.c:54-56`); no black wedge, no hard edge at ±`s_ox`.

Failing-row symptoms:

| Symptom | Cause | Where |
| --- | --- | --- |
| Every preset draws 4:3 | the JNI symbol is missing; pushes return `Unavailable` | A.7 |
| 1–2 px bars on a filled preset | `off` outside the 0.5 % band | `gx_render.cpp:4088` |
| Bars on the bottom panel when Fill was chosen | `auto` clamped to 1.0 | `gx_platform.cpp:1604` |
| Picture squashed vertically on the bottom panel | `SMS_ASPECT=stretch` used for a crop | `gx_render.cpp:1098` |
| Panels half off the bottom panel's edge | edges HUD + cover-crop | A.9 |
| Companion steals the pad | window not `FLAG_NOT_FOCUSABLE` | `CompanionActivity.kt:116-127` |
| No evidence for a bottom-panel row | FLAG_SECURE + no in-game PixelCopy hook | `docs/HANDOFF.md:99-101` |

---

# Open items, in the order they block

1. **Export `nativeSetWidth` from the core.** ~20 lines: an atomic in `host/widescreen.c` under
   `#ifdef __ANDROID__`, applied beside `followWindowShape()` (`gx_platform.cpp:1588-1611`) through
   `rendererSetWide()` (`gx_render.cpp:1403`). Without it, no preset reaches the picture and five of
   the nine test rows cannot pass.
2. **Seed the first frame** from `files/widescreen.txt` read in `host/android_main.c`
   (`patches/android/0004-host-android-glue.patch:76-111`) before `colo_platform_init()`, so the
   picture is never 4:3-for-one-frame at boot.
3. **Add a `picturePreset`** (4:3 / 16:9 / 21:9 / Fill / native-1.148) beside `Settings.wideScreen`
   (`Models.kt:212`), because the three-value enum cannot express three of the five presets.
4. **`FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE`** on the companion window in both hosts
   (`CompanionActivity.kt:116-127`, `SecondScreenController.kt:440-451`).
5. **A PixelCopy hook in `CompanionActivity`**, mirroring `MainActivity.kt:555-562`, so in-game
   bottom-panel evidence is possible at all.
6. **Decide the EXPANDED threshold**: 840 dp leaves the Thor's 832.5 dp top panel one column
   forever. Either move it to 800 dp or write down that the top panel is single-column by design.
7. **Fix the `docs/DUAL-SCREEN.md:92-94` contradiction** at 538×468 dp (COMPACT width, dense height).
