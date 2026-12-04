/*
 * Did the game window actually appear?
 *
 * `startActivity` returning means the intent was accepted by the activity manager — nothing more.
 * The activity can start and die immediately (a native library that will not load, the wrong ABI,
 * a missing disc) and the player sees the launcher come back with no explanation. This file is the
 * part that can tell the difference, and it is pure Kotlin: a clock and a probe are injected, so
 * every timing rule is asserted on the JVM without Android.
 *
 * The vocabulary of launch routes the launcher emits (see [LaunchRoute]):
 *
 *   Refusals, decided before anything is started — pure, in `NativePortLauncher`:
 *     "no-disc"            no image chosen
 *     "disc-unsupported"   the image is not the release the port supports
 *     "disc-not-staged"    inspected but never copied, so there is no path to open
 *     "staged-missing"     the copy is gone or a different size
 *     "core-missing"       no native core installed
 *     "core-mismatch"      the core was built for another disc
 *   Start attempts:
 *     "native-core"        the start was issued (what `NativePortLauncher` returns)
 *     "launch-failed"      `startActivity` itself threw
 *   Verified starts — what `LauncherRepositoryImpl.launch()` returns after watching the window:
 *     "game-verified"      the game activity reached RESUMED inside the deadline
 *     "game-no-window"     nothing became visible before the deadline (timeout)
 *     "game-died-on-start" the activity was destroyed before it ever resumed
 *     "game-unverified"    no observer was available, so the start could not be proven either way
 */

package dev.stonedmodder.colosseum.core.launch

import kotlinx.coroutines.delay

/** Route strings for a start that has been watched, so a caller can branch instead of parsing prose. */
object LaunchRoute {
    const val GAME_VERIFIED = "game-verified"
    const val GAME_NO_WINDOW = "game-no-window"
    const val GAME_DIED_ON_START = "game-died-on-start"
    const val GAME_UNVERIFIED = "game-unverified"

    /** Every route the launcher can end on; documented in the file header, asserted by tests. */
    val ALL = listOf(
        "no-disc", "disc-unsupported", "disc-not-staged", "staged-missing",
        "core-missing", "core-mismatch", "native-core", "launch-failed",
        GAME_VERIFIED, GAME_NO_WINDOW, GAME_DIED_ON_START, GAME_UNVERIFIED
    )
}

/**
 * What the game activity looks like right now, as far as the app process can see.
 *
 * The flags are cumulative for the current launch: once the activity has been created it stays
 * [created] even after it is destroyed, which is what lets [LaunchWatchdog] tell "died on start"
 * (destroyed with [resumed] still false) from "ran and was closed" (destroyed after resuming).
 */
data class GameWindowSnapshot(
    val phase: GameWindowPhase = GameWindowPhase.ABSENT,
    val created: Boolean = false,
    /** True once the game activity has reached `onResume` at least once for this launch. */
    val resumed: Boolean = false,
    val destroyed: Boolean = false,
    /** Short human-readable note, e.g. the activity that was seen. Logged, never parsed. */
    val detail: String = ""
)

enum class GameWindowPhase {
    /** No game activity has been created in this process since the last reset. */
    ABSENT,

    /** Created but not resumed yet: the window exists, the game is still setting itself up. */
    CREATED,

    /** Resumed: the game has the screen. This is the proof the launch worked. */
    RESUMED,

    /** Destroyed. Before a resume it means the game died on start; after one, it means it ended. */
    DESTROYED
}

/** Reads the current state of the game window. Injected so the watchdog never touches Android. */
fun interface GameWindowProbe {
    fun snapshot(): GameWindowSnapshot
}

enum class LaunchOutcome {
    /** The game activity resumed inside the deadline. */
    VERIFIED,

    /** Nothing resumed before the deadline. */
    NO_WINDOW,

    /** The activity was destroyed before it ever resumed. */
    DIED_ON_START,

    /** No probe was available, so the start could not be observed. Never reported as success. */
    UNVERIFIED
}

/** The verdict of watching one start, with the evidence it was reached on. */
data class LaunchVerification(
    val outcome: LaunchOutcome,
    /** Seconds the watchdog was allowed to wait. Named so a log line can quote it. */
    val timeoutSeconds: Int,
    /** How long it actually took, in milliseconds. */
    val waitedMillis: Long = 0,
    /** How many times the probe was read. */
    val attempts: Int = 0,
    val created: Boolean = false,
    val resumed: Boolean = false,
    val destroyed: Boolean = false,
    val detail: String = ""
) {
    /** True only when the window was actually seen. `UNVERIFIED` is not success. */
    val verified: Boolean get() = outcome == LaunchOutcome.VERIFIED

    companion object {
        /** The observation could not be made at all (no Application, no lifecycle callbacks). */
        fun unavailable(timeoutSeconds: Int, detail: String): LaunchVerification =
            LaunchVerification(
                outcome = LaunchOutcome.UNVERIFIED,
                timeoutSeconds = timeoutSeconds,
                detail = detail
            )
    }
}

/**
 * Watches a [GameWindowProbe] until the game window resumes or the deadline passes.
 *
 * Time is injected twice, on purpose: [clock] says what time it is, and [sleeper] is how the loop
 * waits. Production passes `System::currentTimeMillis` and `delay`; a test passes a fake clock and
 * a sleeper that advances it, so the whole thing runs instantly and deterministically.
 *
 * The probe is read *before* the deadline is checked, so a resume that lands one millisecond under
 * the deadline counts as verified rather than being lost to loop ordering.
 *
 * @param timeoutMillis how long the game gets to reach `onResume`. Fifteen seconds is generous for
 *   a cold native library load and still bounded; the game is either drawing or it is not.
 * @param pollIntervalMillis how often the probe is read. The probe is a few volatile reads, so this
 *   is cheap, but nothing is gained by asking faster than a frame.
 */
class LaunchWatchdog(
    val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
    private val pollIntervalMillis: Long = DEFAULT_POLL_INTERVAL_MILLIS,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sleeper: suspend (Long) -> Unit = { delay(it) }
) {

    val timeoutSeconds: Int get() = ((timeoutMillis + 999) / 1000).toInt()

    suspend fun await(probe: GameWindowProbe): LaunchVerification {
        val startedAt = clock()
        val deadline = startedAt + timeoutMillis
        var attempts = 0
        var sawCreated = false
        var sawResumed = false
        var sawDestroyed = false
        var detail = ""

        while (true) {
            attempts++
            val snapshot = probe.snapshot()
            if (snapshot.created) sawCreated = true
            if (snapshot.resumed) sawResumed = true
            if (snapshot.destroyed) sawDestroyed = true
            if (snapshot.detail.isNotEmpty()) detail = snapshot.detail

            val now = clock()
            val verdict = when {
                // Checked first: a game that resumed and has since been closed still launched.
                sawResumed -> LaunchOutcome.VERIFIED
                sawDestroyed -> LaunchOutcome.DIED_ON_START
                now >= deadline -> LaunchOutcome.NO_WINDOW
                else -> null
            }
            if (verdict != null) {
                return LaunchVerification(
                    outcome = verdict,
                    timeoutSeconds = timeoutSeconds,
                    waitedMillis = (now - startedAt).coerceAtLeast(0),
                    attempts = attempts,
                    created = sawCreated,
                    resumed = sawResumed,
                    destroyed = sawDestroyed,
                    detail = detail
                )
            }

            // Never sleep past the deadline: the last read must land on the boundary, not after it.
            val remaining = (deadline - now).coerceAtLeast(1)
            sleeper(minOf(pollIntervalMillis, remaining))
        }
    }

    companion object {
        /**
         * Bound on "the window should be up by now".
         *
         * Chosen against the alternative failure this exists for: a jet-black screen nobody can
         * explain. Fifteen seconds is longer than any measured cold start on the Thor and short
         * enough that a player is still looking at the launcher when the message arrives.
         */
        const val DEFAULT_TIMEOUT_MILLIS = 15_000L

        const val DEFAULT_POLL_INTERVAL_MILLIS = 100L
    }
}

/**
 * A [NativePortStarter] that can also report whether its start produced a window.
 *
 * Implemented by `AndroidNativePortStarter` (see the same package's `GameWindowObserver`), so the
 * repository can ask for a verdict without knowing anything about `ActivityLifecycleCallbacks`.
 */
interface WindowVerifyingStarter : NativePortStarter {
    /** Waits for the game window to resume, or for the watchdog to give up. Never throws. */
    suspend fun awaitGameWindow(): LaunchVerification
}
