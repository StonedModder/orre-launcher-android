/*
 * The panel's two motions: a one-shot shimmer when it appears, and a slow parallax drift on the
 * disc banner behind it.
 *
 * Both are deliberately almost subliminal. The second screen is in the player's peripheral vision
 * while the game is on the other display, so motion here must never compete with the game: the
 * shimmer lasts under a second and happens once, and the parallax takes half a minute to cross a
 * few dp. Both are off entirely when the system animation scale is zero — an endless transition at
 * scale zero has nothing to snap to and would keep invalidating a panel that is drawn during play.
 *
 * The banner is decoded on [Dispatchers.IO] and the backdrop is safe with a null path, because "no
 * disc yet" is the panel's normal first state and a broken image there is worse than no image.
 */

package dev.stonedmodder.colosseum.ui.companion.chrome

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.stonedmodder.colosseum.ui.theme.CompanionAccent
import dev.stonedmodder.colosseum.ui.theme.LocalCompanionChrome
import dev.stonedmodder.colosseum.ui.theme.LocalCompanionMotion
import dev.stonedmodder.colosseum.ui.theme.PARALLAX_MILLIS
import dev.stonedmodder.colosseum.ui.theme.SHIMMER_MILLIS
import dev.stonedmodder.colosseum.ui.theme.asChromeColor
import dev.stonedmodder.colosseum.ui.theme.motionEnabled
import dev.stonedmodder.colosseum.ui.theme.parallaxOffset
import dev.stonedmodder.colosseum.ui.theme.shimmerProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The panel's backdrop: a warm vignette over the theme's darkest plate, with the disc's banner
 * drifting very slowly behind a scrim.
 *
 * Without a banner this is still a designed surface — a radial gold glow at the top fading into the
 * canvas — so the panel never looks like an unstyled list even before a disc is read. The gold rules
 * at the top and bottom are the game's own trimming: a bright hairline, faded at both ends.
 *
 * [scrim] is the alpha of the canvas laid over the banner. 0.86 keeps the art recognisable while
 * leaving [ChromeColors.text] at the contrast the rest of the panel was designed against.
 */
@Composable
fun CompanionChromeBackdrop(
    bannerPath: String?,
    modifier: Modifier = Modifier,
    parallax: Boolean = true,
    scrim: Float = 0.86f
) {
    val chrome = LocalCompanionChrome.current
    val motion = LocalCompanionMotion.current
    val image by rememberBannerBitmap(bannerPath)
    val travel = with(LocalDensity.current) { 14.dp.toPx() }
    val drift = parallaxProgress(parallax && motionEnabled(motion))

    Box(
        modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        chrome.plateRaised.asChromeColor(),
                        chrome.canvas.asChromeColor(),
                        chrome.canvas.asChromeColor()
                    )
                )
            )
    ) {
        val bitmap = image
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        // A little over-scale so the drift never reveals an edge; the banner is a
                        // 96×32 menu strip, so it needs to be enlarged before it can move at all.
                        val offset = parallaxOffset(drift)
                        scaleX = 1.16f
                        scaleY = 1.16f
                        translationX = offset * travel
                        translationY = offset * travel * 0.35f
                    }
            )
            Box(
                Modifier
                    .matchParentSize()
                    .background(chrome.canvas.asChromeColor().copy(alpha = scrim.coerceIn(0f, 1f)))
            )
        }
        // Warm glow behind the header. Drawn on a Canvas because its centre must be a fraction of
        // the panel's real width, which a Brush created during composition cannot know.
        Canvas(Modifier.matchParentSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        chrome.gold.asChromeColor().copy(alpha = 0.13f),
                        chrome.amber.asChromeColor().copy(alpha = 0.04f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.06f),
                    radius = size.width.coerceAtLeast(size.height) * 0.9f
                )
            )
            // Vignette: the edges fall away, which is what makes the framed plate read as lit.
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        chrome.ink.asChromeColor().copy(alpha = 0.35f),
                        Color.Transparent,
                        Color.Transparent,
                        chrome.ink.asChromeColor().copy(alpha = 0.35f)
                    )
                )
            )
        }
        TopRule(chrome.gold.asChromeColor())
        BottomRule(chrome.goldBright.asChromeColor(), chrome.gold.asChromeColor())
    }
}

@Composable
private fun BoxScope.TopRule(gold: Color) {
    Box(
        Modifier
            .matchParentSize()
            .height(1.dp)
            .background(
                Brush.horizontalGradient(
                    listOf(Color.Transparent, gold.copy(alpha = 0.35f), Color.Transparent)
                )
            )
    )
}

@Composable
private fun BoxScope.BottomRule(bright: Color, gold: Color) {
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(1.dp)
            .background(
                Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.18f to gold.copy(alpha = 0.55f),
                    0.5f to bright.copy(alpha = 0.8f),
                    0.82f to gold.copy(alpha = 0.55f),
                    1f to Color.Transparent
                )
            )
    )
}

/**
 * Drives the banner's drift: a triangle wave between 0 and 1, or a still midpoint when motion is
 * off.
 *
 * The infinite transition is only created when it will be used. At animation scale zero an endless
 * transition would have no frame to settle on and would keep the panel invalidating during play,
 * which is exactly the battery cost this panel cannot spend.
 */
@Composable
private fun parallaxProgress(enabled: Boolean): Float {
    if (!enabled) return 0.5f
    val transition = rememberInfiniteTransition(label = "companion-banner-parallax")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = PARALLAX_MILLIS, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "companion-banner-parallax-progress"
    )
    return progress
}

/**
 * A single diagonal sheen across the panel when it first appears.
 *
 * [playKey] restarts it: the panel passes the shown mode, so switching from STATUS to COMPANION
 * gets the same "the screen just woke up" beat. At animation scale zero nothing is drawn at all —
 * a zero-length animation would otherwise paint the sheen frozen across the middle of the panel.
 */
@Composable
fun CompanionShimmer(
    modifier: Modifier = Modifier,
    accent: CompanionAccent = CompanionAccent.GOLD,
    playKey: Any? = Unit
) {
    val chrome = LocalCompanionChrome.current
    val motion = LocalCompanionMotion.current
    val enabled = motionEnabled(motion)
    val progress = remember { Animatable(0f) }
    LaunchedEffect(playKey, enabled) {
        if (!enabled) {
            progress.snapTo(0f)
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(1f, animationSpec = tween(durationMillis = SHIMMER_MILLIS, easing = LinearEasing))
    }
    val p = progress.value
    if (!enabled || p <= 0f || p >= 1f) return
    val tint = chrome.accent(accent).asChromeColor()
    Canvas(modifier) {
        val band = size.width * 0.5f
        val travel = size.width + band * 2f
        val x = -band + travel * p
        rotate(degrees = -14f, pivot = center) {
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        tint.copy(alpha = 0.10f),
                        Color.White.copy(alpha = 0.06f),
                        tint.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    startX = x,
                    endX = x + band
                ),
                topLeft = Offset(x, -size.height * 0.5f),
                size = Size(band, size.height * 2f)
            )
        }
    }
}

/**
 * One image decoded from disk, null while loading or on failure.
 *
 * `inScaled = false` keeps a 96×32 banner at its own size instead of letting the display density
 * inflate it: the backdrop scales it later in the draw phase, where that costs nothing.
 */
@Composable
private fun rememberBannerBitmap(path: String?): State<ImageBitmap?> =
    produceState<ImageBitmap?>(initialValue = null, path) {
        value = if (path.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    android.graphics.BitmapFactory
                        .decodeFile(path, android.graphics.BitmapFactory.Options().apply { inScaled = false })
                        ?.asImageBitmap()
                }.getOrNull()
            }
        }
    }
