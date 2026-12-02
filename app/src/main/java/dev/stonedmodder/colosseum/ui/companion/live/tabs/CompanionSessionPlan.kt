/*
 * The session tab, decided without Android.
 *
 * This is the tab a player opens when they want to know "where am I and how long have I been here".
 * Half of it is live (money, floor, played time as the port reports them) and half of it is what
 * the launcher already knows (the disc, the saves it holds, the build that is running). The two
 * halves are labelled the same way and every absent value says it is absent — there is no default
 * money, no assumed play time and no invented build id.
 */

package dev.stonedmodder.colosseum.ui.companion.live.tabs

import dev.stonedmodder.colosseum.core.LauncherState
import dev.stonedmodder.colosseum.core.NativeCore
import dev.stonedmodder.colosseum.core.companion.CompanionLive
import dev.stonedmodder.colosseum.ui.companion.formatMoney

/** What a live row says when the game is running but the field is not in its update. */
const val SESSION_NOT_REPORTED: String = "Not reported by the port"

/** What a live row says when there is no game to read. */
const val SESSION_NO_GAME: String = "Not in a game"

/**
 * One line of the session tab.
 *
 * @property label what the row is, e.g. "Play time".
 * @property value the value as text; never blank.
 * @property known false when the value is a statement about missing data rather than data, so the
 *   face can render it muted without guessing from the string.
 */
data class CompanionSessionRow(
    val label: String,
    val value: String,
    val known: Boolean
)

/**
 * The session tab, ready to paint.
 *
 * @property headline one line, always present.
 * @property detail one sentence about where the values come from.
 * @property rows fixed set and order: play time, saves, money, floor, disc, build. Rows are never
 *   dropped, so a player comparing two glances sees the same shape.
 */
data class CompanionSessionPlan(
    val headline: String,
    val detail: String,
    val rows: List<CompanionSessionRow>
)

/**
 * Builds the session tab.
 *
 * [state] supplies the facts the launcher owns (saves, disc, build); [live] supplies the facts only
 * the running game has. When the game is stopped those rows say so, and the launcher's own rows
 * keep their real values instead of blanking with the game.
 */
fun planCompanionSession(state: LauncherState, live: CompanionLive): CompanionSessionPlan {
    val snapshot = (live as? CompanionLive.Live)?.state
    val playing = live is CompanionLive.Live

    fun liveRow(label: String, value: String?): CompanionSessionRow =
        CompanionSessionRow(
            label = label,
            value = value ?: if (playing) SESSION_NOT_REPORTED else SESSION_NO_GAME,
            known = value != null
        )

    val detail = when (live) {
        is CompanionLive.Live ->
            "Live from the running game. A value the port does not send is marked, not filled in."
        else -> companionLiveNotice(live)?.detail
            ?: "The game is not running. Disc, saves and build are read from this app."
    }

    return CompanionSessionPlan(
        headline = "Session",
        detail = detail,
        rows = listOf(
            liveRow("Play time", snapshot?.playSeconds?.let(::formatPlayTime)),
            savesRow(state),
            liveRow("Money", snapshot?.money?.let { formatMoney(it) }),
            liveRow("Floor", snapshot?.floor?.let { it.toString() }),
            discRow(state),
            buildRow(state)
        )
    )
}

/**
 * Played time as the panel prints it: coarse on purpose.
 *
 * A companion read in glances does not need seconds once the number is in hours, and a long
 * Colosseum save reads better as "42 h 5 min" than as "151500 s".
 */
fun formatPlayTime(seconds: Long): String {
    val total = seconds.coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    return when {
        hours > 0 && minutes > 0 -> "$hours h $minutes min"
        hours > 0 -> "$hours h"
        minutes > 0 -> "$minutes min"
        else -> "$total s"
    }
}

/**
 * How many saves this launcher holds for this disc, and how many in total.
 *
 * A save whose own game id does not match the chosen disc is counted in the total but not in the
 * disc's number: a memory card can hold two games, and "3 saves" would otherwise imply three of
 * this one.
 */
private fun savesRow(state: LauncherState): CompanionSessionRow {
    val total = state.saves.size
    if (total == 0) {
        return CompanionSessionRow("Saves", "None in the library", known = true)
    }
    val discId = state.disc?.gameId
    val matching = discId?.let { id -> state.saves.count { it.gameId.equals(id, true) } }
    return CompanionSessionRow(
        label = "Saves",
        value = when {
            discId == null || matching == null -> "$total in the library"
            matching == 0 -> "$total in the library · none for this disc"
            else -> "$matching for $discId · $total in the library"
        },
        known = true
    )
}

/** The disc's own ids: the game id and the revision, when its header was read. */
private fun discRow(state: LauncherState): CompanionSessionRow {
    val disc = state.disc ?: return CompanionSessionRow("Disc", "No disc image", known = false)
    val gameId = disc.gameId?.trim()?.takeIf { it.isNotEmpty() }
    val parts = buildList {
        add(gameId ?: "ID not read")
        disc.revision?.let { add("rev $it") }
    }
    return CompanionSessionRow("Disc", parts.joinToString(" · "), known = gameId != null)
}

/** The app's version and the core's own build id; neither is filled in when unknown. */
private fun buildRow(state: LauncherState): CompanionSessionRow {
    val app = state.appVersion.trim().takeIf { it.isNotEmpty() }
    val core = (state.nativeCore as? NativeCore.Installed)
        ?.buildId
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    val value = buildString {
        append("App ").append(app ?: "version not reported")
        append(" · core ").append(core ?: "no build id")
    }
    return CompanionSessionRow("Build", value, known = app != null || core != null)
}
