/*
 * The controls tab: a fixed legend, not game data.
 *
 * Everything else on this panel is something the port wrote. This tab is the one exception, and it
 * is deliberate: the mapping from the GameCube pad to what Colosseum does with it does not change
 * between polls, and a player who has put the handheld down for a week needs it more than another
 * number. Because it is static it also works with the game stopped and with no disc inserted.
 *
 * The wording is the same mapping the Status tab's cheat sheet uses. Nothing here is inferred from
 * the running game, and Z saying "Not used" is a fact about Colosseum's field controls rather than
 * a gap to fill in later.
 */

package dev.stonedmodder.colosseum.ui.companion.live.tabs

/**
 * One button and what it does in the field.
 *
 * @property cap the button's own name, as printed on a GameCube pad.
 * @property meaning one short phrase; the diagram and the list both use it.
 */
data class CompanionControlLegend(
    val cap: String,
    val meaning: String
)

/**
 * The controls tab, ready to paint.
 *
 * @property headline one line, always present.
 * @property detail one sentence saying this is not live data, so nobody waits for it to update.
 * @property shoulders L, Z and R, in the order they sit across the top of the pad.
 * @property face X, Y, A and B, in the order the diagram places them.
 * @property start the Start button, which sits in the middle of the pad.
 * @property cStick the C-stick, the pad's second analogue stick.
 * @property legend every button, including the D-pad, in reading order for the list under the
 *   diagram.
 * @property footnote where the mapping comes from.
 */
data class CompanionControlsPlan(
    val headline: String,
    val detail: String,
    val shoulders: List<CompanionControlLegend>,
    val face: List<CompanionControlLegend>,
    val start: CompanionControlLegend,
    val cStick: CompanionControlLegend,
    val legend: List<CompanionControlLegend>,
    val footnote: String
)

/** The pad's mapping, in one place. Caps are the pad's names, not the Thor's. */
private val ColosseumPad: List<CompanionControlLegend> = listOf(
    CompanionControlLegend("A", "Talk, confirm, check"),
    CompanionControlLegend("B", "Cancel; hold to run"),
    CompanionControlLegend("X", "Menu"),
    CompanionControlLegend("Y", "Menu"),
    CompanionControlLegend("Start", "Menu"),
    CompanionControlLegend("D-pad", "Move, select"),
    CompanionControlLegend("C-stick", "Select command"),
    CompanionControlLegend("L", "Battle: change pick"),
    CompanionControlLegend("R", "Hold: move details"),
    CompanionControlLegend("Z", "Not used")
)

/**
 * Builds the controls tab.
 *
 * There are no parameters because there is nothing to read: the tab is the same before, during and
 * after a session, which is exactly why it is safe to show it while the game is stopped.
 */
fun planCompanionControls(): CompanionControlsPlan {
    fun legend(cap: String): CompanionControlLegend =
        ColosseumPad.first { it.cap == cap }

    return CompanionControlsPlan(
        headline = "Controls",
        detail = "The GameCube pad, button by button. This legend is fixed; none of it is read " +
            "from the game.",
        shoulders = listOf(legend("L"), legend("Z"), legend("R")),
        face = listOf(legend("X"), legend("Y"), legend("A"), legend("B")),
        start = legend("Start"),
        cStick = legend("C-stick"),
        legend = ColosseumPad,
        footnote = "Same mapping as the Status tab's cheat sheet. Colosseum does not use Z in " +
            "the field."
    )
}
