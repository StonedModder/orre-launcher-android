// The Pokédex stage: the page half of the embedded 3D Pokédex.
//
// It owns three things and delegates everything else:
//   * reading the disc — by calling the vendored pokedex.js, which reads through fs-shim.js and
//     the app's ColoHost bridge (never a fetch, never localStorage);
//   * drawing — three.js + the vendored model-rig.js, into <canvas id="stage">;
//   * talking to Kotlin — window.pokedexApi.select(national, form), plus ready/progress/error
//     events. Selection comes *in* as a query parameter or an evaluateJavascript call, and a pick
//     made in the page (an evolution link, a form) goes back out as a "select" event so the
//     Compose list can follow along.
//
// A failure on one model must not take the page down: the stage shows an inline card with the
// reason and stays usable, because the disc is the player's and some of its models are odd.

import * as THREE from '../node_modules/three/build/three.module.js';
import { createRig, placeTexture } from '../upstream/model-rig.js';
import pokedex from '../upstream/pokedex.js';
import { DISC_PATH, hostAvailable, openDisc, post, log } from './bridge.js';

const $ = id => document.getElementById(id);

const FOV = 30;
const VIEW = { yaw: -0.45, pitch: 0.12 };
// Clips this short are held poses the game blends into, not motions to watch (upstream's rule).
const SHORTEST_MOTION = 20;
// How many parsed models to keep. Each is a few hundred kilobytes of typed arrays; the player
// walks the list in order, so a handful is plenty and an unbounded map is a leak.
const MODEL_CACHE_LIMIT = 4;
// How long one model may stay "Reading …" before the stage calls it stuck.
//
// The read and the parse are one synchronous block, so this timer cannot interrupt them: it fires
// only if the page yields while still marked busy, which is the endless spinner this page used to
// show. The host arms the same ceiling from its side (PokedexController.MODEL_TIMEOUT_MS) because a
// page wedged in a busy loop cannot run a timer at all. Both exist for the same reason: a model
// that never arrives must end in a message, never in a spinner nobody can get out of.
const MODEL_TIMEOUT_MS = 5000;
// Some drivers give out under a steady load: the model moves for this long after the player last
// did something, then holds still until they come back to it.
const IDLE_MS = 15000;

const WRAP = [THREE.ClampToEdgeWrapping, THREE.RepeatWrapping, THREE.MirroredRepeatWrapping];
const STATS = ['HP', 'Attack', 'Defense', 'Sp. Atk', 'Sp. Def', 'Speed'];
const MAX_STAT = 255;

const state = {
  dex: null,
  species: [],
  byNational: new Map(),
  selected: null,
  form: null,
  request: 0,
  viewer: null,
  phase: 'idle',      // idle | busy | error | ok
  frames: 0,
  error: null
};

/** Parsed models, most recently used last: the bounded cache. */
const models = new Map();

const message = error => String(error && error.message ? error.message : error);

// --- Status panel ------------------------------------------------------------------------------

function setStatus(text, { busy = false, error = false, context = null } = {}) {
  const panel = $('pokedex-status');
  $('pokedex-status-text').textContent = text || '';
  panel.classList.toggle('loading', Boolean(busy));
  panel.classList.toggle('error', Boolean(error));
  panel.hidden = !text;
  state.phase = error ? 'error' : busy ? 'busy' : text ? 'idle' : 'ok';
  state.error = error ? text : null;
  if (error) post({ type: 'error', message: text });
  // `context` rides on the progress event: the host needs to know that *this* progress is a model
  // read (and which one) to arm its watchdog, and it must not have to parse the sentence.
  else if (busy) post({ type: 'progress', detail: text, ...(context || {}) });
  if (busy || error) log(text);
}

/**
 * The event that ends a model load.
 *
 * BRIDGE.md's three events have no "shown" verb, so a stage that has finished — with a model on
 * the canvas, or with "this species has no model" — reports `ready` again: the state the host
 * clears its reading panel on. The selection rides along so the host can tell a settle for the
 * model it asked for apart from one for another, and so logcat says which model was drawn.
 *
 * Leaving this out is not cosmetic: `progress` means "still loading", the host keeps its panel
 * over the WebView while it is up, and the page ends up rendering a model nobody can see.
 */
function settled(national, form) {
  post({ type: 'ready', national, form: form || 'default' });
}

function fail(error) {
  const text = message(error);
  setStatus(text, { error: true });
  $('stage').classList.remove('ready');
}

// --- The 3D view -------------------------------------------------------------------------------

function createViewer(canvas) {
  const renderer = new THREE.WebGLRenderer({ canvas, antialias: true, alpha: true });
  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
  renderer.outputColorSpace = THREE.SRGBColorSpace;
  renderer.setClearColor(0x000000, 0);
  const scene = new THREE.Scene(), camera = new THREE.PerspectiveCamera(FOV, 1, 0.1, 1000), turntable = new THREE.Group();
  scene.add(new THREE.HemisphereLight(0xffffff, 0x8f9fb0, 1.7), turntable);
  const sun = new THREE.DirectionalLight(0xffffff, 1.9);
  sun.position.set(-0.6, 1.4, 1.6);
  scene.add(sun);

  const view = { ...VIEW, distance: 10, min: 4, max: 30, home: 10 };
  let shown = null, disposed = false, dragging = false, lastPointer = null;
  const pointers = new Map();

  const turn = (yaw, pitch) => {
    view.yaw += yaw;
    view.pitch = Math.max(-0.7, Math.min(1.1, view.pitch + pitch));
  };

  function place() {
    turntable.rotation.y = view.yaw;
    camera.position.set(0, Math.sin(view.pitch) * view.distance, Math.cos(view.pitch) * view.distance);
    camera.lookAt(0, 0, 0);
  }

  function showFrame(index) {
    if (!shown || !shown.clip) return;
    const { rig, clip, jointCount, materials } = shown, at = index * jointCount * 9;
    rig.pose(clip.values.subarray(at, at + jointCount * 9));
    for (const { material, values } of clip.materials) {
      const { map, source } = materials[material];
      if (map) placeTexture(map, source, values[index * 4], values[index * 4 + 1], values[index * 4 + 2], values[index * 4 + 3]);
    }
  }

  function clearModel() {
    if (!shown) return;
    for (const { mesh, geometry } of shown.rig.meshes) {
      turntable.remove(mesh);
      geometry.dispose();
      mesh.material.dispose();
    }
    for (const { map } of shown.materials) map?.dispose();
    for (const texture of shown.textures) texture.dispose();
    shown = null;
  }

  function setModel(data, clip) {
    clearModel();
    const textures = data.textures.map(source => {
      const texture = new THREE.DataTexture(source.rgba, source.width, source.height, THREE.RGBAFormat);
      texture.colorSpace = THREE.SRGBColorSpace;
      texture.wrapS = WRAP[source.wrapS] || THREE.ClampToEdgeWrapping;
      texture.wrapT = WRAP[source.wrapT] || THREE.ClampToEdgeWrapping;
      texture.magFilter = THREE.LinearFilter;
      texture.minFilter = THREE.LinearMipmapLinearFilter;
      texture.generateMipmaps = true;
      texture.needsUpdate = true;
      return texture;
    });
    // Each material slides its texture on its own, so each has its own view of it.
    const materials = data.materials.map(source => {
      const map = source.texture >= 0 ? textures[source.texture].clone() : null;
      if (map) {
        map.needsUpdate = true;
        placeTexture(map, source, source.translate[0], source.translate[1], source.scale[0], source.scale[1]);
      }
      return { source, map, color: new THREE.Color().setRGB(...(map && !source.tint ? [1, 1, 1] : source.diffuse), THREE.SRGBColorSpace) };
    });
    const makeMesh = shape => {
      const geometry = new THREE.BufferGeometry(), { source, map, color } = materials[shape.material];
      geometry.setAttribute('position', new THREE.BufferAttribute(new Float32Array(shape.position.length), 3).setUsage(THREE.DynamicDrawUsage));
      geometry.setAttribute('normal', new THREE.BufferAttribute(new Float32Array(shape.normal.length), 3).setUsage(THREE.DynamicDrawUsage));
      geometry.setAttribute('uv', new THREE.BufferAttribute(shape.uv, 2));
      if (shape.color) geometry.setAttribute('color', new THREE.BufferAttribute(shape.color, 4));
      geometry.setIndex(new THREE.BufferAttribute(shape.index, 1));
      const mesh = new THREE.Mesh(geometry, new THREE.MeshLambertMaterial({
        map, color, vertexColors: Boolean(shape.color), opacity: source.alpha,
        transparent: source.translucent, depthWrite: !source.translucent, alphaTest: source.translucent ? 0 : 0.4,
        side: shape.doubleSided ? THREE.DoubleSide : THREE.FrontSide
      }));
      mesh.frustumCulled = false;
      turntable.add(mesh);
      return { shape, mesh, geometry };
    };
    const rig = createRig(data, makeMesh);
    shown = { rig, clip, jointCount: data.joints.length, materials, textures };
    if (clip) showFrame(0);
    else rig.pose();

    // Framed from its first pose, so the whole Pokémon is in view at any turn.
    const box = new THREE.Box3();
    for (const { geometry } of rig.meshes) { geometry.computeBoundingBox(); box.union(geometry.boundingBox); }
    const center = box.getCenter(new THREE.Vector3()), size = box.getSize(new THREE.Vector3()), radius = Math.max(size.x, size.y, size.z) / 2;
    for (const { mesh } of rig.meshes) mesh.position.copy(center).negate();
    const half = THREE.MathUtils.degToRad(FOV / 2);
    view.home = view.distance = radius / Math.tan(Math.min(half, Math.atan(Math.tan(half) * camera.aspect))) * 1.3;
    view.min = view.home * 0.35;
    view.max = view.home * 2.2;
    camera.near = view.home / 50;
    camera.far = view.home * 12;
    camera.updateProjectionMatrix();
    frame = 0;
    wake();
    redraw();
  }

  function setClip(clip) {
    if (!shown) return;
    shown.clip = clip;
    frame = 0;
    wake();
    redraw();
  }

  // --- input: drag to turn, wheel and pinch to zoom, double-tap to reset ---------------------
  const measure = () => {
    const [a, b] = [...pointers.values()];
    return Math.hypot(a.x - b.x, a.y - b.y) || 1;
  };

  canvas.addEventListener('pointerdown', event => {
    pointers.set(event.pointerId, { x: event.clientX, y: event.clientY });
    canvas.setPointerCapture(event.pointerId);
    dragging = true;
    lastPointer = { x: event.clientX, y: event.clientY };
  });
  canvas.addEventListener('pointermove', event => {
    if (!pointers.has(event.pointerId)) return;
    const before = pointers.size === 2 ? measure() : 0;
    pointers.set(event.pointerId, { x: event.clientX, y: event.clientY });
    if (pointers.size >= 2) {
      // Pinch: the distance between two fingers is the zoom.
      const scale = before / measure();
      view.distance = Math.max(view.min, Math.min(view.max, view.distance * scale));
      return;
    }
    if (!dragging || !lastPointer) return;
    turn((event.clientX - lastPointer.x) * 0.01, (event.clientY - lastPointer.y) * 0.006);
    lastPointer = { x: event.clientX, y: event.clientY };
  });
  const release = event => {
    pointers.delete(event.pointerId);
    if (pointers.size < 2) lastPointer = pointers.size ? [...pointers.values()][0] : null;
    if (!pointers.size) dragging = false;
  };
  canvas.addEventListener('pointerup', release);
  canvas.addEventListener('pointercancel', release);
  canvas.addEventListener('wheel', event => {
    event.preventDefault();
    view.distance = Math.max(view.min, Math.min(view.max, view.distance * Math.exp(event.deltaY * 0.001)));
  }, { passive: false });
  canvas.addEventListener('keydown', event => {
    const step = { ArrowLeft: [-0.2, 0], ArrowRight: [0.2, 0], ArrowUp: [0, -0.1], ArrowDown: [0, 0.1] }[event.key];
    if (!step) return;
    event.preventDefault();
    turn(...step);
  });
  canvas.addEventListener('dblclick', () => Object.assign(view, VIEW, { distance: view.home }));

  function resize() {
    const { clientWidth: width, clientHeight: height } = canvas.parentElement;
    if (!width || !height) return;
    renderer.setSize(width, height, false);
    camera.aspect = width / height;
    camera.updateProjectionMatrix();
    redraw();  // a new size clears the canvas, even while the model holds still
  }
  const observer = new ResizeObserver(resize);
  observer.observe(canvas.parentElement);

  let running = false, started = 0, frame = 0, lastDraw = -Infinity, lastActive = performance.now(), background = document.hidden, redrawQueued = false;
  const listening = new AbortController();
  const rate = () => (shown && shown.clip ? shown.clip.fps : 30);
  const draw = now => {
    const clip = shown && shown.clip;
    if (clip) {
      frame = Math.floor(((now - started) / 1000 * clip.fps) % clip.frames + clip.frames) % clip.frames;
      showFrame(frame);
    }
    place();
    renderer.render(scene, camera);
    lastDraw = now;
    state.frames++;
  };
  function tick(now) {
    if (!running) return;
    if (background || now - lastActive > IDLE_MS) { running = false; return; }
    if (dragging || now - lastDraw >= 1000 / rate() - 2) draw(now);
    requestAnimationFrame(tick);
  }
  function wake() {
    lastActive = performance.now();
    if (running || background || disposed) return;
    running = true;
    started = performance.now() - frame / rate() * 1000;
    requestAnimationFrame(tick);
  }
  // One frame for a change made while the model holds still.
  function redraw() {
    wake();
    if (running || redrawQueued || disposed) return;
    redrawQueued = true;
    requestAnimationFrame(now => {
      redrawQueued = false;
      if (!disposed) { started = now - frame / rate() * 1000; draw(now); }
    });
  }
  for (const type of ['pointerdown', 'pointermove', 'wheel', 'keydown', 'dblclick']) canvas.addEventListener(type, wake, { passive: true });
  window.addEventListener('blur', () => { background = true; }, { signal: listening.signal });
  window.addEventListener('focus', () => { background = false; wake(); }, { signal: listening.signal });
  document.addEventListener('visibilitychange', () => { background = document.hidden; wake(); }, { signal: listening.signal });
  resize();

  return {
    setModel, setClip,
    // Frees every GPU resource and the WebGL context itself.
    dispose() {
      disposed = true;
      running = false;
      listening.abort();
      observer.disconnect();
      clearModel();
      renderer.dispose();
      renderer.forceContextLoss();
    }
  };
}

/** The viewer, created on first use: a WebGL context we never make until a model needs one. */
function viewer() {
  if (state.viewer) return state.viewer;
  try {
    state.viewer = createViewer($('stage'));
  } catch (error) {
    throw new Error(`The 3D view could not start (${message(error)}).`);
  }
  return state.viewer;
}

// --- Model loading (bounded cache) ---------------------------------------------------------------

// The motion a model opens on: its first real one. Its first pose is also how it stands, since
// some models' joints only make sense animated.
const openingMotion = animations => {
  const index = animations.findIndex(frames => frames >= SHORTEST_MOTION);
  return index >= 0 ? index : animations.length ? 0 : -1;
};

function loadModel(national, form) {
  const key = `${national}:${form}`;
  if (models.has(key)) {
    const hit = models.get(key);
    models.delete(key);
    models.set(key, hit);
    return hit;
  }
  const data = state.dex.model(DISC_PATH, national, form);
  const motion = openingMotion(data.animations);
  let clip = null;
  if (motion >= 0) {
    try { clip = state.dex.clip(DISC_PATH, national, form, motion); }
    catch (error) { log(`Pokedex: no motion for #${national} ${form} (${message(error)}); showing the rest pose.`); }
  }
  const entry = { data, clip, motion };
  models.set(key, entry);
  while (models.size > MODEL_CACHE_LIMIT) models.delete(models.keys().next().value);
  return entry;
}

// --- The information card ------------------------------------------------------------------------

const number = national => `#${String(national).padStart(3, '0')}`;

function renderInfo(entry) {
  $('pokedex-info').hidden = false;
  $('pokedex-number').textContent = number(entry.national);
  $('pokedex-name').textContent = entry.name;
  $('pokedex-types').replaceChildren(...entry.types.map(type => {
    const pill = document.createElement('span');
    pill.className = 'pokedex-type';
    pill.dataset.type = String(type).toLowerCase();
    pill.textContent = type;
    return pill;
  }));
  const availability = $('pokedex-availability');
  availability.dataset.kind = entry.status.kind;
  availability.classList.toggle('locked', entry.status.locked);
  $('pokedex-availability-label').textContent = entry.status.label;
  $('pokedex-availability-note').textContent = entry.status.note || '';

  $('pokedex-stats').replaceChildren(...entry.stats.flatMap((value, index) => {
    const label = document.createElement('dt'), row = document.createElement('dd'), bar = document.createElement('i'), text = document.createElement('span');
    label.textContent = STATS[index];
    text.textContent = value;
    bar.style.setProperty('--stat', `${Math.round(value / MAX_STAT * 100)}%`);
    row.append(text, bar);
    return [label, row];
  }));
  $('pokedex-height').textContent = entry.height;
  $('pokedex-weight').textContent = entry.weight;
  $('pokedex-abilities').textContent = entry.abilities.join(', ') || '—';

  const next = entry.evolutions.map(national => state.byNational.get(national)).filter(Boolean);
  $('pokedex-evolves-label').hidden = $('pokedex-evolves').hidden = !next.length;
  $('pokedex-evolves').replaceChildren(...next.map(target => {
    const link = document.createElement('button');
    link.type = 'button';
    link.className = 'pokedex-evolution';
    link.textContent = target.name;
    link.addEventListener('click', () => select(target.national, 'default', { fromUser: true }));
    return link;
  }));
}

function renderForms(entry, chosen) {
  const field = $('pokedex-form-field'), select = $('pokedex-form');
  field.hidden = entry.forms.length < 2;
  select.replaceChildren(...entry.forms.map(form => new Option(form.label, form.id)));
  if (chosen) select.value = chosen;
  select.onchange = () => onFormChange(select.value);
}

// Rebinding target for the "Look" selector: set by select(), so the handler always acts on the
// entry that is showing rather than on whichever one the closure was built with.
let onFormChange = () => {};

// --- Selection -----------------------------------------------------------------------------------

/** `form` of "default" (or empty) means the entry's own model; anything else must exist. */
function resolveForm(entry, form) {
  if (!entry.forms.length) return null;
  if (!form || form === 'default') return entry.forms[0].id;
  const match = entry.forms.find(item => item.id === form);
  if (!match) throw new Error(`${entry.name} has no "${form}" model on this disc.`);
  return match.id;
}

/**
 * Show one Pokémon. Safe to call with any national number and form: a bad pair, a missing model
 * or an unreadable file shows the inline card and leaves the rest of the page alone.
 */
function select(national, form, { fromUser = false } = {}) {
  const mine = ++state.request;
  try {
    const entry = state.byNational.get(Number(national));
    if (!entry) throw new Error(`This disc has no Pokémon #${national}.`);
    const resolved = resolveForm(entry, form);
    state.selected = entry;
    state.form = resolved;
    renderInfo(entry);
    renderForms(entry, resolved);
    onFormChange = value => select(entry.national, value, { fromUser: true });
    if (fromUser) post({ type: 'select', national: entry.national, form: resolved || 'default' });

    if (!resolved) {
      setStatus(`${entry.name} has no model on this disc.`);
      $('stage').classList.remove('ready');
      // Settled, not loading: the page has an answer, so the host must stop showing the spinner.
      settled(entry.national);
      return;
    }

    setStatus(`Reading ${entry.name} from your disc…`, {
      busy: true,
      // Marked as a model read so the host can time it (and name it in its watchdog message).
      context: { stage: 'model', national: entry.national, form: resolved }
    });
    $('stage').classList.remove('ready');
    // Yield one frame so the line above paints before the (synchronous) read and parse.
    requestAnimationFrame(() => {
      if (mine !== state.request) return;
      const started = performance.now();
      // Armed before the read, cleared on every exit below. See MODEL_TIMEOUT_MS.
      const guard = setTimeout(() => {
        if (mine !== state.request || state.phase !== 'busy') return;
        fail(new Error(`Reading ${entry.name} took longer than ${MODEL_TIMEOUT_MS / 1000} seconds. The stage stopped waiting; pick another Pokémon.`));
      }, MODEL_TIMEOUT_MS);
      try {
        const { data, clip } = loadModel(entry.national, resolved);
        if (mine !== state.request) { clearTimeout(guard); return; }
        viewer().setModel(data, clip);
        clearTimeout(guard);
        const elapsed = Math.round(performance.now() - started);
        log(`Pokedex: showed #${entry.national} (${resolved}) in ${elapsed} ms: ${data.shapes.length} shapes, ${data.joints.length} joints, ${data.materials.length} materials.`);
        setStatus('');
        // The model is on the canvas: say so before the fade-in frame, so a page that is not
        // visible does not leave the host waiting on a requestAnimationFrame that never runs.
        settled(entry.national, resolved);
        requestAnimationFrame(() => {
          if (mine !== state.request) return;
          $('stage').classList.add('ready');
        });
      } catch (error) {
        clearTimeout(guard);
        if (mine === state.request) fail(error);
      }
    });
  } catch (error) {
    if (mine === state.request) fail(error);
  }
}

// --- Boot ----------------------------------------------------------------------------------------

function readQuery() {
  const params = new URLSearchParams(window.location.search);
  const national = Number(params.get('national'));
  const form = params.get('form') || 'default';
  return { national: Number.isFinite(national) && national > 0 ? national : 0, form };
}

function firstWithModel() {
  const found = state.species.find(entry => entry.forms.length);
  return found ? found.national : state.species[0]?.national || 0;
}

function boot() {
  window.pokedexApi = {
    /** Kotlin's entry point. */
    select: (national, form) => select(national, form === undefined ? 'default' : form),
    /** Every species on the disc, as pokedex.js returns it. */
    list: () => state.species,
    /** One species record, or null. */
    info: national => state.byNational.get(Number(national)) || null,
    /** Diagnostics for the harness and the app's log, not part of the bridge contract. */
    status: () => ({
      phase: state.phase,
      error: state.error,
      species: state.species.length,
      national: state.selected ? state.selected.national : 0,
      form: state.form,
      frames: state.frames,
      models: models.size
    })
  };

  if (!hostAvailable()) {
    fail(new Error('The Pokédex stage has to run inside the app: the ColoHost bridge is missing.'));
    return;
  }

  // BRIDGE.md step 1: ask the app for the disc first, and stop with a friendly panel when the
  // answer is "none" — the page must never look broken because nothing is chosen yet.
  let probe = null;
  try {
    probe = openDisc();
  } catch (error) {
    fail(error);
    return;
  }
  if (!probe) {
    fail(new Error('No disc image is chosen yet. Pick one on the Play screen, then come back to the Pokédex.'));
    return;
  }
  probe.close();

  const query = readQuery();
  setStatus('Reading your disc…', { busy: true });
  // Paint the line above before the first (synchronous) disc read.
  requestAnimationFrame(() => {
    try {
      state.dex = pokedex.create();
      state.species = state.dex.list(DISC_PATH);
      state.byNational = new Map(state.species.map(entry => [entry.national, entry]));
      $('pokedex-summary').textContent = `${state.species.length} Pokémon on this disc.`;
      setStatus('');
      post({ type: 'ready' });
      // The Compose side draws its own searchable list, so it needs the species table without the
      // sprites (each is a base64 PNG, and 413 of them would be megabytes over the bridge).
      post({
        type: 'list',
        entries: state.species.map(entry => ({
          national: entry.national,
          name: entry.name,
          types: entry.types,
          status: entry.status ? entry.status.kind : null
        }))
      });
      log(`Pokedex: ${state.species.length} Pokémon read from the disc.`);
      const initial = query.national || firstWithModel();
      if (initial) select(initial, query.form);
    } catch (error) {
      fail(error);
    }
  });
}

boot();
