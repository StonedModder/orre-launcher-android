#!/usr/bin/env python3
# /// script
# requires-python = ">=3.10"
# dependencies = ["unicorn==2.1.4"]
# ///
"""Verify the linked ARM scratch allocator with the GameCube address occupied.

uv run --script tools/test_armv7_scratch.py build/libsms_port.so --nm <ndk>/bin/llvm-nm

The Thor can map a read-only framework file over 0xE0000000. Run the linked
GSscratch initialization and allocation in that layout and exercise a CPU store
through the returned pointer, as GSgfxInit does for its three scratch blocks.
"""
from __future__ import annotations

import argparse
from pathlib import Path
import struct
import subprocess

from unicorn import UC_ERR_WRITE_PROT, UC_PROT_READ, UcError  # pyright: ignore[reportMissingImports]
from unicorn.arm_const import (  # pyright: ignore[reportMissingImports]
    UC_ARM_REG_LR, UC_ARM_REG_PC, UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_SP,
)

from test_armv7_anim_rate import BASE, STACK, STACK_SIZE, map_arm_core

FRAMEWORK = 0xE0000000
BLOCK = 0x200
BLOCKS = 32
INIT, ALLOC, CONTAINS = 'GSscratchInit', 'GSscratchAlloc', 'GSscratchIsPtr'


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('core', type=Path)
    ap.add_argument('--nm', default='llvm-nm')
    args = ap.parse_args()
    uc, symbols = map_arm_core(args.core, args.nm, {INIT, ALLOC, CONTAINS, 'LCEnable'})
    # The only runtime binding this path needs is the port's own SDK shim.
    readelf = Path(args.nm).with_name('llvm-readelf')
    relocs = subprocess.check_output([str(readelf), '-rW', str(args.core)], text=True)
    slots = [int(f[0], 16) for line in relocs.splitlines() if len(f := line.split()) >= 5
             and f[2] == 'R_ARM_JUMP_SLOT' and f[4] == 'LCEnable']
    assert len(slots) == 1, 'expected an LCEnable PLT binding'
    uc.mem_write(BASE + slots[0], struct.pack('<I', symbols['LCEnable']))
    uc.mem_map(0x80400000, 0x100000)  # Pinned game data, including scratch records.
    uc.mem_map(FRAMEWORK, 0x10000, UC_PROT_READ)
    sentinel = b'framework mapping'
    uc.mem_write(FRAMEWORK, sentinel)
    store = STACK + 0x100
    uc.mem_write(store, struct.pack('<II', 0xE5801000, 0xE12FFF1E))  # str r1,[r0]; bx lr

    def call(address: int, r0: int = 0, r1: int = 0) -> int:
        for reg, val in ((UC_ARM_REG_SP, STACK + STACK_SIZE // 2),
                         (UC_ARM_REG_LR, STACK), (UC_ARM_REG_R0, r0),
                         (UC_ARM_REG_R1, r1)):
            uc.reg_write(reg, val)
        uc.emu_start(address, STACK, count=16000)
        assert uc.reg_read(UC_ARM_REG_PC) == STACK, f'ARM call did not return: {address:#x}'
        return uc.reg_read(UC_ARM_REG_R0)

    assert call(symbols[INIT]) == 1
    ptr = call(symbols[ALLOC], 3)
    assert ptr and ptr % BLOCK == 0, f'bad graphics allocation: {ptr:#x}'
    marker = 0x02000000
    try:
        call(store, ptr, marker)
    except UcError as exc:
        if exc.errno != UC_ERR_WRITE_PROT or ptr != FRAMEWORK:
            raise
        print(f'FAIL GSscratchAlloc returned {ptr:#010x}: store hits read-only framework')
        return 1
    next_ptr = call(symbols[ALLOC], BLOCKS - 3)
    assert next_ptr == ptr + 3 * BLOCK and call(symbols[ALLOC], 1) == 0
    end = ptr + BLOCKS * BLOCK
    call(store, end - 4, marker)
    for addr in (ptr, end - 4):
        assert bytes(uc.mem_read(addr, 4)) == struct.pack('<I', marker)
    for addr, expected in [(ptr, 1), (end - 1, 1), (ptr - 1, 0), (end, 0), (FRAMEWORK, 0)]:
        assert call(symbols[CONTAINS], addr) == expected, f'scratch ownership at {addr:#x}'
    assert bytes(uc.mem_read(FRAMEWORK, len(sentinel))) == sentinel
    print('GSscratch ARMv7 linked allocation: 32 writable aligned blocks; framework unchanged')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
