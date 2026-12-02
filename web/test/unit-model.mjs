#!/usr/bin/env node
// Unit proof for the model path, in Node against the vendored parser directly.
//
//     node web/test/unit-model.mjs
//
// hsd-model.js has no Node dependencies (only gx-texture.js), so Node can require the vendored
// copy as it is. This test feeds it the byte fixture from fixtures/hsd.mjs and checks the *exact*
// geometry that comes back: a real octahedron, not "something non-empty". It is the test that
// catches an offset the browser harness would only show as an odd-looking shape: a wrong stride,
// a wrong attribute component flag or a mis-relocated pointer all fail here first.
//
// It also states what the fixture cannot prove: it has no animation tracks, so parseClip is
// expected to refuse it, and nothing here claims to exercise the game's real models.

import { createRequire } from 'node:module';
import { buildPkx } from './fixtures/hsd.mjs';

const require = createRequire(import.meta.url);
const hsd = require('../upstream/hsd-model.js');
const gx = require('../upstream/gx-texture.js');

let checks = 0;
let failures = 0;
const check = (ok, label, detail = '') => {
  checks++;
  if (!ok) failures++;
  console.log(`${ok ? 'ok  ' : 'FAIL'}  ${label}${detail ? `  — ${detail}` : ''}`);
};

const round = value => Math.round(value * 1000) / 1000;
const near = (a, b, tolerance = 1e-4) => Math.abs(a - b) <= tolerance;

// --- The bytes ---------------------------------------------------------------------------------

const pkx = buildPkx();
const datSize = pkx.readUInt32BE(0);
check(pkx.length === 0x40 + datSize, 'the pkx wrapper declares the DAT size it carries', `${pkx.length} bytes, DAT ${datSize}`);
check(pkx.length > 0x100 && pkx.length < 0x1000, 'the fixture model is small', `${pkx.length} bytes`);

// --- The parse ---------------------------------------------------------------------------------

const model = hsd.parseModel(pkx);
check(model.joints.length === 1, 'one joint', `${model.joints.length}`);
check(model.joints[0].parent === -1, 'the joint is a root', `parent ${model.joints[0].parent}`);
check(model.joints[0].classicalScale === false, 'classical scale off');
check(model.shapes.length === 1, 'one shape', `${model.shapes.length}`);
check(model.materials.length === 1, 'one material');
check(model.textures.length === 1, 'one texture', model.textures.map(texture => `${texture.width}x${texture.height}`).join(','));

const shape = model.shapes[0];
check(shape.position.length === 24 * 3, '24 vertices', `${shape.position.length / 3}`);
check(shape.index.length === 24, '24 indices (8 triangles, no sharing)', `${shape.index.length}`);
check(shape.drawIndex.length === 24, 'every vertex carries its draw index');
check(shape.material === 0, 'the shape uses material 0');
check(shape.doubleSided === true, 'culling off, so both sides draw (PObj flags 0)');
check(shape.color === null, 'no vertex colours');

// --- The geometry ------------------------------------------------------------------------------
//
// The builder's octahedron: poles at (0,±1,0) and four equator points, eight faces, and the
// parser reverses the winding for WebGL. So every triangle has exactly one pole and two equator
// vertices, and the set of distinct vertices is exactly the six points.

const points = [];
for (let at = 0; at < shape.position.length; at += 3) points.push([shape.position[at], shape.position[at + 1], shape.position[at + 2]].map(round));

const expected = ['0,1,0', '1,0,0', '0,0,1', '-1,0,0', '0,0,-1', '0,-1,0'];
const distinct = [...new Set(points.map(point => point.join(',')))].sort();
check(JSON.stringify(distinct.sort()) === JSON.stringify(expected.sort()), 'the vertices are the six octahedron points', distinct.join(' '));

let poles = 0;
let equatorOnly = 0;
let degenerate = 0;
for (let at = 0; at < shape.index.length; at += 3) {
  const triangle = [0, 1, 2].map(offset => points[shape.index[at + offset]]);
  const rising = triangle.filter(point => Math.abs(point[1]) === 1).length;
  if (rising === 1) poles++;
  if (rising === 0) equatorOnly++;
  const [a, b, c] = triangle;
  const area = Math.abs((b[0] - a[0]) * (c[2] - a[2]) - (c[0] - a[0]) * (b[2] - a[2]));
  if (area === 0 && !(a[1] === b[1] && b[1] === c[1])) degenerate++;
}
check(poles === 8, 'eight faces, each with one pole', `${poles} of 8`);
check(equatorOnly === 0, 'no face lies in the equator plane', `${equatorOnly}`);
check(degenerate === 0, 'no degenerate faces', `${degenerate}`);

// Normals: unit length, pointing away from the middle (smooth-shaded, as the fixture builds them).
let unitNormals = 0;
for (let at = 0; at < shape.normal.length; at += 3) {
  const length = Math.hypot(shape.normal[at], shape.normal[at + 1], shape.normal[at + 2]);
  if (near(length, 1, 1e-3)) unitNormals++;
}
check(unitNormals === 24, 'all normals are unit length', `${unitNormals}/24`);

// UVs stay inside the unit square: proof the TEX0 attribute was read as 2D floats, not one.
let insideUv = 0;
for (let at = 0; at < shape.uv.length; at += 2) {
  const [u, v] = [shape.uv[at], shape.uv[at + 1]];
  if (u >= -1e-6 && u <= 1 + 1e-6 && v >= -1e-6 && v <= 1 + 1e-6) insideUv++;
}
check(insideUv === 24, 'all UVs are inside [0,1]', `${insideUv}/24`);
check(new Set(Array.from({ length: 24 }, (_, i) => `${shape.uv[i * 2]},${shape.uv[i * 2 + 1]}`)).size > 3, 'the UVs vary across the model');

// --- The material and the texture ---------------------------------------------------------------

const material = model.materials[0];
check(material.texture === 0, 'the material points at texture 0');
check(material.source === 0, 'texture coords from GX_TEXCOORD0');
check(material.alpha === 1 && material.translucent === false, 'opaque');
check(JSON.stringify(material.diffuse.map(round)) === JSON.stringify([0.925, 0.839, 0.957]), 'diffuse colour read from the material colours block', material.diffuse.map(round).join(','));
check(material.translate[0] === 0 && material.scale[0] === 1, 'texture translate/scale read');

const texture = model.textures[0];
check(texture.width === 32 && texture.height === 32, 'the texture is 32x32', `${texture.width}x${texture.height}`);
check(texture.rgba.length === 32 * 32 * 4, 'the texture decodes to RGBA', `${texture.rgba.length} bytes`);
check(texture.rgba[3] === 255, 'pixels are opaque', `alpha ${texture.rgba[3]}`);
// RGB565 of (236,214,244): r=29,g=53,b=30 -> (239,215,247) back.
check(texture.rgba[0] === 239 && texture.rgba[1] === 215 && texture.rgba[2] === 247, 'the first pixel round-trips through RGB565', `${texture.rgba[0]},${texture.rgba[1]},${texture.rgba[2]}`);
const colours = new Set();
for (let at = 0; at < texture.rgba.length; at += 4) colours.add(`${texture.rgba[at]},${texture.rgba[at + 1]},${texture.rgba[at + 2]}`);
check(colours.size === 2, 'the fixture texture has the two stripes it was built with', `${colours.size} colours`);

// --- Draw table and animations ------------------------------------------------------------------

check(model.draw.length === 1, 'one draw entry', `${model.draw.length}`);
check(model.draw[0].parts.length === 1 && model.draw[0].parts[0].joint === 0 && model.draw[0].parts[0].weight === 1, 'the draw entry is joint 0 at full weight', JSON.stringify(model.draw[0]));
check(model.draw[0].node === null, 'not skinned to a skeleton');
check(model.animations.length === 0, 'the fixture carries no animation, and the parser says so', JSON.stringify(model.animations));

let refused = null;
try { hsd.parseClip(pkx, 0); } catch (error) { refused = error.message; }
check(refused !== null, 'parseClip refuses a model with no clips', refused || '');

// --- Two builders, one byte stream ---------------------------------------------------------------

check(buildPkx().equals(pkx), 'the builder is deterministic (same bytes twice)');

// A model with a different radius still parses, which is what the other two pkx files rely on.
const big = hsd.parseModel(buildPkx({ scale: 2 }));
const biggest = Math.max(...Array.from(big.shapes[0].position).map(Math.abs));
check(near(biggest, 2, 1e-4), 'a different radius parses to a bigger model', `max |coordinate| ${round(biggest)}`);

// gx-texture is exercised through the model, but check the tile maths directly too.
check(gx.textureSize(4, 8, 8) === 128, 'RGB565 8x8 is 128 bytes of tiles', `${gx.textureSize(4, 8, 8)}`);
check(gx.textureSize(4, 32, 32) === 2048, 'RGB565 32x32 is 2048 bytes of tiles', `${gx.textureSize(4, 32, 32)}`);
check(gx.textureSize(14, 8, 8) === 32, 'CMPR 8x8 is 32 bytes of tiles');

console.log('');
console.log(`${failures ? 'FAIL' : 'PASS'}  ${checks - failures}/${checks} checks (model bytes: ${pkx.length}, DAT: ${datSize})`);
if (failures) process.exit(1);
