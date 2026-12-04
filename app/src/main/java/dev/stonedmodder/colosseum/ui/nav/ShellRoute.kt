package dev.stonedmodder.colosseum.ui.nav

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * The launcher's typed navigation graph.
 *
 * Every screen the shell can show is a member here, so a route is a compile-time value rather than
 * a string somebody can misspell: `ShellRoute.Settings` cannot drift out of step with the `when`
 * in [ShellRouteHost][dev.stonedmodder.colosseum.ui.nav.ShellRouteHost], because a new member
 * makes that `when` fail to compile.
 *
 * Two kinds of route live here and they behave differently on purpose:
 *
 *  - **Tabs** ([ShellTab]) are the five places the rail and the bottom bar point at. Selecting one
 *    replaces the whole back stack, the way a bottom bar is expected to behave.
 *  - **Stack routes** ([Pokedex], the five [SettingsPage]s, [About], [Changelog], [CrashReports])
 *    are pushed on top of a tab and popped by B / Back.
 *
 * [key] is the persistence form: the back stack is written to the saved instance state as a list
 * of these strings, so a rotation — or a process death on the handheld — returns the player to the
 * screen they were on.
 */
sealed interface ShellRoute {
    /** Stable, human-readable identity used for save/restore and for logging. */
    val key: String

    data object Play : ShellRoute {
        override val key: String = "play"
    }

    /**
     * The disc image itself — where it lives, and the add / copy / remove actions on it.
     *
     * Fulldex keeps its ROMs on their own section for the same reason: the library screen shows the
     * games, and the file a game runs from is a separate, findable place. Splitting them is what
     * fixes "I cannot work out where to choose my ISO".
     */
    data object Roms : ShellRoute {
        override val key: String = "roms"
    }

    data object Saves : ShellRoute {
        override val key: String = "saves"
    }

    data object ManageGame : ShellRoute {
        override val key: String = "manage-game"
    }

    data object Settings : ShellRoute {
        override val key: String = "settings"
    }

    data object Gameplay : ShellRoute {
        override val key: String = "settings/gameplay"
    }

    data object Display : ShellRoute {
        override val key: String = "settings/display"
    }

    data object Graphics : ShellRoute {
        override val key: String = "settings/graphics"
    }

    data object Controls : ShellRoute {
        override val key: String = "settings/controls"
    }

    data object Audio : ShellRoute {
        override val key: String = "settings/audio"
    }

    data object About : ShellRoute {
        override val key: String = "about"
    }

    data object CrashReports : ShellRoute {
        override val key: String = "crash-reports"
    }

    data object Changelog : ShellRoute {
        override val key: String = "changelog"
    }

    /**
     * The build report: what this install is, what it found broken, and the GitHub submission.
     *
     * It sits with [About] / [Changelog] / [CrashReports] rather than with the five settings pages
     * because it is not a setting — it is a read-mostly page about the build, reached from the
     * hub's "This build" group. Hosted, like [Pokedex]: the screen itself is passed into
     * [ShellNavHost][dev.stonedmodder.colosseum.ui.nav.ShellNavHost] as a slot, so the shell
     * compiles while that screen is being written.
     */
    data object Diagnostics : ShellRoute {
        override val key: String = "diagnostics"
    }

    data object Guide : ShellRoute {
        override val key: String = "guide"
    }

    /** Hosted, not implemented by the shell: the page itself is passed in as a slot. */
    data object Pokedex : ShellRoute {
        override val key: String = "pokedex"
    }

    /**
     * The settings sub-page this route is, or null for every route that is not one of the five.
     *
     * Derived from [SettingsPage] rather than hand-written, so the two can never disagree about
     * which route belongs to which page — and the shell can answer "am I inside Settings?" (for
     * Start and for the back stack) without a second list.
     */
    val settingsPage: SettingsPage?
        get() = SettingsPage.entries.firstOrNull { it.route === this }

    companion object {
        /**
         * Every route, in the order a reviewer would want to read them.
         *
         * Lazy on purpose. As an eager `val` this list is built inside `ShellRoute`'s own class
         * initialisation, and reading the nested `data object`s from there re-enters their
         * initialisation on the same thread — the JVM hands back the in-progress state, so the
         * list can hold nulls. It only surfaced on the restore path, which is the one place
         * `of()` is called before anything else has touched this class: a rotation or a process
         * death left the launcher crashing on start with
         * `ShellRoute.getKey() on a null object reference` at `of()` (ShellRoute.kt:118).
         * Building the list on first access happens after initialisation has completed.
         */
        val all: List<ShellRoute> by lazy {
            // Roms is a tab, not a push, but a tab is still what the player was looking at: leaving
            // it out made "restore" silently drop a saved `roms` key and fall back to Play.
            listOf(
                Play, Roms, Saves, ManageGame,
                Settings, Gameplay, Display, Graphics, Controls, Audio,
                About, CrashReports, Changelog, Diagnostics, Guide, Pokedex
            )
        }

        /** Restore form: the route for a saved [key], or null when the key is from an older build. */
        fun of(key: String?): ShellRoute? = all.firstOrNull { it.key == key }

        /** Player-facing name for the top bar. */
        fun title(route: ShellRoute): String = when (route) {
            Play -> "Games"
            Roms -> "ROMs"
            Saves -> "Saves"
            ManageGame -> "Manage game"
            Settings -> "Settings"
            Guide -> "Guide"
            Pokedex -> "Pokédex"
            About -> "About"
            Changelog -> "What's new"
            CrashReports -> "Crash reports"
            Diagnostics -> "Diagnostics"
            else -> route.settingsPage?.label ?: "Colosseum"
        }
    }
}

/**
 * The five settings sub-pages, each owning exactly one [ShellRoute].
 *
 * The labels and descriptions here are the settings hub's index: one list feeds the hub rows, the
 * top bar title and the route lookup, so a page added to the enum appears everywhere at once.
 */
enum class SettingsPage(
    val route: ShellRoute,
    val label: String,
    val description: String,
    val icon: ImageVector
) {
    GAMEPLAY(ShellRoute.Gameplay, "Gameplay", "Skip movies, text speed, fast-forward", Icons.Filled.Tune),
    DISPLAY(ShellRoute.Display, "Display", "Layout, second screen, keep-awake", Icons.Filled.Monitor),
    GRAPHICS(ShellRoute.Graphics, "Graphics", "Widescreen picture, HD textures, core", Icons.Filled.Palette),
    CONTROLS(ShellRoute.Controls, "Controls", "Deadzone, rumble, trigger click, C-stick", Icons.Filled.SportsEsports),
    AUDIO(ShellRoute.Audio, "Audio", "Music, effects and the game's own mixer", Icons.Filled.VolumeUp);

    /**
     * The page [delta] steps away, wrapping.
     *
     * Wrapping, and clamping nowhere, is deliberate: the shoulder buttons are a two-button gesture
     * with no visible edge, so Sound→Gameplay must land somewhere. It is the same arithmetic the
     * settings package uses for its own tab strip (`SettingsNav.page`), applied to routes so the
     * five pages stay five destinations.
     */
    fun shift(delta: Int): SettingsPage {
        val all = entries
        if (all.isEmpty()) return this
        val step = delta % all.size
        return all[((ordinal + step) % all.size + all.size) % all.size]
    }
}

/**
 * The five places the rail and the bottom bar point at.
 *
 * Kept separate from [ShellRoute] because these are the *frame's* destinations: the bar shows a
 * fixed set, while the graph also holds the routes pushed on top of them.
 */
enum class ShellTab(
    val route: ShellRoute,
    val label: String,
    val shortLabel: String,
    val icon: ImageVector
) {
    PLAY(ShellRoute.Play, "Games", "Games", Icons.Filled.PlayArrow),
    ROMS(ShellRoute.Roms, "ROMs", "ROMs", Icons.Filled.Album),
    SAVES(ShellRoute.Saves, "Saves", "Saves", Icons.Filled.Save),
    MANAGE(ShellRoute.ManageGame, "Manage game", "Manage", Icons.Filled.Build),
    SETTINGS(ShellRoute.Settings, "Settings", "Settings", Icons.Filled.Settings),
    GUIDE(ShellRoute.Guide, "Guide", "Guide", Icons.AutoMirrored.Filled.MenuBook);

    companion object {
        /** The tab a route belongs to, so the bar stays highlighted while a sub-page is open. */
        fun of(route: ShellRoute): ShellTab? = when (route) {
            ShellRoute.Play, ShellRoute.Pokedex -> PLAY
            ShellRoute.Roms -> ROMS
            ShellRoute.Saves -> SAVES
            ShellRoute.ManageGame -> MANAGE
            ShellRoute.Guide -> GUIDE
            ShellRoute.Diagnostics -> SETTINGS
            else -> SETTINGS
        }
    }
}

/** Icon for the informational routes the hub links to; kept here so the hub stays layout-only. */
internal object ShellRouteIcons {
    val about: ImageVector = Icons.Filled.Info
    val changelog: ImageVector = Icons.Filled.History
    val crashReports: ImageVector = Icons.Filled.BugReport
    val diagnostics: ImageVector = Icons.Filled.Troubleshoot
}
