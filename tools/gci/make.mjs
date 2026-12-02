#!/usr/bin/env node
// Builds a GameCube .gci memory-card file that the *upstream* launcher accepts, so import tests use
// a real save instead of a header-shaped fake.
//
//   node tools/gci/make.mjs out.gci [--trainer NAME] [--count 3]
//
// The format is taken from the upstream reader (src/gci-save.js), not invented here:
//   .gci   = 0x40 header + 48 × 0x2000 bytes of card file data, big-endian
//   card   = three 0x1e000-byte slots at 0x6000, each header-valid and SHA-1 scrambled
//   slot   = header words 0..0x20 (sum of the eight words must be 0, [0]=[1]=1, count at 0x04),
//            then plain data from 0x18..0x1dfd8 XORed against a rolling key seeded by the inverted
//            SHA-1 of the plain range, which is stored at 0x1dfec.
//
// The one wrinkle: the stored checksum word at 0x0c participates in the header sum but is zeroed
// before hashing, so it can be fixed up *after* scrambling without invalidating the hash.
import { createHash } from 'node:crypto';
import { writeFileSync } from 'node:fs';

const HEADER = 0x40;
const BLOCK = 0x2000;
const BLOCKS = 48;
const SIZE = BLOCKS * BLOCK;
const SLOT_START = 0x6000;
const SLOT_SIZE = 0x1e000;
const SLOTS = 3;
const SCRAMBLED_START = 0x18;
const HASHED = 0x1dfd8;
const HASH = 0x1dfec;
const TRAINER = 0x78;
const PARTY = 0xa8;
const PARTY_SIZE = 6;
const POKEMON = 0x138;
const NICKNAME = 0x2e;
const NAME_LENGTH = 10;
const GAME = 'GC6E01';
const SAVE_NAME = 'pokemon_colosseum';

const sha1 = bytes => createHash('sha1').update(bytes).digest();

// The game stores names as 10 big-endian UTF-16 code units, zero padded.
function writeName(buffer, offset, value) {
  const text = String(value).slice(0, NAME_LENGTH);
  for (let i = 0; i < NAME_LENGTH; i++) {
    buffer.writeUInt16BE(i < text.length ? text.charCodeAt(i) : 0, offset + i * 2);
  }
}

function buildSlot({ trainer, party, count }) {
  const plain = Buffer.alloc(SLOT_SIZE);
  plain[0] = 1;
  plain[1] = 1;
  plain.writeInt32BE(count, 4);
  plain.writeUInt32BE(0, 0x0c); // checksum placeholder, zero while hashing
  writeName(plain, TRAINER, trainer);
  party.slice(0, PARTY_SIZE).forEach((entry, i) => {
    const base = PARTY + i * POKEMON;
    plain.writeUInt16BE(entry.species, base);
    writeName(plain, base + NICKNAME, entry.nickname);
  });

  const hash = sha1(plain.subarray(0, HASHED));
  hash.copy(plain, HASH);

  // Encrypt: the reader derives each group's key from the *stored* previous group, so do the same.
  let key = Buffer.from(hash.map(byte => byte ^ 0xff));
  for (let offset = SCRAMBLED_START; offset < HASHED; offset += 20) {
    for (let i = 0; i < 20; i++) plain[offset + i] ^= key[i];
    key = sha1(plain.subarray(offset, offset + 20));
  }

  let sum = 0;
  for (let word = 0; word < 8; word++) sum = (sum + plain.readUInt32BE(word * 4)) >>> 0;
  plain.writeUInt32BE((0x100000000 - sum) >>> 0, 0x0c);
  return plain;
}

function buildCard(options) {
  const slot = buildSlot(options);
  const data = Buffer.alloc(SIZE);
  for (let i = 0; i < SLOTS; i++) slot.copy(data, SLOT_START + i * SLOT_SIZE);
  return data;
}

function header(modified) {
  const out = Buffer.alloc(HEADER);
  out.write(GAME, 0, 'latin1');
  out[6] = 0xff;
  out[7] = 2; // banner format
  out.write(SAVE_NAME, 8, 'latin1');
  const local = modified.getTime() - modified.getTimezoneOffset() * 60000;
  out.writeUInt32BE(Math.max(0, Math.floor((local - Date.UTC(2000, 0, 1)) / 1000)), 0x28);
  out.writeUInt32BE(0x40, 0x2c); // icon address
  out.writeUInt16BE(0x5555, 0x30); // icon format
  out.writeUInt16BE(0xaaaa, 0x32); // icon speed
  out[0x34] = 0x1c; // permissions
  out.writeUInt16BE(5, 0x36); // first block, as on an empty card
  out.writeUInt16BE(BLOCKS, 0x38);
  out.writeUInt16BE(0xffff, 0x3a);
  return out;
}

const args = process.argv.slice(2);
const out = args[0];
if (!out) {
  console.error('usage: node tools/gci/make.mjs out.gci [--trainer NAME] [--count N]');
  process.exit(2);
}
const trainer = args.includes('--trainer') ? args[args.indexOf('--trainer') + 1] : 'WES';
const count = args.includes('--count') ? Number(args[args.indexOf('--count') + 1]) : 3;

const party = [
  { species: 196, nickname: 'UMBREON' },
  { species: 197, nickname: 'ESPEON' },
  { species: 244, nickname: 'ENTEI' },
  { species: 243, nickname: 'RAIKOU' },
  { species: 245, nickname: 'SUICUNE' },
  { species: 359, nickname: 'ABSOL' }
];

const card = buildCard({ trainer, party, count });
writeFileSync(out, Buffer.concat([header(new Date()), card]));
console.log(`${out}: ${HEADER + SIZE} bytes, trainer=${trainer}, saveCount=${count}`);
