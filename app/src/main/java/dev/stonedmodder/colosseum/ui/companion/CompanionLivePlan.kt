/*
 * What the live face shows, decided without Android.
 *
 * The panel is read at arm's length on a 3.92" screen while the game runs on the other one, so the
 * party face is six rows of picture, name, level and a real HP bar — and nothing else. Like the art
 * face, every decision about *data* is made here and asserted on the JVM: which disc sprite belongs
 * to a party member, what to call a member the disc has no name for, what an empty slot looks like,
 * and what the face says when the port has written nothing.
 *
 * The rules are conservative. An empty slot is empty rather than a greyed-out guess, a level the
 * port did not send is not drawn as "Lv 0", and a Pokémon with no known maximum HP gets its current
 * HP in words instead of a bar that would invent a denominator.
 */

package dev.stonedmodder.colosseum.ui.companion

import dev.stonedmodder.colosseum.art.SpriteArt
import dev.stonedmodder.colosseum.core.companion.CompanionLive
import dev.stonedmodder.colosseum.core.companion.CompanionState
import dev.stonedmodder.colosseum.core.companion.PartyMember
import java.util.Locale

/** Colosseum's party screen has six slots. */
const val PARTY_CAPACITY = 6

/**
 * One row of the party face.
 *
 * @property slot 1..[PARTY_CAPACITY], the position in the party, not the console box.
 * @property member the port's record, or null for an empty slot.
 * @property spritePath the disc's sprite for [member]'s species, when the extraction kept one.
 * @property name the nickname, else the disc's species name, else "Species 196"; null when empty.
 * @property level "Lv 5", or null when the port did not send a level.
 * @property hp "19 / 21", or "19 HP" when no maximum was sent; null when neither is known.
 * @property hpFraction 0f..1f for the bar, or null when there is no maximum.
 * @property status a chip label ("SLP", "PSN", …) when the member is not healthy.
 * @property fainted true when the port sent a maximum and HP is zero.
 */
data class CompanionPartyRow(
    val slot: Int,
    val member: PartyMember? = null,
    val spritePath: String? = null,
    val name: String? = null,
    val level: String? = null,
    val hp: String? = null,
    val hpFraction: Float? = null,
    val status: String? = null,
    val fainted: Boolean = false
) {
    /** True for a slot the game has not filled. */
    val empty: Boolean get() = member == null

    /** What a screen reader says for the row. */
    val contentDescription: String
        get() = if (empty) {
            "Slot $slot, empty"
        } else {
            buildString {
                append(name ?: "Pokémon")
                level?.let { append(", ").append(it) }
                hp?.let { append(", ").append(it).append(" HP") }
                status?.let { append(", ").append(it) }
                if (fainted) append(", fainted")
            }
        }
}

/**
 * The live face, ready to paint.
 *
 * @property headline one line, always present.
 * @property detail one sentence under it; when there is no data this is where the plain reason
 *   lives, so the face never has to invent one.
 * @property rows exactly the party's capacity, filled and empty, so slots line up.
 * @property money formatted without a currency guess, or null when the port sent none.
 * @property map the map name as the port sent it, or null.
 */
data class CompanionLivePlan(
    val headline: String,
    val detail: String,
    val rows: List<CompanionPartyRow> = emptyList(),
    val money: String? = null,
    val map: String? = null
) {
    val hasRows: Boolean get() = rows.any { !it.empty }

    /** True when there is a header line to draw. */
    val hasHeaderData: Boolean get() = money != null || map != null

    /** "Money 3,000 · Map: The Under", or null when the port sent neither. */
    val headerLine: String?
        get() {
            val parts = buildList {
                money?.let { add("Money $it") }
                map?.let { add("Map: $it") }
            }
            return if (parts.isEmpty()) null else parts.joinToString(" · ")
        }
}

/**
 * Builds the live face for [live].
 *
 * @param sprites the disc's extracted sprites; only their paths and national numbers are read.
 * @param capacity 1..[PARTY_CAPACITY]; the caller passes fewer when the panel is shorter.
 */
fun planCompanionLive(
    live: CompanionLive,
    sprites: List<SpriteArt> = emptyList(),
    capacity: Int = PARTY_CAPACITY
): CompanionLivePlan {
    val wanted = capacity.coerceIn(1, PARTY_CAPACITY)
    return when (live) {
        CompanionLive.Idle -> CompanionLivePlan(
            headline = "Not in a game",
            detail = "Start the game on the top screen. The party, money and map appear here " +
                "while it runs."
        )

        CompanionLive.Absent -> CompanionLivePlan(
            headline = "Waiting for the game",
            detail = "The game is running but has not written its state yet. This page reads " +
                "the file once a second."
        )

        CompanionLive.Unreadable -> CompanionLivePlan(
            headline = "The update could not be read",
            detail = "The game's state file is empty or incomplete. Nothing is shown until it " +
                "can be read; this page tries again every second."
        )

        CompanionLive.Stale -> CompanionLivePlan(
            headline = "The game stopped updating",
            detail = "Its state file has not changed for a few seconds, so the last party is " +
                "not shown."
        )

        is CompanionLive.Live -> livePlan(live.state, sprites, wanted)
    }
}

/** The header line for a poll result, or null when there is no live money/map to show. */
fun companionHeaderLine(live: CompanionLive): String? =
    (live as? CompanionLive.Live)?.state?.let { state ->
        val parts = buildList {
            state.money?.let { add("Money ${formatMoney(it)}") }
            state.map?.takeIf { it.isNotBlank() }?.let { add("Map: $it") }
        }
        if (parts.isEmpty()) null else parts.joinToString(" · ")
    }

private fun livePlan(
    state: CompanionState,
    sprites: List<SpriteArt>,
    capacity: Int
): CompanionLivePlan {
    val rows = (0 until capacity).map { index ->
        val member = state.party.getOrNull(index)
        if (member == null) {
            CompanionPartyRow(slot = index + 1)
        } else {
            // Match on the species even when the PNG is missing: the disc's name for that species is
            // still real data, and losing it because the extractor skipped the file would make the
            // row say "Species 196" for no reason.
            val sprite = sprites.firstOrNull { it.national > 0 && it.national == member.species }
            CompanionPartyRow(
                slot = index + 1,
                member = member,
                spritePath = sprite?.takeIf { it.hasFile }?.path,
                name = partyName(member, sprite),
                level = member.level.takeIf { it > 0 }?.let { "Lv $it" },
                hp = hpLabel(member),
                hpFraction = member.hpFraction,
                status = statusLabel(member.status),
                fainted = member.fainted
            )
        }
    }

    val detail = when {
        state.party.isEmpty() -> "The game is running but its party is empty."
        else -> "Live from the running game. HP and status update about once a second."
    }
    return CompanionLivePlan(
        headline = "Party",
        detail = detail,
        rows = rows,
        money = state.money?.let(::formatMoney),
        map = state.map
    )
}

/**
 * A member's label: the player's nickname, else the disc's name for the species, else its number.
 *
 * The launcher has no species table of its own and will not ship one: "Umbreon" here can only come
 * from the disc's own page. When that page did not name the species, "Species 196" is the honest
 * label, exactly as the art face does it.
 */
private fun partyName(member: PartyMember, sprite: SpriteArt?): String {
    val nickname = member.nickname?.trim()
    if (!nickname.isNullOrEmpty()) return nickname
    val discName = sprite?.name?.trim()
    if (!discName.isNullOrEmpty()) return discName
    return "Species ${member.species}"
}

/**
 * "19 / 21", or "19 HP" when the port sent no maximum.
 *
 * Zero current HP with no maximum is nothing worth writing (0 HP could mean "not in the party on
 * this screen"), so that case stays blank.
 */
private fun hpLabel(member: PartyMember): String? = when {
    member.maxHp > 0 -> "${member.hp} / ${member.maxHp}"
    member.hp > 0 -> "${member.hp} HP"
    else -> null
}

/**
 * A short status chip, or null when healthy.
 *
 * Pokémon Colosseum is a Generation III game, whose status field is a bitfield: 1 sleep, 2 poison,
 * 4 burn, 8 freeze, 16 paralysis. A value outside those single bits is still shown, as "STATUS",
 * rather than guessed at as one condition.
 */
fun statusLabel(status: Int): String? = when (status) {
    0 -> null
    1 -> "SLP"
    2 -> "PSN"
    4 -> "BRN"
    8 -> "FRZ"
    16 -> "PAR"
    else -> "STATUS"
}

/** Grouped digits with no currency symbol: the port sends a number, not a denomination. */
fun formatMoney(money: Long?): String? =
    money?.takeIf { it >= 0 }?.let { String.format(Locale.ROOT, "%,d", it) }
