/*
 * Synthetic Colosseum saves.
 *
 * A `.gci` is a 0x40-byte directory entry plus 48 × 0x2000 blocks of save data. Inside that data
 * the game keeps three rotating copies, each scrambled against the SHA-1 of the whole it stores at
 * the end. This builder writes real slots: plain data, then the scramble the game's
 * `savedataDecryptCheck` undoes, so the decoder is tested against the format and not against
 * itself.
 */

package dev.stonedmodder.colosseum.core.saves

import java.security.MessageDigest

internal object SaveFixtures {

    const val SLOT_START = 0x6000
    const val SLOT_SIZE = 0x1e000
    const val SCRAMBLED_START = 0x18
    const val HASHED = 0x1dfd8
    const val HASH = 0x1dfec
    private const val TRAINER = 0x78
    private const val PARTY = 0xa8
    private const val POKEMON = 0x138
    private const val NICKNAME = 0x2e

    /** Field offsets inside one Pokémon, from the save file's `SavePokemon` (save.h). */
    private const val LEVEL = 0x60
    private const val STATUS = 0x64
    private const val HP = 0x8a
    private const val MAX_HP = 0x8c

    /** The numbers a party slot carries: what the editor reads and the companion shows. */
    data class PartyStats(
        val level: Int = 5,
        val hp: Int = 20,
        val maxHp: Int = 20,
        val status: Int = 0
    )

    /** One of the game's three save copies. */
    data class SlotSpec(
        val count: Int,
        val trainer: String = "",
        val party: List<String> = emptyList(),
        /** Numbers for the same party, by index; a slot without them gets a healthy level-5 Pokémon. */
        val stats: List<PartyStats> = emptyList(),
        /** Cleared for a copy whose hash does not hold, as a torn write leaves it. */
        val validHash: Boolean = true
    )

    fun body(
        slots: List<SlotSpec> = listOf(SlotSpec(7, "CHASE", listOf("ESPEON", "UMBREON"))),
        slotCount: Int = 3
    ): ByteArray {
        val body = ByteArray(GciSave.SIZE)
        for (index in 0 until slotCount) {
            val spec = slots.getOrNull(index) ?: SlotSpec(count = 0)
            val slot = slot(spec)
            slot.copyInto(body, SLOT_START + index * SLOT_SIZE)
        }
        return body
    }

    /** A whole `.gci` around [body]. */
    fun gci(
        body: ByteArray = body(),
        gameId: String = GciSave.GAME_ID,
        fileName: String = GciSave.FILE_NAME,
        blocks: Int = GciSave.BLOCKS,
        modified: Long = 1_792_900_800_000
    ): ByteArray {
        val gci = ByteArray(GciSave.TOTAL)
        header(gameId, fileName, blocks, modified).copyInto(gci, 0)
        body.copyInto(gci, GciSave.HEADER)
        return gci
    }

    fun header(
        gameId: String = GciSave.GAME_ID,
        fileName: String = GciSave.FILE_NAME,
        blocks: Int = GciSave.BLOCKS,
        modified: Long = 1_792_900_800_000
    ): ByteArray {
        val header = ByteArray(GciSave.HEADER)
        gameId.toByteArray(Charsets.ISO_8859_1).copyInto(header, 0)
        header[6] = 0xFF.toByte()
        header[7] = 2
        fileName.toByteArray(Charsets.ISO_8859_1).copyInto(header, 8)
        putU32(header, 0x28, ((modified - 946_684_800_000L) / 1000).coerceAtLeast(0))
        putU32(header, 0x2C, 0x40)
        header[0x30] = 0x55
        header[0x31] = 0x55
        header[0x32] = 0xAA.toByte()
        header[0x33] = 0xAA.toByte()
        header[0x34] = 0x1C
        header[0x36] = 0
        header[0x37] = 5
        header[0x38] = ((blocks shr 8) and 0xFF).toByte()
        header[0x39] = (blocks and 0xFF).toByte()
        header[0x3A] = 0xFF.toByte()
        header[0x3B] = 0xFF.toByte()
        return header
    }

    /** One slot as the game holds it before scrambling: the bytes every field offset is read from. */
    fun plainSlot(spec: SlotSpec): ByteArray {
        val plain = ByteArray(SLOT_SIZE)
        plain[0] = 1
        plain[1] = 1
        putU32(plain, 4, spec.count.toLong())
        putU32(plain, 0x0C, 0) // the checksum word while the hash is taken
        putText(plain, TRAINER, spec.trainer)
        for ((index, nickname) in spec.party.withIndex()) {
            val at = PARTY + index * POKEMON
            plain[at] = 0
            plain[at + 1] = (index + 1).toByte() // a species id, non-zero
            putText(plain, at + NICKNAME, nickname)
            val stats = spec.stats.getOrNull(index) ?: PartyStats()
            plain[at + LEVEL] = stats.level.toByte()
            plain[at + STATUS] = stats.status.toByte()
            putU16(plain, at + HP, stats.hp)
            putU16(plain, at + MAX_HP, stats.maxHp)
        }
        return plain
    }

    /** One slot, scrambled exactly as the game stores it. */
    private fun slot(spec: SlotSpec): ByteArray {
        val plain = plainSlot(spec)
        val hash = sha1(plain.copyOfRange(0, HASHED))
        val stored = plain.copyOf()
        var key = ByteArray(20) { (hash[it].toInt() xor 0xFF).toByte() }
        var offset = SCRAMBLED_START
        while (offset < HASHED) {
            for (i in 0 until 20) stored[offset + i] = (plain[offset + i].toInt() xor key[i].toInt()).toByte()
            key = sha1(stored.copyOfRange(offset, offset + 20))
            offset += 20
        }
        if (spec.validHash) hash.copyInto(stored, HASH)
        // The console zeroes the header's checksum word: the eight words must add up to zero.
        var sum = 0L
        for (word in 0 until 8) sum = (sum + u32(stored, word * 4)) and 0xFFFFFFFFL
        putU32(stored, 0x0C, (0x1_0000_0000L - sum) and 0xFFFFFFFFL)
        return stored
    }

    private fun putText(bytes: ByteArray, offset: Int, text: String) {
        for ((index, char) in text.toCharArray().withIndex()) {
            val at = offset + index * 2
            if (at + 1 >= bytes.size) break
            bytes[at] = (char.code shr 8).toByte()
            bytes[at + 1] = char.code.toByte()
        }
    }

    private fun putU32(bytes: ByteArray, offset: Int, value: Long) {
        bytes[offset] = (value shr 24).toByte()
        bytes[offset + 1] = (value shr 16).toByte()
        bytes[offset + 2] = (value shr 8).toByte()
        bytes[offset + 3] = value.toByte()
    }

    private fun putU16(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value shr 8).toByte()
        bytes[offset + 1] = value.toByte()
    }

    private fun u32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFF) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFF) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFF) shl 8) or
            (bytes[offset + 3].toLong() and 0xFF)

    private fun sha1(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-1").digest(bytes)
}