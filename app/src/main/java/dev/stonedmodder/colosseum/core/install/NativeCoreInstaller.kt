package dev.stonedmodder.colosseum.core.install

import dev.stonedmodder.colosseum.core.MissingReason
import dev.stonedmodder.colosseum.core.NativeCore
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipFile

/**
 * A core the launcher has verified and put in its own storage.
 *
 * [buildId] is the core's own identity: the `buildId` from its `port.json` when the build shipped
 * one, otherwise the SHA-256 of the library itself. It is never a version string the launcher made
 * up, and [sha256] is always the hash of the exact bytes on disk.
 */
@Serializable
data class InstalledCore(
    val id: String,
    val buildId: String,
    /** Disc/game the core was built for, or null when it is not tied to a release. */
    val gameId: String? = null,
    val abi: String = "arm64-v8a",
    val version: String? = null,
    val sha256: String = "",
    /** Absolute path of the installed library. */
    val path: String = "",
    val installedAt: Long = 0,
    /** True for the one core `Play` starts. At most one entry is active. */
    val active: Boolean = false
)

/** What an install did. A refusal always carries a sentence the player can act on. */
sealed interface InstallOutcome {
    data class Installed(val core: InstalledCore) : InstallOutcome
    data class Refused(val code: String, val message: String) : InstallOutcome
}

/**
 * Verifies native cores and owns the installation on disk.
 *
 * The pipeline is deliberately narrow:
 *
 * 1. A `.zip` is opened and exactly one `libsms_port.so` is taken out of it (matched by entry
 *    name, never extracted by path, so an entry called `../../x` cannot write outside the app's
 *    folder). A plain file is used as-is.
 * 2. The library's own ELF header is read: magic `0x7F 'E' 'L' 'F'`, `e_machine == 0xB7`
 *    (AArch64), 64-bit little-endian. Nothing is trusted from the file's name.
 * 3. `port.json`, when the build carries one, must agree with the header and with this launcher's
 *    game id. It supplies the build id; without it the SHA-256 of the library is the build id.
 * 4. Only then is anything written, under `native-core/cores/<id>/`, and `active.json` points at
 *    it. Installing a core moves the active pointer; it never skips the verification.
 *
 * Everything here is plain `java.io` and `java.util.zip`, so the whole flow runs on the JVM
 * without a device.
 */
class NativeCoreInstaller(
    private val coreDir: File,
    private val expectedGameId: String = SUPPORTED_GAME_ID,
    private val clock: () -> Long = System::currentTimeMillis,
    private val json: Json = DEFAULT_JSON
) {

    /** Where installed cores live, one folder each. */
    val coresDir: File get() = File(coreDir, CORES_DIR)

    /** The pointer to the one active core. */
    val activeFile: File get() = File(coreDir, ACTIVE_FILE)

    // Install -----------------------------------------------------------------

    /**
     * Verifies [source] and installs it as the active core.
     *
     * @param displayName the name the player chose, used for logs and to decide zip-vs-library.
     */
    fun install(source: File, displayName: String = source.name): InstallOutcome {
        if (!source.isFile) {
            return InstallOutcome.Refused(CODE_UNREADABLE, CoreInstallMessages.UNREADABLE_SOURCE)
        }
        if (source.length() > MAX_BYTES) {
            return InstallOutcome.Refused(CODE_TOO_LARGE, CoreInstallMessages.TOO_LARGE)
        }
        val staging = File(coreDir, "$STAGING_PREFIX${System.nanoTime()}")
        return try {
            if (!staging.mkdirs()) {
                return InstallOutcome.Refused(CODE_WRITE_FAILED, CoreInstallMessages.UNREADABLE_SOURCE)
            }
            val payload = if (isArchive(source, displayName)) {
                when (val unpacked = unpackArchive(source, staging)) {
                    is Unpacked.Ok -> unpacked.payload
                    is Unpacked.Refused -> return InstallOutcome.Refused(unpacked.code, unpacked.message)
                }
            } else {
                Payload(library = source, metadataText = null)
            }
            verifyAndStore(payload, displayName)
        } catch (_: IOException) {
            InstallOutcome.Refused(CODE_UNREADABLE, CoreInstallMessages.UNREADABLE_SOURCE)
        } finally {
            staging.deleteRecursively()
        }
    }

    // Listing, activation, removal -------------------------------------------

    /** Every verified core on disk, active first, then newest. */
    fun list(): List<InstalledCore> {
        val activeId = readActiveId()
        val found = coresDir.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { directory -> readRecord(directory)?.copy(active = directory.name == activeId) }
            ?: emptyList()
        return found.sortedWith(
            compareByDescending<InstalledCore> { it.active }.thenByDescending { it.installedAt }
        )
    }

    /** The core `Play` would start, or null when the active pointer is missing or stale. */
    fun active(): InstalledCore? = list().firstOrNull { it.active }

    /**
     * The active core as [NativeCore], re-read from disk.
     *
     * Discovery goes through here so an installed core is identified by the metadata the installer
     * wrote — not by whatever a stale pointer happens to say.
     */
    fun discover(): NativeCore? {
        val record = active() ?: return null
        val directory = File(coresDir, record.id)
        val library = File(directory, LIBRARY_NAME)
        if (!library.isFile) {
            return NativeCore.Missing(MissingReason.LIBRARY_ABSENT, library.absolutePath)
        }
        val metadata = File(directory, METADATA_NAME)
        val parsed = try {
            json.decodeFromString(CoreMetadata.serializer(), metadata.readText(Charsets.UTF_8))
        } catch (error: Exception) {
            return NativeCore.Missing(MissingReason.METADATA_UNREADABLE, error.message)
        }
        val buildId = parsed.buildId?.trim().orEmpty()
        if (buildId.isEmpty()) {
            return NativeCore.Missing(MissingReason.BUILD_ID_ABSENT, metadata.absolutePath)
        }
        return NativeCore.Installed(
            path = library.absolutePath,
            buildId = buildId,
            discId = parsed.gameId?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    /** Makes [id] the one active core. Returns false when there is no such core. */
    fun setActive(id: String): Boolean {
        if (readRecord(File(coresDir, id)) == null) return false
        writeActive(id)
        return true
    }

    /**
     * Deletes [id] and, when it was active, every copy the launcher placed in its own core folder.
     *
     * The APK's own `lib/` directory is never touched: it is read-only and not the player's to
     * remove. Removing the last installed core therefore leaves the launcher reporting
     * [MissingReason.METADATA_ABSENT], which is exactly what "no core installed" means here.
     */
    fun remove(id: String): Boolean {
        val directory = File(coresDir, id)
        if (!directory.isDirectory) return false
        val wasActive = readActiveId() == id
        val deleted = directory.deleteRecursively()
        if (wasActive) {
            activeFile.delete()
            // A core installed by an older build lived flat in native-core/. Left behind, it would
            // silently become the installed core again the moment discovery fell back to it.
            File(coreDir, LIBRARY_NAME).delete()
            File(coreDir, METADATA_NAME).delete()
        }
        return deleted
    }

    // Verification ------------------------------------------------------------

    private fun verifyAndStore(payload: Payload, displayName: String): InstallOutcome {
        when (val elf = ElfAbi.inspect(payload.library)) {
            is ElfInspection.NotElf, is ElfInspection.Truncated ->
                return InstallOutcome.Refused(CODE_NOT_ELF, CoreInstallMessages.NOT_ELF)
            is ElfInspection.WrongMachine ->
                return InstallOutcome.Refused(CODE_WRONG_ABI, CoreInstallMessages.wrongAbi(elf.machine))
            is ElfInspection.WrongClass ->
                return InstallOutcome.Refused(CODE_WRONG_ABI, CoreInstallMessages.WRONG_CLASS)
            is ElfInspection.Accepted -> Unit
        }

        val metadata = payload.metadataText?.let { text ->
            try {
                json.decodeFromString(CoreMetadata.serializer(), text)
            } catch (_: Exception) {
                return InstallOutcome.Refused(CODE_METADATA_UNREADABLE, CoreInstallMessages.METADATA_UNREADABLE)
            }
        }
        val metadataAbi = metadata?.abi?.trim()?.takeIf { it.isNotEmpty() }
        if (metadataAbi != null && !isAarch64Name(metadataAbi)) {
            return InstallOutcome.Refused(CODE_WRONG_ABI, CoreInstallMessages.wrongMetadataAbi(metadataAbi))
        }
        val metadataGame = metadata?.gameId?.trim()?.takeIf { it.isNotEmpty() }
        if (metadataGame != null && !metadataGame.equals(expectedGameId, ignoreCase = true)) {
            return InstallOutcome.Refused(
                CODE_WRONG_GAME,
                CoreInstallMessages.wrongGameId(metadataGame, expectedGameId)
            )
        }

        val sha = sha256(payload.library)
        val buildId = metadata?.buildId?.trim()?.takeIf { it.isNotEmpty() } ?: "sha256:${sha.take(12)}"
        val version = metadata?.version?.trim()?.takeIf { it.isNotEmpty() }
        val id = coreId(buildId, sha)
        val destination = File(coresDir, id)
        try {
            coresDir.mkdirs()
            destination.deleteRecursively()
            if (!destination.mkdirs()) {
                return InstallOutcome.Refused(CODE_WRITE_FAILED, CoreInstallMessages.UNREADABLE_SOURCE)
            }
            val library = File(destination, LIBRARY_NAME)
            // Always a copy: the source may be the player's own file, a provider's document, or
            // the archive's staging copy. Nothing outside the app's folder is ever renamed.
            payload.library.inputStream().use { input ->
                library.outputStream().use { output -> input.copyTo(output) }
            }
            val recordedAt = clock()
            val record = CoreMetadata(
                gameId = metadataGame ?: expectedGameId,
                buildId = buildId,
                abi = ABI_NAME,
                version = version,
                sha256 = sha,
                installedAt = recordedAt,
                source = displayName
            )
            File(destination, METADATA_NAME).writeText(
                json.encodeToString(CoreMetadata.serializer(), record),
                Charsets.UTF_8
            )
            writeActive(id)
            return InstallOutcome.Installed(
                InstalledCore(
                    id = id,
                    buildId = buildId,
                    gameId = record.gameId,
                    abi = ABI_NAME,
                    version = version,
                    sha256 = sha,
                    path = library.absolutePath,
                    installedAt = recordedAt,
                    active = true
                )
            )
        } catch (_: IOException) {
            destination.deleteRecursively()
            return InstallOutcome.Refused(CODE_WRITE_FAILED, CoreInstallMessages.UNREADABLE_SOURCE)
        }
    }

    // Archive ----------------------------------------------------------------

    /** A library to verify, plus the archive's metadata text when it had one. */
    private class Payload(val library: File, val metadataText: String?)

    private sealed interface Unpacked {
        data class Ok(val payload: Payload) : Unpacked
        data class Refused(val code: String, val message: String) : Unpacked
    }

    /**
     * Takes the single `libsms_port.so` (and `port.json`, when present) out of [archive].
     *
     * Entry names are only ever compared, never used as paths: nothing is extracted by name, so
     * zip-slip cannot happen even for a hand-made archive.
     */
    private fun unpackArchive(archive: File, staging: File): Unpacked {
        val entries = try {
            ZipFile(archive).use { zip ->
                zip.entries().asSequence()
                    .filter { !it.isDirectory }
                    .map { it.name to it }
                    .toList()
            }
        } catch (_: IOException) {
            return Unpacked.Refused(CODE_UNREADABLE, CoreInstallMessages.UNREADABLE_ARCHIVE)
        }
        val libraries = entries.filter { (name, _) -> name.substringAfterLast('/') == LIBRARY_NAME }
        if (libraries.isEmpty()) {
            return Unpacked.Refused(CODE_NO_LIBRARY, CoreInstallMessages.NO_LIBRARY)
        }
        if (libraries.size > 1) {
            return Unpacked.Refused(CODE_MULTIPLE_LIBRARIES, CoreInstallMessages.MULTIPLE_LIBRARIES)
        }
        val (libraryName, libraryEntry) = libraries.single()
        if (libraryEntry.size > MAX_BYTES) {
            return Unpacked.Refused(CODE_TOO_LARGE, CoreInstallMessages.TOO_LARGE)
        }
        val library = File(staging, LIBRARY_NAME)
        try {
            ZipFile(archive).use { zip ->
                zip.getInputStream(libraryEntry).use { input ->
                    library.outputStream().use { output -> input.copyTo(output) }
                }
            }
        } catch (_: IOException) {
            return Unpacked.Refused(CODE_UNREADABLE, CoreInstallMessages.UNREADABLE_SOURCE)
        }
        val libraryDirectory = libraryName.substringBeforeLast('/', "")
        val metadataName = entries
            .map { (name, _) -> name }
            .filter { name -> name.substringAfterLast('/') == METADATA_NAME }
            .minByOrNull { name -> if (name.substringBeforeLast('/', "") == libraryDirectory) 0 else 1 }
        val metadataText = metadataName?.let { name ->
            try {
                ZipFile(archive).use { zip ->
                    val entry = zip.getEntry(name) ?: return@use null
                    zip.getInputStream(entry).use { input ->
                        input.readNBytes(METADATA_LIMIT).toString(Charsets.UTF_8)
                    }
                }
            } catch (_: IOException) {
                null
            }
        }
        return Unpacked.Ok(Payload(library, metadataText))
    }

    // Records ----------------------------------------------------------------

    /**
     * The `port.json` the installer writes and
     * [dev.stonedmodder.colosseum.core.launch.FileSystemNativeCore] reads.
     *
     * `discId` is accepted as an alias for `gameId` so a hand-written core that uses the older key
     * still identifies itself instead of being reported as unreadable.
     */
    @Serializable
    data class CoreMetadata(
        val gameId: String? = null,
        val discId: String? = null,
        val buildId: String? = null,
        val abi: String? = null,
        val version: String? = null,
        val sha256: String? = null,
        val installedAt: Long = 0,
        val source: String? = null
    )

    @Serializable
    private data class ActivePointer(@SerialName("id") val id: String = "")

    private fun readRecord(directory: File): InstalledCore? {
        if (!directory.isDirectory) return null
        val metadata = File(directory, METADATA_NAME)
        val library = File(directory, LIBRARY_NAME)
        if (!metadata.isFile || !library.isFile) return null
        val parsed = try {
            json.decodeFromString(CoreMetadata.serializer(), metadata.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            return null
        }
        val buildId = parsed.buildId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val game = parsed.gameId?.trim()?.takeIf { it.isNotEmpty() }
            ?: parsed.discId?.trim()?.takeIf { it.isNotEmpty() }
        return InstalledCore(
            id = directory.name,
            buildId = buildId,
            gameId = game,
            abi = parsed.abi?.trim()?.takeIf { it.isNotEmpty() } ?: ABI_NAME,
            version = parsed.version?.trim()?.takeIf { it.isNotEmpty() },
            sha256 = parsed.sha256.orEmpty(),
            path = library.absolutePath,
            installedAt = parsed.installedAt,
            active = false
        )
    }

    private fun readActiveId(): String? {
        if (!activeFile.isFile) return null
        return try {
            json.decodeFromString(ActivePointer.serializer(), activeFile.readText(Charsets.UTF_8))
                .id.trim().takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeActive(id: String) {
        coreDir.mkdirs()
        val temporary = File(coreDir, "$ACTIVE_FILE.part")
        temporary.writeText(json.encodeToString(ActivePointer.serializer(), ActivePointer(id)), Charsets.UTF_8)
        if (!temporary.renameTo(activeFile)) {
            activeFile.writeText(temporary.readText(Charsets.UTF_8), Charsets.UTF_8)
            temporary.delete()
        }
    }

    companion object {
        /** The game this launcher runs; a core must not name another one. */
        const val SUPPORTED_GAME_ID = "GC6E01"

        const val LIBRARY_NAME = "libsms_port.so"
        const val METADATA_NAME = "port.json"
        const val ABI_NAME = "arm64-v8a"
        const val CORES_DIR = "cores"
        const val ACTIVE_FILE = "active.json"
        private const val STAGING_PREFIX = ".staging-"

        /** A core library is tens of megabytes; anything near this is not one. */
        private const val MAX_BYTES = 256L * 1024 * 1024

        /** port.json is a handful of keys. */
        private const val METADATA_LIMIT = 64 * 1024

        const val CODE_NOT_ELF = "not-elf"
        const val CODE_WRONG_ABI = "wrong-abi"
        const val CODE_NO_LIBRARY = "no-library"
        const val CODE_MULTIPLE_LIBRARIES = "multiple-libraries"
        const val CODE_METADATA_UNREADABLE = "metadata-unreadable"
        const val CODE_WRONG_GAME = "wrong-game"
        const val CODE_UNREADABLE = "unreadable"
        const val CODE_TOO_LARGE = "too-large"
        const val CODE_WRITE_FAILED = "write-failed"

        /** Lenient: a newer core may add keys, and that must not make it uninstallable. */
        val DEFAULT_JSON: Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            encodeDefaults = true
            prettyPrint = true
        }

        /** True for the ABI names an AArch64 build may call itself. */
        fun isAarch64Name(name: String): Boolean = when (name.trim().lowercase()) {
            "arm64-v8a", "aarch64", "arm64" -> true
            else -> false
        }

        private fun isArchive(source: File, displayName: String): Boolean {
            if (displayName.endsWith(".zip", ignoreCase = true)) return true
            return try {
                val magic = ByteArray(4)
                val read = source.inputStream().use { it.read(magic) }
                read == 4 && magic[0] == 'P'.code.toByte() && magic[1] == 'K'.code.toByte() &&
                    magic[2] == 0x03.toByte() && magic[3] == 0x04.toByte()
            } catch (_: IOException) {
                false
            }
        }

        /** A stable, filesystem-safe id: the build id, plus enough hash to keep two installs apart. */
        private fun coreId(buildId: String, sha: String): String {
            val slug = buildId.lowercase()
                .map { if (it.isLetterOrDigit() || it == '.' || it == '-' || it == '_') it else '-' }
                .joinToString("")
                .trim('-')
                .take(48)
                .ifEmpty { "core" }
            return "$slug-${sha.take(8)}"
        }

        /** Whole-file SHA-256 as lower-case hex, streamed so a large core is never held in memory. */
        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
