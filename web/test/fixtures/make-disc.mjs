// Builds a synthetic, structurally valid Pokémon Colosseum disc image for the Pokédex stage.
//
// It is not a game: it is a fixture that hands the *real* vendored parsers (disc.js, fsys.js,
// pokedex.js, hsd-model.js, gx-texture.js) every structure they read, so a green harness run
// means the parsers walked a disc, not that a mock answered them.
//
// What it contains, all of it derived from the offsets `upstream/pokedex.js` hard-codes for
// GC6E01 rev 0:
//
//   boot header + apploader + main.dol      a DOL whose section 0 covers the model table address
//   FST                                     common.fsys, poke_body.fsys, three pkx_*.fsys
//   common.fsys / common_rel                a REL with a real section-4 image: 413 species rows,
//                                           413 name messages (UTF-16BE), 820 trainers, 5510
//                                           trainer-Pokémon rows
//   poke_body.fsys                          one 16x16 RGB5A3 sprite (LZSS-compressed entry)
//   pkx_espeon/umbreon/rare_espeon.fsys     the HSD models from fixtures/hsd.mjs (LZSS-compressed)
//
// Deliberate limits, stated so the harness report can be honest:
//   * 413 species rows exist, as on the real disc, but the values in them are generated. The
//     count proves the table walk; the names are synthetic except for a handful.
//   * There is no animation data (no clip roots), so the stage renders the rest pose. Clip
//     baking is exercised separately where it is cheap to do so.
//   * Nothing here is a game: the disc is ~1.4 MB and only the files the Pokédex reads exist.

import { Buffer } from 'node:buffer';
import { buildPkx } from './hsd.mjs';

// --- The table locations pokedex.js hard-codes for GC6E01 rev 0 -----------------------------
const SPECIES_OFFSET = 0x121a04, SPECIES_COUNT = 413, SPECIES_SIZE = 0x11c;
const TRAINERS_OFFSET = 0x91684, TRAINERS_COUNT = 820, TRAINERS_SIZE = 0x34;
const TRAINER_POKEMON_OFFSET = 0x9e5dc, TRAINER_POKEMON_COUNT = 5510, TRAINER_POKEMON_SIZE = 0x50;
const MESSAGE_TABLES = [0x58044, 0x647b4, 0x76c94];
const ABILITY_MESSAGES = 3100;

// --- Where things go in the image -----------------------------------------------------------
const BOOT_HEADER_SIZE = 0x2440;
const DOL_OFFSET = 0x3000, DOL_SECTION_OFFSET = 0x100, DOL_SECTION_RAM = 0x80370000, DOL_SECTION_SIZE = 0x2000;
const MODEL_TABLE_RAM = 0x80370bd0;
const FST_OFFSET = 0x6000;
const DATA_START = 0x8000;
const GAME_ID = 'GC6E01';

// The real names whose values appear in screenshots; everything else is generated.
const NAMES = {
  1: 'BULBASAUR', 2: 'IVYSAUR', 3: 'VENUSAUR', 4: 'CHARMANDER', 5: 'CHARMELEON',
  6: 'CHARIZARD', 7: 'SQUIRTLE', 8: 'WARTORTLE', 9: 'BLASTOISE',
  194: 'WOOPER', 195: 'QUAGSIRE', 196: 'ESPEON', 197: 'UMBREON'
};
const nameOf = national => NAMES[national] || `MON${String(national).padStart(3, '0')}`;

// --- Encoders -------------------------------------------------------------------------------

/** Literal-only Okumura LZSS, as fsys.js decompresses it: 0xff flag byte, then 8 literals. */
function lzssLiteral(data) {
  const out = Buffer.alloc(16 + data.length + Math.ceil(data.length / 8));
  out.write('LZSS', 0, 'latin1');
  out.writeUInt32BE(data.length, 4);
  let write = 16;
  for (let at = 0; at < data.length; at += 8) {
    out[write++] = 0xff;
    const run = Math.min(8, data.length - at);
    data.copy(out, write, at, at + run);
    write += run;
  }
  return out.subarray(0, write);
}

/** An FSYS archive (fsys.js): header, table pointer, record offsets, records, names, data. */
function fsys(entries) {
  const count = entries.length;
  const listOffset = 0x24;
  const recordBase = listOffset + count * 4;
  const nameBase = recordBase + count * 0x40;
  const names = Buffer.concat(entries.map(entry => Buffer.from(`${entry.name}\0`, 'latin1')));
  let dataAt = (nameBase + names.length + 0x1f) & ~0x1f;

  const blobs = entries.map(entry => {
    const blob = entry.compress ? lzssLiteral(entry.data) : entry.data;
    const at = dataAt;
    dataAt = (dataAt + blob.length + 0x1f) & ~0x1f;
    return { at, blob };
  });

  const out = Buffer.alloc(dataAt);
  out.write('FSYS', 0, 'latin1');
  out.writeUInt32BE(out.length, 4);
  out.writeUInt32BE(count, 0x0c);
  out.writeUInt32BE(0x20, 0x18);          // file table offset
  out.writeUInt32BE(listOffset, 0x20);    // -> array of record offsets

  let nameAt = 0;
  entries.forEach((entry, index) => {
    const record = recordBase + index * 0x40;
    out.writeUInt32BE(record, listOffset + index * 4);
    out.writeUInt32BE(entry.id, record);
    out.writeUInt32BE(blobs[index].at, record + 4);
    out.writeUInt32BE(entry.data.length, record + 8);
    out.writeUInt32BE(entry.compress ? 0x80000000 : 0, record + 12);
    out.writeUInt32BE(blobs[index].blob.length, record + 20);
    out.writeUInt32BE(entry.type || 0, record + 32);
    out.writeUInt32BE(nameBase + nameAt, record + 36);
    nameAt += Buffer.byteLength(entry.name, 'latin1') + 1;
    blobs[index].blob.copy(out, blobs[index].at);
  });
  names.copy(out, nameBase);
  return out;
}

// --- The REL (common_rel): the species, message, trainer and team tables ---------------------

function writeMessage(table, key, text) {
  const units = Buffer.alloc(text.length * 2 + 2);
  for (let i = 0; i < text.length; i++) units.writeUInt16BE(text.charCodeAt(i), i * 2);
  return { key, units };
}

function buildRelData() {
  const end = SPECIES_OFFSET + SPECIES_COUNT * SPECIES_SIZE;
  const data = Buffer.alloc(end + 0x10);

  // --- messages ------------------------------------------------------------------------
  const messages = [];
  for (let id = 0; id < SPECIES_COUNT; id++) messages.push(writeMessage(0, 1000 + id, nameOf(id + 1)));
  messages.push(writeMessage(0, ABILITY_MESSAGES + 1, 'SYNCHRONIZE'));
  messages.push(writeMessage(0, ABILITY_MESSAGES + 2, 'INNER FOCUS'));

  const table = MESSAGE_TABLES[0];
  const rowsAt = table + 0x10, stringsAt = rowsAt + messages.length * 8;
  data.writeUInt16BE(messages.length, table + 4);
  let stringAt = 0;
  messages.forEach((message, index) => {
    data.writeUInt32BE(message.key, rowsAt + index * 8);
    data.writeUInt32BE(stringsAt - table + stringAt, rowsAt + index * 8 + 4);
    message.units.copy(data, stringsAt + stringAt);
    stringAt += message.units.length;
  });

  // --- species -------------------------------------------------------------------------
  // Rows 0 and 1 are shadow (so one species is reachable by evolving), 196/197 are the game's
  // gifts, and a handful are in trainers' teams: that covers every status pokedex.js classifies.
  const SHADOW = new Set([1, 194]);
  const TEAM = [1, 194, 2, 3, 0, 195];
  for (let id = 0; id < SPECIES_COUNT; id++) {
    const at = SPECIES_OFFSET + id * SPECIES_SIZE, national = id + 1;
    data.writeUInt8(45 + (id % 200), at + 1);                       // catch rate
    data.writeUInt16BE(100 + (id % 40) * 3, at + 0x0a);             // height, in 0.01 m
    data.writeUInt16BE(50 + (id % 300), at + 0x0c);                 // weight, in 0.1 lb
    data.writeUInt16BE(national, at + 0x12);                        // national dex number
    data.writeUInt32BE(1000 + id, at + 0x18);                       // name message key
    data.writeUInt8(id % 18, at + 0x30);                            // type 1
    data.writeUInt8(id % 2 ? 3 : 12, at + 0x31);                    // type 2
    data.writeUInt8(1 + (id % 2), at + 0x32);                       // ability 1
    data.writeUInt8(0, at + 0x33);                                  // ability 2
    const stats = [45, 60, 45, 60, 45, 60];
    if (id === 0) stats[0] = 45;                                    // the header sanity check
    for (let s = 0; s < 6; s++) data.writeUInt16BE((stats[s] + id) % 200, at + 0x84 + s * 2);
    // Evolutions: 0 -> 1 -> 2, of the five 6-byte slots the game keeps.
    if (id < 2) {
      data.writeUInt8(1, at + 0x9c);
      data.writeUInt16BE(id + 1, at + 0x9c + 4);
    }
    data.writeUInt32BE(1, at + 0x110);                              // sprite id
    // Model table row: 0 = Espeon, 1 = Umbreon, 2 = no model.
    data.writeUInt32BE(id === 195 ? 0 : id === 196 ? 1 : 2, at + 0x2c);
  }

  // --- trainers and their teams ---------------------------------------------------------
  data.writeUInt16BE(TEAM[0], TRAINERS_OFFSET + 4);                 // first team row
  TEAM.forEach((speciesId, row) => {
    const at = TRAINER_POKEMON_OFFSET + row * TRAINER_POKEMON_SIZE;
    data.writeUInt8(SHADOW.has(speciesId) ? 1 : 0, at + 3);         // shadow flag
    data.writeUInt8(20 + row, at + 4);                              // level
    data.writeUInt16BE(speciesId, at + 0x0a);                       // species id
  });
  return data;
}

/** The REL file: header (section table at 0x20, data section 4 at 0x100), then the data image. */
function buildRel(data) {
  const rel = Buffer.alloc(0x100 + data.length);
  rel.writeUInt16BE(6, 0x00);            // module id
  rel.writeUInt32BE(0x20, 0x10);         // section table offset (pokedex.js: relData)
  rel.writeUInt32BE(0x100, 0x20 + 4 * 8 + 0);  // section 4 (data) offset
  rel.writeUInt32BE(data.length, 0x20 + 4 * 8 + 4);
  data.copy(rel, 0x100);
  return rel;
}

// --- main.dol and the model table ------------------------------------------------------------

function buildDol(modelRows) {
  const body = Buffer.alloc(DOL_SECTION_SIZE);
  const tableAt = MODEL_TABLE_RAM - DOL_SECTION_RAM;
  modelRows.forEach((pkxEntryId, index) => body.writeUInt32BE(pkxEntryId, tableAt + index * 12 + 4));
  const dol = Buffer.alloc(DOL_SECTION_OFFSET + body.length);
  dol.writeUInt32BE(DOL_SECTION_OFFSET, 0 * 4);      // section 0 file offset
  dol.writeUInt32BE(DOL_SECTION_RAM, 0x48 + 0 * 4);  // section 0 address
  dol.writeUInt32BE(body.length, 0x90 + 0 * 4);      // section 0 size
  body.copy(dol, DOL_SECTION_OFFSET);
  return dol;
}

// --- The sprite in poke_body.fsys ------------------------------------------------------------

/** A 16x16 RGB5A3 sprite with the game's standalone-menu header (gx-texture.js decodeStandalone). */
function buildSprite() {
  const width = 16, height = 16, tile = 4;
  const pixels = Buffer.alloc(Math.ceil(width / tile) * Math.ceil(height / tile) * 32);
  let at = 0;
  for (let top = 0; top < height; top += tile) {
    for (let left = 0; left < width; left += tile) {
      for (let y = 0; y < tile; y++) {
        for (let x = 0; x < tile; x++) {
          const px = left + x, py = top + y;
          const inside = Math.hypot(px - 7.5, py - 7.5) < 7;
          // RGB5A3 with the alpha bit set: 5 bits each of red, green, blue.
          const r = inside ? 31 : 8, g = inside ? 22 : 6, b = inside ? 30 : 12;
          pixels.writeUInt16BE(0x8000 | (r << 10) | (g << 5) | b, at);
          at += 2;
        }
      }
    }
  }
  const file = Buffer.alloc(0x80 + pixels.length);
  file.writeUInt16BE(width, 0);
  file.writeUInt16BE(height, 2);
  file.writeUInt8(0x90, 0x0b);   // format code: RGB5A3
  pixels.copy(file, 0x80);
  return file;
}

// --- The file system table -------------------------------------------------------------------

function buildFst(files) {
  const count = files.length + 1;
  const strings = count * 12;
  const names = Buffer.concat(files.map(file => Buffer.from(`${file.name}\0`, 'latin1')));
  const fst = Buffer.alloc(strings + names.length);
  fst.writeUInt32BE(0x01000000, 0);   // root: directory, name 0
  fst.writeUInt32BE(count, 8);       // root entry count
  let nameAt = 0;
  files.forEach((file, index) => {
    const at = (index + 1) * 12;
    fst.writeUInt32BE(nameAt, at);                  // type 0 (file) | name offset
    fst.writeUInt32BE(file.offset, at + 4);
    fst.writeUInt32BE(file.size, at + 8);
    nameAt += Buffer.byteLength(file.name, 'latin1') + 1;
  });
  names.copy(fst, strings);
  return fst;
}

// --- The banner --------------------------------------------------------------------------------

/**
 * A 96x32 IMET banner: 0x60-byte header, then RGB5A3 pixels.
 *
 * The real disc's banner is what the launcher's Play card and the companion panel show, so the
 * fixture needs one too — without it the art pipeline has nothing to decode and a screenshot of the
 * panel proves only that the placeholder path works. The picture is drawn here rather than copied:
 * a Colosseum-style purple field with a gold ring, so it is obviously synthetic and obviously a
 * banner at a glance.
 */
function buildBanner() {
  const HEADER = 0x60, W = 96, H = 32;
  const out = Buffer.alloc(HEADER + W * H * 2);
  out.write('IMET', 0, 'latin1');
  out.writeUInt32BE(0, 4);   // string offsets: none, the launcher never reads them
  out.writeUInt32BE(0, 8);
  out.writeUInt32BE(0, 12);
  out.writeUInt32BE(0, 16);
  out.writeUInt32BE(0, 20);
  out.writeUInt32BE(HEADER, 0x1c);
  out.writeUInt32BE(0x00000000, 0x18); // format 0 (RGB5A3), no palette

  // RGB5A3: bit 15 set = opaque RGB555; otherwise RGBA3444 with a 3-bit alpha.
  const pack = (r, g, b) => 0x8000 | ((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3);
  for (let y = 0; y < H; y++) {
    for (let x = 0; x < W; x++) {
      const dx = x - 48, dy = y - 16;
      const radius = Math.sqrt(dx * dx + dy * dy * 4);
      let colour;
      if (radius > 26 && radius < 30) {
        colour = pack(226, 184, 92);            // gold ring
      } else if (radius <= 26) {
        const shade = 120 - Math.min(70, Math.round(radius * 2.2));
        colour = pack(shade + 60, shade - 10, shade + 90); // purple disc
      } else {
        const band = (y * 3) % 40;
        colour = pack(24 + band, 18, 46 + band);  // quiet field
      }
      out.writeUInt16BE(colour, HEADER + (y * W + x) * 2);
    }
  }
  return out;
}

// --- The image ---------------------------------------------------------------------------------

/**
 * Build the fixture disc.
 *
 * @returns {{ image: Buffer, files: Array<{name: string, offset: number, size: number}>, species: number }}
 */
export function buildDisc() {
  const rel = buildRel(buildRelData());
  const espeon = buildPkx({ light: [244, 226, 250], dark: [158, 104, 196] });
  const umbreon = buildPkx({ light: [96, 96, 128], dark: [24, 24, 40], scale: 1.1 });
  const shiny = buildPkx({ light: [255, 246, 190], dark: [120, 200, 210] });

  const archives = [
    { name: 'opening.bnr', data: buildBanner() },
    { name: 'common.fsys', data: fsys([{ id: 0, name: 'common_rel', type: 1, data: rel, compress: false }]) },
    { name: 'poke_body.fsys', data: fsys([{ id: 1, name: 'body001', type: 4, data: buildSprite(), compress: true }]) },
    { name: 'pkx_espeon.fsys', data: fsys([{ id: 1, name: 'espeon', type: 4, data: espeon, compress: true }]) },
    { name: 'pkx_umbreon.fsys', data: fsys([{ id: 2, name: 'umbreon', type: 4, data: umbreon, compress: true }]) },
    { name: 'pkx_rare_espeon.fsys', data: fsys([{ id: 3, name: 'rare_espeon', type: 4, data: shiny, compress: true }]) }
  ];

  const dol = buildDol([1, 2, 0]);
  let cursor = DATA_START;
  for (const archive of archives) {
    cursor = (cursor + 0x1f) & ~0x1f;
    archive.offset = cursor;
    cursor += archive.data.length;
  }
  const imageSize = (cursor + 0x1f) & ~0x1f;

  const fst = buildFst(archives.map(({ name, offset, data }) => ({ name, offset, size: data.length })));

  const image = Buffer.alloc(imageSize);
  image.write(GAME_ID, 0, 'latin1');
  image.writeUInt32BE(0xc2339f3d, 0x1c);           // GameCube magic
  image.write('POKEMON COLOSSEUM (synthetic Pokedex fixture)', 0x20, 'latin1');
  image.writeUInt8(0, 0x07);                        // revision 0
  image.writeUInt32BE(DOL_OFFSET, 0x420);
  image.writeUInt32BE(FST_OFFSET, 0x424);
  image.writeUInt32BE(fst.length, 0x428);
  image.writeUInt32BE(0, 0x2440 + 0x14);            // apploader size
  image.writeUInt32BE(0, 0x2440 + 0x18);            // apploader trailer size
  dol.copy(image, DOL_OFFSET);
  fst.copy(image, FST_OFFSET);
  for (const archive of archives) archive.data.copy(image, archive.offset);

  return {
    image,
    files: archives.map(({ name, offset, data }) => ({ name, offset, size: data.length })),
    species: SPECIES_COUNT
  };
}

export const constants = {
  SPECIES_COUNT, SPECIES_OFFSET, SPECIES_SIZE, TRAINER_POKEMON_COUNT,
  BOOT_HEADER_SIZE, DOL_OFFSET, FST_OFFSET, DATA_START, GAME_ID
};

// `node test/fixtures/make-disc.mjs [out.iso]` writes the image, so the dev server and a human
// with a hex editor can both look at the same bytes.
if (process.argv[1] && process.argv[1].endsWith('make-disc.mjs')) {
  const { writeFileSync, mkdirSync } = await import('node:fs');
  const { dirname, resolve } = await import('node:path');
  const out = resolve(process.argv[2] || new URL('../../.cache/test-disc/disc.iso', import.meta.url).pathname);
  const { image, files } = buildDisc();
  mkdirSync(dirname(out), { recursive: true });
  writeFileSync(out, image);
  console.log(`wrote ${out} (${image.length} bytes, ${files.length} files)`);
  for (const file of files) console.log(`  ${file.name}  @0x${file.offset.toString(16)}  ${file.size} bytes`);
}
