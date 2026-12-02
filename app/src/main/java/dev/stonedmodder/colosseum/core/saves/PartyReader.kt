/*
 * The party as the card holds it.
 *
 * The save keeps six Pokémon at 0xA8 of an unscrambled slot, 0x138 bytes each. The offsets below are
 * the save file's own structure (`SavePokemon` in the decomp's include/game/save/save.h), and they
 * are the same ones the desktop launcher reads (src/save-pokemon.js `COLOSSEUM.at`): the card and
 * the running game describe a Pokémon the same way, so the editor and the companion panel cannot
 * disagree about a number.
 *
 * The shape matches the native companion's party row (`app/src/main/cpp/companion.hpp`) plus the slot the
 * Pokémon sits in, because this is read from a file rather than from the port's live state: the same
 * six fields, the same "0 means the file did not say" rule, so a row drawn from the card and a row
 * drawn from the running game look alike.
 */

package dev.stonedmodder.colosseum.core.saves

/**
 * One Pokémon of the party, read from a memory card.
 *
 * A field that is absent from the save is 0, never a plausible-looking substitute: 0 max HP means
 * the slot carries no stats (a fixture, or a Pokémon written by something other than the game), and
 * 0 status means healthy. The UI decides how to phrase an unknown; it is never handed an invented
 * value.
 *
 * @property slot the party index, 0..5, in the order the game shows them.
 * @property species the game's internal species id (196 is Umbreon), the number the save stores.
 * @property nickname the player's name for it, or null when the save holds none.
 * @property level the byte the save keeps at +0x60, clamped to 0..100; 0 when it was never written.
 * @property hp current HP, never negative.
 * @property maxHp the HP stat at +0x8C; 0 when the slot carries no stats.
 * @property status the condition id at +0x64 (0 healthy, 3 poison, 4 badly poisoned, 5 paralysis,
 *   6 burn, 7 freeze, 8 sleep). A card keeps 0 here: a condition is battle state, not progress, so
 *   a party read from the card is healthy unless something else wrote to it.
 */
data class PokemonSummary(
    val slot: Int,
    val species: Int,
    val nickname: String? = null,
    val level: Int = 0,
    val hp: Int = 0,
    val maxHp: Int = 0,
    val status: Int = 0
) {
    /** True when there is a real ratio to draw. */
    val hasHpBar: Boolean get() = maxHp > 0

    /** 0f..1f, or null when the slot carries no maximum. */
    val hpFraction: Float?
        get() = if (maxHp <= 0) null else (hp.toFloat() / maxHp).coerceIn(0f, 1f)

    /** True only when there is a maximum and the Pokémon is out of HP. */
    val fainted: Boolean get() = maxHp > 0 && hp <= 0

    /** The condition's name, or "Unknown" for an id the game does not use. */
    val statusName: String
        get() = when (status) {
            0 -> "OK"
            3 -> "Poisoned"
            4 -> "Badly poisoned"
            5 -> "Paralyzed"
            6 -> "Burned"
            7 -> "Frozen"
            8 -> "Asleep"
            else -> "Unknown"
        }
}

/**
 * Reads the party out of a `.gci` save, or out of one unscrambled slot.
 *
 * Reading is total: anything that is not a save this app can decode yields an empty list, never an
 * exception and never a made-up Pokémon. An empty party slot (species 0) is skipped, so the list is
 * the party the game would show and not six rows with blanks in them.
 */
object PartyReader {

    /** Where the party starts in an unscrambled slot (save-pokemon.js: `party: 0xa8`). */
    const val PARTY = 0xa8

    /** Bytes per Pokémon in the save (save.h: `SAVE_POKEMON_SIZE`). */
    const val POKEMON_SIZE = 0x138

    /** Colosseum's party is six slots. */
    const val PARTY_SIZE = 6

    /** Field offsets inside one `SavePokemon` (save.h, and save-pokemon.js `COLOSSEUM.at`). */
    const val SPECIES = 0x00
    const val NICKNAME = 0x2e
    const val LEVEL = 0x60
    const val STATUS = 0x64
    const val HP = 0x8a
    const val MAX_HP = 0x8c

    /** Nicknames are ten UTF-16 code units; the save reserves 22 bytes for them. */
    const val NAME_LENGTH = 10

    /**
     * The party of a whole `.gci` (header included) or of a save body.
     *
     * Returns an empty list when the bytes are not a Colosseum save, when no copy passes its hash,
     * or when the newest copy holds no party.
     */
    fun read(bytes: ByteArray): List<PokemonSummary> {
        val body = if (bytes.size == GciSave.TOTAL) {
            bytes.copyOfRange(GciSave.HEADER, bytes.size)
        } else {
            bytes
        }
        return readBody(body)
    }

    /** The party of an already-parsed save. */
    fun read(save: GciSave): List<PokemonSummary> = readBody(save.body())

    /** The party of a save body (the 48 blocks, without the GCI header). */
    fun readBody(body: ByteArray): List<PokemonSummary> {
        val plain = GciSave.newestPlainSlot(body) ?: return emptyList()
        return readSlot(plain)
    }

    /** The party of one unscrambled slot. */
    fun readSlot(plain: ByteArray): List<PokemonSummary> {
        val party = ArrayList<PokemonSummary>(PARTY_SIZE)
        for (slot in 0 until PARTY_SIZE) {
            val at = PARTY + slot * POKEMON_SIZE
            if (at + POKEMON_SIZE > plain.size) break
            val species = plain.u16be(at + SPECIES)
            // An empty slot is not a Pokémon: dropping it keeps the list equal to the party.
            if (species == 0) continue
            party += PokemonSummary(
                slot = slot,
                species = species,
                nickname = nicknameAt(plain, at + NICKNAME),
                level = (plain[at + LEVEL].toInt() and 0xFF).coerceIn(0, 100),
                hp = plain.u16be(at + HP),
                maxHp = plain.u16be(at + MAX_HP),
                status = plain[at + STATUS].toInt() and 0xFF
            )
        }
        return party
    }

    /** The nickname, or null when the save holds a blank one. */
    private fun nicknameAt(bytes: ByteArray, offset: Int): String? =
        GciSave.utf16beText(bytes, offset, NAME_LENGTH).trim().takeIf { it.isNotEmpty() }
}
