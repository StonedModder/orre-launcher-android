# Dual-screen mode

The reason this port exists. A dual-screen Android handheld — AYN Thor, AYANEO Pocket DS,
Surface Duo — exposes its second panel as an ordinary Android `Display`. The launcher uses it for
a live companion that is useful before, during and after a launch, not a stretched copy of the
main window.

## What the panel is

A `Presentation` window owned by the main activity, hosting a Compose view. It is not an activity
of its own: that choice avoids the task-reparenting and background-launch restrictions OEMs apply
to activities started on a secondary display, keeps the lifecycle attached to the main window,
and is the same shape other dual-screen apps use to drive a second panel.

```
MainActivity ──owns──> SecondScreenController ──Presentation(display 1)──> CompanionPanel
      │                        │                                              │
      │                        └── DisplayManager.DisplayListener              │
      │                                                                       │
      └────────────── AppContainer (one process-wide state host) ─────────────┘
                        StateFlow<LauncherState>, EventLog, CompanionHub
```

One state host, two windows. The panel never keeps its own copy of the disc, save list or task
progress: it collects the same `StateFlow`s the main window collects, and sends commands back
through `CompanionHub`. That is why the bottom screen is correct the instant the top screen
changes, and why a backup started by tapping the bottom screen shows its progress on both.

## Modes

`Settings.secondScreenMode`, changeable at runtime from Settings → Second screen:

| Mode | Panel content |
| --- | --- |
| `OFF` | Nothing is created. The display is left to the system. |
| `COMPANION` (default) | Header (banner, title, disc id, state chip) + tabs: **Status**, **Saves**, **Log**. |
| `STATUS` | Only the status face, at larger type: big Play, disc/textures/core summary, task progress. |
| `SAVES` | Only the save face, larger rows: the four newest saves and **Back up now**. |

## What the panel shows that the top window cannot

The first version repeated the top window's setup facts, which is why it read as a tablet app with a
spare screen attached. The panel now owns information the top window does not carry:

- **The newest save's trainer/party line** and when it was written — the top screen only counts saves.
- **One-tap backup** while the game runs (the top window is the game at that point).
- **The disc's own art** behind everything: the 96×32 banner scaled and scrimmed, plus a strip of
  real Pokémon sprites decoded from `poke_body.fsys` on the player's disc (hidden while a game runs,
  so nothing decodes in competition with the game).
- **The layout control** — the same toggle as the hardware hotkey, so the top window's frame can be
  changed from the screen in your hands.

`AUTO` layout now goes single-pane whenever a companion panel is live: the panel *is* the second
surface, so splitting the top window in two as well would say everything twice. Forcing wide is
still one tap or one key away.

While the port is running (`LauncherState.gameRunning`), the status face switches to its
playing layout: a calm "The native port is running your game" card, one-tap **Back up saves**, and the
GameCube button cheat-sheet. On a Thor this is the panel's most useful moment — saves are one tap
away without leaving the game.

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
`ActivityOptions.setLaunchDisplayId(displayId)` — which hosts the same `CompanionPanel` from the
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
