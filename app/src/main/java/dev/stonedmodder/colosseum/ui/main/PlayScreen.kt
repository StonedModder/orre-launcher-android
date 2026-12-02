package dev.stonedmodder.colosseum.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.MissingReason
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.TaskState
import dev.stonedmodder.colosseum.core.ThemeMode
import dev.stonedmodder.colosseum.ui.main.components.ChipTone
import dev.stonedmodder.colosseum.ui.main.components.CoreMissingCard
import dev.stonedmodder.colosseum.ui.main.components.CopyDiscCard
import dev.stonedmodder.colosseum.ui.main.components.DiscCard
import dev.stonedmodder.colosseum.ui.main.components.HowItWorksStrip
import dev.stonedmodder.colosseum.ui.main.components.InGameCard
import dev.stonedmodder.colosseum.ui.main.components.LaunchingCard
import dev.stonedmodder.colosseum.ui.main.components.LocalDenseLayout
import dev.stonedmodder.colosseum.ui.main.components.MessageCard
import dev.stonedmodder.colosseum.ui.main.components.NativeCoreCard
import dev.stonedmodder.colosseum.ui.main.components.ReadinessCard
import dev.stonedmodder.colosseum.ui.main.components.ReadyLaunchCard
import dev.stonedmodder.colosseum.ui.main.components.RejectedDiscCard
import dev.stonedmodder.colosseum.ui.main.components.ScreenHeader
import dev.stonedmodder.colosseum.ui.main.components.SmallText
import dev.stonedmodder.colosseum.ui.main.components.StageCard
import dev.stonedmodder.colosseum.ui.main.components.TexturesCard
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme
import dev.stonedmodder.colosseum.ui.theme.Dimens
import kotlinx.coroutines.delay
import java.io.File

/**
 * Play: one state, one card, one button.
 *
 * The screen is a small state machine ([PlayStage]) over the launcher's snapshot. Each state gets a
 * card that says what is happening in one sentence and a button that performs the next real step —
 * never a greyed-out button with a paragraph explaining why it is grey. The three things the game
 * needs (a disc, a copy the port can open, a core) are shown as a readiness list, with the texture
 * pack and the port's HD-model default beside them, so "what is still missing" is one glance rather
 * than a reading exercise.
 *
 * Gamepad: A activates the state's primary action from every state, including the ones where the
 * primary action is not Play (choose a disc, copy it, install a core). Compose's own focus handles
 * D-pad centre and Enter; `KEYCODE_BUTTON_A` is intercepted here because nothing in the framework
 * maps it to a click.
 *
 * @param wide two-column layout (left: disc, right: readiness + textures + core) at >= 840 dp.
 * @param onOpenSettings the "Play with settings" route; the shell wires it to the Settings page.
 */
@Composable
fun PlayScreen(
    state: LauncherState,
    actions: UIActions,
    wide: Boolean,
    modifier: Modifier = Modifier,
    onOpenSettings: () -> Unit = {}
) {
    val disc = state.disc

    // The launcher cannot see the port's process: `gameRunning` arrives when the activity has
    // started, and a refused start never arrives at all. So the "we asked" flag is local, is
    // dropped as soon as the game is up, and expires rather than leaving a card stuck on
    // "Starting…" forever.
    var launching by remember { mutableStateOf(false) }
    var launchExpired by remember { mutableStateOf(false) }

    LaunchedEffect(state.gameRunning) {
        if (state.gameRunning) launching = false
    }
    LaunchedEffect(launching) {
        if (!launching) return@LaunchedEffect
        delay(LAUNCHING_TIMEOUT_MILLIS)
        // Still nothing: the start failed. Say so instead of spinning.
        launching = false
        launchExpired = true
    }
    // A different disc, a new copy or another core re-arms the card.
    LaunchedEffect(disc?.uri, state.staged?.path, state.nativeCore) {
        launching = false
        launchExpired = false
    }

    val resolved = playStage(state, launching)
    val primary = primaryAction(resolved, state)
    val primaryFocus = remember { FocusRequester() }

    // Land the controller's focus on whatever this state's primary control is, every time the
    // state changes — that is what makes A meaningful in a state the player did not choose.
    LaunchedEffect(resolved) {
        withFrameNanos { }
        runCatching { primaryFocus.requestFocus() }
    }

    val onPrimary: () -> Unit = when (primary.kind) {
        PlayActionKind.PICK_DISC -> actions.pickDisc
        PlayActionKind.COPY_DISC -> actions.copyDisc
        PlayActionKind.CANCEL_COPY -> actions.cancelDiscStaging
        PlayActionKind.INSTALL_CORE -> actions.installNativeCore
        PlayActionKind.CHECK_AGAIN -> actions.refresh
        PlayActionKind.BACKUP_SAVES -> actions.backupSaves
        PlayActionKind.PLAY -> {
            {
                launchExpired = false
                launching = true
                actions.launch()
            }
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                // A gamepad's A is not a click anywhere in the framework, so it is translated here.
                // Only the primary action is bound: D-pad centre and Enter still go to whatever the
                // player has focused, which is how the secondary routes stay reachable.
                if (event.key.nativeKeyCode == PlayKeys.BUTTON_A) {
                    if (event.type == KeyEventType.KeyUp) onPrimary()
                    true
                } else {
                    false
                }
            }
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = Dimens.gutter,
                vertical = when {
                    LocalDenseLayout.current -> 10.dp
                    wide -> 24.dp
                    else -> 16.dp
                }
            ),
        verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap)
    ) {
        ScreenHeader(
            eyebrow = "Pokémon Colosseum",
            title = headerTitle(resolved, disc?.title),
            description = headerStatus(resolved)
        )

        // The state card. Exactly one is drawn, and it is always first: on a handheld the thing to
        // press must not be below the fold.
        when (resolved) {
            PlayStage.NO_DISC -> NoDiscCard(onPickDisc = actions.pickDisc, focusRequester = primaryFocus)

            PlayStage.DISC_REJECTED -> {
                val rejected = requireNotNull(disc)
                RejectedDiscCard(
                    disc = rejected,
                    verdict = discVerdict(rejected),
                    onChooseAnother = actions.pickDisc,
                    onForget = actions.forgetDisc,
                    focusRequester = primaryFocus
                )
            }

            PlayStage.DISC_READY -> CopyDiscCard(
                disc = requireNotNull(disc),
                task = state.task,
                onCopy = actions.copyDisc,
                onCancel = actions.cancelDiscStaging,
                focusRequester = primaryFocus
            )

            PlayStage.CORE_MISSING -> CoreMissingCard(
                diagnostic = rememberCoreDiagnostic(state),
                onInstall = actions.installNativeCore,
                onCheckAgain = actions.refresh,
                focusRequester = primaryFocus,
                chipLabel = if (state.nativeCore is NativeCore.Installed) "Wrong disc" else "Not installed"
            )

            PlayStage.READY -> ReadyLaunchCard(
                disc = requireNotNull(disc),
                playLabel = primary.label,
                playHint = primary.hint,
                onPlay = onPrimary,
                onPlayWithSettings = onOpenSettings,
                wide = wide,
                focusRequester = primaryFocus,
                onBackupSaves = actions.backupSaves
            )

            PlayStage.LAUNCHING -> LaunchingCard(
                discTitle = disc?.title,
                onCheckAgain = actions.refresh,
                focusRequester = primaryFocus,
                onBackupSaves = actions.backupSaves
            )

            PlayStage.RUNNING -> InGameCard(
                discTitle = disc?.title,
                onBackupSaves = actions.backupSaves,
                focusRequester = primaryFocus
            )
        }

        if (launchExpired && resolved == PlayStage.READY) {
            MessageCard(
                icon = Icons.Filled.Warning,
                title = "The game did not start",
                body = "The launcher asked the port to start and no game window appeared. The activity " +
                    "log below has the reason — usually a core built for another disc, or a library " +
                    "Android refused to load.",
                tone = ChipTone.WARN,
                actions = {
                    TextButton(onClick = actions.refresh) { Text("Check again") }
                }
            )
        }

        if (disc == null) {
            ReadinessCard(rows = readinessRows(state))
            HowItWorksStrip(narrow = !wide)
        } else {
            val chosen = requireNotNull(disc)
            val discColumn: @Composable (Modifier) -> Unit = { columnModifier ->
                Column(columnModifier, verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap)) {
                    if (chosen.supported) {
                        DiscCard(
                            disc = chosen,
                            onChooseAnother = actions.pickDisc,
                            onForget = actions.forgetDisc,
                            staged = state.staged,
                            // Copying is the stage card's job; the disc card only reports the copy.
                            onCopyDisc = null,
                            onRemoveCopy = actions.removeDiscCopy
                        )
                    }
                    ReadinessCard(rows = readinessRows(state))
                }
            }
            val sideColumn: @Composable (Modifier) -> Unit = { columnModifier ->
                Column(columnModifier, verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap)) {
                    TexturesCard(
                        textures = state.textures,
                        onInstall = actions.installTextures,
                        onCancel = actions.cancelTextures,
                        onRemove = actions.removeTextures,
                        onToggleEnabled = actions.setTexturesEnabled,
                        copyText = actions.copyText
                    )
                    NativeCoreCard(
                        core = state.nativeCore,
                        onRefresh = actions.refresh,
                        onInstall = actions.installNativeCore,
                        copyText = actions.copyText
                    )
                }
            }

            if (wide) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.sectionGap)
                ) {
                    discColumn(Modifier.weight(1f))
                    sideColumn(Modifier.weight(1f))
                }
            } else {
                discColumn(Modifier.fillMaxWidth())
                sideColumn(Modifier.fillMaxWidth())
            }
        }

        Text(
            "Controller: A presses the main button, D-pad moves, B goes back. Touch works everywhere.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Step 1: nothing chosen yet. */
@Composable
private fun NoDiscCard(onPickDisc: () -> Unit, focusRequester: FocusRequester?) {
    StageCard(
        eyebrow = "Step 1 of 3",
        title = "Choose your disc image",
        sentence = "Point the launcher at a copy of your own Pokémon Colosseum disc. Nothing is " +
            "downloaded and no game is bundled: the file stays where it is.",
        icon = Icons.Filled.AddCircleOutline,
        tone = ChipTone.NEUTRAL,
        primaryLabel = "Choose disc image",
        onPrimary = onPickDisc,
        primaryHint = "Android grants this app read access to that one file, and the grant survives a reboot.",
        focusRequester = focusRequester,
        primaryIcon = Icons.Filled.AddCircleOutline,
        content = {
            SmallText("Release: North American retail — GC6E01, revision 0, read from the disc header.")
            SmallText("Formats: .iso or .gcm as they are. A .ciso is read directly; .rvz, .gcz and .wia must be converted back to ISO first.")
            SmallText("What happens next: the header and file table are read, the disc is checked, then it is copied where the port can open it.")
        }
    )
}

/**
 * The core diagnostic, with the ABI and paths this process actually has.
 *
 * Reading `Build.SUPPORTED_ABIS` and the app's native library directory needs a Context, which a
 * JVM unit test does not have; the pure part ([coreDiagnostic]) takes them as arguments and is
 * tested directly, and this wrapper only fills them in (with honest fallbacks).
 */
@Composable
private fun rememberCoreDiagnostic(state: LauncherState): CoreDiagnostic {
    val context = LocalContext.current
    val deviceAbi = remember {
        runCatching { android.os.Build.SUPPORTED_ABIS.joinToString(", ").ifBlank { "unknown" } }
            .getOrDefault("unknown")
    }
    val libraryPath = remember {
        runCatching {
            context.applicationInfo.nativeLibraryDir?.let { File(it, CORE_LIBRARY_NAME).absolutePath }
        }.getOrNull()
    }
    val metadataPath = remember {
        runCatching {
            File(File(context.filesDir, "native-core"), CORE_METADATA_NAME).absolutePath
        }.getOrNull()
    }
    return coreDiagnostic(
        core = state.nativeCore,
        deviceAbi = deviceAbi,
        libraryPath = libraryPath,
        metadataPath = metadataPath,
        chosenGameId = state.disc?.gameId
    )
}

private fun headerTitle(stage: PlayStage, discTitle: String?): String = when (stage) {
    PlayStage.NO_DISC -> "Set up your game"
    PlayStage.DISC_REJECTED -> "This disc needs attention"
    PlayStage.DISC_READY -> discTitle ?: "Ready to copy"
    PlayStage.CORE_MISSING -> "One step left"
    PlayStage.READY -> discTitle ?: "Ready to play"
    PlayStage.LAUNCHING -> "Starting"
    PlayStage.RUNNING -> discTitle ?: "In game"
}

private fun headerStatus(stage: PlayStage): String = when (stage) {
    PlayStage.NO_DISC -> "No disc chosen — setup starts here."
    PlayStage.DISC_REJECTED -> "The file was read and refused; the reason and the fix are below."
    PlayStage.DISC_READY -> "Disc checked. Step 2 of 3: copy it into the app."
    PlayStage.CORE_MISSING -> "Disc ready. Step 3 of 3: the native port."
    PlayStage.READY -> "Disc, copy and native port all check out."
    PlayStage.LAUNCHING -> "Handing the disc to the native port."
    PlayStage.RUNNING -> "In game. This window is the control panel."
}

@Preview(name = "Play — ready, wide", widthDp = 1000, heightDp = 720, showBackground = true)
@Composable
private fun PlayReadyPreview() {
    val base = sampleState()
    val ready = base.copy(
        textures = base.textures.copy(
            installed = true,
            version = "2026.11.03",
            path = "/data/user/0/dev.stonedmodder.colosseum.debug/files/textures/colo-upscale-4x",
            bytes = 1_993_416_270,
            verified = true,
            task = TaskState()
        ),
        task = TaskState()
    )
    ColosseumTheme {
        PlayScreen(state = ready, actions = sampleActions(), wide = true)
    }
}

@Preview(name = "Play — empty, phone", widthDp = 400, heightDp = 880, showBackground = true)
@Composable
private fun PlayEmptyPreview() {
    val empty = sampleState().copy(
        disc = null,
        staged = null,
        nativeCore = NativeCore.Missing(MissingReason.NOT_PROBED),
        task = TaskState()
    )
    ColosseumTheme {
        PlayScreen(state = empty, actions = sampleActions(), wide = false)
    }
}

@Preview(name = "Play — rejected disc, light", widthDp = 900, heightDp = 760, showBackground = true)
@Composable
private fun PlayRejectedPreview() {
    val base = sampleState()
    val bad = base.copy(
        disc = base.disc?.copy(
            format = dev.stonedmodder.colosseum.core.DiscFormat.WII,
            supported = false,
            note = "This is a Wii disc, not a GameCube disc. The native port needs the GameCube release to play."
        ),
        staged = null,
        task = TaskState()
    )
    ColosseumTheme(mode = ThemeMode.LIGHT) {
        PlayScreen(state = bad, actions = sampleActions(), wide = true)
    }
}

@Preview(name = "Play — core missing", widthDp = 420, heightDp = 900, showBackground = true)
@Composable
private fun PlayCoreMissingPreview() {
    val base = sampleState()
    val missing = base.copy(
        nativeCore = NativeCore.Missing(
            reason = MissingReason.LIBRARY_ABSENT,
            detail = "/data/app/dev.stonedmodder.colosseum.debug/lib/armeabi-v7a/libsms_port.so"
        ),
        task = TaskState()
    )
    ColosseumTheme {
        PlayScreen(state = missing, actions = sampleActions(), wide = false)
    }
}
