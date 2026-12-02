# Screenshots

Captured from the **debug build on an Android 34 emulator** with `tools/screenshots.sh`, which sets
each geometry with `wm size`/`wm density` and selects the page with `--es page <NAME>`. Every shot
is measured with `tools/png-brightness.mjs` first, so a black or crashed frame cannot pass as
evidence.

Layouts:

| Folder | Geometry | What it represents |
| --- | --- | --- |
| `thor/` | 1920×1080 @ 340 dpi | the primary case: AYN Thor main screen in landscape |
| `phone-portrait/` | 1080×2400 @ 420 dpi | compact width class, bottom navigation bar |
| `phone-landscape/` | 2400×1080 @ 420 dpi | short-height dense layout |
| `tablet/` | 2560×1600 @ 320 dpi | expanded width class, navigation rail + wide Play columns |

Screens: `PLAY`, `SAVES`, `POKEDEX`, `SETTINGS`, `GUIDE`.

## `wide/` — the live layout toggle

`layout-wide.png` and `layout-single.png` are the same window at 1920×1080 before and after pressing
**F11**; `wide-vs-single.png` stacks them. The app's own activity log records each change
(`Single pane (NARROW) — from F11.`, `Wide layout (WIDE) — from F11.`) and the chip in the top bar
names the frame that is showing, so the pair cannot be two unrelated screenshots.

## `dual/` — both screens in one image

Produced by `tools/dual-shot.sh`, which composites the live main window with the companion panel
after the app captures itself via `PixelCopy` (the host cannot screencap an emulator's virtual
display):

- `stacked.png` — top screen above bottom screen, the AYN Thor's real clamshell shape.
- `side-by-side.png` — the same two panels left to right, for README banners.
- `companion-panel.png` — the panel capture on its own, at 1240×1080.

## What these show

- Every screen renders with real empty states and real copy; nothing is a mock.
- `thor/POKEDEX-with-disc.png` — the species list is **real disc data**: a synthetic disc fixture
  (413 species rows at the game's real offsets, one HSD model) was placed in app storage, and the
  list fills with 413 entries read through the WebView bridge. **The 3D stage is still showing its
  loader in that shot**: the model read does not complete on-device yet, while the same bundle
  renders it in the headless-Chromium harness (`web/test/screenshots/`). This is an open defect,
  not a design decision.
- `dual/companion-panel.png` — the second-screen panel captured by the app itself with `PixelCopy`
  (the host cannot screencap an emulator's virtual display). Captured at 1240×1080 on a
  multi-display boot, before the "duplicate NO DISC" header fix, so it shows the older header.

## Regenerating

```bash
./gradlew :app:assembleDebug
./tools/screenshots.sh              # writes docs/screenshots/<geometry>/<PAGE>.png
./tools/dual-screen-check.sh        # writes docs/screenshots/dual/
```

The emulator must not have a virtual second display composited into the framebuffer when capturing
the main screens: boot it without `-multidisplay` and clear
`settings put global overlay_display_devices` first, or the second display is drawn over the app in
every `screencap` (which is what an earlier set of these shots showed).
