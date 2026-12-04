package dev.stonedmodder.colosseum

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.stonedmodder.colosseum.core.CompanionCommand
import dev.stonedmodder.colosseum.core.LaunchResult
import dev.stonedmodder.colosseum.core.LogLevel
import dev.stonedmodder.colosseum.core.SaveSlot
import dev.stonedmodder.colosseum.core.SecondScreenMode
import dev.stonedmodder.colosseum.core.StartPage
import dev.stonedmodder.colosseum.core.data.AppContainer
import dev.stonedmodder.colosseum.core.diagnostics.CrashReport
import dev.stonedmodder.colosseum.core.diagnostics.CrashReports
import dev.stonedmodder.colosseum.core.diagnostics.DurableCrashStore
import dev.stonedmodder.colosseum.core.diagnostics.DiagnosticsExporter
import dev.stonedmodder.colosseum.core.diagnostics.LogcatCrashSource
import dev.stonedmodder.colosseum.core.report.ReportSender
import dev.stonedmodder.colosseum.core.install.InstallOutcome
import dev.stonedmodder.colosseum.display.CompanionReopenAffordance
import dev.stonedmodder.colosseum.display.SecondScreenController
import dev.stonedmodder.colosseum.pokedex.DiscFileBridge
import dev.stonedmodder.colosseum.ui.diagnostics.DiagnosticsScreen
import dev.stonedmodder.colosseum.ui.main.PokedexScreen
import dev.stonedmodder.colosseum.ui.main.UIActions
import dev.stonedmodder.colosseum.ui.main.WideScreen
import dev.stonedmodder.colosseum.ui.nav.ShellKeyRouter
import dev.stonedmodder.colosseum.ui.nav.ShellKeys
import dev.stonedmodder.colosseum.ui.nav.ShellLayout
import dev.stonedmodder.colosseum.ui.nav.ShellNavHost
import dev.stonedmodder.colosseum.ui.nav.ShellNavigator
import dev.stonedmodder.colosseum.ui.nav.ShellRoute
import dev.stonedmodder.colosseum.ui.theme.ColosseumTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

/**
 * The launcher window, and the owner of everything platform-shaped: the SAF pickers, the second
 * screen, and the one [AppContainer] the whole process shares.
 *
 * The screens take state and callbacks only (see `ui/main`), so this class is where Android meets
 * the app: a picker result becomes a repository call, a settings change reaches the companion
 * panel, and a tap on the bottom screen arrives as a [CompanionCommand].
 */
class MainActivity : ComponentActivity() {

    private val container by lazy { AppContainer.init(this) }
    private val repository get() = container.repository

    /**
     * The navigation shell's back stack.
     *
     * Created here rather than inside `setContent` because three things outside the composition
     * have to move it: the launch intent (`--es page SAVES`), the second screen's remote control,
     * and the hardware back key. It is snapshot state, so the shell still recomposes when it moves.
     */
    private lateinit var nav: ShellNavigator

    /**
     * The bridge the shell installs its B/Start handler into, so `dispatchKeyEvent` can route those
     * buttons before any screen sees them — including when nothing at all is focused.
     */
    private val shellKeys = ShellKeyRouter()

    /** Set when the player taps Export, consumed by the document creator's result. */
    private var pendingExport: SaveSlot? = null

    /** When R1 went down, and whether this hold has already flipped the layout. */
    private var r1Down = false
    private var r1DownAt = 0L
    private var r1LongPressFired = false

    private lateinit var secondScreen: SecondScreenController

    /**
     * The process-level panel guardian. It is owned by the container, not by this activity, so it
     * keeps working while the game has the foreground; this activity only tells it whether the
     * launcher is in front and forwards the player's explicit open/hide requests.
     */
    private val keeper get() = container.companionKeeper

    /** A reopen requested before [onStart], e.g. by the `--ez reopen-companion` test hook. */
    private var pendingReopen = false

    /**
     * The last [LaunchResult] this session produced.
     *
     * Held here rather than on the repository because it is a UI concern: Diagnostics needs to show
     * what Play just did, including a failure that never made the game "running". Cleared only when
     * the process dies — a player who failed once and opens Diagnostics ten minutes later still
     * wants that outcome in the report.
     */
    @Volatile
    private var lastLaunch: LaunchResult? = null

    /** Posts a diagnostics report to the developer. No account is involved on either end. */
    private val reportSender by lazy { ReportSender() }

    /**
     * The newest native crash, read once per process.
     *
     * Loaded in [onCreate] on an IO thread rather than inside the composition: scanning logcat is a
     * few milliseconds of file reading that must not run on the first frame, and the value only
     * changes when the game dies, which always means a fresh process anyway.
     */
    @Volatile
    private var crashReport: CrashReport? = null

    /**
     * `.iso`, `.gcm` and `.ciso` have no registered MIME type on Android, so the picker opens wide
     * and the format is judged by the file's own header afterwards — which is the only honest
     * check, since a provider may hand over any name it likes.
     */
    private val discMimes = arrayOf("application/octet-stream", "application/x-iso9660-image", "*/*")

    private val chooseDisc = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch { repository.pickDisc(uri.toString()) }
    }

    private val importSaves = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        lifecycleScope.launch { repository.importSaves(uris.map(Uri::toString)) }
    }

    /**
     * A native core arrives as either a build archive or the bare library. Both are opened wide:
     * the launcher decides from the file's own bytes (zip magic, then the ELF header), never from
     * the name a provider handed over.
     */
    private val coreMimes = arrayOf(
        "application/zip",
        "application/x-zip-compressed",
        "application/octet-stream",
        "*/*"
    )

    private val installCore = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val outcome = repository.installNativeCore(uri.toString())
            if (outcome is InstallOutcome.Refused) {
                // The repository already logged it; this keeps the refusal in front of the player
                // even if the log console is on another page.
                repository.log(LogLevel.WARN, outcome.message)
            }
        }
    }

    private val exportSave = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val slot = pendingExport
        pendingExport = null
        if (uri == null || slot == null) return@registerForActivityResult
        lifecycleScope.launch {
            runCatching { repository.exportSave(slot.id, uri.toString()) }
                .onSuccess { repository.log(LogLevel.INFO, it) }
                .onFailure { repository.log(LogLevel.ERROR, it.message ?: "The save could not be written.") }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        nav = ShellNavigator(start = startRoute(intent) ?: ShellRoute.Play)
        // A recreate returns the player to the page they were on; a key from an older build is
        // dropped by restore() rather than crashing, and the start route stands.
        savedInstanceState?.getStringArrayList(STATE_ROUTES)?.let { nav.restore(it) }
        nav.onRouteChanged = ::rememberPage

        pendingReopen = intent.getBooleanExtra(EXTRA_REOPEN_COMPANION, false)
        lifecycleScope.launch { repository.refresh() }
        lifecycleScope.launch(Dispatchers.IO) {
            crashReport = runCatching {
                val store = DurableCrashStore(filesDir)
                val fromLogcat = CrashReports.latest(LogcatCrashSource())
                if (fromLogcat != null) {
                    store.save(fromLogcat)
                    fromLogcat
                } else {
                    // Process died with the previous crash; logcat may have rotated. The file is
                    // whatever we managed to cache the last time Diagnostics (or a cold start)
                    // still saw the block.
                    CrashReports.latest(store.asSource())
                }
            }.getOrNull()
        }

        secondScreen = SecondScreenController(
            activity = this,
            host = container,
            modeProvider = { repository.state.value.settings.secondScreenMode }
        )

        setContent {
            val state by repository.state.collectAsState()
            val lines by container.log.lines.collectAsState()
            val display by secondScreen.chosen.collectAsState()
            val bridge = rememberDiscBridge()
            // Same frame decision as the shell, so the Pokédex splits its panes exactly when the
            // launcher shows its rail — including when the layout is forced wide on a phone.
            val twoPane = ShellLayout.resolve(
                mode = state.settings.wideScreen,
                widthDp = LocalConfiguration.current.screenWidthDp,
                heightDp = LocalConfiguration.current.screenHeightDp,
                hasSecondScreen = display != null
            ).rail

            Box(Modifier.fillMaxSize()) {
                // Computed in the Box scope, then handed into the themed tree: the pill must be
                // positioned by the Box but painted with the app's theme, not Material's default.
                val affordanceModifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)

                ColosseumTheme(state.settings.theme) {
                    ShellNavHost(
                        state = state,
                        log = lines,
                        actions = actions(),
                        secondScreen = display,
                        navigator = nav,
                        keyRouter = shellKeys,
                        pokedexContent = {
                            PokedexScreen(
                                bridge = bridge,
                                twoPane = twoPane,
                                modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp)
                            )
                        },
                        diagnosticsContent = {
                            DiagnosticsScreen(
                                state = state,
                                log = lines,
                                crash = crashReport,
                                lastLaunch = lastLaunch,
                                onBack = { nav.back() },
                                onShare = { report ->
                                    val export = DiagnosticsExporter.export(this@MainActivity, report)
                                    startActivity(DiagnosticsExporter.chooser(export.intent))
                                },
                                onCopy = { report ->
                                    DiagnosticsExporter.copyToClipboard(this@MainActivity, report)
                                },
                                onSendReport = { report ->
                                    val crash = crashReport
                                    val launch = lastLaunch
                                    val summary = buildString {
                                        append("Orre Launcher ").append(state.appVersion.ifBlank { "?" })
                                        state.disc?.let { append(" · ").append(it.gameId) }
                                        append(" · ").append(android.os.Build.MANUFACTURER)
                                        append(' ').append(android.os.Build.MODEL)
                                        if (crash != null) {
                                            append(" · CRASH ").append(crash.signal.signalName)
                                        } else {
                                            append(" · no crash")
                                        }
                                        launch?.let {
                                            append(" · launch: ")
                                            append(if (it.ok) "ok" else it.route.ifBlank { "failed" })
                                        }
                                    }
                                    reportSender.send(
                                        report = report,
                                        summary = summary,
                                        filename = "orre-diagnostics-${state.appVersion.ifBlank { "build" }}.txt"
                                    )
                                }
                            )
                        }
                    )

                    // The way back to the second screen. Drawn over the shell, on the right edge,
                    // so it is reachable from every page — the panel can disappear while the player
                    // is on Settings just as easily as on Play, and hunting for the control is how
                    // the panel stayed lost before. Hidden when no second display exists.
                    CompanionReopenAffordance(
                        displayLabel = display?.label,
                        live = display?.active == true,
                        onOpen = ::openSecondScreen,
                        onHide = {
                            // Both owners: the keeper's decision (process-wide) and the
                            // controller's window (launcher-local). Whichever is drawing right now,
                            // the panel goes away, and "Open" brings it back.
                            keeper.dismiss()
                            secondScreen.hide()
                        },
                        modifier = affordanceModifier
                    )
                }
            }

            // A long texture download must not be interrupted by the screen turning off.
            val keepAwake = state.settings.keepAwake && state.task.running
            LaunchedEffect(keepAwake) {
                if (keepAwake) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
        }

        collectCompanionCommands()
        capturePanelIfAsked()
        launchDiscIfAsked()
        previewTouchPadIfAsked()
    }

    override fun onStart() {
        super.onStart()
        // Tell the keeper first, before it is running: it is inert while the launcher is visible,
        // and this ordering means the `start()` on the next line cannot decide to launch a panel
        // behind the window the controller is about to draw.
        keeper.setLauncherVisible(true)
        // Idempotent: re-arms the keeper if this activity is being recreated after a destroy that
        // was not a finish (the process kept the container, but onDestroy stopped the watcher).
        keeper.start()
        secondScreen.start()
        if (pendingReopen) {
            pendingReopen = false
            openSecondScreen()
        }
    }

    override fun onStop() {
        secondScreen.stop()
        // The launcher is going away — because the game's activity now owns the main screen, or
        // because the player left the app. Either way the panel stops having a launcher to live in,
        // so the process-level keeper takes over and re-shows it if the decision says it belongs on
        // screen. This is the call that makes the panel survive the game starting.
        //
        // Not when this is a real close or a configuration change: a panel launched on the way out
        // would outlive the app, and a panel launched during a recreate would be torn down again a
        // frame later. onDestroy stops the keeper in the first case and onStart re-arms it in the
        // second.
        if (!isFinishing && !isChangingConfigurations) keeper.setLauncherVisible(false)
        // A hold that is still down when the window goes away loses its ACTION_UP; clearing it here
        // stops the next tap being read as the tail of that hold and flipping the layout instantly.
        r1Down = false
        r1LongPressFired = false
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing) {
            // A real close, not a recreation: stop watching displays, or the keeper would put a
            // panel on the second screen for an app the player just left.
            keeper.stop()
        }
        super.onDestroy()
    }

    /**
     * The back stack survives a rotation or a process death on the handheld.
     *
     * Written as route keys, so a build that no longer has a route simply drops it on restore
     * instead of failing to find it — the shell then opens on its start route.
     */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::nav.isInitialized) outState.putStringArrayList(STATE_ROUTES, nav.savedKeys())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        startRoute(intent)?.let { nav.selectTab(it) }
        if (intent.getBooleanExtra(EXTRA_REOPEN_COMPANION, false)) openSecondScreen()
        capturePanelIfAsked()
    }

    /**
     * Put the companion back on the second screen, from the launcher.
     *
     * Two steps on purpose: the keeper clears a previous "hidden by the player" state (and keeps
     * the process-level view of the panel truthful), and the controller re-runs the display policy
     * for the launcher's own window. Whichever of them owns the display does the drawing; the
     * player gets a panel either way.
     */
    private fun openSecondScreen() {
        keeper.requestShow()
        // "Open" has to open something: an OFF mode is the one state where the panel is absent by
        // design, and leaving the player at a button that can only refuse is the same dead end this
        // change exists to remove. Switching the mode back on is what the words on the button mean;
        // the settings screen shows the new value immediately because the mode is persisted too.
        if (repository.state.value.settings.secondScreenMode == SecondScreenMode.OFF) {
            secondScreen.setMode(SecondScreenMode.COMPANION)
            lifecycleScope.launch {
                repository.updateSettings { it.copy(secondScreenMode = SecondScreenMode.COMPANION) }
            }
        }
        secondScreen.reshow()
        val error = secondScreen.lastError.value
        if (error != null) {
            repository.log(LogLevel.WARN, "Second screen: $error")
        } else {
            repository.log(LogLevel.INFO, "Second screen: panel opened from the launcher.")
        }
    }

    /**
     * The layout hotkey, taken before the view hierarchy sees it.
     *
     * F11 covers a keyboard (a docked Thor, or a desktop-mode window), Menu covers the handheld's own
     * buttons, and R1 covers a gamepad — held rather than tapped, because R1 is also a natural
     * confirm/back button on a pad and a stray press must not redraw the window underneath the
     * player.
     *
     * Intercepted at dispatch, not only in [onKeyDown], because a focused Compose control can take a
     * key press first: doing it here means the hotkey behaves identically whether focus is on a
     * button, a list or nothing at all. [onKeyDown] handles the same keys for the one path dispatch
     * does not cover (a child view handing an unconsumed key back to the activity).
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (handleLayoutKey(event)) return true
        if (handleShellKey(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (handleLayoutKey(event)) return true
        return super.onKeyDown(keyCode, event)
    }

    /**
     * The shell's buttons: A, B and Start, dealt with before the focused screen.
     *
     * A modifier on each card can only handle the button pressed *on* it, so B and Start have no
     * target to hang off — Start must reach Settings from a page with nothing focused, and B must
     * pop the stack from a text field that would otherwise eat the press. Claiming them here is the
     * skill's "route buttons centrally, not only on the focused item" rule, and it means every
     * screen added later gets the behaviour without writing a key handler of its own.
     *
     * A is the one button with a focused target, so it is not intercepted — it is *translated*:
     * Compose's `clickable` activates on DPAD_CENTER and ENTER, and a pad reports KEYCODE_BUTTON_A,
     * which it does not listen for. Rewriting A into a d-pad centre and re-dispatching runs the
     * platform's own activation path, so nothing in the app has to reimplement "press A".
     */
    private fun handleShellKey(event: KeyEvent): Boolean {
        ShellKeys.confirmTranslation(event.keyCode)?.let { translated ->
            val synthetic = KeyEvent(
                event.downTime,
                event.eventTime,
                event.action,
                translated,
                event.metaState
            )
            return super.dispatchKeyEvent(synthetic)
        }
        if (!ShellKeys.isShellButton(event.keyCode)) return false
        val command = ShellKeys.commandFor(event.keyCode, event.action, event.repeatCount) ?: return false
        // False means the shell had nowhere to go (B at the root): the key falls through and the
        // platform closes the app, which is what B means there.
        return shellKeys.dispatch(command)
    }

    /** True when [event] was one of the layout keys and has been dealt with. */
    private fun handleLayoutKey(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        val isR1 = keyCode == KeyEvent.KEYCODE_BUTTON_R1
        if (!isR1 && keyCode != KeyEvent.KEYCODE_F11 && keyCode != KeyEvent.KEYCODE_MENU) return false

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (isR1) {
                    if (!r1Down) {
                        r1Down = true
                        r1DownAt = event.eventTime
                        r1LongPressFired = false
                    } else if (!r1LongPressFired &&
                        (event.repeatCount >= 1 || event.eventTime - r1DownAt >= LONG_PRESS_MS)
                    ) {
                        // One flip per hold: the repeat stream keeps arriving while the button is
                        // down, and firing on every repeat would cycle the layout at 30 Hz.
                        r1LongPressFired = true
                        toggleLayout("the R1 long press")
                    }
                    return true
                }
                // A held F11 or Menu repeats; only the initial press counts.
                if (event.repeatCount == 0) {
                    toggleLayout(if (keyCode == KeyEvent.KEYCODE_F11) "F11" else "the Menu key")
                }
                return true
            }
            KeyEvent.ACTION_UP -> {
                if (isR1) {
                    r1Down = false
                    r1LongPressFired = false
                }
                return true
            }
            else -> return false
        }
    }

    /**
     * Flips the frame and says so in the log.
     *
     * The mode is read from the repository, not from a local copy, so a flip from the bottom screen
     * and a flip from the keyboard in quick succession compose instead of both applying the same
     * "opposite of what I last saw". [WideScreen.toggled] resolves AUTO against the live window
     * width, which is why the current configuration has to be read here rather than captured.
     */
    private fun toggleLayout(source: String) {
        val current = repository.state.value.settings.wideScreen
        val next = WideScreen.toggled(current, resources.configuration.screenWidthDp, secondScreen.chosen.value != null)
        if (next == current) return
        lifecycleScope.launch { repository.updateSettings { it.copy(wideScreen = next) } }
        repository.log(LogLevel.INFO, "${WideScreen.describe(next)} (${next.name}) — from $source.")
    }

    /**
     * The disc bridge is keyed to the chosen image: a different disc builds a new bridge (and a new
     * WebView page) rather than serving stale handles.
     */
    @Composable
    private fun rememberDiscBridge(): DiscFileBridge? {
        val state by repository.state.collectAsState()
        val uri = state.disc?.uri ?: return null
        val bridge = remember(uri) {
            DiscFileBridge(
                resolver = contentResolver,
                discUri = { repository.state.value.disc?.uri },
                logLine = { line -> repository.log(LogLevel.INFO, line) }
            )
        }
        DisposableEffect(bridge) {
            onDispose { bridge.release() }
        }
        return bridge
    }

    private fun actions(): UIActions = UIActions(
        pickDisc = { chooseDisc.launch(discMimes) },
        forgetDisc = { lifecycleScope.launch { repository.forgetDisc() } },
        launch = {
            lifecycleScope.launch {
                val result = repository.launch()
                lastLaunch = result
                if (!result.ok) {
                    repository.log(LogLevel.WARN, result.message ?: "The game could not be started.")
                }
            }
        },
        updateSettings = { transform -> lifecycleScope.launch { repository.updateSettings(transform) } },
        installTextures = {
            lifecycleScope.launch {
                runCatching { repository.installTextures() }
                    .onFailure {
                        repository.log(LogLevel.ERROR, it.message ?: "The HD textures could not be installed.")
                    }
            }
        },
        cancelTextures = { repository.cancelTextures() },
        removeTextures = {
            lifecycleScope.launch {
                runCatching { repository.removeTextures() }
                    .onFailure { repository.log(LogLevel.ERROR, it.message ?: "The HD textures could not be removed.") }
            }
        },
        importSaves = { importSaves.launch(discMimes) },
        exportSave = { id ->
            val slot = repository.state.value.saves.firstOrNull { it.id == id }
            pendingExport = slot
            exportSave.launch(slot?.fileName ?: "pokemon_colosseum.gci")
        },
        backupSaves = { lifecycleScope.launch { repository.backupSaves() } },
        restoreSave = { id ->
            lifecycleScope.launch {
                runCatching { repository.restoreSave(id) }
                    .onFailure { repository.log(LogLevel.ERROR, it.message ?: "That backup could not be restored.") }
            }
        },
        deleteSave = { id ->
            lifecycleScope.launch {
                runCatching { repository.deleteSave(id) }
                    .onFailure { repository.log(LogLevel.ERROR, it.message ?: "That save could not be deleted.") }
            }
        },
        refresh = { lifecycleScope.launch { repository.refresh() } },
        openUrl = { url ->
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                .onFailure { repository.log(LogLevel.WARN, "No app can open $url") }
        },
        copyText = { text ->
            val clipboard = getSystemService(ClipboardManager::class.java)
            clipboard.setPrimaryClip(ClipData.newPlainText("Orre Launcher", text))
        },
        openPokedex = { nav.push(ShellRoute.Pokedex) },
        clearLog = { repository.clearLog() },
        setTexturesEnabled = { enabled -> lifecycleScope.launch { repository.setTexturesEnabled(enabled) } },
        copyDisc = { lifecycleScope.launch { runCatching { repository.stageDisc() } } },
        removeDiscCopy = { lifecycleScope.launch { runCatching { repository.removeStagedDisc() } } },
        cancelDiscStaging = { repository.cancelDiscStaging() },
        installNativeCore = { installCore.launch(coreMimes) },
        activateNativeCore = { id -> lifecycleScope.launch { repository.activateNativeCore(id) } },
        removeNativeCore = { id -> lifecycleScope.launch { repository.removeNativeCore(id) } }
    )

    /**
     * Test hook (debug builds only): `--ez preview-touch-pad true` opens the touch pad preview on
     * the game surface.
     *
     * It goes through this activity rather than straight to [GameActivity] because [GameActivity]
     * is deliberately not exported — a capture script runs as `shell` and could not start it — and
     * because the same-app start is exactly what the debug Settings row does. A release build
     * ignores the extra, so nothing outside a debug build can reach the preview.
     */
    private fun previewTouchPadIfAsked() {
        if (!BuildConfig.DEBUG) return
        if (!intent.getBooleanExtra(EXTRA_PREVIEW_TOUCH_PAD, false)) return
        startActivity(
            Intent(this, GameActivity::class.java)
                .putExtra(GameActivity.EXTRA_PREVIEW_TOUCH_PAD, true)
        )
    }

    /** The bottom screen is a remote control: its taps arrive here as commands, not its own state. */
    private fun collectCompanionCommands() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.hub.commands.collect { command ->
                    when (command) {
                        CompanionCommand.PICK_DISC -> chooseDisc.launch(discMimes)
                        CompanionCommand.LAUNCH -> {
                            val result = repository.launch()
                            if (!result.ok) repository.log(LogLevel.WARN, result.message ?: "The game could not be started.")
                        }
                        CompanionCommand.OPEN_SAVES -> nav.selectTab(ShellRoute.Saves)
                        CompanionCommand.OPEN_POKEDEX -> nav.push(ShellRoute.Pokedex)
                        CompanionCommand.BACKUP_SAVES -> repository.backupSaves()
                        CompanionCommand.OPEN_SETTINGS -> nav.openSettings()
                        CompanionCommand.TOGGLE_WIDE -> toggleLayout("the second screen")
                        CompanionCommand.GAME_STOPPED -> repository.gameStopped()
                    }
                }
            }
        }
    }

    private fun startPage(intent: Intent?): StartPage? {
        val name = intent?.getStringExtra(EXTRA_PAGE) ?: return null
        return StartPage.values().firstOrNull { it.name.equals(name, ignoreCase = true) }
    }

    /** The launch intent's page, as a route; `--es page SAVES` still works. */
    private fun startRoute(intent: Intent?): ShellRoute? = startPage(intent)?.let(::routeFor)

    private fun routeFor(page: StartPage): ShellRoute = when (page) {
        StartPage.PLAY -> ShellRoute.Play
        StartPage.SAVES -> ShellRoute.Saves
        StartPage.POKEDEX -> ShellRoute.Pokedex
        StartPage.SETTINGS -> ShellRoute.Settings
        StartPage.GUIDE -> ShellRoute.Guide
    }

    /**
     * The [StartPage] a route remembers itself as, or null.
     *
     * `Settings.lastPage` predates the route graph and is still what the launch path restores; the
     * stack-only routes (About, the settings sub-pages, Manage game) have no [StartPage] and simply
     * do not overwrite it — going back to the launcher then lands on the tab they were opened from.
     */
    private fun pageFor(route: ShellRoute): StartPage? = when (route) {
        ShellRoute.Play -> StartPage.PLAY
        ShellRoute.Saves -> StartPage.SAVES
        ShellRoute.Pokedex -> StartPage.POKEDEX
        ShellRoute.Settings -> StartPage.SETTINGS
        ShellRoute.Guide -> StartPage.GUIDE
        else -> null
    }

    /** Persist the visible page, the same write the old `onPageChange` callback performed. */
    private fun rememberPage(route: ShellRoute) {
        val page = pageFor(route) ?: return
        lifecycleScope.launch { repository.updateSettings { it.copy(lastPage = page) } }
    }

    /**
     * Test hook: `--ez capture-companion true` writes the panel's pixels to `panel.png` in the
     * external files dir, because the host cannot screencap a virtual display. Nothing is written
     * unless the flag is present, so a normal launch does not touch storage.
     */
    private fun capturePanelIfAsked() {
        if (!intent.getBooleanExtra(EXTRA_CAPTURE_COMPANION, false)) return
        window.decorView.postDelayed({
            val target = File(getExternalFilesDir(null) ?: filesDir, "panel.png")
            secondScreen.capturePanelTo(target) { ok, detail ->
                repository.log(
                    if (ok) LogLevel.INFO else LogLevel.WARN,
                    if (ok) "Captured the companion panel to ${target.absolutePath}" else "Companion capture failed: $detail"
                )
            }
        }, 2_500)
    }

    /**
     * Test hook: starts the native port straight away.
     *
     * The Play button does the same thing; this exists so a script can prove the start without
     * driving the UI, and so a failure is visible in logcat instead of in a tap that did nothing.
     */
    private fun launchDiscIfAsked() {
        if (!intent.getBooleanExtra(EXTRA_LAUNCH_DISC, false)) return
        lifecycleScope.launch {
            repository.refresh()
            val result = repository.launch()
            repository.log(
                if (result.ok) LogLevel.INFO else LogLevel.ERROR,
                result.message ?: if (result.ok) "Started the native port (${result.route})." else "The native port did not start."
            )
        }
    }

    companion object {
        /** Selects the starting page for screenshot runs, e.g. `--es page SAVES`. */
        const val EXTRA_PAGE = "page"

        /** Where the shell's back stack is written, as route keys, across a recreate. */
        private const val STATE_ROUTES = "nav.routes"

        /**
         * Test hook (debug builds only): opens the touch pad preview on the game surface, so a
         * capture script can photograph a screen that normally needs a running native port.
         */
        const val EXTRA_PREVIEW_TOUCH_PAD = "preview-touch-pad"

        /**
         * How long R1 must be held before it counts as a long press. Longer than the platform's own
         * 500 ms: R1 is a resting finger away from a normal press, and a half-second hold should not
         * redraw the launcher mid-game.
         */
        private const val LONG_PRESS_MS = 700L

        /** Writes the companion panel to a PNG once it has drawn. */
        const val EXTRA_CAPTURE_COMPANION = "capture-companion"

        /**
         * Test/automation hook: puts the companion back on the second screen.
         *
         * The same path the launcher's "Open" control takes, so a script can prove the re-open
         * works without driving Compose, and so a failed re-open shows up in logcat instead of in a
         * tap that did nothing. Unlike the display-preview hooks this is also honoured in release
         * builds: re-opening the panel is a normal user action, not a debug affordance.
         */
        const val EXTRA_REOPEN_COMPANION = "reopen-companion"

        /**
         * Starts the native port with the chosen disc on launch. A test hook: it is the only way
         * to exercise the start without tapping Play, and it is what a device script can drive to
         * prove the port is actually present in the build.
         */
        const val EXTRA_LAUNCH_DISC = "launch-disc"
    }
}
