#!/usr/bin/env node
// Mean luma of a PNG, so a screenshot can be judged "did anything draw?" without an image library.
// Prints `mean=<0..255> width=<w> height=<h>` and exits non-zero when the file is not a PNG.
import { readFileSync } from 'node:fs';
import { inflateSync } from 'node:zlib';

const path = process.argv[2];
if (!path) {
  console.error('usage: png-brightness.mjs <file.png>');
  process.exit(2);
}

const file = readFileSync(path);
const SIG = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
if (!file.subarray(0, 8).equals(SIG)) {
  console.error('not a PNG');
  process.exit(1);
}

let offset = 8;
let width = 0, height = 0, bitDepth = 0, colorType = 0;
const idat = [];
let palette = null;

while (offset < file.length) {
  const length = file.readUInt32BE(offset);
  const type = file.toString('latin1', offset + 4, offset + 8);
  const data = file.subarray(offset + 8, offset + 8 + length);
  if (type === 'IHDR') {
    width = data.readUInt32BE(0);
    height = data.readUInt32BE(4);
    bitDepth = data[8];
    colorType = data[9];
    if (data[12] !== 0) { console.error('interlaced PNG unsupported'); process.exit(1); }
  } else if (type === 'PLTE') {
    palette = data;
  } else if (type === 'IDAT') {
    idat.push(data);
  } else if (type === 'IEND') {
    break;
  }
  offset += 12 + length;
}

if (bitDepth !== 8) {
  console.error(`unsupported bit depth ${bitDepth}`);
  process.exit(1);
}

const channels = { 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 }[colorType];
if (!channels) {
  console.error(`unsupported colour type ${colorType}`);
  process.exit(1);
}

const raw = inflateSync(Buffer.concat(idat));
const stride = width * channels;
const previous = Buffer.alloc(stride);
const current = Buffer.alloc(stride);
let pos = 0;
let total = 0;
let samples = 0;

for (let y = 0; y < height; y++) {
  const filter = raw[pos++];
  raw.copy(current, 0, pos, pos + stride);
  pos += stride;
  for (let x = 0; x < stride; x++) {
    const left = x >= channels ? current[x - channels] : 0;
    const up = previous[x];
    const upLeft = x >= channels ? previous[x - channels] : 0;
    let value = current[x];
    switch (filter) {
      case 1: value += left; break;
      case 2: value += up; break;
      case 3: value += (left + up) >> 1; break;
      case 4: {
        const p = left + up - upLeft;
        const pa = Math.abs(p - left), pb = Math.abs(p - up), pc = Math.abs(p - upLeft);
        value += pa <= pb && pa <= pc ? left : pb <= pc ? up : upLeft;
        break;
      }
      default: break;
    }
    current[x] = value & 0xff;
  }
  for (let x = 0; x < width; x++) {
    const base = x * channels;
    let r, g, b;
    if (colorType === 0 || colorType === 4) { r = g = b = current[base]; }
    else if (colorType === 3) { const i = current[base] * 3; r = palette[i]; g = palette[i + 1]; b = palette[i + 2]; }
    else { r = current[base]; g = current[base + 1]; b = current[base + 2]; }
    total += 0.2126 * r + 0.7152 * g + 0.0722 * b;
    samples++;
  }
  current.copy(previous);
}

const mean = samples ? total / samples : 0;
console.log(`mean=${mean.toFixed(2)} width=${width} height=${height}`);
process.exit(0);
