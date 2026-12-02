package dev.stonedmodder.colosseum.ui.main

import dev.stonedmodder.colosseum.core.WideScreenMode
import dev.stonedmodder.colosseum.ui.main.components.WidthClass
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The shape the native port draws, in the port's own vocabulary.
 *
 * The port reads one string — `COLO_WIDESCREEN`, and now the `aspect` key of
 * `files/game-settings.json`, which is the same parser (`host/gx_glue.cpp:38-45`): `W:H` via
 * `sscanf("%f:%f")`, or `auto` for "as wide as the window". [value] is that string, character for
 * character, because it crosses a file boundary into C and a second spelling there would be a
 * second convention (`docs/android-port/03-widescreen.md` A.8).
 *
 * [label] is what the player sees. The two are different on purpose: "Fill" is not a ratio, and
 * `auto` is not a word the settings screen should show.
 *
 * The bottom panel of the Thor (1240x1080, 1.148:1) has no member here and must not get one: the
 * renderer clamps every request below 4:3 (`gx_render.cpp:4260`, `efbWidthFor` at `:1336`,
 * `followWindowShape` at `gx_platform.cpp:1604`, and `widened()` in `host/widescreen.c:38`). It is
 * served by [PicturePreset.FILL] collapsing to 4:3 plus a compositor crop — see [WideScreen.plan].
 */
enum class PicturePreset(
    /** What the settings screen says. */
    val label: String,
    /** The exact `COLO_WIDESCREEN` / `game-settings.json` `aspect` value. */
    val value: String
) {
    RATIO_4_3("4:3", "4:3"),
    RATIO_16_9("16:9", "16:9"),
    RATIO_21_9("21:9", "21:9"),

    /** `auto`: the renderer follows the window's shape (`GXPC_SetWidescreenAuto`). */
    FILL("Fill", "auto");

    /** True when the picture's width is not a constant but whatever the surface is. */
    val followsWindow: Boolean get() = this == FILL

    /**
     * The renderer's unit for the three fixed presets: width over the GameCube's 4:3 frame, in
     * thousandths (`1.0` = 4:3, `16:9` = 4/3, `21:9` = 7/4). Null for [FILL], whose value depends
     * on the window; [WideScreen.permille] computes that one.
     */
    val permille: Int?
        get() = when (this) {
            RATIO_4_3 -> 1000
            RATIO_16_9 -> 1333
            RATIO_21_9 -> 1750
            FILL -> null
        }
}

/**
 * What is actually written to `files/game-settings.json`, and what the compositor still has to do.
 *
 * [requested] and [value] differ in exactly one case, and it is the bottom panel: Fill asked for a
 * window-following picture on a 1.148:1 surface, which the renderer cannot express, so the core is
 * given 4:3 and the surface is cover-cropped instead. [collapsedToFourThree] says so, and
 * [cropFraction] is the share of the 4:3 picture's width the crop removes (`0.1389` on the Thor's
 * bottom panel: 1440 px of 4:3 at 1080 tall, cropped to 1240, keeps 86.11 %).
 */
data class PicturePlan(
    val requested: PicturePreset,
    val value: String,
    val collapsedToFourThree: Boolean = false,
    val cropFraction: Float = 0f
)

/**
 * The one place that decides which frame the launcher draws, and which shape the game's picture has.
 *
 * The shell used to read the width class straight from the window configuration, which made the
 * layout a fact about the device rather than a choice the player could make: on a 1240 dp handheld
 * held sideways there was no way to ask for the single-pane frame, and on a narrow window there was
 * no way to get the rail. [WideScreenMode] in settings is that choice, and this object turns it into
 * the width class the existing layout branches already understand — no second copy of the layout.
 *
 * Everything here is pure and free of Android types on purpose: it is the part of the feature that
 * can be tested on the JVM, and the hotkey, the chip and the companion button all go through the
 * same functions so they can never disagree about what "toggle" means.
 */
object WideScreen {

    // ---------------------------------------------------------------- the launcher's frame

    /**
     * The narrowest window that gets the navigation rail (the MEDIUM floor).
     *
     * Unchanged from `WidthClass.of`: 600 dp is the Material3 compact/medium boundary and the Thor's
     * bottom panel (537.6 dp) is correctly below it.
     */
    const val RAIL_MIN_WIDTH_DP = 600

    /**
     * The narrowest window that gets the two-column Play layout (the EXPANDED floor).
     *
     * **800 dp, not the 840 dp of `WidthClass.of`.** 1920 px at 369 dpi is 832.5 dp, so the Thor's
     * own top panel — a 16:9 screen, the shape the two-column Play was designed for — sat 7.5 dp
     * under an 840 dp line and never got it (`docs/android-port/03-widescreen.md` B.2 gap 1). 800 dp
     * is the lowest value that admits a 1920x1080 window at any density ≥ 346 dpi, i.e. every 1080p
     * panel including this one, while still keeping a 1280 dp tablet and a 1024 dp landscape tablet
     * above it and every 600–799 dp window below it. The new `ui/nav/ShellLayout` reaches the same
     * verdict by a different route (rail 80 dp off 832.5 dp leaves 752.5 dp for content, over its
     * 704 dp two-column need); this floor is the one the old `WidthClass` path needs.
     *
     * [WidthClass.of] keeps its own 840 dp, so anything that bypasses [resolve] still gets the old
     * answer; [widthClassFor] is the mapping this app uses, and [resolve] is the only path the shell
     * and the Pokédex take.
     */
    const val EXPANDED_MIN_WIDTH_DP = 800

    /**
     * The width class for a window [widthDp] wide, with the corrected EXPANDED floor.
     *
     * Same buckets as [WidthClass.of] otherwise, so a forced frame stays byte-for-byte the frame a
     * real device of that class gets.
     */
    fun widthClassFor(widthDp: Int): WidthClass = when {
        widthDp >= EXPANDED_MIN_WIDTH_DP -> WidthClass.EXPANDED
        widthDp >= RAIL_MIN_WIDTH_DP -> WidthClass.MEDIUM
        else -> WidthClass.COMPACT
    }

    /**
     * [px] pixels at [densityDpi] in dp, unrounded.
     *
     * `Configuration.screenWidthDp` is this value truncated (1920 px at 369 dpi is 832.5, reported
     * as 832); the fraction is kept here because it is what makes the 7.5 dp shortfall visible in a
     * test instead of looking like a rounding accident.
     */
    fun dpFor(px: Int, densityDpi: Int): Double =
        if (densityDpi <= 0) 0.0 else px * 160.0 / densityDpi

    /**
     * The width class to lay out with.
     *
     * [WideScreenMode.WIDE] maps to [WidthClass.EXPANDED] and [WideScreenMode.NARROW] to
     * [WidthClass.COMPACT] exactly, rather than to bespoke "forced" branches, so the forced frames
     * are byte-for-byte the ones a real 1280 dp tablet and a real 400 dp phone already get.
     * [WidthClass.MEDIUM] is deliberately unreachable from a forced mode: it shares the rail with
     * EXPANDED but not the two-column Play, which is a difference nobody asked to force.
     *
     * AUTO measures with [widthClassFor], not `WidthClass.of`, so a 1920x1080 16:9 panel (832 dp)
     * reaches EXPANDED — see [EXPANDED_MIN_WIDTH_DP].
     */
    fun resolve(
        mode: WideScreenMode,
        screenWidthDp: Int,
        hasSecondScreen: Boolean = false
    ): WidthClass = when (mode) {
        // With a companion panel on a real second display, AUTO draws the single-pane frame: the
        // panel is the second surface, and a two-pane window beside it would say everything twice.
        // This is the research's D2 rule, and it is why a Thor no longer looks like a tablet.
        // WIDE still forces the two-column frame beside a live panel; that is what the chip is for.
        WideScreenMode.AUTO ->
            if (hasSecondScreen) WidthClass.COMPACT else widthClassFor(screenWidthDp)
        WideScreenMode.WIDE -> WidthClass.EXPANDED
        WideScreenMode.NARROW -> WidthClass.COMPACT
    }

    /**
     * The opposite frame to what is on screen now.
     *
     * AUTO is resolved against the live width first, so the first flip from AUTO always produces a
     * visible change: on a wide window it goes to NARROW, on a narrow one to WIDE. Flipping WIDE or
     * NARROW lands on the other force rather than back on AUTO, because a hotkey that sometimes
     * changes nothing (AUTO on a wide window already looks like WIDE) reads as broken.
     */
    fun toggled(
        mode: WideScreenMode,
        screenWidthDp: Int,
        hasSecondScreen: Boolean = false
    ): WideScreenMode = when (mode) {
        WideScreenMode.WIDE -> WideScreenMode.NARROW
        WideScreenMode.NARROW -> WideScreenMode.WIDE
        WideScreenMode.AUTO ->
            if (resolve(WideScreenMode.AUTO, screenWidthDp, hasSecondScreen).hasRail) {
                WideScreenMode.NARROW
            } else {
                WideScreenMode.WIDE
            }
    }

    /**
     * The next mode when the player taps the mode chip: a three-step cycle, which is the only
     * control that can get back to AUTO after a hotkey has pinned a forced frame.
     */
    fun next(mode: WideScreenMode): WideScreenMode = when (mode) {
        WideScreenMode.AUTO -> WideScreenMode.WIDE
        WideScreenMode.WIDE -> WideScreenMode.NARROW
        WideScreenMode.NARROW -> WideScreenMode.AUTO
    }

    /** Four letters or fewer for the top-bar chip: the frame the player is actually looking at. */
    fun chipLabel(mode: WideScreenMode): String = when (mode) {
        WideScreenMode.AUTO -> "AUTO"
        WideScreenMode.WIDE -> "WIDE"
        WideScreenMode.NARROW -> "SINGLE"
    }

    /** Player-facing name for the log line and the companion button. */
    fun describe(mode: WideScreenMode): String = when (mode) {
        WideScreenMode.AUTO -> "Automatic layout"
        WideScreenMode.WIDE -> "Wide layout"
        WideScreenMode.NARROW -> "Single pane"
    }

    // ---------------------------------------------------------------- the game's picture
    //
    // The same toggle also decides the picture the native port draws, not only the launcher's
    // frame: on a 4:3 game in a 16:9 window, a "wide layout" that left the game letterboxed would
    // be a lie. The renderer's own unit is the width over the GameCube's 4:3 frame (1.0 = 4:3,
    // 16:9 = 4/3, 21:9 = 7/4), which is the number `GXPC_SetWidescreen` and `COLO_WIDESCREEN`
    // already use, so nothing here needs a second convention.

    /** 16:9 over 4:3: the game's picture in [WideScreenMode.WIDE]. */
    const val WIDE_OVER_43 = 4f / 3f

    private const val FOUR_THIRDS = 4f / 3f
    private const val SIXTEEN_NINTHS = 16f / 9f

    /** The 1 % dead band `host/widescreen.c:38` uses before it calls a picture "widened". */
    private const val ASPECT_TOLERANCE = 0.01f

    /**
     * The preset a [mode] asks for, on a panel [panelWidthPx] x [panelHeightPx].
     *
     * [WideScreenMode.NARROW] is the game's own 4:3, which is what a single-pane frame is asking
     * for; [WideScreenMode.WIDE] is 16:9, the shape the port names in `COLO_WIDESCREEN=16:9` and
     * the widest shape a plain HDMI screen offers.
     *
     * [WideScreenMode.AUTO] is normally [PicturePreset.FILL] — "as wide as the window", the port's
     * own `auto` — but on a panel that is already 16:9 it names [PicturePreset.RATIO_16_9] instead.
     * The picture is identical (`auto` resolves to the surface's shape, which is 16:9), and the
     * difference is that a fixed value cannot drift if the surface is ever resized or letterboxed
     * by the window manager: the Thor's top panel is 1920x1080, exactly 16:9, so **16:9 is the
     * default the app writes for it** — not `auto`, and never 4:3.
     */
    fun resolvePreset(mode: WideScreenMode, panelWidthPx: Int, panelHeightPx: Int): PicturePreset =
        when (mode) {
            WideScreenMode.NARROW -> PicturePreset.RATIO_4_3
            WideScreenMode.WIDE -> PicturePreset.RATIO_16_9
            WideScreenMode.AUTO ->
                if (isAspect(panelWidthPx, panelHeightPx, SIXTEEN_NINTHS)) {
                    PicturePreset.RATIO_16_9
                } else {
                    PicturePreset.FILL
                }
        }

    /**
     * The preset written when the player has not chosen one — AUTO, measured against the panel.
     *
     * On the Thor's top panel (1920x1080 = 832x468 dp) this is [PicturePreset.RATIO_16_9]. On its
     * bottom panel (1240x1080 = 538x468 dp) it is [PicturePreset.FILL], which [plan] then collapses
     * to 4:3 plus a crop, because 1.148:1 is not expressible.
     */
    fun defaultPreset(panelWidthPx: Int, panelHeightPx: Int): PicturePreset =
        resolvePreset(WideScreenMode.AUTO, panelWidthPx, panelHeightPx)

    /** True when [panelWidthPx] x [panelHeightPx] is [target] within [ASPECT_TOLERANCE]. */
    private fun isAspect(panelWidthPx: Int, panelHeightPx: Int, target: Float): Boolean {
        if (panelWidthPx <= 0 || panelHeightPx <= 0) return false
        val aspect = panelWidthPx.toFloat() / panelHeightPx
        return abs(aspect - target) <= target * ASPECT_TOLERANCE
    }

    /**
     * The value to write for [preset] on a [panelWidthPx] x [panelHeightPx] panel.
     *
     * The only interesting case is [PicturePreset.FILL] on a panel narrower than 4:3 — the Thor's
     * bottom display, 1240x1080 = 1.148:1. Four independent clamps in the core make `wide = 0.8611`
     * impossible (`gx_render.cpp:4260`, `:1336`, `gx_platform.cpp:1604`, `host/widescreen.c:38`),
     * so `auto` there is not "fill", it is 4:3 with 75 px bars. The honest answer is to write `4:3`
     * and let the compositor cover-crop the SurfaceView's scale matrix: 1440 px of 4:3 at 1080 tall
     * cropped to 1240 keeps 86.11 % of the frame, and `COLO_WIDESCREEN_HUD=center` keeps the
     * edge-anchored battle panels inside what survives. Stretching the 4:3 EFB into the surface
     * instead (`SMS_ASPECT=stretch`) would be a 16 % vertical stretch of every sprite.
     *
     * On a 16:9-or-wider panel, `auto` is left alone: the surface's shape is expressible, so the
     * renderer follows it and the picture fills.
     */
    fun plan(preset: PicturePreset, panelWidthPx: Int, panelHeightPx: Int): PicturePlan {
        if (preset != PicturePreset.FILL) return PicturePlan(preset, preset.value)
        if (panelWidthPx <= 0 || panelHeightPx <= 0) return PicturePlan(preset, preset.value)
        val aspect = panelWidthPx.toFloat() / panelHeightPx
        if (aspect >= FOUR_THIRDS - ASPECT_TOLERANCE) return PicturePlan(preset, preset.value)
        return PicturePlan(
            requested = preset,
            value = PicturePreset.RATIO_4_3.value,
            collapsedToFourThree = true,
            cropFraction = 1f - aspect / FOUR_THIRDS
        )
    }

    /**
     * [preset] in the renderer's thousandths — the number the log line and the tests assert.
     *
     * A window that reports no size (a fold, a display being swapped) asks for 4:3 rather than a
     * division by zero; the next composition, with a real size, corrects it.
     */
    fun permille(preset: PicturePreset, screenWidthDp: Int, screenHeightDp: Int): Int {
        val value = preset.permille ?: if (screenWidthDp <= 0 || screenHeightDp <= 0) {
            1000
        } else {
            // (w / h) / (4/3) = 750 * w / h, rounded rather than truncated so a 16:9 window asks
            // for exactly the same width whichever preset named it.
            (750.0 * screenWidthDp / screenHeightDp).roundToInt()
        }
        return value.coerceIn(1000, 3000)
    }

    /** The width the game's picture should have over its own 4:3 frame. */
    fun picture(preset: PicturePreset, screenWidthDp: Int, screenHeightDp: Int): Float =
        permille(preset, screenWidthDp, screenHeightDp) / 1000f

    /** [picture] for a [WideScreenMode], through [resolvePreset]. */
    fun picture(mode: WideScreenMode, screenWidthDp: Int, screenHeightDp: Int): Float =
        picture(resolvePreset(mode, screenWidthDp, screenHeightDp), screenWidthDp, screenHeightDp)

    /**
     * [permille] for a [WideScreenMode].
     *
     * The result is clamped to the renderer's own range, 4:3 to 3:1 (`gx_render.cpp`), so an
     * ultrawide or folded window cannot ask for an EFB the port would refuse.
     */
    fun nativePermille(mode: WideScreenMode, screenWidthDp: Int, screenHeightDp: Int): Int =
        permille(resolvePreset(mode, screenWidthDp, screenHeightDp), screenWidthDp, screenHeightDp)
}
