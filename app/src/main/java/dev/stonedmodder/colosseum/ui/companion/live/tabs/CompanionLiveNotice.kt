/*
 * What every live tab says when the game is not giving it anything.
 *
 * The party, map, inventory and session tabs all read the same file and all have the same four
 * ways of having nothing to read. Saying them once, in one place, is what keeps the four tabs from
 * drifting into four different explanations of the same silence — and keeps every one of them
 * honest about *why* it is empty instead of showing a blank card.
 */

package dev.stonedmodder.colosseum.ui.companion.live.tabs

import dev.stonedmodder.colosseum.core.companion.CompanionLive

/**
 * One plain-language sentence pair for a tab that has no live data.
 *
 * @property headline what happened, short enough for a tab's title line.
 * @property detail why it happened and what the tab does about it.
 */
data class CompanionLiveNotice(
    val headline: String,
    val detail: String
)

/**
 * The reason [live] carries no data, or null when it does.
 *
 * [CompanionLive.Live] is the only case with data, even when the document itself was sparse: a
 * `Live` state with an empty bag is the port saying "no items", which is different from the port
 * never having written anything.
 */
fun companionLiveNotice(live: CompanionLive): CompanionLiveNotice? = when (live) {
    is CompanionLive.Live -> null

    CompanionLive.Idle -> CompanionLiveNotice(
        headline = "Not in a game",
        detail = "Start the game on the top screen. This tab draws only what the port writes " +
            "while it runs."
    )

    CompanionLive.Absent -> CompanionLiveNotice(
        headline = "Waiting for the game",
        detail = "The game is running but has not written its state yet. This page reads the " +
            "file once a second."
    )

    CompanionLive.Unreadable -> CompanionLiveNotice(
        headline = "The update could not be read",
        detail = "The game's state file is empty or incomplete, so nothing is shown until it " +
            "can be read."
    )

    CompanionLive.Stale -> CompanionLiveNotice(
        headline = "The game stopped updating",
        detail = "Its state file has not changed for a few seconds, so its last contents are " +
            "not shown."
    )
}
