package dev.stonedmodder.colosseum.ui.main.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.NativeCoreMessages
import dev.stonedmodder.colosseum.core.TextureState
import dev.stonedmodder.colosseum.ui.theme.Dimens

/**
 * HD texture pack card. The pack is a download into app storage, so this card owns install,
 * cancel, verify status and removal — and it names the folder the native port reads.
 */
@Composable
fun TexturesCard(
    textures: TextureState,
    onInstall: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    copyText: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmRemove by remember { mutableStateOf(false) }
    val task = textures.task
    Panel(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("HD textures")
            if (textures.installed) StatusChip("Installed", ChipTone.GOOD) else StatusChip("Not installed")
            if (textures.installed && textures.verified) StatusChip("Checked", ChipTone.GOOD)
        }
        Text(
            if (textures.installed) {
                "All 7,498 of the game's textures, upscaled 4×, are in this app's storage. The native port " +
                    "reads them from the folder below — the pack is not copied into your disc."
            } else {
                "The pack replaces the game's textures with 4× upscaled versions. It is about 2 GB, downloaded " +
                    "once, and lives inside this app — the native port is pointed at it, it is never bundled " +
                    "with your disc."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (textures.installed) {
            HorizontalRule()
            KeyValueRow("Version", textures.version ?: "Unknown")
            KeyValueRow("Size on disk", formatBytes(textures.bytes), monospace = true)
            if (textures.folder != null) KeyValueRow("Game folder", textures.folder, monospace = true)
            PathBlock(
                path = textures.path,
                label = "The native port reads custom textures from here",
                copy = copyText
            )
            ToggleRow(
                title = "Use HD textures",
                description = "Turn the pack off without deleting it. The port reads this folder while the pack is on.",
                checked = textures.enabled,
                onCheckedChange = onToggleEnabled
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onInstall,
                    enabled = !task.running,
                    modifier = Modifier.heightIn(min = Dimens.touchTarget)
                ) {
                    Text("Reinstall")
                }
                TextButton(onClick = { confirmRemove = true }) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            }
        } else {
            HorizontalRule()
            Button(
                onClick = onInstall,
                enabled = !task.running,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Icon(Icons.Filled.Download, contentDescription = null)
                Text("  Install HD textures (about 2 GB)")
            }
            SmallText("Downloads over Wi-Fi and verifies against the pack's SHA-256 before it is unpacked. It can be removed at any time.")
        }

        if (task.running) {
            HorizontalRule()
            ProgressBlock(
                title = task.title.ifBlank { "Installing HD textures" },
                detail = task.detail,
                fraction = task.fraction,
                doneBytes = task.done.takeIf { it > 0 },
                totalBytes = task.total.takeIf { it > 0 },
                trailing = { TextButton(onClick = onCancel) { Text("Cancel") } }
            )
        }
        TaskFailureCard(task = task, onRetry = onInstall)
    }

    if (confirmRemove) {
        ConfirmDialog(
            title = "Remove HD textures?",
            text = "The 2 GB pack is deleted from this app. Your disc and saves are untouched, and you can download it again.",
            confirmLabel = "Remove pack",
            onConfirm = onRemove,
            onDismiss = { confirmRemove = false }
        )
    }
}

/**
 * The native port this build carries. A core is either present (with the build id its own metadata
 * reports) or absent with a reason; there is no emulator to pick and no package name to show.
 */
@Composable
fun NativeCoreCard(
    core: NativeCore,
    onRefresh: () -> Unit,
    onInstall: () -> Unit,
    copyText: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Panel(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("Native port")
            when (core) {
                is NativeCore.Installed -> StatusChip("Installed", ChipTone.GOOD)
                is NativeCore.Missing -> StatusChip("Not installed", ChipTone.WARN)
            }
        }

        when (core) {
            is NativeCore.Installed -> {
                Text(
                    "This build contains the native port. Play starts it directly.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                HorizontalRule()
                KeyValueRow("Build", core.buildId, monospace = true)
                core.discId?.let { KeyValueRow("Built for disc", it, monospace = true) }
                PathBlock(
                    path = core.path,
                    label = "Native core library",
                    copy = copyText
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onInstall,
                        modifier = Modifier.heightIn(min = Dimens.touchTarget)
                    ) { Text("Install another core") }
                    OutlinedButton(
                        onClick = onRefresh,
                        modifier = Modifier.heightIn(min = Dimens.touchTarget)
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Check again")
                    }
                }
                SmallText("Installed cores are managed in Settings.")
            }

            is NativeCore.Missing -> {
                MessageCard(
                    icon = Icons.Filled.Warning,
                    title = "Native port not installed",
                    body = NativeCoreMessages.missing(core)
                        ?: "The launcher has not identified a native core in this build.",
                    tone = ChipTone.WARN
                )
                SmallText(
                    "Expected: files/native-core/port.json with the core's build id, and libsms_port.so " +
                        "for this device's ABI."
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onInstall,
                        modifier = Modifier.heightIn(min = Dimens.touchTarget)
                    ) { Text("Install native core") }
                    OutlinedButton(
                        onClick = onRefresh,
                        modifier = Modifier.heightIn(min = Dimens.touchTarget)
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Check again")
                    }
                }
            }
        }
    }
}
