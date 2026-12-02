/*
 * Compose bindings for the companion chrome: the palette and type ramp from
 * [CompanionChromeStyle], plus the system animation scale the motion respects.
 *
 * Only the drawing lives here — every choice these helpers make (which gold, which size, whether
 * animation is on) is a pure function in `CompanionChromeStyle.kt`, so it can be tested without a
 * composition. Text styles are plain `TextStyle`s: no bundled font files, because the APK is
 * sideloaded at ~40 MB already and the three generic Android faces (serif for display, sans for
 * structure, monospace for numbers) are the ones the game's own UI resembles closely enough at
 * 538 dp. Swapping in a licensed face later means changing the three `FontFamily` values below.
 */

package dev.stonedmodder.colosseum.ui.theme

import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** The chrome palette in scope. Defaults to the dark palette so a bare preview is still readable. */
val LocalCompanionChrome = staticCompositionLocalOf { CompanionChrome.palette(dark = true) }

/** The active type ramp; the scaffold provides one sized to the panel it is drawing. */
val LocalCompanionType = staticCompositionLocalOf { typeScaleFor(CompanionTypeBreakpoints.PANEL_WIDTH) }

/** The system animation scale in scope, 0 (off) to 2. */
val LocalCompanionMotion = staticCompositionLocalOf { 1f }

/** The chrome palette, following the applied Material theme unless [dark] is given. */
@Composable
fun companionChrome(dark: Boolean? = null): ChromeColors {
    val resolved = dark ?: (MaterialTheme.colorScheme.background.luminance() < 0.5f)
    return remember(resolved) { CompanionChrome.palette(resolved) }
}

/** ARGB int to Compose [Color]. Kept internal: the palette is deliberately not a Compose type. */
internal fun Int.asChromeColor(): Color = Color(this)

/**
 * The system's animator duration scale.
 *
 * Compose already stretches its own animations by this factor, so this is not used to lengthen
 * anything; it is read to answer the one question Compose cannot — "are animations off?" — for the
 * two endless ones here. An endless transition at scale 0 has nothing to snap to and keeps
 * invalidating the panel, which is both pointless and a battery cost on the game's own device.
 *
 * Missing or unreadable settings fall back to 1: a panel that animates when it should not is a far
 * smaller failure than one that never animates because a settings read threw.
 */
@Composable
fun rememberCompanionMotion(): Float {
    val context = LocalContext.current
    return remember(context) {
        motionScale(
            runCatching {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                )
            }.getOrDefault(1f)
        )
    }
}

/**
 * Puts the chrome palette, the type ramp for [widthDp] and the motion scale in scope.
 *
 * [CompanionScaffold][dev.stonedmodder.colosseum.ui.companion.chrome.CompanionScaffold] calls this
 * with the width it measured; a caller that already knows its width (a pane, a preview) can call it
 * directly and then use the chrome pieces on their own.
 */
@Composable
fun CompanionChromeProvider(
    widthDp: Float = CompanionTypeBreakpoints.PANEL_WIDTH,
    dark: Boolean? = null,
    motion: Float? = null,
    content: @Composable () -> Unit
) {
    val colors = companionChrome(dark)
    val scale = motion ?: rememberCompanionMotion()
    val type = remember(widthDp) { typeScaleFor(widthDp) }
    CompositionLocalProvider(
        LocalCompanionChrome provides colors,
        LocalCompanionType provides type,
        LocalCompanionMotion provides motionScale(scale),
        content = content
    )
}

// --- Type ----------------------------------------------------------------------------------------

/** The in-game display face. Serif, wide-tracked, always used uppercase by its callers. */
private val DisplayFamily = FontFamily.Serif

/** Structural text: titles, body, labels. */
private val UiFamily = FontFamily.SansSerif

/** Numbers: HP, levels, counts. Monospace so digits sit in columns. */
private val NumericFamily = FontFamily.Monospace

/** Header band title. Wide tracking is part of the face's look, not decoration on top of it. */
fun CompanionTypeScale.displayStyle(): TextStyle = TextStyle(
    fontFamily = DisplayFamily,
    fontWeight = FontWeight.Bold,
    fontSize = display.sp,
    lineHeight = (display * 1.12f).sp,
    letterSpacing = (display * 0.055f).sp
)

/** Card and section titles. */
fun CompanionTypeScale.titleStyle(): TextStyle = TextStyle(
    fontFamily = DisplayFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = title.sp,
    lineHeight = (title * 1.2f).sp,
    letterSpacing = (title * 0.02f).sp
)

/** The quiet line under a title. */
fun CompanionTypeScale.subtitleStyle(): TextStyle = TextStyle(
    fontFamily = UiFamily,
    fontWeight = FontWeight.Normal,
    fontSize = subtitle.sp,
    lineHeight = (subtitle * 1.3f).sp,
    letterSpacing = (subtitle * 0.06f).sp
)

/**
 * A stat's number.
 *
 * `tnum` asks for tabular figures even though the family is monospace already: OEMs sometimes swap
 * the monospace face, and proportional digits under a bar are what makes two HP values look ragged.
 */
fun CompanionTypeScale.statStyle(small: Boolean = false): TextStyle {
    val size = if (small) statSmall else stat
    return TextStyle(
        fontFamily = NumericFamily,
        fontWeight = FontWeight.Medium,
        fontSize = size.sp,
        lineHeight = (size * 1.15f).sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum"
    )
}

/** Uppercase field label above a value. */
fun CompanionTypeScale.labelStyle(): TextStyle = TextStyle(
    fontFamily = UiFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = label.sp,
    lineHeight = (label * 1.35f).sp,
    letterSpacing = (label * 0.14f).sp
)

/** Running text. */
fun CompanionTypeScale.bodyStyle(): TextStyle = TextStyle(
    fontFamily = UiFamily,
    fontWeight = FontWeight.Normal,
    fontSize = body.sp,
    lineHeight = (body * 1.4f).sp,
    letterSpacing = 0f.sp
)

/** Tab bar labels; tracked like the labels but a little larger because they are a target. */
fun CompanionTypeScale.tabStyle(): TextStyle = TextStyle(
    fontFamily = UiFamily,
    fontWeight = FontWeight.SemiBold,
    fontSize = tab.sp,
    lineHeight = (tab * 1.2f).sp,
    letterSpacing = (tab * 0.1f).sp
)
