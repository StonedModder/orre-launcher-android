/*
 * Finding the native port.
 *
 * The port is not an app the player installs from a store and it is not an emulator: it is a
 * native library that ships inside this APK (`libsms_port.so`) with a tiny metadata file in the
 * app's own storage. Discovery therefore looks in exactly those two places, and treats every
 * absence as a named state rather than an empty string.
 */

package dev.stonedmodder.colosseum.core.launch

import dev.stonedmodder.colosseum.core.MissingReason
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.install.NativeCoreInstaller
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** Where the launcher asks for the native port. */
interface NativeCoreSource {
    fun discover(): NativeCore
}

/**
 * [NativeCoreSource] over the APK's native library directory and `files/native-core/`.
 *
 * The metadata file is `port.json`:
 *
 * ```json
 * { "buildId": "the core's own build id", "discId": "GC6E01" }
 * ```
 *
 * `discId` is optional; `buildId` is not. Nothing here invents a build id: a missing metadata file
 * is [MissingReason.METADATA_ABSENT], and metadata without a build id is
 * [MissingReason.BUILD_ID_ABSENT]. That is deliberate — the launcher must never claim a port is
 * installed when it cannot identify it.
 */
class FileSystemNativeCore(
    private val coreDir: File,
    private val nativeLibraryDir: File?,
    private val abi: String,
    private val libraryName: String = LIBRARY_NAME,
    private val metadataName: String = METADATA_NAME,
    private val json: Json = DEFAULT_JSON,
    /**
     * Installed cores live in `native-core/cores/<id>/` with an `active.json` pointer. The store is
     * built here rather than injected so every caller (app, game activity, tests) sees the same
     * folder; it is only read during [discover].
     */
    private val installed: NativeCoreInstaller = NativeCoreInstaller(coreDir, json = json)
) : NativeCoreSource {

    /** The metadata file the core must provide. */
    val metadataFile: File get() = File(coreDir, metadataName)

    /** Where the library is expected, most specific first. */
    fun expectedLibraryPaths(): List<File> = buildList {
        nativeLibraryDir?.let { add(File(it, libraryName)) }
        add(File(coreDir, libraryName))
    }

    /** The path a diagnostic screen should name for this ABI. */
    fun expectedLibraryPath(): String =
        (nativeLibraryDir?.let { File(it, libraryName) } ?: File(coreDir, libraryName)).absolutePath

    override fun discover(): NativeCore {
        // A core the player installed through Settings is the one Play starts. It is resolved
        // first so a stale flat port.json — from an older build or a removed install — can never
        // shadow what is actually active.
        installed.discover()?.let { return it }
        val metadata = metadataFile
        if (!metadata.isFile) {
            return NativeCore.Missing(MissingReason.METADATA_ABSENT, metadata.absolutePath)
        }
        val parsed = try {
            json.decodeFromString(CoreMetadata.serializer(), metadata.readText(Charsets.UTF_8))
        } catch (error: Exception) {
            return NativeCore.Missing(MissingReason.METADATA_UNREADABLE, error.message)
        }
        val buildId = parsed.buildId.trim()
        if (buildId.isEmpty()) {
            return NativeCore.Missing(MissingReason.BUILD_ID_ABSENT, metadata.absolutePath)
        }
        val library = expectedLibraryPaths().firstOrNull { it.isFile }
            ?: return NativeCore.Missing(MissingReason.LIBRARY_ABSENT, expectedLibraryPath())
        return NativeCore.Installed(
            path = library.absolutePath,
            buildId = buildId,
            discId = (parsed.gameId ?: parsed.discId)?.trim()?.takeIf { it.isNotEmpty() }
        )
    }

    /** Device ABI, for the diagnostic screen. */
    val deviceAbi: String get() = abi

    @Serializable
    private data class CoreMetadata(
        val buildId: String = "",
        /** Disc/game the core was built for, e.g. `GC6E01`. */
        val gameId: String? = null,
        /** Older key for [gameId]; still read so existing cores keep identifying themselves. */
        val discId: String? = null
    )

    companion object {
        const val LIBRARY_NAME = "libsms_port.so"
        const val METADATA_NAME = "port.json"

        /** Lenient: a newer core may add fields, and that must not hide it from the launcher. */
        val DEFAULT_JSON: Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}
