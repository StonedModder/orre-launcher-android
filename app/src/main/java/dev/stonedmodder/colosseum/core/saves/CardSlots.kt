/*
 * Save slots.
 *
 * The desktop launcher keeps one card per game beside its config: `colo-port/card-a` for Colosseum
 * and `colo-port/xd/card-a` for XD. The Android port has one live card the native layer opens
 * (`files/card-a.mcr`), so the equivalent of "pick a card" is a folder of whole cards plus a way to
 * put one of them on the live file.
 *
 * A slot is a complete memory-card image, byte for byte — the same thing the game writes — so a slot
 * can be copied to an SD card, opened by an emulator, or restored by hand. Which slot is "the one on
 * the card" is not recorded anywhere: it is the slot whose SHA-256 equals the live card's. That
 * cannot drift out of date the way a pointer file can, and it is honest about the third state the
 * desktop does not have: a card holding progress no slot matches yet.
 */

package dev.stonedmodder.colosseum.core.saves

import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * One memory card in the slot folder.
 *
 * @property id the file name, e.g. `slot-1.mcr`; it is also what every other call takes.
 * @property name the id without its extension, for a list row.
 * @property active true when the live card holds exactly these bytes.
 */
data class CardSlot(
    val id: String,
    val name: String,
    val bytes: Long,
    val modifiedAt: Long,
    val sha256: String,
    val active: Boolean
)

/**
 * Lists, selects and duplicates whole memory cards.
 *
 * [liveCard] is the file the native card layer opens (`files/card-a.mcr`); [slotsDir] holds the
 * cards the player keeps. Selecting a slot copies its bytes over the live card atomically, so the
 * game either sees the old card or the new one.
 *
 * **The game must be stopped.** The card layer maps the file; replacing it while the game runs would
 * leave the running game writing into a card nobody can see. Callers stop the port first (the same
 * rule the desktop's editor has).
 *
 * Methods block on file I/O; callers run them on an I/O dispatcher.
 */
class CardSlots(
    private val liveCard: File,
    private val slotsDir: File,
    private val clock: () -> Long = System::currentTimeMillis
) {

    private val lock = Any()

    /** The card the game opens. */
    val live: File get() = liveCard

    /** Folder the kept cards live in. */
    val directory: File get() = slotsDir

    // Reading ---------------------------------------------------------------

    /**
     * Every slot, the active one first, then newest.
     *
     * Each slot is hashed so [CardSlot.active] is the truth about the live card rather than a
     * remembered choice; with a handful of ~483 KiB cards that is a few milliseconds.
     */
    fun list(): List<CardSlot> = synchronized(lock) {
        val liveHash = liveHash()
        slotsDir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(EXTENSION, ignoreCase = true) }
            .map { file -> slotOf(file, sha256Hex(file.readBytes()), liveHash) }
            .sortedWith(
                compareByDescending<CardSlot> { it.active }
                    .thenByDescending { it.modifiedAt }
                    .thenBy { it.name }
            )
    }

    /** One slot, or null when it is not there. */
    fun slot(id: String): CardSlot? = synchronized(lock) {
        val file = resolve(id)
        if (!file.isFile) return null
        slotOf(file, sha256Hex(file.readBytes()), liveHash())
    }

    /** The slot the live card currently holds, or null when it holds progress no slot has. */
    fun active(): CardSlot? = list().firstOrNull { it.active }

    // Writing ---------------------------------------------------------------

    /**
     * Copies slot [id] onto the live card.
     *
     * The card's current bytes are kept first when they match no slot ([preserveCurrent]), so a
     * player who swaps cards mid-session does not lose the progress that only existed on the card.
     * The copy is atomic: the game sees the old card or the new one.
     */
    fun select(id: String, preserveCurrent: Boolean = true): CardSlot = synchronized(lock) {
        val file = resolve(id)
        if (!file.isFile) throw GciException("That card is no longer on this device.")
        val bytes = file.readBytes()
        val hash = sha256Hex(bytes)
        if (liveHash() == hash) return slotOf(file, hash, hash)
        if (preserveCurrent) preserveLive()
        writeAtomicFile(liveCard, bytes)
        slotOf(file, hash, hash)
    }

    /**
     * Saves the live card as a new slot.
     *
     * When the card already matches a slot there is nothing new to keep, and that slot is returned
     * instead of a duplicate.
     */
    fun saveCurrent(name: String? = null): CardSlot = synchronized(lock) {
        if (!liveCard.isFile) throw GciException("There is no memory card yet, so there is nothing to save.")
        val bytes = liveCard.readBytes()
        val hash = sha256Hex(bytes)
        list().firstOrNull { it.sha256 == hash }?.let { return it }
        val id = uniqueId(name ?: "card-${stamp(clock())}")
        val target = File(slotsDir, id)
        writeAtomicFile(target, bytes)
        slotOf(target, hash, hash)
    }

    /** Copies slot [id] to a new slot called [name], or `<id>-copy`. */
    fun duplicate(id: String, name: String? = null): CardSlot = synchronized(lock) {
        val source = resolve(id)
        if (!source.isFile) throw GciException("That card is no longer on this device.")
        val bytes = source.readBytes()
        val base = name?.takeIf { it.isNotBlank() } ?: "${source.nameWithoutExtension}-copy"
        val target = File(slotsDir, uniqueId(base))
        writeAtomicFile(target, bytes)
        slotOf(target, sha256Hex(bytes), liveHash())
    }

    /** Deletes one slot. Returns false when it was already gone. */
    fun delete(id: String): Boolean = synchronized(lock) {
        val file = resolve(id)
        file.isFile && file.delete()
    }

    // Internals -------------------------------------------------------------

    /** Keeps the live card's bytes when they are not already a slot. */
    private fun preserveLive() {
        if (!liveCard.isFile) return
        val bytes = liveCard.readBytes()
        if (bytes.isEmpty()) return
        val hash = sha256Hex(bytes)
        if (list().any { it.sha256 == hash }) return
        val target = File(slotsDir, uniqueId("unsaved-${stamp(clock())}"))
        writeAtomicFile(target, bytes)
    }

    private fun liveHash(): String? = if (liveCard.isFile) sha256Hex(liveCard.readBytes()) else null

    private fun slotOf(file: File, hash: String, liveCardHash: String?): CardSlot = CardSlot(
        id = file.name,
        name = file.nameWithoutExtension,
        bytes = file.length(),
        modifiedAt = file.lastModified(),
        sha256 = hash,
        active = hash == liveCardHash
    )

    /** A file name inside the slot folder, refusing anything that is not a plain name. */
    private fun resolve(id: String): File {
        if (id.isBlank() || id.contains('/') || id.contains('\\') || id == "." || id == "..") {
            throw IOException("That is not a card in this folder.")
        }
        return File(slotsDir, id)
    }

    /** [base] as a slot id no file holds yet, with the card extension. */
    private fun uniqueId(base: String): String {
        val safe = safeFileName(base, "card").removeSuffix(EXTENSION).ifBlank { "card" }
        var candidate = "$safe$EXTENSION"
        var suffix = 2
        while (File(slotsDir, candidate).exists()) {
            candidate = "$safe-$suffix$EXTENSION"
            suffix++
        }
        return candidate
    }

    private fun stamp(at: Long): String = STAMP.format(Instant.ofEpochMilli(at))

    private companion object {
        const val EXTENSION = ".mcr"
        val STAMP: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
    }
}