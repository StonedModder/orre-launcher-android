#!/usr/bin/env node
// Dev server for the Pokédex stage: static files plus a Node implementation of `ColoHost`.
//
//     node tools/web/serve-pokedex.mjs                       # fixture disc, built assets
//     node tools/web/serve-pokedex.mjs --disc /tmp/x.iso     # any image
//     node tools/web/serve-pokedex.mjs --no-disc             # no disc at all (handle 0)
//     node tools/web/serve-pokedex.mjs --port 0              # any port; the URL is printed
//
// The page cannot `fetch` its way through this: `fs.readSync` is synchronous, so the browser-side
// ColoHost (installed by the harness through addInitScript) talks to these endpoints with
// synchronous XMLHttpRequest. That keeps the bridge's shape — one call in, one base64 reply out,
// 256 KiB at a time — identical to what `@JavascriptInterface` gives the app, so the harness
// exercises the real shim rather than a shortcut.
//
// Endpoints:
//   GET  /colo/open                      -> {handle}        (0 when there is no disc)
//   GET  /colo/size?handle=N             -> {size}          (-1 for a bad handle)
//   GET  /colo/read?handle=N&offset&length -> base64 text   ("" at EOF, clamped to 256 KiB)
//   GET  /colo/info                      -> {size, path, sha256}
//   POST /colo/log, /colo/event          -> 204, echoed to stdout
//
// Static: /pokedex/<file> from --assets (default app/src/main/assets/pokedex), / redirecting
// there. Nothing is cached, so a rebuild shows up on reload.

import { createHash } from 'node:crypto';
import { closeSync, existsSync, openSync, readFileSync, readSync, statSync } from 'node:fs';
import { createServer } from 'node:http';
import { extname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const MAX_READ = 256 * 1024;

const here = fileURLToPath(new URL('.', import.meta.url));
const repo = resolve(here, '../..');

function arg(name, fallback = null) {
  const at = process.argv.indexOf(`--${name}`);
  if (at < 0) return fallback;
  const next = process.argv[at + 1];
  return next && !next.startsWith('--') ? next : true;
}

const port = Number(arg('port', process.env.POKEDEX_PORT || 0)) || 0;
const assets = resolve(repo, arg('assets', 'app/src/main/assets/pokedex'));
const noDisc = Boolean(arg('no-disc', false));
const discPath = noDisc ? null : resolve(repo, arg('disc', 'web/.cache/test-disc/disc.iso'));

if (!existsSync(join(assets, 'pokedex-stage.js'))) {
  console.error(`serve-pokedex: ${assets} has no pokedex-stage.js — run "npm --prefix web run build" first.`);
  process.exit(2);
}

/** handle -> { fd, size }. The app keeps the same table (ConcurrentHashMap) on the Kotlin side. */
const handles = new Map();
let nextHandle = 1;

function openDisc() {
  if (!discPath || !existsSync(discPath)) return 0;
  try {
    const fd = openSync(discPath, 'r');
    const size = statSync(discPath).size;
    const handle = nextHandle++;
    handles.set(handle, { fd, size });
    return handle;
  } catch (error) {
    console.error('serve-pokedex: open failed', error.message);
    return 0;
  }
}

function discard(handle) {
  const entry = handles.get(handle);
  if (!entry) return;
  handles.delete(handle);
  try { closeSync(entry.fd); } catch (_) { /* already closed */ }
}

const STATIC_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.png': 'image/png',
  '.svg': 'image/svg+xml'
};

function serveStatic(pathname, response) {
  const relative = pathname.replace(/^\/pokedex\/?/, '') || 'index.html';
  const target = resolve(assets, relative);
  if (!target.startsWith(assets)) {
    response.writeHead(403).end('forbidden');
    return;
  }
  try {
    const body = readFileSyncCached(target);
    response.writeHead(200, {
      'content-type': STATIC_TYPES[extname(target)] || 'application/octet-stream',
      'content-length': body.length,
      'cache-control': 'no-store'
    });
    response.end(body);
  } catch (error) {
    response.writeHead(404, { 'content-type': 'text/plain' }).end(`no ${relative}`);
  }
}

// A tiny cache so 2 MB of three.js is not re-read per request; still no HTTP caching.
const fileCache = new Map();
function readFileSyncCached(target) {
  const known = fileCache.get(target);
  if (known && known.at === statSync(target).mtimeMs) return known.body;
  const body = readFileSync(target);
  fileCache.set(target, { at: statSync(target).mtimeMs, body });
  return body;
}

function base64At(handle, offset, length) {
  const entry = handles.get(handle);
  if (!entry) return null;
  if (offset < 0 || offset >= entry.size || length <= 0) return '';
  const want = Math.min(length, MAX_READ, entry.size - offset);
  const buffer = Buffer.alloc(want);
  const got = readSync(entry.fd, buffer, 0, want, offset);
  return buffer.subarray(0, got).toString('base64');
}

let discInfo = null;
function info() {
  if (!discPath) return { path: null, size: 0, sha256: null };
  if (discInfo) return discInfo;
  const size = statSync(discPath).size;
  const hash = createHash('sha256');
  hash.update(readFileSyncCached(discPath));
  discInfo = { path: discPath, size, sha256: hash.digest('hex') };
  return discInfo;
}

const server = createServer((request, response) => {
  const url = new URL(request.url, 'http://127.0.0.1');
  const send = (body, type = 'text/plain; charset=utf-8', status = 200) => {
    response.writeHead(status, { 'content-type': type, 'cache-control': 'no-store' });
    response.end(body);
  };
  const json = (value, status = 200) => send(JSON.stringify(value), 'application/json; charset=utf-8', status);

  try {
    switch (url.pathname) {
      case '/':
        response.writeHead(302, { location: '/pokedex/index.html' }).end();
        return;
      case '/colo/open':
        return json({ handle: noDisc ? 0 : openDisc() });
      case '/colo/size': {
        const entry = handles.get(Number(url.searchParams.get('handle')));
        return json({ size: entry ? entry.size : -1 });
      }
      case '/colo/read': {
        const text = base64At(Number(url.searchParams.get('handle')), Number(url.searchParams.get('offset')), Number(url.searchParams.get('length')));
        if (text === null) return send('bad handle', 'text/plain; charset=utf-8', 400);
        return send(text);
      }
      case '/colo/close':
        discard(Number(url.searchParams.get('handle')));
        return json({ closed: true });
      case '/colo/info':
        return json(info());
      case '/colo/log':
      case '/colo/event': {
        let body = '';
        request.on('data', chunk => { body += chunk; });
        request.on('end', () => {
          console.log(`[page:${url.pathname.slice(6)}] ${body.slice(0, 2000)}`);
          send('', 'text/plain; charset=utf-8', 204);
        });
        return;
      }
      default:
        if (url.pathname.startsWith('/pokedex')) return serveStatic(url.pathname, response);
        return send('not found', 'text/plain; charset=utf-8', 404);
    }
  } catch (error) {
    console.error('serve-pokedex:', error);
    return send(`server error: ${error.message}`, 'text/plain; charset=utf-8', 500);
  }
});

server.listen(port, '127.0.0.1', () => {
  const actual = server.address().port;
  console.log(`POKEDEX_SERVER http://127.0.0.1:${actual}/pokedex/index.html`);
  if (discPath) {
    const described = existsSync(discPath) ? `${statSync(discPath).size} bytes` : 'MISSING';
    console.log(`disc: ${discPath} (${described})`);
  } else {
    console.log('disc: none (openDisc returns 0)');
  }
  console.log(`assets: ${assets}`);
});

for (const signal of ['SIGINT', 'SIGTERM']) {
  process.on(signal, () => {
    for (const handle of [...handles.keys()]) discard(handle);
    server.close(() => process.exit(0));
    setTimeout(() => process.exit(0), 500).unref();
  });
}
