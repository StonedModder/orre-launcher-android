/*
 * The launcher's own words for every step of a launch.
 *
 * A failed launch is silent today: the Play card asks the repository to start the activity, the
 * activity does not appear, and nothing in the log says which of the four things that can go wrong
 * did. These helpers are the vocabulary for that gap — one sentence per stage, worded so a player
 * reading the console (and a maintainer reading the pasted report) can tell where the attempt
 * stopped:
 *
 *     Launch: disk  (a) request native-core build X for disc GC6E01
 *
 * The launch path itself is not edited here: it calls [LaunchTrace]'s methods, which write through
 * the EventLog it was built from. Keeping the wording here means the strings can be asserted in a
 * JVM test and the report's log section stays readable.
 */

package dev.stonedmodder.colosseum.core.diagnostics

import dev.stonedmodder.colosseum.core.EventLog
import dev.stonedmodder.colosseum.core.LaunchResult
import dev.stonedmodder.colosseum.core.LogLevel
import dev.stonedmodder.colosseum.core.NativeCore

/** The exact sentences. Pure functions, so every one is pinned by a test. */
object LaunchMessages {

    /** Step 1: the launcher has chosen a core and is about to hand it the disc. */
    fun requestingCore(discGameId: String?, core: NativeCore.Installed): String {
        val disc = discGameId?.takeIf { it.isNotBlank() } ?: "an unreadable disc"
        val abi = core.path.substringAfterLast('/').let { name ->
            // The ABI is the directory the library sits in inside an APK layout; callers that know
            // it pass it separately, so this is only a fallback for the log line.
            if (name.isBlank()) "unknown library" else name
        }
        return "Launch: requesting native-core build ${core.buildId} for disc $disc ($abi)"
    }

    /**
     * Step 1 with an explicit ABI, for a caller that already resolved one.
     *
     * `Launch: requesting native-core build v0.1.0+gc6e01 for disc GC6E01, armeabi-v7a`
     */
    fun requestingCore(discGameId: String?, buildId: String, abi: String?): String {
        val disc = discGameId?.takeIf { it.isNotBlank() } ?: "an unreadable disc"
        val shape = abi?.takeIf { it.isNotBlank() } ?: "unknown ABI"
        return "Launch: requesting native-core build $buildId for disc $disc, $shape"
    }

    /** Step 2: the intent has been handed to Android. Nothing has happened yet. */
    fun activityStarting(discGameId: String?): String {
        val disc = discGameId?.takeIf { it.isNotBlank() } ?: "no disc id"
        return "Launch: startActivity sent for disc $disc; waiting for the game window."
    }

    /** Step 3: `startActivity` came back without throwing. It proves only that Android accepted it. */
    fun activityReturned(): String =
        "Launch: startActivity returned without error. That is not proof the game started."

    /**
     * Step 4, the one that was missing: no window appeared inside the launcher's timeout.
     *
     * Phrased with the elapsed time so a support reader can tell a slow cold start from a core that
     * was refused before it drew anything.
     */
    fun noWindow(waitedMillis: Long): String =
        "Launch: no game window appeared within ${seconds(waitedMillis)}. Either the core refused to " +
            "load, or the game activity finished before it drew — check the lines above for the reason."

    /** The launch was refused by the repository before any activity was sent. */
    fun refused(result: LaunchResult): String {
        val message = result.message?.takeIf { it.isNotBlank() }
        val route = result.route.ifBlank { "unknown" }
        return if (message == null) {
            "Launch: refused before starting (route: $route)."
        } else {
            "Launch: refused before starting (route: $route) — $message"
        }
    }

    /** The activity reported itself up; the launcher is now a control panel. */
    fun running(): String = "Launch: the game window is up; the launcher is now a control panel."

    /** `8 s` for 8000 ms, `1.5 s` for 1500 — short enough for one log line. */
    fun seconds(millis: Long): String {
        if (millis <= 0) return "0 s"
        val whole = millis / 1000
        val tenths = (millis % 1000) / 100
        return if (tenths == 0L) "$whole s" else "$whole.${tenths} s"
    }
}

/**
 * Writes the launch stages into an [EventLog].
 *
 * Constructed once by the launch path and called at each step. The sink is a function rather than
 * the log itself so a test can collect lines without coroutines:
 *
 *     val trace = LaunchTrace { level, text -> collected += "$level $text" }
 */
class LaunchTrace(private val write: (LogLevel, String) -> Unit) {

    /** Step 1. Warns when the chosen core was built for a different disc than the one chosen. */
    fun coreRequested(discGameId: String?, core: NativeCore.Installed, abi: String? = null) {
        val text = LaunchMessages.requestingCore(discGameId, core.buildId, abi)
        if (core.accepts(discGameId)) {
            write(LogLevel.INFO, text)
        } else {
            write(LogLevel.WARN, "$text — this core was built for ${core.discId}")
        }
    }

    /** Step 2: the activity was sent. */
    fun activityStarting(discGameId: String?) {
        write(LogLevel.INFO, LaunchMessages.activityStarting(discGameId))
    }

    /** Step 3: it came back. */
    fun activityReturned() {
        write(LogLevel.DEBUG, LaunchMessages.activityReturned())
    }

    /** Step 4: the timeout expired with no window. This is the line that was never written. */
    fun windowMissing(waitedMillis: Long) {
        write(LogLevel.ERROR, LaunchMessages.noWindow(waitedMillis))
    }

    /** The repository refused the launch for a reason it can name. */
    fun refused(result: LaunchResult) {
        write(LogLevel.WARN, LaunchMessages.refused(result))
    }

    /** The game is up. */
    fun running() {
        write(LogLevel.INFO, LaunchMessages.running())
    }

    /** One line for whatever [result] the repository returned, so both outcomes are covered. */
    fun result(result: LaunchResult) {
        if (result.route == "native-core" && result.ok) running() else refused(result)
    }
}

/** A trace that writes straight into this log, for the launch path's convenience. */
fun EventLog.launchTrace(): LaunchTrace = LaunchTrace { level, text -> log(level, text) }
