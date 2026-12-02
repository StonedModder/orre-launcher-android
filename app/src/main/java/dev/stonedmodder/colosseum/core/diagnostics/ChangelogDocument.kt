/*
 * Reading the bundled `assets/changelog.json` into the existing parser.
 *
 * `ChangelogParser` (core/data/Misc.kt) is the desktop launcher's reader: it expects each release
 * to carry a `launcher` array and an optional `game.changes` object. The changelog shipped inside
 * this APK is the *port's* own file and spells that same list `changes` at the top level. Rather
 * than duplicate the parser or edit it, this adapter rewrites the one key the two shapes disagree
 * on and hands the result to `ChangelogParser.parse`, so every normalisation, clamp, sort and
 * dedupe rule still comes from the tested parser.
 *
 * Pure Kotlin: the Android `AssetManager` read lives in `ChangelogAssets.kt`.
 */

package dev.stonedmodder.colosseum.core.diagnostics

import dev.stonedmodder.colosseum.core.data.Changelog
import dev.stonedmodder.colosseum.core.data.ChangelogParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

object ChangelogDocument {

    /** The bundled file's spelling of a release's notes. */
    private const val BUNDLED_NOTES = "changes"

    /** The key `ChangelogParser` reads. */
    private const val PARSER_NOTES = "launcher"

    /**
     * Parses the bundled JSON, adapting its `changes` key to the parser's `launcher` key.
     *
     * Unreadable input is returned untouched so `ChangelogParser` can decide (it yields an empty
     * changelog, never an exception). A release that already has `launcher` is left alone, so the
     * same function also reads a desktop-shaped file.
     */
    fun parse(text: String): Changelog = ChangelogParser.parse(normalize(text))

    /** Returns [text] with each release's top-level `changes` mirrored into `launcher`. */
    fun normalize(text: String): String {
        val root = try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return text

        var changed = false
        val rebuilt = LinkedHashMap<String, JsonElement>(root.size)
        for ((key, value) in root) {
            val mapped = when (key) {
                "releases" -> (value as? JsonArray)?.let { array ->
                    JsonArray(array.map { adaptRelease(it) })
                } ?: value

                "beta" -> adaptRelease(value)
                else -> value
            }
            if (mapped !== value) changed = true
            rebuilt[key] = mapped
        }
        return if (changed) JsonObject(rebuilt).toString() else text
    }

    /** One release: `changes` becomes `launcher` only when `launcher` is absent. */
    private fun adaptRelease(element: JsonElement): JsonElement {
        val obj = element as? JsonObject ?: return element
        if (obj.containsKey(PARSER_NOTES)) return element
        val notes = obj[BUNDLED_NOTES] as? JsonArray ?: return element
        val copy = LinkedHashMap<String, JsonElement>(obj.size + 1)
        copy.putAll(obj)
        copy[PARSER_NOTES] = notes
        return JsonObject(copy)
    }
}
