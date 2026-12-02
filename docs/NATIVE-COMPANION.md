# Orre native second screen

The companion starts when Orre finds a usable Android presentation display and Second Screen is set to Companion (the default). Orre renders it in `liborre_companion.so`, including input, layout, and art. The Android window stays non-focusable so the controller remains with the game. The primary renderer is not mirrored or replaced.

Supported game: retail US Colosseum (`GC6E01` rev 0). No game assets or saves ship in the APK. The companion decodes its font, textures, world-map background, and party sprites from the player's staged disc. XD and other Colosseum versions do not use this module.

## Using the companion

| Page | Controls and live data |
| --- | --- |
| Party | Party order, sprites, level, HP, location, and wallet. Unused slots are marked empty. |
| Bag | Pocket filters, counts, touch scrolling, and page buttons. Viewing items does not use or modify them. |
| Map | Retail Orre map with the current place and room. `+`/`−` to zoom, drag to pan, and Reset to return to the original view. No waypoint or travel write is implemented. |
| Menu | Tap Menu or press R3. D-pad selects, A changes, and B/R3 closes. Opening it does not pause the game. |

| Play tool | Effect |
| --- | --- |
| Fast-forward, Boost Rate, L+R Button | Manual boost for the current session, a configurable 2/3/4/6/8× game-clock multiplier, and hold/toggle mode for the gamepad chord. Rendered FPS is separate from the game clock. |
| Skip Movies | Enabled movies report completion rather than playing. |
| Battle Animations | Select a battle animation rate or skip. The existing port behavior preserves time for important battle messages when not manually boosting. |
| Quick Moves | Enables the existing Z-to-moves shortcut and face-button move selection. |
| Quick Status | Enables the existing shorter sequences for status effects and non-damaging moves. |
| Show FPS | Shows generated FPS and guest retraces per second on the lower panel. |
| Save Anywhere | Enables/disables the original field menu's added SAVE entry **on the next run**. Changing the option never saves the game. |

All except manual boost persist through the shared `game-settings.json` settings channel. Unsupported desktop-only switches are not displayed here. Party and Bag are read-only; this module does not edit Pokémon, use items, or mutate save files.

## Native contracts

- `colo_companion_copy_v1(char*, size_t)` copies a complete read-only record sampled on the game thread. The `ORRE` envelope identifies the protocol, game, revision, writer PID and monotonic time. `F` carries floor, area, phase and label; `M` is a full unsigned 32-bit wallet; `P` party entries, `B`/`I` bag and items; `E` terminates the record. Reject stale, malformed, or mismatched envelopes. The reader never dereferences guest memory.
- Port-side floor and item data can live in the loaded REL area above physical GameCube MEM1. Guest pointer checks use the actual mapping (`MEM1_MAPPED_SIZE`), while physical-memory behavior retains `MEM1_SIZE`.
- `colo_companion_option_v1(int option, int value)` reads at `-1`, validates writes, and returns the actual value or `-1` on refusal. The IDs live in `port-android/host/companion_options.h`. The panel discovers this independently of the data snapshot and does not present active tools if the supported core is absent. `colo_companion_metric_v1` reports separate frame and retrace rates.

Design reference: [Eden Duo Companions](https://github.com/igawa6/eden-duo-companions), `ecd264675e292f4147947f448cdcf8d128a4dd1b`. Orre uses version-gated native data, disc assets, and explicit supported actions; no Eden code or game assets are imported. On-device results and limitations are in [PROGRESS.md](PROGRESS.md).
