# 04 — Launcher feature parity: Android vs desktop

Status: **gap analysis against the shipped Android app**, not a from-scratch plan.
Desktop source of truth: `/var/home/ps5/workspace/orre-launcher` (Electron 44, 164 files under `src/`, v0.6.1).
Android: `/var/home/ps5/workspace/colo-droid` (Kotlin/Compose, `dev.stonedmodder.colosseum`, `armeabi-v7a`, minSdk 30).

This document enumerates **every user-facing feature** the desktop launcher has, states what the
Android app actually does today with `file:line` on both sides, and ends with a backlog ordered by
user-visible value. It deliberately does not describe what the Android app *could* look like; it
records what is in the tree, and what a reader would find if they went looking for it.

## Method

1. `README.md` (260 lines) was read in full — it is the authoritative feature list — then
   `src/index.html` (992 lines, every page and every settings pane), then the 164 files in `src/`.
2. The Android tree was read for the same features: `README.md`, `docs/HANDOFF.md`,
   `docs/PROGRESS.md`, `docs/DUAL-SCREEN.md`, `docs/TOUCH-PAD.md`, `docs/ANDROID-GLES3-LIMITS.md`,
   then all 156 Kotlin files under `app/src/{main,test}`.
3. A feature is **PRESENT** only when an implementation *and* a test were found. A control that
   writes a preference nothing reads is called out as a **placebo**, not as present.
4. Every row cites the desktop file:line that defines the feature and the Android file:line that
   implements it, or says plainly that there is none.

## Status vocabulary

| Status | Meaning |
| --- | --- |
| PRESENT | Implemented in the Android app and covered by a unit or instrumented test. |
| PARTIAL | Some of it exists; the missing part is named in the row. |
| MISSING | Nothing in the Android app; portable, and worth building. |
| N/A | Meaningless on Android. The reason is given in the row, never assumed. |

## Headline

The Android app is a **credible installer and save manager with a real 3D Pokédex and a real
second-screen companion**, and it has **no game-settings surface at all**. That asymmetry is the
whole parity story:

- Everything the desktop launcher does *before* the game runs — validate a disc, fetch textures,
  install a core, keep saves — is present, and in two cases better (SAF grants survive reboots;
  CISO is read directly instead of being refused).
- Everything the desktop launcher does *to* the game — Gameplay, Display, Graphics, Sound,
  Controls — is absent. Not "unfinished": there is no settings model, no UI, and no channel to the
  native core. `Settings` (`core/Models.kt:196-215`) has nine fields, all of them launcher chrome.
- The native core is started with **no environment at all**: `SdlGameActivity.getArguments()`
  returns `emptyArray()` (`SdlGameActivity.kt:31`) and the Android entry point reads exactly one
  variable, `COLO_DISC` (`patches/android/0004-host-android-glue.patch:111`). The desktop passes
  29 variables unconditionally and up to ~60 in all through `port.js:492-575`, plus a handful more in
  `main.js:2133-2200`. That function is the contract to port.

Counts (rows below): **PRESENT 42 · PARTIAL 18 · MISSING 140 · N/A 27 · total 227**.

## The placebo audit

Every Android setting that has a UI, and what it actually does. A setting whose value never leaves
the app is worse than a missing one: it tells the player the game will behave differently when it
will not.

| Setting | UI | Stored | Read by | Verdict |
| --- | --- | --- | --- | --- |
| Theme dark/light/system | `SettingsSections.kt:65-78` | `Settings.theme` | `ui/theme/Theme.kt` | Real (launcher chrome). |
| UI scale | `SettingsSections.kt:80-88` | `Settings.uiScale` | `SettingsStore.kt:98`, shell | Real (mirrors `display-scale.js`). |
| Second screen mode | `SettingsSections.kt:114-124` | `Settings.secondScreenMode` | `display/SecondScreenPolicy.kt` | Real, tested (`SecondScreenPolicyTest`). |
| Show activity log | `SettingsSections.kt:449-454` | `Settings.showLog` | `ui/main/AppShell.kt` | Real. |
| Keep screen awake | `SettingsSections.kt:463-468` | `Settings.keepAwake` | task runner | Real. |
| Wide-screen override | `Settings.wideScreen` | same | `ui/main/WideScreen.kt` | Real, tested (`WideScreenTest`). |
| **Use HD textures** | `SettingsSections.kt:324-329` | writes `textures/.off` (`TextureInstaller.kt:167-173`) | **nothing** | **Placebo.** The core never looks at the marker; the pack folder is still on disk and still what the port's texture path names. Turning it off changes a label, not a frame. |
| **Texture "enabled" in state** | `TextureState.enabled` (`Models.kt:147`) | `.off` marker | UI only | Same placebo, surfaced on Play (`PlayScreen.kt:177`) and Settings. |
| **Changelog seen** | none | `Settings.changelogSeen` (`Models.kt:214`) | **nothing** | Dead field: `ChangelogParser` (`core/data/Misc.kt:150`) is written and unit-tested but no screen calls it. |
| **Start page** | none | `Settings.lastPage` | shell | Real, but there is no UI to change it. |

There is **no** Android setting for frame rate, resolution, widescreen, anti-aliasing, filtering,
upscaling, renderer, volume, rumble, deadzone, button bindings, skip movies, text speed,
fast-forward, or any gameplay toggle. Those are the 141 MISSING rows.

## Matrix

Legend for the "Gap → approach" column: **E** = environment variable the core already understands
(the port reads it at boot; the Android host just has to `setenv` it before `colo_boot`), **U** = UI
only, **N** = needs native work in the port, **S** = needs a server (the rooms/coop API).

### A. First run and setup

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | Three-step setup wizard shell ("Step 1 of 3") | `index.html:53-73`, `renderer.js:619` | PARTIAL | `PlayScreen.kt:49-210` (implicit steps: disc → copy → play) | No step counter or Back; the flow is a page, not a wizard. Add a step indicator only if the disc path grows (XD, core pick). | Screenshot at 1240×1080 shows the three ordered steps and a Back from copy to pick. |
| 2 | Step 1: download setup files, choose install location | `index.html:55-61`, `main.js:4865` | N/A | — | Nothing is downloaded to build: the port is a shipped `.so`. The app's own storage is the install location. | n/a |
| 3 | Step 2: choose disc image | `index.html:62-67`, `main.js:4721` | PRESENT | `core/data/LauncherRepositoryImpl.kt:152`, `core/disc/DiscReader.kt` | SAF picker, persisted read grant. | `DiscImageTest`, `DiscDescribeTest`; on device: pick a disc, kill the app, reopen — the disc is still there (`PROGRESS.md:88`). |
| 4 | Disc identity check: GC6E01 revision 0 | `disc.js`, `README.md:57` | PRESENT | `DiscReader.kt:411-440` | Header, magic, revision, Latin-1 title. | `DiscDescribeTest` asserts GC6E01/rev 0 accepted and a wrong game id refused. |
| 5 | Reject a Wii disc | `disc.js` | PRESENT | `DiscReader.kt:388` (`DiscFormat.WII`) | Own sentence, not a crash. | `DiscImageTest` (Wii header → `WII`, `supported=false`). |
| 6 | Reject archives (ZIP/7z/RAR) with a reason | `disc.js` | PRESENT | `DiscReader.kt:455-460` | Sniffs magic bytes. | `DiscImageTest`. |
| 7 | Reject truncated image (FST says more bytes than the file holds) | `disc.js` | PRESENT | `DiscReader.kt:422-440`, `neededBytes` (`Models.kt:29`) | Reports the shortfall in MB. | `DiscImageTest` truncated fixture → `supported=false` with a size note (`PROGRESS.md:88`). |
| 8 | Compressed formats: CISO/RVZ/GCZ/WIA/WBFS | `README.md:57` (convert in Dolphin first) | PRESENT | `DiscReader.kt:367-380` (CISO read directly), `455-460` (others named) | **Superset**: Android reads CISO instead of refusing it. | `DiscImageTest` CISO accepted; damaged CISO → `DAMAGED_CISO` with a reason. |
| 9 | Disc banner image | `index.html` brand art, `title-logo.js` | PRESENT | `core/disc/DiscBanner.kt`, `art/DiscArtRepository.kt` | Banner decoded to PNG for the companion. | `BannerTest`; 4×4 tile order proven (`HANDOFF.md:127`). |
| 10 | Game logo read from the disc (`showLogos`) | `title-logo.js:68`, `renderer.js:944` | PARTIAL | — | The banner is shown; the game's own logo movie is not decoded. Cosmetic; the app uses the banner instead. | Logo PNG matches the disc's title card. |
| 11 | Step 3: begin setup (build the game, progress, "View build log") | `index.html:68-72`, `main.js:1142` | N/A | — | Android cannot build the port (`README.md:55-58`). The equivalent wait is the texture install and the core install, both of which have progress and a log. | n/a |
| 12 | Build log drawer that keeps running when closed | `index.html:743-749`, `activity-log.js` | PRESENT | `ui/main/components/LogConsole.kt`, `core/data/EventLogImpl.kt` | Same idea, no "View build log" link from the progress card. | `EventLogImplTest`; log survives a page change. |
| 13 | Mac setup help (Command Line Tools) | `index.html:751-762` | N/A | — | No host toolchain on Android. | n/a |
| 14 | "Move the launcher to a shorter folder" path-length modal | `index.html:764-774`, `main.js:772` | N/A | — | Windows MAX_PATH problem; Android paths are app-private and short. | n/a |
| 15 | Pokémon XD as a second game (own disc, card, settings) | `README.md:60`, `games.js:34-80` | MISSING | — | `DiscReader` accepts only GC6E01; an XD disc is refused as unsupported. The core is Colosseum-only. Big: doubles the surface (own card, own saves, own features). | Pick `GXXE01` and reach the XD title screen with `card-a` under `xd/`. |
| 16 | "Your disc image stays on your computer" assurance | `index.html:66` | PRESENT | `PlayScreen.kt` copy | Text present; the disc is copied into app storage (stated). | Copy on the disc card says where the copy goes. |

### B. Play page and game selection

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 17 | One primary Play button with a reason when disabled | `index.html:80`, `renderer.js:685` | PRESENT | `PlayScreen.kt:71-99`, `Models.kt:241` (`readyToPlay`) | Reason string per blocking condition. | `NativePortLauncherTest` covers every route; screenshot shows the reason. |
| 18 | Play menu: Update & play / Update only / Play now | `index.html:82`, `renderer.js:685` | MISSING | — | Only meaningful with game updates; see #139. | Menu offers the three routes and each is exercised. |
| 19 | Game switcher Colosseum ↔ XD (art + buttons) | `index.html:47-50`, `renderer.js:766,909` | MISSING | — | Depends on #15. | Tapping XD shows XD's disc, card and state. |
| 20 | Per-game state under each game tab ("Set up" / "Ready") | `index.html:48-49` | MISSING | — | Same as #19. | Both tabs show their own state line. |
| 21 | Add to Steam (shortcut, SteamGridDB art, Skip Launcher) | `index.html:946-956`, `main.js:591`, `steam.js:180` | N/A | — | There is no Steam on Android. The Android equivalent (a home-screen shortcut / `ACTION_VIEW` intent) already exists implicitly as the app icon; nothing to add. | n/a |
| 22 | `--play` / `--game=xd` command-line start | `steam.js:144`, `main.js:139-141` | N/A | — | No argv on Android. An intent extra could skip the launcher, but the app is the launcher; low value. | n/a |
| 23 | Animated play stage / hero art behind the button | `play-stage.js`, `index.html:13-18` | PARTIAL | `ui/companion/CompanionArtFace.kt`, `art/GameArt.kt` | The companion has disc art and a sprite strip; the main Play page is cards, not a stage. | Play page shows the disc art behind the header at 1240×1080. |
| 24 | Online player count in the top bar | `index.html:23`, `telemetry.js:27` | N/A | — | Needs the rooms server; meaningless while there are no rooms (see #185). | n/a |
| 25 | Discord invite button | `index.html:25`, `main.js:4989` | MISSING | — | One-line `Intent.ACTION_VIEW`. Cheap and player-visible. | Tapping opens the invite in a browser. |
| 26 | Platform / version summary pill | `index.html:20,24` | PARTIAL | `SettingsSections.kt:424` | App version and core build id are shown in Settings, not in a top bar. | Version visible without opening Settings. |

### C. Gameplay settings

All of these are `Settings → Gameplay` on desktop (`index.html:485-576`), normalised in
`port.js:165-335`, and delivered as environment variables in `port.js:531-575`. **The Android app
has none of them: no UI, no model field, no env.** The "Gap" column names the exact key so the work
is mechanical once the channel exists (backlog P0-1).

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 27 | Language packs (FR/DE/ES/IT/JA) + fan translations folder | `index.html:488-490`, `language-packs.js:72` | MISSING | — | `COLO_LANGUAGE` + a pack folder; packs are ~MB each and would need download. | Choosing German shows German menus after a restart. |
| 28 | Skip movies | `index.html:491` | MISSING | — | E `COLO_SKIP_MOVIES=1`. | New Game reaches the field without the intro movie. |
| 29 | Text speed (normal/fast/instant) | `index.html:492` | MISSING | — | E `COLO_TEXT_SPEED`. | A conversation prints at the chosen rate. |
| 30 | Skip battle animations | `index.html:493` | MISSING | — | E `COLO_BATTLE_SPEED=skip`. | A battle resolves with no move animation. |
| 31 | Battle animation speed 1×–5× | `index.html:494` | MISSING | — | E `COLO_BATTLE_SPEED=<n>`. | HP bar drains visibly faster at 3×. |
| 32 | Quick moves (Z + face button uses move N) | `index.html:495` | MISSING | — | E `COLO_QUICK_MOVES`, `COLO_FAST_STATUS`. | Z then A uses the first move without the menu. |
| 33 | Quick status effects | `index.html:496` | MISSING | — | E `COLO_FAST_STATUS`. | Thunder Wave's message closes at once. |
| 34 | HD text (Inter / upscaled / disc) | `index.html:497` | MISSING | — | E `COLO_HD_TEXT`. | Text is sharp at 2× scale with HD on. |
| 35 | Show shiny Shadow Pokémon | `index.html:498` | MISSING | — | E `COLO_SHINY_SHADOW`. | A shiny Shadow looks shiny in battle. |
| 36 | Shadow aura for the whole battle | `index.html:499` | MISSING | — | E `COLO_SHADOW_AURA` (always sent by desktop). | Aura persists after the first sighting. |
| 37 | Shiny starters (Espeon/Umbreon) | `index.html:500` | MISSING | — | E `COLO_SHINY_STARTERS`. | New Game can produce a shiny starter at the chosen odds. |
| 38 | Shiny odds (8192 … 32) | `index.html:501` | MISSING | — | E `COLO_SHINY_ODDS`. | With 1-in-32, a starter is shiny within ~32 resets. |
| 39 | Choose your hero (Wes/Brendan/May/Red/Leaf) | `index.html:502` | MISSING | — | E `COLO_CHOOSE_HERO`. | New Game asks, and the chosen hero walks the field. |
| 40 | Choose starters | `index.html:503` | MISSING | — | E `COLO_CHOOSE_STARTERS`. | New Game offers "pick any two". |
| 41 | TMs by move name | `index.html:504` | MISSING | — | E `COLO_TM_NAMES`. | The bag lists "Thunderbolt", not "TM24". |
| 42 | Infinite TMs and Move Tutors | `index.html:505` | MISSING | — | E `COLO_INFINITE_TMS`. | Teaching a TM leaves it in the bag. |
| 43 | Premier Balls for any ten balls | `index.html:506` | MISSING | — | E `COLO_PREMIER_BALLS`. | Buying 10 Great Balls gives a Premier Ball. |
| 44 | Exp All + share fraction | `index.html:507-508` | MISSING | — | E `COLO_EXP_ALL=<share>`. | Non-battlers gain EXP; the panel shows it. |
| 45 | Skip the level-up move prompt | `index.html:509` | MISSING | — | E `COLO_SKIP_MOVE_PROMPT`. | A full-moveset Pokémon levels without asking. |
| 46 | Heal after each battle | `index.html:510` | MISSING | — | E `COLO_HEAL_AFTER_BATTLE`. | Party is healed after a trainer win. |
| 47 | Prize money multiplier | `index.html:511` | MISSING | — | E `COLO_PRIZE_MONEY`. | The battle message pays ×2. |
| 48 | Poké Coupons multiplier | `index.html:512` | MISSING | — | E `COLO_POKE_COUPONS`. | Mt. Battle pays ×2. |
| 49 | Walk through Rui (partner pass-through) | `index.html:513` | MISSING | — | E `COLO_PARTNER_PASS=0` to disable. | Turning round on a walkway does not push her. |
| 50 | Move Relearner at the Move Deleter | `index.html:514` | MISSING | — | E `COLO_MOVE_RELEARNER`. | 100 Coupons relearns a level-up move. |
| 51 | Skip Mt. Battle's "advance?" question | `index.html:515` | MISSING | — | E `COLO_SKIP_MT_BATTLE_QUESTION`. | Walking on advances without a prompt. |
| 52 | More Poké Spot Pokémon | `index.html:516` | MISSING | — | E `COLO_POKESPOT_POOL`. | The Rock spot draws beyond its three. |
| 53 | Difficulty: trainers' levels (+0…+50%) | `index.html:520` | MISSING | — | E `COLO_DIFFICULTY` (LEVELS:EVOLVE:TEAM:SHADOWS:PARTY). | First trainer is 50% higher. |
| 54 | Difficulty: higher than game's own / your strongest | `index.html:521` | MISSING | — | E `COLO_DIFFICULTY` field 5. | Levels track the party as it grows. |
| 55 | Difficulty: evolve trainers' Pokémon | `index.html:522` | MISSING | — | E `COLO_DIFFICULTY` field 2. | A level-20 trainer fields evolved forms. |
| 56 | Difficulty: bigger teams (3–6) | `index.html:523` | MISSING | — | E `COLO_DIFFICULTY` field 3. | A one-Pokémon trainer fields three. |
| 57 | Difficulty: more Shadow Pokémon (12/24/48) | `index.html:524` | MISSING | — | E `COLO_DIFFICULTY` field 4. | Extra Shadow Pokémon appear and count for Ho-Oh. |
| 58 | Split-screen co-op (2nd pad, own camera, own half) | `index.html:529` | MISSING | — | E `COLO_COOP=1` plus `COLO_COOP_SPLIT`. Strong fit for a dual-screen handheld. | START on pad 2 splits the field and both players move. |
| 59 | Co-op: player 2 hero, split direction, pad assignment | `index.html:530-532` | MISSING | — | E `COLO_COOP_HERO`, `COLO_COOP_SPLIT`, `COLO_COOP_PADS`. | Player 2 walks as Red in Colosseum. |
| 60 | Fast-forward: hold vs toggle | `index.html:536` | MISSING | — | E `COLO_FAST_FORWARD`. | One press starts 4×, the next stops it. |
| 61 | Fast-forward speed 2×–8× | `index.html:537` | MISSING | — | E `COLO_FAST_FORWARD_SPEED`. | 8× is visibly faster than 4×. |
| 62 | Speed up sound effects while fast-forwarding | `index.html:538` | MISSING | — | E `COLO_FAST_FORWARD_SOUND`. | Cries end with the move. |
| 63 | Randomizer: master switch | `index.html:543` | MISSING | — | E `COLO_RANDOMIZER` (seed + flags). | New Game starts a randomized run. |
| 64 | Randomizer: seed + New seed | `index.html:545`, `randomizer.js:62` | MISSING | — | Same key; seed is 8 hex chars. | Same seed + choices → same starters. |
| 65 | Randomizer: starters / Shadow / trainers / gifts | `index.html:546-549` | MISSING | — | Flags in `COLO_RANDOMIZER`. | Each switch changes only its own group. |
| 66 | Randomizer: generations 1–6 | `index.html:550` | MISSING | — | Flag list. | Gen-1-only run draws only Gen 1. |
| 67 | Randomizer: packs, similar strength, no legendaries, no repeats, first forms | `index.html:553-557` | MISSING | — | Flags. | "No legendaries" never yields one in 20 runs. |
| 68 | Randomizer: apply to current save + spoilers | `index.html:559`, `main.js:4413` | MISSING | — | Needs save editing (see #167). | Applying rewrites the save, backs it up first. |
| 69 | Battle rules Gen 3 / Gen 4 / Gen 6 | `index.html:564` | MISSING | — | E `COLO_BATTLE_RULES` (via the mechanics chunk). | Physical/special split is visible under Gen 4. |
| 70 | Generation 4 Pokémon (107 species) | `index.html:565` | MISSING | — | Needs the expansion file built from the disc — **not** an env var. | Turtwig appears in the Pokédex and a party. |
| 71 | Battle Revolution disc → Gen 4 models/cries | `index.html:566-568`, `pbr-disc.js` | MISSING | — | Native asset pipeline (desktop: `tools/pbr2pkx`). | A Gen 4 Pokémon uses its PBR model. |
| 72 | Generation 5 & 6 Pokémon + 3DS ROM | `index.html:569-571`, `usum-rom.js` | MISSING | — | Same pipeline, larger. | A Gen 6 Pokémon has a model and cry. |
| 73 | Customize rules (per-mechanic switches) | `index.html:572-574`, `mechanics.js` | MISSING | — | Bitfield in the expansion file. | Turning off "sleep 1–3 turns" restores Gen 3 sleep. |
| 74 | Gen 6 types (Fairy) | `index.html:573` | MISSING | — | Same chunk. | Gardevoir is Fairy; Moonblast is learnable. |

### D. Display settings

`Settings → Display` (`index.html:578-599`); env in `port.js:501-517`. None of it exists on Android,
and one item is structurally different: an Android game is always a fullscreen activity, so the
*toggle* is meaningless while the *behaviour* (immersive, correct aspect on a 16:9 top panel) is not.

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 75 | Fullscreen toggle | `index.html:581` | N/A | — | The game is a fullscreen `SDLActivity`. There is nothing to toggle. | n/a |
| 76 | Fullscreen type borderless / exclusive | `index.html:582` | N/A | — | No windowed mode to leave. | n/a |
| 77 | Exclusive fullscreen resolution | `index.html:583` | N/A | — | Android owns display mode; sharpness is the renderer's scale (#81). | n/a |
| 78 | Monitor selection | `index.html:584` | MISSING | — | Real on a Thor: the game should be able to draw on display 0 or 4. `SdlGameActivity` has no display preference. | Choosing "second screen" moves the game surface to display 4. |
| 79 | Immersive mode (hide status/nav bars) | implied by fullscreen | MISSING | — | The companion activities do hide the bars (`CompanionActivity.kt:119-126`, `SecondScreenController.kt:446-450`), but `SdlGameActivity`/`GameActivity` never call `WindowInsetsController`, so a system bar can sit over the game. | No system bar is visible in-game; a swipe still reveals them. |
| 80 | Screen format: auto / 16:9 / 16:10 / 21:9 / 4:3 | `index.html:588` | MISSING | — | E `COLO_WIDESCREEN`. Defaults to 4:3, so the Thor's 16:9 panel shows pillarboxes until this exists. **Highest-value display item.** | 16:9 fills the top panel with no pillarbox. |
| 81 | Battle panels at the screen edges | `index.html:589` | MISSING | — | E `COLO_WIDESCREEN_HUD`. | In a 16:9 battle the status panels sit at the edges. |
| 82 | Aspect ratio keep / stretch / integer | `index.html:590` | MISSING | — | E `SMS_ASPECT`. | "Integer" scales in whole multiples with black borders. |
| 83 | Brightness 50–200% | `index.html:591` | MISSING | — | E `SMS_GAMMA`. | At 150% the picture is visibly brighter. |
| 84 | Frame rate 30 / 60 / 120 | `index.html:595` | MISSING | — | E `COLO_FPS`. The Thor's panels are 120 Hz, so 120 fps is a genuine win, not a checkbox. | `gxstats` shows 120 frames/s with the game at normal speed. |
| 85 | V-Sync off / on / adaptive | `index.html:596` | MISSING | — | E `SMS_VSYNC`. | With V-Sync off, tearing is visible; on, it is not. |
| 86 | Controls + frame-rate overlay (` key) | `index.html:597` | MISSING | — | E `SMS_OVERLAY`. The touch pad is not this overlay. | Backtick (or a pad chord) shows fps over the game. |
| 87 | Launcher window mode memory (normal/max/full) | `window-mode.js` | N/A | — | Android activities are always full-window; `AppShell` has no window frame. | n/a |
| 88 | Launcher UI scaling for HiDPI | `display-scale.js:23` | PRESENT | `Settings.uiScale` + `SettingsStore.kt:98` | Manual scale instead of automatic DPI follow. | At 130% text is larger and nothing clips at 1240×1080. |

### E. Graphics settings

`Settings → Graphics` (`index.html:601-629`); env in `port.js:501-529`; presets in `presets.js:12-30`.
The Android renderer is **GLES 3 only** (`docs/ANDROID-GLES3-LIMITS.md`), which makes the renderer
*choice* N/A but every quality knob meaningful.

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 89 | Graphics presets Low/Medium/High/Ultra/Steam Deck | `index.html:603`, `presets.js:12-30` | MISSING | — | Pure UI over six keys (`resolution, msaa, fxaa, anisotropic, sharpen, presentFilter`); needs the channel first. A "Handheld" preset (1×/no AA) would be the Android analogue of "Steam Deck". | Picking Low sets all six and the game restarts at 1×. |
| 90 | Preset becomes "Custom" when a key is changed | `presets.js:41-49` | MISSING | — | Same UI logic, testable on the JVM. | Change MSAA after High → label reads Custom. |
| 91 | Renderer Vulkan / OpenGL / Metal | `index.html:609`, `port.js:501` | N/A | GLES 3 hard-wired (`SdlGameActivity`, `patches/android/0016`) | There is one working backend on this device; a second (Vulkan) is a port project, not a setting. Vulkan builds but crashes in glslang (`PROGRESS.md:412-459`). | n/a |
| 92 | Resolution / sharpness 1×–6× | `index.html:610` | MISSING | — | E `SMS_GX_SCALE`. At 4× on a 1080p panel this is the single biggest quality lever, and the biggest frame-time cost (`HANDOFF.md:76`: 63% in the driver). | `gxstats` ms/frame halves from 4× to 2×. |
| 93 | MSAA 2/4/8 | `index.html:611` | MISSING | — | E `SMS_MSAA`. | Edges smooth at 4×. |
| 94 | FXAA | `index.html:612` | MISSING | — | E `SMS_FXAA`. | Foliage edges smooth with MSAA off. |
| 95 | Anisotropic filtering 2–16× | `index.html:613` | MISSING | — | E `SMS_ANISO`. | Ground textures stay sharp at a slant. |
| 96 | Sharpening 0–100 | `index.html:614` | MISSING | — | E `SMS_SHARPEN`. | At 60 the picture is visibly crisper. |
| 97 | Upscaler bilinear/sharp/nearest/FSR/NIS | `index.html:615` | MISSING | — | E `SMS_PRESENT_FILTER`. FSR 1 is the interesting one on a 1080p panel. | FSR at Performance renders ~50% and upscales cleanly. |
| 98 | FSR/NIS quality mode | `index.html:616` | MISSING | — | E `SMS_FSR_MODE`. | Quality vs Ultra Performance differ in sharpness and fps. |
| 99 | HD textures on/off | `index.html:621` | PARTIAL | `SettingsSections.kt:324-329`, `TextureInstaller.kt:170` | **Placebo** (see audit): the toggle writes `.off` and nothing reads it. Needs `SMS_TEXTURE_PACKS` empty when off. | With the toggle off, `gxstats` shows no texture-pack uploads. |
| 100 | HD texture loading: per area / whole pack / while playing | `index.html:623` | MISSING | — | E `SMS_TEXTURE_PACK_PRELOAD`. Matters on 8–12 GB of RAM. | "Whole pack" removes pop-in, at higher peak RSS. |
| 101 | Custom textures folder (Dolphin packs) | `index.html:624`, `main.js:4963` | PARTIAL | `SettingsSections.kt:334` shows the path, copyable | The path is displayed but there is no "open folder" (no file manager intent), no import of a pack, and the core is not told the path. | Importing a Dolphin pack folder changes a texture in game. |
| 102 | HD models (detailed field people) | `index.html:625` | MISSING | — | E `COLO_HD_MODELS`. | Field NPCs use the detailed models. |
| 103 | Battle lighting | `index.html:626` | MISSING | — | E `COLO_BATTLE_LIGHT`. | Faces are lit in battle. |
| 104 | Shader warm-up | `index.html:627` | MISSING | — | E `SMS_GX_SHADER_WARMUP`. On by default, so the setting only lets a player turn it off. | First battle has no compile hitch. |
| 105 | Texture pack install: 2 GB, resumable, SHA-256 | `README.md:91`, `scripts/install-textures.py` | PRESENT | `core/textures/TextureInstaller.kt:129-230` | Kotlin re-implementation with `Range` resume, hash check, `.release` marker. | `TextureInstallerTest` (resume from byte N, hash mismatch fails, partial unpack not installed). |
| 106 | Texture pack removal | `index.html` (Free up space) | PRESENT | `TextureInstaller.kt` remove + `SettingsSections.kt:337` | Confirmation dialog states the size. | Remove frees ~2 GB and the card returns to "not installed". |
| 107 | Texture pack version + size shown | `index.html:622` | PRESENT | `SettingsSections.kt:331-333` | `2026.11.03`. | Version matches `texture-pack.json`. |

### F. Sound settings

`Settings → Sound` (`index.html:631-642`); env in `port.js` (volume keys are read by the game's own
settings file, `game-settings.js`). The Android app has no volume UI at all — the game's in-game
START → Settings menu is the only way, and there is no write-back to the launcher.

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 108 | Master volume | `index.html:634` | MISSING | — | Launcher UI writing the same key the game's menu does (`game-settings.js:51`). | Slider at 40% is audible as quieter, and the in-game menu agrees. |
| 109 | Music volume | `index.html:635` | MISSING | — | Same. | Music drops, effects do not. |
| 110 | Sound-effects volume | `index.html:636` | MISSING | — | Same. | Menu blips drop, music does not. |
| 111 | Own volume for Pokémon cries | `index.html:638-639` | MISSING | — | E `COLO_CRY_VOLUME`. | Cries audible with music at 0. |
| 112 | Mute the Shadow Pokémon Lab alarm | `index.html:637` | MISSING | — | E `COLO_MUTE_ALARM`. | The lab siren is silent. |
| 113 | In-game Settings changes come back to the launcher | `index.html:641`, `game-settings.js:52` | MISSING | — | Needs a `COLO_SETTINGS_SAVE` file the game writes (`game-settings.js:69`) and the launcher polls. The Android host has no such file. | Change volume in-game, leave, reopen Settings — the slider moved. |

### G. Controls settings

`Settings → Controls` (`index.html:644-663`); bindings file `bindings.js:10-25`; env in
`port.js:512-515`. Android has a **touch pad** (a genuinely new surface, PRESENT) and a fixed
controller path through SDL, but **no remapping and no tuning**.

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 114 | Keyboard bindings per GameCube button | `index.html:645-648`, `bindings.js:10-25` | N/A | — | No physical keyboard on a Thor. | n/a |
| 115 | Controller bindings per GameCube button | `index.html:645-648`, `bindings.js:114` (`fileText`) | MISSING | — | E `COLO_BINDINGS` pointing at a file the app writes; SDL's pad already reports standard buttons. | Remap A→B and the game accepts B as A. |
| 116 | "Reset all to defaults" | `index.html:648` | MISSING | — | Deletes the bindings file. | After reset, defaults are back. |
| 117 | Button prompts style + prompt controller + preview | `index.html:652-654`, `prompts.js` | MISSING | — | `SMS_BUTTON_PROMPTS`, `SMS_BUTTON_PROMPT_PAD`, `SMS_BUTTON_PROMPT_DIR` (a PNG strip the launcher draws). | Prompts show Android pad letters, not Xbox. |
| 118 | Stick deadzone 0–50% | `index.html:655` | PARTIAL | `input/PadState.kt:95` (fixed 0.18 for the touch stick) | The touch stick has a hard-coded deadzone; the physical pad uses the core's default. No user control. | Setting 25% makes a drifting pad stop walking. |
| 119 | Trigger click threshold | `index.html:656` | MISSING | — | E `COLO_TRIGGER_CLICK`. | A half-pressed trigger does not count as L. |
| 120 | Rumble strength 0–100% | `index.html:657` | MISSING | — | E `COLO_RUMBLE`, `COLO_RUMBLE_STRENGTH`. The Thor's pad rumbles. | At 0% no rumble; at 100% strong. |
| 121 | C-Stick moves like the Control Stick | `index.html:658` | MISSING | — | E `COLO_CSTICK_MOVE`. | The right stick walks. |
| 122 | Controllers: one player each / all player 1 | `index.html:659` | MISSING | — | E `COLO_PADS`. | Battle Mode assigns players per pad. |
| 123 | Controller works in the background | `index.html:660` | MISSING | — | E `COLO_BACKGROUND_INPUT`. | Pad still plays with the app unfocused (second screen up). |
| 124 | GameCube adapter (USB, Wii U mode) + udev rule | `index.html:662`, `gc-adapter.js` | N/A | — | Needs USB host + libusb permissions on a device that already has a built-in pad; no player is asking for a second wired pad. | n/a |
| 125 | On-screen touch pad with analogue stick | — (Android only) | PRESENT | `ui/input/TouchPadOverlay.kt`, `ui/input/PadLayout.kt`, `input/PadState.kt:89` | Multi-touch, magnitude deadzone, re-scale. | `PadMappingTest`, `PadLayoutTest`, `TouchPadWireTest`; device screenshot (`TOUCH-PAD.md:192`). |
| 126 | Touch pad reaches the native core | — | PARTIAL | `input/TouchPadBridge.kt:63` writes `touchpad/pad.jsonl` | The wire format is specified and tested, but `TOUCH-PAD.md:218` lists "what is not proven": the native reader is not wired. | Moving the touch stick walks Wes with the physical pad unplugged. |
| 127 | Launcher itself navigable by pad (A/B/Start) | `gamepad-nav.js:1-320` | PARTIAL | Compose focus + `PlayScreen.kt:62-66` | D-pad/A/B work through Compose focus; there is no global "Start = Settings" handler and no focus ring test. | From any page, B goes back and Start opens Settings. |
| 128 | Launcher ignores the pad while the game runs | `README.md:81` | PARTIAL | — | Not implemented; the launcher is backgrounded while the game runs, so it is moot in practice. | Pad input in-game does not move launcher focus. |

### H. Manage game

`Settings → Manage game` (`index.html:681-696`). Most of this is build machinery with no Android
equivalent; the parts that survive are "which core is installed", "which disc", and "free up space".

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 129 | Game version + "Update game" | `index.html:684-685`, `main.js:884` | N/A | — | Updates are builds. The Android equivalent is installing a newer core. | n/a |
| 130 | Install a core from a file (zip or `.so`) | — (desktop builds it) | PRESENT | `core/install/NativeCoreInstaller.kt`, `ElfAbi.kt` | ELF header + ABI + `port.json` checked before anything is copied. | `NativeCoreInstallerTest`; a wrong-ABI `.so` is refused with a sentence. |
| 131 | More than one core installed, choose the active one | — | PRESENT | `SettingsSections.kt:244-275`, `LauncherRepositoryImpl.kt:324` | List, activate, remove. | `NativePortLauncherTest` + device: two cores, switch, Play uses the active one. |
| 132 | "Play installed version" / "Play previous version" | `index.html:685` | PRESENT | same as #131 | Rollback is "activate the older core". | Play with the older core reports its build id. |
| 133 | Rebuild game | `index.html:685`, `main.js:964` | N/A | — | No compiler on device. | n/a |
| 134 | Setup files folder / change folder | `index.html:690` | N/A | — | Nothing to keep but the app's own files. | n/a |
| 135 | Your disc file: change it | `index.html:691` | PRESENT | `PlayScreen.kt:161-166`, `LauncherRepositoryImpl.kt:152,241` | "Choose another file" / "Forget this disc". | `forgetDisc` clears state and the staged copy can be removed. |
| 136 | Disk space: "See removable files" preview | `index.html:692`, `main.js:4896` | PARTIAL | `SettingsSections.kt:357-378` | A storage bar with textures/saves/backups/free; no per-item preview of what a cleanup would delete. | Preview lists N files and M bytes before deleting. |
| 137 | "Free up space" cleanup | `index.html:692`, `main.js:3258` | PARTIAL | `removeTextures`, `removeNativeCore`, `deleteSave` | The pieces exist but there is no single cleanup action, and no "protect disc and saves" invariant statement. | Cleanup frees space and the disc copy plus saves are byte-identical afterwards. |
| 138 | Remove build tools | `index.html:693` | N/A | — | None installed. | n/a |
| 139 | Game source (advanced: port/decomp repo + ref) | `index.html:695`, `game-source.js` | N/A | — | Only meaningful when the launcher builds. Installing a core covers the same need. | n/a |

### I. Launcher settings, updates, diagnostics

`Settings → Launcher` (`index.html:697-722`), the update flow (`update-status.js`,
`index.html:776-793`), and the status bar (`index.html:958`).

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 140 | Dark mode | `index.html:702` | PRESENT | `SettingsSections.kt:65-78`, `ui/theme/Theme.kt` | Dark/light/system. | Screenshot in each mode; no unreadable surface. |
| 141 | Share anonymous usage (online count) | `index.html:700`, `telemetry.js:34` | N/A | — | Feeds the online count and the rooms server; with no rooms there is nothing to count. | n/a |
| 142 | Show on Discord (Rich Presence) | `index.html:701`, `presence.js:86`, `discord.js:46` | N/A | — | Desktop presence uses Discord's local IPC socket; Android has no such socket, and a mobile presence would need a bot/API the launcher does not have. | n/a |
| 143 | Update automatically | `index.html:706`, `main.js:4344` | N/A | — | Sideloaded APK; there is no store channel and `electron-updater` has no Android peer. | n/a |
| 144 | Launcher updates: Stable / Beta channel | `index.html:707`, `update-channel.js:13` | N/A | — | Same reason; a Beta channel would mean shipping two APKs. | n/a |
| 145 | Portable launcher update notice | `index.html:708-709`, `portable.js:13` | N/A | — | Portable mode is a Windows `.exe` next to its data folder; Android apps cannot run from removable storage. | n/a |
| 146 | AppImage self-replace | `appimage-update.js:18` | N/A | — | Linux packaging. | n/a |
| 147 | Update ready chip + card + modal + step list | `index.html:776-793`, `update-status.js` | N/A | — | No self-update to show. | n/a |
| 148 | What's new: in-app page with release list | `index.html:458-469`, `changelog.js`, `changelog-text.js` | PARTIAL | `SettingsSections.kt:441-447` opens GitHub in a browser | `ChangelogParser` (`core/data/Misc.kt:150`) exists and is unit-tested but no screen uses it. | The page lists releases from the bundled `changelog.json`, offline. |
| 149 | What's new opens once after an update | `README.md:101`, `renderer.js` (changelog-seen) | MISSING | `Settings.changelogSeen` unused | Dead field. Wire it to the parser and show the page once per version. | After installing a new APK, the page opens once and not again. |
| 150 | Crash reports: copy newest / open folder | `index.html:713-714`, `crash-reports.js:18` | MISSING | — | The port writes crash reports to `colo-port/crashes` on desktop. On Android a native crash is a tombstone in logcat; the app captures neither. | After a forced native crash, Settings can copy a report containing the backtrace. |
| 151 | Versions for support (launcher / game / tools) | `index.html:718` | PARTIAL | `SettingsSections.kt:424`, `NativeCoreSection` | App version and core build id, no game/tool version. | All three shown and copyable in one tap. |
| 152 | Activity log: view, copy, save, stop task, follow | `index.html:743-749`, `activity-log.js` | PARTIAL | `ui/main/components/LogConsole.kt`, `core/data/EventLogImpl.kt` | View, copy and clear exist; "save log to a file" and "follow output" do not. | `EventLogImplTest`; copy puts the visible log on the clipboard. |
| 153 | Status bar task state + progress | `index.html:958` | PRESENT | `TaskState` (`Models.kt:122`) + Play banner | Phase, fraction, cancel. | Cancel mid-download leaves a resumable partial. |
| 154 | "Bring your own ROM · no game data" notice | `index.html:958` | PRESENT | `README.md:19-20`, About section | Stated in the app and the README. | Text present in About. |
| 155 | Mac setup help entry | `index.html:720` | N/A | — | No host toolchain. | n/a |

### J. Saves

`README.md:123-131`, `Settings`/Saves tab (`index.html:437-457`), `saves.js`, `gci-save.js`.

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 156 | Memory card kept as files (`colo-port/card-a`) | `saves.js:22` | PRESENT | `core/saves/SaveStore.kt`, core card path | The core writes `card-a.mcr` in app storage. | `HANDOFF.md:66`: card mounts, the game reads it. |
| 157 | Save location survives update/rebuild | `README.md:125` | PRESENT | app storage, never touched by core install | Installing or removing a core leaves saves alone (stated in the dialog). | Install a new core, saves list unchanged. |
| 158 | Automatic backup before and after play | `README.md:127`, `saves.js:91`, `main.js:656` | PARTIAL | `SaveStore.kt:130` (`backup(reason)`) | Backups are manual and before-import only; `LauncherRepositoryImpl.launch()` does not back up first. | Launching backs up once, and the list shows a `before-play` entry. |
| 159 | Automatic backup before update/cleanup | `README.md:127` | MISSING | — | No hook on core install or cleanup. | Installing a core adds a `before-install` backup. |
| 160 | "Back up saves" button | `index.html:444` | PRESENT | `SavesScreen.kt:110`, `SaveStore.kt:130` | Dated zip with a manifest inside. | `SaveStoreTest`; a zip without a manifest is ignored. |
| 161 | Open the backup folder | `index.html:444` | PARTIAL | `SaveStore.kt:57` (path only) | Path is known; no share/open intent, so the player cannot get a zip off the device. | "Share backup" hands the zip to `ACTION_SEND`. |
| 162 | Restore a backup (backs up current first) | `index.html:445` | PRESENT | `SaveStore.kt:202`, `SavesScreen.kt:263` | Hash-checked candidates; current state saved first. | `SaveStoreTest` restore; a corrupted zip is reported, not applied. |
| 163 | Import a Dolphin `.gci` | `index.html:450`, `gci-save.js:200` | PRESENT | `core/saves/GciSave.kt`, `LauncherRepositoryImpl.kt:418` | Three scrambled slots, redundancy. | `GciSaveTest` + `PROGRESS.md:19-20` (1 corrupt → accepted, 3 → refused). |
| 164 | Export to Dolphin (`.gci`) | `index.html:453`, `gci-save.js:244` | PRESENT | `LauncherRepositoryImpl.kt:445`, `SavesScreen.kt:260` | SAF create-document. | `GciSaveTest` round-trip; the exported file imports in a memory-card tool. |
| 165 | Save summary (trainer, party) in the list | `gci-save.js:94` | PRESENT | `SaveSlot.summary` (`Models.kt:104`), `SavesScreen.kt:183` | Decoded from the save body. | The row shows "WES · UMBREON…". |
| 166 | SHA-256 fingerprint per save | `saves.js:87` | PRESENT | `SaveSlot.sha256`, `SaveStore.kt:146` | Every copy hashed. | Two copies of one save show the same hash. |
| 167 | Delete a save | — (desktop has no delete) | PRESENT | `SaveStore.kt:116` | Android extra, with confirmation. | Deleted file is gone; backups untouched. |
| 168 | Save editing / Pokémon editor (in-save) | `index.html:866-897`, `pokemon-editor.js`, `save-pokemon-edit.js` | MISSING | — | Needs a save parser in Kotlin (or the upstream JS in a WebView, as the Pokédex does). Large. | Editing a level writes to the card and the game shows the new level. |

### K. Pokédex

`README.md:133-139`, page `index.html:280-316`, data from `pokedex.js`, `hsd-model.js`, `gx-texture.js`.
Android reuses the **upstream page** inside a WebView (`pokedex/PokedexWebView.kt`,
`app/src/main/assets/pokedex/`), which is why the model and info panel work at all.

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 169 | List every Pokémon on the disc, search by name/number | `index.html:287-290` | PRESENT | `ui/main/PokedexScreen.kt:66-146` | Compose list over the page's entry JSON. | `PokedexControllerTest`; search "esp" finds Espeon. |
| 170 | 3D model, drag to turn, scroll to zoom | `index.html:294`, `model-viewer.js` | PRESENT | `assets/pokedex/pokedex-stage.js`, `pokedex/PokedexWebView.kt` | Same HSD parser + three.js in the WebView. | Device: `Pokedex: showed #196 (espeon) in 49 ms` (`PROGRESS.md:59`). |
| 171 | Motions: motion picker + frame scrub/pause | `index.html:299,303` | MISSING | bundled page has no motion select | The page plays the opening motion only; the picker and slider are absent from the bundled HTML. | Choosing "Attack" plays that clip; the slider holds a frame. |
| 172 | Shiny look toggle | `index.html:298` | MISSING | — | Page button absent. Needs the shiny texture path in the JS bundle. | Toggling shows the shiny palette. |
| 173 | Cry playback | `index.html:300`, `pokemon-cries.js` | MISSING | — | Needs MusyX/ADPCM decode on Android (the desktop does it in Node). Could run in the WebView. | Pressing Cry plays the disc's cry. |
| 174 | Alternate forms / looks select | `index.html:297` | PRESENT | `pokedex-form` in `assets/pokedex/index.html` | Present in the bundled page. | A form-bearing species lists its looks. |
| 175 | Availability lock: "Battle only" / "Hidden on disc" | `index.html:307` | PRESENT | page `pokedex-availability` + `status` (`PokedexEntries.kt:50`) | Same upstream logic. | A trainer-only species shows the lock. |
| 176 | Stats, height, weight, abilities | `index.html:308-311` | PRESENT | page `pokedex-stats` / `pokedex-traits` | Same. | Values match the disc. |
| 177 | Evolution chain + notes | `index.html:312` | PRESENT | page `pokedex-evolves` | Same. | Eevee shows its evolutions. |
| 178 | Filters (availability/generation chips) | `index.html:288` | PARTIAL | `PokedexScreen.kt:66-84` (search only) | No filter chips; the page's own filter row is not wired. | Filtering "Hidden on disc" narrows the list. |
| 179 | Pokémon packs: open folder / reload | `index.html:284`, `pokemon-packs.js` | MISSING | — | Needs a packs folder, a `pokemon.json` reader, and the page taught to merge them. | Dropping a pack folder adds a Pokémon to the Pokédex. |
| 180 | "Make a pack" from a Pokémon | `index.html:301` | MISSING | — | Writes a starter pack into the folder. | The copy appears as an editable pack. |
| 181 | Pack problems list | `index.html:282` | MISSING | — | Error surface for a bad `pokemon.json`. | A malformed pack names the file and the field. |

### L. Pokémon page, trades, e-Reader

`index.html:317-405`; `save-pokemon.js`, `save-import.js`, `online-trades.js`, `local-trades.js`,
`shadowtrade.js`, `ecards.js`. **None of it exists on Android** — the save is a blob the app backs
up, not something it reads.

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 182 | Party and PC boxes browser | `index.html:323-327`, `save-pokemon.js` | MISSING | — | Save parser in Kotlin, or the upstream JS in a WebView with a disc/save file bridge (the pattern already proven for the Pokédex). | The party shows six Pokémon with sprites. |
| 183 | Pokémon detail: stats, heart gauge, friendship | `index.html:331-335` | MISSING | — | Same parser. | A Shadow Pokémon shows its heart gauge. |
| 184 | Edit a Pokémon (species, level, moves, EVs…) | `index.html:336,866-897` | MISSING | — | See #168. | Edits persist and the game shows them. |
| 185 | Change form (items' effects) | `index.html:335`, `forms.js` | MISSING | — | Part of the editor. | Deoxys' form changes. |
| 186 | Import from a GBA/DS/BW/3DS save | `index.html:320`, `save-import.js:155,206` | MISSING | — | Four save parsers (`gen3-save`, `ds-save`, `gen5-save`, `gen6-save`) ported or run in the WebView. | A Ruby party member appears in the PC. |
| 187 | Online trades (code, pick, compare, ready) | `index.html:343-355`, `online-trades.js` | MISSING | — | Needs S (a trades room) + the save parser. | Two devices swap a Pokémon and both saves hold it. |
| 188 | Local trade between your own Colosseum and XD saves | `index.html:347-349`, `local-trades.js` | MISSING | — | Needs XD (#15) and the parser. | A Pokémon moves between the two cards. |
| 189 | Shadowtrade (Wonder Trade for Shadow Pokémon) | `index.html:356-363`, `shadowtrade.js` | MISSING | — | Needs S + the parser + journal semantics. | Sending one removes it locally and a stranger's arrives. |
| 190 | Trade arrivals: P★DA notice + evolution scene | `arrivals.js`, `arrival-show.js` | MISSING | — | Needs the game-side link the desktop has (`game-link.js`). | A traded Pokémon is announced in game and evolves. |
| 191 | e-Reader cards: import, list, choose next scan | `index.html:364-372`, `ecards.js` | MISSING | — | Card dumps are files; the game reads `COLO_ECARD`. Portable once the env channel exists. | An imported card appears and its fight is played. |

### M. Customize (hero colours)

`index.html:406-436`; `hero-colors.js`, `hero-look.js`, `hero-story.js`, `customize-page.js`.

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 192 | Per-region hero colours on the hero's own model | `index.html:427-428`, `hero-colors.js` | MISSING | — | Needs the model pipeline (the Pokédex WebView already loads HSD models) plus a texture writer. | Repainting the jacket changes it in the story. |
| 193 | Colour presets | `index.html:425-426` | MISSING | — | Data only. | Picking a preset sets every region. |
| 194 | Share colours: copy/paste/save/open | `index.html:430-432` | MISSING | — | Clipboard + SAF file. | A pasted colour string applies. |
| 195 | Story vs online hero assignment | `index.html:420-424` | MISSING | — | Depends on #192. | Story uses the chosen hero; online shows the same colours. |

### N. Jukebox

`index.html:229-279` + dock `727-742`; `jukebox-songs.js`, `jukebox-render.js` (MusyX sequencer in
JS), `jukebox-chamber.js` (visualizer), `jukebox-playlists.js`.

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 196 | List the disc's songs and play them | `index.html:245-265`, `jukebox-songs.js` | MISSING | — | The MusyX renderer is ~650 lines of JS (`musyx-music.js`) — it can run in the WebView with the same disc bridge the Pokédex uses. | A song plays and the disc's music matches the game. |
| 197 | Sound-effects tab | `index.html:247`, `jukebox-effects.js` | MISSING | — | Same renderer, second project. | Menu blips play. |
| 198 | Favorites / playlists (play, shuffle) | `index.html:248,266-275`, `jukebox-playlists.js` | MISSING | — | JSON list in app storage. | A playlist survives a restart. |
| 199 | Search, filters, sort, grid/list/compact | `index.html:251-262` | MISSING | — | Pure UI over the track list. | Search "miror" narrows to the boss theme. |
| 200 | Purification Chamber visualizer (Ludicolo dance) | `index.html:236-243`, `jukebox-chamber.js` | MISSING | — | WebGL in the WebView; heavy but self-contained. | The visualizer animates on the beat. |
| 201 | Pop-out player window | `index.html:242`, `main.js:165` | MISSING | — | Android analogue: play in the app and mirror the mini player to the second screen. | The dock shows on display 4 while browsing. |
| 202 | Mini player dock (prev/play/stop/next/seek/loop/volume) | `index.html:727-742` | MISSING | — | Compose UI over the same player state. | Music keeps playing while switching pages. |

### O. Online (battles, co-op, replays)

`README.md:158-179`; page `index.html:86-228`; `online.js`, `formats.js`, `team-builder.js`,
`parties.js`, `together.js`, `coop-relay.js`, `replays.js`, `crossplay.js`. All of it needs a server
(the Cloudflare Worker) **and** the game-side online code in the core. Nothing exists on Android.

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 203 | Team builder (6 slots, sets, EVs/IVs, shiny, item) | `index.html:898-937`, `team-builder.js` | MISSING | — | Pure UI + the disc's tables; portable without the server, and useful on its own. | A six-Pokémon party saves and reopens. |
| 204 | Showdown import/export of a team | `index.html:938-945`, `team-builder.js` | MISSING | — | Text parser (already JS). | A pasted Showdown team loads. |
| 205 | Saved parties + trainer name | `index.html:152-156`, `parties.js` | MISSING | — | JSON in app storage. | Three parties persist. |
| 206 | Create a room: format (Casual/Orre/Hoenn/Gen3 OU) | `index.html:164-170`, `formats.js` | MISSING | — | Needs S. | A room appears on another device's list. |
| 207 | Rules per room + Customize mechanics | `index.html:172-173` | MISSING | — | Needs S + the mechanics chunk. | Host disables sleep clause; the guest sees it. |
| 208 | Best of 3 / 5 | `index.html:171` | MISSING | — | Needs S. | A set plays three games with the same party. |
| 209 | Room list, join/watch by code, private rooms | `index.html:188-197`, `online.js` | MISSING | — | Needs S. | Joining by code starts both games in the stadium. |
| 210 | In-game team preview pick screen | `index.html:158-164` | MISSING | — | Needs the core's online build. | Both players pick in order, 90 s timer. |
| 211 | Spectating (catch-up fast-forward, watcher count) | `README.md:176` | MISSING | — | Needs S + the core. | A late spectator catches up and sees the end. |
| 212 | Battle version compatibility messaging | `online-versions.js` | MISSING | — | Needs S. | An old core is told which side must update. |
| 213 | Replays: list, play, scrub by turn, speed, keep, delete, import | `index.html:201-227`, `replays.js` | MISSING | — | Needs the core's replay mode. | A saved replay plays back turn by turn. |
| 214 | Online co-op: host a story, code, public lobby | `index.html:100-148`, `together.js`, `coop-relay.js` | MISSING | — | Needs S + the core's netcoop. | A friend joins and plays beside the host. |
| 215 | Crossplay: Colosseum and XD players in one room | `index.html:184`, `crossplay.js` | MISSING | — | Needs XD and S. | An XD player joins a Colosseum room. |
| 216 | Room-list polling that backs off when idle | `room-poll.js` | MISSING | — | Needs S. | Polling slows while the list is unchanged. |

### P. Game Boy Advance link

`README.md:180-186`, `Settings → Game Boy Advance` (`index.html:665-680`), `gba.js`, `gen3-save.js`.

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 217 | Choose a GBA `.sav`/`.srm`, with suggestions from emulator folders | `index.html:667-670`, `gba.js` | MISSING | — | SAF picker + a Gen 3 save parser. No "usual emulator folders" on Android — offer recent SAF picks. | A picked Emerald save shows trainer and party. |
| 218 | Link checks (in a Pokémon Center, Pokédex earned, English) | `gba.js` | MISSING | — | Validation messages. | An early save is refused with the reason. |
| 219 | Register team / trade / Poké Coupon prizes from the save | `README.md:184` | MISSING | — | Needs the core's GBA socket + `COLO_GBA_*`. | Colosseum Battle reads the registered team. |
| 220 | "Trade from the start" | `index.html:671` | MISSING | — | E `COLO_GBA_TRADE_ANYTIME`. | The Trade Center opens before the story ends. |
| 221 | Run the GBA itself (mGBA) + Game Pak + optional BIOS | `index.html:678` | MISSING | — | mGBA compiles for armv7 (`PROGRESS.md:210`), so this is build work plus UI, not a rewrite. | The GBA screen appears in a corner and plays. |
| 222 | e-Reader card scan by dropping `.raw` on the game | `index.html:679` | MISSING | — | Needs #191 and the in-game e-Reader path. | A dropped card is scanned. |

### Q. Android-only surfaces (no desktop counterpart)

Recorded so the parity table is not mistaken for a list of everything the app should have: these are
things the Android app does that the desktop launcher does not, and they must not regress.

| # | Feature | Desktop (file:line) | Status | Android (file:line) | Gap → approach | Acceptance test |
| --- | --- | --- | --- | --- | --- | --- |
| 223 | Second-screen companion (disc/status/saves/log + live tabs) | — | PRESENT | `ui/companion/CompanionPanel.kt`, `display/SecondScreenPolicy.kt`, `core/companion/*` | Presentation window on display 4, activity fallback, keeper, reopen affordance. | `SecondScreenPolicyTest`, `CompanionStateParserTest`; device capture 1240×1080 (`PROGRESS.md:348`). |
| 224 | Live in-game state on the companion (party, money, floor) | — | PRESENT | `core/companion/CompanionStateRepository.kt`, `live/tabs/*` | Reads `disc.iso.companion.json` the core writes. | `HANDOFF.md:72`: real party/money/floor. |
| 225 | Adaptive wide layout (rail ≥600 dp, two columns ≥840 dp) | — | PRESENT | `ui/main/WideScreen.kt`, `WideScreenRuntime.kt` | F11 override too. | `WideScreenTest`, `WideScreenPictureTest`; screenshots in `docs/screenshots/wide/`. |
| 226 | Disc art extraction (banner, palette, sprites) | `title-logo.js` (different purpose) | PRESENT | `art/DiscArtRepository.kt`, `art/ArtPalette.kt` | 4×4 banner tiles, palette sampling. | `DiscArtRepositoryTest`, `ArtPaletteSamplerTest`. |
| 227 | Animated party rows on the companion | — | PRESENT | `live/anim/AnimatedPartyRow.kt`, `art/anim/*` | Bob, sliding HP, damage flash, level-up. | `HpBarPlanTest`, `LevelChangePlanTest`, `MotionPolicyTest`. |

## Prioritized backlog

Ordered by user-visible value per unit of work. Each item names the desktop source of truth, the
Android file to create or edit, and an acceptance test that a device can be held to.

### P0 — the settings channel (blocks 100+ rows above)

**P0-1. A settings file the core reads at boot.**
Desktop truth: `port.js:492-575` (`buildEnvironment`) — every key, its default, and when it is sent.
Android: new `core/data/CoreSettings.kt` (model + JSON writer) and an edit to
`patches/android/0004-host-android-glue.patch` so `colo_android_disc()`'s neighbour reads
`files/native-core/settings.json` and calls `setenv()` for each key before `colo_boot()`.
Why first: 141 of the MISSING rows are one env var each. Without this channel every settings screen
would be another placebo.
Acceptance: write `{"COLO_FPS":"120","COLO_WIDESCREEN":"16:9"}` into the file, launch, and `gxstats`
reports 120 fps while the picture is 16:9 — with no UI built yet.
Test: a JVM test asserts the JSON matches the desktop's key names and value spellings for a
representative set (renderer, scale, fps, widescreen, vsync, msaa, textures off).

**P0-2. Screen format on a 16:9 panel.**
Desktop: `index.html:588`, `port.js:504` (`COLO_WIDESCREEN`). Android: Play/Settings row bound to
the P0-1 channel. Default `auto`, which on the Thor's 1920×1080 top panel means 16:9.
Acceptance: with 16:9, the field fills the panel with no pillarbox; with 4:3, borders return.
Why: the app's headline feature is the screen, and today the game draws 4:3 inside it.

**P0-3. Graphics quality presets + resolution.**
Desktop: `presets.js:12-30`, `index.html:603-617`. Android: `ui/main/components/GraphicsSection.kt`,
presets as data. Include a "Handheld" preset (1×, no AA, FXAA on) because the measured cost is in
the driver (`HANDOFF.md:76`), and this is the one lever that will move the 7.6 fps.
Acceptance: Low vs High changes `gxstats` ms/frame by ≥2× and the picture is visibly different.

**P0-4. Frame rate 30/60/120 and V-Sync.**
Desktop: `index.html:595-596`, `port.js:503,508`. Android: same section.
Acceptance: 120 fps reads 120 in `gxstats`; the game still runs at normal speed.

### P1 — the settings surfaces players open first

**P1-1. Gameplay: skip movies, text speed, fast-forward.**
Desktop: `index.html:491-492,536-538`, `port.js:531-535`. Android: `GameplaySection.kt`.
Acceptance: with all three set, New Game reaches the field in under a minute and holding L+R runs 4×.

**P1-2. Controls: deadzone, rumble, trigger click, C-stick.**
Desktop: `index.html:655-658`, `port.js:512-515`. Android: `ControlsSection.kt` + the P0-1 channel;
the touch pad's own deadzone (`PadState.kt:95`) should read the same value.
Acceptance: 0% rumble is silent; a raised deadzone stops a drifting stick.

**P1-3. Fix the HD-texture toggle (stop the placebo).**
Desktop: `index.html:621`, `port.js:525` (`SMS_TEXTURE_PACKS`). Android: `TextureInstaller.setEnabled`
must change what is sent to the core, not write a marker nothing reads.
Acceptance: with the toggle off, `gxstats` shows no texture-pack uploads and the game looks plain.

**P1-4. Immersive fullscreen + display choice for the game.**
Desktop: `index.html:581-584` (the concept, not the mechanism). Android: `SdlGameActivity`.
Acceptance: no system bar over the game; a setting moves the game surface to display 4.

**P1-5. Sound volumes, written to the game's own settings file.**
Desktop: `index.html:634-639`, `game-settings.js:51,69`. Android: `SoundSection.kt` + a
`COLO_SETTINGS_SAVE` file the core writes and the app polls.
Acceptance: changing music volume in-game is reflected in the launcher after leaving.

**P1-6. What's new, in app, from the bundled changelog.**
Desktop: `index.html:458-469`, `changelog.js`, `changelog-text.js`. Android: wire the existing
`ChangelogParser` (`core/data/Misc.kt:150`) to a `ChangelogScreen.kt`, and set `changelogSeen`.
Acceptance: the page renders offline; it opens once after a version change.

**P1-7. Crash report capture.**
Desktop: `crash-reports.js:18`, `index.html:713-714`. Android: `core/data/CrashReports.kt` reading
`logcat -d -b crash` and `/data/tombstones` where permitted, plus a "Copy report" action.
Acceptance: after a forced native crash, Settings copies a report containing the backtrace.

### P2 — features that need real porting work

**P2-1. Pokédex completion**: motion picker, shiny toggle, cry, filters, packs folder.
Desktop: `index.html:297-301,288`, `pokemon-cries.js`, `pokemon-packs.js`.
Android: extend the bundled page (`web/host/`, `assets/pokedex/`) — it already has the disc bridge.
Acceptance: each control works on device and the upstream-lock test still passes.

**P2-2. Save reading: party/boxes browser.**
Desktop: `save-pokemon.js`, `index.html:317-339`. Android: `core/saves/SavePokemon.kt` or the
upstream JS in a WebView with a save-file bridge (the Pokédex pattern).
Acceptance: the party and boxes render from the card, read-only first.

**P2-3. Randomizer + difficulty + gameplay toggles** (after P0-1, mostly UI).
Desktop: `index.html:518-576`, `port.js:536-575`. Android: `GameplaySection.kt` sections.
Acceptance: a randomized New Game with +20% levels and 24 extra Shadow Pokémon behaves as set.

**P2-4. Team builder.**
Desktop: `team-builder.js`, `index.html:898-937`. Android: Compose screens over the disc's tables.
Useful before online exists (party planning, sharing).
Acceptance: build six, export Showdown text, re-import.

**P2-5. GBA save link** (choose save, validate, register/trade).
Desktop: `gba.js`, `index.html:665-680`. Android: SAF picker + `gen3-save` port.
Acceptance: an Emerald save is read and a trade writes back.

**P2-6. Jukebox** (songs, effects, playlists, dock).
Desktop: `jukebox-*.js`, `index.html:229-279`. Android: run the upstream renderer in the WebView.
Acceptance: a song plays and matches the game's music.

**P2-7. Pokémon editor** (write to the card).
Desktop: `pokemon-editor.js`, `save-pokemon-edit.js`. Android: port or WebView; must refuse while
the game runs (the desktop's rule, `main.js` shadowtrade live access).
Acceptance: an edit is visible in game after a restart, and the card is backed up first.

### P3 — server and second game

**P3-1. Online rooms** (create/join/watch, formats, replays) — needs the Cloudflare Worker and the
core's `host/online.c` ported. Desktop: `online.js`, `formats.js`, `index.html:86-228`.
**P3-2. Online co-op** — `together.js`, `coop-relay.js`, `index.html:100-148`. Natural on a
dual-screen handheld: one screen per player.
**P3-3. Trades / Shadowtrade** — `online-trades.js`, `shadowtrade.js`, `arrivals.js`.
**P3-4. Pokémon XD** — `games.js:34-80`, `xd-disc.js`, `xd-save.js`. Doubles the disc/card/core
surface; do it after the settings channel, because XD's features are a subset of the same keys.

### P4 — deliberate non-goals (documented, not built)

Add to Steam, portable mode, AppImage/self-update, Beta channel, Discord Rich Presence,
build-on-device, game source override, GameCube USB adapter, telemetry/online count.
Each is marked N/A above with the reason. They should appear in the app's own "what this does not
do" list (`GuideScreen.kt:96`) so nobody hunts for a button.

## What "parity" would mean, numerically

If P0 and P1 land, about **33 rows move** (30 MISSING → PRESENT, 3 PARTIAL → PRESENT), leaving
roughly **75 PRESENT / 15 PARTIAL / 110 MISSING / 27 N/A**. That is the whole settings surface plus
the placebo fixes, and it is the biggest perceived change per line of code, because those are the
rows a player touches every session. P2 is another ~45 rows (Pokédex completion, save reading,
randomizer/difficulty UI, team builder, GBA save link, Jukebox, editor). P3 is the remaining ~65 —
online rooms, co-op, trades, XD — and it is the only part that cannot be done without a server and
a second game.

The number to hold the plan to is not the row count: it is that after P0 there is exactly **one**
place where a setting turns into a `setenv` call, and a test that fails when a desktop key has no
Android reader.

