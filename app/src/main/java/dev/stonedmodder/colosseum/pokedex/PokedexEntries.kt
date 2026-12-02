package dev.stonedmodder.colosseum.pokedex

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** One row of the Pokédex list, as the disc's own data describes it. */
data class PokedexEntry(
    val national: Int,
    val name: String,
    val types: List<String>,
    /** `shadow`, `gift`, `evolve`, `battle` or `hidden` — how the game lets you get it. */
    val status: String?
) {
    /** How the game lets you get it, in a word the list can show. */
    val statusLabel: String
        get() = when (status) {
            "shadow" -> "Shadow"
            "gift" -> "Gift"
            "evolve" -> "Evolve"
            "battle" -> "Battle only"
            "hidden" -> "On disc"
            else -> ""
        }
}

/**
 * Reads the `list` event the stage posts once the disc has been parsed.
 *
 * The page is the only thing that can read a GameCube disc's species table, so its payload is
 * shaped by `pokedex.js`; parsing is defensive because a future page revision must not crash the
 * app over one malformed row.
 */
object PokedexEntries {

    fun parse(json: String): List<PokedexEntry> {
        val root = runCatching { Json.parseToJsonElement(json) }.getOrNull() as? JsonObject ?: return emptyList()
        val entries = root["entries"] as? JsonArray ?: return emptyList()
        return entries.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val national = row["national"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val name = row["name"]?.jsonPrimitive?.contentOrNull ?: "No. $national"
            val types = (row["types"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                ?.filter { it.isNotBlank() }
                ?: emptyList()
            PokedexEntry(national, name, types, row["status"]?.jsonPrimitive?.contentOrNull)
        }.sortedBy { it.national }
    }
}
