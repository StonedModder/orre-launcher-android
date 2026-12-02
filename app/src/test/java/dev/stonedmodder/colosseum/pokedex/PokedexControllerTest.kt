package dev.stonedmodder.colosseum.pokedex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The stage's state machine, on the host side.
 *
 * This is where the "Reading Espeon from your disc…" hang lived: the page drew the model, posted
 * `progress` and nothing else, and the controller stayed in [PokedexPageState.LOADING] — so the
 * Compose panel (an opaque scrim plus a spinner) sat on top of a WebView that was already showing
 * the Pokémon. Every test below asserts on the state the *player* sees, not on the page's own DOM,
 * because the page was fine the whole time.
 *
 * [Watchdog] is injected so the five-second guard can be fired by hand: a real Handler would need
 * Robolectric, and the point of the guard is what it does, not that Android posted it.
 */
class PokedexControllerTest {

    /** A watchdog the test owns: it records what was armed and lets the test fire it. */
    private class FakeWatchdog : Watchdog {
        var armed = 0
        var cancelled = 0
        var delayMillis = -1L
        var action: (() -> Unit)? = null

        override fun arm(delayMillis: Long, action: () -> Unit): () -> Unit {
            armed++
            this.delayMillis = delayMillis
            this.action = action
            return {
                cancelled++
                this.action = null
            }
        }

        fun fire() {
            val pending = action ?: error("no watchdog was armed")
            pending()
        }
    }

    private val watchdog = FakeWatchdog()
    private val logged = mutableListOf<String>()
    private val controller = PokedexController(watchdog) { message -> logged += message }

    private fun modelProgress(national: Int, form: String) =
        """{"type":"progress","detail":"Reading a Pokémon from your disc…","stage":"model","national":$national,"form":"$form"}"""

    private fun settle(national: Int, form: String) =
        """{"type":"ready","national":$national,"form":"$form"}"""

    @Test
    fun `the page booting is ready`() {
        controller.onEvent("""{"type":"ready"}""")
        assertEquals(PokedexPageState.READY, controller.state)
        assertEquals("", controller.status)
    }

    @Test
    fun `a model read puts the stage in loading`() {
        controller.onEvent("""{"type":"ready"}""")
        controller.onEvent(modelProgress(196, "espeon"))
        assertEquals(PokedexPageState.LOADING, controller.state)
        assertEquals("Reading a Pokémon from your disc…", controller.status)
    }

    @Test
    fun `a model that finished drawing takes the stage out of loading`() {
        controller.onEvent("""{"type":"ready"}""")
        controller.onEvent(modelProgress(196, "espeon"))
        // What the page posts once the model is on the canvas — the event whose absence was the bug.
        controller.onEvent(settle(196, "espeon"))
        assertEquals(PokedexPageState.READY, controller.state)
        assertEquals("", controller.status)
    }

    @Test
    fun `a species with no model is a settled answer, not a spinner`() {
        controller.onEvent("""{"type":"ready"}""")
        controller.onEvent("""{"type":"progress","detail":"Reading Bulbasaur from your disc…"}""")
        // select() with no model posts a settled `ready` too, with no form attached.
        controller.onEvent("""{"type":"ready","national":1}""")
        assertEquals(PokedexPageState.READY, controller.state)
    }

    @Test
    fun `only a model read arms the guard, and a settle cancels it`() {
        controller.onEvent("""{"type":"progress","detail":"Reading your disc…"}""")
        assertEquals("the disc-wide list read is not on a clock", 0, watchdog.armed)

        controller.onEvent(modelProgress(196, "espeon"))
        assertEquals(1, watchdog.armed)
        assertEquals(MODEL_TIMEOUT_MS, watchdog.delayMillis)

        controller.onEvent(settle(196, "espeon"))
        assertEquals(1, watchdog.cancelled)
    }

    @Test
    fun `a page that never answers ends in the error panel instead of spinning`() {
        controller.onEvent("""{"type":"ready"}""")
        controller.onEvent(modelProgress(196, "espeon"))

        watchdog.fire()

        assertEquals(PokedexPageState.ERROR, controller.state)
        assertTrue(
            "the message has to name what was being read: ${controller.status}",
            controller.status.contains("#196") && controller.status.contains("stopped responding")
        )
        assertEquals(1, logged.size)
    }

    @Test
    fun `a late guard firing cannot break a stage that already settled`() {
        controller.onEvent("""{"type":"ready"}""")
        controller.onEvent(modelProgress(196, "espeon"))
        val late = watchdog.action
        controller.onEvent(settle(196, "espeon"))

        // The page finished between the arm and the timeout: the panel must stay down.
        late?.invoke()

        assertEquals(PokedexPageState.READY, controller.state)
        assertEquals("", controller.status)
    }

    @Test
    fun `an error event cancels the guard`() {
        controller.onEvent(modelProgress(196, "espeon"))
        controller.onEvent("""{"type":"error","message":"The game disc file ended early."}""")
        assertEquals(PokedexPageState.ERROR, controller.state)
        assertEquals("The game disc file ended early.", controller.status)
        assertEquals(1, watchdog.cancelled)
    }
}
