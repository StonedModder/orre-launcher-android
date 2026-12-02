#!/usr/bin/env node
// Headless-Chromium harness for the Pokédex stage.
//
//     node web/test/run.mjs            (or: npm --prefix web run test:harness)
//
// What it proves, end to end, in a real browser:
//
//   1. the built bundle (app/src/main/assets/pokedex/*, the bytes the APK ships) loads with no
//      page errors;
//   2. the page's ColoHost → fs-shim → vendored pokedex.js chain reads a real disc image:
//      pokedexApi.list() comes back with 413 species, names, types, sprites and forms;
//   3. pokedexApi.select(196, "default") parses the HSD model and three.js paints it — the canvas
//      is compared against the same region with the canvas hidden, pixel by pixel;
//   4. a bad disc shows the inline error card and posts an `error` event, with no uncaught
//      exception;
//   5. no disc (handle 0) shows the friendly panel and never calls read.
//
// The bridge here is the same shape as the app's: synchronous calls over HTTP (sync XHR), 256 KiB
// per read, base64 payloads. Everything below that — the shim, the parsers, the renderer — is the
// shipped code.

import { spawn } from 'node:child_process';
import { existsSync, mkdirSync, readFileSync, statSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from 'playwright';
import { buildDisc } from './fixtures/make-disc.mjs';

const here = dirname(fileURLToPath(import.meta.url));
const web = resolve(here, '..');
const repo = resolve(web, '..');
const serverScript = join(repo, 'tools/web/serve-pokedex.mjs');
const assets = join(repo, 'app/src/main/assets/pokedex');
const shots = join(here, 'screenshots');
const work = join(web, '.cache/test-disc');

const DISC = join(work, 'disc.iso');
const GARBAGE = join(work, 'garbage.iso');

const SPECIES_COUNT = 413;      // SPECIES.count in upstream/pokedex.js, and what the fixture holds
const MODEL_NATIONAL = 196;     // Espeon: the fixture gives it pkx_espeon.fsys + a shiny form
const NO_MODEL_NATIONAL = 1;    // Bulbasaur: on this disc, no model row

const results = [];
let checks = 0;
let failures = 0;

function check(ok, label, detail = '') {
  checks++;
  if (!ok) failures++;
  results.push({ ok, label, detail });
  const mark = ok ? 'ok  ' : 'FAIL';
  console.log(`${mark}  ${label}${detail ? `  — ${detail}` : ''}`);
}

function info(label, detail) {
  console.log(`      ${label}${detail ? `: ${detail}` : ''}`);
}

// --- The fixture ------------------------------------------------------------------------------

function makeFixtures() {
  mkdirSync(work, { recursive: true });
  const { image, files } = buildDisc();
  writeFileSync(DISC, image);
  // A "bad disc": right size class, no usable file table (0xFF everywhere). disc.js opens it, then
  // rejects the header, which is the path a player's corrupted/trimmed image takes.
  writeFileSync(GARBAGE, Buffer.alloc(64 * 1024, 0xff));
  info('fixture disc', `${DISC} (${image.length} bytes, ${files.length} files)`);
  info('bad disc', `${GARBAGE} (65536 bytes of 0xFF)`);
}

/** Rebuild the shipped assets when web/host or web/upstream is newer than the bundle. */
async function ensureBuilt() {
  const bundle = join(assets, 'pokedex-stage.js');
  const sources = ['build.mjs', 'host/pokedex-stage.js', 'host/fs-shim.js', 'host/bridge.js', 'host/style.css', 'host/index.html',
    'upstream/pokedex.js', 'upstream/disc.js', 'upstream/fsys.js', 'upstream/gx-texture.js', 'upstream/hsd-model.js', 'upstream/model-rig.js'];
  const newest = Math.max(...sources.map(name => statSync(join(web, name)).mtimeMs));
  if (existsSync(bundle) && statSync(bundle).mtimeMs >= newest) return;
  console.log('… rebuilding app/src/main/assets/pokedex (sources are newer than the bundle)');
  await new Promise((ok, bad) => {
    const child = spawn(process.execPath, [join(web, 'build.mjs')], { cwd: web, stdio: 'inherit' });
    child.on('exit', code => (code === 0 ? ok() : bad(new Error(`build.mjs exited ${code}`))));
  });
}

// --- The servers --------------------------------------------------------------------------------

/** Start tools/web/serve-pokedex.mjs and return { base, stop() }. */
function startServer(extraArgs) {
  return new Promise((ok, bad) => {
    const child = spawn(process.execPath, [serverScript, '--port', '0', ...extraArgs], { cwd: repo, stdio: ['ignore', 'pipe', 'pipe'] });
    let output = '';
    const timer = setTimeout(() => {
      child.kill('SIGKILL');
      bad(new Error(`serve-pokedex did not start:\n${output}`));
    }, 15000);
    child.stdout.on('data', chunk => {
      output += chunk;
      const match = output.match(/POKEDEX_SERVER (\S+)/);
      if (match) {
        clearTimeout(timer);
        ok({
          url: match[1],
          origin: new URL(match[1]).origin,
          stop: () => { child.kill('SIGTERM'); }
        });
      }
    });
    child.stderr.on('data', chunk => { output += chunk; });
    child.on('exit', code => {
      clearTimeout(timer);
      if (!output.includes('POKEDEX_SERVER')) bad(new Error(`serve-pokedex exited ${code}:\n${output}`));
    });
  });
}

// --- The page-side ColoHost, installed before any page script runs -------------------------------

const INIT_SCRIPT = `
(() => {
  const MAX_READ = ${256 * 1024};
  const events = [];
  const logs = [];
  const counters = { reads: 0, bytes: 0, maxRead: 0, opens: 0 };

  const get = path => {
    const request = new XMLHttpRequest();
    request.open('GET', path, false);          // synchronous, like @JavascriptInterface
    request.send(null);
    if (request.status !== 200) throw new Error('ColoHost: HTTP ' + request.status + ' for ' + path);
    return request.responseText;
  };
  const json = path => JSON.parse(get(path));

  window.ColoHost = {
    openDisc() {
      const reply = json('/colo/open');
      counters.opens++;
      return reply.handle | 0;
    },
    size(handle) {
      return json('/colo/size?handle=' + handle).size;
    },
    read(handle, offset, length) {
      const want = Math.min(length, MAX_READ);
      if (length > MAX_READ) throw new Error('ColoHost.read: ' + length + ' > ' + MAX_READ);
      const text = get('/colo/read?handle=' + handle + '&offset=' + offset + '&length=' + want);
      counters.reads++;
      counters.maxRead = Math.max(counters.maxRead, want);
      counters.bytes += Math.floor(text.length * 3 / 4);
      return text;
    },
    close(handle) {
      try { get('/colo/close?handle=' + handle); } catch (_) { /* idempotent */ }
    },
    log(text) {
      logs.push(String(text));
      fetch('/colo/log', { method: 'POST', body: String(text) }).catch(() => {});
    },
    event(jsonText) {
      events.push(jsonText);
      fetch('/colo/event', { method: 'POST', body: String(jsonText) }).catch(() => {});
    }
  };

  window.__coloEvents = events;
  window.__coloLogs = logs;
  window.__coloCounters = counters;
})();
`;

/** Parsed ColoHost.events posted by the page. */
const readEvents = async page => page.evaluate(() => window.__coloEvents.map(text => {
  try { return JSON.parse(text); } catch (_) { return { type: 'unparsed', text }; }
}));

// --- Pixel analysis, done in the browser: decode two PNGs, count what differs -------------------

const DIFF = async ({ a, b }) => {
  const load = async url => { const image = new Image(); image.src = url; await image.decode(); return image; };
  const [first, second] = await Promise.all([load(a), load(b)]);
  const canvas = document.createElement('canvas');
  canvas.width = first.width;
  canvas.height = first.height;
  const context = canvas.getContext('2d', { willReadFrequently: true });
  context.drawImage(first, 0, 0);
  const left = context.getImageData(0, 0, canvas.width, canvas.height).data;
  context.clearRect(0, 0, canvas.width, canvas.height);
  context.drawImage(second, 0, 0);
  const right = context.getImageData(0, 0, canvas.width, canvas.height).data;
  let changed = 0;
  for (let at = 0; at < left.length; at += 4) {
    const delta = Math.abs(left[at] - right[at]) + Math.abs(left[at + 1] - right[at + 1]) + Math.abs(left[at + 2] - right[at + 2]);
    if (delta > 12) changed++;
  }
  return { width: canvas.width, height: canvas.height, total: canvas.width * canvas.height, changed };
};

const diffShots = async (page, withModel, withoutModel) => page.evaluate(DIFF, {
  a: `data:image/png;base64,${withModel.toString('base64')}`,
  b: `data:image/png;base64,${withoutModel.toString('base64')}`
});

// --- One page run ---------------------------------------------------------------------------------

async function openPage(browser, url, { viewport } = {}) {
  const context = await browser.newContext({ viewport: viewport || { width: 1000, height: 860 }, deviceScaleFactor: 2 });
  await context.addInitScript(INIT_SCRIPT);
  const page = await context.newPage();
  const pageErrors = [];
  const consoleErrors = [];
  page.on('pageerror', error => pageErrors.push(String(error && error.message ? error.message : error)));
  page.on('console', message => { if (message.type() === 'error') consoleErrors.push(message.text()); });
  await page.goto(url, { waitUntil: 'domcontentloaded' });
  return { context, page, pageErrors, consoleErrors };
}

const status = page => page.evaluate(() => (window.pokedexApi ? window.pokedexApi.status() : null));

// --- Main -----------------------------------------------------------------------------------------

async function main() {
  mkdirSync(shots, { recursive: true });
  makeFixtures();
  await ensureBuilt();

  const good = await startServer(['--disc', DISC]);
  const bad = await startServer(['--disc', GARBAGE]);
  const none = await startServer(['--no-disc']);
  const servers = [good, bad, none];

  const browser = await chromium.launch({ args: ['--use-gl=angle', '--use-angle=swiftshader', '--enable-unsafe-swiftshader'] });
  const started = Date.now();

  try {
    // ---- 1. the disc, the list and the model ------------------------------------------------
    {
      const url = `${good.url}?national=${MODEL_NATIONAL}&form=default`;
      const { context, page, pageErrors } = await openPage(browser, url);

      await page.waitForFunction(() => window.pokedexApi && (window.pokedexApi.status().species > 0 || window.pokedexApi.status().phase === 'error'), { timeout: 120000 });
      const events = await readEvents(page);
      check(events.some(event => event.type === 'ready'), 'page posts a "ready" event', JSON.stringify(events.find(event => event.type === 'ready') || null));

      const list = await page.evaluate(() => {
        const species = window.pokedexApi.list();
        const espeon = species.find(entry => entry.national === 196);
        return {
          length: species.length,
          first: species[0] && { national: species[0].national, name: species[0].name, types: species[0].types },
          espeon: espeon && { name: espeon.name, forms: espeon.forms.map(form => form.id), status: espeon.status.kind, sprite: Boolean(espeon.sprite) },
          shapes: species.filter(entry => entry.forms.length).map(entry => entry.national)
        };
      });
      check(list.length === SPECIES_COUNT, `species list is ${SPECIES_COUNT} long`, `got ${list.length}`);
      check(list.first && list.first.national === 1 && list.first.name === 'Bulbasaur', 'first row is #1 Bulbasaur with a decoded name', JSON.stringify(list.first));
      check(list.espeon && list.espeon.forms.length === 2 && list.espeon.forms[1] === 'rare_espeon', 'Espeon has its own model and a shiny form', JSON.stringify(list.espeon));
      check(list.espeon && list.espeon.sprite === true, 'sprites decoded to PNG data URLs (gx-texture + zlib.crc32/deflateSync)');
      check(list.shapes.includes(196) && list.shapes.includes(197), 'two species have models on this disc', JSON.stringify(list.shapes));

      // The model the URL asked for is what got rendered.
      await page.waitForFunction(() => window.pokedexApi.status().frames > 2 && document.querySelector('#stage').classList.contains('ready'), { timeout: 60000 });
      const shown = await status(page);
      check(shown.national === MODEL_NATIONAL, `stage shows #${MODEL_NATIONAL}`, `national ${shown.national}`);
      check(shown.form === 'espeon', '"default" resolved to the disc\'s own model id', `form ${shown.form}`);
      check(shown.frames > 2, 'the renderer drew frames', `${shown.frames} frames`);
      check(!shown.error, 'no error on the happy path', String(shown.error || ''));

      // ---- what the app is told: a model read has to end, not just start ---------------------
      // The host draws an opaque reading panel (and a spinner) while the page is on `progress`.
      // A finished model that leaves `progress` as the last event renders under that panel for the
      // rest of the session, which is exactly how the on-device stage hung while this harness was
      // green: it only ever asserted on page state, never on the events the app acts on.
      const afterModel = await readEvents(page);
      const settles = afterModel.filter(event => event.type === 'ready' && event.national === MODEL_NATIONAL);
      const lastEvent = afterModel[afterModel.length - 1];
      check(settles.length > 0, 'the stage posts a terminal event for the model it drew', JSON.stringify(settles[0] || null));
      check(settles.length > 0 && settles[0].form === 'espeon', 'the terminal event names the model that was drawn', JSON.stringify(settles[0] || null));
      check(lastEvent && lastEvent.type !== 'progress', 'no model load is left waiting on progress alone', JSON.stringify(lastEvent || null));
      const modelProgress = afterModel.filter(event => event.type === 'progress' && event.stage === 'model');
      check(modelProgress.length > 0 && modelProgress[0].national === MODEL_NATIONAL,
        'a model read announces itself so the host can time it', JSON.stringify(modelProgress[0] || null));

      await page.waitForTimeout(400);   // the canvas fades in over 0.18s; capture the settled frame

      // ---- the canvas really has the model on it ----
      const wrap = await page.evaluate(() => {
        const box = document.querySelector('.pokedex-stage-wrap').getBoundingClientRect();
        return { x: Math.round(box.x), y: Math.round(box.y), width: Math.round(box.width), height: Math.round(box.height) };
      });
      const withModel = await page.screenshot({ clip: wrap });
      writeFileSync(join(shots, 'pokedex-stage-espeon.png'), withModel);
      await page.evaluate(() => { document.querySelector('#stage').style.visibility = 'hidden'; });
      await page.waitForTimeout(120);
      const background = await page.screenshot({ clip: wrap });
      await page.evaluate(() => { document.querySelector('#stage').style.visibility = ''; });
      const diff = await diffShots(page, withModel, background);
      const fraction = diff.changed / diff.total;
      check(diff.changed > diff.total * 0.005, 'the canvas has model pixels', `${diff.changed}/${diff.total} changed (${(fraction * 100).toFixed(2)}%) in a ${diff.width}x${diff.height} capture`);

      const full = await page.screenshot();
      writeFileSync(join(shots, 'pokedex-stage-espeon-full.png'), full);

      // ---- the bridge was used the way the contract says ----
      const counters = await page.evaluate(() => ({ ...window.__coloCounters, events: window.__coloEvents.length }));
      check(counters.reads > 10, 'reads went through ColoHost', `${counters.reads} reads, ${counters.bytes} bytes, ${counters.opens} opens`);
      check(counters.maxRead <= 256 * 1024, 'no read exceeded MAX_READ', `largest ${counters.maxRead} bytes`);

      // ---- one model failure must not take the page down ----
      await page.evaluate(() => window.pokedexApi.select(1, 'default'));
      await page.waitForFunction(() => window.pokedexApi.status().national === 1, { timeout: 20000 });
      const noModel = await status(page);
      check(noModel.phase !== 'error', 'a species without a model is a message, not an error', `${noModel.phase}`);
      const noModelText = await page.evaluate(() => document.querySelector('#pokedex-status-text').textContent);
      check(/no model/i.test(noModelText), 'it says the species has no model', JSON.stringify(noModelText));
      const noModelEvents = await readEvents(page);
      const noModelSettle = noModelEvents[noModelEvents.length - 1];
      check(noModelSettle && noModelSettle.type === 'ready' && noModelSettle.national === 1,
        'a species without a model is a settled answer for the host too', JSON.stringify(noModelSettle || null));
      writeFileSync(join(shots, 'pokedex-stage-no-model.png'), await page.screenshot());

      // ---- back to a model, then a form switch, then the bounded cache ----
      await page.evaluate(() => window.pokedexApi.select(196, 'rare_espeon'));
      await page.waitForFunction(() => window.pokedexApi.status().form === 'rare_espeon' && document.querySelector('#stage').classList.contains('ready'), { timeout: 60000 });
      await page.evaluate(() => window.pokedexApi.select(197, 'default'));
      await page.waitForFunction(() => window.pokedexApi.status().form === 'umbreon' && document.querySelector('#stage').classList.contains('ready'), { timeout: 60000 });
      await page.waitForTimeout(400);
      const umbreon = await page.screenshot({ clip: wrap });
      writeFileSync(join(shots, 'pokedex-stage-umbreon.png'), umbreon);
      await page.evaluate(() => window.pokedexApi.select(196, 'espeon'));
      await page.waitForFunction(() => window.pokedexApi.status().form === 'espeon', { timeout: 60000 });
      const cached = await status(page);
      check(cached.models <= 4, 'the parsed-model cache stays bounded', `${cached.models} entries`);
      check(cached.national === 196 && !cached.error, 'switching back to a cached model works', JSON.stringify(cached));

      check(pageErrors.length === 0, 'no uncaught page errors', pageErrors.join(' | '));
      await context.close();
    }

    // ---- 2. a bad disc ------------------------------------------------------------------------
    {
      const { context, page, pageErrors } = await openPage(browser, bad.url);
      await page.waitForFunction(() => window.pokedexApi && window.pokedexApi.status().phase === 'error', { timeout: 60000 });
      const state = await status(page);
      const panel = await page.evaluate(() => {
        const status = document.querySelector('#pokedex-status');
        return { hidden: status.hidden, error: status.classList.contains('error'), text: document.querySelector('#pokedex-status-text').textContent };
      });
      const events = await readEvents(page);
      check(state.phase === 'error', 'a bad disc ends in the error state', String(state.error));
      check(!panel.hidden && panel.error && panel.text.length > 10, 'the error panel is visible', JSON.stringify(panel.text));
      check(events.some(event => event.type === 'error'), 'the page posted an "error" event to ColoHost');
      check(pageErrors.length === 0, 'a bad disc throws nothing uncaught', pageErrors.join(' | '));
      writeFileSync(join(shots, 'pokedex-stage-error-bad-disc.png'), await page.screenshot());
      await context.close();
    }

    // ---- 3. no disc at all -------------------------------------------------------------------
    {
      const { context, page, pageErrors } = await openPage(browser, none.url);
      await page.waitForFunction(() => window.pokedexApi && window.pokedexApi.status().phase === 'error', { timeout: 30000 });
      const panel = await page.evaluate(() => ({
        text: document.querySelector('#pokedex-status-text').textContent,
        reads: window.__coloCounters.reads
      }));
      check(/disc/i.test(panel.text), 'no disc shows a friendly panel', JSON.stringify(panel.text));
      check(panel.reads === 0, 'the page does not read anything without a disc', `${panel.reads} reads`);
      check(pageErrors.length === 0, 'no uncaught page errors without a disc', pageErrors.join(' | '));
      writeFileSync(join(shots, 'pokedex-stage-no-disc.png'), await page.screenshot());
      await context.close();
    }

    // ---- 4. a narrow panel (the second display, a phone in portrait) ---------------------------
    {
      const { context, page, pageErrors } = await openPage(browser, `${good.url}?national=196&form=default`, { viewport: { width: 420, height: 720 } });
      await page.waitForFunction(() => window.pokedexApi && document.querySelector('#stage').classList.contains('ready'), { timeout: 120000 });
      await page.waitForTimeout(400);   // the canvas fades in over 0.18s; capture the settled frame
      writeFileSync(join(shots, 'pokedex-stage-espeon-narrow.png'), await page.screenshot());
      check(pageErrors.length === 0, 'the narrow layout renders without errors', pageErrors.join(' | '));
      await context.close();
    }
  } finally {
    await browser.close();
    for (const server of servers) server.stop();
  }

  const seconds = ((Date.now() - started) / 1000).toFixed(1);
  console.log('');
  console.log(`screenshots: ${shots}`);
  console.log(`${failures ? 'FAIL' : 'PASS'}  ${checks - failures}/${checks} checks in ${seconds}s`);
  if (failures) {
    for (const result of results.filter(item => !item.ok)) console.log(`  FAILED: ${result.label} ${result.detail}`);
    process.exit(1);
  }
}

await main();
