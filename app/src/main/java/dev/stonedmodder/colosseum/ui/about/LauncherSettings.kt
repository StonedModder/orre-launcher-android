/*
 * Launcher settings: the four switches that change how the launcher itself behaves.
 *
 * These are not new controls. Each one edits a field that already exists on [Settings] and is
 * already read by a real consumer:
 *
 *   theme     -> ui/theme/Theme.kt
 *   uiScale   -> SettingsStore.sanitise + the shell's density
 *   keepAwake -> the task runner's wake lock
 *   showLog   -> ui/main/AppShell.kt (the console under the screen)
 *
 * The screen takes the [Settings] snapshot and an [onChange] that writes through the repository to
 * SettingsStore, so a tap here is the same write path as the rest of Settings — no second copy, no
 * preference that nothing reads.
 */

package dev.stonedmodder.colosseum.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.core.Settings
import dev.stonedmodder.colosseum.core.ThemeMode
import dev.stonedmodder.colosseum.ui.main.components.Choice
import dev.stonedmodder.colosseum.ui.main.components.HorizontalRule
import dev.stonedmodder.colosseum.ui.main.components.ScreenBody
import dev.stonedmodder.colosseum.ui.main.components.ScreenHeader
import dev.stonedmodder.colosseum.ui.main.components.SegmentedChoice
import dev.stonedmodder.colosseum.ui.main.components.SettingRow
import dev.stonedmodder.colosseum.ui.main.components.SettingsGroup
import dev.stonedmodder.colosseum.ui.main.components.SliderSetting
import dev.stonedmodder.colosseum.ui.main.components.SmallText
import dev.stonedmodder.colosseum.ui.main.components.ToggleRow
import kotlin.math.roundToInt

/** UI scale bounds the launcher's own slider supports. */
private val UI_SCALE_RANGE = 0.85f..1.3f

/**
 * The launcher-settings screen.
 *
 * [onChange] takes a transform over [Settings]; it is expected to persist (the repository's
 * `updateSettings` writes to SettingsStore). Every control applies immediately.
 */
@Composable
fun LauncherSettingsScreen(
    settings: Settings,
    onChange: ((Settings) -> Settings) -> Unit,
    onBack: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenCrashReports: () -> Unit,
    onOpenChangelog: () -> Unit,
    modifier: Modifier = Modifier
) {
    ScreenBody(modifier) {
        ScreenHeader(
            eyebrow = "Preferences",
            title = "Launcher settings",
            description = "Changes save as you make them.",
            trailing = { TextButton(onClick = onBack) { Text("Back") } }
        )

        SettingsGroup("Appearance") {
            SettingRow(
                title = "Dark mode",
                description = "Dark is the launcher's canvas. System follows Android's day/night setting."
            ) {
                SegmentedChoice(
                    options = listOf(
                        Choice(ThemeMode.DARK, "Dark"),
                        Choice(ThemeMode.LIGHT, "Light"),
                        Choice(ThemeMode.SYSTEM, "System")
                    ),
                    selected = settings.theme,
                    onSelect = { mode -> onChange { it.copy(theme = mode) } }
                )
            }
            HorizontalRule()
            SliderSetting(
                title = "UI scale",
                value = settings.uiScale,
                range = UI_SCALE_RANGE,
                steps = 8,
                description = "Sizes text and controls. Useful when the handheld is held further away.",
                valueLabel = { "${(it * 100).roundToInt()}%" },
                onValueChange = { scale -> onChange { it.copy(uiScale = scale) } }
            )
            SmallText("Read by the shell on every draw, so the change is visible at once.")
        }

        SettingsGroup("While a task runs") {
            ToggleRow(
                title = "Keep the screen awake",
                description = "Only while a download or backup runs. Off means Android may dim the screen.",
                checked = settings.keepAwake,
                onCheckedChange = { keep -> onChange { it.copy(keepAwake = keep) } }
            )
            HorizontalRule()
            ToggleRow(
                title = "Show the activity log",
                description = "The console under the screen. Same log the companion panel can show.",
                checked = settings.showLog,
                onCheckedChange = { show -> onChange { it.copy(showLog = show) } }
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onOpenAbout) { Text("About") }
            TextButton(onClick = onOpenCrashReports) { Text("Crash reports") }
            TextButton(onClick = onOpenChangelog) { Text("What's new") }
        }
    }
}
