package dev.stonedmodder.colosseum.ui.main.components

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Monitor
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.NativeCoreMessages
import dev.stonedmodder.colosseum.core.SecondScreenInfo
import dev.stonedmodder.colosseum.core.SecondScreenMode
import dev.stonedmodder.colosseum.core.Settings
import dev.stonedmodder.colosseum.core.ThemeMode
import dev.stonedmodder.colosseum.ui.main.UIActions
import dev.stonedmodder.colosseum.ui.theme.Dimens
import kotlin.math.roundToInt

/** Group title plus a hairline card. */
@Composable
fun SettingsGroup(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel(title)
        Panel { content() }
    }
}

/** Theme, text scale. Everything here writes straight through to storage. */
@Composable
fun AppearanceSection(
    settings: Settings,
    onChange: ((Settings) -> Settings) -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsGroup("Appearance", modifier) {
        SettingRow(
            title = "Theme",
            description = "Dark is the launcher's canvas. System follows Android's day/night setting."
        ) {
            SegmentedChoice(
                options = listOf(
                    Choice(ThemeMode.DARK, "Dark"),
                    Choice(ThemeMode.LIGHT, "Light"),
                    Choice(ThemeMode.SYSTEM, "System")
                ),
                selected = settings.theme,
                onSelect = { mode -> onChange { it.copy(theme = mode) } }
            )
        }
        HorizontalRule()
        SliderSetting(
            title = "UI scale",
            value = settings.uiScale,
            range = 0.85f..1.3f,
            steps = 8,
            description = "Sizes text and controls. Useful when the handheld is held further away.",
            valueLabel = { "${(it * 100).roundToInt()}%" },
            onValueChange = { scale -> onChange { it.copy(uiScale = scale) } }
        )
    }
}

private fun secondScreenModeLabel(mode: SecondScreenMode): String = when (mode) {
    SecondScreenMode.OFF -> "Off"
    SecondScreenMode.COMPANION -> "Companion"
    SecondScreenMode.STATUS -> "Status"
    SecondScreenMode.SAVES -> "Saves"
}

private fun secondScreenModeNote(mode: SecondScreenMode): String = when (mode) {
    SecondScreenMode.OFF -> "The second display stays dark. The main window works exactly as it does now."
    SecondScreenMode.COMPANION -> "Tabs for status, saves and the log — the panel you want on an AYN Thor."
    SecondScreenMode.STATUS -> "Only the play panel: disc, progress and the launch button."
    SecondScreenMode.SAVES -> "Only the save list, for one-tap backups while the native port has the screen."
}

/** What the app found on the other display, and what it will put there. */
@Composable
fun SecondScreenSection(
    settings: Settings,
    secondScreen: SecondScreenInfo?,
    onChange: ((Settings) -> Settings) -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsGroup("Second screen", modifier) {
        SettingRow(
            title = "Panel mode",
            description = "The companion panel reads the same state as this window; it never has its own copy."
        ) {
            SegmentedChoice(
                options = SecondScreenMode.entries.map { Choice(it, secondScreenModeLabel(it)) },
                selected = settings.secondScreenMode,
                onSelect = { mode -> onChange { it.copy(secondScreenMode = mode) } }
            )
        }
        SmallText(secondScreenModeNote(settings.secondScreenMode))
        HorizontalRule()
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                Modifier.padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    Icons.Filled.Monitor,
                    contentDescription = null,
                    tint = if (secondScreen != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (secondScreen == null) {
                        Text(
                            "No second screen detected",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        SmallText(
                            "This device reports one display. On a wide screen the same panel content sits beside " +
                                "the main window instead, so nothing here is Thor-only."
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Second screen — ${secondScreen.widthDp}×${secondScreen.heightDp}, " +
                                    "${secondScreen.refreshHz.roundToInt()} Hz",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            StatusChip(if (secondScreen.active) "Showing" else "Idle", if (secondScreen.active) ChipTone.GOOD else ChipTone.NEUTRAL)
                        }
                        SmallText(
                            "${secondScreen.label}. It mirrors the disc, live progress and your saves, and can back " +
                                "up saves without leaving the game."
                        )
                        if (!secondScreen.presentationCapable) {
                            SmallText(
                                "This display refused an overlay window, so the app will open the companion as a " +
                                    "separate window on it instead."
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The native port: what is installed, which core Play starts, and the one way to add or remove
 * one. The picker is the only path in, and the card repeats the refusal when a chosen file is not
 * a core — the launcher verifies the ELF header before it copies anything.
 */
@Composable
fun NativeCoreSection(
    state: LauncherState,
    onRefresh: () -> Unit,
    onInstall: () -> Unit,
    onActivate: (String) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val core = state.nativeCore
    var pendingRemoval by remember { mutableStateOf<String?>(null) }

    SettingsGroup("Native port", modifier) {
        when (core) {
            is NativeCore.Installed -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Installed",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    StatusChip("Ready", ChipTone.GOOD)
                }
                KeyValueRow("Build", core.buildId, monospace = true)
                core.discId?.let { KeyValueRow("Built for disc", it, monospace = true) }
                KeyValueRow("Library", core.path, monospace = true)
                SmallText(
                    "Play starts this port directly. Saves and textures stay in this app's storage."
                )
            }

            is NativeCore.Missing -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Not installed",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    StatusChip("Missing", ChipTone.WARN)
                }
                SmallText(
                    NativeCoreMessages.missing(core)
                        ?: "The launcher has not identified a native core in this build."
                )
                KeyValueRow("Expected metadata", "files/native-core/port.json", monospace = true)
                KeyValueRow("Expected library", "libsms_port.so", monospace = true)
            }
        }

        state.coreNotice?.let { notice ->
            MessageCard(
                icon = Icons.Filled.Info,
                title = if (core is NativeCore.Installed) "Last change" else "What happened",
                body = notice,
                tone = if (core is NativeCore.Installed) ChipTone.NEUTRAL else ChipTone.WARN
            )
        }

        if (state.installedCores.isNotEmpty()) {
            HorizontalRule()
            SectionLabel("Installed cores")
            state.installedCores.forEach { entry ->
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
                        entry.gameId?.let { "built for $it" }
                    ).joinToString(" · ")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!entry.active) {
                        TextButton(onClick = { onActivate(entry.id) }) { Text("Use this core") }
                    }
                    TextButton(onClick = { pendingRemoval = entry.id }) { Text("Remove") }
                }
            }
        }

        HorizontalRule()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onInstall,
                modifier = Modifier.heightIn(min = Dimens.touchTarget)
            ) { Text("Install native core") }
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier.heightIn(min = Dimens.touchTarget)
            ) { Text("Check again") }
        }
        SmallText(
            "Choose a build's .zip (it must contain libsms_port.so) or the library on its own. " +
                "The launcher reads the ELF header and the build's port.json before anything is installed."
        )
    }

    pendingRemoval?.let { id ->
        ConfirmDialog(
            title = "Remove this native core?",
            text = "The core's files are deleted from this app. Your disc, saves and textures are not touched. You can install it again from the same file.",
            confirmLabel = "Remove core",
            onConfirm = {
                pendingRemoval = null
                onRemove(id)
            },
            onDismiss = { pendingRemoval = null }
        )
    }
}

/** Texture pack controls mirrored from the Play screen, for when the pack is already installed. */
@Composable
fun TexturesSection(
    state: LauncherState,
    actions: UIActions,
    onOpenPlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val textures = state.textures
    var confirmRemove by remember { mutableStateOf(false) }
    SettingsGroup("Textures", modifier) {
        if (!textures.installed) {
            Text("HD textures are not installed", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            SmallText("The 2 GB pack is downloaded on the Play screen. It is not needed to play, but the game looks plain without it.")
            Button(onClick = onOpenPlay, modifier = Modifier.heightIn(min = Dimens.touchTarget)) { Text("Go to Play") }
        } else {
            ToggleRow(
                title = "Use HD textures",
                description = "Keeps the pack installed but tells the native port to ignore it.",
                checked = textures.enabled,
                onCheckedChange = actions.setTexturesEnabled
            )
            HorizontalRule()
            KeyValueRow("Version", textures.version ?: "Unknown")
            KeyValueRow("Size", formatBytes(textures.bytes), monospace = true)
            if (textures.folder != null) KeyValueRow("Game folder", textures.folder, monospace = true)
            PathBlock(textures.path, label = "Native port custom textures path", copy = actions.copyText)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onOpenPlay) { Text("Install options") }
                TextButton(onClick = { confirmRemove = true }) {
                    Text("Remove pack", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (confirmRemove) {
        ConfirmDialog(
            title = "Remove HD textures?",
            text = "The pack (${formatBytes(textures.bytes)}) is deleted from this app's storage. Your disc and saves are untouched.",
            confirmLabel = "Remove pack",
            onConfirm = actions.removeTextures,
            onDismiss = { confirmRemove = false }
        )
    }
}

/** Bar showing what the app's own storage is spent on against free space. */
@Composable
fun StorageSection(state: LauncherState, modifier: Modifier = Modifier) {
    val storage = state.storage
    val used = storage.texturesBytes + storage.savesBytes + storage.backupsBytes
    SettingsGroup("Storage", modifier) {
        KeyValueRow("Textures", formatBytes(storage.texturesBytes), monospace = true)
        KeyValueRow("Saves", formatBytes(storage.savesBytes), monospace = true)
        KeyValueRow("Backups", formatBytes(storage.backupsBytes), monospace = true)
        HorizontalRule()
        KeyValueRow("Free on this device", formatBytes(storage.freeBytes), monospace = true)
        StackedBar(
            segments = listOf(
                StorageSegment("Textures", storage.texturesBytes, MaterialTheme.colorScheme.primary),
                StorageSegment("Saves", storage.savesBytes, MaterialTheme.colorScheme.secondary),
                StorageSegment("Backups", storage.backupsBytes, MaterialTheme.colorScheme.tertiary),
                StorageSegment("Free", storage.freeBytes, MaterialTheme.colorScheme.surfaceVariant)
            )
        )
        SmallText(
            "The app keeps this content inside its own folder (${formatBytes(used)} used). Android may clear it if " +
                "storage runs out, which is why saves are backed up rather than kept only in memory."
        )
    }
}

private data class StorageSegment(val label: String, val bytes: Long, val color: androidx.compose.ui.graphics.Color)

@Composable
private fun StackedBar(segments: List<StorageSegment>) {
    val total = segments.sumOf { it.bytes }.coerceAtLeast(1L)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .padding(vertical = 0.dp)
        ) {
            segments.forEach { segment ->
                val weight = (segment.bytes.toFloat() / total.toFloat()).coerceAtLeast(0.0001f)
                Box(
                    Modifier
                        .weight(weight)
                        .height(10.dp)
                        .padding(end = 2.dp)
                ) {
                    Surface(color = segment.color, shape = RoundedCornerShape(4.dp), modifier = Modifier.fillMaxWidth().height(10.dp)) {}
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            segments.forEach { segment ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(color = segment.color, shape = RoundedCornerShape(2.dp), modifier = Modifier.size(8.dp)) {}
                    Text(segment.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Version, credits, licence and the two switches that change what the shell shows. */
@Composable
fun AboutSection(
    state: LauncherState,
    actions: UIActions,
    modifier: Modifier = Modifier
) {
    SettingsGroup("About", modifier) {
        KeyValueRow("App version", state.appVersion.ifBlank { "unknown" }, monospace = true)
        HorizontalRule()
        Text(
            "Built on Colosseum Launcher by chasem-dev",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        SmallText(
            "The desktop launcher's MIT-licensed work — its disc checks, texture pack and save handling — is the " +
                "basis for this port. Not affiliated with Nintendo, Creatures, GAME FREAK or The Pokémon Company. " +
                "No game data is included; you bring your own disc."
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            SmallText("MIT licence · source available with the app")
        }
        HorizontalRule()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { actions.openUrl("https://github.com/StonedModder/orre-launcher-android/releases") }) {
                Text("What's new")
            }
            TextButton(onClick = { actions.copyText(state.appVersion) }) { Text("Copy version") }
        }
        SmallText("What's new opens the release notes in your browser — this app does not download updates itself.")
        HorizontalRule()
        ToggleRow(
            title = "Show the activity log",
            description = "The console under the screen. Same log the companion panel can show.",
            checked = state.settings.showLog,
            onCheckedChange = { show -> actions.updateSettings { it.copy(showLog = show) } }
        )
        ToggleRow(
            title = "Advanced options",
            description = "Screen-awake and maintenance actions.",
            checked = state.settings.showAdvanced,
            onCheckedChange = { show -> actions.updateSettings { it.copy(showAdvanced = show) } }
        )
        if (state.settings.showAdvanced) {
            HorizontalRule()
            ToggleRow(
                title = "Keep the screen awake",
                description = "Only while a download or backup runs. Off means Android may dim the screen.",
                checked = state.settings.keepAwake,
                onCheckedChange = { keep -> actions.updateSettings { it.copy(keepAwake = keep) } }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = actions.refresh) { Text("Refresh everything") }
                TextButton(onClick = actions.clearLog) { Text("Clear log") }
            }
            Text(
                "Full app state, last page and the changelog marker are rebuilt on every refresh. Nothing is " +
                    "cached outside this app's folder.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Debug builds only: a way to see a screen that a running game would otherwise have to produce.
 *
 * The row is compiled into every build on purpose — the preview then cannot drift away from the
 * real surface without the debug build failing to compile — but it is only offered when
 * [dev.stonedmodder.colosseum.BuildConfig.DEBUG] is set, and release builds never show it.
 */
@Composable
fun DeveloperSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    SettingsGroup("Developer — debug builds only", modifier) {
        SettingRow(
            title = "Preview touch pad",
            description = "Draws the on-screen GameCube pad over an empty game surface, exactly as " +
                "the running game gets it, and writes every change to touchpad/pad.jsonl."
        ) {
            TextButton(onClick = {
                context.startActivity(
                    Intent(context, dev.stonedmodder.colosseum.GameActivity::class.java)
                        .putExtra(
                            dev.stonedmodder.colosseum.GameActivity.EXTRA_PREVIEW_TOUCH_PAD,
                            true
                        )
                )
            }) { Text("Open") }
        }
    }
}
