#!/usr/bin/env node
// Asks the *upstream* launcher's own save reader what it thinks of a .gci file. This is the oracle
// for our fixtures: if upstream's convertGci() rejects a file, the fixture is wrong, no matter what
// our Kotlin tests say.
//
//   node tools/gci/check.mjs file.gci [--upstream /path/to/colosseum-launcher-src]
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const args = process.argv.slice(2);
const file = args[0];
if (!file) {
  console.error('usage: node tools/gci/check.mjs file.gci [--upstream DIR]');
  process.exit(2);
}
const upstream = args.includes('--upstream')
  ? args[args.indexOf('--upstream') + 1]
  : process.env.COLOSSEUM_UPSTREAM ?? resolve(here, '../../../colosseum-launcher-src');

const require = createRequire(resolve(upstream, 'package.json'));
let gci;
try {
  gci = require(resolve(upstream, 'src/gci-save.js'));
} catch (error) {
  console.error(`cannot load upstream gci-save.js from ${upstream}: ${error.message}`);
  process.exit(3);
}

const bytes = readFileSync(file);
try {
  const converted = gci.convertGci(bytes);
  console.log('ACCEPTED');
  console.log(`  name:    ${converted.name}`);
  console.log(`  title:   ${converted.title}`);
  console.log(`  trainer: ${converted.trainer}`);
  console.log(`  party:   ${converted.party.join(', ')}`);
  console.log(`  saves:   ${converted.saveCount}`);
  console.log(`  damaged: ${converted.damaged ?? 'none'}`);
  console.log(`  data:    ${converted.data.length} bytes, stat ${converted.stat.length} bytes`);
  process.exit(0);
} catch (error) {
  console.log(`REJECTED: ${error.message}`);
  process.exit(1);
}
