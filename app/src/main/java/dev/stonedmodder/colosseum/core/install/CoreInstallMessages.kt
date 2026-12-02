package dev.stonedmodder.colosseum.core.install

/**
 * Every sentence an install can end with, in one place.
 *
 * The settings card, the Play card, the log and the tests all quote these strings, so a refusal
 * reads the same wherever the player meets it. Each names the thing that was wrong and the thing
 * to install instead — none of them mentions an emulator, because none is involved.
 */
object CoreInstallMessages {

    /** The file has no ELF header at all. */
    const val NOT_ELF: String =
        "The file is not an ELF library: it has no ELF header, so it cannot be a native core. " +
            "Choose libsms_port.so, or a .zip that contains it."

    /** The file is an ELF, but for another machine. */
    fun wrongAbi(machine: Int): String =
        "This core is built for ${ElfAbi.machineName(machine)}, but the launcher loads " +
            "AArch64 (arm64-v8a) cores only. Install a build whose libsms_port.so is AArch64."

    /** AArch64, but not a 64-bit little-endian object. */
    const val WRONG_CLASS: String =
        "This core is a 32-bit or big-endian library, but the launcher loads 64-bit " +
            "AArch64 (arm64-v8a) cores only. Install a build whose libsms_port.so is AArch64."

    /** A zip with no library in it. */
    const val NO_LIBRARY: String =
        "The archive does not contain libsms_port.so, so there is no native core to install. " +
            "Choose a build that includes libsms_port.so."

    /** A zip with more than one library, so the launcher cannot choose. */
    const val MULTIPLE_LIBRARIES: String =
        "The archive contains more than one libsms_port.so, so the launcher cannot tell which " +
            "core to install. Install a build with a single libsms_port.so."

    /** The archive's port.json is not JSON the launcher can read. */
    const val METADATA_UNREADABLE: String =
        "The archive's port.json could not be read, so the core's identity cannot be checked. " +
            "Install a build whose port.json is valid JSON."

    /** The core names another game than the one this launcher runs. */
    fun wrongGameId(found: String, expected: String): String =
        "This core was built for game $found, but this launcher runs $expected. " +
            "Install a core built for $expected."

    /** port.json claims an ABI the ELF header contradicts. */
    fun wrongMetadataAbi(found: String): String =
        "The core's port.json says its ABI is $found, but the launcher loads AArch64 " +
            "(arm64-v8a) cores only. Install an AArch64 build."

    /** The chosen file could not be opened at all (a provider that vanished, no permission). */
    const val UNREADABLE_SOURCE: String =
        "The chosen file could not be read. Choose it again, or copy it to this device first."

    /** A file named `.zip` that is not a readable archive. */
    const val UNREADABLE_ARCHIVE: String =
        "The archive could not be opened, so it cannot contain a native core. " +
            "Choose a build's .zip, or the libsms_port.so itself."

    /** The file is plausible but larger than a native core can be. */
    const val TOO_LARGE: String =
        "The chosen file is too large to be a native core. Install a build's libsms_port.so " +
            "or an archive that contains it."

    /** Shown by the loader when an installed library turns out not to be AArch64. */
    fun refusingToLoad(path: String, machine: Int): String =
        "The installed core at $path is not an AArch64 library (it is for " +
            "${ElfAbi.machineName(machine)}), so it was not loaded. Install a core built for arm64-v8a."

    /** Shown by the loader when the installed library is not an ELF at all. */
    fun refusingToLoadNotElf(path: String): String =
        "The installed core at $path is not an ELF library, so it was not loaded. " +
            "Install a core built for arm64-v8a."
}
