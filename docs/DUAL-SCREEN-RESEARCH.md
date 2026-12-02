# Dual-screen research

What follows is the evidence for how a second panel should be used by this launcher, and the
decisions that follow from it. Two things shape everything else:

1. A second Android `Display` is an ordinary surface with its own density, insets and focus. There
   is no "dual-screen API": what separates a good second screen from a stretched copy is what is
   *on* it and whether it survives the top window changing underneath it.
2. The product complaint is accurate, and the cause is in this repo, not the platform: the panel
   repeats what the top window already says. Corrected after reading the code: `AppShell`'s wide
   Play screen renders disc + textures + emulator columns and does **not** render
   `CompanionPanel`, so the two are not literally the same composable. The redundancy is in the
   *content*: both surfaces show the same setup facts (disc, textures, emulator, saves count), so
   the second screen tells the player nothing the first one does not.

## 1. Hardware and OS facts

| Device | Second panel | How Android sees it | Primary screen |
| --- | --- | --- | --- |
| AYN Thor (Android 13) | 3.92" AMOLED 1240×1080 @60 Hz, touch | separate display, **id 4** | the 6" 1920×1080 @120 Hz top panel ([IGN](https://www.ign.com/articles/ayn-thor-review)) |
| AYANEO Pocket DS | lower panel, touch | separate display **that is the primary** | the bottom panel ([Retro Game Corps](https://retrogamecorps.com/2025/10/27/dual-screen-android-handheld-guide/)) |
| Surface Duo | second half of one panel | **not** a second display: one logical display with a `FoldingFeature` hinge | n/a ([FoldingFeature](https://developer.android.com/reference/androidx/window/layout/FoldingFeature)) |

Concrete Thor numbers from a maintained replacement for AYN's own system app
([better-dual-screen-assistant](https://github.com/stormpanda/better-dual-screen-assistant),
`docs/TECHNICAL_ARCHITECTURE.md`):

- Top screen `displayId = 0`, 1920×1080, 369 dpi. Bottom screen `displayId = 4`, 1240×1080,
  **369 dpi ≈ 840 dp × 732 dp**. The panel is therefore *square-ish and large* — a 1240×1080
  window at that density has room for a two-column layout, not a phone strip.
- Stock system app is `com.odin.dualscreen.assistant`; it owns a bottom-screen overlay of 840×732 dp.
  Attaching a window there means `context.createDisplayContext(display)`, `WindowManager` from *that*
  context, `TYPE_APPLICATION_OVERLAY`, explicit pixel bounds. Their documented invariant: **never set
  `FLAG_LAYOUT_NO_LIMITS` on display 4** — WindowManagerService then lays the surface out at the
  *primary* display's width (1920 px) and clips the rightmost 680 px. A live hazard for custom window
  code here.
- Display modes are a system setting, `Settings.System["dual_screen_display_mode"]`: `0` dual, `1`
  top only, `2` bottom only; plus `screen_focus_lock` and `sys.temp.disabled.touch` (`"0,0"` =
  touch on both). Screen swapping moves tasks with
  `IActivityTaskManager.getAllRootTaskInfosOnDisplay` + `moveRootTaskToDisplay`.
- User-facing equivalents: long-press the AYN button turns the bottom screen off; per-app placement is
  long-press icon → *Screen Launch* → Auto / Top / Bottom
  ([RetroHandheldHQ](https://retrohandheldhq.com/posts/ayn-thor-setup-guide/)). I found no evidence of
  a separate "extended desktop" mode on Thor firmware — only those three values plus per-app
  targeting (**unverified** beyond them). Pocket DS does market independent multi-tasking, a control
  bar that can push a window to the primary, and a "Focus Lock" with touch priority
  ([RetroHandhelds](https://retrohandhelds.gg/ayaneo-showcases-pocket-ds-launcher-multitasking-and-dev-support/)).

### Which API can own the panel

`Presentation` is the documented way to draw on another display: a dialog bound to a target
`Display` at construction, with its own `Context` and resource configuration. It is cancelled
automatically when the display is removed or the task goes away, and `show()` throws
`WindowManager.InvalidDisplayException` when the display has vanished or the window is not allowed
there ([Presentation](https://developer.android.com/reference/android/app/Presentation)). The class
doc also says that before Android 16 (`BAKLAVA`), *internal* displays were not suitable for
presentations and would always throw — and the Thor's lower panel is an internal panel. That it
accepts a presentation today rests on third-party reports (Evergrow, Azahar users) and this repo's
overlay capture; **unverified on Thor hardware**. Confirm the flags first:

```
adb shell dumpsys display | grep -A3 "mDisplayId=4"   # flags: FLAG_PRESENTATION / FLAG_PRIVATE
```

The platform's own vocabulary for that check is `Display.FLAG_PRESENTATION` (display may host
presentations) and `Display.FLAG_PRIVATE` (only the owning app may put windows there); a secondary
display may also be configured to "let user tasks run on it, provided it is trusted", to mirror, or
to let the system manage it
([multi-display overview](https://source.android.com/docs/core/display/multi_display)). The other
route is an activity launched with `ActivityOptions.setLaunchDisplayId`
([docs](https://developer.android.com/reference/android/app/ActivityOptions#setLaunchDisplayId(int))),
which creates a task on that display and is subject to the OEM's task rules.

### Two things that bite in practice

- **Focus and gamepad input.** A focusable panel window takes key events. Azahar's second-screen
  presentation sets `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL` precisely so the game keeps the pad
  while the bottom screen still receives touch
  ([SecondaryDisplay.kt](https://raw.githubusercontent.com/ticohq/tico-azahar/master/src/android/app/src/main/java/org/citra/citra_emu/display/SecondaryDisplay.kt));
  Thor's firmware adds a software "focus lock" for the same problem.
- **The firmware can cover your window while Android still says it is visible.** Evergrow's notes
  record AYN's own dashboard sitting over the companion window while `Display`/`WindowMetrics` report
  it presented, powered on and visible — with no reliable occlusion signal in the normal app APIs
  ([android-thor.md](https://github.com/Dimillian/Evergrow/blob/main/docs/android-thor.md)). Same
  source: a matching 60 Hz request on the lower panel was ignored. One report — treat per-display
  mode control as unavailable until measured.

## 2. How shipping apps use a second screen

| App | Mechanism | Input | Content |
| --- | --- | --- | --- |
| **Azahar** (3DS) | `Presentation` + `SurfaceView`; also creates a `VirtualDisplay` "HiddenDisplay" with `VIRTUAL_DISPLAY_FLAG_PRESENTATION` as the fallback target; an activity fallback exists for devices that refuse the dialog (`usingActivityFallback`) | `FLAG_NOT_FOCUSABLE`; touch forwarded to native per pointer id | purpose-built: the real bottom screen, rendered by the emulator, not duplicated |
| **melonDS / WatermelonDS fork** | emulator renders the DS bottom screen to the external display | touch passthrough | purpose-built; presets `Internal: Top, External: Bottom` |
| **DraStic** | in-app "external display" option | touch, **known to fail on Thor** | purpose-built |
| **Cemu fork** (Wii U) | quick-menu toggles "Show Pad" / "External Pad Screen" | touch | purpose-built GamePad view; *if it mirrors the top screen, the game has no second-screen content* |
| **EmuLnk** | WebView themes pushed over UDP from forked emulators; full-screen dashboard **or** floating widgets over the game | theme JS → bridge | purpose-built dashboards per game, with the game's own art in the theme |
| **Minish Cap dual-screen mod** (the "Zelda mod" reference) | "a plain Android `Presentation`" | touch | map, dungeon automap, quest screen, touch inventory — all decoded from the ROM at runtime |
| **Evergrow** (Thor game port) | `Presentation`; state pushed at 4 Hz, map images at 2 Hz | native pad on top, touch on panel | companion is a projection of the same state, never a second simulation |
| **Wayfinder / Cocoon / Console Launcher / ES-DE + companion** | system-level task placement and frontends | — | Wayfinder moves apps between screens **live, the app keeps running** |

Sources: [Azahar source](https://raw.githubusercontent.com/ticohq/tico-azahar/master/src/android/app/src/main/java/org/citra/citra_emu/display/SecondaryDisplay.kt) ·
[Azahar PR #2426](https://github.com/azahar-emu/azahar/pull/2426/files) · [Retro Game Corps](https://retrogamecorps.com/2025/10/27/dual-screen-android-handheld-guide/) ·
[EmuLnk](https://github.com/EmuLnk/emulnk) · [tmc-android](https://github.com/samyost1/tmc-android) ·
[Evergrow](https://github.com/Dimillian/Evergrow/blob/main/docs/android-thor.md) · [Wayfinder](https://github.com/Thor-Wayfinder/thor-wayfinder).

Three findings worth acting on:

1. **Nobody duplicates.** Every shipping case renders different content on the second panel. The one
   place duplication appears is Cemu, and the guide treats it as the diagnostic for "this game has no
   second-screen content".
2. **`Presentation` is the norm, an activity is the exception.** Azahar carries an activity fallback
   for exactly the refusal case `CompanionActivity` covers — same shape, independently arrived at.
3. **The panel is cheap.** EmuLnk and Evergrow push low-rate state (2–5 Hz) into a renderer that owns
   no simulation. The panel is a view, not a second app.

Two contradictions in the sources, flagged rather than smoothed: Retro Game Corps (Oct 2025) says
official melonDS has no dual-screen support and a fork is needed, while RetroHandheldHQ (2026) says
melonDS Android 2.0.0 added it. And Azahar on Pocket DS has a filed bug where enabling the lower
screen makes it the **main** display — the exact failure mode of picking a display by position
rather than by role ([report](https://reddit.com/r/ayaneo/comments/1ovj663/bottom_screen_becomes_the_main_display_in_azahar)).

## 3. Live layout switching

What makes a toggle feel instant is that **nothing is created or destroyed** — the panel window stays
up, the activity is never recreated, and only composition inputs change.

- **Wayfinder** moves a running app between the two screens without restarting it ("live, the app
  keeps running"); **Cemu** exposes the pad view as two in-game toggles in a swipe-in quick menu.
  Both are runtime task/window state changes, not relaunches.
- **Minish Cap mod** puts the meaningful switches in a *Settings* tab on the panel itself: "hide the
  top HUD (the panel takes over your vitals), true widescreen". That is the pattern worth copying —
  the top screen *gives something up* when the panel takes over, so the user can see which is doing
  what.
- **Thor firmware** has a hardware path (long-press AYN button = bottom screen off) and per-app
  *Screen Launch*; both surface as `DisplayManager` callbacks, which this repo already listens to.

The repo is 80% there: one `StateFlow` host, `modeOverride` as snapshot state, `sync()` that keeps the
existing window when the target display has not changed. What is missing is a *layout* toggle that
changes both windows at once without tearing either down.

## 4. Game-asset chrome

The "Zelda dual-screen mods" the product owner means are ROM-decoding projects, not theme packs.
`tmc-android` states the rule plainly: "Everything on the panel is decoded from your own ROM as the
game runs — the map artwork, the menu chrome, the item icons, the font. No game data is stored in
this repository." EmuLnk does the same thing one level up: HTML/CSS themes whose art is the game's
own, driven by live memory reads. Both keep the panel looking native because every pixel on it
already belongs to the game's visual language — same palette, same frame, same type.

### What Colosseum gives us to work with

| Asset | Where | Status here | Use on the panel |
| --- | --- | --- | --- |
| `opening.bnr` — 96×32 RGB5A3 image + Shift-JIS title/company/description at 0x1820+ ([YAGCD ch.14](https://gc-forever.com/yagcd/chap14.html); note that page calls the pixel format RGB5A1, decoders call it RGB5A3 — this repo's decoder is the working one) | disc root | **decoded** (`core/disc/DiscBanner.kt` → PNG) | header plate, watermark, title card. At 96×32 it is a badge, not a frame: scale with nearest-neighbour only |
| `poke_body.fsys` — per-species sprite textures, CMPR/GTX | FSYS archive | **decoded** via `web/upstream/pokedex.js` → `gx.decodeStandalone` → PNG | party / Shadow-Pokémon icons at 40–64 dp, the panel's single strongest native signal |
| `common.fsys` → `common_rel` — species table at 0x121a04, trainer tables, message tables at 0x58044/0x647b4/0x76c94 | FSYS archive | **parsed** (`pokedex.js` `readMessages`, `readSpecies`) | label text in the game's own phrasing ("Snag", "Poké Coupons"); the message encoding is UTF-16 with 0xFFFF control codes, already handled |
| `pkx_*.fsys` — HSD models + GTX textures | FSYS archives | **parsed** (`hsd-model.js`, `model-rig.js`) | optional idle art: one model, slowly rotating. Costs GPU while Dolphin runs |
| menu / battle UI textures (".GTX", Genius Sonority flavour) | archive names **unverified** — enumerate with `fsys.entries` | not extracted | the actual menu frame and cursors; this is what would make the panel look like the game's pause menu rather than "dark Material" |
| `.gci` save — trainer, party names + nicknames from the newest slot | save file | **parsed** (`core/saves/GciSave.kt`, `SLOT_START 0x6000`) | the live part: party strip, Shadow status, "back up now" |

Caveats for the ticket: `.gci` party offsets are verified for GC6E01 rev 0 only; Shadow-Pokémon flags
are **unverified** (no offset confirmed here — plan a probe, not an assumption). The decompilation is
the structural reference ([decomp.dev](https://decomp.dev/dougchansan/pkmn-colosseum)) but ships no
assets, so everything on the panel must be read from the player's disc — which also keeps the build
free of Nintendo IP.

## 5. Recommendation

**D1 — Keep `Presentation` as the primary mechanism, keep `CompanionActivity` as the fallback, and
add a capability probe.**
*Reason:* that is what Azahar ships (dialog first, activity fallback behind `usingActivityFallback`),
and it keeps the panel's lifecycle tied to the launcher. *Risk:* Android 13 refuses presentations on
internal displays that do not advertise `FLAG_PRESENTATION`; on Thor this is unverified. Probe once
at startup (`display.flags`), cache the answer, and never retry a refused display on every state
update (the repo already has `refusedDisplays` for this). Also avoid `FLAG_LAYOUT_NO_LIMITS` on
display 4 — documented cause of a 680-px clip.

**D2 — Make dual and wide mutually exclusive, from one composition.**
*Reason:* the current build renders `CompanionPanel` twice (wide second pane + panel), which is
exactly why the screenshots read as a single-screen tablet app. The rule: when a presentation-capable
second display is present, the top window shows the **single-pane** layout and the panel owns the
second surface; when it is absent, the top window shows the **two-pane** wide layout. One
`StateFlow<SurfaceMode>` (`SINGLE`, `WIDE`, `DUAL`) derives both. *Risk:* a foldable user may want
both; keep a developer setting to force `WIDE`, but not as the default anywhere.

**D3 — The toggle is one state flip, never a window rebuild.**
*Reason:* Wayfinder moves running apps between screens, Cemu toggles the pad view in-place, and the
Minish Cap mod switches panel faces live — the instant feel comes from keeping both compositions
alive. Implement: (a) a hardware path — the AYN button's "bottom screen off" already arrives as a
`DisplayManager` state change, so mirror it as *panel off/on* instead of tearing the window down;
(b) a visible control in *both* windows — a "Second screen" row in the top screen's settings, and a
persistent **Swap to one screen** button in the panel header; both write the same `StateFlow`, which
`sync()` reads. No `recreate()`, no new task, no re-reading the disc. *Risk:* the panel's own toggle
must not be gamepad-reachable (D6 makes the panel non-focusable, so it cannot be); give the top window
a gamepad combo instead, and never bind it to a button the game uses.

**D4 — Give the panel content that cannot exist on the top screen: the live save and the party.**
*Reason:* during play the top screen *is* Dolphin, so anything about the save is panel-only by
construction. Concretely: newest `.gci` slot (trainer, party, play time), **Back up now**, last
backup age, and Shadow-snag status once the flags are found. Before play, the same panel becomes the
launch pedestal: disc plate, texture/emulator readiness, one big Play. *Risk:* save parsing can meet
a scrambled or foreign-region slot; `GciSave.parse` already fails closed — keep that, show "save
from before play" rather than an error dialogue, and never write to the save from the panel except
through the existing `SaveStore` backup path.

**D5 — Skin the panel with the disc's own assets, in this order of value.**
*Reason:* the reference mods look native because the chrome is the game's. Order: (1) `poke_body.fsys`
party icons — already decoded, highest identity-per-byte; (2) menu frame/GTX textures from the
archives, enumerated with the existing `fsys.js` lister — this is what replaces the Material card and
tab row; (3) `opening.bnr` as the header plate; (4) `common_rel` message strings for labels; (5) a
`pkx` model as idle art **only when the emulator is not running**. *Risk:* GPU and memory contention
with Dolphin, and rev-0 lock-in (every offset is GC6E01-specific). Mitigate: decode once into a small
bitmap cache at disc validation, no per-frame decoding, no model rendering while `gameRunning`. If the
menu-frame hunt fails, draw a colosseum-styled frame in Compose from the banner's palette — better
than stock Material, and honest about not being the game's own art.

**D6 — Make the panel a quiet window: non-focusable, low-rate, and honest about occlusion.**
*Reason:* Azahar sets `FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL` so the pad stays with the game;
Evergrow shows AYN's dashboard can cover the panel while Android reports it visible. Implement:
non-focusable by default (a modal must *ask* for focus), 2–4 Hz state updates for anything live,
30 fps ceiling, no continuous animation during play, and a "panel hidden by system" hint in the top
window rather than a silent blank screen. *Risk:* a non-focusable window cannot be driven by the
gamepad — accept that, and keep every panel action reachable by touch (the panel is a touchscreen on
Thor, Pocket DS and Retroid alike).

## 6. How to prove it tomorrow

```
adb shell dumpsys display | grep -B1 -A6 "mDisplayId=4"      # flags, size, density, state
adb shell settings get system dual_screen_display_mode        # 0 dual / 1 top / 2 bottom
adb shell settings put global overlay_display_devices "1240x1080/369"   # Thor-equivalent panel
adb exec-out screencap -p -d 2 > panel.png
```

`tools/dual-screen-check.sh` wraps the overlay run, and `SecondScreenController.capturePanelTo`
photographs the panel's own surface with `PixelCopy` — the only trustworthy capture for the second
display, since `screencap` returns the primary framebuffer. Acceptance for the rework: with dual mode
on, the top window shows **one** pane and the panel shows the party/save face; toggling to wide
removes the panel and restores the second pane; the process id is unchanged across the toggle.

## 7. Sources read

- https://github.com/stormpanda/better-dual-screen-assistant (+ `docs/TECHNICAL_ARCHITECTURE.md`)
- https://github.com/Dimillian/Evergrow/blob/main/docs/android-thor.md
- https://github.com/Thor-Wayfinder/thor-wayfinder · https://github.com/samyost1/tmc-android
- https://github.com/EmuLnk/emulnk · https://gardinerbryant.com/emulnk-a-dual-screen-experience-for-the-single-screen-game
- https://raw.githubusercontent.com/ticohq/tico-azahar/master/src/android/app/src/main/java/org/citra/citra_emu/display/SecondaryDisplay.kt
- https://github.com/azahar-emu/azahar/pull/2426/files
- https://retrogamecorps.com/2025/10/27/dual-screen-android-handheld-guide/
- https://retrohandheldhq.com/posts/ayn-thor-setup-guide/
- https://retrohandhelds.gg/ayaneo-showcases-pocket-ds-launcher-multitasking-and-dev-support/
- https://www.ign.com/articles/ayn-thor-review · https://reddit.com/r/ayaneo/comments/1ovj663/bottom_screen_becomes_the_main_display_in_azahar
- https://developer.android.com/reference/android/app/Presentation
- https://developer.android.com/reference/android/app/ActivityOptions#setLaunchDisplayId(int)
- https://developer.android.com/reference/androidx/window/layout/FoldingFeature
- https://source.android.com/docs/core/display/multi_display
- https://gc-forever.com/yagcd/chap14.html · https://decomp.dev/dougchansan/pkmn-colosseum
- Repo files: `docs/DUAL-SCREEN.md`, `display/SecondScreenController.kt`,
  `ui/companion/CompanionPanel.kt`, `core/disc/DiscBanner.kt`, `core/saves/GciSave.kt`,
  `web/upstream/pokedex.js`, `web/upstream/fsys.js`, `docs/BRIDGE.md`
