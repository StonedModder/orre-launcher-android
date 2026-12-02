/*
 * The live log and the long-task banner.
 *
 * Both windows (main and companion) draw from these two flows, and long tasks write to them from a
 * background dispatcher while the UI reads on the main thread, so every mutation is serialised and
 * every read is a snapshot.
 */

package dev.stonedmodder.colosseum.core.data

import dev.stonedmodder.colosseum.core.LogLevel
import dev.stonedmodder.colosseum.core.LogLine
import dev.stonedmodder.colosseum.core.TaskPhase
import dev.stonedmodder.colosseum.core.TaskState
import dev.stonedmodder.colosseum.core.textures.PhaseLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A ring buffer of the last [capacity] lines plus the current task.
 *
 * The buffer is bounded because the app logs downloads, installs and launches for the whole life of
 * the process; unbounded history is how a launcher becomes an out-of-memory crash on a 2 GB install.
 */
class EventLogImpl(
    private val capacity: Int = DEFAULT_CAPACITY,
    private val clock: () -> Long = System::currentTimeMillis
) : PhaseLog {

    private val lock = Any()
    private val buffer = ArrayDeque<LogLine>()
    private val mutableLines = MutableStateFlow<List<LogLine>>(emptyList())
    private val mutableTask = MutableStateFlow(TaskState())

    override val lines: StateFlow<List<LogLine>> = mutableLines.asStateFlow()
    override val task: StateFlow<TaskState> = mutableTask.asStateFlow()

    override fun log(level: LogLevel, text: String) {
        val line = LogLine(clock(), level, text.trim())
        synchronized(lock) {
            buffer.addLast(line)
            while (buffer.size > capacity) buffer.removeFirst()
            mutableLines.value = buffer.toList()
        }
    }

    override fun startTask(title: String, detail: String, total: Long) {
        synchronized(lock) {
            mutableTask.value = TaskState(
                phase = TaskPhase.PREPARING,
                title = title,
                detail = detail,
                done = 0,
                total = total.coerceAtLeast(0),
                startedAt = clock()
            )
        }
    }

    override fun updateTask(detail: String, done: Long, total: Long) {
        synchronized(lock) {
            val current = mutableTask.value
            mutableTask.value = current.copy(
                detail = detail.ifBlank { current.detail },
                done = if (done >= 0) done else current.done,
                total = if (total >= 0) total else current.total
            )
        }
    }

    override fun setPhase(phase: TaskPhase, detail: String, done: Long, total: Long) {
        synchronized(lock) {
            val current = mutableTask.value
            mutableTask.value = current.copy(
                phase = phase,
                detail = detail.ifBlank { current.detail },
                done = if (done >= 0) done else current.done,
                total = if (total >= 0) total else current.total,
                startedAt = if (current.startedAt == 0L) clock() else current.startedAt
            )
        }
    }

    override fun finishTask(detail: String) {
        synchronized(lock) {
            val current = mutableTask.value
            mutableTask.value = current.copy(
                phase = TaskPhase.DONE,
                detail = detail.ifBlank { current.detail },
                // A finished task is complete, not "left where the last report was".
                done = if (current.total > 0) current.total else current.done,
                error = null
            )
        }
    }

    override fun failTask(error: String) {
        synchronized(lock) {
            mutableTask.value = mutableTask.value.copy(
                phase = TaskPhase.FAILED,
                error = error,
                detail = error
            )
        }
    }

    override fun cancelTask() {
        synchronized(lock) {
            mutableTask.value = mutableTask.value.copy(phase = TaskPhase.CANCELLED)
        }
    }

    override fun clear() {
        synchronized(lock) {
            buffer.clear()
            mutableLines.value = emptyList()
        }
    }

    /** True while a long task is running; the UI uses it to keep the screen awake. */
    val busy: Boolean get() = mutableTask.value.running

    private companion object {
        /** Enough history to explain a failed 2 GB install, small enough to keep in memory. */
        const val DEFAULT_CAPACITY = 500
    }
}
