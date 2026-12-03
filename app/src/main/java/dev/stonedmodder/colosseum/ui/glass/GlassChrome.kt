package dev.stonedmodder.colosseum.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * The rail's sections — Fulldex's `Side` enum (`SIDE_HOME`, `SIDE_HUB`, `SIDE_ROMS`,
 * `SIDE_SETTINGS`, `SIDE_LAUNCHER`, `SIDE_ABOUT`), cut down to the pages a single-game launcher
 * actually has.
 *
 * Fulldex carries Hub (its per-game companion hub) and Launcher (its own look settings) because it
 * ships eight games across three consoles. Orre ships one game, so Hub becomes Guide and Launcher's
 * look settings fold into Settings; every other section keeps its Fulldex name and order, which is
 * what makes the two launchers read as the same product.
 */
enum class GlassSection(
    /** What the rail prints. Fulldex prints "Games" for Home and the section name otherwise. */
    val label: String,
    val icon: ImageVector,
    /** Stable key for save/restore, in the spirit of `ShellRoute.key`. */
    val key: String
) {
    Home("Games", Icons.Filled.SportsEsports, "home"),
    Roms("ROMs", Icons.Filled.Album, "roms"),
    Saves("Saves", Icons.Filled.Save, "saves"),
    Settings("Settings", Icons.Filled.Settings, "settings"),
    Guide("Guide", Icons.AutoMirrored.Filled.MenuBook, "guide"),
    About("About", Icons.Filled.Info, "about");

    companion object {
        fun fromKey(key: String?): GlassSection =
            entries.firstOrNull { it.key == key } ?: Home
    }
}

/**
 * The left rail: one row per section, icon then label, the active one marked with the accent bar
 * and brighter text.
 *
 * Fulldex draws this flush to the screen's left, top and bottom edges (`s.sideX = 0; s.sideY = 0;
 * s.sideH = c.h`) at 180u wide with 54u rows and a 6u gap, the first row 12u down so it lines up
 * with the tab pills. That is exactly what this reproduces — including the accent marker, which in
 * Fulldex is the lit icon; here it is both the icon and a 3dp bar, because a phone at arm's length
 * needs the stronger cue.
 */
@Composable
fun GlassRail(
    current: GlassSection,
    onSelect: (GlassSection) -> Unit,
    modifier: Modifier = Modifier,
    firstRowFocus: FocusRequester? = null
) {
    Column(
        modifier
            .width(GlassTokens.RailWidth)
            .fillMaxHeight()
            .background(GlassTokens.Rail)
            .padding(top = GlassTokens.RailTopPad)
    ) {
        GlassSection.entries.forEachIndexed { index, section ->
            val active = section == current
            GlassRailRow(
                section = section,
                active = active,
                onClick = { onSelect(section) },
                focusRequester = if (index == 0) firstRowFocus else null
            )
        }
    }
}

@Composable
private fun GlassRailRow(
    section: GlassSection,
    active: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester?
) {
    var focused by remember { mutableStateOf(false) }
    val ink = when {
        active -> GlassTokens.Text
        focused -> GlassTokens.Text
        else -> GlassTokens.Hint
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(GlassTokens.RailRowHeight)
            .padding(horizontal = 10.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active || focused) GlassTokens.CardFocused else Color.Transparent)
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .glassClickable(role = Role.Tab, onClick = onClick)
    ) {
        // The accent marker on the active row.
        if (active) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .width(3.dp)
                    .height(GlassTokens.RailRowHeight - 20.dp)
                    .background(GlassTokens.Accent, RoundedCornerShape(2.dp))
            )
        }
        Row(
            Modifier
                .align(Alignment.CenterStart)
                .padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                section.icon,
                contentDescription = null,
                tint = if (active) GlassTokens.Accent else ink,
                modifier = Modifier.size(GlassTokens.RailIcon)
            )
            Spacer(Modifier.width(GlassTokens.RailLabelInset - 12.dp - GlassTokens.RailIcon))
            Text(
                section.label,
                color = ink,
                fontSize = GlassTokens.RailLabel,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * The tab strip: pills along the top of the content area, starting at the rail's right edge.
 *
 * Fulldex puts the platform tabs here (`HOME ALL DS GBA 3DS BETA ROMHACKS`). Orre has one game, so
 * the strip carries the things a player needs to reach from the game's own screen: the disc, the
 * save, and the way into settings. The pill metrics are Fulldex's (`tabsX = 204u`, `tabsY = 14u`,
 * `tabsH = 46u`, 18u label).
 */
@Composable
fun GlassTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier.height(GlassTokens.TabsHeight),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            Box(
                Modifier
                    .height(GlassTokens.TabsHeight)
                    .clip(RoundedCornerShape(GlassTokens.TabsHeight / 2))
                    .background(if (active) GlassTokens.Accent else GlassTokens.Card)
                    .glassClickable(role = Role.Tab) { onSelect(index) }
                    .padding(horizontal = 22.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    color = if (active) Color.White else GlassTokens.Hint,
                    fontSize = GlassTokens.TabLabel,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * The footer: controller prompts, exactly where Fulldex puts them (`A: PLAY` and `+: QUIT`).
 *
 * Touch devices have no A button, so the prompt names both: the pad's button first because that is
 * what the handheld has, then the tap, so a player holding the device knows either works.
 */
@Composable
fun GlassFooter(
    primary: String,
    secondary: String?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            primary,
            color = GlassTokens.Hint,
            fontSize = GlassTokens.FooterHint,
            fontWeight = FontWeight.Bold
        )
        if (secondary != null) {
            Spacer(Modifier.width(28.dp))
            Text(
                secondary,
                color = GlassTokens.Hint,
                fontSize = GlassTokens.FooterHint,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
