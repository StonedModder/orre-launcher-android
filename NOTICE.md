# Notices and attribution

This repository is a fan project. It contains **no game code, no game data, no textures, no
saves and no disc images**. Building a playable core needs a disc you own.

## What the code derives from

| Part | Upstream | Licence |
| --- | --- | --- |
| Launcher UI, disc/save/texture/native-core handling | [chasem-dev/colosseum-launcher](https://github.com/chasem-dev/colosseum-launcher), the Android adaptation of it | MIT |
| Launcher lineage, Android activity and dual-screen work | [chasem-dev/sms-android](https://github.com/chasem-dev/sms-android) (reference for the Android packaging and GX validation approach) | see upstream |
| Game logic | [pkmn-colosseum](https://github.com/chasem-dev/pkmn-colosseum), the Pokémon Colosseum decompilation | MIT |
| Renderer (`sms_gx`) | [chasem-dev/sms-pc-port](https://github.com/chasem-dev/sms-pc-port) | see upstream |
| Native core port | `pokemon-colosseum` (the decompilation-based port) | see upstream |

The patches under `port/` are original work against that port tree; they are published here so the
Android fixes can be reviewed and reused. They contain no upstream source beyond the context lines
a diff needs.

## Trademarks

Pokémon, Pokémon Colosseum, Nintendo GameCube and related names are trademarks of Nintendo,
Creatures Inc., GAME FREAK inc. and The Pokémon Company. This project is not affiliated with,
endorsed by or sponsored by any of them. It ships no assets belonging to them and does not
distribute game data.

## Third-party code in this repository

- `web/` vendors upstream JavaScript parsing modules; their versions and hashes are recorded in
  `web/upstream-lock.json` and verified by a unit test.
- `app/src/main/assets/pokedex/` is a built bundle of that same code, committed so a clean
  checkout builds without Node.
- `port/tools/probe-adreno-cache.c` is a standalone EGL/GLES capability probe written for this
  project; it links only against the platform's own libraries.
