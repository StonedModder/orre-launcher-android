/*
 * Settings → Gameplay, the part that changes how the game itself behaves before a battle.
 *
 * Wording is the desktop's (`orre-launcher/src/index.html:485-497`), shortened to what fits a row at
 * arm's length; the keys are `GameSettings`' own, so each row's write is a one-line `copy`.
 */

package dev.stonedmodder.colosseum.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.stonedmodder.colosseum.core.settings.FastForwardMode
import dev.stonedmodder.colosseum.core.settings.GameSettings
import dev.stonedmodder.colosseum.core.settings.HdText
import dev.stonedmodder.colosseum.core.settings.TextSpeed

/** The rows, as data, so a JVM test can assert what each one writes. */
fun gameplaySections(settings: GameSettings, edit: SettingsEdit): List<SettingsSection> = listOf(
    SettingsSection(
        title = "Game",
        rows = listOf(
            toggleRow(
                key = "skipMovies",
                label = "Skip movies",
                checked = settings.skipMovies,
                detail = "Straight past the logos and the game's movies. A still skips one while it plays.",
                edit = edit
            ) { s, on -> s.copy(skipMovies = on) },
            choiceRow(
                key = "textSpeed",
                label = "Text speed",
                options = TextSpeed.entries,
                current = settings.textSpeed,
                detail = "How fast messages print. Fast is three times the original; Instant shows a page at once. A message still waits for your button.",
                labelOf = ::textSpeedLabel,
                edit = edit
            ) { s, value -> s.copy(textSpeed = value) },
            choiceRow(
                key = "hdText",
                label = "Text rendering",
                options = HdText.entries,
                current = settings.hdText,
                detail = "HD draws the game's fonts sharp from the Inter typeface. Upscaled keeps their original look, enlarged.",
                labelOf = ::hdTextLabel,
                edit = edit
            ) { s, value -> s.copy(hdText = value) }
        ),
        note = "Battle messages already show at once in both games, so battles play as before."
    ),
    SettingsSection(
        title = "Fast-forward",
        rows = listOf(
            choiceRow(
                key = "fastForward",
                label = "Fast-forward button",
                options = FastForwardMode.entries,
                current = settings.fastForward,
                detail = "Hold runs the game faster while you hold L + R; Press to turn on and off runs it faster from one press until the next.",
                labelOf = ::fastForwardLabel,
                edit = edit
            ) { s, value -> s.copy(fastForward = value) },
            choiceRow(
                key = "fastForwardSpeed",
                label = "Fast-forward speed",
                options = GameSettings.FAST_FORWARD_SPEEDS,
                current = settings.fastForwardSpeed,
                detail = "How many times faster the game runs while fast-forwarding. A slower device may not reach the faster speeds.",
                labelOf = ::fastForwardSpeedLabel,
                edit = edit
            ) { s, value -> s.copy(fastForwardSpeed = value) },
            toggleRow(
                key = "fastForwardSounds",
                label = "Speed up sound effects",
                checked = settings.fastForwardSounds,
                detail = "Effects and cries play faster and higher while fast-forwarding, so they end with the move they go with. Music plays as it does.",
                edit = edit
            ) { s, on -> s.copy(fastForwardSounds = on) }
        )
    )
)

private fun textSpeedLabel(speed: TextSpeed): String = when (speed) {
    TextSpeed.NORMAL -> "Normal (original)"
    TextSpeed.FAST -> "Fast"
    TextSpeed.INSTANT -> "Instant"
}

private fun fastForwardLabel(mode: FastForwardMode): String = when (mode) {
    FastForwardMode.HOLD -> "Hold"
    FastForwardMode.TOGGLE -> "Press to turn on and off"
}

private fun fastForwardSpeedLabel(speed: Int): String = "${speed}×"

private fun hdTextLabel(text: HdText): String = when (text) {
    HdText.ON -> "HD"
    HdText.UPSCALED -> "Upscaled"
    HdText.OFF -> "As on the disc"
}

@Composable
fun GameplaySettingsScreen(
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
        title = "Gameplay",
        description = "How the game plays before a battle starts. Changes save as you make them.",
        sections = gameplaySections(settings, edit),
        onBack = onBack,
        modifier = modifier,
        status = status,
        pageLabel = pageLabel,
        onPageDelta = onPageDelta
    )
}
