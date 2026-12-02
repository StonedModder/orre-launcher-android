package dev.stonedmodder.colosseum.ui.nav

import dev.stonedmodder.colosseum.core.WideScreenMode

/**
 * The frame decision for the whole shell: rail or bottom bar, and whether Play gets two columns.
 *
 * Pure arithmetic, no Android types, so it can be asserted on the JVM — and one function, so the
 * rail, the bottom bar and Play's column count can never disagree about how wide the window is.
 *
 * ### Why the two-column test is not "840 dp"
 *
 * Material's breakpoints are about the *window*, but two columns need *content*. With a rail the
 * window loses [RAIL_WIDTH_DP] before any card is drawn, and the two columns have to fit inside
 * what is left:
 *
 * ```
 * 2 columns x 320 dp  +  24 dp gap  +  2 x 20 dp gutter  =  704 dp of content
 * ```
 *
 * The AYN Thor's top panel is 1920x1080 at 369 dpi — `1920 / 369 * 160 = 832.5 dp`. That is under
 * Material's 840 dp "expanded" line, so a `>= 840` rule gives a 832.5 dp handheld a rail and a
 * *single* column while leaving ~60 % of the pane empty on either side of it. Subtracting the rail
 * leaves 752.5 dp, which is 48.5 dp more than two columns actually need: the two-column Play fits
 * on this device and the rule below says so.
 *
 * A narrower window still gets the rail at 600 dp (Material's medium breakpoint) and one column,
 * which is the honest answer there — two 300 dp columns of prose read worse than one 560 dp one.
 */
data class ShellLayoutSpec(
    /** Navigation rail on the leading edge; false means the bottom bar. */
    val rail: Boolean,
    /** Play draws two columns of cards. */
    val twoPanePlay: Boolean,
    /** Landscape phone: tighten vertical rhythm but keep the rail. */
    val dense: Boolean,
    /** What is left for content once the rail has taken its share. */
    val contentWidthDp: Int
)

object ShellLayout {

    /** Material's medium breakpoint: rail from here up, bottom bar below. */
    const val RAIL_MIN_WIDTH_DP = 600

    /** `Dimens.railWidth` is 96 dp of paint; 80 dp is what `NavigationRail` reserves. */
    const val RAIL_WIDTH_DP = 80

    /** 2 x 320 dp columns + 24 dp gap + 2 x 20 dp gutter — see the class comment. */
    const val TWO_PANE_MIN_CONTENT_DP = 704

    /**
     * Resolve the frame.
     *
     * [mode] is the player's own override ([WideScreenMode]): WIDE forces the rail and two columns
     * at any width, NARROW forces the single-pane frame, and AUTO reads the live window — which is
     * what the F11/Menu/R1 hotkey and the companion's layout button already write to.
     *
     * A live second screen suppresses the two-column Play but **not** the rail: the panel on the
     * bottom display is the second surface, so splitting this window in two would say everything
     * twice — but hiding the rail as well would take the navigation away from the screen the player
     * is actually touching. (This is the one place the shell deliberately departs from
     * `WideScreen.resolve`, which drops to COMPACT — bottom bar — in that case.)
     */
    fun resolve(
        mode: WideScreenMode,
        widthDp: Int,
        heightDp: Int,
        hasSecondScreen: Boolean = false
    ): ShellLayoutSpec {
        val rail = when (mode) {
            WideScreenMode.WIDE -> true
            WideScreenMode.NARROW -> false
            WideScreenMode.AUTO -> widthDp >= RAIL_MIN_WIDTH_DP
        }
        val contentWidth = (if (rail) widthDp - RAIL_WIDTH_DP else widthDp).coerceAtLeast(0)
        val twoPane = when {
            hasSecondScreen -> false
            mode == WideScreenMode.WIDE -> true
            mode == WideScreenMode.NARROW -> false
            else -> rail && contentWidth >= TWO_PANE_MIN_CONTENT_DP
        }
        return ShellLayoutSpec(
            rail = rail,
            twoPanePlay = twoPane,
            dense = heightDp < 480,
            contentWidthDp = contentWidth
        )
    }
}
