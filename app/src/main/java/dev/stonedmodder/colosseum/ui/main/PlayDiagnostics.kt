package dev.stonedmodder.colosseum.ui.main

import dev.stonedmodder.colosseum.core.DiscFormat
import dev.stonedmodder.colosseum.core.DiscInfo
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.MissingReason
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.NativeCoreMessages
import dev.stonedmodder.colosseum.ui.main.components.formatBytes

/**
 * Why a disc image was refused, in the terms the player can act on.
 *
 * The reader (`DiscReader`) already writes one precise sentence into `DiscInfo.note`; this is the
 * classification around it, so the Play screen can pick a headline, a fix and an icon without
 * parsing English. One case per refusal the reader can produce — including the trimmed image,
 * which is a size fact rather than a format one.
 */
enum class DiscProblem {
    /** The image is the release this app supports. */
    NONE,

    /** A Wii disc: same container, wrong console. */
    WII_DISC,

    /** RVZ, GCZ, WIA or WBFS — a compressed container the port cannot open. */
    COMPRESSED_IMAGE,

    /** A CISO whose block table or tail is broken, or a CISO that ends before the header. */
    DAMAGED_COMPRESSED,

    /** ZIP, 7z or RAR — an archive, not an image. */
    ARCHIVE,

    /** An ISO/GameCube image shorter than its own file table says it must be. */
    TRIMMED,

    /** A GameCube disc that is not GC6E01. */
    WRONG_GAME,

    /** GC6E01, but not revision 0. */
    WRONG_REVISION,

    /** The header parsed but the file table or main.dol did not. */
    DAMAGED_IMAGE,

    /** No GameCube magic at all. */
    NOT_A_GAMECUBE_IMAGE
}

/** One fact row of the disc validation surface. */
data class DiscFactRow(val label: String, val value: String, val missing: Boolean = false)

/**
 * The whole disc verdict: what was found, why it was refused (or accepted), and the one thing to
 * do about it. [reason] prefers the reader's own sentence, which carries the byte counts.
 */
data class DiscVerdict(
    val problem: DiscProblem,
    val headline: String,
    val reason: String,
    val fix: String,
    val facts: List<DiscFactRow>
) {
    val accepted: Boolean get() = problem == DiscProblem.NONE
}

/** The release this launcher plays. Kept next to the verdict so the copy cannot drift. */
const val EXPECTED_GAME_ID = "GC6E01"
const val EXPECTED_REVISION = 0

/** Classifies [disc] and builds its fact table. Pure: no Android, no filesystem. */
fun discVerdict(disc: DiscInfo): DiscVerdict {
    val problem = discProblem(disc)
    val shortfall = disc.neededBytes?.let { needed ->
        if (disc.sizeBytes in 1 until needed) needed - disc.sizeBytes else null
    }
    val computed = when (problem) {
        DiscProblem.NONE -> null
        DiscProblem.WII_DISC ->
            "This file has a Wii disc header (magic 0x5D1C9EA3), not a GameCube one."
        DiscProblem.COMPRESSED_IMAGE ->
            "This file is ${disc.format.name} — a compressed container the native port cannot open."
        DiscProblem.DAMAGED_COMPRESSED ->
            "This CISO's block table is damaged or the file ends before the game's header, so it cannot be read."
        DiscProblem.ARCHIVE ->
            "This file is ${disc.format.label.lowercase()}, an archive that holds a disc image rather than being one."
        DiscProblem.TRIMMED ->
            "This image is ${formatBytes(disc.sizeBytes)}, but its own file table needs " +
                "${formatBytes(disc.neededBytes ?: 0L)}" +
                (shortfall?.let { " — it is short by ${formatBytes(it)}." } ?: ".")
        DiscProblem.WRONG_GAME ->
            "This is ${disc.title ?: "another game"} (${disc.gameId ?: "no game id"}). This launcher plays " +
                "Pokémon Colosseum, $EXPECTED_GAME_ID."
        DiscProblem.WRONG_REVISION ->
            "This is revision ${disc.revision ?: "?"} of Pokémon Colosseum. The port is built for " +
                "revision $EXPECTED_REVISION."
        DiscProblem.DAMAGED_IMAGE ->
            "The disc header parsed, but the file table or main.dol could not be read, so the image is incomplete or damaged."
        DiscProblem.NOT_A_GAMECUBE_IMAGE ->
            "The GameCube magic is missing from this file, so it is not a GameCube disc image."
    }

    return DiscVerdict(
        problem = problem,
        headline = headlineFor(problem),
        // The reader's sentence has the numbers; only fall back when it has none.
        reason = disc.note?.takeIf { it.isNotBlank() } ?: computed ?: "",
        fix = fixFor(problem, disc),
        facts = discFacts(disc)
    )
}

/** The four facts the Play screen always shows, plus the file it read them from. */
fun discFacts(disc: DiscInfo): List<DiscFactRow> = listOf(
    DiscFactRow("Title", disc.title?.takeIf { it.isNotBlank() } ?: "— not read from the disc", disc.title.isNullOrBlank()),
    DiscFactRow(
        "Game id",
        disc.gameId ?: "— not read",
        disc.gameId == null
    ),
    DiscFactRow(
        "Revision",
        disc.revision?.toString() ?: "— not read",
        disc.revision == null
    ),
    DiscFactRow("Size", if (disc.sizeBytes > 0) formatBytes(disc.sizeBytes) else "— empty file", disc.sizeBytes <= 0),
    DiscFactRow("Format", disc.format.label),
    DiscFactRow("File", disc.displayName)
)

/** The classification alone, for callers that only need the branch. */
fun discProblem(disc: DiscInfo): DiscProblem {
    if (disc.supported) return DiscProblem.NONE
    return when (disc.format) {
        DiscFormat.WII -> DiscProblem.WII_DISC
        DiscFormat.RVZ, DiscFormat.GCZ, DiscFormat.WIA, DiscFormat.WBFS -> DiscProblem.COMPRESSED_IMAGE
        DiscFormat.DAMAGED_CISO -> DiscProblem.DAMAGED_COMPRESSED
        // A CISO that the reader accepted has supported = true and never reaches here; one that
        // reaches here was rejected while still being a CISO, i.e. incomplete.
        DiscFormat.CISO -> DiscProblem.DAMAGED_COMPRESSED
        DiscFormat.ZIP, DiscFormat.SEVEN_Z, DiscFormat.RAR -> DiscProblem.ARCHIVE
        DiscFormat.ISO, DiscFormat.UNKNOWN -> when {
            disc.neededBytes != null && disc.sizeBytes in 1 until disc.neededBytes -> DiscProblem.TRIMMED
            disc.gameId == null -> DiscProblem.NOT_A_GAMECUBE_IMAGE
            disc.gameId != EXPECTED_GAME_ID -> DiscProblem.WRONG_GAME
            disc.revision != null && disc.revision != EXPECTED_REVISION -> DiscProblem.WRONG_REVISION
            disc.neededBytes == null -> DiscProblem.DAMAGED_IMAGE
            // supported = false with every field in order: the reader refused it for a reason it
            // put in `note`, and DAMAGED_IMAGE is the honest summary of "no reason we can name".
            else -> DiscProblem.DAMAGED_IMAGE
        }
    }
}

private fun headlineFor(problem: DiscProblem): String = when (problem) {
    DiscProblem.NONE -> "This disc checks out"
    DiscProblem.WII_DISC -> "This is a Wii disc"
    DiscProblem.COMPRESSED_IMAGE -> "This image is compressed"
    DiscProblem.DAMAGED_COMPRESSED -> "This compressed image is damaged"
    DiscProblem.ARCHIVE -> "This is an archive, not a disc image"
    DiscProblem.TRIMMED -> "This image is trimmed"
    DiscProblem.WRONG_GAME -> "This is a different game"
    DiscProblem.WRONG_REVISION -> "This is the wrong revision"
    DiscProblem.DAMAGED_IMAGE -> "This image is damaged"
    DiscProblem.NOT_A_GAMECUBE_IMAGE -> "This is not a GameCube disc image"
}

private fun fixFor(problem: DiscProblem, disc: DiscInfo): String = when (problem) {
    DiscProblem.NONE -> ""
    DiscProblem.WII_DISC ->
        "Choose a GameCube disc image. The native port reads Pokémon Colosseum ($EXPECTED_GAME_ID); " +
            "a Wii disc is a different console's format and nothing on this device converts it."
    DiscProblem.COMPRESSED_IMAGE ->
        "Convert the image back to a plain ISO (in Dolphin: File → Convert File, choose ISO), then " +
            "choose the new file. A CISO is the one compressed format this app reads as it is."
    DiscProblem.DAMAGED_COMPRESSED ->
        "Convert your disc to a plain ISO again and choose that file. If the CISO was copied rather " +
            "than made here, the copy is what broke."
    DiscProblem.ARCHIVE ->
        "Extract the archive first, then choose the .iso or .gcm inside it."
    DiscProblem.TRIMMED ->
        "Copy the image from your disc again so the file holds every byte the game reads. A trimmed " +
            "image has had data removed to save space, and the game will crash where it is missing."
    DiscProblem.WRONG_GAME ->
        "Choose the Pokémon Colosseum image — $EXPECTED_GAME_ID, revision $EXPECTED_REVISION. " +
            "This launcher supports no other game."
    DiscProblem.WRONG_REVISION ->
        "Choose revision $EXPECTED_REVISION, the original release the port was built against. A " +
            "re-release has a different main.dol and will not boot."
    DiscProblem.DAMAGED_IMAGE ->
        "Copy the image from your disc again and choose the new file. If it still fails, the disc " +
            "or the drive that read it is the problem, not the app."
    DiscProblem.NOT_A_GAMECUBE_IMAGE ->
        "Choose an .iso or .gcm made from your own Pokémon Colosseum disc. " +
            (if (disc.sizeBytes in 1..(4L * 1024 * 1024)) "This file is only ${formatBytes(disc.sizeBytes)}, " +
                "which is far too small for a disc." else "")
}

// ---------------------------------------------------------------------------------------------
// Native core
// ---------------------------------------------------------------------------------------------

/**
 * What to show when there is no core to start, or the core that is there was built for another
 * disc.
 *
 * It names the exact file, the ABI it must have been built for, and where the launcher looked.
 * It never suggests installing an emulator: there is no emulator in this app's path, and telling a
 * player to install one sends them to a screen that cannot make Play work.
 */
data class CoreDiagnostic(
    val title: String,
    /** One sentence, from [NativeCoreMessages] so every surface quotes the same words. */
    val sentence: String,
    val deviceAbi: String,
    /** The ABI the library must have been compiled for — the app ships 32-bit ARM only. */
    val expectedAbi: String,
    /** e.g. `lib/armeabi-v7a/libsms_port.so` inside the APK. */
    val expectedLibrary: String,
    /** Absolute path of the metadata the launcher reads. */
    val expectedMetadata: String,
    val steps: List<String>
) {
    /** The fact table, in the order the diagnostic reads it. */
    val rows: List<DiscFactRow>
        get() = listOf(
            DiscFactRow("Device ABI", deviceAbi),
            DiscFactRow("Core must be built for", expectedAbi),
            DiscFactRow("Expected library", expectedLibrary),
            DiscFactRow("Expected metadata", expectedMetadata)
        )
}

/**
 * The ABIs this APK carries, matching `ndk.abiFilters` in app/build.gradle.kts. Both are packaged:
 * the game core is verified 32-bit, and a 64-bit-only device cannot install a package without an
 * arm64 entry. The library Android actually loads is the one matching the device.
 */
val PACKAGED_ABIS = listOf("arm64-v8a", "armeabi-v7a")

/**
 * The ABI Android would load for a device reporting [deviceAbis], in the order it prefers them.
 *
 * A parameter rather than a `Build` read, because `android.os.Build.SUPPORTED_ABIS` is null in a
 * JVM unit test (it is a stub, not the framework) -- the tests have to be able to name a device.
 */
fun packagedAbi(deviceAbis: List<String>): String =
    PACKAGED_ABIS.firstOrNull { it in deviceAbis } ?: PACKAGED_ABIS.last()

/** The library name the launcher looks for, as it appears inside the APK. */
const val CORE_LIBRARY_NAME = "libsms_port.so"

/** The metadata file name, relative to `files/native-core/`. */
const val CORE_METADATA_NAME = "port.json"

/**
 * Builds the core diagnostic.
 *
 * @param deviceAbi the ABI this process runs as (`Build.SUPPORTED_ABIS`), so a player can compare
 *   it with what the library was built for.
 * @param libraryPath absolute path the launcher expected, when it is known.
 * @param metadataPath absolute path of `files/native-core/port.json`.
 * @param chosenGameId the disc the player picked, for the mismatch sentence.
 */
fun coreDiagnostic(
    core: NativeCore,
    deviceAbi: String,
    libraryPath: String?,
    metadataPath: String?,
    chosenGameId: String?
): CoreDiagnostic {
    val abi = deviceAbi.ifBlank { "unknown" }
    val library = libraryPath?.takeIf { it.isNotBlank() }
        ?: "lib/${packagedAbi(listOf(abi))}/$CORE_LIBRARY_NAME (inside the APK)"
    val metadata = metadataPath?.takeIf { it.isNotBlank() }
        ?: "files/native-core/$CORE_METADATA_NAME"

    if (core is NativeCore.Installed) {
        return CoreDiagnostic(
            title = "This core was built for another disc",
            sentence = NativeCoreMessages.mismatch(core, chosenGameId),
            deviceAbi = abi,
            expectedAbi = packagedAbi(listOf(abi)),
            expectedLibrary = core.path,
            expectedMetadata = metadata,
            steps = listOf(
                "Install a core built for ${chosenGameId ?: "the disc you chose"} — Play → Install native core.",
                "Or choose the disc this core was built for (${core.discId ?: "unnamed"}).",
                "Settings lists every installed core; activating another one is what Play starts."
            )
        )
    }

    // `NativeCore.unprobed` is declared as NativeCore, so the elvis would widen this back to the
    // base type and `.reason` would not resolve. Keep it a Missing.
    val missing = (core as? NativeCore.Missing)
        ?: (NativeCore.unprobed as? NativeCore.Missing)
        ?: NativeCore.Missing(MissingReason.NOT_PROBED)
    return CoreDiagnostic(
        title = "The native port is not installed",
        sentence = NativeCoreMessages.missing(missing) ?: NativeCoreMessages.NOT_PROBED,
        deviceAbi = abi,
        expectedAbi = packagedAbi(listOf(abi)),
        expectedLibrary = library,
        expectedMetadata = metadata,
        steps = when (missing.reason) {
            MissingReason.LIBRARY_ABSENT -> listOf(
                "Install a build of this app that contains $CORE_LIBRARY_NAME for ${packagedAbi(listOf(abi))}.",
                "Or press Install native core and pick the port's .so or its .zip.",
                "Press Check again — the core folder is re-read without restarting the app."
            )
            MissingReason.METADATA_ABSENT -> listOf(
                "$CORE_METADATA_NAME is missing, so the library cannot be identified.",
                "Install the port's files together: $CORE_LIBRARY_NAME and $CORE_METADATA_NAME.",
                "Press Check again once they are in place."
            )
            MissingReason.METADATA_UNREADABLE -> listOf(
                "$CORE_METADATA_NAME exists but is not readable JSON.",
                "Reinstall the port files, or fix the file so it reads {\"buildId\": \"…\"}.",
                "Press Check again."
            )
            MissingReason.BUILD_ID_ABSENT -> listOf(
                "$CORE_METADATA_NAME has no buildId, so the launcher will not claim a core it cannot name.",
                "Install a complete port build — one whose metadata names its build.",
                "Press Check again."
            )
            MissingReason.NOT_PROBED -> listOf(
                "The launcher has not read the core folder yet.",
                "Press Check again."
            )
        }
    )
}

// ---------------------------------------------------------------------------------------------
// Readiness
// ---------------------------------------------------------------------------------------------

/** How one setup item stands. */
enum class ReadinessState { OK, OPTIONAL, BLOCKED }

/**
 * One row of the readiness list: what the game needs, how it stands, and whether Play waits for it.
 *
 * The list is ordered by what blocks Play, so the first [ReadinessState.BLOCKED] row is always the
 * next thing to fix, and the rows after it are honest about being optional.
 */
data class ReadinessRow(
    val label: String,
    val value: String,
    val state: ReadinessState,
    /** True when Play cannot start without this. */
    val required: Boolean
)

/**
 * The setup checklist: disc, its copy, the core, the texture pack, and HD models.
 *
 * HD models are a port default (`COLO_HD_MODELS` is sent as on unless a launcher turns it off) and
 * this launcher has no switch for them yet, so the row reports the truth rather than a toggle that
 * writes a file nothing reads.
 */
fun readinessRows(state: LauncherState): List<ReadinessRow> {
    val disc = state.disc
    val core = state.nativeCore as? NativeCore.Installed
    val textures = state.textures

    val discRow = when {
        disc == null -> ReadinessRow("Disc", "No disc chosen", ReadinessState.BLOCKED, true)
        !disc.supported -> ReadinessRow("Disc", "Rejected — ${disc.format.label}", ReadinessState.BLOCKED, true)
        else -> ReadinessRow(
            "Disc",
            listOfNotNull(disc.gameId, disc.revision?.let { "rev $it" }, disc.title).joinToString(" · "),
            ReadinessState.OK,
            true
        )
    }

    val copyRow = when {
        state.staged != null -> ReadinessRow(
            "Copy in app storage",
            formatBytes(state.staged.bytes),
            ReadinessState.OK,
            true
        )
        disc?.supported == true && state.task.running ->
            ReadinessRow("Copy in app storage", "Copying…", ReadinessState.BLOCKED, true)
        disc?.supported == true ->
            ReadinessRow("Copy in app storage", "Not copied yet", ReadinessState.BLOCKED, true)
        else -> ReadinessRow("Copy in app storage", "Waiting for a disc", ReadinessState.BLOCKED, true)
    }

    val coreRow = when {
        core == null -> ReadinessRow("Native port", "Not installed", ReadinessState.BLOCKED, true)
        disc?.let { !core.accepts(it.gameId) } == true ->
            ReadinessRow("Native port", "Built for ${core.discId ?: "another disc"}", ReadinessState.BLOCKED, true)
        else -> ReadinessRow("Native port", core.buildId, ReadinessState.OK, true)
    }

    val textureRow = when {
        textures.installed && textures.enabled -> ReadinessRow(
            "HD textures",
            "${textures.version ?: "installed"} · ${formatBytes(textures.bytes)}",
            ReadinessState.OK,
            false
        )
        textures.installed -> ReadinessRow(
            "HD textures",
            "Installed but switched off",
            ReadinessState.OPTIONAL,
            false
        )
        else -> ReadinessRow("HD textures", "Not installed — the game runs with its own", ReadinessState.OPTIONAL, false)
    }

    val modelsRow = ReadinessRow(
        "HD models",
        "On — the port's default",
        ReadinessState.OK,
        false
    )

    return listOf(discRow, copyRow, coreRow, textureRow, modelsRow)
}
