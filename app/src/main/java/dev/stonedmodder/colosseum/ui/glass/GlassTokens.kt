package dev.stonedmodder.colosseum.ui.glass

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The Fulldex launcher's measurements, carried over so this launcher reads as the same product.
 *
 * Every number here is the one `frontend/launcher.h` uses (`Spots()` and `DrawGlass()`), converted
 * from that file's `u`-scaled pixels to dp at a 1:1 reference. They are not invented: the rail is
 * 180u wide with 54u rows and a 6u gap, the first row starts 12u down, the tab strip sits at
 * x=204u / y=14u and is 46u tall, cards have a 16u corner with the cover inset 8u, and the three
 * text sizes are 19u (rail), 18u (tabs) and 17u/13u (card name and its tag).
 *
 * Keeping the numbers in one place is the point: when Fulldex moves a metric, this file moves with
 * it, and nothing else has to be hunted down.
 */
object GlassTokens {

    // --- Palette -----------------------------------------------------------------------------
    // Fulldex draws over a blurred copy of the chosen game's art. Orre has no per-game art to blur,
    // so the backdrop is the same near-black the glass settles on, and the cards sit on it with the
    // same contrast the frosted boxes have.

    /** Screen behind everything. */
    val Bg = Color(0xFF0B0B0C)

    /** The rail, a shade above the backdrop so its edge is visible without a border. */
    val Rail = Color(0xFF101013)

    /** Red accent: the focused outline, the active tab, the section marker. */
    val Accent = Color(0xFFE0242C)

    /** Primary text. */
    val Text = Color(0xFFFFFFFF)

    /** Secondary text: card tags, footers, hints. */
    val Hint = Color(0xFF8A8A90)

    /** A card at rest. */
    val Card = Color(0xFF16161A)

    /** A card with focus. */
    val CardFocused = Color(0xFF1E1E23)

    /** Hairlines and card edges. */
    val Outline = Color(0xFF2A2A2E)

    /** Something the player must fix before playing (missing core, unsupported disc). */
    val Warn = Color(0xFFF2A08A)

    /** Ready, or a save that exists. */
    val Good = Color(0xFF8FE3A2)

    /** A step the player still has to take, not an error: "copy to play". */
    val Step = Color(0xFFF2C46B)

    // --- Rail --------------------------------------------------------------------------------

    /** `s.sideW = 180 * u`. */
    val RailWidth = 180.dp

    /** `s.rowH = 54 * u`. */
    val RailRowHeight = 54.dp

    /** `s.rowGap = 6 * u`. */
    val RailRowGap = 6.dp

    /** `s.firstRow = 12 * u` — level with the tab pills. */
    val RailTopPad = 12.dp

    /** Rail labels are drawn at 19u bold. */
    val RailLabel = 19.sp

    /** `GT(..., rx + 52 * u, ...)`: where a rail label starts, past its icon. */
    val RailLabelInset = 52.dp

    /** The rail's icon square. */
    val RailIcon = 24.dp

    // --- Tabs --------------------------------------------------------------------------------

    /** `s.tabsX = 204 * u`. */
    val TabsX = 204.dp

    /** `s.tabsY = 14 * u`. */
    val TabsY = 14.dp

    /** `s.tabsH = 46 * u`. */
    val TabsHeight = 46.dp

    /** `s.tabFont = 18`. */
    val TabLabel = 18.sp

    // --- Cards -------------------------------------------------------------------------------

    /** `Menu::FrostBox(..., 16 * u, ...)`. */
    val CardCorner = 16.dp

    /** `ix = x + 8 * u`, `iy = y + 8 * u`. */
    val CoverInset = 8.dp

    /**
     * The cover square inside a card.
     *
     * Fulldex draws a 250u cover into a 720-tall canvas, but its library has a whole screen to
     * itself. Orre's grid shares the content area with the Continue banner and the top bar, so the
     * cover is sized to leave the name, the status and the action line all above the fold: a tile
     * whose "Play" is cut off by the screen edge is worse than a smaller picture.
     */
    val CoverSize = 96.dp

    /** Card name, `17 * u` bold — `16.sp` here so two lines of a long title still fit. */
    val CardName = 16.sp

    /** Card tag, `13 * u` bold. */
    val CardTag = 13.sp

    /** The focused card's outline, `1.5 * u`. */
    val CardOutlineFocused = 2.dp

    /** A card at rest, `1.0`. */
    val CardOutline = 1.dp

    // --- Page --------------------------------------------------------------------------------

    /** Content inset on the right of the rail. */
    val ContentGap = 20.dp

    /** Body text on the ROMs and settings pages. */
    val Body = 15.sp

    /** Small print. */
    val Small = 13.sp

    /** Footer hint text. */
    val FooterHint = 15.sp
}
