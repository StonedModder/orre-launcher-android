package dev.stonedmodder.colosseum.ui.manage

import dev.stonedmodder.colosseum.core.DiscFormat
import dev.stonedmodder.colosseum.core.DiscInfo
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.StagedDisc
import dev.stonedmodder.colosseum.core.StorageInfo
import dev.stonedmodder.colosseum.core.TextureState
import dev.stonedmodder.colosseum.core.install.InstalledCore

/**
 * States for the Manage screen's tests.
 *
 * The sizes are deliberately unequal and not round: a breakdown that double-counts or drops a
 * bucket has to show up as a wrong number, not as two identical round numbers that hide it.
 */
object ManageFixtures {

    const val DISC_BYTES = 1_459_978_240L
    const val TEXTURE_BYTES = 1_993_416_270L
    const val SAVE_BYTES = 65_536L
    const val BACKUP_BYTES = 262_144L

    /** `appBytes` is the disc copy plus settings and art — it never includes textures/saves/backups. */
    const val APP_BYTES = DISC_BYTES + 3_000_000L

    fun storage(
        app: Long = APP_BYTES,
        textures: Long = TEXTURE_BYTES,
        saves: Long = SAVE_BYTES,
        backups: Long = BACKUP_BYTES,
        free: Long = 42_000_000_000L
    ) = StorageInfo(
        appBytes = app,
        texturesBytes = textures,
        savesBytes = saves,
        backupsBytes = backups,
        freeBytes = free
    )

    fun staged(bytes: Long = DISC_BYTES) = StagedDisc(
        path = "/data/user/0/dev.stonedmodder.colosseum/files/discs/pokemon-colosseum.iso",
        bytes = bytes,
        gameId = "GC6E01",
        verifiedAt = 1_760_000_000_000L
    )

    fun disc(supported: Boolean = true) = DiscInfo(
        uri = "content://com.android.providers.downloads.documents/document/4242",
        displayName = "pokemon-colosseum.iso",
        format = DiscFormat.ISO,
        gameId = "GC6E01",
        revision = 0,
        title = "Pokémon Colosseum",
        sizeBytes = DISC_BYTES,
        neededBytes = DISC_BYTES,
        supported = supported
    )

    fun textures(
        installed: Boolean = true,
        bytes: Long = TEXTURE_BYTES,
        version: String? = "2026.11.03",
        path: String? = "/data/user/0/dev.stonedmodder.colosseum/files/textures/colo-upscale-4x"
    ) = TextureState(
        installed = installed,
        version = if (installed) version else null,
        folder = "colo-upscale-4x",
        path = if (installed) path else null,
        enabled = true,
        bytes = bytes,
        verified = installed
    )

    fun core(id: String = "core-a", buildId: String = "2026.11.20-arm", active: Boolean = true) = InstalledCore(
        id = id,
        buildId = buildId,
        gameId = "GC6E01",
        abi = "armeabi-v7a",
        version = "0.6.1",
        sha256 = "aa11bb22cc33dd44ee55ff6600778899aabbccddeeff00112233445566778899",
        path = "/data/user/0/dev.stonedmodder.colosseum/files/native-core/cores/$id/libsms_port.so",
        installedAt = 1_760_000_000_000L,
        active = active
    )

    /** A complete, playable snapshot: disc, copy, core and textures all present. */
    fun ready(
        storage: StorageInfo = storage(),
        staged: StagedDisc? = staged(),
        textures: TextureState = textures(),
        cores: List<InstalledCore> = listOf(core())
    ) = LauncherState(
        disc = disc(),
        staged = staged,
        textures = textures,
        nativeCore = NativeCore.Installed(
            path = "/data/user/0/dev.stonedmodder.colosseum/files/native-core/cores/core-a/libsms_port.so",
            buildId = "2026.11.20-arm",
            discId = "GC6E01"
        ),
        storage = storage,
        installedCores = cores
    )
}
