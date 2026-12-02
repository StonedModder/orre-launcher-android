package dev.stonedmodder.colosseum.ui.main

import dev.stonedmodder.colosseum.core.Settings

/**
 * Everything the main window can ask the app to do, as plain lambdas.
 *
 * The screens are parameter-driven on purpose: they never touch a repository, a ViewModel or a
 * coroutine scope. [dev.stonedmodder.colosseum.MainActivity] builds one of these and hands it to
 * [AppShell]; the debug demo mode passes no-ops.
 *
 * All callbacks are expected to be cheap and safe to call from the main thread — the app layer
 * dispatches its own work.
 */
class UIActions(
    /** Open the SAF document picker and inspect the chosen image. */
    val pickDisc: () -> Unit,
    /** Drop the remembered disc and its read grant. */
    val forgetDisc: () -> Unit,
    /** Start the native port with the chosen disc. */
    val launch: () -> Unit,
    /** Apply a settings change. Runs synchronously against the current snapshot. */
    val updateSettings: ((Settings) -> Settings) -> Unit,
    val installTextures: () -> Unit,
    val cancelTextures: () -> Unit,
    val removeTextures: () -> Unit,
    val importSaves: () -> Unit,
    /** Export one save through SAF. Takes the [dev.stonedmodder.colosseum.core.SaveSlot.id]. */
    val exportSave: (String) -> Unit,
    val backupSaves: () -> Unit,
    val restoreSave: (String) -> Unit,
    val deleteSave: (String) -> Unit,
    /** Re-read disc, textures, saves, storage and the installed native core. */
    val refresh: () -> Unit,
    /** Open a web page in the user's browser. The UI never opens URLs on its own. */
    val openUrl: (String) -> Unit,
    /** Put text on the clipboard (paths, hints, the log). */
    val copyText: (String) -> Unit,
    val openPokedex: () -> Unit = {},
    val clearLog: () -> Unit = {},
    /**
     * Turn the installed texture pack on or off without deleting it
     * ([dev.stonedmodder.colosseum.core.TextureState.enabled]).
     *
     * APPENDED, not part of the originally frozen action list: [Settings] has no texture field and
     * [dev.stonedmodder.colosseum.core.TextureState] belongs to the repository, yet the settings
     * screen is specified to have an enabled toggle. Defaulted and last so positional construction
     * of every documented parameter keeps compiling. Wire it to the texture store when available;
     * until then the toggle simply redraws from state.
     */
    val setTexturesEnabled: (Boolean) -> Unit = {},

    /**
     * Copy the chosen disc into app storage. The native port opens a path, so this is what makes a
     * checked disc playable. APPENDED with a default so the documented positional constructor keeps
     * compiling.
     */
    val copyDisc: () -> Unit = {},

    /** Delete the app's copy of the disc, keeping the disc choice itself. */
    val removeDiscCopy: () -> Unit = {},

    /** Stop a disc copy that is running; the previous copy, if any, is left alone. */
    val cancelDiscStaging: () -> Unit = {},

    /** Open the picker for a native core (.zip or .so) and verify/install it. */
    val installNativeCore: () -> Unit = {},
    /** Make an installed core the one Play starts. Takes [InstalledCore.id]. */
    val activateNativeCore: (String) -> Unit = {},
    /** Delete an installed core. */
    val removeNativeCore: (String) -> Unit = {}
)
