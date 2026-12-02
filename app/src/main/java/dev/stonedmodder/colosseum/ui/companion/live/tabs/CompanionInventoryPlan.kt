/*
 * The inventory tab, decided without Android.
 *
 * The port has no obligation to publish items, and today it does not: `items` is an optional array
 * the bag and PC will fill in when the port lane reads them. So the tab has two honest shapes —
 * the rows the port sent, or a plain sentence saying it sent none. What it must never do is show an
 * empty-looking list that reads as "you have nothing", because an unreported bag and an empty bag
 * are different facts.
 */

package dev.stonedmodder.colosseum.ui.companion.live.tabs

import dev.stonedmodder.colosseum.core.companion.CompanionLive
import dev.stonedmodder.colosseum.core.companion.CompanionItem

/**
 * One bag/PC row.
 *
 * @property name the game's name for the item, as sent.
 * @property count "×3", or null when the port sent a name without a count.
 * @property contentDescription what a screen reader says: "Potion, 3" or "Potion, count not
 *   reported". The visible "×" is punctuation, not something to read out.
 */
data class CompanionInventoryRow(
    val name: String,
    val count: String? = null,
    val contentDescription: String
)

/**
 * The inventory tab, ready to paint.
 *
 * @property heading one line, always present.
 * @property detail one sentence: the count when there are rows, the reason there are none when
 *   there are not.
 * @property rows in the port's own order; it is the game's bag, not the panel's list.
 */
data class CompanionInventoryPlan(
    val heading: String,
    val detail: String,
    val rows: List<CompanionInventoryRow> = emptyList()
) {
    val isEmpty: Boolean get() = rows.isEmpty()
}

/**
 * Builds the inventory tab for [live].
 *
 * A `Live` update with no `items` key and a `Live` update with `"items":[]` are the same thing to
 * the reader — the port did not report items — so both get the same sentence rather than one of
 * them being presented as an empty bag.
 */
fun planCompanionInventory(live: CompanionLive): CompanionInventoryPlan {
    val state = (live as? CompanionLive.Live)?.state
    if (state == null) {
        val notice = companionLiveNotice(live)
        return CompanionInventoryPlan(
            heading = notice?.headline ?: "Inventory",
            detail = notice?.detail ?: "The port has not reported items."
        )
    }

    val rows = state.items.map(::inventoryRow)
    return CompanionInventoryPlan(
        heading = "Inventory",
        detail = when (rows.size) {
            0 -> "The port is not reporting items yet. Nothing is listed rather than guessed at."
            1 -> "1 item reported by the port."
            else -> "${rows.size} items reported by the port."
        },
        rows = rows
    )
}

private fun inventoryRow(item: CompanionItem): CompanionInventoryRow {
    val count = item.count?.takeIf { it > 0 }
    return CompanionInventoryRow(
        name = item.name,
        count = count?.let { "×$it" },
        contentDescription = if (count != null) {
            "${item.name}, $count"
        } else {
            "${item.name}, count not reported"
        }
    )
}
