// The typed wrapper around the object the app injects as `window.ColoHost`.
//
// The contract is docs/BRIDGE.md: openDisc / size / read / close / log / event, all synchronous,
// with `read` returning base64 of at most 256 KiB per call. Everything else in web/host sits on
// this file, so there is exactly one place that knows the bridge is a Java object rather than a
// fetch or a mock.

import { Buffer } from 'buffer';

/** Bytes per ColoHost.read call; DiscBridge.MAX_READ on the Kotlin side. */
export const MAX_READ = 256 * 1024;

/**
 * The only path the page may open. The stage needs no other file: the disc is the whole input.
 * BRIDGE.md fixes this sentinel, and fs-shim.js refuses anything else.
 */
export const DISC_PATH = '/disc/GC6E01.iso';

const REQUIRED = ['openDisc', 'size', 'read', 'close', 'log', 'event'];

let cached = null;

/** The injected object, validated once. Throws a page-facing message when it is absent. */
export function host() {
  if (cached) return cached;
  const candidate = globalThis.ColoHost;
  if (!candidate) {
    throw new Error('This page has to run inside the app: the ColoHost bridge is missing.');
  }
  const missing = REQUIRED.filter(name => typeof candidate[name] !== 'function');
  if (missing.length) {
    throw new Error(`The app bridge is incomplete: ColoHost.${missing.join(', ')} missing.`);
  }
  cached = candidate;
  return cached;
}

/** True when the bridge is present at all, without throwing. */
export function hostAvailable() {
  try { host(); return true; } catch (_) { return false; }
}

/** Forward a line to the app's log (level INFO). Never throws: logging must not break the page. */
export function log(text) {
  try { host().log(String(text)); } catch (_) { /* the bridge is gone; console still has it */ }
  if (globalThis.console) console.log('[pokedex]', text);
}

/**
 * Post one event to the app: `{type:'ready'}`, `{type:'progress',detail}`,
 * `{type:'error',message}`, or the extra `{type:'select',national,form}` the Compose list uses to
 * follow the user's pick. Serialisation failures are swallowed (an event is a nicety, not state).
 */
export function post(event) {
  try {
    host().event(JSON.stringify(event));
  } catch (error) {
    if (globalThis.console) console.warn('[pokedex] could not post event', event, error);
  }
}

/** Wrap raw base64 from the bridge in a Buffer. */
export function decodeBase64(text) {
  return Buffer.from(String(text || ''), 'base64');
}

/**
 * A read-only window onto the current disc, addressed by byte offset.
 *
 * `readAt` loops the bridge in MAX_READ chunks, which is what makes a 1.3 MB file read look like
 * one `fs.readSync` to the vendored parser.
 */
export class DiscRange {
  constructor(handle, size) {
    this.handle = handle;
    this.size = size;
    this.closed = false;
    this.bytesRead = 0;
  }

  /** Bytes `[offset, offset+length)`, shorter than `length` only at end of file. */
  readAt(offset, length) {
    if (this.closed) throw new Error(`${DISC_PATH} is closed.`);
    const out = Buffer.alloc(length);
    let done = 0;
    while (done < length) {
      const at = offset + done;
      if (at >= this.size) break;
      const want = Math.min(length - done, MAX_READ, this.size - at);
      const chunk = decodeBase64(host().read(this.handle, at, want));
      if (!chunk.length) break;
      chunk.copy(out, done, 0, Math.min(chunk.length, length - done));
      done += Math.min(chunk.length, length - done);
      this.bytesRead += chunk.length;
    }
    return done === length ? out : out.subarray(0, done);
  }

  close() {
    if (this.closed) return;
    this.closed = true;
    try { host().close(this.handle); } catch (error) { if (globalThis.console) console.warn('[pokedex] close failed', error); }
  }
}

/** Open the current disc. Returns null when the app has no readable disc (handle 0). */
export function openDisc() {
  const handle = host().openDisc();
  if (!handle) return null;
  const size = host().size(handle);
  if (!(size >= 0)) {
    try { host().close(handle); } catch (_) { /* nothing to release */ }
    throw new Error('The app could not measure the disc image.');
  }
  return new DiscRange(handle, size);
}
