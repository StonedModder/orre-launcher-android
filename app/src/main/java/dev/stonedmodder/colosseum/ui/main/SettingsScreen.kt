package dev.stonedmodder.colosseum.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.SecondScreenInfo
import dev.stonedmodder.colosseum.ui.main.components.AboutSection
import dev.stonedmodder.colosseum.ui.main.components.AppearanceSection
import dev.stonedmodder.colosseum.ui.main.components.DeveloperSection
import dev.stonedmodder.colosseum.ui.main.components.NativeCoreSection
import dev.stonedmodder.colosseum.ui.main.components.ScreenBody
import dev.stonedmodder.colosseum.ui.main.components.ScreenHeader
import dev.stonedmodder.colosseum.ui.main.components.SecondScreenSection
import dev.stonedmodder.colosseum.ui.main.components.StorageSection
import dev.stonedmodder.colosseum.ui.main.components.TexturesSection
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme

/**
 * Settings. Every control applies immediately through [UIActions.updateSettings] — there is no
 * Save button, and nothing here pretends to control the native port's own graphics settings.
 */
@Composable
fun SettingsScreen(
    state: LauncherState,
    secondScreen: SecondScreenInfo?,
    actions: UIActions,
    onOpenPlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val onChange: ((dev.stonedmodder.colosseum.core.Settings) -> dev.stonedmodder.colosseum.core.Settings) -> Unit =
        actions.updateSettings

    ScreenBody(modifier) {
        ScreenHeader(
            eyebrow = "Preferences",
            title = "Settings",
            description = "Changes save as you make them."
        )
        AppearanceSection(settings = state.settings, onChange = onChange)
        SecondScreenSection(settings = state.settings, secondScreen = secondScreen, onChange = onChange)
        NativeCoreSection(
            state = state,
            onRefresh = actions.refresh,
            onInstall = actions.installNativeCore,
            onActivate = actions.activateNativeCore,
            onRemove = actions.removeNativeCore
        )
        TexturesSection(state = state, actions = actions, onOpenPlay = onOpenPlay)
        StorageSection(state = state)
        AboutSection(state = state, actions = actions)
        // Debug-only: the touch pad is otherwise only visible while a game is actually running,
        // which is exactly the screen a screenshot run cannot reach without the native core.
        if (dev.stonedmodder.colosseum.BuildConfig.DEBUG) DeveloperSection()
    }
}

@Preview(name = "Settings — dark, phone", widthDp = 420, heightDp = 900, showBackground = true)
@Composable
private fun SettingsPreview() {
    ColosseumTheme {
        SettingsScreen(
            state = sampleState(),
            secondScreen = sampleSecondScreen(),
            actions = sampleActions(),
            onOpenPlay = {}
        )
    }
}

@Preview(name = "Settings — no second screen", widthDp = 900, heightDp = 800, showBackground = true)
@Composable
private fun SettingsNoSecondScreenPreview() {
    ColosseumTheme {
        SettingsScreen(
            state = sampleState(),
            secondScreen = null,
            actions = sampleActions(),
            onOpenPlay = {}
        )
    }
}
