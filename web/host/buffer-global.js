// Injected into the bundle by esbuild (web/build.mjs: `inject`).
//
// The vendored CommonJS parsers use Node's global `Buffer` (Buffer.alloc, .from, .concat and the
// readUInt32BE/toString('latin1') family). Browsers have no such global, so this module's export
// is substituted for every free `Buffer` identifier in the bundle. It is the `buffer` package
// (feross/buffer), which is the same API on top of Uint8Array.
export { Buffer } from 'buffer';
