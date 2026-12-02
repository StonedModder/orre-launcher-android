// The subset of Node's standard library the vendored parsers use, over `window.ColoHost`.
//
// web/upstream/*.js is the hardware-tested desktop app's binary parsing, unchanged. It calls:
//
//   node:fs     openSync, readSync, fstatSync, closeSync, readFileSync, existsSync, statSync
//   node:path   basename, dirname, join, extname, sep
//   node:zlib   inflateSync, deflateSync, crc32      (pako, plus a CRC-32 table)
//   node:crypto createHash("sha256")
//
// Only `/disc/GC6E01.iso` is openable: the page never reads host files, and the disc is the only
// file the stage needs. Everything else about the app stays in Kotlin. Reads go through
// DiscRange, which chunks them to ColoHost.read's 256 KiB limit and base64-decodes the reply;
// small reads are cached because the parsers re-read headers (0x440, FST, file tables) per file.
//
// Two notes on the contract, both deliberate and both recorded in the report:
//   * BRIDGE.md lists inflateSync only, but pokedex.js builds sprite PNGs with deflateSync and
//     crc32, so both are here (Node 20.15+ has them; browsers have neither).
//   * fs.readSync returns short counts at end of file like Node's, rather than throwing; the
//     vendored disc.js turns a short read into its own "ended early" error, which is the message
//     the player should see.

import { Buffer } from 'buffer';
import { deflate, inflate } from 'pako';
import { DISC_PATH, log, openDisc } from './bridge.js';

// --- Handles ---------------------------------------------------------------------------------

/** fd -> { range, position }. Fds start at 3, as on any POSIX system. */
const handles = new Map();
let nextFd = 3;
/** Set once a disc has been opened; see existsSync. */
let discExists = false;

function describeFlag(flags) {
  return typeof flags === 'number' ? flags : String(flags);
}

function checkPath(path, operation) {
  if (typeof path !== 'string' || path.length === 0) {
    throw new Error(`${operation}: the path must be a non-empty string, got ${typeof path}.`);
  }
  if (path !== DISC_PATH) {
    throw new Error(`${operation}: ${path} is not readable from the Pokédex stage. The only file the page can open is ${DISC_PATH}.`);
  }
}

function checkReadable(flags, operation) {
  // Anything that can write would be a lie: the disc is opened read-only by the app.
  if (flags === undefined) return;
  const text = describeFlag(flags);
  const writable = typeof flags === 'number'
    ? (flags & (0o1 | 0o2 | 0o1000)) !== 0
    : /[wa+]/.test(text);
  if (writable) throw new Error(`${operation}: ${DISC_PATH} is opened read-only; flags "${text}" request writing.`);
}

function entryOf(fd, operation) {
  const entry = handles.get(fd);
  if (!entry) throw new Error(`${operation}: ${fd} is not an open file descriptor.`);
  return entry;
}

// --- The small-read cache --------------------------------------------------------------------

// The parsers read the same small regions repeatedly (the boot header, the FST, each archive's
// header). Caching anything up to 8 KiB, up to 256 KiB in total, removes most bridge round trips
// without holding a whole disc in memory.
const CACHE_ENTRY_MAX = 8 * 1024;
const CACHE_TOTAL_MAX = 256 * 1024;
const cache = new Map();
let cacheBytes = 0;

function cacheKey(offset, length) {
  return `${offset}:${length}`;
}

function cacheGet(offset, length) {
  const hit = cache.get(cacheKey(offset, length));
  if (!hit) return null;
  // Refresh insertion order: Map iteration order is the eviction order.
  cache.delete(cacheKey(offset, length));
  cache.set(cacheKey(offset, length), hit);
  return hit;
}

function cachePut(offset, length, bytes) {
  if (length > CACHE_ENTRY_MAX) return;
  const key = cacheKey(offset, length);
  if (cache.has(key)) return;
  cache.set(key, bytes);
  cacheBytes += bytes.length;
  while (cacheBytes > CACHE_TOTAL_MAX && cache.size > 1) {
    const [oldest, value] = cache.entries().next().value;
    cache.delete(oldest);
    cacheBytes -= value.length;
  }
}

function cacheClear() {
  cache.clear();
  cacheBytes = 0;
}

// --- fs --------------------------------------------------------------------------------------

function openSync(path, flags) {
  checkPath(path, 'fs.openSync');
  checkReadable(flags, 'fs.openSync');
  const range = openDisc();
  if (!range) throw new Error(`fs.openSync: ${DISC_PATH} could not be opened. Choose a disc image in the app first.`);
  discExists = true;
  const fd = nextFd++;
  handles.set(fd, { range, position: 0 });
  if (handles.size === 1) log(`Pokedex: opened the disc (${range.size} bytes).`);
  return fd;
}

function readSync(fd, buffer, offset, length, position) {
  const entry = entryOf(fd, 'fs.readSync');
  if (!buffer || typeof buffer.set !== 'function' || typeof buffer.length !== 'number') {
    throw new Error('fs.readSync: the target must be a Buffer or Uint8Array.');
  }
  // Node also accepts readSync(fd, buffer, { offset, length, position }).
  if (offset && typeof offset === 'object') {
    ({ offset, length, position } = offset); // eslint-disable-line no-param-reassign
  }
  const start = offset === undefined ? 0 : Number(offset);
  const want = length === undefined ? buffer.length - start : Number(length);
  if (!Number.isInteger(start) || start < 0 || start > buffer.length) {
    throw new Error(`fs.readSync: offset ${offset} is outside a ${buffer.length}-byte buffer.`);
  }
  if (!Number.isInteger(want) || want < 0 || start + want > buffer.length) {
    throw new Error(`fs.readSync: length ${length} does not fit a ${buffer.length}-byte buffer at ${start}.`);
  }
  if (!want) return 0;

  const at = position === undefined || position === null ? entry.position : Number(position);
  if (!Number.isInteger(at) || at < 0) throw new Error(`fs.readSync: position ${position} is not a byte offset into ${DISC_PATH}.`);
  if (at >= entry.range.size) return 0;

  const cached = cacheGet(at, want);
  const got = cached || entry.range.readAt(at, want);
  if (!cached) cachePut(at, want, got);
  buffer.set(got.subarray(0, Math.min(got.length, want)), start);
  if (position === undefined || position === null) entry.position = at + got.length;
  return Math.min(got.length, want);
}

function fstatSync(fd) {
  return statOf(entryOf(fd, 'fs.fstatSync').range.size);
}

function closeSync(fd) {
  const entry = handles.get(fd);
  // Idempotent on purpose: the vendored Disc closes in a catch and again in its caller's finally.
  if (!entry) return;
  handles.delete(fd);
  entry.range.close();
  if (!handles.size) cacheClear();
}

function readFileSync(path, options) {
  checkPath(path, 'fs.readFileSync');
  const range = openDisc();
  if (!range) throw new Error(`fs.readFileSync: ${DISC_PATH} could not be opened. Choose a disc image in the app first.`);
  try {
    const bytes = range.readAt(0, range.size);
    if (typeof options === 'string') return bytes.toString(options);
    if (options && options.encoding) return bytes.toString(options.encoding);
    return bytes;
  } finally {
    range.close();
  }
}

function existsSync(path) {
  if (path !== DISC_PATH) return false;
  // A disc is "there" once one has been opened in this page (or once a probe says one can be).
  if (discExists) return true;
  try {
    const range = openDisc();
    if (!range) return false;
    discExists = true;
    range.close();
    return true;
  } catch (_) {
    return false;
  }
}

function statOf(size) {
  return {
    size,
    mode: 0o100444,
    isFile: () => true,
    isDirectory: () => false,
    isFIFO: () => false,
    isSocket: () => false,
    isSymbolicLink: () => false,
    isBlockDevice: () => false,
    isCharacterDevice: () => false
  };
}

function statSync(path) {
  checkPath(path, 'fs.statSync');
  const range = openDisc();
  if (!range) throw new Error(`fs.statSync: ${DISC_PATH} could not be opened. Choose a disc image in the app first.`);
  try { return statOf(range.size); } finally { range.close(); }
}

// --- path ------------------------------------------------------------------------------------

const sep = '/';

function basename(path, suffix) {
  const text = String(path).replace(/\/+$/, '');
  const name = text.slice(text.lastIndexOf('/') + 1);
  if (suffix && name.endsWith(suffix) && name !== suffix) return name.slice(0, -suffix.length);
  return name;
}

function dirname(path) {
  const text = String(path).replace(/\/+$/, '');
  const at = text.lastIndexOf('/');
  if (at < 0) return '.';
  if (at === 0) return '/';
  return text.slice(0, at);
}

function extname(path) {
  const name = basename(path);
  const at = name.lastIndexOf('.');
  return at <= 0 ? '' : name.slice(at);
}

function normalize(joined) {
  const parts = joined.split('/');
  const out = [];
  for (const part of parts) {
    if (!part || part === '.') continue;
    if (part === '..') { out.pop(); continue; }
    out.push(part);
  }
  return `${joined.startsWith('/') ? '/' : ''}${out.join('/')}` || (joined.startsWith('/') ? '/' : '.');
}

function join(...parts) {
  return normalize(parts.filter(part => part !== undefined && part !== null && part !== '').map(String).join('/'));
}

// --- zlib ------------------------------------------------------------------------------------

const CRC_TABLE = (() => {
  const table = new Uint32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    table[n] = c >>> 0;
  }
  return table;
})();

/** CRC-32 (the PNG/zlib one), as Node 20.15+ exposes it. */
function crc32(data, previous = 0) {
  const bytes = toBytes(data);
  let c = (previous ^ 0xffffffff) >>> 0;
  for (let i = 0; i < bytes.length; i++) c = CRC_TABLE[(c ^ bytes[i]) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

function toBytes(value) {
  if (Buffer.isBuffer(value)) return value;
  if (typeof value === 'string') return Buffer.from(value, 'utf8');
  if (value instanceof Uint8Array) return value;
  if (ArrayBuffer.isView(value)) return new Uint8Array(value.buffer, value.byteOffset, value.byteLength);
  if (value instanceof ArrayBuffer) return new Uint8Array(value);
  throw new Error('zlib: expected a Buffer, Uint8Array or string.');
}

function inflateSync(data, options) {
  try {
    return Buffer.from(inflate(toBytes(data), options));
  } catch (error) {
    throw new Error(`zlib.inflateSync: ${error.message || error}`);
  }
}

function deflateSync(data, options) {
  try {
    return Buffer.from(deflate(toBytes(data), options));
  } catch (error) {
    throw new Error(`zlib.deflateSync: ${error.message || error}`);
  }
}

// --- crypto: sha256 only ---------------------------------------------------------------------
//
// Nothing vendored calls this today (BRIDGE.md lists it for cache keys). It is here because the
// contract names it, and it is implemented in full rather than stubbed: a stub that silently
// returned a constant would be a trap for the next person who uses it.

const SHA256_K = new Uint32Array([
  0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
  0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
  0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
  0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
  0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
  0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
  0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
  0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2
]);

function sha256(bytes) {
  const length = bytes.length;
  const blocks = ((length + 9 + 63) >> 6) << 6;
  const message = new Uint8Array(blocks);
  message.set(bytes);
  message[length] = 0x80;
  const view = new DataView(message.buffer);
  const bits = length * 8;
  view.setUint32(blocks - 8, Math.floor(bits / 0x100000000));
  view.setUint32(blocks - 4, bits >>> 0);

  const h = new Uint32Array([0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19]);
  const w = new Uint32Array(64);
  for (let block = 0; block < blocks; block += 64) {
    for (let i = 0; i < 16; i++) w[i] = view.getUint32(block + i * 4);
    for (let i = 16; i < 64; i++) {
      const a = w[i - 15], b = w[i - 2];
      const s0 = ((a >>> 7) | (a << 25)) ^ ((a >>> 18) | (a << 14)) ^ (a >>> 3);
      const s1 = ((b >>> 17) | (b << 15)) ^ ((b >>> 19) | (b << 13)) ^ (b >>> 10);
      w[i] = (w[i - 16] + s0 + w[i - 7] + s1) >>> 0;
    }
    let [a, b, c, d, e, f, g, hh] = h;
    for (let i = 0; i < 64; i++) {
      const S1 = ((e >>> 6) | (e << 26)) ^ ((e >>> 11) | (e << 21)) ^ ((e >>> 25) | (e << 7));
      const ch = (e & f) ^ (~e & g);
      const t1 = (hh + S1 + ch + SHA256_K[i] + w[i]) >>> 0;
      const S0 = ((a >>> 2) | (a << 30)) ^ ((a >>> 13) | (a << 19)) ^ ((a >>> 22) | (a << 10));
      const maj = (a & b) ^ (a & c) ^ (b & c);
      const t2 = (S0 + maj) >>> 0;
      hh = g; g = f; f = e; e = (d + t1) >>> 0; d = c; c = b; b = a; a = (t1 + t2) >>> 0;
    }
    h[0] += a; h[1] += b; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += hh;
  }

  const out = new Uint8Array(32);
  const outView = new DataView(out.buffer);
  for (let i = 0; i < 8; i++) outView.setUint32(i * 4, h[i]);
  return Buffer.from(out);
}

function createHash(algorithm) {
  if (String(algorithm).toLowerCase() !== 'sha256') {
    throw new Error(`crypto.createHash: only "sha256" is available in the Pokédex stage, not "${algorithm}".`);
  }
  const chunks = [];
  let total = 0;
  return {
    update(data) {
      const bytes = toBytes(data);
      chunks.push(Buffer.from(bytes));
      total += bytes.length;
      return this;
    },
    digest(encoding) {
      const joined = Buffer.concat(chunks, total);
      const hash = sha256(joined);
      return encoding ? hash.toString(encoding) : hash;
    }
  };
}

// --- The module objects the vendored files require -------------------------------------------
//
// `require('node:fs')` and friends are aliased to this one module by web/build.mjs, so every
// name the parsers read has to be a named export here: the CJS interop hands them this module's
// namespace.

export const fs = { openSync, readSync, fstatSync, closeSync, readFileSync, existsSync, statSync };
export const path = { basename, dirname, join, extname, sep };
export const zlib = { inflateSync, deflateSync, crc32 };
export const crypto = { createHash };

export {
  openSync, readSync, fstatSync, closeSync, readFileSync, existsSync, statSync,
  basename, dirname, join, extname, sep,
  inflateSync, deflateSync, crc32,
  createHash
};

export default { fs, path, zlib, crypto };
