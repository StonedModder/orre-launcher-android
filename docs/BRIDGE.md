# Bridge contract: embedded pages ⇄ native code

The only WebView that ships in this app is the **Pokédex 3D stage**. The launcher's own screens
are Compose. The Pokédex stage reuses the upstream desktop launcher's hardware-tested binary
parsing (`disc.js`, `fsys.js`, `pokedex.js`, `hsd-model.js`, `model-rig.js`, `gx-texture.js`)
rather than re-porting ~1,500 lines of HSD model parsing to Kotlin, so those scripts need a small
synchronous filesystem shim.

## Injected object

`WebView.addJavascriptInterface(obj, "ColoHost")` exposes:

| Method | Returns | Notes |
| --- | --- | --- |
| `openDisc()` | `Int` | Handle to the current disc image, `0` when none/unreadable. Read-only. |
| `size(handle: Int)` | `Long` | Total size in bytes. `-1` for a bad handle. |
| `read(handle, offset, length)` | `String` | Base64 of up to `min(length, 262144)` bytes. Empty at EOF. |
| `close(handle: Int)` | `Unit` | Idempotent. |
| `log(text: String)` | `Unit` | Forwarded to the main window log (level INFO). |
| `event(json: String)` | `Unit` | `{"type":"progress","detail":"…"}` / `{"type":"error","message":"…"}` / `{"type":"ready"}`. |

`read` is called on the WebView's JavaBridge thread, never the UI thread, so it may block on SAF
I/O. It must not be called with `length > 262144`; the shim clamps anyway.

## JavaScript shim

`pokedex/host/fs-shim.js` maps onto `window.ColoHost` and provides the subset of Node's API the
upstream modules use:

```
require('node:fs')   openSync, readSync, fstatSync, closeSync, readFileSync, existsSync, statSync
require('node:path') basename, dirname, join, extname, sep
require('node:zlib') inflateSync            (pako under the hood)
require('node:crypto') createHash            (only "sha256"; used for cache keys)
```

`openSync` accepts only the disc sentinel path `/disc/GC6E01.iso` — the page never reads host
files, and the disc is the only file the stage needs. Everything else (settings, saves) stays in
Kotlin.

## Host page

`pokedex/host/index.html` loads `pokedex-stage.js`, which:

1. calls `ColoHost.openDisc()`, exits with a friendly panel when `0`;
2. builds the species list via `pokedex.create().list('/disc/GC6E01.iso')`;
3. renders the selected model into a `<canvas>` with `three`;
4. posts `ready` / `progress` / `error` events back.

It never touches `localStorage` for state that matters: selection arrives from Kotlin as a query
parameter (`?national=196&form=default`), and the page calls `ColoHost.event` when the user picks
another entry so the Compose list can follow along.

## Build

`web/build.mjs` (esbuild) bundles `pokedex/host/pokedex-stage.js` plus the vendored upstream
modules into `app/src/main/assets/pokedex/pokedex-stage.js` and copies `three.module.js` (the
upstream pin) next to it. `web/upstream-lock.json` records the upstream commit and the SHA-256 of
every vendored file so `web/scripts/verify-upstream.sh` can prove the copies match.
