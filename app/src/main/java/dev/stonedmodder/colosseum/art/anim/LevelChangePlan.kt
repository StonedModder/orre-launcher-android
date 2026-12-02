/*
 * What to celebrate, and for how long.
 *
 * The panel polls once a second, so a level-up happens entirely between two frames: without a
 * highlight the player sees "Lv 12" become "Lv 13" and nothing else. A one-shot envelope — rise
 * fast, fade slow — is enough to draw the eye without becoming a permanent badge.
 *
 * The comparison is here, not in Compose, because "0" means "the port did not say" for both fields
 * and comparing two zeroes as a change would flash a highlight on every poll.
 */

package dev.stonedmodder.colosseum.art.anim

import kotlin.math.abs

/**
 * The fields the highlight watches, captured from one poll.
 *
 * Both are the port's raw numbers, including the 0 that means "not reported"; [LevelChangePlan]
 * is what decides whether a 0 is comparable.
 */
data class MemberSnapshot(val level: Int = 0, val maxHp: Int = 0)

/** The one event a poll can carry that is worth a highlight. */
enum class LevelChangeKind {
    NONE,
    LEVEL_UP,
    LEVEL_DOWN,
    MAX_HP_UP,
    MAX_HP_DOWN
}

/**
 * A change between two polls.
 *
 * @property from the previous snapshot, or null when this is the first poll for the slot.
 * @property to the current snapshot.
 */
data class LevelChange(
    val kind: LevelChangeKind,
    val from: MemberSnapshot? = null,
    val to: MemberSnapshot
) {
    /** True when there is something to play. */
    val active: Boolean get() = kind != LevelChangeKind.NONE

    /** The short badge text, or null when nothing changed. */
    val label: String?
        get() = when (kind) {
            LevelChangeKind.NONE -> null
            LevelChangeKind.LEVEL_UP -> "LEVEL UP"
            LevelChangeKind.LEVEL_DOWN -> "LEVEL DOWN"
            LevelChangeKind.MAX_HP_UP -> "MAX HP UP"
            LevelChangeKind.MAX_HP_DOWN -> "MAX HP DOWN"
        }

    /** What a screen reader says, or null when nothing changed. */
    val description: String?
        get() = when (kind) {
            LevelChangeKind.NONE -> null
            LevelChangeKind.LEVEL_UP -> "Level up to ${to.level}"
            LevelChangeKind.LEVEL_DOWN -> "Level down to ${to.level}"
            LevelChangeKind.MAX_HP_UP -> "Maximum HP up to ${to.maxHp}"
            LevelChangeKind.MAX_HP_DOWN -> "Maximum HP down to ${to.maxHp}"
        }
}

/** The level/max-HP highlight, without Android. */
object LevelChangePlan {

    /** The one-shot's length at normal speed. Long enough to notice from the other screen. */
    const val DURATION_MILLIS: Int = 750

    /** Fraction of the one-shot spent rising; the rest fades. */
    const val RISE_FRACTION: Float = 0.15f

    /** How much the row grows at the peak. */
    const val PEAK_SCALE: Float = 0.03f

    /**
     * The change between two polls.
     *
     * A first poll is never a change: there is nothing to compare against, and a row that flashes
     * the moment the game starts would look like a bug. A field that was 0 in either snapshot is
     * skipped for the same reason — 0 is the port saying "no value", not a Pokémon at level zero.
     * Level wins over max HP when both moved, because levelling is the rarer event.
     */
    fun between(previous: MemberSnapshot?, current: MemberSnapshot): LevelChange {
        if (previous == null) return LevelChange(LevelChangeKind.NONE, null, current)

        val levelDelta = if (previous.level > 0 && current.level > 0) {
            current.level - previous.level
        } else {
            0
        }
        if (levelDelta > 0) return LevelChange(LevelChangeKind.LEVEL_UP, previous, current)
        if (levelDelta < 0) return LevelChange(LevelChangeKind.LEVEL_DOWN, previous, current)

        val hpDelta = if (previous.maxHp > 0 && current.maxHp > 0) {
            current.maxHp - previous.maxHp
        } else {
            0
        }
        return when {
            hpDelta > 0 -> LevelChange(LevelChangeKind.MAX_HP_UP, previous, current)
            hpDelta < 0 -> LevelChange(LevelChangeKind.MAX_HP_DOWN, previous, current)
            else -> LevelChange(LevelChangeKind.NONE, previous, current)
        }
    }

    /**
     * The highlight's envelope at [progress], in `0f..1f`.
     *
     * 0 before it starts and after it ends, 1 at [RISE_FRACTION], then a quadratic fade. A linear
     * fade looks like it is cut off at the end; the square makes the last third nearly invisible,
     * which is what "finished" should look like.
     */
    fun highlightAlpha(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0f || p >= 1f) return 0f
        return if (p < RISE_FRACTION) {
            (p / RISE_FRACTION).coerceIn(0f, 1f)
        } else {
            val fade = (p - RISE_FRACTION) / (1f - RISE_FRACTION)
            (1f - fade) * (1f - fade)
        }
    }

    /** The row's scale [progress] through the highlight; 1 when there is nothing to play. */
    fun highlightScale(progress: Float): Float = 1f + PEAK_SCALE * highlightAlpha(progress)

    /**
     * True when two snapshots are the same as far as the highlight is concerned.
     *
     * Compose keys its one-shot on the snapshot; this keeps a recomposition with identical data
     * from restarting it.
     */
    fun same(previous: MemberSnapshot?, current: MemberSnapshot): Boolean =
        previous != null && previous.level == current.level && previous.maxHp == current.maxHp

    /** Absolute difference, kept for callers that want to show the delta in a badge. */
    fun magnitude(change: LevelChange): Int = when (change.kind) {
        LevelChangeKind.NONE -> 0
        LevelChangeKind.LEVEL_UP, LevelChangeKind.LEVEL_DOWN ->
            abs((change.to.level - (change.from?.level ?: change.to.level)))
        LevelChangeKind.MAX_HP_UP, LevelChangeKind.MAX_HP_DOWN ->
            abs((change.to.maxHp - (change.from?.maxHp ?: change.to.maxHp)))
    }
}
