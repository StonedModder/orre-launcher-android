package dev.stonedmodder.colosseum.core.companion

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The polling loop and the translation from file bytes to [CompanionLive].
 *
 * Virtual time is the point: the "once a second, and never after the game stops" behaviour is the
 * contract the panel depends on, and a test that really slept would prove nothing about it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CompanionStateRepositoryTest {

    private class FakeSource(var next: CompanionStateFile? = null) : CompanionStateSource {
        var reads = 0
            private set

        override fun read(): CompanionStateFile? {
            reads++
            return next
        }
    }

    private val valid = CompanionStateFile(
        text = """{"party":[{"species":196,"level":5,"hp":19,"maxHp":21,"status":0}],"money":3000}""",
        modifiedAt = 1_000
    )

    @Test
    fun `a missing file is absent, not an empty party`() {
        val repository = CompanionStateRepository(FakeSource(next = null), clock = { 1_000 })

        repository.poll()

        assertEquals(CompanionLive.Absent, repository.live.value)
    }

    @Test
    fun `an empty file is unreadable and keeps the last value out of the panel`() {
        val repository = CompanionStateRepository(FakeSource(CompanionStateFile("", 1_000)), clock = { 1_000 })

        repository.poll()

        assertEquals(CompanionLive.Unreadable, repository.live.value)
    }

    @Test
    fun `a valid file becomes live data`() {
        val repository = CompanionStateRepository(FakeSource(valid), clock = { 1_000 })

        repository.poll()

        val live = repository.live.value
        assertTrue(live is CompanionLive.Live)
        live as CompanionLive.Live
        assertEquals(1, live.state.party.size)
        assertEquals(196, live.state.party.single().species)
        assertEquals(3000L, live.state.money)
        assertEquals(1_000L, live.updatedAt)
    }

    @Test
    fun `a file that stopped being rewritten is stale, not live`() {
        val repository = CompanionStateRepository(
            FakeSource(valid),
            clock = { 5_000 },
            staleAfterMs = 1_000
        )

        repository.poll()

        assertEquals(CompanionLive.Stale, repository.live.value)
    }

    @Test
    fun `a file exactly at the stale boundary is still live`() {
        val repository = CompanionStateRepository(
            FakeSource(valid),
            clock = { 2_000 },
            staleAfterMs = 1_000
        )

        repository.poll()

        assertTrue(repository.live.value is CompanionLive.Live)
    }

    @Test
    fun `stale detection can be disabled`() {
        val repository = CompanionStateRepository(
            FakeSource(valid),
            clock = { 999_999 },
            staleAfterMs = 0
        )

        repository.poll()

        assertTrue(repository.live.value is CompanionLive.Live)
    }

    @Test
    fun `polls once a second only while the game runs`() = runTest {
        val source = FakeSource(valid)
        val repository = CompanionStateRepository(source, clock = { 1_000 }, staleAfterMs = 0)
        val running = MutableStateFlow(false)
        repository.start(backgroundScope, running, intervalMs = 1_000)
        runCurrent()

        assertEquals("no game, no reads", 0, source.reads)
        assertEquals(CompanionLive.Idle, repository.live.value)

        running.value = true
        runCurrent()
        assertEquals("the first poll is immediate", 1, source.reads)

        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(2, source.reads)

        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(3, source.reads)
    }

    @Test
    fun `stopping the game stops the reads and clears the panel`() = runTest {
        val source = FakeSource(valid)
        val repository = CompanionStateRepository(source, clock = { 1_000 }, staleAfterMs = 0)
        val running = MutableStateFlow(true)
        repository.start(backgroundScope, running, intervalMs = 1_000)
        runCurrent()
        assertEquals(1, source.reads)

        running.value = false
        runCurrent()
        assertEquals(CompanionLive.Idle, repository.live.value)

        val readsAfterStop = source.reads
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals("no polling after the game is over", readsAfterStop, source.reads)
    }

    @Test
    fun `starting twice does not start a second loop`() = runTest {
        val source = FakeSource(valid)
        val repository = CompanionStateRepository(source, clock = { 1_000 }, staleAfterMs = 0)
        val running = MutableStateFlow(true)
        repository.start(backgroundScope, running, intervalMs = 1_000)
        repository.start(backgroundScope, running, intervalMs = 1_000)
        runCurrent()

        assertEquals(1, source.reads)
    }

    @Test
    fun `stop leaves the flow idle`() = runTest {
        val source = FakeSource(valid)
        val repository = CompanionStateRepository(source, clock = { 1_000 }, staleAfterMs = 0)
        repository.start(backgroundScope, MutableStateFlow(true), intervalMs = 1_000)
        runCurrent()

        repository.stop()

        assertEquals(CompanionLive.Idle, repository.live.value)
    }
}
