/*
 * The platform side of [ArtSource]: the disc reader for the banner, the Pokédex stage for sprites.
 *
 * The banner is a decodable structure the launcher already understands (`opening.bnr` is RGB5A3
 * behind a 0x60-byte header, see core/disc/DiscBanner.kt), so it is decoded here rather than in the
 * page. Sprites are not: `poke_body.fsys` holds GX-compressed textures, and the vendored page
 * already turns them into PNGs — re-implementing that decoder in Kotlin would be a second copy of
 * proven code. So the page is asked for them, in a WebView that exists only for this extraction and
 * is destroyed when it ends.
 *
 * The art page is `pokedex/index.html?mode=art`, the one mode `pokedex-stage.js` adds. It posts one
 * `{type:'art', index, national, name, png}` event per sprite and a final
 * `{type:'art-done', decoded, wanted}`, all over the documented ColoHost `event` channel. The page is
 * headless: no canvas, no model, no selection, and no `requestAnimationFrame` (a WebView that is
 * never laid out does not paint, so a rAF-deferred read would never start).
 */

package dev.stonedmodder.colosseum.art

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import dev.stonedmodder.colosseum.core.disc.Banner
import dev.stonedmodder.colosseum.core.disc.DiscImage
import dev.stonedmodder.colosseum.core.disc.SafByteSource
import dev.stonedmodder.colosseum.pokedex.DiscFileBridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Reads a disc's banner in Kotlin and its sprites in the Pokédex page.
 *
 * Instances are cheap and hold no disc and no WebView: a call either opens the disc for its own
 * duration or starts a page and takes it down again, so a failed extraction cannot leave a stale
 * handle behind.
 */
internal class StageArtSource(
    private val context: Context,
    private val resolver: ContentResolver,
    private val log: (String) -> Unit
) : ArtSource {

    override suspend fun bannerPng(discUri: String): ByteArray? = withContext(Dispatchers.IO) {
        val descriptor = try {
            resolver.openFileDescriptor(Uri.parse(discUri), "r")
        } catch (error: SecurityException) {
            log("Art: the disc image can't be read any more (the grant was lost). Choose it again.")
            return@withContext null
        } catch (error: Exception) {
            log("Art: the disc image could not be opened (${error.message}).")
            return@withContext null
        } ?: return@withContext null

        try {
            SafByteSource(descriptor).use { source ->
                // The same parse and decode DiscReader uses for the disc's banner, without its
                // checks: the art pass runs after the disc was already validated, and re-measuring
                // a 1.35 GB image here would cost more than the rest of the extraction.
                val image = DiscImage.open(source)
                val bytes = image.banner() ?: return@withContext null
                val banner = Banner.decode(bytes) ?: return@withContext null
                val bitmap = Bitmap.createBitmap(
                    banner.argb,
                    banner.width,
                    banner.height,
                    Bitmap.Config.ARGB_8888
                )
                try {
                    ByteArrayOutputStream().use { out ->
                        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) return@withContext null
                        out.toByteArray()
                    }
                } finally {
                    bitmap.recycle()
                }
            }
        } catch (error: IOException) {
            log("Art: the disc's banner could not be read (${error.message}).")
            null
        } catch (error: RuntimeException) {
            // A damaged file table can index out of bounds; the panel keeps its plain look.
            log("Art: the disc's banner could not be decoded (${error.message}).")
            null
        }
    }

    override suspend fun sprites(discUri: String, limit: Int): List<SpriteImage> =
        // A WebView may only be created and driven on the thread that owns its Looper.
        withContext(Dispatchers.Main.immediate) {
            ArtPage(context, resolver, limit.coerceIn(1, GameArt.MAX_SPRITES), log).run(discUri)
        }
}

/** ARGB pixels through `BitmapFactory`; the only Android code the palette needs. */
internal class BitmapPixels : ArtPixels {

    override fun read(path: String): IntArray? {
        val bitmap = runCatching {
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inScaled = false })
        }.getOrNull() ?: return null
        return try {
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 0 || height <= 0) return null
            IntArray(width * height).also { pixels ->
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            }
        } finally {
            bitmap.recycle()
        }
    }
}

/**
 * One run of the art page: start it, collect what it posts, take it down.
 *
 * Events arrive on the WebView's JavaBridge thread, so the sprite list is guarded and completion is
 * a [CompletableDeferred] rather than a callback: the waiting coroutine stays on the main thread and
 * the page never holds a reference to it.
 */
private class ArtPage(
    context: Context,
    private val resolver: ContentResolver,
    private val limit: Int,
    private val log: (String) -> Unit
) {

    private val context = context.applicationContext
    private val done = CompletableDeferred<Unit>()
    private val sprites = ArrayList<SpriteImage>(limit)
    private val lock = Any()
    private val handler = Handler(Looper.getMainLooper())

    private var view: WebView? = null
    private var bridge: DiscFileBridge? = null
    private var released = false

    /** Set once the page has posted a sprite: the fallback path then has nothing to add. */
    private var artSeen = false
    private var fallbackAsked = false

    /**
     * Errors the page has reported.
     *
     * The first one may be the 3D view failing while the species table — read before the view is
     * built — is still there to ask for. The fallback's own failure is the second, and that is the
     * one that ends an extraction with nothing, instead of holding the panel for the full timeout.
     */
    private var errors = 0

    suspend fun run(discUri: String): List<SpriteImage> {
        // The bridge reads the disc through the app's own ColoHost implementation, so the page sees
        // exactly the byte view the Pokédex screen gets.
        val host = DiscFileBridge(resolver, { discUri }, log)
        host.onEvent = ::onEvent
        bridge = host
        try {
            val page = createView(host)
            view = page
            page.loadUrl(pageUrl())
            withTimeoutOrNull(TIMEOUT_MS) { done.await() }
            if (!done.isCompleted) {
                log("Art: the art page did not finish in ${TIMEOUT_MS / 1000} s; keeping the sprites it had already sent.")
            }
        } finally {
            // The page is a one-shot: closing it here is what keeps a failed extraction from
            // leaking a WebView (and the disc handle its bridge holds) per disc change.
            release()
        }
        return synchronized(lock) { sprites.toList() }
    }

    /** `ColoHost.event`, on the bridge thread. Never throws: a malformed event is dropped. */
    private fun onEvent(json: String) {
        val root = runCatching { Json.parseToJsonElement(json) as? JsonObject }.getOrNull() ?: return
        when (root["type"]?.jsonPrimitive?.contentOrNull) {
            "art" -> {
                val png = root["png"]?.jsonPrimitive?.contentOrNull ?: return
                val bytes = dataUrlBytes(png) ?: return
                val sprite = SpriteImage(
                    png = bytes,
                    name = root["name"]?.jsonPrimitive?.contentOrNull,
                    national = root["national"]?.jsonPrimitive?.intOrNull ?: 0
                )
                synchronized(lock) {
                    artSeen = true
                    if (sprites.size < limit) sprites.add(sprite)
                }
            }
            "art-done" -> {
                val decoded = root["decoded"]?.jsonPrimitive?.intOrNull ?: 0
                log("Art: the disc page decoded $decoded sprite(s).")
                done.complete(Unit)
            }
            "list" -> {
                // The species list is posted as soon as the page has read the disc. The page's own
                // `mode=art` answers straight away and never reaches here; a page built without
                // that mode posts the list instead, and the sprites it has already decoded are
                // still there. Asking for them here is what keeps a rebuild that dropped the mode
                // from silently turning the panel's artwork into an empty strip.
                askPageForSprites()
            }
            "error" -> {
                log("Art: the disc page could not read the disc (${root["message"]?.jsonPrimitive?.contentOrNull}).")
                val (seen, hadArt) = synchronized(lock) { errors += 1; errors to artSeen }
                // The page reports a model or WebGL failure after the species table is decoded, so
                // ask for the artwork before treating the error as the end. A second error with no
                // sprite means there is nothing to read and the wait should stop.
                if (hadArt || (fallbackAsked && seen > 1)) {
                    done.complete(Unit)
                } else {
                    askPageForSprites()
                }
            }
            "progress" -> root["detail"]?.jsonPrimitive?.contentOrNull?.let(log)
        }
    }

    /**
     * Pulls the sprites out of a page that has no art mode of its own.
     *
     * `pokedexApi.list()` is the page's own decoded species table, each entry carrying the PNG data
     * URL the Pokédex screen would draw, so nothing is decoded twice and nothing is invented. The
     * picks are spread evenly across the species that have a sprite — the first eight would all be
     * starter-adjacent and make the panel look like it only read a corner of the disc.
     *
     * Runs at most once, and only while no `art` event has arrived.
     */
    private fun askPageForSprites() {
        synchronized(lock) {
            if (fallbackAsked || artSeen) return
            fallbackAsked = true
        }
        // The page drives the bridge from JS; the WebView itself only answers on its own thread.
        handler.post {
            val page = view ?: return@post
            log("Art: the disc page has no art mode; reading its species table directly.")
            page.evaluateJavascript(fallbackScript(limit), null)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createView(bridge: DiscFileBridge): WebView {
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/pokedex/", ArtAssets(context.assets))
            .build()
        return WebView(context).apply {
            settings.javaScriptEnabled = true
            // The page reads the disc through the bridge, never the file system.
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.domStorageEnabled = false
            settings.databaseEnabled = false
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            setBackgroundColor(Color.TRANSPARENT)

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? = loader.shouldInterceptRequest(request.url)

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError
                ) {
                    if (!request.isForMainFrame) return
                    log("Art: the art page could not load (${error.description}).")
                    done.complete(Unit)
                }
            }
            addJavascriptInterface(bridge, BRIDGE)
        }
    }

    private fun pageUrl(): String = "$STAGE_URL?mode=art&count=$limit"

    private fun release() {
        if (released) return
        released = true
        val page = view
        view = null
        // Every WebView call belongs on the main thread, which is where run() and its finally run.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { destroy(page) }
        } else {
            destroy(page)
        }
    }

    private fun destroy(page: WebView?) {
        if (page != null) {
            runCatching { page.stopLoading() }
            runCatching { page.removeJavascriptInterface(BRIDGE) }
            runCatching { page.destroy() }
        }
        // A page destroyed mid-read can leave a disc descriptor open in the bridge's handle table;
        // releasing here is what keeps a repeated disc change from leaking one per extraction.
        runCatching { bridge?.release() }
        bridge = null
    }

    /** `data:image/png;base64,…` to bytes; null for anything else. */
    private fun dataUrlBytes(text: String): ByteArray? {
        val comma = text.indexOf(',')
        if (comma <= 0 || !text.substring(0, comma).endsWith(";base64")) return null
        return runCatching { Base64.decode(text.substring(comma + 1), Base64.DEFAULT) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
    }

    /**
     * The fallback read, as one expression.
     *
     * It posts through the same `ColoHost.event` channel the page uses, with the same event shapes
     * `onEvent` already parses, so a sprite arrives identically whether the page produced it or this
     * asked for it. `decoded`/`wanted` are posted even when the list is empty, because Kotlin waits
     * on `art-done` and a silent page would hold the extraction until its timeout.
     */
    private fun fallbackScript(count: Int): String = """
        (function () {
          try {
            var api = window.pokedexApi;
            if (!api || typeof api.list !== 'function') {
              throw new Error('the page did not expose its species table');
            }
            var all = api.list().filter(function (entry) { return entry && entry.sprite; });
            var wanted = Math.min($count, all.length);
            for (var i = 0; i < wanted; i += 1) {
              var entry = all[Math.floor(i * all.length / wanted)];
              ColoHost.event(JSON.stringify({
                type: 'art',
                index: i,
                national: entry.national,
                name: entry.name,
                png: entry.sprite
              }));
            }
            ColoHost.event(JSON.stringify({ type: 'art-done', decoded: wanted, wanted: wanted }));
          } catch (error) {
            ColoHost.event(JSON.stringify({
              type: 'error',
              message: 'the species table could not be read: ' + (error && error.message || error)
            }));
          }
        })();
    """.trimIndent()

    private companion object {
        const val BRIDGE = "ColoHost"
        const val STAGE_URL = "https://appassets.androidplatform.net/pokedex/index.html"

        /**
         * A real disc's species table plus 413 sprite decodes can take a while on a slow card; a
         * detached WebView has no frame clock, so the budget is wall time rather than frames.
         */
        const val TIMEOUT_MS = 25_000L
    }
}

/**
 * Serves `app/src/main/assets/pokedex/` for `/pokedex/…`, as the Pokédex stage's loader does.
 *
 * `index.html` is served with one injected shim, because this page is never laid out: Chromium does
 * not deliver animation frames to a WebView that has no window, and the stage defers reading the
 * disc to `requestAnimationFrame`. Without the shim the extractor would sit on a page that never
 * started, which is what an empty sprite strip looks like from the panel's side. The committed page
 * is untouched — the shim exists only in the response this extractor's own WebView receives.
 */
private class ArtAssets(private val assets: AssetManager) : WebViewAssetLoader.PathHandler {

    override fun handle(path: String): WebResourceResponse? {
        val relative = path.trimStart('/').removePrefix("pokedex/").ifEmpty { "index.html" }
        if (relative.contains("..")) return null
        return try {
            val stream = assets.open("pokedex/$relative")
            if (relative == "index.html") {
                val html = stream.use { it.readBytes().toString(Charsets.UTF_8) }
                WebResourceResponse(
                    mimeType(relative),
                    "UTF-8",
                    injectTimerShim(html).byteInputStream()
                )
            } else {
                WebResourceResponse(mimeType(relative), null, stream)
            }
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

    private companion object {
        const val TAG = "GameArt"
    }
}

/**
 * [html] with [TIMER_SHIM] as its first script.
 *
 * Kept as a top-level function so the one piece of the served page that is not the committed file
 * can be tested without a WebView. A page whose head cannot be found is returned untouched rather
 * than mangled: losing the shim costs the extraction, losing the page costs a crash.
 */
internal fun injectTimerShim(html: String): String {
    if (!html.contains(TIMER_SHIM_ANCHOR)) return html
    return html.replaceFirst(TIMER_SHIM_ANCHOR, TIMER_SHIM_ANCHOR + "\n  " + TIMER_SHIM)
}

/**
 * Replaces `requestAnimationFrame` with a timer.
 *
 * `setTimeout` is a timer, not a frame: it runs in a WebView that will never be laid out, which is
 * the only kind this extractor creates. The callback still receives a timestamp, so nothing that
 * reads one notices the difference.
 */
internal val TIMER_SHIM: String = """
    <script>
      // Injected by the art extractor: this page is never laid out, so frames never arrive.
      (function () {
        window.requestAnimationFrame = function (callback) {
          return window.setTimeout(function () { callback(performance.now()); }, 16);
        };
        window.cancelAnimationFrame = function (handle) { window.clearTimeout(handle); };
      })();
    </script>
""".trimIndent()

/** The page's own head, used to put [TIMER_SHIM] ahead of the stage bundle. */
private const val TIMER_SHIM_ANCHOR = "<head>"
