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
 * The launcher's visual language, carried over from the Electron build: a deep blue-grey canvas,
 * one indigo accent, hairline borders, and 14 dp corners. Sized for a handheld at arm's length,
 * so the base type scale is one step up from Material's phone defaults.
 */
private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FA8FF),
    onPrimary = Color(0xFF0B1030),
    primaryContainer = Color(0xFF2A3468),
    onPrimaryContainer = Color(0xFFDCE3FF),
    secondary = Color(0xFF9BE7C4),
    onSecondary = Color(0xFF06281B),
    secondaryContainer = Color(0xFF1E4436),
    onSecondaryContainer = Color(0xFFC8F5E1),
    tertiary = Color(0xFFFFC98B),
    onTertiary = Color(0xFF2B1600),
    background = Color(0xFF0E1016),
    onBackground = Color(0xFFE7EAF3),
    surface = Color(0xFF141824),
    onSurface = Color(0xFFE7EAF3),
    surfaceVariant = Color(0xFF1D2231),
    onSurfaceVariant = Color(0xFFC3CADD),
    surfaceContainer = Color(0xFF171C29),
    surfaceContainerHigh = Color(0xFF1C2231),
    surfaceContainerHighest = Color(0xFF222939),
    outline = Color(0xFF39415A),
    outlineVariant = Color(0xFF262D40),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF3A0505),
    errorContainer = Color(0xFF4A1414),
    onErrorContainer = Color(0xFFFFD9D9),
    inverseSurface = Color(0xFFE7EAF3),
    inverseOnSurface = Color(0xFF141824)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF3C56C4),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE2FF),
    onPrimaryContainer = Color(0xFF0A1650),
    secondary = Color(0xFF1F6B4F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFC8F5E1),
    onSecondaryContainer = Color(0xFF06281B),
    tertiary = Color(0xFF8A5200),
    onTertiary = Color.White,
    background = Color(0xFFF7F8FC),
    onBackground = Color(0xFF141824),
    surface = Color.White,
    onSurface = Color(0xFF141824),
    surfaceVariant = Color(0xFFE8EBF4),
    onSurfaceVariant = Color(0xFF454C63),
    surfaceContainer = Color(0xFFF1F3F9),
    surfaceContainerHigh = Color(0xFFEAEDF5),
    surfaceContainerHighest = Color(0xFFE2E6F0),
    outline = Color(0xFFB6BDD1),
    outlineVariant = Color(0xFFD5DAE8),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410E0B)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(9.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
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

/** Spacing and sizing tokens shared by both UI surfaces, so the companion panel matches. */
object Dimens {
    val gutter = 20.dp
    val cardCorner = 14.dp
    val cardPadding = 18.dp
    val sectionGap = 18.dp
    val touchTarget = 48.dp
    val railWidth = 96.dp
    val bannerHeight = 132.dp
    val companionPadding = 14.dp
    /** Content never grows wider than this on a tablet; it centres instead of stretching. */
    val maxContentWidth = 760.dp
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
