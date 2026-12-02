/*
 * The live state the native port writes while the game runs.
 *
 * The port owns the game's memory; the launcher only ever sees what the port chooses to publish.
 * That is a small JSON file, rewritten atomically once a second:
 *
 *   {"party":[{"species":196,"level":5,"hp":19,"maxHp":21,"status":0}],"money":3000,"map":"..."}
 *
 * Everything here is deliberately defensive. The file is written by another process on a hot path,
 * so it can be absent (the game is not running), empty (the port is starting), or half-written (the
 * writer did not rename). None of those may crash a poll or put a guess on the second screen: an
 * unreadable file becomes "unreadable", and absent becomes "absent". A value that is not in the
 * file is never supplied by the launcher.
 */

package dev.stonedmodder.colosseum.core.companion

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File

/**
 * One Pokémon in the party, exactly as the port reported it.
 *
 * Numeric fields default to 0 rather than to a plausible-looking value: 0 HP is a fainted Pokémon,
 * 0 max HP means the port did not send a bar, and 0 status means healthy. The UI decides how to
 * phrase an unknown, but it never receives an invented one.
 *
 * @property species national dex number (196 is Umbreon), which is also the key the disc's sprite
 *   table is sorted by.
 * @property nickname the player's name for it, or null when the port did not send one.
 * @property level 0 when the port did not say.
 * @property hp current HP; never negative.
 * @property maxHp maximum HP; 0 when the port did not send a bar.
 * @property status condition code, 0 when healthy.
 */
data class PartyMember(
    val species: Int,
    val nickname: String? = null,
    val level: Int = 0,
    val hp: Int = 0,
    val maxHp: Int = 0,
    val status: Int = 0
) {
    /** True when there is a real ratio to draw. */
    val hasHpBar: Boolean get() = maxHp > 0

    /** 0f..1f, or null when the port did not send a maximum. */
    val hpFraction: Float?
        get() = if (maxHp <= 0) null else (hp.toFloat() / maxHp).coerceIn(0f, 1f)

    /** True only when the port sent a maximum and the Pokémon is out of HP. */
    val fainted: Boolean get() = maxHp > 0 && hp <= 0
}

/**
 * One entry of the bag/Pc list, exactly as the port reported it.
 *
 * @property name the game's name for the item; always non-blank, because an unnamed entry cannot be
 *   shown as an item.
 * @property count how many the player holds, or null when the port sent a name without a count.
 *   The UI prints a name without a count rather than inventing "×1".
 */
data class CompanionItem(
    val name: String,
    val count: Int? = null
) {
    /** True when there is a real count to print. */
    val hasCount: Boolean get() = (count ?: 0) > 0
}

/**
 * The readable part of one port update.
 *
 * Every field after [map] was added later, with a default, so a document written by an older port
 * keeps parsing exactly as it did. Null (or an empty list) means the port did not report that
 * field — never that the value is zero.
 *
 * @property floor the room/floor id the player is on, or null when the port did not say.
 * @property items the bag/PC list; empty when the port does not report items.
 * @property x world x coordinate, in whatever units the port's own world uses, or null.
 * @property z world z coordinate, or null. [x] and [z] are reported together; a document with only
 *   one of them is treated as having no position, because half a coordinate cannot place a dot.
 * @property angle facing, in **degrees clockwise from north**, or null. The convention is fixed
 *   here so the compass needle and the port cannot disagree about what the number means.
 * @property playSeconds the save's played time in seconds, or null when the port did not send it.
 */
data class CompanionState(
    val party: List<PartyMember> = emptyList(),
    val money: Long? = null,
    val map: String? = null,
    val floor: Int? = null,
    val items: List<CompanionItem> = emptyList(),
    val x: Float? = null,
    val z: Float? = null,
    val angle: Float? = null,
    val playSeconds: Long? = null
) {
    /** True when the update carried something worth drawing. */
    val hasContent: Boolean
        get() = party.isNotEmpty() || money != null || map != null || floor != null ||
            items.isNotEmpty() || position != null || playSeconds != null

    /**
     * The player's position, or null when the port did not send both coordinates.
     *
     * Both are required: a dot needs two numbers, and drawing one from half a pair would be a
     * guess about where the player is.
     */
    val position: CompanionPosition?
        get() {
            val px = x ?: return null
            val pz = z ?: return null
            return CompanionPosition(px, pz, angle)
        }
}

/**
 * A place in the port's world.
 *
 * @property x east/west coordinate, as the port sent it.
 * @property z north/south coordinate, as the port sent it.
 * @property angle facing in degrees clockwise from north, or null when the port sent none.
 */
data class CompanionPosition(
    val x: Float,
    val z: Float,
    val angle: Float? = null
)

/**
 * What the last poll found.
 *
 * The distinction between [Absent] and [Unreadable] is the difference between "the game is not
 * running" and "the game is running but its update cannot be trusted", and the panel says each of
 * them in its own words. [Stale] is the third failure: the file is still there but has stopped
 * being rewritten, so its contents are no longer live.
 */
sealed interface CompanionLive {

    /** The game is not running, so nothing is being written. */
    data object Idle : CompanionLive

    /** The game is running but has not written a state file yet. */
    data object Absent : CompanionLive

    /** The file exists but is not JSON this launcher can read (empty, partial or corrupt). */
    data object Unreadable : CompanionLive

    /** The file exists but has not been rewritten recently, so it is not live. */
    data object Stale : CompanionLive

    /** The last good update, with the file's timestamp so the UI can age it if it wants to. */
    data class Live(val state: CompanionState, val updatedAt: Long = 0L) : CompanionLive
}

/**
 * Parses one port write.
 *
 * The parser is total: it returns null for anything it cannot read and never throws. Field-level
 * damage is tolerated (an unknown key, a string where a number was expected, a null), because a
 * newer port adding a field must not blank the panel; damage to the document itself is not (a
 * truncated document is not a party of zero).
 */
object CompanionStateParser {

    /** Colosseum's party is six slots; anything longer is not a party the game can produce. */
    const val MAX_PARTY = 6

    /**
     * The most item rows a document may carry. The real bag is far smaller than this; the cap keeps
     * a runaway writer from making the panel allocate an unbounded list.
     */
    const val MAX_ITEMS = 64

    /**
     * The largest document this will look at. The real file is under a kilobyte; the cap keeps a
     * runaway writer from making every poll allocate.
     */
    const val MAX_TEXT = 128 * 1024

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): CompanionState? {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_TEXT) return null
        val root = runCatching { json.parseToJsonElement(trimmed) }.getOrNull() as? JsonObject
            ?: return null

        val party = (root["party"] as? JsonArray)?.let { array ->
            array.asSequence()
                .mapNotNull { member(it) }
                .take(MAX_PARTY)
                .toList()
        }.orEmpty()

        val items = (root["items"] as? JsonArray)?.let { array ->
            array.asSequence()
                .mapNotNull { item(it) }
                .take(MAX_ITEMS)
                .toList()
        }.orEmpty()

        val money = (root["money"] as? JsonPrimitive)
            ?.takeUnless { it is JsonNull }
            ?.longOrNull
            ?.takeIf { it >= 0 }

        val map = (root["map"] as? JsonPrimitive)
            ?.takeUnless { it is JsonNull }
            ?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        return CompanionState(
            party = party,
            money = money,
            map = map,
            floor = root.number("floor")?.takeIf { it >= 0 },
            items = items,
            // Half a position is no position: a document that names only one axis is read as
            // "not reported" rather than paired with an invented zero.
            x = root.float("x"),
            z = root.float("z"),
            angle = root.float("angle")?.takeIf { it.isFinite() },
            playSeconds = root.long("playTimeSeconds")?.takeIf { it >= 0 }
        )
    }

    /**
     * One party entry, or null when it cannot be a Pokémon.
     *
     * A species number is the one field that has to be there: everything else can be omitted
     * honestly (a nickname is optional, a level can be unknown), but an entry with no species is
     * indistinguishable from an empty slot and is dropped rather than drawn as one.
     */
    private fun member(element: JsonElement): PartyMember? {
        val obj = element as? JsonObject ?: return null
        val species = obj.number("species")?.takeIf { it > 0 } ?: return null
        return PartyMember(
            species = species,
            nickname = obj.text("nickname"),
            level = obj.number("level")?.coerceAtLeast(0) ?: 0,
            hp = obj.number("hp")?.coerceAtLeast(0) ?: 0,
            maxHp = obj.number("maxHp")?.coerceAtLeast(0) ?: 0,
            status = obj.number("status")?.coerceAtLeast(0) ?: 0
        )
    }

    /**
     * One bag/PC entry, or null when it cannot be an item.
     *
     * The name is the one field that has to be there — an entry with no name has nothing to print.
     * A count is optional and is dropped when it is not a positive number, so "Potion" without a
     * count prints as just "Potion" instead of "×1".
     */
    private fun item(element: JsonElement): CompanionItem? {
        val obj = element as? JsonObject ?: return null
        val name = obj.text("name") ?: return null
        return CompanionItem(
            name = name,
            count = obj.number("count")?.takeIf { it > 0 }
        )
    }

    private fun JsonObject.number(key: String): Int? =
        (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.intOrNull

    private fun JsonObject.long(key: String): Long? =
        (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.longOrNull

    private fun JsonObject.float(key: String): Float? =
        (this[key] as? JsonPrimitive)
            ?.takeUnless { it is JsonNull }
            ?.floatOrNull
            ?.takeIf { it.isFinite() }

    private fun JsonObject.text(key: String): String? =
        (this[key] as? JsonPrimitive)
            ?.takeUnless { it is JsonNull }
            ?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
}

/**
 * Where the port was told to write its state.
 *
 * `COLO_COMPANION` is the port's own contract: whoever starts the game may point it at a file. When
 * it is not set this resolves to a path under the app's private storage, which is the only place
 * both processes can reach without a permission.
 *
 * This is a pure function of the environment and the fallback so the path can be asserted without
 * Android (a test JVM has no `filesDir`).
 */
object CompanionStatePath {

    const val ENV = "COLO_COMPANION"

    /** `companion/state.json` under the app's files directory, when the environment says nothing. */
    fun defaultUnder(filesDir: File): File = File(filesDir, "companion/state.json")

    /**
     * Where the port actually writes when no environment variable names a path: `<disc>.companion.json`
     * beside the disc image it booted (host/companion.c:201). The app cannot export the variable into
     * SDL's process, so this is the only path both sides agree on without being told.
     */
    fun portDefaultFor(filesDir: File, discName: String): File = File(filesDir, "$discName.companion.json")

    /**
     * The environment's path when it names one, otherwise [fallback].
     *
     * An environment entry that is blank is treated as unset: a launcher that exports the variable
     * without a value must not make the panel look for a file named "".
     */
    fun resolve(env: (String) -> String?, fallback: File): File {
        val configured = env(ENV)?.trim()
        return if (configured.isNullOrEmpty()) fallback else File(configured)
    }
}
