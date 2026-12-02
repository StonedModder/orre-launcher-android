package dev.stonedmodder.colosseum.pokedex

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.AssetManager
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import dev.stonedmodder.colosseum.core.DiscBridge
import java.io.IOException

/**
 * The 3D Pokédex stage: one WebView showing the bundled page from `app/src/main/assets/pokedex/`,
 * with the disc handed to it through [DiscFileBridge].
 *
 * Loading happens over `https://appassets.androidplatform.net/pokedex/` via [WebViewAssetLoader],
 * so the page is same-origin plain HTTPS (no `file://` privileges) and can be served with the
 * right MIME types: a `file://` page cannot load an ES module bundle on Android at all.
 *
 * The WebView is created once per disc and kept across recompositions; changing the disc creates a
 * new one, which is also what discards the page's parse cache. Rotation recreates it with the same
 * query parameters, and [PokedexController] re-applies the selection the page had acknowledged.
 *
 * @param national national dex number to show.
 * @param form the disc's form id, or `"default"` for the species' own model.
 * @param bridge the disc bridge; [DiscFileBridge] in the app, any [DiscBridge] in previews/tests.
 */
@Composable
fun PokedexStage(
    national: Int,
    form: String = "default",
    bridge: DiscBridge,
    modifier: Modifier = Modifier,
    /** The species table, once the page has read it off the disc. */
    onList: (List<PokedexEntry>) -> Unit = {}
) {
    val controller = remember { PokedexController() }
    // Remembered so a recomposition does not re-install a stale lambda into the controller.
    val listSink = rememberUpdatedState(onList)
    LaunchedEffect(controller) { controller.onList = { entries -> listSink.value(entries) } }
    // BRIDGE.md's `event` is not on `DiscBridge`; a bridge without it still works, just silently.
    val host: ColoHostJs = remember(bridge) {
        bridge as? ColoHostJs ?: object : ColoHostJs {
            override fun openDisc(): Int = bridge.openDisc()
            override fun size(handle: Int): Long = bridge.size(handle)
            override fun read(handle: Int, offset: Long, length: Int): String = bridge.read(handle, offset, length)
            override fun close(handle: Int) = bridge.close(handle)
            override fun log(text: String) = bridge.log(text)
            override fun event(json: String) = Unit
        }
    }

    // A different disc is a different page: new WebView, new module state, no stale cache.
    val discKey = (bridge as? DiscFileBridge)?.discIdentity() ?: "default"

    // What the stage was showing last. Kept across configuration changes so a recreated WebView
    // returns to the Pokémon the player was looking at, even if the caller's own state did not
    // survive. It follows picks made inside the page too (an evolution link, the Look selector).
    var remembered by rememberSaveable { mutableStateOf("$national|$form") }

    Box(modifier = modifier) {
        key(discKey) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context -> createStageWebView(context, host, controller, national, form) },
                update = { webView -> controller.attach(webView) },
                onRelease = { webView ->
                    controller.detach()
                    // The bridge outlives the view (the app owns it), so its handles are not
                    // closed here; DiscFileBridge.release() is the owner's call.
                    webView.removeJavascriptInterface(BRIDGE_NAME)
                    webView.destroy()
                }
            )
        }

        // The page has its own status card; this covers the one thing it cannot report — the
        // WebView itself not starting, or the asset bundle going missing.
        PageStatusOverlay(controller, Modifier.fillMaxSize())

        LaunchedEffect(national, form) {
            remembered = "$national|$form"
            controller.select(national, form)
        }
        LaunchedEffect(controller.selection) {
            controller.selection?.let { (number, selected) -> remembered = "$number|$selected" }
        }
        // After a rotation the caller's value may be back at its default while the page was
        // showing something else: re-apply what was remembered once the new page is ready.
        LaunchedEffect(controller.state) {
            if (controller.state != PokedexPageState.READY) return@LaunchedEffect
            val parts = remembered.split('|')
            val number = parts.getOrNull(0)?.toIntOrNull() ?: return@LaunchedEffect
            val selected = parts.getOrElse(1) { form }
            if (number != national || selected != form) controller.select(number, selected)
        }
    }
}

/** What the Compose side knows about the page. */
enum class PokedexPageState {
    /** The page is loading, or reading the disc. */
    LOADING,

    /** The species list is parsed and the stage is drawing. */
    READY,

    /** The page could not start, or the disc could not be read. The message is in [PokedexController.status]. */
    ERROR
}

/**
 * The handle the Compose screen uses to drive the page: `select` is the only verb it needs.
 *
 * Calls are safe before the page has loaded — the selection is remembered and applied when the
 * page posts `ready`, which is also what makes rotation work without the caller re-sending anything.
 *
 * The page says `progress` while it reads and `ready` once the stage has settled (a model drawn, or
 * "this species has no model here"). Both halves matter: a stage left on `progress` is a spinner
 * over a model that has already drawn, which is exactly what this class used to show.
 *
 * A model read is synchronous through the bridge, so a page stuck in it cannot run its own timer.
 * [watchdog] is the host's half of that guard: if a model the page announced is not on screen
 * within [MODEL_TIMEOUT_MS], the screen says so instead of spinning for the rest of the session.
 */
class PokedexController internal constructor(
    private val watchdog: Watchdog,
    private val logLine: (String) -> Unit
) {

    /** The app's construction: a main-looper watchdog and logcat for its messages. */
    constructor() : this(HandlerWatchdog(), { message -> Log.w(TAG, message) })

    var state by mutableStateOf(PokedexPageState.LOADING)
        private set

    var status by mutableStateOf("")
        private set

    /** The Pokémon the stage is showing (or was last asked to show), as `national to form`. */
    var selection by mutableStateOf<Pair<Int, String>?>(null)
        private set

    private var webView: WebView? = null
    private var pending: Pair<Int, String>? = null
    private var ready = false
    private var cancelWatchdog: (() -> Unit)? = null

    /** Called with the disc's species table once the page has parsed it. */
    var onList: ((List<PokedexEntry>) -> Unit)? = null

    /** Show one Pokémon. Applied immediately when the page is ready, queued otherwise. */
    fun select(national: Int, form: String = "default") {
        pending = national to form
        selection = national to form
        if (ready) evaluateSelection(national, form)
    }

    /** Load the page again (the "Try again" path). */
    fun reload() {
        ready = false
        cancelWatchdogNow()
        state = PokedexPageState.LOADING
        status = ""
        webView?.reload()
    }

    internal fun attach(view: WebView) {
        if (webView === view) return
        webView = view
        ready = false
    }

    internal fun detach() {
        webView = null
        ready = false
        cancelWatchdogNow()
    }

    /** The page's `ColoHost.event` lands here. */
    internal fun onEvent(json: String) {
        when (ColoEvents.type(json)) {
            "ready" -> {
                // Two things arrive as `ready`: the species list is up (no selection attached), and
                // the stage has finished drawing a model (selection attached). Both mean the page
                // is showing what was asked for, so both drop the reading panel.
                val shown = ColoEvents.number(json, "national")
                val shownForm = ColoEvents.field(json, "form")
                ready = true
                state = PokedexPageState.READY
                status = ""
                cancelWatchdogNow()
                val queued = pending ?: return
                // The queued pick has been answered (or there was nothing to wait for): clear it,
                // or the next `ready` would ask for the same model again, forever.
                pending = null
                // A boot-time `ready` carries no selection, so it always flushes what was queued
                // (a rotation). A settle for the model that was queued makes the re-ask redundant.
                if (shown == null || shown != queued.first || shownForm != queued.second) {
                    evaluateSelection(queued.first, queued.second)
                }
            }
            "select" -> {
                // The player picked something inside the page; follow it so the app can too.
                val number = ColoEvents.number(json, "national")
                val chosen = ColoEvents.field(json, "form")
                if (number != null && chosen != null) selection = number to chosen
            }
            "list" -> onList?.invoke(PokedexEntries.parse(json))
            "progress" -> {
                if (state != PokedexPageState.ERROR) state = PokedexPageState.LOADING
                status = ColoEvents.field(json, "detail") ?: status
                // Only a model read is timed: it is the one the page can wedge on, and the one the
                // player is staring at. The disc-wide list read has no such bound (a slow SAF
                // provider is allowed to take its time).
                if (ColoEvents.field(json, "stage") == "model") armWatchdog(json)
            }
            "error" -> {
                cancelWatchdogNow()
                state = PokedexPageState.ERROR
                status = ColoEvents.field(json, "message") ?: "The Pokédex could not read this disc."
            }
        }
    }

    internal fun onPageFailure(message: String) {
        cancelWatchdogNow()
        state = PokedexPageState.ERROR
        status = message
        ready = false
    }

    /**
     * Start the clock on a model the page announced.
     *
     * The page has its own timer for the same thing, but a page wedged in a busy loop never runs
     * it: the only half of that guard that survives a blocked JS thread is this one, on the host.
     */
    private fun armWatchdog(json: String) {
        cancelWatchdogNow()
        val national = ColoEvents.number(json, "national")
        cancelWatchdog = watchdog.arm(MODEL_TIMEOUT_MS) {
            cancelWatchdog = null
            // Anything that settled in the meantime (a model, a message, an error) has already
            // taken the screen out of LOADING; the timeout only speaks for a stage still loading.
            if (state != PokedexPageState.LOADING) return@arm
            val which = national?.let { "the model for #$it" } ?: "a model"
            state = PokedexPageState.ERROR
            status = "The 3D stage stopped responding while it was reading $which from your disc. " +
                "The disc itself is fine — open the Pokédex again to retry."
            logLine("model read got no answer within ${MODEL_TIMEOUT_MS}ms; showing the error panel")
        }
    }

    private fun cancelWatchdogNow() {
        cancelWatchdog?.invoke()
        cancelWatchdog = null
    }

    /**
     * Runs a selection in the page.
     *
     * The call arrives on the WebView's JavaBridge thread (the page posts its events from a JS
     * callback), and every `WebView` method must run on the thread that owns the view. Posting it
     * also keeps the page's own event order: JS events are delivered one after another, so a
     * posted evaluation lands before the next event is handled.
     */
    private fun evaluateSelection(national: Int, form: String) {
        val quoted = form.replace("\\", "\\\\").replace("'", "\\'")
        val script = "window.pokedexApi && window.pokedexApi.select($national, '$quoted');"
        val view = webView ?: return
        // evaluateJavascript has no return value to wait on; the page reports back through events.
        view.post { view.evaluateJavascript(script, null) }
    }
}

/**
 * How long the page may take to show a model it announced, before the host calls the stage stuck.
 *
 * Five seconds is ten times what a model read and parse takes on this disc (see the page's own
 * `Pokedex: showed #196 … in … ms.` line), so it does not fire on a slow-but-working device.
 */
internal const val MODEL_TIMEOUT_MS = 5_000L

/** Arms a one-shot timeout and hands back its canceller. Swappable so a unit test can own time. */
internal fun interface Watchdog {
    fun arm(delayMillis: Long, action: () -> Unit): () -> Unit
}

/** The real implementation: a main-looper handler, where Compose reads this state. */
private class HandlerWatchdog : Watchdog {
    override fun arm(delayMillis: Long, action: () -> Unit): () -> Unit {
        val handler = Handler(Looper.getMainLooper())
        val runnable = Runnable { action() }
        handler.postDelayed(runnable, delayMillis)
        return { handler.removeCallbacks(runnable) }
    }
}

// --- The WebView itself -------------------------------------------------------------------------

private const val BRIDGE_NAME = "ColoHost"
private const val TAG = "PokedexWebView"
private const val STAGE_URL = "https://appassets.androidplatform.net/pokedex/index.html"

@SuppressLint("SetJavaScriptEnabled")
internal fun createStageWebView(
    context: Context,
    host: ColoHostJs,
    controller: PokedexController,
    national: Int,
    form: String
): WebView {
    val loader = WebViewAssetLoader.Builder()
        .addPathHandler("/pokedex/", AssetsHandler(context.assets))
        .build()

    return WebView(context).apply {
        settings.javaScriptEnabled = true
        // The page reads the disc through the bridge, never the file system.
        settings.allowFileAccess = false          // which also forces the two file-URL flags off
        settings.allowContentAccess = false
        settings.domStorageEnabled = false
        settings.databaseEnabled = false
        settings.cacheMode = WebSettings.LOAD_NO_CACHE
        settings.setSupportZoom(false)
        settings.builtInZoomControls = false
        // The stage handles its own gestures; the page is not a document.
        isVerticalScrollBarEnabled = false
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        setBackgroundColor(Color.parseColor("#2a0c1b"))

        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url)

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: android.webkit.WebResourceError
            ) {
                if (!request.isForMainFrame) return
                Log.w(TAG, "page failed: ${error.description} (${error.errorCode})")
                controller.onPageFailure("The Pokédex page could not load: ${error.description}")
            }
        }

        if (host is DiscFileBridge) host.onEvent = controller::onEvent
        addJavascriptInterface(host, BRIDGE_NAME)
        loadUrl(pageUrl(national, form))
    }
}

/** The page URL for a selection: `…/index.html?national=196&form=default`. */
internal fun pageUrl(national: Int, form: String): String {
    val encoded = java.net.URLEncoder.encode(form, "UTF-8")
    return "$STAGE_URL?national=$national&form=$encoded"
}

/**
 * Serves `app/src/main/assets/pokedex/` for `/pokedex/...`.
 *
 * Written out rather than using [WebViewAssetLoader.AssetsPathHandler] because the prefix handling
 * differs between androidx versions: this accepts the path whether or not the loader has already
 * stripped `/pokedex/`, which is the one behaviour the page depends on.
 */
private class AssetsHandler(private val assets: AssetManager) : WebViewAssetLoader.PathHandler {

    override fun handle(path: String): WebResourceResponse? {
        val relative = path.trimStart('/').removePrefix("pokedex/").ifEmpty { "index.html" }
        if (relative.contains("..")) return null
        return try {
            WebResourceResponse(mimeType(relative), null, assets.open("pokedex/$relative"))
        } catch (error: IOException) {
            Log.w(TAG, "asset missing: pokedex/$relative (${error.message})")
            null
        }
    }

    private fun mimeType(path: String): String = when {
        path.endsWith(".html") -> "text/html"
        path.endsWith(".js") || path.endsWith(".mjs") -> "text/javascript"
        path.endsWith(".css") -> "text/css"
        path.endsWith(".json") -> "application/json"
        path.endsWith(".png") -> "image/png"
        path.endsWith(".svg") -> "image/svg+xml"
        else -> "application/octet-stream"
    }
}

// --- Compose overlay ----------------------------------------------------------------------------

@Composable
private fun PageStatusOverlay(controller: PokedexController, modifier: Modifier = Modifier) {
    when (controller.state) {
        PokedexPageState.READY -> Unit
        PokedexPageState.LOADING -> Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                CircularProgressIndicator()
                Text(
                    text = controller.status.ifBlank { "Reading your disc…" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        PokedexPageState.ERROR -> Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(24.dp)
            ) {
                Text(
                    text = "The Pokédex can't show this disc",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = controller.status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
