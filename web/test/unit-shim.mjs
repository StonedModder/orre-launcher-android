#!/usr/bin/env node
// Unit proof for web/host/fs-shim.js itself, in Node, with a fake ColoHost.
//
//     node web/test/unit-shim.mjs
//
// The browser harness proves the shim works through the real page, but it cannot isolate it: a
// failure there could be the parser, the bundle or the renderer. This test installs a minimal
// ColoHost over an in-memory image and drives the shim directly, which is the only place the
// following are pinned down:
//
//   * readSync chunks a large read into ColoHost.read calls of at most 256 KiB, in order, byte for
//     byte — the contract's one hard rule;
//   * a position-less read advances the file cursor, a positioned one does not;
//   * only /disc/GC6E01.iso opens, and only for reading;
//   * the zlib and crypto shims are real (CRC-32 and SHA-256 against known vectors), not stubs.

import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { promisify } from 'node:util';
import zlib from 'node:zlib';

const MAX_READ = 256 * 1024;

// --- A fake bridge over an in-memory image -------------------------------------------------------

const IMAGE = Buffer.alloc(1_000_000);
for (let at = 0; at < IMAGE.length; at++) IMAGE[at] = (at * 31 + (at >> 8)) & 0xff;

const calls = [];
let closed = 0;
const HANDLE = 7;

globalThis.ColoHost = {
  openDisc() {
    calls.push({ op: 'open' });
    return HANDLE;
  },
  size(handle) { return handle === 7 ? IMAGE.length : -1; },
  read(handle, offset, length) {
    if (handle !== 7) throw new Error('bad handle');
    if (length > MAX_READ) throw new Error(`asked for ${length} > ${MAX_READ}`);
    calls.push({ op: 'read', offset, length });
    if (offset >= IMAGE.length || length <= 0) return '';
    const want = Math.min(length, MAX_READ, IMAGE.length - offset);
    return IMAGE.subarray(offset, offset + want).toString('base64');
  },
  close(handle) { if (handle === HANDLE) closed++; },
  log(text) { calls.push({ op: 'log', text }); },
  event(json) { calls.push({ op: 'event', json }); }
};

const shim = await import('../host/fs-shim.js');
const { fs, path, zlib: shimZlib, crypto: shimCrypto } = shim;

let checks = 0;
let failures = 0;
const check = (ok, label, detail = '') => {
  checks++;
  if (!ok) failures++;
  console.log(`${ok ? 'ok  ' : 'FAIL'}  ${label}${detail ? `  — ${detail}` : ''}`);
};
const throws = (fn, pattern, label) => {
  try {
    fn();
    check(false, label, 'did not throw');
  } catch (error) {
    check(pattern.test(error.message), label, error.message);
  }
};

// --- Opening -------------------------------------------------------------------------------------

const fd = fs.openSync('/disc/GC6E01.iso', 'r');
check(fd >= 3, 'openSync returns a descriptor starting at 3', String(fd));
check(calls.some(call => call.op === 'log'), 'opening logs one line to the app');

throws(() => fs.openSync('/etc/passwd', 'r'), /not readable from the Pokédex stage/, 'only the disc sentinel opens');
throws(() => fs.openSync('/disc/GC6E01.iso', 'w'), /read-only/, 'write flags are refused');
throws(() => fs.openSync('/disc/GC6E01.iso', 'r+'), /read-only/, '"r+" is refused');
throws(() => fs.openSync('', 'r'), /non-empty string/, 'an empty path is refused');

check(fs.fstatSync(fd).size === IMAGE.length, 'fstatSync reports the disc size', String(fs.fstatSync(fd).size));
check(fs.fstatSync(fd).isFile() === true && fs.fstatSync(fd).isDirectory() === false, 'fstatSync looks like a file');
check(fs.statSync('/disc/GC6E01.iso').size === IMAGE.length, 'statSync reports the disc size');
check(fs.existsSync('/disc/GC6E01.iso') === true, 'existsSync is true for the disc');
check(fs.existsSync('/nope') === false, 'existsSync is false for anything else');

// --- Reads ---------------------------------------------------------------------------------------

// One 300 KiB read: bigger than MAX_READ, so the shim has to make more than one bridge call.
const big = Buffer.alloc(300 * 1024);
calls.length = 0;
const bigRead = fs.readSync(fd, big, 0, big.length, 0);
const readCalls = calls.filter(call => call.op === 'read');
check(bigRead === big.length, 'readSync satisfies a read larger than MAX_READ', `${bigRead} bytes`);
check(big.equals(IMAGE.subarray(0, big.length)), 'the bytes are exactly the disc bytes');
check(readCalls.length === 2, 'it took two bridge calls', `${readCalls.length}`);
check(readCalls.every(call => call.length <= MAX_READ), 'no call exceeded MAX_READ', readCalls.map(call => call.length).join(','));
check(readCalls[0].offset === 0 && readCalls[1].offset === MAX_READ, 'the calls are in order and contiguous', readCalls.map(call => call.offset).join(','));
check(readCalls[0].length === MAX_READ, 'the first call was the full 256 KiB');

// Positioned reads do not move the cursor; unpositioned ones do.
const cursorTest = Buffer.alloc(16);
fs.readSync(fd, cursorTest, 0, 16, 4096);
check(cursorTest.equals(IMAGE.subarray(4096, 4112)), 'a positioned read lands where it was asked');
const first = Buffer.alloc(8), second = Buffer.alloc(8);
fs.readSync(fd, first, 0, 8);            // no position: reads from the cursor (still 0)
fs.readSync(fd, second, 0, 8);           // and advances it
check(first.equals(IMAGE.subarray(0, 8)) && second.equals(IMAGE.subarray(8, 16)), 'position-less reads walk the file', `${first.toString('hex')} ${second.toString('hex')}`);

// A partial buffer copy at an offset inside the destination.
const padded = Buffer.alloc(32, 0xaa);
fs.readSync(fd, padded, 4, 8, 100);
check(padded.subarray(0, 4).every(byte => byte === 0xaa), 'bytes before the copy are untouched');
check(padded.subarray(4, 12).equals(IMAGE.subarray(100, 108)), 'the copy lands at the right place in the buffer');
check(padded.subarray(12).every(byte => byte === 0xaa), 'bytes after the copy are untouched');

// End of file is 0 bytes, not an error.
check(fs.readSync(fd, Buffer.alloc(8), 0, 8, IMAGE.length) === 0, 'a read at EOF returns 0');
check(fs.readSync(fd, Buffer.alloc(8), 0, 8, IMAGE.length + 10) === 0, 'a read past EOF returns 0');
const tail = Buffer.alloc(64);
const tailRead = fs.readSync(fd, tail, 0, 64, IMAGE.length - 10);
check(tailRead === 10, 'a read that runs off the end returns the short count', `${tailRead}`);
check(tail.subarray(0, 10).equals(IMAGE.subarray(IMAGE.length - 10)), 'and the bytes it did return');

// The small-read cache answers repeated reads without new bridge calls.
calls.length = 0;
const again = Buffer.alloc(1088);
fs.readSync(fd, again, 0, 1088, 0);
fs.readSync(fd, again, 0, 1088, 0);
check(calls.filter(call => call.op === 'read').length === 1, 'a repeated small read is served from the cache', `${calls.filter(call => call.op === 'read').length} bridge calls`);

// Bad arguments are refused with messages that name the problem.
throws(() => fs.readSync(fd, Buffer.alloc(8), 0, 100, 0), /does not fit/, 'a length past the buffer is refused');
throws(() => fs.readSync(fd, Buffer.alloc(8), -1, 8, 0), /outside a 8-byte buffer/, 'a negative offset is refused');
throws(() => fs.readSync(999, Buffer.alloc(8), 0, 8, 0), /not an open file descriptor/, 'a closed/unknown handle is refused');

// readFileSync reads the whole disc.
const whole = fs.readFileSync('/disc/GC6E01.iso');
check(whole.length === IMAGE.length && whole.equals(IMAGE), 'readFileSync returns the whole disc', `${whole.length} bytes`);
check(fs.readFileSync('/disc/GC6E01.iso', 'latin1').length === IMAGE.length, 'readFileSync honours an encoding');

// Closing is idempotent and reads after it fail.
const closesBefore = closed;
fs.closeSync(fd);
fs.closeSync(fd);
throws(() => fs.readSync(fd, Buffer.alloc(4), 0, 4, 0), /not an open file descriptor/, 'a closed handle cannot read');
check(closed - closesBefore === 1, 'the bridge was told to close exactly once', String(closed - closesBefore));

// --- path ----------------------------------------------------------------------------------------

check(path.sep === '/', 'separator is /');
check(path.basename('/disc/GC6E01.iso') === 'GC6E01.iso', 'basename');
check(path.basename('GC6E01.iso', '.iso') === 'GC6E01', 'basename with a suffix');
check(path.dirname('/disc/GC6E01.iso') === '/disc', 'dirname');
check(path.dirname('disc.iso') === '.', 'dirname of a bare name');
check(path.extname('/a/pkx_espeon.fsys') === '.fsys', 'extname');
check(path.extname('no-extension') === '', 'extname without a dot');
check(path.join('/disc', 'GC6E01.iso') === '/disc/GC6E01.iso', 'join');
check(path.join('/disc', '..', 'disc', './x.iso') === '/disc/x.iso', 'join normalises');
check(path.join('a', 'b', 'c') === 'a/b/c', 'join of relative parts');

// --- zlib ----------------------------------------------------------------------------------------

check(shimZlib.crc32(Buffer.from('123456789')) === 0xcbf43926, 'CRC-32 matches the standard vector', shimZlib.crc32(Buffer.from('123456789')).toString(16));
check(shimZlib.crc32(Buffer.alloc(0)) === 0, 'CRC-32 of nothing is 0');
check(shimZlib.crc32(Buffer.from('abc'), shimZlib.crc32(Buffer.from('123456789'))) !== 0xcbf43926, 'CRC-32 accepts a running value');

const payload = Buffer.from('the quick brown fox jumps over the lazy dog '.repeat(40));
const deflated = shimZlib.deflateSync(payload);
check(deflated.length < payload.length, 'deflateSync compresses', `${deflated.length} < ${payload.length}`);
check(shimZlib.inflateSync(deflated).equals(payload), 'inflateSync round-trips what deflateSync wrote');
check(shimZlib.inflateSync(zlib.deflateSync(payload)).equals(payload), 'inflateSync reads what Node\'s zlib wrote');
check(zlib.inflateSync(deflated).equals(payload), 'Node\'s zlib reads what the shim wrote');
throws(() => shimZlib.inflateSync(Buffer.from('not zlib')), /inflateSync/, 'inflateSync reports a bad stream');

// --- crypto --------------------------------------------------------------------------------------

const sha = shimCrypto.createHash('sha256').update('abc').digest('hex');
check(sha === 'ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad', 'SHA-256 matches the "abc" vector', sha);
const empty = shimCrypto.createHash('sha256').digest('hex');
check(empty === 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855', 'SHA-256 of nothing matches the vector', empty);
const chunked = shimCrypto.createHash('sha256').update('a').update('b').update('c').digest('hex');
check(chunked === sha, 'update() can be called more than once');
const long = Buffer.alloc(100_000, 0x61);
check(shimCrypto.createHash('sha256').update(long).digest('hex') === createHash('sha256').update(long).digest('hex'), 'SHA-256 matches Node on 100 kB');
check(shimCrypto.createHash('sha256').update('abc').digest().length === 32, 'digest() without an encoding returns 32 bytes');
check(shimCrypto.createHash('SHA256').update('abc').digest('base64') === createHash('sha256').update('abc').digest('base64'), 'the algorithm name is case-insensitive and base64 works');
throws(() => shimCrypto.createHash('md5'), /only "sha256"/, 'other digests are refused clearly');

console.log('');
console.log(`${failures ? 'FAIL' : 'PASS'}  ${checks - failures}/${checks} checks (fake disc: ${IMAGE.length} bytes)`);
if (failures) process.exit(1);
