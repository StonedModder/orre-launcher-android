/*
 * The companion panel's Colosseum-native look, as data.
 *
 * The panel has to sit on the Thor's second screen during a GameCube session, so it takes its cues
 * from the game's own menus rather than from Material: a dark slate plate, warm gold and amber
 * accents, thin bright rules, cut corners. None of that is expressible in a `ColorScheme` without
 * turning the rest of the launcher gold too, so the chrome carries its own small palette next to the
 * theme instead of replacing it.
 *
 * Everything in this file is plain Kotlin — colours as ARGB `Int`, sizes as `Float` sp/dp, motion as
 * milliseconds and progress fractions. That is deliberate: the choices worth arguing about (which
 * accent a state gets, how big the header is at 480 dp, which tab is selected, whether animations
 * are on) can then be unit-tested without a Compose runtime, and the composables in
 * `ui/companion/chrome` are left with nothing but drawing.
 */

package dev.stonedmodder.colosseum.ui.theme

import dev.stonedmodder.colosseum.art.ArtColours

/**
 * The four or five tones the chrome can be tinted with.
 *
 * [GOLD] is the resting accent — rules, corner ornaments, selected tabs. The rest are reserved for
 * state, one meaning each, so a colour on this panel always says something:
 *
 *  - [AMBER] a game is running,
 *  - [VERDANT] the disc/launch is ready,
 *  - [SLATE] idle, nothing to report,
 *  - [CRIMSON] something needs attention.
 */
enum class CompanionAccent { GOLD, AMBER, VERDANT, SLATE, CRIMSON }

/**
 * The chrome's colours, as opaque ARGB.
 *
 * Two palettes exist because the panel is also used inside the launcher's light theme. The light
 * variant is parchment-and-ink rather than a washed-out version of the dark one: the game's menus
 * have no light mode to copy, so the closest honest reading is "aged paper with the same gold".
 */
data class ChromeColors(
    /** The panel's furthest-back surface, behind everything. */
    val canvas: Int,
    /** A framed panel's face. */
    val plate: Int,
    /** The lit edge of a plate — the top of the bevel. */
    val plateRaised: Int,
    /** A recessed area, e.g. a stat's track or the tab bar's trough. */
    val plateSunken: Int,
    /** The bevel/edge colour that separates two plates. */
    val bevel: Int,
    /** Resting gold: rules, ornaments, labels' tint. */
    val gold: Int,
    /** The highlight gold: selected text, the brightest rule. */
    val goldBright: Int,
    /** A dimmed gold for secondary rules and disabled frames. */
    val goldDim: Int,
    /** State: a game is running. */
    val amber: Int,
    /** State: something needs attention. */
    val crimson: Int,
    /** State: ready. */
    val verdant: Int,
    /** Body text on [plate]. */
    val text: Int,
    /** Secondary text, labels, captions. */
    val textDim: Int,
    /** Text/ink on a gold-filled surface. */
    val ink: Int
) {
    /** The colour a given state tone paints with. [SLATE] is "no signal", so it uses dim text. */
    fun accent(accent: CompanionAccent): Int = when (accent) {
        CompanionAccent.GOLD -> gold
        CompanionAccent.AMBER -> amber
        CompanionAccent.VERDANT -> verdant
        CompanionAccent.CRIMSON -> crimson
        CompanionAccent.SLATE -> textDim
    }

    /** The brightest version of [accent], for text that sits on a dark plate. */
    fun accentText(accent: CompanionAccent): Int = when (accent) {
        CompanionAccent.GOLD -> goldBright
        CompanionAccent.AMBER -> amber
        CompanionAccent.VERDANT -> verdant
        CompanionAccent.CRIMSON -> crimson
        CompanionAccent.SLATE -> textDim
    }

    /**
     * Ink that stays legible on a [accent]-filled chip.
     *
     * Uses Rec. 709 luma rather than a fixed dark ink, because amber and verdant differ by more than
     * a stop and one hard-coded ink would fail on one of them.
     */
    fun inkOn(accent: CompanionAccent): Int {
        val fill = this.accent(accent)
        return if (ArtColours.luma(fill) > 0.55) ink else text
    }
}

/** The chrome palette, one entry per theme. */
object CompanionChrome {

    private val Dark = ChromeColors(
        canvas = 0xFF0B0C11.toInt(),
        plate = 0xFF14161D.toInt(),
        plateRaised = 0xFF1E222C.toInt(),
        plateSunken = 0xFF0E1015.toInt(),
        bevel = 0xFF2E3340.toInt(),
        gold = 0xFFD9B36A.toInt(),
        goldBright = 0xFFF6E1B2.toInt(),
        goldDim = 0xFF8A6F3F.toInt(),
        amber = 0xFFF0A03C.toInt(),
        crimson = 0xFFE06A5E.toInt(),
        verdant = 0xFF74C7A0.toInt(),
        text = 0xFFF2E9D8.toInt(),
        textDim = 0xFFB7AC96.toInt(),
        ink = 0xFF0A0B0F.toInt()
    )

    private val Light = ChromeColors(
        canvas = 0xFFEDE6D6.toInt(),
        plate = 0xFFF6F0E2.toInt(),
        plateRaised = 0xFFFDF8EC.toInt(),
        plateSunken = 0xFFE4DCC9.toInt(),
        bevel = 0xFFC9BC9F.toInt(),
        gold = 0xFF8A6A2A.toInt(),
        goldBright = 0xFF5E4413.toInt(),
        goldDim = 0xFFA98A4E.toInt(),
        amber = 0xFFA85E12.toInt(),
        crimson = 0xFFA93B32.toInt(),
        verdant = 0xFF2F7A5B.toInt(),
        text = 0xFF241E14.toInt(),
        textDim = 0xFF5E5340.toInt(),
        ink = 0xFFFFF8E8.toInt()
    )

    fun palette(dark: Boolean): ChromeColors = if (dark) Dark else Light

    /** Every accent, in the order a legend or preview should list them. */
    val accents: List<CompanionAccent> = CompanionAccent.entries
}

/**
 * One type ramp for the panel, in sp.
 *
 * The second screen is 538×468 dp on the Thor and gets read at arm's length while the player's eyes
 * are mostly on the game, so the header and the stats are sized up and the body text is left alone.
 * [CompanionTypeScale.display] is the only serif face; everything structural is sans, everything
 * numeric is tabular, so HP and levels line up in columns without a custom font file.
 */
data class CompanionTypeScale(
    /** Header band title. */
    val display: Float,
    /** Card and section titles. */
    val title: Float,
    /** The line under a title: game id, revision, format. */
    val subtitle: Float,
    /** A stat's number, e.g. an HP value. */
    val stat: Float,
    /** The same number when it is long enough to need the smaller cut. */
    val statSmall: Float,
    /** Uppercase field labels. */
    val label: Float,
    /** Running text. */
    val body: Float,
    /** Tab bar labels. */
    val tab: Float
)

/** Width breakpoints, in dp, where the ramp steps down. */
object CompanionTypeBreakpoints {
    const val FULL_WIDTH = 520f
    const val MID_WIDTH = 400f

    /** The width the ramp was tuned against: the Thor's companion panel. */
    const val PANEL_WIDTH = 538f
}

private val FullType = CompanionTypeScale(
    display = 27f,
    title = 20f,
    subtitle = 12f,
    stat = 22f,
    statSmall = 15f,
    label = 11f,
    body = 14f,
    tab = 13f
)

private val MidType = CompanionTypeScale(
    display = 24f,
    title = 18f,
    subtitle = 11.5f,
    stat = 20f,
    statSmall = 14f,
    label = 10.5f,
    body = 13.5f,
    tab = 12.5f
)

private val TightType = CompanionTypeScale(
    display = 21f,
    title = 16.5f,
    subtitle = 11f,
    stat = 18f,
    statSmall = 13f,
    label = 10f,
    body = 12.5f,
    tab = 11.5f
)

/**
 * The ramp for a panel [widthDp] wide.
 *
 * A stepped ramp rather than a continuous one: text that grows a fraction of a point as a window is
 * dragged never lands on a size anyone chose, and line heights stop being round. Three tiers cover
 * every surface this panel is drawn on — 538 dp Thor, 480×800 landscape, narrow wide-layout pane.
 */
fun typeScaleFor(widthDp: Float): CompanionTypeScale = when {
    widthDp.isNaN() || widthDp >= CompanionTypeBreakpoints.FULL_WIDTH -> FullType
    widthDp >= CompanionTypeBreakpoints.MID_WIDTH -> MidType
    else -> TightType
}

/**
 * The size a stat's number is drawn at.
 *
 * Six characters is where `Monospace` at [CompanionTypeScale.stat] stops fitting a two-digit stat
 * block beside its label; long values ("1200/1200") take the small cut instead of clipping.
 */
fun statSizeFor(scale: CompanionTypeScale, value: String): Float =
    if (value.length >= 6) scale.statSmall else scale.stat

// --- Selection -----------------------------------------------------------------------------------

/**
 * Index of [tabName] in [tabs]; 0 when it is absent or there are no tabs.
 *
 * A saved tab *name* is what the panel stores, because an index points at different tabs before and
 * during a session. This is the one place that name becomes an index again, and it always yields a
 * drawable selection rather than -1.
 */
fun selectedTabIndex(tabName: String?, tabs: List<String>): Int {
    if (tabs.isEmpty()) return 0
    val found = tabName?.let(tabs::indexOf) ?: -1
    return if (found >= 0) found else 0
}

/** [current] moved by [step] tabs, wrapping; 0 for an empty bar. */
fun tabIndexAfter(current: Int, count: Int, step: Int): Int {
    if (count <= 0) return 0
    val from = current.coerceIn(0, count - 1)
    return ((from + step) % count + count) % count
}

/**
 * True when [count] tabs still read at [widthDp].
 *
 * Below ~72 dp per tab an uppercase label starts clipping its own letterspacing, and the caller
 * should drop to the tight ramp or fewer tabs instead of letting the bar squeeze.
 */
fun tabLabelsFit(widthDp: Float, count: Int): Boolean =
    count > 0 && widthDp / count >= 72f

// --- Motion --------------------------------------------------------------------------------------

/**
 * The system animator duration scale, clamped to something a composable can compute with.
 *
 * Android reports 0 when the player has turned animations off, 1 normally, and up to ~2 for slow
 * debug settings; larger or negative values are nonsense and are treated as 1.
 */
fun motionScale(raw: Float): Float =
    if (raw.isNaN() || raw < 0f) 1f else raw.coerceAtMost(2f)

/** True when one-shot and looping animations should run at all. */
fun motionEnabled(scale: Float): Boolean = motionScale(scale) > 0.01f

/** How long the panel's one-shot entrance shimmer takes, before the platform scales it. */
const val SHIMMER_MILLIS: Int = 900

/** One full sweep of the banner parallax, before the platform scales it. Slow on purpose. */
const val PARALLAX_MILLIS: Int = 32_000

/** The shimmer's horizontal progress (0 off-screen left, 1 off-screen right) at [elapsedMillis]. */
fun shimmerProgress(elapsedMillis: Int, durationMillis: Int = SHIMMER_MILLIS): Float {
    if (durationMillis <= 0) return 1f
    return (elapsedMillis.toFloat() / durationMillis).coerceIn(0f, 1f)
}

/**
 * Parallax offset as a fraction of its travel, -1..1, from a 0..1 repeating progress.
 *
 * A triangle wave rather than a sawtooth: the banner drifts one way and back so the loop has no
 * jump, which is the whole point of a background that should barely be noticed.
 */
fun parallaxOffset(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    return p * 2f - 1f
}

// --- Stats ---------------------------------------------------------------------------------------

/**
 * Fill fraction for a current/max stat, or null when there is nothing honest to draw.
 *
 * Null covers "no maximum known" and "maximum is zero"; both mean a bar would be a guess. The result
 * is clamped because a save can hold an HP value above its own maximum and a bar wider than its
 * track is a rendering bug, not information.
 */
fun statFraction(current: Int?, max: Int?): Float? {
    if (current == null || max == null || max <= 0) return null
    return (current.toFloat() / max.toFloat()).coerceIn(0f, 1f)
}
