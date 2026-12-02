package dev.stonedmodder.colosseum.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The one change the art extractor makes to the page it loads.
 *
 * The stage defers its disc read to `requestAnimationFrame`, and the extractor's WebView is never
 * laid out, so a shim is what decides whether the sprite pass starts at all. That makes it worth a
 * test against the real committed page, not only a literal.
 */
class TimerShimTest {

    @Test
    fun `the shim is injected after the head and before the stage bundle`() {
        val html = injectTimerShim("<html><head><script type=\"module\" src=\"./x.js\"></script></head></html>")

        val shim = html.indexOf("requestAnimationFrame = function")
        assertTrue("the shim should be present", shim > 0)
        assertTrue("it should come after <head>", shim > html.indexOf("<head>"))
        assertTrue(
            "it must run before the module script",
            shim < html.indexOf("<script type=\"module\"")
        )
    }

    @Test
    fun `a page without a head is returned untouched`() {
        val html = "<html><body>nothing here</body></html>"
        assertEquals(html, injectTimerShim(html))
    }

    @Test
    fun `the shim replaces frames with a timer`() {
        assertTrue(TIMER_SHIM.contains("window.setTimeout"))
        assertTrue(TIMER_SHIM.contains("cancelAnimationFrame"))
    }

    @Test
    fun `the committed stage page carries the anchor the shim needs`() {
        val page = File("src/main/assets/pokedex/index.html")
        assertTrue("the stage page should be at ${page.absolutePath}", page.isFile)

        val served = injectTimerShim(page.readText())
        assertTrue(served.contains("requestAnimationFrame = function"))
        assertTrue(
            "the module bundle must still load after the shim",
            served.indexOf("requestAnimationFrame = function") < served.lastIndexOf("pokedex-stage.js")
        )
    }
}
