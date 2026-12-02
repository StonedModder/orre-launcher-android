#!/usr/bin/env python3
"""Write the disc, save and texture-pack fixtures the Android launcher's tests and emulator runs use.

Usage: python3 tools/fixtures/make_fixtures.py [TARGET_DIR]

Everything is standard library only and every byte offset is documented below, so the fixtures can
be rebuilt on any machine without the game. Outputs, in TARGET_DIR (default: `fixtures`):

  colosseum.iso            1,459,978,240-byte sparse GameCube image (GC6E01, revision 0)
  colosseum.ciso           the same disc as CISO, block size 0x8000, only non-empty blocks stored
  truncated.iso            a small image whose file table points past EOF
  pokemon_colosseum.gci    a valid 48-block (384 KiB) Colosseum save with progress
  colo-upscale-4x-test.zip a stand-in texture pack
  textures.json            version/folder/sha256/size of that zip, for a TexturePackSpec

Disc layout (offsets are file offsets of the whole image):

  0x000000  disc header, 0x440 bytes
              0x0000  game id          "GC6E01"
              0x0006  0x00, 0x07 revision 0
              0x001C  GameCube magic   0xC2339F3D (big-endian)
              0x0020  title            NUL-terminated Latin-1
              0x0420  main.dol offset  0x3000
              0x0424  FST offset       0x6000
              0x0428  FST size         0x2000
  0x002440  apploader header, 0x20 bytes
              0x0014  body size        0x1000
              0x0018  trailer size     0x40        -> apploader ends at 0x34A0
  0x003000  main.dol, 0x100-byte header + 0x2000 bytes of sections  -> ends 0x5100
  0x006000  file system table, 0x2000 bytes, 6 entries:
              root(dir, ends at 6), opening.bnr, common/(dir, ends at 6),
              common/battle.dat, common/party.dat, common/layout.bin
  0x008000  opening.bnr, 0x1860 bytes (0x60 IMET header + 96x32 RGB5A3)
  0x010000  common/battle.dat  0x4000 bytes
  0x020000  common/party.dat   0x2000 bytes
  0x030000  common/layout.bin  0x1000 bytes

  dataEnd() = 0x31000, so the 1.35 GB image is untrimmed and every file sits far inside it. The
  image is created with truncate(), so it costs no disk space on a filesystem with holes.

Save layout (GameCube memory-card file, as Dolphin exports it):

  0x00000  GCI header, 0x40 bytes
             0x00 gamecode "GC6E01"   0x06 0xFF   0x07 banner format 2
             0x08 file name "pokemon_colosseum" (32 bytes, NUL padded)
             0x28 write time, seconds since 2000-01-01 (big-endian)
             0x2C icon address 0x40   0x30 icon format 0x5555   0x32 icon speed 0xAAAA
             0x34 permissions 0x1C    0x36 first block 5        0x38 block count 48
             0x3C comment address 0 (Colosseum's save has no comment)
  0x00040  save data, 48 x 0x2000 = 0x60000 bytes
             0x06000 + i * 0x1E000  the game's three save copies, each scrambled against the
                                    SHA-1 it keeps at 0x1DFEC, header checksum word at 0x0C
             0x00078  trainer name (10 UTF-16BE code units)
             0x000A8  party: 6 slots of 0x138 bytes, species at +0x00, nickname at +0x2E

  The file is 0x60040 = 393,280 bytes. It is *not* 64 KiB: the card block is 8 KiB and the save
  takes 48 of them, which is why the game needs a 59-block card.

Texture pack (the real pack keeps the same folder and prefix):

  mods/textures/colo-upscale-4x/tex1_64x64_<name>.png   (fake PNG bytes, a few files)
  README.txt                                            (outside the pack folder, must be ignored)
"""

import datetime
import hashlib
import json
import os
import struct
import sys
import zipfile

SECTOR = 0x8000
DISC_SIZE = 1_459_978_240  # a GameCube disc, 1.35 GiB
HEADER_SIZE = 0x440
APP_HEADER = 0x2440
APP_BODY = 0x1000
APP_TRAILER = 0x40
DOL_OFFSET = 0x3000
DOL_BYTES = 0x2000
FST_OFFSET = 0x6000
FST_BYTES = 0x2000
BANNER_OFFSET = 0x8000
BANNER_BYTES = 0x1860
FILE_OFFSETS = {
    "common/battle.dat": (0x10000, 0x4000),
    "common/party.dat": (0x20000, 0x2000),
    "common/layout.bin": (0x30000, 0x1000),
}
DATA_END = 0x31000

GAME_ID = "GC6E01"
GCI_HEADER = 0x40
BLOCK = 0x2000
BLOCKS = 48
SAVE_SIZE = BLOCK * BLOCKS
SLOT_START = 0x6000
SLOT_SIZE = 0x1E000
SCRAMBLED_START = 0x18
HASHED = 0x1DFD8
HASH = 0x1DFEC
TRAINER = 0x78
PARTY = 0xA8
POKEMON = 0x138
NICKNAME = 0x2E
CONSOLE_EPOCH = 946_684_800  # 2000-01-01T00:00:00Z, in seconds

PACK_FOLDER = "colo-upscale-4x"
PACK_PREFIX = "mods/textures/%s/" % PACK_FOLDER


def say(text):
    print(text, flush=True)


# Disc ----------------------------------------------------------------------


def banner():
    """0x1860 bytes: IMET magic, 0x60-byte header, then a 96x32 RGB5A3 image."""
    out = bytearray(BANNER_BYTES)
    out[0:4] = b"IMET"
    struct.pack_into(">I", out, 0x08, 0x60)  # game name offset, unused by the launcher
    for y in range(32):
        for x in range(96):
            red = x * 31 // 95
            green = y * 31 // 31
            blue = (95 - x) * 31 // 95
            value = 0x8000 | (red << 10) | (green << 5) | blue
            struct.pack_into(">H", out, 0x60 + (y * 96 + x) * 2, value)
    return out


def fst():
    """The file table: a count at 0x08, 12-byte entries, then the names."""
    out = bytearray(FST_BYTES)
    names = bytearray()

    def add_name(text):
        offset = len(names)
        names.extend(text.encode("latin-1") + b"\x00")
        return offset

    entries = [
        (1 << 24, 0, 6),  # root directory: an empty name, and where it ends
        (add_name("opening.bnr"), BANNER_OFFSET, BANNER_BYTES),
        ((1 << 24) | add_name("common"), 0, 6),
    ]
    for short_name, path in [
        ("battle.dat", "common/battle.dat"),
        ("party.dat", "common/party.dat"),
        ("layout.bin", "common/layout.bin"),
    ]:
        offset, size = FILE_OFFSETS[path]
        entries.append((add_name(short_name), offset, size))
    count = len(entries)
    struct.pack_into(">I", out, 8, count)
    for index, (word, offset, size) in enumerate(entries):
        struct.pack_into(">III", out, index * 12, word, offset, size)
    out[count * 12:count * 12 + len(names)] = names
    return out


def disc_header(fst_offset=FST_OFFSET, fst_size=FST_BYTES):
    header = bytearray(HEADER_SIZE)
    header[0:6] = GAME_ID.encode("latin-1")
    struct.pack_into(">I", header, 0x1C, 0xC2339F3D)
    title = "Pokémon Colosseum".encode("latin-1")
    header[0x20:0x20 + len(title)] = title
    struct.pack_into(">I", header, 0x420, DOL_OFFSET)
    struct.pack_into(">I", header, 0x424, fst_offset)
    struct.pack_into(">I", header, 0x428, fst_size)
    return header


def apploader_header():
    header = bytearray(0x20)
    struct.pack_into(">I", header, 0x14, APP_BODY)
    struct.pack_into(">I", header, 0x18, APP_TRAILER)
    return header


def main_dol():
    dol = bytearray(0x100 + DOL_BYTES)
    struct.pack_into(">I", dol, 0x00, 0x100)  # section 1 file offset
    struct.pack_into(">I", dol, 0x90, DOL_BYTES)  # section 1 size
    dol[0x100:0x108] = b"\x7fDOL\x00\x00\x00\x01"
    return dol


def write_iso(path):
    """A sparse 1.35 GB image with the header, boot files, a file table and four files."""
    with open(path, "wb") as image:
        image.truncate(DISC_SIZE)
        image.seek(0)
        image.write(disc_header())
        image.seek(APP_HEADER)
        image.write(apploader_header())
        image.seek(APP_HEADER + 0x20)
        image.write(bytes(APP_BODY + APP_TRAILER))
        image.seek(DOL_OFFSET)
        image.write(main_dol())
        image.seek(FST_OFFSET)
        image.write(fst())
        image.seek(BANNER_OFFSET)
        image.write(banner())
        for name, (offset, size) in FILE_OFFSETS.items():
            image.seek(offset)
            image.write(bytes([0x30 + len(name)]) * size)
    return path


def write_ciso(iso_path, ciso_path, block_size=0x8000):
    """Header, one byte of map per block, then the blocks that hold data, in order."""
    used = set(range(0, 1))  # the header is always stored
    for start, length in [
        (APP_HEADER, 0x20 + APP_BODY + APP_TRAILER),
        (DOL_OFFSET, 0x100 + DOL_BYTES),
        (FST_OFFSET, FST_BYTES),
        (BANNER_OFFSET, BANNER_BYTES),
    ] + list(FILE_OFFSETS.values()):
        first = start // block_size
        last = (start + length - 1) // block_size
        used.update(range(first, last + 1))
    used = sorted(used)

    header = bytearray(0x8000)
    header[0:4] = b"CISO"
    struct.pack_into("<I", header, 4, block_size)
    header[8] = 1  # zlib, which is what the launcher's reader requires
    for index, block in enumerate(used):
        header[8 + block] = 1
    with open(iso_path, "rb") as iso, open(ciso_path, "wb") as out:
        out.write(header)
        for block in used:
            iso.seek(block * block_size)
            chunk = iso.read(block_size)
            if len(chunk) < block_size:
                chunk += bytes(block_size - len(chunk))
            out.write(chunk)
    return ciso_path


def write_truncated(path):
    """A small image whose file table is far past the end of the file."""
    with open(path, "wb") as image:
        image.write(disc_header(fst_offset=0x7000_0000, fst_size=FST_BYTES))
        image.seek(0x1000)
        image.write(b"\x00" * 0x1000)
    return path


# Save ----------------------------------------------------------------------


def sha1(data):
    return hashlib.sha1(data).digest()


def put_u32(buffer, offset, value):
    struct.pack_into(">I", buffer, offset, value & 0xFFFFFFFF)


def put_text(buffer, offset, text):
    encoded = text.encode("utf-16-be")
    buffer[offset:offset + len(encoded)] = encoded


def slot_body(count, trainer, party, valid_hash=True):
    """One of the game's three save copies, scrambled as the game stores it."""
    plain = bytearray(SLOT_SIZE)
    plain[0] = 1
    plain[1] = 1
    put_u32(plain, 4, count)
    put_u32(plain, 0x0C, 0)
    put_text(plain, TRAINER, trainer)
    for index, nickname in enumerate(party):
        at = PARTY + index * POKEMON
        struct.pack_into(">H", plain, at, index + 1)
        put_text(plain, at + NICKNAME, nickname)

    digest = sha1(bytes(plain[:HASHED]))
    stored = bytearray(plain)
    key = bytes(byte ^ 0xFF for byte in digest)
    offset = SCRAMBLED_START
    while offset < HASHED:
        chunk = bytes(a ^ b for a, b in zip(plain[offset:offset + 20], key))
        stored[offset:offset + 20] = chunk
        key = sha1(chunk)
        offset += 20
    if valid_hash:
        stored[HASH:HASH + 20] = digest
    total = 0
    for word in range(8):
        total += struct.unpack_from(">I", stored, word * 4)[0]
    put_u32(stored, 0x0C, (-total) & 0xFFFFFFFF)
    return stored


def write_gci(path, modified=None):
    modified = modified or datetime.datetime(2026, 11, 8, 12, 0, tzinfo=datetime.timezone.utc)
    header = bytearray(GCI_HEADER)
    header[0:6] = GAME_ID.encode("latin-1")
    header[6] = 0xFF
    header[7] = 2
    header[8:8 + 18] = b"pokemon_colosseum\x00"
    put_u32(header, 0x28, max(0, int(modified.timestamp()) - CONSOLE_EPOCH))
    put_u32(header, 0x2C, 0x40)
    struct.pack_into(">H", header, 0x30, 0x5555)
    struct.pack_into(">H", header, 0x32, 0xAAAA)
    header[0x34] = 0x1C
    struct.pack_into(">H", header, 0x36, 5)
    struct.pack_into(">H", header, 0x38, BLOCKS)
    struct.pack_into(">H", header, 0x3A, 0xFFFF)

    body = bytearray(SAVE_SIZE)
    slots = [
        (3, ("ESPEON", "UMBREON")),
        (7, ("ESPEON", "UMBREON", "SUICUNE")),
        (5, ("ESPEON", "UMBREON", "SUICUNE", "ENTEI")),
    ]
    for index, (count, party) in enumerate(slots):
        body[SLOT_START + index * SLOT_SIZE:SLOT_START + (index + 1) * SLOT_SIZE] = slot_body(
            count, "CHASE", party
        )
    with open(path, "wb") as save:
        save.write(header)
        save.write(body)
    return path


# Texture pack --------------------------------------------------------------


def write_pack(path):
    entries = {
        PACK_PREFIX + "tex1_64x64_8a1b2c3d4e5f6a7b_0.png": b"\x89PNG\r\n\x1a\n" + bytes(2048),
        PACK_PREFIX + "tex1_64x64_9f8e7d6c5b4a3928_0.png": b"\x89PNG\r\n\x1a\n" + bytes(1024),
        PACK_PREFIX + "tex1_128x128_00112233445566_0.dds": b"DDS " + bytes(4096),
        "README.txt": b"Stand-in for the 2 GB pack; not part of it.",
    }
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as pack:
        for name, data in entries.items():
            pack.writestr(name, data)
    return path


def main(argv):
    target = argv[1] if len(argv) > 1 else "fixtures"
    os.makedirs(target, exist_ok=True)

    iso = write_iso(os.path.join(target, "colosseum.iso"))
    say("wrote %s (%d bytes, sparse; dataEnd 0x%X)" % (iso, DISC_SIZE, DATA_END))
    ciso = write_ciso(iso, os.path.join(target, "colosseum.ciso"))
    say("wrote %s (%d bytes, block size 0x8000)" % (ciso, os.path.getsize(ciso)))
    truncated = write_truncated(os.path.join(target, "truncated.iso"))
    say("wrote %s (%d bytes, file table past EOF)" % (truncated, os.path.getsize(truncated)))
    gci = write_gci(os.path.join(target, "pokemon_colosseum.gci"))
    say("wrote %s (%d bytes, 48 blocks)" % (gci, os.path.getsize(gci)))
    pack = write_pack(os.path.join(target, "colo-upscale-4x-test.zip"))
    with open(pack, "rb") as data:
        digest = hashlib.sha256(data.read()).hexdigest()
    descriptor = {
        "version": "2026.11.03-test",
        "folder": PACK_FOLDER,
        "file": os.path.basename(pack),
        "sha256": digest,
        "size": os.path.getsize(pack),
    }
    with open(os.path.join(target, "textures.json"), "w") as out:
        json.dump(descriptor, out, indent=2)
        out.write("\n")
    say("wrote %s (sha256 %s…)" % (pack, digest[:12]))
    say("wrote %s" % os.path.join(target, "textures.json"))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
