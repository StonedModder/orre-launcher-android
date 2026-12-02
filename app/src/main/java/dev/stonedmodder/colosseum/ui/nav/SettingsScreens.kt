package dev.stonedmodder.colosseum.ui.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.stonedmodder.colosseum.ui.settings.AudioSettingsScreen
import dev.stonedmodder.colosseum.ui.settings.ControlsSettingsScreen
import dev.stonedmodder.colosseum.ui.settings.DisplaySettingsScreen
import dev.stonedmodder.colosseum.ui.settings.GameplaySettingsScreen
import dev.stonedmodder.colosseum.ui.settings.GraphicsSettingsScreen
import dev.stonedmodder.colosseum.ui.settings.SettingsEdit
import dev.stonedmodder.colosseum.ui.settings.rememberPageSettings

/**
 * The five settings sub-pages, and the exact call sites that host them.
 *
 * The screens live in `dev.stonedmodder.colosseum.ui.settings` and share one signature:
 *
 * ```kotlin
 * fun XSettingsScreen(
 *     settings: GameSettings,
 *     edit: SettingsEdit,
 *     onBack: () -> Unit,
 *     modifier: Modifier = Modifier,
 *     status: String? = null,
 *     pageLabel: String? = null,
 *     onPageDelta: ((Int) -> Unit)? = null
 * )
 * ```
 *
 * | route                 | call site                  |
 * |-----------------------|----------------------------|
 * | `ShellRoute.Gameplay` | `GameplaySettingsScreen()` |
 * | `ShellRoute.Display`  | `DisplaySettingsScreen()`  |
 * | `ShellRoute.Graphics` | `GraphicsSettingsScreen()` |
 * | `ShellRoute.Controls` | `ControlsSettingsScreen()` |
 * | `ShellRoute.Audio`    | `AudioSettingsScreen()`    |
 *
 * Two of the parameters are what makes five *routes* behave like the five *pages* the settings
 * package was written for:
 *
 *  - `onBack` is the shell's back step, so the page's own Back button and the pad's B do the same
 *    thing.
 *  - `onPageDelta` is the LB/RB page switch. Here it moves between the five routes instead of
 *    between five tabs, so the shoulder buttons keep working while each page stays its own route
 *    with its own back-stack entry.
 *
 * The settings state itself comes from [rememberPageSettings], which the settings package owns: it
 * is the one store that reads and writes the game's own settings file, and the shell must not keep
 * a second copy of it.
 */
@Composable
fun SettingsPageContent(
    page: SettingsPage,
    onBack: () -> Unit,
    onPageDelta: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val state = rememberPageSettings()
    val settings = state.settings
    val edit: SettingsEdit = state::update
    val pageModifier = Modifier.fillMaxSize()

    Box(modifier.fillMaxSize()) {
        when (page) {
            SettingsPage.GAMEPLAY -> GameplaySettingsScreen(
                settings = settings,
                edit = edit,
                onBack = onBack,
                modifier = pageModifier,
                status = state.status,
                pageLabel = "Page",
                onPageDelta = onPageDelta
            )

            SettingsPage.DISPLAY -> DisplaySettingsScreen(
                settings = settings,
                edit = edit,
                onBack = onBack,
                modifier = pageModifier,
                status = state.status,
                pageLabel = "Page",
                onPageDelta = onPageDelta
            )

            SettingsPage.GRAPHICS -> GraphicsSettingsScreen(
                settings = settings,
                edit = edit,
                onBack = onBack,
                modifier = pageModifier,
                status = state.status,
                pageLabel = "Page",
                onPageDelta = onPageDelta
            )

            SettingsPage.CONTROLS -> ControlsSettingsScreen(
                settings = settings,
                edit = edit,
                onBack = onBack,
                modifier = pageModifier,
                status = state.status,
                pageLabel = "Page",
                onPageDelta = onPageDelta
            )

            SettingsPage.AUDIO -> AudioSettingsScreen(
                settings = settings,
                edit = edit,
                onBack = onBack,
                modifier = pageModifier,
                status = state.status,
                pageLabel = "Page",
                onPageDelta = onPageDelta
            )
        }
    }
}
