package dev.stonedmodder.colosseum.display

import android.app.ActivityOptions
import android.app.Presentation
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.PixelCopy
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.stonedmodder.colosseum.core.CompanionHost
import dev.stonedmodder.colosseum.core.SecondScreenInfo
import dev.stonedmodder.colosseum.core.SecondScreenMode
import dev.stonedmodder.colosseum.core.ThemeMode
import dev.stonedmodder.colosseum.ui.companion.LocalCompanionMode
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

/**
 * Owns the companion window on a second display, and nothing else.
 *
 * **Why a [Presentation] and not a second activity.** A `Presentation` is a dialog whose window is
 * created on another display. It needs no manifest entry, no launch flags, and no task bookkeeping;
 * it dies with the owning activity, so the panel cannot outlive the launcher on the Thor's lower
 * screen after the app is closed. The measured AYN Thor lower panel carries `FLAG_PRESENTATION` and
 * accepts the dialog, so this is the normal path on that device. [CompanionActivity] is the
 * fallback for displays whose window manager refuses a dialog window, and it is also the handover
 * host for the case this controller cannot cover: the launcher activity stopping because the game's
 * own activity is now on display 0.
 *
 * **Why the display list is re-derived on every sync instead of cached.** `DisplayManager` gives no
 * stable ordering and hot-plug is a normal event on these handhelds: the Thor's "dual screen"
 * toggle removes and re-adds the lower display while the app keeps running. Every callback therefore
 * re-reads the displays, re-runs [SecondScreenPolicy.choose] and either keeps the existing window or
 * replaces it — the activity itself is never restarted, and `displays`/`chosen` always describe what
 * is on screen right now.
 *
 * All methods are main-thread only; [start] and [stop] are called from the activity's lifecycle.
 *
 * **It is not the only owner.** While the launcher is in front it is, but the game runs in another
 * activity of the same process, and the panel is wanted exactly then. [stop] hands the panel to
 * [CompanionActivity]; from that point [CompanionKeeper] — an object owned by the process, not by an
 * activity — keeps it alive and puts it back if it goes away. That split is why the panel can
 * survive the launcher stopping at all, and why [reshow] exists: the player's "Open second screen"
 * has to work whether this controller or the keeper currently owns the display.
 */
class SecondScreenController(
    private val activity: ComponentActivity,
    private val host: CompanionHost,
    private val content: @Composable (CompanionHost) -> Unit,
    private val modeProvider: () -> SecondScreenMode
) {

    private val displayManager: DisplayManager? =
        activity.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager

    private val mainHandler = Handler(Looper.getMainLooper())

    private val _displays = MutableStateFlow<List<SecondScreenInfo>>(emptyList())

    /** Every display the app can see, with the one the panel is on marked `active`. */
    val displays: StateFlow<List<SecondScreenInfo>> = _displays.asStateFlow()

    private val _chosen = MutableStateFlow<SecondScreenInfo?>(null)

    /** The display the companion belongs on, or null when there is none. */
    val chosen: StateFlow<SecondScreenInfo?> = _chosen.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)

    /** Player-facing reason the panel is not where it should be, e.g. a refused dialog. */
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private var presentation: Presentation? = null
    /**
     * Snapshot state, not a plain field: the panel's composition reads it through
     * [LocalCompanionMode], so a live mode switch must invalidate that composition.
     */
    private val modeOverride = mutableStateOf<SecondScreenMode?>(null)
    private var started = false

    /**
     * Displays that threw when a dialog was put on them. They stay out of the dialog retry path
     * until the display set changes, because retrying an identical window on every state update
     * would spin the window manager for as long as the app is open. While a display is refused the
     * policy answers [PanelAction.SHOW_ACTIVITY], which is what makes the fallback real.
     */
    private val refusedDisplays = mutableSetOf<Int>()

    /** Set when the activity fallback was used, so `active` is still truthful. */
    private var activityDisplayId: Int = SecondScreenPolicy.NO_DISPLAY

    /**
     * Set while the player has hidden the panel from the launcher's second-screen card.
     *
     * Distinct from the settings mode on purpose: OFF is a durable preference ("I never want a
     * second screen"), this is "not now" — it is cleared by [reshow], by a mode change, and by the
     * launcher coming back to the front, so a hide can never outlive the moment the player asked
     * for it. It also suppresses the handover on [stop], otherwise starting the game would undo the
     * hide the player just made.
     */
    private var hidden = false

    /** Last enumeration, so a hot-plug can be compared against what was there before. */
    private var lastSpecs: List<DisplaySpec> = emptyList()

    /** Signature of the last logged topology, so the diagnostic is not repeated every callback. */
    private var lastLoggedTopology: String = ""

    /** Scope for the settings-mode watcher; alive only between [start] and [stop]. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var modeJob: Job? = null

    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = onDisplaysChanged("added $displayId")

        override fun onDisplayRemoved(displayId: Int) = onDisplaysChanged("removed $displayId")

        override fun onDisplayChanged(displayId: Int) = onDisplaysChanged("changed $displayId")
    }

    /** Register for display hot-plug and show the panel if the settings ask for it. Idempotent. */
    fun start() {
        if (started) return
        started = true
        // A launcher appearance ends any "not now" hide: the player is back at the controls, and
        // the panel must be there for the game they are about to start.
        hidden = false
        runCatching { displayManager?.registerDisplayListener(listener, mainHandler) }
            .onFailure { Log.w(TAG, "Display listener unavailable", it) }
        // The settings screen persists the mode instead of calling setMode(); without this watcher
        // a switch to OFF (or to another face) would only take effect on the next display event.
        modeJob?.cancel()
        modeJob = scope.launch {
            host.repository.state
                .map { it.settings.secondScreenMode }
                .distinctUntilChanged()
                .collect { sync() }
        }
        sync(forceLog = true)
    }

    /**
     * Tear the panel down and stop listening. Safe to call twice; called from `onStop`.
     *
     * When the launcher is stopping because the game's activity has taken display 0, the dialog's
     * owner is going away and the panel would die with it. The repository already knows a game was
     * started ([LauncherState.gameRunning]), so in exactly that case the panel is handed to
     * [CompanionActivity] — an activity on the second display with no dependency on this window —
     * before the dialog is dismissed. Any other stop (home, another app, rotation) takes the panel
     * down with the launcher instead of leaving a stale window behind.
     */
    fun stop() {
        val wasStarted = started
        started = false
        modeJob?.cancel()
        modeJob = null
        if (wasStarted) runCatching { displayManager?.unregisterDisplayListener(listener) }
        val handover = if (wasStarted) handoverDisplay() else null
        dismissPresentation()
        if (handover != null) {
            ensureFallbackOn(handover)
            activityDisplayId = handover.id
        } else if (wasStarted) {
            CompanionActivity.closeAll()
            activityDisplayId = SecondScreenPolicy.NO_DISPLAY
        }
        _displays.value = _displays.value.map { it.copy(active = false) }
        _chosen.value = _chosen.value?.copy(active = false)
    }

    /**
     * Switch modes without touching the activity.
     *
     * The override wins over [modeProvider] from here on: switching to OFF must take effect even
     * though the settings flow has not been re-read yet, and switching back must restore the panel
     * immediately rather than on the next recomposition.
     */
    fun setMode(mode: SecondScreenMode) {
        hidden = false
        modeOverride.value = mode
        sync()
    }

    /**
     * Put the panel back now, on the player's request.
     *
     * The policy is re-run rather than forcing a window: if the display is gone, or the mode is OFF,
     * the honest answer is still "no panel", and the caller can say why. Two things are deliberately
     * different from the automatic path, though: every previously refused display is retried once
     * (a refusal was about one window in one state, and the player asking is new information), and
     * an existing fallback activity on the target display is kept rather than replaced, so pressing
     * the button never flashes a window off and on again.
     */
    fun reshow() {
        _lastError.value = null
        hidden = false
        if (!started) {
            _lastError.value = "The second screen is not ready yet"
            return
        }
        refusedDisplays.clear()
        sync(forceLog = true)
        if (SecondScreenPolicy.choose(lastSpecs).let { it == null || !SecondScreenPolicy.shouldShow(effectiveMode(), it) }) {
            _lastError.value = if (effectiveMode() == SecondScreenMode.OFF) {
                "The second screen is switched off in Settings"
            } else {
                "No second display is attached"
            }
        }
    }

    /**
     * Take the panel down until the player asks for it again ([reshow]).
     *
     * Both hosts are closed: the dialog this controller may own and any fallback activity on the
     * display, because the player pressed "hide" without knowing which of the two is drawing.
     */
    fun hide() {
        hidden = true
        dismissPresentation()
        CompanionActivity.closeAll()
        activityDisplayId = SecondScreenPolicy.NO_DISPLAY
        _lastError.value = null
        publish(lastSpecs, activeId = null)
    }

    /**
     * Fallback for a display that refused a `Presentation`: launch [CompanionActivity] on it with
     * `ActivityOptions.setLaunchDisplayId`.
     *
     * The panel is then owned by that activity, so this controller stops trying to put a dialog
     * there and marks the display as active; the fallback activity finishes itself when its display
     * disappears, when the second screen is switched off in settings, or when this controller takes
     * the panel back with a dialog.
     */
    fun showOnDisplayViaActivity(displayId: Int) {
        if (displayId == SecondScreenPolicy.NO_DISPLAY) {
            _lastError.value = "No display selected for the companion panel"
            return
        }
        dismissPresentation()
        launchCompanion(displayId)
    }

    /**
     * Copies the companion panel's current pixels to [file] as a PNG.
     *
     * On dual-screen handhelds the second display is not part of the primary framebuffer, so
     * `adb screencap` returns the main screen — this is the only way to prove from a script that the
     * panel really renders on the Thor's lower screen. PixelCopy photographs the panel's own window
     * surface, so the file shows what the player sees, tab and scroll position included.
     *
     * [onDone] is called exactly once, on the main thread, and never with an exception: a failed
     * capture is reported as `ok = false` with a reason.
     */
    fun capturePanelTo(file: File, onDone: (ok: Boolean, detail: String) -> Unit) {
        val shown = presentation
        val window = shown?.takeIf { it.isShowing }?.window
        if (window == null) {
            onDone(false, "no panel")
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
                        if (written) "${width}x$height saved to ${file.name}" else "could not write ${file.name}"
                    )
                }
            }
            try {
                PixelCopy.request(window, bitmap, listener, mainHandler)
            } catch (e: RuntimeException) {
                bitmap.recycle()
                onDone(false, "pixel copy refused: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    /**
     * Capture the panel to a timestamped `panel-*.png` inside [dir].
     *
     * Same mechanism as [capturePanelTo], with the file named for the run so two captures in one
     * session are both kept. `screencap -d 4` returns 0 bytes here (the panel carries
     * `FLAG_SECURE`), so this is the only capture path that shows what the panel actually rendered.
     */
    fun capturePanel(dir: File, onDone: (file: File?, detail: String) -> Unit) {
        val file = PanelCapture.fileIn(dir, System.currentTimeMillis())
        capturePanelTo(file) { ok, detail -> onDone(if (ok) file else null, detail) }
    }

    // Window handling ---------------------------------------------------------

    /** Every display callback funnels through here: compare, forget stale failures, re-sync. */
    private fun onDisplaysChanged(reason: String) {
        if (!started) return
        val current = DisplayCatalog.specs(displayManager, hostDisplayId())
        // The dialog's display may have just gone away (the Thor's dual-screen toggle, a custom ROM
        // dropping the second screen mid-session). Re-acquire deliberately: decide whether to keep
        // the window where it is, move it, or let it go — and drop it now so the sync below puts it
        // on the new display instead of leaving a window attached to nothing.
        val shownId = presentation?.takeIf { it.isShowing }?.display?.displayId
            ?: SecondScreenPolicy.NO_DISPLAY
        if (shownId != SecondScreenPolicy.NO_DISPLAY) {
            val decision = CompanionDisplayRebind.decide(shownId, current)
            Log.i(
                DisplayReport.TAG,
                CompanionDisplayRebind.describe(
                    decision,
                    shownId,
                    CompanionDisplayRebind.nextDisplay(shownId, current)
                )
            )
            if (decision != RebindDecision.KEEP) dismissPresentation()
        }
        val kept = SecondScreenPolicy.retainedRefusals(lastSpecs, current, refusedDisplays)
        if (kept != refusedDisplays) {
            Log.i(
                DisplayReport.TAG,
                "display $reason: refusals ${refusedDisplays.sorted()} -> ${kept.sorted()}"
            )
            refusedDisplays.clear()
            refusedDisplays += kept
        }
        if (activityDisplayId != SecondScreenPolicy.NO_DISPLAY &&
            current.none { it.id == activityDisplayId }
        ) {
            // The fallback activity's own display is gone; so is that activity.
            activityDisplayId = SecondScreenPolicy.NO_DISPLAY
        }
        Log.i(DisplayReport.TAG, "display $reason -> ${current.size} display(s)")
        lastSpecs = current
        sync(forceLog = true)
    }

    /**
     * Bring the windows in line with the current mode and display set.
     *
     * Deliberately tolerant: no display, a display that vanished between the query and `show()`, an
     * activity that is already finishing — all of them end in "no panel, an explanation in
     * [lastError]", never in a crash.
     */
    private fun sync(forceLog: Boolean = false) {
        if (!started) return
        if (activity.isFinishing || activity.isDestroyed) {
            dismissPresentation()
            return
        }
        val specs = DisplayCatalog.specs(displayManager, hostDisplayId())
        lastSpecs = specs
        val mode = effectiveMode()
        val target = SecondScreenPolicy.choose(specs)
            .takeIf { !hidden && SecondScreenPolicy.shouldShow(mode, it) }
        logTopologyIfChanged(specs, forceLog)

        val showingId = presentation?.takeIf { it.isShowing }?.display?.displayId
            ?: SecondScreenPolicy.NO_DISPLAY
        val fallbackId = liveFallbackId()
        val action = SecondScreenPolicy.panelAction(
            mode = mode,
            target = target,
            showingDisplayId = showingId,
            fallbackDisplayId = fallbackId,
            refusedDisplayIds = refusedDisplays
        )
        when (action) {
            PanelAction.KEEP -> Unit
            PanelAction.DISMISS -> {
                dismissPresentation()
                if (fallbackId != SecondScreenPolicy.NO_DISPLAY) {
                    CompanionActivity.closeAll()
                    activityDisplayId = SecondScreenPolicy.NO_DISPLAY
                }
            }
            PanelAction.SHOW_PRESENTATION -> {
                // Only one panel may exist: a fallback activity on any display goes first.
                if (fallbackId != SecondScreenPolicy.NO_DISPLAY) {
                    CompanionActivity.closeAll()
                    activityDisplayId = SecondScreenPolicy.NO_DISPLAY
                }
                val spec = target
                if (spec != null && !showPresentation(spec)) {
                    // A dialog was refused (or the display vanished): take the policy's next answer
                    // immediately rather than waiting for another display callback.
                    launchCompanion(spec.id)
                }
            }
            PanelAction.SHOW_ACTIVITY -> {
                if (fallbackId != SecondScreenPolicy.NO_DISPLAY && fallbackId != target?.id) {
                    CompanionActivity.closeAll()
                    activityDisplayId = SecondScreenPolicy.NO_DISPLAY
                }
                target?.let { launchCompanion(it.id) }
            }
        }
        val targetId = target?.id
        val live = presentation?.isShowing == true ||
            (activityDisplayId != SecondScreenPolicy.NO_DISPLAY && activityDisplayId == targetId)
        publish(specs, activeId = targetId?.takeIf { live })
    }

    /** Draw the companion dialog on [target]. Returns false when the window manager refused it. */
    private fun showPresentation(target: DisplaySpec): Boolean {
        dismissPresentation()
        val display = displayManager?.getDisplay(target.id) ?: return false
        val backgroundColor = windowBackgroundColor()
        val view = buildContentView()
        val dialog = CompanionPresentation(activity, display, backgroundColor).apply {
            setCanceledOnTouchOutside(false)
            window?.let { window ->
                window.setBackgroundDrawable(ColorDrawable(backgroundColor))
                // FLAG_NOT_FOCUSABLE is the whole reason the panel is usable during play: the lower
                // panel shares its input group with the pad, so a focusable window there takes the
                // controller away from the game the moment a thumb lands on it. The flag does not
                // affect onTouchEvent, which is how the panel's own buttons work.
                window.addFlags(CompanionWindowPolicy.PANEL_FLAGS)
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                window.setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT
                )
                WindowCompat.setDecorFitsSystemWindows(window, false)
                WindowInsetsControllerCompat(window, window.decorView).apply {
                    hide(WindowInsetsCompat.Type.systemBars())
                    systemBarsBehavior =
                        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
                Log.i(
                    DisplayReport.TAG,
                    "panel window flags=" + CompanionWindowPolicy.describe(window.attributes.flags) +
                        " takesFocus=" + CompanionWindowPolicy.takesGamepadFocus(window.attributes.flags)
                )
            }
            setContentView(view)
        }
        return try {
            dialog.show()
            presentation = dialog
            _lastError.value = null
            true
        } catch (e: WindowManager.InvalidDisplayException) {
            // The display went away (Thor toggle) or is not accessible to this app. Record it,
            // report it, and leave the launcher usable on the main screen.
            refusedDisplays += target.id
            _lastError.value = "The second screen refused the panel"
            Log.w(TAG, "Display ${target.id} refused the presentation", e)
            runCatching { dialog.dismiss() }
            false
        } catch (e: RuntimeException) {
            // BadTokenException when the activity is finishing, and OEM variants of the same.
            refusedDisplays += target.id
            _lastError.value = "The second screen refused the panel"
            Log.w(TAG, "Could not show the companion panel on display ${target.id}", e)
            runCatching { dialog.dismiss() }
            false
        }
    }

    /** Launch the activity fallback on [displayId] and record it as the panel's home. */
    private fun launchCompanion(displayId: Int) {
        val intent = CompanionActivity.intent(activity, displayId, effectiveMode())
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(displayId)
        try {
            activity.startActivity(intent, options.toBundle())
            activityDisplayId = displayId
            refusedDisplays += displayId
            _lastError.value = null
        } catch (e: ActivityNotFoundException) {
            _lastError.value = "This device cannot open a window on that display"
            Log.w(TAG, "No activity can be launched on display $displayId", e)
        } catch (e: SecurityException) {
            _lastError.value = "The system refused a window on that display"
            Log.w(TAG, "Display $displayId refused the companion activity", e)
        } catch (e: RuntimeException) {
            _lastError.value = "The second screen refused the panel"
            Log.w(TAG, "Display $displayId refused the companion activity", e)
        }
    }

    /** The display the panel should move to when the launcher stops for a running game. */
    private fun handoverDisplay(): DisplaySpec? {
        if (activity.isFinishing || activity.isDestroyed || activity.isChangingConfigurations) return null
        if (!host.repository.state.value.gameRunning) return null
        if (hidden) return null
        if (effectiveMode() == SecondScreenMode.OFF) return null
        val specs = lastSpecs.ifEmpty { DisplayCatalog.specs(displayManager, hostDisplayId()) }
        return SecondScreenPolicy.choose(specs)
    }

    private fun ensureFallbackOn(target: DisplaySpec) {
        if (CompanionActivity.isLiveOn(target.id)) return
        launchCompanion(target.id)
    }

    private fun dismissPresentation() {
        val current = presentation ?: return
        presentation = null
        runCatching {
            current.setOnDismissListener(null)
            current.dismiss()
        }
    }

    /**
     * The panel's Compose host.
     *
     * The activity's context is used rather than the dialog's, so `LocalContext` inside the panel is
     * the real activity: the theme wrapper in [ColosseumTheme] casts it to `Activity`, and panel
     * content that resolves resources behaves exactly as it does in the main window. The three view
     * tree owners are installed by hand because a `Presentation` window has no `ComponentActivity`
     * behind it to supply them.
     */
    private fun buildContentView(): ComposeView = ComposeView(activity).apply {
        setViewTreeLifecycleOwner(activity)
        setViewTreeSavedStateRegistryOwner(activity)
        setViewTreeViewModelStoreOwner(activity)
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool
        )
        setContent {
            // Read once per composition, not per frame: the theme only changes when the player
            // changes it, and the panel must not swap colours mid-tap.
            val state by host.repository.state.collectAsState()
            ColosseumTheme(mode = state.settings.theme) {
                // The live mode is published so the panel content can follow a setMode() switch
                // without the activity (or the display) being recreated.
                CompositionLocalProvider(LocalCompanionMode provides effectiveMode()) {
                    content(host)
                }
            }
        }
    }

    // Display queries ---------------------------------------------------------

    private fun publish(specs: List<DisplaySpec>, activeId: Int? = null) {
        _displays.value = specs.map { spec ->
            SecondScreenPolicy.toInfo(
                spec = spec,
                active = spec.id == activeId,
                refreshHz = refreshRateOf(spec.id)
            )
        }
        _chosen.value = SecondScreenPolicy.choose(specs)?.let { spec ->
            SecondScreenPolicy.toInfo(
                spec = spec,
                active = spec.id == activeId,
                refreshHz = refreshRateOf(spec.id)
            )
        }
    }

    private fun refreshRateOf(displayId: Int): Float =
        displayManager?.getDisplay(displayId)?.refreshRate ?: SecondScreenPolicy.DEFAULT_REFRESH_HZ

    private fun hostDisplayId(): Int =
        activity.display?.displayId ?: Display.DEFAULT_DISPLAY

    private fun effectiveMode(): SecondScreenMode = modeOverride.value ?: modeProvider()

    /** The fallback activity's display, but only while it is really alive. */
    private fun liveFallbackId(): Int {
        val id = activityDisplayId
        if (id == SecondScreenPolicy.NO_DISPLAY) return SecondScreenPolicy.NO_DISPLAY
        return if (CompanionActivity.isLiveOn(id)) id else SecondScreenPolicy.NO_DISPLAY
    }

    /**
     * Log the topology when it differs from the last log, or when [force]. The signature includes
     * geometry, state and kind, so a rotation or a mode change is captured but a no-op callback is
     * not repeated.
     */
    private fun logTopologyIfChanged(specs: List<DisplaySpec>, force: Boolean) {
        val signature = topologySignature(specs)
        if (!force && signature == lastLoggedTopology) return
        lastLoggedTopology = signature
        DisplayCatalog.logTopology(displayManager, hostDisplayId(), note = "sync")
    }

    private fun topologySignature(specs: List<DisplaySpec>): String =
        specs.sortedBy { it.id }.joinToString("|") {
            "${it.id}:${it.widthPx}x${it.heightPx}@${it.densityDpi}:${it.stateOn}:${it.kind}"
        }

    /**
     * Window background, set before the first frame so the panel never flashes white on a dark
     * launcher. Mirrors `Theme.kt`'s background values; reading them from Compose would be a frame
     * too late, which is exactly the frame that flashes.
     */
    private fun windowBackgroundColor(): Int {
        val night = when (host.repository.state.value.settings.theme) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            ThemeMode.SYSTEM -> (activity.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
        return if (night) 0xFF0E1016.toInt() else 0xFFF7F8FC.toInt()
    }

    /**
     * The dialog itself. `onStop` drops the controller's reference so a panel the system tore down
     * (display removed while the app was in the background) cannot leave a stale `isShowing` behind
     * and block the next `sync()` from recreating it.
     */
    private inner class CompanionPresentation(
        context: Context,
        display: Display,
        private val background: Int
    ) : Presentation(context, display) {

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            window?.setBackgroundDrawable(ColorDrawable(background))
        }

        /**
         * Hand a key that reached this window to the host activity.
         *
         * A not-focusable window should never see a key, but three cases do deliver one — the frame
         * before the flag takes effect, a vendor ROM that ignores it, and a key that arrived while
         * the panel was briefly the only window on its display. Dropping those would make the pad
         * look dead; forwarding them to the activity that owns this dialog puts them back on the path
         * the game already reads. Back is never forwarded: on the panel it is "close the menu", and a
         * stray Back reaching the game would quit it.
         */
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            val hostAlive = !activity.isFinishing && !activity.isDestroyed
            if (CompanionWindowPolicy.forwardsKey(event.keyCode, hostAlive) &&
                activity.dispatchKeyEvent(event)
            ) {
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        override fun onStop() {
            super.onStop()
            if (presentation === this) presentation = null
        }
    }

    private companion object {
        const val TAG = "ColosseumDisplays"
    }
}
