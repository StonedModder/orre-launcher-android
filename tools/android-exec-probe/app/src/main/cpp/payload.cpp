// Exists only to be a real .so in lib/<abi>/ that the linker maps executable, so the probe can ask
// whether the same file may be mapped executable a second time at a fixed address.
extern "C" int probe_payload_marker() { return 0x434f4c4f; }
