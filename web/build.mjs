// Esbuild pipeline for the Pokédex stage.
//
// Input:  web/host/pokedex-stage.js (+ web/upstream/*.js, vendored unchanged)
// Output: app/src/main/assets/pokedex/  — committed, so the app builds with no Node toolchain:
//
//   pokedex-stage.js     the bundle: host code, the vendored parsers, the fs/path/zlib/crypto
//                        shims and the `buffer` polyfill. ESM, unminified (stack traces from a
//                        WebView are worth more than 40 kB here).
//   pokedex-stage.css    web/host/style.css, bundled.
//   index.html           web/host/index.html, verbatim.
//   three.module.js      the upstream three.js pin, copied from node_modules.
//   three.core.js        r186's split build: three.module.js imports it, so it has to travel too.
//
// `three` is *not* bundled: it is marked external as "./three.module.js", so the asset folder
// can be rebuilt with a newer three by copying the file alone.
//
// `npm run build` (or `npm ci && npm run build`) does all of this.

import { build } from 'esbuild';
import { createRequire } from 'node:module';
import { copyFile, mkdir, readFile, rm, writeFile } from 'node:fs/promises';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const require = createRequire(import.meta.url);

export const OUT_DIR = resolve(here, '../app/src/main/assets/pokedex');
const shim = join(here, 'host/fs-shim.js');
// three's package.json is not exported, but its module entry is: resolve that and take its folder.
const threeBuild = dirname(fileURLToPath(import.meta.resolve('three')));
const THREE_FILES = ['three.module.js', 'three.core.js'];

// Every node: import the vendored parsers make, and where it goes in the browser.
const NODE_MODULES_MAP = {
  'node:fs': shim,
  'node:path': shim,
  'node:zlib': shim,
  'node:crypto': shim,
  'node:buffer': require.resolve('buffer')
};

/** The esbuild plugin that keeps `require('node:fs')` working in a browser bundle. */
function shimPlugin() {
  return {
    name: 'colo-node-shims',
    setup(build) {
      build.onResolve({ filter: /^node:/ }, args => {
        const target = NODE_MODULES_MAP[args.path];
        if (!target) {
          return { errors: [{ text: `web/host/fs-shim.js has no shim for ${args.path} (imported by ${args.importer})` }] };
        }
        return { path: target };
      });
      // The upstream modules import three by its installed path; in the asset folder it sits
      // beside the bundle instead, so the specifier is rewritten and left external.
      build.onResolve({ filter: /(^|\/)three\.module\.js$/ }, () => ({ path: './three.module.js', external: true }));
    }
  };
}

export function options({ write = true } = {}) {
  return {
    entryPoints: [join(here, 'host/pokedex-stage.js')],
    outfile: join(OUT_DIR, 'pokedex-stage.js'),
    bundle: true,
    format: 'esm',
    platform: 'browser',
    target: ['chrome100'],
    minify: false,
    sourcemap: false,
    legalComments: 'none',
    charset: 'utf8',
    logLevel: 'info',
    write,
    // The vendored files call the global `Buffer`; this makes it their own import.
    inject: [join(here, 'host/buffer-global.js')],
    plugins: [shimPlugin()]
  };
}

async function main() {
  await rm(OUT_DIR, { recursive: true, force: true });
  await mkdir(OUT_DIR, { recursive: true });

  await build(options());

  // CSS: bundled (there is nothing to resolve inside it yet, but this keeps one tool in charge).
  await build({
    entryPoints: [join(here, 'host/style.css')],
    outfile: join(OUT_DIR, 'pokedex-stage.css'),
    bundle: true,
    minify: false,
    charset: 'utf8',
    logLevel: 'warning'
  });

  const html = await readFile(join(here, 'host/index.html'), 'utf8');
  await writeFile(join(OUT_DIR, 'index.html'), html);

  for (const name of THREE_FILES) {
    await copyFile(join(threeBuild, name), join(OUT_DIR, name));
  }

  console.log(`pokedex stage -> ${OUT_DIR}`);
}

await main();
