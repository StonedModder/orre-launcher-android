package dev.stonedmodder.colosseum.core.install

import java.io.File
import java.io.IOException

/**
 * What an ELF header says about a library's target machine.
 *
 * The launcher decides whether a file may be loaded from bytes and never from its name: a build
 * called `libsms_port.so` can still be an x86_64 object, and Android's own loader would then fail
 * with an unreadable `dlopen` error after the player pressed Play. Reading `e_machine` here turns
 * that into a named refusal before anything is copied into place.
 */
sealed interface ElfInspection {

    /** A little-endian AArch64 or 32-bit ARM object: either is loadable by this build. */
    data class Accepted(val machine: Int = ElfAbi.AARCH64) : ElfInspection

    /** No ELF magic at all (empty file, a text file, a zip, a Mach-O, a PE). */
    data object NotElf : ElfInspection

    /** An ELF object for another architecture, e.g. x86_64. */
    data class WrongMachine(val machine: Int) : ElfInspection

    /** The class does not match the machine (EM_ARM/ELFCLASS64), or the object is big-endian. */
    data class WrongClass(val bits: Int, val endian: Int) : ElfInspection

    /** The file is shorter than an ELF header. Treated as [NotElf] by the installer. */
    data object Truncated : ElfInspection
}

/**
 * The part of the ELF header the launcher needs: magic, class, data encoding and `e_machine`.
 *
 * Offsets are fixed by the ELF specification (`e_ident[0..15]`, `e_type` at 16, `e_machine` at 18)
 * and do not depend on the class, so the first 20 bytes are enough for every answer given here.
 */
object ElfAbi {

    /** `EM_ARM`, the 32-bit ARM machine, in the ELF specification. */
    const val ARM32 = 40

    /** `EM_AARCH64` in the ELF specification. */
    const val AARCH64 = 0xB7

    /** `ELFCLASS64`: the value of `e_ident[EI_CLASS]` for a 64-bit object. */
    const val ELFCLASS64 = 2

    /** `ELFDATA2LSB`. */
    private const val ELFDATA2LSB = 1

    /** Bytes the header needs before `e_machine` is readable. */
    private const val HEADER_BYTES = 20

    const val AARCH64_NAME = "AArch64 (arm64-v8a)"

    fun inspect(file: File): ElfInspection {
        if (!file.isFile || file.length() < HEADER_BYTES) return ElfInspection.Truncated
        val header = ByteArray(HEADER_BYTES)
        val read = try {
            file.inputStream().use { input ->
                var offset = 0
                while (offset < header.size) {
                    val count = input.read(header, offset, header.size - offset)
                    if (count < 0) break
                    offset += count
                }
                offset
            }
        } catch (_: IOException) {
            return ElfInspection.Truncated
        }
        if (read < HEADER_BYTES) return ElfInspection.Truncated
        return inspect(header)
    }

    fun inspect(header: ByteArray): ElfInspection {
        if (header.size < HEADER_BYTES) return ElfInspection.Truncated
        if (header[0] != 0x7F.toByte() ||
            header[1] != 'E'.code.toByte() ||
            header[2] != 'L'.code.toByte() ||
            header[3] != 'F'.code.toByte()
        ) {
            return ElfInspection.NotElf
        }
        val bits = when (header[4].toInt() and 0xFF) {
            1 -> 32
            2 -> 64
            else -> return ElfInspection.NotElf
        }
        val endian = header[5].toInt() and 0xFF
        val machine = if (endian == ELFDATA2LSB) {
            (header[18].toInt() and 0xFF) or ((header[19].toInt() and 0xFF) shl 8)
        } else {
            ((header[18].toInt() and 0xFF) shl 8) or (header[19].toInt() and 0xFF)
        }
        // Both ARMs are this app's own: the core is built 32-bit on purpose (the decomp's structs
        // are ILP32), and the app declares armeabi-v7a so the process is 32-bit too. Demanding
        // AArch64 here refused a core that then loaded perfectly in the instrumented test.
        if (machine != AARCH64 && machine != ARM32) return ElfInspection.WrongMachine(machine)
        val classMatchesMachine = (machine == AARCH64 && bits == 64) || (machine == ARM32 && bits == 32)
        if (!classMatchesMachine || endian != ELFDATA2LSB) {
            return ElfInspection.WrongClass(bits, endian)
        }
        return ElfInspection.Accepted(machine)
    }

    /** A readable name for an `e_machine` value, for refusals a player has to understand. */
    fun machineName(machine: Int): String = when (machine) {
        0x03 -> "x86"
        0x08 -> "MIPS"
        0x14 -> "PowerPC"
        0x28 -> "32-bit ARM"
        0x3E -> "x86_64"
        0xB7 -> "AArch64"
        0xF3 -> "RISC-V"
        else -> "ELF machine 0x%02X".format(machine)
    }
}
