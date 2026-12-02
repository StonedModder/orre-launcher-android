/*
 * Polling the port's state file into one StateFlow.
 *
 * The port rewrites the file once a second, so a poll a second is enough to keep the panel live
 * without waking the process more than the writer does. Polling only happens while the game is
 * marked running: a launcher that reads a leftover file after the game exits would show the last
 * party forever, which is exactly the "stale data" this feature must not produce.
 *
 * The file is offered through [CompanionStateSource] rather than touched here, so the parser and the
 * polling loop can be tested on the JVM with a fake source and virtual time.
 */

package dev.stonedmodder.colosseum.core.companion

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** One read of the state file: its text and when it was last written. */
data class CompanionStateFile(val text: String, val modifiedAt: Long = 0L)

/**
 * Where a poll gets its bytes.
 *
 * Null means the file is not there. A file that exists but cannot be read is also reported as null:
 * from the panel's point of view both are "no update", and the retry a second later is the same.
 */
fun interface CompanionStateSource {
    fun read(): CompanionStateFile?
}

/**
 * Reads [file] with a size cap.
 *
 * `lastModified()` is taken with the read, so [CompanionStateRepository] can tell a file that is
 * still being rewritten from one that was left behind.
 */
class FileCompanionStateSource(
    private val file: () -> File?,
    private val maxBytes: Long = MAX_BYTES
) : CompanionStateSource {

    override fun read(): CompanionStateFile? {
        val target = file() ?: return null
        if (!target.isFile) return null
        return try {
            // A runaway or corrupt writer must not turn every poll into a large allocation. The
            // empty text parses as unreadable, which is the honest answer for a file no port wrote.
            if (target.length() > maxBytes) {
                CompanionStateFile(text = "", modifiedAt = target.lastModified())
            } else {
                CompanionStateFile(
                    text = target.readText(Charsets.UTF_8),
                    modifiedAt = target.lastModified()
                )
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    companion object {
        /** The real document is under a kilobyte; this is only a guard against a runaway writer. */
        const val MAX_BYTES = 512L * 1024
    }
}

/**
 * Owns [CompanionLive] and the loop that fills it.
 *
 * One instance lives in the app container, so the main window and the second-screen activity read
 * the same snapshot and cannot disagree about the party.
 */
class CompanionStateRepository(
    private val source: CompanionStateSource,
    private val clock: () -> Long = System::currentTimeMillis,
    /**
     * How old a file may be before it stops counting as live. The port writes once a second, so ten
     * seconds is five missed writes: long enough to survive a load screen, short enough that a dead
     * game does not leave its last party on the panel. Zero or less disables the check.
     */
    private val staleAfterMs: Long = STALE_AFTER_MS
) {

    private val _live = MutableStateFlow<CompanionLive>(CompanionLive.Idle)

    /** What the panel draws. Never null; [CompanionLive.Idle] means the game is not running. */
    val live: StateFlow<CompanionLive> = _live.asStateFlow()

    private var job: Job? = null

    /**
     * Read the file once.
     *
     * Public because it is the whole behaviour and the loop is only a timer around it; a caller
     * that wants a refresh on resume can ask for one without starting a second loop.
     */
    fun poll() {
        val file = source.read()
        if (file == null) {
            _live.value = CompanionLive.Absent
            return
        }
        val parsed = CompanionStateParser.parse(file.text)
        if (parsed == null) {
            _live.value = CompanionLive.Unreadable
            return
        }
        if (staleAfterMs > 0 && file.modifiedAt > 0 && clock() - file.modifiedAt > staleAfterMs) {
            _live.value = CompanionLive.Stale
            return
        }
        _live.value = CompanionLive.Live(parsed, file.modifiedAt)
    }

    /**
     * Poll once a second while [running] is true, and idle otherwise.
     *
     * `collectLatest` cancels the polling body the moment the game stops, so no read happens after
     * the launcher has decided the game is over. Calling this twice is a no-op; call [stop] first to
     * replace the loop.
     */
    fun start(
        scope: CoroutineScope,
        running: Flow<Boolean>,
        intervalMs: Long = POLL_INTERVAL_MS
    ) {
        if (job?.isActive == true) return
        job = scope.launch {
            running.distinctUntilChanged().collectLatest { inGame ->
                if (!inGame) {
                    _live.value = CompanionLive.Idle
                    return@collectLatest
                }
                while (true) {
                    poll()
                    delay(intervalMs)
                }
            }
        }
    }

    /** Stop polling. The last value is kept, but [live] goes back to [CompanionLive.Idle]. */
    fun stop() {
        job?.cancel()
        job = null
        _live.value = CompanionLive.Idle
    }

    companion object {
        /** The port's own write cadence. */
        const val POLL_INTERVAL_MS = 1_000L

        /** Five missed writes. */
        const val STALE_AFTER_MS = 10_000L
    }
}
