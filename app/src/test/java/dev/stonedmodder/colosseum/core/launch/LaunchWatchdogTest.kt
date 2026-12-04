package dev.stonedmodder.colosseum.core.launch

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Timing rules for a start that was issued but may not have produced a window.
 *
 * The clock is fake: every call to the sleeper advances it by the sleep duration, so the tests run
 * instantly and never depend on wall time. The probe is a mutable snapshot the test updates between
 * polls — the same shape [GameWindowObserver] feeds the production watchdog.
 */
class LaunchWatchdogTest {

    private class FakeClock(start: Long = 0L) {
        var now: Long = start
        fun read(): Long = now
        fun advance(millis: Long) {
            now += millis
        }
    }

    private class MutableProbe(var snapshot: GameWindowSnapshot = GameWindowSnapshot()) : GameWindowProbe {
        override fun snapshot(): GameWindowSnapshot = snapshot
    }

    private fun watchdog(
        clock: FakeClock,
        timeoutMillis: Long = 1_000L,
        pollIntervalMillis: Long = 100L
    ) = LaunchWatchdog(
        timeoutMillis = timeoutMillis,
        pollIntervalMillis = pollIntervalMillis,
        clock = clock::read,
        sleeper = { millis -> clock.advance(millis) }
    )

    @Test
    fun `activity resumed reports success`() = runBlocking {
        val clock = FakeClock()
        val probe = MutableProbe(
            GameWindowSnapshot(
                phase = GameWindowPhase.RESUMED,
                created = true,
                resumed = true,
                detail = "SdlGameActivity onResume"
            )
        )

        val verification = watchdog(clock).await(probe)

        assertEquals(LaunchOutcome.VERIFIED, verification.outcome)
        assertTrue(verification.verified)
        assertTrue(verification.resumed)
        assertTrue(verification.created)
        assertFalse(verification.destroyed)
        assertEquals(0, verification.waitedMillis)
        assertEquals(1, verification.attempts)
        assertEquals("SdlGameActivity onResume", verification.detail)
    }

    @Test
    fun `activity destroyed before resume reports died-on-start`() = runBlocking {
        val clock = FakeClock()
        val probe = MutableProbe(
            GameWindowSnapshot(
                phase = GameWindowPhase.DESTROYED,
                created = true,
                resumed = false,
                destroyed = true,
                detail = "SdlGameActivity onDestroy before it ever resumed"
            )
        )

        val verification = watchdog(clock).await(probe)

        assertEquals(LaunchOutcome.DIED_ON_START, verification.outcome)
        assertFalse(verification.verified)
        assertTrue(verification.created)
        assertTrue(verification.destroyed)
        assertFalse(verification.resumed)
    }

    @Test
    fun `timeout fires when nothing appears`() = runBlocking {
        val clock = FakeClock()
        val probe = MutableProbe() // stays ABSENT forever

        val verification = watchdog(clock, timeoutMillis = 500L, pollIntervalMillis = 100L).await(probe)

        assertEquals(LaunchOutcome.NO_WINDOW, verification.outcome)
        assertFalse(verification.verified)
        assertFalse(verification.created)
        assertFalse(verification.resumed)
        assertFalse(verification.destroyed)
        assertEquals(500L, verification.waitedMillis)
        assertTrue(verification.attempts >= 5)
        assertEquals(1, verification.timeoutSeconds)
    }

    @Test
    fun `no false positive when resume arrives just under the deadline`() = runBlocking {
        val clock = FakeClock()
        val timeout = 1_000L
        val poll = 100L
        // Resume lands one poll before the deadline. The next probe read must still see it as a
        // success rather than a timeout — that is the whole point of reading the probe before the
        // deadline check.
        val resumeAt = timeout - poll
        val probe = MutableProbe()

        val watchdog = LaunchWatchdog(
            timeoutMillis = timeout,
            pollIntervalMillis = poll,
            clock = clock::read,
            sleeper = { millis ->
                clock.advance(millis)
                if (clock.now >= resumeAt && !probe.snapshot.resumed) {
                    probe.snapshot = GameWindowSnapshot(
                        phase = GameWindowPhase.RESUMED,
                        created = true,
                        resumed = true,
                        detail = "late resume"
                    )
                }
            }
        )

        val verification = watchdog.await(probe)

        assertEquals(LaunchOutcome.VERIFIED, verification.outcome)
        assertTrue(verification.verified)
        // Waited time is the clock at the successful read; it may equal the deadline if the resume
        // was installed during the sleep that landed on it — that is still verified, not timed out.
        assertTrue(verification.waitedMillis <= timeout)
        assertTrue(verification.waitedMillis >= resumeAt)
        assertEquals("late resume", verification.detail)
    }

    @Test
    fun `resume after a previous destroy still counts as verified`() = runBlocking {
        // A destroy after a resume is a game that closed; the launch itself worked.
        val clock = FakeClock()
        val probe = MutableProbe(
            GameWindowSnapshot(
                phase = GameWindowPhase.DESTROYED,
                created = true,
                resumed = true,
                destroyed = true,
                detail = "closed after play"
            )
        )

        val verification = watchdog(clock).await(probe)

        assertEquals(LaunchOutcome.VERIFIED, verification.outcome)
        assertTrue(verification.verified)
        assertTrue(verification.destroyed)
    }

    @Test
    fun `created but never resumed times out`() = runBlocking {
        val clock = FakeClock()
        val probe = MutableProbe(
            GameWindowSnapshot(
                phase = GameWindowPhase.CREATED,
                created = true,
                resumed = false
            )
        )

        val verification = watchdog(clock, timeoutMillis = 300L, pollIntervalMillis = 100L).await(probe)

        assertEquals(LaunchOutcome.NO_WINDOW, verification.outcome)
        assertTrue(verification.created)
        assertFalse(verification.resumed)
        assertFalse(verification.destroyed)
    }

    @Test
    fun `timeout seconds round up from the millisecond budget`() {
        assertEquals(15, LaunchWatchdog(timeoutMillis = 15_000L).timeoutSeconds)
        assertEquals(1, LaunchWatchdog(timeoutMillis = 1L).timeoutSeconds)
        assertEquals(2, LaunchWatchdog(timeoutMillis = 1_001L).timeoutSeconds)
    }
}
