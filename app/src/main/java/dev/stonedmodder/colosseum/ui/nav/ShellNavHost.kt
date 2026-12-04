package dev.stonedmodder.colosseum.ui.nav

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.LogLine
import dev.stonedmodder.colosseum.core.SecondScreenInfo
import dev.stonedmodder.colosseum.core.WideScreenMode
import dev.stonedmodder.colosseum.ui.about.AboutDestination
import dev.stonedmodder.colosseum.ui.about.AboutHost
import dev.stonedmodder.colosseum.ui.guide.GuideScreen
import dev.stonedmodder.colosseum.ui.glass.GlassHome
import dev.stonedmodder.colosseum.ui.glass.GlassRail
import dev.stonedmodder.colosseum.ui.glass.GlassRoms
import dev.stonedmodder.colosseum.ui.glass.GlassSection
import dev.stonedmodder.colosseum.ui.main.SavesScreen
import dev.stonedmodder.colosseum.ui.main.UIActions
import dev.stonedmodder.colosseum.ui.main.WideScreen
import dev.stonedmodder.colosseum.ui.main.WideScreenRuntime
import dev.stonedmodder.colosseum.ui.main.components.ChipTone
import dev.stonedmodder.colosseum.ui.main.components.LocalDenseLayout
import dev.stonedmodder.colosseum.ui.main.components.LogConsole
import dev.stonedmodder.colosseum.ui.main.components.Panel
import dev.stonedmodder.colosseum.ui.main.components.ScreenBody
import dev.stonedmodder.colosseum.ui.main.components.ScreenHeader
import dev.stonedmodder.colosseum.ui.main.components.SectionLabel
import dev.stonedmodder.colosseum.ui.main.components.StatusChip
import dev.stonedmodder.colosseum.ui.main.components.TaskBanner
import dev.stonedmodder.colosseum.ui.main.components.gameIdLine
import dev.stonedmodder.colosseum.ui.manage.ManageGameScreen
import dev.stonedmodder.colosseum.ui.theme.Dimens

/**
 * The whole adaptive frame, now hosting a typed route graph instead of a page enum.
 *
 * Compact (< 600 dp): bottom bar, one pane.
 * Medium and up (>= 600 dp): navigation rail.
 * Play gets two columns where they actually fit after the rail — see [ShellLayout].
 * A landscape phone (height < 480 dp) keeps the rail and tightens vertical padding.
 *
 * Three things this owns that no screen does:
 *
 *  1. **The back stack.** [ShellNavigator] is passed in, not created here, so the activity, the
 *     second screen's remote control and the hardware back key all move the same one.
 *  2. **The buttons.** [ShellKeyRouter] is installed here and driven from the activity's
 *     `dispatchKeyEvent`, so B and Start work before any screen sees the press — including on a
 *     page with nothing focused.
 *  3. **The chrome.** Top bar with the disc and the layout chip, the task ribbon, the log console
 *     and the companion reopen affordance all live above the route content, so every screen —
 *     including the ones being written in parallel — gets them for free.
 */
@Composable
fun ShellNavHost(
    state: LauncherState,
    log: List<LogLine>,
    actions: UIActions,
    secondScreen: SecondScreenInfo?,
    navigator: ShellNavigator,
    keyRouter: ShellKeyRouter,
    pokedexContent: @Composable () -> Unit = {},
    /**
     * The Diagnostics screen, supplied by the activity.
     *
     * Same contract as [pokedexContent]: the shell owns the route, the rail row and the hub entry,
     * and whoever writes the screen owns what is drawn. Until it is wired the default stands in,
     * so this file compiles and the route is still reachable — a blank page behind a working row
     * would look like a bug.
     */
    diagnosticsContent: @Composable () -> Unit = { MissingFeatureNotice("Diagnostics") }
) {
    val configuration = LocalConfiguration.current
    val spec = ShellLayout.resolve(
        mode = state.settings.wideScreen,
        widthDp = configuration.screenWidthDp,
        heightDp = configuration.screenHeightDp,
        hasSecondScreen = secondScreen != null
    )
    val route = navigator.current

    // The same toggle also decides the picture the game draws (see AppShell): watching the setting
    // rather than the chip means every way it can change — F11, the Menu key, R1, the companion —
    // ends up at the renderer, and a value the port already has is not rebuilt for nothing.
    LaunchedEffect(state.settings.wideScreen, configuration.screenWidthDp, configuration.screenHeightDp) {
        WideScreenRuntime.push(
            mode = state.settings.wideScreen,
            screenWidthDp = configuration.screenWidthDp,
            screenHeightDp = configuration.screenHeightDp
        )
    }

    // The central dispatch: installed for as long as this shell is composed, cleared on dispose so
    // a recreated activity never talks to a navigator from a dead composition.
    DisposableEffect(keyRouter, navigator) {
        keyRouter.install { command ->
            when (command) {
                ShellCommand.BACK -> navigator.back()
                ShellCommand.OPEN_SETTINGS -> navigator.openSettings()
            }
        }
        onDispose { keyRouter.clear() }
    }

    // Hardware Back / the system gesture. Enabled only when there is something to pop, so at the
    // root the platform still closes the app instead of the shell swallowing the press.
    BackHandler(enabled = navigator.canGoBack) { navigator.back() }

    val logVisible = state.settings.showLog
    // Two columns of cards need room, but paragraphs still want a reading measure: 1040 dp holds
    // both, where a full 1280 dp tablet width stretches the body text to an uncomfortable line.
    val contentMaxWidth = if (spec.twoPanePlay && route == ShellRoute.Play) 1040.dp else Dimens.maxContentWidth

    CompositionLocalProvider(LocalDenseLayout provides spec.dense) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!spec.rail) {
                    ShellBottomBar(activeTab = navigator.activeTab, onSelect = navigator::selectTab)
                }
            }
        ) { innerPadding ->
            Row(Modifier.fillMaxSize().padding(innerPadding)) {
                if (spec.rail) {
                    GlassShellRail(
                        activeRoute = route,
                        onSelect = navigator::selectTab
                    )
                }
                Column(Modifier.fillMaxSize()) {
                    ShellTopBar(
                        state = state,
                        title = ShellRoute.title(route),
                        canGoBack = navigator.canGoBack,
                        onBack = { navigator.back() },
                        logVisible = logVisible,
                        compact = !spec.rail,
                        onToggleLog = { actions.updateSettings { it.copy(showLog = !it.showLog) } },
                        onCycleLayout = { actions.updateSettings { it.copy(wideScreen = WideScreen.next(it.wideScreen)) } }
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
                            ShellRouteHost(
                                route = route,
                                state = state,
                                actions = actions,
                                wide = spec.twoPanePlay,
                                pokedexContent = pokedexContent,
                                diagnosticsContent = diagnosticsContent,
                                onNavigate = navigator::push,
                                onSwitchSettings = { page -> navigator.replaceTop(page.route) },
                                onBack = { navigator.back() }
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
                            listHeight = if (spec.rail) 176.dp else 104.dp
                        )
                    }
                }
            }
        }
    }
}

/**
 * One `when` over the graph — the whole call-site table in one place.
 *
 * Three of the routes are hosted by screens another part of the tree owns, and they are called
 * with everything they need from here: [ManageGameScreen] takes the snapshot and the actions,
 * and [AboutHost] is entered at the destination that matches the route. The five settings routes
 * go through [SettingsPageContent], which is the single place their names appear.
 */
@Composable
fun ShellRouteHost(
    route: ShellRoute,
    state: LauncherState,
    actions: UIActions,
    wide: Boolean,
    pokedexContent: @Composable () -> Unit,
    diagnosticsContent: @Composable () -> Unit = { MissingFeatureNotice("Diagnostics") },
    onNavigate: (ShellRoute) -> Unit,
    onSwitchSettings: (SettingsPage) -> Unit,
    onBack: () -> Unit
) {
    val modifier = Modifier.fillMaxSize()
    when (route) {
        ShellRoute.Play -> GlassHome(
            state = state,
            actions = actions,
            onOpenSettings = { onNavigate(ShellRoute.Settings) },
            modifier = modifier
        )
        ShellRoute.Roms -> GlassRoms(state = state, actions = actions, modifier = modifier)
        ShellRoute.Saves -> SavesScreen(state = state, actions = actions, modifier = modifier)
        ShellRoute.Guide -> GuideScreen(
            state = state,
            actions = actions,
            modifier = modifier,
            onOpenManage = { onNavigate(ShellRoute.ManageGame) }
        )
        ShellRoute.Pokedex -> pokedexContent()
        ShellRoute.ManageGame -> ManageGameScreen(state = state, actions = actions, modifier = modifier)
        ShellRoute.About -> AboutHost(
            state = state,
            actions = actions,
            onClose = onBack,
            modifier = modifier,
            startAt = AboutDestination.ABOUT
        )
        ShellRoute.CrashReports -> AboutHost(
            state = state,
            actions = actions,
            onClose = onBack,
            modifier = modifier,
            startAt = AboutDestination.CRASH_REPORTS
        )
        ShellRoute.Diagnostics -> diagnosticsContent()
        ShellRoute.Changelog -> AboutHost(
            state = state,
            actions = actions,
            onClose = onBack,
            modifier = modifier,
            startAt = AboutDestination.CHANGELOG
        )
        ShellRoute.Settings -> SettingsHubScreen(onOpen = onNavigate, modifier = modifier)
        ShellRoute.Gameplay -> SettingsPageContent(
            page = SettingsPage.GAMEPLAY,
            onBack = onBack,
            onPageDelta = { delta -> onSwitchSettings(SettingsPage.GAMEPLAY.shift(delta)) },
            modifier = modifier
        )
        ShellRoute.Display -> SettingsPageContent(
            page = SettingsPage.DISPLAY,
            onBack = onBack,
            onPageDelta = { delta -> onSwitchSettings(SettingsPage.DISPLAY.shift(delta)) },
            modifier = modifier
        )
        ShellRoute.Graphics -> SettingsPageContent(
            page = SettingsPage.GRAPHICS,
            onBack = onBack,
            onPageDelta = { delta -> onSwitchSettings(SettingsPage.GRAPHICS.shift(delta)) },
            modifier = modifier
        )
        ShellRoute.Controls -> SettingsPageContent(
            page = SettingsPage.CONTROLS,
            onBack = onBack,
            onPageDelta = { delta -> onSwitchSettings(SettingsPage.CONTROLS.shift(delta)) },
            modifier = modifier
        )
        ShellRoute.Audio -> SettingsPageContent(
            page = SettingsPage.AUDIO,
            onBack = onBack,
            onPageDelta = { delta -> onSwitchSettings(SettingsPage.AUDIO.shift(delta)) },
            modifier = modifier
        )
    }
}

/**
 * Title bar: back (or the app mark), the page name, the disc, the layout chip and the log toggle.
 *
 * The back chevron is the only on-screen sign that a sub-page is *pushed* rather than a tab: it
 * appears exactly when B would do something, which is what makes the pad's B predictable.
 */
@Composable
private fun ShellTopBar(
    state: LauncherState,
    title: String,
    canGoBack: Boolean,
    onBack: () -> Unit,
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
                if (canGoBack) {
                    IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                } else {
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
                }
                Column(Modifier.weight(1f, fill = false)) {
                    if (!canGoBack && !compact) {
                        Text(
                            "ORRE LAUNCHER",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp
                        )
                    }
                    Text(
                        title,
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
                LayoutChip(mode = state.settings.wideScreen, onClick = onCycleLayout)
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
            Box(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.primary))
        }
    }
}

/** The frame indicator, and the only control that can return to AUTO after a hotkey pinned a mode. */
@Composable
private fun LayoutChip(mode: WideScreenMode, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tone = when (mode) {
        WideScreenMode.AUTO -> ChipTone.NEUTRAL
        WideScreenMode.WIDE -> ChipTone.GOOD
        WideScreenMode.NARROW -> ChipTone.WARN
    }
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
        StatusChip(text = WideScreen.chipLabel(mode), tone = tone)
    }
}

@Composable
private fun GlassShellRail(activeRoute: ShellRoute?, onSelect: (ShellRoute) -> Unit) {
    GlassRail(
        current = glassSectionOf(activeRoute),
        onSelect = { section -> onSelect(shellRouteOf(section)) }
    )
}

/**
 * Which rail row lights up for a route.
 *
 * Settings' sub-pages (Gameplay, Display, …) and the informational pages all belong to Settings, so
 * the rail keeps pointing there while one is open — the same thing Fulldex does when a settings page
 * is drawn over the library.
 *
 * [ShellRoute.Diagnostics] is the exception on purpose: it is not a setting but a report about the
 * build, and it is reached from the hub's "This build" group next to About / What's new / Crash
 * reports. Lighting About keeps those four reading as one family; lighting Settings would claim it
 * is a fifth settings page and make the rail jump as soon as the player picked it. This is the same
 * split Crash reports and What's new already have — the rail shows the About family, the bottom bar
 * (which has no About tab) falls back to Settings.
 */
private fun glassSectionOf(route: ShellRoute?): GlassSection = when (route) {
    ShellRoute.Play, ShellRoute.Pokedex -> GlassSection.Home
    ShellRoute.Roms -> GlassSection.Roms
    ShellRoute.Saves -> GlassSection.Saves
    ShellRoute.Guide -> GlassSection.Guide
    ShellRoute.About, ShellRoute.Changelog, ShellRoute.CrashReports, ShellRoute.Diagnostics -> GlassSection.About
    ShellRoute.ManageGame -> GlassSection.Settings
    else -> GlassSection.Settings
}

private fun shellRouteOf(section: GlassSection): ShellRoute = when (section) {
    GlassSection.Home -> ShellRoute.Play
    GlassSection.Roms -> ShellRoute.Roms
    GlassSection.Saves -> ShellRoute.Saves
    GlassSection.Settings -> ShellRoute.Settings
    GlassSection.Guide -> ShellRoute.Guide
    GlassSection.About -> ShellRoute.About
}

/**
 * What a hosted route shows until the activity hands its screen in.
 *
 * Deliberately a real page, not a blank Box: the route, the rail row and the hub entry are finished
 * work, and a player who follows them should be told the page exists and is not wired yet rather
 * than stare at an empty frame and think the launcher is broken.
 */
@Composable
internal fun MissingFeatureNotice(
    feature: String,
    detail: String = "This build of the launcher does not include this page yet.",
    modifier: Modifier = Modifier
) {
    ScreenBody(modifier) {
        ScreenHeader(
            eyebrow = "Not wired up",
            title = feature,
            description = detail
        )
        Panel {
            SectionLabel("What to do")
            Text(
                "Nothing here is broken: the entry is finished and the page behind it is still being " +
                    "built. Check back on a later build.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ShellBottomBar(activeTab: ShellTab?, onSelect: (ShellRoute) -> Unit) {
    // Default window insets on purpose: NavigationBar paints the gesture bar area itself, and
    // Scaffold then reports that full height as the content's bottom padding.
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        ShellTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = activeTab == tab,
                onClick = { onSelect(tab.route) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(tab.shortLabel, maxLines = 1) },
                alwaysShowLabel = true
            )
        }
    }
}
