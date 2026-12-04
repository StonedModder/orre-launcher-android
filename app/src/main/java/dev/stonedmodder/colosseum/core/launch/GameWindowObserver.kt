/*
 * Watching the game activity from the launcher's own process.
 *
 * `SdlGameActivity` is an in-process `SDLActivity`: it runs inside the same Linux process as this
 * launcher, so [Application.registerActivityLifecycleCallbacks] sees it exactly the same way it sees
 * the launcher's own window. That makes lifecycle callbacks an authoritative probe here — no
 * `ActivityManager` polling, no usage-stats permission, no cross-process guessing.
 *
 * The limit, stated plainly: this would stop working the moment the port moved to its own
 * `android:process`. The manifest declares no such process (verified: one `<activity>` for
 * `SdlGameActivity` and no `android:process` attribute), so callbacks fire. If that ever changes,
 * this probe would report "no window" for a game that is actually running, and the replacement
 * would have to be `ActivityManager.getRunningAppProcesses()` / `UsageStatsManager` (the latter
 * needs the user to grant package usage access), not a lifecycle callback.
 *
 * The flags are cumulative until [reset], which [AndroidNativePortStarter] calls immediately before
 * `startActivity` so a previous game session cannot be mistaken for this one.
 */

package dev.stonedmodder.colosseum.core.launch

import android.app.Activity
import android.app.Application
import android.os.Bundle
import dev.stonedmodder.colosseum.SdlGameActivity

/**
 * Records the lifecycle of [SdlGameActivity] for the current launch.
 *
 * All flags are `@Volatile`: the callbacks arrive on the main thread and [snapshot] is read from the
 * coroutine doing the waiting, which need not be the main thread.
 */
class GameWindowObserver private constructor(private val application: Application) :
    Application.ActivityLifecycleCallbacks, GameWindowProbe {

    @Volatile
    private var created = false

    @Volatile
    private var resumed = false

    @Volatile
    private var destroyed = false

    @Volatile
    private var detail = ""

    /** Forgets the previous launch so its resumed activity cannot vouch for this one. */
    fun reset() {
        created = false
        resumed = false
        destroyed = false
        detail = ""
    }

    override fun snapshot(): GameWindowSnapshot = GameWindowSnapshot(
        phase = when {
            // Sticky on purpose: once the game had the screen it launched, whatever happened next.
            resumed -> GameWindowPhase.RESUMED
            destroyed -> GameWindowPhase.DESTROYED
            created -> GameWindowPhase.CREATED
            else -> GameWindowPhase.ABSENT
        },
        created = created,
        resumed = resumed,
        destroyed = destroyed,
        detail = detail
    )

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (!isGame(activity)) return
        created = true
        detail = "SdlGameActivity onCreate (restored=${savedInstanceState != null})"
    }

    override fun onActivityStarted(activity: Activity) {
        if (!isGame(activity)) return
        created = true
    }

    override fun onActivityResumed(activity: Activity) {
        if (!isGame(activity)) return
        created = true
        resumed = true
        detail = "SdlGameActivity onResume"
    }

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivityStopped(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) {
        if (!isGame(activity)) return
        destroyed = true
        detail = if (resumed) {
            "SdlGameActivity onDestroy after resuming (finishing=${activity.isFinishing})"
        } else {
            "SdlGameActivity onDestroy before it ever resumed (finishing=${activity.isFinishing})"
        }
    }

    private fun isGame(activity: Activity): Boolean = activity is SdlGameActivity

    companion object {
        /**
         * Registers a new observer on [application]. There is one per process: the starter builds it
         * once and every launch resets it rather than registering again (callbacks cannot be
         * unregistered on a finished object without leaking).
         */
        fun install(application: Application): GameWindowObserver =
            GameWindowObserver(application).also {
                application.registerActivityLifecycleCallbacks(it)
            }
    }
}
