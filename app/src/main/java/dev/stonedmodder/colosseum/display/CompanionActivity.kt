package dev.stonedmodder.colosseum.display

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.PixelCopy
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.stonedmodder.colosseum.core.CompanionHost
import dev.stonedmodder.colosseum.core.SecondScreenMode
import dev.stonedmodder.colosseum.ui.companion.CompanionRoot
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme
import dev.stonedmodder.colosseum.ui.theme.Dimens
import java.io.File
import java.lang.ref.WeakReference

/**
 * Fallback host for the companion panel on a display that refused a [android.app.Presentation],
 * and the handover host while the game's own activity owns display 0.
 *
 * This is *not* a second copy of the app: it never constructs a repository, a view model or a
 * settings store. It borrows the running [CompanionHost] through [install] so both screens read the
 * same `StateFlow`s and send into the same `CompanionHub`.
 *
 * **Why the handover exists.** A `Presentation` lives and dies with the activity that owns it. The
 * launcher's controller stops when the game starts, which is exactly when the panel is wanted, so
 * [SecondScreenController.stop] starts this activity on the second display first. This activity has
 * its own window on that display and keeps drawing while [dev.stonedmodder.colosseum.SdlGameActivity]
 * runs on display 0.
 *
 * **Lifetime.** It leaves when the screen it was put on disappears or is switched off, when the
 * player turns the second screen off in settings (it follows the live settings flow, so no relaunch
 * is needed), or when the controller takes the panel back with a dialog ([closeAll]). It never
 * outlives its display.
 *
 * The main window installs the provider once, for example in `Application.onCreate`:
 * ```
 * CompanionActivity.install { container }   // must be application-scoped, never an activity
 * ```
 * If no provider is installed the activity shows a plain explanation instead of crashing, because
 * the only way to reach that state is a wiring mistake at startup, not a player action.
 */
class CompanionActivity : ComponentActivity() {

    private val displayManager: DisplayManager?
        get() = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

    private var launchedDisplayId: Int = Display.INVALID_DISPLAY

    private var listenerRegistered = false

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {
            // A hot-plug can bring the panel's display back after the ROM dropped it mid-session.
            // Re-derive rather than cache: the id it comes back on is not guaranteed to be the one
            // it left on.
            if (displayManager?.getDisplay(launchedDisplayId) == null) {
                rebindOrFinish("added $displayId")
            }
        }

        override fun onDisplayRemoved(displayId: Int) {
            if (displayId == launchedDisplayId) rebindOrFinish("removed $displayId")
        }

        override fun onDisplayChanged(displayId: Int) {
            if (displayId != launchedDisplayId) return
            // A display that is switched off (Thor's dual-screen toggle) keeps its window and would
            // otherwise sit black; a display that was resized or rotated is still ours to use. The
            // decision is the same one for every callback, so it lives in one tested function.
            rebindOrFinish("changed $displayId")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        launchedDisplayId = intent.getIntExtra(EXTRA_DISPLAY_ID, Display.INVALID_DISPLAY)
        registerSelf()
        // Back is not a close button here while a game is running. The panel is the only window the
        // player has on the second screen, and a stray Back (a controller's B button on some
        // mappings, a palm on the lower panel) used to take it down with no way back at all. The
        // keeper would put it straight back, which would look like the button is broken; refusing
        // the press is the honest behaviour. Turning the second screen off in Settings still works.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // With the menu open, Back means "close the menu" — the one press that has an obvious
                // destination on this screen.
                if (CompanionPause.isPaused()) {
                    CompanionPause.close()
                    return
                }
                val state = provider?.invoke()?.repository?.state?.value
                if (state != null &&
                    state.gameRunning &&
                    state.settings.secondScreenMode != SecondScreenMode.OFF
                ) {
                    Log.i(
                        TAG,
                        "companion back press ignored while the game runs; " +
                            "switch the second screen off in Settings to hide it"
                    )
                    return
                }
                finish()
            }
        })
        window?.let { window ->
            // No white flash: the dialog theme's default background is light on some skins, and the
            // panel's own surface is dark until the first frame is composed.
            WindowCompat.setDecorFitsSystemWindows(window, false)
            // FLAG_NOT_FOCUSABLE keeps the pad on the game: this activity is a window on a second
            // display that shares its input group with the controller, so a focusable window here
            // takes the gamepad the moment the panel is touched. Touch still works, which is all the
            // panel needs.
            window.addFlags(CompanionWindowPolicy.PANEL_FLAGS)
            Log.i(
                DisplayReport.TAG,
                "companion-activity window flags=" +
                    CompanionWindowPolicy.describe(window.attributes.flags) +
                    " takesFocus=" +
                    CompanionWindowPolicy.takesGamepadFocus(window.attributes.flags)
            )
            // The panel is a screen of its own: system bars would take a sixth of a 468 dp panel.
            WindowInsetsControllerCompat(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        Log.i(
            DisplayReport.TAG,
            "companion activity created for display $launchedDisplayId " +
                "(mode extra ${intent.getStringExtra(EXTRA_MODE)})"
        )

        val host = provider?.invoke()
        if (host == null) {
            Log.w(TAG, "CompanionActivity started without a host provider")
            setContent { ColosseumTheme { MissingHostNotice() } }
            return
        }
        setContent {
            val state by host.repository.state.collectAsState()
            val mode = state.settings.secondScreenMode
            // The panel follows settings live: a switch to OFF takes it down, and a switch to
            // STATUS/SAVES re-faces it, without the controller relaunching anything. OFF passed to
            // CompanionRoot would be read as "use the settings value", so finish instead.
            LaunchedEffect(mode) {
                if (mode == SecondScreenMode.OFF) finish()
            }
            ColosseumTheme(mode = state.settings.theme) {
                // CompanionRoot reads the same flows again; one extra StateFlow collector is far
                // cheaper than threading a second snapshot through the public API.
                CompanionRoot(host = host, mode = mode)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchedDisplayId = intent.getIntExtra(EXTRA_DISPLAY_ID, launchedDisplayId)
    }

    /**
     * Hand a key that reached the panel to the host, or drop it.
     *
     * With `FLAG_NOT_FOCUSABLE` this window should never receive a key at all, but a vendor ROM that
     * ignores the flag, or the frame before it takes effect, can deliver one. Swallowing it would
     * make the pad look dead on the panel, so it goes to the installed [keySink] — the game's own
     * activity when it has registered one — and Back is never forwarded because on the panel it is
     * "close the menu" and a stray Back reaching the game would quit it.
     *
     * This activity has no owning activity to forward to (it *is* a top-level window), which is why
     * the sink is a process-wide hook rather than a call on a parent.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val sink = keySink
        if (sink != null && CompanionWindowPolicy.forwardsKey(event.keyCode, hostAlive = true)) {
            if (sink(event)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    /**
     * Capture this panel's own surface to a PNG.
     *
     * `screencap -d <id>` returns a 0-byte file on the Thor's lower panel because the display carries
     * `FLAG_SECURE`; `PixelCopy` of the owning window is not affected by that flag, so this is the
     * only way to prove from a script that the panel really rendered — tab, scroll position, live
     * party and all. [onDone] is called exactly once, on the main thread, and never with an exception.
     */
    fun capturePanelTo(file: File, onDone: (ok: Boolean, detail: String) -> Unit) {
        val window = window
        if (window == null) {
            onDone(false, "no panel window")
            return
        }
        val decor = window.decorView
        val width = decor.width
        val height = decor.height
        if (width <= 0 || height <= 0) {
            onDone(false, "panel has not been drawn yet")
            return
        }
        val bitmap = try {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        } catch (e: IllegalArgumentException) {
            onDone(false, "cannot allocate ${width}x$height")
            return
        }
        // Posting to the decor view lets the pending layout/draw of this frame run first, so the
        // copy is of the panel as composed rather than of a half-drawn window.
        decor.post {
            val listener = PixelCopy.OnPixelCopyFinishedListener { result ->
                if (result != PixelCopy.SUCCESS) {
                    bitmap.recycle()
                    onDone(false, PanelCapture.resultText(result))
                } else {
                    val written = runCatching {
                        file.parentFile?.mkdirs()
                        file.outputStream().use { output ->
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                        }
                    }.getOrDefault(false)
                    bitmap.recycle()
                    onDone(
                        written,
                        if (written) {
                            "${width}x$height saved to ${file.name}"
                        } else {
                            "could not write ${file.name}"
                        }
                    )
                }
            }
            try {
                PixelCopy.request(window, bitmap, listener, Handler(Looper.getMainLooper()))
            } catch (e: RuntimeException) {
                bitmap.recycle()
                onDone(false, "pixel copy refused: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /** Capture to a timestamped `panel-*.png` inside [dir]; the file is passed back on success. */
    fun capturePanel(dir: File, onDone: (file: File?, detail: String) -> Unit) {
        val file = PanelCapture.fileIn(dir, System.currentTimeMillis())
        capturePanelTo(file) { ok, detail -> onDone(if (ok) file else null, detail) }
    }

    override fun onStart() {
        super.onStart()
        if (launchedDisplayId == Display.INVALID_DISPLAY) {
            Log.w(TAG, "CompanionActivity started without a display id")
            finish()
            return
        }
        val display = displayManager?.getDisplay(launchedDisplayId)
        if (display == null) {
            // The Thor's toggle can be flipped while the intent is in flight; re-acquire rather than
            // give up, because the display may already be back on a different id.
            rebindOrFinish("missing at start")
            return
        }
        if (!listenerRegistered) {
            displayManager?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
            listenerRegistered = true
        }
        DisplayCatalog.logTopology(displayManager, launchedDisplayId, note = "companion-activity")
    }

    override fun onStop() {
        if (listenerRegistered) {
            runCatching { displayManager?.unregisterDisplayListener(displayListener) }
            listenerRegistered = false
        }
        super.onStop()
    }

    override fun onDestroy() {
        unregisterSelf()
        super.onDestroy()
        // Tell the process-level keeper the panel is gone, whatever the reason: display removed,
        // system kill, or a settings switch. It decides whether this should be re-shown; the
        // activity itself must not relaunch (its window is what just died).
        goneListener?.invoke()
    }

    /**
     * Re-acquire the panel's display, or close.
     *
     * Called from every `DisplayManager` callback and from [onStart]. The decision itself is
     * [CompanionDisplayRebind] (pure, unit-tested); this only carries it out: keep the window,
     * relaunch on the replacement display, or finish. A relaunch is a *new* activity on the new
     * display rather than a re-attach, because a window's display cannot be changed after it is
     * added — the old one is finished as soon as the new one is started.
     */
    private fun rebindOrFinish(reason: String) {
        val specs = DisplayCatalog.specs(displayManager, Display.DEFAULT_DISPLAY)
        val from = launchedDisplayId
        val decision = CompanionDisplayRebind.decide(from, specs)
        val next = CompanionDisplayRebind.nextDisplay(from, specs)
        Log.i(DisplayReport.TAG, "companion-activity $reason: " + CompanionDisplayRebind.describe(decision, from, next))
        when (decision) {
            RebindDecision.KEEP -> Unit
            RebindDecision.MOVE -> if (next != null) relaunchOn(next.id) else finish()
            RebindDecision.RELEASE -> finish()
        }
    }

    /** Start a fresh panel on [displayId] and finish this one. */
    private fun relaunchOn(displayId: Int) {
        val mode = intent.getStringExtra(EXTRA_MODE)
            ?.let { name -> runCatching { SecondScreenMode.valueOf(name) }.getOrNull() }
            ?: SecondScreenMode.COMPANION
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
        val started = runCatching {
            startActivity(CompanionActivity.intent(this, displayId, mode), options.toBundle())
        }
        started.onFailure { Log.w(TAG, "could not re-acquire display $displayId", it) }
        // Finish either way: without a display this window has nowhere to be, and leaving it up
        // attached to a display that no longer exists is the black-panel bug this replaces.
        finish()
    }

    private fun registerSelf() {
        live.removeAll { it.get() == null || it.get()?.isDestroyed == true }
        if (live.none { it.get() === this }) live.add(WeakReference(this))
        // The window exists now, so the launch claim is no longer needed to hold the keeper back.
        claim.clear()
    }

    private fun unregisterSelf() {
        live.removeAll { it.get() == null || it.get() === this }
    }

    companion object {
        private const val TAG = "ColosseumDisplays"

        /** Display id the panel should be drawn on. */
        const val EXTRA_DISPLAY_ID = "dev.stonedmodder.colosseum.extra.DISPLAY_ID"

        /** [SecondScreenMode] name, so the panel starts on the face the player picked. */
        const val EXTRA_MODE = "dev.stonedmodder.colosseum.extra.MODE"

        /**
         * Application-scoped accessor for the live host.
         *
         * Strongly held on purpose: anything holding an `Activity` here would leak it, and the
         * contract is documented as application-scoped. A `WeakReference` would silently produce the
         * "companion unavailable" screen whenever the caller briefly dropped its own reference.
         */
        private var provider: (() -> CompanionHost)? = null

        /** Live instances, so the controller can see and close the panel it handed over. */
        private val live = mutableSetOf<WeakReference<CompanionActivity>>()

        /**
         * Called after any instance is destroyed, so [CompanionKeeper] can re-decide whether the
         * panel should still exist. Application-scoped by construction (the keeper installs it).
         */
        private var goneListener: (() -> Unit)? = null

        /**
         * A launch that has been asked for but has not produced an activity yet.
         *
         * Both the launcher's controller and the keeper build their intent through [intent], so
         * claiming here is the one place that covers every caller; see [PanelClaim] for why the
         * gap between `startActivity` and `onCreate` matters.
         */
        private val claim = PanelClaim()

        /** True while a panel launch is in flight (main thread, cheap). */
        fun isStarting(nowMillis: Long = android.os.SystemClock.elapsedRealtime()): Boolean =
            claim.isClaimed(nowMillis)

        /** Install (or clear) the destroy notification. Idempotent; the last install wins. */
        fun setGoneListener(listener: (() -> Unit)?) {
            goneListener = listener
        }

        /**
         * True when a panel is really on [displayId] (main thread).
         *
         * The controller uses this instead of trusting its own bookkeeping: an activity that
         * finished because its display went away must not block the next attempt to show the panel.
         */
        fun isLiveOn(displayId: Int): Boolean = live.any { ref ->
            val activity = ref.get() ?: return@any false
            !activity.isFinishing && !activity.isDestroyed && activity.launchedDisplayId == displayId
        }

        /** Close every fallback panel. Idempotent; safe from any thread. */
        fun closeAll() {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                closeAllNow()
            } else {
                Handler(Looper.getMainLooper()).post { closeAllNow() }
            }
        }

        private fun closeAllNow() {
            val alive = live.mapNotNull { it.get() }
                .filter { !it.isFinishing && !it.isDestroyed }
            live.removeAll { ref ->
                val activity = ref.get()
                activity == null || activity.isFinishing || activity.isDestroyed
            }
            alive.forEach { it.finish() }
        }

        /** Install the host provider. Idempotent; the last install wins. */
        fun install(provider: () -> CompanionHost) {
            this.provider = provider
        }

        /**
         * Where keys that reach the panel go.
         *
         * A process-wide hook rather than a parent-activity call: this activity is a top-level window
         * on its own display and has no owner to forward to. The game's activity (which owns the pad
         * during play) registers here if it wants stray keys; with `FLAG_NOT_FOCUSABLE` this is a
         * belt-and-braces path, not the normal one. Pass null to clear.
         */
        private var keySink: ((KeyEvent) -> Boolean)? = null

        /** Install (or clear) the key sink. Main thread; idempotent. */
        fun setKeySink(sink: ((KeyEvent) -> Boolean)?) {
            keySink = sink
        }

        /**
         * Capture whichever panel is live, for a script with no handle on the instance.
         *
         * Returns false when no panel is up (and calls [onDone] with the reason), so a caller can
         * distinguish "no panel" from "capture failed". Main thread only — `PixelCopy` and the
         * `live` set both are.
         */
        fun captureAnyPanelTo(file: File, onDone: (ok: Boolean, detail: String) -> Unit): Boolean {
            val activity = live.mapNotNull { it.get() }
                .firstOrNull { !it.isFinishing && !it.isDestroyed }
            if (activity == null) {
                onDone(false, "no panel")
                return false
            }
            activity.capturePanelTo(file, onDone)
            return true
        }

        /** Intent that opens the fallback panel on [displayId]. */
        fun intent(context: Context, displayId: Int, mode: SecondScreenMode): Intent =
            Intent(context, CompanionActivity::class.java).apply {
                putExtra(EXTRA_DISPLAY_ID, displayId)
                putExtra(EXTRA_MODE, mode.name)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                claim.claim(android.os.SystemClock.elapsedRealtime())
            }
    }
}

@Composable
private fun MissingHostNotice() {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(Dimens.companionPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap, Alignment.CenterVertically)
        ) {
            Text(
                text = "Companion unavailable",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "The launcher did not hand this screen a data source. Open Orre Launcher " +
                    "from the main screen and it will try again.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Start
            )
        }
    }
}
