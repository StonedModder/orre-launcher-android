package dev.stonedmodder.colosseum.core.data

import dev.stonedmodder.colosseum.core.LogLevel
import dev.stonedmodder.colosseum.core.TaskPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The log ring buffer and the task banner. */
class EventLogImplTest {

    private var now = 1_000L

    private fun log(capacity: Int = 500) = EventLogImpl(capacity) { now }

    @Test
    fun `lines are kept in order with their level and time`() {
        val log = log()
        now = 10
        log.log(LogLevel.INFO, "first")
        now = 20
        log.log(LogLevel.WARN, "second")
        assertEquals(listOf("first", "second"), log.lines.value.map { it.text })
        assertEquals(listOf(LogLevel.INFO, LogLevel.WARN), log.lines.value.map { it.level })
        assertEquals(20L, log.lines.value.last().at)
    }

    @Test
    fun `the buffer keeps only the newest lines`() {
        val log = log(capacity = 3)
        for (i in 1..10) log.log(LogLevel.DEBUG, "line $i")
        assertEquals(listOf("line 8", "line 9", "line 10"), log.lines.value.map { it.text })
    }

    @Test
    fun `whitespace around a line is trimmed`() {
        val log = log()
        log.log(LogLevel.INFO, "  padded  ")
        assertEquals("padded", log.lines.value.single().text)
    }

    @Test
    fun `a task moves through its phases`() {
        val log = log()
        now = 5
        log.startTask("HD texture pack", "Downloading", total = 1000)
        val started = log.task.value
        assertEquals(TaskPhase.PREPARING, started.phase)
        assertEquals("HD texture pack", started.title)
        assertEquals(1000L, started.total)
        assertEquals(5L, started.startedAt)
        assertTrue(started.running)

        log.setPhase(TaskPhase.DOWNLOADING, "Downloading the HD texture pack", 400, 1000)
        assertEquals(TaskPhase.DOWNLOADING, log.task.value.phase)
        assertEquals(400L, log.task.value.done)
        assertEquals(0.4f, log.task.value.fraction!!, 0.001f)

        log.finishTask("Installed 12 textures")
        assertEquals(TaskPhase.DONE, log.task.value.phase)
        assertEquals(1000L, log.task.value.done)
        assertEquals("Installed 12 textures", log.task.value.detail)
        assertFalse(log.task.value.running)
        assertFalse(log.busy)
    }

    @Test
    fun `a phase change can keep the progress it inherits`() {
        val log = log()
        log.startTask("Task", "Working", total = 100)
        log.updateTask(done = 30)
        log.setPhase(TaskPhase.EXTRACTING, "Unpacking")
        assertEquals(30L, log.task.value.done)
        assertEquals(100L, log.task.value.total)
        assertEquals(TaskPhase.EXTRACTING, log.task.value.phase)
    }

    @Test
    fun `a task without a total has no fraction`() {
        val log = log()
        log.startTask("Verify", "Checking")
        assertNull(log.task.value.fraction)
        assertTrue(log.task.value.running)
    }

    @Test
    fun `a failed task carries its message`() {
        val log = log()
        log.startTask("HD texture pack", "Downloading", 10)
        log.failTask("The download failed its SHA-256 check.")
        assertEquals(TaskPhase.FAILED, log.task.value.phase)
        assertEquals("The download failed its SHA-256 check.", log.task.value.error)
        assertFalse(log.task.value.running)
    }

    @Test
    fun `a cancelled task is not running`() {
        val log = log()
        log.startTask("HD texture pack", "Downloading", 10)
        log.cancelTask()
        assertEquals(TaskPhase.CANCELLED, log.task.value.phase)
        assertFalse(log.task.value.running)
    }

    @Test
    fun `clearing removes the history but not the task`() {
        val log = log()
        log.log(LogLevel.INFO, "something")
        log.startTask("Task", "Working")
        log.clear()
        assertTrue(log.lines.value.isEmpty())
        assertEquals(TaskPhase.PREPARING, log.task.value.phase)
    }

    @Test
    fun `a detail is not erased by an update that has none`() {
        val log = log()
        log.startTask("Task", "Downloading the pack", 10)
        log.updateTask(done = 5)
        assertEquals("Downloading the pack", log.task.value.detail)
        log.updateTask("Checking")
        assertEquals("Checking", log.task.value.detail)
    }
}
