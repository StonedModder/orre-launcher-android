package dev.stonedmodder.colosseum.ui.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.ui.main.components.NumberedStep
import dev.stonedmodder.colosseum.ui.main.components.Panel
import dev.stonedmodder.colosseum.ui.main.components.ScreenBody
import dev.stonedmodder.colosseum.ui.main.components.ScreenHeader
import dev.stonedmodder.colosseum.ui.main.components.SectionLabel
import dev.stonedmodder.colosseum.ui.main.components.SmallText
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme

/**
 * Guide: one scrollable page that tells the truth about how the port works, in the order a new
 * player needs it. The desktop-only section is explicit rather than apologetic.
 */
@Composable
fun GuideScreen(actions: UIActions, modifier: Modifier = Modifier) {
    ScreenBody(modifier) {
        ScreenHeader(
            eyebrow = "Read me once",
            title = "How to play",
            description = "Five steps, then the native port takes over. Nothing is built or patched on the phone."
        )

        Panel {
            SectionLabel("Start here")
            Step(
                number = 1,
                title = "The native port runs the game",
                body = "This launcher does not emulate GameCube hardware. It starts the native port that " +
                    "ships with the build — the same decompilation-based port the desktop launcher runs. " +
                    "If the port is missing, Play names the exact file and build it expected; there is no " +
                    "emulator to install from a store."
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Step(
                number = 2,
                title = "Choose your own disc image",
                body = "On the Play screen, press Choose disc image and pick the .iso or .gcm you made from your " +
                    "North American Pokémon Colosseum disc. The app reads the header to confirm it is GC6E01 " +
                    "revision 0 and that the file is complete. A compressed .ciso, .rvz, .gcz or .wia is " +
                    "recognised but must be converted back to a plain ISO first; a Wii image, an archive or a " +
                    "trimmed file is refused with the reason."
            ) {
                TextButton(onClick = { actions.pickDisc() }) { Text("Choose disc image now") }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Step(
                number = 3,
                title = "Install the HD textures",
                body = "Press Install HD textures on the Play screen. About 2 GB downloads once into this app, " +
                    "verified against its SHA-256, then unpacked. The native port reads the folder this app " +
                    "shows; the pack is never copied into your disc, and turning it off leaves the folder in " +
                    "place."
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Step(
                number = 4,
                title = "Bring your saves across",
                body = "A memory-card tool exports a single save as a .gci file. Import it on the Saves screen. " +
                    "To go the other way, export a save here and import it back into your memory card. Every " +
                    "import and restore backs up the current copy first, and Back up all writes a dated zip."
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Step(
                number = 5,
                title = "Use the second screen on an AYN Thor",
                body = "With the Thor's second display on, the companion panel can show status, saves and the log " +
                    "while the native port is in front — including a one-tap Back up saves. Choose what it " +
                    "shows in Settings → Second screen. With the panel off, or on a single-screen device, " +
                    "everything still works on the main window."
            )
        }

        Panel(tone = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("What this app does not do", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            SmallText(
                "It does not include the game, download ROMs, or build software. You bring a disc image you made " +
                    "from a disc you own; everything else is preparation and hand-off to the port."
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SectionLabel("Desktop only")
            DesktopOnly(
                "Build the PC port",
                "The desktop launcher compiles a Windows/macOS/Linux port from your disc with CMake. This app " +
                    "ships an Android build of that same native port instead; it does not build software on " +
                    "the phone."
            )
            DesktopOnly(
                "Team builder",
                "Edits parties inside the built port's save folder, which does not exist on Android."
            )
            DesktopOnly(
                "Randomizer",
                "Shuffles the built port's data when you start a new game. Nothing is patched here."
            )
            DesktopOnly(
                "Online rooms",
                "Ships parties into the port's netplay build; there is no matching service in this app."
            )
            DesktopOnly(
                "Add to Steam, auto-update, Discord presence",
                "All three are desktop-shell integrations with no Android equivalent."
            )
            SmallText("Those features are listed here so nobody goes looking for a button that will not work.")
        }

        Panel {
            SectionLabel("Controls")
            Text(
                "Touch and a controller both work everywhere. D-pad or left stick moves the focus ring, A " +
                    "activates, B goes back. Buttons are at least 48 dp so they can be hit with a thumb while " +
                    "the device is held in two hands.",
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
                    SmallText("D-pad / left stick — move")
                    SmallText("A — select or activate")
                    SmallText("B — back, or close the log")
                }
            }
        }
    }
}

@Composable
private fun Step(number: Int, title: String, body: String, action: (@Composable () -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberedStep(number = number, title = title, body = body)
        if (action != null) {
            Column(Modifier.padding(start = 38.dp)) { action() }
        }
    }
}

@Composable
private fun DesktopOnly(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        SmallText(body)
    }
}

@Preview(name = "Guide — dark, phone", widthDp = 420, heightDp = 1000, showBackground = true)
@Composable
private fun GuidePreview() {
    ColosseumTheme {
        GuideScreen(actions = sampleActions())
    }
}
