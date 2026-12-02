/*
 * A GameCube memory-card file: a 0x40-byte directory entry followed by 48 blocks of 0x2000 bytes,
 * the format the console's memory card uses and that card-dumping tools write.
 *
 * Port of the desktop launcher's `src/gci-save.js`. Two parts of that file matter here: the header
 * (what identifies the save, and what a re-export must reproduce) and the slot decoder (which says
 * who the trainer is without inventing anything when a slot's hash does not hold).
 */

package dev.stonedmodder.colosseum.core.saves

import java.io.IOException
import java.security.MessageDigest

/** Thrown when bytes are not a usable Colosseum `.gci` save. The message is player-facing. */
class GciException(message: String) : IOException(message)

/** Trainer and party, read from the newest unscrambled save slot. */
data class SaveSummary(val trainer: String, val party: List<String>, val saveCount: Int) {
    /** One plain line for a save list, or null when the save has no readable progress. */
    fun line(): String? {
        val parts = ArrayList<String>(2)
        if (trainer.isNotBlank()) parts += "Trainer $trainer"
        if (party.isNotEmpty()) parts += "with ${party.joinToString(", ")}"
        return if (parts.isEmpty()) null else parts.joinToString(" ")
    }
}

/**
 * A 393,280-byte `.gci` save: 0x40 header, 48 × 0x2000 blocks of save data, then the GCI comment
 * (which Colosseum's saves do not use, so the comment address in the header is 0). The game's save
 * is one of the largest on the console, which is why it takes 48 of a card's 59 blocks.
 */
class GciSave internal constructor(
    /** The whole file, header included. */
    val bytes: ByteArray,
    /** The game code from the header, e.g. `GC6E01`. */
    val gameId: String,
    /** The file name the header carries, e.g. `pokemon_colosseum`. */
    val fileName: String,
    val blockCount: Int,
    /** The header's write time as epoch millis, or 0 when it is unset or implausible. */
    val modifiedAt: Long,
    /** Decoded progress, or null when no slot's hash holds. */
    val summary: SaveSummary?
) {

    /** The save body alone: what a memory card holds for this file. */
    fun body(): ByteArray = bytes.copyOfRange(HEADER, bytes.size)

    /** True for the one game this launcher manages. */
    val isColosseum: Boolean get() = gameId == GAME_ID

    /** The file name a save list shows. */
    val displayName: String
        get() = if (fileName == FILE_NAME) "Pokémon Colosseum" else fileName.replace('_', ' ').ifBlank { "Pokémon Colosseum" }

    companion object {
        const val HEADER = 0x40
        const val BLOCK = 0x2000
        const val BLOCKS = 48
        const val SIZE = BLOCK * BLOCKS
        const val TOTAL = HEADER + SIZE

        const val GAME_ID = "GC6E01"
        const val FILE_NAME = "pokemon_colosseum"

        /** The name card tools give this save, kept so an exported file round-trips. */
        const val EXPORT_NAME = "01-GC6E-pokemon_colosseum.gci"

        /** Where the game's save slots start inside the save body (memcard.c). */
        private const val SLOT_START = 0x6000
        private const val SLOT_SIZE = 0x1e000
        private const val SLOTS = 3

        /** The part of a slot that is scrambled, and the hash that unscrambles it. */
        private const val SCRAMBLED_START = 0x18
        private const val HASHED = 0x1dfd8
        private const val HASH = 0x1dfec

        /** Where an unscrambled slot keeps the trainer and the party. */
        private const val TRAINER = 0x78
        private const val PARTY = 0xa8
        private const val PARTY_SIZE = 6
        private const val POKEMON = 0x138
        private const val NICKNAME = 0x2e
        private const val NAME_LENGTH = 10

        private const val REIMPORT_HINT = "Export the save again from the memory card."

        /** Milliseconds from the Unix epoch to the console's clock epoch, 2000-01-01. */
        private const val CONSOLE_EPOCH_MILLIS = 946_684_800_000L

        /** Cheap check before a full parse: the size and the game code. */
        fun looksLikeGci(bytes: ByteArray): Boolean =
            bytes.size == TOTAL && bytes.u16be(0) == 0x4743 // "GC"

        /**
         * Parses a `.gci` export.
         *
         * Structure and block headers are validated as the game validates them, because a file the
         * game would refuse is not a save worth archiving. Unlike the desktop importer, a save with
         * no progress is kept: this is a save library, not the port's live card.
         */
        fun parse(bytes: ByteArray): GciSave {
            if (bytes.size < HEADER) throw sizeError()
            val gameId = bytes.latin1(0, 6)
            val name = bytes.latin1(8, 40).substringBefore('\u0000').trim()
            val blocks = bytes.u16be(0x38)

            if (bytes.size == HEADER + SIZE || bytes.size == HEADER + blocks * BLOCK) {
                // A whole export of something else: name what it is instead of only its size.
                if (gameId == "GC6P01" || gameId == "GC6J01") {
                    throw GciException(
                        "This save is from another region's Pokémon Colosseum ($gameId). The game " +
                            "here is the North American version (GC6E01), so export a save from that version."
                    )
                }
                if (gameId != GAME_ID || name != FILE_NAME) {
                    throw GciException(
                        "This is not a Pokémon Colosseum save. Choose the $EXPORT_NAME file from a memory card dump."
                    )
                }
            }
            if (bytes.size != TOTAL) throw sizeError()
            if (blocks != BLOCKS) {
                throw GciException(
                    "The GCI block count does not match its save data. Export the save again from the memory card."
                )
            }

            val body = bytes.copyOfRange(HEADER, bytes.size)
            validateSlots(body)
            val summary = runCatching { newestSummary(body) }.getOrNull()
            return GciSave(
                bytes = bytes.copyOf(),
                gameId = gameId,
                fileName = name,
                blockCount = blocks,
                modifiedAt = readTimestamp(bytes),
                summary = summary
            )
        }

        /**
         * Builds a `.gci` around [body], writing the directory entry the game would write.
         *
         * The console's clock has no time zone: the header stores seconds since 2000 as a wall
         * clock read them, which is what [modifiedMillis] is converted to here.
         */
        fun create(body: ByteArray, modifiedMillis: Long, gameId: String = GAME_ID): GciSave {
            if (body.size != SIZE) {
                throw GciException("A save must be exactly ${SIZE / 1024} KiB of save data, not ${body.size} bytes.")
            }
            val header = ByteArray(HEADER)
            header.putLatin1(gameId, 0)
            header[6] = 0xFF.toByte() // unused
            header[7] = 2 // banner format
            header.putLatin1(FILE_NAME, 8)
            val seconds = ((modifiedMillis - CONSOLE_EPOCH_MILLIS) / 1000).coerceAtLeast(0)
            header.putU32be(0x28, seconds)
            header.putU32be(0x2C, 0x40) // icon address
            header.putU16be(0x30, 0x5555) // icon format
            header.putU16be(0x32, 0xAAAA) // icon speed
            header[0x34] = 0x1C // public, no copy, no move
            header.putU16be(0x36, 5) // first block, as on an empty card
            header.putU16be(0x38, BLOCKS)
            header.putU16be(0x3A, 0xFFFF) // unused
            val gci = ByteArray(TOTAL)
            System.arraycopy(header, 0, gci, 0, HEADER)
            System.arraycopy(body, 0, gci, HEADER, SIZE)
            return parse(gci)
        }

        private fun sizeError() = GciException(
            "Choose a Pokémon Colosseum .gci export (a ${HEADER}-byte header and $BLOCKS save blocks)."
        )

        private fun readTimestamp(bytes: ByteArray): Long {
            val seconds = bytes.u32be(0x28)
            // 0 is "never", and anything past 2100 is a bad clock, not a date worth showing.
            if (seconds == 0L || seconds > 3_155_760_000L) return 0
            return CONSOLE_EPOCH_MILLIS + seconds * 1000
        }

        /**
         * The game refuses the whole file when any slot's header is bad, even a slot it would not
         * load, so every header is checked before the save is accepted.
         */
        private fun validateSlots(body: ByteArray) {
            for (slot in 0 until SLOTS) {
                val start = SLOT_START + slot * SLOT_SIZE
                if (start + SLOT_SIZE > body.size) throw damage("it is not the size the game writes")
                var sum = 0L
                for (word in 0 until 8) sum = (sum + body.u32be(start + word * 4)) and 0xFFFFFFFFL
                if (sum != 0L || body[start].toInt() != 1 || body[start + 1].toInt() != 1) {
                    throw damage("the game would not open it")
                }
            }
        }

        private fun damage(reason: String, hint: String = REIMPORT_HINT) =
            GciException("This save is damaged: $reason. $hint")

        /**
         * The newest slot the game would load, unscrambled, or null when every copy fails its hash.
         *
         * Slots are tried newest first, as the game falls back from a torn write. [PartyReader] reads
         * the party out of these bytes, so the editor and the save list always describe the same copy
         * of the save.
         */
        internal fun newestPlainSlot(body: ByteArray): ByteArray? {
            for ((slot, _) in candidates(body)) {
                val plain = unscramble(slot) ?: continue
                return plain
            }
            return null
        }

        /** The three save copies, newest first, each with the save count it carries. */
        private fun candidates(body: ByteArray): List<Pair<ByteArray, Int>> {
            if (body.size < SLOT_START + SLOTS * SLOT_SIZE) return emptyList()
            return (0 until SLOTS)
                .map { slot ->
                    val start = SLOT_START + slot * SLOT_SIZE
                    body.copyOfRange(start, start + SLOT_SIZE)
                }
                .map { it to it.s32be(4) }
                .filter { it.second > 0 }
                .sortedByDescending { it.second }
        }

        /**
         * The newest slot the game would load, decoded.
         *
         * Slots are tried newest first, as the game falls back from a torn write; null when every
         * copy fails its hash, which is damage rather than progress this app can describe.
         */
        private fun newestSummary(body: ByteArray): SaveSummary? {
            for ((slot, count) in candidates(body)) {
                val plain = unscramble(slot) ?: continue
                return SaveSummary(
                    trainer = utf16beText(plain, TRAINER),
                    party = (0 until PARTY_SIZE).mapNotNull { index ->
                        val pokemon = PARTY + index * POKEMON
                        if (plain.u16be(pokemon) == 0) null else utf16beText(plain, pokemon + NICKNAME)
                    },
                    saveCount = count
                )
            }
            return null
        }

        /**
         * The game's `savedataDecryptCheck`: each 20 bytes are masked with the SHA-1 of the 20
         * before them as they were stored, the first with the inverted hash of the slot. Returns
         * null when the result does not hash to the stored checksum, which is how a torn write is
         * detected.
         */
        private fun unscramble(slot: ByteArray): ByteArray? {
            val plain = slot.copyOf()
            val hash = slot.copyOfRange(HASH, HASH + 20)
            plain.putU32be(0x0C, 0) // the checksum word is zero while the hash is taken
            var key = ByteArray(20) { (hash[it].toInt() xor 0xFF).toByte() }
            val digest = MessageDigest.getInstance("SHA-1")
            var offset = SCRAMBLED_START
            while (offset < HASHED) {
                val next = digest.digest(slot.copyOfRange(offset, offset + 20))
                for (i in 0 until 20) {
                    plain[offset + i] = (plain[offset + i].toInt() xor key[i].toInt()).toByte()
                }
                key = next
                offset += 20
            }
            val check = digest.digest(plain.copyOfRange(0, HASHED))
            return if (check.contentEquals(hash)) plain else null
        }

        /** Ten UTF-16 code units, big-endian, up to the first terminator. */
        internal fun utf16beText(bytes: ByteArray, offset: Int, length: Int = NAME_LENGTH): String {
            val end = minOf(offset + length * 2, bytes.size)
            var stop = offset
            while (stop + 1 < end && bytes.u16be(stop) != 0) stop += 2
            return String(bytes, offset, stop - offset, Charsets.UTF_16BE)
        }
    }
}

/** Whole-file SHA-256 as lower-case hex, the identity the save list shows. */
fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    val out = StringBuilder(digest.size * 2)
    for (byte in digest) {
        val value = byte.toInt() and 0xFF
        out.append(HEX[value ushr 4]).append(HEX[value and 0x0F])
    }
    return out.toString()
}

private const val HEX = "0123456789abcdef"

internal fun ByteArray.u16be(offset: Int): Int =
    ((this[offset].toInt() and 0xFF) shl 8) or (this[offset + 1].toInt() and 0xFF)

internal fun ByteArray.s32be(offset: Int): Int = u32be(offset).toInt()

internal fun ByteArray.u32be(offset: Int): Long =
    ((this[offset].toLong() and 0xFF) shl 24) or
        ((this[offset + 1].toLong() and 0xFF) shl 16) or
        ((this[offset + 2].toLong() and 0xFF) shl 8) or
        (this[offset + 3].toLong() and 0xFF)

internal fun ByteArray.putU16be(offset: Int, value: Int) {
    this[offset] = (value shr 8).toByte()
    this[offset + 1] = value.toByte()
}

internal fun ByteArray.putU32be(offset: Int, value: Long) {
    this[offset] = (value shr 24).toByte()
    this[offset + 1] = (value shr 16).toByte()
    this[offset + 2] = (value shr 8).toByte()
    this[offset + 3] = value.toByte()
}

internal fun ByteArray.putLatin1(text: String, offset: Int) {
    for (i in text.indices) this[offset + i] = text[i].code.toByte()
}

internal fun ByteArray.latin1(start: Int, end: Int): String =
    String(this, start, end - start, Charsets.ISO_8859_1)
