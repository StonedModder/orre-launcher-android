#!/usr/bin/env node
// Unit proof for the disc path, in Node, using the vendored parsers as they ship.
//
//     node web/test/unit-pokedex.mjs
//
// disc.js, fsys.js and pokedex.js only need node:fs and node:zlib, both of which Node has, so this
// test runs the *vendored* pokedex.js against the fixture image on disk with no shim in the way.
// That separates two questions the browser harness answers together:
//
//   * here: did the parsers read the disc correctly? (FST, FSYS, LZSS, the REL's section-4 tables,
//     the message table, the model table in main.dol, sprite PNGs)
//   * in web/test/run.mjs: does the shim feed them the same bytes through ColoHost, and does
//     three.js draw the result?
//
// So a red run here is a parser/fixture problem, and a red run there is a bridge problem.

import { createRequire } from 'node:module';
import { mkdirSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { buildDisc, constants } from './fixtures/make-disc.mjs';

const require = createRequire(import.meta.url);
const pokedex = require('../upstream/pokedex.js');
const { Disc, parseFst } = require('../upstream/disc.js');
const fsys = require('../upstream/fsys.js');

const here = dirname(fileURLToPath(import.meta.url));
const work = join(here, '../.cache/test-disc');
mkdirSync(work, { recursive: true });
const DISC = join(work, 'disc.iso');

let checks = 0;
let failures = 0;
const check = (ok, label, detail = '') => {
  checks++;
  if (!ok) failures++;
  console.log(`${ok ? 'ok  ' : 'FAIL'}  ${label}${detail ? `  — ${detail}` : ''}`);
};

// --- The image ---------------------------------------------------------------------------------

const { image, files } = buildDisc();
writeFileSync(DISC, image);
check(buildDisc().image.equals(image), 'the image builder is deterministic');
check(image.readUInt32BE(0x1c) === 0xc2339f3d, 'GameCube magic at 0x1c');
check(image.toString('latin1', 0, 6) === 'GC6E01', 'game id is GC6E01', image.toString('latin1', 0, 6));
check(image.length > 1024 * 1024, 'the image is big enough to hold the real tables', `${image.length} bytes`);

// --- FST ----------------------------------------------------------------------------------------

const disc = new Disc(DISC);
try {
  check(disc.gameId === 'GC6E01', 'disc.js reads the game id');
  check(disc.files.size === files.length, 'the FST lists every file', `${disc.files.size} files`);
  for (const file of files) {
    const entry = disc.files.get(file.name);
    check(Boolean(entry) && entry.offset === file.offset && entry.size === file.size, `FST entry for ${file.name}`, entry ? `@0x${entry.offset.toString(16)} ${entry.size} bytes` : 'missing');
  }
  check(disc.dataEnd() <= image.length, 'dataEnd() fits inside the image', `${disc.dataEnd()} <= ${image.length}`);
  check(disc.storedSize(disc.dataEnd()) === disc.dataEnd(), 'an uncompressed image stores what it needs', `${disc.storedSize(disc.dataEnd())}`);

  // A hash map made from the same bytes must agree with the parser (guards against a stale read).
  const parsed = parseFst(disc.read(disc.read(0, 0x440).readUInt32BE(0x424), disc.read(0, 0x440).readUInt32BE(0x428)));
  check(parsed.size === disc.files.size, 'parseFst() and the Disc agree on the file count');

  // --- FSYS + LZSS ---------------------------------------------------------------------------
  const common = fsys.entries(disc.file('common.fsys'));
  check(common.length === 1 && common[0].name === 'common_rel', 'common.fsys holds common_rel', common.map(entry => entry.name).join(','));
  check(common[0].data().length === common[0].data().length, 'common_rel reads twice the same length');

  const body = fsys.entries(disc.file('poke_body.fsys'));
  check(body.length === 1 && body[0].id === 1, 'poke_body.fsys holds one sprite entry', JSON.stringify(body.map(entry => [entry.id, entry.name])));
  const sprite = body[0].data();
  check(sprite.length === 0x80 + 16 * 16 * 2, 'the sprite entry decompresses to a header plus pixels', `${sprite.length} bytes`);
  check(sprite[0x0b] === 0x90, 'the sprite says RGB5A3 (format code 0x90)', `0x${sprite[0x0b].toString(16)}`);

  // LZSS is only believable if a compressed archive and its bytes agree with the source data.
  const espeonFsys = fsys.entries(disc.file('pkx_espeon.fsys'));
  check(espeonFsys.length === 1 && espeonFsys[0].id === 1, 'pkx_espeon.fsys holds entry id 1', JSON.stringify(espeonFsys.map(entry => entry.id)));
  check(espeonFsys[0].data().readUInt32BE(0) === espeonFsys[0].data().length - 0x40, 'the decompressed pkx declares its DAT size correctly');
} finally {
  disc.close();
}

// --- The Pokédex ---------------------------------------------------------------------------------

const dex = pokedex.create();
const species = dex.list(DISC);
check(species.length === constants.SPECIES_COUNT, `${constants.SPECIES_COUNT} species`, `${species.length}`);
check(species.every((entry, index) => index === 0 || species[index - 1].national <= entry.national), 'sorted by national number');

const byNational = new Map(species.map(entry => [entry.national, entry]));
const bulbasaur = byNational.get(1);
check(bulbasaur.name === 'Bulbasaur', 'names come from the message table (displayName casing)', bulbasaur.name);
check(bulbasaur.height === `1'00"`, 'height is formatted from the row', bulbasaur.height);
check(bulbasaur.weight === '5.0 lbs', 'weight is formatted from the row', bulbasaur.weight);
check(bulbasaur.abilities.length === 1 && bulbasaur.abilities[0] === 'Synchronize', 'abilities resolve through the message table', JSON.stringify(bulbasaur.abilities));
check(JSON.stringify(bulbasaur.evolutions) === JSON.stringify([2]), 'evolutions are renumbered to national ids', JSON.stringify(bulbasaur.evolutions));
check(bulbasaur.types.length === 2, 'two types', JSON.stringify(bulbasaur.types));
check(bulbasaur.stats.length === 6, 'six stats', JSON.stringify(bulbasaur.stats));
check(typeof bulbasaur.sprite === 'string' && bulbasaur.sprite.startsWith('data:image/png;base64,'), 'the sprite is a PNG data URL');
const png = Buffer.from(bulbasaur.sprite.split(',')[1], 'base64');
check(png.subarray(0, 8).equals(Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a])), 'the sprite has the PNG signature');
check(png.readUInt32BE(16) === 16 && png.readUInt32BE(20) === 16, 'the sprite PNG is 16x16', `${png.readUInt32BE(16)}x${png.readUInt32BE(20)}`);
// A PNG built by pokedex.js is only valid if zlib.deflateSync and crc32 both worked; Node's own
// inflate is the referee.
const { inflateSync } = require('node:zlib');
const idatAt = png.indexOf('IDAT');
const idatLength = png.readUInt32BE(idatAt - 4);
const pixels = inflateSync(png.subarray(idatAt + 4, idatAt + 4 + idatLength));
check(pixels.length === (16 * 4 + 1) * 16, 'the sprite PNG holds 16 filter+RGBA rows', `${pixels.length} bytes`);

// --- Status classification ------------------------------------------------------------------------

const counts = {};
for (const entry of species) counts[entry.status.kind] = (counts[entry.status.kind] || 0) + 1;
check(counts.shadow === 2, 'two species are Shadow Pokémon (trainer rows with the shadow flag)', String(counts.shadow));
check(counts.gift === 4, 'four species are gifts (the game\'s own gift table)', String(counts.gift));
check(counts.evolve === 1, 'one species is reachable by evolving a Shadow Pokémon', String(counts.evolve));
check(counts.battle === 2, 'two species are on trainers\' teams only', String(counts.battle));
check(counts.hidden === 404, 'the rest are hidden on the disc', String(counts.hidden));
check(byNational.get(2).status.kind === 'shadow' && byNational.get(2).status.locked === false, 'a Shadow Pokémon is obtainable', byNational.get(2).status.note);
check(byNational.get(3).status.kind === 'evolve' && /Evolve Ivysaur/.test(byNational.get(3).status.note || ''), 'the evolution note names its predecessor', byNational.get(3).status.note);
check(byNational.get(5).status.kind === 'hidden' && byNational.get(5).status.locked === true, 'an unseen species is locked', byNational.get(5).status.note);

// --- Forms and models -------------------------------------------------------------------------------

const espeon = byNational.get(196);
check(espeon.name === 'Espeon', 'national 196 is Espeon', espeon.name);
check(JSON.stringify(espeon.forms.map(form => form.id)) === JSON.stringify(['espeon', 'rare_espeon']), 'its forms are its own model and its shiny', JSON.stringify(espeon.forms));
const umbreon = byNational.get(197);
check(JSON.stringify(umbreon.forms.map(form => form.id)) === JSON.stringify(['umbreon']), 'Umbreon has one model', JSON.stringify(umbreon.forms));
check(bulbasaur.forms.length === 0, 'a species with no model has no forms');

const model = dex.model(DISC, 196, 'espeon');
check(model.shapes.length === 1 && model.joints.length === 1, 'the model parses through pokedex.js', `${model.joints.length} joint, ${model.shapes.length} shape`);
check(model.textures.length === 1, 'the model carries its texture');
const shiny = dex.model(DISC, 196, 'rare_espeon');
const samePixels = shiny.textures[0].rgba.length === model.textures[0].rgba.length
  && Buffer.from(shiny.textures[0].rgba).equals(Buffer.from(model.textures[0].rgba));
check(!samePixels, 'the shiny form is a different model (texture included)');

let refused = null;
try { dex.model(DISC, 1, 'default'); } catch (error) { refused = error.message; }
check(/no such model/.test(refused || ''), 'asking for a model a species does not have is refused clearly', refused || '');
refused = null;
try { dex.model(DISC, 196, 'rare_umbreon'); } catch (error) { refused = error.message; }
check(/no such model/.test(refused || ''), 'a form that is not on the disc is refused', refused || '');

// --- A disc that is not ours ---------------------------------------------------------------------

const badPath = join(work, 'garbage.iso');
writeFileSync(badPath, Buffer.alloc(64 * 1024, 0xff));
let badError = null;
try { pokedex.create().list(badPath); } catch (error) { badError = error.message; }
check(/file table appears to be damaged/.test(badError || ''), 'a corrupt image is refused with the parser\'s own message', badError || '');

console.log('');
console.log(`${failures ? 'FAIL' : 'PASS'}  ${checks - failures}/${checks} checks (image: ${image.length} bytes, ${files.length} files)`);
if (failures) process.exit(1);
