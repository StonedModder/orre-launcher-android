# Dual-screen mode

The reason this port exists. A dual-screen Android handheld — AYN Thor, AYANEO Pocket DS,
Surface Duo — exposes its second panel as an ordinary Android `Display`. The launcher uses it for
a live companion that is useful before, during and after a launch, not a stretched copy of the
main window.

## What the panel is

An Android `Presentation` on the second display whose content is drawn by native code
(`app/src/main/cpp/`, built into `liborre_companion.so`). The renderer owns layout, hit testing and
art; the Kotlin side owns the window and the commands.

```
MainActivity ──owns──> SecondScreenController ──Presentation(display 4)──> NativeCompanionView
      │                        │                                                  │
      │                        └── DisplayManager.DisplayListener                 │
      │                                                                           ▼
      └────────── AppContainer (one process-wide state host) ───────────> liborre_companion.so
                        StateFlow<LauncherState>, EventLog, CompanionHub      (frames + touch)
```

Two properties matter more than the diagram:

- **The window is `FLAG_NOT_FOCUSABLE`.** Controller input keeps going to the game. The panel claims
  a key press only while its menu is open, by intercepting matched down/up pairs in the game
  activity's `dispatchKeyEvent`; every other press passes straight through untouched.
- **The companion is read-only towards the game.** It samples a bounded record produced on the game
  thread (`colo_companion_copy_v1`) and never dereferences guest memory. The only writes it makes
  are the typed play-tool settings in `colo_companion_option_v1`.

## Modes

`Settings.secondScreenMode`, changeable at runtime from Settings → Second screen:

| Mode | Panel content |
| --- | --- |
| `OFF` | Nothing is created. The display is left to the system. |
| `COMPANION` (default) | The full companion: Party, Bag, Map, and the play-tool menu. |
| `STATUS` | The status face only, at larger type. |
| `SAVES` | The save face only: the four newest saves and **Back up now**. |

## Live companion pages

Populated from the running game, so they are only meaningful once gameplay starts.

| Page | What it shows |
| --- | --- |
| **Party** | Party order, decoded sprites, level, HP, current place and wallet. |
| **Bag** | Pocket filters, item counts, scrolling and paging. Viewing never uses an item. |
| **Map** | The disc's own Orre map, with the current place and room; zoom, pan, reset. |
| **Menu** | Play tools, described below. Opening it does not pause the game. |

The menu opens by touch or by **R3**; D-pad selects, A changes, B/R3 closes. Touch targets and
controller keys run through the same native command result, so the two paths cannot disagree.

## Play tools

| Tool | Effect |
| --- | --- |
| Fast-forward / Boost Rate / L+R Button | Manual boost for the session, a 2/3/4/6/8× game-clock multiplier, and hold vs toggle for the pad chord. |
| Skip Movies | Movies report completion instead of playing. |
| Battle Animations | A battle animation rate, or skip. |
| Quick Moves / Quick Status | The port's existing Z-moves shortcut and shortened status sequences. |
| Show FPS | Generated frames and guest retraces per second. |
| Save Anywhere | Adds or removes the extra SAVE entry in the field menu **on the next run**. |

Everything except the manual boost persists to `game-settings.json` through the same settings
channel the launcher uses, so the panel and the Settings screen cannot drift apart. Toggling
Save Anywhere never writes a save by itself.

Supported game: retail US Colosseum (`GC6E01` revision 0). No game art, fonts or saves are
packaged; the companion decodes them from the player's staged disc. The full contract and its
limits are in [NATIVE-COMPANION.md](NATIVE-COMPANION.md).

## Choosing the display

`SecondScreenPolicy.choose()` is pure Kotlin with no Android imports, so it is unit-tested on the
JVM. It rejects, in order: the default display, displays that are off, and displays smaller than
320 dp on either axis (that filters the tiny simulated overlays some devices create). It then
prefers a presentation-capable display, then the largest area, then the lowest id, and the input
list order never changes the answer.

The controller re-runs the policy on every `DisplayManager` callback, so:

- switching the Thor's second screen off tears the panel down without touching the main window;
- switching it back on recreates the panel with the current state, no restart, no flicker;
- unplugging a foldable's hinge or rotating either display reflows both windows independently.

## Failure handling

`Presentation.show()` throws `WindowManager.InvalidDisplayException` on displays an OEM has
marked private to the system. That is caught, surfaced as `lastError`, and the app falls back to
`CompanionActivity` — an ordinary secondary-display activity launched with
`ActivityOptions.setLaunchDisplayId(displayId)` — which hosts the same native view from the
process-wide host. The fallback is also selectable manually in Settings for devices where the
dialog lands on the wrong panel.

## Wide screens (no second display)

The feature is not Thor-only. On a single wide display (foldable open, tablet, or the Thor's main
screen on its own) the same *content* appears as the adaptive layout's second pane:

- `< 600 dp` — one pane, bottom navigation;
- `600–839 dp` — navigation rail, single content column;
- `≥ 840 dp` — rail plus a two-column Play screen (disc and Play on the left, textures and
  panel on the right) centred at `Dimens.maxContentWidth`;
- landscape phone (`heightDp < 480`) — rail stays, vertical padding compresses, no clipped rows.

Nothing is drawn under a `FoldingFeature` hinge or a display cutout; both windows apply
`WindowInsets` independently.

## Testing it without a Thor

Android's overlay displays create a real secondary display that behaves like a physical one:

```bash
adb shell settings put global overlay_display_devices "1240x1080/280"
adb shell dumpsys display | grep -E 'mDisplayId|uniqueId'   # find the new id
adb exec-out screencap -p -d 2 > companion.png               # capture it
adb shell settings put global overlay_display_devices ""     # remove it again
```

`tools/dual-screen-check.sh` wraps that sequence: it installs the app, creates the overlay,
screenshots both displays, kills the overlay mid-session (proving the panel disappears cleanly),
recreates it (proving it comes back), and writes the four PNGs plus a PASS/FAIL summary to
`docs/screenshots/dual/`. `SecondScreenPolicyTest` covers the decision table on the JVM; the
overlay run covers the window plumbing.

An overlay display is not the same evidence as a physical panel: the companion draws with
`ANativeWindow`, so its frames are only proven on hardware. The Thor captures are recorded in
[PROGRESS.md](PROGRESS.md).
