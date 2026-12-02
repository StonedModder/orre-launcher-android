// Builds the smallest HSD (sysdolphin) model that `upstream/hsd-model.js` parses and
// `upstream/model-rig.js` can pose: one joint, one shape, one material with one texture, and a
// display list of GX triangles.
//
// This is fixture-building code, not a parser: every offset below mirrors a field the vendored
// parser reads, and the comments name the field. The output is a `.pkx` blob, the format the game
// stores in `pkx_*.fsys`: a 0x40-byte wrapper whose first word is the size of the HSD DAT that
// follows it.
//
// DAT layout (all offsets in the data section are relative to the data section):
//
//   0x00  size | dataSize | relocation count | root count | reference count   (0x20 bytes)
//   ...   data section
//   ...   relocation table: u32 data offsets that hold pointers
//   ...   root table: u32 root offset + u32 name offset (relative to the string pool)
//   ...   string pool: NUL-terminated root names
//
// Only words listed in the relocation table are pointers (hsd-model.js's Dat.pointer), so every
// pointer below is registered by `pointer()`.

import { Buffer } from 'node:buffer';

const PKX_HEADER = 0x40;

// Attribute ids and kinds, as hsd-model.js names them.
const VA_POS = 9, VA_NRM = 10, VA_TEX0 = 13, VA_NULL = 0xff;
const DIRECT = 1;
const F32 = 4;
// GX_TF_RGB565: a 4x4-pixel tile of 16 big-endian 16-bit pixels.
const GX_RGB565 = 4;

// A 32x32 RGB565 texture, tile-major as the GameCube stores it: a 4-pixel checkerboard in two
// tones. Big enough and bold enough that a screenshot shows the UVs are read and the texture is
// really mapped (an 8x8 texture magnified over half a screen just blurs into a gradient), and
// still only 2 KB.
const TEXTURE_SIZE = 32;

/** Tile-major RGB565 pixels, alternating `light` and `dark` every 4 pixels. */
function texture32(light, dark) {
  const width = TEXTURE_SIZE, height = TEXTURE_SIZE, tile = 4;
  const bytes = Math.ceil(width / tile) * Math.ceil(height / tile) * 32;
  const out = Buffer.alloc(bytes);
  let at = 0;
  for (let top = 0; top < height; top += tile) {
    for (let left = 0; left < width; left += tile) {
      for (let y = 0; y < tile; y++) {
        for (let x = 0; x < tile; x++) {
          const px = left + x, py = top + y;
          const colour = ((px >> 2) + (py >> 2)) & 1 ? dark : light;
          out.writeUInt16BE(((colour[0] >> 3) << 11) | ((colour[1] >> 2) << 5) | (colour[2] >> 3), at);
          at += 2;
        }
      }
    }
  }
  return out;
}

// An octahedron: six points, eight triangles, a normal per vertex pointing away from the middle.
// Enough geometry that the result is recognisably a solid from any angle, and small enough that
// the whole fixture stays a couple of kilobytes.
function octahedron(scale) {
  const s = scale;
  const points = [[0, s, 0], [s, 0, 0], [0, 0, s], [-s, 0, 0], [0, 0, -s], [0, -s, 0]];
  const faces = [
    [0, 1, 2], [0, 2, 3], [0, 3, 4], [0, 4, 1],
    [5, 2, 1], [5, 3, 2], [5, 4, 3], [5, 1, 4]
  ];
  const vertices = [];
  for (const face of faces) {
    for (const index of face) {
      const [x, y, z] = points[index];
      const length = Math.hypot(x, y, z) || 1;
      // Hemisphere-mapped UVs, so the stripes land differently on each face.
      vertices.push({ position: [x, y, z], normal: [x / length, y / length, z / length], uv: [(x / s + 1) / 2, (z / s + 1) / 2] });
    }
  }
  return vertices;
}

/**
 * Build one parseable HSD model.
 *
 * @param {object} [options]
 * @param {number[]} [options.light]  RGB565 texture colour for the light stripes.
 * @param {number[]} [options.dark]   RGB565 texture colour for the dark stripes.
 * @param {number[]} [options.diffuse] material diffuse colour (GXColor), used when untextured.
 * @param {number} [options.scale]    radius of the octahedron in model units.
 * @returns {Buffer} a `.pkx` blob: 0x40-byte header, then the HSD DAT.
 */
export function buildPkx({ light = [236, 214, 244], dark = [146, 92, 172], diffuse = [236, 214, 244], scale = 1 } = {}) {
  const vertices = octahedron(scale);
  const pixelData = texture32(light, dark);

  // Sizes of every block, in the order they are laid out.
  const vertexSize = 12 + 12 + 8;                        // position, normal, uv: all floats
  const displayListBytes = 3 + vertices.length * vertexSize;
  const displayListSize = Math.ceil(displayListBytes / 32) * 32;
  const blocks = [
    ['scene', 16],             // scene_data: pointer to the model-set list, then that list
    ['set', 0x1c],             // HSD_ModelSet
    ['joint', 0x40],           // HSD_JObj
    ['dobj', 0x10],            // HSD_DObj
    ['mobj', 0x40],            // HSD_MObj
    ['colours', 0x10],         // HSD_MaterialColors: ambient, diffuse, specular, alpha
    ['tobj', 0x54],            // HSD_TObj (texture layer)
    ['image', 0x18],           // HSD_Image
    ['pixels', pixelData.length],
    ['pobj', 0x18],            // HSD_PObj
    ['attributes', 4 * 0x18],  // three GX attributes plus the 0xff terminator
    ['displaylist', displayListSize]
  ];

  const off = {};
  let cursor = 0;
  for (const [name, size] of blocks) {
    cursor = (cursor + 7) & ~7;
    off[name] = cursor;
    cursor += size;
  }
  const dataSize = (cursor + 15) & ~15;
  const data = Buffer.alloc(dataSize);
  const relocations = [];

  /** Write a pointer at `base + field` to `target` (both data-section offsets) and register it. */
  const pointer = (base, field, target) => {
    data.writeUInt32BE(target, base + field);
    relocations.push(base + field);
  };

  // --- scene -> model set -> joint ----------------------------------------------------
  // The scene_data root points at a slot that points at the null-terminated list of model sets
  // (open() does dat.list(dat.pointer(scene))[0]).
  pointer(off.scene, 0x00, off.scene + 0x08);  // slot -> list
  pointer(off.scene, 0x08, off.set);           // list[0] = the model set
  // off.scene + 0x0c stays 0: the list terminator.
  pointer(off.set, 0x00, off.joint);       // first joint
  // set + 0x04 (animation roots) and + 0x08 (texture animation roots) stay 0: no clips.
  pointer(off.joint, 0x10, off.dobj);      // first display object
  data.writeUInt32BE(0x03, off.joint + 0x04);      // flags: SKELETON | SKELETON_ROOT
  for (let i = 0; i < 3; i++) {
    data.writeFloatBE(1, off.joint + 0x20 + i * 4); // scale
    data.writeFloatBE(0, off.joint + 0x14 + i * 4); // rotation
    data.writeFloatBE(0, off.joint + 0x2c + i * 4); // translation
  }

  // --- display object -> material -----------------------------------------------------
  pointer(off.dobj, 0x08, off.mobj);
  pointer(off.dobj, 0x0c, off.pobj);
  // dobj + 0x04 stays 0: one display object.

  // --- material ----------------------------------------------------------------------
  data.writeUInt32BE(0, off.mobj + 0x04);          // render mode: opaque, not vertex-coloured
  pointer(off.mobj, 0x08, off.tobj);               // texture layer list
  pointer(off.mobj, 0x0c, off.colours);            // material colours
  data.set([255, 255, 255, 255], off.colours);     // ambient
  data.set([...diffuse, 255], off.colours + 4);    // diffuse
  data.set([0, 0, 0, 0], off.colours + 8);         // specular
  data.writeFloatBE(1, off.colours + 0x0c);        // alpha

  // --- texture layer -----------------------------------------------------------------
  data.writeUInt32BE(4, off.tobj + 0x0c);          // coord source: GX_TEXCOORD0
  data.writeFloatBE(1, off.tobj + 0x1c);           // scale U
  data.writeFloatBE(1, off.tobj + 0x20);           // scale V
  data.writeFloatBE(0, off.tobj + 0x28);           // translate U
  data.writeFloatBE(0, off.tobj + 0x2c);           // translate V
  data.writeUInt32BE(0, off.tobj + 0x34);          // wrap S: clamp
  data.writeUInt32BE(0, off.tobj + 0x38);          // wrap T: clamp (2 would be mirrored repeat)
  data.writeUInt8(1, off.tobj + 0x3c);             // repeat X
  data.writeUInt8(1, off.tobj + 0x3d);             // repeat Y
  data.writeUInt32BE(0, off.tobj + 0x40);          // flags: UV coords, no lightmap, no alpha colormap
  pointer(off.tobj, 0x4c, off.image);
  // tobj + 0x50 stays 0: no palette.

  // --- image -------------------------------------------------------------------------
  pointer(off.image, 0x00, off.pixels);
  data.writeUInt16BE(TEXTURE_SIZE, off.image + 0x04);  // width
  data.writeUInt16BE(TEXTURE_SIZE, off.image + 0x06);  // height
  data.writeUInt32BE(GX_RGB565, off.image + 0x08);     // format
  pixelData.copy(data, off.pixels);

  // --- primitive object ---------------------------------------------------------------
  pointer(off.pobj, 0x08, off.attributes);
  data.writeUInt16BE(0x0000, off.pobj + 0x0c);     // flags: no envelope, cull neither side
  data.writeUInt16BE(displayListSize / 32, off.pobj + 0x0e); // display list size, in 32-byte units
  pointer(off.pobj, 0x10, off.displaylist);
  // pobj + 0x14 stays 0: no envelopes.

  // --- attributes --------------------------------------------------------------------
  const attribute = (index, name, kind, components) => {
    const at = off.attributes + index * 0x18;
    data.writeUInt32BE(name, at);
    data.writeUInt32BE(kind, at + 4);
    data.writeUInt32BE(components, at + 8);
    data.writeUInt32BE(F32, at + 0x0c);
    data.writeUInt8(0, at + 0x10);                  // scale exponent: 2^-0
    data.writeUInt16BE(0, at + 0x12);               // stride: unused for direct attributes
  };
  // `components` is not a count: hsd-model.js's positionCount() reads it as a shape flag
  // (0 = 2D position / 1D texture coord / NBT normal, non-zero = 3D / 2D / NBT). So a 3D
  // position is components = 1, a 3-float normal is 0, and a 2D texture coord is 1.
  attribute(0, VA_POS, DIRECT, 1);                    // 3 floats
  attribute(1, VA_NRM, DIRECT, 0);                    // 3 floats
  attribute(2, VA_TEX0, DIRECT, 1);                   // 2 floats
  data.writeUInt32BE(VA_NULL, off.attributes + 3 * 0x18);

  // --- display list ------------------------------------------------------------------
  let at = off.displaylist;
  data.writeUInt8(0x90, at);                          // GX_TRIANGLES
  data.writeUInt16BE(vertices.length, at + 1);        // vertex count
  at += 3;
  for (const vertex of vertices) {
    for (const value of vertex.position) { data.writeFloatBE(value, at); at += 4; }
    for (const value of vertex.normal) { data.writeFloatBE(value, at); at += 4; }
    for (const value of vertex.uv) { data.writeFloatBE(value, at); at += 4; }
  }

  // --- DAT header, tables, string pool ------------------------------------------------
  const rootName = Buffer.from('scene_data\0', 'latin1');
  const stringPoolSize = (rootName.length + 3) & ~3;
  const relocationsSize = relocations.length * 4;
  const tableSize = 8;                                // one root, no references
  const total = 0x20 + dataSize + relocationsSize + tableSize + stringPoolSize;

  const dat = Buffer.alloc(total);
  dat.writeUInt32BE(total, 0x00);                     // size
  dat.writeUInt32BE(dataSize, 0x04);                  // data section size
  dat.writeUInt32BE(relocations.length, 0x08);        // relocation count
  dat.writeUInt32BE(1, 0x0c);                         // root count
  dat.writeUInt32BE(0, 0x10);                         // reference count
  data.copy(dat, 0x20);
  const relocationBase = 0x20 + dataSize;
  relocations.forEach((target, index) => dat.writeUInt32BE(target, relocationBase + index * 4));
  const table = relocationBase + relocationsSize;
  dat.writeUInt32BE(off.scene, table);                // root value
  dat.writeUInt32BE(0, table + 4);                    // root name offset into the string pool
  rootName.copy(dat, table + tableSize);

  // --- pkx wrapper --------------------------------------------------------------------
  const pkx = Buffer.alloc(PKX_HEADER + dat.length);
  pkx.writeUInt32BE(dat.length, 0);                   // hsd-model.js: open() reads this
  dat.copy(pkx, PKX_HEADER);
  return pkx;
}

export const PKX_HEADER_SIZE = PKX_HEADER;
