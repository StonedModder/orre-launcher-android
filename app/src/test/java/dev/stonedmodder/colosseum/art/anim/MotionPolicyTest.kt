package dev.stonedmodder.colosseum.art.anim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The system animation scale.
 *
 * The panel must be usable with animations switched off — accessibility settings and Developer
 * options both set the scale to zero — so "off" is a state to test, not an edge case to hope about.
 */
class MotionPolicyTest {

    @Test
    fun `a normal scale is normal`() {
        assertEquals(1f, MotionPolicy.normalise(1f), 0f)
        assertTrue(MotionPolicy.enabled(1f))
        assertFalse(MotionPolicy.snap(1f))
    }

    @Test
    fun `zero means off`() {
        assertEquals(0f, MotionPolicy.normalise(0f), 0f)
        assertFalse(MotionPolicy.enabled(0f))
        assertTrue(MotionPolicy.snap(0f))
        assertEquals(0, MotionPolicy.durationMillis(400, 0f))
    }

    @Test
    fun `non-finite and negative scales are treated as off`() {
        listOf(-1f, Float.NaN, Float.NEGATIVE_INFINITY).forEach { scale ->
            assertFalse("$scale is off", MotionPolicy.enabled(scale))
            assertEquals(0, MotionPolicy.durationMillis(400, scale))
        }
    }

    @Test
    fun `a huge scale is capped instead of stretching a bar for minutes`() {
        assertEquals(MotionPolicy.MAX_SCALE, MotionPolicy.normalise(500f), 0f)
        assertEquals((400 * MotionPolicy.MAX_SCALE).toInt(), MotionPolicy.durationMillis(400, 500f))
    }

    @Test
    fun `durations follow the scale`() {
        assertEquals(400, MotionPolicy.durationMillis(400, 1f))
        assertEquals(200, MotionPolicy.durationMillis(400, 0.5f))
        assertEquals(800, MotionPolicy.durationMillis(400, 2f))
    }

    @Test
    fun `a duration never rounds away to zero while animations are on`() {
        assertEquals(1, MotionPolicy.durationMillis(400, 0.001f))
        assertEquals(1, MotionPolicy.durationMillis(1, 0.4f))
    }

    @Test
    fun `a zero base duration stays zero`() {
        assertEquals(0, MotionPolicy.durationMillis(0, 1f))
        assertEquals(0, MotionPolicy.durationMillis(-5, 1f))
    }

    @Test
    fun `progress is pinned at both ends and linear in between`() {
        assertEquals(0f, MotionPolicy.progress(0, 400), 0f)
        assertEquals(0.5f, MotionPolicy.progress(200, 400), 0f)
        assertEquals(1f, MotionPolicy.progress(400, 400), 0f)
        assertEquals(1f, MotionPolicy.progress(900, 400), 0f)
        assertEquals(0f, MotionPolicy.progress(-10, 400), 0f)
    }

    @Test
    fun `a zero-length animation is already finished`() {
        assertEquals(1f, MotionPolicy.progress(0, 0), 0f)
        assertEquals(1f, MotionPolicy.progress(50, 0), 0f)
    }
}
