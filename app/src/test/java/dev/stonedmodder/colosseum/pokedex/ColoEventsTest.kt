package dev.stonedmodder.colosseum.pokedex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The event scanner: what the page posts is what the Compose host acts on.
 *
 * `event(json)` arrives on the WebView's JavaBridge thread and must never throw, so every
 * malformed case below is expected to come back null rather than an exception.
 */
class ColoEventsTest {

    @Test
    fun `the three contract events are recognised`() {
        assertEquals("ready", ColoEvents.type("""{"type":"ready"}"""))
        assertEquals("progress", ColoEvents.type("""{"type":"progress","detail":"Reading your disc…"}"""))
        assertEquals("error", ColoEvents.type("""{"type":"error","message":"No disc."}"""))
    }

    @Test
    fun `the stage's select event carries a number and a form`() {
        val json = """{"type":"select","national":196,"form":"rare_espeon"}"""
        assertEquals("select", ColoEvents.type(json))
        assertEquals(196, ColoEvents.number(json, "national"))
        assertEquals("rare_espeon", ColoEvents.field(json, "form"))
    }

    @Test
    fun `details and messages come back decoded`() {
        assertEquals("Reading your disc…", ColoEvents.field("""{"type":"progress","detail":"Reading your disc…"}""", "detail"))
        assertEquals("a \"quoted\" name", ColoEvents.field("""{"type":"error","message":"a \"quoted\" name"}""", "message"))
        assertEquals("line one\nline two", ColoEvents.field("""{"type":"error","message":"line one\nline two"}""", "message"))
        assertEquals("back\\slash", ColoEvents.field("""{"type":"error","message":"back\\slash"}""", "message"))
        assertEquals("tab\there", ColoEvents.field("""{"type":"error","message":"tab\there"}""", "message"))
        assertEquals("\u00e9clair", ColoEvents.field("""{"type":"error","message":"\u00e9clair"}""", "message"))
    }

    @Test
    fun `spacing inside the object does not matter`() {
        assertEquals("ready", ColoEvents.type("""{ "type" : "ready" }"""))
        assertEquals(197, ColoEvents.number("""{ "national" : 197 }""", "national"))
    }

    @Test
    fun `missing and malformed payloads return null instead of throwing`() {
        assertNull(ColoEvents.type("{}"))
        assertNull(ColoEvents.type(""))
        assertNull(ColoEvents.type("not json"))
        assertNull(ColoEvents.type("""{"type":}"""))
        assertNull(ColoEvents.type("""{"type":123}"""))
        assertNull(ColoEvents.field("""{"type":"ready"}""", "detail"))
        assertNull(ColoEvents.field("""{"detail":"truncated""", "detail"))
        assertNull(ColoEvents.number("""{"national":"196"}""", "national"))
        assertNull(ColoEvents.number("""{"national":}""", "national"))
        assertNull(ColoEvents.number("""{"national":nope}""", "national"))
        assertNull(ColoEvents.field("""{"message":"bad \uZZZZ escape"}""", "message"))
    }

    @Test
    fun `a key that appears twice is read from the first occurrence`() {
        assertEquals("one", ColoEvents.field("""{"x":"one","x":"two"}""", "x"))
    }

    @Test
    fun `a field named like a suffix of another is not mistaken for it`() {
        // "form" must not be found inside "platform".
        assertEquals("rare_espeon", ColoEvents.field("""{"platform":"gc","form":"rare_espeon"}""", "form"))
        assertNull(ColoEvents.field("""{"platform":"gc"}""", "form"))
    }
}
