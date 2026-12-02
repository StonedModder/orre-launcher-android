# 09 — The settings contract: `files/game-settings.json`

Status: **the contract the Kotlin side implements and the native core must read.** Written by the
settings-channel owner; the C-side implementation is the other agent's, and every promise it has to
keep is in §5.

Sources of truth, in order: `orre-launcher/src/port.js:165-336` (`normalizeSettings`),
`port.js:492-596` (`buildEnvironment`), `orre-launcher/src/bindings.js`,
`orre-launcher/src/presets.js:12-30`, `orre-launcher/src/game-settings.js`,
`orre-launcher/src/randomizer.js:72-136`.

Implementation: `app/src/main/java/dev/stonedmodder/colosseum/core/settings/`
(`GameSettings.kt`, `SettingsSchema.kt`, `SettingsChannel.kt`).

---

## 1. Why a file

The desktop starts the game with an environment: 29 variables unconditionally and up to ~60 in all
(`port.js:492-596`), plus a handful more at spawn (`main.js:2168-2200`). Android has no equivalent,
and that is measured, not assumed:

| Fact | Where |
| --- | --- |
| `SdlGameActivity.getArguments()` returns `emptyArray()` — no argv. | `SdlGameActivity.kt:31` |
| The Android entry point reads exactly one variable, `COLO_DISC`. | `patches/android/0004-host-android-glue.patch:111` |
| An exported `COLO_COMPANION` never reached the core; the second screen waited forever. | `core/data/AppContainer.kt:62-72` |
| The fallback that worked was a **file** the core and the app both know. | `files/disc.iso.companion.json` |

So the settings take the path the companion state already proved: a file in the app's private
storage. This is the single channel behind ~140 missing parity rows
(`04-feature-parity.md` P0-1); without it every settings screen would be another placebo.

---

## 2. The mechanism

### 2.1 Path

```
/data/user/0/dev.stonedmodder.colosseum/files/game-settings.json
```

i.e. `context.filesDir` + `/game-settings.json`, which is `SDL_AndroidGetInternalStoragePath()` +
`/game-settings.json` — the same directory `disc.iso` is staged in and the same function the core
already uses for the disc (`0004-host-android-glue.patch:105-125`). No absolute path is passed
anywhere; each side derives it the same way.

### 2.2 Writing, atomically

`SettingsChannel.write()`:

1. sanitises the settings (`SettingsSchema.sanitize` — every value into the set the desktop accepts,
   every unreadable value back to its default);
2. writes the bindings file when a control differs from the game's own, or deletes it when none does;
3. writes `game-settings.json.tmp`, `flush()`, `fd.sync()`, then `rename(2)` onto `game-settings.json`.

`rename` within one filesystem is atomic, so a reader in the core's process sees either the previous
document or the new one — never a truncated one. The fsync means a power loss leaves the old file
rather than an empty one. If the rename is refused, a direct write still leaves a complete document
and the temp file is removed; `write()` returns `false` rather than throwing.

### 2.3 Read timing — before the core loads

**The file must be written and renamed before the activity that loads `libsms_port.so` is started.**
That is the launcher's obligation and it is the only ordering that matters:

```
SettingsChannel.write(settings)        // returns
Context.startActivity(SdlGameActivity) // SDL loads the library, calls SDL_main
    SDL_main -> colo_boot(0, NULL)     // the core reads the file HERE, once
```

The write belongs beside `AndroidNativePortStarter.start()`, not in `SdlGameActivity.onCreate` — by
the time the activity runs, SDL may already have loaded the library on its own thread and
`SDL_main` may already be on the stack. Writing in `onCreate` would be a race whose losing side is
"the player's settings were ignored", which is indistinguishable from the placebo problem this
document exists to end.

The core reads the file **once**, at the top of `colo_boot()`, before any subsystem initialises, so
every reader of an environment variable below that point sees the player's choice. It must not
delete the file: the launcher owns it.

### 2.4 Wiring (outside this package)

Two call sites, both one line, both owned by whoever integrates:

```kotlin
// core/data/AppContainer.kt — beside `settingsStore`
val gameSettings = SettingsChannel(filesDir)

// core/launch/NativePortLauncher.kt — in AndroidNativePortStarter.start(), BEFORE startActivity
gameSettings.write(repository.gameSettings())   // or whatever holds the live GameSettings
```

`NativePortLauncher.launch()` already refuses to start without a verified staged disc and a core
that accepts it, so the write happens only on a launch that will actually load the library.

---

## 3. The JSON schema

`version` is the format version. `env` is the contract with the core. `settings` is the same choice
as a typed model, for the launcher and for a human.

```json
{
    "version": 1,
    "env": {
        "SDL_ENABLE_SCREEN_KEYBOARD": "0",
        "SMS_GX_BACKEND": "gles3",
        "SMS_GX_SCALE": "4",
        "COLO_FPS": "60",
        "COLO_WIDESCREEN": "auto",
        "COLO_WIDESCREEN_HUD": "edges",
        "SMS_FULLSCREEN": "0",
        "SMS_FULLSCREEN_TYPE": "desktop",
        "SMS_VSYNC": "0",
        "SMS_OVERLAY": "0",
        "COLO_BACKGROUND_INPUT": "0",
        "COLO_PADS": "players",
        "COLO_STICK_DEADZONE": "10",
        "COLO_TRIGGER_CLICK": "85",
        "COLO_RUMBLE": "1",
        "COLO_RUMBLE_STRENGTH": "100",
        "SMS_MSAA": "0",
        "SMS_FXAA": "0",
        "SMS_ANISO": "16",
        "SMS_SHARPEN": "0",
        "SMS_GAMMA": "1.00",
        "SMS_ASPECT": "keep",
        "SMS_PRESENT_FILTER": "bilinear",
        "SMS_FSR_MODE": "quality",
        "SMS_TEXTURE_PACKS": "/data/user/0/dev.stonedmodder.colosseum/files/textures",
        "SMS_TEXTURE_PACK_PRELOAD": "1",
        "SMS_TEXTURE_PACK_MB": "3000",
        "SMS_GX_SHADER_WARMUP": "1",
        "COLO_SHADOW_AURA": "0",
        "COLO_COOP": "1",
        "SMS_BUTTON_PROMPTS": "auto",
        "SMS_BUTTON_PROMPT_PAD": "match",
        "COLO_QUICK_MOVES": "1",
        "COLO_FAST_STATUS": "1",
        "COLO_PREMIER_BALLS": "1",
        "COLO_SETTINGS_SAVE": "/data/user/0/dev.stonedmodder.colosseum/files/game-settings-save.json"
    },
    "settings": {
        "widescreen": "auto",
        "hudEdges": true,
        "frameRate": 60,
        "fullscreen": false,
        "fullscreenMode": "desktop",
        "exclusiveResolution": "desktop",
        "display": "launcher",
        "vsync": "off",
        "aspect": "keep",
        "brightness": 100,
        "overlay": false,
        "resolution": 4,
        "msaa": 0,
        "fxaa": false,
        "anisotropic": 16,
        "sharpen": 0,
        "presentFilter": "bilinear",
        "fsrMode": "quality",
        "textures": true,
        "hdModels": true,
        "textureLoading": "stage",
        "shaderWarmup": true,
        "renderer": "gles3",
        "graphicsPreset": "custom",
        "skipMovies": false,
        "textSpeed": "normal",
        "hdText": "on",
        "fastForward": "hold",
        "fastForwardSpeed": 4,
        "fastForwardSounds": false,
        "muteAlarm": false,
        "skipBattleAnimations": false,
        "battleSpeed": 1.5,
        "quickMoves": true,
        "quickStatus": true,
        "buttonPrompts": "auto",
        "promptPad": "match",
        "shinyShadow": true,
        "shinyStarters": true,
        "shinyOdds": 8192,
        "prizeMoney": 1.0,
        "pokeCoupons": 1.0,
        "difficultyLevels": 0,
        "difficultyLevelsFrom": "game",
        "difficultyEvolve": false,
        "difficultyTeam": 0,
        "difficultyShadows": 0,
        "chooseStarters": true,
        "tmNames": true,
        "infiniteTms": false,
        "premierBalls": true,
        "expAll": false,
        "expAllShare": 0.5,
        "skipMovePrompt": false,
        "healAfterBattle": false,
        "cstickMove": false,
        "partnerPass": true,
        "moveRelearner": true,
        "skipMtBattleQuestion": false,
        "coop": true,
        "coopHero": "auto",
        "coopSplit": "side",
        "coopPads": "controllers",
        "battleLighting": true,
        "shadowAura": false,
        "pokeSpotPool": true,
        "chooseHero": true,
        "language": "en",
        "backgroundInput": false,
        "padMode": "players",
        "keyBindings": {},
        "padBindings": {},
        "stickDeadzone": 10,
        "triggerClick": 85,
        "rumbleStrength": 100,
        "volumeMaster": 100,
        "volumeMusic": 100,
        "volumeEffects": 100,
        "cryVolumeOwn": false,
        "volumeCries": 100,
        "gbaAutoPower": true,
        "gbaTradeAnytime": true,
        "gbaVolume": 100,
        "randomizer": false,
        "randomizerSeed": "",
        "randomizerStarters": true,
        "randomizerShadow": true,
        "randomizerTrainers": false,
        "randomizerGifts": false,
        "randomizerSimilar": true,
        "randomizerNoLegendaries": false,
        "randomizerPacks": true,
        "randomizerNoRepeats": false,
        "randomizerBaseForms": false,
        "randomizerGen1": true,
        "randomizerGen2": true,
        "randomizerGen3": true,
        "randomizerGen4": true,
        "randomizerGen5": true,
        "randomizerGen6": true,
        "battleRules": 3,
        "generationPokemon": [1, 2, 3],
        "fairyType": false,
        "mechanicChanges": {},
        "learnsets": "auto",
        "pbrReplaceAll": false
    }
}
```

That example is the defaults plus the keys that are always sent; it is what
`SettingsChannel.write(GameSettings())` produces, modulo whitespace (the writer pretty-prints with
`kotlinx.serialization`; whitespace is not part of the contract).

Rules that hold for every document:

| Rule | Meaning |
| --- | --- |
| `env` values are **strings**, always. | The core does `setenv(name, value, 1)` with no conversion, exactly as the desktop does. |
| A key **absent** from `env` is a key that is **unset**. | Unset is the game's own default. This is how the desktop says "the player changed nothing" and it is preserved: `COLO_SKIP_MOVIES` is not in the file when movies are not skipped. The core must not substitute a value for an absent key. |
| `env` is generated by one function from `settings`. | `SettingsSchema.toEnvironment`. The two halves cannot drift while this app writes the file. A hand edit of one does not update the other; the next save rewrites both. |
| Unknown keys are ignored on read, and dropped on the next write. | Forward compatibility means "does not break", not "round-trips" — the same rule `SettingsStore` follows. |
| An unreadable value falls back to its default, per field. | A file saying `"frameRate": 144` loses the frame rate and nothing else. |
| `version` is `1`. | It changes only if a key changes *meaning*, never when one is added. A reader that sees a higher version should read what it knows and ignore the rest (the app does). |

---

## 4. Every setting

`JSON key` is the name in `settings` and is the desktop's own key name. `env` is the key it becomes;
"—" means the field is carried but has no environment key, and the reason is given under the table.
`Default` is the desktop's default (`normalizeSettings({})`), except where noted.

### 4.1 Display

| JSON key | Type | Default | env | Value form / when sent |
| --- | --- | --- | --- | --- |
| `widescreen` | `auto` \| `16:9` \| `16:10` \| `21:9` \| `4:3` | `auto` | `COLO_WIDESCREEN` | always |
| `hudEdges` | bool | `true` | `COLO_WIDESCREEN_HUD` | `edges` / `center`, always |
| `frameRate` | 30 \| 60 \| 120 | `60` | `COLO_FPS` | always |
| `fullscreen` | bool | `false` | `SMS_FULLSCREEN` | `0`, `1`, or `exclusive` (see `fullscreenMode`) |
| `fullscreenMode` | `desktop` \| `exclusive` | `desktop` | `SMS_FULLSCREEN_TYPE` | `desktop` / `exclusive`, always |
| `exclusiveResolution` | `desktop` \| `NNNxNNN` | `desktop` | `SMS_FULLSCREEN_MODE` | only when it matches `^\d{3,5}x\d{3,5}$` |
| `display` | `launcher` \| `primary` \| `monitor2`…`monitor16` | `launcher` | `SMS_DISPLAY` | only for `primary` (`0`) or `monitorN` (`N-1`); `launcher` sends nothing |
| `vsync` | `off` \| `on` \| `adaptive` | `off` | `SMS_VSYNC` | `0` / `1` / `adaptive`, always |
| `aspect` | `keep` \| `stretch` \| `integer` | `keep` | `SMS_ASPECT` | always |
| `brightness` | 50–200 | `100` | `SMS_GAMMA` | `brightness/100` to two decimals, always (`1.00`) |
| `overlay` | bool | `false` | `SMS_OVERLAY` | `0` / `1`, always |

### 4.2 Graphics

| JSON key | Type | Default | env | Value form / when sent |
| --- | --- | --- | --- | --- |
| `resolution` | 1–6 | `4` | `SMS_GX_SCALE` | always |
| `msaa` | 0 \| 2 \| 4 \| 8 | `0` | `SMS_MSAA` | always |
| `fxaa` | bool | `false` | `SMS_FXAA` | `0` / `1`, always |
| `anisotropic` | 0 \| 2 \| 4 \| 8 \| 16 | `16` | `SMS_ANISO` | always |
| `sharpen` | 0–100 | `0` | `SMS_SHARPEN` | always |
| `presentFilter` | `bilinear` \| `sharp` \| `nearest` \| `fsr` \| `nis` | `bilinear` | `SMS_PRESENT_FILTER` | always |
| `fsrMode` | `native` \| `quality` \| `balanced` \| `performance` \| `ultraperformance` | `quality` | `SMS_FSR_MODE` | always |
| `textures` | bool | `true` | `SMS_TEXTURE_PACKS` | the texture folders joined with `;`, or `0` when off |
| `textureLoading` | `stage` \| `all` \| `play` | `stage` | `SMS_TEXTURE_PACK_PRELOAD` | `1` / `all` / `0`, always |
| `shaderWarmup` | bool | `true` | `SMS_GX_SHADER_WARMUP` | `0` / `1`, always |
| `hdModels` | bool | `true` | `COLO_HD_MODELS` | only when `false` → `0` |
| `renderer` | string | `gles3` | `SMS_GX_BACKEND` | always — see §7.1, this is the one value with no measurement behind it |
| `graphicsPreset` | derived | `custom` | — | written for information; `SettingsSchema.readSettings` ignores it and recomputes it from the six picture keys |

`SMS_TEXTURE_PACK_MB` is fixed at `"3000"`, as `run.sh` has it; it is not a setting.

### 4.3 Gameplay

| JSON key | Type | Default | env | Value form / when sent |
| --- | --- | --- | --- | --- |
| `skipMovies` | bool | `false` | `COLO_SKIP_MOVIES` | only when `true` → `1` |
| `textSpeed` | `normal` \| `fast` \| `instant` | `normal` | `COLO_TEXT_SPEED` | only when not `normal` |
| `hdText` | `on` \| `upscaled` \| `off` | `on` | `COLO_HD_TEXT` | only when not `on` (`0` for off, `upscaled` otherwise) |
| `fastForward` | `hold` \| `toggle` | `hold` | `COLO_FAST_FORWARD` | only when `toggle` |
| `fastForwardSpeed` | 2 \| 3 \| 4 \| 6 \| 8 | `4` | `COLO_FAST_FORWARD_SPEED` | only when not `4` |
| `fastForwardSounds` | bool | `false` | `COLO_FAST_FORWARD_SOUND` | only when `true` → `1` |
| `muteAlarm` | bool | `false` | `COLO_MUTE_ALARM` | only when `true` → `1` |
| `skipBattleAnimations` | bool | `false` | `COLO_BATTLE_SPEED` | `skip` |
| `battleSpeed` | 1.0–5.0 (tenths) | `1.5` | `COLO_BATTLE_SPEED` | only when not `1.0`; `2.5` for 2.5, `3` for 3.0 |
| `quickMoves` | bool | `true` | `COLO_QUICK_MOVES` | only when `true` → `1` |
| `quickStatus` | bool | `true` | `COLO_FAST_STATUS` | only when `true` → `1` |
| `buttonPrompts` | `auto` \| `gamecube` \| `xbox` \| `playstation` \| `steamdeck` \| `nintendo` \| `keyboard` | `auto` | `SMS_BUTTON_PROMPTS` | always |
| `promptPad` | `match` \| `xbox` \| `playstation` \| `steamdeck` \| `nintendo` \| `gamecube` | `match` | `SMS_BUTTON_PROMPT_PAD` | always |
| `shinyShadow` | bool | `true` | `COLO_SHINY_SHADOW` | only when `false` → `0` |
| `shinyStarters` | bool | `true` | `COLO_SHINY_STARTERS` | only when `false` → `0` |
| `shinyOdds` | 8192 \| 4096 \| 1365 \| 512 \| 128 \| 32 | `8192` | `COLO_SHINY_ODDS` | only when not `8192` |
| `prizeMoney` | 1 \| 1.5 \| 2 \| 3 \| 5 | `1.0` | `COLO_PRIZE_MONEY` | only when not `1` |
| `pokeCoupons` | 1 \| 1.5 \| 2 \| 3 \| 5 | `1.0` | `COLO_POKE_COUPONS` | only when not `1` |
| `difficultyLevels` | 0 \| 10 \| 20 \| 30 \| 50 | `0` | `COLO_DIFFICULTY` field 1 | see below |
| `difficultyLevelsFrom` | `game` \| `party` | `game` | `COLO_DIFFICULTY` field 5 | `1` for `party` |
| `difficultyEvolve` | bool | `false` | `COLO_DIFFICULTY` field 2 | `35` when on |
| `difficultyTeam` | 0 \| 3 \| 4 \| 5 \| 6 | `0` | `COLO_DIFFICULTY` field 3 | |
| `difficultyShadows` | 0 \| 12 \| 24 \| 48 | `0` | `COLO_DIFFICULTY` field 4 | |
| `chooseStarters` | bool | `true` | `COLO_CHOOSE_STARTERS` | only when `false` → `0` |
| `chooseHero` | bool | `true` | `COLO_CHOOSE_HERO` | only when `false` → `0` |
| `tmNames` | bool | `true` | `COLO_TM_NAMES` | only when `false` → `0` |
| `infiniteTms` | bool | `false` | `COLO_INFINITE_TMS` | only when `true` → `1` |
| `premierBalls` | bool | `true` | `COLO_PREMIER_BALLS` | only when `true` → `1` |
| `expAll` | bool | `false` | `COLO_EXP_ALL` | only when `true`; `expAllShare` to two decimals (`0.50`) |
| `expAllShare` | 0.05–1.00 (steps of 0.05) | `0.5` | `COLO_EXP_ALL` | |
| `skipMovePrompt` | bool | `false` | `COLO_SKIP_MOVE_PROMPT` | only when `true` → `1` |
| `healAfterBattle` | bool | `false` | `COLO_HEAL_AFTER_BATTLE` | only when `true` → `1` |
| `cstickMove` | bool | `false` | `COLO_CSTICK_MOVE` | only when `true` → `1` |
| `partnerPass` | bool | `true` | `COLO_PARTNER_PASS` | only when `false` → `0` |
| `moveRelearner` | bool | `true` | — | the desktop reads it when building Pokémon packs (`main.js preparePokemonPacks`); no env key |
| `skipMtBattleQuestion` | bool | `false` | `COLO_SKIP_MT_BATTLE_QUESTION` | only when `true` → `1` |
| `coop` | bool | `true` | `COLO_COOP` | `0` / `1`, always |
| `coopHero` | `auto` \| `michael` \| `wes` \| `brendan` \| `may` \| `red` \| `leaf` | `auto` | `COLO_COOP_HERO` | only when not `auto` |
| `coopSplit` | `side` \| `stacked` | `side` | `COLO_COOP_SPLIT` | only when `stacked` |
| `coopPads` | `controllers` \| `keyboard` | `controllers` | `COLO_COOP_PADS` | only when `keyboard` |
| `battleLighting` | bool | `true` | `COLO_BATTLE_LIGHT` | only when `false` → `0` |
| `shadowAura` | bool | `false` | `COLO_SHADOW_AURA` | `0` / `1`, always (unset was on in the Beta builds) |
| `pokeSpotPool` | bool | `true` | `COLO_POKESPOT_POOL` | only when `false` → `0` |
| `language` | language code | `en` | `COLO_LANGUAGE` | the **folder path** `files/language/<code>`, only when it exists and is not `en` |

`COLO_DIFFICULTY` is `LEVELS:EVOLVE:TEAM:SHADOWS:PARTY` and is sent only when at least one of the
four is not its default; `0:0:0:0:0` means "not sent", not "send zeros".

### 4.4 Controls

| JSON key | Type | Default | env | Value form / when sent |
| --- | --- | --- | --- | --- |
| `stickDeadzone` | 0–50 | `10` | `COLO_STICK_DEADZONE` | always |
| `triggerClick` | 10–100 | `85` | `COLO_TRIGGER_CLICK` | always |
| `rumbleStrength` | 0–100 | `100` | `COLO_RUMBLE`, `COLO_RUMBLE_STRENGTH` | `COLO_RUMBLE` is `0` when strength is 0, else `1`; both always |
| `backgroundInput` | bool | `false` | `COLO_BACKGROUND_INPUT` | `0` / `1`, always |
| `padMode` | `players` \| `single` | `players` | `COLO_PADS` | always |
| `keyBindings` | `{control: [KEY…]}` | `{}` | `COLO_BINDINGS` | the path `files/game-bindings.txt`, only when non-empty |
| `padBindings` | `{control: ["PAD_X", "PAD_A+PAD_B"…]}` | `{}` | `COLO_BINDINGS` | same file |

Bindings are a **second file**, not JSON, because `host/pad.cpp` already reads that format: one
`CONTROL = KEY … PAD_…` line per control, written by `ControllerBindings.fileText` from
`bindings.js:114-121`. Only the controls a player changed are in the map; the rest keep the game's
own layout. When nothing is changed the file is deleted and `COLO_BINDINGS` is not sent — that is
what "reset all to defaults" does.

### 4.5 Sound

| JSON key | Type | Default | env | Value form / when sent |
| --- | --- | --- | --- | --- |
| `volumeMaster` | 0–100 | `100` | `COLO_VOLUME` | only when not `100` |
| `volumeMusic` | 0–100 | `100` | `COLO_MUSIC_VOLUME` | only when not `100` |
| `volumeEffects` | 0–100 | `100` | `COLO_SFX_VOLUME` | only when not `100` |
| `cryVolumeOwn` | bool | `false` | `COLO_CRY_VOLUME` | only when `true`; `volumeCries` |
| `volumeCries` | 0–100 | `100` | `COLO_CRY_VOLUME` | |

### 4.6 Randomizer

`COLO_RANDOMIZER` is `SEED:OPTIONS:GENERATIONS`, or absent when the randomizer is off or nothing
would change. Seed is eight upper-case hex characters. Options are bits:

| Bit | Setting |
| --- | --- |
| 1 | `randomizerStarters` |
| 2 | `randomizerShadow` |
| 4 | `randomizerTrainers` |
| 8 | `randomizerGifts` |
| 16 | `randomizerSimilar` |
| 32 | `randomizerNoLegendaries` |
| 64 | `randomizerPacks` — only when the core knows Pokémon packs |
| 128 | `randomizerNoRepeats` — only when the core knows it |
| 256 | `randomizerBaseForms` — only when the core knows it |
| 512 | spread (not a setting; set with similar strength when the core knows it) |

Generations are bits 1/2/4/8/16/32 for Gen 1–6, masked to what the core can do (this core: 7) and
defaulting to 7 when the mask empties them. `SettingsSchema.randomizerEnvironment` is the whole rule
and is unit-tested against the desktop's own examples.

### 4.7 Game Boy Advance link

| JSON key | Type | Default | env |
| --- | --- | --- | --- |
| `gbaTradeAnytime` | bool | `true` | `COLO_GBA_TRADE_ANYTIME` — only when `false` → `0` |
| `gbaAutoPower` | bool | `true` | — (the desktop's `gba.js` switches the core on and off at runtime) |
| `gbaVolume` | 0–100 | `100` | — (same) |

### 4.8 Later generations

`battleRules` (default `3`), `generationPokemon` (default `[1,2,3]`), `fairyType`, `mechanicChanges`,
`learnsets` (default `auto`) and `pbrReplaceAll` are carried and written, and produce **no
environment key**: on the desktop they are read from the expansion file the launcher builds, not
from the environment (`04-feature-parity.md` #70-74). They are in the file so a settings document is
not lossy, and so the day the expansion chunk exists on Android the values are already there.

### 4.9 Keys sent that are not settings

| Key | Value | Why |
| --- | --- | --- |
| `SDL_ENABLE_SCREEN_KEYBOARD` | `0` | SDL starts text input with its window, and Android raises the system keyboard over the game. |
| `SMS_TEXTURE_PACK_MB` | `3000` | fixed, as `run.sh` has it |
| `COLO_SETTINGS_SAVE` | `files/game-settings-save.json` | where the game writes its own Settings changes — §6 |
| `COLO_RANDOMIZER_LOG` | `files/randomizer-spoiler.txt` | only when `COLO_RANDOMIZER` is sent |
| `SMS_BUTTON_PROMPT_DIR` | `files/prompts` | only when that folder exists (the app has not drawn the strips yet) |

---

## 5. The C-side contract

The other agent implements this in `host/android_main.c` (patch `0004`), beside `colo_android_disc()`.

### 5.1 What the reader must do

1. Open `SDL_AndroidGetInternalStoragePath() + "/game-settings.json"` **read-only**, once, at the top
   of `main()`/`colo_boot()` — before `SDL_Init`, before MEM1, before the DOL loads. Every subsystem
   that reads an environment variable afterwards then sees the player's choice.
2. If the file is absent, empty, or not JSON: **do nothing**. Not a warning, not a default, not a
   failure. The game's own defaults are what an absent file means.
3. Find the `"env"` object. For each string member, `setenv(name, value, 1)` — overwrite, so a value
   the app sent wins over anything inherited.
4. Ignore every key it does not know, silently. This is what lets the app add a key before the core
   learns it.
5. Do not delete or rewrite the file; do not hold it open.
6. Do not read `"settings"`. It is for the launcher and for humans. If the two ever disagree, `env`
   is authoritative — the app rewrites both on every save.

A sketch, deliberately close to what the patch needs (no JSON library is available in the core; a
tolerant scanner for `"KEY": "value"` pairs inside the `env` object is enough, because the writer is
this app and the format is fixed):

```c
static void colo_android_settings(void)
{
    const char* dir = SDL_AndroidGetInternalStoragePath();
    if (!dir || !*dir) return;
    char path[1024];
    snprintf(path, sizeof path, "%s/game-settings.json", dir);
    FILE* f = fopen(path, "rb");
    if (!f) return;                      /* absent: the game's own defaults */
    char* text = read_all(f);            /* NULL on a short read: treat as absent */
    fclose(f);
    if (!text) return;
    const char* env = find_object(text, "env");
    if (env) {
        char key[64], value[512];
        while (next_string_pair(&env, key, sizeof key, value, sizeof value))
            setenv(key, value, 1);       /* the key set is the app's; unknown keys are harmless */
    }
    free(text);
}
```

### 5.2 What the reader must **not** do

* **Do not invent a value for an absent key.** `COLO_SKIP_MOVIES` absent means "do not skip", and
  `SMS_VSYNC` absent means the game's own default. A default filled in by the core would silently
  override the game's own behaviour in a way the desktop never does.
* **Do not normalise or clamp.** `SMS_GX_SCALE` is already `1`–`6`; `COLO_FPS` is already `30`, `60`
  or `120`. If a value looks wrong, it is a launcher bug, and clamping it hides it.
* **Do not read `COLO_DISC` from this file.** The disc path is computed by `colo_android_disc()`
  after the launcher has verified the image; the settings file must not be able to point the core at
  something else.
* **Do not apply settings by `setenv` after boot and expect them to work.** `setenv` after a
  subsystem has read the variable changes nothing. Live changes go through §6's JNI call, which is
  where the core decides what can actually change without a restart.

### 5.3 How to tell it worked, before any UI exists

```
# on the device, with the app installed
adb shell run-as dev.stonedmodder.colosseum \
  sh -c 'cat > files/game-settings.json <<EOF
{"version":1,"env":{"COLO_FPS":"120","COLO_WIDESCREEN":"16:9"}}
EOF'
# then launch the game; with files/gxstats present, logcat prints
#   stats: … 120 frames/s …
# and the picture fills the panel instead of pillarboxing.
```

That is `04-feature-parity.md` P0-1's acceptance test, and it is why the file is worth more than any
settings screen: it can be exercised with `adb` and no Kotlin at all.

---

## 6. Live changes: the JNI call

For a change made while the game runs (a volume slider on the second screen, say), the launcher
writes the file and *also* hands the same document to the core in-process. The game runs in a second
activity of the **same process**, so the library is already loaded.

```c
/* libsms_port.so — exported by the core */
JNIEXPORT jint JNICALL
Java_dev_stonedmodder_colosseum_core_settings_NativeSettingsBridge_nativeApplySettings
    (JNIEnv* env, jobject thiz, jstring json)
```

| Return | Meaning | Launcher behaviour |
| --- | --- | --- |
| `0` | The document was parsed and taken. Whatever can change live changed. | `LiveApply.Applied` |
| `-1` | Library not loaded / game not running. | `LiveApply.NextLaunch` — the file is already written |
| `-2` | The document was not JSON, or had no `env` object. | `LiveApply.Refused(-2)` |
| `-3` | The document's `version` is newer than the core reads. | `LiveApply.Refused(-3)` |
| `-4` | An exception inside the core. | `LiveApply.Refused(-4)` |

Contract details:

* The call is **best-effort**. The file is written before it is made and is the guarantee; a `-1`
  is the normal case before the game starts and is not an error.
* What the core applies live is the core's decision. A setting it cannot change without a rebuild of
  its state (internal resolution, texture packs) may be ignored after returning `0`; the launcher
  does not distinguish, because the next launch reads the same file.
* The core must not keep the `jstring`; the Kotlin side allocates it per call.
* `SettingsChannel` never calls `System.loadLibrary`. Loading the core outside SDL's lifecycle would
  run `JNI_OnLoad` at a moment SDL did not choose, for no benefit.

---

## 7. The reverse channel: the game's own Settings screen

The game writes its own changes to the file named by `COLO_SETTINGS_SAVE` —
`files/game-settings-save.json` — as `{"msaa":"4x","volumeMusic":"60"}`: the launcher's setting
names and the values as its screen shows them (`game-settings.js:1-6`).

`SettingsChannel.takeGameChanges()` reads it, deletes it, translates the labels
(`game-settings.js:24-54`, one reader per key), applies them to the settings and returns the result.
A value it cannot read is dropped rather than guessed at. This is what stops a volume changed in-game
from being overwritten by the launcher's next save, and it is `04-feature-parity.md` #113.

Keys read back: `fullscreen`, `fullscreenMode`, `exclusiveResolution`, `display`, `aspect`,
`brightness`, `frameRate`, `vsync`, `overlay`, `resolution`, `msaa`, `fxaa`, `anisotropic`,
`sharpen`, `presentFilter`, `fsrMode`, `textures`, `shaderWarmup`, `volumeMaster`, `volumeMusic`,
`volumeEffects`.

---

## 8. What is deliberately not in this file

| Not included | Why |
| --- | --- |
| `COLO_DISC` | The core computes it from the verified staged image; the settings file must not be able to redirect it. |
| Launcher chrome — `darkMode`, `uiScale`, `secondScreenMode`, `showLog`, `keepAwake`, `autoUpdate`, `updateChannel`, `autoBackups`, `shareUsage`, `discordPresence` | They never reach the game. They live in `core.Settings` (`Models.kt:196-215`) and `SettingsStore`. |
| `graphicsPreset` as an input | Derived from the six picture keys (`presets.js:40-43`), so it cannot disagree with them. Written for information only. |
| Texture pack download state, saves, cores, disc | Different files with their own owners. |
| Anything the desktop passes only for a second game (XD) | `games.supports` strips those keys on the desktop too; Android has one game. |

---

## 9. What holds this contract

`app/src/test/java/dev/stonedmodder/colosseum/core/settings/` — JVM tests, no device:

| Test file | Holds |
| --- | --- |
| `SettingsSchemaTest` | the defaults are the desktop's; a document round-trips field for field; an unknown key is ignored and loses nothing else; an out-of-range value keeps its default; every always-sent key's spelling; the P0-1 acceptance pair (`COLO_FPS=120`, `COLO_WIDESCREEN=16:9`); the HD-texture switch is `0` when off; `COLO_DIFFICULTY`'s five fields; `COLO_BATTLE_SPEED`'s `skip`/`3`/`2.5`; the randomizer's seed:options:generations string including the capability bits; presets and the bindings file format |
| `SettingsChannelTest` | one complete file and no `.tmp` after a write; a replace is whole; a write that cannot land returns `false`; missing/corrupt/half-written files are the defaults; a newer document keeps what this build knows; `applyLive`'s three outcomes with the file always written; bindings written, named, and deleted on reset; `takeGameChanges` translates, applies, and takes the file once |

The one claim these tests cannot make is the one only a device can: that the core reads the file and
`gxstats` reports the frame rate from it. That is §5.3.

---

## 10. Two questions the native side has to settle

1. **`SMS_GX_BACKEND=gles3`.** The desktop sends `vulkan`/`opengl`/`metal` here. This contract sends
   `gles3` because that is the one backend built for armv7 (`0013-gles3-link.patch`). If the
   renderer's own name for it is different (`gl`, `opengl`, `gles`), that spelling must change in
   `SettingsSchema.toEnvironment` and in this document together — it is a one-line change and the
   only value in the whole file that is not copied from the desktop.
2. **Which keys can change live.** §6 lets the core decide; if it turns out that a key returns `0`
   but is only read at boot, that key should return `-1` instead, so the UI can say "next launch"
   honestly rather than after a silent no-op.
