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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.ui.main.UIActions

/**
 * What a tile in the grid represents.
 *
 * Fulldex builds this list from the ROMs it found and, for a game whose dump is absent, a tile that
 * says "Add ROM" — so a player always sees the game sitting there, ready to be pointed at a file.
 * Orre has exactly one game, so the list is one tile whose meaning depends on how far the setup has
 * got.
 */
private sealed interface Tile {
    /** No disc chosen yet: the tile is the way in. */
    data object AddRom : Tile

    /** A disc is chosen and the rest of the chain is somewhere short of ready. */
    data class Game(val status: String, val tone: Color, val action: String) : Tile
}

/**
 * The tile's state, in the order the player hits the steps.
 *
 * This is the whole point of the screen: a single status line that names the *next* thing to do,
 * rather than a card full of readiness rows. "COPY TO PLAY" is a step the player can take with one
 * press; "CORE MISSING" is one they cannot, so the tile sends them to Settings where the core is
 * installed.
 */
private fun tileFor(state: LauncherState): Tile {
    val disc = state.disc ?: return Tile.AddRom

    if (!disc.supported) {
        return Tile.Game("NOT PLAYABLE", GlassTokens.Warn, "Disc not supported")
    }
    if (state.staged == null) {
        return Tile.Game("COPY TO PLAY", GlassTokens.Step, "Copy the disc")
    }
    val core = state.nativeCore
    if (core !is NativeCore.Installed) {
        return Tile.Game("CORE MISSING", GlassTokens.Warn, "Install the core")
    }
    if (!core.accepts(disc.gameId)) {
        return Tile.Game("WRONG CORE", GlassTokens.Warn, "Core is for another disc")
    }
    val hasSave = state.saves.isNotEmpty()
    return Tile.Game(
        status = if (hasSave) "SAVE FOUND" else "NEW GAME",
        tone = if (hasSave) GlassTokens.Accent else GlassTokens.Good,
        action = "Play"
    )
}

/**
 * Home: the "Continue Playing" banner and the game grid, laid out the way Fulldex lays out its
 * library.
 *
 * The one behaviour that matters here is that the tile is never a dead end. Every state it can be
 * in has a single press that advances it — add a disc, copy it, open Settings for the core, or play
 * — and the label says which one it is before the player commits.
 */
@Composable
fun GlassHome(
    state: LauncherState,
    actions: UIActions,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    tileFocus: FocusRequester? = null
) {
    val tile = tileFor(state)
    val ready = state.readyToPlay

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = GlassTokens.TabsX - GlassTokens.RailWidth + GlassTokens.ContentGap)
    ) {
        if (ready) {
            ContinueBanner(
                title = state.disc?.title ?: "Pokémon Colosseum",
                subtitle = if (state.saves.isNotEmpty()) "Save found · continue where you left off"
                else "Ready to play",
                onPlay = actions.launch
            )
            Spacer(Modifier.height(22.dp))
        }

        SectionTitle(if (tile is Tile.AddRom) "Your game" else "Library")
        Spacer(Modifier.height(14.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            when (tile) {
                Tile.AddRom -> AddRomTile(
                    focusRequester = tileFocus,
                    onClick = actions.pickDisc
                )

                is Tile.Game -> GameTile(
                    state = state,
                    tile = tile,
                    focusRequester = tileFocus,
                    onClick = {
                        when {
                            state.staged == null -> actions.copyDisc()
                            state.nativeCore !is NativeCore.Installed -> onOpenSettings()
                            !state.readyToPlay -> onOpenSettings()
                            else -> actions.launch()
                        }
                    }
                )
            }
        }

        if (tile is Tile.AddRom) {
            Spacer(Modifier.height(20.dp))
            Text(
                "Point Orre Launcher at a copy of your own Pokémon Colosseum disc. Nothing is " +
                    "downloaded and no game is bundled — the file stays where it is.",
                color = GlassTokens.Hint,
                fontSize = GlassTokens.Small
            )
        }

        Spacer(Modifier.height(26.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        color = GlassTokens.Hint,
        fontSize = GlassTokens.Small,
        fontWeight = FontWeight.Bold
    )
}

/**
 * "Continue Playing", the banner Fulldex puts above the grid for the game played last.
 *
 * Its job is to be the fastest route back into a running save, so the whole banner is the button.
 */
@Composable
private fun ContinueBanner(title: String, subtitle: String, onPlay: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(RoundedCornerShape(GlassTokens.CardCorner))
            .background(GlassTokens.CardFocused)
            .border(GlassTokens.CardOutline, GlassTokens.Outline, RoundedCornerShape(GlassTokens.CardCorner))
            .glassClickable(role = Role.Button, onClick = onPlay)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(GlassTokens.Accent),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.width(18.dp))
        Column {
            Text("CONTINUE PLAYING", color = GlassTokens.Hint, fontSize = GlassTokens.Small, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(title, color = GlassTokens.Text, fontSize = GlassTokens.CardName, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = GlassTokens.Hint, fontSize = GlassTokens.Small)
        }
    }
}

/**
 * The empty-library tile: the single most important control in the launcher when no disc is set.
 *
 * It is drawn as a game card rather than a dialog or a settings row, because that is where a player
 * looks for a game. The accent outline is on it from the first frame, so it is visibly the thing to
 * press.
 */
@Composable
private fun AddRomTile(focusRequester: FocusRequester?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .width(GlassTokens.CoverSize + GlassTokens.CoverInset * 2 + 12.dp)
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .glassClickable(role = Role.Button, onClick = onClick)
    ) {
        Box(
            Modifier
                .size(GlassTokens.CoverSize)
                .clip(RoundedCornerShape(GlassTokens.CardCorner))
                .background(GlassTokens.Card)
                .border(
                    GlassTokens.CardOutlineFocused,
                    GlassTokens.Accent,
                    RoundedCornerShape(GlassTokens.CardCorner)
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Filled.AddCircleOutline,
                    contentDescription = null,
                    tint = GlassTokens.Accent,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "ADD ROM",
                    color = GlassTokens.Text,
                    fontSize = GlassTokens.CardTag,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Choose disc image",
            color = GlassTokens.Text,
            fontSize = GlassTokens.CardName,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(3.dp))
        Text(
            ".iso · .gcm · .ciso",
            color = if (focused) GlassTokens.Accent else GlassTokens.Hint,
            fontSize = GlassTokens.CardTag,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * A game card: cover, name, and the one-word status Fulldex puts on the right of the name row
 * (`SAVE FOUND` in red, `NEW GAME` in grey).
 */
@Composable
private fun GameTile(
    state: LauncherState,
    tile: Tile.Game,
    focusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val title = state.disc?.title ?: "Pokémon Colosseum"

    Column(
        Modifier
            .width(GlassTokens.CoverSize + GlassTokens.CoverInset * 2 + 12.dp)
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it }
            .onFocusChanged { focused = it.isFocused }
            .focusable()
            .glassClickable(role = Role.Button, onClick = onClick)
    ) {
        Box(
            Modifier
                .size(GlassTokens.CoverSize)
                .clip(RoundedCornerShape(GlassTokens.CardCorner))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF2A1016), Color(0xFF12080A))
                    )
                )
                .border(
                    if (focused) GlassTokens.CardOutlineFocused else GlassTokens.CardOutline,
                    if (focused) GlassTokens.Accent else GlassTokens.Outline,
                    RoundedCornerShape(GlassTokens.CardCorner)
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    Icons.Filled.SportsEsports,
                    contentDescription = null,
                    tint = GlassTokens.Accent,
                    modifier = Modifier.size(40.dp)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "COLOSSEUM",
                    color = GlassTokens.Text,
                    fontSize = GlassTokens.CardTag,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    state.disc?.gameId ?: "",
                    color = GlassTokens.Hint,
                    fontSize = GlassTokens.Small
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        // Fulldex shrinks a long name until it fits its tile rather than cutting it
        // (`while (npx > 10 * u && GW(name, npx, true) > room) npx -= u;`). Compose has no
        // auto-size here, so the equivalent guarantee is two lines at the same size: the name is
        // always read in full, and the status line below never moves.
        Text(
            title.uppercase(),
            color = GlassTokens.Text,
            fontSize = GlassTokens.CardName,
            fontWeight = FontWeight.Bold,
            maxLines = 2
        )
        Spacer(Modifier.height(2.dp))
        Text(
            tile.status,
            color = tile.tone,
            fontSize = GlassTokens.CardTag,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(1.dp))
        Text(
            tile.action,
            color = GlassTokens.Hint,
            fontSize = GlassTokens.Small,
            maxLines = 1
        )
    }
}
