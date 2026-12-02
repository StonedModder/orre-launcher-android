package dev.stonedmodder.colosseum.ui.main

import dev.stonedmodder.colosseum.core.DiscFormat
import dev.stonedmodder.colosseum.core.DiscInfo
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.SaveSlot
import dev.stonedmodder.colosseum.core.SaveSource
import dev.stonedmodder.colosseum.core.SecondScreenInfo
import dev.stonedmodder.colosseum.core.Settings
import dev.stonedmodder.colosseum.core.StagedDisc
import dev.stonedmodder.colosseum.core.StartPage
import dev.stonedmodder.colosseum.core.StorageInfo
import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.core.TaskState
import dev.stonedmodder.colosseum.core.TextureState
import dev.stonedmodder.colosseum.core.ThemeMode

/**
 * SAMPLE DATA FOR PREVIEWS AND THE DEBUG DEMO MODE.
 *
 * Every value here is made up: no disc is installed, no texture pack exists, and the hashes are
 * repeated hex, not real digests. Nothing in this file may be used as evidence that the app found
 * a disc, a native core or a save — it exists so Compose previews and `--demo` builds have
 * something realistic to draw.
 */
fun sampleState(): LauncherState {
    val task = TaskState(
        phase = TaskPhase.DOWNLOADING,
        title = "Installing HD textures",
        detail = "Downloading the pack — sample data",
        done = 902_000_000,
        total = 2_147_483_648,
        startedAt = 0
    )
    return LauncherState(
        disc = DiscInfo(
            uri = "content://com.android.providers.downloads.documents/document/4242",
            displayName = "pokemon-colosseum.iso",
            format = DiscFormat.ISO,
            gameId = "GC6E01",
            revision = 0,
            title = "Pokémon Colosseum",
            sizeBytes = 1_459_978_240,
            neededBytes = 1_459_978_240,
            supported = true,
            note = null,
            bannerPath = null,
            checkedAt = 0
        ),
        staged = StagedDisc(
            // A path that does not exist: the preview draws the staged state, it does not open it.
            path = "/data/user/0/dev.stonedmodder.colosseum.debug/files/discs/pokemon-colosseum.iso",
            bytes = 1_459_978_240,
            gameId = "GC6E01",
            verifiedAt = 0
        ),
        textures = TextureState(
            installed = false,
            version = null,
            folder = "GC6E01",
            path = null,
            enabled = true,
            bytes = 0,
            verified = false,
            task = task
        ),
        nativeCore = NativeCore.Installed(
            path = "/data/app/dev.stonedmodder.colosseum.debug/lib/arm64/libsms_port.so",
            buildId = "sample-build",
            discId = "GC6E01"
        ),
        saves = listOf(
            SaveSlot(
                id = "s1",
                fileName = "01-GC6E-pokemon_colosseum.gci",
                bytes = 65_536,
                modifiedAt = 1_760_000_000_000,
                sha256 = "3f9a1c4b7d2e5f8a0b1c3d5e7f90a2b4c6d8e0f1a3b5c7d9e1f2a4b6c8d0e2f4",
                source = SaveSource.LIBRARY,
                gameId = "GC6E01",
                summary = "Wes · 6 Pokémon · 12h 04m",
                path = null
            ),
            SaveSlot(
                id = "s2",
                fileName = "backup-2026-11-01.gci",
                bytes = 65_536,
                modifiedAt = 1_759_300_000_000,
                sha256 = "aa11bb22cc33dd44ee55ff6600778899aabbccddeeff00112233445566778899",
                source = SaveSource.BACKUP,
                gameId = "GC6E01",
                summary = null,
                path = null
            )
        ),
        settings = Settings(
            theme = ThemeMode.DARK,
            uiScale = 1f,
            secondScreenMode = dev.stonedmodder.colosseum.core.SecondScreenMode.COMPANION,
            showLog = true,
            lastPage = StartPage.PLAY
        ),
        task = task,
        storage = StorageInfo(
            appBytes = 38_000_000,
            texturesBytes = 0,
            savesBytes = 131_072,
            backupsBytes = 262_144,
            freeBytes = 42_000_000_000
        ),
        gameRunning = false,
        appVersion = "0.1.0-debug"
    )
}

/** Sample second screen, sized like an AYN Thor's lower panel. Clearly synthetic. */
fun sampleSecondScreen(): SecondScreenInfo = SecondScreenInfo(
    id = 2,
    label = "Secondary display",
    widthDp = 1240,
    heightDp = 1080,
    refreshHz = 60f,
    active = true,
    presentationCapable = true
)

/**
 * SAMPLE, NO-OP ACTIONS for previews and demo builds. Every callback does nothing on purpose;
 * wiring these into a shipped build would make every button inert.
 */
fun sampleActions(): UIActions = UIActions(
    pickDisc = {},
    forgetDisc = {},
    launch = {},
    updateSettings = {},
    installTextures = {},
    cancelTextures = {},
    removeTextures = {},
    setTexturesEnabled = {},
    importSaves = {},
    exportSave = {},
    backupSaves = {},
    restoreSave = {},
    deleteSave = {},
    refresh = {},
    openUrl = {},
    copyText = {},
    openPokedex = {},
    clearLog = {}
)
