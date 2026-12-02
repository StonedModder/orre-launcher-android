# `web/` — the embedded 3D Pokédex stage

The Android app's only WebView. It exists because the desktop launcher's binary parsing
(`disc.js`, `fsys.js`, `pokedex.js`, `hsd-model.js`, `model-rig.js`, `gx-texture.js`) is
hardware-verified code for reading a GameCube disc: re-implementing ~1,500 lines of HSD model
parsing in Kotlin would be the riskiest thing in the port. So those five modules and the rig are
vendored **unchanged**, and the page is the thin layer they need: a synchronous `node:fs` over the
app's bridge, plus three.js.

## Layout

```
web/
  upstream/            byte-for-byte copies from colosseum-launcher @ 78a970f (do not edit)
  upstream-lock.json   the upstream commit and the SHA-256 of every vendored file
  host/
    index.html         the page: header, <canvas id="stage">, info card
    pokedex-stage.js   entry module: reads the disc, draws with three.js, exposes window.pokedexApi
    fs-shim.js         node:fs / node:path / node:zlib / node:crypto over window.ColoHost
    bridge.js          the typed wrapper around ColoHost (openDisc/size/read/close/log/event)
    buffer-global.js   makes the global `Buffer` the `buffer` package inside the bundle
    style.css          the stage styles, ported from the launcher's style.css
  build.mjs            esbuild → app/src/main/assets/pokedex/
  scripts/verify-upstream.sh
  test/
    unit-shim.mjs          fs-shim.js itself, in Node, over a fake ColoHost
    fixtures/hsd.mjs       builds the smallest parseable HSD model (a textured octahedron)
    fixtures/make-disc.mjs builds a structurally valid disc image around it
    unit-model.mjs         the model path in Node, against the vendored parser
    unit-pokedex.mjs       the disc path in Node, against the vendored parser
    run.mjs                headless Chromium: builds nothing, drives the shipped bundle
    screenshots/           output of run.mjs
```

## Commands

```sh
npm ci                     # web/ dependencies (esbuild, three, pako, buffer, playwright)
npx playwright install chromium

npm run build              # → app/src/main/assets/pokedex/{index.html,pokedex-stage.js,
                           #    pokedex-stage.css,three.module.js,three.core.js}
npm run verify:upstream    # re-hash the vendored copies against upstream-lock.json
npm run test:unit          # shim + model + disc fixtures, in Node
npm run test:harness       # headless Chromium against the built assets, with screenshots
npm run test               # all three

node ../tools/web/serve-pokedex.mjs   # the harness's dev server, on a random port
```

The built assets are **committed**, so `./gradlew :app:assembleDebug` needs no Node at all.
`npm run build` is only needed after changing `web/host/` or `web/upstream/`; CI catches a stale
bundle with `UpstreamLockTest`.

## What talks to what

```
page                 fs-shim.js                    bridge.js
pokedex.js ──require('node:fs')──▶ openSync/readSync ──▶ ColoHost.read (base64, ≤256 KiB)
                                                    │        ▲
                                                    ▼        │ @JavascriptInterface
                                   DiscFileBridge.read ──────┘ (android/pokedex/)
```

`fs-shim.js` opens exactly one path, `/disc/GC6E01.iso` (BRIDGE.md's sentinel); every other path
is refused with a message. The selection goes *in* as `?national=NNN&form=…` or
`window.pokedexApi.select(national, form)`, and a pick made inside the page goes *out* as a
`{"type":"select","national":…,"form":…}` event.

`form=default` (or no form) means "the species' own model": the page resolves it to the first form
the disc offers, so `?national=196&form=default` works without knowing that this disc calls
Espeon's model `espeon`.

## Notes on the contract (`docs/BRIDGE.md`)

Two places where the doc and the code disagree, handled here without touching `core/`:

1. **`ColoHost.event`** is in BRIDGE.md but not in `core.DiscBridge`. `DiscFileBridge` implements
   the interface *and* carries `event(json)`; `pokedex/ColoHostJs` is the interface the page
   actually sees. Nothing in `core/` changed.
2. **zlib** in BRIDGE.md lists only `inflateSync`, but `pokedex.js` builds sprite PNGs with
   `deflateSync` and `crc32` (Node 20.15+). The shim implements all three (pako plus a CRC-32
   table), and `unit-pokedex.mjs` checks the PNGs it produces with Node's own inflate.

## Honest limits of the evidence

- The fixture disc is **synthetic**: 413 species rows at the game's real table offsets, but with
  generated stats/names except a handful. It proves the parsers walk a disc-shaped image, not that
  it is Pokémon Colosseum.
- The fixture models are an **octahedron**, not a Pokémon: one joint, one shape, one RGB565
  texture. It proves the HSD parse + rig + three.js path, not that every model on a real disc
  parses.
- The fixture models carry **no animation**, so clip baking (`hsd.parseClip`) is not exercised
  end to end; `unit-model.mjs` pins that the parser refuses a model with no clips.
- The Android `@JavascriptInterface` hand-off itself is not exercised here: `run.mjs` drives the
  same shim over a synchronous-XHR ColoHost, and `DiscReadWindowTest` covers the bridge's byte
  logic on the JVM. The WebView + bridge + device combination needs an instrumented test.
