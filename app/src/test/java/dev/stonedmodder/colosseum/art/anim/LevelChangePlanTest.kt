package dev.stonedmodder.colosseum.art.anim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The level / max-HP one-shot.
 *
 * Two zeroes must not count as a change: the port reports 0 for "not sent", so a naive comparison
 * between `Lv 0` and `Lv 0` would flash on every poll. The same rule covers a member whose level
 * arrives for the first time in a later poll — that is the data starting, not the Pokémon levelling.
 */
class LevelChangePlanTest {

    @Test
    fun `the first poll is never a change`() {
        val change = LevelChangePlan.between(null, MemberSnapshot(level = 5, maxHp = 21))

        assertEquals(LevelChangeKind.NONE, change.kind)
        assertFalse(change.active)
        assertNull(change.label)
        assertNull(change.description)
    }

    @Test
    fun `a level going up is a level up`() {
        val change = LevelChangePlan.between(MemberSnapshot(5, 21), MemberSnapshot(6, 24))

        assertEquals(LevelChangeKind.LEVEL_UP, change.kind)
        assertTrue(change.active)
        assertEquals("LEVEL UP", change.label)
        assertEquals("Level up to 6", change.description)
        assertEquals(1, LevelChangePlan.magnitude(change))
    }

    @Test
    fun `a level going down is a level down`() {
        val change = LevelChangePlan.between(MemberSnapshot(6, 24), MemberSnapshot(5, 21))

        assertEquals(LevelChangeKind.LEVEL_DOWN, change.kind)
        assertEquals("LEVEL DOWN", change.label)
    }

    @Test
    fun `max HP is watched when the level did not move`() {
        assertEquals(
            LevelChangeKind.MAX_HP_UP,
            LevelChangePlan.between(MemberSnapshot(5, 21), MemberSnapshot(5, 27)).kind
        )
        assertEquals(
            LevelChangeKind.MAX_HP_DOWN,
            LevelChangePlan.between(MemberSnapshot(5, 27), MemberSnapshot(5, 21)).kind
        )
        assertEquals("MAX HP UP", LevelChangePlan.between(MemberSnapshot(5, 21), MemberSnapshot(5, 27)).label)
        assertEquals(6, LevelChangePlan.magnitude(LevelChangePlan.between(MemberSnapshot(5, 21), MemberSnapshot(5, 27))))
    }

    @Test
    fun `a levelling member with more max HP reads as a level up`() {
        val change = LevelChangePlan.between(MemberSnapshot(5, 21), MemberSnapshot(6, 27))

        assertEquals(LevelChangeKind.LEVEL_UP, change.kind)
    }

    @Test
    fun `a level the port starts reporting is not a level change`() {
        assertEquals(
            LevelChangeKind.NONE,
            LevelChangePlan.between(MemberSnapshot(0, 21), MemberSnapshot(6, 21)).kind
        )
        assertEquals(
            LevelChangeKind.NONE,
            LevelChangePlan.between(MemberSnapshot(6, 21), MemberSnapshot(0, 21)).kind
        )
    }

    @Test
    fun `an unreported max HP never counts as a change`() {
        assertEquals(
            LevelChangeKind.NONE,
            LevelChangePlan.between(MemberSnapshot(5, 0), MemberSnapshot(5, 27)).kind
        )
        assertEquals(
            LevelChangeKind.NONE,
            LevelChangePlan.between(MemberSnapshot(5, 27), MemberSnapshot(5, 0)).kind
        )
    }

    @Test
    fun `max HP is still watched when the level is unknown on both polls`() {
        assertEquals(
            LevelChangeKind.MAX_HP_UP,
            LevelChangePlan.between(MemberSnapshot(0, 21), MemberSnapshot(0, 27)).kind
        )
    }

    @Test
    fun `nothing changing is not a highlight`() {
        val change = LevelChangePlan.between(MemberSnapshot(5, 21), MemberSnapshot(5, 21))

        assertEquals(LevelChangeKind.NONE, change.kind)
        assertNull(change.label)
        assertNull(change.description)
    }

    @Test
    fun `the same snapshot is recognised so a recomposition cannot restart the one-shot`() {
        assertTrue(LevelChangePlan.same(MemberSnapshot(5, 21), MemberSnapshot(5, 21)))
        assertFalse(LevelChangePlan.same(MemberSnapshot(5, 21), MemberSnapshot(6, 21)))
        assertFalse(LevelChangePlan.same(null, MemberSnapshot(5, 21)))
    }

    // The envelope -----------------------------------------------------------

    @Test
    fun `the highlight is invisible before it starts and after it ends`() {
        assertEquals(0f, LevelChangePlan.highlightAlpha(0f), 0.0001f)
        assertEquals(0f, LevelChangePlan.highlightAlpha(1f), 0.0001f)
        assertEquals(0f, LevelChangePlan.highlightAlpha(-0.5f), 0.0001f)
        assertEquals(0f, LevelChangePlan.highlightAlpha(1.5f), 0.0001f)
    }

    @Test
    fun `the highlight peaks quickly and then fades`() {
        assertEquals(1f, LevelChangePlan.highlightAlpha(LevelChangePlan.RISE_FRACTION), 0.0001f)

        var previous = LevelChangePlan.highlightAlpha(LevelChangePlan.RISE_FRACTION)
        (4..20).forEach { step ->
            val alpha = LevelChangePlan.highlightAlpha(step / 20f)
            assertTrue("step $step fades", alpha <= previous + 0.0001f)
            assertTrue("step $step is an opacity", alpha in 0f..1f)
            previous = alpha
        }
        assertTrue(LevelChangePlan.highlightAlpha(0.5f) > 0.3f)
        assertTrue(LevelChangePlan.highlightAlpha(0.9f) < 0.05f)
    }

    @Test
    fun `the row grows at the peak and is its normal size at the ends`() {
        assertEquals(1f, LevelChangePlan.highlightScale(0f), 0.0001f)
        assertEquals(1f, LevelChangePlan.highlightScale(1f), 0.0001f)
        assertEquals(
            1f + LevelChangePlan.PEAK_SCALE,
            LevelChangePlan.highlightScale(LevelChangePlan.RISE_FRACTION),
            0.0001f
        )
        assertTrue(LevelChangePlan.PEAK_SCALE in 0.01f..0.1f)
    }

    @Test
    fun `the change carries both ends so a badge can show the delta`() {
        val change = LevelChangePlan.between(MemberSnapshot(5, 21), MemberSnapshot(8, 33))

        assertNotNull(change.from)
        assertEquals(5, change.from!!.level)
        assertEquals(8, change.to.level)
        assertEquals(3, LevelChangePlan.magnitude(change))
    }
}
