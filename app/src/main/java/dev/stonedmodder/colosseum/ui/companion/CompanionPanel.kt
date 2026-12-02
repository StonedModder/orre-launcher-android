package dev.stonedmodder.colosseum.ui.companion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.art.GameArt
import dev.stonedmodder.colosseum.core.CompanionCommand
import dev.stonedmodder.colosseum.core.CompanionHost
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.LogLine
import dev.stonedmodder.colosseum.core.SecondScreenMode
import dev.stonedmodder.colosseum.core.companion.CompanionLive
import dev.stonedmodder.colosseum.display.CompanionPause
import dev.stonedmodder.colosseum.ui.companion.components.CompanionChip
import dev.stonedmodder.colosseum.ui.companion.components.CompanionDiscBanner
import dev.stonedmodder.colosseum.ui.companion.components.GameArtBackdrop
import dev.stonedmodder.colosseum.ui.companion.components.CompanionTone
import dev.stonedmodder.colosseum.ui.companion.components.formatBytes
import dev.stonedmodder.colosseum.ui.companion.live.tabs.CompanionControlsFace
import dev.stonedmodder.colosseum.ui.companion.live.tabs.CompanionInventoryFace
import dev.stonedmodder.colosseum.ui.companion.live.tabs.CompanionMapFace
import dev.stonedmodder.colosseum.ui.companion.live.tabs.CompanionSessionFace
import dev.stonedmodder.colosseum.ui.theme.Dimens

/**
 * The mode the panel is being shown in, published by
 * [dev.stonedmodder.colosseum.display.SecondScreenController] so that a live `setMode()` reaches the
 * panel's face without the window being recreated.
 *
 * Null means "nobody is overriding": the panel then uses the [CompanionPanel] argument, which is how
 * the main window uses the same composable as a wide-layout pane.
 */
val LocalCompanionMode = staticCompositionLocalOf<SecondScreenMode?> { null }

/**
 * The second-screen panel.
 *
 * It is ~1240×1080 on a Thor (roughly square, 3.92") and has to survive 800×480 as well, so the
 * layout is one column: a fixed header, then whatever the mode allows below it. There is no master
 * detail, no navigation drawer and no sheet — on a screen that is in the player's hands while the
 * game is on the other one, every level of hierarchy costs a glance away from the game.
 *
 * Everything it shows comes from [state] and [log], which are the same flows the main window reads;
 * everything it does goes out as a [CompanionCommand] through [onCommand]. The panel holds no state
 * of its own beyond which tab is open.
 */
@Composable
fun CompanionPanel(
    state: LauncherState,
    log: List<LogLine>,
    mode: SecondScreenMode,
    onCommand: (CompanionCommand) -> Unit,
    /**
     * The disc's own art, when it has been extracted. Decoration only: every call site must work
     * with null, because the panel is the launch pedestal and has to be usable before any art has
     * been read.
     */
    art: GameArt? = null,
    /**
     * The port's live state, or [CompanionLive.Idle] outside a game. It is passed in rather than
     * read here so the panel stays a pure function of its arguments, exactly like [state].
     */
    live: CompanionLive = CompanionLive.Idle,
    /**
     * Force the menu open, ignoring the process-wide [dev.stonedmodder.colosseum.display.CompanionPause]
     * state. Every real host leaves this false and lets the panel read the shared state, so the menu
     * survives a window handover; it exists for a host (or a preview) that owns the decision itself.
     */
    paused: Boolean = false
) {
    val shownMode = LocalCompanionMode.current ?: mode
    // A panel that is off is not drawn at all: no invisible surface swallowing taps, and the caller
    // can place it in a layout unconditionally.
    if (shownMode == SecondScreenMode.OFF) return

    // The menu is process-wide state, not window state: the same panel must stay on it when the
    // handover replaces the window it is drawn in.
    val pauseState by CompanionPause.paused.collectAsState()
    val role = companionPanelRole(state.gameRunning, paused || pauseState)
    // The menu must not outlive the game it was opened in. Reset rather than merely ignoring the flag,
    // so the next session starts on live content instead of on the last session's menu.
    LaunchedEffect(state.gameRunning) {
        if (!state.gameRunning) CompanionPause.reset()
    }
    val onPauseAction: (CompanionPauseAction) -> Unit = { action ->
        when {
            action.panelLocal -> if (action == CompanionPauseAction.OPEN_MENU) {
                CompanionPause.open()
            } else {
                CompanionPause.close()
            }
            else -> pauseActionCommand(action)?.let(onCommand)
        }
    }
    val openMenu: () -> Unit = { onPauseAction(CompanionPauseAction.OPEN_MENU) }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            // The game's own banner behind everything, scrimmed so the panel stays readable: this is
            // what makes the second screen look like part of the game rather than a settings page.
            // matchParentSize is required: the backdrop's real content is drawn with it, so without
            // it the Box would measure to zero and the art would be invisible.
            GameArtBackdrop(art = art, modifier = Modifier.matchParentSize())
            BoxWithConstraints(Modifier.fillMaxSize()) {
            // The same content has to work on a 1240×1080 square panel and on a 480 dp-tall
            // landscape one; below the threshold every padding and gap tightens by a few dp, which
            // is the difference between four save rows and three.
            val dense = maxHeight < 460.dp
            val gap = if (dense) 8.dp else 12.dp
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (dense) 10.dp else Dimens.companionPadding),
                verticalArrangement = Arrangement.spacedBy(gap)
            ) {
                CompanionHeader(
                    state = state,
                    dense = dense,
                    live = live,
                    // The menu is reachable from the panel itself while a game runs: with the pad in
                    // the player's hands and the game on the other screen, a menu that needs the top
                    // screen is a menu that needs the game to be interrupted.
                    onMenu = if (role == CompanionPanelRole.COMPANION) openMenu else null
                )
                when {
                    // One window, two roles: the menu takes the panel over and the game's own picture
                    // on the top screen is left whole and unobstructed.
                    role == CompanionPanelRole.PAUSED -> CompanionPauseFace(
                        onAction = onPauseAction,
                        modifier = Modifier.weight(1f),
                        dense = dense,
                        summary = companionHeaderLine(live)?.let { "Playing · $it" }
                    )
                    else -> when (shownMode) {
                        SecondScreenMode.COMPANION -> CompanionTabs(
                            state = state,
                            log = log,
                            art = art,
                            live = live,
                            onCommand = onCommand,
                            dense = dense
                        )
                        SecondScreenMode.STATUS -> if (state.gameRunning) {
                            // The status face's playing card is replaced by the thing that is actually
                            // moving: the party. The card's one useful action (the game is over) lives
                            // on the live face while it is shown.
                            CompanionLiveFace(
                                live = live,
                                art = art,
                                onCommand = onCommand,
                                running = true,
                                modifier = Modifier.weight(1f),
                                dense = dense
                            )
                        } else {
                            CompanionStatusFace(
                                state = state,
                                onCommand = onCommand,
                                large = true,
                                modifier = Modifier.weight(1f),
                                dense = dense
                            )
                        }
                        SecondScreenMode.SAVES -> CompanionSavesFace(
                            state = state,
                            onCommand = onCommand,
                            large = true,
                            modifier = Modifier.weight(1f),
                            dense = dense
                        )
                        SecondScreenMode.OFF -> Unit
                    }
                }
            }
            }
        }
    }
}

/**
 * The panel used by the fallback [dev.stonedmodder.colosseum.display.CompanionActivity], which has
 * no main window to hand it a snapshot.
 *
 * `OFF` is treated as "use the mode from settings" rather than "show nothing": an activity whose
 * only job is this panel must not present a blank window because the mode changed underneath it.
 */
@Composable
fun CompanionRoot(host: CompanionHost, mode: SecondScreenMode) {
    val state by host.repository.state.collectAsState()
    val log by host.log.lines.collectAsState()
    val live by host.companion.live.collectAsState()
    val art by host.art.collectAsState()
    val effective = if (mode == SecondScreenMode.OFF) {
        state.settings.secondScreenMode.takeIf { it != SecondScreenMode.OFF }
            ?: SecondScreenMode.COMPANION
    } else {
        mode
    }
    CompanionPanel(
        state = state,
        log = log,
        mode = effective,
        onCommand = { command ->
            // While the game runs the main window is stopped, so its command collector is not
            // running. "The game is over" must still work from the panel that is actually on screen
            // during play; every other command is for the main window and goes through the hub.
            if (command == CompanionCommand.GAME_STOPPED) {
                host.repository.gameStopped()
            } else {
                host.hub.send(command)
            }
        },
        art = art,
        live = live
    )
}

/**
 * Disc banner, title, id and one state chip.
 *
 * The chip is the panel's whole status vocabulary: a player who looks down mid-session should learn
 * everything from four letters plus colour, without reading the rows below.
 */
@Composable
private fun CompanionHeader(
    state: LauncherState,
    dense: Boolean,
    live: CompanionLive,
    /** Non-null while the panel is showing live content: opens the app's menu on this screen. */
    onMenu: (() -> Unit)? = null
) {
    val disc = state.disc
    val chip = stateChip(state)
    val liveLine = if (state.gameRunning) companionHeaderLine(live) else null
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompanionDiscBanner(
            path = disc?.bannerPath,
            fallback = disc?.format?.label ?: "",
            modifier = Modifier
                .width(if (dense) 92.dp else 112.dp)
                .height(if (dense) 34.dp else 40.dp)
        )
        Spacer(Modifier.width(if (dense) 10.dp else 14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = disc?.title ?: "No disc image",
                style = if (dense) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle(state),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (liveLine != null) {
                Text(
                    text = liveLine,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        // A labelled button, not a chip: it is the only way into the menu from the screen the player
        // is actually holding, and it has to be reachable with a thumb while the other hand is on
        // the pad.
        if (onMenu != null) {
            TextButton(
                onClick = onMenu,
                modifier = Modifier.height(Dimens.touchTarget)
            ) {
                Text(text = "Menu", style = MaterialTheme.typography.titleSmall, maxLines = 1)
            }
            Spacer(Modifier.width(4.dp))
        }
        CompanionChip(text = chip.first, tone = chip.second)
    }
}

@Composable
private fun CompanionTabs(
    state: LauncherState,
    log: List<LogLine>,
    art: GameArt?,
    live: CompanionLive,
    onCommand: (CompanionCommand) -> Unit,
    dense: Boolean
) {
    // The party tab exists only while the game does, so the list of tabs is a function of the live
    // state rather than a constant. Names, not ordinals, are what gets saved: an ordinal would
    // point at Art before a session and at Status during one.
    val tabs = remember(state.gameRunning) { visibleCompanionTabs(state.gameRunning) }
    // The tab is a saved value, so a rotation or a re-inflation does not yank the player back to the
    // first tab.
    var tabName by rememberSaveable { mutableStateOf(initialCompanionTab(art, state.gameRunning).name) }
    // The art is extracted after the panel is first drawn, so the opening tab has to move once it
    // lands — unless the player has already chosen a tab, in which case moving it under their thumb
    // is worse than starting on the wrong one.
    var touched by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(art?.hasArt, state.gameRunning) {
        if (!touched) {
            val preferred = initialCompanionTab(art, state.gameRunning)
            if (tabs.contains(preferred)) tabName = preferred.name
        }
    }
    val selected = tabs.firstOrNull { it.name == tabName } ?: tabs.first()

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(if (dense) 8.dp else 12.dp)) {
        // Five live tabs plus four standing ones do not fit a 538 dp panel, so the row scrolls
        // rather than shrinking the labels to unreadable. The selected tab is scrolled into view by
        // the row itself when the tab list changes under it.
        ScrollableTabRow(
            selectedTabIndex = tabs.indexOf(selected),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.primary,
            edgePadding = 0.dp
        ) {
            tabs.forEach { entry ->
                Tab(
                    selected = selected == entry,
                    onClick = {
                        touched = true
                        tabName = entry.name
                    },
                    modifier = Modifier.height(Dimens.touchTarget),
                    text = {
                        Text(
                            text = tabTitle(entry),
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1
                        )
                    }
                )
            }
        }
        when (selected) {
            CompanionTab.PARTY -> CompanionLiveFace(
                live = live,
                art = art,
                onCommand = onCommand,
                running = state.gameRunning,
                modifier = Modifier.weight(1f),
                dense = dense
            )
            CompanionTab.MAP -> CompanionMapFace(
                live = live,
                modifier = Modifier.weight(1f),
                dense = dense
            )
            CompanionTab.ITEMS -> CompanionInventoryFace(
                live = live,
                modifier = Modifier.weight(1f),
                dense = dense
            )
            CompanionTab.SESSION -> CompanionSessionFace(
                state = state,
                live = live,
                modifier = Modifier.weight(1f),
                dense = dense
            )
            CompanionTab.CONTROLS -> CompanionControlsFace(
                modifier = Modifier.weight(1f),
                dense = dense
            )
            CompanionTab.ART -> CompanionArtFace(
                art = art,
                discTitle = state.disc?.title,
                modifier = Modifier.weight(1f),
                dense = dense
            )
            CompanionTab.STATUS -> CompanionStatusFace(
                state = state,
                onCommand = onCommand,
                modifier = Modifier.weight(1f),
                dense = dense
            )
            CompanionTab.SAVES -> CompanionSavesFace(
                state = state,
                onCommand = onCommand,
                modifier = Modifier.weight(1f),
                dense = dense
            )
            CompanionTab.LOG -> CompanionLogFace(
                lines = log,
                modifier = Modifier.weight(1f),
                dense = dense
            )
        }
    }
}

/**
 * One word per tab: the row can scroll, but a two-word label still reads worse in a glance at the
 * top of a 3.92" panel. "Pad" is the controls tab — the legend itself says "Controls".
 */
private fun tabTitle(tab: CompanionTab): String = when (tab) {
    CompanionTab.PARTY -> "Party"
    CompanionTab.MAP -> "Map"
    CompanionTab.ITEMS -> "Items"
    CompanionTab.SESSION -> "Session"
    CompanionTab.CONTROLS -> "Pad"
    CompanionTab.ART -> "Art"
    CompanionTab.STATUS -> "Status"
    CompanionTab.SAVES -> "Saves"
    CompanionTab.LOG -> "Log"
}

private fun stateChip(state: LauncherState): Pair<String, CompanionTone> = when {
    state.gameRunning -> "Playing" to CompanionTone.PLAYING
    state.task.running -> "Working" to CompanionTone.WORKING
    state.disc == null -> "No disc" to CompanionTone.IDLE
    state.disc.supported -> "Ready" to CompanionTone.READY
    else -> "Check disc" to CompanionTone.PROBLEM
}

/**
 * "GC6E01 · rev 0 · Disc image · 1.4 GB", or the reason there is nothing to describe.
 *
 * The game id is repeated here even though the disc card shows it on the main window, because the
 * id is what a player cross-references when a save and a disc disagree about which game they are.
 */
private fun subtitle(state: LauncherState): String {
    val disc = state.disc ?: return "Choose a GameCube image to begin"
    val parts = buildList {
        disc.gameId?.let { add(it) }
        disc.revision?.let { add("rev $it") }
        add(disc.format.label)
        if (disc.sizeBytes > 0) {
            add(formatBytes(disc.sizeBytes))
        }
    }
    return parts.joinToString(" · ")
}
