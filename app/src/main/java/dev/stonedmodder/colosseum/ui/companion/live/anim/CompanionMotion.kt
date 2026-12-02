/*
 * The system animation scale, read once per animated subtree.
 *
 * Android keeps it in `Settings.Global.ANIMATOR_DURATION_SCALE`; Accessibility's "remove
 * animations" sets it to 0, Developer options can set 0.5x, 2x and so on. Compose's own
 * transitions honour it, but the companions' timings are explicit, so the number is read here and
 * handed to [MotionPolicy] by the components.
 *
 * The read is defensive: a provider that does not exist (some emulators), a vendor build that
 * throws, and a garbage value all fall back to normal speed, because a panel that cannot read the
 * setting should still animate rather than freeze.
 */

package dev.stonedmodder.colosseum.ui.companion.live.anim

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.stonedmodder.colosseum.art.anim.MotionPolicy

/**
 * The current animator duration scale, kept up to date while the panel is on screen.
 *
 * Reading it when the panel is first composed would be enough for a setting that almost never
 * changes, but a player who turns animations off in the middle of a session shouldn't have to
 * leave the game. The observer is unregistered with the composition.
 */
@Composable
fun rememberAnimatorScale(): Float {
    val context = LocalContext.current
    var scale by remember(context) { mutableFloatStateOf(readAnimatorScale(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scale = readAnimatorScale(context)
            }
        }
        val registered = runCatching {
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
                false,
                observer
            )
        }.isSuccess
        onDispose {
            if (registered) {
                runCatching { context.contentResolver.unregisterContentObserver(observer) }
            }
        }
    }
    return scale
}

/** The setting, or [MotionPolicy.NORMAL] when it cannot be read. */
internal fun readAnimatorScale(context: Context): Float = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        MotionPolicy.NORMAL
    )
}.getOrDefault(MotionPolicy.NORMAL)
