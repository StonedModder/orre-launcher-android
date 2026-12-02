package dev.stonedmodder.colosseum.ui.manage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.NativeCoreMessages
import dev.stonedmodder.colosseum.core.StartPage
import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.core.TaskState
import dev.stonedmodder.colosseum.core.TextureState
import dev.stonedmodder.colosseum.core.install.InstalledCore
import dev.stonedmodder.colosseum.ui.main.UIActions
import dev.stonedmodder.colosseum.ui.main.components.ChipTone
import dev.stonedmodder.colosseum.ui.main.components.HorizontalRule
import dev.stonedmodder.colosseum.ui.main.components.KeyValueRow
import dev.stonedmodder.colosseum.ui.main.components.MessageCard
import dev.stonedmodder.colosseum.ui.main.components.Panel
import dev.stonedmodder.colosseum.ui.main.components.ScreenHeader
import dev.stonedmodder.colosseum.ui.main.components.SectionLabel
import dev.stonedmodder.colosseum.ui.main.components.SmallText
import dev.stonedmodder.colosseum.ui.main.components.StatusChip
import dev.stonedmodder.colosseum.ui.main.components.formatBytes
import dev.stonedmodder.colosseum.ui.main.components.formatPercent
import dev.stonedmodder.colosseum.ui.main.components.gameIdLine
import dev.stonedmodder.colosseum.ui.main.sampleActions
import dev.stonedmodder.colosseum.ui.main.sampleState
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme
import dev.stonedmodder.colosseum.ui.theme.Dimens

/**
 * Manage game: the one place that answers "what is installed, where does it live, and what can I
 * delete".
 *
 * It exists because the Play screen is a launch target, not an inventory: it says the disc is not
 * copied, but not how big the copy is, where it went, or which of the five things in app storage is
 * worth deleting. Every number on this screen comes from [StorageBreakdown], and every destructive
 * button goes through [ManageConfirm], so what the dialog says is what the action frees.
 *
 * The screen is parameter-driven like the rest of the shell: no repository, no context, no
 * coroutine scope. [dataFolder] is the app's own storage root when the caller has it
 * (`filesDir.absolutePath`); otherwise it is derived from the paths the snapshot already carries.
 */
@Composable
fun ManageGameScreen(
    state: LauncherState,
    actions: UIActions,
    modifier: Modifier = Modifier,
    dataFolder: String? = null,
    onBack: (() -> Unit)? = null
) {
    val breakdown = remember(state.storage, state.staged) { StorageBreakdown.of(state) }
    val busy = state.task.running || state.textures.task.running
    var pending by remember { mutableStateOf<ManageConfirm?>(null) }

    Column(modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimens.gutter, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap)
        ) {
            ScreenHeader(
                eyebrow = "Manage game",
                title = "What is installed",
                description = "The disc copy, the core, the texture pack and the saves — with what each one costs."
            ) {
                if (onBack != null) {
                    OutlinedButton(
                        onClick = onBack,
                        modifier = Modifier.heightIn(min = ManageTarget)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Back")
                    }
                }
            }

            SetupStatePanel(state = state)

            DiscPanel(
                state = state,
                actions = actions,
                busy = busy,
                onConfirm = { pending = it }
            )

            CorePanel(
                state = state,
                actions = actions,
                onConfirm = { pending = it }
            )

            FolderPanel(state = state, dataFolder = dataFolder, copyText = actions.copyText)

            StoragePanel(
                state = state,
                breakdown = breakdown,
                busy = busy,
                onConfirm = { pending = it }
            )

            TexturesPanel(
                state = state,
                actions = actions,
                busy = busy,
                onConfirm = { pending = it }
            )
        }

        GamepadHintBar()
    }

    pending?.let { request ->
        val stillValid = request.isStillValid(state)
        ManageConfirmDialog(
            title = request.title,
            message = request.message,
            confirmLabel = request.confirmLabel,
            confirmEnabled = stillValid,
            onConfirm = {
                pending = null
                // The gate, not the dialog, decides: if the pack or the copy went away while the
                // dialog was open, nothing is deleted and the screen simply redraws.
                request.runIfStillValid(state) { dispatch(request, actions) }
            },
            onDismiss = { pending = null }
        )
    }
}

/** The action behind each confirmation. One switch, so a dialog cannot call the wrong repository method. */
private fun dispatch(request: ManageConfirm, actions: UIActions) {
    when (request.kind) {
        ManageConfirmKind.CLEAR_TEXTURES -> actions.removeTextures()
        ManageConfirmKind.REMOVE_DISC_COPY -> actions.removeDiscCopy()
        ManageConfirmKind.FORGET_DISC -> actions.forgetDisc()
        ManageConfirmKind.REMOVE_CORE -> request.coreId?.let(actions.removeNativeCore)
    }
}

/**
 * The four things Play needs, in the order it needs them.
 *
 * This is the setup state the Play screen only implies: a player who cannot press Play can read
 * down this list and see which of the four is the one holding it up.
 */
@Composable
private fun SetupStatePanel(state: LauncherState) {
    val disc = state.disc
    val core = state.nativeCore
    val staged = state.staged
    Panel {
        SectionLabel("Setup state")
        SetupRow(
            title = "Disc image",
            value = when {
                disc == null -> "No image chosen yet"
                !disc.supported -> disc.note ?: "This image cannot be played"
                else -> "${disc.displayName} · ${gameIdLine(disc.gameId, disc.revision) ?: disc.format.label}"
            },
            chip = when {
                disc == null -> "Missing" to ChipTone.WARN
                !disc.supported -> "Not supported" to ChipTone.BAD
                else -> "Checked" to ChipTone.GOOD
            }
        )
        HorizontalRule()
        SetupRow(
            title = "Copy the port can open",
            value = when {
                staged != null -> "Verified · ${formatBytes(staged.bytes)}"
                disc != null && disc.supported -> "Not copied yet"
                else -> "Waits for a supported disc"
            },
            chip = when {
                staged != null -> "Ready" to ChipTone.GOOD
                disc != null && disc.supported -> "Missing" to ChipTone.WARN
                else -> "Missing" to ChipTone.NEUTRAL
            }
        )
        HorizontalRule()
        SetupRow(
            title = "Native core",
            value = activeCoreLine(state),
            chip = when (core) {
                is NativeCore.Installed -> "Installed" to ChipTone.GOOD
                is NativeCore.Missing -> "Missing" to ChipTone.BAD
            }
        )
        HorizontalRule()
        SetupRow(
            title = "HD textures",
            value = when {
                state.textures.installed -> "${formatBytes(state.textures.bytes)} · version ${state.textures.version ?: "unknown"}"
                else -> "Not installed — optional, the game runs without it"
            },
            chip = if (state.textures.installed) "Installed" to ChipTone.GOOD else "Optional" to ChipTone.NEUTRAL
        )
        SmallText(
            if (state.readyToPlay) {
                "All four are in place: Play starts the native port with the copy above."
            } else {
                "Play unlocks when the first three are in place. Textures are never required."
            }
        )
    }
}

@Composable
private fun SetupRow(title: String, value: String, chip: Pair<String, ChipTone>) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(
                value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )
        }
        StatusChip(chip.first, chip.second)
    }
}

/** Disc: which file, where its copy is, and the four things that can be done to it. */
@Composable
private fun DiscPanel(
    state: LauncherState,
    actions: UIActions,
    busy: Boolean,
    onConfirm: (ManageConfirm) -> Unit
) {
    val disc = state.disc
    val staged = state.staged
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("Your disc")
            if (staged != null) StatusChip("Copied", ChipTone.GOOD)
            else if (disc != null && disc.supported) StatusChip("Not copied", ChipTone.WARN)
        }
        if (disc == null) {
            Text(
                "No disc image is remembered. Pick the .iso or .gcm you made from your own Pokémon " +
                    "Colosseum disc (GC6E01, revision 0).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = actions.pickDisc,
                modifier = Modifier.fillMaxWidth().heightIn(min = ManageTarget)
            ) { Text("Choose disc image") }
            return@Panel
        }

        KeyValueRow("File", disc.displayName, monospace = true)
        KeyValueRow("Format", disc.format.label)
        KeyValueRow("Game", gameIdLine(disc.gameId, disc.revision) ?: "Not read")
        KeyValueRow("Size", formatBytes(disc.sizeBytes), monospace = true)
        KeyValueRow(
            "Status",
            discStatusLine(state),
            valueColor = if (disc.supported) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
        )
        ManagePathBlock(path = disc.uri, label = "The image you chose (read through Android's file picker)", copy = actions.copyText)
        if (staged != null) {
            ManagePathBlock(path = staged.path, label = "The copy the native port opens", copy = actions.copyText)
        }

        if (!disc.supported) {
            MessageCard(
                icon = Icons.Filled.Error,
                title = "This image cannot be played",
                body = (disc.note ?: "The disc header or file table did not match the release this app supports.") +
                    "\n\nPick the original .iso/.gcm. A compressed image (RVZ/GCZ/WIA) has to be converted " +
                    "back to a plain ISO first; a Wii disc, an archive or a trimmed file is not this game.",
                tone = ChipTone.BAD
            )
        }

        HorizontalRule()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = actions.pickDisc,
                modifier = Modifier.heightIn(min = ManageTarget)
            ) { Text("Change disc") }
            OutlinedButton(
                onClick = actions.copyDisc,
                enabled = disc.supported && staged == null && !busy,
                modifier = Modifier.heightIn(min = ManageTarget)
            ) { Text("Copy the disc") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = { ManageConfirms.removeDiscCopy(state)?.let(onConfirm) },
                enabled = staged != null && !busy,
                modifier = Modifier.heightIn(min = ManageTarget)
            ) {
                Text(
                    "Remove the copy",
                    color = if (staged != null && !busy) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(
                onClick = { ManageConfirms.forgetDisc(state)?.let(onConfirm) },
                enabled = !busy,
                modifier = Modifier.heightIn(min = ManageTarget)
            ) { Text("Forget this disc") }
        }
        SmallText(
            "Forgetting drops the read permission but never deletes the file on your device. Removing " +
                "the copy frees the space it takes in this app and keeps the disc choice."
        )
    }
}

/** Native core: which build Play starts, every core installed, and how to replace one. */
@Composable
private fun CorePanel(
    state: LauncherState,
    actions: UIActions,
    onConfirm: (ManageConfirm) -> Unit
) {
    val core = state.nativeCore
    val installed = coreList(state)
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("Native core")
            when (core) {
                is NativeCore.Installed -> StatusChip("Installed", ChipTone.GOOD)
                is NativeCore.Missing -> StatusChip("Not installed", ChipTone.BAD)
            }
        }
        KeyValueRow("Active build", activeCoreLine(state), monospace = true)
        if (core is NativeCore.Installed) {
            if (core.discId != null) KeyValueRow("Built for disc", core.discId, monospace = true)
            ManagePathBlock(path = core.path, label = "The library Play loads", copy = actions.copyText)
        } else {
            MessageCard(
                icon = Icons.Filled.Warning,
                title = "No native core",
                body = NativeCoreMessages.missing(core) ?: "The launcher has not identified a core in this build.",
                tone = ChipTone.WARN
            )
            SmallText(
                "A core is a .zip holding libsms_port.so plus port.json, or the .so on its own. The " +
                    "launcher reads the ELF header before it copies anything: this build runs 32-bit " +
                    "armeabi-v7a, so an x86 or arm64 library is refused with a sentence, not a crash."
            )
        }

        state.coreNotice?.let { notice ->
            MessageCard(
                icon = Icons.Filled.Warning,
                title = "Last change",
                body = notice,
                tone = ChipTone.NEUTRAL
            )
        }

        if (installed.isNotEmpty()) {
            HorizontalRule()
            SectionLabel("Installed builds")
            installed.forEach { entry ->
                CoreRow(
                    entry = entry,
                    busy = state.task.running,
                    onActivate = { actions.activateNativeCore(entry.id) },
                    onRemove = { ManageConfirms.removeCore(state, entry.id)?.let(onConfirm) }
                )
            }
        }

        HorizontalRule()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = actions.installNativeCore,
                modifier = Modifier.heightIn(min = ManageTarget)
            ) { Text(if (core is NativeCore.Installed) "Reinstall core" else "Install core") }
            OutlinedButton(
                onClick = actions.refresh,
                modifier = Modifier.heightIn(min = ManageTarget)
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("  Check again")
            }
        }
        SmallText("Installing a core never touches your disc, saves or textures.")
    }
}

@Composable
private fun CoreRow(
    entry: InstalledCore,
    busy: Boolean,
    onActivate: () -> Unit,
    onRemove: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                entry.buildId,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            StatusChip(if (entry.active) "Active" else "Installed", if (entry.active) ChipTone.GOOD else ChipTone.NEUTRAL)
        }
        SmallText(
            listOfNotNull(
                entry.version?.let { "version $it" },
                entry.abi,
                entry.gameId?.let { "built for $it" },
                entry.sha256.take(12).takeIf { it.isNotBlank() }?.let { "sha256 $it…" }
            ).joinToString(" · ")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!entry.active) {
                TextButton(
                    onClick = onActivate,
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = ManageTarget)
                ) { Text("Use this core") }
            }
            TextButton(
                onClick = onRemove,
                enabled = !busy,
                modifier = Modifier.heightIn(min = ManageTarget)
            ) {
                Text("Remove", color = if (busy) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** The app's own folder: the only place the port reads a disc or a texture from. */
@Composable
private fun FolderPanel(state: LauncherState, dataFolder: String?, copyText: (String) -> Unit) {
    val folder = ManagePaths.dataFolder(state, dataFolder)
    Panel {
        SectionLabel("Setup folder")
        Text(
            "Everything the port reads lives in this app's private storage. Nothing is written to your " +
                "SD card, and Android removes all of it if you uninstall the app.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ManagePathBlock(path = folder, label = "App data folder", copy = copyText)
        if (folder != null) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ManagePaths.folders.forEach { name ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 26.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Filled.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "$name/",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            folderNote(name),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            SmallText(
                "The exact path appears once a disc, a texture pack or a save has been written. " +
                    "Choose a disc and copy it to see it here."
            )
        }
    }
}

private fun folderNote(name: String): String = when (name) {
    ManagePaths.DISCS -> "the verified disc copy"
    ManagePaths.TEXTURES -> "the unpacked HD pack"
    ManagePaths.SAVES -> "memory-card saves"
    ManagePaths.BACKUPS -> "dated backup zips"
    ManagePaths.CORES -> "installed cores"
    else -> ""
}

/**
 * Storage, split five ways, with the two actions that actually free a meaningful amount.
 *
 * The bar's denominator is used + free, not the size of the device: the app can measure its own
 * folder and the free space honestly, and cannot measure the device without guessing.
 */
@Composable
private fun StoragePanel(
    state: LauncherState,
    breakdown: StorageBreakdown,
    busy: Boolean,
    onConfirm: (ManageConfirm) -> Unit
) {
    Panel {
        SectionLabel("Storage")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
            Text(
                formatBytes(breakdown.usedBytes),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
            Text(
                "used by this app · ${formatBytes(breakdown.freeBytes)} free on the device",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }
        StorageBar(breakdown)

        breakdown.lines.forEach { line ->
            StorageLineRow(
                line = line,
                breakdown = breakdown,
                canClear = !busy && when (line.category) {
                    StorageCategory.TEXTURES -> breakdown.texturesFreeableBytes > 0 && state.textures.installed
                    StorageCategory.DISC -> breakdown.discFreeableBytes > 0 && state.staged != null
                    else -> false
                },
                onClear = {
                    when (line.category) {
                        StorageCategory.TEXTURES -> ManageConfirms.clearTextures(state)?.let(onConfirm)
                        StorageCategory.DISC -> ManageConfirms.removeDiscCopy(state)?.let(onConfirm)
                        else -> Unit
                    }
                }
            )
        }
        HorizontalRule()
        KeyValueRow("Total in this app", formatBytes(breakdown.usedBytes), monospace = true)
        KeyValueRow("Free on this device", formatBytes(breakdown.freeBytes), monospace = true)
        SmallText(
            "The disc copy and the texture pack are the two big items. Clearing either one never " +
                "touches your saves or your backups, and both can be made again from what you own."
        )
    }
}

@Composable
private fun StorageLineRow(
    line: StorageLine,
    breakdown: StorageBreakdown,
    canClear: Boolean,
    onClear: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 30.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LegendSwatch(storageColour(line.category))
            Text(
                line.category.label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                formatPercent(breakdown.shareOfUsed(line.category)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                formatBytes(line.bytes),
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SmallText(line.note, modifier = Modifier.weight(1f))
            if (line.category.freesWith != null) {
                TextButton(
                    onClick = onClear,
                    enabled = canClear,
                    modifier = Modifier.heightIn(min = ManageTarget)
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("  ${line.category.freesWith}")
                }
            }
        }
    }
}

@Composable
private fun StorageBar(breakdown: StorageBreakdown) {
    val total = breakdown.totalBytes.coerceAtLeast(1L)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().height(10.dp)) {
            breakdown.lines.forEach { line ->
                val weight = (line.bytes.toFloat() / total.toFloat()).coerceAtLeast(0.0001f)
                Box(Modifier.weight(weight).height(10.dp).padding(end = 2.dp)) {
                    Surface(
                        color = storageColour(line.category),
                        shape = RoundedCornerShape(4.dp),
                        modifier = Modifier.fillMaxWidth().height(10.dp)
                    ) {}
                }
            }
            Box(Modifier.weight((breakdown.freeBytes.toFloat() / total.toFloat()).coerceAtLeast(0.0001f)).height(10.dp)) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.fillMaxWidth().height(10.dp)
                ) {}
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            breakdown.lines.forEach { line ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    LegendSwatch(storageColour(line.category))
                    Text(
                        line.category.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                LegendSwatch(MaterialTheme.colorScheme.surfaceVariant)
                Text("Free", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun storageColour(category: StorageCategory): Color = when (category) {
    StorageCategory.DISC -> MaterialTheme.colorScheme.primary
    StorageCategory.TEXTURES -> MaterialTheme.colorScheme.tertiary
    StorageCategory.SAVES -> MaterialTheme.colorScheme.secondary
    StorageCategory.BACKUPS -> MaterialTheme.colorScheme.secondaryContainer
    StorageCategory.OTHER -> MaterialTheme.colorScheme.outline
}

/** Textures: install, cancel, and the one action that frees two gigabytes. */
@Composable
private fun TexturesPanel(
    state: LauncherState,
    actions: UIActions,
    busy: Boolean,
    onConfirm: (ManageConfirm) -> Unit
) {
    val textures = state.textures
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("HD textures")
            if (textures.installed) StatusChip("Installed", ChipTone.GOOD) else StatusChip("Not installed")
        }
        KeyValueRow("Size on disk", formatBytes(textures.bytes), monospace = true)
        if (textures.folder != null) KeyValueRow("Pack folder", textures.folder, monospace = true)
        ManagePathBlock(
            path = textures.path,
            label = "Where the native port reads custom textures",
            copy = actions.copyText
        )

        TextureInstallProgress(
            textures = textures,
            onInstall = actions.installTextures,
            onCancel = actions.cancelTextures,
            copyText = actions.copyText
        )

        HorizontalRule()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = actions.installTextures,
                enabled = !busy,
                modifier = Modifier.heightIn(min = ManageTarget)
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(if (textures.installed) "  Reinstall" else "  Install pack")
            }
            TextButton(
                onClick = { ManageConfirms.clearTextures(state)?.let(onConfirm) },
                enabled = textures.installed && textures.bytes > 0 && !busy,
                modifier = Modifier.heightIn(min = ManageTarget)
            ) {
                Text(
                    "Clear texture pack",
                    color = if (textures.installed && !busy) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        SmallText(
            "About ${formatBytes(TextureProgress.spec.size)} downloads once, is checked against its " +
                "SHA-256, then unpacks to ${formatBytes(TextureProgress.spec.unpacked)}. A cancelled " +
                "download keeps what arrived."
        )
    }
}

@Preview(name = "Manage — ready, phone", widthDp = 420, heightDp = 1600, showBackground = true)
@Composable
private fun ManageReadyPreview() {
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
        task = TaskState(),
        installedCores = listOf(
            InstalledCore(
                id = "core-a",
                buildId = "2026.11.20-arm",
                gameId = "GC6E01",
                abi = "armeabi-v7a",
                version = "0.6.1",
                path = "/data/user/0/dev.stonedmodder.colosseum.debug/files/native-core/cores/core-a/libsms_port.so",
                active = true
            )
        ),
        storage = base.storage.copy(texturesBytes = 1_993_416_270)
    )
    ColosseumTheme {
        ManageGameScreen(state = ready, actions = sampleActions())
    }
}

@Preview(name = "Manage — nothing installed", widthDp = 420, heightDp = 1200, showBackground = true)
@Composable
private fun ManageEmptyPreview() {
    val empty = sampleState().copy(
        disc = null,
        staged = null,
        textures = TextureState(),
        nativeCore = NativeCore.Missing(dev.stonedmodder.colosseum.core.MissingReason.METADATA_ABSENT),
        task = TaskState(),
        storage = dev.stonedmodder.colosseum.core.StorageInfo()
    )
    ColosseumTheme {
        ManageGameScreen(state = empty, actions = sampleActions())
    }
}

@Preview(name = "Manage — failed texture install", widthDp = 900, heightDp = 1400, showBackground = true)
@Composable
private fun ManageFailedPreview() {
    val failed = sampleState().copy(
        textures = TextureState(
            installed = false,
            task = TaskState(
                phase = TaskPhase.FAILED,
                title = "HD texture pack",
                detail = "The HD texture download failed its SHA-256 check, so it was discarded. Try again.",
                done = 1_995_371_172L,
                total = 1_995_371_172L,
                error = "The HD texture download failed its SHA-256 check, so it was discarded. Try again."
            )
        ),
        task = TaskState(),
        settings = sampleState().settings.copy(lastPage = StartPage.PLAY)
    )
    ColosseumTheme {
        ManageGameScreen(state = failed, actions = sampleActions())
    }
}