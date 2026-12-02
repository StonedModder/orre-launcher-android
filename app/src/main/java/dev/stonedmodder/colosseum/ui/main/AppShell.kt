package dev.stonedmodder.colosseum.ui.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CatchingPokemon
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.PaddingValues
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.LogLine
import dev.stonedmodder.colosseum.core.SecondScreenInfo
import dev.stonedmodder.colosseum.core.StartPage
import dev.stonedmodder.colosseum.core.WideScreenMode
import dev.stonedmodder.colosseum.ui.main.components.ChipTone
import dev.stonedmodder.colosseum.ui.main.components.LocalDenseLayout
import dev.stonedmodder.colosseum.ui.main.components.LogConsole
import dev.stonedmodder.colosseum.ui.main.components.StatusChip
import dev.stonedmodder.colosseum.ui.main.components.TaskBanner
import dev.stonedmodder.colosseum.ui.main.components.WidthClass
import dev.stonedmodder.colosseum.ui.main.components.gameIdLine
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme
import dev.stonedmodder.colosseum.ui.theme.Dimens

private data class PageDestination(
    val page: StartPage,
    val label: String,
    val shortLabel: String,
    val icon: ImageVector
)

private val destinations = listOf(
    PageDestination(StartPage.PLAY, "Play", "Play", Icons.Filled.PlayArrow),
    PageDestination(StartPage.SAVES, "Saves", "Saves", Icons.Filled.Save),
    PageDestination(StartPage.POKEDEX, "Pokédex", "Dex", Icons.Filled.CatchingPokemon),
    PageDestination(StartPage.SETTINGS, "Settings", "Settings", Icons.Filled.Settings),
    PageDestination(StartPage.GUIDE, "Guide", "Guide", Icons.AutoMirrored.Filled.MenuBook)
)

/**
 * The whole adaptive frame: title bar, navigation, the selected screen, the task ribbon and the
 * activity console. The Pokédex page is hosted, not implemented here.
 *
 * Compact (< 600 dp): bottom navigation, one pane.
 * Medium (600–839 dp): navigation rail.
 * Expanded (>= 840 dp): rail plus centred content, and Play gets two columns.
 * A landscape phone (height < 480 dp) keeps the rail and tightens vertical padding.
 *
 * The width class is not read from the configuration directly: [WideScreen.resolve] applies the
 * player's [dev.stonedmodder.colosseum.core.WideScreenMode] override first, so a hotkey or a tap on
 * the second screen can force either frame without the window being recreated. One width class
 * feeds every branch below, which is what keeps a forced frame identical to a native one.
 */
@Composable
fun AppShell(
    state: LauncherState,
    log: List<LogLine>,
    actions: UIActions,
    secondScreen: SecondScreenInfo?,
    page: StartPage,
    onPageChange: (StartPage) -> Unit,
    pokedexContent: @Composable () -> Unit = {}
) {
    val configuration = LocalConfiguration.current
    val widthClass = WideScreen.resolve(
        mode = state.settings.wideScreen,
        screenWidthDp = configuration.screenWidthDp,
        // A live companion panel is the second surface on a dual-screen handheld, so AUTO must not
        // also split this window in two (docs/DUAL-SCREEN-RESEARCH.md, D2).
        hasSecondScreen = secondScreen != null
    )
    // The same toggle also decides the picture the game draws, and the game may already be running
    // behind this window. Watching the *setting* rather than the chip's click handler means every
    // way the mode can change (the chip, F11, the Menu key, the companion's button) ends here, and
    // a value the port already has is not rebuilt for nothing (WideScreenBridge's memo).
    // Restart-safe: a fresh port starts at 4:3, so WideScreenRuntime.pushOnStart is what the game
    // surface calls when it loads a core.
    LaunchedEffect(state.settings.wideScreen, configuration.screenWidthDp, configuration.screenHeightDp) {
        WideScreenRuntime.push(
            mode = state.settings.wideScreen,
            screenWidthDp = configuration.screenWidthDp,
            screenHeightDp = configuration.screenHeightDp
        )
    }
    val dense = configuration.screenHeightDp < 480
    val expandedPlay = widthClass == WidthClass.EXPANDED && page == StartPage.PLAY
    // Two columns of cards need room, but paragraphs still want a reading measure: 1040 dp holds
    // both, where a full 1280 dp tablet width stretches the body text to an uncomfortable line.
    val contentMaxWidth = if (expandedPlay) 1040.dp else Dimens.maxContentWidth
    val logVisible = state.settings.showLog

    CompositionLocalProvider(LocalDenseLayout provides dense) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!widthClass.hasRail) {
                    AppBottomBar(page = page, onPageChange = onPageChange)
                }
            }
        ) { innerPadding ->
            Row(Modifier.fillMaxSize().padding(innerPadding)) {
                if (widthClass.hasRail) {
                    AppNavigationRail(page = page, onPageChange = onPageChange, dense = dense)
                }
                Column(Modifier.fillMaxSize()) {
                    AppTopBar(
                        state = state,
                        logVisible = logVisible,
                        compact = widthClass.isCompact,
                        onToggleLog = {
                            actions.updateSettings { it.copy(showLog = !it.showLog) }
                        },
                        onCycleLayout = {
                            actions.updateSettings { it.copy(wideScreen = WideScreen.next(it.wideScreen)) }
                        }
                    )
                    TaskBanner(
                        task = state.task,
                        onCancel = if (state.textures.task.running) actions.cancelTextures else null,
                        onViewLog = {
                            if (!state.settings.showLog) actions.updateSettings { it.copy(showLog = true) }
                        }
                    )
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .widthIn(max = contentMaxWidth)
                                .align(Alignment.TopCenter)
                        ) {
                            PageHost(
                                state = state,
                                actions = actions,
                                secondScreen = secondScreen,
                                page = page,
                                wide = widthClass == WidthClass.EXPANDED,
                                onPageChange = onPageChange,
                                pokedexContent = pokedexContent
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = logVisible,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        LogConsole(
                            lines = log,
                            onCopy = { actions.copyText(log.joinToString("\n") { "${it.level} ${it.text}" }) },
                            onClear = actions.clearLog,
                            onClose = { actions.updateSettings { it.copy(showLog = false) } },
                            listHeight = if (widthClass == WidthClass.EXPANDED) 176.dp else 104.dp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PageHost(
    state: LauncherState,
    actions: UIActions,
    secondScreen: SecondScreenInfo?,
    page: StartPage,
    wide: Boolean,
    onPageChange: (StartPage) -> Unit,
    pokedexContent: @Composable () -> Unit
) {
    when (page) {
        StartPage.PLAY -> PlayScreen(
            state = state,
            actions = actions,
            wide = wide,
            // "Play with settings" is the desktop's second launch route: review the core, the
            // textures and the screen options, then press Play from there.
            onOpenSettings = { onPageChange(StartPage.SETTINGS) }
        )
        StartPage.SAVES -> SavesScreen(state = state, actions = actions)
        StartPage.SETTINGS -> SettingsScreen(
            state = state,
            secondScreen = secondScreen,
            actions = actions,
            onOpenPlay = { onPageChange(StartPage.PLAY) }
        )
        StartPage.GUIDE -> GuideScreen(actions = actions)
        StartPage.POKEDEX -> pokedexContent()
    }
}

@Composable
private fun AppTopBar(
    state: LauncherState,
    logVisible: Boolean,
    compact: Boolean,
    onToggleLog: () -> Unit,
    onCycleLayout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val disc = state.disc
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(if (compact) 52.dp else 58.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            "O",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
                Column(Modifier.weight(1f, fill = false)) {
                    if (!compact) {
                        Text(
                            "ORRE LAUNCHER",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp
                        )
                    }
                    Text(
                        if (compact) "Orre" else "Colosseum",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (disc != null) {
                    StatusChip(
                        text = gameIdLine(disc.gameId, disc.revision) ?: disc.format.label,
                        tone = if (disc.supported) ChipTone.GOOD else ChipTone.BAD
                    )
                    if (!compact) {
                        Text(
                            disc.title ?: disc.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 240.dp)
                        )
                    }
                } else {
                    StatusChip("No disc")
                }
                Box(Modifier.weight(1f))
                // Deliberately visible on the compact frame too: it is the only on-screen proof of a
                // forced layout, which is what a screenshot has to show.
                WideModeChip(mode = state.settings.wideScreen, onClick = onCycleLayout)
                if (!compact && state.appVersion.isNotBlank()) {
                    StatusChip("v${state.appVersion}")
                }
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (logVisible) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    IconButton(onClick = onToggleLog, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Filled.Terminal,
                            contentDescription = if (logVisible) "Hide the activity log" else "Show the activity log",
                            tint = if (logVisible) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            // Fulldex accent hairline under the top band.
            Box(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.primary))
        }
    }
}

/**
 * The frame indicator, and the only control that can return to [WideScreenMode.AUTO] after a hotkey
 * has pinned a forced frame (the hotkey and the companion button only ever swap the two forces).
 *
 * Kept as a chip rather than an icon button because the label itself is the evidence: a screenshot
 * of a forced rail or a forced single pane must also show which mode produced it. The tap target is
 * padded to 32 dp so it stays usable next to the 48 dp log button without stealing its touch slop.
 */
@Composable
private fun WideModeChip(mode: WideScreenMode, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tone = when (mode) {
        WideScreenMode.AUTO -> ChipTone.NEUTRAL
        WideScreenMode.WIDE -> ChipTone.GOOD
        WideScreenMode.NARROW -> ChipTone.WARN
    }
    val label = WideScreen.chipLabel(mode)
    val nextLabel = WideScreen.describe(WideScreen.next(mode))
    Box(
        modifier = modifier
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClickLabel = "Switch to ${nextLabel.lowercase()}", onClick = onClick)
            .semantics {
                contentDescription = "Layout: ${WideScreen.describe(mode)}. Tap for ${nextLabel.lowercase()}."
            },
        contentAlignment = Alignment.Center
    ) {
        StatusChip(text = label, tone = tone)
    }
}

@Composable
private fun AppNavigationRail(page: StartPage, onPageChange: (StartPage) -> Unit, dense: Boolean) {
    NavigationRail(
        modifier = Modifier.fillMaxHeight(),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        windowInsets = WindowInsets(0),
        header = {
            if (!dense) {
                Text(
                    "ORRE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                )
            }
        }
    ) {
        destinations.forEach { destination ->
            NavigationRailItem(
                selected = page == destination.page,
                onClick = { onPageChange(destination.page) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = { Text(destination.label) },
                alwaysShowLabel = true
            )
        }
    }
}

@Composable
private fun AppBottomBar(page: StartPage, onPageChange: (StartPage) -> Unit) {
    // Default window insets on purpose: NavigationBar paints the gesture bar area itself, and
    // Scaffold then reports that full height as the content's bottom padding.
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        destinations.forEach { destination ->
            NavigationBarItem(
                selected = page == destination.page,
                onClick = { onPageChange(destination.page) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = { Text(destination.shortLabel, maxLines = 1) },
                alwaysShowLabel = true
            )
        }
    }
}

@Preview(name = "Shell — wide", widthDp = 1000, heightDp = 700, showBackground = true)
@Composable
private fun AppShellWidePreview() {
    ColosseumTheme {
        AppShell(
            state = sampleState(),
            log = listOf(
                LogLine(at = 0, text = "Checked GC6E01 revision 0"),
                LogLine(at = 0, text = "Textures: 42% of 2.0 GB")
            ),
            actions = sampleActions(),
            secondScreen = sampleSecondScreen(),
            page = StartPage.PLAY,
            onPageChange = {}
        )
    }
}

@Preview(name = "Shell — compact", widthDp = 400, heightDp = 880, showBackground = true)
@Composable
private fun AppShellCompactPreview() {
    ColosseumTheme {
        AppShell(
            state = sampleState().copy(settings = sampleState().settings.copy(showLog = false)),
            log = emptyList(),
            actions = sampleActions(),
            secondScreen = null,
            page = StartPage.SAVES,
            onPageChange = {}
        )
    }
}
