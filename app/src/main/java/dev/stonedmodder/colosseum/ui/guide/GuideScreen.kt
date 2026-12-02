package dev.stonedmodder.colosseum.ui.guide

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.NativeCoreMessages
import dev.stonedmodder.colosseum.core.textures.TexturePackSpec
import dev.stonedmodder.colosseum.ui.main.UIActions
import dev.stonedmodder.colosseum.ui.main.components.ChipTone
import dev.stonedmodder.colosseum.ui.main.components.HorizontalRule
import dev.stonedmodder.colosseum.ui.main.components.KeyValueRow
import dev.stonedmodder.colosseum.ui.main.components.NumberedStep
import dev.stonedmodder.colosseum.ui.main.components.Panel
import dev.stonedmodder.colosseum.ui.main.components.ScreenHeader
import dev.stonedmodder.colosseum.ui.main.components.SectionLabel
import dev.stonedmodder.colosseum.ui.main.components.SmallText
import dev.stonedmodder.colosseum.ui.main.components.StatusChip
import dev.stonedmodder.colosseum.ui.main.components.formatBytes
import dev.stonedmodder.colosseum.ui.main.sampleActions
import dev.stonedmodder.colosseum.ui.main.sampleState
import dev.stonedmodder.colosseum.ui.manage.GamepadHintBar
import dev.stonedmodder.colosseum.ui.manage.ManageTarget
import dev.stonedmodder.colosseum.ui.manage.ManagePathBlock
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme
import dev.stonedmodder.colosseum.ui.theme.Dimens

/**
 * Guide: what this app is, what it deliberately is not, and what to do when a step fails.
 *
 * Every claim here was read out of the code rather than the README:
 *
 *  - `DiscReader` accepts GC6E01 and GXXE01 at revision 0, reads CISO directly, and refuses a Wii
 *    disc, an archive, a compressed RVZ/GCZ/WIA, a trimmed image, a damaged CISO, a PAL/JPN
 *    release and a revision above 0, each with its own sentence.
 *  - `NativeCoreInstaller` only accepts a core whose `port.json` names GC6E01, and only an ELF for
 *    32-bit ARM or AArch64 with a matching class — so an XD disc is recognised but has no core.
 *  - `TextureInstaller` downloads ~2 GB to a `.part` file with resume, checks the published
 *    SHA-256, then unpacks. The on/off switch is real: it writes `textures` into
 *    `files/game-settings.json`, which becomes `SMS_TEXTURE_PACKS` for the core at boot.
 *  - Crash reports read Android's `crash` log buffer and keep the newest `crash:` line plus its
 *    context (`core/diagnostics/CrashReports.kt`). Nothing is invented, and "no crash in the log"
 *    is a normal state.
 */
@Composable
fun GuideScreen(
    state: LauncherState = LauncherState(),
    actions: UIActions,
    modifier: Modifier = Modifier,
    onOpenManage: (() -> Unit)? = null
) {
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
                eyebrow = "Read me once",
                title = "How to play",
                description = "Bring your own disc, let the app prepare it, then hand over to the native port. " +
                    "Nothing is built, patched or emulated on this device."
            )

            YourStatePanel(state = state, actions = actions, onOpenManage = onOpenManage)

            WhatYouNeedPanel(actions = actions)

            MakeYourOwnImagePanel()

            NotIncludedPanel()

            ControllerPanel()

            TroubleshootingPanel(state = state, actions = actions)
        }

        GamepadHintBar()
    }
}

/**
 * The live half of the guide: the four things Play needs, in the words the rest of the app uses,
 * so a player reading the guide does not have to compare it with another screen.
 */
@Composable
private fun YourStatePanel(
    state: LauncherState,
    actions: UIActions,
    onOpenManage: (() -> Unit)?
) {
    val disc = state.disc
    val core = state.nativeCore
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("Your setup right now")
            if (state.readyToPlay) StatusChip("Ready", ChipTone.GOOD) else StatusChip("Not ready", ChipTone.WARN)
        }
        GuideStateRow(
            title = "Disc image",
            value = when {
                disc == null -> "Not chosen"
                !disc.supported -> "Chosen, but not playable"
                else -> "${disc.title ?: disc.displayName} · ${disc.gameId} rev ${disc.revision}"
            },
            tone = when {
                disc == null -> ChipTone.WARN
                !disc.supported -> ChipTone.BAD
                else -> ChipTone.GOOD
            }
        )
        GuideStateRow(
            title = "Copy the port opens",
            value = state.staged?.let { "Verified · ${formatBytes(it.bytes)}" } ?: "Not copied",
            tone = if (state.staged != null) ChipTone.GOOD else ChipTone.WARN
        )
        GuideStateRow(
            title = "Native core",
            value = when (core) {
                is NativeCore.Installed -> "Build ${core.buildId}"
                is NativeCore.Missing -> NativeCoreMessages.missing(core) ?: "Not installed"
            },
            tone = if (core is NativeCore.Installed) ChipTone.GOOD else ChipTone.BAD
        )
        GuideStateRow(
            title = "HD textures",
            value = if (state.textures.installed) {
                "Installed · ${formatBytes(state.textures.bytes)}"
            } else {
                "Not installed — optional"
            },
            tone = if (state.textures.installed) ChipTone.GOOD else ChipTone.NEUTRAL
        )
        HorizontalRule()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (disc == null) {
                Button(onClick = actions.pickDisc, modifier = Modifier.heightIn(min = ManageTarget)) {
                    Text("Choose disc image")
                }
            }
            if (core is NativeCore.Missing) {
                OutlinedButton(onClick = actions.installNativeCore, modifier = Modifier.heightIn(min = ManageTarget)) {
                    Text("Install a core")
                }
            }
            if (onOpenManage != null) {
                TextButton(onClick = onOpenManage, modifier = Modifier.heightIn(min = ManageTarget)) {
                    Text("Manage game")
                }
            }
        }
    }
}

@Composable
private fun GuideStateRow(title: String, value: String, tone: ChipTone) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 38.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        StatusChip(
            when (tone) {
                ChipTone.GOOD -> "OK"
                ChipTone.WARN -> "Needed"
                ChipTone.BAD -> "Missing"
                ChipTone.NEUTRAL -> "Optional"
            },
            tone
        )
    }
}

/** What to have in hand before pressing anything. */
@Composable
private fun WhatYouNeedPanel(actions: UIActions) {
    Panel {
        SectionLabel("What you need")
        Text(
            "This app ships no game, no textures and no saves. It works with a disc image you made from " +
                "a disc you own.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        HorizontalRule()
        NumberedStep(
            number = 1,
            title = "A North American Pokémon Colosseum disc (GC6E01, revision 0)",
            body = "The native core this app installs is built from that release. The European (GC6P01) " +
                "and Japanese (GC6J01) discs are recognised and refused by name, not by a crash. " +
                "Revision 0 means the original pressing, not a later reprint."
        )
        NumberedStep(
            number = 2,
            title = "A Pokémon XD disc (GXXE01) is recognised, not playable",
            body = "The disc reader knows XD: Gale of Darkness and will check its header and file table. " +
                "The core installer only accepts a core built for GC6E01, so an XD image has no core " +
                "here to start it. Nothing is downloaded to change that."
        )
        NumberedStep(
            number = 3,
            title = "About 1.4 GB for the disc copy and 2 GB for the HD textures",
            body = "The disc is copied inside the app so the port can open it by path; the texture pack " +
                "is optional. Free space is checked before the copy starts, and the copy is refused " +
                "with the exact shortfall if it does not fit."
        )
        NumberedStep(
            number = 4,
            title = "No emulator, and nothing to install from a store",
            body = "The game runs as a native port (libsms_port.so) that ships with a build of this app. " +
                "If that library or its port.json is absent, Play says so and names the file."
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = actions.pickDisc, modifier = Modifier.heightIn(min = ManageTarget)) {
                Text("Choose disc image")
            }
            OutlinedButton(onClick = actions.refresh, modifier = Modifier.heightIn(min = ManageTarget)) {
                Text("Re-check my setup")
            }
        }
    }
}

/** Making the image, without telling anyone where to find one. */
@Composable
private fun MakeYourOwnImagePanel() {
    Panel {
        SectionLabel("Making the disc image yourself")
        Text(
            "A GameCube disc is read by the console it was made for. The usual route is a Wii or " +
                "GameCube running a homebrew disc dumper, which writes the disc to an SD card or over " +
                "the network as a plain .iso (some dumpers call it .gcm — the two are the same layout " +
                "and this app accepts either name).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HorizontalRule()
        NumberedStep(
            number = 1,
            title = "Dump the whole disc, not a trimmed copy",
            body = "A trimmed image drops the padding the game still reads. The app checks the file " +
                "table and reports the shortfall in MB when the file stops early."
        )
        NumberedStep(
            number = 2,
            title = "Keep it as a plain ISO",
            body = "A .ciso is read directly. .rvz, .gcz and .wia are recognised but have to be " +
                "converted back to a plain ISO first — the app says which one it found."
        )
        NumberedStep(
            number = 3,
            title = "Check the size and the id",
            body = "A full North American Colosseum image is about 1.4 GB, and its first six bytes are " +
                "GC6E01. A ZIP, 7z or RAR is an archive, not an image: extract it and choose the " +
                "file inside."
        )
        NumberedStep(
            number = 4,
            title = "Choose it on the Play screen",
            body = "The app reads the header, the file table and the size through Android's file picker, " +
                "then copies it into its own storage with a read permission that survives a reboot."
        )
        SmallText(
            "This app never downloads a disc image and has no list of places to find one. A dump of a " +
                "disc you own is the only input it is designed for."
        )
    }
}

/** The honest "not here" list, so nobody hunts for a button. */
@Composable
private fun NotIncludedPanel() {
    Panel(tone = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "What this app does not include",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        NotIncluded(
            "The game, a BIOS, textures or saves",
            "You bring a disc image you made. The texture pack is a separate download, and saves come " +
                "from your own memory card."
        )
        NotIncluded(
            "An emulator",
            "There is no GameCube emulation anywhere in the path. The game runs as a native port built " +
                "for arm."
        )
        NotIncluded(
            "Building or patching the port on the phone",
            "The desktop launcher compiles the port from your disc with CMake. Android cannot, and this " +
                "app does not pretend to: it installs a core that was already built."
        )
        NotIncluded(
            "Randomizer, difficulty and build-time patches",
            "Those rewrite the port while the desktop launcher builds it. The settings this app does " +
                "have — Gameplay, Display, Graphics, Controls, Audio — are written into the file the " +
                "core reads at boot, so each one changes what the game actually does."
        )
        NotIncluded(
            "Online rooms, trades, team builder, GBA link",
            "All of them need a server or a second game build. None of it is here."
        )
        NotIncluded(
            "Save editing and a party/box browser",
            "Saves are imported, exported, backed up and restored as files. The app does not read " +
                "Pokémon out of them."
        )
        NotIncluded(
            "Automatic updates, Steam shortcuts, Discord presence",
            "Builds are sideloaded, and the other two are desktop-shell integrations."
        )
        NotIncluded(
            "A crash report the app invents",
            "Settings → Crash reports shows the newest crash the core logged, exactly as Android's log " +
                "held it. If the core printed nothing, the page says so rather than making one up."
        )
    }
}

@Composable
private fun NotIncluded(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        SmallText(body)
    }
}

/**
 * The controller map, limited to what the launcher actually handles.
 *
 * The game's own pad mapping belongs to the port (SDL's standard gamepad layout) and is not
 * configurable from this app, so this panel says that instead of inventing a button table.
 */
@Composable
private fun ControllerPanel() {
    Panel {
        SectionLabel("Controller")
        Text(
            "D-pad and the left stick move the focus ring, A activates the focused control and B goes " +
                "back. Every control on this screen is at least 56 dp tall so a thumb can hit it while " +
                "the device is held in two hands. Touch works everywhere, with or without a pad.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                HintLine("D-pad / left stick", "move the focus ring")
                HintLine("A", "select, open, confirm")
                HintLine("B", "back, or close a dialog")
                HintLine("Touch", "tap anything; scroll by dragging")
            }
        }
        HorizontalRule()
        Text(
            "Inside the game, the port reads the pad itself through SDL, and an on-screen touch pad " +
                "with an analogue stick is available while a game is running. Neither is remappable " +
                "from this app.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SmallText(
            "There is no global shortcut key. Start does not open Settings, and nothing is bound to " +
                "the shoulder buttons."
        )
    }
}

@Composable
private fun HintLine(button: String, action: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            shape = RoundedCornerShape(5.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Text(
                button,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
        }
        Text(action, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Troubleshooting, in the order a setup actually fails: the disc first, then the copy, then the
 * core, then the run itself. Each entry names the sentence the app shows, so a player can match
 * what is on screen to a paragraph here.
 */
@Composable
private fun TroubleshootingPanel(state: LauncherState, actions: UIActions) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
            Text(
                "Troubleshooting",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Trouble(
            "My disc image is refused",
            listOf(
                "The message names the reason, and the reason decides the fix:",
                "· \"This is a Wii disc file\" — a GameCube port cannot read a Wii image.",
                "· \"This is a RVZ/GCZ/WIA image\" — convert it back to a plain ISO first.",
                "· \"This is a ZIP archive\" (or 7z, RAR) — extract the image and choose that file.",
                "· \"This CISO file is damaged\" — dump or convert it again.",
                "· \"This disc image is incomplete: it is X MB, but the game needs Y MB\" — the dump " +
                    "did not finish; dump it again.",
                "· \"This is the European/Japanese … disc\" — only the North American GC6E01 revision 0 " +
                    "release is supported.",
                "· \"This is revision N of …\" — a reprint, not the original release."
            ).joinToString("\n")
        )

        Trouble(
            "Play says the disc is not copied yet",
            "The native port opens a file path, not Android's content URI, so the image has to be " +
                "copied into the app first. Press Copy the disc on the disc card (or Copy the disc in " +
                "Manage game). The copy is verified against the source before it is used, and a failed " +
                "copy leaves any previous copy alone."
        )

        Trouble(
            "Play says the native port is not installed",
            listOf(
                "The exact sentence depends on what is missing:",
                "· ${NativeCoreMessages.LIBRARY_ABSENT}",
                "· ${NativeCoreMessages.METADATA_ABSENT}",
                "· ${NativeCoreMessages.METADATA_UNREADABLE}",
                "· ${NativeCoreMessages.BUILD_ID_ABSENT}",
                "Install a core from a .zip that holds libsms_port.so plus port.json, or the .so on its " +
                    "own. The launcher reads the ELF header first: this build runs 32-bit armeabi-v7a, " +
                    "so an x86 or mismatched library is refused before anything is copied."
            ).joinToString("\n")
        )

        Trouble(
            "Play says the disc does not match the core",
            "A core whose port.json names a disc only runs that disc. A core built for GC6E01 refuses " +
                "an XD image, and a core built for XD refuses Colosseum. Install a core built for the " +
                "disc you chose, or choose the disc the core was built for. The Play card names both " +
                "ids."
        )

        Trouble(
            "The game closes, freezes or the device gets hot",
            listOf(
                "Open Settings → Crash reports. It shows the newest crash the core logged — the crash " +
                    "line, the signal and address, and the log around it — and Copy puts that text on the " +
                    "clipboard. The app reads Android's crash log buffer; it cannot read the kernel's " +
                    "tombstone, and it never invents a report.",
                "If that page says there is no crash in the log, the core did not print one. The activity " +
                    "log (terminal button in the title bar) still holds the disc check, the copy result, " +
                    "the core that was chosen and the launch route.",
                "If the device is hot, clear the HD texture pack in Manage game: the 2 GB of textures is " +
                    "the biggest load on memory and the driver."
            ).joinToString("\n\n")
        )

        Trouble(
            "The textures look plain",
            listOf(
                "The pack is optional. Check Manage game → HD textures: if it says Not installed, press " +
                    "Install pack (about ${formatBytes(TexturePackSpec.COLOSSEUM_4X.size)}).",
                "If it is installed, the path shown there is the folder the port reads. Turning " +
                    "\"Use HD textures\" off keeps the 2 GB on disk and writes the switch into " +
                    "game-settings.json, which the core boots with as SMS_TEXTURE_PACKS=0; it does not " +
                    "move or delete the folder.",
                "A failed install names the step it died on — download, SHA-256 check or unpack — and a " +
                    "cancelled download keeps what already arrived, so pressing Install continues from " +
                    "there."
            ).joinToString("\n\n")
        )

        Trouble(
            "There is not enough space",
            "The disc copy is about 1.4 GB and the texture pack about 2 GB. Manage game shows what each " +
                "one costs and what clearing it frees, with the exact byte count in the confirmation. " +
                "Clearing either never touches saves or backups."
        )

        Trouble(
            "My saves",
            "Import a .gci exported by a memory-card tool on the Saves screen; export one back the same " +
                "way. Back up all writes a dated zip with a manifest, and a restore backs up the current " +
                "state first. Every file the app keeps is SHA-256 fingerprinted, so two copies of one " +
                "save can be compared."
        )

        HorizontalRule()
        SectionLabel("Your paths")
        ManagePathBlock(
            path = state.staged?.path,
            label = "The disc copy the port opens",
            copy = actions.copyText
        )
        ManagePathBlock(
            path = state.textures.path,
            label = "The folder the port reads textures from",
            copy = actions.copyText
        )
        KeyValueRow("Texture pack", TexturePackSpec.COLOSSEUM_4X.version, monospace = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = actions.refresh, modifier = Modifier.heightIn(min = ManageTarget)) {
                Text("Re-check everything")
            }
            TextButton(
                onClick = {
                    actions.copyText(
                        listOf(
                            "app ${state.appVersion}",
                            "disc ${state.disc?.gameId ?: "none"} ${state.disc?.displayName.orEmpty()}",
                            "staged ${state.staged?.path ?: "none"}",
                            "core ${(state.nativeCore as? NativeCore.Installed)?.buildId ?: "missing"}",
                            "textures ${if (state.textures.installed) state.textures.version ?: "installed" else "not installed"}"
                        ).joinToString("\n")
                    )
                },
                modifier = Modifier.heightIn(min = ManageTarget)
            ) { Text("Copy my setup") }
        }
        SmallText("Paste that into a bug report: it is the same set of facts the app checks on every refresh.")
    }
}

@Composable
private fun Trouble(question: String, answer: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            question,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(answer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Preview(name = "Guide — dark, phone", widthDp = 420, heightDp = 2200, showBackground = true)
@Composable
private fun GuidePreview() {
    ColosseumTheme {
        GuideScreen(state = sampleState(), actions = sampleActions())
    }
}

@Preview(name = "Guide — empty setup, light", widthDp = 900, heightDp = 1400, showBackground = true)
@Composable
private fun GuideEmptyPreview() {
    ColosseumTheme(mode = dev.stonedmodder.colosseum.core.ThemeMode.LIGHT) {
        GuideScreen(state = sampleState().copy(disc = null, staged = null), actions = sampleActions())
    }
}