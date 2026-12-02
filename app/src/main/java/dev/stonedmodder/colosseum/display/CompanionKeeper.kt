package dev.stonedmodder.colosseum.display

import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Display
import dev.stonedmodder.colosseum.core.CompanionHost
import dev.stonedmodder.colosseum.core.SecondScreenMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Process-wide guardian for the companion panel while the launcher window is *not* in front.
 *
 * **The problem it solves.** The panel used to exist only while the launcher activity lived: a
 * `Presentation` dies with its owner, and after the handover to [CompanionActivity] nothing watched
 * the panel at all. If that activity finished — the Thor's dual-screen toggle, a low-memory kill, a
 * stray Back press — the panel was simply gone for the rest of the session, with no way back short
 * of force-stopping the app. That is the exact state the player reported.
 *
 * **Why it lives here and not in MainActivity.** The game runs in another activity of the same
 * process, so an object owned by [dev.stonedmodder.colosseum.MainActivity] is exactly the thing that
 * is stopped when the panel is wanted. This keeper is owned by [dev.stonedmodder.colosseum.core.data.AppContainer],
 * which is created in `Application.onCreate`, so it survives every activity transition. It never
 * draws anything itself: it decides (through the pure [CompanionVisibility]) whether somebody
 * should own the second screen, and if nobody does it starts [CompanionActivity] there.
 *
 * **Ownership is exclusive.** While the launcher window is in front its own
 * [SecondScreenController] owns the panel (a dialog, which is cheaper and dies with the activity).
 * The keeper stands down for the whole time the launcher is visible ([setLauncherVisible]) and only
 * takes over when the launcher stops — which is what happens the moment the game starts.
 *
 * **Everything is best-effort.** A background launch can be refused by the platform, a display can
 * vanish between `choose()` and `show()`, and an activity can be torn down mid-relaunch. Every path
 * ends in a log line, never in a crash, and [CompanionLaunchGate] bounds the relaunch rate so a
 * panel that cannot stay up cannot spin the window manager.
 *
 * **Why there is no game-time button chord.** The Thor's own pad is not this process's input while a
 * game runs: SDL reads the controller from its own activity and consumes the key events before any
 * launcher-side receiver could see them, and a *global* key listener on Android needs either an
 * accessibility service (which would let the app watch every keystroke, a disproportionate power) or
 * a foreground service (a permanent notification for one button). Neither is worth it, and both are
 * worse than the problem. So the reopen lives where it can actually be reached: the launcher's
 * "Open second screen" control, automatic re-show on the panel finishing, on the display returning
 * and on the launcher resuming, plus a `--ez reopen-companion` extra for scripts. Should the SDL
 * activity ever own a chord for this, it needs one call — [requestShow] — and no new policy.
 *
 * Main thread only; [start] is called from the container's constructor.
 */
class CompanionKeeper(
    private val context: Context,
    private val host: CompanionHost
) {

    private val displayManager: DisplayManager? =
        context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

    private val mainHandler = Handler(Looper.getMainLooper())

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val gate = CompanionLaunchGate()

    private var started = false

    /** True while the launcher window is visible: its controller owns the panel then. */
    private var launcherVisible = false

    /** Set by an explicit hide; cleared by an explicit open, the next game, or mode going on. */
    private var userDismissed = false

    private var lastPresence: CompanionPresence? = null

    private var lastGameRunning = false

    private var lastMode: SecondScreenMode? = null

    private var stateJob: Job? = null

    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = onDisplaysChanged("display $displayId added")

        override fun onDisplayRemoved(displayId: Int) = onDisplaysChanged("display $displayId removed")

        override fun onDisplayChanged(displayId: Int) = onDisplaysChanged("display $displayId changed")
    }

    /**
     * Start watching. Idempotent; called once from [dev.stonedmodder.colosseum.core.data.AppContainer].
     *
     * The display listener is registered on the application context on purpose: it must keep
     * answering while the launcher activity is stopped behind the game. It is unregistered only in
     * [stop], which the process calls when the launcher is genuinely finishing.
     */
    fun start() {
        if (started) return
        started = true
        runCatching { displayManager?.registerDisplayListener(listener, mainHandler) }
            .onFailure { Log.w(DisplayReport.TAG, "companion keeper: display listener unavailable", it) }
        // A panel activity that goes away for any reason asks the keeper to re-decide. Posted, so
        // the ask never runs inside the dying activity's onDestroy.
        CompanionActivity.setGoneListener {
            mainHandler.post { evaluate("panel activity finished") }
        }
        stateJob?.cancel()
        stateJob = scope.launch {
            host.repository.state
                .map { it.gameRunning to it.settings.secondScreenMode }
                .distinctUntilChanged()
                .collect { (running, mode) ->
                    // A new game, or the second screen switched back on, is a fresh consent: the
                    // player's earlier hide must not survive it, or one tap could silence the panel
                    // for the rest of the session (the bug this whole class exists for).
                    if (lastGameRunning && !running) {
                        userDismissed = false
                        gate.reset()
                    }
                    if (lastMode == SecondScreenMode.OFF && mode != SecondScreenMode.OFF) {
                        userDismissed = false
                        gate.reset()
                    }
                    lastGameRunning = running
                    lastMode = mode
                    evaluate("state running=$running mode=$mode")
                }
        }
        evaluate("start")
    }

    /** Stop watching and leave no listener behind. Called when the launcher is finishing. */
    fun stop() {
        if (!started) return
        started = false
        stateJob?.cancel()
        stateJob = null
        CompanionActivity.setGoneListener(null)
        runCatching { displayManager?.unregisterDisplayListener(listener) }
        lastPresence = null
    }

    /**
     * The launcher window appeared (or disappeared).
     *
     * While visible, the keeper is deliberately inert: [SecondScreenController] has the display
     * list, the refusal set and the dialog, and two owners would fight over the same display.
     */
    fun setLauncherVisible(visible: Boolean) {
        if (launcherVisible == visible) {
            // Still re-evaluate on a redundant "visible" call: the controller may have just failed
            // to show a panel, and the launcher's banner reads its state from here.
            if (visible) evaluate("launcher visible")
            return
        }
        launcherVisible = visible
        gate.reset()
        evaluate(if (visible) "launcher visible" else "launcher stopped")
    }

    /**
     * The player asked for the panel: clear a previous hide and put it back *now*.
     *
     * Returns false when there is no usable display to put it on, so the caller can say so instead
     * of reporting a success that did not happen.
     */
    fun requestShow(): Boolean {
        userDismissed = false
        gate.reset()
        val target = targetDisplay()
        if (target == null) {
            Log.i(DisplayReport.TAG, "companion reopen requested with no usable second display")
            evaluate("reopen requested")
            return false
        }
        evaluate("reopen requested")
        return true
    }

    /**
     * The player hid the panel. Sticky until [requestShow], the next game, or mode off-then-on.
     *
     * Hiding is a real choice (the second screen is also a battery and a distraction), so it wins
     * over the automatic re-show; what it must never do is make the panel unreachable, which is why
     * the launcher's affordance clears it.
     */
    fun dismiss() {
        userDismissed = true
        Log.i(DisplayReport.TAG, "companion hidden by the player")
        CompanionActivity.closeAll()
        evaluate("dismissed")
    }

    /**
     * Re-run the decision. Cheap enough to call from any lifecycle edge or display callback.
     *
     * Kept public because the same entry point is what a game-time reopen hook would call: the SDL
     * activity owns the controller's keys, so a future chord there only needs
     * `keeper.requestShow()` — no new policy.
     */
    fun evaluate(reason: String = "tick") {
        if (!started) return
        if (launcherVisible) {
            // The launcher window is in front: its controller owns the panel, dialog or activity.
            // Standing down here is what keeps two owners from fighting over one display.
            lastPresence = CompanionPresence.LAUNCHER_OWNS
            return
        }
        val state = host.repository.state.value
        val specs = DisplayCatalog.specs(displayManager, Display.DEFAULT_DISPLAY)
        val target = SecondScreenPolicy.choose(specs)
        val presence = CompanionVisibility.shouldShow(
            gameRunning = state.gameRunning,
            displayPresent = target != null,
            userDismissed = userDismissed,
            mode = state.settings.secondScreenMode
        )
        val previous = lastPresence
        if (presence != previous) {
            Log.i(
                DisplayReport.TAG,
                "companion $reason -> ${presence.name.lowercase()} " +
                    "(${CompanionVisibility.describe(presence)}); " +
                    "displays=${specs.map { it.id }} chosen=${target?.id ?: -1}"
            )
            lastPresence = presence
        }
        when (presence) {
            CompanionPresence.SHOW -> {
                val displayId = target?.id ?: return
                // Either the activity is already up, or a launch is in flight from the launcher's
                // controller (both build their intent through CompanionActivity.intent). Both mean
                // the panel is somebody's job already.
                if (CompanionActivity.isLiveOn(displayId) || CompanionActivity.isStarting()) return
                val now = SystemClock.elapsedRealtime()
                if (!gate.allow(now)) {
                    Log.w(
                        DisplayReport.TAG,
                        "companion relaunch throttled ($reason): the panel is not staying up"
                    )
                    return
                }
                gate.record(now)
                launch(displayId, state.settings.secondScreenMode, reason)
            }
            // A panel that should not be there is closed rather than left as an orphan on a
            // display nobody will tear down for us.
            CompanionPresence.MODE_OFF, CompanionPresence.DISMISSED -> {
                if (presence.playerChoice && presence != previous) {
                    CompanionActivity.closeAll()
                }
            }
            CompanionPresence.NO_DISPLAY, CompanionPresence.LAUNCHER_OWNS -> Unit
        }
    }

    // Internals ---------------------------------------------------------------

    private fun onDisplaysChanged(reason: String) {
        if (!started) return
        // A hot-plug invalidates every previous refusal and every retry budget: this may be the
        // display coming back, and one launch attempt on the real panel is exactly what is wanted.
        gate.reset()
        evaluate(reason)
    }

    private fun targetDisplay(): DisplaySpec? =
        SecondScreenPolicy.choose(DisplayCatalog.specs(displayManager, Display.DEFAULT_DISPLAY))

    private fun launch(displayId: Int, mode: SecondScreenMode, reason: String) {
        val intent = CompanionActivity.intent(context, displayId, mode)
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
        try {
            context.startActivity(intent, options.toBundle())
            Log.i(DisplayReport.TAG, "companion relaunched on display $displayId ($reason)")
        } catch (e: ActivityNotFoundException) {
            Log.w(DisplayReport.TAG, "companion relaunch: no activity for display $displayId", e)
        } catch (e: SecurityException) {
            Log.w(DisplayReport.TAG, "companion relaunch: display $displayId refused", e)
        } catch (e: RuntimeException) {
            // A background-activity-launch refusal, a dead display, a bad token: all of them mean
            // "no panel right now", and all of them must leave the launcher usable.
            Log.w(DisplayReport.TAG, "companion relaunch on display $displayId failed", e)
        }
    }
}
