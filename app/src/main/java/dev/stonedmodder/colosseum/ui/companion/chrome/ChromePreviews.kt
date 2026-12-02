/*
 * Previews for the chrome, at the sizes the panel is actually drawn at.
 *
 * These exist for the other lanes as much as for design: the 538×468 one is the Thor's companion
 * panel, and the 380 dp one is a wide-layout pane, so a header band that only looks right at one
 * width is obvious here rather than on the device.
 */

package dev.stonedmodder.colosseum.ui.companion.chrome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.ThemeMode
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme
import dev.stonedmodder.colosseum.ui.theme.CompanionAccent
import dev.stonedmodder.colosseum.ui.theme.CompanionChromeProvider
import dev.stonedmodder.colosseum.ui.theme.LocalCompanionChrome
import dev.stonedmodder.colosseum.ui.theme.LocalCompanionType
import dev.stonedmodder.colosseum.ui.theme.asChromeColor
import dev.stonedmodder.colosseum.ui.theme.bodyStyle
import dev.stonedmodder.colosseum.ui.theme.labelStyle

private val SampleTabs = listOf("Party", "Art", "Status", "Saves", "Log")

@Preview(name = "Companion panel — 538×468", widthDp = 538, heightDp = 468, showBackground = true)
@Composable
private fun CompanionScaffoldPreview() {
    ColosseumTheme(mode = ThemeMode.DARK) {
        CompanionScaffold(
            title = "Pokémon Colosseum",
            subtitle = "GC6E01 · rev 0 · Disc image · 1.4 GB",
            stateText = "Playing",
            accent = CompanionAccent.AMBER,
            tabs = SampleTabs,
            selectedTab = 0,
            bannerPath = null
        ) {
            PreviewPartyRow()
            PreviewPartyRow()
            CompanionStat(
                label = "Trainer",
                value = "WES",
                accent = CompanionAccent.GOLD
            )
            CompanionHint("A: Open    B: Back    X: Item")
        }
    }
}

@Preview(name = "Companion panel — light", widthDp = 538, heightDp = 468, showBackground = true)
@Composable
private fun CompanionScaffoldLightPreview() {
    ColosseumTheme(mode = ThemeMode.LIGHT) {
        CompanionScaffold(
            title = "Pokémon Colosseum",
            subtitle = "GC6E01 · Disc image",
            stateText = "Ready",
            accent = CompanionAccent.VERDANT,
            tabs = SampleTabs,
            selectedTab = 3
        ) {
            CompanionStat(label = "Poké Coupons", value = "12,400")
            CompanionHint("A: Open    B: Back")
        }
    }
}

@Preview(name = "Chrome pieces — 380 dp pane", widthDp = 380, heightDp = 520, showBackground = true)
@Composable
private fun CompanionChromePiecesPreview() {
    ColosseumTheme(mode = ThemeMode.DARK) {
        CompanionChromeProvider(widthDp = 380f) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CompanionHeaderBand(
                    title = "Shadow Ball",
                    subtitle = "Umbreon · Lv 42",
                    stateText = "Ready"
                )
                CompanionTabBar(
                    tabs = SampleTabs.take(4),
                    selectedIndex = 1,
                    onSelect = {}
                )
                CompanionFrame(title = "Stats") {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        CompanionStat(label = "HP", value = "118/142", current = 118, max = 142, modifier = Modifier.weight(1f))
                        CompanionStat(label = "Lv", value = "42", modifier = Modifier.weight(1f))
                    }
                    CompanionStat(label = "Exp", value = "8,412 / 9,000", current = 8412, max = 9000)
                }
                Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PreviewPartyRow() {
    val chrome = LocalCompanionChrome.current
    val type = LocalCompanionType.current
    CompanionFrame(dense = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "UMBREON",
                    style = type.labelStyle(),
                    color = chrome.text.asChromeColor()
                )
                Text(
                    text = "Lv 42 · Bold nature",
                    style = type.bodyStyle(),
                    color = chrome.textDim.asChromeColor()
                )
            }
            CompanionStat(
                label = "HP",
                value = "118/142",
                current = 118,
                max = 142,
                modifier = Modifier.fillMaxWidth(0.44f)
            )
        }
    }
}
