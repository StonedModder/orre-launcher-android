/*
 * The discs this launcher knows by name.
 *
 * The desktop launcher ships a `games.js` table: each game has a disc id, a title, a memory card
 * path and its own texture folder. Android had one game hard-coded in the disc reader and the card
 * path baked into the core, which is why an XD disc was refused as "not Pokémon Colosseum".
 *
 * This is that table, and it is the single place a game id turns into a name and a save location.
 * Anything that needs to know "which game is this, and where does its card live" asks here rather
 * than comparing against a literal.
 */

package dev.stonedmodder.colosseum.core.disc

import java.io.File

/**
 * One supported game.
 *
 * [savePath] is the card folder the native port keeps slot A in, relative to the app's `files/`
 * directory: `colo-port/card-a` for Colosseum, `colo-port/xd/card-a` for XD, exactly as the desktop
 * launcher's README names them. Keeping the two apart is the point: a Colosseum save must never be
 * mounted for XD or the other way round.
 */
data class KnownDisc(
    /** Six ASCII bytes from the disc header at 0x00. */
    val gameId: String,
    /** The game's name as a player knows it, used in every message that names a game. */
    val displayName: String,
    /** Card folder for slot A, relative to the app's `files/` directory. */
    val savePath: String,
    /** Folder the HD pack for this game unpacks into. */
    val textureFolder: String
) {

    /** The card folder under [filesDir]; the parent is created by whoever mounts the card. */
    fun saveDirectory(filesDir: File): File = File(filesDir, savePath)

    companion object {
        /** North American Pokémon Colosseum, revision 0: the release the port was built from. */
        val COLOSSEUM = KnownDisc(
            gameId = "GC6E01",
            displayName = "Pokémon Colosseum",
            savePath = "colo-port/card-a",
            textureFolder = "colo-upscale-4x"
        )

        /** North American Pokémon XD: Gale of Darkness. Same engine, own disc, own card. */
        val XD = KnownDisc(
            gameId = "GXXE01",
            displayName = "Pokémon XD: Gale of Darkness",
            savePath = "colo-port/xd/card-a",
            textureFolder = "xd-upscale-4x"
        )

        /** Every disc the launcher accepts, in the order the UI should offer them. */
        val ALL: List<KnownDisc> = listOf(COLOSSEUM, XD)

        /** The accepted disc ids, for a caller that only needs to check membership. */
        val ids: Set<String> = ALL.map { it.gameId }.toSet()

        /** The game [gameId] names, or null when this launcher does not support it. */
        fun of(gameId: String?): KnownDisc? = ALL.firstOrNull { it.gameId == gameId }

        /** "Pokémon Colosseum (GC6E01) or Pokémon XD: Gale of Darkness (GXXE01)". */
        fun choices(): String = ALL.joinToString(" or ") { "${it.displayName} (${it.gameId})" }
    }
}
