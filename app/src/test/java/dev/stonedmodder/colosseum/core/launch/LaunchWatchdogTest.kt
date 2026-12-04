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
        // Zero dwell keeps the original "resume is enough" contract for unit tests that only
        // care about the happy path shape; production uses a non-zero dwell (see dwell tests).
        val verification = watchdog(clock).await(probe) // default dwell is production value

        assertEquals(LaunchOutcome.VERIFIED, verification.outcome)
        assertTrue(verification.verified)
        assertTrue(verification.resumed)
        assertTrue(verification.created)
        assertFalse(verification.destroyed)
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
        val dwell = 500L
        // Resume lands one poll before the deadline. The watchdog must still verify it — and the
        // dwell may push waitedMillis past the original timeout; that is intentional.
        val resumeAt = timeout - poll
        val probe = MutableProbe()

        val watchdog = LaunchWatchdog(
            timeoutMillis = timeout,
            pollIntervalMillis = poll,
            dwellMillis = dwell,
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
        assertTrue(verification.waitedMillis >= resumeAt + dwell)
        assertEquals("late resume", verification.detail)
    }

    @Test
    fun `resume then destroy inside the dwell is died-on-start not verified`() = runBlocking {
        // Field evidence (0.0.4 reports from Samsung S948U and Retroid Pocket Duo):
        // created=true, resumed=true, destroyed=true, finishing=true at the first 100 ms poll.
        // SDL_main returned immediately and called finish(). That is a failed start, not a game
        // the player closed. Declaring VERIFIED here is what made Diagnostics say "game running"
        // and "appeared after 0.1 s" while the player saw nothing.
        val clock = FakeClock()
        val probe = MutableProbe(
            GameWindowSnapshot(
                phase = GameWindowPhase.DESTROYED,
                created = true,
                resumed = true,
                destroyed = true,
                detail = "SdlGameActivity onDestroy after resuming (finishing=true)"
            )
        )

        val verification = watchdog(clock, timeoutMillis = 15_000L, pollIntervalMillis = 100L).await(probe)

        assertEquals(LaunchOutcome.DIED_ON_START, verification.outcome)
        assertFalse(verification.verified)
        assertTrue(verification.resumed)
        assertTrue(verification.destroyed)
    }

    @Test
    fun `resume that stays alive through the dwell is verified`() = runBlocking {
        val clock = FakeClock()
        val probe = MutableProbe(
            GameWindowSnapshot(
                phase = GameWindowPhase.RESUMED,
                created = true,
                resumed = true,
                detail = "SdlGameActivity onResume"
            )
        )
        val dwell = 500L
        val poll = 100L

        val verification = LaunchWatchdog(
            timeoutMillis = 15_000L,
            pollIntervalMillis = poll,
            dwellMillis = dwell,
            clock = clock::read,
            sleeper = { millis -> clock.advance(millis) }
        ).await(probe)

        assertEquals(LaunchOutcome.VERIFIED, verification.outcome)
        assertTrue(verification.verified)
        assertFalse(verification.destroyed)
        // Must have waited out the dwell, not returned on the first resume poll.
        assertTrue(verification.waitedMillis >= dwell)
    }

    @Test
    fun `destroy after a verified dwell does not rewrite the already-returned verdict`() = runBlocking {
        // Once the dwell has passed with the window still up, await() has already returned
        // VERIFIED. A later close is the player's; it is not this function's job. This test only
        // locks the dwell behaviour: staying resumed for the full dwell is enough.
        val clock = FakeClock()
        val probe = MutableProbe(
            GameWindowSnapshot(
                phase = GameWindowPhase.RESUMED,
                created = true,
                resumed = true,
                detail = "alive"
            )
        )
        val dwell = 300L
        var polls = 0
        val verification = LaunchWatchdog(
            timeoutMillis = 5_000L,
            pollIntervalMillis = 100L,
            dwellMillis = dwell,
            clock = clock::read,
            sleeper = { millis ->
                clock.advance(millis)
                polls++
                // After the dwell is satisfied the next read still shows resumed; destroy never
                // appears during await, which is the real "player closed later" case.
            }
        ).await(probe)

        assertEquals(LaunchOutcome.VERIFIED, verification.outcome)
        assertTrue(verification.waitedMillis >= dwell)
        assertTrue(polls >= 2)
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
