package dev.stonedmodder.colosseum.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.ui.main.UIActions

/**
 * ROMs: the page that owns the disc image.
 *
 * Fulldex's ROMs section is where a player adds, hides and removes the files the launcher plays.
 * Orre needs the same page for the same reason: the complaint that sent players to the wrong
 * screen was that nothing anywhere said "this is where the disc image lives". Home shows the game;
 * this page shows the *file* — where it is, what it is, and the three things that can be done to it.
 *
 * The empty state is deliberately the same shape as the filled one: a large "Add disc image" button
 * where the disc card would be, so the page never reads as broken.
 */
@Composable
fun GlassRoms(
    state: LauncherState,
    actions: UIActions,
    modifier: Modifier = Modifier
) {
    val disc = state.disc

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = GlassTokens.TabsX - GlassTokens.RailWidth + GlassTokens.ContentGap)
    ) {
        Text(
            "DISC IMAGE",
            color = GlassTokens.Hint,
            fontSize = GlassTokens.Small,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            if (disc == null) "No disc chosen yet" else "Pokémon Colosseum",
            color = GlassTokens.Text,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "The launcher plays a copy of your own disc. Pick it once — the app keeps read access " +
                "to that one file, and the choice survives a reboot.",
            color = GlassTokens.Hint,
            fontSize = GlassTokens.Small
        )
        Spacer(Modifier.height(20.dp))

        if (disc == null) {
            EmptyRomCard(onPick = actions.pickDisc)
        } else {
            DiscCard(state = state, actions = actions)
        }

        Spacer(Modifier.height(18.dp))
        Text(
            "Formats: .iso or .gcm as they are. A .ciso is read directly; .rvz, .gcz and .wia " +
                "must be converted back to ISO first.",
            color = GlassTokens.Hint,
            fontSize = GlassTokens.Small
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun EmptyRomCard(onPick: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GlassTokens.CardCorner))
            .background(GlassTokens.Card)
            .border(
                GlassTokens.CardOutlineFocused,
                GlassTokens.Accent,
                RoundedCornerShape(GlassTokens.CardCorner)
            )
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Filled.Album,
            contentDescription = null,
            tint = GlassTokens.Accent,
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.height(14.dp))
        GlassButton(
            label = "Add disc image",
            icon = Icons.Filled.Add,
            primary = true,
            onClick = onPick
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Android asks which file to open. Nothing is copied until you choose to.",
            color = GlassTokens.Hint,
            fontSize = GlassTokens.Small
        )
    }
}

@Composable
private fun DiscCard(state: LauncherState, actions: UIActions) {
    val disc = requireNotNull(state.disc)
    val staged = state.staged

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(GlassTokens.CardCorner))
            .background(GlassTokens.Card)
            .border(GlassTokens.CardOutline, GlassTokens.Outline, RoundedCornerShape(GlassTokens.CardCorner))
            .padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF2A1016)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Album, contentDescription = null, tint = GlassTokens.Accent)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    disc.displayName,
                    color = GlassTokens.Text,
                    fontSize = GlassTokens.Body,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    listOfNotNull(
                        disc.gameId,
                        disc.revision?.let { "rev $it" },
                        disc.format.name.lowercase()
                    ).joinToString(" · "),
                    color = GlassTokens.Hint,
                    fontSize = GlassTokens.Small
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        StatusLine(
            label = if (staged != null) "Copy ready" else "Not copied yet",
            detail = if (staged != null) humanBytes(staged.bytes) + " in app storage"
            else "The port opens a file path, so the disc has to be copied once.",
            tone = if (staged != null) GlassTokens.Good else GlassTokens.Step
        )

        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (staged == null) {
                GlassButton(
                    label = "Copy disc",
                    icon = Icons.Filled.ContentCopy,
                    primary = true,
                    onClick = actions.copyDisc
                )
            } else {
                GlassButton(
                    label = "Remove copy",
                    icon = Icons.Filled.DeleteOutline,
                    primary = false,
                    onClick = actions.removeDiscCopy
                )
            }
            GlassButton(
                label = "Change disc",
                icon = Icons.Filled.Add,
                primary = false,
                onClick = actions.pickDisc
            )
        }

        Spacer(Modifier.height(12.dp))
        GlassButton(
            label = "Forget this disc",
            icon = Icons.Filled.DeleteOutline,
            primary = false,
            danger = true,
            onClick = actions.forgetDisc
        )
    }
}

@Composable
private fun StatusLine(label: String, detail: String, tone: Color) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .padding(top = 6.dp)
                .size(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(tone)
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, color = tone, fontSize = GlassTokens.Body, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(detail, color = GlassTokens.Hint, fontSize = GlassTokens.Small)
        }
    }
}

/**
 * A button in the launcher's own language: a rounded slab that takes focus and lights its border,
 * never a Material pill with a ripple.
 */
@Composable
fun GlassButton(
    label: String,
    icon: ImageVector?,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    danger: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val accent = if (danger) GlassTokens.Warn else GlassTokens.Accent
    val bg = when {
        primary -> GlassTokens.Accent
        focused -> GlassTokens.CardFocused
        else -> GlassTokens.Card
    }
    val ink = when {
        primary -> Color.White
        danger -> GlassTokens.Warn
        else -> GlassTokens.Text
    }
    Row(
        modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(
                if (focused) GlassTokens.CardOutlineFocused else GlassTokens.CardOutline,
                if (focused) accent else if (primary) GlassTokens.Accent else GlassTokens.Outline,
                RoundedCornerShape(12.dp)
            )
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .glassClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(label, color = ink, fontSize = GlassTokens.Body, fontWeight = FontWeight.Bold)
    }
}

private fun humanBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = listOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return if (unit == 0) "${bytes} B" else String.format("%.1f %s", value, units[unit])
}
