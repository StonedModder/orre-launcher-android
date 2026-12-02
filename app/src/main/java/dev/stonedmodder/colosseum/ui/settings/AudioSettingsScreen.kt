/*
 * Settings → Sound: four volumes, the same keys the game's own Settings screen writes.
 *
 * Wording from `orre-launcher/src/index.html:631-641`. The desktop's page also has "Mute the Shadow
 * Pokémon Lab alarm" and "Own volume for Pokémon cries"; the first is a gameplay flag that belongs
 * with Gameplay, the second is the switch that gives the fourth slider its own level, so the slider
 * is here and says what it is.
 */

package dev.stonedmodder.colosseum.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.stonedmodder.colosseum.core.settings.GameSettings

fun audioSections(settings: GameSettings, edit: SettingsEdit): List<SettingsSection> = listOf(
    SettingsSection(
        title = "Volume",
        rows = listOf(
            sliderRow(
                key = "volumeMaster",
                label = "Master volume",
                value = settings.volumeMaster,
                range = 0..100,
                step = 5,
                detail = "Everything the game plays.",
                edit = edit,
                format = ::volumeLabel
            ) { s, value -> s.copy(volumeMaster = value) },
            sliderRow(
                key = "volumeMusic",
                label = "Music",
                value = settings.volumeMusic,
                range = 0..100,
                step = 5,
                detail = "The game's music.",
                edit = edit,
                format = ::volumeLabel
            ) { s, value -> s.copy(volumeMusic = value) },
            sliderRow(
                key = "volumeEffects",
                label = "Sound effects",
                value = settings.volumeEffects,
                range = 0..100,
                step = 5,
                detail = "Moves, menu blips, footsteps and the sounds around you.",
                edit = edit,
                format = ::volumeLabel
            ) { s, value -> s.copy(volumeEffects = value) },
            sliderRow(
                key = "volumeCries",
                label = "Pokémon cries",
                value = settings.volumeCries,
                range = 0..100,
                step = 5,
                detail = "Voices. Used when they have a volume of their own; otherwise they follow the music in XD and the effects in Colosseum.",
                edit = edit,
                enabled = settings.cryVolumeOwn,
                format = ::volumeLabel
            ) { s, value -> s.copy(volumeCries = value) },
            toggleRow(
                key = "cryVolumeOwn",
                label = "Own volume for Pokémon cries",
                checked = settings.cryVolumeOwn,
                detail = "Turn on to give cries the slider above, so you can turn the music off and keep them.",
                edit = edit
            ) { s, on -> s.copy(cryVolumeOwn = on) }
        ),
        note = "Master, Music and Sound effects are also under Settings in the game's own menu (START in the field), and a change there is read back here."
    )
)

private fun volumeLabel(value: Int): String = "$value%"

@Composable
fun AudioSettingsScreen(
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
        title = "Sound",
        description = "Everything the game plays, and at what level.",
        sections = audioSections(settings, edit),
        onBack = onBack,
        modifier = modifier,
        status = status,
        pageLabel = pageLabel,
        onPageDelta = onPageDelta
    )
}
