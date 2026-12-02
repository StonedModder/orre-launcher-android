package dev.stonedmodder.colosseum.core.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The fields added for the map, inventory and session tabs.
 *
 * Two things matter here and they pull in opposite directions. A document written by the *old* port
 * has none of these keys and must parse exactly as before — the party feature cannot regress because
 * a newer tab exists. A document written by a newer port may carry any of them, damaged or not, and
 * must still never throw and never supply a value the port did not send.
 */
class CompanionStateAdditiveFieldsTest {

    private fun parse(text: String) = CompanionStateParser.parse(text)

    // The old format still parses --------------------------------------------

    @Test
    fun `the document the shipped port writes still parses`() {
        val state = parse(
            """{"party":[{"species":197,"nickname":"UMBREON","level":26,"hp":86,"maxHp":86,"status":0}],
                "money":10000,"map":"","floor":900}"""
        )

        assertNotNull(state)
        state!!
        assertEquals(1, state.party.size)
        assertEquals(197, state.party.single().species)
        assertEquals(10_000L, state.money)
        assertNull("an empty map is not a place name", state.map)
        assertEquals(900, state.floor)
        assertEquals(emptyList<CompanionItem>(), state.items)
        assertNull(state.x)
        assertNull(state.z)
        assertNull(state.angle)
        assertNull(state.playSeconds)
    }

    @Test
    fun `an old document without any of the new fields has none of them`() {
        val state = parse("""{"party":[{"species":196,"level":5}],"money":3000,"map":"Pyrite"}""")!!

        assertEquals(emptyList<CompanionItem>(), state.items)
        assertNull(state.floor)
        assertNull(state.position)
        assertNull(state.playSeconds)
    }

    @Test
    fun `an empty object still parses and is still empty`() {
        val state = parse("{}")!!

        assertFalse(state.hasContent)
        assertNull(state.position)
        assertEquals(emptyList<CompanionItem>(), state.items)
    }

    // The new fields ----------------------------------------------------------

    @Test
    fun `a document with position, items and play time parses every value as sent`() {
        val state = parse(
            """
            {"party":[],"money":1234,"map":"THE UNDER","floor":12,
             "x":120.5,"z":-48.25,"angle":90,
             "playTimeSeconds":4530,
             "items":[{"name":"Small Key","count":1},{"name":"Potion","count":3}]}
            """.trimIndent()
        )!!

        assertEquals("THE UNDER", state.map)
        assertEquals(12, state.floor)
        assertEquals(120.5f, state.x)
        assertEquals(-48.25f, state.z)
        assertEquals(90f, state.angle)
        assertEquals(4530L, state.playSeconds)
        assertEquals(2, state.items.size)
        assertEquals(CompanionItem("Small Key", 1), state.items[0])
        assertEquals(CompanionItem("Potion", 3), state.items[1])
    }

    @Test
    fun `a position needs both coordinates`() {
        val xOnly = parse("""{"x":10}""")!!
        assertNotNull(xOnly.x)
        assertNull("half a coordinate is not a position", xOnly.position)

        val both = parse("""{"x":10,"z":-4}""")!!
        assertEquals(CompanionPosition(10f, -4f, null), both.position)
    }

    @Test
    fun `an angle without a position is kept but draws nothing`() {
        val state = parse("""{"angle":45}""")!!

        assertEquals(45f, state.angle)
        assertNull(state.position)
    }

    @Test
    fun `a position without an angle has no facing`() {
        val position = parse("""{"x":1,"z":2}""")!!.position!!

        assertEquals(1f, position.x)
        assertEquals(2f, position.z)
        assertNull(position.angle)
    }

    @Test
    fun `integer coordinates parse as floats`() {
        val position = parse("""{"x":120,"z":-48}""")!!.position!!

        assertEquals(120f, position.x)
        assertEquals(-48f, position.z)
    }

    @Test
    fun `broken coordinates are reported as absent, not as zero`() {
        assertNull(parse("""{"x":"left","z":2}""")!!.position)
        assertNull(parse("""{"x":null,"z":2}""")!!.position)
        assertNull(parse("""{"x":[],"z":2}""")!!.x)
        assertNull("NaN is not a place", parse("""{"x":"NaN","z":2}""")!!.x)
        assertNull(parse("""{"x":true,"z":2}""")!!.x)
    }

    @Test
    fun `a negative floor id is not a floor`() {
        assertNull(parse("""{"floor":-1}""")!!.floor)
        assertNull(parse("""{"floor":"twelve"}""")!!.floor)
        assertNull(parse("""{"floor":null}""")!!.floor)
    }

    @Test
    fun `a negative play time is not a play time`() {
        assertNull(parse("""{"playTimeSeconds":-5}""")!!.playSeconds)
        assertNull(parse("""{"playTimeSeconds":"soon"}""")!!.playSeconds)
        assertEquals(0L, parse("""{"playTimeSeconds":0}""")!!.playSeconds)
    }

    @Test
    fun `an item without a name is dropped`() {
        val items = parse("""{"items":[{"count":3},{"name":"Potion","count":2}]}""")!!.items

        assertEquals(listOf(CompanionItem("Potion", 2)), items)
    }

    @Test
    fun `an item name is trimmed and a blank name is not an item`() {
        val items = parse("""{"items":[{"name":"  Small Key  "},{"name":"   "}]}""")!!.items

        assertEquals(listOf(CompanionItem("Small Key", null)), items)
    }

    @Test
    fun `an item without a usable count keeps its name and no count`() {
        val items = parse(
            """{"items":[{"name":"A","count":0},{"name":"B","count":-2},{"name":"C"}]}"""
        )!!.items

        assertEquals(listOf(CompanionItem("A", null), CompanionItem("B", null), CompanionItem("C", null)), items)
        assertFalse(items.first().hasCount)
    }

    @Test
    fun `items that are not an array are no items, not a crash`() {
        assertTrue(parse("""{"items":{"name":"Key"}}""")!!.items.isEmpty())
        assertTrue(parse("""{"items":"Key"}""")!!.items.isEmpty())
        assertTrue(parse("""{"items":[1,2,3]}""")!!.items.isEmpty())
    }

    @Test
    fun `the item list is capped`() {
        val entries = (0 until CompanionStateParser.MAX_ITEMS + 10)
            .joinToString(",") { """{"name":"Item $it","count":1}""" }

        val items = parse("""{"items":[$entries]}""")!!.items

        assertEquals(CompanionStateParser.MAX_ITEMS, items.size)
        assertEquals("Item 0", items.first().name)
    }

    @Test
    fun `new fields count as content even without a party`() {
        assertTrue(parse("""{"items":[{"name":"Key"}]}""")!!.hasContent)
        assertTrue(parse("""{"floor":4}""")!!.hasContent)
        assertTrue(parse("""{"x":1,"z":2}""")!!.hasContent)
        assertTrue(parse("""{"playTimeSeconds":10}""")!!.hasContent)
        assertFalse(parse("""{"x":1}""")!!.hasContent)
    }

    @Test
    fun `a half-written document is still unreadable, whatever the new fields hold`() {
        assertNull(parse("""{"items":[{"name":"Key"}"""))
        assertNull(parse("""{"x":1,"z":"""))
    }
}
