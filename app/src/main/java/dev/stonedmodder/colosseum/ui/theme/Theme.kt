package dev.stonedmodder.colosseum.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.stonedmodder.colosseum.core.ThemeMode

/**
 * Orre Launcher visual language, taken from Fulldex's single-game chrome and stripped of multi-game
 * library colours: near-black canvas, one red accent band, dim grey labels, white selected text.
 *
 * Fulldex tokens (launcher.h Theme defaults):
 *   bg 0x0B0B0C, band 0x141416, accent/bandLine 0xE0242C, tile 0x1A1A1D,
 *   name 0xB8B8BC, nameSel 0xFFFFFF, sub 0x707076, subSel 0xE0242C, hint 0x8A8A90.
 */
object OrreColors {
    val Bg = Color(0xFF0B0B0C)
    val Band = Color(0xFF141416)
    val Accent = Color(0xFFE0242C)
    val Tile = Color(0xFF1A1A1D)
    val TileRaised = Color(0xFF222226)
    val Name = Color(0xFFB8B8BC)
    val NameSelected = Color(0xFFFFFFFF)
    val Sub = Color(0xFF707076)
    val SubSelected = Color(0xFFE0242C)
    val Hint = Color(0xFF8A8A90)
    val Outline = Color(0xFF2A2A2E)
    val Good = Color(0xFF8FE3A2)
    val Warn = Color(0xFFF2C46B)
    val Bad = Color(0xFFF2A08A)
}

private val DarkColors = darkColorScheme(
    primary = OrreColors.Accent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3A1014),
    onPrimaryContainer = Color(0xFFFFDAD6),
    secondary = OrreColors.Good,
    onSecondary = Color(0xFF06281B),
    secondaryContainer = Color(0xFF1E4436),
    onSecondaryContainer = Color(0xFFC8F5E1),
    tertiary = OrreColors.Warn,
    onTertiary = Color(0xFF2B1600),
    background = OrreColors.Bg,
    onBackground = OrreColors.NameSelected,
    surface = OrreColors.Band,
    onSurface = OrreColors.NameSelected,
    surfaceVariant = OrreColors.Tile,
    onSurfaceVariant = OrreColors.Name,
    surfaceContainer = OrreColors.Band,
    surfaceContainerLow = OrreColors.Bg,
    surfaceContainerHigh = OrreColors.Tile,
    surfaceContainerHighest = OrreColors.TileRaised,
    outline = OrreColors.Outline,
    outlineVariant = Color(0xFF1F1F22),
    error = OrreColors.Bad,
    onError = Color(0xFF3A0505),
    errorContainer = Color(0xFF4A1414),
    onErrorContainer = Color(0xFFFFD9D9),
    inverseSurface = OrreColors.NameSelected,
    inverseOnSurface = OrreColors.Bg
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFB71C1C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDAD6),
    onPrimaryContainer = Color(0xFF410002),
    secondary = Color(0xFF1F6B4F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC8F5E1),
    onSecondaryContainer = Color(0xFF06281B),
    tertiary = Color(0xFF8A5200),
    onTertiary = Color.White,
    background = Color(0xFFF7F5F5),
    onBackground = Color(0xFF1A1A1D),
    surface = Color.White,
    onSurface = Color(0xFF1A1A1D),
    surfaceVariant = Color(0xFFEDE8E8),
    onSurfaceVariant = Color(0xFF524343),
    surfaceContainer = Color(0xFFF3EEEE),
    surfaceContainerHigh = Color(0xFFEDE8E8),
    surfaceContainerHighest = Color(0xFFE7E2E2),
    outline = Color(0xFF857373),
    outlineVariant = Color(0xFFD8C2C1),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410E0B)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

private val AppTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 27.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 25.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.5.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp)
)

/** Spacing sized for a handheld at arm's length (Fulldex row heights, not phone chips). */
object Dimens {
    val gutter = 20.dp
    val cardCorner = 10.dp
    val cardPadding = 18.dp
    val sectionGap = 14.dp
    /** Thumb-stick target — Fulldex settings rows are never cursor-sized. */
    val touchTarget = 56.dp
    val railWidth = 104.dp
    val bannerHeight = 148.dp
    val companionPadding = 14.dp
    val maxContentWidth = 760.dp
    /** Fulldex accent hairline under the top band. */
    val accentLine = 2.dp
}

@Composable
fun ColosseumTheme(
    mode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val view = LocalContext.current
    SideEffect {
        (view as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
