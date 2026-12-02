/*
 * Settings → Display: the panel, the picture's shape, and the frame rate.
 *
 * Wording from `orre-launcher/src/index.html:578-598`. "Fill" is the desktop's "As wide as the
 * window" (`widescreen: auto`): the 3D view takes the panel's shape and menus and movies keep their
 * own, which is why it is the first choice rather than a separate switch.
 */

package dev.stonedmodder.colosseum.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.stonedmodder.colosseum.core.settings.Aspect
import dev.stonedmodder.colosseum.core.settings.GameSettings
import dev.stonedmodder.colosseum.core.settings.Vsync
import dev.stonedmodder.colosseum.core.settings.Widescreen

fun displaySections(settings: GameSettings, edit: SettingsEdit): List<SettingsSection> = listOf(
    SettingsSection(
        title = "Screen",
        rows = listOf(
            toggleRow(
                key = "fullscreen",
                label = "Fullscreen",
                checked = settings.fullscreen,
                detail = "The game fills the display. On this device it always does; the switch is what the core is told.",
                edit = edit
            ) { s, on -> s.copy(fullscreen = on) },
            choiceRow(
                key = "widescreen",
                label = "Screen format",
                options = Widescreen.entries,
                current = settings.widescreen,
                detail = "How wide the 3D view is drawn. Menus and movies keep their own shape either way.",
                labelOf = ::widescreenLabel,
                edit = edit
            ) { s, value -> s.copy(widescreen = value) },
            choiceRow(
                key = "aspect",
                label = "Aspect ratio",
                options = Aspect.entries,
                current = settings.aspect,
                detail = "Keep the picture's shape, stretch it to fill the panel, or scale it in whole multiples.",
                labelOf = ::aspectLabel,
                edit = edit
            ) { s, value -> s.copy(aspect = value) }
        ),
        note = "The Thor's panel is 1920 × 1080, so 16:9 fills it exactly and 4:3 leaves side bars."
    ),
    SettingsSection(
        title = "Frame rate",
        rows = listOf(
            choiceRow(
                key = "frameRate",
                label = "Frame rate",
                options = GameSettings.FRAME_RATES,
                current = settings.frameRate,
                detail = "30 is the GameCube's own. 60 is the default; 120 needs a display that takes it and a core that reaches it.",
                labelOf = ::frameRateLabel,
                edit = edit
            ) { s, value -> s.copy(frameRate = value) },
            choiceRow(
                key = "vsync",
                label = "V-Sync",
                options = Vsync.entries,
                current = settings.vsync,
                detail = "Stops tearing. Adaptive only tears when a frame is late, instead of stuttering.",
                labelOf = ::vsyncLabel,
                edit = edit
            ) { s, value -> s.copy(vsync = value) }
        ),
        note = "A frame rate the core cannot hold shows as a lower measured rate, not as a failure; 30 is the honest floor."
    )
)

private fun widescreenLabel(wide: Widescreen): String = when (wide) {
    Widescreen.AUTO -> "Fill"
    Widescreen.WIDE_16_9 -> "16:9"
    Widescreen.WIDE_16_10 -> "16:10"
    Widescreen.WIDE_21_9 -> "21:9"
    Widescreen.WIDE_4_3 -> "4:3"
}

private fun aspectLabel(aspect: Aspect): String = when (aspect) {
    Aspect.KEEP -> "Keep"
    Aspect.STRETCH -> "Stretch"
    Aspect.INTEGER -> "Whole multiples"
}

private fun frameRateLabel(rate: Int): String = when (rate) {
    30 -> "30 fps (GameCube native)"
    120 -> "120 fps (optional)"
    else -> "$rate fps (default)"
}

private fun vsyncLabel(vsync: Vsync): String = when (vsync) {
    Vsync.OFF -> "Off"
    Vsync.ON -> "On"
    Vsync.ADAPTIVE -> "Adaptive"
}

@Composable
fun DisplaySettingsScreen(
    settings: GameSettings,
    edit: SettingsEdit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    status: String? = null,
    pageLabel: String? = null,
    onPageDelta: ((Int) -> Unit)? = null
) {
    SettingsPage(
        eyebrow = "Settings",
        title = "Display",
        description = "The panel, the picture's shape, and the frame rate.",
        sections = displaySections(settings, edit),
        onBack = onBack,
        modifier = modifier,
        status = status,
        pageLabel = pageLabel,
        onPageDelta = onPageDelta
    )
}
