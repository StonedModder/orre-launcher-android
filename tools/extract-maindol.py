#!/usr/bin/env python3
"""Extract sys/main.dol from a GameCube disc image, for the decomp's orig/ folder.

    python3 tools/extract-maindol.py <disc.iso> <out-dir>

Writes <out-dir>/sys/main.dol and prints its SHA-1, so it can be compared with
config/GC6E01/config.yml's pinned hash before the build trusts it.

The disc's own header carries what is needed: the DOL's offset at 0x420, and the
file system table's offset and size at 0x424/0x428. The FST is a flat tree whose
first entry is the root directory; each entry is 12 bytes — a word holding the
type and name offset, then the data offset and size, both relative to the FST
start for files. Names are NUL-terminated and follow the table's entry array.
"""
import hashlib
import os
import struct
import sys

MAGIC = 0xC2339F3D


def main(argv):
    if len(argv) != 3:
        raise SystemExit(__doc__)
    iso_path, out_dir = argv[1], argv[2]

    with open(iso_path, "rb") as f:
        header = f.read(0x440)
        game_id = header[0:6].decode("ascii", "replace")
        magic = struct.unpack(">I", header[0x1C:0x20])[0]
        if magic != MAGIC:
            raise SystemExit("not a GameCube disc: magic %08X, expected %08X" % (magic, MAGIC))
        dol_off = struct.unpack(">I", header[0x420:0x424])[0]
        fst_off = struct.unpack(">I", header[0x424:0x428])[0]
        fst_size = struct.unpack(">I", header[0x428:0x42C])[0]
        print("disc %s  dol@0x%X  fst@0x%X (%d bytes)" % (game_id, dol_off, fst_off, fst_size))

        # Walk the FST looking for sys/main.dol. The root entry's size field is the
        # entry count, which bounds the walk.
        f.seek(fst_off)
        fst = f.read(fst_size)
        count = struct.unpack(">I", fst[8:12])[0]
        want = ("sys", "main.dol")
        # Build the path stack as the tree is walked in order.
        stack = [""]
        found = None
        for i in range(1, count):
            off = i * 12
            if off + 12 > len(fst):
                break
            word, data_off, size = struct.unpack(">III", fst[off:off + 12])
            is_dir = bool(word & 0xFF000000)
            name_off = word & 0x00FFFFFF
            if name_off >= len(fst):
                break
            end = fst.find(b"\0", name_off)
            if end < 0:
                break
            name = fst[name_off:end].decode("ascii", "replace")
            if is_dir:
                while len(stack) > 1 and len(stack) - 1 >= (word >> 24):
                    stack.pop()
                stack.append(name)
            else:
                parts = tuple(stack[1:] + [name])
                if parts == want:
                    found = (data_off, size)
                    break
        if not found:
            # Fall back to the DOL offset in the disc header, then size the DOL from its own
            # header: seven text sections and eleven data sections, each with an offset and a
            # size, so the image ends at the largest offset+size it declares.
            print("sys/main.dol not in the FST walk; sizing it from the DOL header")
            f.seek(dol_off)
            dol_head = f.read(0x100)
            end = 0
            for i in range(7):      # text: offsets at 0x00, sizes at 0x90
                o, s = struct.unpack(">II", dol_head[i * 4:i * 4 + 4] + dol_head[0x90 + i * 4:0x94 + i * 4])
                if o:
                    end = max(end, o + s)
            for i in range(11):     # data: offsets at 0x1C, sizes at 0xAC
                o, s = struct.unpack(">II", dol_head[0x1C + i * 4:0x20 + i * 4] + dol_head[0xAC + i * 4:0xB0 + i * 4])
                if o:
                    end = max(end, o + s)
            if end <= 0:
                raise SystemExit("the DOL header declares no sections")
            found = (dol_off, end)

        data_off, size = found
        f.seek(data_off)
        dol = f.read(size)

    dest = os.path.join(out_dir, "sys", "main.dol")
    os.makedirs(os.path.dirname(dest), exist_ok=True)
    with open(dest, "wb") as out:
        out.write(dol)
    print("%s  %s  %d bytes" % (hashlib.sha1(dol).hexdigest(), dest, size))


if __name__ == "__main__":
    main(sys.argv)
