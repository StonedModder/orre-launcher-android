package dev.stonedmodder.colosseum.pokedex

/**
 * The page's `ColoHost.event(json)` payloads, read without pulling in a JSON parser.
 *
 * The payloads are the three in docs/BRIDGE.md — `{"type":"ready"}`, `{"type":"progress",
 * "detail":"…"}`, `{"type":"error","message":"…"}` — plus the stage's own `{"type":"select",
 * "national":196,"form":"…"}`. They are single-level objects of strings and numbers written by
 * code we ship, so a scanner that finds one field is enough, and it stays cheap on the WebView's
 * JavaBridge thread where `event` arrives.
 *
 * Anything unparseable returns null rather than throwing: a malformed event must never crash the
 * host, and the page's own status card is what the player sees.
 */
object ColoEvents {

    /**
     * The value of a top-level `"name": "string"` field, with the JSON escapes the page can emit
     * (`\"`, `\\`, `\n`, `\t`, `\r`, `\/`, `\uXXXX`) decoded.
     */
    fun field(json: String, name: String): String? {
        val at = valueAt(json, name) ?: return null
        return readString(json, at)
    }

    /** The value of a top-level `"name": 196` integer field. */
    fun number(json: String, name: String): Int? {
        val at = valueAt(json, name) ?: return null
        if (at >= json.length || json[at] == '"') return null
        var end = at
        while (end < json.length && (json[end] == '-' || json[end].isDigit())) end++
        return json.substring(at, end).toIntOrNull()
    }

    /** The `type` of an event, e.g. `ready`, `progress`, `error`, `select`. */
    fun type(json: String): String? = field(json, "type")

    /** Where `"name":`'s value starts, or null when the key is absent. */
    private fun valueAt(json: String, name: String): Int? {
        val key = "\"$name\""
        var at = json.indexOf(key)
        while (at >= 0) {
            var cursor = at + key.length
            while (cursor < json.length && json[cursor].isWhitespace()) cursor++
            if (cursor < json.length && json[cursor] == ':') {
                cursor++
                while (cursor < json.length && json[cursor].isWhitespace()) cursor++
                if (cursor < json.length) return cursor
            }
            at = json.indexOf(key, at + key.length)
        }
        return null
    }

    private fun readString(json: String, start: Int): String? {
        if (json[start] != '"') return null
        val out = StringBuilder()
        var at = start + 1
        while (at < json.length) {
            when (val char = json[at]) {
                '"' -> return out.toString()
                '\\' -> {
                    if (at + 1 >= json.length) return null
                    when (val escape = json[at + 1]) {
                        '"', '\\', '/' -> out.append(escape)
                        'n' -> out.append('\n')
                        't' -> out.append('\t')
                        'r' -> out.append('\r')
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'u' -> {
                            if (at + 5 >= json.length) return null
                            val code = json.substring(at + 2, at + 6).toIntOrNull(16) ?: return null
                            out.append(code.toChar())
                            at += 4
                        }
                        else -> return null
                    }
                    at += 2
                }
                else -> { out.append(char); at++ }
            }
        }
        return null
    }
}
