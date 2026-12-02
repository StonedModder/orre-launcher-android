#!/usr/bin/env python3
# /// script
# requires-python = ">=3.10"
# dependencies = ["unicorn==2.1.4"]
# ///
"""Run the linked ARMv7 animation callback dispatch, including AAPCS va_arg.

Usage: uv run --script tools/test_armv7_anim_rate.py \
             build/libsms_port.so --nm /path/to/ndk/bin/llvm-nm

The game calls HSD_ForeachAnim(jobj, 6, 0x9B2F, HSD_AObjSetRate, 1, rate).
The fifth named argument takes SP+0, the padding is SP+4, and the promoted
rate double begins at SP+8. Check the value at the JObj walker's real call
boundary; no Android, disc, or guest object is needed to exercise the dispatch.
"""
from __future__ import annotations

import argparse
from pathlib import Path
import struct
import subprocess

from unicorn import UC_ARCH_ARM, UC_HOOK_CODE, UC_MODE_ARM, Uc  # pyright: ignore[reportMissingImports]
from unicorn.arm_const import (  # pyright: ignore[reportMissingImports]
    UC_ARM_REG_LR, UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2,
    UC_ARM_REG_R3, UC_ARM_REG_SP,
)

BASE = 0x10000000
STACK = 0x30000000
STACK_SIZE = 0x10000
OBJECT = 0x80100000
MASK = 0x9B2F
CALLBACK = 0x801C027C   # Guest HSD_AObjSetRate; resolved after this test's boundary.
DISPATCH = 'HSD_ForeachAnim'
WALKER = 'colo.hsd_aobj.JObjForeachAnim'


def map_arm_core(path: Path, nm: str, function_names: set[str]) -> tuple[Uc, dict[str, int]]:
    elf = path.read_bytes()
    if elf[:7] != b'\x7fELF\x01\x01\x01' or struct.unpack_from('<HH', elf, 16) != (3, 40):
        raise ValueError('expected linked ELF32 little-endian ARM shared object')
    phoff, = struct.unpack_from('<I', elf, 28)
    phentsize, phnum = struct.unpack_from('<HH', elf, 42)
    if phentsize != 32:
        raise ValueError('unexpected ELF32 program header size')
    loads = []
    for i in range(phnum):
        kind, off, vaddr, _, size, memsz, _, _ = struct.unpack_from(
            '<8I', elf, phoff + phentsize * i)
        if kind == 1:
            if size > memsz or off + size > len(elf):
                raise ValueError('invalid PT_LOAD bounds')
            loads.append((off, vaddr, size, memsz))
    end = (max(vaddr + memsz for _, vaddr, _, memsz in loads) + 4095) & -4096
    if end >= STACK - BASE:
        raise ValueError('ELF test mapping overlaps test stack')
    uc = Uc(UC_ARCH_ARM, UC_MODE_ARM)
    uc.mem_map(BASE, end)
    for off, vaddr, size, _ in loads:
        if size:
            uc.mem_write(BASE + vaddr, elf[off:off + size])
    uc.mem_map(STACK, STACK_SIZE)
    out = subprocess.check_output([nm, '--defined-only', str(path)], text=True)
    symbols = {}
    for line in out.splitlines():
        fields = line.split()
        if len(fields) == 3 and fields[2] in function_names:
            symbols[fields[2]] = BASE + int(fields[0], 16)
    if set(symbols) != function_names or any(v & 3 for v in symbols.values()):
        raise ValueError(f'unstripped ARM-mode function symbols required: {sorted(function_names)}')
    return uc, symbols


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('core', type=Path)
    parser.add_argument('--nm', default='llvm-nm')
    args = parser.parse_args()
    uc, functions = map_arm_core(args.core, args.nm, {DISPATCH, WALKER})
    dispatch, walker = functions[DISPATCH], functions[WALKER]
    received = []

    def at_walker(cpu, address, size, _):
        registers = tuple(cpu.reg_read(r) for r in (UC_ARM_REG_R0, UC_ARM_REG_R1,
                                                   UC_ARM_REG_R2, UC_ARM_REG_R3))
        sp = cpu.reg_read(UC_ARM_REG_SP)
        arg_ptr, = struct.unpack('<I', cpu.mem_read(sp, 4))
        received.append((registers, bytes(cpu.mem_read(arg_ptr, 4))))
        cpu.emu_stop()

    uc.hook_add(UC_HOOK_CODE, at_walker, begin=walker, end=walker)
    sp = STACK + STACK_SIZE // 2  # An 8-byte-aligned AAPCS public call boundary.
    fails = 0
    cases = [(1, rate, padding) for rate in (0.5, 1.0, 0.3125, 2.75, -0.125)
             for padding in (0, 0x11223344)]
    cases.extend([(2, OBJECT, 0), (3, 0x89ABCDEF, 0)])
    for kind, value, padding in cases:
        if kind == 1:
            stack_args = struct.pack('<IId', kind, padding, value)
            expected = struct.pack('>f', value)
        else:
            stack_args = struct.pack('<III', kind, value, padding)
            expected = struct.pack('>I', value)
        received.clear()
        uc.mem_write(sp, stack_args)
        uc.reg_write(UC_ARM_REG_SP, sp)
        uc.reg_write(UC_ARM_REG_LR, STACK)
        for reg, val in zip((UC_ARM_REG_R0, UC_ARM_REG_R1, UC_ARM_REG_R2, UC_ARM_REG_R3),
                            (OBJECT, 6, MASK, CALLBACK)):
            uc.reg_write(reg, val)
        uc.emu_start(dispatch, STACK, count=4000)
        if len(received) != 1 or received[0][0] != (OBJECT, MASK, CALLBACK, kind):
            raise RuntimeError(f'unexpected walker dispatch: {received!r}')
        actual = received[0][1]
        if actual != expected:
            fails += 1
            if kind == 1:
                print(f'FAIL rate={value} pad={padding:#010x}: got {struct.unpack(">f", actual)[0]!r}')
            else:
                print(f'FAIL arg type={kind}: {actual.hex()} != {expected.hex()}')
    print(f'HSD ARMv7 linked callback dispatch: {len(cases) - fails}/{len(cases)} passed')
    return int(bool(fails))


if __name__ == '__main__':
    raise SystemExit(main())
