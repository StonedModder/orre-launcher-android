package dev.stonedmodder.colosseum.core.companion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The parser is the part that must never be wrong: it reads a file another process writes on a hot
 * path, and every failure mode here is a second screen lying to the player. These tests pin the
 * contract — a valid document becomes data, a damaged one becomes nothing, and no field is invented.
 */
class CompanionStateParserTest {

    private fun parse(text: String) = CompanionStateParser.parse(text)

    // Valid -----------------------------------------------------------------

    @Test
    fun `a full document parses into party, money and map`() {
        val state = parse(
            """
            {"party":[{"species":196,"level":5,"hp":19,"maxHp":21,"status":0},
                      {"species":197,"nickname":"Shade","level":7,"hp":24,"maxHp":24,"status":2}],
             "money":3000,"map":"The Under"}
            """.trimIndent()
        )

        assertTrue(state != null)
        state!!
        assertEquals(2, state.party.size)
        assertEquals(196, state.party[0].species)
        assertEquals(5, state.party[0].level)
        assertEquals(19, state.party[0].hp)
        assertEquals(21, state.party[0].maxHp)
        assertEquals("Shade", state.party[1].nickname)
        assertEquals(2, state.party[1].status)
        assertEquals(3000L, state.money)
        assertEquals("The Under", state.map)
    }

    @Test
    fun `the smallest valid document is an empty object, not a failure`() {
        val state = parse("{}")

        assertTrue(state != null)
        assertEquals(emptyList<PartyMember>(), state!!.party)
        assertNull(state.money)
        assertNull(state.map)
        assertFalse(state.hasContent)
    }

    @Test
    fun `unknown keys are ignored so a newer port does not blank the panel`() {
        val state = parse(
            """{"party":[{"species":196,"level":5,"hp":19,"maxHp":21,"status":0,"heldItem":1}],
                "money":3000,"map":"Pyrite","weather":2}"""
        )

        assertEquals(1, state!!.party.size)
        assertEquals(3000L, state.money)
    }

    @Test
    fun `a nickname is trimmed and a blank one becomes null`() {
        val state = parse(
            """{"party":[{"species":196,"nickname":"  Umbreon  "},{"species":197,"nickname":"   "}]}"""
        )

        assertEquals("Umbreon", state!!.party[0].nickname)
        assertNull(state.party[1].nickname)
    }

    @Test
    fun `hp above the maximum is kept as sent and the bar clamps`() {
        val member = parse("""{"party":[{"species":196,"hp":30,"maxHp":21}]}""")!!.party.single()

        assertEquals(30, member.hp)
        assertEquals(21, member.maxHp)
        assertEquals(1f, member.hpFraction)
    }

    @Test
    fun `the party is capped at six slots`() {
        val members = (0 until 12).joinToString(",") { """{"species":${it + 1}}""" }
        val state = parse("""{"party":[$members]}""")

        assertEquals(CompanionStateParser.MAX_PARTY, state!!.party.size)
        assertEquals(1, state.party.first().species)
        assertEquals(6, state.party.last().species)
    }

    // Tolerant of damage to fields --------------------------------------------

    @Test
    fun `a member without a species is dropped rather than shown as a Pokémon`() {
        val state = parse(
            """{"party":[{"level":5,"hp":19},{"species":196,"level":5,"hp":19}]}"""
        )

        assertEquals(1, state!!.party.size)
        assertEquals(196, state.party.single().species)
    }

    @Test
    fun `a member with wrong field types keeps the species and defaults the rest`() {
        val state = parse(
            """{"party":[{"species":196,"level":"five","hp":null,"maxHp":true,"status":{}}]}"""
        )

        val member = state!!.party.single()
        assertEquals(196, member.species)
        assertEquals(0, member.level)
        assertEquals(0, member.hp)
        assertEquals(0, member.maxHp)
        assertEquals(0, member.status)
    }

    @Test
    fun `negative numbers are floored at zero`() {
        val member = parse("""{"party":[{"species":196,"level":-3,"hp":-1,"maxHp":-9,"status":-2}]}""")!!
            .party.single()

        assertEquals(0, member.level)
        assertEquals(0, member.hp)
        assertEquals(0, member.maxHp)
        assertEquals(0, member.status)
    }

    @Test
    fun `negative money is not shown`() {
        assertNull(parse("""{"money":-5}""")!!.money)
    }

    @Test
    fun `a blank map is not a place name`() {
        assertNull(parse("""{"map":"   "}""")!!.map)
        assertNull(parse("""{"map":null}""")!!.map)
    }

    @Test
    fun `party that is not an array is an empty party, not a crash`() {
        val state = parse("""{"party":{"species":196}}""")

        assertTrue(state != null)
        assertTrue(state!!.party.isEmpty())
    }

    // Unreadable documents ----------------------------------------------------

    @Test
    fun `empty and whitespace-only files are unreadable`() {
        assertNull(parse(""))
        assertNull(parse("   \n\t "))
    }

    @Test
    fun `a truncated document is unreadable`() {
        assertNull(parse("""{"party":[{"species":196,"level":5,"hp":19"""))
        assertNull(parse("""{"party":[{"species":196}"""))
        assertNull(parse("""{"party":["""))
        assertNull(parse("""{"""))
    }

    @Test
    fun `malformed JSON is unreadable`() {
        assertNull(parse("not json at all"))
        assertNull(parse("""{party: [}"""))
        assertNull(parse("""{"party": [{"species": 196},]}"""))
        assertNull(parse("""{"money": 3 000}"""))
    }

    @Test
    fun `a top-level array, string or number is not a state document`() {
        assertNull(parse("[]"))
        assertNull(parse("[1,2,3]"))
        assertNull(parse("\"party\""))
        assertNull(parse("42"))
        assertNull(parse("null"))
    }

    @Test
    fun `a document larger than the cap is refused before parsing`() {
        val oversized = """{"map":"${"x".repeat(CompanionStateParser.MAX_TEXT)}"}"""
        assertNull(parse(oversized))
    }

    // Path resolution ---------------------------------------------------------

    @Test
    fun `COLO_COMPANION wins over the private-storage fallback`() {
        val fallback = File("/data/user/0/app/files/companion/state.json")
        val resolved = CompanionStatePath.resolve(
            env = { name -> if (name == CompanionStatePath.ENV) "/tmp/live.json" else null },
            fallback = fallback
        )

        assertEquals(File("/tmp/live.json"), resolved)
    }

    @Test
    fun `a blank COLO_COMPANION is treated as unset`() {
        val fallback = File("/data/user/0/app/files/companion/state.json")

        assertEquals(
            fallback,
            CompanionStatePath.resolve(env = { "   " }, fallback = fallback)
        )
        assertEquals(
            fallback,
            CompanionStatePath.resolve(env = { null }, fallback = fallback)
        )
    }

    @Test
    fun `the fallback lives beside the app's other private files`() {
        assertEquals(
            File("/data/user/0/app/files/companion/state.json"),
            CompanionStatePath.defaultUnder(File("/data/user/0/app/files"))
        )
    }
}
